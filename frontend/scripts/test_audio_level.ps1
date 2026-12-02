Add-Type -AssemblyName System.Speech
$re = New-Object System.Speech.Recognition.SpeechRecognitionEngine
try {
    $re.SetInputToDefaultAudioDevice()
    $c = New-Object System.Speech.Recognition.Choices
    $c.Add(@('test', 'jarvis'))
    $gb = New-Object System.Speech.Recognition.GrammarBuilder($c)
    $re.LoadGrammar((New-Object System.Speech.Recognition.Grammar($gb)))
    $re.RecognizeAsync([System.Speech.Recognition.RecognizeMode]::Multiple)
    for ($i=0; $i -lt 10; $i++) {
        Start-Sleep -Milliseconds 300
        Write-Host "AudioLevel: $($re.AudioLevel), AudioState: $($re.AudioState), AudioPosition: $($re.AudioPosition)"
    }
} catch {
    Write-Host "Error: $_"
} finally {
    $re.Dispose()
}
