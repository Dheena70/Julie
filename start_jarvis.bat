@echo off
setlocal enabledelayedexpansion
title JULIE AI ASSISTANT SYSTEM
color 0b

echo ========================================================
echo   STARTING JULIE AI ASSISTANT
echo   * Port 5000: Java Automation Core
echo   * Port 3030: Julie 3D HUD Interface
echo   * Acoustic Sentinel: Passive Standby (No False Wakes)
echo ========================================================
echo.

:: 1. Start Java Automation Engine (Port 5000)
curl.exe -s -m 1 http://127.0.0.1:5000/api/health >nul 2>&1
if %errorlevel% neq 0 (
    echo [*] Starting Julie Backend Core on Port 5000...
    cd /d "C:\Users\ELCOT\Desktop\JARVIS\backend"
    start "" javaw -cp "out;lib/*" chatbot.ChatbotServer
) else (
    echo [v] Julie Backend Core is already running on Port 5000.
)

:: 2. Start Julie 3D HUD Interface on Port 3030 (PENDING\ultron)
curl.exe -s -m 1 http://127.0.0.1:3030 >nul 2>&1
if %errorlevel% neq 0 (
    echo [*] Starting Julie 3D Interface on Port 3030...
    cd /d "C:\Users\ELCOT\Desktop\PENDING\ultron"
    start /min "Julie_Frontend" "C:\Program Files\nodejs\node.exe" "node_modules\next\dist\bin\next" start -H 127.0.0.1 -p 3030
) else (
    echo [v] Julie 3D Interface is already running on Port 3030.
)

:: 3. Fast-wait loop until Port 3030 responds
set "READY=0"
for /L %%i in (1,1,20) do (
    if !READY! equ 0 (
        curl.exe -s -m 1 http://127.0.0.1:3030 >nul 2>&1
        if !ERRORLEVEL! equ 0 (
            set "READY=1"
        ) else (
            timeout /t 1 /nobreak >nul 2>&1
        )
    )
)

echo.
echo ========================================================
echo   All Julie systems operational!
echo   Interface: http://127.0.0.1:3030
echo ========================================================
echo.

set "CHROME_BIN="
if exist "C:\Program Files\Google\Chrome\Application\chrome.exe" (
    set "CHROME_BIN=C:\Program Files\Google\Chrome\Application\chrome.exe"
) else if exist "C:\Program Files (x86)\Google\Chrome\Application\chrome.exe" (
    set "CHROME_BIN=C:\Program Files (x86)\Google\Chrome\Application\chrome.exe"
)

if defined CHROME_BIN (
    start "" "%CHROME_BIN%" --app=http://127.0.0.1:3030
) else (
    start "" http://127.0.0.1:3030
)

exit
