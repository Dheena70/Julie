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

javac -d out -cp "lib/*;out" src/main/java/chatbot/*.java
if %errorlevel% neq 0 (
    echo [ERROR] Compilation failed. Retrying in 10 seconds...
    timeout /t 10 /nobreak >nul
    goto loop
)

java -cp "out;lib/*" chatbot.ChatbotServer

echo.
echo [%date% %time%] Jarvis stopped or crashed.
echo Restarting in 5 seconds...
echo.
timeout /t 5 /nobreak >nul
goto loop
