# Tài liệu Luồng Hoạt Động (Execution Flows) - Chat App TCP/IP

Tài liệu này mô tả chi tiết luồng chạy (sequence) của các tính năng chính trong ứng dụng, giải thích cách các thành phần trong kiến trúc 9 file tương tác với nhau. Bạn có thể dùng nội dung này để đưa vào báo cáo môn học.

---

## 1. Luồng Khởi động và Kết nối (Login Flow)

**Bước 1: Khởi động Server**
1. Chạy file `ServerGUI.java`. Giao diện hiển thị.
2. Bấm nút **"Bắt đầu"**: `ServerGUI` tạo đối tượng `ChatServer`, khởi chạy `ServerSocket` lắng nghe tại Port 2026 trên một Thread nền (vòng lặp `accept()`).

**Bước 2: Client Kết nối và Đăng nhập**
1. Chạy file `ClientGUI.java`. Bấm nút **"Kết nối"**.
2. `ClientGUI` tạo `ChatClientConnection` và gọi hàm `connect()`.
3. Client mở `Socket` tới Server, ngay lập tức gửi lệnh `LOGIN:<username>`.
4. Client khởi chạy Thread đọc nền (`readLoop`) để liên tục chờ phản hồi từ Server.

**Bước 3: Server xử lý Đăng nhập**
1. `ChatServer` nhận được kết nối (accept), tạo ra một Thread `ClientHandler` riêng để phục vụ Client này.
2. `ClientHandler` đọc được lệnh `LOGIN`. Nó lấy thông tin, lưu vào `ClientSession` và gán một `clientId` duy nhất (VD: `C1`).
3. Server trả về cho Client lệnh `LOGIN_OK:C1`.
4. Server gọi hàm `broadcastOnlineList()` để báo cho toàn bộ các Client khác biết danh sách người dùng online vừa thay đổi.

```mermaid
sequenceDiagram
    participant UI as ClientGUI
    participant Conn as ChatClientConnection
    participant Srv as ChatServer
    participant Hnd as ClientHandler

    UI->>Conn: connect(host, port, username)
    Conn->>Srv: Socket kết nối
    Srv-->>Hnd: Tạo Thread mới cho Client
    Conn->>Hnd: writeUTF("LOGIN:NguyenVanA")
    Hnd->>Hnd: Gán clientId = C1
    Hnd-->>Conn: writeUTF("LOGIN_OK:C1")
    Hnd-->>Conn: writeUTF("ONLINE_LIST:C1=NguyenVanA,...")
    Conn-->>UI: Cập nhật giao diện
```

---

## 2. Luồng Gửi Tin Nhắn và Truyền File (Chat chung)

**Luồng gửi tin nhắn văn bản:**
1. Người dùng gõ tin nhắn vào `ClientGUI` và bấm Gửi.
2. Giao diện gọi `connection.send("MSG:Xin chào mọi người")`.
3. Tại Server, `ClientHandler` đang chạy vòng lặp đọc sẽ bắt được lệnh `MSG`. Nó cắt chuỗi lấy nội dung.
4. Nó gọi `ChatServer.broadcast()`. Hàm này lặp qua tất cả `ClientSession` đang kết nối và gọi hàm `send()` để đẩy chuỗi `MSG:C1:Xin chào...` về cho toàn bộ các Client (bao gồm cả người gửi).

**Luồng gửi File (Tính năng mở rộng):**
Truyền file nhị phân đỏi hỏi phải đồng bộ chặt chẽ (synchronized) để byte của file không bị lẫn với chữ UTF.
1. Client chọn file (vd. `< 10MB`).
2. Client gửi Header: `writeUTF("FILE:tailieu.pdf")`.
3. Client gửi Kích thước: `writeInt(size)`.
4. Client gửi Dữ liệu: `write(byte[])`.
5. Tại Server, `ClientHandler` nhận được lệnh `FILE`. Nó tự động gọi `in.readInt()` để lấy dung lượng, và chuẩn bị mảng `byte[]` rồi gọi `in.readFully(byte[])`.
6. Server lặp qua toàn bộ Client và phát lại đúng 3 bước (Header -> Size -> Bytes) cho từng người.

```mermaid
sequenceDiagram
    participant C1 as Client 1 (Gửi)
    participant S as ChatServer
    participant C2 as Client 2 (Nhận)
    
    C1->>S: 1. writeUTF("FILE:tailieu.pdf")
    C1->>S: 2. writeInt(Kích thước)
    C1->>S: 3. write(byte[] data)
    
    S->>S: Đọc đủ byte[], chuẩn bị phát (broadcast)
    
    S-->>C2: 1. writeUTF("FILE:Client1:tailieu.pdf")
    S-->>C2: 2. writeInt(Kích thước)
    S-->>C2: 3. write(byte[] data)
```

---

## 3. Luồng Quản Lý Nhóm (Group Chat)

Khác với Chat chung, Nhóm được quản lý bởi file `GroupManager.java` với dữ liệu được bảo vệ bằng `synchronized(group)`.

**Tạo Nhóm:**
1. Client gửi `CREATE_GROUP:HocTap`.
2. `GroupManager` tạo ra `GroupInfo`, sinh mã ngẫu nhiên `G1`, đặt người tạo làm trưởng nhóm (`leaderId`).
3. Trả về `GROUP_CREATED:G1:HocTap` cho riêng người tạo.
4. Trả tiếp `GROUP_UPDATED:G1:C1:C1=Name:HocTap` để GUI hiển thị thành viên.

**Thêm Thành Viên Mới:**
1. Trưởng nhóm chọn người từ Dropdown, Client gửi lệnh: `ADD_MEMBER:G1:C2`.
2. `ClientHandler` đẩy việc cho `GroupManager`. `GroupManager` khóa luồng `synchronized(group)` để kiểm tra:
   - C2 có tồn tại không?
   - C2 đã ở trong nhóm chưa?
   - C1 có quyền thêm không? (Ở đây yêu cầu cho phép mọi thành viên đều được thêm).
3. Thỏa mãn thì thêm C2 vào danh sách `members`.
4. Gọi `broadcastGroupUpdated` -> gửi lệnh cho *tất cả* thành viên nhóm để họ tải lại GUI.
5. Gọi `broadcastGroupNotice` -> gửi thông báo hệ thống chữ nghiêng: `"C2 đã được C1 thêm vào nhóm"`.

---

## 4. Luồng Rời Nhóm và Rớt Mạng Đột Ngột (Disconnect Flow)

Đây là tình huống phức tạp nhất trong kiến trúc: Xử lý dọn dẹp khi 1 Client bị rớt mạng hoặc tắt app ngang (không kịp bấm nút thoát).

**Quá trình xử lý tự động của Server:**
1. Client tắt app. Kết nối TCP bị đứt.
2. Tại Server, hàm `in.readUTF()` của `ClientHandler` ngay lập tức văng lỗi `IOException`.
3. Khối `catch` bắt được lỗi, luồng chạy rơi xuống khối `finally { disconnect(); }`.
4. Hàm `disconnect()` gọi sang `GroupManager.leaveAllGroups(clientId)` **TRƯỚC KHI** xóa client khỏi danh sách tổng.
5. `GroupManager` lặp qua mọi nhóm mà Client này tham gia. Với mỗi nhóm, thực hiện nghiệp vụ **Rời nhóm (Leave Group)**:
   - Xóa Client khỏi `members`.
   - Báo `REMOVED_FROM_GROUP` cho Client (nếu socket còn sống do bị Kick).
   - Nếu Client rời đi là **trưởng nhóm**, tìm thành viên lâu năm nhất kế tiếp (`earliestRemainingMember`) để tự động gán làm trưởng nhóm mới.
   - Nếu Client rời đi là người cuối cùng, tự động gọi `dissolveGroup()` xóa sổ nhóm.
   - Báo `GROUP_UPDATED` và `GROUP_NOTICE` cho những thành viên còn sót lại trong nhóm.
6. Sau khi dọn sạch nhóm, `ChatServer` tiến hành `removeClient(clientId)` và cập nhật lại `ONLINE_LIST` cho cả mạng.

```mermaid
sequenceDiagram
    participant C as Client (C1)
    participant H as ClientHandler (Server)
    participant G as GroupManager (Server)
    
    C-X H: Đóng app / Rớt mạng (IOException)
    H->>H: Khối finally: disconnect()
    H->>G: leaveAllGroups(C1)
    G->>G: Rời nhóm G1 (Kiểm tra & Xóa)
    G->>G: Đổi trưởng nhóm nếu C1 là Leader
    G-->>H: (Hoàn tất dọn dẹp nhóm)
    H->>H: Xóa C1 khỏi ChatServer
    H-->>C: (Socket hoàn toàn đóng)
```
