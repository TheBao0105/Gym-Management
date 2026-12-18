import org.openqa.selenium.*;
import org.openqa.selenium.chrome.*;
import org.openqa.selenium.support.ui.*;
import org.testng.SkipException;
import org.testng.TestNG;
import org.testng.annotations.AfterClass;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import java.time.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;
import java.io.*;
import java.util.List;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
public class GymE2E {
 static ChromeDriver d;
 static WebDriverWait wait;
 static final String root="http://localhost:"+Integer.getInteger("gym.uiPort",4200);
 static Properties props=new Properties();
 static final boolean headless=Boolean.getBoolean("gym.headless");
 static final int delay=Integer.getInteger("gym.delay",0);
 static final String plan=System.getProperty("gym.plan","Direct");
 static final String selected=System.getProperty("gym.cases","");
 static final Map<String,Scenario> scenarios=new LinkedHashMap<>();
 static int planned;
 static String session;
 static void pause(){
  if(delay<=0)return;
  try{Thread.sleep(delay);}catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IllegalStateException(ex);}
 }
 static void go(String path){
  // Prefer a real navigation click. Direct URLs also exercise role guards and reloads.
  if(!d.getCurrentUrl().equals(root+path)&&all(".gp-modal").isEmpty()){
   for(WebElement link:all("a[href='"+path+"']")){
    if(link.isDisplayed()){link.click();url(path);pause();return;}
   }
  }
  d.get(root+path);pause();
 }
 static WebElement el(String css){return wait.until(ExpectedConditions.visibilityOfElementLocated(By.cssSelector(css)));}
 static String body(){return d.findElement(By.tagName("body")).getText();}
 static void login(String user,String pass){
  go("/login");input("#loginEmail",user+"@gympro.example");input("#loginPassword",pass);click("button[type=submit]");
 }
 static void open(String user){
  session=null;
  if(d!=null){d.quit();d=null;}
  ChromeOptions opt=new ChromeOptions();
  opt.addArguments("--lang=vi","--disable-background-networking");
  if(headless)opt.addArguments("--headless=new","--window-size=1440,1050");
  else opt.addArguments("--start-maximized");
  opt.setExperimentalOption("prefs",Map.of("credentials_enable_service",false,"profile.password_manager_enabled",false));
  d=new ChromeDriver(opt);wait=new WebDriverWait(d,Duration.ofSeconds(7));wait.pollingEvery(Duration.ofMillis(150));wait.ignoring(StaleElementReferenceException.class);
  browser=d.getCapabilities().getBrowserVersion();
  if(!user.isBlank()){
   login(user,props.getProperty("DEMO_"+(user.equals("staff")?"EMPLOYEE":user.equals("admin")?"ADMIN":"MEMBER")+"_PASSWORD"));
   wait.until(x->x.getCurrentUrl().contains("/dashboard"));
   pause();
  }
  session=user;
 }
 static void prepare(String id){
  if(id.equals("TC-QR-04")&&expired==null){open("member20");expired=qr("DEMO-20");}
  if(id.equals("TC-QR-01")&&active==null){open("member01");active=qr("DEMO-01");}
  String role=scenarios.get(id).user();
  if(!role.equals(session))open(role);
 }
 static final boolean details=Boolean.getBoolean("gym.details");
 static final Set<String> observations=new LinkedHashSet<>();
 static final List<String> problems=new ArrayList<>();
 static String expectedNotice="";
 static void observed(String result){observations.add(result);}
 static String oneLine(String s){
  return s.replaceAll("\\s+"," ").strip().replace('|','/').replace('<','‹').replace('>','›');
 }
 static void expectMessage(String selector,String expected){
  expectedNotice=expected;
  step("Đối chiếu thông báo");
  String actual;
  try{
   actual=wait.until(driver->all(selector).stream().filter(WebElement::isDisplayed)
    .map(WebElement::getText).map(GymE2E::oneLine).filter(s->!s.isEmpty()).findFirst().orElse(null));
  }catch(org.openqa.selenium.TimeoutException e){
   throw new AssertionError("Không thấy thông báo mong đợi");
  }
  check(actual.equals(expected),"Thông báo khác dự kiến: "+actual);
  observed("Thông báo: "+actual);
 }
 static String scope(String id){
  return switch(id){
   case "TC-AI-01","TC-REG-04"->"Demo · Gemini tắt";
   case "TC-MBS-01","TC-MBS-06"->"Demo · ngân hàng tắt";
   case "TC-PAY-01"->"Chỉ mở biểu mẫu";
   case "TC-QR-01","TC-QR-02","TC-QR-03","TC-QR-04"->"Ảnh PNG";
   default->"";
  };
 }
 // The same CDP mismatch is logged on every new Chrome session. Keep the first of each warning.
 static final List<java.util.logging.Logger> chromeLogs=List.of(
   java.util.logging.Logger.getLogger("org.openqa.selenium.devtools.CdpVersionFinder"),
   java.util.logging.Logger.getLogger("org.openqa.selenium.chromium.ChromiumDriver"));
 static void limitRepeatedCdpWarnings(){
  for(var logger:chromeLogs){
   var seen=java.util.concurrent.ConcurrentHashMap.<String>newKeySet();
   logger.setFilter(r->{
    String message=String.valueOf(r.getMessage());
    return !(message.startsWith("Unable to find CDP implementation")||message.startsWith("Unable to find version of CDP"))
      ||seen.add(message);
   });
  }
 }
 static void init()throws Exception{
  if(!details)limitRepeatedCdpWarnings();
  check(System.out.charset().newEncoder().canEncode("Đăng ký, sửa hồ sơ, đổi mật khẩu"),
    "Console cannot encode Vietnamese. Start Selenium with run.ps1 (UTF-8).");
  try(var r=Files.newBufferedReader(Path.of("backend/.env.demo"))){props.load(r);}
  System.out.println("Demo cục bộ · Không thu tiền thật. Các ca VietQR và AI Coach kiểm tra lỗi thiếu cấu hình.");
 }

 static final Path out=Path.of("e2e","selenium","target","run-"+LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));
 static final List<String> lines=new ArrayList<>();
 static final List<String> shots=new ArrayList<>();
 static int pass,fail,blocked;
 static boolean flow;
 static String browser="";
 static byte[] active,expired;
 interface Check {void run() throws Exception;}
 record Scenario(String user,String title,Check fn){}
 static class Missing extends RuntimeException {Missing(String msg){super(msg);}}
 static void test(String user,String id,String title,Check fn){
  check(id.matches("TC-[A-Z]+-[0-9]{2}"),"Mã ca không hợp lệ "+id);
  check(scenarios.putIfAbsent(id,new Scenario(user,title,fn))==null,"Trùng mã ca "+id);
 }
 boolean sessionLost;
 @Test(dataProvider="scenarios")
 public void runScenario(String id,String title)throws Exception{
  if(sessionLost)throw new SkipException("Chưa chạy do phiên Chrome đã mất.");
  shots.clear();step="";observations.clear();expectedNotice="";
  if(details)System.out.println(">>> ["+(lines.size()+1)+"/"+planned+"] "+id+"  "+title);
  long start=System.nanoTime();String status="PASS",note="",img="";
  try{prepare(id);observations.clear();scenarios.get(id).fn().run();pass++;}
  catch(Missing m){blocked++;status="BLOCKED";note=m.getMessage();}
  catch(NoSuchSessionException|NoSuchWindowException e){
   fail++;status="FAIL";note="Mất phiên Chrome. Đã dừng để tránh báo lỗi dây chuyền.";sessionLost=true;
  }
  catch(Exception|AssertionError e){fail++;status="FAIL";note=e instanceof AssertionError?e.getMessage():e.getClass().getSimpleName()+" (dòng "+Arrays.stream(e.getStackTrace()).filter(t->t.getClassName().equals("GymE2E")).findFirst().map(t->""+t.getLineNumber()).orElse("?")+")";}
  if(!sessionLost&&d!=null&&!Set.of("TC-QR-01","TC-QR-02","TC-QR-03","TC-QR-04","TC-AUTH-03").contains(id)){
   try{
    if(!d.getCurrentUrl().contains("my-qr")&&d.findElements(By.cssSelector("input[type=password], img[src^='data:image']")).isEmpty()){
     Files.write(out.resolve(id+".png"),d.getScreenshotAs(OutputType.BYTES));img="["+id+"]("+id+".png)";
    }
   }catch(WebDriverException|IOException ex){observed("Không lưu được ảnh ("+ex.getClass().getSimpleName()+")");}
  }
  if(!step.isEmpty()&&!status.equals("PASS"))note+=" / "+step;
  String expected=title+(expectedNotice.isEmpty()?"":" · "+expectedNotice);
  String actual=String.join(" · ",observations);
  if(!note.isBlank())actual=note+(actual.isEmpty()?"":" · "+actual);
  if(actual.isEmpty())actual="Đã hoàn tất các bước kiểm tra";
  long ms=(System.nanoTime()-start)/1_000_000;
  String scope=scope(id);
  if(!scope.isEmpty())expected="["+scope+"] "+expected;
  String row="| "+id+" | "+oneLine(expected)+" | "+status+" | "+oneLine(actual)+" | "+ms+" | "+String.join(" ",shots)+" "+img+" |";
  org.testng.Reporter.log(oneLine(id+" · "+status+" · Mong đợi: "+expected+" · Thực tế: "+actual));
  lines.add(row);
  String summary=id+" "+status+" ("+ms+" ms) "+(scope.isEmpty()?"":"["+scope+"] ")+(status.equals("PASS")?title:note);
  System.out.println("["+lines.size()+"/"+planned+"] "+summary);
  if(!status.equals("PASS"))problems.add(summary);
  report();
  if(sessionLost)throw new IllegalStateException("Mất phiên Chrome. Chạy lại cùng kế hoạch với -SkipPassedFrom "+out.resolve("Report.md"));
  pause();
  if(status.equals("BLOCKED"))throw new SkipException(id+" · "+note);
  if(status.equals("FAIL"))throw new AssertionError(id+" · "+note);
 }
 static void report()throws IOException{
  String head="# GymPro – Selenium WebDriver + TestNG\n\n"+out.getFileName()+" · Chrome "+browser+" · Java "+System.getProperty("java.version")+" · Dữ liệu demo cục bộ · "+plan+" · Đã chạy "+lines.size()+"/"+planned+"\n\n"+
   "**"+pass+" PASS, "+fail+" FAIL, "+blocked+" BLOCKED**, "+(planned-lines.size())+" chưa chạy. Thời gian gồm thao tác trình duyệt và thu minh chứng, không dùng để kết luận hiệu năng API.\n\n"+
   "Các ca giao diện được đánh mã riêng. Chặn điều hướng chưa chứng minh quyền API. Đọc ảnh QR không thay thế thử webcam. Không thử thu tiền, hoàn tiền thật hay Gemini trực tiếp. Ảnh được bỏ qua tại màn hình nhạy cảm.\n\n"+
   "| Mã | Kịch bản và kết quả mong đợi | Kết quả | Thực tế | ms | Ảnh |\n|---|---|---|---|---:|---|\n";
  Files.writeString(out.resolve("Report.md"),head+String.join("\n",lines)+"\n");
 }
 static void check(boolean yes,String msg){if(!yes)throw new AssertionError(msg);}
 static void until(BooleanSupplier cond){wait.until(x->cond.getAsBoolean());}
 static void text(String s){until(()->body().contains(s));observed("Hiện "+s);}
 static void url(String path){wait.until(ExpectedConditions.urlToBe(root+path));observed("Trang "+path);}
 static void click(String css){
  wait.until(x->{
   try{el(css).click();return true;}
   catch(ElementClickInterceptedException overlay){return false;}
  });
  pause();
 }
 static void visible(String path,String css){go(path);el(css);url(path);}
 static void input(String css,String s){WebElement e=el(css);e.sendKeys(Keys.chord(Keys.CONTROL,"a"));e.sendKeys(s);pause();}
 static List<WebElement> all(String css){return d.findElements(By.cssSelector(css));}
 static WebElement find(String css,String s){
  WebElement match=wait.until(x->all(css).stream().filter(e->e.isDisplayed()&&e.getText().contains(s)).findFirst().orElse(null));
  if(!s.isBlank())observed("Hiện "+s);
  return match;
 }
 static byte[] qr(String code){
  visible("/portal/my-qr",".gp-qr-card img");check(el(".gp-code-tag").getText().equals(code),"Sai chủ thẻ");
  String src=el(".gp-qr-card img").getDomAttribute("src");
  check(src.startsWith("data:image/png;base64,"),"Ảnh không phải PNG");
  byte[] png=Base64.getDecoder().decode(src.split(",",2)[1]);
  check(png.length>8&&java.nio.ByteBuffer.wrap(png).getLong()==0x89504e470d0a1a0aL,"Sai chữ ký PNG");
  observed("Đã đọc PNG của "+code);
  return png;
 }
 static void scan(byte[] qr)throws Exception{
  if(qr==null)throw new Missing("Chưa lấy được ảnh thẻ");
  visible("/admin/qr-checkin",".gp-page-title");
  Path tmp=Files.createTempFile("gym-",".png");
  try{
   Files.write(tmp,qr);d.findElement(By.cssSelector("input[type=file]")).sendKeys(tmp.toAbsolutePath().toString());
   el(".gp-result-banner");
  }finally{Files.deleteIfExists(tmp);}
 }
 static void member()throws Exception{
  test("member01","TC-AUTH-03","UC-02 · Đăng nhập MEMBER và kiểm tra mã hồ sơ",()->{url("/portal/dashboard");text("DEMO-01");});
  test("member01","TC-PERM-03","UC-18 · Chuyển hướng hội viên khỏi báo cáo quản trị",()->{go("/admin/reports");url("/portal/dashboard");text("DEMO-01");});
  test("member01","TC-PROF-01","UC-07 · Hồ sơ đúng tài khoản, có trường chiều cao và cân nặng",()->{
   visible("/portal/profile","input[name=heightCm]");el("input[name=weightKg]");text("DEMO-01");
   check(!el("input[name=fullName]").getDomProperty("value").isBlank(),"Thiếu họ tên");
   observed("Có họ tên, chiều cao và cân nặng");
  });
  test("member01","TC-PROF-02","UC-02 · Từ chối đổi mật khẩu khi mật khẩu hiện tại sai",()->{
   visible("/portal/profile",".gp-tab");find(".gp-tab","Đổi mật khẩu").click();
   String dummy=UUID.randomUUID().toString();input("input[name=currentPassword]",UUID.randomUUID().toString());
   input("input[name=newPassword]",dummy);input("input[name=confirmPassword]",dummy);click(".gp-password-form button[type=submit]");
   find(".gp-alert-danger","không chính xác");
  });
  test("member01","TC-MBS-02","UC-09 · Hiển thị gói đang hiệu lực và bảng giá có gói Standard",()->{
   go("/portal/payment");text("Gói đang hiệu lực");text("Standard Gym Fit");text("Bảng giá");
  });
  test("member01","TC-BOOK-02","UC-15 · Lớp đầy khóa nút đặt, lớp khác còn đặt được",()->{
   visible("/portal/booking",".gp-class-card");find(".gp-class-card","Hết chỗ").findElement(By.cssSelector("button:disabled"));el(".gp-class-card button:enabled");
   observed("Nút lớp đầy bị khóa, có lớp khác cho đặt");
  });
  test("member01","TC-LANG-01","UC-18 · Chuyển VI → EN → VI, giữ nguyên lớp đầu tiên",()->{
   visible("/portal/booking",".gp-class-title");String first=el(".gp-class-title").getText(),title=el(".gp-page-title").getText();
   find(".gp-lang-switcher button","EN").click();until(()->!el(".gp-page-title").getText().equals(title));
   check(first.equals(el(".gp-class-title").getText()),"Lớp bị thay đổi");
   find(".gp-lang-switcher button","VI").click();until(()->el(".gp-page-title").getText().equals(title));
   observed("Tiêu đề đã trở về tiếng Việt, lớp đầu không đổi");
  });
  test("member01","TC-BOOK-03","UC-15 · Mở xác nhận rồi đóng, giữ nguyên số chỗ",()->{
   visible("/portal/booking",".gp-class-card button:enabled");String prev=el(".gp-class-grid").getText();
   click(".gp-class-card button:enabled");el(".gp-modal textarea");click(".gp-modal-footer .btn-secondary");until(()->all(".gp-modal").isEmpty());
   check(prev.equals(el(".gp-class-grid").getText()),"Số chỗ hoặc lớp đã đổi");
   observed("Đóng hộp thoại, số chỗ không đổi");
  });
  test("member01","TC-QR-05","UC-16 · Lịch sử tập hiển thị lượt đã ra về",()->{
   visible("/portal/workout-history","tbody tr");find("tbody tr","Đã ra về");
  });
  test("member01","TC-AI-01","UC-17 · Báo lỗi khi Gemini bị tắt trong demo",()->{
   sendDemoPrompt("Lịch lớp hôm nay?");
  });
  if(flow)test("member01","TC-BOOK-01","UC-15 · Đặt lớp Yoga và hủy chính lượt vừa tạo",GymE2E::book);
  test("member01","TC-QR-02","UC-06 · Thẻ DEMO-01 có ảnh PNG",()->active=qr("DEMO-01"));
  test("member01","TC-AUTH-04","UC-02 · Đăng xuất rồi truy cập lại hồ sơ phải về đăng nhập",()->{
   go("/portal/dashboard");click(".gp-logout-btn");url("/login");go("/portal/profile");url("/login");el("#loginEmail");
  });
  test("member20","TC-QR-03","UC-06 · Thẻ DEMO-20 có ảnh PNG",()->expired=qr("DEMO-20"));
 }

 static void book(){
  go("/portal/history");text("Đã hủy");
  until(()->all(".gp-spinner").isEmpty());
  Set<String> old=new HashSet<>();
  for(WebElement row:all("tbody tr"))old.add(row.findElement(By.cssSelector("td")).getText());
  visible("/portal/booking",".gp-class-card");
  String day=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusDays(1).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
  WebElement card=all(".gp-class-card").stream().filter(e->e.getText().contains("Yoga buổi sáng")&&e.getText().contains(day)&&!e.findElements(By.cssSelector("button:enabled")).isEmpty()).findFirst().orElseThrow(()->new Missing("Cần lớp Yoga ngày mai còn chỗ"));
  card.findElement(By.cssSelector("button")).click();input("textarea[name=bookingNotes]","Selenium demo");click(".gp-modal-footer .btn-primary");
  el(".gp-toast-success");go("/portal/history");
  String date=day.replaceAll("(^|/)0","$1");
  WebElement row=wait.until(x->all("tbody tr").stream().filter(e->e.getText().contains("Yoga buổi sáng")&&(e.getText().contains(day)||e.getText().contains(date))&&!old.contains(e.findElement(By.cssSelector("td")).getText())&&!e.findElements(By.cssSelector("button")).isEmpty()).findFirst().orElse(null));
  String code=row.findElement(By.cssSelector("td")).getText();
  check(!code.isBlank(),"Thiếu mã đặt chỗ");row.findElement(By.cssSelector("button")).click();
  find(".gp-confirm-modal button","Xác nhận hủy").click();el(".gp-toast-success");
  go("/portal/history");until(()->find("tbody tr",code).getText().contains("Đã hủy"));
   observed("Lượt đặt mới đã hủy");
 }
 static void staff()throws Exception{
  test("staff","TC-PERM-07","UC-03 · Nhân viên bị chuyển hướng khỏi trang tài khoản",()->{
   go("/admin/accounts");url("/admin/dashboard");el(".gp-dash");
   check(all("a[href='/admin/accounts']").isEmpty(),"Còn liên kết tài khoản");
  });
  test("staff","TC-MEM-02","UC-05 · Tìm đúng duy nhất hội viên DEMO-01",()->{
   visible("/admin/members","tbody tr");el(".gp-search-box input").sendKeys("DEMO-01",Keys.ENTER);
   until(()->all("tbody tr").size()==1&&el("tbody tr").getText().contains("DEMO-01"));
   observed("Chỉ tìm thấy DEMO-01");
  });
  test("staff","TC-ROOM-02","UC-13 · Tra cứu phòng Studio Group-X",()->{go("/admin/rooms");find("tbody tr","Studio Group-X");});
  test("staff","TC-TRN-02","UC-13 · Tra cứu huấn luyện viên của lớp Yoga",()->{go("/admin/trainers");find("tbody tr","Đặng Diệu Hương");});
  test("staff","TC-SCH-02","UC-14 · Lịch lớp có tên lớp và phòng được xếp",()->{
   go("/admin/schedule");check(find("tbody tr","Yoga buổi sáng").getText().contains("Studio Group-X"),"Thiếu phòng");
  });
  if(!flow)return;
  test("staff","TC-QR-04","UC-16 · Quét PNG DEMO-20 hết hạn phải bị từ chối",()->{
   scan(expired);WebElement banner=find(".result-denied","DEMO-20");check(banner.getText().contains("hết hạn"),"Sai lý do từ chối");
   observed("Từ chối do hết hạn");
  });
  test("staff","TC-QR-01","UC-16 · Quét PNG hợp lệ, chặn quét trùng và ghi giờ ra",()->{
   scan(active);String result=el(".gp-result-banner").getText();
   if(result.contains("quét trùng trong vòng"))throw new Missing("Chờ hết cửa sổ chống quét trùng 5 phút");
   find(".result-allowed","DEMO-01");
   observed("Đã cho vào");
   try{
    scan(active);check(find(".result-denied","DEMO-01").getText().contains("chưa check-out"),"Sai lý do khi quét trùng");
   observed("Chặn lượt lặp do chưa check-out");
   }finally{
    go("/admin/qr-checkin");
    WebElement live=wait.until(x->all("tbody tr").stream().filter(e->e.getText().contains("DEMO-01")&&!e.findElements(By.cssSelector("button")).isEmpty()).findFirst().orElse(null));
    String arrival=live.findElement(By.cssSelector("td.tabular-nums > div")).getText();
    live.findElement(By.cssSelector("button")).click();el(".gp-toast-success");
    // Verify this visit after a fresh load, not an older checkout for the same member.
    go("/admin/qr-checkin");
    until(()->all("tbody tr").stream().anyMatch(r->r.getText().contains("DEMO-01")
      &&r.getText().contains("Đã ra về")&&r.findElement(By.cssSelector("td.tabular-nums > div")).getText().equals(arrival)
      &&!r.findElements(By.cssSelector("td.tabular-nums .gp-cell-sub")).isEmpty()));
    observed(arrival+" đã ghi giờ ra");
   }
  });
 }
 static void admin()throws Exception{
  test("admin","TC-DASH-01","UC-18 · Trang tổng quan có chỉ số hội viên và doanh thu",()->{
   text("Tổng hội viên");text("Doanh thu");
  });
  test("admin","TC-ACC-02","UC-03 · Bảng tài khoản hiển thị người dùng mẫu",()->{
   go("/admin/accounts");find("tbody tr","@gympro.example");
  });
  test("admin","TC-EMP-02","UC-04 · Danh sách nhân sự có mã lễ tân demo",()->{
   visible("/admin/staff","tbody tr");
   el(".gp-search-box input").sendKeys("DEMO-STAFF",Keys.ENTER);
   until(()->all("tbody td.mono").stream().anyMatch(cell->cell.getText().equals("DEMO-STAFF")));
   observed("Đúng mã DEMO-STAFF");
  });
  test("admin","TC-PKG-02","UC-08 · Danh mục hiển thị giá gói Standard",()->{
   go("/admin/packages");
   String pkg=find("tbody tr","Standard Gym Fit").getText().replaceAll("[.,]","");
   check(java.util.regex.Pattern.compile("(?<![0-9])2400000(?![0-9])").matcher(pkg).find(),"Giá gói khác mẫu");
   observed("Giá 2.400.000 đồng");
  });
  test("admin","TC-PAY-01","UC-12 · Mở hộp thoại ghi nhận hoàn tiền và kiểm tra trường dữ liệu, không gửi",()->{
   go("/admin/payments");find("tbody button","Hoàn tiền").click();el("[name=refundReason]");
   check(Double.parseDouble(el("[name=refundAmount]").getDomProperty("value"))>0,"Thiếu số tiền hoàn");
   observed("Có ô lý do, số tiền dương, chưa gửi yêu cầu");
  });
  test("admin","TC-RPT-01","UC-18 · Báo cáo doanh thu chuyển từ 6 sang 12 tháng",()->{
   go("/admin/reports");find(".gp-tab.active","6 tháng");find(".gp-tab","12 tháng").click();find(".gp-tab.active","12 tháng");text("Tổng doanh thu");el("tbody tr");
  });
  test("admin","TC-DASH-02","UC-18 · Tên hiển thị quản trị viên đúng dấu tiếng Việt",()->{
   visible("/admin/dashboard",".gp-dash");check(body().contains("Quản trị GymPro"),"Tên tài khoản mẫu khác ‘Quản trị GymPro’ hoặc sai mã hóa");
   observed("Đúng tên Quản trị GymPro");
  });
 }
 static void form(String id,String title,String route,String field,String sample,String expected)throws Exception{
  test("admin",id,title,()->{
   visible("/admin/"+route,".gp-page-header button.btn-primary");
   click(".gp-page-header button.btn-primary");
   String selector=".gp-modal [name="+field+"]";
   if(sample!=null)input(selector,sample);
   else check("0".equals(el(selector).getDomProperty("selectedIndex")),"Đã có đơn được chọn, dừng trước khi gửi");
   if(route.equals("schedule")){
    WebElement room=el(".gp-modal select[name=roomId]");
    new Select(room).selectByIndex(0);
    check(room.getDomProperty("value").endsWith("null"),"Không thể bỏ chọn phòng");
    pause();
   }
   String notice=route.equals("schedule")?".gp-modal .gp-alert-danger":".gp-toast-warning .gp-toast-message";
   WebElement original=el(selector);
   until(()->all(notice).stream().noneMatch(WebElement::isDisplayed));
   click(".gp-modal .gp-modal-footer .btn-primary");
   expectMessage(notice,expected);
   check(original.isDisplayed(),"Biểu mẫu không còn hiển thị sau khi bị từ chối");
   observed("Biểu mẫu vẫn mở");
  });
 }
 static void forms()throws Exception{
  form("TC-PKG-03","UC-08 · Thiếu mã gói","packages","name","Gói thử Selenium","Mã gói và tên gói tập là bắt buộc.");
  form("TC-BOOK-05","UC-15 · Thiếu lớp và hội viên","bookings","formNotes","Selenium","Vui lòng chọn hội viên và lớp học.");
  form("TC-MEM-03","UC-05 · Thiếu email hội viên","members","fullName","Hội viên Selenium","Họ tên và Email là bắt buộc.");
  form("TC-ROOM-03","UC-13 · Thiếu mã phòng","rooms","name","Phòng Selenium","Mã phòng và tên phòng là bắt buộc.");
  form("TC-TRN-03","UC-13 · Thiếu mã huấn luyện viên","trainers","fullName","HLV Selenium","Mã HLV và họ tên là bắt buộc.");
  form("TC-SCH-03","UC-14 · Từ chối xếp lớp khi chưa chọn phòng","schedule","title","Lớp thử Selenium","Vui lòng điền đầy đủ tên lớp, phòng tập và thời gian.");
  form("TC-ACC-03","UC-03 · Thiếu họ tên tài khoản","accounts","email","test@gympro.example","Họ và tên không được để trống.");
  form("TC-EMP-03","UC-04 · Thiếu email nhân viên","staff","fullName","Nhân viên Selenium","Họ tên và Email là bắt buộc.");
  form("TC-PAY-02","UC-10 · Không tạo QR khi chưa chọn đăng ký","payments","qrMembershipId",null,"Vui lòng chọn đơn đăng ký gói cần thanh toán.");
  form("TC-MBS-03","UC-09 · Chưa chọn hội viên và gói","memberships","formNotes","Selenium","Vui lòng chọn hội viên và gói tập.");
 }
 // The unique suffix is required for every action that changes an existing row.
 static final String tag=UUID.randomUUID().toString().replace("-","").substring(0,10).toUpperCase(Locale.ROOT);
 static String step="";
 static void step(String name){step=name;if(details)System.out.println("  "+name);}
 static void newForm(String page){
  step("Mở biểu mẫu "+page);
  visible("/admin/"+page,".gp-page-header button.btn-primary");
  click(".gp-page-header button.btn-primary");el(".gp-modal");
 }
 static void field(String key,String value){input(".gp-modal [name="+key+"]",value);}
 static void choose(String key,String value){
  WebElement option=wait.until(x->all(".gp-modal select[name="+key+"] option").stream().filter(o->o.getText().contains(value)).findFirst().orElse(null));
  new Select(el(".gp-modal select[name="+key+"]")).selectByVisibleText(option.getText());
  pause();
 }
 static void submit(){
  click(".gp-modal-footer .btn-primary");
  until(()->all(".gp-modal").isEmpty());
 }
 static void search(String page,String token){
  check(token.contains(tag),"Chỉ thao tác trên dữ liệu của lần chạy hiện tại");
  // Reload, then re-query so the assertion does not rely on an optimistic DOM update.
  d.get(root+"/admin/"+page);url("/admin/"+page);
  until(()->!all("tbody tr, .gp-state-box:not(:has(.gp-spinner))").isEmpty());
  input(".gp-search-box input",token);click(".gp-toolbar button.btn-secondary");
 }
 static WebElement row(String page,String token,String expected){
  step("Tra cứu "+page+" / "+token+" / "+expected);
  search(page,token);
  return wait.until(x->{
   List<WebElement> rows=all("tbody tr");
   if(rows.size()!=1)return null;
   WebElement r=rows.get(0);
   String data=r.getText();
   if(!data.contains(token)||!data.contains(expected))return null;
   observed(page+" · "+expected);
   return r;
  });
 }
 static void action(WebElement row,String label){
  check(row.getText().contains(tag),"Sai bản ghi đích");
  step("Thao tác "+label);
  if(!row.findElements(By.cssSelector("button[popovertarget]")).isEmpty()){
   row.findElement(By.cssSelector("button[popovertarget]")).click();pause();
  }
  WebElement button=row.findElements(By.cssSelector("button")).stream()
   .filter(b->b.isDisplayed()&&b.getText().strip().equals(label)).findFirst()
   .orElseThrow(()->new AssertionError("Không thấy nút "+label));
  button.click();pause();
 }
 static void confirm(){
  el(".gp-confirm-modal");
  if(!all(".gp-confirm-modal textarea").isEmpty())input(".gp-confirm-modal textarea","Selenium "+tag);
  click(".gp-confirm-modal .gp-modal-footer .btn-danger");
  until(()->all(".gp-confirm-modal").isEmpty());
 }
 static void evidence(String id)throws IOException{
  check(all(".gp-modal, input[type=password], img[src^='data:image']").isEmpty(),"Màn hình có dữ liệu nhạy cảm");
  Files.write(out.resolve(id+".png"),d.getScreenshotAs(OutputType.BYTES));
  shots.add("["+id+"]("+id+".png)");
 }
 static void addCatalog(String page,String code,String name){
  newForm(page);field("code",code);field(page.equals("trainers")?"fullName":"name",name);
  if(page.equals("packages"))field("price","125000");
  if(page.equals("rooms"))field("capacity","25");
  step("Lưu "+code);submit();
 }
 static void removeCatalog(String page,String code){
  WebElement r=row(page,code,code);
  action(r,"Xóa");confirm();
  step("Xác minh đã xóa "+code);
  search(page,code);
  find(".gp-state-box h3","Chưa có");
  check(all("tbody tr").isEmpty(),"Bản ghi vẫn xuất hiện");observed("Không còn mã "+code+" sau khi xóa");
 }
 static void catalog(String page,String prefix,String state)throws Exception{
  String code=prefix.replace("-","")+tag, name="Demo "+code;
  addCatalog(page,code,name);
  try{
   WebElement created=row(page,code,name);evidence(prefix+"-create");
   action(created,"Sửa");field(page.equals("trainers")?"fullName":"name",name+" Edit");submit();
   WebElement edited=row(page,code,name+" Edit");evidence(prefix+"-edit");
   step("Đổi trạng thái "+code);
   edited.findElement(By.cssSelector("button.btn-secondary:nth-last-child(2)")).click();
   until(()->find("tbody tr",code).getText().contains(state));
   row(page,code,state);evidence(prefix+"-status");
  }finally{removeCatalog(page,code);}
 }
 static void schedule(boolean booking)throws Exception{
  String id=booking?"TC-BOOK-06":"TC-SCH-01",code=id+"R"+tag,title=id+"Yoga"+tag;
  addCatalog("rooms",code,"Studio "+code);
  boolean created=false;
  try{
   newForm("schedule");field("title",title);choose("roomId",code);field("capacity","8");
   step("Tạo lịch "+title);submit();created=true;
   WebElement added=row("schedule",title,code);evidence(id+"-create");
   if(booking){
    newForm("bookings");choose("formMemberId","DEMO-01");choose("formScheduleId",title);
    field("formNotes","E2E "+tag);step("Đặt hộ hội viên");submit();
    WebElement booked=row("bookings",title,"DEMO-01");
    check(booked.getText().contains("Đã đặt"),"Không thấy trạng thái đã đặt");evidence(id+"-book");
    action(booked,"Hủy");confirm();row("bookings",title,"Đã hủy");evidence(id+"-cancel-booking");
    row("schedule",title,"0/8");
   }else{
    action(added,"Sửa");field("title",title+" Edit");field("capacity","9");submit();
    WebElement edited=row("schedule",title,"0/9");
    check(edited.getText().contains(title+" Edit"),"Tên lớp chưa đổi");evidence(id+"-edit");
   }
  }finally{
   if(created){
    WebElement r=row("schedule",title,code);
    r.findElement(By.cssSelector("button.btn-danger")).click();confirm();
    row("schedule",title,"Đã hủy");evidence(id+"-cancel");
   }
   removeCatalog("rooms",code);
  }
 }
 static void newPerson(String page,String name){
  newForm(page);
  field("fullName",name);field("email",name.toLowerCase(Locale.ROOT)+"@gympro.example");
  field("password","Qw9!"+UUID.randomUUID());
  step("Tạo "+name);
  if(page.equals("members")){
   click(".gp-modal-footer .btn-primary");
   find(".gp-qr-member-name",name);
   click(".gp-modal-close");until(()->all(".gp-modal").isEmpty());
  }else submit();
 }
 static void lockPerson(String page,String name){
  WebElement target=row(page,name,name);
  if(page.equals("accounts")){
   target.findElement(By.cssSelector("button.btn-danger")).click();
   until(()->find("tbody tr",name).getText().contains("Đã khóa"));
   row(page,name,"Đã khóa");
   return;
  }
  boolean member=page.equals("members");
  if(member){
   target.findElement(By.cssSelector("button[popovertarget]")).click();
   click(".gp-member-menu:popover-open button.btn-danger");
  }else action(target,"Trạng thái");
  new Select(el(".gp-modal select[name=nextStatus]")).selectByValue(member?"INACTIVE":"TERMINATED");
  WebElement box=el(".gp-modal input[name=lockUserAccount]");if(!box.isSelected())box.click();
  step("Khóa tài khoản liên kết");submit();
  row(page,name,member?"Ngừng hoạt động":"Đã nghỉ việc");
 }
 static void person(String page,String id)throws Exception{
  String name=id+tag;
  newPerson(page,name);
  try{
   WebElement created=row(page,name,name);evidence(id+"-create");
   action(created,"Sửa");field("fullName",name+" Edit");submit();
   row(page,name,name+" Edit");evidence(id+"-edit");
  }finally{lockPerson(page,name);}
 }
 static void membership()throws Exception{
  String name="TC-MBS-01"+tag;
  newPerson("members",name);
  try{
   newForm("memberships");choose("formMemberId",name);choose("formPackageId","Standard Gym Fit");
   step("Đăng ký gói");submit();
   try{
    row("memberships",name,"Chờ thanh toán");evidence("TC-MBS-01-pending");
    newForm("payments");choose("qrMembershipId",name);
    step("Kiểm tra demo từ chối tạo QR thật");click(".gp-modal-footer .btn-primary");
    find(".gp-toast-error","Chưa cấu hình số tài khoản MB Bank");el(".gp-modal-close").click();
   }finally{
    WebElement r=row("memberships",name,"Chờ thanh toán");
    r.findElement(By.cssSelector("button.btn-danger")).click();confirm();
    row("memberships",name,"Đã hủy");evidence("TC-MBS-01-cancel");
   }
  }finally{lockPerson("members",name);}
 }
 static void sendDemoPrompt(String prompt){
  visible("/ai-coach","form input[type=text]");
  input("form input[type=text]",prompt);click("form button[type=submit]");
  find(".gp-msg-text",prompt);
  find(".gp-msg-bubble.is-error","AI Coach chưa được cấu hình GEMINI_API_KEY");
 }
 static void selfService()throws Exception{
  String name="TC-REG-04"+tag,user=name.toLowerCase(Locale.ROOT);
  String old="Qw9!"+UUID.randomUUID(),next="Rx8!"+UUID.randomUUID();
  step("Đăng ký hội viên");open("");go("/register");
  input("#regName",name);input("#regEmail",user+"@gympro.example");
  input("#regPhone","09"+String.format(Locale.ROOT,"%08d",Long.parseLong(tag,16)%100000000));
  input("#regPassword",old);click("button[type=submit]");url("/portal/dashboard");
  try{
   step("Cập nhật chỉ số");visible("/portal/profile","input[name=heightCm]");
   input("input[name=heightCm]","170");input("input[name=weightKg]","65");
   click("form.gp-card button[type=submit]");find(".gp-toast-success","Đã cập nhật hồ sơ");
   d.navigate().refresh();
   until(()->"170".equals(el("input[name=heightCm]").getDomProperty("value"))&&"65".equals(el("input[name=weightKg]").getDomProperty("value")));
   evidence("TC-REG-04-profile");
   step("Đổi mật khẩu và đăng nhập lại");find(".gp-tab","Đổi mật khẩu").click();
   input("input[name=currentPassword]",old);input("input[name=newPassword]",next);input("input[name=confirmPassword]",next);
   click(".gp-password-form button[type=submit]");find(".gp-toast-success","Đổi mật khẩu thành công");
   click(".gp-logout-btn");url("/login");login(user,next);url("/portal/dashboard");
   step("Làm mới mã QR");visible("/portal/my-qr",".gp-qr-card img");
   String src=el(".gp-qr-card img").getDomProperty("src");
   click(".gp-qr-actions button:first-child");
   until(()->!src.equals(el(".gp-qr-card img").getDomProperty("src")));
   step("Kiểm tra thông báo thiếu cấu hình Gemini");sendDemoPrompt(name);
   step("Xóa hội thoại thử");click(".gp-page-header button.btn-secondary");confirm();
   until(()->all(".gp-msg-text").stream().noneMatch(m->m.getText().contains(name))&&all(".gp-msg-bubble.is-error").isEmpty());
   observed("Không còn tin nhắn thử sau khi xóa");
   evidence("TC-REG-04-clear");
  }finally{
   String last=step;open("admin");lockPerson("members",name);step=last;
  }
 }
 static void crud()throws Exception{
  if(!flow)return;
  test("admin","TC-ROOM-01","UC-13 · Thêm, sửa, bảo trì và xóa phòng",()->catalog("rooms","TC-ROOM-01","Bảo trì"));
  test("admin","TC-TRN-01","UC-13 · Thêm, sửa, nghỉ phép và xóa HLV",()->catalog("trainers","TC-TRN-01","Nghỉ phép"));
  test("admin","TC-PKG-01","UC-08 · Thêm, sửa, ngừng bán và xóa gói",()->catalog("packages","TC-PKG-01","Ngừng bán"));
  test("admin","TC-SCH-01","UC-14 · Tạo, sửa tên, sức chứa và hủy lịch",()->schedule(false));
  test("admin","TC-EMP-01","UC-04 · Thêm, sửa hồ sơ và cho nhân viên nghỉ việc",()->person("staff","TC-EMP-01"));
  test("admin","TC-MEM-01","UC-05 · Thêm, sửa và ngừng hoạt động hội viên",()->person("members","TC-MEM-01"));
  test("admin","TC-ACC-01","UC-03 · Tạo, sửa và khóa tài khoản",()->person("accounts","TC-ACC-01"));
  test("admin","TC-MBS-01","UC-09/10 · Đăng ký gói, kiểm tra chặn QR thật và hủy đăng ký",GymE2E::membership);
  test("admin","TC-BOOK-06","UC-15 · Đặt hộ, hủy và xác nhận trả chỗ",()->schedule(true));
  test("admin","TC-REG-04","Đăng ký, sửa hồ sơ, đổi mật khẩu, làm mới QR, kiểm tra lỗi thiếu cấu hình Gemini và xóa hội thoại",GymE2E::selfService);
 }
 static void guard(String user,String id,String prefix,String challenge,String home)throws Exception{
  test(user,id,"Phân quyền · "+prefix+" bị chặn tại "+challenge,()->{
   for(String path:challenge.split(" ")){
    step("Kiểm tra "+path);
    d.get(root+path);url(home);observed(path+" → "+home);
    if(home.equals("/login"))el("#loginEmail");
    else {
     if(home.equals("/portal/dashboard"))text("DEMO-01");else el(".gp-dash");
     check(all("a[href='"+path+"']").isEmpty(),"Còn liên kết trái quyền "+path);
    }
   }
  });
 }
 static void viewport(String id,int width,String path,String control){
  try{
   // A desktop Chrome window can have a minimum outer width above 390 px.
   d.executeCdpCommand("Emulation.setDeviceMetricsOverride",Map.of("width",width,"height",850,"mobile",true,"deviceScaleFactor",1));
   d.get(root+path);url(path);el(control);
   evidence(id+"-screen-"+width);
   check((Boolean)d.executeScript("return window.innerWidth==="+width+" && document.documentElement.scrollWidth<=window.innerWidth+1 && [...document.querySelectorAll(arguments[0])].every(e=>{const r=e.getBoundingClientRect();return r.width>0&&r.left>=0&&r.right<=window.innerWidth+1})",control),"Tràn giao diện hoặc sai chiều rộng "+width);
   observed("Không tràn ngang ở "+width+" px");
  }catch(IOException e){throw new UncheckedIOException(e);}
  finally{d.executeCdpCommand("Emulation.clearDeviceMetricsOverride",Map.of());}
 }
 static void guestCases()throws Exception{
  guard("","TC-PERM-02","Khách","/portal/payment /portal/profile /portal/my-qr /ai-coach","/login");
  test("","TC-AUTH-02","Đăng nhập thiếu dữ liệu",()->{
   go("/login");click("button[type=submit]");expectMessage(".gp-alert-danger","Vui lòng nhập đầy đủ email và mật khẩu.");url("/login");
  });
  test("","TC-REG-02","Đăng ký thiếu dữ liệu",()->{
   go("/register");click("button[type=submit]");expectMessage(".gp-alert-danger","Vui lòng điền đầy đủ họ tên, email, số điện thoại và mật khẩu.");url("/register");
  });
  test("","TC-REG-03","Đăng ký từ chối mật khẩu 5 ký tự",()->{
   go("/register");input("#regName","Test "+tag);input("#regEmail","member01@gympro.example");
   input("#regPhone","0900000123");input("#regPassword","Ab123");click("button[type=submit]");
   expectMessage(".gp-alert-danger","Mật khẩu phải có ít nhất 6 ký tự.");url("/register");
  });
 }
 static void invalidPassword(String pass,String confirmation,String reason){
  visible("/portal/profile",".gp-tab");find(".gp-tab","Đổi mật khẩu").click();
  input("[name=currentPassword]",UUID.randomUUID().toString());
  input("[name=newPassword]",pass);input("[name=confirmPassword]",confirmation);
  click(".gp-password-form button[type=submit]");find(".gp-alert-danger",reason);
 }
 static void moreMember()throws Exception{
  guard("member01","TC-PERM-04","Hội viên","/admin/accounts /admin/staff /admin/dashboard","/portal/dashboard");
  guard("member01","TC-PERM-05","Hội viên","/admin/payments /admin/packages /admin/memberships /admin/members","/portal/dashboard");
  guard("member01","TC-PERM-06","Hội viên","/admin/rooms /admin/trainers /admin/schedule /admin/bookings /admin/qr-checkin","/portal/dashboard");
  test("member01","TC-PROF-03","Đổi mật khẩu ngắn hơn 6 ký tự",()->invalidPassword("Ab123","Ab123","ít nhất 6 ký tự"));
  test("member01","TC-PROF-04","Đổi mật khẩu với xác nhận khác nhau",()->invalidPassword("Ab1234","Ab1235","không khớp"));
  test("member01","TC-PROF-05","Hồ sơ ở chiều rộng 390 px không tràn trang",()->viewport("TC-PROF-05",390,"/portal/profile","input[name=fullName],form.gp-card button[type=submit]"));
  test("member01","TC-BOOK-04","Đặt lịch ở chiều rộng 768 px không tràn trang",()->viewport("TC-BOOK-04",768,"/portal/booking",".gp-page-header"));
 }
 record Revenue(long amount,long transactions){}
 static Map<YearMonth,Revenue> breakdown(int months){
  find(".gp-tab",months+" tháng").click();find(".gp-tab.active",months+" tháng");
  text("Biểu đồ doanh thu "+months+" tháng gần nhất");el(".gp-bar-fill");
  Map<YearMonth,Revenue> bars=new TreeMap<>();
  for(WebElement bar:all(".gp-bar-col")){
   String label=bar.findElement(By.cssSelector(".gp-bar-label")).getText();
   YearMonth key=YearMonth.parse(label,DateTimeFormatter.ofPattern("M/uuuu"));
   String[] values=bar.findElement(By.cssSelector(".gp-bar-fill")).getDomAttribute("title").split("[(]");
   check(bars.put(key,new Revenue(digits(values[0]),digits(values[1])))==null,"Tháng trùng "+label);
  }
  return bars;
 }
 static void revenue(int months){
  go("/admin/reports");
  // SQL groups only months with payments. Demo payments are all within one year.
  Map<YearMonth,Revenue> bars=breakdown(12);
  long sum=bars.values().stream().mapToLong(Revenue::amount).sum();
  long count=bars.values().stream().mapToLong(Revenue::transactions).sum();
  check(digits(el(".gp-kpi-value").getText())==sum,"Tổng doanh thu mẫu khác tổng từng tháng");
  check(digits(el(".gp-kpi-meta").getText())==count,"Số giao dịch mẫu khác tổng từng tháng");
  YearMonth current=YearMonth.now(ZoneId.of("Asia/Ho_Chi_Minh"));
  bars.keySet().removeIf(m->m.isBefore(current.minusMonths(months-1))||m.isAfter(current));
  check(bars.equals(breakdown(months)),"Sai các tháng hoặc số liệu trong kỳ "+months+" tháng");
  check(digits(all(".gp-kpi-value").get(1).getText())==bars.getOrDefault(current,new Revenue(0,0)).amount(),"Sai doanh thu tháng này");
  check(digits(all(".gp-kpi-meta").get(1).getText())==bars.getOrDefault(current.minusMonths(1),new Revenue(0,0)).amount(),"Sai doanh thu tháng trước");
   observed("Đã đối chiếu kỳ "+months+" tháng với 12 tháng mẫu ("+sum+" đồng, "+count+" giao dịch)");
 }
 static long digits(String value){return Long.parseLong(value.replaceAll("[^0-9]",""));}
 static void extraRead()throws Exception{
  guard("staff","TC-PERM-08","Nhân viên","/admin/staff /admin/reports","/admin/dashboard");
  guard("staff","TC-PERM-09","Nhân viên","/portal/dashboard /portal/booking /portal/history /portal/workout-history /portal/profile /portal/my-qr /portal/payment","/admin/dashboard");
  guard("admin","TC-PERM-10","Quản trị viên","/portal/workout-history","/admin/dashboard");
  for(int n:List.of(3,6,12))test("admin",n==3?"TC-RPT-02":n==6?"TC-RPT-03":"TC-RPT-04","Đối chiếu tổng doanh thu và số giao dịch với biểu đồ "+n+" tháng",()->revenue(n));
  test("admin","TC-PAY-03","Từ chối hoàn tiền thiếu lý do",()->{
   go("/admin/payments");find("tbody button","Hoàn tiền").click();
   check(el("[name=refundReason]").getDomProperty("value").isBlank(),"Lý do đã có dữ liệu");
   click(".gp-modal-footer button.btn-danger");expectMessage(".gp-toast-warning .gp-toast-message","Nhập số tiền hoàn và lý do.");
   el("[name=refundReason]");click(".gp-modal-close");
  });
 }
 static void rejected(String reason){
  step("Mong đợi từ chối · "+reason);
  click(".gp-modal-footer .btn-primary");
  find(".gp-toast-error,.gp-modal .gp-alert-danger",reason);
  click(".gp-modal-close");until(()->all(".gp-modal").isEmpty());
 }
 static void invalidCatalog(String id,String page,String name,String value,String reason){
  String code=id.replace("-","")+tag;
  newForm(page);field("code",code);field("name",code);field(name,value);
  rejected(reason);search(page,code);find(".gp-state-box h3","Chưa có");
 }
 static void duplicateCode(String page,String id,String expected){
  String code=id.replace("-","")+tag;
  addCatalog(page,code,code);
  try{
   newForm(page);field("code",code);field(page.equals("trainers")?"fullName":"name",code+" Second");
   rejected(expected);check(!row(page,code,code).getText().contains("Second"),"Đã ghi đè bản gốc");
  }finally{removeCatalog(page,code);}
 }
 static void fillClass(String title,String room,String coach,int capacity){
  newForm("schedule");field("title",title);choose("roomId",room);
  if(coach!=null)choose("trainerId",coach);
  field("capacity",Integer.toString(capacity));
 }
 static void cancelClass(String title){
  WebElement r=row("schedule",title,title);r.findElement(By.cssSelector("button.btn-danger")).click();
  confirm();row("schedule",title,"Đã hủy");
 }
 static void fillBooking(String title,String member){
  newForm("bookings");choose("formMemberId",member);choose("formScheduleId",title);field("formNotes",tag);
 }
 // All fixtures use dedicated rooms. The demo member retains an audit trail.
 static void classCase(String id)throws Exception{
  String room=id+"R"+tag,title=id+"Yoga"+tag,second=id+"S"+tag,coach=id.replace("-","")+"T"+tag;
  boolean trainer=id.equals("TC-SCH-05")||id.equals("TC-TRN-05"),extra=id.equals("TC-SCH-05")||id.equals("TC-BOOK-11");
  boolean created=false,other=false,createdRoom=false,createdCoach=false;
  addCatalog("rooms",room,room);
  try{
   if(extra){addCatalog("rooms",second,second);createdRoom=true;}
   if(trainer){addCatalog("trainers",coach,coach);createdCoach=true;}
   int capacity=id.equals("TC-SCH-06")?26:id.equals("TC-BOOK-12")?1:8;
   fillClass(title,room,trainer?coach:null,capacity);
   if(id.equals("TC-SCH-06")){rejected("vượt quá sức chứa phòng");return;}
   submit();created=true;row("schedule",title,"0/"+capacity);
   switch(id){
    case "TC-SCH-04","TC-SCH-05" -> {
     fillClass("Alt"+id+tag,trainer?second:room,trainer?coach:null,8);
     rejected(trainer?"Huấn luyện viên đã có lịch dạy khác":"Phòng tập đã có lịch khác");
     row("schedule",title,"0/8");
    }
    case "TC-ROOM-05" -> {
     action(row("rooms",room,room),"Xóa");click(".gp-confirm-modal .gp-modal-footer .btn-danger");
     find(".gp-toast-error","Không thể xóa phòng tập đang có lịch");row("rooms",room,room);
    }
    case "TC-TRN-05" -> {
     action(row("trainers",coach,coach),"Xóa");click(".gp-confirm-modal .gp-modal-footer .btn-danger");
     find(".gp-toast-error","Không thể xóa huấn luyện viên đang có lịch");row("trainers",coach,coach);
    }
    case "TC-BOOK-07" -> {
     fillBooking(title,"DEMO-20");rejected("chưa có gói tập");row("schedule",title,"0/8");
    }
    default -> {
     fillBooking(title,"DEMO-01");submit();
     WebElement r=row("bookings",title,"Đã đặt");
     switch(id){
      case "TC-BOOK-08" -> {fillBooking(title,"DEMO-01");rejected("đã đặt lịch tập này rồi");row("schedule",title,"1/8");}
      case "TC-BOOK-12" -> {fillBooking(title,"DEMO-02");rejected("Lịch tập đã hết chỗ");row("schedule",title,"1/1");}
      case "TC-BOOK-09","TC-BOOK-10" -> {
       boolean present=id.equals("TC-BOOK-09");action(r,present?"Đã tham gia":"Vắng");
       String status=present?"Hoàn thành":"Vắng mặt";
       find("tbody tr",status);WebElement done=row("bookings",title,status);
       check(done.findElements(By.cssSelector("button.btn-danger")).isEmpty(),"Vẫn có thể hủy sau điểm danh");
      }
      case "TC-BOOK-11" -> {
       fillClass("Alt"+id+tag,second,null,8);submit();other=true;
       fillBooking("Alt"+id+tag,"DEMO-01");rejected("lịch tập khác trùng khung giờ");
       row("schedule","Alt"+id+tag,"0/8");
      }
      case "TC-SCH-07" -> {cancelClass(title);created=false;row("bookings",title,"Đã hủy");row("schedule",title,"0/8");}
      default -> throw new AssertionError("Mã ca không hợp lệ");
     }
    }
   }
  }finally{
   String last=step;
   if(other)cancelClass("Alt"+id+tag);
   if(created)cancelClass(title);
   if(createdCoach)removeCatalog("trainers",coach);
   if(createdRoom)removeCatalog("rooms",second);
   removeCatalog("rooms",room);step=last;
  }
 }
 static void peopleCase(String id)throws Exception{
  String name=id+tag,page=switch(id){case "TC-ACC-04"->"accounts";case "TC-EMP-04"->"staff";default->"members";};
  newPerson(page,name);
  try{
   if(page.equals("accounts")){
    WebElement current=row(page,name,"EMPLOYEE");action(current,"Sửa");
    new Select(el("[name=role]")).selectByValue("MEMBER");submit();
    row(page,name,"MEMBER");lockPerson(page,name);
    action(row(page,name,"Đã khóa"),"Mở khóa");find(".gp-toast-success","");row(page,name,"Hoạt động");
   }else if(page.equals("staff")){
    action(row(page,name,name),"Trạng thái");new Select(el("[name=nextStatus]")).selectByValue("ON_LEAVE");submit();
    action(row(page,name,"Nghỉ phép"),"Trạng thái");new Select(el("[name=nextStatus]")).selectByValue("ACTIVE");submit();
    row(page,name,"Đang làm");
   }else if(id.equals("TC-MEM-04")){
    lockPerson(page,name);action(row(page,name,"Ngừng hoạt động"),"Kích hoạt");
    new Select(el("[name=nextStatus]")).selectByValue("ACTIVE");submit();row(page,name,"Hoạt động");
   }else{
    newForm("memberships");choose("formMemberId",name);choose("formPackageId","Standard Gym Fit");submit();
    try{
     newForm("memberships");choose("formMemberId",name);choose("formPackageId","Standard Gym Fit");
     rejected("đang có một đăng ký gói tập chờ thanh toán");row("memberships",name,"Chờ thanh toán");
    }finally{
     row("memberships",name,"Chờ thanh toán").findElement(By.cssSelector("button.btn-danger")).click();
     confirm();row("memberships",name,"Đã hủy");
    }
   }
   evidence(id+"-result");
  }finally{String last=step;lockPerson(page,name);step=last;}
 }
 static void renewalList(String status){
  d.get(root+"/admin/memberships");url("/admin/memberships");
  el(".gp-search-box input");input(".gp-search-box input","DEMO-20");
  new Select(el(".gp-toolbar select")).selectByValue(status);
  until(()->!all("tbody tr,.gp-state-box:not(:has(.gp-spinner)) h3").isEmpty());
 }
 static void renewal()throws Exception{
  step("Kiểm tra dữ liệu DEMO-20 trước gia hạn");
  renewalList("PENDING");
  if(!all("tbody tr").isEmpty())throw new Missing("DEMO-20 đã có đơn chờ. Giữ nguyên dữ liệu.");
  find(".gp-state-box h3","Chưa có");
  renewalList("EXPIRED");
  WebElement source=find("tbody tr","DEMO-20");
  check(source.getText().contains("member20@gympro.example")&&source.getText().contains("Hết hạn"),"Sai hội viên mẫu");
  String pkg=source.findElements(By.cssSelector(".gp-cell-title")).get(1).getText();
  source.findElement(By.cssSelector("button.btn-secondary")).click();
  find(".gp-modal","DEMO-20");field("formNotes","Selenium "+tag);step("Gia hạn DEMO-20");submit();
  renewalList("PENDING");
  WebElement pending=find("tbody tr","DEMO-20");
  check(all("tbody tr").size()==1&&pending.getText().contains(pkg)&&pending.getText().contains("Chờ thanh toán"),"Sai đơn gia hạn");
  try{evidence("TC-MBS-05-pending");}
  finally{
   pending.findElement(By.cssSelector("button.btn-danger")).click();confirm();
   find(".gp-toast-success","");renewalList("PENDING");find(".gp-state-box h3","Chưa có");
  }
  renewalList("EXPIRED");find("tbody tr","DEMO-20");
 }
 static void extraFlows()throws Exception{
  if(!flow)return;
  test("admin","TC-ROOM-04","Từ chối trùng mã phòng",()->duplicateCode("rooms","TC-ROOM-04","Mã phòng tập đã tồn tại"));
  test("admin","TC-TRN-04","Từ chối trùng mã HLV",()->duplicateCode("trainers","TC-TRN-04","Mã huấn luyện viên đã tồn tại"));
  test("admin","TC-PKG-04","Từ chối trùng mã gói",()->duplicateCode("packages","TC-PKG-04","Mã gói tập đã tồn tại"));
  test("admin","TC-PKG-05","Từ chối giá gốc thấp hơn giá bán",()->invalidCatalog("TC-PKG-05","packages","originalPrice","1","Giá gốc không được nhỏ hơn giá bán"));
  test("admin","TC-SCH-04","Trùng phòng cùng giờ",()->classCase("TC-SCH-04"));
  test("admin","TC-SCH-05","Trùng HLV giữa hai phòng",()->classCase("TC-SCH-05"));
  test("admin","TC-SCH-06","Lớp vượt sức chứa phòng",()->classCase("TC-SCH-06"));
  test("admin","TC-ROOM-05","Chặn xóa phòng có lịch",()->classCase("TC-ROOM-05"));
  test("admin","TC-BOOK-07","Từ chối đặt hộ khi hết hạn",()->classCase("TC-BOOK-07"));
  test("admin","TC-BOOK-08","Từ chối đặt hai lần, giữ 1 chỗ",()->classCase("TC-BOOK-08"));
  test("admin","TC-BOOK-09","Điểm danh đã tham gia",()->classCase("TC-BOOK-09"));
  test("admin","TC-BOOK-10","Điểm danh vắng mặt",()->classCase("TC-BOOK-10"));
  test("admin","TC-BOOK-11","Từ chối đặt hai lớp trùng giờ",()->classCase("TC-BOOK-11"));
  test("admin","TC-SCH-07","Hủy lớp đồng thời hủy lượt đặt",()->classCase("TC-SCH-07"));
  test("admin","TC-ACC-04","Đổi vai trò, khóa và mở khóa tài khoản",()->peopleCase("TC-ACC-04"));
  test("admin","TC-EMP-04","Nhân viên nghỉ phép rồi trở lại",()->peopleCase("TC-EMP-04"));
  test("admin","TC-MEM-04","Kích hoạt lại hồ sơ hội viên",()->peopleCase("TC-MEM-04"));
  test("admin","TC-MBS-04","Chặn đơn đăng ký gói chờ thanh toán thứ hai",()->peopleCase("TC-MBS-04"));
  test("admin","TC-MBS-05","Gia hạn gói hết hạn của DEMO-20, hủy đơn chờ và giữ gói cũ",GymE2E::renewal);
  test("admin","TC-ROOM-06","Từ chối sức chứa phòng bằng 0",()->invalidCatalog("TC-ROOM-06","rooms","capacity","0","Sức chứa phải lớn hơn 0"));
  test("admin","TC-TRN-05","Chặn xóa HLV có lịch sắp diễn ra",()->classCase("TC-TRN-05"));
  test("admin","TC-BOOK-12","Chặn đặt hộ vượt chỗ cuối cùng",()->classCase("TC-BOOK-12"));
  test("admin","TC-ACC-05","Chặn tạo tài khoản trùng email hội viên mẫu",()->{
   newForm("accounts");field("fullName","TC-ACC-05"+tag);field("email","member01@gympro.example");
   field("password",UUID.randomUUID().toString());rejected("Email này đã tồn tại");
  });
  test("admin","TC-MBS-06","Hội viên tự đăng ký gói và quản trị viên hủy đơn thử",()->{
   String name="TC-MBS-06"+tag,user=name.toLowerCase(Locale.ROOT),pwd="Qw9!"+UUID.randomUUID();
   newForm("members");field("fullName",name);field("email",user+"@gympro.example");field("password",pwd);
   click(".gp-modal-footer .btn-primary");find(".gp-qr-member-name",name);click(".gp-modal-close");
   boolean ordered=false;
   try{
    open("");login(user,pwd);url("/portal/dashboard");visible("/portal/payment",".gp-pkg-card");
    find(".gp-pkg-card","Standard Gym Fit").findElement(By.cssSelector("button.btn-primary")).click();
    find(".gp-toast-error","Chưa cấu hình số tài khoản MB Bank");ordered=true;
    d.navigate().refresh();find(".gp-alert-warning","Standard Gym Fit");evidence("TC-MBS-06-member");
   }finally{
    open("admin");
    try{
     if(ordered){
      row("memberships",name,"Chờ thanh toán").findElement(By.cssSelector("button.btn-danger")).click();
      confirm();row("memberships",name,"Đã hủy");
     }
    }finally{lockPerson("members",name);}
   }
  });
 }
 @DataProvider(name="scenarios",parallel=false)
 public Object[][] selectedScenarios()throws Exception{
   test("","TC-PERM-01","UC-02 · Khách mở trang quản trị phải về đăng nhập",()->{
    go("/admin/dashboard");el("#loginEmail");url("/login");
   });
   test("","TC-AUTH-01","UC-02 · Từ chối mật khẩu sai",()->{
    login("member01",UUID.randomUUID().toString());expectMessage(".gp-alert-danger","Email hoặc mật khẩu không chính xác");url("/login");
   });
   test("","TC-REG-01","UC-01 · Từ chối đăng ký trùng email mẫu",()->{
    go("/register");input("#regName","GymPro Selenium");input("#regEmail","member01@gympro.example");input("#regPhone","0900000123");
    input("#regPassword",UUID.randomUUID().toString());click("button[type=submit]");expectMessage(".gp-alert-danger","Email này đã được đăng ký");url("/register");
   });
   guestCases();member();moreMember();staff();admin();extraRead();forms();crud();extraFlows();
   List<String> order=selected.isBlank()?List.copyOf(scenarios.keySet()):List.of(selected.split(","));
   planned=order.size();
   check(planned>0&&new HashSet<>(order).size()==planned,"Kế hoạch rỗng hoặc trùng mã ca");
   for(String id:order)check(scenarios.containsKey(id),"Ca không có trong bộ thử: "+id);
   return order.stream().map(id->new Object[]{id,scenarios.get(id).title()}).toArray(Object[][]::new);
 }
 @AfterClass(alwaysRun=true)
 public void closeBrowser(){
  if(d!=null)d.quit();
 }
 public static void main(String[] args)throws Exception{
  init();flow=Arrays.asList(args).contains("--flows");Files.createDirectories(out);
  TestNG suite=new TestNG();
  suite.setTestClasses(new Class<?>[]{GymE2E.class});
  suite.setDefaultSuiteName("GymPro");
  suite.setDefaultTestName(plan);
  suite.setOutputDirectory(out.resolve("testng").toString());
  suite.run();
  System.out.printf("Đã chạy %d/%d · %d PASS · %d FAIL · %d BLOCKED · %d chưa chạy%n",lines.size(),planned,pass,fail,blocked,planned-lines.size());
  problems.forEach(System.out::println);
  System.out.println(out.toAbsolutePath());
  System.out.println("Báo cáo TestNG: "+out.resolve("testng/index.html").toAbsolutePath());
  if(suite.getStatus()!=0||planned==0||pass!=planned)System.exit(1);
 }
}
