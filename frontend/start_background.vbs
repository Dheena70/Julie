Set WshShell = CreateObject("WScript.Shell")
WshShell.CurrentDirectory = "C:\Users\ELCOT\Desktop\PENDING\ultron"
WshShell.Run """C:\Program Files\nodejs\node.exe"" ""node_modules\next\dist\bin\next"" start -H 127.0.0.1 -p 3030", 0, False
WshShell.Run """C:\Program Files\nodejs\node.exe"" ""C:\Users\ELCOT\Desktop\PENDING\ultron\proxy3000.js""", 0, False
WshShell.Run "powershell.exe -NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File ""C:\Users\ELCOT\Desktop\PENDING\ultron\scripts\jarvis_windows_sentinel.ps1""", 0, False
