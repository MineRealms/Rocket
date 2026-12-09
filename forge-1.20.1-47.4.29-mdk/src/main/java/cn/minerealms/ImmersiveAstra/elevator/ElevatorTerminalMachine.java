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

    private StationData.Station route() {
        if (!(getLevel() instanceof ServerLevel level)) return null;
        var stations = StationData.get(level.getServer());
        if (layout == ElevatorTerminalLayout.GROUND) {
            return level.dimension().equals(Level.OVERWORLD) ? stations.elevatorAt(getPos()) : null;
        }
        if (!level.dimension().equals(StationService.host(level.getServer()))
                || getFrontFacing() != Direction.NORTH) return null;
        var station = stations.at(getPos().getX(), getPos().getZ());
        return station != null && station.elevatorGround() != null
                && ElevatorTerminalLayout.orbitalController(station.anchor()).equals(getPos()) ? station : null;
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
        if (layout != ElevatorTerminalLayout.GROUND) return null;
        Direction facing = getFrontFacing();
        return getPos().relative(facing.getClockWise(), layout.width / 2 - layout.controllerX())
                .relative(facing.getOpposite(), layout.depth / 2);
    }

    @Override
    public void addDisplayText(List<Component> text) {
        text.add(Component.literal(layout == ElevatorTerminalLayout.GROUND
                ? "太空电梯地面主控" : "太空电梯轨道主控"));
        if (!isFormed()) {
            text.add(Component.translatable("gtceu.multiblock.invalid_structure"));
            return;
        }
        var route = route();
        if (route == null) {
            text.add(Component.literal(layout == ElevatorTerminalLayout.GROUND
                    ? "在主世界登记地面站，附近电梯须相距 1024 格以上"
                    : "主控须位于为地面站预留的轨道坐标并面向北方"));
            return;
        }
        text.add(Component.literal("轨道主控坐标  " + ElevatorTerminalLayout.orbitalController(route.anchor()).toShortString()));
        text.add(Component.literal(relayActive() ? "两端可配对传输" : "等待轨道站成型并启用"));
    }

    private void activate(Player player) {
        if (!(getLevel() instanceof ServerLevel level) || !isFormed() || player.level() != level
                || !player.isAlive() || player.distanceToSqr(Vec3.atCenterOf(getPos())) > 64) return;
        var stations = StationData.get(level.getServer());
        if (layout == ElevatorTerminalLayout.GROUND && level.dimension().equals(Level.OVERWORLD)) {
            try {
                var route = stations.reserveElevator(player.getUUID(), getPos());
                player.displayClientMessage(Component.literal(
                        "轨道主控坐标  " + ElevatorTerminalLayout.orbitalController(route.anchor()).toShortString()), false);
            } catch (IllegalArgumentException conflict) {
                player.displayClientMessage(Component.literal(conflict.getMessage()), false);
            }
        } else if (layout == ElevatorTerminalLayout.ORBIT) {
            var route = route();
            if (route == null || !route.owns(player.getUUID())) return;
            route.status = StationData.Status.READY;
            route.revision++;
            stations.setDirty();
        }
    }

    @Override
    public ModularUI createUI(Player player) {
        var display = new ComponentPanelWidget(10, 12, this::addDisplayText)
                .textSupplier(getLevel().isClientSide ? null : this::addDisplayText).setMaxWidthLimit(250);
        var activate = new ButtonWidget(10, 92, 145, 24, click -> {
            if (!click.isRemote) activate(player);
        }).setButtonTexture(GuiTextures.BUTTON,
                new TextTexture(layout == ElevatorTerminalLayout.GROUND ? "登记地面站" : "启用轨道站").setWidth(136));
        return new ModularUI(270, 126, this, player).background(GuiTextures.BACKGROUND).widget(display).widget(activate);
    }
}
