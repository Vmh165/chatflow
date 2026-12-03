# Kiến trúc ChatFlow

## Giai đoạn khởi tạo

Ứng dụng bắt đầu bằng một Android application module để giảm độ phức tạp build. Mã được nhóm theo feature và layer trong namespace `com.chatflow.android`; khi có nhiều feature/domain ổn định, có thể tách thành Gradle modules mà không đổi package công khai.

```text
app/src/main/java/com/chatflow/android/
  ui/                 composition root, navigation, theme
  feature/<feature>/  Compose screen, ViewModel, UI state
  domain/             model và use case
  data/               repository implementation, DTO, Firebase
```

## Ranh giới dữ liệu

UI phát sự kiện đến ViewModel; ViewModel đưa state bất biến ra UI qua Flow/StateFlow. Domain định nghĩa model và repository contract. Data implement repository bằng Firebase. Security Rules và trusted Cloud Functions xác thực quyền; client không được tự quyết định quyền truy cập.

## Firebase dự kiến

- Authentication: email/password trước; nhà cung cấp khác chỉ bật sau khi cấu hình được xác minh.
- Firestore: hồ sơ công khai tối thiểu, quan hệ bạn bè, conversation và message.
- Storage: media riêng tư theo đường dẫn/UID và quyền truy cập trong Rules.
- FCM/Cloud Functions: gửi thông báo từ backend tin cậy, không nhúng bí mật server trong APK.

Chưa tạo schema/rules thực thi cho tới khi xác định chính sách quyền và có Firebase project thật.
