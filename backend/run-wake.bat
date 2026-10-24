@echo off
cd /d "%~dp0"
title Jarvis Wake Word Engine
color 0B
echo ============================================
echo   [Jarvis] Starting wake word engine...
echo ============================================
echo.
python -u voice\jarvis_wake.py
if %errorlevel% neq 0 (
    echo.
    echo [ERROR] Wake word process stopped.
    pause
)
