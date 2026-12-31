param(
    [switch]$Flows, [switch]$Crud, [string]$ChromeDriver,
    [string[]]$Feature, [string[]]$Case, [switch]$List,
    [ValidateSet('Smoke','Walkthrough','Regression')][string]$Plan,
    [switch]$Preview, [string]$SkipPassedFrom,
    [switch]$Headless, [switch]$Details, [ValidateRange(0,3000)][int]$DelayMs = 0
)
$ErrorActionPreference = 'Stop'
$features = [ordered]@{
    Login = 'TC-PERM-01 TC-AUTH-01 TC-AUTH-03 TC-AUTH-04 TC-AUTH-02'
    Register = 'TC-REG-01 TC-REG-04 TC-REG-02 TC-REG-03'
    Permissions = 'TC-PERM-03 TC-PERM-07 TC-PERM-02 TC-PERM-04 TC-PERM-05 TC-PERM-06 TC-PERM-08 TC-PERM-09 TC-PERM-10'
    Profile = 'TC-PROF-01 TC-PROF-02 TC-REG-04 TC-PROF-03 TC-PROF-04'
    Responsive = 'TC-PROF-05 TC-BOOK-04'
    Packages = 'TC-MBS-02 TC-PKG-02 TC-PKG-03 TC-PKG-01 TC-PKG-04 TC-PKG-05'
    Booking = 'TC-BOOK-02 TC-BOOK-03 TC-BOOK-01 TC-BOOK-05 TC-BOOK-06 TC-BOOK-07 TC-BOOK-08 TC-BOOK-09 TC-BOOK-10 TC-BOOK-11 TC-SCH-07 TC-BOOK-12 TC-BOOK-13'
    Language = 'TC-LANG-01'
    History = 'TC-QR-05'
    AI = 'TC-AI-01 TC-REG-04'
    QR = 'TC-QR-02 TC-QR-03 TC-REG-04'
    CheckIn = 'TC-QR-04 TC-QR-01'
    Members = 'TC-MEM-02 TC-MEM-03 TC-MEM-01 TC-MEM-04'
    Rooms = 'TC-ROOM-02 TC-ROOM-03 TC-ROOM-01 TC-ROOM-04 TC-ROOM-05 TC-ROOM-06'
    Trainers = 'TC-TRN-02 TC-TRN-03 TC-TRN-01 TC-TRN-04 TC-TRN-05'
    Schedule = 'TC-SCH-02 TC-SCH-03 TC-SCH-01 TC-SCH-04 TC-SCH-05 TC-SCH-06 TC-SCH-08'
    Dashboard = 'TC-DASH-01 TC-DASH-02'
    Accounts = 'TC-ACC-02 TC-ACC-03 TC-ACC-01 TC-ACC-04 TC-ACC-05'
    Staff = 'TC-EMP-02 TC-EMP-03 TC-EMP-01 TC-EMP-04'
    Payments = 'TC-PAY-01 TC-PAY-02 TC-MBS-01 TC-PAY-03'
    Reports = 'TC-RPT-01 TC-RPT-02 TC-RPT-03 TC-RPT-04'
    Memberships = 'TC-MBS-03 TC-MBS-01 TC-MBS-04 TC-MBS-05 TC-MBS-06'
}
# Each ID has one place in the execution order, even when several features share it.
$stages = [ordered]@{
    Guest        = 'TC-PERM-01 TC-PERM-02 TC-AUTH-01 TC-AUTH-02 TC-REG-01 TC-REG-02 TC-REG-03'
    MemberAccess = 'TC-AUTH-03 TC-PERM-03 TC-PERM-04 TC-PERM-05 TC-PERM-06'
    Profile      = 'TC-PROF-01 TC-PROF-02 TC-PROF-03 TC-PROF-04 TC-PROF-05 TC-MBS-02'
    Classes      = 'TC-BOOK-02 TC-LANG-01 TC-BOOK-03 TC-BOOK-04 TC-BOOK-01 TC-QR-05 TC-AI-01'
    MemberQR     = 'TC-QR-02 TC-AUTH-04 TC-QR-03'
    Reception    = 'TC-PERM-07 TC-PERM-08 TC-PERM-09 TC-MEM-02 TC-ROOM-02 TC-TRN-02 TC-SCH-02 TC-QR-04 TC-QR-01'
    Dashboard    = 'TC-DASH-01 TC-DASH-02 TC-PERM-10'
    Accounts     = 'TC-ACC-02 TC-ACC-03 TC-ACC-01 TC-ACC-04 TC-ACC-05'
    Employees    = 'TC-EMP-02 TC-EMP-03 TC-EMP-01 TC-EMP-04'
    Members      = 'TC-MEM-03 TC-MEM-01 TC-MEM-04'
    Rooms        = 'TC-ROOM-03 TC-ROOM-01 TC-ROOM-04 TC-ROOM-06'
    Trainers     = 'TC-TRN-03 TC-TRN-01 TC-TRN-04'
    Packages     = 'TC-PKG-02 TC-PKG-03 TC-PKG-01 TC-PKG-04 TC-PKG-05'
    Schedule     = 'TC-SCH-03 TC-SCH-01 TC-SCH-04 TC-SCH-05 TC-SCH-06 TC-SCH-08 TC-ROOM-05 TC-TRN-05'
    Bookings     = 'TC-BOOK-05 TC-BOOK-06 TC-BOOK-07 TC-BOOK-08 TC-BOOK-11 TC-BOOK-12 TC-BOOK-09 TC-BOOK-10 TC-SCH-07 TC-BOOK-13'
    Memberships  = 'TC-MBS-03 TC-MBS-04 TC-MBS-05 TC-MBS-01'
    Payments     = 'TC-PAY-01 TC-PAY-03 TC-PAY-02'
    Reports      = 'TC-RPT-01 TC-RPT-02 TC-RPT-03 TC-RPT-04'
    SelfService  = 'TC-REG-04 TC-MBS-06'
}
$allIds = ($stages.Values -join ' ').Split(' ')
$catalog = ($features.Values -join ' ').Split(' ') | Sort-Object -Unique
if ($allIds.Count -ne 95 -or $catalog.Count -ne 95 -or ($allIds -notmatch '^TC-[A-Z]+-[0-9]{2}$') -or (Compare-Object $catalog $allIds)) { throw 'Duplicate or missing case in Selenium stage order.' }
# Classification is independent of the functional code and the selected account.
$crudIds = (@(
    'TC-REG-04'
    'TC-ACC-01 TC-ACC-04 TC-ACC-05'
    'TC-EMP-01 TC-EMP-04'
    'TC-MEM-01 TC-MEM-04'
    'TC-PKG-01 TC-PKG-04 TC-PKG-05'
    'TC-MBS-01 TC-MBS-04 TC-MBS-05 TC-MBS-06'
    'TC-ROOM-01 TC-ROOM-04 TC-ROOM-05 TC-ROOM-06'
    'TC-TRN-01 TC-TRN-04 TC-TRN-05'
    'TC-SCH-01 TC-SCH-04 TC-SCH-05 TC-SCH-06 TC-SCH-07 TC-SCH-08'
    'TC-BOOK-06 TC-BOOK-07 TC-BOOK-08 TC-BOOK-09 TC-BOOK-10 TC-BOOK-11 TC-BOOK-12'
) -join ' ').Split(' ')
$writes = $crudIds + @('TC-BOOK-01','TC-BOOK-13','TC-QR-04','TC-QR-01')
if ($crudIds.Count -ne 35 -or ($writes | Sort-Object -Unique).Count -ne 39 -or ($writes | Where-Object { $_ -notin $allIds })) {
    throw 'Invalid write-case list. No tests were started.'
}
if ($List) {
    Write-Host 'Plans: Smoke (6), Walkthrough (8), Regression (all). Use -Plan Walkthrough -Preview to inspect the order.'
    $features.GetEnumerator() | Format-Table Key, Value -AutoSize -Wrap
    Write-Host 'Use -Feature Booking, -Case TC-BOOK-01 or -Crud. TC-BOOK-01, TC-BOOK-13, TC-QR-04, TC-QR-01 and all -Crud cases write to the isolated Selenium database.'
    return
}
$ids = @()
if ($Plan -and ($Feature -or $Case -or $Crud -or $Flows)) {
    throw 'Choose either -Plan or the existing -Case, -Feature, -Crud and -Flows switches.'
}
if ($Crud) { $ids += $crudIds }
foreach ($name in $Feature) {
    if (!$features.Contains($name)) { throw "Unknown feature: $name. Run with -List." }
    $ids += $features[$name].Split(' ')
}
foreach ($id in $Case) {
    if ($id -notin $catalog) { throw "Unknown case: $id. Run with -List." }
    $ids += $id.ToUpperInvariant()
}
$planName = $Plan
if ($ids.Count) { $planName = 'Filtered' }
elseif (!$planName) { $planName = if ($Flows) { 'Regression' } else { 'Default' } }
switch ($planName) {
    'Smoke'      { $ids = 'TC-AUTH-03 TC-MBS-02 TC-BOOK-02 TC-MEM-02 TC-DASH-01 TC-RPT-01'.Split(' ') }
    'Walkthrough'       { $ids = 'TC-AUTH-03 TC-MBS-02 TC-BOOK-01 TC-QR-02 TC-QR-01 TC-DASH-01 TC-ROOM-01 TC-RPT-01'.Split(' ') }
    'Regression' { $ids = $allIds }
    'Default'    { $ids = $allIds | Where-Object { $_ -notin $writes } }
}
if ($planName -eq 'Walkthrough' -and !$Headless -and !$PSBoundParameters.ContainsKey('DelayMs')) { $DelayMs = 350 }
if ($SkipPassedFrom) {
    $previous = Get-Content -LiteralPath $SkipPassedFrom -Encoding UTF8
    if ($previous[0] -notmatch '^# GymPro .*Selenium WebDriver') { throw 'Expected a GymPro Selenium Report.md.' }
    if ($previous -match '^\| [A-Z]+\d+ \|') { throw 'This report uses legacy case IDs. Select a report with TC- codes.' }
    $passed = foreach ($line in $previous) {
        if ($line -match '^\| (TC-[A-Z]+-[0-9]{2}) \| [^|]+ \| PASS \|') { $Matches[1] }
    }
    $ids = @($ids | Where-Object { $_ -notin $passed })
    if (!$ids.Count) { Write-Host 'All selected tests already passed. Nothing to run.'; return }
}
$batch = foreach ($stage in $stages.GetEnumerator()) {
    $cases = @($stage.Value.Split(' ') | Where-Object { $_ -in $ids })
    if ($cases.Count) { [PSCustomObject]@{ Stage=$stage.Key; Cases=$cases } }
}
$ids = @($batch | ForEach-Object { $_.Cases })
if (!$ids.Count) { throw 'No cases selected.' }
$Flows = [bool]($ids | Where-Object { $_ -in $writes })
Write-Host "Plan $planName | $($ids.Count) cases | Delay $DelayMs ms"
foreach ($item in $batch) { Write-Host ("  {0,-13} {1}" -f $item.Stage,($item.Cases -join ' ')) }
Write-Host 'Selenium requires isolated gym_management_e2e fixtures. Selected flows may write data and history.'
if ($Preview) { return }
$runLock = $null
function Get-GymListener([int]$Port) {
    Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue | Select-Object -First 1
}
Push-Location (Resolve-Path "$PSScriptRoot/../..")
try {
    $target = [IO.Directory]::CreateDirectory("$PSScriptRoot/target").FullName
    try {
        $runLock = [IO.File]::Open("$target/selenium.lock", 'OpenOrCreate', 'ReadWrite', 'None')
    } catch [IO.IOException] {
        throw 'Cannot lock target/selenium.lock. Check whether another Selenium run is still active.'
    }
    $listener = Get-GymListener 8081
    if (!$listener -or !(Get-GymListener 4200)) { throw 'Start the isolated Selenium API and UI first.' }
    $server = Get-CimInstance Win32_Process -Filter "ProcessId=$($listener.OwningProcess)"
    # Never run write scenarios against a server started with the regular database configuration.
    $required = @(
        '--spring.datasource.url=jdbc:sqlserver://localhost:1433;databaseName=gym_management_e2e;encrypt=true;trustServerCertificate=true',
        '--GYM_SEPAY_MODE=TEST',
        '--GYM_SEPAY_ENABLED=true',
        '--GYM_SEPAY_BANK=MBBank',
        '--GYM_SEPAY_ACCOUNT=000000000123',
        '--GYM_SEPAY_VA=',
        '--GYM_SEPAY_TEST_WEBHOOK_SECRET=selenium-isolated-test-only',
        '--GYM_SEPAY_NGROK_DOMAIN=',
        '--GYM_SEPAY_RECONCILIATION_ENABLED=false',
        '--app.gemini.api-key='
    )
    if ($server.CommandLine -notmatch 'GymManagementApplication|gym-management-[\w.-]+\.jar') {
        throw 'Cannot verify the GymPro API process.'
    }
    foreach ($argument in $required) {
        if ($server.CommandLine -notmatch ('(?:^|[\s"])' + [regex]::Escape($argument) + '(?:[\s"]|$)')) {
            throw 'Cannot verify isolated Selenium database and provider settings. See e2e/selenium/README.md.'
        }
    }
    if (!(Test-Path -LiteralPath "$PSScriptRoot/.env.e2e")) { throw 'Missing e2e/selenium/.env.e2e' }
    $null = Invoke-WebRequest 'http://localhost:8081/api/health' -UseBasicParsing -TimeoutSec 12
    if (!$ChromeDriver) {
        $chrome = Get-Item "$env:ProgramFiles/Google/Chrome/Application/chrome.exe"
        $major = ([version]$chrome.VersionInfo.ProductVersion).Major
        $ChromeDriver = Get-ChildItem "$env:USERPROFILE/.cache/selenium/chromedriver/win64" -Filter chromedriver.exe -Recurse |
            Where-Object { $_.Directory.Name -like "$major.*" } |
            Sort-Object { [version]$_.Directory.Name } -Descending |
            Select-Object -First 1 -ExpandProperty FullName
    }
    if (!$ChromeDriver -or !(Test-Path -LiteralPath $ChromeDriver)) { throw 'Supply -ChromeDriver with a matching driver path.' }
    & .\backend\mvnw.cmd -o -q -f e2e/selenium/pom.xml org.apache.maven.plugins:maven-dependency-plugin:3.8.1:build-classpath '-Dmdep.outputFile=target/cp.txt'
    if ($LASTEXITCODE) { throw 'Selenium dependencies missing from Maven cache.' }
    $cp = (Get-Content "$PSScriptRoot/target/cp.txt" -Raw).Trim()
    $null = Invoke-WebRequest "http://localhost:4200/login" -UseBasicParsing -TimeoutSec 12
    $options = @()
    if ($Flows) { $options += '--flows' }
    # Java on Windows can use Cp1252 for stdout even when source files are UTF-8.
    # Match the console decoder for both direct output and PowerShell pipelines.
    $previousEncoding = [Console]::OutputEncoding
    $previousPreference = $ErrorActionPreference
    $java = (Get-Item -LiteralPath "$env:JAVA_HOME/bin/java.exe").FullName
    try {
        [Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
        # Windows PowerShell 5 treats redirected Selenium warnings as errors.
        # Keep the warnings visible and check the Java process exit code.
        if ($PSVersionTable.PSVersion.Major -eq 5) { $ErrorActionPreference = 'Continue' }
        $global:LASTEXITCODE = -1
        & $java --enable-native-access=ALL-UNNAMED '-Dstdout.encoding=UTF-8' '-Dstderr.encoding=UTF-8' "-Dgym.headless=$($Headless.IsPresent)" "-Dgym.details=$($Details.IsPresent)" "-Dgym.delay=$DelayMs" "-Dgym.plan=$planName" "-Dgym.cases=$($ids -join ',')" "-Dwebdriver.chrome.driver=$ChromeDriver" -cp $cp e2e/selenium/GymE2E.java @options
        $result = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $previousPreference
        [Console]::OutputEncoding = $previousEncoding
    }
    if ($result) { throw "Selenium returned $result. Inspect target/run-*/Report.md for failures or blocked cases." }
} finally {
    if ($runLock) { $runLock.Dispose() }
    Pop-Location
}
