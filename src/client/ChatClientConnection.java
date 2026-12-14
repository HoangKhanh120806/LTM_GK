package client;

import common.Protocol;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.net.Socket;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Quản lý kết nối Socket, gửi/nhận theo Protocol và thread đọc nền cho ClientGUI. */
public class ChatClientConnection {

    private static final String MULTICAST_GROUP_IP = "239.0.0.1";

    private Socket socket;
    private DataInputStream in;
    private DataOutputStream out;
    private volatile boolean connected = false;

    private final Consumer<String> onMessage;
    private final Runnable onDisconnected;
    private final BiConsumer<String, byte[]> onFileReceived;

    // Callback nhận thông báo multicast (Feature 1B)
    private Consumer<String> onMulticast;

    // Multicast listener socket
    private MulticastSocket multicastSocket;
    private volatile boolean multicastRunning = false;

    public ChatClientConnection(Consumer<String> onMessage, Runnable onDisconnected,
                                BiConsumer<String, byte[]> onFileReceived) {
        this.onMessage = onMessage;
        this.onDisconnected = onDisconnected;
        this.onFileReceived = onFileReceived;
    }

    /** Đặt callback nhận thông báo multicast. Phải gọi trước connect(). */
    public void setOnMulticast(Consumer<String> onMulticast) {
        this.onMulticast = onMulticast;
    }

    public void connect(String host, int port, String username, String password) throws IOException {
        socket = new Socket(host, port);
        in = new DataInputStream(socket.getInputStream());
        out = new DataOutputStream(socket.getOutputStream());
        connected = true;

        send(Protocol.build(Protocol.LOGIN, username, password));
        new Thread(this::readLoop, "server-listener").start();

        // Tham gia nhóm multicast (Feature 1B): cổng = tcpPort + 2
        startMulticastListener(port + 2);
    }

    /** Đăng ký tài khoản mới trên server (mở kết nối ngắn, nhận kết quả rồi đóng). */
    public static String registerAccount(String host, int port, String username, String password) throws IOException {
        try (Socket s = new Socket(host, port);
             DataOutputStream out = new DataOutputStream(s.getOutputStream());
             DataInputStream in = new DataInputStream(s.getInputStream())) {
            out.writeUTF(Protocol.build(Protocol.REGISTER, username, password));
            out.flush();
            return in.readUTF();
        }
    }

    // ── Feature 1A: UDP Broadcast Server Discovery ───────────────────────────

    /**
     * Gửi broadcast UDP "DISCOVER_LTM" tới 255.255.255.255:(udpPort).
     * Chờ tối đa timeoutMs ms và thu thập các phản hồi "LTM_SERVER:<tcpPort>".
     *
     * @param udpPort   Cổng UDP discovery (= tcpPort + 1 của server)
     * @param timeoutMs Thời gian chờ phản hồi (ms)
     * @return Danh sách "host:tcpPort" của các server tìm thấy
     */
    public static List<String> discoverServers(int udpPort, int timeoutMs) {
        List<String> results = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        try (DatagramSocket ds = new DatagramSocket()) {
            ds.setBroadcast(true);
            ds.setSoTimeout(timeoutMs);

            byte[] req = "DISCOVER_LTM".getBytes("UTF-8");
            DatagramPacket send = new DatagramPacket(
                    req, req.length,
                    InetAddress.getByName("255.255.255.255"), udpPort);
            ds.send(send);

            long deadline = System.currentTimeMillis() + timeoutMs;
            byte[] buf = new byte[256];
            while (System.currentTimeMillis() < deadline) {
                try {
                    DatagramPacket recv = new DatagramPacket(buf, buf.length);
                    ds.receive(recv);
                    String msg = new String(recv.getData(), 0, recv.getLength(), "UTF-8").trim();
                    if (msg.startsWith("LTM_SERVER:")) {
                        String tcpPort = msg.substring("LTM_SERVER:".length());
                        String entry = recv.getAddress().getHostAddress() + ":" + tcpPort;
                        if (seen.add(entry)) {
                            results.add(entry);
                        }
                    }
                } catch (java.net.SocketTimeoutException e) {
                    break;
                }
            }
        } catch (IOException e) {
            System.err.println("discoverServers error: " + e.getMessage());
        }
        return results;
    }

    // ── Feature 1B: Multicast listener ───────────────────────────────────────

    private void startMulticastListener(int multicastPort) {
        try {
            InetAddress group = InetAddress.getByName(MULTICAST_GROUP_IP);
            multicastSocket = new MulticastSocket(multicastPort);
            // Dùng API mới joinGroup(SocketAddress, NetworkInterface) thay vì joinGroup(InetAddress) đã deprecated
            InetSocketAddress groupAddr = new InetSocketAddress(group, multicastPort);
            NetworkInterface ni = NetworkInterface.getByInetAddress(InetAddress.getLocalHost());
            multicastSocket.joinGroup(groupAddr, ni);
            multicastRunning = true;

            Thread t = new Thread(() -> {
                byte[] buf = new byte[512];
                while (multicastRunning && !multicastSocket.isClosed()) {
                    try {
                        DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                        multicastSocket.receive(pkt);
                        String msg = new String(pkt.getData(), 0, pkt.getLength(), "UTF-8").trim();
                        if (onMulticast != null) {
                            onMulticast.accept(msg);
                        }
                    } catch (IOException e) {
                        if (multicastRunning && !multicastSocket.isClosed()) {
                            System.err.println("Multicast receive error: " + e.getMessage());
                        }
                    }
                }
            }, "multicast-listener");
            t.setDaemon(true);
            t.start();
        } catch (IOException e) {
            System.err.println("startMulticastListener error: " + e.getMessage());
        }
    }

    // ── TCP read loop ─────────────────────────────────────────────────────────

    private void readLoop() {
        try {
            while (connected) {
                String msg = in.readUTF();
                String cmd = Protocol.parse(msg, 2)[0];
                if (Protocol.FILE.equals(cmd)
                        || Protocol.GROUP_FILE.equals(cmd)
                        || Protocol.PRIVATE_FILE.equals(cmd)
                        || Protocol.FILE_DOWNLOAD_RESP.equals(cmd)) {
                    int size = in.readInt();
                    byte[] data = new byte[size];
                    in.readFully(data);
                    onFileReceived.accept(msg, data);
                } else {
                    onMessage.accept(msg);
                }
            }
        } catch (IOException ignored) {
            // Mất kết nối (server dừng, rớt mạng, bị kick...)
        } finally {
            connected = false;
            onDisconnected.run();
        }
    }

    public void send(String message) {
        try {
            if (out != null) out.writeUTF(message);
        } catch (IOException ignored) {
        }
    }

    /** Gửi file vào chat chung. */
    public void sendFile(String filename, byte[] data) {
        sendFileInternal(Protocol.build(Protocol.FILE, filename), data);
    }

    /** Gửi file vào nhóm. */
    public void sendGroupFile(String groupId, String filename, byte[] data) {
        sendFileInternal(Protocol.build(Protocol.GROUP_FILE, groupId, filename), data);
    }

    /** Gửi file / voice vào chat riêng. */
    public void sendPrivateFile(String targetClientId, String filename, byte[] data) {
        sendFileInternal(Protocol.build(Protocol.PRIVATE_FILE, targetClientId, filename), data);
    }

    private synchronized void sendFileInternal(String header, byte[] data) {
        try {
            if (out != null) {
                out.writeUTF(header);
                out.writeInt(data.length);
                out.write(data);
                out.flush();
            }
        } catch (IOException ignored) {
        }
    }

    public void disconnect() {
        connected = false;
        multicastRunning = false;
        // Đóng multicast socket dùng API mới
        if (multicastSocket != null && !multicastSocket.isClosed()) {
            try {
                InetAddress group = InetAddress.getByName(MULTICAST_GROUP_IP);
                InetSocketAddress groupAddr = new InetSocketAddress(group, multicastSocket.getLocalPort());
                NetworkInterface ni = NetworkInterface.getByInetAddress(InetAddress.getLocalHost());
                multicastSocket.leaveGroup(groupAddr, ni);
            } catch (IOException ignored) {
            }
            multicastSocket.close();
        }
        try {
            if (socket != null) socket.close();
        } catch (IOException ignored) {
        }
    }

    public boolean isConnected() {
        return connected;
    }
}
