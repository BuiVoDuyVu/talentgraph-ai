@echo off
setlocal
echo ============================================================================
echo TalentGraph AI — Safe PostgreSQL 18 Superuser Password Reset (UAC Required)
echo ============================================================================
echo This launcher requests standard Windows Administrator UAC confirmation to:
echo   1. Verify PostgreSQL 18 instance and port 5432 (no cluster deletion)
echo   2. Back up pg_hba.conf byte-for-byte with SHA-256 verification
echo   3. Reset postgres password using hidden input + SCRAM-SHA-256
echo   4. Restore exact original pg_hba.conf and verify login + preserved DBs
echo   5. Optionally chain straight into TalentGraph AI setup (pgvector + Docker)
echo.
powershell.exe -NoProfile -Command "Start-Process -FilePath 'powershell.exe' -Verb RunAs -ArgumentList @('-NoProfile','-ExecutionPolicy','Bypass','-NoExit','-File','%~dp0Reset-PostgresPassword.ps1')"
endlocal
