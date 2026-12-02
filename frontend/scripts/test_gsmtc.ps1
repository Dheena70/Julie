[Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows.Media.Control, ContentType = WindowsRuntime] | Out-Null
$asyncOp = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()
$mgr = $null
while ($asyncOp.Status -eq "Started") {
    Start-Sleep -Milliseconds 100
}
if ($asyncOp.Status -eq "Completed") {
    $mgr = $asyncOp.GetResults()
    Write-Host "[GSMTC] Manager retrieved successfully!"
    $session = $mgr.GetCurrentSession()
    if ($session) {
        Write-Host "[GSMTC] Active Media Session:" $session.SourceAppUserModelId
        $info = $session.GetPlaybackInfo()
        Write-Host "[GSMTC] Playback Status:" $info.PlaybackStatus
    } else {
        $sessions = $mgr.GetSessions()
        Write-Host "[GSMTC] Total sessions:" $sessions.Count
        foreach ($s in $sessions) {
            Write-Host "   Session:" $s.SourceAppUserModelId
        }
    }
} else {
    Write-Host "[GSMTC] Status:" $asyncOp.Status
}
