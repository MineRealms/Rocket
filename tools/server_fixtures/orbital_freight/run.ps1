[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$RunRoot,
    [string]$Gradle,
    [Parameter(Mandatory)][switch]$AcceptEula,
    [ValidateSet('all','dock','supplydemo','c20refit','heavy','heavyresume','hatches','checkpoint','resume','faults','s50first','s50resume','s50supply','commissioningflight','commissioningresume','custody','custodyresume','showcase','signal','signalresume','pipeworkshop','elevatorcrew','auditfixes','accesscoast','accessdock','accessresume','accessparty','relayflight','relayservice','relayresume')][string]$Stage = 'all',
    [string]$SeedWorld,
    [int]$Port = 25648,
    [string]$JavaInstallations,
    [string[]]$ExtraRuntimeJar
)
$ErrorActionPreference = 'Stop'
$repository = (Resolve-Path (Join-Path $PSScriptRoot '../../..')).Path
$project = Join-Path $repository 'forge'
$init = Join-Path $PSScriptRoot 'loop.init.gradle'
$runDirectory = [IO.Path]::GetFullPath($RunRoot)
if (!$AcceptEula) { throw 'Pass -AcceptEula only if you accept the Minecraft server EULA.' }
if (!$Gradle) { $Gradle = Join-Path $project 'gradlew.bat' }
$stages = if ($Stage -eq 'all') { @('checkpoint','resume','faults','s50first','s50resume') } else { @($Stage) }
New-Item -ItemType Directory -Force $runDirectory | Out-Null

foreach ($phase in $stages) {
    $worldStage = switch ($phase) {
        'resume' { 'checkpoint' }
        's50resume' { 's50first' }
        'custodyresume' { 'custody' }
        'signalresume' { 'signal' }
        { $_ -in @('accessdock','accessresume') } { 'accesscoast' }
        { $_ -in @('relayservice','relayresume') } { 'relayflight' }
        default { $phase }
    }
    $stageRoot = Join-Path $runDirectory $worldStage
    $resuming = $phase -in @('resume','s50resume','custodyresume','signalresume','accessdock','accessresume','relayservice','relayresume')
    if ($resuming -and !(Test-Path -LiteralPath (Join-Path $stageRoot 'world/level.dat'))) {
        throw "Missing checkpoint world at $stageRoot"
    }
    if (!$resuming -and (Test-Path -LiteralPath (Join-Path $stageRoot 'world/level.dat'))) {
        throw "Choose a fresh RunRoot for $phase. Existing world preserved at $stageRoot"
    }
    New-Item -ItemType Directory -Force $stageRoot | Out-Null
    if ($phase -in @('showcase','heavyresume','commissioningresume')) {
        if (!$SeedWorld -or !(Test-Path -LiteralPath (Join-Path $SeedWorld 'level.dat'))) {
            throw 'Provide an appropriate fixture world directory with -SeedWorld.'
        }
        Copy-Item -LiteralPath (Resolve-Path -LiteralPath $SeedWorld).Path -Destination (Join-Path $stageRoot 'world') -Recurse
    }
    'eula=true' | Set-Content -Encoding ascii (Join-Path $stageRoot 'eula.txt')
    $layers = if ($phase -eq 'pipeworkshop') {
        '{"layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:stone","height":139},{"block":"minecraft:dirt","height":3},{"block":"minecraft:grass_block","height":1}],"biome":"minecraft:plains"}'
    } else {
        '{"layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:dirt","height":2},{"block":"minecraft:grass_block","height":1}],"biome":"minecraft:plains"}'
    }
    @(
        'server-ip=127.0.0.1', "server-port=$Port", 'level-name=world',
        'level-type=minecraft\:flat', "generator-settings=$layers",
        'generate-structures=false', 'allow-flight=true', 'online-mode=false',
        'spawn-protection=0', 'view-distance=5', 'simulation-distance=5', 'max-tick-time=-1'
    ) | Set-Content -Encoding ascii (Join-Path $stageRoot 'server.properties')

    if ($phase -in @('faults','s50first','s50resume','s50supply','commissioningflight','commissioningresume','elevatorcrew','auditfixes')) {
        $configDir = Join-Path $stageRoot 'config'
        New-Item -ItemType Directory -Force $configDir | Out-Null
        $gtConfig = Join-Path $configDir 'gtceu.yaml'
        if (Test-Path -LiteralPath $gtConfig) {
            $yaml = Get-Content -Raw -LiteralPath $gtConfig
            $yaml -replace '(?m)^(\s+highTierContent:\s*)false\s*$', '${1}true' |
                Set-Content -Encoding utf8 -LiteralPath $gtConfig
        } else {
            @('machines:', '  highTierContent: true') | Set-Content -Encoding ascii -LiteralPath $gtConfig
        }
    }

    $log = Join-Path $runDirectory "$phase.log"
    $gradleArguments = @('--offline','--max-workers=2','--no-configuration-cache','--console=plain','-PdevShaders=false',
        '-I',$init,"-Dastra.loop.root=$runDirectory","-Dastra.loop.stage=$phase",':runServer')
    if ($JavaInstallations) { $gradleArguments = @("-Porg.gradle.java.installations.paths=$JavaInstallations") + $gradleArguments }
    if ($ExtraRuntimeJar) {
        $runtimePaths = $ExtraRuntimeJar | ForEach-Object { (Resolve-Path -LiteralPath $_).Path }
        $gradleArguments = @("-Dastra.access.extraRuntime=$($runtimePaths -join [IO.Path]::PathSeparator)") + $gradleArguments
    }
    Push-Location $project
    try { & $Gradle @gradleArguments *> $log }
    finally { Pop-Location }
    if ($LASTEXITCODE) { throw "Server failed in $phase. See $log" }

    $marker = if ($phase -eq 'accesscoast') { 'ASTRA UPLINK COAST PASS' }
    elseif ($phase -eq 'accessdock') { 'ASTRA UPLINK DOCK PASS' }
    elseif ($phase -eq 'accessresume') { 'ASTRA UPLINK ACCESS PASS' }
    elseif ($phase -eq 'accessparty') { 'ASTRA PARTY ACCESS PASS' }
    elseif ($phase -eq 'relayflight') { 'ASTRA L10 DEPLOYMENT PASS' }
    elseif ($phase -eq 'relayservice') { 'ASTRA L10 SERVICE PASS' }
    elseif ($phase -eq 'relayresume') { 'ASTRA L10 RELAY RESTART PASS' }
    elseif ($phase.StartsWith('s50')) { 'S50 PASS' } elseif ($phase -eq 'showcase') {
        'FACTORY SHOWCASE PASS'
    } elseif ($phase.StartsWith('signal')) { 'ASTRA SIGNAL PASS' }
    elseif ($phase.StartsWith('commissioning')) { 'ASTRA_COMMISSIONING PASS' }
    elseif ($phase -eq 'pipeworkshop') { 'PIPE WORKSHOP PASS' } elseif ($phase -eq 'elevatorcrew') { 'ASTRA_ELEVATOR_CREW PASS' } elseif ($phase -eq 'auditfixes') { 'ASTRA AUDIT FIXES PASS' } elseif ($phase -eq 'hatches') { 'PAD HATCHES PASS' } else { 'ORBITAL_LOOP PASS' }
    $required = @($marker)
    if ($phase -eq 'elevatorcrew') {
        $required += @('ASTRA_ELEVATOR_REGRESSION PASS UV+heavy formed','ASTRA_ELEVATOR_SHUTTLE PASS','ASTRA_ELEVATOR_FREIGHT PASS','ASTRA_ELEVATOR_SIGNAL PASS',
            'ASTRA_ELEVATOR_CREW LEG UV up','ASTRA_ELEVATOR_CREW LEG UV down',
            'ASTRA_ELEVATOR_CREW LEG heavy up','ASTRA_ELEVATOR_CREW LEG heavy down')
    }
    foreach ($check in $required) {
        if (!(Select-String -Quiet -SimpleMatch -LiteralPath $log -Pattern $check)) {
            throw "Missing $check for $phase. See $log"
        }
    }
    Write-Output "Passed $phase. Log at $log"
}
