package server;

import common.GroupInfo;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Quản lý kết nối và thao tác CSDL MySQL cho toàn bộ ứng dụng Chat:
 * người dùng (đăng ký/đăng nhập), nhóm & thành viên, lịch sử tin nhắn, file & tin nhắn thoại.
 */
public class DatabaseManager {

    private static final String CONFIG_FILE = "db.properties";
    private static final String UPLOADS_DIR = "uploads";
    private static final String DEFAULT_URL =
            "jdbc:mysql://localhost:3306/ltm_chat?createDatabaseIfNotExist=true"
            + "&useUnicode=true&characterEncoding=UTF-8&connectionCollation=utf8mb4_unicode_ci"
            + "&serverTimezone=Asia/Ho_Chi_Minh&allowPublicKeyRetrieval=true&useSSL=false";
    private static final String DEFAULT_USER = "root";
    private static final String DEFAULT_PASSWORD = "";

    private String dbUrl = DEFAULT_URL;
    private String dbUser = DEFAULT_USER;
    private String dbPassword = DEFAULT_PASSWORD;

    private volatile boolean connected = false;
    private volatile String lastError = null;
    private final ConcurrentHashMap<String, String> usernameCache = new ConcurrentHashMap<>();
    private final SecureRandom secureRandom = new SecureRandom();

    public static class AuthResult {
        public final boolean success;
        public final String clientId;
        public final String username;
        public final String errorCode;

        private AuthResult(boolean success, String clientId, String username, String errorCode) {
            this.success = success;
            this.clientId = clientId;
            this.username = username;
            this.errorCode = errorCode;
        }

        public static AuthResult ok(String clientId, String username) {
            return new AuthResult(true, clientId, username, null);
        }

        public static AuthResult fail(String errorCode) {
            return new AuthResult(false, null, null, errorCode);
        }
    }

    public static class HistoryEntry {
        public final String chatType;   // GENERAL, GROUP, PRIVATE
        public final String senderId;
        public final String senderName;
        public final String senderIp;
        public final String sourceLang;
        public final String content;
        public final long fileId;       // > 0 nếu là file/voice, 0 nếu là text
        public final String fileName;
        public final String timestamp;

        public HistoryEntry(String chatType, String senderId, String senderName, String senderIp,
                            String sourceLang, String content, long fileId, String fileName, String timestamp) {
            this.chatType = chatType;
            this.senderId = senderId;
            this.senderName = senderName;
            this.senderIp = senderIp;
            this.sourceLang = sourceLang;
            this.content = content;
            this.fileId = fileId;
            this.fileName = fileName;
            this.timestamp = timestamp;
        }
    }

    public static class FileRecord {
        public final String fileName;
        public final byte[] data;

        public FileRecord(String fileName, byte[] data) {
            this.fileName = fileName;
            this.data = data;
        }
    }

    public DatabaseManager() {
        loadConfig();
    }

    public synchronized void loadConfig() {
        Properties props = new Properties();
        File f = new File(CONFIG_FILE);
        if (f.exists()) {
            try (FileInputStream fis = new FileInputStream(f)) {
                props.load(fis);
                dbUrl = props.getProperty("db.url", DEFAULT_URL).trim();
                dbUser = props.getProperty("db.user", DEFAULT_USER).trim();
                dbPassword = props.getProperty("db.password", DEFAULT_PASSWORD);
            } catch (IOException ignored) {
            }
        }
    }

    public synchronized void saveConfig(String url, String user, String password) throws IOException {
        this.dbUrl = url.trim();
        this.dbUser = user.trim();
        this.dbPassword = password;
        Properties props = new Properties();
        props.setProperty("db.url", this.dbUrl);
        props.setProperty("db.user", this.dbUser);
        props.setProperty("db.password", this.dbPassword);
        try (FileOutputStream fos = new FileOutputStream(CONFIG_FILE)) {
            props.store(fos, "MySQL configuration for LTM_GK Chat Server");
        }
    }

    public String getDbUrl() { return dbUrl; }
    public String getDbUser() { return dbUser; }
    public String getDbPassword() { return dbPassword; }
    public boolean isConnected() { return connected; }
    public String getLastError() { return lastError; }

    public Connection getConnection() throws SQLException {
        return DriverManager.getConnection(dbUrl, dbUser, dbPassword);
    }

    /** Kiểm tra kết nối MySQL và tự động tạo schema/bảng nếu chưa có. */
    public void initialize() throws SQLException {
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException e) {
            connected = false;
            lastError = "Không tìm thấy MySQL JDBC Driver (mysql-connector-j)";
            throw new SQLException(lastError, e);
        }

        try (Connection conn = getConnection(); Statement st = conn.createStatement()) {
            st.execute("""
                CREATE TABLE IF NOT EXISTS users (
                    id INT AUTO_INCREMENT PRIMARY KEY,
                    username VARCHAR(50) NOT NULL UNIQUE,
                    password_hash VARCHAR(128) NOT NULL,
                    salt VARCHAR(64) NOT NULL,
                    preferred_lang VARCHAR(10) NOT NULL DEFAULT 'vi',
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    last_login TIMESTAMP NULL
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
            """);

            st.execute("""
                CREATE TABLE IF NOT EXISTS chat_groups (
                    group_id VARCHAR(32) PRIMARY KEY,
                    name VARCHAR(100) NOT NULL,
                    leader_id VARCHAR(32) NOT NULL,
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
            """);

            st.execute("""
                CREATE TABLE IF NOT EXISTS group_members (
                    group_id VARCHAR(32) NOT NULL,
                    client_id VARCHAR(32) NOT NULL,
                    join_order INT NOT NULL,
                    joined_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    PRIMARY KEY (group_id, client_id),
                    CONSTRAINT fk_gm_group FOREIGN KEY (group_id)
                        REFERENCES chat_groups(group_id) ON DELETE CASCADE
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
            """);

            st.execute("""
                CREATE TABLE IF NOT EXISTS chat_files (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    conversation_id VARCHAR(64) NOT NULL,
                    sender_id VARCHAR(32) NOT NULL,
                    sender_name VARCHAR(100) NOT NULL,
                    file_name VARCHAR(255) NOT NULL,
                    file_type VARCHAR(20) NOT NULL,
                    file_size BIGINT NOT NULL,
                    file_data LONGBLOB NULL,
                    storage_path VARCHAR(500) NULL,
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    INDEX idx_files_conv (conversation_id, created_at)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
            """);

            st.execute("""
                CREATE TABLE IF NOT EXISTS messages (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    conversation_id VARCHAR(64) NOT NULL,
                    chat_type VARCHAR(20) NOT NULL,
                    sender_id VARCHAR(32) NOT NULL,
                    sender_name VARCHAR(100) NOT NULL,
                    sender_ip VARCHAR(64) NULL,
                    source_lang VARCHAR(10) NULL,
                    target_id VARCHAR(32) NULL,
                    content TEXT NOT NULL,
                    file_id BIGINT NULL,
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    INDEX idx_msg_conv (conversation_id, created_at)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
            """);

            // Tự động bổ sung cột nếu bảng đã tồn tại từ bản trước
            ensureColumnExists(conn, "users", "preferred_lang", "VARCHAR(10) NOT NULL DEFAULT 'vi'");
            ensureColumnExists(conn, "messages", "source_lang", "VARCHAR(10) NULL");

            connected = true;
            lastError = null;
        } catch (SQLException e) {
            connected = false;
            lastError = e.getMessage();
            throw e;
        }
    }

    private static void ensureColumnExists(Connection conn, String table, String column, String definition)
            throws SQLException {
        String checkSql = "SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS "
                + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?";
        try (PreparedStatement ps = conn.prepareStatement(checkSql)) {
            ps.setString(1, table);
            ps.setString(2, column);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && rs.getInt(1) == 0) {
                    try (Statement st = conn.createStatement()) {
                        st.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
                    }
                }
            }
        }
    }

    // ── Người dùng (Đăng ký & Đăng nhập) ─────────────────────────────────────

    public AuthResult registerUser(String username, String password) {
        if (!connected) return AuthResult.fail("DB_DISCONNECTED");
        String salt = generateSalt();
        String hash = hashPassword(password, salt);

        String checkSql = "SELECT id FROM users WHERE username = ?";
        String insertSql = "INSERT INTO users (username, password_hash, salt) VALUES (?, ?, ?)";
        try (Connection conn = getConnection()) {
            try (PreparedStatement check = conn.prepareStatement(checkSql)) {
                check.setString(1, username);
                try (ResultSet rs = check.executeQuery()) {
                    if (rs.next()) return AuthResult.fail("USERNAME_EXISTS");
                }
            }
            try (PreparedStatement ps = conn.prepareStatement(insertSql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, username);
                ps.setString(2, hash);
                ps.setString(3, salt);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (keys.next()) {
                        String clientId = "U" + keys.getInt(1);
                        usernameCache.put(clientId, username);
                        return AuthResult.ok(clientId, username);
                    }
                }
            }
        } catch (SQLException e) {
            System.err.println("DB registerUser error: " + e.getMessage());
            return AuthResult.fail("DB_ERROR");
        }
        return AuthResult.fail("DB_ERROR");
    }

    public AuthResult authenticateUser(String username, String password) {
        if (!connected) return AuthResult.fail("DB_DISCONNECTED");
        String sql = "SELECT id, username, password_hash, salt FROM users WHERE username = ?";
        try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return AuthResult.fail("USER_NOT_FOUND");
                }
                int id = rs.getInt("id");
                String dbUser = rs.getString("username");
                String expectedHash = rs.getString("password_hash");
                String salt = rs.getString("salt");
                String actualHash = hashPassword(password, salt);
                if (!MessageDigest.isEqual(
                        expectedHash.getBytes(StandardCharsets.UTF_8),
                        actualHash.getBytes(StandardCharsets.UTF_8))) {
                    return AuthResult.fail("WRONG_PASSWORD");
                }

                try (PreparedStatement upd = conn.prepareStatement(
                        "UPDATE users SET last_login = CURRENT_TIMESTAMP WHERE id = ?")) {
                    upd.setInt(1, id);
                    upd.executeUpdate();
                }

                String clientId = "U" + id;
                usernameCache.put(clientId, dbUser);
                return AuthResult.ok(clientId, dbUser);
            }
        } catch (SQLException e) {
            System.err.println("DB authenticateUser error: " + e.getMessage());
            return AuthResult.fail("DB_ERROR");
        }
    }

    public String getUsernameByClientId(String clientId) {
        if (clientId == null) return null;
        String cached = usernameCache.get(clientId);
        if (cached != null) return cached;
        if (!connected || !clientId.startsWith("U")) return null;
        try {
            int id = Integer.parseInt(clientId.substring(1));
            String sql = "SELECT username FROM users WHERE id = ?";
            try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        String name = rs.getString("username");
                        usernameCache.put(clientId, name);
                        return name;
                    }
                }
            }
        } catch (NumberFormatException | SQLException ignored) {
        }
        return null;
    }

    public void updateUserLanguage(String clientId, String langCode) {
        if (!connected || clientId == null || !clientId.startsWith("U") || langCode == null) return;
        try {
            int id = Integer.parseInt(clientId.substring(1));
            String sql = "UPDATE users SET preferred_lang = ? WHERE id = ?";
            try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, langCode);
                ps.setInt(2, id);
                ps.executeUpdate();
            }
        } catch (NumberFormatException | SQLException e) {
            System.err.println("DB updateUserLanguage error: " + e.getMessage());
        }
    }

    public String getUserLanguage(String clientId) {
        if (!connected || clientId == null || !clientId.startsWith("U")) return "vi";
        try {
            int id = Integer.parseInt(clientId.substring(1));
            String sql = "SELECT preferred_lang FROM users WHERE id = ?";
            try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        String lang = rs.getString("preferred_lang");
                        if (lang != null && !lang.isBlank()) return lang;
                    }
                }
            }
        } catch (NumberFormatException | SQLException ignored) {
        }
        return "vi";
    }

    // ── Nhóm chat & Thành viên ───────────────────────────────────────────────

    public void saveNewGroup(GroupInfo group) {
        if (!connected) return;
        String groupSql = "INSERT INTO chat_groups (group_id, name, leader_id) VALUES (?, ?, ?)";
        String memberSql = "INSERT INTO group_members (group_id, client_id, join_order) VALUES (?, ?, ?)";
        try (Connection conn = getConnection()) {
            try (PreparedStatement ps = conn.prepareStatement(groupSql)) {
                ps.setString(1, group.getGroupId());
                ps.setString(2, group.getName());
                ps.setString(3, group.getLeaderId());
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(memberSql)) {
                ps.setString(1, group.getGroupId());
                ps.setString(2, group.getLeaderId());
                ps.setInt(3, 1);
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            System.err.println("DB saveNewGroup error: " + e.getMessage());
        }
    }

    public void addGroupMember(String groupId, String clientId) {
        if (!connected) return;
        String nextOrderSql = "SELECT COALESCE(MAX(join_order), 0) + 1 FROM group_members WHERE group_id = ?";
        String insertSql = "INSERT IGNORE INTO group_members (group_id, client_id, join_order) VALUES (?, ?, ?)";
        try (Connection conn = getConnection()) {
            int order = 1;
            try (PreparedStatement q = conn.prepareStatement(nextOrderSql)) {
                q.setString(1, groupId);
                try (ResultSet rs = q.executeQuery()) {
                    if (rs.next()) order = rs.getInt(1);
                }
            }
            try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
                ps.setString(1, groupId);
                ps.setString(2, clientId);
                ps.setInt(3, order);
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            System.err.println("DB addGroupMember error: " + e.getMessage());
        }
    }

    public void removeGroupMember(String groupId, String clientId) {
        if (!connected) return;
        String sql = "DELETE FROM group_members WHERE group_id = ? AND client_id = ?";
        try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, groupId);
            ps.setString(2, clientId);
            ps.executeUpdate();
        } catch (SQLException e) {
            System.err.println("DB removeGroupMember error: " + e.getMessage());
        }
    }

    public void updateGroupLeader(String groupId, String newLeaderId) {
        if (!connected) return;
        String sql = "UPDATE chat_groups SET leader_id = ? WHERE group_id = ?";
        try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, newLeaderId);
            ps.setString(2, groupId);
            ps.executeUpdate();
        } catch (SQLException e) {
            System.err.println("DB updateGroupLeader error: " + e.getMessage());
        }
    }

    public void deleteGroup(String groupId) {
        if (!connected) return;
        String sql = "DELETE FROM chat_groups WHERE group_id = ?";
        try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, groupId);
            ps.executeUpdate();
        } catch (SQLException e) {
            System.err.println("DB deleteGroup error: " + e.getMessage());
        }
    }

    public List<GroupInfo> loadAllGroups() {
        List<GroupInfo> result = new ArrayList<>();
        if (!connected) return result;
        String groupSql = "SELECT group_id, name, leader_id FROM chat_groups";
        String memberSql = "SELECT client_id FROM group_members WHERE group_id = ? ORDER BY join_order ASC";
        try (Connection conn = getConnection();
             PreparedStatement gp = conn.prepareStatement(groupSql);
             ResultSet grs = gp.executeQuery()) {
            while (grs.next()) {
                String groupId = grs.getString("group_id");
                String name = grs.getString("name");
                String leaderId = grs.getString("leader_id");

                List<String> members = new ArrayList<>();
                try (PreparedStatement mp = conn.prepareStatement(memberSql)) {
                    mp.setString(1, groupId);
                    try (ResultSet mrs = mp.executeQuery()) {
                        while (mrs.next()) {
                            members.add(mrs.getString("client_id"));
                        }
                    }
                }
                if (members.isEmpty()) continue;

                GroupInfo info = new GroupInfo(groupId, name, members.get(0));
                for (int i = 1; i < members.size(); i++) {
                    info.addMember(members.get(i));
                }
                info.setLeaderId(leaderId);
                result.add(info);
            }
        } catch (SQLException e) {
            System.err.println("DB loadAllGroups error: " + e.getMessage());
        }
        return result;
    }

    // ── File & Tin nhắn thoại ────────────────────────────────────────────────

    public long saveFile(String conversationId, String senderId, String senderName,
                         String fileName, byte[] data) {
        if (!connected) return -1;
        String fileType = fileName.toLowerCase().endsWith(".wav") ? "AUDIO" : "FILE";
        String storagePath = saveFileBackupToDisk(fileName, data);

        String sql = "INSERT INTO chat_files "
                + "(conversation_id, sender_id, sender_name, file_name, file_type, file_size, file_data, storage_path) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection conn = getConnection()) {
            try {
                return insertFileRow(conn, sql, conversationId, senderId, senderName,
                        fileName, fileType, data.length, data, storagePath);
            } catch (SQLException ex) {
                // Nếu MySQL/MariaDB cấu hình max_allowed_packet nhỏ hơn file, lưu metadata + path trên đĩa
                return insertFileRow(conn, sql, conversationId, senderId, senderName,
                        fileName, fileType, data.length, null, storagePath);
            }
        } catch (SQLException e) {
            System.err.println("DB saveFile error: " + e.getMessage());
            return -1;
        }
    }

    private long insertFileRow(Connection conn, String sql, String conversationId,
                               String senderId, String senderName, String fileName,
                               String fileType, long fileSize, byte[] data, String storagePath) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, conversationId);
            ps.setString(2, senderId);
            ps.setString(3, senderName);
            ps.setString(4, fileName);
            ps.setString(5, fileType);
            ps.setLong(6, fileSize);
            if (data != null) {
                ps.setBytes(7, data);
            } else {
                ps.setNull(7, Types.LONGVARBINARY);
            }
            ps.setString(8, storagePath);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) return rs.getLong(1);
            }
        }
        return -1;
    }

    private String saveFileBackupToDisk(String fileName, byte[] data) {
        try {
            Path dir = Paths.get(UPLOADS_DIR);
            Files.createDirectories(dir);
            String safeName = fileName.replaceAll("[^a-zA-Z0-9._-]", "_");
            Path outPath = dir.resolve(System.currentTimeMillis() + "_" + safeName);
            Files.write(outPath, data);
            return outPath.toString();
        } catch (IOException e) {
            return null;
        }
    }

    public FileRecord loadFile(long fileId) {
        if (!connected) return null;
        String sql = "SELECT file_name, file_data, storage_path FROM chat_files WHERE id = ?";
        try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, fileId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String fileName = rs.getString("file_name");
                    byte[] data = rs.getBytes("file_data");
                    if (data == null) {
                        String path = rs.getString("storage_path");
                        if (path != null) {
                            Path p = Paths.get(path);
                            if (Files.exists(p)) data = Files.readAllBytes(p);
                        }
                    }
                    if (data != null) return new FileRecord(fileName, data);
                }
            }
        } catch (SQLException | IOException e) {
            System.err.println("DB loadFile error: " + e.getMessage());
        }
        return null;
    }

    // ── Lịch sử tin nhắn ─────────────────────────────────────────────────────

    public void saveMessage(String conversationId, String chatType, String senderId,
                            String senderName, String senderIp, String sourceLang, String targetId,
                            String content, Long fileId) {
        if (!connected) return;
        String sql = "INSERT INTO messages "
                + "(conversation_id, chat_type, sender_id, sender_name, sender_ip, source_lang, target_id, content, file_id) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, conversationId);
            ps.setString(2, chatType);
            ps.setString(3, senderId);
            ps.setString(4, senderName);
            ps.setString(5, senderIp);
            ps.setString(6, sourceLang);
            ps.setString(7, targetId);
            ps.setString(8, content);
            if (fileId != null && fileId > 0) {
                ps.setLong(9, fileId);
            } else {
                ps.setNull(9, Types.BIGINT);
            }
            ps.executeUpdate();
        } catch (SQLException e) {
            System.err.println("DB saveMessage error: " + e.getMessage());
        }
    }

    public List<HistoryEntry> loadHistory(String conversationId, int limit) {
        List<HistoryEntry> list = new ArrayList<>();
        if (!connected) return list;

        String sql = "SELECT m.chat_type, m.sender_id, m.sender_name, m.sender_ip, m.source_lang, m.content, "
                + "m.file_id, f.file_name, m.created_at "
                + "FROM messages m "
                + "LEFT JOIN chat_files f ON m.file_id = f.id "
                + "WHERE m.conversation_id = ? "
                + "ORDER BY m.id DESC LIMIT ?";
        SimpleDateFormat sdf = new SimpleDateFormat("HH:mm dd/MM");
        try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, conversationId);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long fid = rs.getLong("file_id");
                    if (rs.wasNull()) fid = 0;
                    Timestamp ts = rs.getTimestamp("created_at");
                    String timeStr = ts != null ? sdf.format(ts) : "";
                    list.add(new HistoryEntry(
                            rs.getString("chat_type"),
                            rs.getString("sender_id"),
                            rs.getString("sender_name"),
                            rs.getString("sender_ip"),
                            rs.getString("source_lang"),
                            rs.getString("content"),
                            fid,
                            rs.getString("file_name"),
                            timeStr
                    ));
                }
            }
        } catch (SQLException e) {
            System.err.println("DB loadHistory error: " + e.getMessage());
        }
        Collections.reverse(list);
        return list;
    }

    /** Trả về danh sách đối tác từng chat riêng với myClientId (partnerId -> partnerName). */
    public Map<String, String> loadPmPartners(String myClientId) {
        Map<String, String> partners = new LinkedHashMap<>();
        if (!connected) return partners;
        String sql = "SELECT DISTINCT CASE WHEN sender_id = ? THEN target_id ELSE sender_id END AS partner_id "
                + "FROM messages WHERE chat_type = 'PRIVATE' AND (sender_id = ? OR target_id = ?)";
        try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, myClientId);
            ps.setString(2, myClientId);
            ps.setString(3, myClientId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String pid = rs.getString("partner_id");
                    if (pid != null && !pid.isEmpty()) {
                        String pname = getUsernameByClientId(pid);
                        partners.put(pid, pname != null ? pname : pid);
                    }
                }
            }
        } catch (SQLException e) {
            System.err.println("DB loadPmPartners error: " + e.getMessage());
        }
        return partners;
    }

    /** Tạo conversationId chuẩn hoá (không phụ thuộc thứ tự A->B hay B->A) cho chat riêng. */
    public static String canonicalPmConvId(String id1, String id2) {
        if (id1.compareTo(id2) <= 0) {
            return "PM:" + id1 + ":" + id2;
        }
        return "PM:" + id2 + ":" + id1;
    }

    // ── Password Hashing (SHA-256 + random salt) ─────────────────────────────

    private String generateSalt() {
        byte[] bytes = new byte[16];
        secureRandom.nextBytes(bytes);
        return toHex(bytes);
    }

    private String hashPassword(String password, String salt) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(salt.getBytes(StandardCharsets.UTF_8));
            byte[] hashed = md.digest(password.getBytes(StandardCharsets.UTF_8));
            return toHex(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
