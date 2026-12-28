package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.Astra;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

@EventBusSubscriber(modid = Astra.MOD_ID)
public final class AlienTerritory {
    private static final int WITNESS_RANGE = 10;
    private static final ResourceLocation SETTLEMENTS = ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, "alien_settlements");
    private static final TagKey<Structure> SITES = TagKey.create(Registries.STRUCTURE, SETTLEMENTS);
    private static final TagKey<Block> POSTS = TagKey.create(Registries.BLOCK, SETTLEMENTS);

    record Claim(@Nullable ResourceLocation structure, BlockPos min, BlockPos max) {
        boolean contains(BlockPos pos) {
            return pos.getX() >= min.getX() && pos.getX() <= max.getX()
                    && pos.getY() >= min.getY() && pos.getY() <= max.getY()
                    && pos.getZ() >= min.getZ() && pos.getZ() <= max.getZ();
        }
    }

    public static boolean isSettlement(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return false;
        if (level.structureManager().getStructureWithPieceAt(pos, SITES).isValid()) return true;
        for (var mob : level.getEntitiesOfClass(PathfinderMob.class, new AABB(pos).inflate(16),
                entity -> entity instanceof ResidentBehavior.Resident && entity.isAlive())) {
            var behavior = ResidentBehavior.of(mob);
            if (behavior == null) continue;
            var claim = behavior.claim(level);
            if (claim != null && claim.structure() == null && claim.contains(pos)) return true;
        }
        return false;
    }

    @Nullable static Claim choose(ServerLevel level, PathfinderMob resident) {
        if (!resident.hasRestriction()) return null;
        var center = resident.getRestrictCenter();
        if (!level.hasChunkAt(center)) return null;
        var start = level.structureManager().getStructureWithPieceAt(center, SITES);
        if (start.isValid()) {
            var bounds = start.getBoundingBox();
            var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getKey(start.getStructure());
            return new Claim(structure, new BlockPos(bounds.minX(), bounds.minY(), bounds.minZ()),
                    new BlockPos(bounds.maxX(), bounds.maxY(), bounds.maxZ()));
        }
        // A spawn or wandering position cannot establish a claim on its own.
        if (level.getBlockState(center).is(POSTS)) return around(center);
        var data = resident.getPersistentData();
        var bed = resident.getSleepingPos();
        if (bed.isEmpty() && data.getString("AstraResidentBedDimension").equals(level.dimension().location().toString()))
            bed = Optional.of(BlockPos.of(data.getLong("AstraResidentBed")));
        return bed.filter(pos -> pos.closerThan(center, 10) && level.hasChunkAt(pos))
                .filter(pos -> level.getPoiManager().getType(pos).map(type -> type.is(PoiTypes.HOME)).orElse(false))
                .map(AlienTerritory::around).orElse(null);
    }

    private static Claim around(BlockPos center) {
        return new Claim(null, center.offset(-6, -2, -6), center.offset(6, 3, 6));
    }

    @SubscribeEvent public static void breakBlock(BlockEvent.BreakEvent event) {
        if (event.getPlayer() instanceof ServerPlayer player && witnessed(player, event.getPos())) event.setCanceled(true);
    }

    @SubscribeEvent public static void placeBlock(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            for (var block : multi.getReplacedBlockSnapshots()) {
                if (witnessed(player, block.getPos())) {
                    event.setCanceled(true);
                    return;
                }
            }
        } else if (witnessed(player, event.getPos())) event.setCanceled(true);
    }

    @SubscribeEvent public static void useTool(BlockEvent.BlockToolModificationEvent event) {
        if (!event.isSimulated() && event.getPlayer() instanceof ServerPlayer player
                && witnessed(player, event.getPos())) event.setCanceled(true);
    }

    @SubscribeEvent public static void trample(BlockEvent.FarmlandTrampleEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && witnessed(player, event.getPos())) event.setCanceled(true);
    }

    @SubscribeEvent public static void bucket(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var bucket = event.getItemStack();
        if (!(bucket.getItem() instanceof net.minecraft.world.item.BucketItem)) return;
        var from = player.getEyePosition();
        var hit = player.level().clip(new ClipContext(from,
                from.add(player.getViewVector(1).scale(player.blockInteractionRange())),
                ClipContext.Block.OUTLINE, bucket.is(Items.BUCKET)
                ? ClipContext.Fluid.SOURCE_ONLY : ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.BLOCK) return;
        if (bucket.is(Items.BUCKET)) {
            if (witnessed(player, hit.getBlockPos())) event.setCanceled(true);
        } else if (bucket.is(Items.LAVA_BUCKET) || bucket.is(Items.WATER_BUCKET)) {
            var pos = hit.getBlockPos();
            var state = player.serverLevel().getBlockState(pos);
            if (!state.canBeReplaced() && !(bucket.is(Items.WATER_BUCKET)
                    && state.getBlock() instanceof LiquidBlockContainer fillable
                    && fillable.canPlaceLiquid(player, player.serverLevel(), pos, state, Fluids.WATER)))
                pos = pos.relative(hit.getDirection());
            if (witnessed(player, pos)) event.setCanceled(true);
        }
    }

    @SubscribeEvent public static void openBox(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        // The standard sneak-use gesture bypasses the container and tries the held item.
        if (event.getUseBlock() == TriState.FALSE
                || player.isSecondaryUseActive() && !(player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty())) return;
        var box = player.serverLevel().getBlockEntity(event.getPos());
        if ((box instanceof ChestBlockEntity || box instanceof BarrelBlockEntity || box instanceof ShulkerBoxBlockEntity)
                && witnessed(player, event.getPos())) event.setCanceled(true);
    }

    static boolean witnessed(ServerPlayer player, BlockPos action) {
        if (player.isSpectator() || player.isCreative()) return false;
        var level = player.serverLevel();
        if (!level.hasChunkAt(action)) return false;
        boolean seen = false;
        for (var mob : level.getEntitiesOfClass(PathfinderMob.class, new AABB(action).inflate(WITNESS_RANGE))) {
            if (!(mob instanceof ResidentBehavior.Resident resident) || !resident.protectsTerritory()
                    || !mob.isAlive() || mob.isSleeping() || mob.isNoAi() || mob.isAlliedTo(player)) continue;
            var behavior = resident.residentBehavior();
            if (behavior == null || !behavior.active()) continue;
            var claim = behavior.claim(level);
            if (claim == null || !claim.contains(action) || !claim.contains(mob.blockPosition())
                    || !action.closerToCenterThan(mob.getEyePosition(), WITNESS_RANGE) || !mob.hasLineOfSight(player)) continue;
            var hit = level.clip(new ClipContext(mob.getEyePosition(), action.getCenter(), ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, mob));
            if (hit.getType() != HitResult.Type.MISS && !hit.getBlockPos().equals(action)) continue;
            behavior.report(player);
            seen = true;
        }
        if (seen) player.displayClientMessage(Component.translatable("civilization.immersiveastra.protected_site"), true);
        return seen;
    }

    private AlienTerritory() {}
}
