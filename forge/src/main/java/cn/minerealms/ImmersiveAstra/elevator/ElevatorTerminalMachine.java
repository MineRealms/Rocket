package cn.minerealms.ImmersiveAstra.elevator;

import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationRelayController;
import cn.minerealms.ImmersiveAstra.station.StationService;
import cn.minerealms.ImmersiveAstra.ui.ControlPanel;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import com.lowdragmc.lowdraglib.gui.widget.ButtonWidget;
import com.lowdragmc.lowdraglib.gui.texture.TextTexture;
import com.lowdragmc.lowdraglib.gui.texture.ColorRectTexture;
import java.util.List;
import java.util.UUID;

public final class ElevatorTerminalMachine extends MultiblockControllerMachine
        implements IDisplayUIMachine, StationRelayController {
    @Override public void asyncCheckPattern(long period) { ElevatorFormation.schedule(this, period); }

    private static final ManagedFieldHolder FIELDS =
            new ManagedFieldHolder(ElevatorTerminalMachine.class, MultiblockControllerMachine.MANAGED_FIELD_HOLDER);
    private final ElevatorTerminalLayout layout;

    ElevatorTerminalMachine(IMachineBlockEntity holder, ElevatorTerminalLayout layout) {
        super(holder);
        this.layout = layout;
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return FIELDS;
    }

    StationData.Station route() {
        if (!(getLevel() instanceof ServerLevel level)) return null;
        var stations = StationData.get(level.getServer());
        if (layout.ground) {
            var route = level.dimension().equals(Level.OVERWORLD) ? stations.elevatorAt(getPos()) : null;
            return route != null && route.isHeavyElevator() == layout.heavy ? route : null;
        }
        if (!level.dimension().equals(StationService.host(level.getServer()))
                || getFrontFacing() != Direction.NORTH) return null;
        var station = stations.at(getPos().getX(), getPos().getZ());
        return station != null && station.elevatorGround() != null
                && station.isHeavyElevator() == layout.heavy
                && ElevatorTerminalLayout.orbitalController(station.anchor(), layout.heavy).equals(getPos()) ? station : null;
    }

    @Override
    public UUID relayOwner() {
        var route = route();
        return route == null ? null : route.owner;
    }

    @Override
    public UUID relayNetwork() {
        var route = route();
        return route == null ? null : route.id;
    }

    @Override
    public boolean relayActive() {
        var route = route();
        return isFormed() && route != null && route.status == StationData.Status.READY;
    }

    @Override
    public BlockPos relayGroundTicketCenter() {
        return layout.ground ? layout.groundDatum(getPos(), getFrontFacing()).above() : null;
    }

    @Override
    public boolean acceptsWallPort(BlockPos position) {
        var station = route();
        if (station == null || !relayActive()) return false;
        BlockPos origin = layout.ground ? layout.groundDatum(getPos(), getFrontFacing()) : station.anchor();
        int x = Math.abs(position.getX() - origin.getX()), z = Math.abs(position.getZ() - origin.getZ());
        int y = position.getY() - origin.getY();
        if (layout.heavy) return x <= 112 && z <= 112 && y >= -14 && y <= (layout.ground ? 192 : 68);
        return x <= (layout.ground ? 16 : 12) && z <= (layout.ground ? 16 : 8) && y >= 0 && y <= layout.height;
    }

    @Override
    public void addDisplayText(List<Component> text) {
        text.add(Component.translatable("ia.outreach.lift." + (layout.heavy ? "heavy_" : "")
                + (layout.ground ? "ground" : "orbit")));
        if (!isFormed()) {
            text.add(Component.translatable("gtceu.multiblock.invalid_structure"));
            return;
        }
        var route = route();
        if (route == null) {
            text.add(Component.translatable(layout.ground ? "ia.outreach.lift.register" : "ia.outreach.lift.orientation"));
            return;
        }
        text.add(Component.translatable("ia.outreach.lift.position", ElevatorTerminalLayout.orbitalController(route.anchor(), layout.heavy).toShortString()));
        if (getLevel() instanceof ServerLevel server) {
            if (layout.heavy) text.add(Component.translatable("immersiveastra.elevator.control.signed_materials",
                    HeavyElevatorConstruction.delivered(server, route), HeavyElevatorConstruction.PRICE));
            double progress = HeavyElevatorConstruction.progress(server, route);
            if (layout.heavy || progress > 0) text.add(Component.translatable(
                    "immersiveastra.elevator.control.orbital_progress", (int) (progress * 100)));
            var obstruction = HeavyElevatorConstruction.obstruction(server, route);
            if (obstruction != null) text.add(Component.translatable(
                    "immersiveastra.elevator.control.obstruction", obstruction.toShortString()));
        }
        text.add(Component.translatable(relayActive() ? "ia.outreach.lift.online" : "ia.outreach.lift.wait"));
    }

    boolean activate(Player player) {
        if (!(getLevel() instanceof ServerLevel level) || !isFormed() || player.level() != level
                || !player.isAlive() || player.distanceToSqr(Vec3.atCenterOf(getPos())) > 64) return false;
        if (layout.heavy && getFrontFacing() != Direction.NORTH) {
            player.displayClientMessage(Component.translatable("ia.outreach.lift.north"), false);
            return false;
        }
        var stations = StationData.get(level.getServer());
        if (layout.ground && level.dimension().equals(Level.OVERWORLD)) {
            var datum = layout.groundDatum(getPos(), getFrontFacing());
            if (layout.heavy && (datum.getY() - 12 < level.getMinBuildHeight()
                    || datum.getY() + 192 >= level.getMaxBuildHeight())) {
                player.displayClientMessage(Component.translatable("ia.outreach.lift.tall"), false);
                return false;
            }
            try {
                var route = stations.reserveElevator(player.getUUID(), getPos(), layout.heavy);
                installGroundAccess(player);
                player.displayClientMessage(Component.translatable("ia.outreach.lift.position",
                        ElevatorTerminalLayout.orbitalController(route.anchor(), layout.heavy).toShortString()), false);
                return true;
            } catch (IllegalArgumentException conflict) {
                player.displayClientMessage(Component.translatable(conflict.getMessage()), false);
            }
        } else if (!layout.ground) {
            var route = route();
            if (route == null || !route.owns(player.getUUID())) return false;
            if (layout.heavy && !HeavyElevatorConstruction.complete(level, route)) {
                if (!(player instanceof ServerPlayer actor)) return false;
                return HeavyElevatorConstruction.request(level, route, actor);
            }
            route.status = StationData.Status.READY;
            route.revision++;
            stations.setDirty();
            return true;
        }
        return false;
    }

    ElevatorTerminalLayout layout() {
        return layout;
    }

    private void installGroundAccess(Player player) {
        var route = route();
        if (layout.ground && route != null && route.owns(player.getUUID())
                && player.distanceToSqr(Vec3.atCenterOf(getPos())) <= 64) {
            player.displayClientMessage(Component.translatable(ElevatorGroundAccess.install(this)
                    ? "ia.outreach.lift.access" : "ia.outreach.lift.blocked"), false);
        }
    }

    private List<ControlPanel.Meter> laneMeters() {
        var route = route();
        if (route == null || !isFormed() || !(getLevel() instanceof ServerLevel level)) return List.of();
        return ElevatorTrips.get(level.getServer()).snapshot(route).stream().map(cabin -> {
            boolean moving = cabin.remaining() > 0;
            String destination = cabin.departure() == ElevatorTrips.Dock.GROUND ? "ground" : "orbit";
            if (moving) destination = destination.equals("ground") ? "orbit" : "ground";
            String key = "immersiveastra.elevator.control.";
            int progress = moving ? (cabin.duration() - cabin.remaining()) * 100 / Math.max(1, cabin.duration()) : 100;
            var title = Component.translatable(key + (moving ? "moving" : "docked"),
                    cabin.lane() + 1, Component.translatable(key + destination));
            return new ControlPanel.Meter(title, progress, moving ? 0xff8ee3ff : 0xff93dabe);
        }).toList();
    }

    @Override
    public ModularUI createUI(Player player) {
        int width=374;
        var ui=new ModularUI(width,246,this,player).background(new ColorRectTexture(0xff101b24));
        var equipment=new WidgetGroup(0,0,width,246);
        equipment.addWidget(ControlPanel.details(7, 31, width - 14, 90, getLevel().isClientSide ? null : this::addDisplayText));
        equipment.addWidget(ControlPanel.meters(125, width, 2, getLevel().isClientSide ? null : this::laneMeters));
        String key = "immersiveastra.elevator.control.";
        equipment.addWidget(ControlPanel.button(7, 176, 176, 20, key + (layout.ground ? "register" : "activate"), () -> activate(player)));
        equipment.addWidget(ControlPanel.button(190, 176, 176, 20, key + "board", () -> {
            if (player instanceof ServerPlayer server && !ElevatorTrips.board(server, this, -1))
                player.displayClientMessage(Component.translatable(key + "no_cabin"), false);
        }));
        equipment.addWidget(ControlPanel.button(7, 199, 176, 20, key + "freight", () -> {
            if (player instanceof ServerPlayer server) ElevatorTrips.dispatch(server, this, -1);
        }));
        equipment.addWidget(ControlPanel.button(190, 199, 176, 20, key + (layout.ground ? "access" : "airlock"), () -> {
            if (layout.ground) installGroundAccess(player);
            else if (player instanceof ServerPlayer server && player.distanceToSqr(Vec3.atCenterOf(getPos())) <= 64)
                cn.minerealms.ImmersiveAstra.station.airlock.StationPorts.install(server, route());
        }));
        if (layout == ElevatorTerminalLayout.GROUND) {
            equipment.addWidget(ControlPanel.button(7, 222, 359, 20, key + "commission_standard", () -> {
                if (!(player instanceof ServerPlayer actor) || !(getLevel() instanceof ServerLevel level)
                        || !actor.isAlive() || actor.distanceToSqr(Vec3.atCenterOf(getPos())) > 64 || !isFormed()) return;
                var route = route();
                if (route != null) HeavyElevatorConstruction.commissionStandard(level, route, actor);
            }));
        }

        var console=new LiftConsole(player,this,layout.heavy) {
            @Override List<Row> snapshot(ServerPlayer actor, ElevatorTerminalMachine terminal) {
                return ElevatorTrips.schedule(actor,terminal).stream().map(r -> new Row(r.lane(),r.up(),r.remaining(),r.duration(),
                        r.countdown(),r.seats(),r.occupied(),r.reserved(),r.automatic(),r.tier(),r.energy(),r.names())).toList();
            }
            @Override void act(ServerPlayer actor, ElevatorTerminalMachine terminal, int lane, int action) {
                ElevatorTrips.scheduleAction(actor,terminal,lane,action);
            }
            @Override public void readUpdateInfo(int id, net.minecraft.network.FriendlyByteBuf buffer) {
                if(id==67) update(buffer); else super.readUpdateInfo(id,buffer);
            }
            @Override public void handleClientAction(int id, net.minecraft.network.FriendlyByteBuf buffer) {
                if(id==68) command(buffer); else super.handleClientAction(id,buffer);
            }
        };
        equipment.setVisible(false);
        ui.widget(equipment).widget(console);
        for(int i=0;i<2;i++) {
            boolean dispatch=i==0;
            ui.widget(new ButtonWidget(7+181*i,5,179,21,click->{
                if(click.isRemote) {
                    equipment.setVisible(!dispatch);
                    equipment.setActive(!dispatch);
                    console.setVisible(dispatch);
                    console.setActive(dispatch);
                }
            }).setButtonTexture(new ColorRectTexture(dispatch?0xff175a62:0xff263f52),
                    new TextTexture(dispatch?"ia.lift.board.tab":"ia.lift.board.equipment").setWidth(172).setColor(0xffe2f8ff))
                    .setHoverTexture(new ColorRectTexture(0x447effee)));
        }
        return ui;
    }
}
