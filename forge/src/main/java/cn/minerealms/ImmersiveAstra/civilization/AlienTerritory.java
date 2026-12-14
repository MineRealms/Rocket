package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.IA;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.event.entity.player.FillBucketEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = IA.MODID)
public final class AlienTerritory {
    private static final int WITNESS_RANGE = 10;
    private static final ResourceLocation SETTLEMENTS = ResourceLocation.fromNamespaceAndPath(IA.MODID, "alien_settlements");
    private static final TagKey<Structure> SITES = TagKey.create(Registries.STRUCTURE, SETTLEMENTS);
    private static final TagKey<Block> POSTS = TagKey.create(Registries.BLOCK, SETTLEMENTS);
    private static final ThreadLocal<ArrayDeque<MiningAttempt>> MINING = new ThreadLocal<>();

    record Claim(@Nullable ResourceLocation structure, BlockPos min, BlockPos max) {
        boolean contains(BlockPos pos) {
            return pos.getX() >= min.getX() && pos.getX() <= max.getX()
                    && pos.getY() >= min.getY() && pos.getY() <= max.getY()
                    && pos.getZ() >= min.getZ() && pos.getZ() <= max.getZ();
        }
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

    static boolean isPost(BlockState state) { return state.is(POSTS); }

    private static final class MiningAttempt {
        private final BlockPos pos;
        private ServerPlayer player;
        private BlockState before;
        private Set<AlienSettlementLaw.District> districts = Set.of();

        private MiningAttempt(BlockPos pos) { this.pos = pos.immutable(); }
    }

    public static void startMining(BlockPos pos) {
        var attempts = MINING.get();
        if (attempts == null) {
            attempts = new ArrayDeque<>();
            MINING.set(attempts);
        }
        attempts.push(new MiningAttempt(pos));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void miningAboutToComplete(BlockEvent.BreakEvent event) {
        var attempts = MINING.get();
        if (attempts == null || !(event.getPlayer() instanceof ServerPlayer player) || event.getState().isAir()) return;
        var attempt = attempts.peek();
        if (attempt == null || !attempt.pos.equals(event.getPos())) return;
        attempt.player = player;
        attempt.before = event.getState();
        attempt.districts = witnesses(player, attempt.pos);
    }

    public static void finishMining(BlockPos pos, boolean completed) {
        var attempts = MINING.get();
        if (attempts == null) return;
        var attempt = attempts.pop();
        if (attempts.isEmpty()) MINING.remove();
        if (completed && attempt.pos.equals(pos) && !attempt.districts.isEmpty()
                && !attempt.player.serverLevel().getBlockState(pos).is(attempt.before.getBlock()))
            report(attempt.player, attempt.districts);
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

    @SubscribeEvent public static void bucket(FillBucketEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(event.getTarget() instanceof BlockHitResult hit)
                || hit.getType() != HitResult.Type.BLOCK) return;
        var bucket = event.getEmptyBucket();
        if (bucket.is(Items.BUCKET)) {
            if (witnessed(player, hit.getBlockPos())) event.setCanceled(true);
        } else if (bucket.is(Items.LAVA_BUCKET) || bucket.is(Items.WATER_BUCKET)) {
            var pos = hit.getBlockPos();
            var state = player.serverLevel().getBlockState(pos);
            if (!state.canBeReplaced() && !(bucket.is(Items.WATER_BUCKET)
                    && state.getBlock() instanceof LiquidBlockContainer fillable
                    && fillable.canPlaceLiquid(player.serverLevel(), pos, state, Fluids.WATER)))
                pos = pos.relative(hit.getDirection());
            if (witnessed(player, pos)) event.setCanceled(true);
        }
    }

    @SubscribeEvent public static void openBox(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        // The standard sneak-use gesture bypasses the container and tries the held item.
        if (event.getUseBlock() == Event.Result.DENY
                || player.isSecondaryUseActive() && !(player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty())) return;
        var box = player.serverLevel().getBlockEntity(event.getPos());
        if ((box instanceof ChestBlockEntity || box instanceof BarrelBlockEntity || box instanceof ShulkerBoxBlockEntity)
                && witnessed(player, event.getPos())) event.setCanceled(true);
    }

    static boolean witnessed(ServerPlayer player, BlockPos action) {
        return report(player, witnesses(player, action));
    }

    private static Set<AlienSettlementLaw.District> witnesses(ServerPlayer player, BlockPos action) {
        if (!player.isAlive() || player.isSpectator() || player.isCreative()) return Set.of();
        var level = player.serverLevel();
        if (!level.hasChunkAt(action)) return Set.of();
        Set<AlienSettlementLaw.District> districts = new HashSet<>();
        for (var mob : level.getEntitiesOfClass(PathfinderMob.class, new AABB(action).inflate(WITNESS_RANGE))) {
            if (!mob.isAlive() || mob.isSleeping() || mob.isNoAi() || mob.isAlliedTo(player)) continue;
            var behavior = ResidentBehavior.of(mob);
            if (behavior == null) continue;
            var district = behavior.district(level);
            if (district == null || !district.contains(action) || !district.contains(mob.blockPosition())
                    || !action.closerToCenterThan(mob.getEyePosition(), WITNESS_RANGE) || !mob.hasLineOfSight(player)) continue;
            var hit = level.clip(new ClipContext(mob.getEyePosition(), action.getCenter(), ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, mob));
            if (hit.getType() != HitResult.Type.MISS && !hit.getBlockPos().equals(action)) continue;
            districts.add(district);
        }
        return districts;
    }

    private static boolean report(ServerPlayer player, Set<AlienSettlementLaw.District> districts) {
        if (districts.isEmpty()) return false;
        for (var district : districts) AlienSettlementLaw.report(district, player);
        player.displayClientMessage(Component.translatable("civilization.immersiveastra.protected_site"), true);
        return true;
    }

    private AlienTerritory() {}
}
