# CALL_LOG_BACKEND_CONTRACT.md

> **Trạng thái:** Backend schema, migration, service, REST route và Socket.IO events đã có trong source tại `backend/`; Android model/parser/repository/UI cũng có. **Chưa xác minh migration hoặc persistence trên PostgreSQL thật.** Giữ Android `isBackendEndpointEnabled = false` cho tới khi test database/API integration PASS. Hợp đồng JSON/nghiệp vụ dưới đây là tài liệu tham chiếu; khi khác biệt, kiểm tra source hiện hành và cập nhật hợp đồng.

---

## 1. Mục tiêu

Lưu trữ lịch sử cuộc gọi (Audio / Video, 1-1 và Nhóm nếu hỗ trợ) như một phần của dòng thời gian hội thoại (`conversationId`) và đồng bộ realtime về Android qua Socket.IO + REST API phân trang.

---

## 2. Database Schema trong source (Prisma / PostgreSQL)

```prisma
enum CallType {
  AUDIO
  VIDEO
}

enum CallLogStatus {
  COMPLETED
  MISSED
  REJECTED
  CANCELLED
  INTERRUPTED
}

model CallLog {
  id              String        @id @default(uuid())
  callId          String        @unique
  conversationId  String
  callerId        String
  calleeId        String?       // Nullable cho cuộc gọi nhóm
  participants    Json          // Danh sách object/ID người tham gia: [{ userId, displayName, role, status }]
  callType        CallType
  callStatus      CallLogStatus
  startedAt       DateTime      @default(now())
  answeredAt      DateTime?
  endedAt         DateTime?
  durationSeconds Int           @default(0)
  endedBy         String?       // userId của người kết thúc / từ chối / hủy (nếu có)
  createdAt       DateTime      @default(now())

  @@index([conversationId, createdAt(sort: Desc)])
  @@index([callerId])
}
```

> **Lưu ý:** Có thể dùng bảng `CallLog` riêng liên kết `conversationId` hoặc gắn vào hệ thống tin nhắn hệ thống, miễn trả về đúng contract JSON bên dưới và dùng `callId` làm khóa **idempotent** (`UNIQUE`).

---

## 3. REST API contract và implementation

### `GET /api/chat/conversations/:conversationId/call-logs`

- **Trạng thái source:** Đã gắn trong `backend/src/routes/chatRoutes.js`, đi qua xác thực và membership check; live deployment chưa được kiểm chứng.
- **Authentication:** `Authorization: Bearer <accessToken>`
- **Authorization:** Kiểm tra user hiện tại là thành viên hợp lệ của `conversationId` (trả `403 Forbidden` nếu không phải thành viên, `404 Not Found` nếu hội thoại không tồn tại).
- **Query Parameters (Phân trang):**
  - `limit`: Số bản ghi tối đa mỗi trang (mặc định `30`, tối đa `100`).
  - `before`: Cursor phân trang (ID của `CallLog` cũ nhất hiện có hoặc ISO-8601 timestamp `createdAt`).
  - *(Tùy chọn bổ sung)* `offset`: Hỗ trợ fallback offset nếu không truyền `before`.

#### Ví dụ Request
```http
GET /api/chat/conversations/conv_9f8e7d/call-logs?limit=30&before=2026-12-03T13:15:00.000Z
Authorization: Bearer <jwt_token>
```

#### Ví dụ Response (`200 OK`)
```json
{
  "callLogs": [
    {
      "id": "cl_01J9XYZ",
      "callId": "call_a1b2c3d4",
      "conversationId": "conv_9f8e7d",
      "callerId": "usr_alice",
      "participants": [
        {
          "userId": "usr_alice",
          "displayName": "Alice"
        },
        {
          "userId": "usr_bob",
          "displayName": "Bob"
        }
      ],
      "callType": "AUDIO",
      "callStatus": "COMPLETED",
      "startedAt": "2026-12-03T13:00:00.000Z",
      "answeredAt": "2026-12-03T13:00:06.000Z",
      "endedAt": "2026-12-03T13:12:41.000Z",
      "durationSeconds": 755,
      "endedBy": "usr_alice",
      "createdAt": "2026-12-03T13:12:41.000Z"
    },
    {
      "id": "cl_01J9XYW",
      "callId": "call_e5f6g7h8",
      "conversationId": "conv_9f8e7d",
      "callerId": "usr_bob",
      "participants": [
        { "userId": "usr_bob", "displayName": "Bob" },
        { "userId": "usr_alice", "displayName": "Alice" }
      ],
      "callType": "VIDEO",
      "callStatus": "MISSED",
      "startedAt": "2026-12-03T12:40:00.000Z",
      "answeredAt": null,
      "endedAt": "2026-12-03T12:40:30.000Z",
      "durationSeconds": 0,
      "endedBy": null,
      "createdAt": "2026-12-03T12:40:30.000Z"
    }
  ],
  "pagination": {
    "limit": 30,
    "hasMore": false,
    "nextCursor": null
  }
}
```

---

## 4. Socket.IO Events trong implementation

### A. `call_log_created` (Server → Clients)
- **Thời điểm phát:** Ngay sau khi Backend tạo bản ghi `CallLog` ở trạng thái kết thúc hợp lệ.
- **Đối tượng nhận:** Toàn bộ thành viên trong `conversationId` (emit tới room `conversation:<conversationId>` và/hoặc từng room `user:<memberId>` để user đang ở màn hình danh sách hoặc màn hình chat đều nhận được).
- **Payload JSON:**
```json
{
  "event": "call_log_created",
  "conversationId": "conv_9f8e7d",
  "callLog": {
    "id": "cl_01J9XYZ",
    "callId": "call_a1b2c3d4",
    "conversationId": "conv_9f8e7d",
    "callerId": "usr_alice",
    "participants": [
      { "userId": "usr_alice", "displayName": "Alice" },
      { "userId": "usr_bob", "displayName": "Bob" }
    ],
    "callType": "VIDEO",
    "callStatus": "REJECTED",
    "startedAt": "2026-12-03T14:44:50.000Z",
    "answeredAt": null,
    "endedAt": "2026-12-03T14:45:00.000Z",
    "durationSeconds": 0,
    "endedBy": "usr_bob",
    "createdAt": "2026-12-03T14:45:00.000Z"
  }
}
```

### B. `call_log_updated` (Server → Clients, tùy chọn)
- **Thời điểm phát:** Khi bản ghi `CallLog` đã tồn tại cần cập nhật bổ sung (ví dụ đối soát lại `endedAt`/`durationSeconds` hoặc trạng thái `INTERRUPTED`).
- **Payload JSON:** Cấu trúc tương tự `call_log_created`.

> **Lưu ý tương thích:** Android hỗ trợ đọc cả cấu trúc bọc `{ "conversationId": "...", "callLog": { ... } }` lẫn payload phẳng `{ "callId": "...", "conversationId": "...", ... }`.

---

## 5. Quy tắc nghiệp vụ bắt buộc phía Backend

1. **Chỉ ghi nhận khi kết thúc hợp lệ:** Không tạo `CallLog` khi cuộc gọi đang ở trạng thái `RINGING` hoặc `ACTIVE`.
2. **Idempotency theo `callId`:**
   - Dùng `callId` làm khóa `UNIQUE` (`upsert` hoặc transaction kiểm tra tồn tại).
   - Khi hai bên gửi `call_end` gần như đồng thời, chỉ tạo **1 bản ghi duy nhất**.
3. **Tính thời lượng phía Server (`durationSeconds`):**
   - Nếu `answeredAt != null` và `endedAt != null`:
     $$\text{durationSeconds} = \max\left(0,\ \left\lfloor \frac{\text{endedAt} - \text{answeredAt}}{1000} \right\rfloor\right)$$
   - **Không** tính thời gian đổ chuông (`answeredAt - startedAt`).
   - **Không** tin `durationSeconds` do client tự gửi nếu Backend có `answeredAt` và `endedAt`.
   - Nếu chưa từng được nhận (`answeredAt == null`), `durationSeconds` luôn bằng `0`.
4. **Phân loại trạng thái `callStatus` chính xác:**
   - `COMPLETED`: Đã có `answeredAt != null` và kết thúc bình thường (`call_end`).
   - `INTERRUPTED`: Đã có `answeredAt != null` nhưng kết thúc do mất kết nối / rớt socket / timeout media. **Tuyệt đối không ghi thành `MISSED` nếu đã kết nối (`answeredAt != null`).**
   - `MISSED`: Chưa có `answeredAt`, hết thời gian đổ chuông (`call_timeout`) hoặc callee offline không phản hồi.
   - `CANCELLED`: Chưa có `answeredAt`, `callerId` chủ động hủy (`call_end`) trước khi callee nghe máy.
   - `REJECTED`: Chưa có `answeredAt`, callee từ chối (`call_reject`, kể cả trường hợp `busy`).
5. **Dedupe phía Android:**
   - Android dùng `callId` làm khóa khử trùng lặp khi hợp nhất dữ liệu từ REST API (`GET .../call-logs`) và Socket.IO (`call_log_created` / `call_log_updated`).
   - Khi gộp vào dòng thời gian chat, `ChatMessage` đại diện cho `CallLog` dùng ID ổn định `call_log_<callId>` và sắp xếp theo `createdAtEpochMillis`.
