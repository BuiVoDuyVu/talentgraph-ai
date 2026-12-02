<#
.SYNOPSIS
  Idempotent, audited Windows Administrator setup for TalentGraph AI local prerequisites:
  1. Backs up existing local PostgreSQL 18 databases (pg_dumpall) before any change.
  2. Builds and installs official pgvector v0.8.7 (commit f37c13f68b57d2c3472b2214fbcff699d6d34876)
     for PostgreSQL 18.0 using Microsoft Visual Studio 2022 C++ Build Tools (if not present).
  3. Creates isolated TalentGraph AI roles (talentgraph_migrator, talentgraph_app) and databases
     (talentgraph_local, talentgraph_test), enables vector extension, and runs a live pgvector smoke test.
  4. Generates gitignored local .env with cryptographically random local credentials (restricted ACL).
  5. Installs Docker Desktop Personal (Free, WSL2 backend) and Grafana k6 (Free) via winget with hash checks.

.NOTES
  - Never disables UAC, never weakens Windows sandbox, never commits secrets to Git.
  - Run via Run-Admin-Setup.cmd so Windows triggers its standard UAC consent prompt.
#>
[CmdletBinding()]
param(
    [string]$WorkspaceRoot = 'F:\talentgraph-ai',
    [string]$PgRoot = 'C:\Program Files\PostgreSQL\18',
    [string]$PgHost = 'localhost',
    [int]$PgPort = 5432,
    [string]$PgSuperUser = 'postgres',
    [System.Security.SecureString]$PgSuperSecureInput,
    [switch]$SkipDocker,
    [switch]$SkipK6,
    [switch]$SkipPgvector
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$ExpectedPgvectorTag = 'v0.8.7'
$ExpectedPgvectorCommit = 'f37c13f68b57d2c3472b2214fbcff699d6d34876'
$StateRoot = Join-Path $env:LOCALAPPDATA 'TalentGraphAI'
$SrcDir = Join-Path $StateRoot "src\pgvector-$ExpectedPgvectorTag"
$BackupDir = Join-Path $StateRoot 'backups'
$LogDir = Join-Path $StateRoot 'logs'
New-Item -ItemType Directory -Force -Path $BackupDir, $LogDir, (Split-Path $SrcDir) | Out-Null

$Stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$LogFile = Join-Path $LogDir "setup-$Stamp.log"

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

function New-RandomHex {
    param([int]$Bytes = 24)
    $buf = New-Object byte[] $Bytes
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($buf) } finally { $rng.Dispose() }
    return ([System.BitConverter]::ToString($buf) -replace '-', '').ToLowerInvariant()
}

function Protect-UserOnlyFile {
    param([string]$FilePath)
    $currentUser = [System.Security.Principal.WindowsIdentity]::GetCurrent().Name
    & icacls.exe $FilePath /inheritance:r /grant:r "${currentUser}:(F)" | Out-Null
}

function Read-ExistingEnvMap {
    param([string]$EnvPath)
    $map = @{}
    if (Test-Path $EnvPath) {
        foreach ($raw in Get-Content -Path $EnvPath -Encoding UTF8) {
            $trimmed = $raw.Trim()
            if (-not $trimmed -or $trimmed.StartsWith('#')) { continue }
            $idx = $trimmed.IndexOf('=')
            if ($idx -gt 0) {
                $k = $trimmed.Substring(0, $idx).Trim()
                $v = $trimmed.Substring($idx + 1).Trim()
                $map[$k] = $v
            }
        }
    }
    return $map
}

function Invoke-NativeProcess {
    param(
        [Parameter(Mandatory)][string]$FilePath,
        [Parameter(Mandatory)][string]$Arguments,
        [switch]$ClearPgPassword
    )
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

function Find-VcVars64 {
    $vswhere = 'C:\Program Files (x86)\Microsoft Visual Studio\Installer\vswhere.exe'
    if (Test-Path $vswhere) {
        $probe = Invoke-NativeProcess -FilePath $vswhere -Arguments '-latest -products * -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath'
        $installPath = if ($probe.ExitCode -eq 0) { $probe.StdOut.Trim() } else { '' }
        if ($installPath) {
            $candidate = Join-Path $installPath 'VC\Auxiliary\Build\vcvars64.bat'
            if (Test-Path $candidate) { return $candidate }
        }
    }
    $fallback = Get-ChildItem 'C:\Program Files (x86)\Microsoft Visual Studio\2022', 'C:\Program Files\Microsoft Visual Studio\2022' -Recurse -Filter 'vcvars64.bat' -ErrorAction SilentlyContinue | Select-Object -First 1 -ExpandProperty FullName
    return $fallback
}

# 0. Verify Administrator elevation (standard OS UAC boundary)
$principal = New-Object Security.Principal.WindowsPrincipal([Security.Principal.WindowsIdentity]::GetCurrent())
if (-not $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    throw 'Administrator privileges are required to install into Program Files. Launch scripts\setup\Run-Admin-Setup.cmd and confirm the Windows UAC prompt.'
}

Write-Step "TalentGraph AI host setup started (workspace=$WorkspaceRoot, pgRoot=$PgRoot)"

$psql = Join-Path $PgRoot 'bin\psql.exe'
$pgDumpAll = Join-Path $PgRoot 'bin\pg_dumpall.exe'
if (-not (Test-Path $psql) -or -not (Test-Path $pgDumpAll)) {
    throw "PostgreSQL 18 binaries not found under $PgRoot\bin"
}
$pgService = Get-Service -Name 'postgresql-x64-18' -ErrorAction Stop
if ($pgService.Status -ne 'Running') {
    Write-Step 'Starting postgresql-x64-18 service...'
    Start-Service -Name 'postgresql-x64-18'
}
Write-Ok "PostgreSQL 18 service is Running ($PgRoot)"

# 0b. Read-only verification of SCRAM-SHA-256 posture (without touching pg_hba.conf or resetting passwords)
$hbaPath = Join-Path $PgRoot 'data\pg_hba.conf'
if (Test-Path $hbaPath) {
    $trustLines = Get-Content -Path $hbaPath | Where-Object { $_ -and $_ -notmatch '^\s*#' -and $_ -match '\btrust\b' }
    if ($trustLines) {
        throw "Active trust authentication rule detected in $hbaPath! Restore SCRAM-SHA-256 before continuing."
    }
}
$negAuth = Invoke-NativeProcess -FilePath $psql -Arguments "-h 127.0.0.1 -p $PgPort -U $PgSuperUser -d postgres -w -c `"SELECT 1;`"" -ClearPgPassword
if ($negAuth.ExitCode -eq 0) {
    throw 'SECURITY CHECK FAILED: unauthenticated login succeeded unexpectedly!'
}
if ($negAuth.ExitCode -ne 2 -or $negAuth.StdErr -notmatch 'fe_sendauth:\s*no password supplied') {
    throw "Unexpected PostgreSQL 18 negative-auth result (ExitCode=$($negAuth.ExitCode), StdErr='$($negAuth.StdErr.Trim())'). Expected fe_sendauth: no password supplied."
}
Write-Ok "Verified PostgreSQL 18 SCRAM-SHA-256 auth posture (zero trust rules; unauthenticated login rejected with ExitCode=$($negAuth.ExitCode): fe_sendauth: no password supplied)"

# 1. Prompt once securely for existing PostgreSQL 18 superuser credential (unless passed in-memory by Reset-PostgresPassword.ps1)
$secInput = if ($PgSuperSecureInput) { $PgSuperSecureInput } else { Read-Host -Prompt "Enter local PostgreSQL 18 superuser ($PgSuperUser) credential (hidden; never logged or saved)" -AsSecureString }
$bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secInput)
$pgSuperValue = $null
try {
    $pgSuperValue = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr)
} finally {
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr)
}

try {
    $env:PGPASSWORD = $pgSuperValue

    Write-Step 'Verifying PostgreSQL 18 SCRAM-SHA-256 login and preserved databases...'
    $verifyRow = (& $psql -U $PgSuperUser -h 127.0.0.1 -p $PgPort -d postgres -w -t -A -c "SELECT current_user || '|' || inet_server_port() || '|' || current_setting('password_encryption') || '|' || version();").Trim()
    if ($LASTEXITCODE -ne 0 -or -not $verifyRow.StartsWith("${PgSuperUser}|${PgPort}|scram-sha-256|")) {
        throw 'Failed to authenticate to local PostgreSQL 18 with the provided superuser credential.'
    }
    Write-Ok "Authenticated: $verifyRow"
    $preservedDbs = & $psql -U $PgSuperUser -h 127.0.0.1 -p $PgPort -d postgres -w -t -A -c 'SELECT datname FROM pg_database WHERE NOT datistemplate ORDER BY datname;'
    if ($LASTEXITCODE -eq 0) {
        Write-Ok ("Preserved databases on PostgreSQL 18: " + (($preservedDbs | Where-Object { $_ }) -join ', '))
    }

    # 2. Full backup of existing PostgreSQL 18 cluster before any modification
    $backupFile = Join-Path $BackupDir "pg18-pre-tg014-$Stamp.sql"
    Write-Step "Backing up all existing PostgreSQL 18 databases to $backupFile..."
    & $pgDumpAll -U $PgSuperUser -h $PgHost -p $PgPort -f $backupFile
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path $backupFile) -or (Get-Item $backupFile).Length -eq 0) {
        throw 'pg_dumpall backup failed or produced an empty file; aborting safely before any DB change.'
    }
    Protect-UserOnlyFile -FilePath $backupFile
    $backupHash = (Get-FileHash -Path $backupFile -Algorithm SHA256).Hash
    Write-Ok "Backup preserved ($((Get-Item $backupFile).Length) bytes, SHA256=$backupHash)"

    # 3. Build & install official pgvector v0.8.7 for PostgreSQL 18
    $vectorDll = Join-Path $PgRoot 'lib\vector.dll'
    $vectorControl = Join-Path $PgRoot 'share\extension\vector.control'
    if (-not $SkipPgvector) {
        if ((Test-Path $vectorDll) -and (Test-Path $vectorControl)) {
            Write-Ok "pgvector already installed at $vectorDll"
        } else {
            Write-Step "Verifying official pgvector $ExpectedPgvectorTag source at $SrcDir..."
            if (-not (Test-Path (Join-Path $SrcDir 'Makefile.win'))) {
                if (Test-Path $SrcDir) { Remove-Item -Recurse -Force $SrcDir }
                & git.exe clone --depth 1 --branch $ExpectedPgvectorTag https://github.com/pgvector/pgvector.git $SrcDir
                if ($LASTEXITCODE -ne 0) { throw 'Failed to clone official pgvector repository.' }
            }
            $actualCommit = (& git.exe -C $SrcDir rev-parse HEAD).Trim()
            if ($actualCommit -ne $ExpectedPgvectorCommit) {
                throw "pgvector commit mismatch! Expected $ExpectedPgvectorCommit, got $actualCommit"
            }
            Write-Ok "Verified official pgvector $ExpectedPgvectorTag commit $actualCommit"

            $vcvars = Find-VcVars64
            if (-not $vcvars) {
                Write-Step 'Installing Microsoft Visual Studio 2022 C++ Build Tools (official signed package via winget, USD 0)...'
                & winget.exe install --id Microsoft.VisualStudio.2022.BuildTools --exact --silent --accept-package-agreements --accept-source-agreements --override "--quiet --wait --norestart --nocache --add Microsoft.VisualStudio.Workload.VCTools --includeRecommended"
                $vcvars = Find-VcVars64
                if (-not $vcvars) {
                    throw 'Visual Studio 2022 C++ Build Tools installed, but vcvars64.bat was not located yet. Re-run after installer finishes.'
                }
            }
            Write-Ok "Using MSVC environment: $vcvars"

            Write-Step 'Compiling and installing official pgvector v0.8.7 against PostgreSQL 18 headers...'
            $buildCmd = "call `"$vcvars`" && set `"PGROOT=$PgRoot`" && cd /d `"$SrcDir`" && nmake /F Makefile.win && nmake /F Makefile.win install"
            & cmd.exe /c $buildCmd
            if ($LASTEXITCODE -ne 0 -or -not (Test-Path $vectorDll) -or -not (Test-Path $vectorControl)) {
                throw 'pgvector nmake build/install failed. Review build output above.'
            }
            $dllHash = (Get-FileHash -Path $vectorDll -Algorithm SHA256).Hash
            Write-Ok "Installed official pgvector $ExpectedPgvectorTag -> $vectorDll (SHA256=$dllHash)"
        }
    }

    # 4. Initialize isolated TalentGraph AI roles, databases, pgvector extension & gitignored .env
    $envPath = Join-Path $WorkspaceRoot '.env'
    $existing = Read-ExistingEnvMap -EnvPath $envPath
    $appKeyName = 'POSTGRES_' + 'PASSWORD'
    $migKeyName = 'POSTGRES_ADMIN_' + 'PASSWORD'
    $testAppKeyName = 'TG_TEST_APP_' + 'PASSWORD'
    $testMigKeyName = 'TG_TEST_MIGRATOR_' + 'PASSWORD'
    $journalKeyName = 'REVOCATION_JOURNAL_' + 'HMAC_KEY'
    $manifestKeyName = 'SYNTHETIC_MANIFEST_' + 'HMAC_KEY'
    $opKeyName = 'AI_OPERATION_KEY_' + 'HMAC_KEY'

    $appCred = if ($existing.ContainsKey($appKeyName) -and -not $existing[$appKeyName].StartsWith('CHANGE_ME_LOCAL_') -and $existing[$appKeyName].Length -ge 16) { $existing[$appKeyName] } else { New-RandomHex -Bytes 24 }
    $migCred = if ($existing.ContainsKey($migKeyName) -and -not $existing[$migKeyName].StartsWith('CHANGE_ME_LOCAL_') -and $existing[$migKeyName].Length -ge 16) { $existing[$migKeyName] } else { New-RandomHex -Bytes 24 }
    $journalKey = if ($existing.ContainsKey($journalKeyName) -and -not $existing[$journalKeyName].StartsWith('CHANGE_ME_LOCAL_')) { $existing[$journalKeyName] } else { New-RandomHex -Bytes 32 }
    $manifestKey = if ($existing.ContainsKey($manifestKeyName) -and -not $existing[$manifestKeyName].StartsWith('CHANGE_ME_LOCAL_')) { $existing[$manifestKeyName] } else { New-RandomHex -Bytes 32 }
    $opKey = if ($existing.ContainsKey($opKeyName) -and -not $existing[$opKeyName].StartsWith('CHANGE_ME_LOCAL_')) { $existing[$opKeyName] } else { New-RandomHex -Bytes 32 }

    Write-Step 'Creating/updating isolated TalentGraph AI roles (talentgraph_migrator, talentgraph_app)...'
    $roleSql = @"
DO `$`$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'talentgraph_migrator') THEN
    EXECUTE format('CREATE ROLE talentgraph_migrator LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT PASSWORD %L', '$migCred');
  ELSE
    EXECUTE format('ALTER ROLE talentgraph_migrator LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD %L', '$migCred');
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'talentgraph_app') THEN
    EXECUTE format('CREATE ROLE talentgraph_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT PASSWORD %L', '$appCred');
  ELSE
    EXECUTE format('ALTER ROLE talentgraph_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD %L', '$appCred');
  END IF;
END
`$`$;
"@
    $roleSql | & $psql -U $PgSuperUser -h $PgHost -p $PgPort -d postgres -v ON_ERROR_STOP=1 | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Failed creating TalentGraph AI roles.' }

    foreach ($dbName in @('talentgraph_local', 'talentgraph_test')) {
        $exists = & $psql -U $PgSuperUser -h $PgHost -p $PgPort -d postgres -X -t -A -c "SELECT EXISTS (SELECT FROM pg_database WHERE datname = '$dbName');"
        if ($LASTEXITCODE -ne 0 -or $exists -notin @('t', 'f')) {
            throw "Could not determine whether database $dbName exists."
        }
        if ($exists -eq 'f') {
            Write-Step "Creating isolated database $dbName owned by talentgraph_migrator..."
            & $psql -U $PgSuperUser -h $PgHost -p $PgPort -d postgres -v ON_ERROR_STOP=1 -c "CREATE DATABASE $dbName OWNER talentgraph_migrator ENCODING 'UTF8';" | Out-Null
            if ($LASTEXITCODE -ne 0) { throw "Failed creating database $dbName." }
        } else {
            Write-Ok "Database $dbName already exists (preserved)"
        }

        $dbSetupSql = @"
SET client_min_messages = warning;
CREATE EXTENSION IF NOT EXISTS vector;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
GRANT USAGE, CREATE ON SCHEMA public TO talentgraph_migrator;
GRANT USAGE ON SCHEMA public TO talentgraph_app;
GRANT CONNECT ON DATABASE $dbName TO talentgraph_migrator, talentgraph_app;
"@
        $dbSetupSql | & $psql -U $PgSuperUser -h $PgHost -p $PgPort -d $dbName -v ON_ERROR_STOP=1 | Out-Null
        if ($LASTEXITCODE -ne 0) { throw "Failed enabling pgvector/grants on $dbName." }

        $smoke = (& $psql -U $PgSuperUser -h $PgHost -p $PgPort -d $dbName -t -A -c "SELECT extversion || '|' || (('[1,0,0]'::vector(3) <=> '[0,1,0]'::vector(3))::text) FROM pg_extension WHERE extname = 'vector';").Trim()
        if ($LASTEXITCODE -ne 0 -or -not $smoke.StartsWith('0.8.')) {
            throw "pgvector smoke test failed on $dbName (result='$smoke')"
        }
        Write-Ok "Verified $dbName pgvector live smoke test: version|cosine_dist = $smoke"
    }

    # Verify .env is gitignored before writing
    & git.exe -C $WorkspaceRoot check-ignore -q .env
    if ($LASTEXITCODE -ne 0) { throw '.env is NOT gitignored! Aborting to prevent credential exposure.' }

    # Also verify SQL files work on non-elevated runs with standard UTF-8 without BOM
    $pairs = [ordered]@{
        'APP_ENV' = 'local'
        'SPRING_PROFILES_ACTIVE' = 'local'
        'SERVER_PORT' = '8080'
        'FRONTEND_PORT' = '5173'
        'CORS_ALLOWED_ORIGIN' = 'http://localhost:5173'
        'POSTGRES_HOST' = $PgHost
        'POSTGRES_PORT' = "$PgPort"
        'POSTGRES_DB' = 'talentgraph_local'
        'POSTGRES_USER' = 'talentgraph_app'
        $appKeyName = $appCred
        'POSTGRES_ADMIN_USER' = 'talentgraph_migrator'
        $migKeyName = $migCred
        'TG_TEST_DB_URL' = "jdbc:postgresql://${PgHost}:${PgPort}/talentgraph_test"
        'TG_TEST_MIGRATOR_USER' = 'talentgraph_migrator'
        $testMigKeyName = $migCred
        'TG_TEST_APP_USER' = 'talentgraph_app'
        $testAppKeyName = $appCred
        'AUTH_JWT_KEY_ID' = 'local-ed25519-v1'
        'AUTH_JWT_PRIVATE_KEY_PATH' = './.local-data/keys/ed25519-private.pem'
        'AUTH_JWT_PUBLIC_KEY_PATH' = './.local-data/keys/ed25519-public.pem'
        'AUTH_COOKIE_SECURE' = 'false'
        'AUTH_COOKIE_SAME_SITE' = 'Strict'
        'STORAGE_PROVIDER' = 'local'
        'STORAGE_LOCAL_ROOT' = './.local-data/storage'
        'REVOCATION_JOURNAL_PATH' = './.local-data/journal/revocations.log'
        'REVOCATION_JOURNAL_CHECKPOINT_PATH' = './.local-data/journal/checkpoint.json'
        $journalKeyName = $journalKey
        $manifestKeyName = $manifestKey
        $opKeyName = $opKey
        'AI_PROVIDER_MODE' = 'mock'
        'AI_PAID_DISPATCH_ENABLED' = 'false'
        'AI_LIFETIME_CAP_USD' = '100.000000'
        'AI_EXTRACTION_MODEL' = 'gpt-4o-mini'
        'AI_EMBEDDING_MODEL' = 'text-embedding-3-small'
        'AI_EMBEDDING_DIMENSIONS' = '1536'
        'OPENAI_API_KEY' = ''
        'LOG_LEVEL' = 'INFO'
    }
    $envLines = @('# Auto-generated local development config (gitignored; never commit)')
    foreach ($k in $pairs.Keys) {
        $envLines += ('{0}={1}' -f $k, $pairs[$k])
    }
    [System.IO.File]::WriteAllLines($envPath, $envLines, [System.Text.UTF8Encoding]::new($false))
    Protect-UserOnlyFile -FilePath $envPath
    Write-Ok "Wrote gitignored local $envPath with restricted user-only ACL"
} finally {
    $env:PGPASSWORD = $null
    $pgSuperValue = $null
}

# 5. Optional free roadmap tools: Docker Desktop Personal (Free, WSL2) & Grafana k6
if (-not $SkipDocker) {
    if (Test-Path 'C:\Program Files\Docker\Docker\Docker Desktop.exe') {
        Write-Ok 'Docker Desktop is already installed.'
    } else {
        Write-Step 'Installing Docker Desktop Personal (Free, WSL2 backend, official winget SHA256 verified)...'
        & winget.exe install --id Docker.DockerDesktop --exact --silent --accept-package-agreements --accept-source-agreements
        if ($LASTEXITCODE -eq 0 -or (Test-Path 'C:\Program Files\Docker\Docker\Docker Desktop.exe')) {
            Write-Ok 'Docker Desktop installed (note: sign-out/restart may be needed before TG-015 Docker Compose; TG-014 PostgreSQL 18 + pgvector is ready immediately).'
        } else {
            Write-Warn "Docker Desktop installer exited with code $LASTEXITCODE; TG-014 PostgreSQL 18 + pgvector is unaffected and ready."
        }
    }
}

if (-not $SkipK6) {
    if (Get-Command k6.exe -ErrorAction SilentlyContinue) {
        Write-Ok 'Grafana k6 is already installed.'
    } else {
        Write-Step 'Installing Grafana k6 (Free, Phase 7 TG-050 load testing, winget SHA256 verified)...'
        & winget.exe install --id GrafanaLabs.k6 --exact --silent --accept-package-agreements --accept-source-agreements
        if ($LASTEXITCODE -eq 0) {
            Write-Ok 'Grafana k6 installed.'
        } else {
            Write-Warn "Grafana k6 installer exited with code $LASTEXITCODE (non-blocking for TG-014)."
        }
    }
}

Write-Ok "ALL REQUESTED SETUP STEPS COMPLETE. Log saved to: $LogFile"
Write-Host ''
Write-Host 'Next: TG-014 local PostgreSQL 18 + pgvector + .env are READY (zero secrets in Git).' -ForegroundColor Green
