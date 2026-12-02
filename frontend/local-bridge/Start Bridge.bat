@echo off
cd /d "%~dp0"
if not exist ".env" (
  echo No .env file found. Copy .env.example to .env and set BRIDGE_TOKEN first.
  echo See README.md for instructions.
  pause
  exit /b 1
)
echo Starting ULTRON Local Bridge...
echo Keep this window open while you want ULTRON to have OS access.
echo Close it any time to revoke that access instantly.
node server.js
pause
