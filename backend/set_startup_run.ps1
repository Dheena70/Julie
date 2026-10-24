$regPath = "HKCU:\Software\Microsoft\Windows\CurrentVersion\Run"
$name = "JarvisFastBoot"
$value = 'wscript.exe "C:\Users\ELCOT\Desktop\COMPLETED\chatbot-java\launch.vbs"'

Set-ItemProperty -Path $regPath -Name $name -Value $value -Force
$check = Get-ItemProperty -Path $regPath -Name $name
Write-Host "HKCU Run registered successfully:" $check.$name
