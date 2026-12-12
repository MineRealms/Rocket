package cn.minerealms.astrathief;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.InterModProcessEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToIntBiFunction;
import java.util.function.BiPredicate;

@Mod.EventBusSubscriber(modid = AstraThief.ID)
public final class ThiefStorage {
    private static final String PLAYER_PLACED = AstraThief.ID + ":player_placed";
    private static final String USED = AstraThief.ID + ":used";
    private static final String GENERATED = AstraThief.ID + ":generated_loot";
    private static final TagKey<Block> PROTECTED = TagKey.create(Registries.BLOCK, AstraThief.id("protected_storage"));
    private static BiPredicate<ServerLevel, BlockPos> bandfolkProtectedLand = (level, pos) -> false;
    private static ToIntBiFunction<ServerLevel, BlockPos> bandfolkStorage = (level, pos) -> 0;

    @SuppressWarnings("unchecked")
    static void connectBandfolk(InterModProcessEvent event) {
        event.getIMCStream("storage_access"::equals)
                .filter(message -> "bandfolk".equals(message.senderModId()))
                .map(message -> message.messageSupplier().get())
                .filter(ToIntBiFunction.class::isInstance).findFirst()
                .ifPresent(access -> bandfolkStorage = (ToIntBiFunction<ServerLevel, BlockPos>) access);
        event.getIMCStream("protected_land"::equals)
                .filter(message -> "bandfolk".equals(message.senderModId()))
                .map(message -> message.messageSupplier().get())
                .filter(BiPredicate.class::isInstance).findFirst()
                .ifPresent(access -> bandfolkProtectedLand = (BiPredicate<ServerLevel, BlockPos>) access);
    }

    static boolean protectedLand(ServerLevel level, BlockPos pos) {
        return bandfolkProtectedLand.test(level, pos);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlaced(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Player)) return;
        if (level.getBlockEntity(event.getPos()) instanceof RandomizableContainerBlockEntity container
                && supported(container) && !generated(container)) {
            container.getPersistentData().putBoolean(PLAYER_PLACED, true);
            container.setChanged();
        }
    }

    @SubscribeEvent
    public static void onOpen(PlayerContainerEvent.Open event) {
        if (event.getEntity().level().isClientSide || event.getEntity().isSpectator()
                || !(event.getContainer() instanceof ChestMenu menu)) return;
        if (menu.getContainer() instanceof CompoundContainer pair) {
            rememberOpened(LootEvidence.firstHalf(pair));
            rememberOpened(LootEvidence.secondHalf(pair));
        } else {
            rememberOpened(menu.getContainer());
        }
    }

    static void rememberOpened(Container inventory) {
        if (inventory instanceof RandomizableContainerBlockEntity container && supported(container)
                && container.getPersistentData().getBoolean(PLAYER_PLACED) && !generated(container)) {
            container.getPersistentData().putBoolean(USED, true);
            container.setChanged();
        }
    }

    public static void rememberGeneratedLoot(RandomizableContainerBlockEntity container) {
        if (!supported(container) || !(container.getLevel() instanceof ServerLevel)
                || container.getPersistentData().getBoolean(GENERATED)) return;
        container.getPersistentData().putBoolean(GENERATED, true);
        container.setChanged();
    }

    static boolean protectedBlock(BlockState state) {
        var name = ForgeRegistries.BLOCKS.getKey(state.getBlock());
        return state.is(PROTECTED) || name != null && ThiefConfig.PROTECTED_CONTAINERS.get().contains(name.toString());
    }

    static Container available(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity container)
                || !supported(container)) return null;
        int status = status(level, pos, container);
        var state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            var other = pos.relative(ChestBlock.getConnectedDirection(state));
            if (!level.hasChunkAt(other) || !(level.getBlockEntity(other) instanceof ChestBlockEntity half)) return null;
            int partnerStatus = status(level, other, half);
            if (status < 0 || partnerStatus < 0 || Math.max(status, partnerStatus) == 0) return null;
            return state.getValue(ChestBlock.TYPE) == ChestType.LEFT
                    ? new CompoundContainer(container, half) : new CompoundContainer(half, container);
        }
        return status > 0 ? container : null;
    }

    private static int status(ServerLevel level, BlockPos pos, RandomizableContainerBlockEntity container) {
        if (generated(container) || LootEvidence.locked(container)
                || protectedBlock(container.getBlockState())) return -1;
        int bandfolk = bandfolkStorage.applyAsInt(level, pos);
        if (bandfolk < 0) return -1;
        return bandfolk > 0 || container.getPersistentData().getBoolean(USED) ? 1 : 0;
    }

    private static boolean supported(RandomizableContainerBlockEntity container) {
        return container instanceof ChestBlockEntity || container instanceof BarrelBlockEntity;
    }

    private static boolean generated(RandomizableContainerBlockEntity container) {
        return container.getPersistentData().getBoolean(GENERATED) || LootEvidence.hasPendingLoot(container);
    }

    static List<BlockPos> nearby(ServerLevel level, ThiefEntity thief, int radius) {
        BlockPos origin = thief.blockPosition();
        Vec3 center = thief.position().add(0, 0.5, 0);
        double radiusSquared = (double) radius * radius;
        List<BlockPos> positions = new ArrayList<>();
        for (int x = SectionPos.blockToSectionCoord(origin.getX() - radius);
                x <= SectionPos.blockToSectionCoord(origin.getX() + radius); x++) {
            for (int z = SectionPos.blockToSectionCoord(origin.getZ() - radius);
                    z <= SectionPos.blockToSectionCoord(origin.getZ() + radius); z++) {
                var chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                chunk.getBlockEntities().forEach((pos, entity) -> {
                    if ((entity instanceof ChestBlockEntity || entity instanceof BarrelBlockEntity)
                            && Vec3.atCenterOf(pos).distanceToSqr(center) <= radiusSquared) positions.add(pos);
                });
            }
        }
        positions.sort(Comparator.comparingDouble(pos -> Vec3.atCenterOf(pos).distanceToSqr(center)));
        return positions;
    }

    static BlockPos blockedHalf(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof ChestBlock)) return null;
        if (blockedAbove(level, pos)) return pos;
        if (state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) return null;
        var other = pos.relative(ChestBlock.getConnectedDirection(state));
        return level.hasChunkAt(other) && blockedAbove(level, other) ? other : null;
    }

    private static boolean blockedAbove(ServerLevel level, BlockPos pos) {
        var above = pos.above();
        return level.getBlockState(above).isRedstoneConductor(level, above);
    }

    static boolean visible(ThiefEntity thief, ServerLevel level, BlockPos pos) {
        var hit = level.clip(new ClipContext(thief.getEyePosition(), Vec3.atCenterOf(pos),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, thief));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }

    private ThiefStorage() {}
}
