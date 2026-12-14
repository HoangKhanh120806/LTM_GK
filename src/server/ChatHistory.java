package server;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Lưu và tải lịch sử chat bằng file văn bản append-only.
 * Mỗi dòng có định dạng: [timestamp] [conversationId] sender: content
 */
public class ChatHistory {

    private static final String HISTORY_FILE = "chat_history.txt";
    private static final DateTimeFormatter FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * Ghi thêm một tin nhắn vào file lịch sử.
     *
     * @param conversationId ID hội thoại (ví dụ "MSG" cho chat chung, groupId cho nhóm)
     * @param sender         Tên người gửi
     * @param content        Nội dung tin nhắn
     */
    public synchronized void append(String conversationId, String sender, String content) {
        String timestamp = LocalDateTime.now().format(FORMATTER);
        // Dùng tab thay dấu xuống dòng trong nội dung để tránh vỡ định dạng dòng
        String safContent = content.replace("\n", " ").replace("\r", "");
        String line = "[" + timestamp + "] [" + conversationId + "] " + sender + ": " + safContent;
        try (BufferedWriter bw = new BufferedWriter(new FileWriter(HISTORY_FILE, true))) {
            bw.write(line);
            bw.newLine();
        } catch (IOException e) {
            System.err.println("ChatHistory append error: " + e.getMessage());
        }
    }

    /**
     * Tải tối đa {@code maxLines} dòng cuối cùng của hội thoại {@code conversationId}.
     *
     * @param conversationId ID hội thoại cần lọc
     * @param maxLines       Số dòng tối đa cần trả về
     * @return Danh sách các dòng lịch sử (định dạng thô)
     */
    public List<String> loadHistory(String conversationId, int maxLines) {
        // Dùng Deque để giữ maxLines dòng cuối hiệu quả
        Deque<String> deque = new ArrayDeque<>();
        String prefix = "[" + conversationId + "]";
        try (BufferedReader br = new BufferedReader(new FileReader(HISTORY_FILE))) {
            String line;
            while ((line = br.readLine()) != null) {
                // Kiểm tra xem dòng này thuộc conversationId không
                // Định dạng: "[timestamp] [conversationId] sender: content"
                int start = line.indexOf("] [");
                int end = line.indexOf("]", start + 3);
                if (start >= 0 && end > start) {
                    String convPart = line.substring(start + 2, end + 1); // "[conversationId]"
                    if (prefix.equals(convPart)) {
                        deque.addLast(line);
                        if (deque.size() > maxLines) {
                            deque.pollFirst();
                        }
                    }
                }
            }
        } catch (IOException e) {
            // File chưa tồn tại — trả về danh sách rỗng
        }
        return new ArrayList<>(deque);
    }
}
