package cn.minerealms.astracivilization.bandfolk;

import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

@net.neoforged.fml.common.EventBusSubscriber(modid = Bandfolk.ID)
public final class ZombieChestOwnership {
    private static final String OWNED = "bandfolk:owned_chest";
    private static final String WORLD_LOOT = "bandfolk:world_loot_chest";
    private static final int PLACEMENT_GRACE_TICKS = 400;
    private static final Map<ServerLevel, Long2LongOpenHashMap> FRESH_BLOCKS = new WeakHashMap<>();

    private static final Field LOOT_TABLE = findLootTableField();

    private ZombieChestOwnership() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void placed(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof Player || event.getEntity() instanceof HandEntity)) return;
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            multi.getReplacedBlockSnapshots().forEach(snapshot -> recordPlacement(level, snapshot));
        } else {
            recordPlacement(level, event.getBlockSnapshot());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void broken(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getState().is(BlockTags.PLANKS))
            ZombieBuiltPlanks.forget(level, event.getPos());
    }

    private static void recordPlacement(ServerLevel level, BlockSnapshot snapshot) {
        ZombieBuiltPlanks.updatePlacement(level, snapshot);
        BlockPos pos = snapshot.getPos();
        var state = level.getBlockState(pos);
        if (snapshot.getState().is(state.getBlock())) return;
        if (level.getBlockEntity(pos) instanceof ChestBlockEntity chest) {
            chest.getPersistentData().putBoolean(OWNED, true);
            chest.setChanged();
        } else if (state.is(BlockTags.WOODEN_DOORS) && state.getBlock() instanceof DoorBlock) {
            if (state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER) pos = pos.below();
        } else {
            return;
        }
        FRESH_BLOCKS.computeIfAbsent(level, ignored -> new Long2LongOpenHashMap())
                .put(pos.asLong(), level.getGameTime() + PLACEMENT_GRACE_TICKS);
    }

    static boolean newlyPlaced(ServerLevel level, BlockPos pos) {
        var deadline = FRESH_BLOCKS.get(level);
        return deadline != null && deadline.get(pos.asLong()) > level.getGameTime();
    }

    @SubscribeEvent
    public static void expireFreshBlocks(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.getGameTime() % 100 != 0)
            return;
        var deadlines = FRESH_BLOCKS.get(level);
        if (deadlines != null) deadlines.values().removeIf((long time) -> time <= level.getGameTime());
    }

    private static Field findLootTableField() {
        // Forge 1.20.1 uses named fields in development and SRG fields in release builds.
        for (String name : new String[]{"lootTable", "f_59605_"}) {
            try {
                var field = RandomizableContainerBlockEntity.class.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {}
        }
        throw new IllegalStateException("Could not locate the container loot table on Forge 1.20.1");
    }

    static @Nullable ResourceLocation pendingLootTable(RandomizableContainerBlockEntity container) {
        try {
            Object value = LOOT_TABLE.get(container);
            if (value instanceof ResourceLocation location) return location;
            if (value instanceof ResourceKey<?> key) return key.location();
            return null;
        } catch (IllegalAccessException error) {
            throw new IllegalStateException("Could not read the container loot table", error);
        }
    }

    public static void rememberLootSource(RandomizableContainerBlockEntity container) {
        if (!(container instanceof ChestBlockEntity chest) || chest.getLevel() == null || chest.getLevel().isClientSide) return;
        var lootTable = pendingLootTable(chest);
        if (lootTable == null) return;
        chest.getPersistentData().putBoolean(villageLoot(lootTable) ? OWNED : WORLD_LOOT, true);
        chest.setChanged();
    }

    static boolean raidTarget(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof ChestBlockEntity chest)) return false;
        if (protectedLoot(chest)) return false;
        var pendingLoot = pendingLootTable(chest);
        if (pendingLoot != null) return villageLoot(pendingLoot);
        if (chest.getPersistentData().getBoolean(OWNED)) return true;
        GlobalPos key = BandService.canonical(level, pos);
        if (BandData.get(level).bands().stream().noneMatch(band -> key.equals(band.strongbox) || band.marks.containsKey(key)))
            return false;
        recordUse(level, pos);
        return chest.getPersistentData().getBoolean(OWNED);
    }

    static void recordUse(ServerLevel level, BlockPos pos) {
        adoptStorage(level, pos);
        if (!level.hasChunkAt(pos)) return;
        var state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE)
            adoptStorage(level, pos.relative(ChestBlock.getConnectedDirection(state)));
    }

    private static void adoptStorage(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return;
        if (level.getBlockEntity(pos) instanceof BarrelBlockEntity barrel && pendingLootTable(barrel) == null) {
            barrel.getPersistentData().putBoolean(OWNED, true);
            barrel.setChanged();
            return;
        }
        if (!(level.getBlockEntity(pos) instanceof ChestBlockEntity chest)
                || protectedLoot(chest) || chest.getPersistentData().getBoolean(OWNED)) return;
        if (pendingLootTable(chest) != null) return;
        // Older saves may already have unpacked dungeon loot before provenance was recorded.
        boolean spawnerNearby = BlockPos.findClosestMatch(pos, 5, 2,
                check -> level.hasChunkAt(check) && level.getBlockState(check).is(Blocks.SPAWNER)).isPresent();
        chest.getPersistentData().putBoolean(spawnerNearby ? WORLD_LOOT : OWNED, true);
        chest.setChanged();
    }

    static boolean protectedLoot(ChestBlockEntity chest) {
        if (chest.getPersistentData().getBoolean(WORLD_LOOT)) return true;
        return chest.getCustomName() != null && chest.getCustomName().getContents() instanceof TranslatableContents key
                && key.getKey().equals("outpost.bandfolk.archive");
    }

    private static boolean villageLoot(ResourceLocation id) {
        return id.getNamespace().equals("minecraft") && id.getPath().startsWith("chests/village/");
    }
}
