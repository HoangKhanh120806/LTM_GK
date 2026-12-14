package client;

import common.Messages.Language;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dịch tự động tin nhắn nhận được sang ngôn ngữ giao diện hiện tại của người dùng.
 * Thử lần lượt nhiều endpoint (clients5 Google -> gtx -> MyMemory) để tránh lỗi HTTP 429.
 */
public class MessageTranslator {

    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(6))
            .build();

    private static final Map<String, TranslationResult> CACHE = new ConcurrentHashMap<>();

    public static class TranslationResult {
        public final String sourceLang;
        public final String targetLang;
        public final String translatedText;

        public TranslationResult(String sourceLang, String targetLang, String translatedText) {
            this.sourceLang = sourceLang;
            this.targetLang = targetLang;
            this.translatedText = translatedText;
        }
    }

    /** Quy đổi Language enum sang mã ngôn ngữ cho API dịch. */
    public static String toApiCode(Language lang) {
        if (lang == null) return "vi";
        return switch (lang) {
            case VI -> "vi";
            case EN -> "en";
            case JA -> "ja";
            case ZH -> "zh-CN";
        };
    }

    /** Quy đổi mã ngôn ngữ lưu trong DB/Session ("vi","en","ja","zh") sang mã API dịch. */
    public static String toApiCode(String langCode) {
        if (langCode == null || langCode.isBlank()) return "auto";
        return switch (langCode.trim().toLowerCase()) {
            case "vi" -> "vi";
            case "en" -> "en";
            case "ja" -> "ja";
            case "zh", "zh-cn" -> "zh-CN";
            default -> langCode.trim().toLowerCase();
        };
    }

    /**
     * Dịch văn bản {@code text} từ ngôn ngữ tài khoản người gửi ({@code sourceLangCode})
     * sang ngôn ngữ tài khoản của mình ({@code targetLang}).
     * Nếu {@code sourceLangCode} rỗng/null sẽ tự nhận diện ({@code auto}).
     */
    public static TranslationResult translate(String text, Language targetLang)
            throws IOException, InterruptedException {
        return translate(text, null, targetLang);
    }

    public static TranslationResult translate(String text, String sourceLangCode, Language targetLang)
            throws IOException, InterruptedException {
        String sl = toApiCode(sourceLangCode);
        String tl = toApiCode(targetLang);

        if (!"auto".equals(sl) && sl.equals(tl)) {
            return new TranslationResult(sl.toUpperCase(), tl.toUpperCase(), text);
        }

        String cacheKey = sl + "|" + tl + "|" + text;
        TranslationResult cached = CACHE.get(cacheKey);
        if (cached != null) return cached;

        IOException lastErr = null;

        // 1. Ưu tiên clients5.google.com (ổn định, không bị 429 như gtx)
        try {
            TranslationResult res = translateWithClients5(text, sl, tl);
            CACHE.put(cacheKey, res);
            return res;
        } catch (IOException e) {
            lastErr = e;
        }

        // 2. Dự phòng MyMemory API (miễn phí, hỗ trợ đa ngôn ngữ)
        try {
            TranslationResult res = translateWithMyMemory(text, sl, tl);
            CACHE.put(cacheKey, res);
            return res;
        } catch (IOException e) {
            lastErr = e;
        }

        // 3. Dự phòng gtx endpoint
        try {
            TranslationResult res = translateWithGtx(text, sl, tl);
            CACHE.put(cacheKey, res);
            return res;
        } catch (IOException e) {
            lastErr = e;
        }

        throw lastErr != null ? lastErr : new IOException("Translation failed");
    }

    private static TranslationResult translateWithClients5(String text, String sl, String tl)
            throws IOException, InterruptedException {
        String encoded = URLEncoder.encode(text, StandardCharsets.UTF_8);
        String url = "https://clients5.google.com/translate_a/t"
                + "?client=dict-chrome-ex&sl=" + sl + "&tl=" + tl + "&q=" + encoded;
        String body = httpGet(url);
        return parseClients5Response(body, sl, tl);
    }

    private static TranslationResult translateWithGtx(String text, String sl, String tl)
            throws IOException, InterruptedException {
        String encoded = URLEncoder.encode(text, StandardCharsets.UTF_8);
        String url = "https://translate.googleapis.com/translate_a/single"
                + "?client=gtx&sl=" + sl + "&tl=" + tl + "&dt=t&q=" + encoded;
        String body = httpGet(url);
        TranslationResult res = parseResponse(body, tl);
        if (!"auto".equals(sl) && (res.sourceLang == null || res.sourceLang.isEmpty())) {
            return new TranslationResult(sl.toUpperCase(), res.targetLang, res.translatedText);
        }
        return res;
    }

    private static TranslationResult translateWithMyMemory(String text, String sl, String tl)
            throws IOException, InterruptedException {
        String src = "auto".equals(sl) ? guessSourceLang(text, tl) : sl;
        String myMemoryTl = "zh-CN".equals(tl) ? "zh-CN" : tl;
        String encoded = URLEncoder.encode(text, StandardCharsets.UTF_8);
        String url = "https://api.mymemory.translated.net/get?q=" + encoded
                + "&langpair=" + URLEncoder.encode(src + "|" + myMemoryTl, StandardCharsets.UTF_8);
        String body = httpGet(url);
        return parseMyMemoryResponse(body, src, tl);
    }

    private static String httpGet(String url) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(7))
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                .GET()
                .build();

        HttpResponse<String> response = HTTP_CLIENT.send(
                request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        if (response.statusCode() != 200) {
            throw new IOException("HTTP " + response.statusCode());
        }
        return response.body();
    }

    /** Đoán nhanh ngôn ngữ nguồn theo bảng chữ cái cho MyMemory fallback. */
    private static String guessSourceLang(String text, String tl) {
        boolean hasKana = false;
        boolean hasHangul = false;
        boolean hasHan = false;
        boolean hasCyrillic = false;
        boolean hasThai = false;
        boolean hasViAccent = false;
        String viChars = "ăâđêôơưĂÂĐÊÔƠƯáàảãạéèẻẽẹíìỉĩịóòỏõọúùủũụýỳỷỹỵ";
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '\u3040' && c <= '\u30FF') hasKana = true;
            else if (c >= '\uAC00' && c <= '\uD7AF') hasHangul = true;
            else if (c >= '\u4E00' && c <= '\u9FFF') hasHan = true;
            else if (c >= '\u0400' && c <= '\u04FF') hasCyrillic = true;
            else if (c >= '\u0E00' && c <= '\u0E7F') hasThai = true;
            else if (viChars.indexOf(c) >= 0) hasViAccent = true;
        }
        String detected;
        if (hasKana) detected = "ja";
        else if (hasHangul) detected = "ko";
        else if (hasHan) detected = "zh-CN";
        else if (hasCyrillic) detected = "ru";
        else if (hasThai) detected = "th";
        else if (hasViAccent) detected = "vi";
        else detected = "en".equals(tl) ? "vi" : "en";

        if (detected.equals(tl)) {
            return "en".equals(tl) ? "vi" : "en";
        }
        return detected;
    }

    /** Parse phản hồi clients5 dạng [["Xin chào","en"]] hoặc ["Xin chào"]. */
    static TranslationResult parseClients5Response(String json, String sourceLang, String targetLang)
            throws IOException {
        Object parsed = new JsonParser(json).parseValue();
        if (!(parsed instanceof List<?> root) || root.isEmpty()) {
            throw new IOException("Unexpected clients5 response");
        }
        StringBuilder sb = new StringBuilder();
        String detected = "auto".equals(sourceLang) ? "" : sourceLang.toUpperCase();
        for (Object item : root) {
            if (item instanceof List<?> pair && !pair.isEmpty()) {
                if (pair.get(0) instanceof String chunk) sb.append(chunk);
                if (detected.isEmpty() && pair.size() > 1 && pair.get(1) instanceof String src) {
                    detected = src.toUpperCase();
                }
            } else if (item instanceof String chunk) {
                sb.append(chunk);
            }
        }
        String out = sb.toString().trim();
        if (out.isEmpty()) throw new IOException("Empty translation result");
        return new TranslationResult(detected, targetLang.toUpperCase(), out);
    }

    /** Parse phản hồi MyMemory dạng {"responseData":{"translatedText":"..."}}. */
    static TranslationResult parseMyMemoryResponse(String json, String srcLang, String targetLang)
            throws IOException {
        Object parsed = new JsonParser(json).parseValue();
        if (!(parsed instanceof Map<?, ?> root)) {
            throw new IOException("Unexpected MyMemory response");
        }
        Object rd = root.get("responseData");
        if (rd instanceof Map<?, ?> data && data.get("translatedText") instanceof String translated) {
            String out = translated.trim();
            if (!out.isEmpty()) {
                return new TranslationResult(srcLang.toUpperCase(), targetLang.toUpperCase(), out);
            }
        }
        throw new IOException("Empty MyMemory result");
    }

    /**
     * Phân tích JSON gtx trả về dạng:
     * [[["translated1","orig1",...],["translated2","orig2",...]], null, "en", ...]
     */
    static TranslationResult parseResponse(String json, String targetLang) throws IOException {
        Object parsed = new JsonParser(json).parseValue();
        if (!(parsed instanceof List<?> root) || root.isEmpty()) {
            throw new IOException("Unexpected translation response");
        }

        StringBuilder sb = new StringBuilder();
        if (root.get(0) instanceof List<?> sentences) {
            for (Object item : sentences) {
                if (item instanceof List<?> pair && !pair.isEmpty() && pair.get(0) instanceof String chunk) {
                    sb.append(chunk);
                }
            }
        }

        String detected = "";
        if (root.size() > 2 && root.get(2) instanceof String src) {
            detected = src.toUpperCase();
        }

        String out = sb.toString().trim();
        if (out.isEmpty()) {
            throw new IOException("Empty translation result");
        }
        return new TranslationResult(detected, targetLang.toUpperCase(), out);
    }

    /** Bộ parse JSON tối giản (không cần thư viện ngoài). */
    private static class JsonParser {
        private final String s;
        private int pos = 0;

        JsonParser(String s) {
            this.s = s;
        }

        Object parseValue() throws IOException {
            skipWhitespace();
            if (pos >= s.length()) throw new IOException("Unexpected end of JSON");
            char c = s.charAt(pos);
            return switch (c) {
                case '[' -> parseArray();
                case '{' -> parseObject();
                case '"' -> parseString();
                case 't', 'f' -> parseBoolean();
                case 'n' -> parseNull();
                default -> parseNumber();
            };
        }

        private List<Object> parseArray() throws IOException {
            pos++; // '['
            List<Object> list = new ArrayList<>();
            skipWhitespace();
            if (pos < s.length() && s.charAt(pos) == ']') {
                pos++;
                return list;
            }
            while (pos < s.length()) {
                list.add(parseValue());
                skipWhitespace();
                if (pos < s.length() && s.charAt(pos) == ',') {
                    pos++;
                } else if (pos < s.length() && s.charAt(pos) == ']') {
                    pos++;
                    return list;
                } else {
                    throw new IOException("Malformed JSON array at " + pos);
                }
            }
            throw new IOException("Unterminated JSON array");
        }

        private Map<String, Object> parseObject() throws IOException {
            pos++; // '{'
            Map<String, Object> map = new LinkedHashMap<>();
            skipWhitespace();
            if (pos < s.length() && s.charAt(pos) == '}') {
                pos++;
                return map;
            }
            while (pos < s.length()) {
                String key = parseString();
                skipWhitespace();
                if (pos < s.length() && s.charAt(pos) == ':') pos++;
                Object val = parseValue();
                map.put(key, val);
                skipWhitespace();
                if (pos < s.length() && s.charAt(pos) == ',') {
                    pos++;
                } else if (pos < s.length() && s.charAt(pos) == '}') {
                    pos++;
                    return map;
                } else {
                    throw new IOException("Malformed JSON object at " + pos);
                }
            }
            throw new IOException("Unterminated JSON object");
        }

        private String parseString() throws IOException {
            skipWhitespace();
            pos++; // '"'
            StringBuilder sb = new StringBuilder();
            while (pos < s.length()) {
                char c = s.charAt(pos++);
                if (c == '"') return sb.toString();
                if (c == '\\') {
                    if (pos >= s.length()) break;
                    char esc = s.charAt(pos++);
                    switch (esc) {
                        case '"', '\\', '/' -> sb.append(esc);
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        case 'u' -> {
                            if (pos + 4 <= s.length()) {
                                int code = Integer.parseInt(s.substring(pos, pos + 4), 16);
                                sb.append((char) code);
                                pos += 4;
                            }
                        }
                        default -> sb.append(esc);
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new IOException("Unterminated JSON string");
        }

        private Boolean parseBoolean() {
            if (s.startsWith("true", pos)) { pos += 4; return Boolean.TRUE; }
            pos += 5;
            return Boolean.FALSE;
        }

        private Object parseNull() {
            pos += 4;
            return null;
        }

        private String parseNumber() {
            int start = pos;
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (Character.isDigit(c) || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E') {
                    pos++;
                } else {
                    break;
                }
            }
            return s.substring(start, pos);
        }

        private void skipWhitespace() {
            while (pos < s.length() && Character.isWhitespace(s.charAt(pos))) pos++;
        }
    }
}
