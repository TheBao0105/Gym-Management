#requires -Version 5.1
param(
    [ValidateSet('Smoke','Walkthrough','Regression')][string]$Plan = 'Smoke',
    [string[]]$Case, [switch]$Preview, [switch]$List, [string]$SkipPassedFrom,
    [string]$ChromeDriver, [switch]$Headless, [switch]$Details,
    [ValidateRange(0,3000)][int]$DelayMs = 0
)
$ErrorActionPreference = 'Stop'
. "$PSScriptRoot/environment.ps1"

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
if ($allIds.Count -ne 95 -or ($allIds | Sort-Object -Unique).Count -ne $allIds.Count) {
    throw 'The regression plan must contain 95 different case IDs.'
}
if ($List) {
    $stages.GetEnumerator() | Format-Table Key,Value -AutoSize -Wrap
    return
}
if ($Case -and $PSBoundParameters.ContainsKey('Plan')) { throw 'Choose -Plan or -Case.' }
$planName = if ($Case) { 'Filtered' } else { $Plan }
switch ($planName) {
    'Filtered' { $ids = $Case }
    'Smoke' { $ids = 'TC-AUTH-03 TC-MBS-02 TC-BOOK-02 TC-MEM-02 TC-DASH-01 TC-RPT-01'.Split(' ') }
    'Walkthrough' { $ids = 'TC-AUTH-03 TC-MBS-02 TC-BOOK-01 TC-QR-02 TC-QR-01 TC-DASH-01 TC-ROOM-01 TC-RPT-01'.Split(' ') }
    'Regression' { $ids = $allIds }
}
foreach ($id in $ids) {
    if ($id -notin $allIds) { throw "Unknown case: $id. Run with -List." }
}
if ($planName -eq 'Walkthrough' -and !$Headless -and !$PSBoundParameters.ContainsKey('DelayMs')) { $DelayMs = 350 }
if ($SkipPassedFrom) {
    $previous = Get-Content -LiteralPath $SkipPassedFrom -Encoding UTF8
    if ($previous[0] -notmatch '^# GymPro .*Selenium WebDriver') { throw 'Expected a GymPro Selenium Report.md.' }
    if ($previous[2] -notmatch 'SePay TEST · gym_management_e2e' -or !($previous -match '^\| Mã \| Kỹ thuật ')) { throw 'Expected a report from this test environment.' }
    $passed = foreach ($line in $previous) {
        if ($line -match '^\| (TC-[A-Z]+-[0-9]{2}) \| [^|]+ \| [^|]+ \| PASS \|') { $Matches[1] }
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
Write-Host "Plan $planName | $($ids.Count) cases | Delay $DelayMs ms"
foreach ($item in $batch) { Write-Host ("  {0,-13} {1}" -f $item.Stage,($item.Cases -join ' ')) }
Write-Host 'SePay TEST | Read-only catalogue source: gym_management | Temporary database per run'
if ($Preview) { return }
$runLock = $null
$run = @{
    Processes = [System.Collections.Generic.List[System.Diagnostics.Process]]::new()
    Password = 'Gym!' + [guid]::NewGuid().ToString('N')
}
Push-Location (Resolve-Path "$PSScriptRoot/../..")
try {
    $target = [IO.Directory]::CreateDirectory("$PSScriptRoot/target").FullName
    try {
        $runLock = [IO.File]::Open("$target/selenium.lock", 'OpenOrCreate', 'ReadWrite', 'None')
    } catch [IO.IOException] {
        throw 'Cannot lock target/selenium.lock. Check whether another Selenium run is still active.'
    }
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
    $classes = "$target/test-classes"
    $sources = Get-ChildItem "$PSScriptRoot/src/test/java/gym/e2e/*.java"
    & "$env:JAVA_HOME/bin/javac.exe" -encoding UTF-8 -cp $cp -d $classes $sources.FullName
    if ($LASTEXITCODE) { throw 'Selenium compilation failed.' }
    & .\backend\mvnw.cmd -q -f backend/pom.xml -DskipTests package
    if ($LASTEXITCODE) { throw 'Backend build failed.' }
    Start-GymTestEnvironment $run
    # Java on Windows can use Cp1252 for stdout even when source files are UTF-8.
    # Match the console decoder for both direct output and PowerShell pipelines.
    $previousEncoding = [Console]::OutputEncoding
    $java = (Get-Item -LiteralPath "$env:JAVA_HOME/bin/java.exe").FullName
    try {
        [Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
        $run.Password | & $java --enable-native-access=ALL-UNNAMED '-Dstdout.encoding=UTF-8' '-Dstderr.encoding=UTF-8' "-Dgym.headless=$($Headless.IsPresent)" "-Dgym.details=$($Details.IsPresent)" "-Dgym.delay=$DelayMs" "-Dgym.plan=$planName" "-Dgym.cases=$($ids -join ',')" "-Dwebdriver.chrome.driver=$ChromeDriver" -cp "$classes;$cp" gym.e2e.Chapter4Test
        $result = $LASTEXITCODE
    } finally {
        [Console]::OutputEncoding = $previousEncoding
    }
    if ($result) { throw "Selenium returned $result. Inspect target/run-*/Report.md for failures or blocked cases." }
} finally {
    try { Stop-GymTestEnvironment $run } finally {
        if ($runLock) { $runLock.Dispose() }
        Pop-Location
    }
}
