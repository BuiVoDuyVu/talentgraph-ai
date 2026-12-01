@echo off
setlocal
echo ============================================================================
echo TalentGraph AI — Official Local Prerequisites Setup (UAC Elevation Required)
echo ============================================================================
echo This launcher requests standard Windows Administrator UAC confirmation to:
echo   1. Back up existing PostgreSQL 18 databases (pg_dumpall)
echo   2. Compile and install official pgvector v0.8.7 for PostgreSQL 18.0
echo   3. Create isolated talentgraph_local / talentgraph_test DBs and local .env
echo   4. Install Docker Desktop Personal (Free, WSL2) and Grafana k6 (Free)
echo.
powershell.exe -NoProfile -Command "Start-Process -FilePath 'powershell.exe' -Verb RunAs -ArgumentList @('-NoProfile','-ExecutionPolicy','Bypass','-NoExit','-File','%~dp0Install-TalentGraphPrereqs.ps1')"
endlocal
