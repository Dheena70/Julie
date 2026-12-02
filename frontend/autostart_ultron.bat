@echo off
cd /d "C:\Users\ELCOT\Desktop\PENDING\ultron"
start "UltronNext" /b "C:\Program Files\nodejs\node.exe" "node_modules\next\dist\bin\next" dev --webpack -H 0.0.0.0 -p 3030
start "UltronProxy" /b "C:\Program Files\nodejs\node.exe" "proxy3000.js"
timeout /t 4 /nobreak >nul
start "" "http://localhost:3000"
