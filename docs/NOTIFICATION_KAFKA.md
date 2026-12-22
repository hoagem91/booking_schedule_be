# Thông báo nghiệp vụ qua Kafka

## Phạm vi và quy tắc nghiệp vụ

`notifications` vẫn là nguồn dữ liệu chính cho hộp thư thông báo trong ứng dụng. Khi nghiệp vụ tạo thông báo, Examine ghi bản ghi `Notification` và event vào `notification_outbox` trong cùng transaction. Publisher gửi event lên Kafka sau đó; lỗi Kafka không làm rollback việc đặt/hủy lịch hoặc làm mất thông báo đã lưu.

Khi bật email, một Kafka consumer đọc event, tra email hiện tại của tài khoản theo `userId`, rồi gửi email giao dịch qua Brevo. Email được gửi tới địa chỉ đăng ký trong `users.email`; địa chỉ email không được đưa vào Kafka payload.

Luồng hiện tại phát event cho các thông báo mà `AppointmentLifecycle` tạo, gồm:

- Đặt lịch thành công (`APPOINTMENT_CREATED`).
- Thay đổi trạng thái lịch hẹn (`APPOINTMENT_CONFIRMED`, `APPOINTMENT_IN_PROGRESS`, `APPOINTMENT_COMPLETED`, `APPOINTMENT_NO_SHOW`).
- Hủy lịch hẹn (`APPOINTMENT_CANCELLED`), bao gồm hủy do bệnh nhân, Admin/Staff hoặc do hủy ca bác sĩ.

Hủy lặp một lịch đã `CANCELLED` không tạo thêm bản ghi thông báo hoặc event. Email tắt mặc định; SMS và push chưa được triển khai.

## Luồng xử lý

1. `AppointmentService` hoặc `DoctorScheduleService` thực hiện nghiệp vụ trong transaction.
2. `AppointmentLifecycle` lưu `Notification` và `NotificationOutbox` trong transaction đó. Nếu transaction rollback, cả hai bản ghi đều rollback.
3. `NotificationOutboxPublisher` quét tối đa 50 event chưa gửi mỗi lượt, theo thứ tự tạo.
4. Publisher gửi JSON lên topic `examine.notifications.v1`, dùng `userId` làm Kafka key để các event của cùng người nhận đi cùng partition.
5. Publisher chỉ điền `published_at` sau khi Kafka xác nhận gửi. Nếu gửi lỗi, event vẫn ở trạng thái chờ và được thử lại sau.
6. Nếu `NOTIFICATION_EMAIL_ENABLED=true`, consumer tra tài khoản bệnh nhân và gửi email qua Brevo. Event đã gửi hoặc đã được ghi nhận bỏ qua không được gửi lại khi Kafka phát lại cùng `eventId`.
7. Nếu gửi email lỗi tạm thời, consumer retry 3 lần sau mỗi 1 giây; nếu vẫn lỗi, event được chuyển vào dead-letter topic `examine.notifications.email.dlt`.

Giao nhận Kafka là **at least once**. Nếu tiến trình dừng sau khi Kafka nhận event nhưng trước khi DB ghi `published_at`, event có thể được gửi lại. Consumer ghi `eventId` vào `notification_email_deliveries` để bỏ qua event đã xử lý. Nếu tiến trình dừng sau khi Brevo nhận email nhưng trước khi DB ghi trạng thái `SENT`, email vẫn có thể được gửi lại khi Kafka retry.

## Schema event

```json
{
  "eventId": "uuid",
  "eventType": "NOTIFICATION_CREATED",
  "occurredAt": "2026-12-15T10:00:00",
  "notificationId": 25,
  "userId": 42,
  "title": "Lịch hẹn đã bị hủy",
  "content": "Lịch hẹn LH-... ngày 2026-12-15: CANCELLED",
  "notificationType": "APPOINTMENT_CANCELLED",
  "referenceId": 25
}
```

Payload chỉ chứa nội dung thông báo hiện có cùng ID người nhận và bản ghi tham chiếu; không gửi lý do khám hoặc dữ liệu lâm sàng.

## Cấu hình

Các giá trị mặc định khai báo trong `src/main/resources/application.yaml`:

| Biến môi trường | Mặc định | Mục đích |
|---|---|---|
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9094` | Địa chỉ Kafka mà ứng dụng Examine truy cập được |
| `KAFKA_NOTIFICATION_TOPIC` | `examine.notifications.v1` | Topic phát event thông báo |
| `KAFKA_OUTBOX_PUBLISH_INTERVAL_MS` | `5000` | Chu kỳ publisher quét outbox, đơn vị mili giây |
| `NOTIFICATION_EMAIL_ENABLED` | `false` | Bật Kafka consumer gửi email |
| `KAFKA_NOTIFICATION_EMAIL_GROUP` | `examine-notification-email` | Consumer group riêng cho email |
| `KAFKA_NOTIFICATION_EMAIL_DLT` | `examine.notifications.email.dlt` | Topic lưu event gửi email lỗi sau retry |
| `BREVO_API_KEY` | rỗng | API key Brevo; chỉ cần khi bật email |
| `BREVO_SENDER_EMAIL` | rỗng | Địa chỉ sender đã xác minh trên Brevo |
| `BREVO_SENDER_NAME` | `Examine Clinic` | Tên hiển thị người gửi |
| `BREVO_API_URL` | `https://api.brevo.com` | Base URL Brevo |

Brevo gửi email giao dịch qua `POST /v3/smtp/email`, xác thực bằng header `api-key`; sender phải được cấu hình/xác minh trong tài khoản Brevo. Xem [Brevo transactional email API](https://developers.brevo.com/reference/send-transac-email).

Profile local cần MySQL hoạt động và database `booking_schedule` truy cập được. `ddl-auto: update` sẽ tạo bảng `notification_outbox` khi ứng dụng khởi động. Nếu bảng đã được tạo trước đó với kiểu `VARCHAR` ngắn cho `payload`, Hibernate có thể không tự đổi kiểu cột; nâng cấp schema hiện có bằng:

```sql
ALTER TABLE notification_outbox MODIFY COLUMN payload TEXT NOT NULL;
```

Nếu môi trường dùng migration có quản lý, hãy đưa thay đổi kiểu cột này vào migration thay vì chạy SQL thủ công.

## Chạy và xác nhận luồng thông báo

Các lệnh dưới đây dùng PowerShell. Cần cài Docker Desktop, khởi động Docker Engine và có MySQL theo cấu hình local của Examine.

### 1. Khởi động Kafka

Có thể dùng broker trong `bookteria`:

```powershell
docker compose -f 'D:\WorkSpace\Program-Language\springboot\bookteria\docker-compose.yml' up -d kafka
```

Tạo topic trước khi chạy Examine và consumer:

```powershell
docker exec kafka /opt/bitnami/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --create --if-not-exists --topic examine.notifications.v1 --partitions 3 --replication-factor 1
```

Tạo dead-letter topic cho email consumer:

```powershell
docker exec kafka /opt/bitnami/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --create --if-not-exists --topic examine.notifications.email.dlt --partitions 3 --replication-factor 1
```

Xác nhận topic đã tồn tại:

```powershell
docker exec kafka /opt/bitnami/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --describe --topic examine.notifications.v1
```

Ứng dụng chạy trực tiếp trên Windows sẽ kết nối tới broker qua cổng `localhost:9094`. Trong container Kafka, lệnh quản trị dùng `localhost:9092`.

### 2. Chạy Examine

Mở terminal tại thư mục gốc dự án `examine`, rồi chạy:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
```

Nếu MySQL/Kafka dùng địa chỉ khác, đặt biến môi trường trước khi chạy, ví dụ:

```powershell
$env:MYSQLHOST = 'localhost'
$env:MYSQLPORT = '3306'
$env:MYSQL_DATABASE = 'booking_schedule'
$env:MYSQLUSER = 'root'
$env:MYSQLPASSWORD = '<mat-khau-mysql>'
$env:KAFKA_BOOTSTRAP_SERVERS = 'localhost:9094'
$env:NOTIFICATION_EMAIL_ENABLED = 'true'
$env:BREVO_API_KEY = '<brevo-api-key>'
$env:BREVO_SENDER_EMAIL = 'no-reply@your-verified-domain.com'
$env:BREVO_SENDER_NAME = 'Examine Clinic'
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
```

Đợi log báo ứng dụng khởi động thành công và Hibernate tạo/cập nhật schema. Nếu không truy cập được MySQL, hãy kiểm tra database và các biến `MYSQL*` trước; `ddl-auto: update` tạo/cập nhật bảng nhưng không khởi động MySQL hoặc tạo database server giúp bạn.

Brevo cần API key hợp lệ và sender đã xác minh. Nếu chưa cấu hình thông tin gửi, giữ `NOTIFICATION_EMAIL_ENABLED=false`; ứng dụng vẫn lưu notification và phát Kafka event nhưng không gửi email. Consumer group mới dùng `auto-offset-reset=earliest`, nên lần đầu bật email sẽ đọc lại event cũ còn trong topic. Chỉ bật gửi thật sau khi đã kiểm tra backlog.

### 3. Theo dõi topic

Mở terminal khác và chạy consumer để xem key cùng payload:

```powershell
docker exec -it kafka /opt/bitnami/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic examine.notifications.v1 --from-beginning --property print.key=true --property key.separator=" | "
```

### 4. Kích hoạt nghiệp vụ tạo thông báo

Gọi API bằng tài khoản/role phù hợp và dữ liệu lịch hợp lệ. Các thao tác sau tạo notification và event Kafka:

- Đặt lịch bệnh nhân: `POST /booking-schedule/api/patient/appointments`.
- Bệnh nhân hủy lịch: `PATCH /booking-schedule/api/patient/appointments/{id}/cancel` (phải còn trong thời hạn được phép hủy).
- Admin/Staff xác nhận, bắt đầu, hoàn thành hoặc hủy lịch tại `/booking-schedule/api/admin/appointments/{id}/...`.
- Hủy ca bác sĩ khi ca có lịch sử: các lịch `PENDING`/`CONFIRMED` bị hủy và phát thông báo cho từng bệnh nhân tương ứng.

Sau thao tác thành công, kiểm tra:

1. Bản ghi mới có trong bảng `notifications`.
2. Bản ghi tương ứng trong `notification_outbox` có `published_at` khác `NULL`, `attempts` bằng 0 và `last_error` bằng `NULL`.
3. Kafka consumer hiển thị event JSON trên topic. Outbox được quét theo chu kỳ nên có thể chờ tối đa khoảng một chu kỳ publisher sau khi transaction commit.
4. Khi bật email và tài khoản có `users.email`, có một hàng `SENT` trong `notification_email_deliveries` kèm `provider_message_id`.

```sql
SELECT event_id, user_id, status, provider_message_id, sent_at
FROM booking_schedule.notification_email_deliveries
ORDER BY created_at DESC
LIMIT 10;
```

Trạng thái `SENT` và log `Brevo accepted notification email` nghĩa là Brevo đã chấp nhận yêu cầu gửi; log bao gồm `recipientEmail`, `notificationType` và `providerMessageId`. Để xác nhận thư tới hộp thư, kiểm tra inbox/spam hoặc Brevo transactional logs. Nếu API gửi lỗi, log `Notification email send failed` ghi event, địa chỉ nhận và nguyên nhân; consumer retry rồi chuyển event vào DLT nếu hết số lần retry.

Nếu consumer báo `UNKNOWN_TOPIC_OR_PARTITION`, hãy tạo/xác nhận topic bằng lệnh ở bước 1. Nếu `published_at` vẫn `NULL`, kiểm tra log `Could not publish notification event`, trạng thái broker, `KAFKA_BOOTSTRAP_SERVERS` và `last_error`. Event sẽ được giữ trong outbox để retry; không cần gọi lại thao tác nghiệp vụ để phát lại. Nếu event đã có trên Kafka nhưng chưa có delivery row, kiểm tra `NOTIFICATION_EMAIL_ENABLED`, log consumer, dead-letter topic, `BREVO_API_KEY` và sender đã xác minh.

## Chạy kiểm thử

Tại thư mục gốc Examine:

```powershell
.\mvnw.cmd test
```

Kiểm thử unit hiện xác nhận schema payload và chỉ đánh dấu outbox sau khi Kafka xác nhận. Kiểm thử tự động không cần broker thật; để xác nhận gửi event đầu cuối cần thực hiện các bước chạy Kafka và API ở trên.


## API hộp thư thông báo cho FE

BE cung cấp API đọc từ bảng `notifications`. Các thao tác sử dụng tài khoản hiện tại và chỉ áp dụng cho thông báo của tài khoản đó. API hoạt động với dữ liệu đã lưu kể cả khi gửi email đang tắt. FE có thể hiển thị trực tiếp `title` và `content`.

Base URL khi chạy Examine trực tiếp là `http://localhost:8080/booking-schedule`. Nếu FE đi qua proxy, dùng base URL tương ứng của proxy.

| Phương thức | Đường dẫn | Kết quả trong `result` |
|---|---|---|
| GET | `/api/notifications?page=0&size=20&unreadOnly=false` | Danh sách phân trang |
| GET | `/api/notifications/unread-count` | `{"unreadCount": 3}` |
| PATCH | `/api/notifications/{id}/read` | Thông báo sau khi đánh dấu đã đọc |
| PATCH | `/api/notifications/read-all` | `{"updatedCount": 3}` |

Các tham số của API danh sách đều tùy chọn. `page` bắt đầu từ 0, `size` từ 1 đến 100 và mặc định là 20. Đặt `unreadOnly=true` để lấy các thông báo chưa đọc. Danh sách sắp xếp theo `createdAt` giảm dần, sau đó theo `id` giảm dần.

Ví dụ kết quả danh sách

~~~json
{
  "code": 1000,
  "result": {
    "content": [
      {
        "id": 15,
        "userId": 16,
        "title": "Lịch hẹn đã được xác nhận",
        "content": "Lịch hẹn LH-001 ngày 2026-12-15: CONFIRMED",
        "type": "APPOINTMENT_CONFIRMED",
        "isRead": false,
        "referenceId": 12,
        "createdAt": "2026-12-15T22:43:10"
      }
    ],
    "page": 0,
    "size": 20,
    "totalElements": 1,
    "totalPages": 1,
    "first": true,
    "last": true
  }
}
~~~

### Cách dùng trên FE

1. Sau khi đăng nhập, gọi API đếm để hiển thị số trên biểu tượng chuông.
2. Khi mở hộp thư, gọi API danh sách. Duyệt danh sách `result.content` và hiển thị trường `content` của từng thông báo. Dùng `result.last` để biết còn trang tiếp theo hay không.
3. Khi người dùng mở một thông báo, gọi API đánh dấu đã đọc rồi cập nhật số đếm. Có thể dùng `type` và `referenceId` để mở chi tiết lịch hẹn.
4. Khi người dùng chọn đọc tất cả, gọi API `read-all` rồi tải lại danh sách và số đếm. Gọi lặp lại chỉ cập nhật những thông báo còn chưa đọc.
5. Để nhận cập nhật định kỳ, FE có thể gọi API đếm mỗi 15–30 giây và tải lại danh sách đang mở theo cùng chu kỳ. Việc tải lại giúp cập nhật cả khi số chưa đọc giữ nguyên. Dừng bộ đếm thời gian khi rời trang hoặc đăng xuất.

ID thông báo không thuộc tài khoản hiện tại hoặc không tồn tại trả về HTTP 404. Tham số phân trang ngoài giới hạn trả về HTTP 400.

API hộp thư sử dụng nội dung đã lưu trong `notifications`. Brevo tiếp tục gửi email qua Kafka theo luồng ở trên. Trạng thái `SENT` cho biết Brevo đã chấp nhận yêu cầu gửi. Theo dõi thư đã tới hộp thư cần dữ liệu sự kiện từ Brevo, hiện chưa được cung cấp qua API này.

### Nội dung đã thực hiện

- Thêm `NotificationController` và `NotificationService` cho danh sách, số chưa đọc, đọc một và đọc tất cả.
- Mở rộng `NotificationRepository` với truy vấn phân trang, đếm và cập nhật hàng loạt.
- Thêm DTO kết quả phân trang, số chưa đọc và số bản ghi vừa cập nhật.
- Xử lý thông báo cũ có `is_read` bằng NULL như chưa đọc.
- Thêm kiểm thử controller và truy vấn trên cơ sở dữ liệu kiểm thử.
- Luồng gửi email qua Kafka và Brevo được giữ nguyên. SSE và WebSocket chưa được triển khai, FE có thể dùng polling theo hướng dẫn trên.

Nhóm kiểm thử notification đã chạy thành công với 8 test, gồm kiểm thử API, truy vấn H2, outbox và email dùng bộ giả lập. Đã cập nhật test email để kiểm tra tiêu đề hiện tại và nội dung HTML. Chưa xác nhận gửi thư thật hoặc chạy tích hợp với MySQL và Kafka trong lượt này.

Lệnh kiểm thử nhóm notification tại thư mục gốc

~~~powershell
.\mvnw.cmd '-Dtest=Notification*Test' test
~~~
