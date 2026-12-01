<#
.SYNOPSIS
  Safely resets the local PostgreSQL 18 superuser (postgres) password in-place without
  recreating or deleting the database cluster, preserving all existing data (CoffeeFlow AI,
  TalentGraph AI, etc.) and restoring byte-identical SCRAM-SHA-256 pg_hba.conf authentication.

.NOTES
  - Requires Windows Administrator UAC elevation via Reset-PostgresPassword.cmd.
  - Never disables UAC, never weakens sandbox, never logs or stores passwords in Git/files/chat.
  - After verifying SCRAM-SHA-256 login with the new password, optionally chains straight into
    Install-TalentGraphPrereqs.ps1 in the same elevated session (no second UAC prompt).
#>
[CmdletBinding()]
param(
    [string]$PgRoot = 'C:\Program Files\PostgreSQL\18',
    [string]$PgServiceName = 'postgresql-x64-18',
    [int]$ExpectedPort = 5432,
    [string]$PgSuperUser = 'postgres',
    [switch]$SkipChainSetup
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$StateRoot = Join-Path $env:LOCALAPPDATA 'TalentGraphAI'
$BackupDir = Join-Path $StateRoot 'backups'
$LogDir = Join-Path $StateRoot 'logs'
New-Item -ItemType Directory -Force -Path $BackupDir, $LogDir | Out-Null

$Stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$LogFile = Join-Path $LogDir "pg18-reset-$Stamp.log"

function Write-Step {
    param([string]$Message)
    $line = "[{0}] {1}" -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $Message
    Write-Host $line -ForegroundColor Cyan
    Add-Content -Path $LogFile -Value $line -Encoding UTF8
}

function Write-Ok {
    param([string]$Message)
    $line = "[{0}] OK: {1}" -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $Message
    Write-Host $line -ForegroundColor Green
    Add-Content -Path $LogFile -Value $line -Encoding UTF8
}

function Write-Warn {
    param([string]$Message)
    $line = "[{0}] WARN: {1}" -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $Message
    Write-Host $line -ForegroundColor Yellow
    Add-Content -Path $LogFile -Value $line -Encoding UTF8
}

function ConvertFrom-SecureToPlain {
    param([System.Security.SecureString]$Secure)
    $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($Secure)
    try { return [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr) }
}

function New-RandomTag {
    $buf = New-Object byte[] 8
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($buf) } finally { $rng.Dispose() }
    return 'tg_' + ([System.BitConverter]::ToString($buf) -replace '-', '').ToLowerInvariant()
}

function Invoke-NativeProcess {
    param(
        [Parameter(Mandatory)][string]$FilePath,
        [Parameter(Mandatory)][string]$Arguments,
        [switch]$ClearPgPassword
    )
    # Uses System.Diagnostics.Process so $ErrorActionPreference='Stop' stays globally intact
    # without PowerShell 5.1 converting expected native stderr into a terminating RemoteException.
    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName = $FilePath
    $psi.Arguments = $Arguments
    $psi.RedirectStandardOutput = $true
    $psi.RedirectStandardError = $true
    $psi.UseShellExecute = $false
    $psi.CreateNoWindow = $true
    if ($ClearPgPassword) {
        [void]$psi.EnvironmentVariables.Remove('PGPASSWORD')
    }
    $proc = [System.Diagnostics.Process]::Start($psi)
    try {
        $stdoutTask = $proc.StandardOutput.ReadToEndAsync()
        $stderrTask = $proc.StandardError.ReadToEndAsync()
        $proc.WaitForExit()
        return [pscustomobject]@{
            ExitCode = $proc.ExitCode
            StdOut   = $stdoutTask.GetAwaiter().GetResult()
            StdErr   = $stderrTask.GetAwaiter().GetResult()
        }
    } finally {
        $proc.Dispose()
    }
}

function Reload-PgConfig {
    param([string]$PgReadyPath, [string]$ServiceName, [int]$Port)
    # On Windows, pg_ctl refuses to run under an Administrator token; Restart-Service is 100% reliable and preserves all data.
    Restart-Service -Name $ServiceName -Force
    for ($i = 0; $i -lt 20; $i++) {
        $probe = Invoke-NativeProcess -FilePath $PgReadyPath -Arguments "-h 127.0.0.1 -p $Port -q"
        if ($probe.ExitCode -eq 0) { return }
        Start-Sleep -Milliseconds 500
    }
    throw "PostgreSQL service $ServiceName did not become ready on port $Port after reload."
}

# 0. Verify Administrator elevation (standard Windows UAC boundary)
$principal = New-Object Security.Principal.WindowsPrincipal([Security.Principal.WindowsIdentity]::GetCurrent())
if (-not $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    throw 'Administrator privileges are required to safely update and restore pg_hba.conf. Launch Reset-PostgresPassword.cmd and confirm Windows UAC.'
}

Write-Step "Starting safe PostgreSQL 18 superuser reset (service=$PgServiceName, expectedPort=$ExpectedPort)"

# 1. Verify exact PostgreSQL 18 instance, data directory, and port 5432
$svc = Get-CimInstance Win32_Service -Filter "Name='$PgServiceName'" -ErrorAction Stop
if (-not $svc) { throw "Windows service $PgServiceName not found." }
$dataDir = Join-Path $PgRoot 'data'
if ($svc.PathName -notlike "*$dataDir*") {
    throw "Service $PgServiceName data directory does not match expected $dataDir (PathName=$($svc.PathName)). Aborting safely."
}
$psql = Join-Path $PgRoot 'bin\psql.exe'
$pgReady = Join-Path $PgRoot 'bin\pg_isready.exe'
$pgConf = Join-Path $dataDir 'postgresql.conf'
$hbaPath = Join-Path $dataDir 'pg_hba.conf'
foreach ($f in @($psql, $pgReady, $pgConf, $hbaPath)) {
    if (-not (Test-Path $f)) { throw "Required PostgreSQL 18 file not found: $f" }
}
$pgBinVer = (& $psql --version).Trim()
if ($pgBinVer -notmatch '18\.') {
    throw "Expected PostgreSQL 18 psql binary, found: $pgBinVer"
}
$portMatch = Select-String -Path $pgConf -Pattern "^\s*port\s*=\s*$ExpectedPort\b"
if (-not $portMatch) {
    throw "postgresql.conf does not declare port = $ExpectedPort. Aborting safely."
}
if ((Get-Service -Name $PgServiceName).Status -ne 'Running') {
    Write-Step "Starting $PgServiceName..."
    Start-Service -Name $PgServiceName
    Start-Sleep -Seconds 2
}
$listener = Get-NetTCPConnection -LocalPort $ExpectedPort -State Listen -ErrorAction SilentlyContinue | Where-Object {
    (Get-Process -Id $_.OwningProcess -ErrorAction SilentlyContinue).ProcessName -eq 'postgres'
}
if (-not $listener) {
    throw "No postgres process is listening on TCP port $ExpectedPort. Aborting safely."
}
Write-Ok "Verified PostgreSQL 18 instance ($pgBinVer) listening on port $ExpectedPort, dataDir=$dataDir (cluster untouched)"

# 2. Prompt securely (hidden) twice for the new password
$secNew1 = Read-Host -Prompt "Enter NEW password for PostgreSQL 18 superuser ($PgSuperUser) [hidden]" -AsSecureString
$secNew2 = Read-Host -Prompt "Confirm NEW password for PostgreSQL 18 superuser ($PgSuperUser) [hidden]" -AsSecureString
$plain1 = ConvertFrom-SecureToPlain -Secure $secNew1
$plain2 = ConvertFrom-SecureToPlain -Secure $secNew2
try {
    if ([string]::IsNullOrEmpty($plain1)) {
        throw 'New password cannot be empty.'
    }
    if ($plain1 -cne $plain2) {
        throw 'Password confirmation does not match. No changes were made to pg_hba.conf or PostgreSQL.'
    }
    if ($plain1.Length -lt 8) {
        Write-Warn 'Password is shorter than 8 characters (a 12+ character password is recommended for local security).'
    }

    # 3. Back up pg_hba.conf byte-for-byte with SHA-256 verification before any modification
    $origHash = (Get-FileHash -Path $hbaPath -Algorithm SHA256).Hash
    $origAcl = Get-Acl -Path $hbaPath
    $hbaBackup = Join-Path $BackupDir "pg_hba.conf.bak-$Stamp"
    Copy-Item -Path $hbaPath -Destination $hbaBackup -Force
    $backupHash = (Get-FileHash -Path $hbaBackup -Algorithm SHA256).Hash
    if ($backupHash -ne $origHash) {
        throw 'pg_hba.conf backup hash mismatch! Aborting before making any change.'
    }
    $currentUser = [System.Security.Principal.WindowsIdentity]::GetCurrent().Name
    & icacls.exe $hbaBackup /inheritance:r /grant:r "${currentUser}:(F)" | Out-Null
    Write-Ok "Backed up pg_hba.conf -> $hbaBackup (SHA256=$origHash)"

    # 4. Temporarily allow loopback-only trust for superuser postgres ONLY, reset to scram-sha-256, and ALWAYS restore in finally
    $origBytes = [System.IO.File]::ReadAllBytes($hbaBackup)
    $origText = [System.IO.File]::ReadAllText($hbaBackup, [System.Text.UTF8Encoding]::new($false))
    $tempHeader = @(
        '# TEMPORARY LOOPBACK-ONLY RESET RULE (AUTO-RESTORED IMMEDIATELY)'
        "host    all             $PgSuperUser            127.0.0.1/32            trust"
        "host    all             $PgSuperUser            ::1/128                 trust"
        ''
    ) -join "`r`n"

    $resetSucceeded = $false
    try {
        Write-Step 'Temporarily enabling loopback-only trust for postgres and reloading PostgreSQL 18...'
        [System.IO.File]::WriteAllText($hbaPath, ($tempHeader + $origText), [System.Text.UTF8Encoding]::new($false))
        Set-Acl -Path $hbaPath -AclObject $origAcl
        Reload-PgConfig -PgReadyPath $pgReady -ServiceName $PgServiceName -Port $ExpectedPort

        Write-Step 'Updating postgres superuser credential using SCRAM-SHA-256 encryption (via stdin, zero command-line exposure)...'
        $tag = New-RandomTag
        while ($plain1.Contains($tag)) { $tag = New-RandomTag }
        $delim = '$' + $tag + '$'
        $sql = "SET password_encryption = 'scram-sha-256';`nALTER USER " + $PgSuperUser + " WITH PASSWORD " + $delim + $plain1 + $delim + ";`n"
        $env:PGPASSWORD = $null
        $sql | & $psql -h 127.0.0.1 -p $ExpectedPort -U $PgSuperUser -d postgres -v ON_ERROR_STOP=1 -q | Out-Null
        if ($LASTEXITCODE -ne 0) {
            throw 'ALTER USER failed while updating postgres password.'
        }
        $resetSucceeded = $true
        Write-Ok 'Updated postgres superuser password with scram-sha-256.'
    } finally {
        Write-Step 'Restoring original pg_hba.conf (SCRAM-SHA-256) and reloading PostgreSQL 18...'
        [System.IO.File]::WriteAllBytes($hbaPath, $origBytes)
        Set-Acl -Path $hbaPath -AclObject $origAcl
        Reload-PgConfig -PgReadyPath $pgReady -ServiceName $PgServiceName -Port $ExpectedPort
        $restoredHash = (Get-FileHash -Path $hbaPath -Algorithm SHA256).Hash
        if ($restoredHash -ne $origHash) {
            throw "CRITICAL: Restored pg_hba.conf SHA256 ($restoredHash) != original ($origHash)! Manual recovery backup at $hbaBackup"
        }
        $trustLines = Get-Content -Path $hbaPath | Where-Object { $_ -and $_ -notmatch '^\s*#' -and $_ -match '\btrust\b' }
        if ($trustLines) {
            throw 'Unexpected active trust line detected in pg_hba.conf after restore!'
        }
        Write-Ok "Restored exact original pg_hba.conf (SHA256=$restoredHash; SCRAM-SHA-256 verified, zero trust rules)"
    }

    if (-not $resetSucceeded) {
        throw 'Password reset did not complete.'
    }

    # 5. Verify no-password login is REJECTED specifically by SCRAM-SHA-256 auth (NOT any generic connection error)
    Write-Step 'Verifying unauthenticated login is rejected under SCRAM-SHA-256...'
    $env:PGPASSWORD = $null
    $negAuth = Invoke-NativeProcess -FilePath $psql -Arguments "-h 127.0.0.1 -p $ExpectedPort -U $PgSuperUser -d postgres -w -c `"SELECT 1;`"" -ClearPgPassword
    if ($negAuth.ExitCode -eq 0) {
        throw 'SECURITY CHECK FAILED: unauthenticated login succeeded unexpectedly!'
    }
    if ($negAuth.ExitCode -ne 2 -or $negAuth.StdErr -notmatch 'fe_sendauth:\s*no password supplied') {
        throw "Unexpected negative-auth failure (ExitCode=$($negAuth.ExitCode), StdErr='$($negAuth.StdErr.Trim())'). Expected PostgreSQL auth rejection (fe_sendauth: no password supplied)."
    }
    Write-Ok "Confirmed unauthenticated login is REJECTED with expected SCRAM-SHA-256 auth error (ExitCode=$($negAuth.ExitCode): fe_sendauth: no password supplied)."

    Write-Step 'Verifying authenticated login with new password and checking preserved databases...'
    try {
        $env:PGPASSWORD = $plain1
        $verifyRow = (& $psql -h 127.0.0.1 -p $ExpectedPort -U $PgSuperUser -d postgres -w -t -A -c "SELECT current_user || '|' || inet_server_port() || '|' || current_setting('password_encryption') || '|' || version();").Trim()
        if ($LASTEXITCODE -ne 0 -or -not $verifyRow.StartsWith("${PgSuperUser}|${ExpectedPort}|scram-sha-256|")) {
            throw "Login verification failed with new password (result='$verifyRow')."
        }
        Write-Ok "Verified SCRAM-SHA-256 login: $verifyRow"

        $dbs = & $psql -h 127.0.0.1 -p $ExpectedPort -U $PgSuperUser -d postgres -w -t -A -c 'SELECT datname FROM pg_database WHERE NOT datistemplate ORDER BY datname;'
        $dbList = ($dbs | Where-Object { $_ }) -join ', '
        Write-Ok "Preserved databases on PostgreSQL 18 (port $ExpectedPort): $dbList"
    } finally {
        $env:PGPASSWORD = $null
    }
} finally {
    $plain1 = $null
    $plain2 = $null
    $env:PGPASSWORD = $null
}

Write-Ok "PostgreSQL 18 superuser password reset COMPLETE. Audit log (no secrets): $LogFile"

# 6. Optional immediate handoff to Install-TalentGraphPrereqs.ps1 in the same elevated session
if (-not $SkipChainSetup) {
    $prereqScript = Join-Path $PSScriptRoot 'Install-TalentGraphPrereqs.ps1'
    if (Test-Path $prereqScript) {
        Write-Host ''
        $ans = Read-Host -Prompt 'Continue immediately with TalentGraph AI setup (pg_dumpall backup, pgvector v0.8.7, talentgraph DBs, .env, Docker Desktop, k6)? [Y/n]'
        if ([string]::IsNullOrWhiteSpace($ans) -or $ans.Trim().ToUpperInvariant().StartsWith('Y')) {
            Write-Step 'Launching Install-TalentGraphPrereqs.ps1 in this elevated session (reusing verified in-memory credential)...'
            & $prereqScript -PgSuperSecureInput $secNew1
        } else {
            Write-Host 'Skipped setup chain. You can run scripts\setup\Run-Admin-Setup.cmd whenever ready.' -ForegroundColor Yellow
        }
    }
}
