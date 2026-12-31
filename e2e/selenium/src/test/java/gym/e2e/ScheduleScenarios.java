package gym.e2e;

import org.openqa.selenium.StaleElementReferenceException;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.By;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.support.ui.WebDriverWait;
import org.openqa.selenium.support.ui.Select;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Locale;
import java.util.Arrays;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.LocalTime;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import static gym.e2e.BrowserSteps.*;

final class ScheduleScenarios {
    static void register() throws Exception {
        test("admin", "TC-SCH-01", "UC-14 · Tạo, sửa tên, sức chứa và hủy lịch", () -> schedule(false));
        test("admin", "TC-BOOK-06", "UC-15 · Đặt hộ, hủy và xác nhận trả chỗ", () -> schedule(true));
        test("admin", "TC-SCH-04", "Trùng phòng cùng giờ", () -> classCase("TC-SCH-04"));
        test("admin", "TC-SCH-05", "Trùng HLV giữa hai phòng", () -> classCase("TC-SCH-05"));
        test("admin", "TC-SCH-06", "Lớp vượt sức chứa phòng", () -> classCase("TC-SCH-06"));
        test("admin", "TC-SCH-08", "Đồng bộ 4 buổi PT giữa admin, hội viên và TRAINER, phân quyền và trả lượt",
                ScheduleScenarios::weeklyPt);
        test("admin", "TC-ROOM-05", "Chặn xóa phòng có lịch", () -> classCase("TC-ROOM-05"));
        test("admin", "TC-BOOK-07", "Từ chối đặt hộ khi hết hạn", () -> classCase("TC-BOOK-07"));
        test("admin", "TC-BOOK-08", "Từ chối đặt hai lần, giữ 1 chỗ", () -> classCase("TC-BOOK-08"));
        test("admin", "TC-BOOK-09", "Điểm danh đã tham gia", () -> classCase("TC-BOOK-09"));
        test("admin", "TC-BOOK-10", "Điểm danh vắng mặt", () -> classCase("TC-BOOK-10"));
        test("admin", "TC-BOOK-11", "Từ chối đặt hai lớp trùng giờ", () -> classCase("TC-BOOK-11"));
        test("admin", "TC-SCH-07", "Hủy lớp đồng thời hủy lượt đặt", () -> classCase("TC-SCH-07"));
        test("admin", "TC-TRN-05", "Chặn xóa HLV có lịch sắp diễn ra", () -> classCase("TC-TRN-05"));
        test("admin", "TC-BOOK-12", "Chặn đặt hộ vượt chỗ cuối cùng", () -> classCase("TC-BOOK-12"));
        test("member01", "TC-BOOK-13", "Đồng bộ đặt và hủy PT giữa member01, trainer, admin và staff",
                ScheduleScenarios::ptSync);
    }

    static void schedule(boolean booking) throws Exception {
        String id = booking ? "TC-BOOK-06" : "TC-SCH-01", code = id + "R" + tag, title = id + "Yoga" + tag;
        addCatalog("rooms", code, "Studio " + code);
        boolean created = false;
        try {
            newForm("schedule");
            field("title", title);
            choose("roomId", code);
            field("capacity", "8");
            step("Tạo lịch " + title);
            submit();
            created = true;
            WebElement added = row("schedule", title, code);
            evidence(id + "-create");
            if (booking) {
                newForm("bookings");
                choose("formMemberId", "DEMO-01");
                choose("formScheduleId", title);
                find(".gp-modal .tabular-nums", "Thời điểm đặt");
                field("formNotes", "E2E " + tag);
                step("Đặt hộ hội viên");
                submit();
                WebElement booked = row("bookings", title, "DEMO-01");
                check(booked.getText().contains("Đặt lúc") && booked.getText().contains("Gói khi đặt"),
                        "Thiếu thời điểm hoặc gói khi đặt hộ");
                check(booked.getText().contains("Đã đặt"), "Không thấy trạng thái đã đặt");
                evidence(id + "-book");
                action(booked, "Hủy");
                confirm();
                row("bookings", title, "Đã hủy");
                evidence(id + "-cancel-booking");
                row("schedule", title, "0/8");
            } else {
                action(added, "Sửa");
                field("title", title + " Edit");
                field("capacity", "9");
                submit();
                WebElement edited = row("schedule", title, "0/9");
                check(edited.getText().contains(title + " Edit"), "Tên lớp chưa đổi");
                evidence(id + "-edit");
            }
        } finally {
            if (created) {
                WebElement r = row("schedule", title, code);
                r.findElement(By.cssSelector("button.btn-danger")).click();
                confirm();
                row("schedule", title, "Đã hủy");
                evidence(id + "-cancel");
            }
            removeCatalog("rooms", code);
        }
    }

    static void fillClass(String title, String room, String coach, int capacity) {
        newForm("schedule");
        field("title", title);
        choose("roomId", room);
        if (coach != null)
            choose("trainerId", coach);
        field("capacity", Integer.toString(capacity));
    }

    static void cancelClass(String title) {
        step("Hủy lịch " + title);
        search("schedule", title);
        // A live refresh can replace the row between lookup and opening the confirmation dialog.
        until(() -> {
            WebElement r = matchingRow(title, title);
            if (r == null)
                return false;
            r.findElement(By.cssSelector("button.btn-danger")).click();
            return true;
        });
        confirm();
        row("schedule", title, "Đã hủy");
    }

    static ChromeDriver observe(String user, Runnable prepare) {
        ChromeDriver primary = d;
        WebDriverWait primaryWait = wait;
        String primarySession = session;
        try {
            d = null;
            open(user);
            prepare.run();
            return d;
        } catch (RuntimeException | Error ex) {
            if (d != null)
                d.quit();
            throw ex;
        } finally {
            d = primary;
            wait = primaryWait;
            session = primarySession;
        }
    }

    static void showTrainerMonth(LocalDate lessonDate) {
        url("/trainer/dashboard");
        String month = YearMonth.from(lessonDate).toString();
        String calendar = ".period input[type=month]";
        if (!month.equals(el(calendar).getDomProperty("value"))) {
            click("button[aria-label='Tháng sau']");
            until(() -> month.equals(el(calendar).getDomProperty("value")));
        }
    }

    // Keep independent sessions on their calendar throughout the member's booking.
    static ChromeDriver watchCalendar(String user, String password, String title) {
        return observe(password == null ? user : "", () -> {
            if (password == null) {
                search("schedule", title);
                until(() -> all("tbody tr").stream()
                        .filter(r -> r.getText().contains(title) && r.getText().contains("0/1")).count() == 4);
            } else {
                login(user, password);
                showTrainerMonth(LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusDays(1));
                check(find("article.lesson", title).getText().contains("Chưa có người đặt"),
                        "PT chưa có lịch trống");
            }
        });
    }

    static boolean hasRow(ChromeDriver browser, String selector, String... fields) {
        return browser.findElements(By.cssSelector(selector)).stream().map(WebElement::getText)
                .anyMatch(row -> Arrays.stream(fields).allMatch(row::contains));
    }

    static int memberCredits() {
        visible("/portal/payment", ".gp-active-ms-row");
        var values = all(".gp-active-ms-row p strong").stream().map(WebElement::getText)
                .filter(v -> v.matches("[0-9]+/[0-9]+ buổi")).toList();
        check(!values.isEmpty(), "Không có số lượt PT trên gói");
        return values.stream().mapToInt(v -> Integer.parseInt(v.split("/")[0])).sum();
    }

    static void ptSync() throws Exception {
        String title = "PT thực hành 1-1";
        var today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        var format = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        List<ChromeDriver> observers = new ArrayList<>();
        try {
            for (String user : List.of("admin", "staff")) {
                step(user + " tra cứu cùng hồ sơ, gói tập và thanh toán trước khi nhận đặt chỗ");
                observers.add(observe(user, () -> {
                    filterList("members", "phan gia bảo");
                    until(() -> all("tbody tr").size() == 1 && hasRow(d, "tbody tr", "DEMO-13", "Phan Gia Bảo"));
                    filterList("memberships", "phan gia bao");
                    until(() -> hasRow(d, "tbody tr", "DEMO-13", "Phan Gia Bảo"));
                    filterList("payments", "nguyen minh anh");
                    until(() -> hasRow(d, "tbody tr", "DEMO-01", "Nguyễn Minh Anh"));
                    filterList("bookings", "DEMO-01");
                }));
            }
            int before = memberCredits();
            check(before > 0, "Gói mẫu không còn đủ lượt PT");
            String balance = "Còn " + before + " lượt PT";
            visible("/portal/booking", ".gp-class-card");
            new Select(el(".booking-filters select")).selectByValue("pt");
            step("Chọn đúng buổi PT 14 giờ của HLV mẫu");
            String day = wait.until(x -> all(".gp-class-card").stream().filter(c -> {
                String row = c.getText();
                return row.contains(title) && row.contains("14:00") && row.contains(balance)
                        && !c.findElements(By.cssSelector("button:enabled")).isEmpty();
            }).map(c -> c.findElement(By.cssSelector("strong.tabular-nums")).getText()).filter(value -> {
                var slot = LocalDate.parse(value, format);
                return slot.isAfter(today) && !slot.isAfter(today.plusDays(4));
            }).findFirst().orElse(null));
            String date = day.substring(0, 5);
            step("PT mở lịch dạy, kiểm tra chỗ trống và quyền của tài khoản trainer");
            var trainer = observe("trainer", () -> {
                go("/admin/pt");
                showTrainerMonth(LocalDate.parse(day, format));
                until(() -> hasRow(d, "article.lesson", title, date, "14:00", "0/1"));
            });
            observers.add(trainer);
            step("DEMO-01 đặt buổi PT ngày " + day + " lúc 14 giờ");
            var card = wait.until(x -> all(".gp-class-card").stream().filter(c -> {
                String row = c.getText();
                return row.contains(title) && row.contains(day) && row.contains("14:00") && row.contains(balance);
            }).findFirst().orElse(null));
            card.findElement(By.cssSelector("button:enabled")).click();
            find(".gp-confirm-summary", "dùng 1 lượt PT");
            click(".gp-modal-footer .btn-primary");
            el(".gp-toast-success");
            go("/portal/history");
            var booking = wait.until(x -> all("tbody tr").stream()
                    .filter(r -> r.getText().contains(title) && r.getText().contains("14:00")
                            && r.getText().contains(day.replaceAll("(^|/)0", "$1"))
                            && !r.findElements(By.cssSelector("button.btn-danger")).isEmpty())
                    .findFirst().orElse(null));
            String code = booking.findElement(By.cssSelector("td .mono")).getText();
            check(!code.isBlank(), "Thiếu mã đặt PT");
            try {
                step("Đối chiếu mã " + code + " ở quản trị và lễ tân, học viên và suất PT trên lịch HLV");
                until(() -> hasRow(observers.get(0), "tbody tr", code, title, "DEMO-01", "Đã đặt")
                        && hasRow(observers.get(1), "tbody tr", code, title, "DEMO-01", "Đã đặt") && hasRow(trainer,
                                "article.lesson", title, date, "14:00", "1/1", "DEMO-01", "Nguyễn Minh Anh"));
                observed("Cả bốn phiên khớp lượt đặt " + code + " của DEMO-01 ngày " + day);
                evidence("TC-BOOK-13-member");
                check(memberCredits() == before - 1, "Không trừ đúng một lượt PT sau đặt lịch");
            } finally {
                go("/portal/history");
                find("tbody tr", code).findElement(By.cssSelector("button.btn-danger")).click();
                find(".gp-confirm-modal button", "Xác nhận hủy").click();
                until(() -> hasRow(d, "tbody tr", code, "Đã hủy"));
            }
            step("Kiểm tra trạng thái hủy trên hai quầy, HLV trống chỗ và hội viên được trả lượt");
            until(() -> hasRow(observers.get(0), "tbody tr", code, "Đã hủy")
                    && hasRow(observers.get(1), "tbody tr", code, "Đã hủy")
                    && hasRow(trainer, "article.lesson", title, date, "14:00", "0/1"));
            go("/portal/booking");
            until(() -> hasRow(d, ".gp-class-card", title, day, "14:00", balance));
            check(memberCredits() == before, "Hủy lịch không trả lại đúng số lượt PT");
            observed("Đã hủy cùng mã ở hai quầy, HLV còn 0/1 người đặt, lượt PT " + before + " → " + (before - 1)
                    + " → " + before);
        } finally {
            observers.forEach(ChromeDriver::quit);
        }
    }

    static void verifyLivePtBooking(String user, String password, String title, WebElement card) {
        List<ChromeDriver> observers = new ArrayList<>();
        try {
            observers.add(watchCalendar("admin", null, title));
            observers.add(watchCalendar("staff", null, title));
            observers.add(watchCalendar(user, password, title));
            card.findElement(By.cssSelector("button")).click();
            find(".gp-confirm-summary", "dùng 1 lượt PT");
            click(".gp-modal-footer .btn-primary");
            el(".gp-toast-success");
            // All three screens must update before the 15-second fallback, without navigation or manual reload.
            var live = new WebDriverWait(d, Duration.ofSeconds(8));
            live.ignoring(StaleElementReferenceException.class);
            live.until(ignored -> {
                for (int i = 0; i < observers.size(); i++) {
                    boolean pt = i == 2;
                    var rows = observers.get(i).findElements(By.cssSelector(pt ? "article.lesson" : "tbody tr"));
                    if (rows.stream().map(WebElement::getText)
                            .noneMatch(text -> text.contains(title) && text.contains("1/1")
                                    && (!pt || text.contains("DEMO-01") && text.contains("Đã có người đặt"))))
                        return false;
                }
                return true;
            });
        } finally {
            observers.forEach(ChromeDriver::quit);
        }
    }

    static void chooseGymPass() {
        find("button.pass-choice", PREMIUM_PLAN).click();
        find("button.pass-choice[aria-pressed=true]", PREMIUM_PLAN);
    }

    static void weeklyPt() throws Exception {
        String room = "PT8R" + tag, coach = "PT8T" + tag, title = "PT8" + tag;
        String user = coach.toLowerCase(Locale.ROOT), pwd = "Qw9!" + UUID.randomUUID();
        boolean hasLogin = false;
        boolean created = false, hasCoach = false;
        addCatalog("rooms", room, room);
        try {
            addCatalog("trainers", coach, coach);
            hasCoach = true;
            step("Tạo tài khoản TRAINER và liên kết đúng hồ sơ HLV");
            newForm("accounts");
            field("fullName", coach);
            field("email", user + "@gympro.example");
            field("password", pwd);
            new Select(el("select[name=role]")).selectByValue("TRAINER");
            submit();
            hasLogin = true;
            visible("/admin/pt", ".filters select");
            WebElement option = find(".filters select option", coach);
            new Select(el(".filters select")).selectByVisibleText(option.getText());
            find(".tabs button", "Cấu hình HLV").click();
            find("form h3", coach);
            new Select(el("select[name=userId]"))
                    .selectByVisibleText(find("select[name=userId] option", user + "@").getText());
            String saveSettings = "form:has(select[name=userId]) .btn-primary";
            input("input[name=sessionRate]", "-1");
            check(!el(saveSettings).isEnabled(), "Cho phép lưu đơn giá PT âm");
            input("input[name=sessionRate]", "400000");
            click(saveSettings);
            find(".gp-toast-success", "Đã lưu cấu hình PT");
            step("Chọn riêng gói đảm nhận cho PT rồi khôi phục chế độ tự động");
            find(".tabs button", "Gói đảm nhận").click();
            find("section.lesson", "PT-05S");
            find("section.lesson button", "Phân công gói").click();
            click(".gp-modal input[type=checkbox]");
            find(".gp-modal label", "PT-05S").click();
            click(".gp-modal .btn-primary");
            find("section.lesson", "Admin chọn riêng từng gói");
            check(!find("section.lesson", "VIP-30D").getText().contains("PT-05S"), "Gói đã bỏ chọn vẫn hiện");
            find("section.lesson button", "Phân công gói").click();
            click(".gp-modal input[type=checkbox]");
            click(".gp-modal .btn-primary");
            find("section.lesson", "PT-05S");
            newForm("schedule");
            field("title", title);
            choose("roomId", room);
            click(".type-options button:last-child");
            choose("trainerId", coach);
            click("input[name=repeat]");
            find(".repeat-summary strong", "4 buổi");
            submit();
            created = true;
            search("schedule", title);
            until(() -> all("tbody tr").stream()
                    .filter(r -> r.getText().contains(title) && r.getText().contains("0/1")).count() == 4);
            evidence("TC-SCH-08-weekly");
            String second = "PT8S" + tag;
            addCatalog("rooms", second, second);
            try {
                step("Kiểm tra chuỗi PT trùng HLV giữa hai phòng");
                newForm("schedule");
                field("title", "Weekly" + tag);
                choose("roomId", second);
                click(".type-options button:last-child");
                choose("trainerId", coach);
                check("1".equals(el("input[name=capacity]").getDomProperty("value")), "PT phải có một chỗ");
                click("input[name=repeat]");
                find(".repeat-summary strong", "4 buổi");
                rejected("Chưa tạo buổi nào. Trùng lịch");
                search("schedule", "Weekly" + tag);
                find(".gp-state-box h3", "Chưa có");
            } finally {
                removeCatalog("rooms", second);
            }
            step("Đặt PT bằng lượt kèm gói đang hoạt động của DEMO-01");
            open("member01");
            visible("/portal/booking", ".gp-class-card");
            chooseGymPass();
            check(find("button", "Tất cả buổi sắp tới").getDomAttribute("class").contains("btn-primary"),
                    "Chưa hiển thị mọi buổi sắp tới");
            until(() -> all(".gp-class-card").stream().filter(c -> c.getText().contains(title)).count() == 4);
            WebElement card = find(".gp-class-card", title);
            check(card.getText().contains(coach) && card.getText().contains("Còn 1 lượt PT"),
                    "Thiếu HLV hoặc lượt PT");
            step("Đồng bộ đặt PT trực tiếp trên ba màn hình admin, nhân viên và HLV đang mở");
            verifyLivePtBooking(user, pwd, title, card);
            step("Hết lượt PT thì chỉ còn lịch lớp nhóm trong gói");
            until(() -> !all(".gp-class-card").isEmpty() && all(".gp-class-card").stream()
                    .noneMatch(c -> c.getText().contains(title) || c.getText().contains("PT 1-1")));
            step("HLV thấy hội viên trong buổi đã đặt và bị chặn khỏi khu vực quản trị");
            open("");
            login(user, pwd);
            LocalDate tomorrow = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusDays(1);
            showTrainerMonth(tomorrow);
            find("article.lesson", "DEMO-01");
            evidence("TC-SCH-08-trainer");
            find(".tabs button", "Gói đảm nhận").click();
            find("section.lesson", "PT-05S");
            find("section.lesson", "DEMO-01");
            check(all("section.lesson button").isEmpty(), "HLV tự phân công gói");
            find(".tabs button", "Lịch dạy").click();
            go("/admin/pt");
            showTrainerMonth(tomorrow);
            find("article.lesson", "DEMO-01");
            step("Kiểm tra đơn giá PT và tiền công khi buổi tập mới được đặt");
            check(all(".tabs button").stream().noneMatch(b -> b.getText().contains("Cấu hình HLV")),
                    "HLV tự sửa được cấu hình");
            find(".tabs button", "Tiền công").click();
            find("section h3", coach);
            check(digits(find("section .hint", "Đơn giá hiện tại").getText()) == 400000, "Sai đơn giá PT đã lưu");
            check(digits(find(".metrics .gp-card", "Tiền công PT trong tháng").getText()) == 0,
                    "Tính công trước khi xác nhận buổi PT");
            find("section .hint", "Chưa có buổi PT được tính công theo đơn giá mới trong tháng này.");
            evidence("TC-SCH-08-pay");
            open("member01");
            step("Hủy đúng hạn và kiểm tra trả lượt");
            go("/portal/history");
            WebElement booked = find("tbody tr", title);
            booked.findElement(By.cssSelector("button")).click();
            find(".gp-confirm-modal button", "Xác nhận hủy").click();
            el(".gp-toast-success");
            go("/portal/booking");
            chooseGymPass();
            until(() -> find(".gp-class-card", title).getText().contains("Còn 1 lượt PT"));
            evidence("TC-SCH-08-restored");
        } finally {
            if (!"admin".equals(session))
                open("admin");
            if (created) {
                search("schedule", title);
                until(() -> all("tbody tr").stream().filter(r -> r.getText().contains(title)).count() == 4);
                for (int remaining = 4; remaining > 0; remaining--) {
                    int count = remaining;
                    until(() -> {
                        var rows = all("tbody tr").stream().filter(r -> r.getText().contains(title)
                                && !r.findElements(By.cssSelector("button.btn-danger")).isEmpty()).toList();
                        if (rows.size() != count)
                            return false;
                        rows.getFirst().findElement(By.cssSelector("button.btn-danger")).click();
                        return true;
                    });
                    confirm();
                }
                until(() -> all("tbody tr").stream()
                        .filter(r -> r.getText().contains(title) && r.getText().contains("Đã hủy")).count() == 4);
            }
            if (hasLogin)
                lockPerson("accounts", coach);
            if (hasCoach)
                removeCatalog("trainers", coach);
            removeCatalog("rooms", room);
        }
    }

    static void fillBooking(String title, String member) {
        newForm("bookings");
        choose("formMemberId", member);
        choose("formScheduleId", title);
        field("formNotes", tag);
    }

    // All fixtures use dedicated rooms. The test member retains an audit trail.
    static void classCase(String id) throws Exception {
        String room = id + "R" + tag, title = id + "Yoga" + tag, second = id + "S" + tag,
                coach = id.replace("-", "") + "T" + tag;
        boolean trainer = id.equals("TC-SCH-05") || id.equals("TC-TRN-05"),
                extra = id.equals("TC-SCH-05") || id.equals("TC-BOOK-11");
        boolean created = false, other = false, createdRoom = false, createdCoach = false;
        addCatalog("rooms", room, room);
        try {
            if (extra) {
                addCatalog("rooms", second, second);
                createdRoom = true;
            }
            if (trainer) {
                addCatalog("trainers", coach, coach);
                createdCoach = true;
            }
            int capacity = id.equals("TC-SCH-06") ? 26 : id.equals("TC-BOOK-12") ? 1 : 8;
            fillClass(title, room, trainer ? coach : null, capacity);
            LocalDateTime attendanceEnd = null;
            if (id.equals("TC-BOOK-09") || id.equals("TC-BOOK-10")) {
                var start = LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusSeconds(95).withSecond(0)
                        .withNano(0);
                if (start.toLocalTime().equals(LocalTime.of(23, 59)))
                    start = start.plusMinutes(1);
                attendanceEnd = start.plusMinutes(1);
                for (var entry : Map.of("date", start.toLocalDate().toString(), "startTime",
                        start.toLocalTime().toString(), "endTime", attendanceEnd.toLocalTime().toString())
                        .entrySet()) {
                    d.executeScript(
                            "arguments[0].value=arguments[1];arguments[0].dispatchEvent(new Event('input',{bubbles:true}));",
                            el(".gp-modal input[name=" + entry.getKey() + "]"), entry.getValue());
                }
            }
            if (id.equals("TC-SCH-06")) {
                rejected("vượt quá sức chứa phòng");
                return;
            }
            submit();
            created = true;
            row("schedule", title, "0/" + capacity);
            switch (id) {
            case "TC-SCH-04", "TC-SCH-05" -> {
                fillClass("Alt" + id + tag, trainer ? second : room, trainer ? coach : null, 8);
                rejected(trainer ? "Huấn luyện viên đã có lịch dạy khác" : "Phòng tập đã có lịch khác");
                if (trainer) {
                    step("HLV chưa liên kết không được nhận buổi PT");
                    newForm("schedule");
                    click(".type-options button:last-child");
                    WebElement unavailable = find("select[name=trainerId] option", coach);
                    check(!unavailable.isEnabled() && unavailable.getText().contains("liên kết"),
                            "Thiếu điều kiện nhận PT");
                    click(".gp-modal-close");
                }
                row("schedule", title, "0/8");
            }
            case "TC-ROOM-05" -> {
                action(row("rooms", room, room), "Xóa");
                click(".gp-confirm-modal .gp-modal-footer .btn-danger");
                find(".gp-toast-error", "Không thể xóa phòng tập đang có lịch");
                row("rooms", room, room);
            }
            case "TC-TRN-05" -> {
                action(row("trainers", coach, coach), "Xóa");
                click(".gp-confirm-modal .gp-modal-footer .btn-danger");
                find(".gp-toast-error", "Không thể xóa huấn luyện viên đang có lịch");
                row("trainers", coach, coach);
            }
            case "TC-BOOK-07" -> {
                fillBooking(title, expiredCode);
                rejected("chưa có gói tập");
                row("schedule", title, "0/8");
            }
            default -> {
                String memberCode = id.equals("TC-BOOK-09") ? "DEMO-06" : "DEMO-01";
                fillBooking(title, memberCode);
                submit();
                WebElement r = row("bookings", title, "Đã đặt");
                switch (id) {
                case "TC-BOOK-08" -> {
                    fillBooking(title, "DEMO-01");
                    rejected("đã đặt lịch tập này rồi");
                    row("schedule", title, "1/8");
                }
                // DEMO-02 already attends the seeded morning yoga class at this time.
                case "TC-BOOK-12" -> {
                    fillBooking(title, "DEMO-06");
                    rejected("Lịch tập đã hết chỗ");
                    row("schedule", title, "1/1");
                }
                case "TC-BOOK-09", "TC-BOOK-10" -> {
                    check(!r.getText().contains("Đã tham gia") && !r.getText().contains("Vắng"),
                            "Cho phép điểm danh sớm");
                    boolean present = id.equals("TC-BOOK-09");
                    if (present) {
                        visible("/admin/qr-checkin", "input[name=scanCode]");
                        input("input[name=scanCode]", memberCode);
                        click(".gp-scan-form button[type=submit]");
                        find(".manual-preview", memberCode);
                        click(".manual-preview input[type=checkbox]");
                        click(".manual-preview button.btn-primary");
                        find(".result-allowed", memberCode);
                    }
                    try {
                        step("Kiểm tra gói và lịch của hội viên trước khi điểm danh");
                        filterList("members", memberCode);
                        find("tbody tr", memberCode).findElement(By.cssSelector(".member-details-link")).click();
                        find(".member-details section", "Gói đã đăng ký");
                        var details = find(".member-details article", title).getText();
                        check(details.contains("Đặt lúc") && details.contains("Gói khi đặt"),
                                "Thiếu thông tin đặt lớp");
                        step("Chờ lớp kết thúc rồi điểm danh");
                        Thread.sleep(Math.max(0,
                                Duration.between(LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh")), attendanceEnd)
                                        .toMillis() + 1200));
                    } finally {
                        if (present)
                            checkOutVisit(memberCode, title);
                    }
                    created = false;
                    if (!present) {
                        r = row("bookings", title, "Đã đặt");
                        var complete = r.findElements(By.cssSelector("button")).stream()
                                .filter(b -> b.getText().equals("Đã tham gia")).findFirst().orElseThrow();
                        check(!complete.isEnabled(), "Chưa có check-out vẫn được ghi nhận đã tham gia");
                        action(r, "Vắng");
                        find("tbody tr", "Vắng mặt");
                    }
                    // A confirmed class completes automatically at check-out.
                    WebElement done = row("bookings", title, present ? "Hoàn thành" : "Vắng mặt");
                    check(done.findElements(By.cssSelector("button.btn-danger")).isEmpty(),
                            "Vẫn có thể hủy sau điểm danh");
                    if (present) {
                        step("Hội viên tra cứu buổi vừa hoàn thành, ca và gói khi đặt");
                        String code = done.findElement(By.cssSelector("td .mono")).getText();
                        observe("member06", () -> {
                            visible("/portal/history", ".gp-tabs");
                            find(".gp-tab", "Buổi đã hoàn thành").click();
                            until(() -> hasRow(d, "tbody tr", code, title, "Đã hoàn thành buổi tập", "Gói khi đặt",
                                    "Đặt lúc"));
                        }).quit();
                    }
                }
                case "TC-BOOK-11" -> {
                    fillClass("Alt" + id + tag, second, null, 8);
                    submit();
                    other = true;
                    fillBooking("Alt" + id + tag, "DEMO-01");
                    rejected("lịch tập khác trùng khung giờ");
                    row("schedule", "Alt" + id + tag, "0/8");
                }
                case "TC-SCH-07" -> {
                    action(row("schedule", title, "1/8"), "Sửa");
                    find(".gp-modal .gp-alert-info", "Lớp đã có người đặt");
                    click(".gp-modal-close");
                    until(() -> all(".gp-modal").isEmpty());
                    cancelClass(title);
                    created = false;
                    row("bookings", title, "Đã hủy");
                    row("schedule", title, "0/8");
                }
                default -> throw new AssertionError("Mã ca không hợp lệ");
                }
            }
            }
        } finally {
            String last = step;
            if (other)
                cancelClass("Alt" + id + tag);
            if (created)
                cancelClass(title);
            if (createdCoach)
                removeCatalog("trainers", coach);
            if (createdRoom)
                removeCatalog("rooms", second);
            removeCatalog("rooms", room);
            step = last;
        }
    }
}
