package common;

/** Hằng số các tiền tố lệnh của giao thức chat (mô tả từng lệnh ở tài liệu mục 3.3). */
public class Protocol {

    // Client -> Server
    public static final String REGISTER = "REGISTER";           // REGISTER:<username>:<password>
    public static final String LOGIN = "LOGIN";                 // LOGIN:<username>:<password>
    public static final String SET_LANG = "SET_LANG";           // SET_LANG:<langCode> (vi|en|ja|zh)
    public static final String MSG = "MSG";
    public static final String GROUP_MSG = "GROUP_MSG";
    public static final String CREATE_GROUP = "CREATE_GROUP";
    public static final String ADD_MEMBER = "ADD_MEMBER";
    public static final String KICK_MEMBER = "KICK_MEMBER";
    public static final String LEAVE_GROUP = "LEAVE_GROUP";
    public static final String FILE = "FILE";
    public static final String GROUP_FILE = "GROUP_FILE";
    public static final String PRIVATE_MSG = "PRIVATE_MSG";     // PRIVATE_MSG:<targetClientId>:<nội dung>
    public static final String PRIVATE_FILE = "PRIVATE_FILE";   // PRIVATE_FILE:<targetClientId>:<filename>

    // Server -> Client
    public static final String REGISTER_OK = "REGISTER_OK";     // REGISTER_OK:<username>
    public static final String LOGIN_OK = "LOGIN_OK";
    public static final String GROUP_CREATED = "GROUP_CREATED";
    public static final String GROUP_UPDATED = "GROUP_UPDATED";
    public static final String GROUP_NOTICE = "GROUP_NOTICE";   // thông báo hệ thống trong nhóm
    public static final String REMOVED_FROM_GROUP = "REMOVED_FROM_GROUP";
    public static final String DISSOLVE_GROUP = "DISSOLVE_GROUP";
    public static final String SYSTEM_MSG = "SYSTEM_MSG";
    public static final String KICK_CLIENT = "KICK_CLIENT";
    public static final String PM_CONTACTS = "PM_CONTACTS";     // PM_CONTACTS:<id1>=<name1>,<id2>=<name2>
    public static final String ERROR = "ERROR";

    // Client -> Server (history & file download)
    public static final String HISTORY_REQ = "HISTORY_REQ";             // HISTORY_REQ:<conversationId>
    public static final String FILE_DOWNLOAD_REQ = "FILE_DOWNLOAD_REQ"; // FILE_DOWNLOAD_REQ:<fileId>

    // Server -> Client (history & file download)
    public static final String HISTORY_RESP = "HISTORY_RESP";           // HISTORY_RESP:<conversationId>:<encoded>
    public static final String FILE_DOWNLOAD_RESP = "FILE_DOWNLOAD_RESP"; // FILE_DOWNLOAD_RESP:<fileId>:<filename> (+ binary)

    private static final String SEPARATOR = ":";

    public static final String ONLINE_LIST = "ONLINE_LIST";

    private Protocol() {
    }

    /** Ghép các phần thành 1 chuỗi lệnh, nối bằng dấu ':'. */
    public static String build(String... parts) {
        return String.join(SEPARATOR, parts);
    }

    /** Tách tối đa {@code limit} phần, để phần cuối (nội dung tự do, có thể chứa ':') không bị cắt sai (mục 7.2). */
    public static String[] parse(String raw, int limit) {
        return raw.split(SEPARATOR, limit);
    }
}
