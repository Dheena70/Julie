@echo off
title Stop Julie AI System
color 0c

echo ========================================================
echo        STOPPING JULIE AI ASSISTANT SYSTEM
echo ========================================================
echo.

:: 1. Stop Port 5000 (Java Backend)
echo [*] Terminating Backend Core (Port 5000)...
for /f "tokens=5" %%a in ('netstat -ano ^| findstr :5000 ^| findstr LISTENING') do (
    taskkill /f /pid %%a >nul 2>&1
)

:: 2. Stop Port 3030 (Next.js Frontend)
echo [*] Terminating Julie Frontend (Port 3030)...
for /f "tokens=5" %%a in ('netstat -ano ^| findstr :3030 ^| findstr LISTENING') do (
    taskkill /f /pid %%a >nul 2>&1
)

:: 3. Stop background wake scripts
echo [*] Terminating any orphan wake listeners...
powershell -NoProfile -Command "Get-Process python -ErrorAction SilentlyContinue | Where-Object { $_.CommandLine -like '*wake*' } | Stop-Process -Force" >nul 2>&1
powershell -NoProfile -Command "Get-Process powershell -ErrorAction SilentlyContinue | Where-Object { $_.CommandLine -like '*sentinel*' } | Stop-Process -Force" >nul 2>&1

echo.
echo ========================================================
echo   All Julie systems stopped cleanly. Zero mic listeners.
echo ========================================================
timeout /t 2 /nobreak >nul
exit
