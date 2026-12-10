package cn.minerealms.ImmersiveAstra.elevator;

import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationRelayController;
import cn.minerealms.ImmersiveAstra.station.StationService;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.texture.TextTexture;
import com.lowdragmc.lowdraglib.gui.widget.ButtonWidget;
import com.lowdragmc.lowdraglib.gui.widget.ComponentPanelWidget;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

public final class ElevatorTerminalMachine extends MultiblockControllerMachine
        implements IDisplayUIMachine, StationRelayController {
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
        text.add(Component.literal((layout.heavy ? "巨型太空电梯" : "太空电梯")
                + (layout.ground ? "地面主控" : "轨道主控")));
        if (!isFormed()) {
            text.add(Component.translatable("gtceu.multiblock.invalid_structure"));
            return;
        }
        var route = route();
        if (route == null) {
            text.add(Component.literal(layout.ground
                    ? "在主世界登记地面站，附近电梯须相距 1024 格以上"
                    : "主控须位于为地面站预留的轨道坐标并面向北方"));
            return;
        }
        text.add(Component.literal("轨道主控坐标  " + ElevatorTerminalLayout.orbitalController(route.anchor(), layout.heavy).toShortString()));
        if (layout.heavy && !layout.ground && getLevel() instanceof ServerLevel server) {
            double progress = HeavyElevatorConstruction.progress(server, route);
            text.add(Component.literal("轨道压力甲板施工 " + (int) (progress * 100) + "%"));
        }
        text.add(Component.literal(relayActive() ? "两端可配对传输" : "等待轨道站成型并启用"));
    }

    boolean activate(Player player) {
        if (!(getLevel() instanceof ServerLevel level) || !isFormed() || player.level() != level
                || !player.isAlive() || player.distanceToSqr(Vec3.atCenterOf(getPos())) > 64) return false;
        if (layout.heavy && getFrontFacing() != Direction.NORTH) {
            player.displayClientMessage(Component.literal("巨型电梯主控须面向北方"), false);
            return false;
        }
        var stations = StationData.get(level.getServer());
        if (layout.ground && level.dimension().equals(Level.OVERWORLD)) {
            var datum = layout.groundDatum(getPos(), getFrontFacing());
            if (layout.heavy && (datum.getY() - 12 < level.getMinBuildHeight()
                    || datum.getY() + 192 >= level.getMaxBuildHeight())) {
                player.displayClientMessage(Component.literal("当前地基高度无法容纳完整巨型塔身"), false);
                return false;
            }
            try {
                var route = stations.reserveElevator(player.getUUID(), getPos(), layout.heavy);
                installGroundAccess(player);
                player.displayClientMessage(Component.literal(
                        "轨道主控坐标  " + ElevatorTerminalLayout.orbitalController(route.anchor(), layout.heavy).toShortString()), false);
                return true;
            } catch (IllegalArgumentException conflict) {
                player.displayClientMessage(Component.literal(conflict.getMessage()), false);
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
            player.displayClientMessage(Component.literal(ElevatorGroundAccess.install(this)
                    ? "通道和泊位控制台已就绪" : "井道或泊位控制台被挡住，请清空该位置后重试。"), false);
        }
    }

    @Override
    public ModularUI createUI(Player player) {
        var display = new ComponentPanelWidget(10, 12, this::addDisplayText)
                .textSupplier(getLevel().isClientSide ? null : this::addDisplayText).setMaxWidthLimit(250);
        var activate = new ButtonWidget(10, 92, 145, 24, click -> {
            if (!click.isRemote) activate(player);
        }).setButtonTexture(GuiTextures.BUTTON,
                new TextTexture(layout.ground ? "登记地面站" : layout.heavy ? "施工 / 启用轨道站" : "启用轨道站").setWidth(136));
        var board = new ButtonWidget(159, 92, 101, 24, click -> {
            if (!click.isRemote && player instanceof ServerPlayer server && !ElevatorTrips.board(server, this, -1)) {
                player.displayClientMessage(Component.literal("没有可登舱的车道，请确认线路已启用且你有访问权限。"), false);
            }
        }).setButtonTexture(GuiTextures.BUTTON, new TextTexture("登舱").setWidth(86));
        var cargo = new ButtonWidget(10, 120, 145, 20, click -> {
            if (!click.isRemote && player instanceof ServerPlayer server) ElevatorTrips.dispatch(server, this, -1);
        }).setButtonTexture(GuiTextures.BUTTON, new TextTexture("无人货运发车").setWidth(136));
        var ui = new ModularUI(270, 150, this, player).background(GuiTextures.BACKGROUND)
                .widget(display).widget(activate).widget(board).widget(cargo);
        if (layout.ground) ui.widget(new ButtonWidget(159, 120, 101, 20, click -> {
            if (!click.isRemote) installGroundAccess(player);
        }).setButtonTexture(GuiTextures.BUTTON, new TextTexture("修建登舱通道").setWidth(90)));
        else ui.widget(new ButtonWidget(159, 120, 101, 20, click -> {
            if (!click.isRemote && player instanceof ServerPlayer server
                    && player.distanceToSqr(Vec3.atCenterOf(getPos())) <= 64) {
                cn.minerealms.ImmersiveAstra.station.airlock.StationPorts.install(server, route());
            }
        }).setButtonTexture(GuiTextures.BUTTON, new TextTexture("施工双门气闸").setWidth(90)));
        return ui;
    }
}
