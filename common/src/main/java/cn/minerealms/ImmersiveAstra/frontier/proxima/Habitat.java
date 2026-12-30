package cn.minerealms.ImmersiveAstra.frontier.proxima;

import cn.minerealms.ImmersiveAstra.environment.industry.Biosphere;
import cn.minerealms.ImmersiveAstra.environment.industry.EcoGrid;
import cn.minerealms.ImmersiveAstra.environment.industry.ServiceBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;

/** Both crops share a seed bank per 16-block section. The debt survives uprooting and replanting. */
abstract class Habitat extends SavedData {
    static final int CAPACITY = 8;
    private static final int RECOVERY_TICKS = 600;
    private static final String KEY = "immersiveastra.proxima.habitat.";
    private final Map<Long, Long> recoveryEnds = new HashMap<>();

    static long section(BlockPos pos) {
        return SectionPos.asLong(pos);
    }

    int seeds(long section, long now) {
        long remaining = Math.max(0, recoveryEnds.getOrDefault(section, now) - now);
        return CAPACITY - (int) Math.min(CAPACITY, (remaining + RECOVERY_TICKS - 1) / RECOVERY_TICKS);
    }

    void change(long section, long now, int consumed) {
        if (consumed == 0 || (consumed < 0 && seeds(section, now) == CAPACITY)) return;
        long end = Math.max(now, recoveryEnds.getOrDefault(section, now)) + consumed * RECOVERY_TICKS;
        if (end <= now) recoveryEnds.remove(section);
        else recoveryEnds.put(section, Math.min(end, now + CAPACITY * RECOVERY_TICKS));
        setDirty();
    }

    int collect(long section, long now, boolean intensive, boolean sheltered, int base) {
        int before = seeds(section, now);
        change(section, now, intensive ? 3 : sheltered ? 0 : 1);
        if (before < 3) return 1;
        if (intensive) return base + 3;
        return sheltered ? base + 1 : base;
    }

    /** A shaded, uncut fungal bed acts as a refuge. Only inspect loaded neighbors of the harvest. */
    private static boolean refuge(ServerLevel level, BlockPos pos) {
        for (var neighbor : BlockPos.betweenClosed(pos.offset(-2, 0, -2), pos.offset(2, 0, 2))) {
            if (pos.equals(neighbor) || !level.hasChunkAt(neighbor)) continue;
            var state = level.getBlockState(neighbor);
            if (state.is(ProximaFrontier.FUNGUS.get()) && state.getValue(Forage.AGE) == 2
                    && level.getRawBrightness(neighbor, 0) <= 10) return true;
        }
        return false;
    }

    static void visit(ServerLevel level, BlockPos pos, boolean pollinating) {
        if (!level.dimension().location().equals(ProximaFrontier.PLANET)) return;
        var habitat = HabitatData.get(level);
        int change = pollinating ? (refuge(level, pos) ? -2 : -1) : 1;
        habitat.change(section(pos), level.getGameTime(), change);
    }

    static void harvest(ServerLevel level, BlockPos pos, BlockState state, Player player, boolean fungus) {
        if (!player.mayBuild() || !level.mayInteract(player, pos) || level.getBlockState(pos) != state) return;
        boolean local = level.dimension().location().equals(ProximaFrontier.PLANET);
        if (local && player.getMainHandItem().is(ServiceBlocks.COOLANT.get())) {
            HabitatData.get(level).restore(level, pos, player);
            return;
        }
        if (state.getValue(Forage.AGE) < 2 || !level.setBlock(pos, state.setValue(Forage.AGE, 0), Block.UPDATE_CLIENTS))
            return;
        int yield = 2 + level.random.nextInt(2);
        if (local) {
            var habitat = HabitatData.get(level);
            long section = section(pos);
            long now = level.getGameTime();
            boolean intensive = player.isShiftKeyDown();
            boolean refuge = refuge(level, pos);
            yield = habitat.collect(section, now, intensive, refuge, yield);
            if (intensive) {
                EcoGrid.emit(level, pos, player.getUUID(), "dust", refuge ? 1 : 3);
            } else if (refuge && Biosphere.wildlife(level, pos)) {
                habitat.change(section, now, -1);
            }
            player.displayClientMessage(Component.translatable(KEY + (intensive ? "intensive" : "harvest"),
                    yield, habitat.seeds(section, now)), true);
        }
        var produce = fungus ? ProximaFrontier.CAP : ProximaFrontier.BERRY;
        Block.popResource(level, pos, new ItemStack(produce.get(), yield));
    }

    final void restore(ServerLevel level, BlockPos pos, Player player) {
        long section = section(pos);
        long now = level.getGameTime();
        if (seeds(section, now) == CAPACITY) {
            player.displayClientMessage(Component.translatable(KEY + "full"), true);
            return;
        }
        var battery = player.getOffhandItem().copy();
        if (!HabitatData.powered(battery)) {
            player.displayClientMessage(Component.translatable(KEY + "power"), true);
            return;
        }
        player.setItemInHand(InteractionHand.OFF_HAND, battery);
        player.getMainHandItem().shrink(1);
        change(section, now, -4);
        player.displayClientMessage(Component.translatable(KEY + "restored", seeds(section, now)), true);
    }

    void read(CompoundTag tag) {
        var entries = tag.getLongArray("Sections");
        for (int i = 0; i + 1 < entries.length; i += 2) recoveryEnds.put(entries[i], entries[i + 1]);
    }

    CompoundTag write(CompoundTag tag, long now) {
        recoveryEnds.values().removeIf(end -> end <= now);
        long[] entries = new long[recoveryEnds.size() * 2];
        int index = 0;
        for (var entry : recoveryEnds.entrySet()) {
            entries[index++] = entry.getKey();
            entries[index++] = entry.getValue();
        }
        tag.putLongArray("Sections", entries);
        return tag;
    }
}
