# API dashboard quản trị và tổng hợp khoản thu

Base URL: `http://localhost:8080/booking-schedule`.
Header: `Authorization: Bearer <access_token>`.
Chỉ `SCOPE_ADMIN` và `SCOPE_SUPER_ADMIN` được truy cập toàn bộ nhóm API này.
Staff/Doctor/Patient nhận 403; chưa đăng nhập nhận 401.

## 1. Các endpoint

| Method | Endpoint | Mục đích |
| --- | --- | --- |
| GET | `/api/admin/dashboard/summary` | Thẻ tổng quan hôm nay, số việc cần xử lý và quy mô hệ thống |
| POST | `/api/admin/dashboard/analytics` | Số lịch theo ngày, cơ cấu trạng thái, top 5 chuyên khoa/bác sĩ |
| POST | `/api/admin/dashboard/revenue` | Tổng tiền đã thu, theo ngày và phương thức thanh toán |
| GET | `/api/admin/dashboard/today-appointments?page=0&size=10&upcomingOnly=false` | Danh sách lịch khám hôm nay |

Kết quả theo envelope hiện có: `{"code":1000,"result": ...}`.
Các ví dụ bên dưới minh họa cấu trúc, không phải số liệu thực tế.

### Request body cho analytics và revenue

Gửi `POST`, header `Content-Type: application/json` và ngày trong JSON body:

```json
{
  "fromDate": "2026-11-01",
  "toDate": "2026-11-14"
}
```

Gửi `{}` hoặc hai trường null để dùng khoảng mặc định; có thể chỉ gửi một trường ngày theo quy tắc bên dưới. Body là bắt buộc; thiếu body, JSON null, JSON sai cấu trúc hoặc ngày không hợp lệ trả 400/code 9301. Không gửi ngày qua query params và không dùng GET kèm body.

`GET /summary` và `GET /today-appointments` giữ nguyên; `page`, `size`, `upcomingOnly` của danh sách hôm nay vẫn là query params vì API này không có bộ lọc khoảng ngày.

## 2. Quy tắc khoảng ngày và thời gian

- Múi giờ nghiệp vụ: `Asia/Ho_Chi_Minh` (UTC+7), độc lập timezone của máy chạy ứng dụng.
- `fromDate`/`toDate` định dạng ISO `yyyy-MM-dd`; tính cả hai ngày.
- Bỏ cả hai: 30 ngày gần nhất, gồm hôm nay. Chỉ truyền `toDate`: lấy 30 ngày kết thúc ở ngày đó. Chỉ truyền `fromDate`: kết thúc hôm nay.
- Tối đa 366 ngày, năm trong 1900–9999, `fromDate <= toDate`.
- Khoảng timestamp sử dụng `[fromDate 00:00, toDate + 1 ngày 00:00)`.
- Dữ liệu timestamp hiện có là `LocalDateTime`; API đọc trực tiếp theo quy ước giờ địa phương của hệ thống, không tự chuyển timezone hay sửa dữ liệu cũ. Nếu trước đây có bản ghi lưu theo UTC thì cần chuẩn hóa riêng trước khi dùng báo cáo.
- Bộ lọc ngày chỉ áp dụng analytics/revenue. Summary và today-appointments luôn theo ngày hiện tại ở UTC+7.

## 3. Summary

```json
{
  "code": 1000,
  "result": {
    "date": "2026-11-14",
    "timezone": "Asia/Ho_Chi_Minh",
    "appointmentsToday": 30,
    "confirmedToday": 12,
    "completedToday": 8,
    "collectedToday": 2400000,
    "pendingAppointments": 5,
    "reviewRequiredTransactions": 2,
    "totalPatients": 120,
    "workingDoctorsToday": 6,
    "activeSpecialties": 4,
    "activeServices": 15,
    "successfulPaymentsMissingPaidAt": 1
  }
}
```

| Trường | Cách tính / phạm vi |
| --- | --- |
| appointmentsToday | Tất cả lịch có `appointmentDate` hôm nay, gồm cả hủy/không đến |
| confirmedToday | Lịch hôm nay hiện ở `CONFIRMED` |
| completedToday | Lịch có ngày khám hôm nay hiện ở `COMPLETED`; không phải số lần chuyển trạng thái trong ngày |
| collectedToday | Tổng `Payment.amount` với trạng thái hiện tại `SUCCESS`, `paidAt` trong hôm nay |
| pendingAppointments | Tất cả lịch `PENDING` trên toàn hệ thống, không giới hạn ngày |
| reviewRequiredTransactions | Số lần thanh toán `REVIEW_REQUIRED` toàn hệ thống; một khoản thu có thể có nhiều lần cần đối soát |
| totalPatients | Tổng hồ sơ Patient, không phải tổng tài khoản User |
| workingDoctorsToday | Số bác sĩ khác nhau đang ACTIVE, có lịch làm việc hôm nay OPEN hoặc FULL; nhiều ca vẫn đếm một bác sĩ |
| activeSpecialties / activeServices | Danh mục có trạng thái ACTIVE |
| successfulPaymentsMissingPaidAt | Tổng khoản thu SUCCESS thiếu paidAt toàn hệ thống; bị loại khỏi tổng tiền theo ngày |

## 4. Analytics

`result` gồm:

```json
{
  "fromDate": "2026-11-14",
  "toDate": "2026-11-14",
  "timezone": "Asia/Ho_Chi_Minh",
  "totalAppointments": 10,
  "newlyCreatedAppointments": 7,
  "statusCounts": {
    "PENDING": 1,
    "CONFIRMED": 3,
    "IN_PROGRESS": 1,
    "COMPLETED": 3,
    "CANCELLED": 1,
    "NO_SHOW": 1
  },
  "dailyAppointments": [{"date":"2026-11-14","count":10}],
  "topSpecialties": [{"id":1,"name":"Nội tổng quát","count":8}],
  "topDoctors": [{"id":2,"name":"Nguyễn Văn A","count":5}]
}
```

- `totalAppointments`, `dailyAppointments`, `statusCounts`: theo **ngày khám**; luôn đủ 6 trạng thái, trạng thái không có trả 0.
- `newlyCreatedAppointments`: theo **createdAt**, để phân biệt số lịch mới tạo với số lịch được khám trong kỳ.
- Chuỗi ngày tăng dần, tự điền 0 cho ngày không có lịch.
- Top chuyên khoa dựa vào `Appointment.service.specialty`; top bác sĩ dựa vào `Appointment.doctor`.
- Top chỉ tính PENDING/CONFIRMED/IN_PROGRESS/COMPLETED, loại CANCELLED/NO_SHOW. Tối đa 5 mục, số lượt giảm dần; bằng nhau sắp theo ID tăng dần.
- Lịch không có chuyên khoa ở dịch vụ vẫn được tính vào tổng lịch nhưng không có trong top chuyên khoa.
- Đây là trạng thái hiện tại của các lịch trong kỳ, không phải lịch sử trạng thái tại một thời điểm quá khứ. Tên/phân loại chuyên khoa và bác sĩ là dữ liệu danh mục hiện tại.

## 5. Revenue

```json
{
  "code": 1000,
  "result": {
    "fromDate": "2026-11-14",
    "toDate": "2026-11-14",
    "timezone": "Asia/Ho_Chi_Minh",
    "currency": "VND",
    "successfulPayments": 2,
    "collectedAmount": 500000,
    "dailyRevenue": [{"date":"2026-11-14","successfulPayments":2,"collectedAmount":500000}],
    "byPaymentMethod": [{"method":"PAYOS","successfulPayments":2,"collectedAmount":500000}],
    "successfulPaymentsMissingPaidAt": 0
  }
}
```

- Chỉ cộng **Payment** hiện ở SUCCESS, theo **paidAt**; không cộng PaymentTransaction, không dùng giá Service hiện tại, không dùng ngày tạo khoản thu hay ngày khám.
- Loại PENDING/FAILED/REFUNDED. Một lịch bị hủy nhưng khoản thu còn SUCCESS vẫn được tính vì tiền đã thu chưa được đánh dấu hoàn.
- Đây là **tiền đã thu từ các khoản đang SUCCESS**, không phải doanh thu kế toán, lợi nhuận hay dòng tiền ròng sau hoàn tiền. Hệ thống chưa có sổ hoàn tiền và thời điểm hoàn; nếu một khoản chuyển REFUNDED thì báo cáo kỳ paidAt cũ sẽ thay đổi.
- SUCCESS thiếu paidAt bị loại, không tự dùng createdAt thay thế. Bộ đếm thiếu ngày là toàn hệ thống, không lọc được theo kỳ vì chưa có ngày thanh toán.
- `dailyRevenue` đủ ngày và điền 0; `byPaymentMethod` chỉ có phương thức thực sự phát sinh trong kỳ, sắp theo tên phương thức. Không có dữ liệu trả danh sách phương thức rỗng.
- Amount sử dụng BigDecimal, giữ phần thập phân hiện có; FE định dạng tiền VND ở lớp hiển thị.

## 6. Lịch hôm nay

- `page` bắt đầu từ 0, mặc định 0; `size` mặc định 10, trong 1–100. Không hỗ trợ sort tùy ý. Offset không vượt Integer.MAX_VALUE.
- `upcomingOnly=false` (mặc định): tất cả trạng thái hôm nay.
- `upcomingOnly=true`: lịch IN_PROGRESS hoặc CONFIRMED có giờ bắt đầu >= thời điểm hiện tại. Lịch xác nhận đã quá giờ bắt đầu không thuộc tập này; dùng danh sách đầy đủ để kiểm tra lịch đến trễ.
- Sắp theo giờ bắt đầu tăng dần, sau đó ID tăng dần. Phân trang ở database.
- Response `ApiResponse<Page<TodayAppointment>>`, dùng `result.content`, `totalElements`, `totalPages`, `number`, `size`.
- Mỗi dòng có `id`, `appointmentCode`, `patientId`, `patientName`, `doctorId`, `doctorName`, `specialtyId`, `specialtyName`, `serviceName`, `appointmentDate`, `startTime`, `endTime`, `status`. Chuyên khoa có thể null.

## 7. Ghép giao diện FE

1. Vào dashboard: gọi summary, analytics, revenue và today-appointments. Bốn thẻ chính: appointmentsToday, pendingAppointments, completedToday, collectedToday.
2. Dùng confirmedToday làm chú thích trong thẻ tổng lịch; nhóm số phụ dùng totalPatients/workingDoctorsToday/activeSpecialties/activeServices.
3. Bộ lọc 7 ngày/30 ngày/tháng này/tùy chọn chỉ tải lại analytics và revenue. FE gửi ngày địa phương dạng yyyy-MM-dd, tránh cắt chuỗi UTC từ toISOString làm lệch ngày.
4. Biểu đồ cột dùng dailyAppointments; biểu đồ tiền dùng dailyRevenue; vòng trạng thái dùng statusCounts; thanh ngang dùng topSpecialties. Có thể thêm topDoctors ở tab riêng.
5. Bấm lịch chờ: dùng API tìm lịch quản trị hiện có với status=PENDING. Bấm đối soát: dùng POST `/api/admin/payments/transactions/search` với `{"status":"REVIEW_REQUIRED"}`. Không tự đổi trạng thái tài chính tại FE.
6. Bảng hôm nay dùng today-appointments, cho chuyển sang bộ lọc sắp tới. Bấm từng dòng mở chi tiết lịch hiện có.
7. Khoản thu cần đối soát hiển thị nổi bật khi reviewRequiredTransactions > 0. Hiển thị chú thích dữ liệu khi successfulPaymentsMissingPaidAt > 0.
8. Phân biệt lỗi tải với số 0 thật; khi đổi khoảng ngày bỏ qua response cũ đến muộn. Xóa cache admin khi đăng xuất/đổi tài khoản. Khi qua ngày mới theo UTC+7 tải lại summary và danh sách hôm nay.

## 8. Lỗi và vận hành

- 400 / code **9301**: ngày sai định dạng, khoảng ngày sai/quá dài, page/size sai, tham số sai kiểu.
- 401: chưa đăng nhập/hết token. 403: sai vai trò.
- Khởi động lại backend sau khi build để có endpoint mới. Chưa có thay đổi FE trong đợt này.
- Không thêm cột/bảng; dữ liệu nghiệp vụ không bị sửa bởi API dashboard.
- Truy vấn tổng hợp chạy tại database; chỉ kết quả theo ngày/top và một trang lịch được đưa về ứng dụng. Các truy vấn trong một response dùng transaction read-only REPEATABLE_READ (với MySQL/InnoDB). Các endpoint riêng có thể lệch nhẹ nếu có giao dịch mới giữa các lần gọi.
- Khi dữ liệu lớn, đánh giá EXPLAIN và chỉ mục hiện có trước khi bổ sung: appointments(appointment_date,status), appointments(created_at), payments(payment_status,paid_at), payment_transactions(status), doctor_schedules(work_date,status). Chưa tự chạy DDL trên database đang hoạt động.
