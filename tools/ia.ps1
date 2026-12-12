$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot
$commands = [ordered]@{
    client   = 'Run Forge client'
    server   = 'Run Forge server'
    shaders  = 'Run Forge shader test world'
    forge    = 'Build Forge 1.20.1'
    neoforge = 'Build NeoForge 1.21.1 and add-ons'
    build    = 'Build both versions and add-ons'
}

function Show-Commands {
    Write-Host 'Immersive Astra    ia.bat <command> [options]'
    $i = 0
    foreach ($item in $commands.GetEnumerator()) {
        Write-Host ('  {0}  {1,-10} {2}' -f (++$i), $item.Key, $item.Value)
    }
}

$command = $args[0]
$options = @($args | Select-Object -Skip 1)
if (!$args.Count) {
    Show-Commands
    $command = Read-Host 'Select a number or command (Enter to exit)'
    if (!$command) { exit 0 }
    if ($command -match '^[1-6]$') { $command = @($commands.Keys)[[int]$command - 1] }
}
if ($command -in 'help', '--help', '-h', '/?') { Show-Commands; exit 0 }
if (!$commands.Contains($command)) { Show-Commands; exit 2 }
if ($env:ROCKET_JAVA_HOME) { $env:JAVA_HOME = $env:ROCKET_JAVA_HOME }
if ($env:JAVA_HOME) { $env:Path = "$env:JAVA_HOME\bin;$env:Path" }

function Invoke-Gradle {
    & .\gradlew.bat @args @options
    if ($LASTEXITCODE) { exit $LASTEXITCODE }
}

Set-Location -LiteralPath $root
switch ($command) {
    'shaders' {
        $launch = @('-B', 'tools\launch_production_client.py', '--oculus', '--stage-mods',
                    '--validation-bridge', '--world', 'ROCKET-Shader-Test')
        if (Get-Command py.exe -ErrorAction SilentlyContinue) { & py.exe -3 @launch @options }
        else { & python.exe @launch @options }
        exit $LASTEXITCODE
    }
    { $_ -in 'client', 'server' } {
        Set-Location forge
        $task = if ($_ -eq 'client') { ':runClient' } else { ':runServer' }
        Invoke-Gradle $task --no-configuration-cache
    }
    default {
        Set-Location neoforge
        $tasks = @()
        if ($command -ne 'neoforge') { $tasks += ':1.20.1-forge:assemble' }
        if ($command -ne 'forge') { $tasks += ':1.21.1-neoforge:build' }
        Invoke-Gradle @tasks
        if ($command -ne 'forge') { Invoke-Gradle -p addons build }
    }
}
