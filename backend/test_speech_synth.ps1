Add-Type -AssemblyName System.Speech
Add-Type -AssemblyName System.Windows.Forms

$synth = New-Object System.Speech.Synthesis.SpeechSynthesizer
$synth.Rate = 1
$synth.Volume = 100

Write-Host "Testing Speech Synthesis..."
$synth.Speak("Jarvis background neural engine online, Boss!")
Write-Host "Speech Synthesis Test Passed: OK"
