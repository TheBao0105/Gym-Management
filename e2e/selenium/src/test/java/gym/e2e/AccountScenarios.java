package gym.e2e;

import org.openqa.selenium.WebElement;
import org.openqa.selenium.By;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;
import java.util.UUID;
import java.util.Locale;
import static gym.e2e.BrowserSteps.*;

final class AccountScenarios {
    static void register() throws Exception {
        test("admin", "TC-EMP-01", "UC-04 · Thêm, sửa hồ sơ và cho nhân viên nghỉ việc",
                () -> person("staff", "TC-EMP-01"));
        test("admin", "TC-MEM-01", "UC-05 · Thêm, sửa và ngừng hoạt động hội viên",
                () -> person("members", "TC-MEM-01"));
        test("admin", "TC-ACC-01", "UC-03 · Tạo, sửa và khóa tài khoản", () -> person("accounts", "TC-ACC-01"));
        test("admin", "TC-MBS-01", "UC-09/10 · Xác nhận đơn tạo hộ, kiểm tra chặn QR thật và hủy đăng ký",
                AccountScenarios::membership);
        test("admin", "TC-ACC-04", "Đổi sang MEMBER, kiểm tra hồ sơ, khóa và mở khóa tài khoản",
                () -> peopleCase("TC-ACC-04"));
        test("admin", "TC-EMP-04", "Nhân viên nghỉ phép rồi trở lại", () -> peopleCase("TC-EMP-04"));
        test("admin", "TC-MEM-04", "Kích hoạt lại hồ sơ hội viên", () -> peopleCase("TC-MEM-04"));
        test("admin", "TC-MBS-04", "Chặn đăng ký thứ hai khi chờ hội viên xác nhận", () -> peopleCase("TC-MBS-04"));
        test("admin", "TC-MBS-05", "Gia hạn gói hết hạn của " + expiredCode + ", hủy đơn chờ và giữ gói cũ",
                AccountScenarios::renewal);
        test("admin", "TC-ACC-05", "Chặn tạo tài khoản trùng email hội viên mẫu", () -> {
            newForm("accounts");
            field("fullName", "TC-ACC-05" + tag);
            field("email", "member01@gympro.example");
            field("password", UUID.randomUUID().toString());
            rejected("Email này đã tồn tại");
        });
        test("admin", "TC-MBS-06", "Hội viên tự đăng ký gói và quản trị viên hủy đơn thử", () -> {
            String name = "TC-MBS-06" + tag, user = name.toLowerCase(Locale.ROOT), pwd = newPerson("members", name);
            boolean ordered = false;
            try {
                open("");
                visible("/packages", "article");
                WebElement offer = find("article", STANDARD_PLAN).findElement(By.cssSelector("a.btn-primary"));
                String selection = java.net.URI.create(offer.getDomProperty("href")).getQuery();
                check(selection.matches("packageId=[0-9]+"), "Thiếu mã gói tập");
                offer.click();
                url("/register?" + selection);
                click("a[href^='/login?packageId=']");
                url("/login?" + selection);
                input("#loginEmail", user + "@gympro.example");
                input("#loginPassword", pwd);
                click("button[type=submit]");
                url("/portal/payment?" + selection);
                el(".gp-pkg-card");
                check(all(".gp-pkg-card").size() == 1, "Mất lựa chọn gói khi đăng nhập");
                find(".gp-pkg-card", STANDARD_PLAN).findElement(By.cssSelector("button.btn-primary")).click();
                find(".gp-confirm-modal", STANDARD_PLAN);
                click(".gp-confirm-modal .btn-primary");
                ordered = true;
                checkOrderWindow();
                d.navigate().refresh();
                find(".gp-alert-warning", STANDARD_PLAN);
                evidence("TC-MBS-06-member");
            } finally {
                open("admin");
                try {
                    if (ordered) {
                        row("memberships", name, "Chờ thanh toán").findElement(By.cssSelector("button.btn-danger"))
                                .click();
                        confirm();
                        row("memberships", name, "Đã hủy");
                    }
                } finally {
                    lockPerson("members", name);
                }
            }
        });
    }

    static String fillPerson(String page, String name) {
        newForm(page);
        field("fullName", name);
        field("email", name.toLowerCase(Locale.ROOT) + "@gympro.example");
        String password = "Qw9!" + UUID.randomUUID();
        field("password", password);
        step("Tạo " + name);
        return password;
    }

    static String newPerson(String page, String name) {
        String password = fillPerson(page, name);
        if (page.equals("members")) {
            find(".gp-modal-footer button.btn-secondary", "Tạo hội viên").click();
            until(() -> all(".gp-modal").isEmpty());
            row(page, name, name).findElement(By.cssSelector("button.btn-primary")).click();
            find(".gp-qr-member-name", name);
            check(!body().contains("GYM_QR:"), "Hiển thị chuỗi QR trên hồ sơ hội viên");
            click(".gp-modal-close");
            until(() -> all(".gp-modal").isEmpty());
        } else
            submit();
        return password;
    }

    static void person(String page, String id) throws Exception {
        String name = id + tag;
        newPerson(page, name);
        try {
            WebElement created = row(page, name, name);
            evidence(id + "-create");
            if (page.equals("accounts")) {
                action(created, "Đặt mật khẩu");
                el("input[name=newPassword]");
                check(all("input[name=currentPassword]").isEmpty(), "Yêu cầu mật khẩu cũ của tài khoản khác");
                String chosen = "Change-" + tag;
                input("input[name=newPassword]", chosen);
                input("input[name=confirmPassword]", chosen);
                click("form button[type=submit]");
                find(".gp-toast-success", "Đã đổi mật khẩu");
                created = row(page, name, name);
            }
            action(created, "Sửa");
            field("fullName", name + " Edit");
            submit();
            row(page, name, name + " Edit");
            evidence(id + "-edit");
        } finally {
            lockPerson(page, name);
        }
    }

    static void prepareStandardMembership(String member) {
        newForm("memberships");
        choose("formMemberId", member);
        choose("formPackageId", STANDARD_PLAN);
    }

    static String checkOrderWindow() {
        find(".gp-modal [role=note]", "Không chuyển tiền thật");
        check(all(".gp-modal img").isEmpty(), "SePay TEST không được hiển thị mã QR ngân hàng");
        return all(".gp-modal strong.mono").stream().map(WebElement::getText).filter(t -> t.matches("GYM[A-Z0-9]+"))
                .findFirst().orElseThrow(() -> new AssertionError("Không có mã đơn chờ thanh toán"));
    }

    static void membership() throws Exception {
        String name = "TC-MBS-01" + tag;
        String pwd = fillPerson("members", name);
        click(".gp-modal-footer .btn-primary");
        try {
            find(".gp-modal-header", name);
            choose("assignPackageId", STANDARD_PLAN);
            step("Đăng ký gói");
            submit();
            try {
                row("memberships", name, "Chờ hội viên xác nhận");
                step("Hội viên xem và xác nhận đơn tạo hộ");
                open("");
                login(name.toLowerCase(Locale.ROOT), pwd);
                url("/portal/dashboard");
                find(".gp-alert", "Phòng tập đã lập đơn giúp bạn");
                click(".gp-alert a[href='/portal/payment']");
                find(".order-summary", STANDARD_PLAN);
                click(".order-actions .btn-primary");
                String code = checkOrderWindow();
                open("admin");
                row("memberships", name, "Chờ thanh toán");
                evidence("TC-MBS-01-pending");
                WebElement payment = row("payments", name, code);
                payment.findElement(By.cssSelector("button.btn-secondary")).click();
                check(code.equals(checkOrderWindow()), "Mã đơn trên màn hình quản trị và hội viên khác nhau");
                el(".gp-modal-close").click();
            } finally {
                if (!"admin".equals(session))
                    open("admin");
                WebElement r = row("memberships", name, "Chờ");
                r.findElement(By.cssSelector("button.btn-danger")).click();
                confirm();
                row("memberships", name, "Đã hủy");
                evidence("TC-MBS-01-cancel");
            }
        } finally {
            lockPerson("members", name);
        }
    }

    static void peopleCase(String id) throws Exception {
        String name = id + tag, page = switch (id) {
        case "TC-ACC-04" -> "accounts";
        case "TC-EMP-04" -> "staff";
        default -> "members";
        };
        newPerson(page, name);
        String cleanupPage = page;
        try {
            if (page.equals("accounts")) {
                WebElement current = row(page, name, "EMPLOYEE");
                action(current, "Sửa");
                new Select(el("[name=role]")).selectByValue("MEMBER");
                find(".gp-modal small", "hồ sơ hội viên");
                submit();
                row("members", name, name);
                cleanupPage = "members";
                row(page, name, "MEMBER");
                lockPerson(page, name);
                action(row(page, name, "Đã khóa"), "Mở khóa");
                find(".gp-toast-success", "");
                row(page, name, "Hoạt động");
            } else if (page.equals("staff")) {
                action(row(page, name, name), "Trạng thái");
                new Select(el("[name=nextStatus]")).selectByValue("ON_LEAVE");
                submit();
                action(row(page, name, "Nghỉ phép"), "Trạng thái");
                new Select(el("[name=nextStatus]")).selectByValue("ACTIVE");
                submit();
                row(page, name, "Đang làm");
            } else if (id.equals("TC-MEM-04")) {
                lockPerson(page, name);
                action(row(page, name, "Ngừng hoạt động"), "Kích hoạt");
                new Select(el("[name=nextStatus]")).selectByValue("ACTIVE");
                submit();
                row(page, name, "Hoạt động");
                row("accounts", name, "Hoạt động");
            } else {
                prepareStandardMembership(name);
                submit();
                try {
                    prepareStandardMembership(name);
                    rejected("đang có một đăng ký chờ xác nhận hoặc thanh toán");
                    row("memberships", name, "Chờ hội viên xác nhận");
                } finally {
                    row("memberships", name, "Chờ hội viên xác nhận")
                            .findElement(By.cssSelector("button.btn-danger")).click();
                    confirm();
                    row("memberships", name, "Đã hủy");
                }
            }
            evidence(id + "-result");
        } finally {
            String last = step;
            lockPerson(cleanupPage, name);
            step = last;
        }
    }

    static void renewalList(String status) {
        d.get(root + "/admin/memberships");
        url("/admin/memberships");
        // Wait for the initial list before filtering. A late unfiltered response can look like a pending order.
        String results = "tbody tr,.gp-state-box:not(:has(.gp-spinner)) h3";
        WebElement initial = el(results);
        input(".gp-search-box input", expiredCode);
        new Select(el(".gp-toolbar select")).selectByValue(status);
        wait.until(ExpectedConditions.stalenessOf(initial));
        el(results);
    }

    static void renewal() throws Exception {
        step("Kiểm tra dữ liệu " + expiredCode + " trước gia hạn");
        renewalList("PENDING");
        if (!all("tbody tr").isEmpty())
            throw new Missing(expiredCode + " đã có đơn chờ. Giữ nguyên dữ liệu.");
        find(".gp-state-box h3", "Chưa có");
        renewalList("EXPIRED");
        WebElement source = find("tbody tr", expiredCode);
        check(source.getText().contains("member19@gympro.example") && source.getText().contains("Hết hạn"),
                "Sai hội viên mẫu");
        String pkg = source.findElements(By.cssSelector(".gp-cell-title")).get(1).getText();
        source.findElement(By.cssSelector("button.btn-secondary")).click();
        find(".gp-modal", expiredCode);
        field("formNotes", "Selenium " + tag);
        step("Gia hạn " + expiredCode);
        submit();
        renewalList("PENDING");
        WebElement pending = find("tbody tr", expiredCode);
        check(all("tbody tr").size() == 1 && pending.getText().contains(pkg)
                && pending.getText().contains("Chờ hội viên xác nhận"), "Sai đơn gia hạn");
        try {
            evidence("TC-MBS-05-pending");
        } finally {
            pending.findElement(By.cssSelector("button.btn-danger")).click();
            confirm();
            find(".gp-toast-success", "");
            renewalList("PENDING");
            find(".gp-state-box h3", "Chưa có");
        }
        renewalList("EXPIRED");
        find("tbody tr", expiredCode);
    }
}
