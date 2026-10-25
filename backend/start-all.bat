@echo off
title JARVIS - Full System Launcher
color 0A

echo ========================================================
echo   Launching Complete J.A.R.V.I.S. Iron Man System
echo ========================================================
echo.

echo 1. Starting Jarvis Java Server (Watchdog)...
start "JARVIS Server Watchdog" cmd /k run-watchdog.bat

echo 2. Waiting 4 seconds for server initialization...
timeout /t 4 /nobreak >nul

echo 3. Starting Acoustic Wake Word Listener...
start "JARVIS Wake Word Engine" cmd /k run-wake.bat

echo.
echo ========================================================
echo   [OK] All Systems Nominal!
echo   - Server: http://localhost:5000
echo   - Speak: "Hey Jarvis" anytime to activate!
echo ========================================================
