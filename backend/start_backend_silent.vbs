Set WshShell = CreateObject("WScript.Shell")
WshShell.CurrentDirectory = "C:\Users\ELCOT\Desktop\JARVIS\backend"
WshShell.Run "javaw -cp ""out;lib/*"" chatbot.ChatbotServer", 0, False
