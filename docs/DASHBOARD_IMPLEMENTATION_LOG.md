# Quá trình triển khai dashboard quản trị

Ngày thực hiện: 14/11/2026.

## 1. Phạm vi

Triển khai BE cho dashboard đặt lịch khám: tổng quan hôm nay, hàng đợi chờ xác nhận/đối soát, tổng hợp lịch theo ngày và trạng thái, top chuyên khoa/bác sĩ, tổng tiền đã thu và danh sách lịch hôm nay. Viết hợp đồng API cho FE. Không thay đổi giao diện FE trong repository backend này.

## 2. Khảo sát và thống nhất cách tính

- Đọc entity Appointment/Payment/PaymentTransaction/DoctorSchedule/Patient/Service/Specialty và cơ chế phân quyền đang dùng.
- Xác định Payment là khoản thu 1–1 với Appointment, PaymentTransaction là nhiều lần thử. Tổng tiền lấy từ Payment để tránh nhân đôi khi thử lại hoặc có giao dịch cần đối soát.
- Lịch hẹn thống kê theo appointmentDate; số lịch được tạo mới theo createdAt. Tiền theo paidAt và trạng thái hiện tại SUCCESS.
- Chốt ngày nghiệp vụ UTC+7. Không suy đoán paidAt từ createdAt cho dữ liệu thiếu ngày thanh toán.

## 3. Thay đổi mã nguồn

| File | Thay đổi |
| --- | --- |
| dto/response/DashboardResponse.java | Các record Summary, Analytics, Revenue và các dòng dữ liệu biểu đồ/bảng |
| repository/DashboardRepository.java | HQL tổng hợp COUNT/SUM/GROUP BY; top 5; phân trang lịch hôm nay |
| service/DashboardService.java | Điều phối truy vấn, kiểm tra khoảng ngày/phân trang, điền ngày thiếu bằng 0, transaction chỉ đọc |
| controller/AdminDashboardController.java | Hai GET endpoint và hai POST endpoint nhận AnalyticsRequest qua JSON body, envelope ApiResponse, xử lý tham số/body sai với code 9301 |
| configuration/SecurityConfig.java | Giới hạn dashboard cho ADMIN/SUPER_ADMIN |
| exception/ErrorCode.java | Thêm DASHBOARD_INVALID_REQUEST (9301) |
| src/test/.../repository/DashboardPersistenceTest.java | Kiểm tra truy vấn trên schema thật qua H2 và dữ liệu nghiệp vụ mẫu |
| src/test/.../controller/DashboardApiSecurityTest.java | Kiểm tra vai trò và tham số HTTP |
| DASHBOARD_FE_API.md | Endpoint, cấu trúc dữ liệu, ví dụ, quy tắc tính, hướng dẫn tích hợp FE |

Đường dẫn Java bắt đầu tại `src/main/java/com/booking_schedule/examine/`.

## 4. Thiết kế truy vấn và độ chính xác

- Database trả kết quả tổng hợp, không tải toàn bộ entity và không cộng một trang tìm kiếm thành tổng toàn hệ thống.
- Revenue không join PaymentTransaction, tránh nhân bản khoản thu khi có nhiều lần thử.
- Dùng khoảng timestamp đầu ngày bao gồm đến đầu ngày kế tiếp không bao gồm, bảo toàn giao dịch sát nửa đêm.
- Chuỗi biểu đồ đủ ngày, cơ cấu đủ 6 trạng thái; dữ liệu trống có giá trị 0/danh sách rỗng hợp lệ.
- Top loại lịch hủy và không đến; số lịch tổng vẫn bao gồm các trạng thái này để biểu đồ cơ cấu khớp tổng.
- Danh sách hôm nay phân trang tại database, thứ tự cố định theo giờ và ID; giới hạn size 100.
- Không thêm migration hoặc sửa bản ghi thanh toán. Các chỉ mục cần đánh giá trên môi trường triển khai được ghi trong tài liệu API.

## 5. Kiểm chứng

Các trường hợp kiểm thử mới:

- SUCCESS theo paidAt, kể cả khi ngày khám nằm ngoài kỳ thu tiền.
- Giao dịch lúc 00:00 đầu kỳ và 23:59:59 cuối kỳ; 00:00 ngày kế tiếp bị loại.
- Khoản PENDING/FAILED/REFUNDED không được cộng; nhiều transaction không làm tăng tổng tiền.
- SUCCESS thiếu paidAt bị loại và được báo bằng bộ đếm riêng.
- Lịch theo ngày khám và lịch tạo mới theo ngày tạo được phân biệt.
- Cơ cấu 6 trạng thái, top loại CANCELLED/NO_SHOW, summary và danh sách hôm nay hoạt động trên dữ liệu mẫu.
- Lịch sắp tới chỉ lấy CONFIRMED chưa bắt đầu và IN_PROGRESS; phân trang có tổng số dòng.
- Database trống, ngày thiếu, khoảng ngày đảo/quá dài/ngoài giới hạn, page/size sai.
- Bốn endpoint chặn anonymous/Patient/Staff/Doctor, cho phép Admin/Super Admin.
- Tham số ngày/số/boolean sai kiểu trả 400/code 9301.

Kết quả kiểm thử tập trung: **5 test, 0 lỗi, 0 thất bại** (DashboardPersistenceTest: 3; DashboardApiSecurityTest: 2). Biên dịch `mvn -q -DskipTests compile` thành công.

Môi trường Windows hiện tại chặn Mockito tự attach Java agent (lỗi pipe khi khởi tạo). Đã chạy lại với Byte Buddy agent có sẵn trong Maven cache, bằng tham số `-DargLine=-javaagent:<đường dẫn byte-buddy-agent-1.17.8.jar>`, và toàn bộ test dashboard thành công. Không đổi cấu hình runtime của ứng dụng để xử lý hạn chế môi trường test.

Kiểm thử hồi quy toàn bộ bằng `mvn -q "-DargLine=-javaagent:<đường dẫn byte-buddy-agent-1.17.8.jar>" test`: **115 test thuộc 21 lớp, 0 thất bại, 0 lỗi**, gồm 5 test dashboard mới. `git diff --check` không phát hiện lỗi khoảng trắng. Kiểm thử truy vấn dùng H2; chưa chạy đối chiếu trên MySQL đang triển khai và chưa kiểm tra giao diện FE.

## 6. Tích hợp và giới hạn

Khởi động lại BE, FE gọi bốn endpoint theo `DASHBOARD_FE_API.md`. Đây là số tiền của các khoản hiện SUCCESS, không phải sổ kế toán hay báo cáo hoàn tiền theo thời gian. Đổi trạng thái REFUNDED sẽ làm tổng của kỳ paidAt cũ thay đổi. Cơ cấu lịch và tên danh mục cũng phản ánh dữ liệu hiện tại. Chưa triển khai so sánh tăng/giảm với kỳ trước, xuất Excel hoặc giao diện FE.


## 7. Rà soát bộ lọc ngày trong requestBody

- Phát hiện analytics/revenue đã dùng AnalyticsRequest nhưng còn khai báo GET. Chuyển sang POST để FE gửi body JSON theo cùng cách các API tìm kiếm hiện có.
- Giữ DTO AnalyticsRequest hiện có, bỏ DateTimeFormat vì annotation này dành cho binding tham số/form; JSON LocalDate được Jackson đọc theo ISO yyyy-MM-dd.
- Bổ sung xử lý HttpMessageNotReadableException tại controller dashboard: body thiếu/null, JSON sai hoặc ngày không hợp lệ trả 400/code 9301.
- Khoảng ngày đảo, quá 366 ngày hoặc ngoài 1900–9999 tiếp tục được kiểm tra ở DashboardService, không thay đổi quy tắc tính toán.
- Summary và today-appointments không có khoảng ngày tùy chọn nên giữ GET; tham số phân trang/upcomingOnly vẫn ở query.
- Kiểm tra controller hiện có: bộ lọc ngày của lịch hẹn, khoản thu, lịch bác sĩ và lịch công khai đã nhận qua DTO requestBody; không thay đổi hợp đồng API của các module này.
- Cập nhật kiểm thử quyền theo đúng HTTP method, thêm kiểm tra ngày đầy đủ/một đầu/null/mặc định và JSON không hợp lệ. Kết quả chạy lại: 7 test đạt (4 kiểm thử HTTP/quyền/body và 3 kiểm thử truy vấn/nghiệp vụ), 0 thất bại, 0 lỗi; git diff --check đạt. Bộ 115 test ở mục 5 là kết quả của đợt triển khai trước; đợt đổi requestBody chạy lại nhóm dashboard liên quan.
