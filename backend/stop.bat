@echo off
setlocal
echo Stopping DevBot Java server...
for /f "tokens=5" %%a in ('netstat -aon ^| findstr ":5000" ^| findstr "LISTENING"') do (
    echo Stopping process PID %%a on port 5000...
    taskkill /f /pid %%a >nul 2>&1
)
for /f "tokens=5" %%a in ('netstat -aon ^| findstr ":5001" ^| findstr "LISTENING"') do (
    echo Stopping process PID %%a on port 5001...
    taskkill /f /pid %%a >nul 2>&1
)
taskkill /f /im javaw.exe >nul 2>&1
taskkill /f /im java.exe >nul 2>&1
echo Chatbot server stopped.
timeout /t 1 /nobreak >nul 2>&1
