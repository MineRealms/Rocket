package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcCombat;
import cn.minerealms.astracivilization.storage.NpcEmergency;
import cn.minerealms.astracivilization.storage.NpcHazards;
import cn.minerealms.astracivilization.storage.NpcGunfire;
import cn.minerealms.astracivilization.storage.NpcSight;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;

@net.neoforged.fml.common.EventBusSubscriber(modid = Bandfolk.ID)
public final class VillageRules {
    static final int HIRING_FEE = 64;
    private static final int ALERT_TICKS = 1200;
    private static final int WITNESS_RANGE = NpcSight.VIEW_RANGE;
    private static final ThreadLocal<Deque<MiningFrame>> MINING = new ThreadLocal<>();
    private static final Map<ServerPlayer, BlockCorrection> BLOCK_CORRECTIONS = new WeakHashMap<>();

    private record BlockCorrection(ServerLevel level, Set<BlockPos> positions) {}

    private static final class MiningFrame {
        final BlockPos pos;
        MiningAttempt attempt;

        MiningFrame(BlockPos pos) { this.pos = pos.immutable(); }
    }

    static void assignHome(HandEntity resident) {
        if (!(resident.level() instanceof ServerLevel level) || resident.homeVillage() != null || resident.wasHired()) return;
        var village = VillageTerritories.at(level, resident.blockPosition());
        if (village == null) return;
        resident.setHomeVillage(village.id);
        appointIfVacant(level, village, resident);
    }

    private static void appointLord(ServerLevel level, VillageTerritories.Territory village, HandEntity resident) {
        village.lord = resident.getUUID();
        village.lordDead = false;
        resident.setVillageLord(true);
        VillageTerritories.get(level).setDirty();
    }

    private static void appointIfVacant(ServerLevel level, VillageTerritories.Territory village, HandEntity resident) {
        if (village.lord != null || !eligibleLord(village, resident)) return;
        if (village.lordDead) electSuccessor(level, village, null);
        else appointLord(level, village, resident);
    }

    private static void electSuccessor(ServerLevel level, VillageTerritories.Territory village, HandEntity fallen) {
        var candidates = level.getEntitiesOfClass(HandEntity.class, village.bounds(level),
                hand -> hand != fallen && eligibleLord(village, hand));
        if (!candidates.isEmpty()) appointLord(level, village, candidates.get(level.getRandom().nextInt(candidates.size())));
    }

    private static boolean eligibleLord(VillageTerritories.Territory village, HandEntity hand) {
        return hand.isAlive() && !hand.isBaby() && hand.commander() == null && !hand.wasHired()
                && Objects.equals(hand.homeVillage(), village.id) && village.contains(hand.blockPosition());
    }

    static VillageTerritories.Territory home(HandEntity resident) {
        if (!(resident.level() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD
                || resident.homeVillage() == null) return null;
        return VillageTerritories.get(level).byId(resident.homeVillage());
    }

    static LivingEntity enemy(HandEntity resident) {
        return enemy(resident, false);
    }

    static ServerPlayer vengeanceEnemy(HandEntity resident) {
        return enemy(resident, true) instanceof ServerPlayer player ? player : null;
    }

    // Optional host integration. The standalone civilization jar has no dependency on its classes.
    static boolean interstellarWanted(ServerPlayer player) {
        var effect = net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT.getHolder(
                net.minecraft.resources.ResourceLocation.parse("immersiveastra:interstellar_wanted"));
        return effect.isPresent() && player.hasEffect(effect.get());
    }

    private static boolean interstellarTarget(HandEntity resident, ServerPlayer suspect) {
        return resident.commander() == null && !resident.wasHired() && !resident.isBaby()
                && suspect.level() == resident.level() && suspect.isAlive() && !suspect.isCreative()
                && !suspect.isSpectator() && NpcCombat.inReachOfPursuit(resident, suspect, NpcSight.VIEW_RANGE)
                && interstellarWanted(suspect);
    }

    private static LivingEntity enemy(HandEntity resident, boolean vengeanceOnly) {
        if (resident.wasHired() || vengeanceOnly && resident.isBaby()) return null;
        if (!vengeanceOnly && resident.level() instanceof ServerLevel world) {
            var suspect = world.players().stream().filter(p -> interstellarTarget(resident, p) && NpcCombat.canNotice(resident, p))
                    .min(java.util.Comparator.comparingDouble(resident::distanceToSqr)).orElse(null);
            if (suspect != null) return suspect;
        }
        var village = home(resident);
        if (village == null) return null;
        var level = (ServerLevel)resident.level();
        appointIfVacant(level, village, resident);
        return VillageTerritories.get(level).enemy(level, village, resident, vengeanceOnly);
    }

    static boolean canPursue(HandEntity resident, ServerPlayer suspect) {
        return withinPursuit(resident, suspect) && canSeeSuspect(resident, suspect);
    }

    static boolean withinPursuit(HandEntity resident, LivingEntity suspect) {
        if (suspect instanceof ServerPlayer player && interstellarTarget(resident, player)) return true;
        if (resident == suspect || resident.isAlliedTo(suspect)) return false;
        var village = home(resident);
        return !resident.wasHired() && village != null && village.canRespondFrom(resident.blockPosition())
                && VillageTerritories.targetable((ServerLevel)resident.level(), village, suspect)
                && (village.wanted.getOrDefault(suspect.getUUID(), 0L) == Long.MAX_VALUE
                    || NpcCombat.inReachOfPursuit(resident, suspect, WITNESS_RANGE));
    }

    static boolean avengesLord(HandEntity resident, ServerPlayer suspect) {
        var village = home(resident);
        return village != null && village.wanted.getOrDefault(suspect.getUUID(), 0L) == Long.MAX_VALUE
                && withinPursuit(resident, suspect);
    }

    static boolean canRecruit(ServerPlayer player, HandEntity resident) {
        resident.identifyVillage();
        if (resident.isVillageLord()) return message(player, "lord_cannot_join");
        if (resident.wasHired()) return true;
        var village = home(resident);
        if (village == null) return message(player, "hire_in_village");
        if (village.permits(player.getUUID())) return true;
        return message(player, village.lordDead ? "no_lord" : "needs_permit");
    }

    static boolean buyPermit(ServerPlayer player, HandEntity lord) {
        var village = home(lord);
        if (!lord.isVillageLord() || village == null || village.lordDead || !lord.getUUID().equals(village.lord)
                || !player.isAlive() || player.isSpectator() || !lord.isAlive() || player.level() != lord.level()
                || player.distanceToSqr(lord) > 36 || !village.contains(lord.blockPosition())) return false;
        if (village.permits(player.getUUID())) return message(player, "already_permitted");
        var inventory = player.getInventory();
        if (inventory.countItem(Items.EMERALD) < HIRING_FEE) return message(player, "permit_price");
        int remaining = HIRING_FEE;
        for (int slot = 0; slot < inventory.getContainerSize() && remaining > 0; slot++) {
            if (inventory.getItem(slot).is(Items.EMERALD))
                remaining -= inventory.removeItem(slot, remaining).getCount();
        }
        inventory.setChanged();
        village.permits.add(player.getUUID());
        VillageTerritories.get(player.serverLevel()).setDirty();
        refreshPermit(player);
        player.displayClientMessage(Component.translatable("village.bandfolk.permit_granted"), true);
        return true;
    }

    static void lordDied(HandEntity lord, Entity killer) {
        var village = home(lord);
        if (village == null || village.lordDead || !lord.getUUID().equals(village.lord)) return;
        var level = (ServerLevel)lord.level();
        village.lordDead = true;
        village.lord = null;
        for (var player : level.getServer().getPlayerList().getPlayers()) {
            if (village.permits.contains(player.getUUID())) {
                player.removeEffect(Bandfolk.HIRING_RIGHT);
                player.displayClientMessage(Component.translatable("village.bandfolk.permit_lost"), true);
            }
        }
        village.permits.clear();
        if (killer instanceof ServerPlayer player) {
            village.wanted.put(player.getUUID(), Long.MAX_VALUE);
            player.displayClientMessage(Component.translatable("village.bandfolk.lord_killed"), true);
        }
        electSuccessor(level, village, lord);
        VillageTerritories.get(level).setDirty();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void projectileFired(EntityJoinLevelEvent event) {
        onShot(NpcGunfire.discharge(event));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void rayFired(VanillaGameEvent event) {
        onShot(NpcGunfire.discharge(event));
    }

    private static void onShot(NpcGunfire.Discharge shot) {
        if (shot == null || shot.player().level().dimension() != Level.OVERWORLD) return;
        var player = shot.player();
        var level = player.serverLevel();
        var village = VillageTerritories.at(level, shot.origin());
        if (village == null || !village.protectsFromGunfire(shot.origin())) return;
        boolean alreadyWanted = village.wanted.getOrDefault(player.getUUID(), 0L) > level.getGameTime();
        report(level, village, player);
        if (shot.bombing()) message(player, "bomb_alarm");
        else if (!alreadyWanted) message(player, "gunfire_alarm");
    }

    static void opened(ServerLevel level, BlockPos pos, ServerPlayer player) {
        if (bypass(player) || !level.hasChunkAt(pos)) return;
        var storage = level.getBlockEntity(pos);
        if (!(storage instanceof ChestBlockEntity || storage instanceof BarrelBlockEntity || storage instanceof ShulkerBoxBlockEntity)) return;
        reportIfWitnessed(player, pos, Map.of(), "storage_alarm");
    }

    static void attacked(HandEntity resident, DamageSource source) {
        if (resident.wasHired() || source.is(DamageTypes.THORNS)) return;
        boolean direct = source.getEntity() instanceof ServerPlayer;
        var player = direct ? (ServerPlayer) source.getEntity() : NpcCombat.orderIssuer(source, resident);
        if (player == null || player.isCreative() || player.isSpectator()) return;
        var village = home(resident);
        // Stepping just outside the border cannot erase a commissioned assault inside it.
        if (village == null || player.level() != resident.level() || !village.canRespondFrom(resident.blockPosition())
                || !village.contains(direct ? player.blockPosition() : resident.blockPosition())) return;
        report(player.serverLevel(), village, player);
        // orderIssuer has validated the actual melee hit / arrow, shooter and
        // intended victim. Never infer responsibility from team membership.
        if (!direct && source.getEntity() instanceof HandEntity hand && hand.wasHired() && hand.isAlive()) {
            long now = player.serverLevel().getGameTime();
            boolean first = village.wanted.getOrDefault(hand.getUUID(), 0L) <= now;
            village.wanted.merge(hand.getUUID(), now + ALERT_TICKS, Math::max);
            if (first) player.sendSystemMessage(Component.translatable("village.bandfolk.directed_alarm", hand.getName()));
        }
    }

    static void shareMeal(HandEntity donor, VillageTerritories.Territory village) {
        if (!donor.recovery.canShareMeal()) return;
        var neighbors = donor.level().getEntitiesOfClass(HandEntity.class, donor.getBoundingBox().inflate(3),
                resident -> resident != donor && resident.isAlive() && !resident.isSleeping()
                        && resident.commander() == null && !resident.wasHired()
                        && Objects.equals(resident.homeVillage(), village.id) && village.contains(resident.blockPosition())
                        && resident.distanceToSqr(donor) <= 9 && donor.hasLineOfSight(resident));
        for (HandEntity resident : neighbors) {
            if (donor.recovery.shareMealWith(resident.recovery)) {
                donor.getLookControl().setLookAt(resident, 30, 30);
                return;
            }
        }
    }

    private static void report(ServerLevel level, VillageTerritories.Territory village, ServerPlayer player) {
        village.wanted.merge(player.getUUID(), level.getGameTime() + ALERT_TICKS, Math::max);
        VillageTerritories.get(level).setDirty();
    }

    static boolean witnessed(ServerLevel level, VillageTerritories.Territory village, BlockPos pos, ServerPlayer player) {
        return !witnesses(level, village, pos, player, Map.of()).isEmpty();
    }

    private static List<HandEntity> witnesses(ServerLevel level, VillageTerritories.Territory village, BlockPos pos,
                                              ServerPlayer player, Map<BlockPos, BlockState> beforePlacement) {
        return level.getEntitiesOfClass(HandEntity.class, new AABB(pos).inflate(WITNESS_RANGE),
                hand -> hand.commander() == null && !hand.wasHired()
                        && Objects.equals(hand.homeVillage(), village.id)
                        && village.canRespondFrom(hand.blockPosition())
                        && canWitness(hand, player, pos, beforePlacement));
    }

    static boolean canSeeSuspect(HandEntity resident, LivingEntity player) {
        return inWitnessRange(resident, player) && NpcCombat.canNotice(resident, player);
    }

    private static boolean inWitnessRange(HandEntity resident, LivingEntity player) {
        return resident.isAlive() && !resident.isSleeping() && resident.distanceToSqr(player) <= WITNESS_RANGE * WITNESS_RANGE;
    }

    static boolean canWitness(HandEntity resident, ServerPlayer player, BlockPos pos) {
        return canWitness(resident, player, pos, Map.of());
    }

    private static boolean canWitness(HandEntity resident, ServerPlayer player, BlockPos pos,
                                      Map<BlockPos, BlockState> beforePlacement) {
        if (!inWitnessRange(resident, player) || !pos.closerToCenterThan(resident.getEyePosition(), WITNESS_RANGE)
                || !NpcSight.isFacing(resident, player.getEyePosition()) || !NpcSight.isFacing(resident, pos.getCenter())) return false;
        if (!NpcCombat.canSee(resident, player) && (beforePlacement.isEmpty()
                || witnessRay(resident, player.getEyePosition(), beforePlacement).getType() != HitResult.Type.MISS)) return false;
        var hit = witnessRay(resident, pos.getCenter(), beforePlacement);
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos)
                || connectedChest(resident, hit.getBlockPos(), pos, beforePlacement);
    }

    private static boolean connectedChest(HandEntity resident, BlockPos hit, BlockPos target,
                                          Map<BlockPos, BlockState> beforePlacement) {
        BlockState state = beforePlacement.getOrDefault(hit, resident.level().getBlockState(hit));
        return state.getBlock() instanceof ChestBlock
                && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                && hit.relative(ChestBlock.getConnectedDirection(state)).equals(target);
    }

    private static BlockHitResult witnessRay(HandEntity resident, Vec3 point, Map<BlockPos, BlockState> beforePlacement) {
        return resident.level().clip(new ClipContext(resident.getEyePosition(), point,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, resident) {
            @Override public VoxelShape getBlockShape(BlockState state, BlockGetter level, BlockPos pos) {
                return super.getBlockShape(beforePlacement.getOrDefault(pos, state), level, pos);
            }
        });
    }

    public static void emergencyBlockChanged(ServerLevel level, BlockPos pos, BlockState before, BlockState after) {
        if (!level.getServer().isSameThread()) return;
        if (after.isAir() && level.dimension() == Level.OVERWORLD)
            NpcEmergency.observeLoss(level, pos, before, after, VillageRules::noteHouseDamage);
        if (NpcEmergency.isNewHazard(before, after))
            NpcEmergency.trackHazard(level, pos, before, after, neighbor -> VillageTerritories.protectsTerrain(level, neighbor));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void noteObstruction(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()) return;
        var level = player.serverLevel();
        var snapshots = event instanceof BlockEvent.EntityMultiPlaceEvent multi
                ? multi.getReplacedBlockSnapshots() : java.util.List.of(event.getBlockSnapshot());
        for (var snapshot : snapshots) {
            var pos = snapshot.getPos();
            if (VillageTerritories.protectsTerrain(level, pos))
                NpcEmergency.trackObstruction(level, pos, snapshot.getState(), level.getBlockState(pos));
        }
    }

    @SubscribeEvent public static void hearFuse(EntityJoinLevelEvent event) {
        if (event.isCanceled() || !(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof PrimedTnt tnt)) return;
        for (var hand : level.getEntitiesOfClass(HandEntity.class, tnt.getBoundingBox().inflate(NpcEmergency.EXPLOSION_RANGE),
                hand -> hand.isAlive() && hand.distanceToSqr(tnt) <= NpcEmergency.EXPLOSION_RANGE * NpcEmergency.EXPLOSION_RANGE))
            hand.heardFuse(tnt);
    }

    @SubscribeEvent public static void hearExplosion(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        for (var pos : event.getAffectedBlocks()) noteHouseDamage(level, pos, level.getBlockState(pos));
        var center = event.getExplosion().center();
        var area = new AABB(center, center).inflate(NpcEmergency.EXPLOSION_RANGE);
        for (var hand : level.getEntitiesOfClass(HandEntity.class, area, HandEntity::isAlive)) {
            if (hand.distanceToSqr(center) > NpcEmergency.EXPLOSION_RANGE * NpcEmergency.EXPLOSION_RANGE) continue;
            if (hand.isSleeping()) hand.stopSleeping();
            hand.getLookControl().setLookAt(center.x, center.y, center.z, 30, 30);
        }
    }

    @SubscribeEvent(receiveCanceled = true)
    public static void playerBlockDamage(VanillaGameEvent event) {
        if (event.getLevel().dimension() == Level.OVERWORLD)
            NpcEmergency.onPlayerDamage(event, VillageRules::noteHouseDamage);
    }

    private static void noteHouseDamage(ServerLevel level, BlockPos pos, BlockState state) {
        if (!NpcEmergency.isBuildingMaterial(state)) return;
        var town = VillageTerritories.at(level, pos);
        if (town != null && town.includesBuildingHeight(pos)) NpcEmergency.trackRepair(level, pos, state);
    }

    @SubscribeEvent public static void pruneEmergencyJobs(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level && level.getGameTime() % 100 == 0)
            NpcEmergency.prune(level);
    }

    @SubscribeEvent public static void playerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (player.tickCount % 40 == 0) refreshPermit(player);
        if (player.tickCount % 20 == 0) observeHeldHazard(player);
        if (player.isPassenger() && player.tickCount % 5 == 0) observeArmoredDriver(player);
    }

    static void observeArmoredDriver(ServerPlayer player) {
        if (player.level().dimension() != Level.OVERWORLD || !NpcEmergency.armoredDriver(player)) return;
        var level = player.serverLevel();
        var pos = player.getVehicle().blockPosition();
        var village = VillageTerritories.at(level, pos);
        if (village == null || !village.protects(pos)) return;
        long now = level.getGameTime();
        long until = village.wanted.getOrDefault(player.getUUID(), 0L);
        if (until < now + ALERT_TICKS - 20) report(level, village, player);
        if (until <= now) message(player, "armor_alarm");
    }

    static void observeHeldHazard(ServerPlayer player) {
        if (!player.isAlive() || bypass(player)
                || !(NpcHazards.dangerous(player.getMainHandItem()) || NpcHazards.dangerous(player.getOffhandItem()))) return;
        var level = player.serverLevel();
        var pos = player.blockPosition();
        var village = VillageTerritories.at(level, pos);
        if (village == null) return;
        var witnesses = level.getEntitiesOfClass(HandEntity.class, player.getBoundingBox().inflate(WITNESS_RANGE),
                hand -> hand.commander() == null && !hand.wasHired() && Objects.equals(hand.homeVillage(), village.id)
                        && village.canRespondFrom(hand.blockPosition()) && canSeeSuspect(hand, player));
        if (witnesses.isEmpty()) return;
        long until = village.wanted.getOrDefault(player.getUUID(), 0L);
        long now = level.getGameTime();
        if (until < now + ALERT_TICKS / 2) report(level, village, player);
        if (until <= now) message(player, "held_hazard");
        witnesses.forEach(hand -> hand.witnessedDangerousPlayer(player));
    }

    private static void refreshPermit(ServerPlayer player) {
        var region = VillageTerritories.at(player.serverLevel(), player.blockPosition());
        if (region != null && region.permits(player.getUUID()))
            player.addEffect(new MobEffectInstance(Bandfolk.HIRING_RIGHT, 100, 0, true, false, true));
        else if (player.hasEffect(Bandfolk.HIRING_RIGHT)) player.removeEffect(Bandfolk.HIRING_RIGHT);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void playerDied(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player)
            VillageTerritories.get(player.serverLevel()).clearAfterDeath(player.getUUID());
        else if (event.getEntity() instanceof HandEntity hand && hand.wasHired() && hand.level() instanceof ServerLevel level)
            VillageTerritories.get(level).clearWarrants(hand.getUUID());
    }

    record MiningAttempt(ServerLevel level, BlockState state, Runnable report) {
        void finish(BlockPos pos, boolean completed) {
            if (!completed || level.getBlockState(pos).is(state.getBlock())) return;
            if (report != null) report.run();
            if (level.isEmptyBlock(pos)) noteHouseDamage(level, pos, state);
        }
    }

    public static void startMining(BlockPos pos) {
        var frames = MINING.get();
        if (frames == null) {
            frames = new ArrayDeque<>();
            MINING.set(frames);
        }
        frames.push(new MiningFrame(pos));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void miningAboutToComplete(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) return;
        if (reportIfWitnessed(player, event.getPos(), Map.of(), "mining_prevented")) {
            event.setCanceled(true);
            correctBlockAfterInteraction(player, event.getPos());
            return;
        }
        var frames = MINING.get();
        if (frames == null) return;
        var frame = frames.peek();
        if (frame != null && frame.pos.equals(event.getPos())) frame.attempt = beginMining(player, event.getPos());
    }

    public static void breakBlock(BlockEvent.BreakEvent event) {
        miningAboutToComplete(event);
    }

    public static void finishMining(BlockPos pos, boolean completed) {
        var frames = MINING.get();
        if (frames == null) return;
        var frame = frames.pop();
        if (frames.isEmpty()) MINING.remove();
        if (frame.attempt != null && frame.pos.equals(pos)) frame.attempt.finish(pos, completed);
    }

    static MiningAttempt beginMining(ServerPlayer player, BlockPos pos) {
        var level = player.serverLevel();
        var state = level.getBlockState(pos);
        if (state.isAir()) return new MiningAttempt(level, state, null);
        return new MiningAttempt(level, state, HandGuard.watchMining(level, pos, state, player));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void placeBlock(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || bypass(player)) return;
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            var beforePlacement = new LinkedHashMap<BlockPos, BlockState>();
            for (var block : multi.getReplacedBlockSnapshots())
                beforePlacement.putIfAbsent(block.getPos(), block.getState());
            for (var entry : beforePlacement.entrySet()) {
                var pos = entry.getKey();
                if (NpcHazards.placedFireOrLiquid(entry.getValue(), player.level().getBlockState(pos))
                        && denyHazard(player, pos)) {
                    event.setCanceled(true);
                    beforePlacement.keySet().forEach(affected -> correctBlockAfterInteraction(player, affected));
                    return;
                }
            }
            for (var pos : beforePlacement.keySet()) {
                if (reportIfWitnessed(player, pos, beforePlacement, "placement_alarm")) return;
            }
        } else {
            var pos = event.getPos();
            var before = event.getBlockSnapshot().getState();
            if (NpcHazards.placedFireOrLiquid(before, player.level().getBlockState(pos)) && denyHazard(player, pos)) {
                event.setCanceled(true);
                correctBlockAfterInteraction(player, pos);
                return;
            }
            // Forge fires this after placement. The new wall must not hide the player who just built it.
            reportIfWitnessed(player, pos, Map.of(pos, before), "placement_alarm");
        }
    }

    private static void correctBlockAfterInteraction(ServerPlayer player, BlockPos pos) {
        var level = player.serverLevel();
        var correction = BLOCK_CORRECTIONS.get(player);
        if (correction == null || correction.level() != level) {
            correction = new BlockCorrection(level, new LinkedHashSet<>());
            BLOCK_CORRECTIONS.put(player, correction);
        }
        correction.positions().add(pos.immutable());
    }

    @SubscribeEvent public static void correctDeniedBlocks(ServerTickEvent.Post event) {
        if (BLOCK_CORRECTIONS.isEmpty()) return;
        var pending = BLOCK_CORRECTIONS.entrySet().iterator();
        while (pending.hasNext()) {
            var entry = pending.next();
            var player = entry.getKey();
            var correction = entry.getValue();
            var level = correction.level();
            if (level.getServer() != event.getServer()) continue;
            pending.remove();
            if (player.isRemoved() || player.level() != level || player.connection == null) continue;
            // Read the authoritative state after the denied interaction has completed.
            for (var pos : correction.positions()) {
                if (!level.hasChunkAt(pos)) continue;
                player.connection.send(new ClientboundBlockUpdatePacket(level, pos));
                var blockEntity = level.getBlockEntity(pos);
                var update = blockEntity == null ? null : blockEntity.getUpdatePacket();
                if (update != null) player.connection.send(update);
            }
        }
    }

    @SubscribeEvent public static void useTool(BlockEvent.BlockToolModificationEvent event) {
        if (!event.isSimulated() && event.getPlayer() instanceof ServerPlayer player
                && protectedLand(player, event.getPos())) {
            event.setCanceled(true);
            correctBlockAfterInteraction(player, event.getPos());
        }
    }

    /** 1.21 has no bucket event. The item click comes first and sees the same target as the bucket itself. */
    @SubscribeEvent public static void useBucket(PlayerInteractEvent.RightClickItem event) {
        var stack = event.getItemStack();
        if (!(event.getEntity() instanceof ServerPlayer player) || !(stack.getItem() instanceof BucketItem)) return;
        var from = player.getEyePosition();
        var hit = player.serverLevel().clip(new ClipContext(from,
                from.add(player.calculateViewVector(player.getXRot(), player.getYRot()).scale(player.blockInteractionRange())), ClipContext.Block.OUTLINE,
                stack.is(Items.BUCKET) ? ClipContext.Fluid.SOURCE_ONLY : ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.BLOCK || !denyBucket(player, stack, hit)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.FAIL);
        correctBlockAfterInteraction(player, hit.getBlockPos());
        correctBlockAfterInteraction(player, hit.getBlockPos().relative(hit.getDirection()));
        player.containerMenu.sendAllDataToRemote();
    }

    static boolean denyBucket(ServerPlayer player, ItemStack stack, BlockHitResult hit) {
        return NpcHazards.pours(stack)
                    && denyHazard(player, NpcHazards.liquidDestination(player.serverLevel(), hit, stack))
                || protectedLand(player, hit.getBlockPos())
                || protectedLand(player, hit.getBlockPos().relative(hit.getDirection()));
    }

    @SubscribeEvent public static void useIgniter(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !NpcHazards.ignition(event.getItemStack())) return;
        var face = event.getFace();
        if (denyHazard(player, event.getPos()) || face != null && denyHazard(player, event.getPos().relative(face))) {
            event.setUseItem(net.neoforged.neoforge.common.util.TriState.FALSE);
            correctBlockAfterInteraction(player, event.getPos());
            if (face != null) correctBlockAfterInteraction(player, event.getPos().relative(face));
        }
    }

    private static boolean denyHazard(ServerPlayer player, BlockPos pos) {
        if (bypass(player) || !VillageTerritories.protectsTerrain(player.serverLevel(), pos)) return false;
        observeHeldHazard(player);
        message(player, "hazard_forbidden");
        return true;
    }

    private static boolean protectedLand(ServerPlayer player, BlockPos pos) {
        return reportIfWitnessed(player, pos, Map.of(), "protected_land");
    }

    private static boolean reportIfWitnessed(ServerPlayer player, BlockPos pos,
                                             Map<BlockPos, BlockState> beforePlacement, String alert) {
        if (bypass(player)) return false;
        var level = player.serverLevel();
        var village = VillageTerritories.at(level, pos);
        if (village == null) return false;
        var observers = witnesses(level, village, pos, player, beforePlacement);
        if (observers.isEmpty()) return false;
        report(level, village, player);
        // Record the sighting now. A witness may turn away before its next ten-tick threat scan.
        observers.forEach(hand -> hand.witnessedDangerousPlayer(player));
        message(player, alert);
        return true;
    }

    private static boolean bypass(ServerPlayer player) {
        return player.isSpectator() || player.isCreative() && player.hasPermissions(2);
    }

    private static boolean message(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable("village.bandfolk." + key), true);
        return false;
    }

    private VillageRules() {}
}
