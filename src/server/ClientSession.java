package server;

public class ClientSession {

    private final String clientId;
    private volatile String username;
    private final ClientHandler handler;
    private final String ipAddress; // địa chỉ IP của máy client
    private volatile String language = "vi"; // ngôn ngữ tài khoản đang sử dụng

    public ClientSession(String clientId, String username, ClientHandler handler, String ipAddress) {
        this.clientId = clientId;
        this.username = username;
        this.handler = handler;
        this.ipAddress = ipAddress;
    }

    public String getClientId() {
        return clientId;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public ClientHandler getHandler() {
        return handler;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        if (language != null && !language.isBlank()) {
            this.language = language;
        }
    }

    public void send(String message) {
        handler.send(message);
    }

    public void sendFile(String header, byte[] data) {
        handler.sendFile(header, data);
    }
}