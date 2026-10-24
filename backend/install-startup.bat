@echo off
title JARVIS - Enable Windows Auto-Start
color 0A

echo ========================================================
echo   Setting up J.A.R.V.I.S. Windows Auto-Start
echo ========================================================
echo.

powershell -Command "$WshShell = New-Object -ComObject WScript.Shell; $StartupDir = [System.IO.Path]::Combine($env:APPDATA, 'Microsoft\Windows\Start Menu\Programs\Startup'); $sc1 = $WshShell.CreateShortcut([System.IO.Path]::Combine($StartupDir, 'JarvisServer.lnk')); $sc1.TargetPath = (Get-Item 'start-server-hidden.vbs').FullName; $sc1.WorkingDirectory = (Get-Item '.').FullName; $sc1.Save(); $sc2 = $WshShell.CreateShortcut([System.IO.Path]::Combine($StartupDir, 'JarvisWake.lnk')); $sc2.TargetPath = (Get-Item 'start-wake-hidden.vbs').FullName; $sc2.WorkingDirectory = (Get-Item '.').FullName; $sc2.Save(); Write-Host '[OK] Jarvis Server + Watchdog and Wake Engine installed to Startup!'"

echo.
echo [OK] Auto-start configured successfully.
pause
