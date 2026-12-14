package server;

import common.Protocol;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.sql.SQLException;
import java.util.Collection;
import java.util.concurrent.ConcurrentHashMap;

public class ChatServer {

    /** Cổng multicast cố định: tcpPort + 2 */
    private static final String MULTICAST_GROUP_IP = "239.0.0.1";

    private final int port;
    private ServerSocket serverSocket;
    private volatile boolean running = false;

    private final ConcurrentHashMap<String, ClientSession> clients = new ConcurrentHashMap<>();
    private final GroupManager groupManager = new GroupManager(this);

    private ServerListener listener;

    // ── Database MySQL (JDBC) ────────────────────────────────────────────────
    private final DatabaseManager db;

    // ── UDP discovery socket (Feature 1A) ────────────────────────────────────
    private DatagramSocket udpSocket;

    // ── Multicast socket (Feature 1B) ────────────────────────────────────────
    private MulticastSocket multicastSocket;
    private InetAddress multicastGroup;
    private int multicastPort;

    public ChatServer(int port) {
        this(port, new DatabaseManager());
    }

    public ChatServer(int port, DatabaseManager db) {
        this.port = port;
        this.db = db;
    }

    public void setListener(ServerListener listener) {
        this.listener = listener;
    }

    public GroupManager getGroupManager() {
        return groupManager;
    }

    /** Trả về DatabaseManager dùng chung cho server. */
    public DatabaseManager getDb() {
        return db;
    }

    public void start() throws IOException {
        try {
            db.initialize();
            log("MySQL đã kết nối và khởi tạo bảng thành công");
        } catch (SQLException e) {
            throw new IOException("Lỗi kết nối MySQL: " + e.getMessage(), e);
        }

        // Nạp lại danh sách nhóm & thành viên đã lưu trong MySQL
        groupManager.loadFromDatabase();
        log("Đã tải " + groupManager.getAllGroups().size() + " nhóm từ MySQL");

        serverSocket = new ServerSocket(port);
        running = true;
        new Thread(this::acceptLoop, "accept-loop").start();
        // Khởi động UDP discovery và multicast cùng với TCP server
        startUdpDiscovery(port);
        startMulticast(port);
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket socket = serverSocket.accept();
                new Thread(new ClientHandler(socket, this), "client-handler").start();
            } catch (IOException e) {
                if (running) log("Lỗi accept: " + e.getMessage());
            }
        }
    }

    // ── Feature 1A: UDP Broadcast Server Discovery ───────────────────────────

    /**
     * Mở DatagramSocket ở cổng (tcpPort + 1) để lắng nghe gói UDP "DISCOVER_LTM".
     * Khi nhận được, phản hồi "LTM_SERVER:<tcpPort>" cho người gửi.
     */
    public void startUdpDiscovery(int tcpPort) {
        int udpPort = tcpPort + 1;
        try {
            udpSocket = new DatagramSocket(udpPort);
            Thread t = new Thread(() -> {
                byte[] buf = new byte[256];
                while (!udpSocket.isClosed()) {
                    try {
                        DatagramPacket req = new DatagramPacket(buf, buf.length);
                        udpSocket.receive(req);
                        String msg = new String(req.getData(), 0, req.getLength(), "UTF-8").trim();
                        if ("DISCOVER_LTM".equals(msg)) {
                            String reply = "LTM_SERVER:" + tcpPort;
                            byte[] replyBytes = reply.getBytes("UTF-8");
                            DatagramPacket resp = new DatagramPacket(
                                    replyBytes, replyBytes.length,
                                    req.getAddress(), req.getPort());
                            udpSocket.send(resp);
                        }
                    } catch (IOException e) {
                        if (!udpSocket.isClosed()) {
                            log("UDP discovery error: " + e.getMessage());
                        }
                    }
                }
            }, "udp-discovery");
            t.setDaemon(true);
            t.start();
            log("UDP Discovery đang lắng nghe tại cổng " + udpPort);
        } catch (IOException e) {
            log("Không thể khởi động UDP discovery: " + e.getMessage());
        }
    }

    // ── Feature 1B: UDP Multicast Group Notifications ────────────────────────

    /**
     * Tham gia nhóm multicast 239.0.0.1 ở cổng (tcpPort + 2).
     * Server gửi thông báo khi có client join/leave hoặc server dừng.
     */
    public void startMulticast(int tcpPort) {
        multicastPort = tcpPort + 2;
        try {
            multicastGroup = InetAddress.getByName(MULTICAST_GROUP_IP);
            multicastSocket = new MulticastSocket(multicastPort);
            InetSocketAddress groupAddr = new InetSocketAddress(multicastGroup, multicastPort);
            NetworkInterface ni = NetworkInterface.getByInetAddress(InetAddress.getLocalHost());
            multicastSocket.joinGroup(groupAddr, ni);
            log("Multicast đã tham gia nhóm " + MULTICAST_GROUP_IP + ":" + multicastPort);
        } catch (IOException e) {
            log("Không thể khởi động multicast: " + e.getMessage());
        }
    }

    /** Gửi gói multicast UDP tới nhóm 239.0.0.1. */
    public void sendMulticast(String message) {
        if (multicastSocket == null || multicastSocket.isClosed()) return;
        try {
            byte[] data = message.getBytes("UTF-8");
            DatagramPacket packet = new DatagramPacket(data, data.length, multicastGroup, multicastPort);
            multicastSocket.send(packet);
        } catch (IOException e) {
            // Không log lỗi multicast để tránh spam log
        }
    }

    // ── Stop ─────────────────────────────────────────────────────────────────

    public void stop() {
        running = false;
        sendMulticast("@I18N:mc_stop");
        broadcastSystemMessage("@I18N:server_stopping");
        for (ClientSession session : clients.values()) {
            session.getHandler().forceDisconnect();
        }
        try {
            if (serverSocket != null) serverSocket.close();
        } catch (IOException ignored) {
        }
        if (udpSocket != null && !udpSocket.isClosed()) {
            udpSocket.close();
        }
        if (multicastSocket != null && !multicastSocket.isClosed()) {
            try {
                InetSocketAddress groupAddr = new InetSocketAddress(multicastGroup, multicastPort);
                NetworkInterface ni = NetworkInterface.getByInetAddress(InetAddress.getLocalHost());
                multicastSocket.leaveGroup(groupAddr, ni);
            } catch (IOException ignored) {
            }
            multicastSocket.close();
        }
    }

    // ── Client management ─────────────────────────────────────────────────────

    public boolean isUserOnline(String clientId) {
        return clients.containsKey(clientId);
    }

    public synchronized void registerAuthenticatedClient(ClientHandler handler, String clientId,
                                                         String username, String ip) {
        ClientSession session = new ClientSession(clientId, username, handler, ip);
        session.setLanguage(db.getUserLanguage(clientId));
        clients.put(clientId, session);
        log(clientId + " (" + username + ") [" + ip + "] đã kết nối");
        if (listener != null) listener.onClientListChanged();
        sendMulticast("@I18N:mc_join|" + username);
    }

    public void updateClientLanguage(String clientId, String langCode) {
        if (clientId == null || langCode == null) return;
        String clean = langCode.trim().toLowerCase();
        if (!clean.equals("vi") && !clean.equals("en") && !clean.equals("ja") && !clean.equals("zh")) {
            return;
        }
        ClientSession session = clients.get(clientId);
        if (session != null) session.setLanguage(clean);
        db.updateUserLanguage(clientId, clean);
    }

    public void removeClient(String clientId) {
        ClientSession session = clients.remove(clientId);
        if (session != null) {
            log(clientId + " (" + session.getUsername() + ") đã ngắt kết nối");
            broadcastSystemMessage("@I18N:user_left|" + session.getUsername());
            if (listener != null) listener.onClientListChanged();
            broadcastOnlineList();
            sendMulticast("@I18N:mc_leave|" + session.getUsername());
        }
    }

    public ClientSession getSession(String clientId) {
        return clients.get(clientId);
    }

    public Collection<ClientSession> getAllClients() {
        return clients.values();
    }

    /** Broadcast tin nhắn chat chung — kèm IP và ngôn ngữ tài khoản người gửi, lưu vào MySQL. */
    public void broadcastMessage(String senderId, String content) {
        ClientSession sender = clients.get(senderId);
        String senderName = sender != null ? sender.getUsername() : senderId;
        String senderIp   = sender != null ? sender.getIpAddress() : "?";
        String senderLang = sender != null ? sender.getLanguage() : db.getUserLanguage(senderId);
        String payload = Protocol.build(Protocol.MSG, senderName + " [" + senderIp + "|" + senderLang + "]: " + content);
        for (ClientSession session : clients.values()) {
            session.send(payload);
        }
        db.saveMessage(Protocol.MSG, "GENERAL", senderId, senderName, senderIp, senderLang, null, content, null);
    }

    /** Gửi tin nhắn riêng từ senderId đến targetId (hỗ trợ lưu DB khi target offline). */
    public String sendPrivateMessage(String senderId, String targetId, String content) {
        ClientSession sender = clients.get(senderId);
        ClientSession target = clients.get(targetId);
        String targetName = target != null ? target.getUsername() : db.getUsernameByClientId(targetId);
        if (targetName == null) return "TARGET_NOT_FOUND";

        String senderName = sender != null ? sender.getUsername() : senderId;
        String senderIp   = sender != null ? sender.getIpAddress() : "?";
        String senderLang = sender != null ? sender.getLanguage() : db.getUserLanguage(senderId);
        String payload = Protocol.build(Protocol.PRIVATE_MSG, senderId, senderName, senderIp, senderLang, content);
        if (target != null) {
            target.send(payload);
        }
        if (sender != null) {
            sender.send(payload);
        }

        String convId = DatabaseManager.canonicalPmConvId(senderId, targetId);
        db.saveMessage(convId, "PRIVATE", senderId, senderName, senderIp, senderLang, targetId, content, null);
        return null;
    }

    public void broadcastSystemMessage(String content) {
        String payload = Protocol.build(Protocol.SYSTEM_MSG, content);
        for (ClientSession session : clients.values()) {
            session.send(payload);
        }
    }

    public void broadcastFile(String senderId, String filename, byte[] data) {
        ClientSession sender = clients.get(senderId);
        String senderName = sender != null ? sender.getUsername() : senderId;
        String senderIp   = sender != null ? sender.getIpAddress() : "?";
        String header = Protocol.build(Protocol.FILE, senderName, filename);
        for (ClientSession session : clients.values()) {
            session.sendFile(header, data);
        }
        long fileId = db.saveFile(Protocol.MSG, senderId, senderName, filename, data);
        db.saveMessage(Protocol.MSG, "GENERAL", senderId, senderName, senderIp, null, null,
                filename, fileId > 0 ? fileId : null);
    }

    public String sendPrivateFile(String senderId, String targetId, String filename, byte[] data) {
        ClientSession sender = clients.get(senderId);
        ClientSession target = clients.get(targetId);
        String targetName = target != null ? target.getUsername() : db.getUsernameByClientId(targetId);
        if (targetName == null) return "TARGET_NOT_FOUND";

        String senderName = sender != null ? sender.getUsername() : senderId;
        String senderIp   = sender != null ? sender.getIpAddress() : "?";
        String convId = DatabaseManager.canonicalPmConvId(senderId, targetId);

        long fileId = db.saveFile(convId, senderId, senderName, filename, data);
        db.saveMessage(convId, "PRIVATE", senderId, senderName, senderIp, null, targetId,
                filename, fileId > 0 ? fileId : null);

        if (target != null) {
            String header = Protocol.build(Protocol.PRIVATE_FILE, senderId, senderName, senderIp, filename);
            target.sendFile(header, data);
        }
        return null;
    }

    public void kickClient(String clientId) {
        ClientSession session = clients.get(clientId);
        if (session == null) return;
        session.send(Protocol.build(Protocol.KICK_CLIENT, clientId));
        session.getHandler().forceDisconnect();
    }

    public void log(String message) {
        System.out.println(message);
        if (listener != null) listener.onLog(message);
    }

    public interface ServerListener {
        void onLog(String message);
        void onClientListChanged();
    }

    public void broadcastOnlineList() {
        StringBuilder sb = new StringBuilder();
        for (ClientSession s : clients.values()) {
            if (sb.length() > 0) sb.append(",");
            sb.append(s.getClientId()).append("=").append(s.getUsername());
        }
        String payload = Protocol.build(Protocol.ONLINE_LIST, sb.toString());
        for (ClientSession s : clients.values()) s.send(payload);
    }
}
