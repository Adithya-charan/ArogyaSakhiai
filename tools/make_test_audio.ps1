# Speaks the device-test phrases with the English voices that come with Windows.
# Run from the project root:  powershell -File tools/make_test_audio.ps1
# Writes models/work/test-audio, which only the Android device tests read.
$ErrorActionPreference = 'Stop'
$out = Join-Path (Split-Path $PSScriptRoot -Parent) 'models/work/test-audio'
New-Item -ItemType Directory -Force $out | Out-Null

Add-Type -AssemblyName System.Runtime.WindowsRuntime
$null = [Windows.Media.SpeechSynthesis.SpeechSynthesizer, Windows.Media.SpeechSynthesis, ContentType = WindowsRuntime]
$asTask = [System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
    $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and
    $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'
} | Select-Object -First 1

# Commands, spoken by the Indian English voices only.
$commands = [ordered]@{
    'cmd_visits'    = "Show today's visits"
    'cmd_reading'   = 'Record blood pressure one fifty by hundred'
    'cmd_diabetes'  = 'Show families with diabetes'
    'cmd_breathing' = 'The baby is not breathing'
    'cmd_bleeding'  = 'She is bleeding heavily'
    'cmd_dark'      = 'Turn on dark mode'
}
# The wake phrase, by every English voice at three speeds.
$wake = [ordered]@{
    'wake_alone'   = 'Hey Vaani'
    'wake_command' = 'Hey Vaani, show my visits'
    'wake_ask'     = 'Hey Vaani, the baby has a fever'
}
# Speech that must not wake the app, including near misses.
$other = [ordered]@{
    'nowake_rani'   = 'Hey Rani, good morning'
    'nowake_vinay'  = 'Hey Vinay, come here'
    'nowake_honey'  = 'The mother gave the baby some honey'
    'nowake_van'    = 'They came in a van yesterday'
    'nowake_money'  = 'They want to save money for the delivery'
    'nowake_many'   = 'How many families live in this village'
    'nowake_vomit'  = 'Is she having vomiting or fever'
    'nowake_heavy'  = 'He has a very heavy cough every evening'
    'nowake_visit'  = 'We will visit the house on Monday morning'
    'nowake_tablet' = 'Give her the iron tablets after food'
}

$synth = New-Object Windows.Media.SpeechSynthesis.SpeechSynthesizer
$voices = [Windows.Media.SpeechSynthesis.SpeechSynthesizer]::AllVoices | Where-Object { $_.Language -like 'en-*' }
if (-not ($voices | Where-Object { $_.Language -eq 'en-IN' })) { throw 'No Indian English voice is installed in Windows.' }

function Save-Speech([string]$text, [double]$rate, [string]$name) {
    $synth.Options.SpeakingRate = $rate
    $operation = $synth.SynthesizeTextToStreamAsync($text)
    $task = $asTask.MakeGenericMethod([Windows.Media.SpeechSynthesis.SpeechSynthesisStream]).Invoke($null, @($operation))
    $task.Wait() | Out-Null
    $stream = [System.IO.WindowsRuntimeStreamExtensions]::AsStreamForRead($task.Result)
    $file = [IO.File]::Create((Join-Path $out "$name.wav"))
    try { $stream.CopyTo($file) } finally { $file.Close() }
}

foreach ($voice in $voices) {
    $synth.Voice = $voice
    $who = ($voice.DisplayName -split ' ')[-1].ToLower()
    foreach ($name in $wake.Keys) {
        foreach ($speed in 85, 100, 115) { Save-Speech $wake[$name] ($speed / 100) "${name}_${who}_$speed" }
    }
    foreach ($name in $other.Keys) { Save-Speech $other[$name] 1.0 "${name}_$who" }
    if ($voice.Language -eq 'en-IN') {
        foreach ($name in $commands.Keys) { Save-Speech $commands[$name] 1.0 "${name}_$who" }
    }
    Write-Output "$($voice.DisplayName): done"
}
