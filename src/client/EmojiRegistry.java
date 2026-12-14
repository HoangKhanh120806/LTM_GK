package client;

import javax.swing.ImageIcon;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import java.awt.Image;
import java.io.File;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Cung cấp danh mục emoji (dùng mã escape Unicode an toàn) và tải icon PNG màu
 * cục bộ từ thư mục resources/emojis/ để hiển thị màu sắc đồng nhất trên mọi JDK/Windows.
 */
public final class EmojiRegistry {

    private static final String EMOJI_DIR = "resources/emojis";
    private static final Map<String, ImageIcon> ICON_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, String> URL_CACHE = new ConcurrentHashMap<>();
    private static final AtomicLong ICON_SEQ = new AtomicLong();

    /** Danh mục emoji — phần tử [0] là icon của tab, các phần tử sau là emoji trong tab. */
    public static final String[][] CATEGORIES = {
        {"\uD83D\uDE00",
         "\uD83D\uDE00","\uD83D\uDE02","\uD83E\uDD23","\uD83D\uDE0D","\uD83D\uDE0E",
         "\uD83D\uDE22","\uD83D\uDE21","\uD83D\uDE0A","\uD83D\uDE04","\uD83D\uDE06",
         "\uD83D\uDE2D","\uD83D\uDE24","\uD83E\uDD14","\uD83D\uDE34","\uD83E\uDD17",
         "\uD83E\uDD70","\uD83D\uDE18","\uD83D\uDE1C","\uD83D\uDE05","\uD83D\uDE07",
         "\uD83D\uDE08","\uD83D\uDC7B","\uD83D\uDE31","\uD83E\uDD73","\uD83E\uDD29",
         "\uD83D\uDE0F","\uD83D\uDE12","\uD83D\uDE44","\uD83D\uDE2C","\uD83E\uDD7A"},
        {"\uD83D\uDC4D",
         "\uD83D\uDC4D","\uD83D\uDC4E","\uD83D\uDC4B","\uD83D\uDE4C","\uD83E\uDD1D",
         "\uD83D\uDCAA","\uD83D\uDE4F","\uD83D\uDC4F","\u270C\uFE0F","\uD83E\uDD1E",
         "\uD83E\uDD1F","\uD83E\uDD18","\uD83D\uDC4C","\uD83E\uDD0F","\uD83D\uDC48",
         "\uD83D\uDC49","\uD83D\uDC46","\uD83D\uDC47","\u261D\uFE0F","\u270B"},
        {"\u2764\uFE0F",
         "\u2764\uFE0F","\uD83E\uDDE1","\uD83D\uDC9B","\uD83D\uDC9A","\uD83D\uDC99",
         "\uD83D\uDC9C","\uD83D\uDDA4","\uD83E\uDD0D","\uD83D\uDC94","\uD83D\uDC95",
         "\uD83D\uDC9E","\uD83D\uDC93","\uD83D\uDC97","\uD83D\uDC96","\uD83D\uDC98",
         "\uD83D\uDC9D","\uD83D\uDC9F","\uD83D\uDD25","\u2B50","\uD83C\uDF1F"},
        {"\uD83C\uDF89",
         "\uD83C\uDF89","\uD83C\uDF8A","\uD83C\uDF88","\uD83C\uDF81","\uD83C\uDF80",
         "\uD83C\uDFC6","\uD83E\uDD47","\uD83C\uDFAF","\uD83D\uDE80","\uD83D\uDCA1",
         "\uD83D\uDCAF","\u2705","\u274C","\u26A1","\uD83D\uDCA5",
         "\uD83C\uDF08","\uD83C\uDF0A","\uD83C\uDF38","\uD83C\uDF40","\uD83C\uDFB5"},
        {"\uD83C\uDF55",
         "\uD83C\uDF55","\uD83C\uDF54","\uD83C\uDF5F","\uD83C\uDF2E","\uD83C\uDF5C",
         "\uD83C\uDF63","\uD83C\uDF66","\uD83C\uDF82","\uD83C\uDF69","\u2615",
         "\uD83E\uDDCB","\uD83C\uDF7A","\uD83E\uDD64","\uD83C\uDF4E","\uD83C\uDF4A",
         "\uD83C\uDF4B","\uD83C\uDF47","\uD83C\uDF53","\uD83E\uDD51","\uD83C\uDF3D"}
    };

    private EmojiRegistry() {}

    /** Chuyển chuỗi emoji (vd "😀" hoặc "❤️") thành mã file Twemoji (vd "1f600", "2764"). */
    public static String toHexCode(String emoji) {
        if (emoji == null || emoji.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < emoji.length()) {
            int cp = emoji.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == 0xFE0F) continue;
            if (sb.length() > 0) sb.append('-');
            sb.append(Integer.toHexString(cp));
        }
        return sb.toString();
    }

    /** Tìm URL file PNG của mã codepoint (ưu tiên thư mục resources/emojis, fallback classpath). */
    public static String getAssetUrl(String hexCode) {
        if (hexCode == null || hexCode.isEmpty()) return null;
        return URL_CACHE.computeIfAbsent(hexCode, code -> {
            File file = new File(EMOJI_DIR, code + ".png");
            if (file.exists() && file.isFile()) {
                try {
                    return file.toURI().toURL().toExternalForm();
                } catch (MalformedURLException ignored) {
                }
            }
            URL res = EmojiRegistry.class.getResource("/emojis/" + code + ".png");
            return res != null ? res.toExternalForm() : "";
        });
    }

    /** Trả về ImageIcon đã scale mượt tới kích thước {@code size x size}, hoặc null nếu không có file. */
    public static ImageIcon getIcon(String emoji, int size) {
        String hex = toHexCode(emoji);
        if (hex.isEmpty()) return null;
        String cacheKey = hex + "@" + size;
        ImageIcon cached = ICON_CACHE.get(cacheKey);
        if (cached != null) return cached;

        String urlStr = getAssetUrl(hex);
        if (urlStr == null || urlStr.isEmpty()) return null;
        try {
            ImageIcon raw = new ImageIcon(URI.create(urlStr).toURL());
            if (raw.getIconWidth() <= 0) return null;
            Image scaled = raw.getImage().getScaledInstance(size, size, Image.SCALE_SMOOTH);
            ImageIcon icon = new ImageIcon(scaled);
            ICON_CACHE.put(cacheKey, icon);
            return icon;
        } catch (Exception e) {
            return null;
        }
    }

    /** Tải icon nút dịch Google Translate từ resources/icons/translate.png (fallback sang 🌐). */
    public static ImageIcon getTranslateIcon(int size) {
        String cacheKey = "__translate__@" + size;
        ImageIcon cached = ICON_CACHE.get(cacheKey);
        if (cached != null) return cached;

        String urlStr = null;
        File file = new File("resources/icons/translate.png");
        if (file.exists() && file.isFile()) {
            try {
                urlStr = file.toURI().toURL().toExternalForm();
            } catch (MalformedURLException ignored) {
            }
        }
        if (urlStr == null) {
            URL res = EmojiRegistry.class.getResource("/icons/translate.png");
            if (res != null) urlStr = res.toExternalForm();
        }
        if (urlStr != null) {
            try {
                ImageIcon raw = new ImageIcon(URI.create(urlStr).toURL());
                if (raw.getIconWidth() > 0) {
                    Image scaled = raw.getImage().getScaledInstance(size, size, Image.SCALE_SMOOTH);
                    ImageIcon icon = new ImageIcon(scaled);
                    ICON_CACHE.put(cacheKey, icon);
                    return icon;
                }
            } catch (Exception ignored) {
            }
        }
        return getIcon("\uD83C\uDF10", size);
    }

    /** Tạo AttributeSet chứa icon cho JTextPane (gắn uid riêng để bấm 2 lần liền không bị gộp thành 1 icon). */
    public static SimpleAttributeSet textPaneIconAttr(String emoji, int size) {
        ImageIcon icon = getIcon(emoji, size);
        if (icon == null) return null;
        SimpleAttributeSet attr = new SimpleAttributeSet();
        StyleConstants.setIcon(attr, icon);
        attr.addAttribute("emoji_uid", ICON_SEQ.incrementAndGet());
        return attr;
    }

    /**
     * Chuyển văn bản thuần thành HTML an toàn, đồng thời thay các emoji có sẵn file PNG
     * thành thẻ &lt;img&gt; màu để hiển thị đẹp trong bong bóng chat Swing.
     */
    public static String toRichHtml(String text, int emojiSize) {
        if (text == null) return "";
        StringBuilder sb = new StringBuilder(text.length() * 2);
        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            int charCount = Character.charCount(cp);

            // Gộp variation selector U+FE0F đi kèm (nếu có)
            int nextIdx = i + charCount;
            if (nextIdx < text.length() && text.codePointAt(nextIdx) == 0xFE0F) {
                charCount += Character.charCount(0xFE0F);
            }

            if (cp == '&') {
                sb.append("&amp;");
            } else if (cp == '<') {
                sb.append("&lt;");
            } else if (cp == '>') {
                sb.append("&gt;");
            } else if (cp == '\n') {
                sb.append("<br>");
            } else if (cp >= 0x2000) {
                String hex = Integer.toHexString(cp);
                String url = getAssetUrl(hex);
                if (url != null && !url.isEmpty()) {
                    sb.append("<img src='").append(url)
                      .append("' width='").append(emojiSize)
                      .append("' height='").append(emojiSize)
                      .append("'>");
                } else {
                    sb.append(text, i, i + charCount);
                }
            } else {
                sb.append(text, i, i + charCount);
            }
            i += charCount;
        }
        return sb.toString();
    }
}
