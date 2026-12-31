package gym.e2e;

import org.openqa.selenium.StaleElementReferenceException;
import org.openqa.selenium.TimeoutException;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.By;
import org.openqa.selenium.Keys;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.ElementClickInterceptedException;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.WebDriverWait;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Base64;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Locale;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.function.BooleanSupplier;

final class BrowserSteps {
    static ChromeDriver d;
    static WebDriverWait wait;
    static final String root = "http://localhost:14200";
    static String testPassword;
    static final boolean headless = Boolean.getBoolean("gym.headless");
    static final int delay = Integer.getInteger("gym.delay", 0);
    static final String STANDARD_PLAN = "Nâng cao 90 ngày";
    static final String PREMIUM_PLAN = "VIP 90 ngày";
    static String session;

    static void pause() {
        if (delay <= 0)
            return;
        try {
            Thread.sleep(delay);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }

    static void go(String path) {
        // Prefer a real navigation click. Direct URLs also exercise role guards and reloads.
        if (!d.getCurrentUrl().equals(root + path) && all(".gp-modal").isEmpty()) {
            for (WebElement link : all("a[href='" + path + "']")) {
                if (link.isDisplayed()) {
                    if (String.valueOf(link.getDomAttribute("class")).contains("gp-header-user"))
                        until(() -> all(".gp-toast-item").isEmpty());
                    link.click();
                    url(path);
                    pause();
                    return;
                }
            }
        }
        d.get(root + path);
        pause();
    }

    static WebElement el(String css) {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(By.cssSelector(css)));
    }

    static String body() {
        return d.findElement(By.tagName("body")).getText();
    }

    static void login(String user, String pass) {
        go("/login");
        input("#loginEmail", user + "@gympro.example");
        input("#loginPassword", pass);
        click("button[type=submit]");
    }

    static void open(String user) {
        session = null;
        if (d != null) {
            d.quit();
            d = null;
        }
        ChromeOptions opt = new ChromeOptions();
        opt.addArguments("--incognito", "--lang=vi", "--disable-background-networking");
        if (headless)
            opt.addArguments("--headless=new", "--window-size=1440,1050");
        else
            opt.addArguments("--start-maximized");
        opt.setExperimentalOption("prefs",
                Map.of("credentials_enable_service", false, "profile.password_manager_enabled", false));
        d = new ChromeDriver(opt);
        wait = new WebDriverWait(d, Duration.ofSeconds(7));
        wait.pollingEvery(Duration.ofMillis(150));
        wait.ignoring(StaleElementReferenceException.class);
        browser = d.getCapabilities().getBrowserVersion();
        go("/login");
        el("#loginEmail");
        if (!user.isBlank()) {
            login(user, testPassword);
            wait.until(x -> x.getCurrentUrl().contains("/dashboard"));
            pause();
        }
        session = user;
    }

    static void prepare(String id, String role) {
        if (id.equals("TC-QR-04") && expired == null) {
            open(expiredUser);
            expired = expiredQr();
        }
        if (id.equals("TC-QR-01") && active == null) {
            open("member01");
            active = qr("DEMO-01");
        }
        if (!role.equals(session))
            open(role);
    }

    static final Set<String> observations = new LinkedHashSet<>();
    static String expectedNotice = "";

    static void observed(String result) {
        observations.add(result);
    }

    static String oneLine(String s) {
        return s.replaceAll("\\s+", " ").strip().replace('|', '/').replace('<', '‹').replace('>', '›');
    }

    static void expectMessage(String selector, String expected) {
        expectedNotice = expected;
        step("Đối chiếu thông báo");
        String actual;
        try {
            actual = wait
                    .until(driver -> all(selector).stream().filter(WebElement::isDisplayed).map(WebElement::getText)
                            .map(BrowserSteps::oneLine).filter(s -> !s.isEmpty()).findFirst().orElse(null));
        } catch (TimeoutException e) {
            throw new AssertionError("Không thấy thông báo mong đợi");
        }
        check(actual.equals(expected), "Thông báo khác dự kiến: " + actual);
        observed("Thông báo: " + actual);
    }

    static final Path out = Path.of("e2e", "selenium", "target",
            "run-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));
    static final List<String> shots = new ArrayList<>();
    static String browser = "";
    static byte[] active, expired;
    static final String expiredCode = "DEMO-19";
    static final String expiredUser = "staff";

    interface Check {
        void run() throws Exception;
    }

    record Scenario(String user, String title, Check fn) {
    }

    static class Missing extends RuntimeException {
        Missing(String msg) {
            super(msg);
        }
    }

    static final boolean details = Boolean.getBoolean("gym.details");

    static void filterList(String page, String keyword) {
        visible("/admin/" + page, ".gp-search-box input");
        input(".gp-search-box input", keyword);
        el(".gp-search-box input").sendKeys(Keys.ENTER);
        until(() -> all(".gp-spinner").isEmpty());
    }

    static void check(boolean yes, String msg) {
        if (!yes)
            throw new AssertionError(msg);
    }

    static void until(BooleanSupplier cond) {
        wait.until(x -> cond.getAsBoolean());
    }

    static void text(String s) {
        until(() -> body().contains(s));
        observed("Hiện " + s);
    }

    static void url(String path) {
        wait.until(ExpectedConditions.urlToBe(root + path));
        observed("Trang " + path);
    }

    static void click(String css) {
        wait.until(x -> {
            try {
                el(css).click();
                return true;
            } catch (ElementClickInterceptedException overlay) {
                return false;
            }
        });
        pause();
    }

    static void visible(String path, String css) {
        go(path);
        el(css);
        url(path);
    }

    static void input(String css, String s) {
        WebElement e = el(css);
        e.sendKeys(Keys.chord(Keys.CONTROL, "a"));
        e.sendKeys(s);
        pause();
    }

    static List<WebElement> all(String css) {
        return d.findElements(By.cssSelector(css));
    }

    static WebElement find(String css, String s) {
        WebElement match = wait.until(x -> all(css).stream().filter(e -> e.isDisplayed() && e.getText().contains(s))
                .findFirst().orElse(null));
        if (!s.isBlank())
            observed("Hiện " + s);
        return match;
    }

    static byte[] qr(String code) {
        visible("/portal/my-qr", ".gp-qr-card img");
        check(el(".gp-code-tag").getText().equals(code), "Sai chủ thẻ");
        check(!body().contains("GYM_QR:"), "Hiển thị chuỗi QR trên thẻ");
        return readPng(code, ".gp-qr-card img");
    }

    static byte[] expiredQr() {
        filterList("members", expiredCode);
        find("tbody tr", expiredCode).findElement(By.cssSelector("button.btn-primary")).click();
        find(".gp-qr-member-code", expiredCode);
        byte[] png = readPng(expiredCode, ".gp-qr-frame img");
        click(".gp-modal-close");
        return png;
    }

    static byte[] readPng(String code, String selector) {
        String src = el(selector).getDomAttribute("src");
        check(src.startsWith("data:image/png;base64,"), "Ảnh không phải PNG");
        byte[] png = Base64.getDecoder().decode(src.split(",", 2)[1]);
        check(png.length > 8 && java.nio.ByteBuffer.wrap(png).getLong() == 0x89504e470d0a1a0aL, "Sai chữ ký PNG");
        observed("Đã đọc PNG của " + code);
        return png;
    }

    static void scan(byte[] qr) throws Exception {
        if (qr == null)
            throw new Missing("Chưa lấy được ảnh thẻ");
        visible("/admin/qr-checkin", ".gp-page-title");
        Path tmp = Files.createTempFile("gym-", ".png");
        try {
            Files.write(tmp, qr);
            d.findElement(By.cssSelector("input[type=file]")).sendKeys(tmp.toAbsolutePath().toString());
            el(".gp-result-banner");
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    static void checkOutVisit(String code, String sessionTitle) {
        go("/admin/qr-checkin");
        String arrival = wait.until(ExpectedConditions.refreshed(driver -> {
            for (WebElement row : all("tbody tr")) {
                if (!row.getText().contains(code))
                    continue;
                var actions = row.findElements(By.cssSelector("button"));
                if (actions.isEmpty())
                    continue;
                String timestamp = row.findElement(By.cssSelector("td.tabular-nums > div")).getText();
                if (timestamp.isBlank())
                    return null;
                actions.getFirst().click();
                return timestamp;
            }
            return null;
        }));
        find(".gp-modal-body strong", code);
        if (sessionTitle == null) {
            find(".gp-modal-footer .btn-primary", "Xác nhận tự tập");
        } else {
            find(".gp-modal label", sessionTitle).findElement(By.cssSelector("input[type=checkbox]")).click();
        }
        click(".gp-modal-footer .btn-primary:enabled");
        until(() -> all(".gp-modal").isEmpty());
        WebElement confirmed = wait
                .until(ExpectedConditions
                        .refreshed(
                                driver -> all("tbody tr")
                                        .stream().filter(
                                                row -> row.getText().contains(code)
                                                        && row.getText().contains("Chờ check-out")
                                                        && row.findElement(By.cssSelector("td.tabular-nums > div"))
                                                                .getText().equals(arrival))
                                        .findFirst().orElse(null)));
        confirmed.findElement(By.cssSelector("button.btn-primary")).click();
        el(".gp-toast-success");
        until(() -> all("tbody tr").stream()
                .anyMatch(r -> r.getText().contains(code) && r.getText().contains("Đã tập thành công")));
        // Verify this visit after a fresh load, not an older checkout for the same member.
        go("/admin/qr-checkin");
        wait.until(ExpectedConditions.refreshed(driver -> all("tbody tr").stream()
                .anyMatch(r -> r.getText().contains(code) && r.getText().contains("Đã tập thành công")
                        && r.findElement(By.cssSelector("td.tabular-nums > div")).getText().equals(arrival)
                        && !r.findElements(By.cssSelector("td.tabular-nums .gp-cell-sub")).isEmpty())));
        observed(arrival + " đã ghi giờ ra");
    }

    // The unique suffix is required for every action that changes an existing row.
    static final String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 10)
            .toUpperCase(Locale.ROOT);
    static String step = "";

    static void step(String name) {
        step = name;
        if (details)
            System.out.println("  " + name);
    }

    static void newForm(String page) {
        step("Mở biểu mẫu " + page);
        visible("/admin/" + page, ".gp-page-header button.btn-primary");
        click(".gp-page-header button.btn-primary");
        el(".gp-modal");
    }

    static void field(String key, String value) {
        input(".gp-modal [name=" + key + "]", value);
    }

    static void choose(String key, String value) {
        WebElement option = wait.until(x -> all(".gp-modal select[name=" + key + "] option").stream()
                .filter(o -> o.getText().contains(value)).findFirst().orElse(null));
        new Select(el(".gp-modal select[name=" + key + "]")).selectByVisibleText(option.getText());
        pause();
    }

    static void submit() {
        click(".gp-modal-footer .btn-primary");
        until(() -> all(".gp-modal").isEmpty());
    }

    static void search(String page, String token) {
        check(token.contains(tag), "Chỉ thao tác trên dữ liệu của lần chạy hiện tại");
        // Reload, then re-query so the assertion does not rely on an optimistic DOM update.
        String path = "/admin/" + page + (page.equals("schedule") ? "?schedule=all" : "");
        d.get(root + path);
        url(path);
        until(() -> !all("tbody tr, .gp-state-box:not(:has(.gp-spinner))").isEmpty());
        input(".gp-search-box input", token);
        click(".gp-toolbar button.btn-secondary");
    }

    static WebElement matchingRow(String token, String expected) {
        List<WebElement> rows = all("tbody tr");
        if (rows.size() != 1)
            return null;
        WebElement r = rows.get(0);
        String data = r.getText();
        return data.contains(token) && data.contains(expected) ? r : null;
    }

    static WebElement row(String page, String token, String expected) {
        step("Tra cứu " + page + " / " + token + " / " + expected);
        search(page, token);
        WebElement result = wait.until(x -> matchingRow(token, expected));
        observed(page + " · " + expected);
        return result;
    }

    static void action(WebElement row, String label) {
        check(row.getText().contains(tag), "Sai bản ghi đích");
        step("Thao tác " + label);
        if (!row.findElements(By.cssSelector("button[popovertarget]")).isEmpty()) {
            row.findElement(By.cssSelector("button[popovertarget]")).click();
            pause();
        }
        WebElement button = row.findElements(By.cssSelector("button")).stream()
                .filter(b -> b.isDisplayed() && b.getText().strip().equals(label)).findFirst()
                .orElseThrow(() -> new AssertionError("Không thấy nút " + label));
        button.click();
        pause();
    }

    static void confirm() {
        el(".gp-confirm-modal");
        if (!all(".gp-confirm-modal textarea").isEmpty())
            input(".gp-confirm-modal textarea", "Selenium " + tag);
        click(".gp-confirm-modal .gp-modal-footer .btn-danger");
        until(() -> all(".gp-confirm-modal").isEmpty());
    }

    static void evidence(String id) throws IOException {
        check(all(".gp-modal, input[type=password], img[src^='data:image']").isEmpty(),
                "Màn hình có dữ liệu nhạy cảm");
        Files.write(out.resolve(id + ".png"), d.getScreenshotAs(OutputType.BYTES));
        shots.add("[" + id + "](" + id + ".png)");
    }

    static void addCatalog(String page, String code, String name) {
        newForm(page);
        field("code", code);
        field(page.equals("trainers") ? "fullName" : "name", name);
        if (page.equals("packages"))
            field("price", "125000");
        if (page.equals("rooms"))
            field("capacity", "25");
        step("Lưu " + code);
        submit();
    }

    static void removeCatalog(String page, String code) {
        WebElement r = row(page, code, code);
        action(r, "Xóa");
        confirm();
        step("Xác minh đã xóa " + code);
        search(page, code);
        find(".gp-state-box h3", "Chưa có");
        check(all("tbody tr").isEmpty(), "Bản ghi vẫn xuất hiện");
        observed("Không còn mã " + code + " sau khi xóa");
    }

    static void lockPerson(String page, String name) {
        WebElement target = row(page, name, name);
        if (page.equals("accounts")) {
            target.findElement(By.cssSelector("button.btn-danger")).click();
            until(() -> find("tbody tr", name).getText().contains("Đã khóa"));
            row(page, name, "Đã khóa");
            return;
        }
        boolean member = page.equals("members");
        if (member) {
            target.findElement(By.cssSelector("button[popovertarget]")).click();
            click(".gp-member-menu:popover-open button.btn-danger");
        } else
            action(target, "Trạng thái");
        new Select(el(".gp-modal select[name=nextStatus]")).selectByValue(member ? "INACTIVE" : "TERMINATED");
        WebElement box = el(".gp-modal input[name=lockUserAccount]");
        if (!box.isSelected())
            box.click();
        step("Khóa tài khoản liên kết");
        submit();
        row(page, name, member ? "Ngừng hoạt động" : "Đã nghỉ việc");
        row("accounts", name, "Đã khóa");
    }

    static void guard(String user, String id, String prefix, String challenge, String home) throws Exception {
        test(user, id, "Phân quyền · " + prefix + " bị chặn tại " + challenge, () -> {
            for (String path : challenge.split(" ")) {
                step("Kiểm tra " + path);
                d.get(root + path);
                url(home);
                observed(path + " → " + home);
                if (home.equals("/login"))
                    el("#loginEmail");
                else {
                    if (home.equals("/portal/dashboard"))
                        text("DEMO-01");
                    else
                        el(".gp-dash");
                    check(all("a[href='" + path + "']").isEmpty(), "Còn liên kết trái quyền " + path);
                }
            }
        });
    }

    static void viewport(String id, int width, String path, String control) {
        try {
            // A desktop Chrome window can have a minimum outer width above 390 px.
            d.executeCdpCommand("Emulation.setDeviceMetricsOverride",
                    Map.of("width", width, "height", 850, "mobile", true, "deviceScaleFactor", 1));
            d.get(root + path);
            url(path);
            el(control);
            evidence(id + "-screen-" + width);
            check((Boolean) d.executeScript("return window.innerWidth===" + width
                    + " && document.documentElement.scrollWidth<=window.innerWidth+1 && [...document.querySelectorAll(arguments[0])].every(e=>{const r=e.getBoundingClientRect();return r.width>0&&r.left>=0&&r.right<=window.innerWidth+1})",
                    control), "Tràn giao diện hoặc sai chiều rộng " + width);
            observed("Không tràn ngang ở " + width + " px");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            d.executeCdpCommand("Emulation.clearDeviceMetricsOverride", Map.of());
        }
    }

    static long digits(String value) {
        return Long.parseLong(value.replaceAll("[^0-9]", ""));
    }

    static void rejected(String reason) {
        step("Mong đợi từ chối · " + reason);
        click(".gp-modal-footer .btn-primary");
        find(".gp-toast-error,.gp-modal .gp-alert-danger", reason);
        click(".gp-modal-close");
        until(() -> all(".gp-modal").isEmpty());
    }

    static final Map<String, Scenario> scenarios = new LinkedHashMap<>();

    static void test(String user, String id, String title, Check fn) {
        check(id.matches("TC-[A-Z]+-[0-9]{2}"), "Mã ca không hợp lệ " + id);
        check(scenarios.putIfAbsent(id, new Scenario(user, title, fn)) == null, "Trùng mã ca " + id);
    }
}
