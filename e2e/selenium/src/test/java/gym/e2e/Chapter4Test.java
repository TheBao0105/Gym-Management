package gym.e2e;

import org.openqa.selenium.WebDriverException;
import org.openqa.selenium.NoSuchSessionException;
import org.openqa.selenium.NoSuchWindowException;
import org.openqa.selenium.remote.UnreachableBrowserException;
import org.openqa.selenium.By;
import org.openqa.selenium.OutputType;
import org.testng.TestNG;
import org.testng.SkipException;
import org.testng.annotations.Test;
import org.testng.annotations.DataProvider;
import org.testng.annotations.AfterClass;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.HashSet;
import java.util.Arrays;
import java.nio.file.Files;
import static gym.e2e.BrowserSteps.*;

public final class Chapter4Test {
    static final String plan = System.getProperty("gym.plan", "Direct");
    static final String selected = System.getProperty("gym.cases", "");
    static int planned;
    static final List<String> problems = new ArrayList<>();

    static long elapsedMillis;

    static String technique(String id) {
        return switch (id) {
            case "TC-BOOK-02", "TC-BOOK-12", "TC-REG-03", "TC-PROF-03", "TC-ROOM-06", "TC-SCH-06" ->
                "Giá trị biên";
            case "TC-MBS-02", "TC-BOOK-07", "TC-BOOK-08", "TC-BOOK-11", "TC-QR-01", "TC-QR-04" ->
                "Bảng quyết định";
            case "TC-AUTH-01", "TC-AUTH-02", "TC-AUTH-03", "TC-REG-01", "TC-REG-02", "TC-REG-04",
                    "TC-PROF-02", "TC-PROF-04", "TC-ROOM-04", "TC-TRN-04", "TC-PKG-04" ->
                "Phân vùng tương đương";
            default -> id.startsWith("TC-PERM-") ? "Bảng quyết định" : "Luồng nghiệp vụ";
        };
    }

    static String scope(String id) {
        return switch (id) {
        case "TC-AI-01", "TC-REG-04" -> "Gemini tắt";
        case "TC-MBS-01", "TC-MBS-06" -> "Đơn chờ thanh toán";
        case "TC-QR-01", "TC-QR-02", "TC-QR-03", "TC-QR-04" -> "Ảnh PNG";
        default -> "";
        };
    }

    // The same CDP mismatch is logged on every new Chrome session. Keep the first of each warning.
    static final List<java.util.logging.Logger> chromeLogs = List.of(
            java.util.logging.Logger.getLogger("org.openqa.selenium.devtools.CdpVersionFinder"),
            java.util.logging.Logger.getLogger("org.openqa.selenium.chromium.ChromiumDriver"));

    static void limitRepeatedCdpWarnings() {
        for (var logger : chromeLogs) {
            var seen = java.util.concurrent.ConcurrentHashMap.<String>newKeySet();
            logger.setFilter(r -> {
                String message = String.valueOf(r.getMessage());
                return !(message.startsWith("Unable to find CDP implementation")
                        || message.startsWith("Unable to find version of CDP")) || seen.add(message);
            });
        }
    }

    static void init() throws Exception {
        if (!details)
            limitRepeatedCdpWarnings();
        check(System.out.charset().newEncoder().canEncode("Đăng ký, sửa hồ sơ, đổi mật khẩu"),
                "Console cannot encode Vietnamese. Start Selenium with run.ps1 (UTF-8).");
        testPassword = new BufferedReader(new InputStreamReader(System.in)).readLine();
        check(testPassword != null && !testPassword.isBlank(), "Thiếu mật khẩu dùng một lần");
        System.out.println("Selenium · Dữ liệu riêng, không chuyển tiền.");
    }

    static final List<String> lines = new ArrayList<>();
    static int pass, fail, blocked;
    boolean sessionLost;

    @Test(dataProvider = "scenarios")
    public void runScenario(String id, String title) throws Exception {
        if (sessionLost)
            throw new SkipException("Chưa chạy do phiên Chrome đã mất.");
        shots.clear();
        step = "";
        observations.clear();
        expectedNotice = "";
        if (details)
            System.out.println(">>> [" + (lines.size() + 1) + "/" + planned + "] " + id + "  " + title);
        long start = System.nanoTime();
        String status = "PASS", note = "", img = "";
        try {
            prepare(id, scenarios.get(id).user());
            observations.clear();
            scenarios.get(id).fn().run();
            pass++;
        } catch (Missing m) {
            blocked++;
            status = "BLOCKED";
            note = m.getMessage();
        } catch (NoSuchSessionException | NoSuchWindowException | UnreachableBrowserException e) {
            fail++;
            status = "FAIL";
            note = "Mất phiên Chrome. Đã dừng để tránh báo lỗi dây chuyền.";
            sessionLost = true;
        } catch (Exception | AssertionError e) {
            fail++;
            status = "FAIL";
            note = e instanceof AssertionError ? e.getMessage()
                    : e.getClass().getSimpleName() + " (dòng "
                            + Arrays.stream(e.getStackTrace()).filter(t -> t.getClassName().startsWith("gym.e2e."))
                                    .findFirst().map(t -> t.getFileName() + ":" + t.getLineNumber()).orElse("?")
                            + ")";
        }
        if (!sessionLost && d != null
                && !Set.of("TC-QR-01", "TC-QR-02", "TC-QR-03", "TC-QR-04", "TC-AUTH-03").contains(id)) {
            try {
                if (!d.getCurrentUrl().contains("my-qr") && d
                        .findElements(By.cssSelector("input[type=password], img[src^='data:image']")).isEmpty()) {
                    Files.write(out.resolve(id + ".png"), d.getScreenshotAs(OutputType.BYTES));
                    img = "[" + id + "](" + id + ".png)";
                }
            } catch (WebDriverException | IOException ex) {
                observed("Không lưu được ảnh (" + ex.getClass().getSimpleName() + ")");
            }
        }
        if (!step.isEmpty() && !status.equals("PASS"))
            note += " / " + step;
        String expected = title + (expectedNotice.isEmpty() ? "" : " · " + expectedNotice);
        String actual = String.join(" · ", observations);
        if (!note.isBlank())
            actual = note + (actual.isEmpty() ? "" : " · " + actual);
        if (actual.isEmpty())
            actual = "Đã hoàn tất các bước kiểm tra";
        long ms = (System.nanoTime() - start) / 1_000_000;
        elapsedMillis += ms;
        String scope = scope(id);
        if (!scope.isEmpty())
            expected = "[" + scope + "] " + expected;
        String row = "| " + id + " | " + technique(id) + " | " + oneLine(expected) + " | " + status + " | " + oneLine(actual) + " | " + ms
                + " | " + String.join(" ", shots) + " " + img + " |";
        org.testng.Reporter.log(oneLine(id + " · " + status + " · Mong đợi: " + expected + " · Thực tế: " + actual));
        lines.add(row);
        String summary = id + " " + status + " (" + ms + " ms) " + (scope.isEmpty() ? "" : "[" + scope + "] ")
                + (status.equals("PASS") ? title : note);
        System.out.println("[" + lines.size() + "/" + planned + "] " + summary);
        if (!status.equals("PASS"))
            problems.add(summary);
        report();
        if (sessionLost)
            throw new IllegalStateException(
                    "Mất phiên Chrome. Chạy lại cùng kế hoạch với -SkipPassedFrom " + out.resolve("Report.md"));
        pause();
        if (status.equals("BLOCKED"))
            throw new SkipException(id + " · " + note);
        if (status.equals("FAIL"))
            throw new AssertionError(id + " · " + note);
    }

    static void report() throws IOException {
        String head = "# GymPro – Selenium WebDriver + TestNG\n\n" + out.getFileName() + " · Chrome " + browser
                + " · Java " + System.getProperty("java.version") + " · SePay TEST · gym_management_e2e · " + plan
                + " · Đã chạy " + lines.size() + "/" + planned + "\n\n" + "**" + pass + " PASS, " + fail + " FAIL, "
                + blocked + " BLOCKED**, " + (planned - lines.size())
                + " chưa chạy. Tổng thời gian các ca " + elapsedMillis + " ms, gồm thao tác trình duyệt và thu minh chứng, không dùng để kết luận hiệu năng API.\n\n"
                + "Các ca giao diện được đánh mã riêng. Chặn điều hướng chưa chứng minh quyền API. Đọc ảnh QR không thay thế thử webcam. Không thử thu tiền, hoàn tiền thật hay Gemini trực tiếp. Ảnh được bỏ qua tại màn hình nhạy cảm.\n\n"
                + "| Mã | Kỹ thuật | Kịch bản và kết quả mong đợi | Kết quả | Thực tế | ms | Ảnh |\n|---|---|---|---|---|---:|---|\n";
        Files.writeString(out.resolve("Report.md"), head + String.join("\n", lines) + "\n");
    }

    @DataProvider(name = "scenarios", parallel = false)
    public Object[][] selectedScenarios() throws Exception {
        MemberScenarios.register();
        ManagementScenarios.register();
        AccountScenarios.register();
        ScheduleScenarios.register();
        check(scenarios.size() == 95, "Thiếu ca kiểm thử trong danh mục");
        check(!selected.isBlank(), "Chọn kế hoạch hoặc mã ca bằng run.ps1");
        List<String> order = List.of(selected.split(","));
        planned = order.size();
        check(planned > 0 && new HashSet<>(order).size() == planned, "Kế hoạch rỗng hoặc trùng mã ca");
        for (String id : order)
            check(scenarios.containsKey(id), "Ca không có trong bộ thử: " + id);
        return order.stream().map(id -> new Object[] { id, scenarios.get(id).title() }).toArray(Object[][]::new);
    }

    @AfterClass(alwaysRun = true)
    public void closeBrowser() {
        if (d != null)
            d.quit();
    }

    public static void main(String[] args) throws Exception {
        init();
        Files.createDirectories(out);
        TestNG suite = new TestNG();
        suite.setTestClasses(new Class<?>[] { Chapter4Test.class });
        suite.setDefaultSuiteName("GymPro");
        suite.setDefaultTestName(plan);
        suite.setOutputDirectory(out.resolve("testng").toString());
        suite.run();
        System.out.printf("Đã chạy %d/%d · %d PASS · %d FAIL · %d BLOCKED · %d chưa chạy%n", lines.size(), planned,
                pass, fail, blocked, planned - lines.size());
        problems.forEach(System.out::println);
        System.out.println(out.toAbsolutePath());
        System.out.println("Báo cáo TestNG: " + out.resolve("testng/index.html").toAbsolutePath());
        if (suite.getStatus() != 0 || planned == 0 || pass != planned)
            System.exit(1);
    }
}
