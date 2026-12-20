package cn.minerealms.ImmersiveAstra.hv.gt;

import cn.minerealms.ImmersiveAstra.hv.HvBlocks;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.lowdragmc.lowdraglib.gui.factory.UIFactory;
import com.lowdragmc.lowdraglib.gui.modular.IUIHolder;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Loaded only on installations with GTCEu and its UI library. */
public final class MissionControlUI {
    private MissionControlUI() {}

    public static void register() {
        UIFactory.register(FACTORY);
    }

    public static void open(BlockPos pos, ServerPlayer pilot) {
        for (Direction direction : Direction.values()) {
            if (FACTORY.openUI(new Connection(pos, pos.relative(direction)), pilot)) return;
        }
        pilot.displayClientMessage(Component.translatable("immersiveastra.hv.mission_control_unavailable"), true);
    }

    private static final UIFactory<Connection> FACTORY = new UIFactory<>(
            ResourceLocation.fromNamespaceAndPath("immersiveastra", "mission_control")) {
        @Override
        protected ModularUI createUITemplate(Connection connection, Player player) {
            Level level = player.level();
            HvGroundMachine pad = findPad(level, connection.pad());
            if (pad == null) return null;
            var session = new Session(level, connection.console(), pad, player);
            return session.isInvalid() ? null : session.createUI(player);
        }

        @Override
        protected Connection readHolderFromSyncData(FriendlyByteBuf buffer) {
            return new Connection(buffer.readBlockPos(), buffer.readBlockPos());
        }

        @Override
        protected void writeHolderToSyncData(FriendlyByteBuf buffer, Connection connection) {
            buffer.writeBlockPos(connection.console()).writeBlockPos(connection.pad());
        }
    };

    private static HvGroundMachine findPad(Level level, BlockPos pos) {
        return level.hasChunkAt(pos) && MetaMachine.getMachine(level, pos) instanceof HvGroundMachine pad
                && pad.launchPad() ? pad : null;
    }

    private record Connection(BlockPos console, BlockPos pad) {}

    private record Session(Level level, BlockPos console, HvGroundMachine pad, Player player) implements IUIHolder {
        @Override
        public ModularUI createUI(Player player) {
            return pad.createConsoleUI(player, this, () -> !isInvalid());
        }

        @Override
        public boolean isInvalid() {
            if (!(level instanceof ServerLevel server)) return false;
            BlockPos controller = pad.getPos();
            if (player.level() != level || !player.isAlive() || player.isSpectator() || !player.mayBuild()
                    || player.distanceToSqr(Vec3.atCenterOf(console)) > 36 || !level.hasChunkAt(console)
                    || !level.getBlockState(console).is(HvBlocks.MISSION_CONTROL.get())
                    || findPad(level, controller) != pad || !pad.isFormed()
                    || !level.mayInteract(player, console) || !level.mayInteract(player, controller)) return true;
            var owner = pad.getOwnerUUID();
            var craft = pad.craft();
            return (owner == null ? !TelemetryAssets.controls(server, controller, player.getUUID())
                    : !owner.equals(player.getUUID())) || (craft != null && !player.getUUID().equals(craft.owner()));
        }

        @Override
        public boolean isRemote() {
            return level.isClientSide;
        }

        @Override
        public void markAsDirty() {}
    }
}
