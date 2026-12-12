# Generate original 32px orbital equipment sprites from integer geometry.
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing
$root = Join-Path $PSScriptRoot '../forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra/textures'
function New-FieldCanvas {
    $script:canvas = [Drawing.Bitmap]::new(32, 32)
    $script:draw = [Drawing.Graphics]::FromImage($canvas)
}
function Set-FieldRect($x,$y,$w,$h,$color) {
    $brush = [Drawing.SolidBrush]::new([Drawing.ColorTranslator]::FromHtml("#$color"))
    $draw.FillRectangle($brush,[int]$x,[int]$y,[int]$w,[int]$h)
    $brush.Dispose()
}
function Write-FieldSprite($name) {
    $draw.Dispose()
    $canvas.Save((Join-Path $root "$name.png"),[Drawing.Imaging.ImageFormat]::Png)
    $canvas.Dispose()
}
function Add-FieldRing($x,$y,$r,$width,$color) {
    for ($a=-$r; $a -le $r; $a++) {
        for ($b=-$r; $b -le $r; $b++) {
            $d = [Math]::Sqrt($a*$a+$b*$b)
            if ($d -le $r -and $d -gt ($r-$width)) { Set-FieldRect ($x+$a) ($y+$b) 1 1 $color }
        }
    }
}
function Add-FieldShell($tier) {
    $trim = @('DBC576','A795D6','69ACD2','EE99BE')[$tier]
    Set-FieldRect 0 0 32 32 172331
    Set-FieldRect 1 1 30 30 445264
    Set-FieldRect 1 1 29 29 B9C9D2
    Set-FieldRect 2 2 28 28 788B9A
    Set-FieldRect 3 3 26 26 576C80
    Set-FieldRect 4 4 24 24 1A2536
    Set-FieldRect 5 5 22 22 314255
    Set-FieldRect 6 6 20 20 182536
    foreach ($x in 2,27) {
        foreach ($y in 2,27) {
            Set-FieldRect $x $y 3 3 293847
            Set-FieldRect $x $y 2 2 B2C4D0
        }
    }
    foreach ($x in 1,29) { Set-FieldRect $x 7 2 18 $trim }
    foreach ($x in 9,17) { Set-FieldRect $x 1 6 2 314255 }
    for ($i=0;$i -le $tier;$i++) { Set-FieldRect (13-2*$tier+4*$i) 28 3 2 $trim }
}
foreach ($tier in 0..3) {
    $suffix = @('','_ev','_iv','_luv')[$tier]
    New-FieldCanvas
    Add-FieldShell $tier
    foreach ($y in 8,12,16,20) {
        Set-FieldRect 7 $y 18 3 48596D
        Set-FieldRect 7 $y 18 1 8DA2B1
        Set-FieldRect 15 $y 2 3 304357
    }
    Write-FieldSprite "block/field_shell_$tier"
    foreach ($on in 0,1) {
        $lit = @('','_on')[$on]
        New-FieldCanvas
        Add-FieldShell $tier
        $signal = @('427688','47F8F1')[$on]
        Add-FieldRing 15 15 9 2 607389
        Add-FieldRing 15 15 8 1 $signal
        Add-FieldRing 15 15 6 2 35516A
        foreach ($y in 11,16) {
            foreach ($i in 0..3) {
                Set-FieldRect (11+$i) ($y+$i) 2 2 $signal
                Set-FieldRect (18-$i) ($y+$i) 2 2 $signal
            }
        }
        Set-FieldRect 8 8 3 2 B9DAE8
        Set-FieldRect 21 21 3 2 B9DAE8
        Write-FieldSprite "block/field_gravity_generator$suffix$lit"
        New-FieldCanvas
        Add-FieldShell $tier
        foreach ($x in 8,12,16,20) {
            Set-FieldRect $x 7 3 18 713D39
            Set-FieldRect $x 9 3 14 @('99543D','F37831')[$on]
            Set-FieldRect ($x+1) 10 1 12 @('CC8054','FFEE99')[$on]
        }
        foreach ($y in 8,14,20) {
            Set-FieldRect 6 $y 20 3 263648
            Set-FieldRect 6 $y 20 1 6F8291
        }
        Write-FieldSprite "block/field_space_heater$suffix$lit"
    }
}
foreach ($i in 0..2) {
    New-FieldCanvas
    $tone = @('6BEABB','8CE2FF','FFAE60')[$i]
    foreach ($x in 6,10,14,18,22) {
        Set-FieldRect $x 2 3 28 503A2B
        Set-FieldRect $x 2 2 27 F5C878
    }
    Set-FieldRect 3 5 26 22 132436
    Set-FieldRect 4 6 24 19 497288
    Set-FieldRect 5 7 22 17 203849
    if ($i -eq 0) {
        foreach ($x in 7,14,21) { foreach ($y in 9,15) {
            Set-FieldRect $x $y 5 5 598391
            Set-FieldRect $x $y 4 4 $tone
        }}
        Set-FieldRect 7 21 18 1 F5C878
    } elseif ($i -eq 1) {
        foreach ($x in 11,16,21) { Add-FieldRing $x 15 6 2 $tone }
    } else {
        foreach ($y in 9,14,19) {
            Set-FieldRect 6 $y 20 4 944D30
            Set-FieldRect 6 $y 20 2 $tone
            Set-FieldRect 9 ($y-1) 3 5 C3DCE0
            Set-FieldRect 20 ($y-1) 3 5 C3DCE0
        }
    }
    Write-FieldSprite ('item/' + @('field_control_matrix','superconducting_phase_array','cryogenic_thermal_bus')[$i])
}
