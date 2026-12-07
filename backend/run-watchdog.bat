@echo off
title JARVIS Watchdog - Auto Restart
color 0A

echo ============================================
echo   JARVIS Watchdog Started
echo   Auto-restart enabled
echo ============================================
echo.

:loop
echo [%date% %time%] Starting Jarvis server...
echo.

javac -encoding UTF-8 -d out -cp "lib/*;out" src\main\java\chatbot\*.java src\main\java\chatbot\system\*.java
if %errorlevel% neq 0 (
    echo [ERROR] Compilation failed. Retrying in 10 seconds...
    timeout /t 10 /nobreak >nul
    goto loop
)

java -Xms32m -Xmx384m -cp "out;src/main/resources;lib/*" chatbot.ChatbotServer

echo.
echo [%date% %time%] Jarvis stopped or crashed.
echo Restarting in 5 seconds...
echo.
timeout /t 5 /nobreak >nul
goto loop
