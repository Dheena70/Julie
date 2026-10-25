$action = New-ScheduledTaskAction -Execute "wscript.exe" -Argument "C:\Users\ELCOT\Desktop\COMPLETED\chatbot-java\launch.vbs" -WorkingDirectory "C:\Users\ELCOT\Desktop\COMPLETED\chatbot-java"
$trigger = New-ScheduledTaskTrigger -AtLogOn
$settings = New-ScheduledTaskSettingsSet -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries -StartWhenAvailable -Priority 4
Register-ScheduledTask -TaskName "JarvisFastBoot" -Action $action -Trigger $trigger -Settings $settings -Force
Write-Host "JarvisFastBoot Scheduled Task registered successfully with high priority!"
