package gym.e2e;

import org.openqa.selenium.WebElement;
import org.openqa.selenium.By;
import org.openqa.selenium.Keys;
import org.openqa.selenium.support.ui.Select;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.time.ZoneId;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import static gym.e2e.BrowserSteps.*;

final class ManagementScenarios {
    static void register() throws Exception {
        test("staff", "TC-PERM-07", "UC-03 · Nhân viên bị chuyển hướng khỏi trang tài khoản", () -> {
            go("/admin/accounts");
            url("/admin/dashboard");
            el(".gp-dash");
            check(all("a[href='/admin/accounts']").isEmpty(), "Còn liên kết tài khoản");
            click(".gp-header-user[href='/admin/profile']");
            url("/admin/profile");
            el("input[name=currentPassword]");
            check(all("table").isEmpty(), "Nhân viên nhìn thấy danh sách tài khoản");
            visible("/admin/payments", "tbody td.mono");
            check(all("tbody button").stream()
                    .allMatch(b -> Set.of("Xem QR", "Hủy GD").contains(b.getText().strip())),
                    "Nhân viên có thao tác ngoài xem QR và hủy giao dịch chờ");
        });
        test("staff", "TC-MEM-02", "UC-05 · Tìm DEMO-01 theo mã và DEMO-13 theo tên tiếng Việt", () -> {
            visible("/admin/members", "tbody tr");
            el(".gp-search-box input").sendKeys("DEMO-01", Keys.ENTER);
            until(() -> all("tbody tr").size() == 1 && el("tbody tr").getText().contains("DEMO-01"));
            input(".gp-search-box input", "phan gia bảo");
            el(".gp-search-box input").sendKeys(Keys.ENTER);
            until(() -> all("tbody tr").size() == 1 && el("tbody tr").getText().contains("DEMO-13"));
            check(el("tbody tr").getText().contains("Phan Gia Bảo"), "Sai hồ sơ hội viên khi tìm theo tên");
            observed("Tìm đúng DEMO-01 theo mã và DEMO-13 theo tên Phan Gia Bảo");
        });
        test("staff", "TC-ROOM-02", "UC-13 · Tra cứu phòng Studio Group-X", () -> {
            go("/admin/rooms");
            find("tbody tr", "Studio Group-X");
        });
        test("staff", "TC-TRN-02", "UC-13 · Tra cứu huấn luyện viên của lớp Yoga", () -> {
            go("/admin/trainers");
            find("tbody tr", "Đặng Diệu Hương");
        });
        test("staff", "TC-SCH-02", "UC-14 · Lịch lớp có tên lớp và phòng được xếp", () -> {
            visible("/admin/schedule?schedule=all", "tbody tr");
            input(".gp-search-box input", "Yoga buổi sáng");
            click(".gp-toolbar button.btn-secondary");
            check(find("tbody tr", "Yoga buổi sáng").getText().contains("Studio Group-X"), "Thiếu phòng");
        });
        test("staff", "TC-QR-04", "UC-16 · Quét PNG " + expiredCode + " hết hạn phải bị từ chối", () -> {
            scan(expired);
            WebElement banner = find(".result-denied", expiredCode);
            check(banner.getText().contains("hết hạn"), "Sai lý do từ chối");
            observed("Từ chối do hết hạn");
        });
        test("staff", "TC-QR-01", "UC-16 · Quét PNG hợp lệ, chặn quét trùng và ghi giờ ra", () -> {
            scan(active);
            String result = el(".gp-result-banner").getText();
            if (result.contains("quét trùng trong vòng"))
                throw new Missing("Chờ hết cửa sổ chống quét trùng 5 phút");
            find(".result-allowed", "DEMO-01");
            observed("Đã cho vào");
            try {
                scan(active);
                check(find(".result-denied", "DEMO-01").getText().contains("chưa check-out"),
                        "Sai lý do khi quét trùng");
                observed("Chặn lượt lặp do chưa check-out");
            } finally {
                checkOutVisit("DEMO-01", null);
            }
        });
        test("admin", "TC-DASH-01", "UC-18 · Trang tổng quan có chỉ số hội viên và doanh thu", () -> {
            text("Tổng hội viên");
            text("Doanh thu");
        });
        test("admin", "TC-ACC-02", "UC-03 · Bảng tài khoản hiển thị người dùng mẫu", () -> {
            go("/admin/accounts");
            find("tbody tr", "@gympro.example");
        });
        test("admin", "TC-EMP-02", "UC-04 · Danh sách nhân sự có mã lễ tân thử nghiệm", () -> {
            visible("/admin/staff", "tbody tr");
            el(".gp-search-box input").sendKeys("DEMO-STAFF", Keys.ENTER);
            until(() -> all("tbody td.mono").stream().anyMatch(cell -> cell.getText().equals("DEMO-STAFF")));
            observed("Đúng mã DEMO-STAFF");
        });
        test("admin", "TC-PKG-02", "UC-08 · Danh mục hiển thị giá gói Nâng cao", () -> {
            go("/admin/packages");
            String pkg = find("tbody tr", STANDARD_PLAN).getText().replaceAll("[.,]", "");
            check(java.util.regex.Pattern.compile("(?<![0-9])2400000(?![0-9])").matcher(pkg).find(),
                    "Giá gói khác mẫu");
            observed("Giá 2.400.000 đồng");
        });
        test("admin", "TC-PAY-01", "UC-12 · Không tạo hoàn tiền hoặc ghi giảm thủ công trên giao dịch đã thu",
                () -> {
                    visible("/admin/payments", "tbody td.mono");
                    var allowed = Set.of("Mô phỏng SePay", "Hủy GD", "Đóng đơn quá hạn");
                    check(all("tbody button").stream().allMatch(b -> allowed.contains(b.getText().strip())),
                            "Bảng thanh toán còn thao tác ngoài quản lý đơn chờ và đối soát");
                    new Select(el(".gp-toolbar select:last-of-type")).selectByValue("SUCCESS");
                    until(() -> !all("tbody td.mono").isEmpty()
                            && all("tbody tr").stream().allMatch(row -> row.getText().contains("Thành công")));
                    check(all("tbody button, tbody a").isEmpty(), "Giao dịch đã thu vẫn cho thao tác thay đổi");
                    observed("Đã kiểm tra " + all("tbody td.mono").size() + " giao dịch thành công");
                });
        test("admin", "TC-PAY-03", "Bộ lọc giữ giao dịch cần đối soát và lịch sử hoàn tiền", () -> {
            visible("/admin/payments", "tbody tr");
            for (String status : List.of("SUCCESS", "REVIEW_REQUIRED", "REFUND_PENDING", "REFUNDED"))
                check(all("select option[value=" + status + "]").size() == 1, "Lỗi bộ lọc " + status);
        });
        test("admin", "TC-RPT-01", "UC-18 · Báo cáo doanh thu chuyển từ 6 sang 12 tháng", () -> {
            go("/admin/reports");
            find(".gp-tab.active", "6 tháng");
            find(".gp-tab", "12 tháng").click();
            find(".gp-tab.active", "12 tháng");
            text("Tổng doanh thu");
            el("tbody tr");
            find(".gp-stat-item", "Gói có hiệu lực hôm nay");
            find("section.ops", "Hoạt động và tiền công PT");
            check(all("section.ops button, section.ops a[download]").isEmpty(),
                    "Báo cáo PT vẫn còn chức năng xuất tệp");
        });
        test("admin", "TC-DASH-02", "UC-18 · Tên hiển thị quản trị viên đúng dấu tiếng Việt", () -> {
            visible("/admin/dashboard", ".gp-dash");
            check(body().contains("Quản trị GymPro"), "Tên tài khoản mẫu khác ‘Quản trị GymPro’ hoặc sai mã hóa");
            observed("Đúng tên Quản trị GymPro");
        });
        form("TC-PKG-03", "UC-08 · Thiếu mã gói", "packages", "name", "Gói thử Selenium",
                "Mã gói và tên gói tập là bắt buộc.");
        form("TC-BOOK-05", "UC-15 · Thiếu lớp và hội viên", "bookings", "formNotes", "Selenium",
                "Vui lòng chọn hội viên và lớp học.");
        form("TC-MEM-03", "UC-05 · Thiếu email hội viên", "members", "fullName", "Hội viên Selenium",
                "Họ tên và Email là bắt buộc.");
        form("TC-ROOM-03", "UC-13 · Thiếu mã phòng", "rooms", "name", "Phòng Selenium",
                "Mã phòng và tên phòng là bắt buộc.");
        form("TC-TRN-03", "UC-13 · Thiếu mã huấn luyện viên", "trainers", "fullName", "HLV Selenium",
                "Mã HLV và họ tên là bắt buộc.");
        form("TC-SCH-03", "UC-14 · Từ chối xếp lớp khi chưa chọn phòng", "schedule", "title", "Lớp thử Selenium",
                "Vui lòng điền đầy đủ tên lớp, phòng tập và thời gian.");
        form("TC-ACC-03", "UC-03 · Thiếu họ tên tài khoản", "accounts", "email", "test@gympro.example",
                "Họ và tên không được để trống.");
        form("TC-EMP-03", "UC-04 · Thiếu email nhân viên", "staff", "fullName", "Nhân viên Selenium",
                "Họ tên và Email là bắt buộc.");
        form("TC-PAY-02", "UC-10 · Không tạo QR khi chưa chọn đăng ký", "payments", "qrMembershipId", null,
                "Vui lòng chọn đơn đăng ký gói cần thanh toán.");
        test("admin", "TC-MBS-03", "UC-09 · Chưa chọn hội viên và gói", () -> {
            step("Kiểm tra số yêu cầu hủy và lọc những đăng ký đang chờ xử lý");
            String requests = ".gp-page-header button[aria-pressed]";
            visible("/admin/memberships", requests + " .gp-badge");
            int pending = Integer.parseInt(el(requests + " .gp-badge").getText());
            click(requests);
            el(requests + "[aria-pressed=true]");
            if (pending == 0)
                find(".gp-state-box h3", "Không có yêu cầu hủy gói đang chờ xử lý");
            else
                until(() -> all("tbody tr").size() == Math.min(10, pending)
                        && all("tbody tr").stream().allMatch(row -> row.getText().contains("Yêu cầu hủy gói")));
            evidence("TC-MBS-03-requests");
            click(".gp-page-header button.btn-primary");
            el(".gp-modal");
            field("formNotes", "Selenium");
            WebElement submit = el(".gp-modal-footer .btn-primary");
            check(!submit.isEnabled(), "Cho phép tạo đơn khi chưa chọn gói");
            choose("formPackageId", STANDARD_PLAN);
            check("0".equals(el("select[name=formMemberId]").getDomProperty("selectedIndex")),
                    "Đã chọn sẵn hội viên");
            check(submit.isEnabled(), "Không thể kiểm tra thiếu hội viên sau khi chọn gói");
            submit.click();
            expectMessage(".gp-toast-warning .gp-toast-message", "Vui lòng chọn hội viên và gói tập.");
            check(submit.isDisplayed(), "Biểu mẫu không còn hiển thị sau khi bị từ chối");
        });
        test("admin", "TC-ROOM-01", "UC-13 · Thêm, sửa, bảo trì và xóa phòng",
                () -> catalog("rooms", "TC-ROOM-01", "Bảo trì"));
        test("admin", "TC-TRN-01", "UC-13 · Thêm, sửa, nghỉ phép và xóa HLV",
                () -> catalog("trainers", "TC-TRN-01", "Nghỉ phép"));
        test("admin", "TC-PKG-01", "UC-08 · Thêm, sửa, ngừng bán và xóa gói",
                () -> catalog("packages", "TC-PKG-01", "Ngừng bán"));
        guard("staff", "TC-PERM-08", "Nhân viên", "/admin/staff /admin/reports", "/admin/dashboard");
        guard("staff", "TC-PERM-09", "Nhân viên",
                "/portal/dashboard /portal/booking /portal/history /portal/workout-history /portal/profile /portal/my-qr /portal/payment",
                "/admin/dashboard");
        guard("admin", "TC-PERM-10", "Quản trị viên",
                "/portal/dashboard /portal/booking /portal/history /portal/workout-history /portal/profile /portal/my-qr /portal/payment",
                "/admin/dashboard");
        for (int n : List.of(3, 6, 12))
            test("admin", n == 3 ? "TC-RPT-02" : n == 6 ? "TC-RPT-03" : "TC-RPT-04",
                    "Đối chiếu tổng doanh thu và số giao dịch với biểu đồ " + n + " tháng", () -> revenue(n));
        test("admin", "TC-ROOM-04", "Từ chối trùng mã phòng",
                () -> duplicateCode("rooms", "TC-ROOM-04", "Mã phòng tập đã tồn tại"));
        test("admin", "TC-TRN-04", "Từ chối trùng mã HLV",
                () -> duplicateCode("trainers", "TC-TRN-04", "Mã huấn luyện viên đã tồn tại"));
        test("admin", "TC-PKG-04", "Từ chối trùng mã gói",
                () -> duplicateCode("packages", "TC-PKG-04", "Mã gói tập đã tồn tại"));
        test("admin", "TC-PKG-05", "Từ chối giá gốc thấp hơn giá bán", () -> invalidCatalog("TC-PKG-05", "packages",
                "originalPrice", "1", "Giá gốc không được nhỏ hơn giá bán"));
        test("admin", "TC-ROOM-06", "Từ chối sức chứa phòng bằng 0",
                () -> invalidCatalog("TC-ROOM-06", "rooms", "capacity", "0", "Sức chứa phải lớn hơn 0"));
    }

    static void form(String id, String title, String route, String field, String sample, String expected)
            throws Exception {
        test("admin", id, title, () -> {
            visible("/admin/" + route, ".gp-page-header button.btn-primary");
            click(".gp-page-header button.btn-primary");
            String selector = ".gp-modal [name=" + field + "]";
            if (sample != null)
                input(selector, sample);
            else
                check("0".equals(el(selector).getDomProperty("selectedIndex")),
                        "Đã có đơn được chọn, dừng trước khi gửi");
            if (route.equals("schedule")) {
                WebElement room = el(".gp-modal select[name=roomId]");
                new Select(room).selectByIndex(0);
                check(room.getDomProperty("value").endsWith("null"), "Không thể bỏ chọn phòng");
                pause();
            }
            String notice = route.equals("schedule") ? ".gp-modal .gp-alert-danger"
                    : ".gp-toast-warning .gp-toast-message";
            WebElement original = el(selector);
            until(() -> all(notice).stream().noneMatch(WebElement::isDisplayed));
            click(".gp-modal .gp-modal-footer .btn-primary");
            expectMessage(notice, expected);
            check(original.isDisplayed(), "Biểu mẫu không còn hiển thị sau khi bị từ chối");
            observed("Biểu mẫu vẫn mở");
        });
    }

    static void catalog(String page, String prefix, String state) throws Exception {
        String code = prefix.replace("-", "") + tag, name = "Test " + code;
        addCatalog(page, code, name);
        try {
            WebElement created = row(page, code, name);
            evidence(prefix + "-create");
            action(created, "Sửa");
            if (page.equals("rooms"))
                find(".gp-modal small", "Sức chứa phòng phải đủ");
            field(page.equals("trainers") ? "fullName" : "name", name + " Edit");
            submit();
            WebElement edited = row(page, code, name + " Edit");
            evidence(prefix + "-edit");
            step("Đổi trạng thái " + code);
            edited.findElement(By.cssSelector("button.btn-secondary:nth-last-child(2)")).click();
            until(() -> find("tbody tr", code).getText().contains(state));
            row(page, code, state);
            evidence(prefix + "-status");
        } finally {
            removeCatalog(page, code);
        }
    }

    record Revenue(long amount, long transactions) {
    }

    static Map<YearMonth, Revenue> breakdown(int months) {
        find(".gp-tab", months + " tháng").click();
        find(".gp-tab.active", months + " tháng");
        text("Biểu đồ doanh thu " + months + " tháng gần nhất");
        return wait.until(driver -> {
            var columns = all(".gp-bar-col");
            if (columns.isEmpty() && !body().contains("Chưa có dữ liệu doanh thu theo tháng."))
                return null;
            Map<YearMonth, Revenue> bars = new TreeMap<>();
            for (WebElement bar : columns) {
                String label = bar.findElement(By.cssSelector(".gp-bar-label")).getText();
                YearMonth key = YearMonth.parse(label, DateTimeFormatter.ofPattern("M/uuuu"));
                String[] values = bar.findElement(By.cssSelector(".gp-bar-fill")).getDomAttribute("title")
                        .split("[(]");
                check(bars.put(key, new Revenue(digits(values[0]), digits(values[1]))) == null,
                        "Tháng trùng " + label);
            }
            return bars;
        });
    }

    static void revenue(int months) {
        go("/admin/reports");
        Map<YearMonth, Revenue> bars = breakdown(12);
        long sum = bars.values().stream().mapToLong(Revenue::amount).sum();
        long count = bars.values().stream().mapToLong(Revenue::transactions).sum();
        check(digits(el(".gp-kpi-value").getText()) == sum, "Tổng doanh thu mẫu khác tổng từng tháng");
        check(digits(el(".gp-kpi-meta.tabular-nums").getText()) == count, "Số giao dịch mẫu khác tổng từng tháng");
        YearMonth current = YearMonth.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        bars.keySet().removeIf(m -> m.isBefore(current.minusMonths(months - 1)) || m.isAfter(current));
        check(bars.equals(breakdown(months)), "Sai các tháng hoặc số liệu trong kỳ " + months + " tháng");
        check(digits(all(".gp-kpi-value").get(1).getText()) == bars.getOrDefault(current, new Revenue(0, 0))
                .amount(), "Sai doanh thu tháng này");
        check(digits(all(".gp-kpi-meta.tabular-nums").get(1).getText()) == bars
                .getOrDefault(current.minusMonths(1), new Revenue(0, 0)).amount(), "Sai doanh thu tháng trước");
        observed(
                "Đã đối chiếu kỳ " + months + " tháng với 12 tháng mẫu (" + sum + " đồng, " + count + " giao dịch)");
    }

    static void invalidCatalog(String id, String page, String name, String value, String reason) {
        String code = id.replace("-", "") + tag;
        newForm(page);
        field("code", code);
        field("name", code);
        field(name, value);
        rejected(reason);
        search(page, code);
        find(".gp-state-box h3", "Chưa có");
    }

    static void duplicateCode(String page, String id, String expected) {
        String code = id.replace("-", "") + tag;
        addCatalog(page, code, code);
        try {
            newForm(page);
            field("code", code);
            field(page.equals("trainers") ? "fullName" : "name", code + " Second");
            rejected(expected);
            check(!row(page, code, code).getText().contains("Second"), "Đã ghi đè bản gốc");
        } finally {
            removeCatalog(page, code);
        }
    }
}
