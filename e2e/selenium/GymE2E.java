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
 static final String root="http://localhost:4200";
 static Properties props=new Properties();
 static final boolean headless=Boolean.getBoolean("gym.headless");
 static final int delay=Integer.getInteger("gym.delay",0);
 static final String plan=System.getProperty("gym.plan","Direct");
 static final String selected=System.getProperty("gym.cases","");
 static final String STANDARD_PLAN="Standard 90 ngày";
 static final String PREMIUM_PLAN="Premium 180 ngày";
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
    if(link.isDisplayed()){
     if(String.valueOf(link.getDomAttribute("class")).contains("gp-header-user"))until(()->all(".gp-toast-item").isEmpty());
     link.click();url(path);pause();return;
    }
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
  opt.addArguments("--incognito","--lang=vi","--disable-background-networking");
  if(headless)opt.addArguments("--headless=new","--window-size=1440,1050");
  else opt.addArguments("--start-maximized");
  opt.setExperimentalOption("prefs",Map.of("credentials_enable_service",false,"profile.password_manager_enabled",false));
  d=new ChromeDriver(opt);wait=new WebDriverWait(d,Duration.ofSeconds(7));wait.pollingEvery(Duration.ofMillis(150));wait.ignoring(StaleElementReferenceException.class);
  browser=d.getCapabilities().getBrowserVersion();
  go("/login");
  el("#loginEmail");
  if(!user.isBlank()){
   String role=switch(user){case "admin"->"ADMIN";case "staff"->"EMPLOYEE";case "trainer"->"TRAINER";default->"MEMBER";};
   login(user,props.getProperty("E2E_"+role+"_PASSWORD"));
   wait.until(x->x.getCurrentUrl().contains("/dashboard"));
   pause();
  }
  session=user;
 }
 static void prepare(String id){
  if(id.equals("TC-QR-04")&&expired==null){open(expiredUser);expired=expiredQr();}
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
   case "TC-AI-01","TC-REG-04"->"Gemini tắt";
   case "TC-MBS-01","TC-MBS-06"->"Đơn chờ thanh toán";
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
  try(var r=Files.newBufferedReader(Path.of("e2e/selenium/.env.e2e"))){props.load(r);}
  System.out.println("Selenium · Dữ liệu riêng, không chuyển tiền.");
 }

 static final Path out=Path.of("e2e","selenium","target","run-"+LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));
 static final List<String> lines=new ArrayList<>();
 static final List<String> shots=new ArrayList<>();
 static int pass,fail,blocked;
 static boolean flow;
 static String browser="";
 static byte[] active,expired;
 static final String expiredCode="DEMO-19";
 static final String expiredUser="staff";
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
  String head="# GymPro – Selenium WebDriver + TestNG\n\n"+out.getFileName()+" · Chrome "+browser+" · Java "+System.getProperty("java.version")+" · Selenium 4200 · "+plan+" · Đã chạy "+lines.size()+"/"+planned+"\n\n"+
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
  check(!body().contains("GYM_QR:"),"Hiển thị chuỗi QR trên thẻ");
  return readPng(code,".gp-qr-card img");
 }
 static byte[] expiredQr(){
  filterList("members",expiredCode);
  find("tbody tr",expiredCode).findElement(By.cssSelector("button.btn-primary")).click();
  find(".gp-qr-member-code",expiredCode);
  byte[] png=readPng(expiredCode,".gp-qr-frame img");
  click(".gp-modal-close");
  return png;
 }
 static byte[] readPng(String code,String selector){
  String src=el(selector).getDomAttribute("src");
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
   go("/portal/payment");text("Gói đang hiệu lực");find(".gp-card-pad","Standard Gym Fit");
   check(all(".gp-pkg-card").isEmpty(),"Bảng giá phải thu gọn khi đã có gói");
   click(".catalog-toggle");text("Bảng giá");
   WebElement self=find(".gp-pkg-card","Tự tập 30 ngày");
   check(self.findElements(By.cssSelector("a[href*='/portal/booking']")).isEmpty(),"Gói tự tập không được đặt lớp hoặc PT");
   WebElement standard=find(".gp-pkg-card",STANDARD_PLAN);
   check(standard.findElements(By.cssSelector("a[href*='type=group'][href*='tier=STANDARD']")).size()==1
     && standard.findElements(By.cssSelector("a[href*='type=pt']")).isEmpty(),"Standard chỉ được xem lớp nhóm");
   WebElement standalone=find(".gp-pkg-card","PT 1-1 · 5 buổi");
   check(standalone.findElements(By.cssSelector("a[href*='type=pt'][href*='tier=PT_ONLY']")).size()==1
     && standalone.findElements(By.cssSelector("a[href*='type=group']")).isEmpty(),"Sai quyền đặt lịch của gói PT riêng");
   WebElement premium=find(".gp-pkg-card",PREMIUM_PLAN);
   check(premium.findElements(By.cssSelector("a[href*='tier=PREMIUM']")).size()==2
     && premium.findElements(By.cssSelector("a[href*='type=group'][href*='tier=PREMIUM']")).size()==1,"Thiếu bộ lọc lớp nhóm hoặc PT của Premium");
   check(all(".gp-pkg-card").stream().map(WebElement::getText).noneMatch(name->name.contains("Standard Gym Fit")
     || name.contains("VIP Silver Pass")),"Gói cũ vẫn xuất hiện trong bảng giá bán mới");
   premium.findElement(By.cssSelector("a[href*='type=pt'][href*='tier=PREMIUM']")).click();
   find(".gp-alert-info","VIP");
   until(()->all(".gp-spinner").isEmpty());
   check(all(".gp-class-card button").isEmpty(),"Lịch xem trước cho phép đặt bằng gói khác");
   click(".gp-alert-info a[href*='packageId=']");
   find(".gp-pkg-card",PREMIUM_PLAN);
   check(all(".gp-pkg-card").size()==1,"Quay lại sai gói tập từ lịch PT");
  });
  test("member01","TC-BOOK-02","UC-15 · Lớp đầy chỉ cho chờ, lớp còn chỗ cho đặt",()->{
   visible("/portal/booking",".gp-class-card");
   var full=wait.until(x->all(".gp-class-card").stream().filter(card->card.getText().contains("Đã hết chỗ")
       &&!card.findElements(By.cssSelector("button.btn-secondary:enabled")).isEmpty()).findFirst().orElse(null));
   check(full.findElements(By.cssSelector("button.btn-primary:enabled")).isEmpty(),"Lớp đầy vẫn cho đặt chỗ");
   var action=full.findElement(By.cssSelector("button.btn-secondary")).getText();
   check(action.equals("Báo tôi khi có chỗ")||action.equals("Rời danh sách chờ"),"Sai thao tác danh sách chờ");
   find(".gp-class-card button.btn-primary:enabled","Đặt chỗ");
   observed("Lớp đầy chỉ cho vào hoặc rời danh sách chờ, có lớp khác cho đặt");
  });
  test("member01","TC-LANG-01","UC-18 · Chuyển VI → EN → VI, giữ nguyên lớp đầu tiên",()->{
   visible("/portal/booking",".gp-class-title");String first=el(".gp-class-title").getText(),title=el(".gp-page-title").getText();
   find(".gp-lang-switcher button","EN").click();until(()->!el(".gp-page-title").getText().equals(title));
   check(first.equals(el(".gp-class-title").getText()),"Lớp bị thay đổi");
   find(".gp-lang-switcher button","VI").click();until(()->el(".gp-page-title").getText().equals(title));
   observed("Tiêu đề đã trở về tiếng Việt, lớp đầu không đổi");
  });
  test("member01","TC-BOOK-03","UC-15 · Mở xác nhận rồi đóng, giữ nguyên số chỗ",()->{
   visible("/portal/booking",".gp-class-card button.btn-primary:enabled");String prev=el(".gp-class-grid").getText();
   find(".gp-class-card button.btn-primary:enabled","Đặt chỗ").click();el(".gp-modal textarea");
   find(".gp-confirm-summary","Thời điểm đặt");find(".gp-confirm-summary","Ca tập");
   click(".gp-modal-footer .btn-secondary");until(()->all(".gp-modal").isEmpty());
   check(prev.equals(el(".gp-class-grid").getText()),"Số chỗ hoặc lớp đã đổi");
   observed("Đóng hộp thoại, số chỗ không đổi");
  });
  test("member01","TC-QR-05","UC-16 · Lịch sử tập hiển thị lượt đã ra về",()->{
   visible("/portal/workout-history","tbody tr");find("tbody tr","Đã ra về");
  });
  test("member01","TC-AI-01","UC-17 · Tra cứu lịch lớp và nguồn khi Gemini tắt",()->{
   sendCoachPrompt("Lịch lớp ngày mai? "+tag,"Yoga buổi sáng","Lịch lớp");
  });
  if(flow)test("member01","TC-BOOK-01","UC-15 · Đặt lớp Yoga và hủy chính lượt vừa tạo",GymE2E::book);
  test("member01","TC-QR-02","UC-06 · Thẻ DEMO-01 có ảnh PNG",()->active=qr("DEMO-01"));
  test("member01","TC-AUTH-04","UC-02 · Đăng xuất rồi truy cập lại hồ sơ phải về đăng nhập",()->{
   go("/portal/dashboard");click(".gp-logout-btn");url("/login");go("/portal/profile");url("/login");el("#loginEmail");
  });
  test(expiredUser,"TC-QR-03","UC-06 · Thẻ "+expiredCode+" có ảnh PNG",()->expired=expiredQr());
 }

 static void book(){
  go("/portal/history");text("Đã hủy");
  until(()->all(".gp-spinner").isEmpty());
  Set<String> old=new HashSet<>();
   for(WebElement row:all("tbody tr"))old.add(row.findElement(By.cssSelector("td .mono")).getText());
  visible("/portal/booking",".gp-class-card");
  String day=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusDays(1).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
  WebElement card=all(".gp-class-card").stream().filter(e->e.getText().contains("Yoga buổi sáng")
      &&e.getText().contains(day)&&!e.findElements(By.cssSelector("button.btn-primary:enabled")).isEmpty())
      .findFirst().orElseThrow(()->new Missing("Cần lớp Yoga ngày mai còn chỗ"));
  card.findElement(By.cssSelector("button.btn-primary:enabled")).click();
  input("textarea[name=bookingNotes]","Selenium");click(".gp-modal-footer .btn-primary");
  el(".gp-toast-success");go("/portal/history");
  String date=day.replaceAll("(^|/)0","$1");
   WebElement row=wait.until(x->all("tbody tr").stream().filter(e->e.getText().contains("Yoga buổi sáng")&&(e.getText().contains(day)||e.getText().contains(date))&&!old.contains(e.findElement(By.cssSelector("td .mono")).getText())&&!e.findElements(By.cssSelector("button")).isEmpty()).findFirst().orElse(null));
   String code=row.findElement(By.cssSelector("td .mono")).getText();
  check(!code.isBlank(),"Thiếu mã đặt chỗ");
   check(row.getText().contains("Đặt lúc")&&row.getText().contains("Gói khi đặt"),"Thiếu giờ hoặc gói khi đặt");
  until(()->{
   find("tbody tr",code).findElement(By.cssSelector("button")).click();return true;
  });
  find(".gp-confirm-modal button","Xác nhận hủy").click();el(".gp-toast-success");
  go("/portal/history");until(()->find("tbody tr",code).getText().contains("Đã hủy"));
   observed("Lượt đặt mới đã hủy");
 }
 static void staff()throws Exception{
  test("staff","TC-PERM-07","UC-03 · Nhân viên bị chuyển hướng khỏi trang tài khoản",()->{
   go("/admin/accounts");url("/admin/dashboard");el(".gp-dash");
   check(all("a[href='/admin/accounts']").isEmpty(),"Còn liên kết tài khoản");
   click(".gp-header-user[href='/admin/profile']");url("/admin/profile");el("input[name=currentPassword]");
   check(all("table").isEmpty(),"Nhân viên nhìn thấy danh sách tài khoản");
   visible("/admin/payments","tbody td.mono");
   check(all("tbody button").stream().allMatch(b->Set.of("Xem QR","Hủy GD").contains(b.getText().strip())),
     "Nhân viên có thao tác ngoài xem QR và hủy giao dịch chờ");
  });
  test("staff","TC-MEM-02","UC-05 · Tìm DEMO-01 theo mã và DEMO-13 theo tên tiếng Việt",()->{
   visible("/admin/members","tbody tr");el(".gp-search-box input").sendKeys("DEMO-01",Keys.ENTER);
   until(()->all("tbody tr").size()==1&&el("tbody tr").getText().contains("DEMO-01"));
   input(".gp-search-box input","phan gia bảo");el(".gp-search-box input").sendKeys(Keys.ENTER);
   until(()->all("tbody tr").size()==1&&el("tbody tr").getText().contains("DEMO-13"));
   check(el("tbody tr").getText().contains("Phan Gia Bảo"),"Sai hồ sơ hội viên khi tìm theo tên");
   observed("Tìm đúng DEMO-01 theo mã và DEMO-13 theo tên Phan Gia Bảo");
  });
  test("staff","TC-ROOM-02","UC-13 · Tra cứu phòng Studio Group-X",()->{go("/admin/rooms");find("tbody tr","Studio Group-X");});
  test("staff","TC-TRN-02","UC-13 · Tra cứu huấn luyện viên của lớp Yoga",()->{go("/admin/trainers");find("tbody tr","Đặng Diệu Hương");});
  test("staff","TC-SCH-02","UC-14 · Lịch lớp có tên lớp và phòng được xếp",()->{
   visible("/admin/schedule","tbody tr");
   input(".gp-search-box input","Yoga buổi sáng");click(".gp-toolbar button.btn-secondary");
   check(find("tbody tr","Yoga buổi sáng").getText().contains("Studio Group-X"),"Thiếu phòng");
  });
  if(!flow)return;
  test("staff","TC-QR-04","UC-16 · Quét PNG "+expiredCode+" hết hạn phải bị từ chối",()->{
   scan(expired);WebElement banner=find(".result-denied",expiredCode);check(banner.getText().contains("hết hạn"),"Sai lý do từ chối");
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
    checkOutVisit("DEMO-01");
   }
  });
 }
 static void checkOutVisit(String code){
  go("/admin/qr-checkin");
  String arrival=wait.until(ExpectedConditions.refreshed(driver->{
   for(WebElement row:all("tbody tr")){
    if(!row.getText().contains(code))continue;
    var actions=row.findElements(By.cssSelector("button"));
    if(actions.isEmpty())continue;
    String timestamp=row.findElement(By.cssSelector("td.tabular-nums > div")).getText();
    if(timestamp.isBlank())return null;
    actions.getFirst().click();
    return timestamp;
   }
   return null;
  }));
  el(".gp-toast-success");
  // Verify this visit after a fresh load, not an older checkout for the same member.
  go("/admin/qr-checkin");
  wait.until(ExpectedConditions.refreshed(driver->all("tbody tr").stream().anyMatch(r->r.getText().contains(code)
    &&r.getText().contains("Đã ra về")&&r.findElement(By.cssSelector("td.tabular-nums > div")).getText().equals(arrival)
    &&!r.findElements(By.cssSelector("td.tabular-nums .gp-cell-sub")).isEmpty())));
  observed(arrival+" đã ghi giờ ra");
 }
 static void admin()throws Exception{
  test("admin","TC-DASH-01","UC-18 · Trang tổng quan có chỉ số hội viên và doanh thu",()->{
   text("Tổng hội viên");text("Doanh thu");
  });
  test("admin","TC-ACC-02","UC-03 · Bảng tài khoản hiển thị người dùng mẫu",()->{
   go("/admin/accounts");find("tbody tr","@gympro.example");
  });
  test("admin","TC-EMP-02","UC-04 · Danh sách nhân sự có mã lễ tân thử nghiệm",()->{
   visible("/admin/staff","tbody tr");
   el(".gp-search-box input").sendKeys("DEMO-STAFF",Keys.ENTER);
   until(()->all("tbody td.mono").stream().anyMatch(cell->cell.getText().equals("DEMO-STAFF")));
   observed("Đúng mã DEMO-STAFF");
  });
  test("admin","TC-PKG-02","UC-08 · Danh mục hiển thị giá gói Standard",()->{
   go("/admin/packages");
   String pkg=find("tbody tr",STANDARD_PLAN).getText().replaceAll("[.,]","");
   check(java.util.regex.Pattern.compile("(?<![0-9])2400000(?![0-9])").matcher(pkg).find(),"Giá gói khác mẫu");
   observed("Giá 2.400.000 đồng");
  });
  test("admin","TC-PAY-01","UC-12 · Không tạo hoàn tiền hoặc ghi giảm thủ công trên giao dịch đã thu",()->{
   visible("/admin/payments","tbody td.mono");
   var allowed=Set.of("Mô phỏng SePay","Hủy GD","Đóng đơn quá hạn");
   check(all("tbody button").stream().allMatch(b->allowed.contains(b.getText().strip())),
     "Bảng thanh toán còn thao tác ngoài quản lý đơn chờ và đối soát");
   new Select(el(".gp-toolbar select:last-of-type")).selectByValue("SUCCESS");
   until(()->!all("tbody td.mono").isEmpty()&&all("tbody tr").stream()
     .allMatch(row->row.getText().contains("Thành công")));
   check(all("tbody button, tbody a").isEmpty(),"Giao dịch đã thu vẫn cho thao tác thay đổi");
   observed("Đã kiểm tra "+all("tbody td.mono").size()+" giao dịch thành công");
  });
  test("admin","TC-PAY-03","Bộ lọc giữ giao dịch cần đối soát và lịch sử hoàn tiền",()->{
   visible("/admin/payments","tbody tr");
   for(String status:List.of("SUCCESS","REVIEW_REQUIRED","REFUND_PENDING","REFUNDED"))
    check(all("select option[value="+status+"]").size()==1,"Lỗi bộ lọc "+status);
  });
  test("admin","TC-RPT-01","UC-18 · Báo cáo doanh thu chuyển từ 6 sang 12 tháng",()->{
   go("/admin/reports");find(".gp-tab.active","6 tháng");find(".gp-tab","12 tháng").click();find(".gp-tab.active","12 tháng");text("Tổng doanh thu");el("tbody tr");
   find(".gp-stat-item","Gói có hiệu lực hôm nay");
   find("section.ops","Hoạt động và tiền công PT");
   check(all("section.ops button, section.ops a[download]").isEmpty(),"Báo cáo PT vẫn còn chức năng xuất tệp");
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
  test("admin","TC-MBS-03","UC-09 · Chưa chọn hội viên và gói",()->{
   step("Kiểm tra số yêu cầu hủy và lọc những đăng ký đang chờ xử lý");
   String requests=".gp-page-header button[aria-pressed]";
   visible("/admin/memberships",requests+" .gp-badge");
   int pending=Integer.parseInt(el(requests+" .gp-badge").getText());
   click(requests);
   el(requests+"[aria-pressed=true]");
   if(pending==0) find(".gp-state-box h3","Không có yêu cầu hủy gói đang chờ xử lý");
   else until(()->all("tbody tr").size()==Math.min(10,pending)
       &&all("tbody tr").stream().allMatch(row->row.getText().contains("Yêu cầu hủy gói")));
   evidence("TC-MBS-03-requests");
   click(".gp-page-header button.btn-primary");el(".gp-modal");
   field("formNotes","Selenium");
   WebElement submit=el(".gp-modal-footer .btn-primary");
   check(!submit.isEnabled(),"Cho phép tạo đơn khi chưa chọn gói");
   choose("formPackageId",STANDARD_PLAN);
   check("0".equals(el("select[name=formMemberId]").getDomProperty("selectedIndex")),"Đã chọn sẵn hội viên");
   check(submit.isEnabled(),"Không thể kiểm tra thiếu hội viên sau khi chọn gói");
   submit.click();
   expectMessage(".gp-toast-warning .gp-toast-message","Vui lòng chọn hội viên và gói tập.");
   check(submit.isDisplayed(),"Biểu mẫu không còn hiển thị sau khi bị từ chối");
  });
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
 static WebElement matchingRow(String token,String expected){
  List<WebElement> rows=all("tbody tr");
  if(rows.size()!=1)return null;
  WebElement r=rows.get(0);
  String data=r.getText();
  return data.contains(token)&&data.contains(expected)?r:null;
 }
 static WebElement row(String page,String token,String expected){
  step("Tra cứu "+page+" / "+token+" / "+expected);
  search(page,token);
  WebElement result=wait.until(x->matchingRow(token,expected));
  observed(page+" · "+expected);
  return result;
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
  String code=prefix.replace("-","")+tag, name="Test "+code;
  addCatalog(page,code,name);
  try{
   WebElement created=row(page,code,name);evidence(prefix+"-create");
   action(created,"Sửa");
   if(page.equals("rooms"))find(".gp-modal small","Sức chứa phòng phải đủ");
   field(page.equals("trainers")?"fullName":"name",name+" Edit");submit();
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
    find(".gp-modal .tabular-nums","Thời điểm đặt");
    field("formNotes","E2E "+tag);step("Đặt hộ hội viên");submit();
    WebElement booked=row("bookings",title,"DEMO-01");
    check(booked.getText().contains("Đặt lúc")&&booked.getText().contains("Gói khi đặt"),"Thiếu thời điểm hoặc gói khi đặt hộ");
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
 static String fillPerson(String page,String name){
  newForm(page);
  field("fullName",name);field("email",name.toLowerCase(Locale.ROOT)+"@gympro.example");
  String password="Qw9!"+UUID.randomUUID();
  field("password",password);
  step("Tạo "+name);
  return password;
 }
 static String newPerson(String page,String name){
  String password=fillPerson(page,name);
  if(page.equals("members")){
   find(".gp-modal-footer button.btn-secondary","Tạo hội viên").click();
   until(()->all(".gp-modal").isEmpty());
   row(page,name,name).findElement(By.cssSelector("button.btn-primary")).click();
   find(".gp-qr-member-name",name);
   check(!body().contains("GYM_QR:"),"Hiển thị chuỗi QR trên hồ sơ hội viên");
   click(".gp-modal-close");until(()->all(".gp-modal").isEmpty());
  }else submit();
  return password;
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
  row("accounts",name,"Đã khóa");
 }
 static void person(String page,String id)throws Exception{
  String name=id+tag;
  newPerson(page,name);
  try{
   WebElement created=row(page,name,name);evidence(id+"-create");
   if(page.equals("accounts")){
    action(created,"Đặt mật khẩu");
    el("input[name=newPassword]");
    check(all("input[name=currentPassword]").isEmpty(),"Yêu cầu mật khẩu cũ của tài khoản khác");
    String chosen="Change-"+tag;
    input("input[name=newPassword]",chosen);input("input[name=confirmPassword]",chosen);
    click("form button[type=submit]");find(".gp-toast-success","Đã đổi mật khẩu");
    created=row(page,name,name);
   }
   action(created,"Sửa");field("fullName",name+" Edit");submit();
   row(page,name,name+" Edit");evidence(id+"-edit");
  }finally{lockPerson(page,name);}
 }
 static void prepareStandardMembership(String member){
  newForm("memberships");
  choose("formMemberId",member);
  choose("formPackageId",STANDARD_PLAN);
 }
 static String checkOrderWindow(){
  find(".gp-modal [role=note]","Không chuyển tiền thật");
  check(all(".gp-modal img").isEmpty(),"SePay TEST không được hiển thị mã QR ngân hàng");
  return all(".gp-modal strong.mono").stream().map(WebElement::getText).filter(t->t.matches("GYM[A-Z0-9]+"))
    .findFirst().orElseThrow(()->new AssertionError("Không có mã đơn chờ thanh toán"));
 }
 static void membership()throws Exception{
  String name="TC-MBS-01"+tag;
  String pwd=fillPerson("members",name);
  click(".gp-modal-footer .btn-primary");
  try{
   find(".gp-modal-header",name);
   choose("assignPackageId",STANDARD_PLAN);
   step("Đăng ký gói");submit();
   try{
    row("memberships",name,"Chờ hội viên xác nhận");
    step("Hội viên xem và xác nhận đơn tạo hộ");
    open("");login(name.toLowerCase(Locale.ROOT),pwd);url("/portal/dashboard");
    find(".gp-alert","Phòng tập đã lập đơn giúp bạn");
    click(".gp-alert a[href='/portal/payment']");find(".order-summary",STANDARD_PLAN);
    click(".order-actions .btn-primary");
    String code=checkOrderWindow();
    open("admin");
    row("memberships",name,"Chờ thanh toán");evidence("TC-MBS-01-pending");
    WebElement payment=row("payments",name,code);
    payment.findElement(By.cssSelector("button.btn-secondary")).click();
    check(code.equals(checkOrderWindow()),"Mã đơn trên màn hình quản trị và hội viên khác nhau");
    el(".gp-modal-close").click();
   }finally{
    if(!"admin".equals(session))open("admin");
    WebElement r=row("memberships",name,"Chờ");
    r.findElement(By.cssSelector("button.btn-danger")).click();confirm();
    row("memberships",name,"Đã hủy");evidence("TC-MBS-01-cancel");
   }
  }finally{lockPerson("members",name);}
 }
 static void sendCoachPrompt(String prompt,String expected,String source){
  visible("/ai-coach","form input[type=text]");
  input("form input[type=text]",prompt);click("form button[type=submit]");
  find(".gp-msg-row.is-user .gp-msg-text",prompt);
  String reply=".gp-msg-row.is-user + .gp-msg-row:last-child .gp-msg-bubble:not(.is-error)";
  WebElement answer=find(reply+" .gp-msg-text","Gemini hiện không khả dụng");
  check(answer.getText().contains(expected),"Nội dung trả lời không khớp dữ liệu thử");
  check(!answer.getText().contains("GEMINI_API_KEY"),"Câu trả lời để lộ thông tin cấu hình");
  click(reply+" details summary");
  find(reply+" details li",source);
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
   step("Chưa mua gói nên chưa có thẻ QR");
   visible("/portal/my-qr",".gp-qr-body a[href='/portal/payment']");
   check(all(".gp-qr-card img,.gp-qr-actions").isEmpty(),"Hội viên chưa mua gói vẫn thấy thẻ QR");
   step("Đối chiếu BMI với hồ sơ vừa lưu");sendCoachPrompt("BMI của tôi là bao nhiêu? "+name,"BMI 22.5","Hồ sơ của bạn");
   step("Xóa hội thoại thử");click(".gp-page-header button.btn-secondary");confirm();
   until(()->all(".gp-msg-row.is-user,.gp-msg-bubble.is-error,.gp-ai-sources").isEmpty());
   d.navigate().refresh();el("form input[type=text]");
   until(()->all(".gp-chat-loading").isEmpty());
   check(all(".gp-msg-row.is-user,.gp-msg-bubble.is-error,.gp-ai-sources").isEmpty(),"Hội thoại xuất hiện lại sau khi tải trang");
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
  test("admin","TC-MBS-01","UC-09/10 · Xác nhận đơn tạo hộ, kiểm tra chặn QR thật và hủy đăng ký",GymE2E::membership);
  test("admin","TC-BOOK-06","UC-15 · Đặt hộ, hủy và xác nhận trả chỗ",()->schedule(true));
  test("admin","TC-REG-04","Đăng ký, sửa hồ sơ, đổi mật khẩu, kiểm tra thẻ chưa kích hoạt, kiểm tra BMI và xóa hội thoại",GymE2E::selfService);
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
  test("member01","TC-BOOK-04","Đặt lịch ở chiều rộng 390 và 768 px không tràn trang",()->{
   for(int width:List.of(390,768))viewport("TC-BOOK-04",width,"/portal/booking",".gp-page-header,.booking-filters .gp-toolbar > *");
  });
 }
 record Revenue(long amount,long transactions){}
 static Map<YearMonth,Revenue> breakdown(int months){
  find(".gp-tab",months+" tháng").click();find(".gp-tab.active",months+" tháng");
  text("Biểu đồ doanh thu "+months+" tháng gần nhất");
  return wait.until(driver->{
   var columns=all(".gp-bar-col");
   if(columns.isEmpty()&&!body().contains("Chưa có dữ liệu doanh thu theo tháng."))return null;
   Map<YearMonth,Revenue> bars=new TreeMap<>();
   for(WebElement bar:columns){
    String label=bar.findElement(By.cssSelector(".gp-bar-label")).getText();
    YearMonth key=YearMonth.parse(label,DateTimeFormatter.ofPattern("M/uuuu"));
    String[] values=bar.findElement(By.cssSelector(".gp-bar-fill")).getDomAttribute("title").split("[(]");
    check(bars.put(key,new Revenue(digits(values[0]),digits(values[1])))==null,"Tháng trùng "+label);
   }
   return bars;
  });
 }
 static void revenue(int months){
  go("/admin/reports");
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
  guard("admin","TC-PERM-10","Quản trị viên","/portal/dashboard /portal/booking /portal/history /portal/workout-history /portal/profile /portal/my-qr /portal/payment","/admin/dashboard");
  for(int n:List.of(3,6,12))test("admin",n==3?"TC-RPT-02":n==6?"TC-RPT-03":"TC-RPT-04","Đối chiếu tổng doanh thu và số giao dịch với biểu đồ "+n+" tháng",()->revenue(n));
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
  step("Hủy lịch "+title);
  search("schedule",title);
  // A live refresh can replace the row between lookup and opening the confirmation dialog.
  until(()->{
   WebElement r=matchingRow(title,title);
   if(r==null)return false;
   r.findElement(By.cssSelector("button.btn-danger")).click();
   return true;
  });
  confirm();row("schedule",title,"Đã hủy");
 }
 static ChromeDriver observe(String user,Runnable prepare){
  ChromeDriver primary=d;
  WebDriverWait primaryWait=wait;
  String primarySession=session;
  try{
   d=null;
   open(user);
   prepare.run();
   return d;
  }catch(RuntimeException|Error ex){
   if(d!=null)d.quit();
   throw ex;
  }finally{d=primary;wait=primaryWait;session=primarySession;}
 }

 // Keep independent sessions on their calendar throughout the member's booking.
 static ChromeDriver watchCalendar(String user,String password,String title){
  return observe(password==null ? user : "",()->{
   if(password==null){
    search("schedule",title);
    until(()->all("tbody tr").stream().filter(r->r.getText().contains(title)&&r.getText().contains("0/1")).count()==4);
   }else{
    login(user,password);url("/trainer/dashboard");
    if(LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusDays(1).getDayOfMonth()==1)
     click("button[aria-label='Tháng sau']");
    check(find("article.lesson",title).getText().contains("Chưa có người đặt"),"PT chưa có lịch trống");
   }
  });
 }

 static void filterList(String page,String keyword){
  visible("/admin/"+page,".gp-search-box input");
  input(".gp-search-box input",keyword);
  el(".gp-search-box input").sendKeys(Keys.ENTER);
  until(()->all(".gp-spinner").isEmpty());
 }

 static boolean hasRow(ChromeDriver browser,String selector,String... fields){
  return browser.findElements(By.cssSelector(selector)).stream().map(WebElement::getText)
    .anyMatch(row->Arrays.stream(fields).allMatch(row::contains));
 }

 static int memberCredits(){
  visible("/portal/payment",".gp-active-ms-row");
  var values=all(".gp-active-ms-row p strong").stream().map(WebElement::getText)
    .filter(v->v.matches("[0-9]+/[0-9]+ buổi")).toList();
  check(!values.isEmpty(),"Không có số lượt PT trên gói");
  return values.stream().mapToInt(v->Integer.parseInt(v.split("/")[0])).sum();
 }
 static void ptSync()throws Exception{
  String title="PT thực hành 1-1";
  var today=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
  var format=DateTimeFormatter.ofPattern("dd/MM/yyyy");
  List<ChromeDriver> observers=new ArrayList<>();
  try{
   for(String user:List.of("admin","staff")){
    step(user+" tra cứu cùng hồ sơ, gói tập và thanh toán trước khi nhận đặt chỗ");
    observers.add(observe(user,()->{
     filterList("members","phan gia bảo");
     until(()->all("tbody tr").size()==1&&hasRow(d,"tbody tr","DEMO-13","Phan Gia Bảo"));
     filterList("memberships","phan gia bao");
     until(()->hasRow(d,"tbody tr","DEMO-13","Phan Gia Bảo"));
     filterList("payments","nguyen minh anh");
     until(()->hasRow(d,"tbody tr","DEMO-01","Nguyễn Minh Anh"));
     filterList("bookings","DEMO-01");
    }));
   }
   int before=memberCredits();
   check(before>0,"Gói mẫu không còn đủ lượt PT");
   String balance="Còn "+before+" lượt PT";
   visible("/portal/booking",".gp-class-card");
   // Another member may already hold tomorrow's slot. Use a free slot in the four seeded days.
   String day=wait.until(x->all(".gp-class-card").stream().filter(c->{
    String row=c.getText();
    return row.contains(title)&&row.contains("14:00")&&row.contains(balance)
        &&!c.findElements(By.cssSelector("button:enabled")).isEmpty();
   }).map(c->c.findElement(By.cssSelector("strong.tabular-nums")).getText()).filter(value->{
    var slot=LocalDate.parse(value,format);
    return slot.isAfter(today)&&!slot.isAfter(today.plusDays(4));
   }).findFirst().orElse(null));
   String date=day.substring(0,5);
   step("PT mở lịch dạy, kiểm tra chỗ trống và quyền của tài khoản trainer");
   var trainer=observe("trainer",()->{
    go("/admin/pt");url("/trainer/dashboard");
    if(LocalDate.parse(day,format).getMonth()!=today.getMonth())click("button[aria-label='Tháng sau']");
    until(()->hasRow(d,"article.lesson",title,date,"14:00","0/1"));
   });
   observers.add(trainer);
   step("DEMO-01 đặt buổi PT ngày "+day+" lúc 14 giờ");
   var card=wait.until(x->all(".gp-class-card").stream().filter(c->{
    String row=c.getText();
    return row.contains(title)&&row.contains(day)&&row.contains("14:00")&&row.contains(balance);
   }).findFirst().orElse(null));
   card.findElement(By.cssSelector("button:enabled")).click();
   find(".gp-confirm-summary","dùng 1 lượt PT");
   click(".gp-modal-footer .btn-primary");el(".gp-toast-success");
   go("/portal/history");
   var booking=wait.until(x->all("tbody tr").stream().filter(r->r.getText().contains(title)
      &&r.getText().contains("14:00")&&r.getText().contains(day.replaceAll("(^|/)0","$1"))
      &&!r.findElements(By.cssSelector("button.btn-danger")).isEmpty()).findFirst().orElse(null));
   String code=booking.findElement(By.cssSelector("td .mono")).getText();
   check(!code.isBlank(),"Thiếu mã đặt PT");
   try{
    step("Đối chiếu mã "+code+" ở quản trị và lễ tân, học viên và suất PT trên lịch HLV");
    until(()->hasRow(observers.get(0),"tbody tr",code,title,"DEMO-01","Đã đặt")
        &&hasRow(observers.get(1),"tbody tr",code,title,"DEMO-01","Đã đặt")
        &&hasRow(trainer,"article.lesson",title,date,"14:00","1/1","DEMO-01","Nguyễn Minh Anh"));
    observed("Cả bốn phiên khớp lượt đặt "+code+" của DEMO-01 ngày "+day);
    evidence("TC-BOOK-13-member");
    check(memberCredits()==before-1,"Không trừ đúng một lượt PT sau đặt lịch");
   }finally{
    go("/portal/history");
    find("tbody tr",code).findElement(By.cssSelector("button.btn-danger")).click();
    find(".gp-confirm-modal button","Xác nhận hủy").click();
    until(()->hasRow(d,"tbody tr",code,"Đã hủy"));
   }
   step("Kiểm tra trạng thái hủy trên hai quầy, HLV trống chỗ và hội viên được trả lượt");
   until(()->hasRow(observers.get(0),"tbody tr",code,"Đã hủy")
       &&hasRow(observers.get(1),"tbody tr",code,"Đã hủy")
       &&hasRow(trainer,"article.lesson",title,date,"14:00","0/1"));
   go("/portal/booking");
   until(()->hasRow(d,".gp-class-card",title,day,"14:00",balance));
   check(memberCredits()==before,"Hủy lịch không trả lại đúng số lượt PT");
   observed("Đã hủy cùng mã ở hai quầy, HLV còn 0/1 người đặt, lượt PT "+before+" → "+(before-1)+" → "+before);
  }finally{observers.forEach(ChromeDriver::quit);}
 }

 static void verifyLivePtBooking(String user,String password,String title,WebElement card){
  List<ChromeDriver> observers=new ArrayList<>();
  try{
   observers.add(watchCalendar("admin",null,title));
   observers.add(watchCalendar("staff",null,title));
   observers.add(watchCalendar(user,password,title));
   card.findElement(By.cssSelector("button")).click();find(".gp-confirm-summary","dùng 1 lượt PT");
   click(".gp-modal-footer .btn-primary");el(".gp-toast-success");
   // All three screens must update before the 15-second fallback, without navigation or manual reload.
   var live=new WebDriverWait(d,Duration.ofSeconds(8));
   live.ignoring(StaleElementReferenceException.class);
   live.until(ignored->{
    for(int i=0;i<observers.size();i++){
     boolean pt=i==2;
     var rows=observers.get(i).findElements(By.cssSelector(pt?"article.lesson":"tbody tr"));
     if(rows.stream().map(WebElement::getText).noneMatch(text->text.contains(title)&&text.contains("1/1")
             &&(!pt||text.contains("DEMO-01")&&text.contains("Đã có người đặt"))))return false;
    }
    return true;
   });
  }finally{observers.forEach(ChromeDriver::quit);}
 }

 static void chooseGymPass(){
  click(".advanced-toggle");
  var select=new Select(el(".pass-filter select"));
  var plan=find(".pass-filter option","Standard Gym Fit");
  select.selectByVisibleText(plan.getText());
 }
 static void weeklyPt()throws Exception{
  String room="PT8R"+tag,coach="PT8T"+tag,title="PT8"+tag;
  String user=coach.toLowerCase(Locale.ROOT),pwd="Qw9!"+UUID.randomUUID();
  boolean hasLogin=false;
  boolean created=false,hasCoach=false;
  addCatalog("rooms",room,room);
  try{
   addCatalog("trainers",coach,coach);hasCoach=true;
   step("Tạo tài khoản TRAINER và liên kết đúng hồ sơ HLV");
   newForm("accounts");field("fullName",coach);field("email",user+"@gympro.example");field("password",pwd);
   new Select(el("select[name=role]")).selectByValue("TRAINER");submit();hasLogin=true;
   visible("/admin/pt",".filters select");
   WebElement option=find(".filters select option",coach);
   new Select(el(".filters select")).selectByVisibleText(option.getText());
   find(".tabs button","Cấu hình HLV").click();
   find("form h3",coach);
   new Select(el("select[name=userId]")).selectByVisibleText(find("select[name=userId] option",user+"@").getText());
   String saveSettings="form:has(select[name=userId]) .btn-primary";
   input("input[name=sessionRate]","-1");
   check(!el(saveSettings).isEnabled(),"Cho phép lưu đơn giá PT âm");
   input("input[name=sessionRate]","400000");
   click(saveSettings);find(".gp-toast-success","Đã lưu cấu hình PT");
   step("Chọn riêng gói đảm nhận cho PT rồi khôi phục chế độ tự động");
   find(".tabs button","Gói đảm nhận").click();
   find("section.lesson","PT-05S");
   find("section.lesson button","Phân công gói").click();
   click(".gp-modal input[type=checkbox]");
   find(".gp-modal label","PT-05S").click();
   click(".gp-modal .btn-primary");
   find("section.lesson","Admin chọn riêng từng gói");
   check(!find("section.lesson","VIP-30D").getText().contains("PT-05S"),"Gói đã bỏ chọn vẫn hiện");
   find("section.lesson button","Phân công gói").click();
   click(".gp-modal input[type=checkbox]");
   click(".gp-modal .btn-primary");
   find("section.lesson","PT-05S");
   newForm("schedule");field("title",title);choose("roomId",room);
   click(".type-options button:last-child");choose("trainerId",coach);
   click("input[name=repeat]");find(".repeat-summary strong","4 buổi");submit();created=true;
   search("schedule",title);
   until(()->all("tbody tr").stream().filter(r->r.getText().contains(title)&&r.getText().contains("0/1")).count()==4);
   evidence("TC-SCH-08-weekly");
   String second="PT8S"+tag;
   addCatalog("rooms",second,second);
   try{
    step("Kiểm tra chuỗi PT trùng HLV giữa hai phòng");
    newForm("schedule");field("title","Weekly"+tag);choose("roomId",second);
    click(".type-options button:last-child");choose("trainerId",coach);
    check("1".equals(el("input[name=capacity]").getDomProperty("value")),"PT phải có một chỗ");
    click("input[name=repeat]");find(".repeat-summary strong","4 buổi");
    rejected("Chưa tạo buổi nào. Trùng lịch");
    search("schedule","Weekly"+tag);find(".gp-state-box h3","Chưa có");
   }finally{removeCatalog("rooms",second);}
   step("Đặt PT bằng lượt kèm gói đang hoạt động của DEMO-01");
   open("member01");visible("/portal/booking",".gp-class-card");
   chooseGymPass();
   check(find("button","Tất cả buổi sắp tới").getDomAttribute("class").contains("btn-primary"),"Chưa hiển thị mọi buổi sắp tới");
   until(()->all(".gp-class-card").stream().filter(c->c.getText().contains(title)).count()==4);
   WebElement card=find(".gp-class-card",title);
   check(card.getText().contains(coach)&&card.getText().contains("Còn 1 lượt PT"),"Thiếu HLV hoặc lượt PT");
   step("Đồng bộ đặt PT trực tiếp trên ba màn hình admin, nhân viên và HLV đang mở");
   verifyLivePtBooking(user,pwd,title,card);
   step("Hết lượt PT thì chỉ còn lịch lớp nhóm trong gói");
   until(()->!all(".gp-class-card").isEmpty()
       && all(".gp-class-card").stream().noneMatch(c->c.getText().contains(title)||c.getText().contains("PT 1-1")));
   step("HLV thấy hội viên trong buổi đã đặt và bị chặn khỏi khu vực quản trị");
   open("");login(user,pwd);url("/trainer/dashboard");
   if(LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusDays(1).getDayOfMonth()==1)
    click("button[aria-label='Tháng sau']");
   find("article.lesson","DEMO-01");evidence("TC-SCH-08-trainer");
   find(".tabs button","Gói đảm nhận").click();
   find("section.lesson","PT-05S");
   find("section.lesson","DEMO-01");
   check(all("section.lesson button").isEmpty(),"HLV tự phân công gói");
   find(".tabs button","Lịch dạy").click();
   go("/admin/pt");url("/trainer/dashboard");find("article.lesson","DEMO-01");
   step("Kiểm tra đơn giá PT và tiền công khi buổi tập mới được đặt");
   check(all(".tabs button").stream().noneMatch(b->b.getText().contains("Cấu hình HLV")),"HLV tự sửa được cấu hình");
   find(".tabs button","Tiền công").click();
   find("section h3",coach);
   check(digits(find("section .hint","Đơn giá hiện tại").getText())==400000,"Sai đơn giá PT đã lưu");
   check(digits(find(".metrics .gp-card","Tiền công PT trong tháng").getText())==0,"Tính công trước khi xác nhận buổi PT");
   find("section .hint","Chưa có buổi PT được tính công theo đơn giá mới trong tháng này.");
   evidence("TC-SCH-08-pay");
   open("member01");
   step("Hủy đúng hạn và kiểm tra trả lượt");
   go("/portal/history");WebElement booked=find("tbody tr",title);
   booked.findElement(By.cssSelector("button")).click();
   find(".gp-confirm-modal button","Xác nhận hủy").click();el(".gp-toast-success");
   go("/portal/booking");chooseGymPass();
   until(()->find(".gp-class-card",title).getText().contains("Còn 1 lượt PT"));
   evidence("TC-SCH-08-restored");
  }finally{
   if(!"admin".equals(session))open("admin");
   if(created){
    search("schedule",title);
    until(()->all("tbody tr").stream().filter(r->r.getText().contains(title)).count()==4);
    for(int remaining=4;remaining>0;remaining--){
     int count=remaining;
     until(()->{
      var rows=all("tbody tr").stream().filter(r->r.getText().contains(title)&&!r.findElements(By.cssSelector("button.btn-danger")).isEmpty()).toList();
      if(rows.size()!=count)return false;
      rows.getFirst().findElement(By.cssSelector("button.btn-danger")).click();
      return true;
     });
     confirm();
    }
    until(()->all("tbody tr").stream().filter(r->r.getText().contains(title)&&r.getText().contains("Đã hủy")).count()==4);
   }
   if(hasLogin)lockPerson("accounts",coach);
   if(hasCoach)removeCatalog("trainers",coach);
   removeCatalog("rooms",room);
  }
 }
 static void fillBooking(String title,String member){
  newForm("bookings");choose("formMemberId",member);choose("formScheduleId",title);field("formNotes",tag);
 }
 // All fixtures use dedicated rooms. The test member retains an audit trail.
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
   LocalDateTime attendanceEnd=null;
   if(id.equals("TC-BOOK-09")||id.equals("TC-BOOK-10")){
    var start=LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusSeconds(95).withSecond(0).withNano(0);
    if(start.toLocalTime().equals(LocalTime.of(23,59)))start=start.plusMinutes(1);
    attendanceEnd=start.plusMinutes(1);
    for(var entry:Map.of("date",start.toLocalDate().toString(),"startTime",start.toLocalTime().toString(),
       "endTime",attendanceEnd.toLocalTime().toString()).entrySet()){
      ((JavascriptExecutor)d).executeScript("arguments[0].value=arguments[1];arguments[0].dispatchEvent(new Event('input',{bubbles:true}));",
          el(".gp-modal input[name="+entry.getKey()+"]"),entry.getValue());
    }
   }
   if(id.equals("TC-SCH-06")){rejected("vượt quá sức chứa phòng");return;}
   submit();created=true;row("schedule",title,"0/"+capacity);
   switch(id){
    case "TC-SCH-04","TC-SCH-05" -> {
     fillClass("Alt"+id+tag,trainer?second:room,trainer?coach:null,8);
     rejected(trainer?"Huấn luyện viên đã có lịch dạy khác":"Phòng tập đã có lịch khác");
     if(trainer){
      step("HLV chưa liên kết không được nhận buổi PT");
      newForm("schedule");click(".type-options button:last-child");
      WebElement unavailable=find("select[name=trainerId] option",coach);
      check(!unavailable.isEnabled()&&unavailable.getText().contains("liên kết"),"Thiếu điều kiện nhận PT");
      click(".gp-modal-close");
     }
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
     fillBooking(title,expiredCode);rejected("chưa có gói tập");row("schedule",title,"0/8");
    }
    default -> {
      String memberCode=id.equals("TC-BOOK-09")?"DEMO-06":"DEMO-01";
      fillBooking(title,memberCode);submit();
     WebElement r=row("bookings",title,"Đã đặt");
     switch(id){
      case "TC-BOOK-08" -> {fillBooking(title,"DEMO-01");rejected("đã đặt lịch tập này rồi");row("schedule",title,"1/8");}
      // DEMO-02 already attends the seeded morning yoga class at this time.
      case "TC-BOOK-12" -> {fillBooking(title,"DEMO-06");rejected("Lịch tập đã hết chỗ");row("schedule",title,"1/1");}
      case "TC-BOOK-09","TC-BOOK-10" -> {
       check(!r.getText().contains("Đã tham gia")&&!r.getText().contains("Vắng"),"Cho phép điểm danh sớm");
       boolean present=id.equals("TC-BOOK-09");
       if(present){
        visible("/admin/qr-checkin","input[name=scanCode]");
        input("input[name=scanCode]",memberCode);click(".gp-scan-form button[type=submit]");
        find(".manual-preview",memberCode);
        click(".manual-preview input[type=checkbox]");
        click(".manual-preview button.btn-primary");
        find(".result-allowed",memberCode);
       }
       try{
        step("Kiểm tra gói và lịch của hội viên trước khi điểm danh");
        filterList("members",memberCode);
        find("tbody tr",memberCode).findElement(By.cssSelector(".member-details-link")).click();
        find(".member-details section","Gói đã đăng ký");
        var details=find(".member-details article",title).getText();
        check(details.contains("Đặt lúc")&&details.contains("Gói khi đặt"),"Thiếu thông tin đặt lớp");
        step("Chờ lớp kết thúc rồi điểm danh");
        Thread.sleep(Math.max(0, Duration.between(LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh")),attendanceEnd).toMillis()+1200));
       }finally{
        if(present)checkOutVisit(memberCode);
       }
       created=false;
       r=row("bookings",title,"Đã đặt");
       var complete=r.findElements(By.cssSelector("button")).stream().filter(b->b.getText().equals("Đã tham gia")).findFirst().orElseThrow();
       check(complete.isEnabled()==present,"Nút đã tham gia không khớp lượt check-in");
       action(r,present?"Đã tham gia":"Vắng");
       String status=present?"Hoàn thành":"Vắng mặt";
       find("tbody tr",status);WebElement done=row("bookings",title,status);
       check(done.findElements(By.cssSelector("button.btn-danger")).isEmpty(),"Vẫn có thể hủy sau điểm danh");
       if(present){
        step("Hội viên tra cứu buổi vừa hoàn thành, ca và gói khi đặt");
        String code=done.findElement(By.cssSelector("td .mono")).getText();
        observe("member06",()->{
         visible("/portal/history",".gp-tabs");
         find(".gp-tab","Buổi đã hoàn thành").click();
         until(()->hasRow(d,"tbody tr",code,title,"Đã hoàn thành buổi tập","Gói khi đặt","Đặt lúc"));
        }).quit();
       }
      }
      case "TC-BOOK-11" -> {
       fillClass("Alt"+id+tag,second,null,8);submit();other=true;
       fillBooking("Alt"+id+tag,"DEMO-01");rejected("lịch tập khác trùng khung giờ");
       row("schedule","Alt"+id+tag,"0/8");
      }
      case "TC-SCH-07" -> {
       action(row("schedule",title,"1/8"),"Sửa");
       find(".gp-modal .gp-alert-info","Lớp đã có người đặt");
       click(".gp-modal-close");until(()->all(".gp-modal").isEmpty());
       cancelClass(title);created=false;row("bookings",title,"Đã hủy");row("schedule",title,"0/8");
      }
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
  String cleanupPage=page;
  try{
   if(page.equals("accounts")){
    WebElement current=row(page,name,"EMPLOYEE");action(current,"Sửa");
    new Select(el("[name=role]")).selectByValue("MEMBER");
    find(".gp-modal small","hồ sơ hội viên");submit();
    row("members",name,name);
    cleanupPage="members";
    row(page,name,"MEMBER");lockPerson(page,name);
    action(row(page,name,"Đã khóa"),"Mở khóa");find(".gp-toast-success","");row(page,name,"Hoạt động");
   }else if(page.equals("staff")){
    action(row(page,name,name),"Trạng thái");new Select(el("[name=nextStatus]")).selectByValue("ON_LEAVE");submit();
    action(row(page,name,"Nghỉ phép"),"Trạng thái");new Select(el("[name=nextStatus]")).selectByValue("ACTIVE");submit();
    row(page,name,"Đang làm");
   }else if(id.equals("TC-MEM-04")){
    lockPerson(page,name);action(row(page,name,"Ngừng hoạt động"),"Kích hoạt");
    new Select(el("[name=nextStatus]")).selectByValue("ACTIVE");submit();row(page,name,"Hoạt động");
    row("accounts",name,"Hoạt động");
   }else{
    prepareStandardMembership(name);submit();
    try{
     prepareStandardMembership(name);
     rejected("đang có một đăng ký chờ xác nhận hoặc thanh toán");row("memberships",name,"Chờ hội viên xác nhận");
    }finally{
     row("memberships",name,"Chờ hội viên xác nhận").findElement(By.cssSelector("button.btn-danger")).click();
     confirm();row("memberships",name,"Đã hủy");
    }
   }
   evidence(id+"-result");
  }finally{String last=step;lockPerson(cleanupPage,name);step=last;}
 }
 static void renewalList(String status){
  d.get(root+"/admin/memberships");url("/admin/memberships");
  // Wait for the initial list before filtering. A late unfiltered response can look like a pending order.
  String results="tbody tr,.gp-state-box:not(:has(.gp-spinner)) h3";
  WebElement initial=el(results);
  input(".gp-search-box input",expiredCode);
  new Select(el(".gp-toolbar select")).selectByValue(status);
  wait.until(ExpectedConditions.stalenessOf(initial));
  el(results);
 }
 static void renewal()throws Exception{
  step("Kiểm tra dữ liệu "+expiredCode+" trước gia hạn");
  renewalList("PENDING");
  if(!all("tbody tr").isEmpty())throw new Missing(expiredCode+" đã có đơn chờ. Giữ nguyên dữ liệu.");
  find(".gp-state-box h3","Chưa có");
  renewalList("EXPIRED");
  WebElement source=find("tbody tr",expiredCode);
  check(source.getText().contains("member19@gympro.example")&&source.getText().contains("Hết hạn"),"Sai hội viên mẫu");
  String pkg=source.findElements(By.cssSelector(".gp-cell-title")).get(1).getText();
  source.findElement(By.cssSelector("button.btn-secondary")).click();
  find(".gp-modal",expiredCode);field("formNotes","Selenium "+tag);step("Gia hạn "+expiredCode);submit();
  renewalList("PENDING");
  WebElement pending=find("tbody tr",expiredCode);
  check(all("tbody tr").size()==1&&pending.getText().contains(pkg)&&pending.getText().contains("Chờ hội viên xác nhận"),"Sai đơn gia hạn");
  try{evidence("TC-MBS-05-pending");}
  finally{
   pending.findElement(By.cssSelector("button.btn-danger")).click();confirm();
   find(".gp-toast-success","");renewalList("PENDING");find(".gp-state-box h3","Chưa có");
  }
  renewalList("EXPIRED");find("tbody tr",expiredCode);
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
  test("admin","TC-SCH-08","Đồng bộ 4 buổi PT giữa admin, hội viên và TRAINER, phân quyền và trả lượt",GymE2E::weeklyPt);
  test("admin","TC-ROOM-05","Chặn xóa phòng có lịch",()->classCase("TC-ROOM-05"));
  test("admin","TC-BOOK-07","Từ chối đặt hộ khi hết hạn",()->classCase("TC-BOOK-07"));
  test("admin","TC-BOOK-08","Từ chối đặt hai lần, giữ 1 chỗ",()->classCase("TC-BOOK-08"));
  test("admin","TC-BOOK-09","Điểm danh đã tham gia",()->classCase("TC-BOOK-09"));
  test("admin","TC-BOOK-10","Điểm danh vắng mặt",()->classCase("TC-BOOK-10"));
  test("admin","TC-BOOK-11","Từ chối đặt hai lớp trùng giờ",()->classCase("TC-BOOK-11"));
  test("admin","TC-SCH-07","Hủy lớp đồng thời hủy lượt đặt",()->classCase("TC-SCH-07"));
  test("admin","TC-ACC-04","Đổi sang MEMBER, kiểm tra hồ sơ, khóa và mở khóa tài khoản",()->peopleCase("TC-ACC-04"));
  test("admin","TC-EMP-04","Nhân viên nghỉ phép rồi trở lại",()->peopleCase("TC-EMP-04"));
  test("admin","TC-MEM-04","Kích hoạt lại hồ sơ hội viên",()->peopleCase("TC-MEM-04"));
  test("admin","TC-MBS-04","Chặn đăng ký thứ hai khi chờ hội viên xác nhận",()->peopleCase("TC-MBS-04"));
  test("admin","TC-MBS-05","Gia hạn gói hết hạn của "+expiredCode+", hủy đơn chờ và giữ gói cũ",GymE2E::renewal);
  test("admin","TC-ROOM-06","Từ chối sức chứa phòng bằng 0",()->invalidCatalog("TC-ROOM-06","rooms","capacity","0","Sức chứa phải lớn hơn 0"));
  test("admin","TC-TRN-05","Chặn xóa HLV có lịch sắp diễn ra",()->classCase("TC-TRN-05"));
  test("admin","TC-BOOK-12","Chặn đặt hộ vượt chỗ cuối cùng",()->classCase("TC-BOOK-12"));
  test("member01","TC-BOOK-13","Đồng bộ đặt và hủy PT giữa member01, trainer, admin và staff",GymE2E::ptSync);
  test("admin","TC-ACC-05","Chặn tạo tài khoản trùng email hội viên mẫu",()->{
   newForm("accounts");field("fullName","TC-ACC-05"+tag);field("email","member01@gympro.example");
   field("password",UUID.randomUUID().toString());rejected("Email này đã tồn tại");
  });
  test("admin","TC-MBS-06","Hội viên tự đăng ký gói và quản trị viên hủy đơn thử",()->{
   String name="TC-MBS-06"+tag,user=name.toLowerCase(Locale.ROOT),pwd=newPerson("members",name);
   boolean ordered=false;
   try{
    open("");visible("/packages","article");
    WebElement offer=find("article",STANDARD_PLAN).findElement(By.cssSelector("a.btn-primary"));
    String selection=java.net.URI.create(offer.getDomProperty("href")).getQuery();
    check(selection.matches("packageId=[0-9]+"),"Thiếu mã gói tập");
    offer.click();url("/register?"+selection);
    click("a[href^='/login?packageId=']");url("/login?"+selection);
    input("#loginEmail",user+"@gympro.example");input("#loginPassword",pwd);click("button[type=submit]");
    url("/portal/payment?"+selection);el(".gp-pkg-card");
    check(all(".gp-pkg-card").size()==1,"Mất lựa chọn gói khi đăng nhập");
    find(".gp-pkg-card",STANDARD_PLAN).findElement(By.cssSelector("button.btn-primary")).click();
    find(".gp-confirm-modal",STANDARD_PLAN);
    click(".gp-confirm-modal .btn-primary");ordered=true;
    checkOrderWindow();
    d.navigate().refresh();find(".gp-alert-warning",STANDARD_PLAN);evidence("TC-MBS-06-member");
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
