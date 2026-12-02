@echo off
cd /d "%~dp0"
if not exist ".env" (
  echo No .env file found. Copy .env.example to .env and set BRIDGE_TOKEN first.
  echo See README.md for instructions.
  pause
  exit /b 1
)
if not exist "node_modules" (
  echo Installing dependencies for the first time...
  call npm install
)
echo Starting ULTRON Sync server...
echo This lets other devices on your network ^(your laptop, your phone^)
echo mirror ULTRON's locked/standby state live.
echo Keep this window open while you want sync active.
node sync-server.js
pause
