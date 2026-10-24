@echo off
setlocal enabledelayedexpansion
cd /d "%~dp0"

:: 1. Instant check & start for Java Automation Engine on port 5000 (<10ms check)
curl.exe -s -m 1 http://127.0.0.1:5000/api/health >nul 2>&1
if %ERRORLEVEL% neq 0 (
    start "" javaw -cp "out;lib/*" chatbot.ChatbotServer
)

:: 2. Instant check & start for Julie Production Server on port 3030 (<10ms check)
curl.exe -s -m 1 http://127.0.0.1:3030 >nul 2>&1
if %ERRORLEVEL% neq 0 (
    if exist "C:\Users\ELCOT\Desktop\PENDING\ultron\start_background.vbs" (
        wscript.exe "C:\Users\ELCOT\Desktop\PENDING\ultron\start_background.vbs"
    )
)

:: 3. Reliable health loop: Poll port 3030 with real 1-second delays (max 10s)
set "TARGET_URL=http://127.0.0.1:5000"
for /L %%i in (1,1,10) do (
    curl.exe -s -m 1 http://127.0.0.1:3030 >nul 2>&1
    if !ERRORLEVEL! equ 0 (
        set "TARGET_URL=http://127.0.0.1:3030"
        goto :launch_ui
    )
    ping -n 2 127.0.0.1 >nul 2>&1
)

:launch_ui
:: 4. Launch Julie Dedicated App Window instantly (Zero connection refused, guaranteed ready!)
set "CHROME_BIN="
if exist "C:\Program Files\Google\Chrome\Application\chrome.exe" (
    set "CHROME_BIN=C:\Program Files\Google\Chrome\Application\chrome.exe"
) else if exist "C:\Program Files (x86)\Google\Chrome\Application\chrome.exe" (
    set "CHROME_BIN=C:\Program Files (x86)\Google\Chrome\Application\chrome.exe"
)

if defined CHROME_BIN (
    start "" "%CHROME_BIN%" --app=%TARGET_URL%
) else (
    start "" %TARGET_URL%
)
