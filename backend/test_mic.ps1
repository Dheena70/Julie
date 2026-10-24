Add-Type -AssemblyName System.Speech
$r = $null
try {
    $r = New-Object System.Speech.Recognition.SpeechRecognitionEngine
    $r.SetInputToDefaultAudioDevice()
    Write-Host "MIC_STATUS: SUCCESS"
} catch {
    Write-Host "MIC_STATUS: ERROR - $($_.Exception.Message)"
} finally {
    if ($r -ne $null) { $r.Dispose() }
}
