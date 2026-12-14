# Tài liệu ứng dụng Chat Client/Server (Java, TCP/IP, Swing)

> **Quy tắc làm việc:** mỗi khi cần tạo mới hoặc chỉnh sửa bất kỳ file code nào trong 9 file ở mục 4 (`ChatServer.java`, `ClientHandler.java`, `ClientSession.java`, `GroupManager.java`, `ServerGUI.java`, `ClientGUI.java`, `ChatClientConnection.java`, `Protocol.java`, `GroupInfo.java`), phải hỏi ý kiến người dùng trước khi thực hiện. Code viết ra phải có cấu trúc rõ ràng, dễ hiểu: đặt tên biến/hàm/lớp đúng nghĩa, chia hàm nhỏ theo từng việc cụ thể, có comment ngắn gọn ở các đoạn logic quan trọng (đặc biệt trong `GroupManager.java`) — phù hợp mức độ đồ án môn học, để nhóm dễ đọc lại và giải thích khi báo cáo.

## 1. Yêu cầu đồ án

- Đồ án nhóm (2-3 sinh viên), môn mạng máy tính.
- Đề tài: xây dựng ứng dụng hội thoại (chat) theo mô hình **Client/Server**, dùng giao thức **TCP/IP**.
- Viết bằng **Java**, giao diện dùng **Java Swing**.
- Yêu cầu báo cáo gồm: sơ đồ hoạt động, chức năng phía server, chức năng phía client, các tình huống, thuật toán, cách tổ chức/quản lý dữ liệu.
- Cách gửi/nhận dữ liệu: dùng `DataOutputStream` / `DataInputStream` với `writeUTF()` / `readUTF()` cho văn bản, và `writeInt()` / `readFully()` cho mảng byte nguyên thủy (truyền file).

## 2. Kiến trúc tổng thể

```
                    ┌─────────────────────┐
                    │      ChatServer      │
                    │  (ServerSocket, cố   │
                    │  định 1 port)        │
                    └─────────┬───────────┘
                              │ TCP/IP
              ┌───────────────┼───────────────┐
              │               │               │
        ┌─────▼─────┐   ┌─────▼─────┐   ┌─────▼─────┐
        │  Client A  │   │  Client B  │   │  Client C  │
        └───────────┘   └───────────┘   └───────────┘
```

- Server dùng `ServerSocket` lắng nghe 1 port cố định (mặc định `2026`).
- Mỗi client kết nối được xử lý bằng **1 thread riêng** trên server (`ClientHandler`) để phục vụ nhiều client cùng lúc.
- Khi 1 client gửi tin, server **broadcast** (phát lại) cho tất cả client đang kết nối.
- Giao tiếp dữ liệu: `DataOutputStream.writeUTF()` (gửi) và `DataInputStream.readUTF()` (nhận) trên cả 2 phía.

## 3. Tính năng đã thiết kế

### 3.1. Chat cơ bản
- Client gửi tin nhắn **và file đính kèm (tối đa 10MB)** → server broadcast cho mọi client.
- Client có giao diện Swing riêng: khung hội thoại, ô nhập, nút gửi tin nhắn, **nút gửi file**.
- Server có giao diện Swing riêng: log hoạt động, danh sách client đang kết nối (hiển thị dạng `clientId — username` để không nhầm khi 2 client trùng tên), nút bắt đầu/dừng, port cấu hình được, gửi thông báo hệ thống từ admin, kick client (double-click — ngắt kết nối client khỏi toàn server, khác với "kích thành viên" chỉ đuổi khỏi 1 nhóm ở mục 3.2).

### 3.2. Tính năng NHÓM (group chat)

> **Phân biệt với "chat chung" (mục 3.1):** khi client `LOGIN` kết nối vào server, client **tự động** thấy và gửi/nhận được **chat chung** (broadcast `MSG:<nội dung>` cho toàn bộ client) — không cần thao tác gì thêm. Ngược lại, client **KHÔNG** tự động thuộc **nhóm** nào cả (nhóm có `groupId` riêng ở mục này) — muốn có nhóm, client phải tự `CREATE_GROUP` hoặc được 1 thành viên trong nhóm đó `ADD_MEMBER` thêm vào.

Định danh (mới):
- Mỗi client được server cấp 1 **`clientId` duy nhất** ngay khi kết nối (vd. số tăng dần `C1`, `C2`, ...). `username` chỉ dùng để **hiển thị**, không còn dùng làm khóa định danh — tránh việc 2 client trùng tên gây nhầm lẫn khi thêm/kích thành viên.
- Mỗi nhóm được server cấp 1 **`groupId` duy nhất** ngay khi tạo (không dùng tên nhóm làm khóa nữa, vì 2 client khác nhau vẫn có thể đặt trùng tên nhóm — server sẽ tự phân biệt qua `groupId`, tên nhóm chỉ để hiển thị).

Quy tắc nghiệp vụ:
- Client có thể **tạo nhóm** mới → người tạo tự động là **trưởng nhóm** và là thành viên đầu tiên.
- **Bất kỳ thành viên nào** trong nhóm cũng được phép **thêm client khác** vào nhóm (thêm theo `clientId`).
- **Chỉ trưởng nhóm** mới có quyền **kích (xóa)** thành viên khác khỏi nhóm.
- **Rời nhóm (mới):** bất kỳ thành viên nào, kể cả trưởng nhóm, đều có thể **tự rời nhóm** bất cứ lúc nào (không cần ai kích).
  - Nếu người rời là **thành viên thường** → chỉ xóa người đó khỏi nhóm, không ảnh hưởng ai khác.
  - Nếu người rời là **trưởng nhóm** và nhóm còn thành viên khác → quyền trưởng nhóm **tự động chuyển** cho thành viên gia nhập sớm nhất còn lại trong nhóm.
  - Nếu người rời là **thành viên cuối cùng** của nhóm (nhóm chỉ còn 1 người) → nhóm **tự giải tán**.
- **Nhắn tin và Gửi file trong nhóm (mới):** thành viên trong nhóm có thể gửi tin nhắn văn bản hoặc **file đính kèm** chỉ trong phạm vi nhóm đó — server chỉ phát lại dữ liệu cho các thành viên khác đang ở trong cùng nhóm. File hiển thị trong nhóm có kèm nút "Lưu".
- **Thông báo trong nhóm (mới):** mỗi khi thành viên nhóm thay đổi, server phát 1 **thông báo hệ thống** hiển thị ngay trong khung chat của nhóm đó (khác với tin nhắn của người dùng: không có tên người gửi, hiển thị chữ nghiêng/màu xám):
  - **Có người được thêm vào nhóm** (`ADD_MEMBER` thành công) → thông báo "X đã được Y thêm vào nhóm" gửi cho **tất cả thành viên, kể cả người mới được thêm** (người mới cũng thấy thông báo mình vừa vào nhóm).
  - **Có người rời nhóm** (`LEAVE_GROUP` thành công) → thông báo "X đã rời nhóm" gửi cho các thành viên **còn lại**. Người vừa rời không nhận thông báo này (họ đã nhận `REMOVED_FROM_GROUP` ở mục 7.1 để xóa nhóm khỏi GUI).
  - **Áp dụng tương tự** cho: bị trưởng nhóm kích (`KICK_MEMBER`) → "X đã bị kích khỏi nhóm"; mất kết nối đột ngột (đúng quy tắc rời nhóm) → "X đã rời nhóm"; chuyển quyền trưởng nhóm → "X là trưởng nhóm mới".
  - Nhóm bị giải tán thì không cần thông báo này (thành viên đã nhận `DISSOLVE_GROUP`; nếu người rời là thành viên cuối cùng thì nhóm giải tán, không còn ai để nhận).
- Server có quyền cao nhất: có thể **giải tán** hẳn 1 nhóm bất kỳ lúc nào (khác với "kích" của trưởng nhóm chỉ xóa từng thành viên, và khác với "rời nhóm" là hành động tự nguyện của thành viên).
- **Ngắt kết nối đột ngột (mới):** khi 1 client mất kết nối bất kỳ lúc nào (đóng app, rớt mạng — không chủ động gửi `LEAVE_GROUP`), server phải tự áp dụng **đúng quy tắc rời nhóm** ở trên cho **tất cả** các nhóm mà client đó đang là thành viên (kể cả chuyển trưởng nhóm / tự giải tán nếu hết người), để nhóm không bị "kẹt" chờ một thành viên đã không còn kết nối.

Giao diện đã dựng (hiện đang giả lập dữ liệu cục bộ, CHƯA đồng bộ qua mạng thật):
- **Phía client** (`ClientGUI.java`): panel "Nhóm của tôi" (danh sách nhóm + nút Tạo nhóm), panel "Thành viên" (danh sách thành viên + nút Thêm thành viên / Kích khỏi nhóm — nút Kích chỉ bật khi là trưởng nhóm / nút **Rời nhóm** — bất kỳ thành viên nào cũng bấm được).
- **Phía server** (`ServerGUI.java`): panel "Nhóm trên server" (danh sách nhóm kèm tên trưởng nhóm), panel "Thành viên nhóm đã chọn", nút "Giải tán nhóm".

### 3.3. Việc còn cần làm (TODO — phần mạng thật)
Các file GUI hiện tại (`ClientGUI.java`, `ServerGUI.java`) mới chỉ có giao diện + dữ liệu giả lập cục bộ. Cần bổ sung:

1. Nối `handleConnect()` (client) và `handleStart()` (server) với `Socket`/`ServerSocket` thật, đúng theo cách giao tiếp dữ liệu đã thống nhất ở mục 1 và mục 2 (dùng `DataInputStream`/`DataOutputStream` + `writeUTF`/`readUTF`, server đa luồng với 1 `ClientHandler`/client).
2. Server gán `clientId` duy nhất cho mỗi socket ngay khi `accept()`, và giữ bảng tra `clientId → username` để phục vụ hiển thị/log.
3. Thiết kế **giao thức lệnh** dạng chuỗi `LỆNH:<tham số>`, định danh nhóm/thành viên bằng ID chứ không phải tên. Đây là thay đổi so với `ChatServer.java` hiện tại (đang gửi thẳng chuỗi thô kiểu `"username: nội dung"`), nên khi làm mạng thật cần **đổi lại toàn bộ cách gửi/đọc tin** theo đúng các lệnh dưới đây, không chỉ thêm phần nhóm vào code cũ:
   - `LOGIN:<username>` *(mới)* — tin đầu tiên client gửi ngay sau khi kết nối, thay cho quy ước "tin đầu tiên = username" (chuỗi thô) của bản nền tảng cũ; server phản hồi `LOGIN_OK:<clientId>` để client biết `clientId` của chính mình.
   - `MSG:<nội dung>` — tin nhắn chat chung, server broadcast cho **toàn bộ** client.
   - `GROUP_MSG:<groupId>:<nội dung>` *(mới)* — tin nhắn trong nhóm, server chỉ gửi cho các client đang là thành viên của `groupId` đó.
   - `FILE:<tên người gửi>:<tên file>` *(mở rộng)* — truyền file trong chat chung (Header gửi bằng UTF, tiếp theo là mảng byte dữ liệu nhị phân).
   - `GROUP_FILE:<groupId>:<tên người gửi>:<tên file>` *(mở rộng)* — truyền file trong nhóm, gửi tương tự `FILE`.
   - `CREATE_GROUP:<tên nhóm>` — client yêu cầu tạo nhóm; server tự sinh `groupId` và trả về `GROUP_CREATED:<groupId>:<tên nhóm>` cho người tạo.
   - `ADD_MEMBER:<groupId>:<clientId được thêm>` — thêm thành viên theo ID (tránh nhầm khi trùng tên hiển thị). *(Client cần có danh sách "Người dùng đang online" dạng `username (clientId)` để chọn, thay vì gõ tay `clientId` — tránh nhập sai ID không tồn tại.)*
   - `KICK_MEMBER:<groupId>:<clientId bị kích>` — trưởng nhóm kích thành viên khỏi 1 nhóm (server kiểm tra người gửi lệnh đúng là trưởng nhóm của `groupId` đó trước khi thực hiện).
   - `LEAVE_GROUP:<groupId>` *(mới)* — thành viên tự rời nhóm; server tự áp dụng quy tắc chuyển quyền trưởng nhóm / giải tán nếu hết người, theo mục 3.2.
   - `DISSOLVE_GROUP:<groupId>` *(server → client)* — server (qua ServerGUI, nút "Giải tán nhóm") tự giải tán 1 nhóm; server gửi lệnh này cho toàn bộ thành viên cũ để họ cập nhật GUI. Đây không phải lệnh do client gửi lên (khác với `LEAVE_GROUP`/`KICK_MEMBER`), vì chỉ server mới có quyền giải tán nhóm theo mục 3.2.
   - `GROUP_UPDATED:<groupId>:<leaderId>:<clientId=username,clientId=username,...>:<tên nhóm>` *(mới, server → client)* — server phát cho các thành viên liên quan mỗi khi danh sách/nhóm trưởng của 1 nhóm thay đổi (thêm, kích, rời, đổi trưởng nhóm), để đồng bộ lại GUI. Tên nhóm đặt **cuối cùng** để tên có chứa dấu `:` vẫn parse đúng bằng `split(":", 4)`; có tên nhóm để người vừa được thêm vào (chưa từng nhận `GROUP_CREATED`) vẫn hiển thị đúng tên nhóm thay vì `groupId`.
   - `GROUP_NOTICE:<groupId>:<nội dung>` *(mới, server → client)* — thông báo hệ thống trong nhóm (có người vào/rời/bị kích/đổi trưởng nhóm, theo mục 3.2). Tách riêng khỏi `GROUP_MSG` để client hiển thị khác tin nhắn thường (chữ nghiêng, màu xám, không có tên người gửi). **Thứ tự gửi khi thêm thành viên:** server gửi `GROUP_UPDATED` cho người mới **trước**, rồi mới gửi `GROUP_NOTICE` — vì client của người mới chưa có nhóm này trong panel "Nhóm của tôi", nhận thông báo trước sẽ không biết hiển thị vào đâu.
   - `SYSTEM_MSG:<nội dung>` *(mới, server → client)* — thông báo hệ thống do admin gửi từ `ServerGUI` (nút "Gửi thông báo"), broadcast cho toàn bộ client.
   - `KICK_CLIENT:<clientId>` *(mới, server → client)* — admin ngắt kết nối 1 client khỏi toàn server (nút kick double-click ở mục 3.1); khác với `KICK_MEMBER` chỉ đuổi khỏi 1 nhóm.
   - `ERROR:<mã lỗi>:<mô tả>` *(mới, server → client)* — phản hồi khi 1 yêu cầu bị từ chối (vd. không phải trưởng nhóm, `groupId` không tồn tại).
4. Server là nơi lưu **dữ liệu nhóm chính thức** (`Map<String groupId, GroupInfo>`, với `GroupInfo.leaderId` và `members` là danh sách `clientId`) — theo cấu trúc file ở mục 4, phần này nằm trong `GroupManager.java`. Mọi thao tác nhóm từ client phải được server (qua `GroupManager`) xác nhận rồi mới phát `GROUP_UPDATED`/`ERROR` cho các client liên quan (tránh client tự ý "gian lận" quyền trưởng nhóm).
5. Cập nhật giao diện (`groupListModel`, `memberListModel`, ...) dựa trên `GROUP_UPDATED` nhận từ server, thay vì tự thêm/xóa cục bộ như hiện tại; hiển thị vẫn dùng `username` tra từ `clientId`, còn logic xử lý nội bộ dùng `clientId`.
6. Xử lý mất kết nối (khi `IOException` xảy ra ở vòng lặp đọc của `ClientHandler`, hoặc sau khi server chủ động `KICK_CLIENT`): với **mỗi** nhóm mà client đó đang là thành viên, server thực hiện đúng logic của `LEAVE_GROUP` (quy tắc "ngắt kết nối đột ngột" ở mục 3.2) trước khi đóng socket, rồi mới `removeClient()` khỏi danh sách client toàn server.

## 4. Cấu trúc file (bản đầy đủ cơ bản, dễ hiểu)

Mỗi file chỉ giữ đúng 1 trách nhiệm (network / logic nghiệp vụ / giao diện), chia thành 3 gói:

### 4.1. `common/` — dùng chung cho cả server và client
1. `Protocol.java` — hằng số các tiền tố lệnh (`LOGIN`, `MSG`, `GROUP_MSG`, `CREATE_GROUP`, `ADD_MEMBER`, `KICK_MEMBER`, `LEAVE_GROUP`, `DISSOLVE_GROUP`, `GROUP_UPDATED`, `GROUP_NOTICE`, `SYSTEM_MSG`, `KICK_CLIENT`, `ERROR`... như mục 3.3), tránh gõ tay chuỗi lệnh rải rác nhiều nơi dễ sai chính tả.
2. `GroupInfo.java` — model 1 nhóm: `groupId`, `name`, `leaderId`, `List<String> memberIds`. Dùng chung cho cả server (lưu dữ liệu chính thức) và client (hiển thị sau khi nhận `GROUP_UPDATED`) — tránh tình trạng 2 bên định nghĩa `GroupInfo` khác nhau.

### 4.2. `server/`
3. `ChatServer.java` — **không có `main()` riêng**, chỉ là 1 lớp giữ `ServerSocket` + vòng lặp `accept()` (chạy trong 1 thread nền) và danh sách client toàn server; được `ServerGUI` khởi tạo khi bấm nút "Bắt đầu", không chạy độc lập như chương trình console.
4. `ClientSession.java` — model 1 client đang kết nối trên server: `clientId`, `username`, tham chiếu tới `ClientHandler`/luồng ghi để gửi tin. Tách phần **dữ liệu** này khỏi `ClientHandler` (phần **xử lý**), cùng nguyên tắc với `GroupInfo`.
5. `ClientHandler.java` — tách riêng khỏi `ChatServer` (khác với bản demo cũ đang để làm inner class): 1 thread/1 client, đọc lệnh theo `Protocol`, gọi xuống `GroupManager` khi là lệnh liên quan nhóm.
6. `GroupManager.java` — toàn bộ **logic nghiệp vụ nhóm** (tạo/thêm/kích/rời/chuyển trưởng nhóm/giải tán, kiểm tra quyền) tách khỏi `ClientHandler` — lớp quan trọng nhất để báo cáo "thuật toán, cách tổ chức dữ liệu" theo yêu cầu mục 1.
7. `ServerGUI.java` — **chứa `main()`, là file chạy trực tiếp phía server**. Chỉ lo hiển thị (log, danh sách client dạng `clientId — username`, danh sách nhóm); khi bấm "Bắt đầu" mới khởi tạo `ChatServer`/`GroupManager` để lấy dữ liệu, thay vì tự giữ `Map` riêng như bản demo hiện tại.

### 4.3. `client/`
8. `ClientGUI.java` — **chứa `main()`, là file chạy trực tiếp phía client** (chạy 1 lần cho mỗi người dùng muốn tham gia chat). Chỉ lo giao diện Swing; khi bấm "Kết nối" mới khởi tạo `ChatClientConnection`.
9. `ChatClientConnection.java` — **không có `main()`**, tách riêng phần mạng (Socket, gửi/nhận theo `Protocol`, thread đọc nền) khỏi `ClientGUI`, để 1 lớp không vừa vẽ UI vừa quản lý socket.

**Tổng cộng: 9 file, nhưng khi chạy chỉ chạy trực tiếp 2 file có `main()` là `ServerGUI.java` (1 lần) và `ClientGUI.java` (1 lần cho mỗi client) — 7 file còn lại chỉ là lớp hỗ trợ, được 2 file này khởi tạo và gọi tới khi cần**, không tự chạy độc lập. Mỗi file vẫn đúng 1 vai trò rõ ràng (dữ liệu dùng chung ở `common/`, network + nghiệp vụ ở `server/`, network + giao diện ở `client/`), đây là mức "đầy đủ cơ bản, dễ hiểu" phù hợp để làm báo cáo.

## 5. Cách chạy chương trình

1. Chạy **`ServerGUI.java`** (1 lần) → mở cửa sổ server. Bấm nút "Bắt đầu" thì `ServerGUI` mới khởi tạo `ChatServer` (mở `ServerSocket` tại port đã nhập, chạy vòng lặp `accept()` trong 1 thread nền) — `ChatServer` không tự chạy như chương trình console độc lập.
2. Chạy **`ClientGUI.java`** — chạy **nhiều lần**, mỗi lần cho 1 người dùng muốn tham gia chat (vd. mở 2–3 lần để demo nhiều client cùng lúc). Mỗi lần chạy, bấm nút "Kết nối" thì `ClientGUI` mới khởi tạo `ChatClientConnection` để kết nối tới `ServerGUI` đang chạy ở bước 1.
3. Thứ tự bắt buộc: phải **bấm "Bắt đầu" ở `ServerGUI` trước**, sau đó các `ClientGUI` mới bấm "Kết nối" được — nếu chưa có server lắng nghe, `Socket` phía client sẽ báo lỗi kết nối thất bại.
4. 7 file còn lại (`ChatServer`, `ClientHandler`, `ClientSession`, `GroupManager`, `ChatClientConnection`, `Protocol`, `GroupInfo`) không có nút chạy riêng — chỉ được `ServerGUI`/`ClientGUI` `new` ra và gọi tới bên trong lúc chạy.

## 6. Thứ tự nên làm 9 file

Làm theo thứ tự **phụ thuộc dữ liệu** (file không phụ thuộc gì thì làm trước, file phụ thuộc nhiều thì làm sau) để mỗi bước đều test được ngay, không phải chờ code xong hết mới chạy thử:

1. **`Protocol.java`** — làm đầu tiên, vì mọi file khác đều cần các hằng số lệnh này.
2. **`GroupInfo.java`** — không phụ thuộc file nào khác, chỉ là model dữ liệu thuần (`groupId`, `leaderId`, `members`).
3. **`ClientSession.java`** — model dữ liệu 1 client, cũng không phụ thuộc gì ngoài kiểu dữ liệu cơ bản.
4. **`GroupManager.java`** — phần quan trọng nhất (logic nghiệp vụ nhóm ở mục 3.2: tạo/thêm/kích/rời/chuyển trưởng nhóm/giải tán). Nên làm sớm và có thể viết unit test độc lập cho lớp này (không cần mạng thật) để chắc chắn đúng hết các quy tắc trước khi gắn vào mạng — tránh vừa debug logic vừa debug socket cùng lúc.
5. **`ClientHandler.java`** — phụ thuộc `Protocol`, `ClientSession`, `GroupManager` (đã xong ở trên).
6. **`ChatServer.java`** — phụ thuộc `ClientHandler`.
7. **`ChatClientConnection.java`** (phía client) — chỉ phụ thuộc `Protocol`, có thể làm song song với bước 5–6 nếu chia việc cho 2 người trong nhóm đồ án.
8. **`ServerGUI.java`** — phụ thuộc `ChatServer` + `GroupManager`, làm sau khi mạng server đã chạy được (kể cả dạng console/log trước khi có UI).
9. **`ClientGUI.java`** — phụ thuộc `ChatClientConnection`, làm cuối cùng.

**Gợi ý test nhanh:** sau bước 6, có thể viết 1 `main()` tạm (console, không cần GUI) để chạy thử `ChatServer` + vài client console gõ lệnh tay — xác nhận đúng giao thức mục 3.3 trước, rồi mới gắn Swing (`ServerGUI`/`ClientGUI`) vào ở bước 8–9. Cách này tránh việc lỗi logic mạng bị lẫn với lỗi giao diện, dễ debug hơn.

## 7. Lưu ý cài đặt (tránh lỗi phát sinh khi code thật)

Các điểm dưới đây không làm thay đổi thiết kế ở mục 3–4, nhưng cần quy định rõ khi cài đặt để tránh bug:

1. **`GROUP_UPDATED` cho người vừa bị loại khỏi nhóm:** khi 1 client bị `KICK_MEMBER` hoặc tự `LEAVE_GROUP`, server cần gửi cho **chính người đó** 1 thông báo riêng (có thể tái dùng `GROUP_UPDATED:<groupId>:` kèm cờ báo "đã bị loại", hoặc thêm lệnh mới, vd. `REMOVED_FROM_GROUP:<groupId>`) để `ClientGUI` của họ tự xóa nhóm này khỏi panel "Nhóm của tôi" — không chỉ phát `GROUP_UPDATED` cho các thành viên còn lại.
2. **Parse tham số chứa dấu `:`:** với `GROUP_MSG:<groupId>:<nội dung>` (và các lệnh khác có phần `<nội dung>` tự do), nếu người dùng gõ tin nhắn chứa dấu `:`, việc `split(":")` mặc định sẽ cắt sai vị trí. Khi cài đặt, dùng `split(":", n)` giới hạn số phần cần tách (n = số tham số + 1), để phần `<nội dung>` giữ nguyên toàn bộ phần còn lại của chuỗi.
3. **`ADD_MEMBER` với `clientId` không hợp lệ:** bổ sung rõ 2 mã lỗi trong `Protocol.java`/`GroupManager.java`: (a) `clientId` không tồn tại hoặc đã ngắt kết nối, (b) `clientId` đó đã là thành viên của nhóm — cả 2 trường hợp trả về `ERROR:<mã lỗi>:<mô tả>`, không thêm vào `members`.
4. **Chống trùng lặp thành viên:** `GroupManager` khi thêm thành viên (`ADD_MEMBER`) cần kiểm tra `clientId` đã có trong `members` của `groupId` đó chưa trước khi thêm, để danh sách thành viên không bị lặp (liên quan điểm 3b ở trên).
5. **Nút "Dừng" ở `ServerGUI`:** khi admin bấm "Dừng", `ChatServer` thực hiện theo thứ tự: (1) gửi `SYSTEM_MSG:<nội dung>` (vd. "Server sắp ngừng hoạt động") broadcast cho toàn bộ client đang kết nối để họ kịp biết; (2) đóng lần lượt từng socket client (mỗi `ClientHandler` đóng `Socket` của mình, khiến vòng lặp đọc của nó gặp `IOException` và tự kết thúc thread); (3) dừng vòng lặp `accept()` và đóng `ServerSocket`. Không đóng `ServerSocket` trước, vì làm vậy client sẽ mất kết nối đột ngột mà không kịp nhận `SYSTEM_MSG`.
6. **Đồng bộ hóa dữ liệu dùng chung giữa các thread:** vì mỗi client được xử lý bởi 1 `ClientHandler` chạy song song, các cấu trúc dữ liệu dùng chung phải an toàn luồng để tránh lỗi khi nhiều client thao tác cùng lúc (vd. 2 người cùng `ADD_MEMBER` vào 1 nhóm, hoặc 1 người `LEAVE_GROUP` đúng lúc người khác `KICK_MEMBER` mình):
   - Danh sách client toàn server (trong `ChatServer`, khóa bằng `clientId`) và `Map<String groupId, GroupInfo>` (trong `GroupManager`) dùng `ConcurrentHashMap` thay vì `HashMap` thường.
   - Các thao tác nhóm làm thay đổi trạng thái nhiều bước (kiểm tra quyền → sửa `members`/`leaderId` → phát `GROUP_UPDATED`) trong `GroupManager` nên gói trong khối `synchronized` theo từng `groupId` (hoặc `synchronized` cả method nếu đồ án ở mức cơ bản), để 2 lệnh cùng tác động 1 nhóm không xen kẽ nhau gây sai dữ liệu.
7. **`LOGIN` phải là lệnh đầu tiên:** `ClientHandler` chỉ chấp nhận `LOGIN:<username>` là tin đầu tiên đọc được từ client mới kết nối (chưa có `clientId`). Nếu client gửi lệnh khác (`MSG`, `CREATE_GROUP`, `GROUP_MSG`...) trước khi `LOGIN` thành công, server trả về `ERROR:<mã lỗi>:<mô tả>` (vd. "chưa đăng nhập") và bỏ qua lệnh đó, không xử lý tiếp — tránh trường hợp thao tác với 1 client chưa có `clientId` hợp lệ.
8. **Cài đặt thông báo trong nhóm (`GROUP_NOTICE`):**
   - `GroupManager` phát `GROUP_NOTICE` **sau khi** thao tác đã thành công và `members`/`leaderId` đã được cập nhật (ngay sau khối `synchronized` của thao tác, cùng chỗ với `GROUP_UPDATED`). Thông báo gửi cho danh sách thành viên **hiện tại**, nên người vừa rời/bị kích tự động không nhận (họ nhận `REMOVED_FROM_GROUP`).
   - Thứ tự gửi: `GROUP_UPDATED` trước, `GROUP_NOTICE` sau (đặc biệt với người mới được thêm, xem mục 3.3).
   - Nội dung thông báo dùng `username` tra từ `clientId` tại thời điểm xảy ra sự kiện (nếu là mất kết nối đột ngột, phải lấy `username` **trước khi** `removeClient()`).
   - Phía client: `ChatClientConnection` **không cần sửa** (chỉ chuyển chuỗi thô lên GUI). `ClientGUI.handleServerMessage` parse `GROUP_NOTICE` bằng `Protocol.parse(rest, 2)` rồi hiển thị vào khung chat của đúng `groupId` bằng `ChatMessage.system(...)` (chữ nghiêng, căn giữa).
   - `ClientGUI` **không tự so sánh danh sách thành viên cũ/mới** để tạo thông báo nữa (bản cũ làm vậy trong `handleGroupUpdated`), vì sẽ hiện trùng với `GROUP_NOTICE` và không phân biệt được kích với rời. `handleGroupUpdated` chỉ đồng bộ dữ liệu nhóm (tên, trưởng nhóm, thành viên).
9. **Truyền tải file nhị phân (Tính năng mở rộng):** Để gửi file qua Socket TCP mà không làm hỏng chuỗi UTF, client/server kết hợp gửi Header trước bằng `writeUTF` (lệnh `FILE`/`GROUP_FILE`), sau đó ngay lập tức gửi dung lượng bằng `writeInt(size)` và truyền mảng byte qua `write(byte[])`. Cần có hằng số `MAX_FILE_SIZE` (ví dụ 10MB) để chặn lỗi OutOfMemoryError ở Server nếu có người cố tình gửi file quá lớn.
