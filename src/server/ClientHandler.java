package server;

import common.Protocol;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;

public class ClientHandler implements Runnable {

    private final Socket socket;
    private final ChatServer server;

    private DataInputStream in;
    private DataOutputStream out;

    private String clientId;
    private volatile boolean loggedIn = false;

    public ClientHandler(Socket socket, ChatServer server) {
        this.socket = socket;
        this.server = server;
    }

    private static final int MAX_FILE_SIZE = 10 * 1024 * 1024; // 10 MB

    @Override
    public void run() {
        try {
            in = new DataInputStream(socket.getInputStream());
            out = new DataOutputStream(socket.getOutputStream());

            while (true) {
                String raw = in.readUTF();
                String cmd = Protocol.parse(raw, 2)[0];
                if (Protocol.FILE.equals(cmd)
                        || Protocol.GROUP_FILE.equals(cmd)
                        || Protocol.PRIVATE_FILE.equals(cmd)) {
                    int size = in.readInt();
                    if (size < 0 || size > MAX_FILE_SIZE) {
                        sendError("FILE_TOO_LARGE", "File quá lớn (tối đa 10MB)");
                        break; // stream bị lệch, phải ngắt
                    }
                    byte[] data = new byte[size];
                    in.readFully(data);
                    handleFileCommand(raw, data);
                } else {
                    handleCommand(raw);
                }
            }
        } catch (IOException e) {
        } finally {
            disconnect();
        }
    }

    private void handleCommand(String raw) {
        String[] head = Protocol.parse(raw, 2);
        String cmd = head[0];
        String rest = head.length > 1 ? head[1] : "";

        if (!loggedIn && !Protocol.LOGIN.equals(cmd) && !Protocol.REGISTER.equals(cmd)) {
            sendError("NOT_LOGGED_IN", "Chưa đăng nhập");
            return;
        }

        switch (cmd) {
            case Protocol.REGISTER -> handleRegister(rest);
            case Protocol.LOGIN -> handleLogin(rest);
            case Protocol.SET_LANG -> server.updateClientLanguage(clientId, rest);
            case Protocol.MSG -> server.broadcastMessage(clientId, rest);
            case Protocol.GROUP_MSG -> handleGroupMsg(rest);
            case Protocol.PRIVATE_MSG -> handlePrivateMsg(rest);
            case Protocol.CREATE_GROUP -> handleCreateGroup(rest);
            case Protocol.ADD_MEMBER -> handleAddMember(rest);
            case Protocol.KICK_MEMBER -> handleKickMember(rest);
            case Protocol.LEAVE_GROUP -> server.getGroupManager().leaveGroup(clientId, rest);
            case Protocol.HISTORY_REQ -> handleHistoryReq(rest);
            case Protocol.FILE_DOWNLOAD_REQ -> handleFileDownloadReq(rest);
            default -> sendError("UNKNOWN_COMMAND", "Không hiểu lệnh: " + cmd);
        }
    }

    // REGISTER:<username>:<password>
    private void handleRegister(String rest) {
        String[] parts = Protocol.parse(rest, 2);
        String username = parts[0].replaceAll("[,=:]", "").trim();
        String password = parts.length > 1 ? parts[1] : "";
        if (username.isEmpty() || password.isEmpty()) {
            sendError("BAD_CREDENTIALS", "Tên đăng nhập và mật khẩu không được để trống");
            return;
        }
        DatabaseManager.AuthResult res = server.getDb().registerUser(username, password);
        if (!res.success) {
            String msg = "USERNAME_EXISTS".equals(res.errorCode)
                    ? "Tên đăng nhập đã tồn tại"
                    : "Không thể đăng ký (" + res.errorCode + ")";
            sendError(res.errorCode, msg);
            return;
        }
        server.log("Đăng ký tài khoản mới: " + res.username + " (" + res.clientId + ")");
        send(Protocol.build(Protocol.REGISTER_OK, res.username));
    }

    // LOGIN:<username>:<password>
    private void handleLogin(String rest) {
        if (loggedIn) {
            sendError("ALREADY_LOGGED_IN", "Đã đăng nhập rồi");
            return;
        }
        String[] parts = Protocol.parse(rest, 2);
        String cleanName = parts[0].replaceAll("[,=:]", "").trim();
        String password = parts.length > 1 ? parts[1] : "";
        if (cleanName.isEmpty() || password.isEmpty()) {
            sendError("BAD_CREDENTIALS", "Vui lòng nhập tên đăng nhập và mật khẩu");
            return;
        }

        DatabaseManager.AuthResult auth = server.getDb().authenticateUser(cleanName, password);
        if (!auth.success) {
            String msg = switch (auth.errorCode) {
                case "USER_NOT_FOUND" -> "Tài khoản chưa tồn tại (hãy bấm Đăng ký)";
                case "WRONG_PASSWORD" -> "Sai mật khẩu";
                default -> "Lỗi xác thực DB (" + auth.errorCode + ")";
            };
            sendError(auth.errorCode, msg);
            return;
        }

        if (server.isUserOnline(auth.clientId)) {
            sendError("ALREADY_ONLINE", "Tài khoản này đang đăng nhập ở nơi khác");
            return;
        }

        String ip = socket.getInetAddress().getHostAddress();
        this.clientId = auth.clientId;
        this.loggedIn = true;
        server.registerAuthenticatedClient(this, auth.clientId, auth.username, ip);

        send(Protocol.build(Protocol.LOGIN_OK, clientId));
        server.broadcastOnlineList();
        server.getGroupManager().sendUserGroupsOnLogin(clientId);
        sendPmContacts();
        server.broadcastSystemMessage("@I18N:user_joined|" + auth.username);
    }

    private void sendPmContacts() {
        Map<String, String> partners = server.getDb().loadPmPartners(clientId);
        if (partners.isEmpty()) return;
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : partners.entrySet()) {
            if (sb.length() > 0) sb.append(",");
            sb.append(e.getKey()).append("=").append(e.getValue());
        }
        send(Protocol.build(Protocol.PM_CONTACTS, sb.toString()));
    }

    // PRIVATE_MSG:<targetClientId>:<nội dung>
    private void handlePrivateMsg(String rest) {
        String[] parts = Protocol.parse(rest, 2);
        if (parts.length < 2) {
            sendError("BAD_FORMAT", "Sai định dạng PRIVATE_MSG");
            return;
        }
        String targetId = parts[0];
        String content  = parts[1];
        String error = server.sendPrivateMessage(clientId, targetId, content);
        if (error != null) sendError(error, "Gửi tin riêng thất bại");
    }

    private void handleGroupMsg(String rest) {
        String[] parts = Protocol.parse(rest, 2);
        if (parts.length < 2) {
            sendError("BAD_FORMAT", "Sai định dạng GROUP_MSG");
            return;
        }
        String error = server.getGroupManager().sendGroupMessage(clientId, parts[0], parts[1]);
        if (error != null) sendError(error, "Gửi tin nhóm thất bại");
    }

    private void handleCreateGroup(String groupName) {
        var group = server.getGroupManager().createGroup(clientId, groupName);
        send(Protocol.build(Protocol.GROUP_CREATED, group.getGroupId(), group.getName()));
    }

    private void handleAddMember(String rest) {
        String[] parts = Protocol.parse(rest, 2);
        if (parts.length < 2) {
            sendError("BAD_FORMAT", "Sai định dạng ADD_MEMBER");
            return;
        }
        String error = server.getGroupManager().addMember(clientId, parts[0], parts[1]);
        if (error != null) sendError(error, "Thêm thành viên thất bại");
    }

    private void handleKickMember(String rest) {
        String[] parts = Protocol.parse(rest, 2);
        if (parts.length < 2) {
            sendError("BAD_FORMAT", "Sai định dạng KICK_MEMBER");
            return;
        }
        String error = server.getGroupManager().kickMember(clientId, parts[0], parts[1]);
        if (error != null) sendError(error, "Kích thành viên thất bại");
    }

    /**
     * Trả về tối đa 50 tin nhắn gần nhất từ MySQL.
     * Mỗi phần tử mã hóa: chatType|senderId|b64(senderName)|senderIp|b64(timestamp)|fileId|b64(fileName)|b64(content)
     * Phân cách các phần tử bằng dấu ','
     */
    private void handleHistoryReq(String conversationId) {
        String dbConvId = conversationId;
        if (conversationId.startsWith("PM:")) {
            String partnerId = conversationId.substring(3);
            dbConvId = DatabaseManager.canonicalPmConvId(clientId, partnerId);
        }

        List<DatabaseManager.HistoryEntry> entries = server.getDb().loadHistory(dbConvId, 50);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < entries.size(); i++) {
            DatabaseManager.HistoryEntry e = entries.get(i);
            if (i > 0) sb.append(",");
            sb.append(e.chatType).append("|")
              .append(e.senderId != null ? e.senderId : "").append("|")
              .append(b64(e.senderName)).append("|")
              .append(e.senderIp != null ? e.senderIp : "").append("|")
              .append(e.sourceLang != null ? e.sourceLang : "").append("|")
              .append(b64(e.timestamp)).append("|")
              .append(e.fileId).append("|")
              .append(b64(e.fileName)).append("|")
              .append(b64(e.content));
        }
        send(Protocol.build(Protocol.HISTORY_RESP, conversationId, sb.toString()));
    }

    private void handleFileDownloadReq(String rest) {
        try {
            long fileId = Long.parseLong(rest.trim());
            DatabaseManager.FileRecord rec = server.getDb().loadFile(fileId);
            if (rec == null) {
                sendError("FILE_NOT_FOUND", "Không tìm thấy file trong database");
                return;
            }
            sendFile(Protocol.build(Protocol.FILE_DOWNLOAD_RESP, String.valueOf(fileId), rec.fileName), rec.data);
        } catch (NumberFormatException e) {
            sendError("BAD_FORMAT", "Mã file không hợp lệ");
        }
    }

    private static String b64(String s) {
        if (s == null) return "";
        return Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }

    private void sendError(String code, String description) {
        send(Protocol.build(Protocol.ERROR, code, description));
    }

    public synchronized void send(String message) {
        try {
            out.writeUTF(message);
        } catch (IOException e) {
        }
    }

    public synchronized void sendFile(String header, byte[] data) {
        try {
            out.writeUTF(header);
            out.writeInt(data.length);
            out.write(data);
            out.flush();
        } catch (IOException e) {
        }
    }

    private void handleFileCommand(String raw, byte[] data) {
        if (!loggedIn) {
            sendError("NOT_LOGGED_IN", "Chưa đăng nhập");
            return;
        }
        String[] head = Protocol.parse(raw, 2);
        String cmd = head[0];
        String rest = head.length > 1 ? head[1] : "";

        if (Protocol.FILE.equals(cmd)) {
            server.broadcastFile(clientId, rest, data);
        } else if (Protocol.GROUP_FILE.equals(cmd)) {
            String[] parts = Protocol.parse(rest, 2);
            if (parts.length < 2) {
                sendError("BAD_FORMAT", "Sai định dạng GROUP_FILE");
                return;
            }
            String error = server.getGroupManager().sendGroupFile(clientId, parts[0], parts[1], data);
            if (error != null) sendError(error, "Gửi file nhóm thất bại");
        } else if (Protocol.PRIVATE_FILE.equals(cmd)) {
            String[] parts = Protocol.parse(rest, 2);
            if (parts.length < 2) {
                sendError("BAD_FORMAT", "Sai định dạng PRIVATE_FILE");
                return;
            }
            String error = server.sendPrivateFile(clientId, parts[0], parts[1], data);
            if (error != null) sendError(error, "Gửi file riêng thất bại");
        }
    }

    public void forceDisconnect() {
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }

    private void disconnect() {
        // Không gọi leaveAllGroups nữa vì nhóm được lưu bền vững trong MySQL
        if (clientId != null) {
            server.removeClient(clientId);
        }
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }
}
