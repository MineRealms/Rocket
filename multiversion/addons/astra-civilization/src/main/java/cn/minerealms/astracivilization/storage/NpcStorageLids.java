package cn.minerealms.astracivilization.storage;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.bus.api.IEventBus;

public final class NpcStorageLids {
    private static final int OPEN_TICKS = 16;
    // All three mods share the lease on the block entity when their actors use the same box.
    private static final String CLOSE_AT = "AstraNpcStorageCloseAt";
    private static final Map<ServerLevel, Map<BlockPos, Long>> PENDING = new WeakHashMap<>();

    private NpcStorageLids() {}

    public static void register(IEventBus forgeBus) {
        forgeBus.addListener(NpcStorageLids::tick);
        forgeBus.addListener(NpcStorageLids::chunkLoaded);
        forgeBus.addListener(NpcStorageLids::levelUnloaded);
    }

    public static void open(ServerLevel level, BlockPos pos, Mob actor) {
        if (!level.hasChunkAt(pos)) return;
        var tile = level.getBlockEntity(pos);
        if (!(tile instanceof ChestBlockEntity) && !(tile instanceof BarrelBlockEntity)) return;
        actor.swing(InteractionHand.MAIN_HAND);
        holdOpen(level, tile);
        var state = tile.getBlockState();
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            var partner = pos.relative(ChestBlock.getConnectedDirection(state));
            if (level.hasChunkAt(partner) && level.getBlockEntity(partner) instanceof ChestBlockEntity half) {
                holdOpen(level, half);
            }
        }
    }

    private static void holdOpen(ServerLevel level, BlockEntity tile) {
        var pos = tile.getBlockPos();
        var state = tile.getBlockState();
        var data = tile.getPersistentData();
        long closeAt = level.getGameTime() + OPEN_TICKS;
        boolean first = !data.contains(CLOSE_AT);
        data.putLong(CLOSE_AT, closeAt);
        tile.setChanged();
        defer(level, pos, closeAt);
        if (tile instanceof ChestBlockEntity) {
            int players = ChestBlockEntity.getOpenCount(level, pos);
            level.blockEvent(pos, state.getBlock(), 1, Math.max(1, players));
            if (first && players == 0 && playsChestSound(state)) {
                sound(level, pos, true, false);
            }
        } else if (state.hasProperty(BarrelBlock.OPEN) && !state.getValue(BarrelBlock.OPEN)) {
            level.setBlockAndUpdate(pos, state.setValue(BarrelBlock.OPEN, true));
            sound(level, pos, true, true);
        }
    }

    private static void defer(ServerLevel level, BlockPos pos, long time) {
        PENDING.computeIfAbsent(level, ignored -> new HashMap<>()).put(pos.immutable(), time);
    }

    private static void tick(net.neoforged.neoforge.event.tick.LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var pending = PENDING.get(level);
        if (pending == null) return;
        long now = level.getGameTime();
        var iterator = pending.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            if (entry.getValue() > now) continue;
            var pos = entry.getKey();
            var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            var tile = chunk == null ? null : chunk.getBlockEntity(pos);
            if (tile == null || !tile.getPersistentData().contains(CLOSE_AT)) {
                iterator.remove();
                continue;
            }
            long closeAt = tile.getPersistentData().getLong(CLOSE_AT);
            if (closeAt > now) {
                entry.setValue(closeAt);
                continue;
            }
            tile.getPersistentData().remove(CLOSE_AT);
            tile.setChanged();
            close(level, tile);
            iterator.remove();
        }
        if (pending.isEmpty()) PENDING.remove(level);
    }

    private static void close(ServerLevel level, BlockEntity tile) {
        var pos = tile.getBlockPos();
        var state = tile.getBlockState();
        if (tile instanceof ChestBlockEntity) {
            int players = ChestBlockEntity.getOpenCount(level, pos);
            level.blockEvent(pos, state.getBlock(), 1, players);
            if (players == 0 && playsChestSound(state)) sound(level, pos, false, false);
        } else if (tile instanceof BarrelBlockEntity && state.hasProperty(BarrelBlock.OPEN) && state.getValue(BarrelBlock.OPEN)
                && level.getEntitiesOfClass(Player.class, new AABB(pos).inflate(5),
                        player -> !player.isSpectator() && player.containerMenu instanceof ChestMenu menu
                                && menu.getContainer() == tile).isEmpty()) {
            level.setBlockAndUpdate(pos, state.setValue(BarrelBlock.OPEN, false));
            sound(level, pos, false, true);
        }
    }

    private static void chunkLoaded(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) return;
        chunk.getBlockEntities().forEach((pos, tile) -> {
            if (!(tile instanceof ChestBlockEntity) && !(tile instanceof BarrelBlockEntity)) return;
            var data = tile.getPersistentData();
            if (data.contains(CLOSE_AT)) defer(level, pos, data.getLong(CLOSE_AT));
        });
    }

    private static void levelUnloaded(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) PENDING.remove(level);
    }

    private static boolean playsChestSound(BlockState state) {
        return !state.hasProperty(ChestBlock.TYPE) || state.getValue(ChestBlock.TYPE) != ChestType.LEFT;
    }

    private static void sound(ServerLevel level, BlockPos pos, boolean opening, boolean barrel) {
        var event = barrel ? opening ? SoundEvents.BARREL_OPEN : SoundEvents.BARREL_CLOSE
                : opening ? SoundEvents.CHEST_OPEN : SoundEvents.CHEST_CLOSE;
        level.playSound(null, pos, event, SoundSource.BLOCKS, 0.5f, 0.9f + level.getRandom().nextFloat() * 0.1f);
    }
}
