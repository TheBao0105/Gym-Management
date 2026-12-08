# Nội quy, Chính sách & Câu hỏi thường gặp (FAQ) – Phòng tập GymPro

## Giờ mở cửa và quy định chung tại phòng tập
- Phòng tập GymPro mở cửa phục vụ tất cả các ngày trong tuần từ 06:00 đến 22:00.
- Hội viên bắt buộc mang giày thể thao đế sạch, trang phục tập luyện phù hợp và sử dụng khăn tập cá nhân khi nằm/ngồi trên ghế tập.
- Vui lòng hoàn trả tạ đơn (dumbbell), bánh tạ và phụ kiện về đúng giá đỡ sau khi sử dụng; không thả rơi tạ tự do ngoài khu vực sàn Deadlift chuyên dụng.
- Tủ đồ cá nhân (locker) phục vụ miễn phí trong khung giờ tập luyện trong ngày; không để tài sản giá trị cao hoặc khóa tủ qua đêm.

## Quy trình đăng ký, gia hạn gói tập và thanh toán VietQR
- Hội viên có thể đăng ký gói tập mới hoặc gia hạn trực tuyến trên Cổng Hội viên (mục Gói tập & Thanh toán) hoặc nhờ lễ tân tạo đơn tại quầy.
- Mọi đơn đăng ký/gia hạn khởi tạo ở trạng thái `PENDING` (chờ thanh toán) và thanh toán qua mã QR động MB Bank (VietQR).
- Khi quét mã VietQR bằng ứng dụng ngân hàng, hệ thống tự động điền đúng số tài khoản MB Bank nhận tiền, số tiền VND chính xác theo giá gói tập và mã giao dịch `GYM...` trong nội dung chuyển khoản. Hội viên giữ nguyên số tiền và nội dung chuyển khoản để hệ thống SePay Webhook tự động xác nhận và kích hoạt gói tập sang `ACTIVE` trong vài giây.
- Mỗi mã QR thanh toán có hiệu lực 15 phút. Nếu gia hạn khi gói hiện tại vẫn còn hạn, ngày bắt đầu của gói mới sẽ tự động nối tiếp ngay sau ngày kết thúc của gói hiện tại (không bị mất ngày tập còn lại).

## Quy định Check-in bằng mã QR cá nhân
- Mỗi hội viên có một mã QR định danh riêng biệt (`GYM_QR:<token>`) trong mục Thẻ QR Check-in.
- Khi đến phòng tập, hội viên xuất trình mã QR để lễ tân quét qua Camera QR (hoặc đọc mã hội viên `APX-...` dự phòng). Hệ thống chỉ cho phép Check-in khi tài khoản và gói tập đang ở trạng thái `ACTIVE` trong thời hạn hiệu lực.
- Hệ thống có cơ chế chống quét trùng trong vòng 5 phút và yêu cầu Check-out trước khi thực hiện lượt Check-in tiếp theo. Nếu nghi ngờ lộ ảnh QR, hội viên có thể bấm "Đổi mã QR bảo mật" để vô hiệu hóa ngay mã QR cũ.

## Quy định đặt lịch và hủy lịch lớp học / buổi tập
- Hội viên có gói tập `ACTIVE` còn hiệu lực đến ngày diễn ra lớp học được phép đặt chỗ trực tuyến các lớp Group-X, Yoga, Boxing, HIIT theo lịch mở của phòng tập.
- Hệ thống tự động kiểm tra sức chứa phòng tập và không cho phép một hội viên đặt 2 lớp trùng khung giờ nhau.
- Hội viên muốn hủy lịch đã đặt (`BOOKED`) cần thực hiện hủy trước giờ lớp bắt đầu ít nhất **02 giờ** để nhường chỗ cho hội viên khác.
