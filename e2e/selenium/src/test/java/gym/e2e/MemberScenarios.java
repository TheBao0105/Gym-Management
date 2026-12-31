package gym.e2e;

import org.openqa.selenium.WebElement;
import org.openqa.selenium.By;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.Locale;
import java.util.HashSet;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import static gym.e2e.BrowserSteps.*;

final class MemberScenarios {
    static void register() throws Exception {
        test("", "TC-PERM-01", "UC-02 · Khách mở trang quản trị phải về đăng nhập", () -> {
            go("/admin/dashboard");
            el("#loginEmail");
            url("/login");
        });
        test("", "TC-AUTH-01", "UC-02 · Từ chối mật khẩu sai", () -> {
            login("member01", UUID.randomUUID().toString());
            expectMessage(".gp-alert-danger", "Email hoặc mật khẩu không chính xác");
            url("/login");
        });
        test("", "TC-REG-01", "UC-01 · Từ chối đăng ký trùng email mẫu", () -> {
            go("/register");
            input("#regName", "GymPro Selenium");
            input("#regEmail", "member01@gympro.example");
            input("#regPhone", "0900000123");
            input("#regPassword", UUID.randomUUID().toString());
            click("button[type=submit]");
            expectMessage(".gp-alert-danger", "Email này đã được đăng ký");
            url("/register");
        });
        test("member01", "TC-AUTH-03", "UC-02 · Đăng nhập MEMBER và kiểm tra mã hồ sơ", () -> {
            url("/portal/dashboard");
            text("DEMO-01");
        });
        test("member01", "TC-PERM-03", "UC-18 · Chuyển hướng hội viên khỏi báo cáo quản trị", () -> {
            go("/admin/reports");
            url("/portal/dashboard");
            text("DEMO-01");
        });
        test("member01", "TC-PROF-01", "UC-07 · Hồ sơ đúng tài khoản, có trường chiều cao và cân nặng", () -> {
            visible("/portal/profile", "input[name=heightCm]");
            el("input[name=weightKg]");
            text("DEMO-01");
            check(!el("input[name=fullName]").getDomProperty("value").isBlank(), "Thiếu họ tên");
            observed("Có họ tên, chiều cao và cân nặng");
        });
        test("member01", "TC-PROF-02", "UC-02 · Từ chối đổi mật khẩu khi mật khẩu hiện tại sai", () -> {
            visible("/portal/profile", ".gp-tab");
            find(".gp-tab", "Đổi mật khẩu").click();
            String dummy = UUID.randomUUID().toString();
            input("input[name=currentPassword]", UUID.randomUUID().toString());
            input("input[name=newPassword]", dummy);
            input("input[name=confirmPassword]", dummy);
            click(".gp-password-form button[type=submit]");
            find(".gp-alert-danger", "không chính xác");
        });
        test("member01", "TC-MBS-02", "UC-09 · Hiển thị gói đang hiệu lực và bảng giá theo hạng", () -> {
            go("/portal/payment");
            text("Gói đang hiệu lực");
            find(".gp-card-pad", PREMIUM_PLAN);
            check(all(".gp-pkg-card").isEmpty(), "Bảng giá phải thu gọn khi đã có gói");
            click(".catalog-toggle");
            text("Bảng giá");
            WebElement self = find(".gp-pkg-card", "Tự tập 30 ngày");
            check(self.findElements(By.cssSelector("a[href*='/portal/booking']")).isEmpty(),
                    "Gói tự tập không được đặt lớp hoặc PT");
            WebElement standard = find(".gp-pkg-card", STANDARD_PLAN);
            check(standard.findElements(By.cssSelector(":scope > a[href*='type=group'][href*='tier=STANDARD']"))
                    .size() == 1 && standard.findElements(By.cssSelector(":scope > a[href*='type=pt']")).isEmpty(),
                    "Standard chỉ được xem lớp nhóm");
            WebElement standalone = find(".gp-pkg-card", "PT 1-1 · 5 buổi");
            check(standalone.findElements(By.cssSelector(":scope > a[href*='type=pt'][href*='tier=PT_ONLY']"))
                    .size() == 1
                    && standalone.findElements(By.cssSelector(":scope > a[href*='type=group']")).isEmpty(),
                    "Sai quyền đặt lịch của gói PT riêng");
            WebElement premium = find(".gp-pkg-card", "VIP 30 ngày");
            check(premium.findElements(By.cssSelector(":scope > a[href*='tier=PREMIUM']")).size() == 2
                    && premium.findElements(By.cssSelector(":scope > a[href*='type=group'][href*='tier=PREMIUM']"))
                            .size() == 1,
                    "Thiếu bộ lọc lớp nhóm hoặc PT của Premium");
            check(all(".gp-pkg-card").stream().map(WebElement::getText)
                    .noneMatch(name -> name.contains("Standard Gym Fit") || name.contains("VIP Silver Pass")),
                    "Gói cũ vẫn xuất hiện trong bảng giá bán mới");
            premium.findElement(By.cssSelector(":scope > a[href*='type=pt'][href*='tier=PREMIUM']")).click();
            find(".gp-alert-info", "VIP");
            until(() -> all(".gp-spinner").isEmpty());
            check(all(".gp-class-card button").isEmpty(), "Lịch xem trước cho phép đặt bằng gói khác");
            click(".gp-alert-info a[href*='packageId=']");
            find(".gp-pkg-card", "VIP 30 ngày");
            check(all(".gp-pkg-card").size() == 1, "Quay lại sai gói tập từ lịch PT");
        });
        test("member01", "TC-BOOK-02", "UC-15 · Lớp đầy chỉ cho chờ, lớp còn chỗ cho đặt", () -> {
            visible("/portal/booking", ".gp-class-card");
            var full = wait.until(x -> all(".gp-class-card").stream()
                    .filter(card -> card.getText().contains("Đã hết chỗ")
                            && !card.findElements(By.cssSelector("button.btn-secondary:enabled")).isEmpty())
                    .findFirst().orElse(null));
            check(full.findElements(By.cssSelector("button.btn-primary:enabled")).isEmpty(),
                    "Lớp đầy vẫn cho đặt chỗ");
            var action = full.findElement(By.cssSelector("button.btn-secondary")).getText();
            check(action.equals("Báo tôi khi có chỗ") || action.equals("Rời danh sách chờ"),
                    "Sai thao tác danh sách chờ");
            WebElement lastSeat = find(".gp-class-card", "Yoga buổi sáng");
            check(lastSeat.getText().contains("Còn 1/2 chỗ"), "Sai số chỗ còn lại khi chỉ còn một chỗ");
            WebElement book = lastSeat.findElement(By.cssSelector("button.btn-primary:enabled"));
            check(book.isDisplayed() && book.getText().equals("Đặt chỗ"), "Không đặt được chỗ cuối cùng");
            observed("Lớp đầy chỉ cho vào hoặc rời danh sách chờ, có lớp khác cho đặt");
        });
        test("member01", "TC-LANG-01", "UC-18 · Chuyển VI → EN → VI, giữ nguyên lớp đầu tiên", () -> {
            visible("/portal/booking", ".gp-class-title");
            String first = el(".gp-class-title").getText(), title = el(".gp-page-title").getText();
            find(".gp-lang-switcher button", "EN").click();
            until(() -> !el(".gp-page-title").getText().equals(title));
            check(first.equals(el(".gp-class-title").getText()), "Lớp bị thay đổi");
            find(".gp-lang-switcher button", "VI").click();
            until(() -> el(".gp-page-title").getText().equals(title));
            observed("Tiêu đề đã trở về tiếng Việt, lớp đầu không đổi");
        });
        test("member01", "TC-BOOK-03", "UC-15 · Mở xác nhận rồi đóng, giữ nguyên số chỗ", () -> {
            visible("/portal/booking", ".gp-class-card button.btn-primary:enabled");
            String prev = el(".gp-class-grid").getText();
            find(".gp-class-card button.btn-primary:enabled", "Đặt chỗ").click();
            el(".gp-modal textarea");
            find(".gp-confirm-summary", "Thời điểm đặt");
            find(".gp-confirm-summary", "Ca tập");
            click(".gp-modal-footer .btn-secondary");
            until(() -> all(".gp-modal").isEmpty());
            check(prev.equals(el(".gp-class-grid").getText()), "Số chỗ hoặc lớp đã đổi");
            observed("Đóng hộp thoại, số chỗ không đổi");
        });
        test("member01", "TC-QR-05", "UC-16 · Lịch sử tập hiển thị lượt đã ra về", () -> {
            visible("/portal/workout-history", "tbody tr");
            find("tbody tr", "Đã ra về");
        });
        test("member01", "TC-AI-01", "UC-17 · Tra cứu lịch lớp và nguồn khi Gemini tắt", () -> {
            sendCoachPrompt("Lịch lớp ngày mai? " + tag, "Yoga buổi sáng", "Lịch lớp");
        });
        test("member01", "TC-BOOK-01", "UC-15 · Đặt lớp Yoga và hủy chính lượt vừa tạo", MemberScenarios::book);
        test("member01", "TC-QR-02", "UC-06 · Thẻ DEMO-01 có ảnh PNG", () -> active = qr("DEMO-01"));
        test("member01", "TC-AUTH-04", "UC-02 · Đăng xuất rồi truy cập lại hồ sơ phải về đăng nhập", () -> {
            go("/portal/dashboard");
            click(".gp-logout-btn");
            url("/login");
            go("/portal/profile");
            url("/login");
            el("#loginEmail");
        });
        test(expiredUser, "TC-QR-03", "UC-06 · Thẻ " + expiredCode + " có ảnh PNG", () -> expired = expiredQr());
        guard("", "TC-PERM-02", "Khách", "/portal/payment /portal/profile /portal/my-qr /ai-coach", "/login");
        test("", "TC-AUTH-02", "Đăng nhập thiếu dữ liệu", () -> {
            go("/login");
            click("button[type=submit]");
            expectMessage(".gp-alert-danger", "Vui lòng nhập đầy đủ email và mật khẩu.");
            url("/login");
        });
        test("", "TC-REG-02", "Đăng ký thiếu dữ liệu", () -> {
            go("/register");
            click("button[type=submit]");
            expectMessage(".gp-alert-danger", "Vui lòng điền đầy đủ họ tên, email, số điện thoại và mật khẩu.");
            url("/register");
        });
        test("", "TC-REG-03", "Đăng ký từ chối mật khẩu 5 ký tự", () -> {
            go("/register");
            input("#regName", "Test " + tag);
            input("#regEmail", "member01@gympro.example");
            input("#regPhone", "0900000123");
            input("#regPassword", "Ab123");
            click("button[type=submit]");
            expectMessage(".gp-alert-danger", "Mật khẩu phải có ít nhất 6 ký tự.");
            url("/register");
        });
        guard("member01", "TC-PERM-04", "Hội viên", "/admin/accounts /admin/staff /admin/dashboard",
                "/portal/dashboard");
        guard("member01", "TC-PERM-05", "Hội viên",
                "/admin/payments /admin/packages /admin/memberships /admin/members", "/portal/dashboard");
        guard("member01", "TC-PERM-06", "Hội viên",
                "/admin/rooms /admin/trainers /admin/schedule /admin/bookings /admin/qr-checkin",
                "/portal/dashboard");
        test("member01", "TC-PROF-03", "Đổi mật khẩu ngắn hơn 6 ký tự",
                () -> invalidPassword("Ab123", "Ab123", "ít nhất 6 ký tự"));
        test("member01", "TC-PROF-04", "Đổi mật khẩu với xác nhận khác nhau",
                () -> invalidPassword("Ab1234", "Ab1235", "không khớp"));
        test("member01", "TC-PROF-05", "Hồ sơ ở chiều rộng 390 px không tràn trang", () -> viewport("TC-PROF-05",
                390, "/portal/profile", "input[name=fullName],form.gp-card button[type=submit]"));
        test("member01", "TC-BOOK-04", "Đặt lịch ở chiều rộng 390 và 768 px không tràn trang", () -> {
            for (int width : List.of(390, 768))
                viewport("TC-BOOK-04", width, "/portal/booking", ".gp-page-header,.booking-filters .gp-toolbar > *");
        });
        test("admin", "TC-REG-04",
                "Đăng ký, sửa hồ sơ, đổi mật khẩu, kiểm tra thẻ chưa kích hoạt, kiểm tra BMI và xóa hội thoại",
                MemberScenarios::selfService);
    }

    static void book() {
        go("/portal/history");
        text("Đã hủy");
        until(() -> all(".gp-spinner").isEmpty());
        Set<String> old = new HashSet<>();
        for (WebElement row : all("tbody tr"))
            old.add(row.findElement(By.cssSelector("td .mono")).getText());
        visible("/portal/booking", ".gp-class-card");
        String day = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusDays(1)
                .format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        WebElement card = all(".gp-class-card").stream()
                .filter(e -> e.getText().contains("Yoga buổi sáng") && e.getText().contains(day)
                        && !e.findElements(By.cssSelector("button.btn-primary:enabled")).isEmpty())
                .findFirst().orElseThrow(() -> new Missing("Cần lớp Yoga ngày mai còn chỗ"));
        card.findElement(By.cssSelector("button.btn-primary:enabled")).click();
        input("textarea[name=bookingNotes]", "Selenium");
        click(".gp-modal-footer .btn-primary");
        el(".gp-toast-success");
        go("/portal/history");
        String date = day.replaceAll("(^|/)0", "$1");
        WebElement row = wait.until(x -> all("tbody tr").stream()
                .filter(e -> e.getText().contains("Yoga buổi sáng")
                        && (e.getText().contains(day) || e.getText().contains(date))
                        && !old.contains(e.findElement(By.cssSelector("td .mono")).getText())
                        && !e.findElements(By.cssSelector("button")).isEmpty())
                .findFirst().orElse(null));
        String code = row.findElement(By.cssSelector("td .mono")).getText();
        check(!code.isBlank(), "Thiếu mã đặt chỗ");
        check(row.getText().contains("Đặt lúc") && row.getText().contains("Gói khi đặt"),
                "Thiếu giờ hoặc gói khi đặt");
        until(() -> {
            find("tbody tr", code).findElement(By.cssSelector("button")).click();
            return true;
        });
        find(".gp-confirm-modal button", "Xác nhận hủy").click();
        el(".gp-toast-success");
        go("/portal/history");
        until(() -> find("tbody tr", code).getText().contains("Đã hủy"));
        observed("Lượt đặt mới đã hủy");
    }

    static void sendCoachPrompt(String prompt, String expected, String source) {
        visible("/ai-coach", "form input[type=text]");
        input("form input[type=text]", prompt);
        click("form button[type=submit]");
        find(".gp-msg-row.is-user .gp-msg-text", prompt);
        String reply = ".gp-msg-row.is-user + .gp-msg-row:last-child .gp-msg-bubble:not(.is-error)";
        WebElement answer = find(reply + " .gp-msg-text", expected);
        check(!answer.getText().contains("Gemini"), "Câu trả lời cục bộ phải ẩn trạng thái dịch vụ AI");
        check(!answer.getText().contains("GEMINI_API_KEY"), "Câu trả lời để lộ thông tin cấu hình");
        click(reply + " details summary");
        find(reply + " details li", source);
    }

    static void selfService() throws Exception {
        String name = "TC-REG-04" + tag, user = name.toLowerCase(Locale.ROOT);
        String old = "Qw9!" + UUID.randomUUID(), next = "Rx8!" + UUID.randomUUID();
        step("Đăng ký hội viên");
        open("");
        go("/register");
        input("#regName", name);
        input("#regEmail", user + "@gympro.example");
        input("#regPhone", "09" + String.format(Locale.ROOT, "%08d", Long.parseLong(tag, 16) % 100000000));
        input("#regPassword", old);
        click("button[type=submit]");
        url("/portal/dashboard");
        try {
            step("Cập nhật chỉ số");
            visible("/portal/profile", "input[name=heightCm]");
            input("input[name=heightCm]", "170");
            input("input[name=weightKg]", "65");
            click("form.gp-card button[type=submit]");
            find(".gp-toast-success", "Đã cập nhật hồ sơ");
            d.navigate().refresh();
            until(() -> "170".equals(el("input[name=heightCm]").getDomProperty("value"))
                    && "65".equals(el("input[name=weightKg]").getDomProperty("value")));
            evidence("TC-REG-04-profile");
            step("Đổi mật khẩu và đăng nhập lại");
            find(".gp-tab", "Đổi mật khẩu").click();
            input("input[name=currentPassword]", old);
            input("input[name=newPassword]", next);
            input("input[name=confirmPassword]", next);
            click(".gp-password-form button[type=submit]");
            find(".gp-toast-success", "Đổi mật khẩu thành công");
            click(".gp-logout-btn");
            url("/login");
            login(user, next);
            url("/portal/dashboard");
            step("Chưa mua gói nên chưa có thẻ QR");
            visible("/portal/my-qr", ".gp-qr-body a[href='/portal/payment']");
            check(all(".gp-qr-card img,.gp-qr-actions").isEmpty(), "Hội viên chưa mua gói vẫn thấy thẻ QR");
            step("Đối chiếu BMI với hồ sơ vừa lưu");
            sendCoachPrompt("BMI của tôi là bao nhiêu? " + name, "BMI 22.5", "Hồ sơ của bạn");
            step("Xóa hội thoại thử");
            click(".gp-page-header button.btn-secondary");
            confirm();
            until(() -> all(".gp-msg-row.is-user,.gp-msg-bubble.is-error,.gp-ai-sources").isEmpty());
            d.navigate().refresh();
            el("form input[type=text]");
            until(() -> all(".gp-chat-loading").isEmpty());
            check(all(".gp-msg-row.is-user,.gp-msg-bubble.is-error,.gp-ai-sources").isEmpty(),
                    "Hội thoại xuất hiện lại sau khi tải trang");
            observed("Không còn tin nhắn thử sau khi xóa");
            evidence("TC-REG-04-clear");
        } finally {
            String last = step;
            open("admin");
            lockPerson("members", name);
            step = last;
        }
    }

    static void invalidPassword(String pass, String confirmation, String reason) {
        visible("/portal/profile", ".gp-tab");
        find(".gp-tab", "Đổi mật khẩu").click();
        input("[name=currentPassword]", UUID.randomUUID().toString());
        input("[name=newPassword]", pass);
        input("[name=confirmPassword]", confirmation);
        click(".gp-password-form button[type=submit]");
        find(".gp-alert-danger", reason);
    }
}
