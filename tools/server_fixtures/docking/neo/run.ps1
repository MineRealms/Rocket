#requires -Version 7
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$WorkRoot,
    [Parameter(Mandatory)][ValidatePattern('^[A-Za-z0-9_-]{1,48}$')][string]$Run,
    [ValidateSet('catalog','terrain','beltStart','beltResume','both','beltNatural','beltNaturalResume','beltNaturalBoth','vessel','vesselResume','vesselBoth','vesselMotion','vesselDock','dockTrip','vesselProcessing','asteroids','asteroidsResume','asteroidsBoth','ae2','ae2Resume','ae2Both','recoveryCrash','recoveryResume','recoveryBoth')][string]$Mode = 'both',
    [string]$PackRoot,
    [string]$AuthorizedGame,
    [ValidateSet('create21','sable')][string[]]$Physics = @(),
    [string]$PhysicsRoot = (Join-Path ([IO.Path]::GetTempPath()) 'astra-salvage-compat'),
    [switch]$SerialSetup,
    [string]$ModJar,
    [string]$ArmoryJar
)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath "$PSScriptRoot/../../../..").Path
$WorkRoot = (Resolve-Path -LiteralPath $WorkRoot).Path
$runner = (Resolve-Path -LiteralPath "$WorkRoot/gcyr-run.ps1").Path
if (!$PackRoot) { $PackRoot = "$root/.local-cache/neoforge-1.21.1-official" }
if (!$AuthorizedGame) { $AuthorizedGame = "$WorkRoot/ia-planet-probe/neo/game" }
$PackRoot = (Resolve-Path -LiteralPath $PackRoot).Path
foreach ($file in @("$PackRoot/mods/neoforge-1.21.1.lock.json", "$PackRoot/server-extras/server-extras.lock.json")) {
    if (!(Test-Path -LiteralPath $file -PathType Leaf)) { throw "Missing runtime lock $file" }
}
if (!$ModJar) {
    $jars = @(Get-ChildItem "$root/neoforge/versions/1.21.1-neoforge/build/libs" -Filter 'immersiveastra-neoforge-*.jar' -File |
        Where-Object { $_.Name -notmatch '-(sources|javadoc|dev)\.jar$' })
    if ($jars.Count -ne 1) { throw 'Build :1.21.1-neoforge:jar first, or specify -ModJar.' }
    $ModJar = $jars[0].FullName
}
$ModJar = (Resolve-Path -LiteralPath $ModJar).Path
$archive = [IO.Compression.ZipFile]::OpenRead($ModJar)
try {
    if (!$archive.GetEntry('cn/minerealms/ImmersiveAstra/belt/salvage/Salvage.class')) {
        throw "Missing salvage classes in $ModJar. Rebuild :1.21.1-neoforge:jar."
    }
} finally { $archive.Dispose() }

$fixture = Join-Path $WorkRoot "belt-neo-audit/$Run"
$game = Join-Path $fixture 'game'
$eula = Join-Path $AuthorizedGame 'eula.txt'
if (!(Select-String -LiteralPath $eula -CaseSensitive -Pattern '^\s*eula\s*=\s*true\s*$' -Quiet)) {
    throw 'Requires an existing authorized NeoForge game directory.'
}
$world = if ($Mode.StartsWith('recovery')) { 'ia-recovery' } else { 'belt' }
if ($Mode -in 'beltResume','beltNaturalResume','vesselResume','asteroidsResume','ae2Resume','recoveryResume') {
    if (!(Test-Path -LiteralPath "$game/$world/level.dat") -or !(Test-Path -LiteralPath "$fixture/checkpoint.ok")) {
        throw "No checkpoint in $fixture. Start with a new -Run name."
    }
    if ((Get-FileHash "$game/eula.txt").Hash -ne (Get-FileHash $eula).Hash) { throw 'Unexpected test directory.' }
} else {
    if (Test-Path -LiteralPath $fixture) { throw "Use a new -Run name or -Mode beltResume. $fixture already exists." }
    New-Item -ItemType Directory -Path $game | Out-Null
    Copy-Item -LiteralPath $eula -Destination "$game/eula.txt"
    if ($Mode.StartsWith('recovery')) {
        Set-Content -LiteralPath "$game/.ia-recovery-test" -Value 'recoveryCrash' -Encoding ascii
    }
    if ($SerialSetup) {
        # This only affects the new, isolated fixture. Never overwrite the source pack config.
        New-Item -ItemType Directory -Path "$game/config" | Out-Null
        'maxThreads = 1' | Set-Content -LiteralPath "$game/config/fml.toml" -Encoding ascii
    }
    @(
        'server-ip=127.0.0.1','server-port=0',"level-name=$world",'level-seed=988720',
        $(if ($Mode -eq 'terrain') { 'level-type=minecraft\:normal' } else { 'level-type=minecraft\:flat' }),'generate-structures=false','spawn-protection=0',
        'enable-query=false','enable-rcon=false','view-distance=3','simulation-distance=3',
        'online-mode=true','max-tick-time=180000'
    ) | Set-Content -LiteralPath "$game/server.properties" -Encoding ascii
}

$forge = Get-Content -LiteralPath "$PSScriptRoot/../java/audit/SalvageAudit.java" -Raw
$begin = $forge.IndexOf('    static void aim(')
$end = $forge.IndexOf('    static void run(MinecraftServer')
if ($begin -lt 0 -or $end -le $begin) { throw 'Shared SalvageAudit method boundaries changed.' }
$shared = $forge.Substring($begin, $end - $begin)
foreach ($required in @('static void start(', 'static void resume(', 'BELT_PERF', 'BELT_HULL CHECKPOINT', 'BELT_HULL RESTORED')) {
    if (!$shared.Contains($required)) { throw "Shared SalvageAudit is missing $required" }
}
$template = Get-Content -LiteralPath "$PSScriptRoot/SalvageAudit.java.in" -Raw
New-Item -ItemType Directory -Force -Path "$fixture/src" | Out-Null
$template.Replace('    // @SHARED_SALVAGE_TESTS@', $shared) | Set-Content -LiteralPath "$fixture/src/SalvageAudit.java" -Encoding utf8
Copy-Item -LiteralPath "$PSScriptRoot/DockTripSite.java.in" -Destination "$fixture/src/DockTripSite.java"

$physicsFiles = @()
$versions = Get-Content -Raw "$PSScriptRoot/../compat/releases.json" | ConvertFrom-Json
foreach ($key in $Physics) {
    $path = (Resolve-Path -LiteralPath (Join-Path $PhysicsRoot $versions.$key.name)).Path
    if ((Get-FileHash -LiteralPath $path -Algorithm SHA512).Hash -ne $versions.$key.sha512) { throw "Unexpected SHA-512 for $path" }
    $physicsFiles += $path
}
$phases = if ($Mode -eq 'ae2Both') { 'ae2','ae2Resume' } elseif ($Mode -eq 'recoveryBoth') { 'recoveryCrash','recoveryResume' } elseif ($Mode -eq 'asteroidsBoth') { 'asteroids','asteroidsResume' } elseif ($Mode -eq 'vesselBoth') { 'vessel','vesselResume' } elseif ($Mode -eq 'both') { 'beltStart','beltResume' } elseif ($Mode -eq 'beltNaturalBoth') { 'beltNatural','beltNaturalResume' } else { $Mode }
foreach ($phase in $phases) {
    $arguments = @(
        '--no-parallel','--offline','--no-configuration-cache',
        '-I', "$root/tools/neo-mods.init.gradle",
        "-PastraNeoMods=$PackRoot/mods", "-PastraNeoServerExtras=$PackRoot/server-extras",
        '-I', "$PSScriptRoot/salvage.init.gradle",
        "-PbeltAuditHome=$fixture", "-PbeltAuditRepo=$root", "-PbeltAuditJar=$ModJar",
        "-PbeltAuditArmory=$ArmoryJar",
        "-PbeltAuditPhysics=$($physicsFiles -join ',')",
        "-PbeltAuditMode=$phase", ':1.21.1-neoforge:runServer'
    )
    $log = "$fixture/$phase.log"
    & $runner -GradleArguments $arguments 2>&1 | ForEach-Object { "$_" } | Tee-Object -FilePath $log
    $result = Get-Content -LiteralPath $log -Raw
    if ($phase -eq 'recoveryCrash') {
        if ($LASTEXITCODE -eq 0 -or !$result.Contains('RECOVERY_AUDIT CRASH exit=86') -or
                $result.Contains('RECOVERY_AUDIT FAIL') -or !(Test-Path -LiteralPath "$game/$world/recovery.checkpoint")) {
            throw "Missing forced exit at recovery checkpoint. See $log."
        }
        Set-Content -LiteralPath "$fixture/checkpoint.ok" -Value $Run
        continue
    }
    if ($LASTEXITCODE -ne 0) { throw "Gradle failed ($LASTEXITCODE). See $log." }
    if ($phase -in 'ae2','ae2Resume') {
        $marker = if ($phase -eq 'ae2') { 'AE2_GRID CHECKPOINT' } else { 'AE2_GRID PASS' }
        if (!$result.Contains("AE2_GRID COMPLETE $phase") -or !$result.Contains($marker) -or $result.Contains('AE2_GRID FAIL') -or
                ($phase -eq 'ae2Resume' -and !$result.Contains('AE2_GRID ORDER PASS'))) {
            throw "Incomplete AE2 grid test: $phase. See $log."
        }
        if ($phase -eq 'ae2') { Set-Content -LiteralPath "$fixture/checkpoint.ok" -Value $Run }
        continue
    }
    if ($phase -eq 'recoveryResume') {
        if (!$result.Contains('RECOVERY_AUDIT COMPLETE recoveryResume') -or $result.Contains('RECOVERY_AUDIT FAIL')) {
            throw "Recovery failed. See $log."
        }
        continue
    }
    if ($phase -eq 'terrain') {
        if (!$result.Contains('TERRAIN_AUDIT COMPLETE') -or $result.Contains('TERRAIN_AUDIT FAIL')) { throw "Incomplete $phase. See $log." }
        continue
    }
    if ($phase -eq 'catalog') {
        if (!$result.Contains('CATALOG_AUDIT COMPLETE') -or $result.Contains('CATALOG_AUDIT FAIL') -or !(Test-Path -LiteralPath "$game/catalog.tsv")) { throw "Incomplete $phase. See $log." }
        continue
    }
    if ($phase.StartsWith('asteroids')) {
        if (!$result.Contains("ASTEROID_AUDIT COMPLETE $phase") -or $result.Contains('ASTEROID_AUDIT FAIL')) { throw "Incomplete $phase. See $log." }
        if ($phase -eq 'asteroids') {
            if (!(Test-Path -LiteralPath "$game/belt/asteroid-audit.dat")) { throw "Missing asteroid checkpoint. See $log." }
            Set-Content -LiteralPath "$fixture/checkpoint.ok" -Value $Run
        }
        continue
    }
    if ($phase.StartsWith('vessel') -or $phase -eq 'dockTrip') {
        if (!$result.Contains("VESSEL_AUDIT COMPLETE $phase") -or $result.Contains('VESSEL_AUDIT FAIL') -or !(Test-Path -LiteralPath "$game/belt/level.dat")) { throw "Incomplete $phase. See $log." }
        if ($phase -eq 'vessel') { Set-Content -LiteralPath "$fixture/checkpoint.ok" -Value $Run }
        continue
    }
    if (!$result.Contains("BELT_AUDIT COMPLETE $phase") -or $result.Contains('BELT_AUDIT FAIL')) { throw "Incomplete $phase. See $log." }
    if ($phase -eq 'beltNatural') {
        if (!$result.Contains('NATURAL_FRAGMENT CHECKPOINT')) { throw "Missing natural fragment checkpoint. See $log." }
        Set-Content -LiteralPath "$fixture/checkpoint.ok" -Value $Run
    } elseif ($phase -eq 'beltNaturalResume') {
        if (!$result.Contains('NATURAL_FRAGMENT RESTORED')) { throw "Missing natural fragment restoration. See $log." }
    } elseif ($phase -eq 'beltStart') {
        if (!$result.Contains('BELT_STRESS PASS') -or !$result.Contains('BELT_HULL CHECKPOINT') -or !$result.Contains('BELT_PERF hull=') -or !(Test-Path -LiteralPath "$game/belt/level.dat")) {
            throw "Missing performance or disk checkpoint. See $log."
        }
        Set-Content -LiteralPath "$fixture/checkpoint.ok" -Value $Run
    } elseif (!$result.Contains('BELT_HULL RESTORED')) {
        throw "Missing restoration result. See $log."
    }
}
