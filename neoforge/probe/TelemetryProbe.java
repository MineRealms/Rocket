package test;

import cn.minerealms.ImmersiveAstra.telemetry.*;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import com.gregtechceu.gtceu.data.machine.GTResearchMachines;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import java.util.UUID;

// Isolated probe server only. Uses real multiblock patterns, hatch transfer and live recipe registry.
public final class TelemetryProbe {
    private static void check(boolean value, String reason) {
        if (!value) throw new AssertionError("Telemetry " + reason);
    }

    private static Block block(String id) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("immersiveastra:" + id)).orElseThrow();
    }

    public static void test(ServerLevel level, ServerPlayer player) {
        var line = GTRecipeTypes.ASSEMBLY_LINE_RECIPES;
        int tiers = 0;
        for (int tier = GTValues.LuV; tier <= GTValues.UHV; tier++) {
            if (GTMachines.ENERGY_INPUT_HATCH[tier] == null || GTMachines.HULL[tier] == null) continue;
            String suffix = "/telemetry/processor_" + tier;
            var processor = level.getRecipeManager().getRecipes().stream()
                    .filter(r -> r.id().getNamespace().equals("immersiveastra") && r.id().getPath().endsWith(suffix))
                    .findFirst().orElseThrow(() -> new AssertionError("Missing " + suffix));
            check(processor.value().getType() == line,"processor assembly " + tier);
            var recipes = line.getDataStickEntry("immersiveastra/telemetry/target_processor_" + tier);
            check(recipes != null && !recipes.isEmpty(),"processor research " + tier);
            tiers++;
        }
        check(tiers >= 3,"missing processor tiers");
        check(level.getRecipeManager().getRecipes().stream().anyMatch(r -> r.id().getNamespace().equals("immersiveastra")
                && r.id().getPath().endsWith("/telemetry/local_computer") && r.value().getType()==line),"local computer");
        var pos = new BlockPos(451,level.getMaxBuildHeight()-12,451);
        var ledger = TelemetryAssets.get(level.getServer());
        while (ledger.registered(level,pos) != null) pos=pos.south(16);
        var front = Direction.NORTH;
        var right = front.getClockWise();
        var back = front.getOpposite();
        var hatch = pos.relative(back,2);
        String[][] layout = {{"CCC","DSC","CLC"},{"CCC","RAR","CCC"},{"CCC","CEC","CCC"}};
        var wall = pos.east(6);
        var touched = new java.util.ArrayList<BlockPos>();
        try {
            for (int z=0; z<3; z++) for (int y=0;y<3;y++) for (int x=0;x<3;x++) {
                var at = pos.relative(right,x-1).relative(back,z).above(y-1);
                Block part = switch (layout[z][y].charAt(x)) {
                    case 'C' -> TelemetrySystems.SHELL.get();
                    case 'D' -> TelemetrySystems.DESK.get();
                    case 'L' -> TelemetrySystems.LIGHT.get();
                    case 'R' -> TelemetrySystems.RACK.get();
                    case 'S' -> block("telemetry_core");
                    case 'E' -> GTMachines.ENERGY_INPUT_HATCH[GTValues.EV].getBlock();
                    default -> Blocks.AIR;
                };
                level.setBlockAndUpdate(at,part.defaultBlockState());
                touched.add(at);
            }
            var core = (TelemetryCenterMachine) MetaMachine.getMachine(level,pos);
            core.setFrontFacing(front);
            core.setOwnerUUID(player.getUUID());
            check(core.checkPatternWithLock(),"compact EV shape");
            if (!core.isFormed()) core.onStructureFormed();
            check(core.isFormed() && core.modularCore() && core.workflowTier()==GTValues.EV,"EV tier");
            var power = (EnergyHatchPartMachine) MetaMachine.getMachine(level,hatch);
            var tick = TelemetryCenterMachine.class.getDeclaredMethod("runCenter");
            tick.setAccessible(true);
            power.energyContainer.addEnergy(192);
            tick.invoke(core);
            check(core.powered() && power.energyContainer.getEnergyStored()==0,"power draw");
            var ensure = TelemetryAssets.class.getDeclaredMethod("ensure",TelemetryCenterMachine.class);
            ensure.setAccessible(true);
            var asset = ensure.invoke(ledger,core);
            var ref = ledger.registered(level,pos);
            check(asset != null && ref != null && ledger.canView(ref.id(),player.getUUID())
                    && !ledger.canView(ref.id(), UUID.randomUUID()),"owner ACL");
            var env = Class.forName("cn.minerealms.ImmersiveAstra.workflow.WorkflowEnvironment");
            var ctor = env.getDeclaredConstructor(net.minecraft.server.MinecraftServer.class,UUID.class,UUID.class);
            ctor.setAccessible(true);
            var metric = env.getDeclaredMethod("metric",String.class,String.class);
            metric.setAccessible(true);
            var world = ctor.newInstance(level.getServer(),ref.id(),player.getUUID());
            String id = ref.id().toString();
            var light = (Long)metric.invoke(world,id,"env_light");
            check(light != null && light >= 0 && light <= 100,"powered center exposes local transmission");
            check(metric.invoke(world,id,"env_unknown") == null
                    && metric.invoke(world,UUID.randomUUID().toString(),"env_light") == null,"unknown readings unavailable");
            var denied = ctor.newInstance(level.getServer(),ref.id(),UUID.randomUUID());
            check(metric.invoke(denied,id,"env_light") == null,"unshared environment data stays private");
            tick.invoke(core);
            check(!core.powered(),"unpowered");
            check(metric.invoke(world,id,"env_light") == null,"stale snapshot cannot read an unpowered center");
            var stations = cn.minerealms.ImmersiveAstra.station.StationSystems.all(level.getServer());
            for (var station : stations) {
                if (!station.owns(player.getUUID())) continue;
                var report = Class.forName("cn.minerealms.ImmersiveAstra.telemetry.TelemetryReport");
                var collect = report.getDeclaredMethod("collect",TelemetryCenterMachine.class,asset.getClass());
                collect.setAccessible(true);
                check(collect.invoke(null,core,asset).toString().contains(station.label()),"telemetry display name");
                var fields = env.getDeclaredField("assets");
                fields.setAccessible(true);
                var assets = (java.util.Map<?,?>)fields.get(ctor.newInstance(level.getServer(),ref.id(),player.getUUID()));
                check(assets.containsKey(station.id) && assets.get(station.id).toString().contains(station.label()),
                        "workflow station ID and display name");
                System.out.println("ASTRA_STATION_LABEL_OK " + station.label());
            }
            // Real LuV upgrade: a local CPU replaces the optical receiver, but never the research hatch.
            core.onStructureInvalid();
            for (int x=-3;x<=-2;x++) for (int z=0;z<3;z++) for (int y=0;y<3;y++) {
                var at = pos.relative(right,x).relative(back,z).above(y-1);
                var part = y==1 && z==1 ? TelemetrySystems.RACK.get() : TelemetrySystems.extensionCasing(GTValues.LuV);
                level.setBlockAndUpdate(at,part.defaultBlockState());
                touched.add(at);
            }
            level.setBlockAndUpdate(pos.relative(right),block("telemetry_processor_luv").defaultBlockState());
            level.setBlockAndUpdate(hatch.relative(right),block("telemetry_local_computer").defaultBlockState());
            level.setBlockAndUpdate(hatch.relative(right.getOpposite()),
                    GTResearchMachines.BASIC_DATA_ACCESS_HATCH.getBlock().defaultBlockState());
            level.setBlockAndUpdate(hatch,GTMachines.ENERGY_INPUT_HATCH[GTValues.LuV].getBlock().defaultBlockState());
            check(core.checkPatternWithLock(),"compact LuV shape");
            if (!core.isFormed()) core.onStructureFormed();
            check(core.workflowTier()==GTValues.LuV && core.localComputation(),"LuV processor & local CPU");
            var upgraded=(EnergyHatchPartMachine)MetaMachine.getMachine(level,hatch);
            upgraded.energyContainer.addEnergy(20000);
            tick.invoke(core);
            check(!core.hasTargetResearch() && !core.powered() && upgraded.energyContainer.getEnergyStored()==20000,
                    "must reject missing LuV research before power draw");
            for (int x=0;x<4;x++) for (int y=0;y<3;y++) {
                var p=wall.east(x).above(y);
                var part = (x==0||x==3||y==0||y==2) ? TelemetryWall.FRAME : TelemetryWall.PANEL;
                level.setBlockAndUpdate(p,part.get().defaultBlockState());
                touched.add(p);
            }
            var form=TelemetryWall.class.getDeclaredMethod("form", ServerLevel.class,BlockPos.class);
            form.setAccessible(true);
            var shape=(net.minecraft.nbt.CompoundTag)form.invoke(null,level,wall);
            check(shape!=null && shape.getInt("width")==4 && shape.getInt("height")==3,"screen formation");
            level.removeBlock(wall.east().above(),false);
            check(form.invoke(null,level,wall)==null,"screen removal");
            System.out.println("ASTRA_TELEMETRY_OK research="+tiers+" compact=EV draw=192 acl=owner env=checked screen=4x3 upgrade=LuV research_gate=verified");
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        } finally {
            for(var p:touched)level.removeBlock(p,false);
        }
    }
}
