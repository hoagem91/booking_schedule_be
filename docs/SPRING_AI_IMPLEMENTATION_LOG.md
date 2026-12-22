## Bổ sung FAQ hướng dẫn trực tiếp

ClinicFaqAnswers cung cấp nhóm câu hỏi thường gặp về lịch hẹn, hồ sơ, thanh toán VNPay/VietQR,
chờ xác nhận, giao dịch sai/trùng, hoàn tiền và thông tin liên hệ chưa xác thực.
FAQ chạy trước bước tra catalog/Groq; khớp cả câu sau chuẩn hóa để tránh nuốt câu hỏi phủ định,
triệu chứng hoặc nhiều ý. Nội dung không xác nhận giao dịch, không thực hiện hủy/đổi/hoàn tiền.
Các mã quick-reply mới và ví dụ nằm trong AI_CHATBOX_FE_API.md mục 8.
Không thêm thời hạn hủy, giờ mở cửa, số điện thoại hoặc chính sách hoàn tiền chưa có dữ liệu xác thực.

## Bổ sung nhận diện ý định ở backend

ClinicDirectAnswers nhận diện mẫu câu giá/thời lượng có tên rõ ràng, đối chiếu toàn bộ tên dịch vụ
hoặc tên chuyên khoa trong catalog. Không suy luận chuyên khoa từ triệu chứng, không ghép giá cho câu so sánh.
Không rõ thì chuyển Groq. Các câu tra cứu trực tiếp giới hạn 5 mục, kèm chuyên khoa để phân biệt tên trùng.
Thêm POST /api/assistant/quick-reply có xác thực, action SPECIALTIES/SERVICES/BOOKING_HELP,
không gọi AI. API /chat và history giữ tương thích. Xem hướng dẫn frontend để nối nút gợi ý.

## Bổ sung câu hỏi tự nhiên và history

Groq hiện hỗ trợ local tool calling: list_specialties và search_services, một vòng công cụ,
tối đa hai công cụ/vòng, hai request AI. Tổng hạn chờ vẫn 10 giây. Lịch sử tùy chọn tối đa 8 tin,
chỉ user/assistant, không được coi là dữ liệu phòng khám đáng tin; giá phải tra công cụ trong lượt hiện tại.
Không lưu hội thoại tại server. Xem FRONTEND_IMPLEMENTATION_GUIDE.md để gửi history.
Thông tin “câu ngoài tuyến trực tiếp không có dữ liệu” ở bản ghi cũ bên dưới đã được thay thế.

## Luồng chat nhanh (cập nhật)

Endpoint POST /api/assistant/chat và ApiResponse<String> giữ nguyên.
AssistantService hiện ưu tiên ClinicDirectAnswers rồi gọi Groq qua REST, không dùng ChatClient Gemini.
Gemini auto-configuration mặc định tắt (`spring.ai.model.chat: none`); phần Gemini bên dưới là lịch sử triển khai.

Cấu hình biến môi trường trước khi khởi động backend:

```powershell
$env:GROQ_API_KEY = "<key của bạn>"
$env:GROQ_MODEL = "llama-3.3-70b-versatile"
.\mvnw.cmd spring-boot:run
```

Model có thể đổi theo quyền truy cập của tài khoản Groq. Không ghi key thật vào source.
Nếu thiếu key: tra cứu trực tiếp vẫn chạy, câu cần AI trả hướng dẫn dự phòng ngay.

- Câu trực tiếp: Xin chào; Phòng khám có chuyên khoa nào?; Bảng giá dịch vụ; Giá <tên dịch vụ chính xác>; Cách đặt lịch.
- Chuyên khoa/dịch vụ lấy dữ liệu hiện hành, không cache giá hoặc lịch khám.
- Câu khác: một request Groq, tối đa 512 token, connect timeout 2 giây, read timeout 8 giây, không tự retry.
- Tổng thời gian chờ xử lý trong AssistantService mặc định 10 giây (ASSISTANT_REQUEST_TIMEOUT_MS), gồm cả database.
- Tối đa 8 tác vụ chat đang chạy, không xếp hàng. Quá tải/lỗi/hết hạn trả hướng dẫn dự phòng.
- Hủy tác vụ là best effort: JDBC hoặc tác vụ không hỗ trợ ngắt có thể còn chạy; số worker được giới hạn để tránh tăng vô hạn.
- Chưa có streaming. Chưa có bộ đo latency thực tế với Groq; cần key để kiểm thử end-to-end.
- Các câu ngoài tuyến trực tiếp không được gửi dữ liệu phòng khám tới Groq: prompt yêu cầu không bịa giá/bác sĩ/lịch trống và hướng dẫn tra cứu.

Kiểm tra sau khởi động bằng các câu trên và một câu tự nhiên. Log Assistant request completed cho biết thời gian toàn bộ xử lý.
Kiểm tra thêm khi thiếu key, Groq lỗi/429 và khi database chậm. Không coi fallback là câu trả lời AI thành công khi thống kê chất lượng.

---

# Nhật ký tích hợp Spring AI

## Mục tiêu

Thêm chatbot tiếng Việt cho backend Booking Schedule, hỗ trợ tra cứu thông tin công khai về chuyên khoa và dịch vụ. Chatbot không chẩn đoán, kê thuốc hoặc tự tạo lịch hẹn.

## Các thay đổi đã thực hiện

- Nâng Spring Boot lên `3.5.15` và Spring Cloud lên `2025.0.3` để tương thích với Spring AI `1.1.8`.
- Thêm Spring AI BOM và Google GenAI model starter trong `pom.xml`.
- Chuyển cấu hình provider sang Gemini Developer API với `GEMINI_API_KEY` trong `application.yaml`. Model `gemini-3.8-flash` được cấu hình tại `spring.ai.google.genai.chat.options.model`, đúng property của Spring AI 1.1.8.
- Tạo `POST /booking-schedule/api/assistant/chat`, yêu cầu đăng nhập JWT.
- Giới hạn câu hỏi tối đa 2.000 ký tự.
- Thêm hai tool chỉ đọc: liệt kê chuyên khoa đang hoạt động và tra cứu dịch vụ công khai (có thể lọc theo specialty ID).
- Cấu hình lời nhắc hệ thống bằng tiếng Việt, giới hạn chatbot ở thông tin và điều phối đặt lịch.

## Cấu hình môi trường khi chạy

PowerShell, áp dụng cho cửa sổ hiện tại:

```powershell
$env:GEMINI_API_KEY = "<Gemini API key của bạn>"
.\mvnw.cmd spring-boot:run
```

Không commit API key vào source control. Model cố định trong cấu hình là `gemini-3.8-flash` tại `spring.ai.google.genai.chat.options.model`.

## Gọi thử API

```http
POST /booking-schedule/api/assistant/chat
Authorization: Bearer <JWT>
Content-Type: application/json

{"message":"Phòng khám có những chuyên khoa nào?"}
```

## Kiểm tra

- Lệnh đã chạy: `.\mvnw.cmd test`
- Kết quả: `BUILD SUCCESS` (8/11/2026).
- Maven đã biên dịch 201 lớp Java cùng phần tích hợp mới.
- Đã thêm và chạy `ClinicAssistantToolsTest`: 2 test pass, 0 lỗi, 0 failure. Các test xác nhận tool chỉ lấy chuyên khoa ACTIVE và chỉ trả các trường dịch vụ cần thiết cho chatbot.
- Maven đã biên dịch 201 lớp Java chính cùng các test mới.
- Chưa kiểm thử hội thoại end-to-end với Gemini; lần đầu gọi endpoint cần `GEMINI_API_KEY` hợp lệ và kết nối Gemini API.

## Tệp mã nguồn

- `AssistantController.java`
- `AssistantService.java`
- `ClinicAssistantTools.java`
- `AssistantChatRequest.java`
