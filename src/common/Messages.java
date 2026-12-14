package common;

import java.util.HashMap;
import java.util.Map;

/**
 * Hệ thống đa ngôn ngữ (i18n) cho ứng dụng Chat.
 * Hỗ trợ: Tiếng Việt (vi), English (en), 日本語 (ja), 中文 (zh)
 */
public class Messages {

    public enum Language {
        VI("Tiếng Việt", "vi"),
        EN("English",    "en"),
        JA("日本語",      "ja"),
        ZH("中文",        "zh");

        public final String displayName;
        public final String code;

        Language(String displayName, String code) {
            this.displayName = displayName;
            this.code = code;
        }

        @Override
        public String toString() { return displayName; }
    }

    // ── Singleton ──────────────────────────────────────────────────────────────

    private static volatile Messages instance;
    private Language currentLanguage = Language.VI;

    private Messages() {}

    public static Messages get() {
        if (instance == null) {
            synchronized (Messages.class) {
                if (instance == null) instance = new Messages();
            }
        }
        return instance;
    }

    // ── Getters / setters ──────────────────────────────────────────────────────

    public Language getLanguage() { return currentLanguage; }

    public void setLanguage(Language lang) { this.currentLanguage = lang; }

    // ── Key lookup ─────────────────────────────────────────────────────────────

    public String t(String key) {
        Map<String, String> table = TABLES.get(currentLanguage);
        if (table == null) return key;
        return table.getOrDefault(key, key);
    }

    /** Convenience: format with args using String.format */
    public String t(String key, Object... args) {
        return String.format(t(key), args);
    }

    // ── Translation tables ─────────────────────────────────────────────────────

    private static final Map<Language, Map<String, String>> TABLES = new HashMap<>();

    static {
        TABLES.put(Language.VI, vi());
        TABLES.put(Language.EN, en());
        TABLES.put(Language.JA, ja());
        TABLES.put(Language.ZH, zh());
    }

    // ─────────────────────────────── TIẾNG VIỆT ───────────────────────────────
    private static Map<String, String> vi() {
        Map<String, String> m = new HashMap<>();

        // === CLIENT GUI ===
        // Connect bar
        m.put("host",              "Host:");
        m.put("port",              "Port:");
        m.put("name",              "Tên:");
        m.put("connect",           "Kết nối");
        m.put("language",          "Ngôn ngữ:");
        m.put("client_title",      "Chat Client");
        m.put("client_title_user", "Chat Client — %s");

        // Left panel
        m.put("not_connected",     "Chưa kết nối");
        m.put("create_group",      "+ Tạo nhóm");
        m.put("conversations",     "Hội thoại");

        // Chat area
        m.put("not_connected_hint","Chưa kết nối — hãy kết nối để bắt đầu trò chuyện");
        m.put("send",              "Gửi");
        m.put("send_file",         "Gửi File");

        // Right panel (member)
        m.put("members",           "Thành viên");
        m.put("members_count",     "Thành viên (%d người)");
        m.put("online",            "Đang online");
        m.put("online_count",      "Đang online (%d người)");
        m.put("add_member",        "Thêm thành viên");
        m.put("kick_member",       "Kích khỏi nhóm");
        m.put("leave_group",       "Rời nhóm");

        // Status / messages
        m.put("invalid_port",      "Port không hợp lệ");
        m.put("enter_name",        "Vui lòng nhập tên hiển thị");
        m.put("invalid_name",      "Tên không được chứa các ký tự , = :");
        m.put("cannot_connect",    "Không kết nối được tới server: %s");
        m.put("disconnected",      "Mất kết nối tới server");
        m.put("logged_in",         "Đã đăng nhập, clientId của bạn = %s");
        m.put("group_created",     "Đã tạo nhóm %s");
        m.put("removed_from_group","Bạn không còn ở trong nhóm %s");
        m.put("group_dissolved",   "Nhóm %s đã bị giải tán");
        m.put("system_prefix",     "[Hệ thống] ");
        m.put("kicked_by_admin",   "Bạn đã bị quản trị viên ngắt kết nối khỏi server");
        m.put("pm_received",       "Tin nhắn riêng từ %s [%s]");
        m.put("error_prefix",      "[Lỗi] ");

        // Dialogs
        m.put("group_name_prompt", "Tên nhóm:");
        m.put("no_users_to_add",   "Không có người dùng nào khác đang online để thêm vào nhóm.");
        m.put("notice",            "Thông báo");
        m.put("choose_user",       "Chọn người dùng để thêm vào nhóm:");
        m.put("add_member_title",  "Thêm thành viên");
        m.put("file_too_large",    "File quá lớn (tối đa 10MB)");
        m.put("error",             "Lỗi");
        m.put("file_save_ok",      "Đã lưu file thành công!");
        m.put("file_save_error",   "Lỗi lưu file: %s");
        m.put("file_read_error",   "Lỗi đọc file: %s");
        m.put("save",              "Lưu");
        m.put("file_sent",         "Đã gửi file: %s");

        // Tags
        m.put("you_tag",           " (bạn)");
        m.put("leader_tag",        " (trưởng nhóm)");
        m.put("general_chat",      "Chat chung");
        m.put("me_label",          "Bạn");

        // === SERVER GUI ===
        m.put("server_title",      "Chat Server");
        m.put("start",             "Bắt đầu");
        m.put("stop",              "Dừng");
        m.put("control",           "Điều khiển");
        m.put("clients_panel",     "Client đang kết nối (double-click để kick)");
        m.put("clients_panel_count","Client đang kết nối (%d) — double-click để kick");
        m.put("system_msg_panel",  "Thông báo hệ thống");
        m.put("send_btn",          "Gửi");
        m.put("activity_log",      "Nhật ký hoạt động");
        m.put("groups_panel",      "Nhóm trên server");
        m.put("groups_panel_count","Nhóm trên server (%d nhóm)");
        m.put("group_members",     "Thành viên nhóm đã chọn");
        m.put("group_members_count","Thành viên nhóm đã chọn (%d người)");
        m.put("dissolve",          "Giải tán nhóm");
        m.put("server_not_running","Server chưa chạy");
        m.put("server_started",    "Server đã bắt đầu ở port %d");
        m.put("server_stopped",    "Server đã dừng");
        m.put("server_running",    "Đang chạy — port %d");
        m.put("port_invalid",      "Port không hợp lệ");
        m.put("port_open_fail",    "Không thể mở port %d: %s");
        m.put("port_fail_status",  "Không thể mở port %d");
        m.put("sys_msg_log",       "[Thông báo hệ thống] %s");
        m.put("kicked_log",        "Đã kick client %s khỏi server");
        m.put("dissolved_log",     "Đã giải tán nhóm %s");
        m.put("dissolve_fail",     "Không thể giải tán nhóm %s: %s");
        m.put("leader_label",      "Trưởng: %s");

        // Log classifier keywords (used for log coloring)
        m.put("log_kw_error",      "lỗi,không thể,không hợp lệ");
        m.put("log_kw_kick",       "kick,ngắt kết nối");
        m.put("log_kw_group",      "nhóm");
        m.put("log_kw_system",     "thông báo hệ thống");
        m.put("log_kw_stop",       "dừng");
        m.put("log_kw_connect",    "kết nối,bắt đầu");

        // === NEW FEATURES ===
        // UDP Discovery
        m.put("discover_server",   "🔍 Tìm Server");
        m.put("change_server",     "🔄 Đổi server");
        m.put("discovering",       "Đang tìm kiếm server...");
        m.put("discover_title",    "Tìm Server UDP");
        m.put("discover_none",     "Không tìm thấy server nào trong mạng LAN.");
        m.put("discover_select",   "Chọn server để kết nối:");
        m.put("discover_connect",  "Kết nối");

        // Audio
        m.put("mic_start",         "🎤");
        m.put("mic_stop",          "🔴");
        m.put("mic_tooltip_start", "Ghi âm tin nhắn thoại");
        m.put("mic_tooltip_stop",  "Dừng và gửi");
        m.put("play_voice",        "▶ Phát");
        m.put("mic_unavailable",   "Không thể sử dụng microphone: %s");
        m.put("audio_error",       "Lỗi phát âm thanh: %s");
        m.put("voice_msg_label",   "🎤 ");

        // Chat history
        m.put("history_prefix",    "(lịch sử) ");

        // Database & Auth
        m.put("password",          "Mật khẩu:");
        m.put("login",             "Đăng nhập");
        m.put("logout",            "Đăng xuất");
        m.put("logged_out",        "Đã đăng xuất");
        m.put("register",          "Đăng ký");
        m.put("enter_password",    "Vui lòng nhập mật khẩu");
        m.put("register_success",  "Đăng ký tài khoản '%s' thành công! Hãy bấm Đăng nhập.");
        m.put("offline_tag",       " (offline)");
        m.put("db_connected",      "🟢 MySQL: Đã kết nối");
        m.put("db_disconnected",   "🔴 MySQL: Chưa kết nối");
        m.put("db_config_btn",     "⚙ Cấu hình DB");
        m.put("db_error_dialog",   "Không thể kết nối MySQL:\n%s\n\nHãy đảm bảo MySQL đang chạy (XAMPP/MySQL Server) và kiểm tra cấu hình DB.");
        m.put("loading_file",      "Đang tải file từ database...");

        // Server notices & multicast (i18n trên phía Client)
        m.put("user_joined",       "%s đã tham gia");
        m.put("user_left",         "%s đã rời khỏi");
        m.put("server_stopping",   "Server sắp ngừng hoạt động");
        m.put("mc_join",           "[THAM GIA] %s đã kết nối");
        m.put("mc_leave",          "[RỜI ĐI] %s đã ngắt kết nối");
        m.put("mc_stop",           "[SERVER] Server đang dừng");
        m.put("group_added",       "%s đã được %s thêm vào nhóm");
        m.put("group_kicked",      "%s đã bị %s kích khỏi nhóm");
        m.put("group_left",        "%s đã rời nhóm");
        m.put("group_new_leader",  "%s là trưởng nhóm mới");

        // Server stats bar
        m.put("stats_clients_online", "🟢  %d client đang kết nối");
        m.put("stats_clients_zero",   "⚫  0 client kết nối");
        m.put("stats_groups_count",   "🔵  %d nhóm");
        m.put("stats_groups_zero",    "⚫  0 nhóm");

        // Server error codes
        m.put("err_USERNAME_EXISTS",  "Tên đăng nhập đã tồn tại");
        m.put("err_USER_NOT_FOUND",   "Tài khoản chưa tồn tại (hãy bấm Đăng ký)");
        m.put("err_WRONG_PASSWORD",   "Sai mật khẩu");
        m.put("err_ALREADY_ONLINE",   "Tài khoản này đang đăng nhập ở nơi khác");
        m.put("err_BAD_CREDENTIALS",  "Tên đăng nhập và mật khẩu không được để trống");
        m.put("err_NOT_LEADER",       "Chỉ trưởng nhóm mới có quyền kích thành viên");
        m.put("err_CANNOT_KICK_SELF", "Không thể tự kích chính mình");
        m.put("err_ALREADY_MEMBER",   "Người dùng đã ở trong nhóm");
        m.put("err_CLIENT_NOT_FOUND", "Không tìm thấy người dùng");
        m.put("err_TARGET_NOT_FOUND", "Không tìm thấy người nhận");
        m.put("err_GROUP_NOT_FOUND",  "Không tìm thấy nhóm");
        m.put("err_NOT_A_MEMBER",     "Bạn không phải thành viên nhóm này");
        m.put("err_FILE_TOO_LARGE",   "File quá lớn (tối đa 10MB)");
        m.put("err_FILE_NOT_FOUND",   "Không tìm thấy file trong database");

        // Inline message translation
        m.put("translate_tooltip",      "Dịch sang %s");
        m.put("translate_hide_tooltip", "Ẩn bản dịch");
        m.put("translate_error",        "Không thể dịch tin nhắn: %s");
        m.put("translating",            "Đang dịch...");

        return m;
    }

    // ─────────────────────────────── ENGLISH ──────────────────────────────────
    private static Map<String, String> en() {
        Map<String, String> m = new HashMap<>();

        // === CLIENT GUI ===
        m.put("host",              "Host:");
        m.put("port",              "Port:");
        m.put("name",              "Name:");
        m.put("connect",           "Connect");
        m.put("language",          "Language:");
        m.put("client_title",      "Chat Client");
        m.put("client_title_user", "Chat Client — %s");

        m.put("not_connected",     "Not connected");
        m.put("create_group",      "+ Create group");
        m.put("conversations",     "Conversations");

        m.put("not_connected_hint","Not connected — please connect to start chatting");
        m.put("send",              "Send");
        m.put("send_file",         "Send File");

        m.put("members",           "Members");
        m.put("members_count",     "Members (%d)");
        m.put("online",            "Online");
        m.put("online_count",      "Online (%d)");
        m.put("add_member",        "Add member");
        m.put("kick_member",       "Kick from group");
        m.put("leave_group",       "Leave group");

        m.put("invalid_port",      "Invalid port");
        m.put("enter_name",        "Please enter a display name");
        m.put("invalid_name",      "Name must not contain , = : characters");
        m.put("cannot_connect",    "Cannot connect to server: %s");
        m.put("disconnected",      "Lost connection to server");
        m.put("logged_in",         "Logged in, your clientId = %s");
        m.put("group_created",     "Group %s created");
        m.put("removed_from_group","You are no longer in group %s");
        m.put("group_dissolved",   "Group %s has been dissolved");
        m.put("system_prefix",     "[System] ");
        m.put("kicked_by_admin",   "You have been disconnected by the administrator");
        m.put("pm_received",       "Private message from %s [%s]");
        m.put("error_prefix",      "[Error] ");

        m.put("group_name_prompt", "Group name:");
        m.put("no_users_to_add",   "No other online users available to add to the group.");
        m.put("notice",            "Notice");
        m.put("choose_user",       "Select a user to add to the group:");
        m.put("add_member_title",  "Add member");
        m.put("file_too_large",    "File is too large (max 10 MB)");
        m.put("error",             "Error");
        m.put("file_save_ok",      "File saved successfully!");
        m.put("file_save_error",   "Error saving file: %s");
        m.put("file_read_error",   "Error reading file: %s");
        m.put("save",              "Save");
        m.put("file_sent",         "Sent file: %s");

        m.put("you_tag",           " (you)");
        m.put("leader_tag",        " (leader)");
        m.put("general_chat",      "General chat");
        m.put("me_label",          "You");

        // === SERVER GUI ===
        m.put("server_title",      "Chat Server");
        m.put("start",             "Start");
        m.put("stop",              "Stop");
        m.put("control",           "Control");
        m.put("clients_panel",     "Connected clients (double-click to kick)");
        m.put("clients_panel_count","Connected clients (%d) — double-click to kick");
        m.put("system_msg_panel",  "System message");
        m.put("send_btn",          "Send");
        m.put("activity_log",      "Activity log");
        m.put("groups_panel",      "Groups on server");
        m.put("groups_panel_count","Groups on server (%d)");
        m.put("group_members",     "Members of selected group");
        m.put("group_members_count","Members of selected group (%d)");
        m.put("dissolve",          "Dissolve group");
        m.put("server_not_running","Server is not running");
        m.put("server_started",    "Server started on port %d");
        m.put("server_stopped",    "Server stopped");
        m.put("server_running",    "Running — port %d");
        m.put("port_invalid",      "Invalid port");
        m.put("port_open_fail",    "Cannot open port %d: %s");
        m.put("port_fail_status",  "Cannot open port %d");
        m.put("sys_msg_log",       "[System message] %s");
        m.put("kicked_log",        "Kicked client %s from server");
        m.put("dissolved_log",     "Dissolved group %s");
        m.put("dissolve_fail",     "Cannot dissolve group %s: %s");
        m.put("leader_label",      "Leader: %s");

        m.put("log_kw_error",      "error,cannot,invalid");
        m.put("log_kw_kick",       "kick,disconnect");
        m.put("log_kw_group",      "group");
        m.put("log_kw_system",     "system message");
        m.put("log_kw_stop",       "stopped");
        m.put("log_kw_connect",    "connect,started");

        // === NEW FEATURES ===
        m.put("discover_server",   "🔍 Find Server");
        m.put("change_server",     "🔄 Change Server");
        m.put("discovering",       "Searching for servers...");
        m.put("discover_title",    "UDP Server Discovery");
        m.put("discover_none",     "No servers found on the LAN.");
        m.put("discover_select",   "Select a server to connect:");
        m.put("discover_connect",  "Connect");

        m.put("mic_start",         "🎤");
        m.put("mic_stop",          "🔴");
        m.put("mic_tooltip_start", "Record voice message");
        m.put("mic_tooltip_stop",  "Stop and send");
        m.put("play_voice",        "▶ Play");
        m.put("mic_unavailable",   "Microphone unavailable: %s");
        m.put("audio_error",       "Audio playback error: %s");
        m.put("voice_msg_label",   "🎤 ");

        m.put("history_prefix",    "(history) ");

        // Database & Auth
        m.put("password",          "Password:");
        m.put("login",             "Login");
        m.put("logout",            "Logout");
        m.put("logged_out",        "Logged out");
        m.put("register",          "Register");
        m.put("enter_password",    "Please enter password");
        m.put("register_success",  "Account '%s' registered! Click Login to sign in.");
        m.put("offline_tag",       " (offline)");
        m.put("db_connected",      "🟢 MySQL: Connected");
        m.put("db_disconnected",   "🔴 MySQL: Disconnected");
        m.put("db_config_btn",     "⚙ DB Config");
        m.put("db_error_dialog",   "Cannot connect to MySQL:\n%s\n\nPlease make sure MySQL is running (XAMPP/MySQL Server) and check DB settings.");
        m.put("loading_file",      "Loading file from database...");

        // Server notices & multicast (translated on Client)
        m.put("user_joined",       "%s joined");
        m.put("user_left",         "%s left");
        m.put("server_stopping",   "Server is shutting down");
        m.put("mc_join",           "[JOIN] %s joined");
        m.put("mc_leave",          "[LEAVE] %s left");
        m.put("mc_stop",           "[SERVER] Server is stopping");
        m.put("group_added",       "%s was added to the group by %s");
        m.put("group_kicked",      "%s was kicked from the group by %s");
        m.put("group_left",        "%s left the group");
        m.put("group_new_leader",  "%s is now the group leader");

        // Server stats bar
        m.put("stats_clients_online", "🟢  %d clients connected");
        m.put("stats_clients_zero",   "⚫  0 clients connected");
        m.put("stats_groups_count",   "🔵  %d groups");
        m.put("stats_groups_zero",    "⚫  0 groups");

        // Server error codes
        m.put("err_USERNAME_EXISTS",  "Username already exists");
        m.put("err_USER_NOT_FOUND",   "Account not found (please Register first)");
        m.put("err_WRONG_PASSWORD",   "Incorrect password");
        m.put("err_ALREADY_ONLINE",   "This account is already logged in elsewhere");
        m.put("err_BAD_CREDENTIALS",  "Username and password cannot be empty");
        m.put("err_NOT_LEADER",       "Only the group leader can kick members");
        m.put("err_CANNOT_KICK_SELF", "Cannot kick yourself");
        m.put("err_ALREADY_MEMBER",   "User is already a member");
        m.put("err_CLIENT_NOT_FOUND", "User not found");
        m.put("err_TARGET_NOT_FOUND", "Recipient not found");
        m.put("err_GROUP_NOT_FOUND",  "Group not found");
        m.put("err_NOT_A_MEMBER",     "You are not a member of this group");
        m.put("err_FILE_TOO_LARGE",   "File too large (max 10 MB)");
        m.put("err_FILE_NOT_FOUND",   "File not found in database");

        // Inline message translation
        m.put("translate_tooltip",      "Translate to %s");
        m.put("translate_hide_tooltip", "Hide translation");
        m.put("translate_error",        "Cannot translate message: %s");
        m.put("translating",            "Translating...");

        return m;
    }

    // ─────────────────────────────── 日本語 ───────────────────────────────────
    private static Map<String, String> ja() {
        Map<String, String> m = new HashMap<>();

        // === CLIENT GUI ===
        m.put("host",              "ホスト:");
        m.put("port",              "ポート:");
        m.put("name",              "名前:");
        m.put("connect",           "接続");
        m.put("language",          "言語:");
        m.put("client_title",      "チャットクライアント");
        m.put("client_title_user", "チャットクライアント — %s");

        m.put("not_connected",     "未接続");
        m.put("create_group",      "+ グループ作成");
        m.put("conversations",     "会話");

        m.put("not_connected_hint","未接続 — チャットを始めるには接続してください");
        m.put("send",              "送信");
        m.put("send_file",         "ファイル送信");

        m.put("members",           "メンバー");
        m.put("members_count",     "メンバー (%d人)");
        m.put("online",            "オンライン");
        m.put("online_count",      "オンライン (%d人)");
        m.put("add_member",        "メンバー追加");
        m.put("kick_member",       "グループから除外");
        m.put("leave_group",       "グループを退出");

        m.put("invalid_port",      "ポートが無効です");
        m.put("enter_name",        "表示名を入力してください");
        m.put("invalid_name",      "名前に , = : を含めることはできません");
        m.put("cannot_connect",    "サーバーに接続できません: %s");
        m.put("disconnected",      "サーバーとの接続が切れました");
        m.put("logged_in",         "ログインしました。クライアントID = %s");
        m.put("group_created",     "グループ %s を作成しました");
        m.put("removed_from_group","グループ %s から削除されました");
        m.put("group_dissolved",   "グループ %s が解散されました");
        m.put("system_prefix",     "[システム] ");
        m.put("kicked_by_admin",   "管理者によって切断されました");
        m.put("pm_received",       "%s [%s] からのプライベートメッセージ");
        m.put("error_prefix",      "[エラー] ");

        m.put("group_name_prompt", "グループ名:");
        m.put("no_users_to_add",   "グループに追加できるオンラインユーザーがいません。");
        m.put("notice",            "お知らせ");
        m.put("choose_user",       "グループに追加するユーザーを選択:");
        m.put("add_member_title",  "メンバー追加");
        m.put("file_too_large",    "ファイルが大きすぎます（最大 10MB）");
        m.put("error",             "エラー");
        m.put("file_save_ok",      "ファイルを保存しました！");
        m.put("file_save_error",   "ファイルの保存に失敗しました: %s");
        m.put("file_read_error",   "ファイルの読み込みに失敗しました: %s");
        m.put("save",              "保存");
        m.put("file_sent",         "ファイルを送信: %s");

        m.put("you_tag",           " (あなた)");
        m.put("leader_tag",        " (リーダー)");
        m.put("general_chat",      "グループチャット");
        m.put("me_label",          "自分");

        // === SERVER GUI ===
        m.put("server_title",      "チャットサーバー");
        m.put("start",             "開始");
        m.put("stop",              "停止");
        m.put("control",           "コントロール");
        m.put("clients_panel",     "接続中クライアント (ダブルクリックでキック)");
        m.put("clients_panel_count","接続中クライアント (%d人) — ダブルクリックでキック");
        m.put("system_msg_panel",  "システムメッセージ");
        m.put("send_btn",          "送信");
        m.put("activity_log",      "アクティビティログ");
        m.put("groups_panel",      "サーバー上のグループ");
        m.put("groups_panel_count","サーバー上のグループ (%d)");
        m.put("group_members",     "選択したグループのメンバー");
        m.put("group_members_count","選択したグループのメンバー (%d人)");
        m.put("dissolve",          "グループを解散");
        m.put("server_not_running","サーバーは起動していません");
        m.put("server_started",    "サーバーをポート %d で起動しました");
        m.put("server_stopped",    "サーバーを停止しました");
        m.put("server_running",    "起動中 — ポート %d");
        m.put("port_invalid",      "ポートが無効です");
        m.put("port_open_fail",    "ポート %d を開けません: %s");
        m.put("port_fail_status",  "ポート %d を開けません");
        m.put("sys_msg_log",       "[システムメッセージ] %s");
        m.put("kicked_log",        "クライアント %s をサーバーからキックしました");
        m.put("dissolved_log",     "グループ %s を解散しました");
        m.put("dissolve_fail",     "グループ %s を解散できません: %s");
        m.put("leader_label",      "リーダー: %s");

        m.put("log_kw_error",      "エラー,できません,無効");
        m.put("log_kw_kick",       "キック,切断");
        m.put("log_kw_group",      "グループ");
        m.put("log_kw_system",     "システムメッセージ");
        m.put("log_kw_stop",       "停止");
        m.put("log_kw_connect",    "接続,起動");

        // === NEW FEATURES ===
        m.put("discover_server",   "🔍 サーバー検索");
        m.put("change_server",     "🔄 サーバー変更");
        m.put("discovering",       "サーバーを検索中...");
        m.put("discover_title",    "UDPサーバー検索");
        m.put("discover_none",     "LANにサーバーが見つかりませんでした。");
        m.put("discover_select",   "接続するサーバーを選択:");
        m.put("discover_connect",  "接続");

        m.put("mic_start",         "🎤");
        m.put("mic_stop",          "🔴");
        m.put("mic_tooltip_start", "音声メッセージを録音");
        m.put("mic_tooltip_stop",  "停止して送信");
        m.put("play_voice",        "▶ 再生");
        m.put("mic_unavailable",   "マイクが使用できません: %s");
        m.put("audio_error",       "音声再生エラー: %s");
        m.put("voice_msg_label",   "🎤 ");

        m.put("history_prefix",    "(履歴) ");

        // Database & Auth
        m.put("password",          "パスワード:");
        m.put("login",             "ログイン");
        m.put("logout",            "ログアウト");
        m.put("logged_out",        "ログアウトしました");
        m.put("register",          "登録");
        m.put("enter_password",    "パスワードを入力してください");
        m.put("register_success",  "アカウント '%s' を登録しました！ログインを押してください。");
        m.put("offline_tag",       " (オフライン)");
        m.put("db_connected",      "🟢 MySQL: 接続済み");
        m.put("db_disconnected",   "🔴 MySQL: 未接続");
        m.put("db_config_btn",     "⚙ DB設定");
        m.put("db_error_dialog",   "MySQLに接続できません:\n%s\n\nMySQLが起動しているか確認し、DB設定を見直してください。");
        m.put("loading_file",      "データベースから読み込み中...");

        // Server notices & multicast
        m.put("user_joined",       "%s が参加しました");
        m.put("user_left",         "%s が退出しました");
        m.put("server_stopping",   "サーバーがまもなく停止します");
        m.put("mc_join",           "[参加] %s が接続しました");
        m.put("mc_leave",          "[退出] %s が切断しました");
        m.put("mc_stop",           "[サーバー] サーバーを停止しています");
        m.put("group_added",       "%s が %s によってグループに追加されました");
        m.put("group_kicked",      "%s が %s によってグループから除外されました");
        m.put("group_left",        "%s がグループを退出しました");
        m.put("group_new_leader",  "%s が新しいグループリーダーになりました");

        // Server stats bar
        m.put("stats_clients_online", "🟢  %d クライアント接続中");
        m.put("stats_clients_zero",   "⚫  0 クライアント接続中");
        m.put("stats_groups_count",   "🔵  %d グループ");
        m.put("stats_groups_zero",    "⚫  0 グループ");

        // Server error codes
        m.put("err_USERNAME_EXISTS",  "このユーザー名は既に存在します");
        m.put("err_USER_NOT_FOUND",   "アカウントが存在しません（登録してください）");
        m.put("err_WRONG_PASSWORD",   "パスワードが間違っています");
        m.put("err_ALREADY_ONLINE",   "このアカウントは既に別の場所でログイン中です");
        m.put("err_BAD_CREDENTIALS",  "ユーザー名とパスワードを入力してください");
        m.put("err_NOT_LEADER",       "メンバーを除外できるのはリーダーのみです");
        m.put("err_CANNOT_KICK_SELF", "自分自身を除外することはできません");
        m.put("err_ALREADY_MEMBER",   "ユーザーは既にグループに所属しています");
        m.put("err_CLIENT_NOT_FOUND", "ユーザーが見つかりません");
        m.put("err_TARGET_NOT_FOUND", "送信先が見つかりません");
        m.put("err_GROUP_NOT_FOUND",  "グループが見つかりません");
        m.put("err_NOT_A_MEMBER",     "このグループのメンバーではありません");
        m.put("err_FILE_TOO_LARGE",   "ファイルが大きすぎます（最大 10MB）");
        m.put("err_FILE_NOT_FOUND",   "データベースにファイルが見つかりません");

        // Inline message translation
        m.put("translate_tooltip",      "%s に翻訳");
        m.put("translate_hide_tooltip", "翻訳を隠す");
        m.put("translate_error",        "翻訳できません: %s");
        m.put("translating",            "翻訳中...");

        return m;
    }

    // ─────────────────────────────── 中文 ────────────────────────────────────
    private static Map<String, String> zh() {
        Map<String, String> m = new HashMap<>();

        // === CLIENT GUI ===
        m.put("host",              "主机:");
        m.put("port",              "端口:");
        m.put("name",              "名称:");
        m.put("connect",           "连接");
        m.put("language",          "语言:");
        m.put("client_title",      "聊天客户端");
        m.put("client_title_user", "聊天客户端 — %s");

        m.put("not_connected",     "未连接");
        m.put("create_group",      "+ 创建群组");
        m.put("conversations",     "会话");

        m.put("not_connected_hint","未连接 — 请先连接以开始聊天");
        m.put("send",              "发送");
        m.put("send_file",         "发送文件");

        m.put("members",           "成员");
        m.put("members_count",     "成员（%d人）");
        m.put("online",            "在线");
        m.put("online_count",      "在线（%d人）");
        m.put("add_member",        "添加成员");
        m.put("kick_member",       "踢出群组");
        m.put("leave_group",       "退出群组");

        m.put("invalid_port",      "端口无效");
        m.put("enter_name",        "请输入显示名称");
        m.put("invalid_name",      "名称不能包含 , = : 字符");
        m.put("cannot_connect",    "无法连接到服务器: %s");
        m.put("disconnected",      "与服务器的连接已断开");
        m.put("logged_in",         "已登录，您的客户端ID = %s");
        m.put("group_created",     "群组 %s 已创建");
        m.put("removed_from_group","您已被移出群组 %s");
        m.put("group_dissolved",   "群组 %s 已解散");
        m.put("system_prefix",     "[系统] ");
        m.put("kicked_by_admin",   "您已被管理员断开连接");
        m.put("pm_received",       "来自 %s [%s] 的私信");
        m.put("error_prefix",      "[错误] ");

        m.put("group_name_prompt", "群组名称:");
        m.put("no_users_to_add",   "没有其他在线用户可以添加到群组。");
        m.put("notice",            "通知");
        m.put("choose_user",       "选择要添加到群组的用户:");
        m.put("add_member_title",  "添加成员");
        m.put("file_too_large",    "文件过大（最大 10MB）");
        m.put("error",             "错误");
        m.put("file_save_ok",      "文件保存成功！");
        m.put("file_save_error",   "保存文件出错: %s");
        m.put("file_read_error",   "读取文件出错: %s");
        m.put("save",              "保存");
        m.put("file_sent",         "已发送文件: %s");

        m.put("you_tag",           " (你)");
        m.put("leader_tag",        " (群主)");
        m.put("general_chat",      "公共聊天");
        m.put("me_label",          "我");

        // === SERVER GUI ===
        m.put("server_title",      "聊天服务器");
        m.put("start",             "启动");
        m.put("stop",              "停止");
        m.put("control",           "控制");
        m.put("clients_panel",     "已连接客户端（双击踢出）");
        m.put("clients_panel_count","已连接客户端（%d人）— 双击踢出");
        m.put("system_msg_panel",  "系统消息");
        m.put("send_btn",          "发送");
        m.put("activity_log",      "活动日志");
        m.put("groups_panel",      "服务器上的群组");
        m.put("groups_panel_count","服务器上的群组（%d个）");
        m.put("group_members",     "所选群组的成员");
        m.put("group_members_count","所选群组的成员（%d人）");
        m.put("dissolve",          "解散群组");
        m.put("server_not_running","服务器未运行");
        m.put("server_started",    "服务器已在端口 %d 上启动");
        m.put("server_stopped",    "服务器已停止");
        m.put("server_running",    "运行中 — 端口 %d");
        m.put("port_invalid",      "端口无效");
        m.put("port_open_fail",    "无法打开端口 %d: %s");
        m.put("port_fail_status",  "无法打开端口 %d");
        m.put("sys_msg_log",       "[系统消息] %s");
        m.put("kicked_log",        "已将客户端 %s 踢出服务器");
        m.put("dissolved_log",     "已解散群组 %s");
        m.put("dissolve_fail",     "无法解散群组 %s: %s");
        m.put("leader_label",      "群主: %s");

        m.put("log_kw_error",      "错误,无法,无效");
        m.put("log_kw_kick",       "踢出,断开");
        m.put("log_kw_group",      "群组");
        m.put("log_kw_system",     "系统消息");
        m.put("log_kw_stop",       "停止");
        m.put("log_kw_connect",    "连接,启动");

        // === NEW FEATURES ===
        m.put("discover_server",   "🔍 查找服务器");
        m.put("change_server",     "🔄 切换服务器");
        m.put("discovering",       "正在搜索服务器...");
        m.put("discover_title",    "UDP服务器发现");
        m.put("discover_none",     "在局域网中未找到服务器。");
        m.put("discover_select",   "选择要连接的服务器:");
        m.put("discover_connect",  "连接");

        m.put("mic_start",         "🎤");
        m.put("mic_stop",          "🔴");
        m.put("mic_tooltip_start", "录制语音消息");
        m.put("mic_tooltip_stop",  "停止并发送");
        m.put("play_voice",        "▶ 播放");
        m.put("mic_unavailable",   "麦克风不可用: %s");
        m.put("audio_error",       "音频播放错误: %s");
        m.put("voice_msg_label",   "🎤 ");

        m.put("history_prefix",    "(历史) ");

        // Database & Auth
        m.put("password",          "密码:");
        m.put("login",             "登录");
        m.put("logout",            "退出登录");
        m.put("logged_out",        "已退出登录");
        m.put("register",          "注册");
        m.put("enter_password",    "请输入密码");
        m.put("register_success",  "账号 '%s' 注册成功！请点击登录。");
        m.put("offline_tag",       " (离线)");
        m.put("db_connected",      "🟢 MySQL: 已连接");
        m.put("db_disconnected",   "🔴 MySQL: 未连接");
        m.put("db_config_btn",     "⚙ 数据库设置");
        m.put("db_error_dialog",   "无法连接 MySQL:\n%s\n\n请确保 MySQL 正在运行（XAMPP/MySQL Server）并检查数据库配置。");
        m.put("loading_file",      "正在从数据库加载文件...");

        // Server notices & multicast
        m.put("user_joined",       "%s 加入了聊天");
        m.put("user_left",         "%s 离开了聊天");
        m.put("server_stopping",   "服务器即将停止运行");
        m.put("mc_join",           "[加入] %s 已连接");
        m.put("mc_leave",          "[离开] %s 已断开");
        m.put("mc_stop",           "[服务器] 服务器正在停止");
        m.put("group_added",       "%s 被 %s 添加到了群组");
        m.put("group_kicked",      "%s 被 %s 移出了群组");
        m.put("group_left",        "%s 退出了群组");
        m.put("group_new_leader",  "%s 成为新群主");

        // Server stats bar
        m.put("stats_clients_online", "🟢  %d 个客户端在线");
        m.put("stats_clients_zero",   "⚫  0 个客户端在线");
        m.put("stats_groups_count",   "🔵  %d 个群组");
        m.put("stats_groups_zero",    "⚫  0 个群组");

        // Server error codes
        m.put("err_USERNAME_EXISTS",  "用户名已存在");
        m.put("err_USER_NOT_FOUND",   "账号不存在（请先注册）");
        m.put("err_WRONG_PASSWORD",   "密码错误");
        m.put("err_ALREADY_ONLINE",   "该账号已在别处登录");
        m.put("err_BAD_CREDENTIALS",  "用户名和密码不能为空");
        m.put("err_NOT_LEADER",       "只有群主才能踢出成员");
        m.put("err_CANNOT_KICK_SELF", "不能踢出自己");
        m.put("err_ALREADY_MEMBER",   "用户已在群组中");
        m.put("err_CLIENT_NOT_FOUND", "未找到用户");
        m.put("err_TARGET_NOT_FOUND", "未找到接收者");
        m.put("err_GROUP_NOT_FOUND",  "未找到群组");
        m.put("err_NOT_A_MEMBER",     "您不是该群组成员");
        m.put("err_FILE_TOO_LARGE",   "文件过大（最大 10MB）");
        m.put("err_FILE_NOT_FOUND",   "数据库中未找到文件");

        // Inline message translation
        m.put("translate_tooltip",      "翻译为 %s");
        m.put("translate_hide_tooltip", "隐藏翻译");
        m.put("translate_error",        "无法翻译消息: %s");
        m.put("translating",            "正在翻译...");

        return m;
    }
}
