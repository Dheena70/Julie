@echo off
cd /d "C:\Users\ELCOT\Desktop\PENDING\ultron"
start "UltronNext" /b "C:\Program Files\nodejs\node.exe" "node_modules\next\dist\bin\next" start -H 0.0.0.0 -p 3030
start "UltronProxy" /b "C:\Program Files\nodejs\node.exe" "proxy3000.js"
