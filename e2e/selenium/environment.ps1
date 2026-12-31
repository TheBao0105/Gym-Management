# These processes belong to the test run. Never attach to the user's running API or Angular server.
function Start-GymTestEnvironment {
    param([hashtable]$Run)
    $Processes = $Run.Processes

    if (Get-NetTCPConnection -State Listen -LocalPort 18081,14200 -ErrorAction SilentlyContinue) {
        throw 'The test ports 18081 and 14200 must be free.'
    }
    $sql = @('-S','localhost,1433','-E','-C','-l','5','-b')
    # A new SQL Server database and credentials per run prevent data and sessions leaking between runs.
    $database = 'gym_management_e2e_' + [guid]::NewGuid().ToString('N')
    $password = $Run.Password
    $login = $env:DB_USERNAME
    if (!$login) {
        $login = (Get-Content backend/.env | Where-Object { $_ -match '^DB_USERNAME=' }) -replace '^DB_USERNAME=', ''
    }
    if ($login -notmatch '^[a-zA-Z0-9_]+$') { throw 'Expected a local SQL Server login in DB_USERNAME.' }
    & sqlcmd @sql -d master -Q "CREATE DATABASE [$database] COLLATE Vietnamese_CI_AS"
    if ($LASTEXITCODE) { throw 'Cannot prepare the local test database.' }
    $Run.Database = $database
    & sqlcmd @sql -d $database -Q "
        IF NOT EXISTS (SELECT 1 FROM sys.objects WHERE is_ms_shipped=0)
            AND USER_ID('$login') IS NULL AND IS_SRVROLEMEMBER('sysadmin','$login')=0
        BEGIN
            CREATE USER [$login] FOR LOGIN [$login] WITH DEFAULT_SCHEMA=dbo;
            ALTER ROLE db_ddladmin ADD MEMBER [$login];
            ALTER ROLE db_datareader ADD MEMBER [$login];
            ALTER ROLE db_datawriter ADD MEMBER [$login];
        END"
    if ($LASTEXITCODE) { throw 'Cannot provision the application login in the empty test database.' }

    $jar = Get-Item "$PSScriptRoot/../../backend/target/gym-management-*.jar"
    $api = @(
        '-jar', ('"' + $jar.FullName + '"'), '--spring.profiles.active=live',
        '--server.port=18081', '--server.address=127.0.0.1',
        '--app.cors.allowed-origins=http://localhost:14200',
        "--spring.datasource.url=jdbc:sqlserver://localhost:1433;databaseName=$database;encrypt=true;trustServerCertificate=true",
        '--app.admin.email=admin@gympro.example', '--app.gemini.api-key=',
        '--GYM_SEPAY_MODE=TEST', '--GYM_SEPAY_ENABLED=true', '--GYM_SEPAY_BANK=MBBank',
        '--GYM_SEPAY_ACCOUNT=000000000123', '--GYM_SEPAY_VA=', '--GYM_SEPAY_NGROK_DOMAIN=',
        '--GYM_SEPAY_NGROK_AUTHTOKEN=', '--GYM_SEPAY_RECONCILIATION_ENABLED=false'
    )
    # ProcessStartInfo keeps test credentials in the API child process on both Windows PowerShell and pwsh.
    $key = [byte[]]::new(64)
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($key) } finally { $rng.Dispose() }
    $start = [System.Diagnostics.ProcessStartInfo]::new("$env:JAVA_HOME/bin/java.exe", ($api -join ' '))
    $start.WorkingDirectory = (Resolve-Path -LiteralPath backend).Path
    $start.UseShellExecute = $false
    $start.CreateNoWindow = $true
    $start.RedirectStandardOutput = $true
    $start.RedirectStandardError = $true
    $start.EnvironmentVariables['ADMIN_PASSWORD'] = $password
    $start.EnvironmentVariables['ADMIN_FULL_NAME'] = 'Quản trị GymPro'
    $start.EnvironmentVariables['JWT_SECRET'] = [Convert]::ToBase64String($key)
    $start.EnvironmentVariables['GYM_SEPAY_TEST_WEBHOOK_SECRET'] = [guid]::NewGuid().ToString('N')
    $server = [System.Diagnostics.Process]::Start($start)
    $Processes.Add($server)
    $Run.ApiLog = $server.StandardOutput.ReadToEndAsync()
    $Run.ApiError = $server.StandardError.ReadToEndAsync()
    $target = "$PSScriptRoot/target"
    $Processes.Add((Start-Process node -ArgumentList 'node_modules/@angular/cli/bin/ng.js serve --configuration e2e --port 14200 --watch=false' `
        -WorkingDirectory frontend -WindowStyle Hidden -PassThru -RedirectStandardOutput "$target/ui.log" -RedirectStandardError "$target/ui.err"))
    foreach ($url in 'http://localhost:18081/api/health','http://localhost:14200/login') {
        $deadline = (Get-Date).AddSeconds(100)
        do {
            if ($Processes.HasExited -contains $true -or (Get-Date) -gt $deadline) {
                throw "Test startup failed. Check $target/api.log and $target/ui.err."
            }
            try {
                $null = Invoke-WebRequest $url -UseBasicParsing -TimeoutSec 5
                break
            } catch { Start-Sleep -Milliseconds 500 }
        } while ($true)
    }
    foreach ($port in 18081,14200) {
        $owners = (Get-NetTCPConnection -LocalPort $port -State Listen).OwningProcess
        if ($Processes.HasExited -contains $true -or ($owners | Where-Object { $_ -notin $Processes.Id })) {
            throw "Test listener on port $port is not owned by this run."
        }
    }
    & sqlcmd @sql -d $database -f 65001 -i "$PSScriptRoot/fixtures.sql"
    if ($LASTEXITCODE) { throw 'Test data preparation failed.' }
}


function Stop-GymTestEnvironment {
    param([hashtable]$Run)
    foreach ($process in $Run.Processes) {
        if ($process.HasExited) { continue }
        if ($PSVersionTable.PSVersion.Major -lt 7) {
            # .NET Framework lacks Kill(entireProcessTree). Stop only the tree started by this run.
            & "$env:SystemRoot/System32/taskkill.exe" /PID $process.Id /T /F | Out-Null
            if ($LASTEXITCODE -and !$process.HasExited) { $process.Kill() }
        } else {
            $process.Kill($true)
        }
        $process.WaitForExit()
    }
    # Only a DB successfully created above is registered for cleanup. Do not disconnect other clients.
    if ($Run.Database -match '^gym_management_e2e_[0-9a-f]{32}$') {
        & sqlcmd -S 'localhost,1433' -E -C -l 5 -b -d master -Q "DROP DATABASE [$($Run.Database)]"
        if ($LASTEXITCODE) { throw "Could not remove the temporary test database $($Run.Database)." }
    }
    if ($Run.ApiLog) {
        [IO.File]::WriteAllText("$PSScriptRoot/target/api.log", $Run.ApiLog.GetAwaiter().GetResult())
        [IO.File]::WriteAllText("$PSScriptRoot/target/api.err", $Run.ApiError.GetAwaiter().GetResult())
    }
}
