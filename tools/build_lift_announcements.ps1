# Offline station PA. Run under Windows PowerShell with the two voice packs installed.
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Speech
$pa = [System.Speech.Synthesis.SpeechSynthesizer]::new()
$wav = Join-Path ([IO.Path]::GetTempPath()) ("lift-"+[guid]::NewGuid()+".wav")
$dir = Join-Path $PSScriptRoot '../forge/src/main/resources/assets/immersiveastra/sounds/elevator'
try {
    foreach($locale in @('zh','en')) {
        $voice = if($locale -eq 'zh') { 'zh-CN' } else { 'en-US' }
        $pack = $pa.GetInstalledVoices() | Where-Object { $_.VoiceInfo.Culture.Name -eq $voice -and $_.VoiceInfo.Gender -eq 'Female' } | Select-Object -First 1
        $pa.SelectVoice($pack.VoiceInfo.Name)
        $pa.Rate = 1
        $lines = if($locale -eq 'zh') { @('舱门即将关闭，请站稳。','即将抵达，轨道站。','即将抵达，地面站。') } else { @('Doors closing. Please hold on.','Approaching orbital station.','Approaching ground station.') }
        foreach($i in 0..2) {
            $pa.SetOutputToWaveFile($wav)
            $pa.Speak($lines[$i])
            $pa.SetOutputToNull()
            $file = Join-Path $dir "pa_$($locale)_$i.ogg"
            & ffmpeg -v error -y -i $wav -af 'highpass=f=310,lowpass=f=4300,acompressor=threshold=0.08:ratio=3,aecho=0.85:0.85:56:0.16,loudnorm=I=-18:TP=-2:LRA=8' -ar 44100 -ac 1 -c:a libvorbis -q:a 4 $file
            if ($LASTEXITCODE) { throw 'PA encoding failed' }
        }
    }
} finally {
    $pa.Dispose()
    if (Test-Path -LiteralPath $wav) { Remove-Item -LiteralPath $wav }
}
