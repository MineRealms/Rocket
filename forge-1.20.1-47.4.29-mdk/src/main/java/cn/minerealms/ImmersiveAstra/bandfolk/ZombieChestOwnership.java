package cn.minerealms.ImmersiveAstra.bandfolk;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = Bandfolk.ID)
public final class ZombieChestOwnership {
    private static final String OWNED = "bandfolk:owned_chest";
    private static final String WORLD_LOOT = "bandfolk:world_loot_chest";

    public interface LootSource {
        ResourceLocation bandfolk$getPendingLoot();
    }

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
        if (level.getBlockEntity(snapshot.getPos()) instanceof ChestBlockEntity chest
                && !snapshot.getReplacedBlock().is(chest.getBlockState().getBlock())) {
            chest.getPersistentData().putBoolean(OWNED, true);
            chest.setChanged();
        }
    }

    public static void rememberLootSource(BlockEntity blockEntity, ResourceLocation lootTable) {
        if (!(blockEntity instanceof ChestBlockEntity chest)) return;
        chest.getPersistentData().putBoolean(villageLoot(lootTable) ? OWNED : WORLD_LOOT, true);
        chest.setChanged();
    }

    static boolean raidTarget(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof ChestBlockEntity chest)) return false;
        if (protectedLoot(chest)) return false;
        var pendingLoot = ((LootSource)chest).bandfolk$getPendingLoot();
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
        if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof ChestBlockEntity chest)
                || protectedLoot(chest) || chest.getPersistentData().getBoolean(OWNED)) return;
        if (((LootSource)chest).bandfolk$getPendingLoot() != null) return;
        // Older saves may already have unpacked dungeon loot before provenance was recorded.
        boolean spawnerNearby = BlockPos.findClosestMatch(pos, 5, 2,
                check -> level.hasChunkAt(check) && level.getBlockState(check).is(Blocks.SPAWNER)).isPresent();
        chest.getPersistentData().putBoolean(spawnerNearby ? WORLD_LOOT : OWNED, true);
        chest.setChanged();
    }

    private static boolean protectedLoot(ChestBlockEntity chest) {
        if (chest.getPersistentData().getBoolean(WORLD_LOOT)) return true;
        return chest.getCustomName() != null && chest.getCustomName().getContents() instanceof TranslatableContents key
                && key.getKey().equals("outpost.bandfolk.archive");
    }

    private static boolean villageLoot(ResourceLocation id) {
        return id.getNamespace().equals("minecraft") && id.getPath().startsWith("chests/village/");
    }
}
