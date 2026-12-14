package client;

import common.Messages;
import common.Messages.Language;
import common.Protocol;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;
import java.awt.*;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ClientGUI extends JFrame {

    private static final String GENERAL_CHAT_ID = "MSG";
    private static final Color COLOR_MINE = new Color(0, 132, 255);
    private static final Color COLOR_OTHER = new Color(232, 232, 235);
    private static final Color COLOR_SELECTED = new Color(219, 234, 254);
    private static final Color[] AVATAR_PALETTE = {
            new Color(239, 108, 0), new Color(76, 175, 80), new Color(156, 39, 176),
            new Color(0, 150, 136), new Color(244, 67, 54), new Color(63, 81, 181)
    };

    // Kết nối — lưu label để cập nhật khi đổi ngôn ngữ
    private final JTextField hostField = new JTextField("localhost", 10);
    private final JTextField portField = new JTextField("2026", 6);
    private final JTextField usernameField = new JTextField(10);
    private final JPasswordField passwordField = new JPasswordField(10);
    private final JButton connectButton = new JButton(Messages.get().t("login"));
    private final JButton registerButton = new JButton(Messages.get().t("register"));
    private final JComboBox<Language> langCombo = new JComboBox<>(Language.values());
    private final JLabel hostLabel     = new JLabel(Messages.get().t("host"));
    private final JLabel portLabel     = new JLabel(Messages.get().t("port"));
    private final JLabel nameLabel     = new JLabel(Messages.get().t("name"));
    private final JLabel passwordLabel = new JLabel(Messages.get().t("password"));
    private final JLabel langLabel     = new JLabel(Messages.get().t("language"));

    // Cột trái
    private final JLabel myInfoLabel = new JLabel(Messages.get().t("not_connected"));
    private final DefaultListModel<String> conversationListModel = new DefaultListModel<>();
    private final JList<String> conversationList = new JList<>(conversationListModel);
    private final JButton createGroupButton = new JButton(Messages.get().t("create_group"));

    // Cột giữa
    private final JLabel chatHeaderLabel = new JLabel();
    private final JPanel messagesPanel = new JPanel();
    private final JScrollPane messagesScrollPane = new JScrollPane();
    private final JTextPane messageField = new JTextPane();
    private final JButton sendButton = new JButton(Messages.get().t("send"));
    private final JButton sendFileButton = new JButton(Messages.get().t("send_file"));
    private final JButton emojiButton = new JButton("😊");
    private final JButton micButton = new JButton(Messages.get().t("mic_start"));

    // Audio recorder (Feature 2)
    private AudioRecorder recorder = new AudioRecorder();
    private boolean recording = false;

    // UDP discovery button (Feature 1A)
    private final JButton discoverButton = new JButton(Messages.get().t("discover_server"));

    // Cột phải
    private final JPanel memberPanelContainer = new JPanel(new BorderLayout());
    private final DefaultListModel<String> memberListModel = new DefaultListModel<>();
    private final JList<String> memberList = new JList<>(memberListModel);
    private final JButton addMemberButton = new JButton(Messages.get().t("add_member"));
    private final JButton kickMemberButton = new JButton(Messages.get().t("kick_member"));
    private final JButton leaveGroupButton = new JButton(Messages.get().t("leave_group"));

    // TitledBorder — lưu reference để setText khi đổi ngôn ngữ
    private TitledBorder conversationsBorder;

    private final JLabel statusLabel = new JLabel(" ");

    private ChatClientConnection connection;
    private String myClientId;
    private String currentConversationId;

    private final Map<String, String> conversationNames = new HashMap<>();
    private final Map<String, List<ChatMessage>> conversationHistory = new HashMap<>();
    private final Set<String> unreadConversations = new HashSet<>();
    private final Set<String> historyLoadedConversations = new HashSet<>();
    private final Map<Long, byte[]> downloadedFilesCache = new HashMap<>();
    private final Map<Long, String> pendingFileActions = new HashMap<>(); // fileId -> "PLAY" | "SAVE"
    private String pendingAuthError = null;
    private boolean voluntaryLogout = false;
    private boolean serverDiscovered = false;

    // Đồng bộ hoàn toàn từ GROUP_UPDATED của server, không tự sửa cục bộ
    private final Map<String, String> groupLeaders = new HashMap<>();    // groupId -> leaderId
    private final Map<String, String> groupMembersRaw = new HashMap<>(); // groupId -> "id=name,id=name"

    private String onlineUsersRaw = ""; // từ ONLINE_LIST: "id=name,id=name"

    public ClientGUI() {
        super(Messages.get().t("client_title"));
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout());

        add(buildConnectPanel(), BorderLayout.NORTH);
        add(buildMainChatLayout(), BorderLayout.CENTER);
        add(buildStatusBar(), BorderLayout.SOUTH);

        setSize(960, 600);
        setMinimumSize(new Dimension(760, 480));
        setLocationRelativeTo(null);
        setGroupControlsEnabled(false);

        connectButton.addActionListener(e -> handleConnectOrLogout());
        registerButton.addActionListener(e -> handleRegister());
        passwordField.addActionListener(e -> handleConnect());
        sendButton.addActionListener(e -> handleSendMessage());
        // JTextPane không có addActionListener — dùng KeyBinding: Enter gửi, Shift+Enter xuống dòng
        messageField.getInputMap().put(
                javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ENTER, 0),
                "sendMsg");
        messageField.getActionMap().put("sendMsg", new javax.swing.AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { handleSendMessage(); }
        });
        sendFileButton.addActionListener(e -> handleSendFile());
        createGroupButton.addActionListener(e -> handleCreateGroup());
        addMemberButton.addActionListener(e -> handleAddMember());
        kickMemberButton.addActionListener(e -> handleKickMember());
        leaveGroupButton.addActionListener(e -> handleLeaveGroup());
        discoverButton.addActionListener(e -> handleDiscoverServers());
        micButton.addActionListener(e -> handleMicButton());
        conversationList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) onConversationSelected();
        });

        // Double-click vào danh sách thành viên/online để mở chat riêng
        memberList.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2 && GENERAL_CHAT_ID.equals(currentConversationId)) {
                    String selected = memberList.getSelectedValue();
                    if (selected == null) return;
                    String targetId = selected.split(" — ")[0];
                    if (targetId.equals(myClientId)) return;
                    String targetName = selected.contains(" — ") ? selected.split(" — ")[1] : targetId;
                    // Xóa hậu tố " (bạn)" / you_tag nếu có
                    String youTag = Messages.get().t("you_tag").trim();
                    if (targetName.endsWith(youTag)) {
                        targetName = targetName.substring(0, targetName.length() - youTag.length()).trim();
                    }
                    String convId = "PM:" + targetId;
                    ensureConversation(convId, "💬 " + targetName);
                    selectConversation(convId);
                }
            }
        });

        setupLanguageListener();
    }

    // ---------- Xây dựng giao diện ----------

    private JPanel buildConnectPanel() {
        JPanel container = new JPanel();
        container.setLayout(new BoxLayout(container, BoxLayout.Y_AXIS));

        JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 3));
        row1.add(hostLabel);
        row1.add(hostField);
        row1.add(portLabel);
        row1.add(portField);
        row1.add(discoverButton); // Feature 1A: nút tìm server UDP
        row1.add(langLabel);
        row1.add(langCombo);

        JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 3));
        row2.add(nameLabel);
        row2.add(usernameField);
        row2.add(passwordLabel);
        row2.add(passwordField);
        row2.add(connectButton);
        row2.add(registerButton);

        container.add(row1);
        container.add(row2);
        return container;
    }

    /** Gắn listener thay đổi ngôn ngữ — gọi sau khi tất cả component đã được khởi tạo. */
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

    /** Áp dụng ngôn ngữ mới cho toàn bộ giao diện Client. */
    private void applyLanguage() {
        Messages i18n = Messages.get();

        // ── Connect bar labels ──────────────────────────────────────────
        hostLabel.setText(i18n.t("host"));
        portLabel.setText(i18n.t("port"));
        nameLabel.setText(i18n.t("name"));
        passwordLabel.setText(i18n.t("password"));
        langLabel.setText(i18n.t("language"));
        connectButton.setText(myClientId != null ? i18n.t("logout") : i18n.t("login"));
        registerButton.setText(i18n.t("register"));
        discoverButton.setText(serverDiscovered ? i18n.t("change_server") : i18n.t("discover_server"));
        micButton.setToolTipText(recording ? i18n.t("mic_tooltip_stop") : i18n.t("mic_tooltip_start"));

        // ── Trạng thái kết nối ──────────────────────────────────────────
        if (connection == null) {
            myInfoLabel.setText(i18n.t("not_connected"));
            chatHeaderLabel.setText(i18n.t("not_connected_hint"));
        }

        // ── Left panel ──────────────────────────────────────────────────
        createGroupButton.setText(i18n.t("create_group"));
        if (conversationsBorder != null) {
            conversationsBorder.setTitle(i18n.t("conversations"));
            conversationList.repaint();
        }

        // ── Chat area ────────────────────────────────────────────────────
        sendButton.setText(i18n.t("send"));
        sendFileButton.setText(i18n.t("send_file"));

        // Nếu đang mở "Chat chung" — đổi tên trong header
        if (conversationNames.containsKey(GENERAL_CHAT_ID)) {
            conversationNames.put(GENERAL_CHAT_ID, i18n.t("general_chat"));
            conversationList.repaint();
            if (GENERAL_CHAT_ID.equals(currentConversationId)) {
                chatHeaderLabel.setText(i18n.t("general_chat"));
            }
        }
        // Cập nhật header nếu đang ở conversation khác
        if (currentConversationId != null && !GENERAL_CHAT_ID.equals(currentConversationId)) {
            chatHeaderLabel.setText(conversationNames.getOrDefault(currentConversationId, currentConversationId));
        }

        // ── Window title ─────────────────────────────────────────────────
        String username = usernameField.getText().trim();
        if (myClientId != null && !username.isEmpty()) {
            setTitle(i18n.t("client_title_user", username));
        } else {
            setTitle(i18n.t("client_title"));
        }

        // ── Right panel (member) ─────────────────────────────────────────
        addMemberButton.setText(i18n.t("add_member"));
        kickMemberButton.setText(i18n.t("kick_member"));
        leaveGroupButton.setText(i18n.t("leave_group"));

        // refreshMemberPanel cũng cập nhật border + tag (bạn)/(trưởng nhóm)
        refreshMemberPanel();
        // Vẽ lại tin nhắn để các thông báo hệ thống (@I18N:...) cập nhật theo ngôn ngữ mới
        // và tự dịch lại các tin nhắn đang mở bản dịch sang ngôn ngữ mới chọn
        if (connection != null && myClientId != null) {
            connection.send(Protocol.build(Protocol.SET_LANG, i18n.getLanguage().code));
        }
        if (currentConversationId != null) {
            Language newLang = Messages.get().getLanguage();
            String newCode = MessageTranslator.toApiCode(newLang);
            for (ChatMessage m : conversationHistory.getOrDefault(currentConversationId, List.of())) {
                if (m.showTranslation && m.fileName == null && !m.system
                        && m.content != null && !m.content.isBlank()
                        && !newCode.equals(m.translatedTargetCode)) {
                    m.showTranslation = false; // ẩn bản cũ trong lúc dịch bản mới
                    final ChatMessage targetMsg = m;
                    new Thread(() -> {
                        try {
                            MessageTranslator.TranslationResult res =
                                    MessageTranslator.translate(targetMsg.content, targetMsg.senderLang, newLang);
                            SwingUtilities.invokeLater(() -> {
                                targetMsg.translatedText = res.translatedText;
                                targetMsg.translatedSourceLang = res.sourceLang;
                                targetMsg.translatedTargetCode = newCode;
                                targetMsg.showTranslation = true;
                                if (currentConversationId != null) renderMessages(currentConversationId);
                            });
                        } catch (Exception ignored) {
                        }
                    }, "msg-retranslate").start();
                }
            }
            renderMessages(currentConversationId);
        }

        revalidate();
        repaint();
    }

    private JPanel buildMainChatLayout() {
        JPanel root = new JPanel(new BorderLayout());
        root.add(buildConversationPanel(), BorderLayout.WEST);
        root.add(buildChatAreaPanel(), BorderLayout.CENTER);
        root.add(memberPanelContainer, BorderLayout.EAST);
        buildMemberPanelContents();
        memberPanelContainer.setVisible(false);
        chatHeaderLabel.setText(Messages.get().t("not_connected_hint"));
        return root;
    }

    private JPanel buildConversationPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.setPreferredSize(new Dimension(230, 0));
        panel.setBorder(new EmptyBorder(8, 8, 8, 4));

        JPanel topBox = new JPanel(new BorderLayout(0, 6));
        topBox.add(buildMyInfoPanel(), BorderLayout.NORTH);
        createGroupButton.setFocusPainted(false);
        topBox.add(createGroupButton, BorderLayout.SOUTH);
        panel.add(topBox, BorderLayout.NORTH);

        conversationList.setCellRenderer(new ConversationCellRenderer());
        conversationList.setFixedCellHeight(56);
        conversationList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JScrollPane scroll = new JScrollPane(conversationList);
        conversationsBorder = BorderFactory.createTitledBorder(Messages.get().t("conversations"));
        scroll.setBorder(conversationsBorder);
        panel.add(scroll, BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildMyInfoPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 0));
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(225, 225, 225)),
                new EmptyBorder(2, 2, 8, 2)));
        myInfoLabel.setFont(myInfoLabel.getFont().deriveFont(Font.BOLD, 13f));
        panel.add(myInfoLabel, BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildChatAreaPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.setBorder(new EmptyBorder(8, 4, 8, 4));

        chatHeaderLabel.setFont(chatHeaderLabel.getFont().deriveFont(Font.BOLD, 15f));
        chatHeaderLabel.setBorder(new EmptyBorder(4, 6, 8, 6));
        panel.add(chatHeaderLabel, BorderLayout.NORTH);

        messagesPanel.setLayout(new BoxLayout(messagesPanel, BoxLayout.Y_AXIS));
        messagesPanel.setBackground(Color.WHITE);
        messagesPanel.setBorder(new EmptyBorder(6, 6, 6, 6));

        messagesScrollPane.setViewportView(messagesPanel);
        messagesScrollPane.getVerticalScrollBar().setUnitIncrement(16);
        messagesScrollPane.setBorder(BorderFactory.createLineBorder(new Color(220, 220, 220)));
        panel.add(messagesScrollPane, BorderLayout.CENTER);

        JPanel sendPanel = new JPanel(new BorderLayout(6, 0));
        sendPanel.setBorder(new EmptyBorder(6, 0, 0, 0));

        // Nút emoji bên trái ô nhập (ưu tiên PNG màu từ EmojiRegistry)
        ImageIcon emojiBtnIcon = EmojiRegistry.getIcon("\uD83D\uDE0A", 18);
        if (emojiBtnIcon != null) {
            emojiButton.setText("");
            emojiButton.setIcon(emojiBtnIcon);
        } else {
            emojiButton.setFont(emojiButton.getFont().deriveFont(16f));
        }
        emojiButton.setMargin(new Insets(3, 7, 3, 7));
        emojiButton.setFocusPainted(false);
        emojiButton.setToolTipText("Emoji");
        emojiButton.addActionListener(e -> showEmojiPicker());

        // Nút mic (Feature 2) — đặt bên phải nút emoji
        ImageIcon micStartIcon = EmojiRegistry.getIcon("\uD83C\uDFA4", 18);
        if (micStartIcon != null) {
            micButton.setText("");
            micButton.setIcon(micStartIcon);
        } else {
            micButton.setFont(micButton.getFont().deriveFont(16f));
        }
        micButton.setMargin(new Insets(3, 7, 3, 7));
        micButton.setFocusPainted(false);
        micButton.setToolTipText(Messages.get().t("mic_tooltip_start"));

        JPanel leftButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 0));
        leftButtons.setOpaque(false);
        leftButtons.add(emojiButton);
        leftButtons.add(micButton);
        sendPanel.add(leftButtons, BorderLayout.WEST);

        // JTextPane: set font emoji để emoji hiển thị màu khi gõ, giới hạn chiều cao 1 dòng
        messageField.setFont(EMOJI_FONT.deriveFont(Font.PLAIN, 14f));
        messageField.setPreferredSize(new Dimension(0, 32));
        messageField.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(200, 200, 200)),
                new EmptyBorder(4, 6, 4, 6)));
        sendPanel.add(messageField, BorderLayout.CENTER);

        JPanel buttonPanel = new JPanel(new GridLayout(1, 2, 4, 0));
        buttonPanel.add(sendFileButton);
        buttonPanel.add(sendButton);
        sendPanel.add(buttonPanel, BorderLayout.EAST);

        panel.add(sendPanel, BorderLayout.SOUTH);
        return panel;
    }

    /** Font emoji màu (Segoe UI Emoji trên Windows, fallback về Dialog). */
    private static final Font EMOJI_FONT = resolveEmojiFont(22f);

    private static Font resolveEmojiFont(float size) {
        String[] candidates = {"Segoe UI Emoji", "Apple Color Emoji", "Noto Color Emoji", "Dialog"};
        for (String name : candidates) {
            Font f = new Font(name, Font.PLAIN, (int) size);
            if (!f.getFamily().equals("Dialog") || name.equals("Dialog")) return f;
        }
        return new Font("Dialog", Font.PLAIN, (int) size);
    }

    /** Mở popup emoji picker với icon PNG màu (Twemoji), không phụ thuộc font hệ thống. */
    private void showEmojiPicker() {
        JDialog popup = new JDialog(this, false);
        popup.setUndecorated(true);

        JPanel root = new JPanel(new BorderLayout(0, 4));
        root.setBackground(Color.WHITE);
        root.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(210, 210, 210), 1),
                new EmptyBorder(6, 6, 6, 6)));

        // ── Thanh tab danh mục ──
        JPanel tabBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        tabBar.setBackground(Color.WHITE);

        // ── Vùng lưới emoji ──
        JPanel gridWrapper = new JPanel(new BorderLayout());
        gridWrapper.setBackground(Color.WHITE);

        int[] currentCat = {0};
        JLabel[] tabLabels = new JLabel[EmojiRegistry.CATEGORIES.length];

        // loadCategory: xây lại lưới khi đổi tab
        Runnable[] load = {null};
        load[0] = () -> {
            gridWrapper.removeAll();
            String[] emojis = EmojiRegistry.CATEGORIES[currentCat[0]];

            JPanel grid = new JPanel(new GridLayout(0, 8, 2, 2));
            grid.setBackground(Color.WHITE);

            for (int i = 1; i < emojis.length; i++) {
                final String emoji = emojis[i];

                // Dùng ImageIcon PNG màu để hiển thị rõ trên mọi Windows/JDK (tránh lỗi [][] hoặc đen trắng)
                ImageIcon icon = EmojiRegistry.getIcon(emoji, 26);
                JLabel cell;
                if (icon != null) {
                    cell = new JLabel(icon, SwingConstants.CENTER);
                } else {
                    cell = new JLabel(emoji, SwingConstants.CENTER);
                    cell.setFont(EMOJI_FONT);
                }
                cell.setPreferredSize(new Dimension(42, 42));
                cell.setOpaque(true);
                cell.setBackground(Color.WHITE);
                cell.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                cell.setToolTipText(emoji);

                cell.addMouseListener(new java.awt.event.MouseAdapter() {
                    @Override public void mouseEntered(java.awt.event.MouseEvent e) {
                        cell.setBackground(new Color(237, 245, 255));
                    }
                    @Override public void mouseExited(java.awt.event.MouseEvent e) {
                        cell.setBackground(Color.WHITE);
                    }
                    @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                        int pos = messageField.getCaretPosition();
                        javax.swing.text.SimpleAttributeSet attr = EmojiRegistry.textPaneIconAttr(emoji, 18);
                        try {
                            messageField.getDocument().insertString(pos, emoji, attr);
                            if (messageField.getEditorKit() instanceof javax.swing.text.StyledEditorKit kit) {
                                kit.getInputAttributes().removeAttributes(kit.getInputAttributes());
                            }
                        } catch (javax.swing.text.BadLocationException ex) {
                            messageField.setText(messageField.getText() + emoji);
                        }
                    }
                });
                grid.add(cell);
            }

            gridWrapper.add(grid, BorderLayout.CENTER);
            gridWrapper.revalidate();
            gridWrapper.repaint();
            popup.pack();
        };

        // Tạo tab label
        for (int i = 0; i < EmojiRegistry.CATEGORIES.length; i++) {
            final int idx = i;
            String tabEmoji = EmojiRegistry.CATEGORIES[i][0];
            ImageIcon tabIcon = EmojiRegistry.getIcon(tabEmoji, 20);
            JLabel tab;
            if (tabIcon != null) {
                tab = new JLabel(tabIcon, SwingConstants.CENTER);
            } else {
                tab = new JLabel(tabEmoji, SwingConstants.CENTER);
                tab.setFont(EMOJI_FONT.deriveFont(16f));
            }
            tab.setPreferredSize(new Dimension(40, 36));
            tab.setOpaque(true);
            tab.setBackground(i == 0 ? new Color(230, 242, 255) : Color.WHITE);
            tab.setBorder(i == 0
                    ? BorderFactory.createMatteBorder(0, 0, 2, 0, new Color(0, 132, 255))
                    : BorderFactory.createEmptyBorder(0, 0, 2, 0));
            tab.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

            tab.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                    // Reset tất cả tab
                    for (JLabel t : tabLabels) {
                        t.setBackground(Color.WHITE);
                        t.setBorder(BorderFactory.createEmptyBorder(0, 0, 2, 0));
                    }
                    // Active tab này
                    tab.setBackground(new Color(230, 242, 255));
                    tab.setBorder(BorderFactory.createMatteBorder(0, 0, 2, 0, new Color(0, 132, 255)));
                    currentCat[0] = idx;
                    load[0].run();
                }
                @Override public void mouseEntered(java.awt.event.MouseEvent e) {
                    if (currentCat[0] != idx) tab.setBackground(new Color(245, 245, 245));
                }
                @Override public void mouseExited(java.awt.event.MouseEvent e) {
                    if (currentCat[0] != idx) tab.setBackground(Color.WHITE);
                }
            });

            tabLabels[i] = tab;
            tabBar.add(tab);
        }

        // Divider dưới tab
        JPanel divider = new JPanel();
        divider.setPreferredSize(new Dimension(0, 1));
        divider.setBackground(new Color(230, 230, 230));

        JPanel topSection = new JPanel(new BorderLayout());
        topSection.setBackground(Color.WHITE);
        topSection.add(tabBar, BorderLayout.CENTER);
        topSection.add(divider, BorderLayout.SOUTH);

        root.add(topSection, BorderLayout.NORTH);
        root.add(gridWrapper, BorderLayout.CENTER);

        popup.setContentPane(root);
        load[0].run();
        popup.pack();

        // Vị trí: phía trên nút emoji
        Point loc = emojiButton.getLocationOnScreen();
        Dimension ps = popup.getPreferredSize();
        popup.setLocation(loc.x, loc.y - ps.height - 4);
        popup.setVisible(true);

        // Đóng khi mất focus
        popup.addWindowFocusListener(new java.awt.event.WindowFocusListener() {
            @Override public void windowGainedFocus(java.awt.event.WindowEvent e) {}
            @Override public void windowLostFocus(java.awt.event.WindowEvent e) { popup.dispose(); }
        });
    }

    private void buildMemberPanelContents() {
        memberPanelContainer.setPreferredSize(new Dimension(230, 0));
        memberPanelContainer.setBorder(new EmptyBorder(8, 4, 8, 8));

        memberList.setBorder(BorderFactory.createTitledBorder(Messages.get().t("members")));
        memberPanelContainer.add(new JScrollPane(memberList), BorderLayout.CENTER);

        JPanel memberButtons = new JPanel(new GridLayout(3, 1, 0, 4));
        memberButtons.setBorder(new EmptyBorder(6, 0, 0, 0));
        memberButtons.add(addMemberButton);
        memberButtons.add(kickMemberButton);
        memberButtons.add(leaveGroupButton);
        memberPanelContainer.add(memberButtons, BorderLayout.SOUTH);
    }

    private JLabel buildStatusBar() {
        statusLabel.setBorder(new EmptyBorder(4, 8, 4, 8));
        statusLabel.setForeground(new Color(90, 90, 90));
        return statusLabel;
    }

    // ---------- Kết nối ----------

    private void handleConnect() {
        String host = hostField.getText().trim();
        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
        } catch (NumberFormatException e) {
            setStatus(Messages.get().t("invalid_port"), true);
            return;
        }
        String username = usernameField.getText().trim();
        if (username.isEmpty()) {
            setStatus(Messages.get().t("enter_name"), true);
            return;
        }
        if (username.contains(",") || username.contains("=") || username.contains(":")) {
            setStatus(Messages.get().t("invalid_name"), true);
            return;
        }
        String password = new String(passwordField.getPassword());
        if (password.isEmpty()) {
            setStatus(Messages.get().t("enter_password"), true);
            return;
        }

        pendingAuthError = null;
        connection = new ChatClientConnection(this::handleServerMessage, this::handleDisconnected, this::handleFileReceived);
        // Feature 1B: nhận thông báo multicast từ server
        connection.setOnMulticast(msg -> SwingUtilities.invokeLater(() -> handleMulticastMessage(msg)));
        try {
            connection.connect(host, port, username, password);
            connectButton.setEnabled(false);
            registerButton.setEnabled(false);
            hostField.setEnabled(false);
            portField.setEnabled(false);
            usernameField.setEnabled(false);
            passwordField.setEnabled(false);
        } catch (IOException e) {
            connection = null;
            setStatus(Messages.get().t("cannot_connect", e.getMessage()), true);
        }
    }

    private void handleRegister() {
        String host = hostField.getText().trim();
        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
        } catch (NumberFormatException e) {
            setStatus(Messages.get().t("invalid_port"), true);
            return;
        }
        String username = usernameField.getText().trim();
        if (username.isEmpty()) {
            setStatus(Messages.get().t("enter_name"), true);
            return;
        }
        if (username.contains(",") || username.contains("=") || username.contains(":")) {
            setStatus(Messages.get().t("invalid_name"), true);
            return;
        }
        String password = new String(passwordField.getPassword());
        if (password.isEmpty()) {
            setStatus(Messages.get().t("enter_password"), true);
            return;
        }

        registerButton.setEnabled(false);
        new Thread(() -> {
            try {
                String resp = ChatClientConnection.registerAccount(host, port, username, password);
                String[] head = Protocol.parse(resp, 2);
                SwingUtilities.invokeLater(() -> {
                    registerButton.setEnabled(true);
                    if (Protocol.REGISTER_OK.equals(head[0])) {
                        String registeredUser = head.length > 1 ? head[1] : username;
                        String msg = Messages.get().t("register_success", registeredUser);
                        setStatus(msg, false);
                        JOptionPane.showMessageDialog(this, msg, Messages.get().t("notice"), JOptionPane.INFORMATION_MESSAGE);
                    } else {
                        String[] err = Protocol.parse(head.length > 1 ? head[1] : resp, 2);
                        String code = err[0];
                        String fallback = err.length > 1 ? err[1] : resp;
                        String errMsg = formatError(code, fallback);
                        setStatus(Messages.get().t("error_prefix") + errMsg, true);
                        JOptionPane.showMessageDialog(this, errMsg, Messages.get().t("error"), JOptionPane.ERROR_MESSAGE);
                    }
                });
            } catch (IOException e) {
                SwingUtilities.invokeLater(() -> {
                    registerButton.setEnabled(true);
                    String msg = Messages.get().t("cannot_connect", e.getMessage());
                    setStatus(msg, true);
                    JOptionPane.showMessageDialog(this, msg, Messages.get().t("error"), JOptionPane.ERROR_MESSAGE);
                });
            }
        }, "register-client").start();
    }

    private void handleConnectOrLogout() {
        if (myClientId != null && connection != null) {
            handleLogout();
        } else {
            handleConnect();
        }
    }

    private void handleLogout() {
        voluntaryLogout = true;
        connectButton.setEnabled(false);
        if (connection != null) {
            connection.disconnect();
        }
    }

    private void handleDisconnected() {
        SwingUtilities.invokeLater(() -> {
            if (pendingAuthError != null) {
                setStatus(pendingAuthError, true);
                pendingAuthError = null;
            } else if (voluntaryLogout) {
                setStatus(Messages.get().t("logged_out"), false);
                voluntaryLogout = false;
            } else {
                setStatus(Messages.get().t("disconnected"), true);
            }
            connection = null;
            connectButton.setText(Messages.get().t("login"));
            connectButton.setEnabled(true);
            registerButton.setEnabled(true);
            hostField.setEnabled(true);
            portField.setEnabled(true);
            usernameField.setEnabled(true);
            passwordField.setEnabled(true);
            setGroupControlsEnabled(false);

            myClientId = null;
            conversationListModel.clear();
            conversationNames.clear();
            conversationHistory.clear();
            unreadConversations.clear();
            historyLoadedConversations.clear();
            downloadedFilesCache.clear();
            pendingFileActions.clear();
            groupLeaders.clear();
            groupMembersRaw.clear();
            onlineUsersRaw = "";
            memberListModel.clear();
            memberPanelContainer.setVisible(false);
            currentConversationId = null;
            messagesPanel.removeAll();
            messagesPanel.revalidate();
            messagesPanel.repaint();
            chatHeaderLabel.setText(Messages.get().t("not_connected_hint"));
            myInfoLabel.setIcon(null);
            myInfoLabel.setText(Messages.get().t("not_connected"));
            setTitle(Messages.get().t("client_title"));
        });
    }

    // ---------- Nhận file từ server ----------

    private void handleFileReceived(String raw, byte[] data) {
        SwingUtilities.invokeLater(() -> {
            String[] head = Protocol.parse(raw, 2);
            String cmd = head[0];
            String rest = head.length > 1 ? head[1] : "";

            if (Protocol.FILE.equals(cmd)) {
                String[] parts = Protocol.parse(rest, 2);
                if (parts.length < 2) return;
                String sender = parts[0];
                String filename = parts[1];
                boolean mine = sender.equals(usernameField.getText().trim());
                if (!mine) {
                    addMessage(GENERAL_CHAT_ID, new ChatMessage(sender, filename, data, false));
                }
            } else if (Protocol.GROUP_FILE.equals(cmd)) {
                String[] parts = Protocol.parse(rest, 3);
                if (parts.length < 3) return;
                String groupId = parts[0];
                String sender = parts[1];
                String filename = parts[2];
                boolean mine = sender.equals(usernameField.getText().trim());
                ensureConversation(groupId, conversationNames.getOrDefault(groupId, groupId));
                if (!mine) {
                    addMessage(groupId, new ChatMessage(sender, filename, data, false));
                }
            } else if (Protocol.PRIVATE_FILE.equals(cmd)) {
                // PRIVATE_FILE:<senderId>:<senderName>:<senderIp>:<filename>
                String[] parts = Protocol.parse(rest, 4);
                if (parts.length < 4) return;
                String senderId = parts[0];
                String senderName = parts[1];
                String senderIp = parts[2];
                String filename = parts[3];
                String convId = "PM:" + senderId;
                ensureConversation(convId, "💬 " + senderName + " [" + senderIp + "]");
                addMessage(convId, new ChatMessage(senderName + "  [" + senderIp + "]", filename, data, false));
                setStatus(Messages.get().t("pm_received", senderName, senderIp), false);
            } else if (Protocol.FILE_DOWNLOAD_RESP.equals(cmd)) {
                // FILE_DOWNLOAD_RESP:<fileId>:<filename>
                String[] parts = Protocol.parse(rest, 2);
                if (parts.length < 2) return;
                try {
                    long fileId = Long.parseLong(parts[0]);
                    String filename = parts[1];
                    downloadedFilesCache.put(fileId, data);
                    String action = pendingFileActions.remove(fileId);
                    if ("PLAY".equals(action)) {
                        AudioRecorder.play(data);
                    } else if ("SAVE".equals(action)) {
                        saveFile(filename, data);
                    }
                    setStatus(" ", false);
                } catch (NumberFormatException ignored) {
                }
            }
        });
    }

    // ---------- Nhận tin từ server ----------

    private void handleServerMessage(String raw) {
        String[] head = Protocol.parse(raw, 2);
        String cmd = head[0];
        String rest = head.length > 1 ? head[1] : "";

        SwingUtilities.invokeLater(() -> {
            switch (cmd) {
                case Protocol.LOGIN_OK -> {
                    myClientId = rest;
                    String myUsername = usernameField.getText().trim();
                    myInfoLabel.setIcon(new AvatarIcon(firstLetter(myUsername), COLOR_MINE, 28));
                    myInfoLabel.setText(myUsername + "  (" + myClientId + ")");
                    setTitle(Messages.get().t("client_title_user", myUsername));
                    connectButton.setText(Messages.get().t("logout"));
                    connectButton.setEnabled(true);
                    setGroupControlsEnabled(true);
                    ensureConversation(GENERAL_CHAT_ID, Messages.get().t("general_chat"));
                    historyLoadedConversations.add(GENERAL_CHAT_ID);
                    selectConversation(GENERAL_CHAT_ID);
                    setStatus(Messages.get().t("logged_in", myClientId), false);
                    // Đồng bộ ngôn ngữ tài khoản hiện tại lên server + yêu cầu lịch sử chat chung
                    connection.send(Protocol.build(Protocol.SET_LANG, Messages.get().getLanguage().code));
                    connection.send(Protocol.build(Protocol.HISTORY_REQ, GENERAL_CHAT_ID));
                }
                case Protocol.PM_CONTACTS -> {
                    Map<String, String> partners = parseMembers(rest);
                    for (Map.Entry<String, String> e : partners.entrySet()) {
                        ensureConversation("PM:" + e.getKey(), "💬 " + e.getValue());
                    }
                }
                case Protocol.MSG -> receiveMessage(GENERAL_CHAT_ID, rest);
                case Protocol.GROUP_MSG -> {
                    String[] p = Protocol.parse(rest, 2);
                    String groupId = p[0];
                    String content = p.length > 1 ? p[1] : "";
                    ensureConversation(groupId, conversationNames.getOrDefault(groupId, groupId));
                    receiveMessage(groupId, content);
                }
                case Protocol.GROUP_CREATED -> {
                    String[] p = Protocol.parse(rest, 2);
                    String groupId = p[0];
                    String name = p.length > 1 ? p[1] : groupId;
                    ensureConversation(groupId, name);
                    historyLoadedConversations.add(groupId);
                    selectConversation(groupId);
                    setStatus(Messages.get().t("group_created", name), false);
                }
                case Protocol.GROUP_UPDATED -> handleGroupUpdated(rest);
                case Protocol.GROUP_NOTICE -> {
                    String[] p = Protocol.parse(rest, 2);
                    if (p.length == 2 && conversationNames.containsKey(p[0])) {
                        addMessage(p[0], ChatMessage.system(p[1]));
                    }
                }
                case Protocol.ONLINE_LIST -> {
                    onlineUsersRaw = rest;
                    if (GENERAL_CHAT_ID.equals(currentConversationId)) refreshMemberPanel();
                }
                case Protocol.REMOVED_FROM_GROUP -> {
                    forgetGroup(rest);
                    setStatus(Messages.get().t("removed_from_group", rest), true);
                }
                case Protocol.DISSOLVE_GROUP -> {
                    forgetGroup(rest);
                    setStatus(Messages.get().t("group_dissolved", rest), true);
                }
                case Protocol.SYSTEM_MSG -> {
                    ensureConversation(GENERAL_CHAT_ID, Messages.get().t("general_chat"));
                    addMessage(GENERAL_CHAT_ID, ChatMessage.system(rest));
                    setStatus(Messages.get().t("system_prefix") + resolveI18nText(rest), false);
                }
                case Protocol.KICK_CLIENT ->
                        setStatus(Messages.get().t("kicked_by_admin"), true);
                case Protocol.PRIVATE_MSG -> {
                    // PRIVATE_MSG:<senderId>:<senderName>:<senderIp>:<senderLang>:<nội dung>
                    String[] p = Protocol.parse(rest, 5);
                    if (p.length < 4) return;
                    String senderId   = p[0];
                    String senderName = p[1];
                    String senderIp   = p[2];
                    String senderLang = p.length >= 5 ? p[3] : null;
                    String content    = p.length >= 5 ? p[4] : p[3];
                    boolean mine = senderId.equals(myClientId);
                    String convId = "PM:" + (mine ? currentPmPartnerId(rest) : senderId);
                    String defaultName = "💬 " + senderName + " [" + senderIp + "]";
                    String convName = mine
                            ? conversationNames.getOrDefault(convId, defaultName)
                            : defaultName;
                    ensureConversation(convId, convName);
                    addMessage(convId, new ChatMessage(
                            mine ? null : senderName + "  [" + senderIp + "]",
                            content, mine, senderLang));
                    if (!mine) setStatus(Messages.get().t("pm_received", senderName, senderIp), false);
                }
                case Protocol.ERROR -> {
                    String[] p = Protocol.parse(rest, 2);
                    String code = p[0];
                    String fallback = p.length > 1 ? p[1] : rest;
                    String errText = Messages.get().t("error_prefix") + formatError(code, fallback);
                    setStatus(errText, true);
                    // Nếu đang đăng nhập thất bại (chưa nhận LOGIN_OK) -> đóng kết nối để người dùng nhập lại
                    if (myClientId == null) {
                        pendingAuthError = errText;
                        if (connection != null) connection.disconnect();
                    }
                }
                case Protocol.HISTORY_RESP -> handleHistoryResp(rest);
                default -> setStatus(raw, false);
            }
        });
    }


    private void handleGroupUpdated(String rest) {
        String[] p = Protocol.parse(rest, 4);
        if (p.length < 3) return;
        String groupId = p[0];
        String leaderId = p[1];
        String membersRaw = p[2];
        String groupName = p.length > 3 ? p[3] : conversationNames.getOrDefault(groupId, groupId);

        groupLeaders.put(groupId, leaderId);
        groupMembersRaw.put(groupId, membersRaw);
        ensureConversation(groupId, groupName);

        if (groupId.equals(currentConversationId)) refreshMemberPanel();
    }

    private Map<String, String> parseMembers(String raw) {
        Map<String, String> result = new LinkedHashMap<>();
        if (raw == null || raw.isEmpty()) return result;
        for (String entry : raw.split(",")) {
            String[] kv = entry.split("=", 2);
            if (kv.length == 2) result.put(kv[0], kv[1]);
        }
        return result;
    }

    private void forgetGroup(String groupId) {
        conversationNames.remove(groupId);
        conversationHistory.remove(groupId);
        unreadConversations.remove(groupId);
        historyLoadedConversations.remove(groupId);
        groupLeaders.remove(groupId);
        groupMembersRaw.remove(groupId);
        conversationListModel.removeElement(groupId);
        if (groupId.equals(currentConversationId)) {
            selectConversation(GENERAL_CHAT_ID);
        }
    }

    private void receiveMessage(String conversationId, String rawContent) {
        String sender  = null;
        String content = rawContent;
        int idx = rawContent.indexOf(": ");
        if (idx > 0) {
            sender  = rawContent.substring(0, idx);   // "vv [127.0.0.1|en]" hoặc "vv [|en]" hoặc "vv"
            content = rawContent.substring(idx + 2);
        }

        String myName = usernameField.getText().trim();
        boolean mine  = false;
        String displaySender = sender;
        String senderLang = null;

        if (sender != null) {
            // Tách "name [ip|lang]" → nameOnly, ip và senderLang
            int bracketIdx = sender.indexOf(" [");
            String senderName = (bracketIdx > 0) ? sender.substring(0, bracketIdx) : sender;
            mine = senderName.equals(myName);

            if (bracketIdx > 0 && sender.endsWith("]")) {
                String inside = sender.substring(bracketIdx + 2, sender.length() - 1);
                int barIdx = inside.indexOf('|');
                String ipPart = barIdx >= 0 ? inside.substring(0, barIdx) : inside;
                if (barIdx >= 0) {
                    senderLang = inside.substring(barIdx + 1);
                }
                if (!mine) {
                    displaySender = ipPart.isEmpty() ? senderName : senderName + "  [" + ipPart + "]";
                }
            }
            if (mine) {
                displaySender = null; // Bubble phải, không hiện label
            }
        }

        addMessage(conversationId, new ChatMessage(displaySender, content, mine, senderLang));
    }

    // ---------- Hội thoại / bong bóng chat ----------

    private void ensureConversation(String id, String displayName) {
        conversationNames.put(id, displayName);
        conversationHistory.computeIfAbsent(id, k -> new ArrayList<>());
        if (!conversationListModel.contains(id)) {
            if (GENERAL_CHAT_ID.equals(id)) {
                conversationListModel.add(0, id);
            } else {
                conversationListModel.addElement(id);
            }
        }
        conversationList.repaint();
    }

    private void selectConversation(String id) {
        conversationList.setSelectedValue(id, true);
        onConversationSelected();
    }

    private void onConversationSelected() {
        String id = conversationList.getSelectedValue();
        if (id == null) return;
        currentConversationId = id;
        unreadConversations.remove(id);
        conversationList.repaint();

        chatHeaderLabel.setText(conversationNames.getOrDefault(id, id));
        renderMessages(id);

        if (connection != null && myClientId != null && !historyLoadedConversations.contains(id)) {
            historyLoadedConversations.add(id);
            connection.send(Protocol.build(Protocol.HISTORY_REQ, id));
        }

        memberPanelContainer.setVisible(true);
        refreshMemberPanel();
        revalidate();
        repaint();
    }

    private void addMessage(String conversationId, ChatMessage msg) {
        conversationHistory.computeIfAbsent(conversationId, k -> new ArrayList<>()).add(msg);
        if (conversationId.equals(currentConversationId)) {
            appendBubble(msg);
        } else {
            unreadConversations.add(conversationId);
            conversationList.repaint();
        }
    }

    private void renderMessages(String conversationId) {
        messagesPanel.removeAll();
        for (ChatMessage msg : conversationHistory.getOrDefault(conversationId, new ArrayList<>())) {
            messagesPanel.add(createBubbleRow(msg));
        }
        messagesPanel.revalidate();
        messagesPanel.repaint();
        scrollChatToBottom();
    }

    private void appendBubble(ChatMessage msg) {
        messagesPanel.add(createBubbleRow(msg));
        messagesPanel.revalidate();
        messagesPanel.repaint();
        scrollChatToBottom();
    }

    private void scrollChatToBottom() {
        SwingUtilities.invokeLater(() -> {
            JScrollBar bar = messagesScrollPane.getVerticalScrollBar();
            bar.setValue(bar.getMaximum());
        });
    }

    private JPanel createBubbleRow(ChatMessage msg) {
        if (msg.system) return createSystemNoticeRow(msg.content);

        RoundedPanel bubble = new RoundedPanel(14, msg.mine ? COLOR_MINE : COLOR_OTHER);
        bubble.setLayout(new BoxLayout(bubble, BoxLayout.Y_AXIS));
        bubble.setBorder(new EmptyBorder(6, 10, 6, 10));

        if (msg.sender != null && !msg.mine) {
            // Tách "name  [ip]" thành 2 phần để render đẹp hơn
            JPanel senderRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 0));
            senderRow.setOpaque(false);
            senderRow.setAlignmentX(Component.LEFT_ALIGNMENT);

            int ipIdx = msg.sender.indexOf("  [");
            if (ipIdx > 0) {
                String name = msg.sender.substring(0, ipIdx);
                String ip   = msg.sender.substring(ipIdx + 2); // "[127.0.0.1]"
                JLabel nameLabel = new JLabel(name);
                nameLabel.setFont(nameLabel.getFont().deriveFont(Font.BOLD, 11f));
                nameLabel.setForeground(new Color(0, 102, 204));
                JLabel ipLabel = new JLabel(ip);
                ipLabel.setFont(ipLabel.getFont().deriveFont(Font.PLAIN, 10f));
                ipLabel.setForeground(new Color(160, 160, 160));
                senderRow.add(nameLabel);
                senderRow.add(ipLabel);
            } else {
                JLabel nameLabel = new JLabel(msg.sender);
                nameLabel.setFont(nameLabel.getFont().deriveFont(Font.BOLD, 11f));
                nameLabel.setForeground(new Color(80, 80, 80));
                senderRow.add(nameLabel);
            }
            bubble.add(senderRow);
        }

        if (msg.fileName != null) {
            JPanel filePanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
            filePanel.setOpaque(false);

            if (msg.fileName.endsWith(".wav")) {
                // Feature 2: tin nhắn thoại — hiện nút Phát + Lưu (hỗ trợ tải từ MySQL nếu là lịch sử)
                JLabel nameLabelFile = new JLabel(Messages.get().t("voice_msg_label") + msg.fileName);
                nameLabelFile.setForeground(msg.mine ? Color.WHITE : Color.BLACK);
                nameLabelFile.setFont(nameLabelFile.getFont().deriveFont(13f));
                JButton playBtn = new JButton(Messages.get().t("play_voice"));
                playBtn.setMargin(new Insets(2, 4, 2, 4));
                playBtn.addActionListener(e -> triggerFileAction(msg, "PLAY"));
                JButton saveBtn = new JButton(Messages.get().t("save"));
                saveBtn.setMargin(new Insets(2, 4, 2, 4));
                saveBtn.addActionListener(e -> triggerFileAction(msg, "SAVE"));
                filePanel.add(nameLabelFile);
                filePanel.add(playBtn);
                filePanel.add(saveBtn);
            } else {
                JLabel nameLabelFile = new JLabel("📁 " + msg.fileName);
                nameLabelFile.setForeground(msg.mine ? Color.WHITE : Color.BLACK);
                nameLabelFile.setFont(nameLabelFile.getFont().deriveFont(13f));
                JButton saveBtn = new JButton(Messages.get().t("save"));
                saveBtn.setMargin(new Insets(2, 4, 2, 4));
                saveBtn.addActionListener(e -> triggerFileAction(msg, "SAVE"));
                filePanel.add(nameLabelFile);
                filePanel.add(saveBtn);
            }

            filePanel.setAlignmentX(Component.LEFT_ALIGNMENT);
            bubble.add(filePanel);
        } else {
            // Chuyển emoji có sẵn thành <img src='...'> màu trong HTML để không phụ thuộc font OS/JDK
            String rich = EmojiRegistry.toRichHtml(msg.content, 18);
            String color = msg.mine ? "#ffffff" : "#000000";
            String html = "<html><body style='font-family: Dialog, Segoe UI Emoji; "
                    + "font-size: 11pt; color: " + color + "; width: 280px;'>"
                    + rich + "</body></html>";
            JLabel contentLabel = new JLabel(html);
            contentLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
            contentLabel.setMaximumSize(new Dimension(340, Integer.MAX_VALUE));
            bubble.add(contentLabel);

            // Vùng hiển thị bản dịch inline bên dưới tin nhắn gốc
            boolean sameLang = isSameLanguageAsMine(msg.senderLang);
            JLabel translatedLabel = new JLabel();
            translatedLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
            translatedLabel.setMaximumSize(new Dimension(340, Integer.MAX_VALUE));
            translatedLabel.setBorder(BorderFactory.createCompoundBorder(
                    new EmptyBorder(4, 0, 0, 0),
                    BorderFactory.createCompoundBorder(
                            BorderFactory.createMatteBorder(1, 0, 0, 0, new Color(205, 208, 214)),
                            new EmptyBorder(4, 0, 0, 0))));
            if (!sameLang && msg.showTranslation && msg.translatedText != null) {
                translatedLabel.setText(buildTranslatedHtml(msg));
                translatedLabel.setVisible(true);
            } else {
                translatedLabel.setVisible(false);
            }
            bubble.add(translatedLabel);

            JPanel wrapper = new JPanel();
            wrapper.setOpaque(false);
            wrapper.setLayout(new FlowLayout(msg.mine ? FlowLayout.RIGHT : FlowLayout.LEFT, 4, 3));
            wrapper.add(bubble);

            JPanel row = new JPanel(new BorderLayout());
            row.setOpaque(false);

            // Chỉ hiện biểu tượng dịch khi là tin người khác gửi, có chữ cái để dịch, và khác ngôn ngữ mình
            if (!msg.mine && !sameLang && hasTranslatableText(msg.content)) {
                JButton translateBtn = createTranslateButton(msg, translatedLabel, row);
                wrapper.add(translateBtn);
            }

            row.add(wrapper, msg.mine ? BorderLayout.EAST : BorderLayout.WEST);
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
            return row;
        }

        JPanel wrapper = new JPanel();
        wrapper.setOpaque(false);
        wrapper.setLayout(new FlowLayout(msg.mine ? FlowLayout.RIGHT : FlowLayout.LEFT, 0, 3));
        wrapper.add(bubble);

        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        row.add(wrapper, msg.mine ? BorderLayout.EAST : BorderLayout.WEST);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    private JButton createTranslateButton(ChatMessage msg, JLabel translatedLabel, JPanel row) {
        ImageIcon translateIcon = EmojiRegistry.getTranslateIcon(18);
        ImageIcon waitIcon = EmojiRegistry.getIcon("\u23F3", 16);
        JButton btn = translateIcon != null ? new JButton(translateIcon) : new JButton("🌐");
        if (translateIcon == null) btn.setFont(EMOJI_FONT.deriveFont(14f));
        btn.setFocusPainted(false);
        btn.setBorderPainted(false);
        btn.setContentAreaFilled(false);
        btn.setOpaque(true);
        btn.setBackground(Color.WHITE);
        btn.setBorder(new EmptyBorder(4, 6, 4, 6));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setToolTipText(msg.showTranslation
                ? Messages.get().t("translate_hide_tooltip")
                : Messages.get().t("translate_tooltip", Messages.get().getLanguage().displayName));

        btn.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseEntered(java.awt.event.MouseEvent e) {
                if (btn.isEnabled()) btn.setBackground(new Color(235, 243, 255));
            }
            @Override public void mouseExited(java.awt.event.MouseEvent e) {
                btn.setBackground(Color.WHITE);
            }
        });

        btn.addActionListener(e -> {
            Language targetLang = Messages.get().getLanguage();
            String targetCode = MessageTranslator.toApiCode(targetLang);

            // Đã dịch đúng ngôn ngữ hiện tại -> bấm để ẩn/hiện
            if (msg.translatedText != null && targetCode.equals(msg.translatedTargetCode)) {
                msg.showTranslation = !msg.showTranslation;
                translatedLabel.setVisible(msg.showTranslation);
                btn.setToolTipText(msg.showTranslation
                        ? Messages.get().t("translate_hide_tooltip")
                        : Messages.get().t("translate_tooltip", targetLang.displayName));
                row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
                messagesPanel.revalidate();
                messagesPanel.repaint();
                return;
            }

            // Chưa dịch (hoặc vừa đổi sang ngôn ngữ khác) -> gọi dịch nền
            btn.setEnabled(false);
            if (waitIcon != null) { btn.setText(""); btn.setIcon(waitIcon); } else { btn.setText("⏳"); }
            setStatus(Messages.get().t("translating"), false);

            new Thread(() -> {
                try {
                    MessageTranslator.TranslationResult res =
                            MessageTranslator.translate(msg.content, msg.senderLang, targetLang);
                    SwingUtilities.invokeLater(() -> {
                        msg.translatedText = res.translatedText;
                        msg.translatedSourceLang = res.sourceLang;
                        msg.translatedTargetCode = targetCode;
                        msg.showTranslation = true;

                        translatedLabel.setText(buildTranslatedHtml(msg));
                        translatedLabel.setVisible(true);
                        if (translateIcon != null) { btn.setText(""); btn.setIcon(translateIcon); } else { btn.setText("🌐"); }
                        btn.setEnabled(true);
                        btn.setToolTipText(Messages.get().t("translate_hide_tooltip"));

                        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
                        messagesPanel.revalidate();
                        messagesPanel.repaint();
                        setStatus(" ", false);
                    });
                } catch (Exception ex) {
                    SwingUtilities.invokeLater(() -> {
                        if (translateIcon != null) { btn.setText(""); btn.setIcon(translateIcon); } else { btn.setText("🌐"); }
                        btn.setEnabled(true);
                        setStatus(Messages.get().t("translate_error", ex.getMessage()), true);
                    });
                }
            }, "msg-translate").start();
        });
        return btn;
    }

    private static boolean hasTranslatableText(String text) {
        if (text == null || text.isBlank()) return false;
        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            if (Character.isLetter(cp)) return true;
            i += Character.charCount(cp);
        }
        return false;
    }

    private static boolean isSameLanguageAsMine(String senderLang) {
        if (senderLang == null || senderLang.isBlank()) return false;
        String myLang = Messages.get().getLanguage().code.toLowerCase();
        String s = senderLang.trim().toLowerCase();
        if (s.startsWith("zh")) s = "zh";
        if (myLang.startsWith("zh")) myLang = "zh";
        return s.equals(myLang);
    }

    private static String buildTranslatedHtml(ChatMessage msg) {
        return "<html><body style='font-family: Dialog, Segoe UI Emoji; "
                + "font-size: 10.5pt; color: #0f4c81; width: 280px;'>"
                + EmojiRegistry.toRichHtml(msg.translatedText, 16)
                + "</body></html>";
    }

    private JPanel createSystemNoticeRow(String text) {
        JLabel notice = new JLabel(resolveI18nText(text));
        notice.setFont(notice.getFont().deriveFont(Font.ITALIC, 11f));
        notice.setForeground(new Color(140, 140, 140));

        JPanel row = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 4));
        row.setOpaque(false);
        row.add(notice);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    /** Dịch chuỗi mã hóa @I18N:key|arg1|arg2... từ Server sang ngôn ngữ hiện tại của Client. */
    private static String resolveI18nText(String raw) {
        if (raw == null) return "";
        if (raw.startsWith("📡 @I18N:")) {
            return "📡 " + resolveI18nText(raw.substring("📡 ".length()));
        }
        if (!raw.startsWith("@I18N:")) return raw;
        String body = raw.substring("@I18N:".length());
        String[] parts = body.split("\\|");
        String key = parts[0];
        Object[] args = new Object[Math.max(0, parts.length - 1)];
        for (int i = 1; i < parts.length; i++) {
            args[i - 1] = parts[i];
        }
        return Messages.get().t(key, args);
    }

    /** Dịch mã lỗi server sang ngôn ngữ hiện tại của Client nếu có key tương ứng. */
    private static String formatError(String code, String fallback) {
        String key = "err_" + code;
        String translated = Messages.get().t(key);
        return key.equals(translated) ? fallback : translated;
    }

    private void saveFile(String defaultName, byte[] data) {
        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new File(defaultName));
        if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            try {
                Files.write(chooser.getSelectedFile().toPath(), data);
                JOptionPane.showMessageDialog(this, Messages.get().t("file_save_ok"));
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(this, Messages.get().t("file_save_error", ex.getMessage()),
                        Messages.get().t("error"), JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    // ---------- Gửi tin / thao tác nhóm ----------

    private void handleSendMessage() {
        // JTextPane getText() có thể có trailing newline từ Enter key — dùng trim()
        String content = messageField.getText().trim();
        if (content.isEmpty() || connection == null || currentConversationId == null) return;

        if (GENERAL_CHAT_ID.equals(currentConversationId)) {
            // Chat chung: gửi MSG
            connection.send(Protocol.build(Protocol.MSG, content));
        } else if (currentConversationId.startsWith("PM:")) {
            // Chat riêng: lấy clientId của người nhận từ convId "PM:<targetId>"
            String targetId = currentConversationId.substring(3);
            connection.send(Protocol.build(Protocol.PRIVATE_MSG, targetId, content));
        } else {
            // Chat nhóm
            connection.send(Protocol.build(Protocol.GROUP_MSG, currentConversationId, content));
        }
        messageField.setText("");
    }

    /** Khi Server echo lại PRIVATE_MSG của chính mình, lấy targetId từ raw payload.
     *  Payload server gửi: PRIVATE_MSG:<senderId>:<senderName>:<senderIp>:<nội dung>
     *  Khi ta là người gửi, partner chính là currentConversationId đang mở (PM:<targetId>). */
    private String currentPmPartnerId(String rest) {
        // rest = <senderId>:<senderName>:<senderIp>:<nội dung>
        // Nếu ta đang gửi, currentConversationId đã là "PM:<targetId>" → lấy phần sau "PM:"
        if (currentConversationId != null && currentConversationId.startsWith("PM:")) {
            return currentConversationId.substring(3);
        }
        // Fallback: dùng senderId (phần đầu tiên của rest)
        return Protocol.parse(rest, 2)[0];
    }

    // ── Feature 1A: UDP Server Discovery ─────────────────────────────────────

    /** Mở dialog tìm server UDP trong mạng LAN. */
    private void handleDiscoverServers() {
        int udpPort;
        try {
            udpPort = Integer.parseInt(portField.getText().trim()) + 1;
        } catch (NumberFormatException e) {
            udpPort = 2027; // mặc định khi port field không hợp lệ
        }
        final int finalUdpPort = udpPort;
        setStatus(Messages.get().t("discovering"), false);
        discoverButton.setEnabled(false);

        new Thread(() -> {
            java.util.List<String> found = ChatClientConnection.discoverServers(finalUdpPort, 2000);
            SwingUtilities.invokeLater(() -> {
                discoverButton.setEnabled(true);
                if (found.isEmpty()) {
                    JOptionPane.showMessageDialog(ClientGUI.this,
                            Messages.get().t("discover_none"),
                            Messages.get().t("discover_title"),
                            JOptionPane.INFORMATION_MESSAGE);
                } else {
                    // Hiện dialog cho người dùng chọn server
                    String[] options = found.toArray(new String[0]);
                    String selected = (String) JOptionPane.showInputDialog(
                            ClientGUI.this,
                            Messages.get().t("discover_select"),
                            Messages.get().t("discover_title"),
                            JOptionPane.QUESTION_MESSAGE,
                            null,
                            options,
                            options[0]);
                    if (selected != null) {
                        // Nếu đang đăng nhập server cũ thì đăng xuất trước khi đổi sang server mới
                        if (myClientId != null && connection != null) {
                            handleLogout();
                        }
                        // Auto-fill host:port và đổi chữ nút sang "Đổi server"
                        String[] parts = selected.split(":", 2);
                        if (parts.length == 2) {
                            hostField.setText(parts[0]);
                            portField.setText(parts[1]);
                            serverDiscovered = true;
                            discoverButton.setText(Messages.get().t("change_server"));
                        }
                    }
                }
                setStatus(" ", false);
            });
        }, "udp-discover-client").start();
    }

    // ── Feature 1B: Multicast notification display ────────────────────────────

    /** Hiển thị thông báo multicast như tin hệ thống nghiêng trong chat chung. */
    private void handleMulticastMessage(String msg) {
        ensureConversation(GENERAL_CHAT_ID, Messages.get().t("general_chat"));
        addMessage(GENERAL_CHAT_ID, ChatMessage.system("📡 " + msg));
    }

    // ── Feature 2: Audio mic button ───────────────────────────────────────────

    /** Bắt đầu hoặc dừng ghi âm khi click nút mic. */
    private void handleMicButton() {
        if (!recording) {
            // Bắt đầu ghi âm
            try {
                recorder = new AudioRecorder();
                recorder.startRecording();
                recording = true;
                ImageIcon stopIcon = EmojiRegistry.getIcon("\uD83D\uDD34", 18);
                if (stopIcon != null) {
                    micButton.setText("");
                    micButton.setIcon(stopIcon);
                } else {
                    micButton.setText(Messages.get().t("mic_stop"));
                }
                micButton.setToolTipText(Messages.get().t("mic_tooltip_stop"));
                micButton.setForeground(Color.RED);
            } catch (javax.sound.sampled.LineUnavailableException e) {
                JOptionPane.showMessageDialog(this,
                        Messages.get().t("mic_unavailable", e.getMessage()),
                        Messages.get().t("error"), JOptionPane.ERROR_MESSAGE);
            }
        } else {
            // Dừng ghi âm và gửi file
            recording = false;
            ImageIcon startIcon = EmojiRegistry.getIcon("\uD83C\uDFA4", 18);
            if (startIcon != null) {
                micButton.setText("");
                micButton.setIcon(startIcon);
            } else {
                micButton.setText(Messages.get().t("mic_start"));
            }
            micButton.setToolTipText(Messages.get().t("mic_tooltip_start"));
            micButton.setForeground(null);

            byte[] wavData = recorder.stopRecording();
            if (wavData.length == 0 || connection == null || currentConversationId == null) return;
            if (wavData.length > 10 * 1024 * 1024) {
                JOptionPane.showMessageDialog(this, Messages.get().t("file_too_large"),
                        Messages.get().t("error"), JOptionPane.ERROR_MESSAGE);
                return;
            }
            String filename = "voice_" + System.currentTimeMillis() + ".wav";
            if (GENERAL_CHAT_ID.equals(currentConversationId)) {
                connection.sendFile(filename, wavData);
            } else if (currentConversationId.startsWith("PM:")) {
                connection.sendPrivateFile(currentConversationId.substring(3), filename, wavData);
            } else {
                connection.sendGroupFile(currentConversationId, filename, wavData);
            }
            addMessage(currentConversationId,
                    new ChatMessage(usernameField.getText().trim(), filename, wavData, true));
        }
    }

    private void triggerFileAction(ChatMessage msg, String action) {
        byte[] data = msg.fileData != null ? msg.fileData
                : (msg.fileId > 0 ? downloadedFilesCache.get(msg.fileId) : null);
        if (data != null) {
            if ("PLAY".equals(action)) {
                try {
                    AudioRecorder.play(data);
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(ClientGUI.this,
                            Messages.get().t("audio_error", ex.getMessage()),
                            Messages.get().t("error"), JOptionPane.ERROR_MESSAGE);
                }
            } else {
                saveFile(msg.fileName, data);
            }
        } else if (msg.fileId > 0 && connection != null) {
            pendingFileActions.put(msg.fileId, action);
            setStatus(Messages.get().t("loading_file"), false);
            connection.send(Protocol.build(Protocol.FILE_DOWNLOAD_REQ, String.valueOf(msg.fileId)));
        }
    }

    // ── Feature 3: Chat history (từ MySQL) ────────────────────────────────────

    /**
     * Xử lý phản hồi lịch sử từ server.
     * HISTORY_RESP:<conversationId>:<comma-separated entries>
     * Mỗi entry: chatType|senderId|b64(senderName)|senderIp|b64(timestamp)|fileId|b64(fileName)|b64(content)
     */
    private void handleHistoryResp(String rest) {
        String[] parts = Protocol.parse(rest, 2);
        if (parts.length < 2) return;
        String conversationId = parts[0];
        String encoded = parts[1];
        if (encoded.isEmpty()) return;

        ensureConversation(conversationId, conversationNames.getOrDefault(conversationId,
                conversationId.equals(GENERAL_CHAT_ID) ? Messages.get().t("general_chat") : conversationId));

        List<ChatMessage> loaded = new ArrayList<>();
        String[] entries = encoded.split(",");
        for (String entry : entries) {
            if (entry.isBlank()) continue;
            String[] fields = entry.split("\\|", 9);
            if (fields.length < 8) continue;

            String senderId = fields[1];
            String senderName = decodeB64(fields[2]);
            String senderIp = fields[3];
            String senderLang;
            String timestamp;
            long fileId = 0;
            String fileName;
            String content;
            if (fields.length >= 9) {
                senderLang = fields[4];
                timestamp = decodeB64(fields[5]);
                try { fileId = Long.parseLong(fields[6]); } catch (NumberFormatException ignored) {}
                fileName = decodeB64(fields[7]);
                content = decodeB64(fields[8]);
            } else {
                senderLang = null;
                timestamp = decodeB64(fields[4]);
                try { fileId = Long.parseLong(fields[5]); } catch (NumberFormatException ignored) {}
                fileName = decodeB64(fields[6]);
                content = decodeB64(fields[7]);
            }

            boolean mine = senderId.equals(myClientId);
            String displaySender = null;
            if (!mine) {
                if (!senderIp.isEmpty() && !"?".equals(senderIp)) {
                    displaySender = senderName + "  [" + senderIp + (timestamp.isEmpty() ? "" : " · " + timestamp) + "]";
                } else {
                    displaySender = senderName + (timestamp.isEmpty() ? "" : " (" + timestamp + ")");
                }
            }

            if (fileId > 0 && !fileName.isEmpty()) {
                loaded.add(ChatMessage.historicalFile(displaySender, fileName, fileId, mine));
            } else {
                loaded.add(new ChatMessage(displaySender, content, mine, senderLang));
            }
        }

        if (!loaded.isEmpty()) {
            List<ChatMessage> list = conversationHistory.computeIfAbsent(conversationId, k -> new ArrayList<>());
            List<ChatMessage> combined = new ArrayList<>(loaded);
            combined.addAll(list);
            conversationHistory.put(conversationId, combined);
            if (conversationId.equals(currentConversationId)) {
                renderMessages(conversationId);
            }
        }
    }

    private static String decodeB64(String b64) {
        if (b64 == null || b64.isEmpty()) return "";
        try {
            return new String(Base64.getDecoder().decode(b64), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    private void handleSendFile() {
        if (connection == null || currentConversationId == null) return;
        JFileChooser chooser = new JFileChooser();
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File file = chooser.getSelectedFile();
            if (file.length() > 10 * 1024 * 1024) {
                JOptionPane.showMessageDialog(this, Messages.get().t("file_too_large"),
                        Messages.get().t("error"), JOptionPane.ERROR_MESSAGE);
                return;
            }
            try {
                byte[] data = Files.readAllBytes(file.toPath());
                String filename = file.getName();
                if (GENERAL_CHAT_ID.equals(currentConversationId)) {
                    connection.sendFile(filename, data);
                } else if (currentConversationId.startsWith("PM:")) {
                    connection.sendPrivateFile(currentConversationId.substring(3), filename, data);
                } else {
                    connection.sendGroupFile(currentConversationId, filename, data);
                }
                addMessage(currentConversationId, new ChatMessage(usernameField.getText().trim(), filename, data, true));
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(this, Messages.get().t("file_read_error", ex.getMessage()),
                        Messages.get().t("error"), JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    private void handleCreateGroup() {
        String name = JOptionPane.showInputDialog(this, Messages.get().t("group_name_prompt"));
        if (name == null || name.trim().isEmpty() || connection == null) return;
        connection.send(Protocol.build(Protocol.CREATE_GROUP, name.trim()));
    }

    private void handleAddMember() {
        if (currentConversationId == null || GENERAL_CHAT_ID.equals(currentConversationId) || connection == null) return;

        Map<String, String> online = parseMembers(onlineUsersRaw);
        Map<String, String> inGroup = parseMembers(groupMembersRaw.get(currentConversationId));

        List<String> available = new ArrayList<>();
        for (Map.Entry<String, String> e : online.entrySet()) {
            if (!inGroup.containsKey(e.getKey())) {
                available.add(e.getKey() + " — " + e.getValue());
            }
        }

        if (available.isEmpty()) {
            JOptionPane.showMessageDialog(this, Messages.get().t("no_users_to_add"),
                    Messages.get().t("notice"), JOptionPane.INFORMATION_MESSAGE);
            return;
        }

        String selected = (String) JOptionPane.showInputDialog(
                this,
                Messages.get().t("choose_user"),
                Messages.get().t("add_member_title"),
                JOptionPane.QUESTION_MESSAGE,
                null,
                available.toArray(),
                available.get(0)
        );

        if (selected != null) {
            String targetId = selected.split(" — ")[0];
            connection.send(Protocol.build(Protocol.ADD_MEMBER, currentConversationId, targetId));
        }
    }

    private void handleKickMember() {
        String selectedMember = memberList.getSelectedValue();
        if (currentConversationId == null || GENERAL_CHAT_ID.equals(currentConversationId)
                || selectedMember == null || connection == null) return;
        String targetId = selectedMember.split(" — ")[0];
        connection.send(Protocol.build(Protocol.KICK_MEMBER, currentConversationId, targetId));
    }

    private void handleLeaveGroup() {
        if (currentConversationId == null || GENERAL_CHAT_ID.equals(currentConversationId) || connection == null) return;
        connection.send(Protocol.build(Protocol.LEAVE_GROUP, currentConversationId));
    }

    private void setGroupControlsEnabled(boolean enabled) {
        createGroupButton.setEnabled(enabled);
        addMemberButton.setEnabled(enabled);
        leaveGroupButton.setEnabled(enabled);
    }

    private void refreshMemberPanel() {
        memberListModel.clear();
        kickMemberButton.setEnabled(false);
        if (currentConversationId == null) return;

        if (GENERAL_CHAT_ID.equals(currentConversationId)) {
            addMemberButton.setEnabled(false);
            leaveGroupButton.setEnabled(false);
            Map<String, String> online = parseMembers(onlineUsersRaw);
            for (Map.Entry<String, String> e : online.entrySet()) {
                String tag = e.getKey().equals(myClientId) ? Messages.get().t("you_tag") : "";
                memberListModel.addElement(e.getKey() + " — " + e.getValue() + tag);
            }
            // Hiện số người online trong tiêu đề border
            memberList.setBorder(BorderFactory.createTitledBorder(
                    Messages.get().t("online_count", online.size())));
            return;
        }

        addMemberButton.setEnabled(true);
        leaveGroupButton.setEnabled(true);

        String raw = groupMembersRaw.get(currentConversationId);
        if (raw == null || raw.isEmpty()) {
            memberList.setBorder(BorderFactory.createTitledBorder(Messages.get().t("members")));
            return;
        }

        String leaderId = groupLeaders.get(currentConversationId);
        Map<String, String> members = parseMembers(raw);
        for (Map.Entry<String, String> e : members.entrySet()) {
            String tag = e.getKey().equals(leaderId) ? Messages.get().t("leader_tag") : "";
            memberListModel.addElement(e.getKey() + " — " + e.getValue() + tag);
        }
        // Hiện số thành viên nhóm trong tiêu đề border
        memberList.setBorder(BorderFactory.createTitledBorder(
                Messages.get().t("members_count", members.size())));

        kickMemberButton.setEnabled(myClientId != null && myClientId.equals(leaderId));
    }

    private void setStatus(String text, boolean isError) {
        statusLabel.setText(text);
        statusLabel.setForeground(isError ? new Color(200, 40, 40) : new Color(90, 90, 90));
    }

    // ---------- Lớp hỗ trợ vẽ giao diện ----------

    private static class ChatMessage {
        final String sender; // null nếu không tách được sender hoặc là tin hệ thống
        final String content;
        final boolean mine;
        final boolean system;
        final String fileName;
        final byte[] fileData;
        final long fileId;
        final String senderLang; // ngôn ngữ tài khoản người gửi lúc gửi (vi/en/ja/zh)
        String translatedText;
        String translatedSourceLang;
        String translatedTargetCode;
        boolean showTranslation;

        ChatMessage(String sender, String content, boolean mine) {
            this(sender, content, mine, false, null, null, 0, null);
        }

        ChatMessage(String sender, String content, boolean mine, String senderLang) {
            this(sender, content, mine, false, null, null, 0, senderLang);
        }

        ChatMessage(String sender, String content, boolean mine, boolean system) {
            this(sender, content, mine, system, null, null, 0, null);
        }

        ChatMessage(String sender, String fileName, byte[] fileData, boolean mine) {
            this(sender, Messages.get().t("file_sent", fileName), mine, false, fileName, fileData, 0, null);
        }

        private ChatMessage(String sender, String content, boolean mine, boolean system,
                            String fileName, byte[] fileData, long fileId, String senderLang) {
            this.sender = sender;
            this.content = content;
            this.mine = mine;
            this.system = system;
            this.fileName = fileName;
            this.fileData = fileData;
            this.fileId = fileId;
            this.senderLang = senderLang;
        }

        static ChatMessage historicalFile(String sender, String fileName, long fileId, boolean mine) {
            return new ChatMessage(sender, Messages.get().t("file_sent", fileName), mine, false, fileName, null, fileId, null);
        }

        static ChatMessage system(String content) {
            return new ChatMessage(null, content, false, true, null, null, 0, null);
        }
    }

    private static class RoundedPanel extends JPanel {
        private final int radius;
        private final Color bgColor;

        RoundedPanel(int radius, Color bgColor) {
            this.radius = radius;
            this.bgColor = bgColor;
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(bgColor);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), radius, radius);
            g2.dispose();
            super.paintComponent(g);
        }
    }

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

    private class ConversationCellRenderer extends JPanel implements ListCellRenderer<String> {
        private final JLabel avatarLabel = new JLabel();
        private final JLabel nameLabel = new JLabel();
        private final JLabel unreadDot = new JLabel("●");

        ConversationCellRenderer() {
            setLayout(new BorderLayout(8, 0));
            setBorder(new EmptyBorder(6, 8, 6, 8));
            unreadDot.setForeground(COLOR_MINE);
            add(avatarLabel, BorderLayout.WEST);
            add(nameLabel, BorderLayout.CENTER);
            add(unreadDot, BorderLayout.EAST);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends String> list, String id,
                                                      int index, boolean isSelected, boolean cellHasFocus) {
            String name = conversationNames.getOrDefault(id, id);
            avatarLabel.setIcon(new AvatarIcon(firstLetter(name), colorForConversation(id), 34));
            nameLabel.setText(name);
            nameLabel.setFont(nameLabel.getFont().deriveFont(
                    unreadConversations.contains(id) ? Font.BOLD : Font.PLAIN, 13f));
            unreadDot.setVisible(unreadConversations.contains(id));
            setBackground(isSelected ? COLOR_SELECTED : Color.WHITE);
            setOpaque(true);
            return this;
        }
    }

    private static String firstLetter(String name) {
        return name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase();
    }

    private static Color colorForConversation(String id) {
        if (GENERAL_CHAT_ID.equals(id)) return new Color(0, 132, 255);
        return AVATAR_PALETTE[Math.abs(id.hashCode()) % AVATAR_PALETTE.length];
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new ClientGUI().setVisible(true));
    }
}