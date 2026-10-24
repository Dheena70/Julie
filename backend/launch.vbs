Set WshShell = CreateObject("WScript.Shell")
WshShell.CurrentDirectory = "C:\Users\ELCOT\Desktop\JARVIS\backend"
WshShell.Run "cmd.exe /c launch.bat", 0, False
