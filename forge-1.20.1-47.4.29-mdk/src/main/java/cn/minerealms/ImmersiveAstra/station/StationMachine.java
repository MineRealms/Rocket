package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.gui.ConsoleSkin;
import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.texture.TextTexture;
import com.lowdragmc.lowdraglib.gui.widget.*;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.util.function.Consumer;

public final class StationMachine extends MultiblockControllerMachine implements IDisplayUIMachine, StationRelayController {
    private static final ManagedFieldHolder FIELDS=new ManagedFieldHolder(StationMachine.class,MultiblockControllerMachine.MANAGED_FIELD_HOLDER);
    public StationMachine(IMachineBlockEntity holder){super(holder);}
    @Override public ManagedFieldHolder getFieldHolder(){return FIELDS;}
    public StationData.Station station(){if(!(getLevel() instanceof ServerLevel level)||!level.dimension().equals(StationService.host(level.getServer())))return null;var s=StationData.get(level.getServer()).at(getPos().getX(),getPos().getZ());return s!=null&&s.core().equals(getPos())?s:null;}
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
        if(!s.failure.isEmpty())text.add(Component.literal(s.failure));
    }
    private void action(String command,Player player){
        if(!(getLevel() instanceof ServerLevel level)||player.level()!=getLevel()||!player.isAlive()||player.distanceToSqr(Vec3.atCenterOf(getPos()))>64||!isFormed())return;
        var s=station();
        if(s==null||!s.owns(player.getUUID()))return;
        switch(command){
            case "moon"->StationService.depart(s,player.getUUID(),"moon",level);
            case "earth"->StationService.depart(s,player.getUUID(),"earth",level);
            case "lander"->StationService.deployLander(s,player,level);
            case "supply"->StationService.supplyFromPlayer(s,player,level);
            case "qualify"->StationService.qualify(s,player,level);
            case "charge_suit"->StationService.chargeSuit(s,player,level);
            case "airlocks"->{if(player instanceof net.minecraft.server.level.ServerPlayer server)
                cn.minerealms.ImmersiveAstra.station.airlock.StationPorts.install(server,s);}
            default->{}
        }
    }
    @Override
    public ModularUI createUI(Player player) {
        var ui = new ModularUI(318, 232, this, player).background(ConsoleSkin.shell());
        ui.widget(new ImageWidget(7, 6, 304, 24, ConsoleSkin.header()));
        ui.widget(new ComponentPanelWidget(17, 14, List.of(colored(ConsoleSkin.TEXT, "immersiveastra.station.title"))));
        ui.widget(new ImageWidget(9, 36, 148, 84, ConsoleSkin.inset()));
        ui.widget(new ImageWidget(161, 36, 148, 84, ConsoleSkin.inset()));
        ui.widget(telemetry(17, 43, 132, this::stationOverview));
        ui.widget(telemetry(169, 43, 132, this::stationStores));
        ui.widget(new ImageWidget(9, 124, 300, 26, ConsoleSkin.inset()));
        ui.widget(telemetry(17, 128, 284, this::stationAlerts));

        ui.widget(operation(9, 156, 96, "moon", true, player));
        ui.widget(operation(111, 156, 96, "earth", true, player));
        ui.widget(operation(213, 156, 96, "lander", true, player));
        ui.widget(operation(9, 181, 96, "supply", false, player));
        ui.widget(operation(111, 181, 96, "qualify", false, player));
        ui.widget(operation(213, 181, 96, "charge_suit", false, player));
        ui.widget(operation(9, 206, 300, "airlocks", false, player));
        return ui;
    }

    private ComponentPanelWidget telemetry(int x, int y, int width, Consumer<List<Component>> contents) {
        return new ComponentPanelWidget(x, y, contents)
                .textSupplier(getLevel().isClientSide ? null : contents).setMaxWidthLimit(width).setSpace(2);
    }

    private ButtonWidget operation(int x, int y, int width, String command, boolean navigation, Player player) {
        String key = "immersiveastra.station.action." + command;
        // ButtonWidget draws the hover skin as an overlay, so both layers carry the label.
        var label = new TextTexture(key, ConsoleSkin.TEXT).setDropShadow(false).setWidth(width - 12);
        return new ButtonWidget(x, y, width, 21, click -> {
            if (!click.isRemote) action(command, player);
        }).setButtonTexture(ConsoleSkin.button(navigation ? "button_primary" : "button"), label)
                .setHoverTexture(ConsoleSkin.button(navigation ? "button_primary_hover" : "button_hover"), label)
                .setClickedTexture(ConsoleSkin.button("button_pressed"), label);
    }

    private void stationOverview(List<Component> lines) {
        lines.add(colored(ConsoleSkin.TEAL, "immersiveastra.console.station.overview"));
        lines.add(colored(isFormed() ? ConsoleSkin.MUTED : ConsoleSkin.FAULT,
                isFormed() ? "immersiveastra.station.formed" : "gtceu.multiblock.invalid_structure"));
        var s = station();
        if (s == null) {
            lines.add(colored(ConsoleSkin.AMBER, "immersiveastra.station.pending"));
            return;
        }
        lines.add(Component.literal(s.name).withStyle(style -> style.withColor(ConsoleSkin.TEXT & 0xFFFFFF)));
        lines.add(colored(ConsoleSkin.MUTED, "immersiveastra.station.body." + s.body));
        lines.add(colored(ConsoleSkin.TEXT, "immersiveastra.station.travel." + s.travel.name().toLowerCase(Locale.ROOT)));
        lines.add(colored(s.status == StationData.Status.READY ? ConsoleSkin.TEAL : ConsoleSkin.AMBER,
                "immersiveastra.station.status." + s.status.name().toLowerCase(Locale.ROOT)));
    }

    private void stationStores(List<Component> lines) {
        lines.add(colored(ConsoleSkin.TEAL, "immersiveastra.console.station.stores"));
        var s = station();
        if (s == null) {
            lines.add(Component.literal("--").withStyle(style -> style.withColor(ConsoleSkin.MUTED & 0xFFFFFF)));
            return;
        }
        lines.add(colored(ConsoleSkin.TEXT, "immersiveastra.console.station.oxygen", reserve(s.oxygen)));
        lines.add(colored(ConsoleSkin.TEXT, "immersiveastra.console.station.scrubber", reserve(s.absorber)));
        lines.add(colored(ConsoleSkin.TEXT, "immersiveastra.console.station.energy", reserve(s.energy)));
        lines.add(colored(ConsoleSkin.TEXT, "immersiveastra.console.station.fuel", reserve(s.fuel)));
        lines.add(colored(ConsoleSkin.TEXT, "immersiveastra.console.station.oxidizer", reserve(s.oxidizer)));
    }

    private void stationAlerts(List<Component> lines) {
        var s = station();
        if (s != null && !s.failure.isEmpty()) {
            lines.add(Component.literal(s.failure).withStyle(style -> style.withColor(ConsoleSkin.FAULT & 0xFFFFFF)));
        } else if (s != null && s.status == StationData.Status.READY && isFormed()) {
            lines.add(colored(ConsoleSkin.MUTED, "immersiveastra.console.station.nominal"));
        }
    }

    private static String reserve(double value) {
        return String.format(Locale.ROOT, "%,d", (long) value);
    }

    private static Component colored(int color, String key, Object... arguments) {
        return Component.translatable(key, arguments).withStyle(style -> style.withColor(color & 0xFFFFFF));
    }
}
