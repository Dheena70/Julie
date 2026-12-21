$ErrorActionPreference = 'SilentlyContinue'
$backendDir = 'C:\Users\ELCOT\Desktop\JARVIS\backend'
$sentinelDir = 'C:\Users\ELCOT\Desktop\JARVIS\backend\voice'

$healthy = $false
try {
    $res = Invoke-RestMethod -Uri 'http://127.0.0.1:5000/api/health' -TimeoutSec 2
    if ($res -and $res.status -eq 'ok') { $healthy = $true }
} catch {}

if (-not $healthy) {
    $existing = Get-CimInstance Win32_Process | Where-Object {
        ($_.Name -eq 'java.exe' -or $_.Name -eq 'javaw.exe') -and $_.CommandLine -like '*chatbot.ChatbotServer*'
    }
    if (-not $existing) {
        $javaw = (Get-Command javaw.exe -ErrorAction SilentlyContinue).Source
        if (-not $javaw) { $javaw = 'javaw' }
        Start-Process -FilePath $javaw `
            -ArgumentList '-cp', 'out;lib/*', 'chatbot.ChatbotServer' `
            -WorkingDirectory $backendDir `
            -WindowStyle Hidden `
            -RedirectStandardOutput "$backendDir\temp\chatbot_stdout.log" `
            -RedirectStandardError "$backendDir\temp\chatbot_stderr.log"
    }
}

$sentinel = Get-Process -Name JarvisSecuritySentinel -ErrorAction SilentlyContinue
if (-not $sentinel) {
    $exe = "$sentinelDir\JarvisSecuritySentinel.exe"
    if (Test-Path $exe) {
        Start-Process -FilePath $exe -ArgumentList '--logon' -WorkingDirectory $sentinelDir -WindowStyle Hidden
    }
}
