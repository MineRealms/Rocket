#requires -Version 7
[CmdletBinding()]
param(
    [Parameter(Mandatory)][ValidateSet('forge','neo')][string]$Loader,
    [Parameter(Mandatory)][string]$TestClient,
    [Parameter(Mandatory)][ValidatePattern('^[\p{L}\p{N}_ -]+$')][string]$World,
    [Parameter(Mandatory)][string]$Output,
    [ValidatePattern('^[^\\/:*?"<>|]+$')][string]$RocketFlow,
    [switch]$IncludeUI
)
$ErrorActionPreference='Stop'
if ($RocketFlow -and $Loader -ne 'forge') { throw 'This preset requires a Forge client with Oculus.' }
$TestClient=(Resolve-Path -LiteralPath $TestClient).Path
$Output=$ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($Output)
if ((Test-Path -LiteralPath $Output) -or $Output.StartsWith($TestClient+[IO.Path]::DirectorySeparatorChar,[StringComparison]::OrdinalIgnoreCase)){
    throw 'Choose a new output directory outside the source client.'
}
$source=Join-Path $TestClient "saves/$World"
if (!(Test-Path -LiteralPath "$source/level.dat" -PathType Leaf)){throw "Missing test world: $source"}
$game=Join-Path $Output game
New-Item -ItemType Directory -Path "$Output/src","$game/saves" -Force | Out-Null
foreach($sub in @('options.txt','config','defaultconfigs','kubejs','resourcepacks','shaderpacks')){
    if(Test-Path -LiteralPath "$TestClient/$sub"){
        Copy-Item -LiteralPath "$TestClient/$sub" -Destination "$game/$sub" -Recurse
    }
}
Copy-Item -LiteralPath $source -Destination "$game/saves/IA-Cabin" -Recurse
if($Loader -eq 'forge'){
    $cfg="$game/config/oculus.properties"
    if($RocketFlow -and (!(Test-Path -LiteralPath "$game/shaderpacks/$RocketFlow" -PathType Leaf) -or !(Test-Path -LiteralPath $cfg))){
        throw 'Supply a client configured for Oculus and the name of an installed shader pack.'
    }
    if(Test-Path -LiteralPath $cfg){
        $props=Get-Content -LiteralPath $cfg | Where-Object {$_ -notmatch '^(shaderPack|enableShaders)='}
        @($props)+@("shaderPack=$RocketFlow",('enableShaders='+([bool]$RocketFlow).ToString().ToLowerInvariant())) |
            Set-Content -LiteralPath $cfg -Encoding ascii
    }
    $imports=@'
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.event.TickEvent;
@Mod.EventBusSubscriber(modid="immersiveastra",value=Dist.CLIENT)
'@
    $event=@'
@SubscribeEvent public static void frame(TickEvent.RenderTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
'@
}else{
    $imports=@'
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
@EventBusSubscriber(modid="gcyr",value=Dist.CLIENT)
'@
    $event='@SubscribeEvent public static void frame(RenderFrameEvent.Post event){'
}
$template=Get-Content -LiteralPath "$PSScriptRoot/CabinProbe.java.in" -Raw -Encoding UTF8
$template.Replace('%imports%',$imports).Replace('%event%',$event) |
    Set-Content -LiteralPath "$Output/src/CabinProbe.java" -Encoding utf8
foreach($probe in 'CreativeTabsProbe','ActionsProbe'){
    Copy-Item -LiteralPath "$PSScriptRoot/$probe.java.in" -Destination "$Output/src/$probe.java"
}
if($IncludeUI){ New-Item -ItemType File -Path "$game/ia-ui-qa.flag" | Out-Null }
$Loader | Set-Content -LiteralPath "$game/ia-cabin-qa.flag" -Encoding ascii
Write-Host "Prepared $Output"
