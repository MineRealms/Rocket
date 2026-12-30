package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.ui.ControlPanel;
import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.widget.*;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import java.util.*;

public final class StationMachine extends MultiblockControllerMachine implements IDisplayUIMachine, StationRelayController {
    private static final ManagedFieldHolder FIELDS=new ManagedFieldHolder(StationMachine.class,MultiblockControllerMachine.MANAGED_FIELD_HOLDER);
    public StationMachine(IMachineBlockEntity holder){super(holder);}
    @Override public ManagedFieldHolder getFieldHolder(){return FIELDS;}
    public StationData.Station station(){if(!(getLevel() instanceof ServerLevel level)||!level.dimension().equals(StationService.host(level.getServer())))return null;var s=StationData.get(level.getServer()).at(getPos().getX(),getPos().getZ());return s!=null&&s.core().equals(getPos())?s:null;}
    @Override public BlockPattern getPattern() {
        var station = station();
        return station != null && station.layout() != StationLayout.PHASED
                ? StationMachines.pattern(getDefinition(), station.layout()) : super.getPattern();
    }
    @Override public UUID relayOwner(){
        var station=station();
        return station==null?null:station.owner;
    }
    @Override public UUID relayNetwork(){
        var station=station();
        return station==null?null:station.id;
    }
    @Override public boolean relayActive(){
        if(!(getLevel() instanceof ServerLevel level)||!level.dimension().equals(StationService.host(level.getServer()))||!isFormed())return false;
        var station=station();
        return station!=null&&!station.archived&&station.elevatorGround()==null
                &&station.status==StationData.Status.READY&&station.travel==StationData.Travel.IDLE;
    }
    @Override public boolean acceptsWallPort(net.minecraft.core.BlockPos position) {
        if (!(getLevel() instanceof ServerLevel level) || !relayActive()) return false;
        var station = station();
        if (station == null || !station.contains(position.getX(), position.getZ())) return false;
        for (var side : net.minecraft.core.Direction.values()) {
            if (StationTemplate.isLightingMount(level, station, position.relative(side))) return true;
        }
        return false;
    }
    @Override public void addDisplayText(List<Component> text){
        text.add(Component.translatable("immersiveastra.station.title"));
        text.add(Component.translatable(isFormed()?"immersiveastra.station.formed":"gtceu.multiblock.invalid_structure"));
        var s=station();
        if(s==null||s.archived){text.add(Component.translatable("immersiveastra.station.pending"));return;}
        text.add(Component.translatable("immersiveastra.station.name",s.label()));
        text.add(Component.translatable("immersiveastra.station.body."+s.body));
        text.add(Component.translatable("immersiveastra.station.travel."+s.travel.name().toLowerCase(Locale.ROOT)));
        text.add(Component.translatable("immersiveastra.station.status."+s.status.name().toLowerCase(Locale.ROOT)));
        text.add(Component.translatable("immersiveastra.station.resources.a",(int)s.oxygen,(int)s.absorber,(long)s.energy));
        text.add(Component.translatable("immersiveastra.station.resources.b",(int)s.fuel,(int)s.oxidizer));
        text.add(Component.translatable("immersiveastra.station.module.anchor", s.anchor().toShortString()));
        if (s.status == StationData.Status.READY && getLevel() instanceof ServerLevel level) {
            if (s.stacked()) {
                text.add(Component.translatable(HeavyCargoBerth.ready(level, s)
                        ? "immersiveastra.h40.berth.ready" : "immersiveastra.h40.berth.required",
                        HeavyCargoBerth.collar(s).toShortString()));
            }
            text.add(Component.translatable("immersiveastra.station.stage." + StationModules.installedStage(level, s)));
            if (s.phased()) text.add(Component.translatable("immersiveastra.station.grid_status",
                    s.industrialHeat, StationUtilities.HEAT_LIMIT, StationUtilities.busLimit(s), s.radiatorCount));
            if (s.expansionJob != 0) {
                text.add(Component.translatable("immersiveastra.station.expansion.progress", s.expansionCursor,
                        StationTemplate.expansionCells(s, s.expansionJob).size()));
                if (!s.failure.isEmpty()) text.add(failure(s.failure));
            }
        }
        if(!s.failure.isEmpty())text.add(failure(s.failure));
    }
    // Legacy stations stored plain diagnostic text. Keep those saves readable.
    private static Component failure(String message) {
        if (!message.startsWith("ia.ui.station.")) return Component.literal(message);
        int at = message.indexOf('|');
        return at < 0 ? Component.translatable(message)
                : Component.translatable(message.substring(0, at), message.substring(at + 1));
    }

    private void action(String command,Player player){
        if(!(getLevel() instanceof ServerLevel level)||player.level()!=getLevel()||!player.isAlive()||player.distanceToSqr(Vec3.atCenterOf(getPos()))>64||!isFormed())return;
        var s=station();
        if (s == null || s.archived || player.isSpectator()) return;
        var actor = player.getUUID();
        boolean permitted = switch (command) {
            case "board_c20" -> s.accessible(actor);
            case "supply" -> s.canAccessCargo(actor);
            case "airlocks" -> s.stacked() ? s.canAccessCargo(actor) || s.canDock(actor) : s.owns(actor);
            case "expand_upper", "expand_lower", "assemble_heavy_bay" -> s.canBuild(actor);
            default -> s.owns(actor);
        };
        if (!permitted) return;
        switch(command){
            case "moon"->StationService.depart(s,player.getUUID(),"moon",level);
            case "earth"->StationService.depart(s,player.getUUID(),"earth",level);
            case "lander"->StationService.deployLander(s,player,level);
            case "lander_carrier"->StationService.deployLander(s,player,level,true);
            case "supply"->StationService.supplyFromPlayer(s,player,level);
            case "qualify"->StationService.qualify(s,player,level);
            case "charge_suit"->StationService.chargeSuit(s,player,level);
            case "refit"->StationRefit.request(level,s,player,this);
            case "expand_upper"->StationExpansion.order(level,s,player,1);
            case "expand_lower"->StationExpansion.order(level,s,player,2);
            case "assemble_heavy_bay" -> HeavyBayAssembly.order(level, s, player);
            case "airlocks"->{
                if (!(player instanceof net.minecraft.server.level.ServerPlayer server)) return;
                if (!s.stacked()) {
                    cn.minerealms.ImmersiveAstra.station.airlock.StationPorts.install(server, s);
                    return;
                }
                for (UUID ship : s.docked) {
                    if (level.getEntity(ship) instanceof cn.minerealms.ImmersiveAstra.hv.HvRocketEntity rocket
                            && rocket.openFreightHold(server, true)) return;
                }
            }
            case "board_c20"->{
                for (UUID ship : s.docked) {
                    if (level.getEntity(ship) instanceof cn.minerealms.ImmersiveAstra.hv.HvRocketEntity rocket
                            && rocket.boardFromStation(player, s)) return;
                }
            }
            case "board_lander"->{
                if (s.lander != null && level.getEntity(s.lander) instanceof cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity lander)
                    lander.boardFromStation(player, s);
            }
            default->{}
        }
    }
    private List<ControlPanel.Meter> supplies() {
        var station = station();
        if (station == null || station.archived) return List.of();
        return List.of(
                meter("energy", station.energy, station.capacity(), 0xff78cfff),
                meter("oxygen", station.oxygen, 18_000, 0xff91e1cc),
                meter("filter", station.absorber, 18_000, 0xffefbe7f),
                meter("fuel", station.fuel, 200_000, 0xffc0a8fa));
    }

    private static ControlPanel.Meter meter(String resource, double amount, double limit, int color) {
        int percent = Math.max(0, Math.min(100, (int) (amount * 100 / limit)));
        return new ControlPanel.Meter(Component.translatable("immersiveastra.station.meter." + resource, percent), percent, color);
    }

    @Override public ModularUI createUI(Player player) {
        int width = ControlPanel.WIDTH;
        var ui = ControlPanel.open(width, 242, this, player, getDefinition().getBlock().getDescriptionId())
                .widget(ControlPanel.details(7, 31, width - 14, 75, getLevel().isClientSide ? null : this::addDisplayText))
                .widget(ControlPanel.meters(110, width, 1, getLevel().isClientSide ? null : this::supplies));
        String[] commands = {"moon","earth","lander","supply","qualify","charge_suit","airlocks","board_c20",
                "board_lander","expand_upper","expand_lower","lander_carrier","assemble_heavy_bay","refit"};
        for (int i = 0; i < commands.length; i++) {
            String command = commands[i];
            ui.widget(ControlPanel.button(7 + (i % 4) * 91, 145 + (i / 4) * 23, 86, 19,
                    "immersiveastra.station.action." + command, () -> action(command, player)));
        }
        return ui;
    }
}
