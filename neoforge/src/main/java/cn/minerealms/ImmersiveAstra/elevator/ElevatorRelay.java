package cn.minerealms.ImmersiveAstra.elevator;

import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import com.gregtechceu.gtceu.api.capability.IEnergyContainer;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.data.item.GTItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.List;

/** Both endpoints must still belong to the same assembled, owner-bound route on every transfer. */
final class ElevatorRelay {
    private static final String SELECTION = "ImmersiveAstraElevatorSource";
    private static final int MAX_LINKS = 32;
    private record Link(BlockPos input, BlockPos output, boolean up) {}
    private final List<Link> links = new ArrayList<>();

    void load(CompoundTag row) {
        for (var value : row.getList("Power", Tag.TAG_COMPOUND)) {
            var tag = (CompoundTag) value;
            if (links.size() < MAX_LINKS) links.add(new Link(BlockPos.of(tag.getLong("In")),
                    BlockPos.of(tag.getLong("Out")), tag.getBoolean("Up")));
        }
    }

    void save(CompoundTag row) {
        var list = new ListTag();
        for (var link : links) {
            var tag = new CompoundTag();
            tag.putLong("In", link.input.asLong());
            tag.putLong("Out", link.output.asLong());
            tag.putBoolean("Up", link.up);
            list.add(tag);
        }
        row.put("Power", list);
    }

    static void interact(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !event.getEntity().isShiftKeyDown()
                || event.getEntity().isSpectator() || !event.getItemStack().is(GTItems.TOOL_DATA_STICK.get())) return;
        var level = event.getLevel();
        boolean ground = level.dimension() == Level.OVERWORLD;
        if ((!ground && !SpaceRuntime.inSpace(level)) || !(event.getEntity() instanceof ServerPlayer player)
                || !player.mayBuild() || !player.isAlive()) return;
        var pos = event.getPos().immutable();
        var data = ElevatorRoutes.get(player.serverLevel());
        for (var route : data.routes) {
            if (!route.owner().equals(player.getUUID()) || route.ground() == null) continue;
            var controller = ground ? route.ground() : route.orbit();
            if (!pos.closerThan(controller, route.heavy() ? 300 : 48)) continue;
            var hatch = port(player.serverLevel(), controller, pos, route.owner(), route.heavy(), ground);
            if (hatch == null) continue;
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            var relay = data.relay(route);
            var stick = event.getItemStack();
            if (hatch.getInputVoltage() > 0) {
                var selected = new CompoundTag();
                selected.putLong("Input", pos.asLong());
                selected.putLong("Ground", route.ground().asLong());
                selected.putLong("Orbit", route.orbit().asLong());
                selected.putBoolean("Up", ground);
                CustomData.update(DataComponents.CUSTOM_DATA, stick, tag -> tag.put(SELECTION, selected));
                message(player, "source");
                return;
            }
            var tag = stick.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
            if (!tag.contains(SELECTION)) {
                if (relay.links.removeIf(link -> link.up != ground && link.output.equals(pos))) {
                    data.setDirty();
                    message(player, "disconnected");
                } else message(player, "select");
                return;
            }
            var selected = tag.getCompound(SELECTION);
            var input = BlockPos.of(selected.getLong("Input"));
            var other = ground ? player.server.getLevel(SpaceRuntime.host()) : player.server.overworld();
            var sourceController = ground ? route.orbit() : route.ground();
            if (other == null || selected.getBoolean("Up") == ground || selected.getLong("Ground") != route.ground().asLong()
                    || selected.getLong("Orbit") != route.orbit().asLong()
                    || !sourceController.closerThan(input, route.heavy() ? 300 : 48)) {
                message(player, "wrong");
                return;
            }
            ElevatorRoutes.terminal(other, sourceController, !ground, route.heavy(), true);
            other.getChunkAt(input);
            var source = port(other, sourceController, input, route.owner(), route.heavy(), !ground);
            if (source == null || source.getInputVoltage() <= 0 || source.getInputVoltage() != hatch.getOutputVoltage()) {
                message(player, "voltage");
                return;
            }
            if (relay.links.size() >= MAX_LINKS) {
                message(player, "limit");
                return;
            }
            relay.links.removeIf(link -> link.up != ground && (link.output.equals(pos) || link.input.equals(input)));
            relay.links.add(new Link(input, pos, !ground));
            data.setDirty();
            CustomData.update(DataComponents.CUSTOM_DATA, stick, root -> root.remove(SELECTION));
            message(player, "linked");
            return;
        }
    }

    private static void message(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable("astra.lift.relay." + key), true);
    }

    private static IEnergyContainer port(ServerLevel level, BlockPos controller, BlockPos pos, java.util.UUID owner, boolean heavy, boolean ground) {
        if (!level.hasChunkAt(controller) || !level.hasChunkAt(pos)) return null;
        var terminal = ElevatorRoutes.terminal(level, controller, ground, heavy, false);
        if (!ElevatorRoutes.terminalOwnedBy(terminal, owner)
                || !(MetaMachine.getMachine(level, pos) instanceof EnergyHatchPartMachine hatch)
                || hatch.getClass() != EnergyHatchPartMachine.class || !hatch.isWorkingEnabled()) return null;
        var controllers = hatch.getControllers();
        if (!controllers.isEmpty())
            return controllers.size() == 1 && controllers.contains(terminal) ? hatch.energyContainer : null;
        if (!wall(terminal, pos) || hatch.getOwnerUUID() != null && !owner.equals(hatch.getOwnerUUID())) return null;
        // A stand-alone hatch must be set into the casing, not simply placed near a tower.
        var facing = hatch.getFrontFacing();
        for (var direction : Direction.values()) {
            if (direction.getAxis() == facing.getAxis()) continue;
            var side = pos.relative(direction);
            if (!level.hasChunkAt(side) || !level.getBlockState(side).isFaceSturdy(level, side, direction.getOpposite())) return null;
        }
        return hatch.energyContainer;
    }

    static boolean wall(ElevatorTerminalMachine terminal, BlockPos pos) {
        boolean ground = terminal.layout.ground;
        var origin = terminal.layout.heavy && !ground ? terminal.getPos().offset(0, -26, 83)
                : terminal.layout.groundDatum(terminal.getPos(), terminal.getFrontFacing());
        int x = Math.abs(pos.getX() - origin.getX()), z = Math.abs(pos.getZ() - origin.getZ());
        int y = pos.getY() - origin.getY();
        if (terminal.layout.heavy) return x <= 112 && z <= 112 && y >= -14 && y <= (ground ? 192 : 68);
        return x <= (ground ? 16 : 12) && z <= (ground ? 16 : 8) && y >= 0 && y <= terminal.layout.height;
    }

    void tick(ElevatorRoutes.Route route, ServerLevel ground, ServerLevel space) {
        if (links.isEmpty() || route.ground() == null || space == null) return;
        long now = ground.getGameTime();
        if (now % 20 == 0 && (near(ground, route.ground()) || near(space, route.orbit()))) {
            ElevatorRoutes.keep(ground, route.ground(), route.heavy() ? 2 : 3);
            ElevatorRoutes.keep(space, route.orbit(), route.heavy() ? 2 : 3);
            for (var link : links) {
                ElevatorRoutes.keep(link.up ? ground : space, link.input, 1);
                ElevatorRoutes.keep(link.up ? space : ground, link.output, 1);
            }
        }
        if (!ground.hasChunkAt(route.ground()) || !space.hasChunkAt(route.orbit())) return;
        for (var link : links) {
            var in = port(link.up ? ground : space, link.up ? route.ground() : route.orbit(), link.input, route.owner(), route.heavy(), link.up);
            if (in == null) continue;
            var out = port(link.up ? space : ground, link.up ? route.orbit() : route.ground(), link.output, route.owner(), route.heavy(), !link.up);
            if (out != null) energy(in, out);
        }
    }

    private static boolean near(ServerLevel level, BlockPos pos) {
        for (var player : level.players()) if (player.blockPosition().closerThan(pos, 160)) return true;
        return false;
    }

    static void energy(IEnergyContainer source, IEnergyContainer target) {
        long voltage = source.getInputVoltage();
        long amperage = Math.min(source.getInputAmperage(), target.getOutputAmperage());
        if (voltage <= 0 || voltage != target.getOutputVoltage() || amperage <= 0) return;
        long rate = voltage * Math.min(amperage, Long.MAX_VALUE / voltage);
        long amount = Math.min(rate, Math.min(source.getEnergyStored(), target.getEnergyCanBeInserted()));
        if (amount <= 0) return;
        long removed = source.removeEnergy(amount);
        if (removed <= 0) return;
        long inserted = target.addEnergy(removed);
        if (inserted < removed) source.addEnergy(removed - inserted);
    }
}
