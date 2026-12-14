package server;

import common.GroupInfo;
import common.Messages;
import common.Messages.Language;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;

public class ServerGUI extends JFrame {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final int MAX_LOG_ENTRIES = 300;
    private static final Color COLOR_SELECTED = new Color(219, 234, 254);
    private static final Color[] AVATAR_PALETTE = {
            new Color(239, 108, 0), new Color(76, 175, 80), new Color(156, 39, 176),
            new Color(0, 150, 136), new Color(244, 67, 54), new Color(63, 81, 181)
    };

    // ---- Điều khiển server ----
    private final JTextField portField = new JTextField("2026", 6);
    private final JButton startButton = new JButton(Messages.get().t("start"));
    private final JButton stopButton = new JButton(Messages.get().t("stop"));
    private final JLabel portLabelCtrl = new JLabel(Messages.get().t("port"));
    private final JLabel langLabelCtrl = new JLabel(Messages.get().t("language"));

    // ---- Cột trái: danh sách client ----
    private final DefaultListModel<String> clientListModel = new DefaultListModel<>();
    private final JList<String> clientList = new JList<>(clientListModel);
    private final Map<String, String> clientNames = new HashMap<>(); // clientId -> username

    private final JTextField systemMsgField = new JTextField();
    private final JButton sendSystemMsgButton = new JButton(Messages.get().t("send_btn"));

    // ---- Cột giữa: nhật ký hoạt động dạng thẻ ----
    private final JPanel logPanel = new JPanel();
    private final JScrollPane logScrollPane = new JScrollPane();

    // ---- Cột phải: nhóm + thành viên ----
    private final DefaultListModel<String> groupListModel = new DefaultListModel<>();
    private final JList<String> groupList = new JList<>(groupListModel);
    private final Map<String, String> groupNames = new HashMap<>();       // groupId -> tên nhóm
    private final Map<String, String> groupLeaderLabels = new HashMap<>(); // groupId -> "username (id)"

    private final DefaultListModel<String> memberListModel = new DefaultListModel<>();
    private final JList<String> memberList = new JList<>(memberListModel);
    private final JButton dissolveButton = new JButton(Messages.get().t("dissolve"));

    // ---- Ngôn ngữ ----
    private final JComboBox<Language> langCombo = new JComboBox<>(Language.values());

    // ---- TitledBorder — lưu để cập nhật khi đổi ngôn ngữ ----
    private TitledBorder controlBorder;
    private TitledBorder clientsBorder;
    private TitledBorder sysMsgBorder;
    private TitledBorder logBorder;
    private TitledBorder groupsBorder;
    private TitledBorder groupMembersBorder;

    // ---- Thanh trạng thái ----
    private final JLabel statusLabel = new JLabel(" ");
    private int runningPort = -1; // -1 = chưa chạy

    // ---- Thanh thống kê nổi bật (phía trên) ----
    private final JLabel statsClientLabel = new JLabel();
    private final JLabel statsGroupLabel  = new JLabel();
    private final JLabel statsDbLabel     = new JLabel();
    private final JButton dbConfigButton  = new JButton(Messages.get().t("db_config_btn"));

    private final DatabaseManager dbManager = new DatabaseManager();
    private ChatServer server;
    private final Timer refreshTimer = new Timer(1000, e -> refreshAll());

    public ServerGUI() {
        super(Messages.get().t("server_title"));
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout());

        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(new EmptyBorder(8, 8, 8, 8));
        root.add(buildLeftPanel(), BorderLayout.WEST);
        root.add(buildCenterPanel(), BorderLayout.CENTER);
        root.add(buildRightPanel(), BorderLayout.EAST);
        add(buildStatsBar(), BorderLayout.NORTH);
        add(root, BorderLayout.CENTER);
        add(buildStatusBar(), BorderLayout.SOUTH);

        stopButton.setEnabled(false);
        dissolveButton.setEnabled(false);
        setStatus(Messages.get().t("server_not_running"), false);

        setSize(1040, 620);
        setMinimumSize(new Dimension(820, 480));
        setLocationRelativeTo(null);

        startButton.addActionListener(e -> handleStart());
        stopButton.addActionListener(e -> handleStop());
        dbConfigButton.addActionListener(e -> handleDbConfig());
        sendSystemMsgButton.addActionListener(e -> handleSendSystemMsg());
        systemMsgField.addActionListener(e -> handleSendSystemMsg());
        dissolveButton.addActionListener(e -> handleDissolveGroup());
        groupList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) refreshMemberList();
        });
        clientList.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) handleKickClient();
            }
        });

        setupLanguageListener();
    }

    // ======================= XÂY DỰNG GIAO DIỆN =======================

    /** Thêm dropdown ngôn ngữ vào thanh điều khiển phía trên bên trái. */
    private void setupLanguageListener() {
        langCombo.setSelectedItem(Messages.get().getLanguage());
        langCombo.addActionListener(e -> {
            Language selected = (Language) langCombo.getSelectedItem();
            if (selected != null && selected != Messages.get().getLanguage()) {
                Messages.get().setLanguage(selected);
                applyLanguage();
            }
        });
    }

    /** Áp dụng ngôn ngữ mới cho toàn bộ giao diện Server. */
    private void applyLanguage() {
        Messages i18n = Messages.get();
        // Buttons
        startButton.setText(i18n.t("start"));
        stopButton.setText(i18n.t("stop"));
        sendSystemMsgButton.setText(i18n.t("send_btn"));
        dissolveButton.setText(i18n.t("dissolve"));
        dbConfigButton.setText(i18n.t("db_config_btn"));
        updateStatsBar();
        // Labels
        portLabelCtrl.setText(i18n.t("port"));
        langLabelCtrl.setText(i18n.t("language"));
        // Title bar
        setTitle(i18n.t("server_title"));
        // Borders
        if (controlBorder     != null) controlBorder.setTitle(i18n.t("control"));
        if (sysMsgBorder      != null) sysMsgBorder.setTitle(i18n.t("system_msg_panel"));
        if (logBorder         != null) logBorder.setTitle(i18n.t("activity_log"));
        if (groupsBorder != null) {
            int gc = groupListModel.getSize();
            groupsBorder.setTitle(gc > 0
                    ? i18n.t("groups_panel_count", gc)
                    : i18n.t("groups_panel"));
        }
        // Borders có số đếm — dùng count nếu server đang chạy
        if (clientsBorder != null) {
            int cc = clientListModel.getSize();
            clientsBorder.setTitle(runningPort > 0
                    ? i18n.t("clients_panel_count", cc)
                    : i18n.t("clients_panel"));
        }
        if (groupMembersBorder != null) {
            int mc = memberListModel.getSize();
            groupMembersBorder.setTitle(mc > 0
                    ? i18n.t("group_members_count", mc)
                    : i18n.t("group_members"));
        }
        // Status bar
        if (runningPort > 0) {
            setStatus(i18n.t("server_running", runningPort), false);
        } else {
            setStatus(i18n.t("server_not_running"), false);
        }
        revalidate();
        repaint();
    }

    private JPanel buildLeftPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setPreferredSize(new Dimension(260, 0));

        // Dòng 1: Port + Start + Stop
        JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        row1.setOpaque(false);
        row1.add(portLabelCtrl);
        row1.add(portField);
        row1.add(startButton);
        row1.add(stopButton);

        // Dòng 2: Language
        JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        row2.setOpaque(false);
        row2.add(langLabelCtrl);
        row2.add(langCombo);

        JPanel controlPanel = new JPanel();
        controlPanel.setLayout(new BoxLayout(controlPanel, BoxLayout.Y_AXIS));
        controlBorder = BorderFactory.createTitledBorder(Messages.get().t("control"));
        controlPanel.setBorder(controlBorder);
        controlPanel.add(row1);
        controlPanel.add(row2);
        panel.add(controlPanel, BorderLayout.NORTH);

        clientList.setCellRenderer(new ClientCellRenderer());
        clientList.setFixedCellHeight(48);
        JScrollPane clientScroll = new JScrollPane(clientList);
        clientsBorder = BorderFactory.createTitledBorder(Messages.get().t("clients_panel"));
        clientScroll.setBorder(clientsBorder);
        panel.add(clientScroll, BorderLayout.CENTER);

        JPanel sysMsgPanel = new JPanel(new BorderLayout(4, 0));
        sysMsgBorder = BorderFactory.createTitledBorder(Messages.get().t("system_msg_panel"));
        sysMsgPanel.setBorder(sysMsgBorder);
        sysMsgPanel.add(systemMsgField, BorderLayout.CENTER);
        sysMsgPanel.add(sendSystemMsgButton, BorderLayout.EAST);
        panel.add(sysMsgPanel, BorderLayout.SOUTH);

        return panel;
    }

    private JPanel buildCenterPanel() {
        JPanel panel = new JPanel(new BorderLayout());

        logPanel.setLayout(new BoxLayout(logPanel, BoxLayout.Y_AXIS));
        logPanel.setBackground(Color.WHITE);
        logPanel.setBorder(new EmptyBorder(4, 4, 4, 4));

        logScrollPane.setViewportView(logPanel);
        logScrollPane.getVerticalScrollBar().setUnitIncrement(16);
        logBorder = BorderFactory.createTitledBorder(Messages.get().t("activity_log"));
        logScrollPane.setBorder(logBorder);
        panel.add(logScrollPane, BorderLayout.CENTER);

        return panel;
    }

    private JPanel buildRightPanel() {
        JPanel panel = new JPanel(new GridLayout(2, 1, 0, 8));
        panel.setPreferredSize(new Dimension(260, 0));

        groupList.setCellRenderer(new GroupCellRenderer());
        groupList.setFixedCellHeight(52);
        JPanel groupPanel = new JPanel(new BorderLayout());
        groupsBorder = BorderFactory.createTitledBorder(Messages.get().t("groups_panel"));
        groupPanel.setBorder(groupsBorder);
        groupPanel.add(new JScrollPane(groupList), BorderLayout.CENTER);
        panel.add(groupPanel);

        JPanel memberPanel = new JPanel(new BorderLayout());
        groupMembersBorder = BorderFactory.createTitledBorder(Messages.get().t("group_members"));
        memberPanel.setBorder(groupMembersBorder);
        memberPanel.add(new JScrollPane(memberList), BorderLayout.CENTER);
        memberPanel.add(dissolveButton, BorderLayout.SOUTH);
        panel.add(memberPanel);

        return panel;
    }

    private JLabel buildStatusBar() {
        statusLabel.setBorder(new EmptyBorder(4, 8, 4, 8));
        return statusLabel;
    }

    /** Thanh thống kê nổi bật phía trên: badge số client + số nhóm. */
    private JPanel buildStatsBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 6));
        bar.setBackground(new Color(245, 247, 250));
        bar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(220, 220, 225)));

        statsClientLabel.setOpaque(true);
        statsClientLabel.setFont(statsClientLabel.getFont().deriveFont(Font.BOLD, 12f));
        statsClientLabel.setBorder(new EmptyBorder(3, 10, 3, 10));

        statsGroupLabel.setOpaque(true);
        statsGroupLabel.setFont(statsGroupLabel.getFont().deriveFont(Font.BOLD, 12f));
        statsGroupLabel.setBorder(new EmptyBorder(3, 10, 3, 10));

        statsDbLabel.setOpaque(true);
        statsDbLabel.setFont(statsDbLabel.getFont().deriveFont(Font.BOLD, 12f));
        statsDbLabel.setBorder(new EmptyBorder(3, 10, 3, 10));

        dbConfigButton.setFocusPainted(false);

        bar.add(statsClientLabel);
        bar.add(statsGroupLabel);
        bar.add(statsDbLabel);
        bar.add(dbConfigButton);

        updateStatsBar(); // Giá trị ban đầu
        return bar;
    }

    /** Cập nhật badge trạng thái kết nối MySQL. */
    private void updateDbBadge() {
        if (dbManager.isConnected()) {
            statsDbLabel.setText(Messages.get().t("db_connected"));
            statsDbLabel.setBackground(new Color(220, 252, 231));
            statsDbLabel.setForeground(new Color(22, 101, 52));
        } else {
            statsDbLabel.setText(Messages.get().t("db_disconnected"));
            statsDbLabel.setBackground(new Color(254, 226, 226));
            statsDbLabel.setForeground(new Color(185, 28, 28));
        }
    }

    /** Mở hộp thoại cấu hình và kiểm tra kết nối MySQL. */
    private void handleDbConfig() {
        JTextField urlField = new JTextField(dbManager.getDbUrl(), 36);
        JTextField userField = new JTextField(dbManager.getDbUser(), 20);
        JPasswordField passField = new JPasswordField(dbManager.getDbPassword(), 20);

        JPanel form = new JPanel(new GridLayout(3, 2, 6, 6));
        form.add(new JLabel("JDBC URL:"));
        form.add(urlField);
        form.add(new JLabel("Username:"));
        form.add(userField);
        form.add(new JLabel("Password:"));
        form.add(passField);

        int ok = JOptionPane.showConfirmDialog(this, form, Messages.get().t("db_config_btn"),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (ok == JOptionPane.OK_OPTION) {
            try {
                dbManager.saveConfig(urlField.getText(), userField.getText(), new String(passField.getPassword()));
                dbManager.initialize();
                updateDbBadge();
                appendLog("MySQL kết nối thành công (" + dbManager.getDbUser() + ")");
            } catch (Exception ex) {
                updateDbBadge();
                JOptionPane.showMessageDialog(this,
                        Messages.get().t("db_error_dialog", ex.getMessage()),
                        Messages.get().t("error"), JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    /** Cập nhật badge số client và nhóm — gọi sau mỗi lần refresh. */
    private void updateStatsBar() {
        int clients = clientListModel.getSize();
        int groups  = groupListModel.getSize();

        // Badge client: xanh lá khi có người, xám khi không
        if (clients > 0) {
            statsClientLabel.setText(Messages.get().t("stats_clients_online", clients));
            statsClientLabel.setBackground(new Color(220, 252, 231));
            statsClientLabel.setForeground(new Color(22, 101, 52));
        } else {
            statsClientLabel.setText(Messages.get().t("stats_clients_zero"));
            statsClientLabel.setBackground(new Color(243, 244, 246));
            statsClientLabel.setForeground(new Color(107, 114, 128));
        }

        // Badge nhóm: xanh dương khi có nhóm
        if (groups > 0) {
            statsGroupLabel.setText(Messages.get().t("stats_groups_count", groups));
            statsGroupLabel.setBackground(new Color(219, 234, 254));
            statsGroupLabel.setForeground(new Color(29, 78, 216));
        } else {
            statsGroupLabel.setText(Messages.get().t("stats_groups_zero"));
            statsGroupLabel.setBackground(new Color(243, 244, 246));
            statsGroupLabel.setForeground(new Color(107, 114, 128));
        }
        updateDbBadge();
    }

    // ======================= ĐIỀU KHIỂN SERVER =======================

    private void handleStart() {
        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
        } catch (NumberFormatException e) {
            appendLog(Messages.get().t("port_invalid"));
            return;
        }

        server = new ChatServer(port, dbManager);
        server.setListener(new ChatServer.ServerListener() {
            @Override
            public void onLog(String message) {
                appendLog(message);
            }

            @Override
            public void onClientListChanged() {
                SwingUtilities.invokeLater(ServerGUI.this::refreshAll);
            }
        });

        try {
            server.start();
            runningPort = port;
            appendLog(Messages.get().t("server_started", port));
            startButton.setEnabled(false);
            stopButton.setEnabled(true);
            portField.setEnabled(false);
            refreshTimer.start();
            refreshAll();
            setStatus(Messages.get().t("server_running", port), false);
        } catch (IOException e) {
            updateDbBadge();
            appendLog(Messages.get().t("port_open_fail", port, e.getMessage()));
            setStatus(Messages.get().t("port_fail_status", port), true);
            if (!dbManager.isConnected()) {
                JOptionPane.showMessageDialog(this,
                        Messages.get().t("db_error_dialog", e.getMessage()),
                        Messages.get().t("error"), JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    private void handleStop() {
        if (server == null) return;
        server.stop();
        runningPort = -1;
        refreshTimer.stop();
        appendLog(Messages.get().t("server_stopped"));
        startButton.setEnabled(true);
        stopButton.setEnabled(false);
        portField.setEnabled(true);
        clientListModel.clear();
        clientNames.clear();
        groupListModel.clear();
        groupNames.clear();
        groupLeaderLabels.clear();
        memberListModel.clear();
        dissolveButton.setEnabled(false);
        if (clientsBorder != null) clientsBorder.setTitle(Messages.get().t("clients_panel"));
        if (groupsBorder != null) groupsBorder.setTitle(Messages.get().t("groups_panel"));
        if (groupMembersBorder != null) groupMembersBorder.setTitle(Messages.get().t("group_members"));
        updateStatsBar();
        revalidate();
        repaint();
        setStatus(Messages.get().t("server_stopped"), false);
    }

    private void handleSendSystemMsg() {
        if (server == null) return;
        String content = systemMsgField.getText().trim();
        if (content.isEmpty()) return;
        server.broadcastSystemMessage(content);
        appendLog(Messages.get().t("sys_msg_log", content));
        systemMsgField.setText("");
    }

    private void handleKickClient() {
        String clientId = clientList.getSelectedValue();
        if (clientId == null || server == null) return;
        server.kickClient(clientId);
        appendLog(Messages.get().t("kicked_log", clientId));
    }

    private void handleDissolveGroup() {
        String groupId = groupList.getSelectedValue();
        if (groupId == null || server == null) return;
        String error = server.getGroupManager().dissolveGroup(groupId);
        if (error == null) {
            appendLog(Messages.get().t("dissolved_log", groupId));
            memberListModel.clear();
            refreshAll();
        } else {
            appendLog(Messages.get().t("dissolve_fail", groupId, error));
        }
    }

    // ======================= LÀM MỚI DỮ LIỆU =======================

    private void refreshAll() {
        if (server == null) return;
        refreshClientList();
        refreshGroupList();
        refreshMemberList();
    }

    private void refreshClientList() {
        String previouslySelected = clientList.getSelectedValue();
        clientListModel.clear();
        clientNames.clear();
        for (ClientSession s : server.getAllClients()) {
            clientListModel.addElement(s.getClientId());
            clientNames.put(s.getClientId(), s.getUsername());
        }
        if (previouslySelected != null) clientList.setSelectedValue(previouslySelected, false);
        // Cập nhật tiêu đề border với số lượng client
        if (clientsBorder != null) {
            int count = clientListModel.getSize();
            clientsBorder.setTitle(Messages.get().t("clients_panel_count", count));
            clientList.getParent().repaint();
        }
        clientList.repaint();
        updateStatsBar();
    }

    private void refreshGroupList() {
        String previouslySelected = groupList.getSelectedValue();
        groupListModel.clear();
        groupNames.clear();
        groupLeaderLabels.clear();
        for (GroupInfo g : server.getGroupManager().getAllGroups()) {
            String groupId = g.getGroupId();
            String leaderName = server.getGroupManager().usernameOf(g.getLeaderId());
            groupListModel.addElement(groupId);
            groupNames.put(groupId, g.getName());
            groupLeaderLabels.put(groupId, leaderName + " (" + g.getLeaderId() + ")");
        }
        if (previouslySelected != null) groupList.setSelectedValue(previouslySelected, false);
        // Cập nhật tiêu đề border với số lượng nhóm
        if (groupsBorder != null) {
            int count = groupListModel.getSize();
            groupsBorder.setTitle(count > 0
                    ? Messages.get().t("groups_panel_count", count)
                    : Messages.get().t("groups_panel"));
            groupList.getParent().repaint();
        }
        groupList.repaint();
        updateStatsBar();
    }

    private void refreshMemberList() {
        memberListModel.clear();
        dissolveButton.setEnabled(false);
        String groupId = groupList.getSelectedValue();
        if (groupId == null || server == null) {
            if (groupMembersBorder != null) {
                groupMembersBorder.setTitle(Messages.get().t("group_members"));
                memberList.getParent().repaint();
            }
            return;
        }

        GroupInfo group = server.getGroupManager().getGroup(groupId);
        if (group == null) return;

        for (String memberId : group.getMemberIds()) {
            ClientSession member = server.getSession(memberId);
            String uname = server.getGroupManager().usernameOf(memberId);
            String tag = member == null ? Messages.get().t("offline_tag") : "";
            memberListModel.addElement(memberId + " — " + uname + tag);
        }
        dissolveButton.setEnabled(true);

        // Cập nhật tiêu đề border với số lượng thành viên
        if (groupMembersBorder != null) {
            int count = memberListModel.getSize();
            groupMembersBorder.setTitle(Messages.get().t("group_members_count", count));
            memberList.getParent().repaint();
        }
    }

    // ======================= NHẬT KÝ HOẠT ĐỘNG =======================

    private void appendLog(String message) {
        SwingUtilities.invokeLater(() -> {
            LogCategory category = classifyLog(message);
            logPanel.add(createLogCard(message, category));
            if (logPanel.getComponentCount() > MAX_LOG_ENTRIES) {
                logPanel.remove(0);
            }
            logPanel.revalidate();
            logPanel.repaint();
            scrollLogToBottom();
        });
    }

    private void scrollLogToBottom() {
        SwingUtilities.invokeLater(() -> {
            JScrollBar bar = logScrollPane.getVerticalScrollBar();
            bar.setValue(bar.getMaximum());
        });
    }

    private JPanel createLogCard(String message, LogCategory category) {
        JPanel card = new JPanel(new BorderLayout(8, 0));
        card.setBackground(category.bgColor);
        card.setOpaque(true);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 4, 0, 0, category.accentColor),
                new EmptyBorder(6, 8, 6, 8)));

        JLabel timeLabel = new JLabel(LocalTime.now().format(TIME_FORMAT));
        timeLabel.setFont(timeLabel.getFont().deriveFont(Font.PLAIN, 10f));
        timeLabel.setForeground(new Color(120, 120, 120));

        JLabel textLabel = new JLabel("<html><body style='width: 100%'>" + escapeHtml(message) + "</body></html>");
        textLabel.setFont(textLabel.getFont().deriveFont(12f));

        card.add(timeLabel, BorderLayout.WEST);
        card.add(textLabel, BorderLayout.CENTER);

        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        row.setBorder(new EmptyBorder(2, 0, 2, 0));
        row.add(card, BorderLayout.CENTER);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    private static LogCategory classifyLog(String message) {
        String m = message.toLowerCase();
        Messages i18n = Messages.get();
        if (containsAny(m, i18n.t("log_kw_error")))   return LogCategory.ERROR;
        if (containsAny(m, i18n.t("log_kw_kick")))    return LogCategory.DISCONNECT;
        if (containsAny(m, i18n.t("log_kw_group")))   return LogCategory.GROUP;
        if (containsAny(m, i18n.t("log_kw_system")))  return LogCategory.SYSTEM;
        if (containsAny(m, i18n.t("log_kw_stop")))    return LogCategory.DISCONNECT;
        if (containsAny(m, i18n.t("log_kw_connect"))) return LogCategory.CONNECT;
        return LogCategory.INFO;
    }

    /** Helper: kiểm tra chuỗi m có chứa bất kỳ từ khóa nào trong danh sách phân cách bởi dấu phẩy. */
    private static boolean containsAny(String m, String keywordsCsv) {
        for (String kw : keywordsCsv.split(",")) {
            if (m.contains(kw.trim())) return true;
        }
        return false;
    }

    private static String escapeHtml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private void setStatus(String text, boolean isError) {
        statusLabel.setText(text);
        statusLabel.setForeground(isError ? new Color(200, 40, 40) : new Color(90, 90, 90));
    }

    // ======================= LỚP HỖ TRỢ VẼ GIAO DIỆN =======================

    private enum LogCategory {
        CONNECT(new Color(232, 245, 233), new Color(76, 175, 80)),
        DISCONNECT(new Color(255, 243, 224), new Color(251, 140, 0)),
        GROUP(new Color(227, 242, 253), new Color(33, 150, 243)),
        SYSTEM(new Color(243, 229, 245), new Color(156, 39, 176)),
        ERROR(new Color(255, 235, 238), new Color(229, 57, 53)),
        INFO(new Color(245, 245, 245), new Color(140, 140, 140));

        final Color bgColor;
        final Color accentColor;

        LogCategory(Color bgColor, Color accentColor) {
            this.bgColor = bgColor;
            this.accentColor = accentColor;
        }
    }

    /** Icon avatar hình tròn với chữ cái đầu, dùng trong danh sách client/nhóm. */
    private static class AvatarIcon implements Icon {
        private final String letter;
        private final Color color;
        private final int size;

        AvatarIcon(String letter, Color color, int size) {
            this.letter = letter;
            this.color = color;
            this.size = size;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(color);
            g2.fillOval(x, y, size, size);
            g2.setColor(Color.WHITE);
            g2.setFont(g2.getFont().deriveFont(Font.BOLD, size * 0.45f));
            FontMetrics fm = g2.getFontMetrics();
            int tx = x + (size - fm.stringWidth(letter)) / 2;
            int ty = y + (size - fm.getHeight()) / 2 + fm.getAscent();
            g2.drawString(letter, tx, ty);
            g2.dispose();
        }

        @Override
        public int getIconWidth() { return size; }

        @Override
        public int getIconHeight() { return size; }
    }

    private static String firstLetter(String name) {
        return name == null || name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase();
    }

    private static Color colorForId(String id) {
        if (id == null) return AVATAR_PALETTE[0];
        int idx = Math.abs(id.hashCode()) % AVATAR_PALETTE.length;
        return AVATAR_PALETTE[idx];
    }

    /** Vẽ mỗi dòng trong danh sách client: avatar + "clientId — username". */
    private class ClientCellRenderer extends JPanel implements ListCellRenderer<String> {
        private final JLabel avatarLabel = new JLabel();
        private final JLabel nameLabel = new JLabel();

        ClientCellRenderer() {
            setLayout(new BorderLayout(8, 0));
            setBorder(new EmptyBorder(4, 8, 4, 8));
            add(avatarLabel, BorderLayout.WEST);
            add(nameLabel, BorderLayout.CENTER);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends String> list, String clientId,
                                                      int index, boolean isSelected, boolean cellHasFocus) {
            String username = clientNames.getOrDefault(clientId, clientId);
            avatarLabel.setIcon(new AvatarIcon(firstLetter(username), colorForId(clientId), 30));
            nameLabel.setText(clientId + " — " + username);
            nameLabel.setFont(nameLabel.getFont().deriveFont(13f));
            setBackground(isSelected ? COLOR_SELECTED : Color.WHITE);
            setOpaque(true);
            return this;
        }
    }

    /** Vẽ mỗi dòng trong danh sách nhóm: avatar + tên nhóm + "Trưởng: username (id)". */
    private class GroupCellRenderer extends JPanel implements ListCellRenderer<String> {
        private final JLabel avatarLabel = new JLabel();
        private final JLabel nameLabel = new JLabel();
        private final JLabel leaderLabel = new JLabel();

        GroupCellRenderer() {
            setLayout(new BorderLayout(8, 0));
            setBorder(new EmptyBorder(4, 8, 4, 8));

            JPanel textPanel = new JPanel(new GridLayout(2, 1));
            textPanel.setOpaque(false);
            textPanel.add(nameLabel);
            textPanel.add(leaderLabel);

            add(avatarLabel, BorderLayout.WEST);
            add(textPanel, BorderLayout.CENTER);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends String> list, String groupId,
                                                      int index, boolean isSelected, boolean cellHasFocus) {
            String name = groupNames.getOrDefault(groupId, groupId);
            String leaderLabelText = groupLeaderLabels.getOrDefault(groupId, "");

            avatarLabel.setIcon(new AvatarIcon(firstLetter(name), colorForId(groupId), 32));
            nameLabel.setText(name);
            nameLabel.setFont(nameLabel.getFont().deriveFont(Font.BOLD, 13f));
            leaderLabel.setText(Messages.get().t("leader_label", leaderLabelText));
            leaderLabel.setFont(leaderLabel.getFont().deriveFont(Font.PLAIN, 11f));
            leaderLabel.setForeground(new Color(110, 110, 110));

            setBackground(isSelected ? COLOR_SELECTED : Color.WHITE);
            setOpaque(true);
            return this;
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new ServerGUI().setVisible(true));
    }
}