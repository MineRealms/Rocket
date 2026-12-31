package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.storage.NpcCombat;
import cn.minerealms.ImmersiveAstra.storage.NpcEmergency;
import cn.minerealms.ImmersiveAstra.storage.NpcHazards;
import cn.minerealms.ImmersiveAstra.storage.NpcSight;
import cn.minerealms.ImmersiveAstra.storage.NpcSettlementFootprint;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid = Astra.MOD_ID)
public final class AlienTerritory {
    private static final int WITNESS_RANGE = NpcSight.VIEW_RANGE;
    private static final ResourceLocation SETTLEMENTS = ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, "alien_settlements");
    private static final TagKey<Structure> SITES = TagKey.create(Registries.STRUCTURE, SETTLEMENTS);
    private static final TagKey<Block> POSTS = TagKey.create(Registries.BLOCK, SETTLEMENTS);
    private static final ThreadLocal<ArrayDeque<MiningAttempt>> MINING = new ThreadLocal<>();
    private record Nearby(long tick, BlockPos center, int[] residents) {}
    private static final Map<ServerLevel, Nearby> CREWS = new WeakHashMap<>();

    record Claim(@Nullable ResourceLocation structure, BlockPos min, BlockPos max) {
        boolean contains(BlockPos pos) {
            return contains(pos, NpcSettlementFootprint.EDGE);
        }

        boolean canRespondFrom(BlockPos pos) {
            return contains(pos, NpcSettlementFootprint.RESPONSE_EDGE);
        }

        private boolean contains(BlockPos pos, int margin) {
            if (structure == null) margin = 0;
            return pos.getX() >= min.getX() - margin && pos.getX() <= max.getX() + margin
                    && pos.getY() >= min.getY() - margin && pos.getY() <= max.getY() + margin
                    && pos.getZ() >= min.getZ() - margin && pos.getZ() <= max.getZ() + margin;
        }
    }

    @Nullable static Claim choose(ServerLevel level, PathfinderMob resident) {
        if (!resident.hasRestriction()) return null;
        var center = resident.getRestrictCenter();
        if (!level.hasChunkAt(center)) return null;
        var start = settlementNear(level, center, null);
        if (start != null) {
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

    public static boolean isSettlement(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return false;
        if (settlementNear(level, pos, null) != null) return true;
        for (var mob : level.getEntitiesOfClass(PathfinderMob.class, new AABB(pos).inflate(16),
                entity -> entity instanceof ResidentBehavior.Resident && entity.isAlive())) {
            var behavior = ResidentBehavior.of(mob);
            if (behavior == null) continue;
            var own = behavior.district(level);
            if (own != null && own.claim().structure() == null && own.contains(pos)) return true;
        }
        return false;
    }

    static boolean coversAction(ServerLevel level, AlienSettlementLaw.District district, BlockPos action) {
        return district.contains(action) && (district.claim().structure() == null || settlementNear(level, action, district.claim()) != null);
    }

    static boolean permitsRescue(ServerLevel level, @Nullable AlienSettlementLaw.District own, BlockPos pos) {
        return own != null && own.contains(pos) || !level.structureManager().getStructureWithPieceAt(pos, SITES).isValid();
    }

    @SubscribeEvent(receiveCanceled = true)
    public static void playerBlockDamage(VanillaGameEvent event) {
        NpcEmergency.onPlayerDamage(event, AlienTerritory::noteHouseDamage);
    }

    private static void noteHouseDamage(ServerLevel level, BlockPos pos, BlockState state) {
        if (!NpcEmergency.isBuildingMaterial(state)) return;
        var site = level.structureManager().getStructureWithPieceAt(pos, SITES);
        if (site.isValid() || inhabitedWorksite(level, pos)) NpcEmergency.trackRepair(level, pos, state);
    }

    @Nullable
    private static StructureStart settlementNear(ServerLevel level, BlockPos pos, @Nullable Claim expected) {
        var manager = level.structureManager();
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var exact = manager.getStructureWithPieceAt(pos, SITES);
        if (exact.isValid() && matches(expected, registry.getKey(exact.getStructure()), exact)) return exact;

        int edge = NpcSettlementFootprint.EDGE;
        int firstX = SectionPos.blockToSectionCoord(pos.getX() - edge);
        int lastX = SectionPos.blockToSectionCoord(pos.getX() + edge);
        int firstZ = SectionPos.blockToSectionCoord(pos.getZ() - edge);
        int lastZ = SectionPos.blockToSectionCoord(pos.getZ() + edge);
        for (int x = firstX; x <= lastX; x++) {
            for (int z = firstZ; z <= lastZ; z++) {
                var loaded = level.getChunkSource().getChunkNow(x, z);
                if (loaded == null || !loaded.hasAnyStructureReferences()) continue;
                var starts = manager.startsForStructure(new ChunkPos(x, z), structure ->
                        registry.getResourceKey(structure).flatMap(registry::getHolder)
                                .filter(holder -> holder.is(SITES)).isPresent());
                for (var start : starts) {
                    if (matches(expected, registry.getKey(start.getStructure()), start) && start.getPieces().stream()
                            .anyMatch(piece -> NpcSettlementFootprint.contains(piece.getBoundingBox(), pos, edge, edge))) return start;
                }
            }
        }
        return null;
    }

    private static boolean matches(@Nullable Claim expected, @Nullable ResourceLocation key, StructureStart start) {
        if (expected == null) return true;
        if (!expected.structure().equals(key)) return false;
        var box = start.getBoundingBox();
        var min = expected.min();
        var max = expected.max();
        return box.minX() == min.getX() && box.minY() == min.getY() && box.minZ() == min.getZ()
                && box.maxX() == max.getX() && box.maxY() == max.getY() && box.maxZ() == max.getZ();
    }

    private static boolean forbidsHazards(ServerPlayer player, BlockPos pos) {
        if (!player.isAlive() || player.isCreative() || player.isSpectator()) return false;
        var level = player.serverLevel();
        if (!level.hasChunkAt(pos)) return false;
        boolean inhabited = !level.getEntitiesOfClass(PathfinderMob.class, new AABB(pos).inflate(WITNESS_RANGE), mob -> {
            var behavior = ResidentBehavior.of(mob);
            var district = behavior == null ? null : behavior.district(level);
            return mob.isAlive() && district != null && district.community() != ResidentBehavior.Community.LUNAR
                    && coversAction(level, district, pos);
        }).isEmpty();
        if (inhabited) {
            observeHazards(player);
            player.displayClientMessage(Component.translatable("civilization.immersiveastra.hazard_forbidden"), true);
        }
        return inhabited;
    }

    public static void emergencyBlockChanged(ServerLevel level, BlockPos pos, BlockState before, BlockState after) {
        if (after.isAir())
            NpcEmergency.observeLoss(level, pos, before, after, AlienTerritory::noteHouseDamage);
        if (!NpcEmergency.isNewHazard(before, after)) return;
        var area = new AABB(pos).inflate(NpcSight.VIEW_RANGE);
        Set<AlienSettlementLaw.District> districts = new HashSet<>();
        for (var mob : level.getEntitiesOfClass(PathfinderMob.class, area, LivingEntity::isAlive)) {
            var behavior = ResidentBehavior.of(mob);
            var district = behavior == null ? null : behavior.district(level);
            if (district != null && coversAction(level, district, pos)) districts.add(district);
        }
        if (!districts.isEmpty())
            NpcEmergency.trackHazard(level, pos, before, after,
                    neighbor -> districts.stream().anyMatch(district -> coversAction(level, district, neighbor)));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void noteObstruction(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()) return;
        var level = player.serverLevel();
        var snapshots = event instanceof BlockEvent.EntityMultiPlaceEvent multi
                ? multi.getReplacedBlockSnapshots() : java.util.List.of(event.getBlockSnapshot());
        for (var snapshot : snapshots) {
            var pos = snapshot.getPos();
            if (level.structureManager().getStructureWithPieceAt(pos, SITES).isValid()
                    || inhabitedWorksite(level, pos))
                NpcEmergency.trackObstruction(level, pos, snapshot.getState(), level.getBlockState(pos));
        }
    }

    @SubscribeEvent public static void residentArrived(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof PathfinderMob mob
                && ResidentBehavior.of(mob) != null) CREWS.remove(level);
    }

    private static boolean inhabitedWorksite(ServerLevel level, BlockPos pos) {
        // A blast or area tool removes many blocks in one tick. Reuse just the
        // candidate IDs, never another position's territory or permission decision.
        var nearby = CREWS.get(level);
        if (nearby == null || nearby.tick != level.getGameTime() || nearby.center.distSqr(pos) > 64) {
            var area = new AABB(pos).inflate(WITNESS_RANGE + 8);
            int[] ids = level.getEntitiesOfClass(PathfinderMob.class, area, mob -> ResidentBehavior.of(mob) != null)
                    .stream().mapToInt(PathfinderMob::getId).toArray();
            nearby = new Nearby(level.getGameTime(), pos.immutable(), ids);
            CREWS.put(level, nearby);
        }
        var range = new AABB(pos).inflate(WITNESS_RANGE);
        for (int id : nearby.residents) {
            if (!(level.getEntity(id) instanceof PathfinderMob mob) || !mob.getBoundingBox().intersects(range)) continue;
            var behavior = ResidentBehavior.of(mob);
            var district = behavior == null || !mob.isAlive() ? null : behavior.district(level);
            if (district != null && coversAction(level, district, pos)) return true;
        }
        return false;
    }

    @SubscribeEvent public static void hearExplosion(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        for (var pos : event.getAffectedBlocks()) noteHouseDamage(level, pos, level.getBlockState(pos));
        var center = event.getExplosion().center();
        var area = new AABB(center, center).inflate(NpcEmergency.EXPLOSION_RANGE);
        for (var mob : level.getEntitiesOfClass(PathfinderMob.class, area,
                candidate -> candidate.isAlive() && ResidentBehavior.of(candidate) != null)) {
            if (mob.distanceToSqr(center) > NpcEmergency.EXPLOSION_RANGE * NpcEmergency.EXPLOSION_RANGE) continue;
            if (mob.isSleeping()) mob.stopSleeping();
            mob.getLookControl().setLookAt(center.x, center.y, center.z, 30, 30);
        }
    }

    @SubscribeEvent public static void pruneEmergencyJobs(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level && level.getGameTime() % 100 == 0)
            NpcEmergency.prune(level);
    }

    @SubscribeEvent public static void observeHeldHazards(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % 20 == 0)
            observeHazards(player);
    }

    private static void observeHazards(ServerPlayer player) {
        if (!(NpcHazards.dangerous(player.getMainHandItem()) || NpcHazards.dangerous(player.getOffhandItem()))) return;
        var level = player.serverLevel();
        var law = AlienSettlementLaw.get(level);
        boolean newAlert = false;
        for (var district : witnesses(player, player.blockPosition(), true)) {
            if (district.community() == ResidentBehavior.Community.LUNAR) continue;
            long until = law.wantedUntil(district, player.getUUID());
            if (until <= level.getGameTime() + 100) {
                newAlert |= until <= level.getGameTime();
                AlienSettlementLaw.report(district, player);
            }
        }
        if (newAlert) player.displayClientMessage(Component.translatable("civilization.immersiveastra.held_hazard"), true);
    }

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
        if (!completed || !attempt.pos.equals(pos) || attempt.player == null) return;
        var level = attempt.player.serverLevel();
        if (!attempt.districts.isEmpty() && !level.getBlockState(pos).is(attempt.before.getBlock()))
            report(attempt.player, attempt.districts);
        if (level.isEmptyBlock(pos)) noteHouseDamage(level, pos, attempt.before);
    }

    @SubscribeEvent public static void placeBlock(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            for (var block : multi.getReplacedBlockSnapshots()) {
                if (NpcHazards.placedFireOrLiquid(block.getState(), player.level().getBlockState(block.getPos()))
                        && forbidsHazards(player, block.getPos()) || witnessed(player, block.getPos())) {
                    event.setCanceled(true);
                    return;
                }
            }
        } else if (NpcHazards.placedFireOrLiquid(event.getBlockSnapshot().getState(), event.getPlacedBlock())
                && forbidsHazards(player, event.getPos()) || witnessed(player, event.getPos())) event.setCanceled(true);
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
        var end = player.getEyePosition().add(player.getLookAngle().scale(player.blockInteractionRange()));
        var hit = player.serverLevel().clip(new ClipContext(player.getEyePosition(), end, ClipContext.Block.OUTLINE,
                bucket.is(Items.BUCKET) ? ClipContext.Fluid.SOURCE_ONLY : ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.BLOCK) return;
        if (NpcHazards.pours(bucket) && forbidsHazards(player, NpcHazards.liquidDestination(player.serverLevel(), hit, bucket))) {
            event.setCanceled(true);
            return;
        }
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
        if (NpcHazards.ignition(event.getItemStack()) && (forbidsHazards(player, event.getPos())
                || event.getFace() != null && forbidsHazards(player, event.getPos().relative(event.getFace()))))
            event.setUseItem(net.neoforged.neoforge.common.util.TriState.FALSE);
        // The standard sneak-use gesture bypasses the container and tries the held item.
        if (event.getUseBlock() == net.neoforged.neoforge.common.util.TriState.FALSE
                || player.isSecondaryUseActive() && !(player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty())) return;
        var box = player.serverLevel().getBlockEntity(event.getPos());
        if ((box instanceof ChestBlockEntity || box instanceof BarrelBlockEntity || box instanceof ShulkerBoxBlockEntity)
                && witnessed(player, event.getPos())) event.setCanceled(true);
    }

    static boolean witnessed(ServerPlayer player, BlockPos action) {
        return report(player, witnesses(player, action));
    }

    private static Set<AlienSettlementLaw.District> witnesses(ServerPlayer player, BlockPos action) {
        return witnesses(player, action, false);
    }

    private static Set<AlienSettlementLaw.District> witnesses(ServerPlayer player, BlockPos action, boolean heldItem) {
        if (!player.isAlive() || player.isSpectator() || player.isCreative()) return Set.of();
        var level = player.serverLevel();
        if (!level.hasChunkAt(action)) return Set.of();
        Set<AlienSettlementLaw.District> districts = new HashSet<>();
        for (var mob : level.getEntitiesOfClass(PathfinderMob.class, new AABB(action).inflate(WITNESS_RANGE))) {
            if (!mob.isAlive() || mob.isSleeping() || mob.isNoAi() || mob.isAlliedTo(player)) continue;
            var behavior = ResidentBehavior.of(mob);
            if (behavior == null) continue;
            var district = behavior.district(level);
            if (district == null || !coversAction(level, district, action) || !district.claim().canRespondFrom(mob.blockPosition())
                    || !NpcCombat.canNotice(mob, player)) continue;
            if (!heldItem) {
                if (!action.closerToCenterThan(mob.getEyePosition(), WITNESS_RANGE)
                        || !NpcSight.isFacing(mob, action.getCenter())) continue;
                var hit = level.clip(new ClipContext(mob.getEyePosition(), action.getCenter(), ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, mob));
                if (hit.getType() != HitResult.Type.MISS && !hit.getBlockPos().equals(action)) continue;
            }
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
