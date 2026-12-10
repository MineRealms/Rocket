package cn.minerealms.ImmersiveAstra.station;

import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.texture.TextTexture;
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
        return station!=null&&station.elevatorGround()==null
                &&station.status==StationData.Status.READY&&station.travel==StationData.Travel.IDLE;
    }
    @Override public void addDisplayText(List<Component> text){
        text.add(Component.translatable("immersiveastra.station.title"));
        text.add(Component.translatable(isFormed()?"immersiveastra.station.formed":"gtceu.multiblock.invalid_structure"));
        var s=station();
        if(s==null){text.add(Component.translatable("immersiveastra.station.pending"));return;}
        text.add(Component.translatable("immersiveastra.station.name",s.name));
        text.add(Component.translatable("immersiveastra.station.body."+s.body));
        text.add(Component.translatable("immersiveastra.station.travel."+s.travel.name().toLowerCase(Locale.ROOT)));
        text.add(Component.translatable("immersiveastra.station.status."+s.status.name().toLowerCase(Locale.ROOT)));
        text.add(Component.translatable("immersiveastra.station.resources.a",(int)s.oxygen,(int)s.absorber,(long)s.energy));
        text.add(Component.translatable("immersiveastra.station.resources.b",(int)s.fuel,(int)s.oxidizer));
        text.add(Component.translatable("immersiveastra.station.module.anchor", s.anchor().toShortString()));
        if (s.status == StationData.Status.READY && getLevel() instanceof ServerLevel level) {
            text.add(Component.translatable("immersiveastra.station.stage." + StationModules.installedStage(level, s)));
            if (s.phased()) text.add(Component.translatable("immersiveastra.station.grid_status",
                    s.industrialHeat, StationUtilities.HEAT_LIMIT, StationUtilities.busLimit(s), s.radiatorCount));
            if (s.expansionJob != 0) {
                text.add(Component.translatable("immersiveastra.station.expansion.progress", s.expansionCursor,
                        StationTemplate.expansionCells(s.expansionJob).size()));
                if (!s.failure.isEmpty()) text.add(Component.literal(s.failure));
            }
        }
        if(!s.failure.isEmpty())text.add(Component.literal(s.failure));
    }
    private void action(String command,Player player){
        if(!(getLevel() instanceof ServerLevel level)||player.level()!=getLevel()||!player.isAlive()||player.distanceToSqr(Vec3.atCenterOf(getPos()))>64||!isFormed())return;
        var s=station();
        if (s == null || player.isSpectator()) return;
        var actor = player.getUUID();
        boolean permitted = switch (command) {
            case "board_c20" -> s.accessible(actor);
            case "supply" -> s.canAccessCargo(actor);
            case "airlocks" -> s.stacked() ? s.canAccessCargo(actor) || s.canDock(actor) : s.owns(actor);
            case "expand_upper", "expand_lower" -> s.canBuild(actor);
            default -> s.owns(actor);
        };
        if (!permitted) return;
        switch(command){
            case "moon"->StationService.depart(s,player.getUUID(),"moon",level);
            case "earth"->StationService.depart(s,player.getUUID(),"earth",level);
            case "lander"->StationService.deployLander(s,player,level);
            case "supply"->StationService.supplyFromPlayer(s,player,level);
            case "qualify"->StationService.qualify(s,player,level);
            case "charge_suit"->StationService.chargeSuit(s,player,level);
            case "expand_upper"->StationExpansion.order(level,s,player,1);
            case "expand_lower"->StationExpansion.order(level,s,player,2);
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
    @Override public ModularUI createUI(Player player){
        var screen=new WidgetGroup(8,8,306,154);
        screen.setBackground(GuiTextures.DISPLAY);
        screen.addWidget(new ComponentPanelWidget(6,6,this::addDisplayText).textSupplier(getLevel().isClientSide?null:this::addDisplayText).setMaxWidthLimit(294));
        ModularUI ui=new ModularUI(322,293,this,player).background(GuiTextures.BACKGROUND).widget(screen);
        String[] commands={"moon","earth","lander","supply","qualify","charge_suit","airlocks","board_c20","board_lander","expand_upper","expand_lower"};
        for(int i=0;i<commands.length;i++){String command=commands[i];ui.widget(new ButtonWidget(8+(i%3)*103,167+(i/3)*30,99,26,click->{if(!click.isRemote)action(command,player);}).setButtonTexture(GuiTextures.BUTTON,new TextTexture("immersiveastra.station.action."+command).setWidth(93)));}
        return ui;
    }
}
