package cn.minerealms.ImmersiveAstra.station.airlock;

import cn.minerealms.ImmersiveAstra.station.StationBlocks;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Retrofit the designed pressure interfaces. Existing player-built machinery is never replaced. */
public final class StationPorts {
    private static final int DEPTH = 4;

    private StationPorts() {}

    public static AirlockController dockingAirlock(net.minecraft.server.level.ServerLevel level, StationData.Station station) {
        if (station == null) return null;
        var anchor = station.anchor();
        BlockPos pos = station.isHeavyElevator() ? gate(anchor, Direction.NORTH, 93, 25, 10, 8, 0).origin()
                : station.isElevator() ? smallGate(anchor, Direction.NORTH).origin() : anchor.offset(1, 0, -2);
        if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof AirlockController control)
                || !control.isDockingPort(station.owner)) return null;
        return control;
    }

    public static void install(ServerPlayer player, StationData.Station station) {
        var level = player.serverLevel();
        if (station == null || !station.owns(player.getUUID()) || station.status != StationData.Status.READY
                || !level.dimension().equals(StationService.host(player.server))) return;
        var plan = new LinkedHashMap<BlockPos, BlockState>();
        var gates = new ArrayList<AirlockFrame>();
        var casing = StationBlocks.CASING.get().defaultBlockState();
        var anchor = station.anchor();
        if (!station.isElevator()) {
            gates.add(new AirlockFrame(anchor.offset(1, 0, -2), Direction.NORTH, 2, 2));
            for (int u = 1; u <= 4; u++) for (int v = 0; v <= 3; v++) {
                if (u == 1 || u == 4 || v == 0 || v == 3) plan.put(anchor.offset(u, v, -1), casing);
            }
        } else {
            for (var side : Direction.Plane.HORIZONTAL) {
                if (station.isHeavyElevator()) {
                    gates.add(gate(anchor, side, 64, 48, 10, 8, 0));
                    sealShaft(plan, anchor, side, casing);
                    for (int offset : new int[]{-56, 0, 56}) {
                        var socket = gate(anchor, side, 93, 25, 10, 8, offset);
                        if (side == Direction.NORTH && offset == 0) gates.add(socket);
                        else socket.allPanels(pos -> { plan.put(pos, casing); return true; });
                    }
                } else {
                    gates.add(smallGate(anchor, side));
                }
            }
        }
        for (var gate : gates) addGate(plan, gate, casing);

        Map<Item, Integer> costs = new HashMap<>();
        var buildable = new LinkedHashMap<BlockPos, BlockState>();
        for (var entry : plan.entrySet()) {
            var pos = entry.getKey();
            if (!level.hasChunkAt(pos)) {
                feedback(player, "site_obstructed", pos.toShortString());
                return;
            }
            var current = level.getBlockState(pos);
            if (current.equals(entry.getValue()) || current.is(AirlockBlocks.PANEL.get())) continue;
            if (!replaceable(current) || level.getBlockEntity(pos) != null
                    || level.players().stream().anyMatch(p -> p.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(pos)))) {
                feedback(player, "site_obstructed", pos.toShortString());
                return;
            }
            costs.merge(entry.getValue().getBlock().asItem(), 1, Integer::sum);
            buildable.put(pos, entry.getValue());
        }
        if (!player.isCreative()) {
            var available = new HashMap<Item, Integer>();
            for (Item item : costs.keySet()) available.put(item, player.getInventory().countItem(item));
            int missing = buildable.size();
            costs.clear();
            buildable.entrySet().removeIf(entry -> {
                var item = entry.getValue().getBlock().asItem();
                int left = available.get(item);
                if (left <= 0) return true;
                available.put(item, left - 1);
                costs.merge(item, 1, Integer::sum);
                return false;
            });
            for (var cost : costs.entrySet()) {
                player.getInventory().clearOrCountMatchingItems(stack -> stack.is(cost.getKey()), cost.getValue(), player.inventoryMenu.getCraftSlots());
            }
            if (missing > buildable.size()) feedback(player, "remaining", missing - buildable.size());
        }
        buildable.forEach((pos, state) -> level.setBlock(pos, state, Block.UPDATE_ALL));
        int formed = 0;
        for (var gate : gates) {
            if (gate.complete(level) && gate.outer(DEPTH).complete(level) && PressureSeal.chamberLeak(level, gate, DEPTH) == null
                    && level.getBlockEntity(gate.origin()) instanceof AirlockController core && core.commission(player)) formed++;
        }
        StationPressure.invalidate(level, station);
        feedback(player, "ports_installed", formed, gates.size());
    }

    private static boolean replaceable(BlockState state) {
        return state.isAir() || cn.minerealms.ImmersiveAstra.station.StationSkin.deck(state) || state.is(StationBlocks.RIB.get())
                || state.is(GTBlocks.CASING_STEEL_SOLID.get()) || state.is(GTBlocks.CASING_STAINLESS_CLEAN.get());
    }

    private static AirlockFrame gate(BlockPos anchor, Direction side, int radius, int floor, int width, int height, int offset) {
        var across = side.getClockWise();
        boolean negative = side.getAxisDirection() == Direction.AxisDirection.NEGATIVE;
        // Heavy room bounds are block boundaries. The small elevator's exterior wall sits at ±radius.
        int wall = radius + (negative && radius >= 64 ? 1 : 0);
        int start = -(width / 2 + 1) + (width % 2 == 0 && across.getAxisDirection() == Direction.AxisDirection.NEGATIVE ? 1 : 0);
        return new AirlockFrame(anchor.relative(side, wall).relative(across, offset + start).above(floor), side, width, height);
    }

    private static AirlockFrame smallGate(BlockPos anchor, Direction side) {
        int radius = side.getAxis() == Direction.Axis.X ? 12 : 8;
        // The north opening shares its left pier with the standard elevator controller.
        return gate(anchor, side, radius, 0, side == Direction.NORTH ? 2 : 3, 3, side == Direction.NORTH ? 1 : 0);
    }

    private static void addGate(Map<BlockPos, BlockState> plan, AirlockFrame gate, BlockState casing) {
        var frame = AirlockBlocks.FRAME.get().defaultBlockState();
        var controller = AirlockBlocks.CONTROLLER.get().defaultBlockState().setValue(AirlockBlocks.FACING, gate.outward());
        for (int d = 0; d <= DEPTH; d++) {
            boolean end = d == 0 || d == DEPTH;
            for (int u = 0; u <= gate.width() + 1; u++) {
                for (int v = 0; v <= gate.height() + 1; v++) {
                    boolean border = u == 0 || u == gate.width() + 1 || v == 0 || v == gate.height() + 1;
                    if (border) plan.put(gate.cell(u, v, d), end ? u == 0 && v == 0 ? controller : frame : casing);
                }
            }
        }
    }

    private static void sealShaft(Map<BlockPos, BlockState> plan, BlockPos anchor, Direction side, BlockState casing) {
        int signOffset = side.getAxisDirection() == Direction.AxisDirection.NEGATIVE ? 1 : 0;
        for (int v = 26; v < 44; v++) {
            for (int r = 85; r <= 89; r++) {
                for (int t = -2; t <= 2; t++) {
                    if (r != 85 && r != 89 && Math.abs(t) != 2) continue;
                    plan.put(anchor.relative(side, r + signOffset).relative(side.getClockWise(), t).above(v), casing);
                }
            }
        }
    }

    private static void feedback(ServerPlayer player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("immersiveastra.airlock." + key, args), false);
    }
}
