Set WshShell = CreateObject("WScript.Shell")
Set fso = CreateObject("Scripting.FileSystemObject")

ultronDir = "C:\Users\ELCOT\Desktop\PENDING\ultron"
sentinelScript = ultronDir & "\scripts\jarvis_windows_sentinel.ps1"

' 1. Check if port 3030 or Next.js is running, launch if not
On Error Resume Next
Set http = CreateObject("MSXML2.ServerXMLHTTP.6.0")
http.open "GET", "http://127.0.0.1:3030/", False
http.setTimeouts 1000, 1000, 1000, 1000
http.send ""
serverRunning = (http.status = 200)
On Error GoTo 0

If Not serverRunning Then
    WshShell.CurrentDirectory = ultronDir
    nodeCmd = """C:\Program Files\nodejs\node.exe"" ""node_modules\next\dist\bin\next"" start -H 127.0.0.1 -p 3030"
    WshShell.Run nodeCmd, 0, False
    WScript.Sleep 1500
End If

' 2. Start Jarvis Windows Voice Sentinel in pure hidden background
psCmd = "powershell.exe -NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File """ & sentinelScript & """"
WshShell.Run psCmd, 0, False
