package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcCombat;
import cn.minerealms.astracivilization.storage.NpcFormation;
import cn.minerealms.astracivilization.storage.NpcGroundNavigation;
import cn.minerealms.astracivilization.storage.NpcLoot;
import cn.minerealms.astracivilization.storage.NpcSight;
import cn.minerealms.astracivilization.storage.NpcStoragePath;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.InteractWithDoor;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;
import cn.minerealms.astracivilization.bandfolk.BandData.*;

final class HandBrain {
    private static final TagKey<EntityType<?>> CREW_ENEMIES = TagKey.create(Registries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath(Bandfolk.ID, "crew_enemies"));
    private static final TagKey<Block> FORTIFICATIONS = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(Bandfolk.ID, "city_fortifications"));
    private static final int SIGHT_GRACE_TICKS = 40;
    private static final int INTRUDER_RADIUS = 8;
    private static final int COMBAT_INTERVAL = 4;
    private final HandEntity hand;
    private final HandFollow follow;
    private final NpcCombat combat;
    private final NpcFormation formation;
    private final BehaviorControl<LivingEntity> doors = InteractWithDoor.create();
    private UUID anger, threat;
    private GlobalPos angerOrigin;
    private long angerDeathCount;
    private int angerTicks, defenseTicks;
    private long nextDecision, nextPath, lastAttack;
    private long nextLootScan, nextWeaponScan, lootDeadline, nextShelterSearch, nextVillageDuty;
    private BlockPos destination, stay;
    private final LinkedHashMap<BlockPos, Integer> blockedDestinations = new LinkedHashMap<>();
    private Path directedPath;
    private final NpcStoragePath.Progress errands = new NpcStoragePath.Progress();

    boolean congested(BlockPos pos) { return errands.congested(pos); }

    void arrived(BlockPos pos) {
        blockedDestinations.remove(pos);
        errands.clear();
    }
    private ItemEntity supply;
    private Path supplyRoute;
    private LivingEntity lockedTarget;
    private Vec3 chaseOrigin;
    private boolean lockedFromAssistance;
    private int lastSeen;
    private Order order;
    HandBrain(HandEntity hand) {
        this.hand = hand;
        this.follow = new HandFollow(hand);
        this.combat = new NpcCombat(hand, () -> List.of(hand.valuables, hand.getInventory()), this::canClearCover);
        this.formation = new NpcFormation(hand);
    }

    private boolean canClearCover(LivingEntity target, BlockPos pos) {
        if (hand.commander() != null || hand.wasHired()) return false;
        var level = (ServerLevel)hand.level();
        var home = VillageRules.home(hand);
        if (home != null && home.protects(pos) && level.getBlockState(pos).is(FORTIFICATIONS)) return false;
        if (target instanceof ServerPlayer player && home != null && VillageRules.withinPursuit(hand, player))
            return home.contains(pos);
        var village = VillageTerritories.at(level, pos);
        return village == null || village == home;
    }

    boolean atRest() { return order == Order.STAY || order == Order.WORK && threat == null && anger == null; }

    boolean isWorkingHauler() {
        if (hand.commander() == null || hand.profession() != Profession.HAULER || order != Order.WORK
                || !(hand.level() instanceof ServerLevel level)) return false;
        // A dedicated hauling job owns the cargo only when it has an assigned destination.
        var team = BandData.get(level).forHand(hand.getUUID());
        return hand.jobs.isCarrying() || team != null && (team.strongbox != null || !team.marks.isEmpty());
    }

    boolean scavenge() {
        return scavenge(false, true);
    }

    boolean tidyWithinReach() {
        return scavenge(false, false);
    }

    boolean armFromGround(boolean canLeave) {
        return hand.needsWeapon() && scavenge(true, canLeave);
    }

    private boolean scavenge(boolean weaponsOnly, boolean canLeave) {
        if (canLeave && supply != null && (!weaponsOnly || HandEntity.isMeleeWeapon(supply.getItem()))) {
            if (hand.distanceToSqr(supply) <= 2.25 && hand.hasLineOfSight(supply) && hand.canGather(supply)
                    && ForgeEventFactory.getMobGriefingEvent(hand.level(), hand)) {
                hand.pickUpItem(supply);
                stopScavenging();
                return true;
            }
            if (hand.tickCount < lootDeadline && hand.canGather(supply) && hand.distanceToSqr(supply) <= NpcLoot.PICKUP_DISTANCE_SQR
                    && hand.getNavigation().getPath() == supplyRoute && !hand.getNavigation().isDone()) {
                hand.getLookControl().setLookAt(supply, 30, 30);
                return true;
            }
            stopScavenging();
        }
        if (hand.tickCount < (weaponsOnly ? nextWeaponScan : nextLootScan)
                || !ForgeEventFactory.getMobGriefingEvent(hand.level(), hand)) return false;
        if (weaponsOnly) nextWeaponScan = hand.tickCount + 16;
        else nextLootScan = hand.tickCount + 20 + hand.getRandom().nextInt(12);
        // During a meeting or a work shift, tidy the pavement within reach without leaving the post.
        boolean localLitter = !canLeave && !weaponsOnly && hand.commander() == null;
        double reach = canLeave ? NpcLoot.PICKUP_RADIUS : localLitter ? 2.5 : 1.5;
        var nearby = hand.level().getEntitiesOfClass(ItemEntity.class, hand.getBoundingBox().inflate(reach, 2, reach), item -> {
            var stack = item.getItem();
            return hand.distanceToSqr(item) <= reach * reach
                    && (weaponsOnly ? HandEntity.isMeleeWeapon(stack)
                            : HandEntity.isCollectible(stack) || hand.canSweep(item))
                    && hand.hasLineOfSight(item) && hand.canGather(item);
        }).stream().sorted(Comparator.comparing((ItemEntity item) -> !hand.canEquipDrop(item.getItem()))
                .thenComparing(Comparator.comparingInt((ItemEntity item) -> NpcLoot.priority(item.getItem())).reversed())
                .thenComparingDouble(hand::distanceToSqr)).limit(4).toList();
        for (var candidate : nearby) {
            if (HandEntity.isStreetLitter(candidate.getItem()) && !hand.jobs.hasRefuseSpace(hand, candidate.getItem())) continue;
            if (hand.distanceToSqr(candidate) <= (localLitter ? 6.25 : 2.25)) {
                int count = candidate.getItem().getCount();
                hand.pickUpItem(candidate);
                if (!candidate.isAlive() || candidate.getItem().getCount() < count) {
                    stopScavenging();
                    return true;
                }
            } else if (canLeave) {
                var path = hand.getNavigation().createPath(candidate.blockPosition(), 0);
                if (path == null || !path.canReach() || !hand.getNavigation().moveTo(path, 0.9)) continue;
                supply = candidate;
                supplyRoute = hand.getNavigation().getPath();
                NpcLoot.reserve(candidate, hand);
                lootDeadline = hand.tickCount + 80;
                return true;
            }
        }
        return false;
    }

    boolean gatheringSupplies() { return supply != null; }

    void stopScavenging() {
        if (supply == null) return;
        NpcLoot.release(supply, hand);
        supply = null;
        if (hand.getNavigation().getPath() == supplyRoute) hand.getNavigation().stop();
        supplyRoute = null;
    }

    void usePathDoors() {
        var level = (ServerLevel)hand.level();
        var brain = hand.getBrain();
        var path = hand.getNavigation().getPath();
        if (path != null && !path.isDone()) {
            // Custom jobs and combat bypass the villager brain's usual movement behavior.
            brain.setMemory(MemoryModuleType.PATH, path);
            doors.tryStart(level, hand, level.getGameTime());
            return;
        }
        brain.eraseMemory(MemoryModuleType.PATH);
        brain.getMemory(MemoryModuleType.DOORS_TO_CLOSE).filter(opened -> !opened.isEmpty()).ifPresent(opened -> {
            var current = new Node(hand.getBlockX(), hand.getBlockY(), hand.getBlockZ());
            InteractWithDoor.closeDoorsThatIHaveOpenedOrPassedThrough(level, hand, current, null, opened,
                    brain.getMemory(MemoryModuleType.NEAREST_LIVING_ENTITIES));
        });
    }

    void seekNightShelter() {
        var level = hand.level();
        var villagerBrain = hand.getBrain();
        if (hand.tickCount < nextShelterSearch || hand.isSleeping() || !villagerBrain.isActive(Activity.REST)
                || villagerBrain.hasMemoryValue(MemoryModuleType.HOME) || !level.canSeeSky(hand.blockPosition()))
            return;
        nextShelterSearch = hand.tickCount + 80 + hand.getRandom().nextInt(40);
        Vec3 shelter = LandRandomPos.getPos(hand, 12, 4, pos ->
                level.hasChunkAt(pos) && !level.canSeeSky(pos) ? -pos.distSqr(hand.blockPosition()) : Double.NEGATIVE_INFINITY);
        if (shelter == null) return;
        var path = hand.getNavigation().createPath(BlockPos.containing(shelter), 0);
        if (path != null && path.canReach())
            villagerBrain.setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(shelter, 0.6F, 0));
    }

    boolean villageCanRunErrands() {
        var villagerBrain = hand.getBrain();
        if (villagerBrain.isActive(Activity.MEET)) return false;
        if (!villagerBrain.isActive(Activity.WORK)) return true;
        var role = hand.profession();
        return role != Profession.FARMHAND && role != Profession.TRADER;
    }

    void villageRoutine(ServerLevel level) {
        if (hand.wasHired() || hand.isBaby() || hand.tickCount < nextVillageDuty) return;
        nextVillageDuty = hand.tickCount + 80 + hand.getRandom().nextInt(40);
        var village = VillageRules.home(hand);
        if (village == null || !village.contains(hand.blockPosition())) return;
        hand.matchVillageWorkstation();
        var villagerBrain = hand.getBrain();
        if (villagerBrain.isActive(Activity.MEET)) {
            VillageRules.shareMeal(hand, village);
        } else if (hand.profession() == Profession.WARDEN && villagerBrain.isActive(Activity.IDLE)
                && !villagerBrain.hasMemoryValue(MemoryModuleType.WALK_TARGET)) {
            var post = hand.cityGuardPost();
            var destination = post != null && !post.closerThan(hand.blockPosition(), 5) && village.contains(post)
                    ? Vec3.atBottomCenterOf(post)
                    : LandRandomPos.getPos(hand, 8, 3, pos -> village.contains(pos) && level.hasChunkAt(pos)
                            && (post == null || post.closerThan(pos, 8))
                            ? hand.getWalkTargetValue(pos) : Double.NEGATIVE_INFINITY);
            if (destination != null)
                villagerBrain.setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(destination, 0.75F, 0));
        }
    }

    void tick() {
        if (hand.commander() == null) return;
        ServerLevel level = (ServerLevel)hand.level();
        var band = BandData.get(level).owned(hand.commander());
        if (band == null || !band.hands.containsKey(hand.getUUID())) { hand.syncBand(null,null); return; }
        if (hand.tickCount % 600 == 0) hand.setHunger(hand.hunger()+1);
        var wardIntruder = anger == null ? null : level.getPlayerByUUID(anger);
        if (anger != null && (--angerTicks <= 0 || !outsider(wardIntruder, band)
                || !withinWard(level, wardIntruder, angerOrigin) || angerDeathCount != VillageTerritories.get(level).deathCount(anger))) {
            clearWardAlert();
            wardIntruder = null;
        }
        if (defenseTicks > 0) defenseTicks--;
        if (hand.tickCount < nextDecision) return;
        nextDecision=hand.tickCount + (long)BandConfig.get().brainInterval * (hand.loyalty()<20 ? 2 : 1);
        boolean carryingOrder = CrewOrder.assigned(level, hand);
        if (hand.jobs.delivery.active() || carryingOrder || hand.jobs.gatherId != null)
            nextDecision = Math.min(nextDecision, hand.tickCount + 5);
        if (carryingOrder && ToolReturn.interrupted(level,hand,band)) carryingOrder=false;
        if (!carryingOrder) Continuity.clear(hand);
        if (carryingOrder && LunarService.evacuate(level, hand, band)) {
            Continuity.suspend(hand,band,true,"撤回安全区");
            return;
        }
        if (Response.onDuty(hand) && hand.getTarget()==null) {
            if (carryingOrder) Continuity.suspend(hand,band,true,"");
            return;
        }
        updateOrder(band.effectiveOrder(hand.getUUID()));
        var leader = follow.leader(level, band);
        hand.swimFollowing(leader != null && leader.isInWater() && hand.isInWater());
        if (leader != null) {
            var landing = follow.catchUpPosition(level, leader);
            if (landing != null) {
                prepareTeleport();
                hand.moveTo(landing.x, landing.y, landing.z, hand.getYRot(), hand.getXRot());
                hand.setDeltaMovement(Vec3.ZERO);
                hand.fallDistance = 0;
                return;
            }
        }
        LivingEntity danger = threat == null ? null : level.getEntity(threat) instanceof LivingEntity living ? living : null;
        boolean guard = hand.profession() == Profession.WARDEN;
        LivingEntity assisted = follow.target(band, lockedTarget);
        LivingEntity opponent = retainTarget(assisted);
        Vec3 defensePost = order == Order.STAY && stay != null ? Vec3.atBottomCenterOf(stay)
                : order == Order.FOLLOW && leader != null ? leader.position()
                : chaseOrigin == null ? hand.position() : chaseOrigin;
        boolean canFollowOrder = inCombatRange(assisted) && canAcquire(assisted);
        if (!canFollowOrder && inCombatRange(assisted)) {
            hand.getLookControl().setLookAt(assisted, 30, 30);
            // An explicit order gives a direction to face. Ordinary detection,
            // obstructions and the thief's shorter visibility range still apply.
            if (!hand.isSleeping() && !NpcCombat.isStealthyThief(assisted) && hand.hasLineOfSight(assisted)) {
                hand.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, assisted.getEyePosition());
                canFollowOrder = canAcquire(assisted);
            }
        }
        boolean assistedLock = lockedFromAssistance && opponent != null && opponent == assisted;
        boolean canAdvance = order == Order.FOLLOW || order == Order.PATROL;
        boolean canShoot = combat.hasUsableBow();
        if (canFollowOrder) {
            opponent = assisted;
            assistedLock = true;
        } else if (!assistedLock && !canDefendAtPost(opponent, defensePost, canAdvance, canShoot)) {
            var current = hand.getTarget();
            if (wardIntruder != null && canDefendAtPost(wardIntruder, defensePost, canAdvance, canShoot) && canAcquire(wardIntruder))
                opponent = wardIntruder;
            else if (defenseTicks > 0 && canDefendAtPost(danger, defensePost, canAdvance, canShoot) && canAcquire(danger))
                opponent = danger;
            else if (canDefendAtPost(current, defensePost, canAdvance, canShoot) && canAcquire(current))
                opponent = current;
            else {
                opponent = combat.supportTarget(ally -> ally instanceof HandEntity fellow
                                && band.hands.containsKey(fellow.getUUID()),
                        target -> target instanceof Enemy && canDefendAtPost(target, defensePost, canAdvance, canShoot));
                if (opponent == null) opponent = nearbyMonster(band, NpcSight.VIEW_RANGE, candidate ->
                        canDefendAtPost(candidate, defensePost, canAdvance, canShoot));
            }
        }
        lockOn(opponent);
        lockedFromAssistance = assistedLock;
        if (opponent != null) {
            HandTerrain.pause(hand, false);
            nextDecision = Math.min(nextDecision, hand.tickCount + COMBAT_INTERVAL);
            chaseOrigin = lockedFromAssistance ? null : defensePost;
            stopScavenging();
            hand.recovery.stopSeeking();
            hand.recovery.combatSupplies(level, band, true);
            hand.jobs.pauseWork(hand);
            Continuity.suspend(hand,band,carryingOrder,"应对威胁");
            fight(opponent, canAdvance);
            return;
        }
        var returnPost = chaseOrigin;
        if (hand.getTarget() != null) stopVillageDefense();
        if (returnPost != null && order != Order.FOLLOW && hand.distanceToSqr(returnPost) > 2.25
                && walk(BlockPos.containing(returnPost), 0.9)) {
            chaseOrigin = returnPost;
            return;
        }
        chaseOrigin = null;
        if (order == Order.WORK && CrewBrain.committed(level,hand,band,carryingOrder)) {
            stopScavenging();
            if (hand.recovery.critical())
                Continuity.suspend(hand,band,carryingOrder,hand.recovery.urgent()?"先治疗伤势":"寻找食物");
            CrewBrain.advance(level,hand,band);
            return;
        }
        if (order == Order.WORK && hand.jobs.delivery.active()) {
            stopScavenging();
            if (hand.recovery.critical()) {
                if (hand.hunger() >= 80) hand.jobs.delivery.tick(level, hand, band);
                else hand.jobs.interrupt(hand);
                hand.recovery.seek(level, band, true);
            } else {
                hand.recovery.stopSeeking();
                hand.jobs.delivery.tick(level, hand, band);
            }
            return;
        }
        if (hand.recovery.seek(level, band, order == Order.WORK || order == Order.PATROL)) {
            HandTerrain.pause(hand, false);
            hand.jobs.pauseWork(hand);
            return;
        }
        if (hand.hunger() >= 80 && (order == Order.WORK || order == Order.PATROL)) {
            hand.jobs.pauseWork(hand);
            hand.getNavigation().stop();
            cn.minerealms.astracivilization.storage.NpcDeliberation.consider(hand,"等补给","附近没有可取用的食物，请补充口粮。",true);
            return;
        }
        if (order == Order.WORK && OfficeRelief.approach(level,hand,band)) {
            stopScavenging();
            return;
        }
        if (order == Order.WORK && StockInquiry.visit(level,band,hand)) {
            stopScavenging();
            return;
        }
        if (order != Order.WORK) hand.jobs.interruptWork(hand);
        // A committed delivery finishes first. Explicit work orders outrank optional scavenging.
        if (order == Order.WORK && !hand.jobs.isCarrying() && HandTerrain.work(level, hand, band)) {
            stopScavenging();
            hand.jobs.interrupt(hand);
            return;
        }
        boolean canLeaveForSupplies = (order == Order.WORK || order == Order.PATROL)
                && (guard || !level.isNight() || !level.canSeeSky(hand.blockPosition()));
        if (hand.getTradingPlayer() == null && !hand.jobs.pursuingWork()
                && (hand.jobs.storingSupplies() && hand.jobs.storeSupplies(level, hand, band, canLeaveForSupplies)
                    || canLeaveForSupplies && scavenge()
                    || hand.jobs.storeSupplies(level, hand, band, canLeaveForSupplies))) return;
        stopScavenging();
        if (order==Order.STAY) { approach(stay,1,0.8); return; }
        if (order == Order.FOLLOW) {
            if (leader != null && hand.distanceToSqr(leader) > HandFollow.STOP_DISTANCE_SQUARED) {
                if (hand.swimFollowing()) hand.getNavigation().moveTo(leader, HandFollow.WALK_SPEED);
                else walk(leader.blockPosition(), HandFollow.WALK_SPEED);
            } else hand.getNavigation().stop();
            return;
        }
        if (order==Order.PATROL) {
            var center=local(band.strongbox);
            if (center!=null) roam(center, Math.min(48,BandConfig.get().patrolRadius),0.75);
            else roam(hand.blockPosition(),8,0.65);
            return;
        }
        if (!guard && level.isNight() && !hand.jobs.isCarrying()) {
            var bed = local(band.hands.get(hand.getUUID()).quarters);
            if (bed != null && level.getBlockState(bed).is(net.minecraft.tags.BlockTags.BEDS)
                    && bed.closerToCenterThan(hand.position(), 48) && !routeDeferred(bed)) {
                hand.jobs.interrupt(hand);
                approach(bed, 2, 0.85);
                return;
            }
        }
        if (!guard && level.isNight() && level.canSeeSky(hand.blockPosition())) {
            hand.jobs.interrupt(hand);
            BlockPos post=local(band.strongbox);
            approach(post!=null ? post : local(band.farmCenter),3,0.5); return;
        }
        if (hand.jobs.isCarrying()) {
            hand.jobs.work(hand);
            return;
        }
        switch (hand.profession()) {
            case HAULER, FARMHAND -> hand.jobs.work(hand);
            case WARDEN -> {
                BlockPos mark = closestMark(band,ChestMode.WARD);
                BlockPos post = mark!=null ? mark : local(band.strongbox);
                approach(post,2,0.8);
                if (post!=null && post.closerThan(hand.blockPosition(),4))
                    hand.getLookControl().setLookAt(post.getX()+0.5,post.getY()+0.5,post.getZ()+0.5);
            }
            case TRADER -> approach(local(band.strongbox),3,0.75);
        }
    }

    void attacked(LivingEntity attacker) {
        var band = BandData.get((ServerLevel)hand.level()).forHand(hand.getUUID());
        if (band == null) return;
        if (attacker instanceof Player p) {
            if (band.followCombat && order == Order.FOLLOW && band.playerMembers.contains(p.getUUID())) {
                BandService.hurtByMember(hand);
                stopVillageDefense();
                nextDecision = 0;
            }
        } else if (canEngage(attacker)) {
            threat = attacker.getUUID();
            hand.getLookControl().setLookAt(attacker, 30, 30);
            defenseTicks = 100;
            nextDecision = 0;
        }
    }

    boolean markAngry(ServerPlayer player, int duration, GlobalPos origin) {
        if (hand.commander()==null || hand.profession()!=Profession.WARDEN) return false;
        var level = (ServerLevel)hand.level();
        var band=BandData.get(level).owned(hand.commander());
        if (band==null || !outsider(player,band) || !withinWard(level, player, origin)) return false;
        long deathCount = VillageTerritories.get(level).deathCount(player.getUUID());
        boolean changed = !player.getUUID().equals(anger) || !origin.equals(angerOrigin) || deathCount != angerDeathCount;
        anger = player.getUUID();
        angerOrigin = origin;
        angerDeathCount = deathCount;
        angerTicks = Math.max(duration, changed ? 0 : angerTicks);
        nextDecision = 0;
        return changed;
    }

    private boolean withinWard(ServerLevel level, Player suspect, @Nullable GlobalPos origin) {
        if (origin == null || suspect.level() != level || !level.dimension().equals(origin.dimension())) return false;
        var region = VillageTerritories.at(level, origin.pos());
        return region != null ? region.contains(hand.blockPosition()) && region.contains(suspect.blockPosition())
                : origin.pos().closerThan(hand.blockPosition(), 16) && origin.pos().closerThan(suspect.blockPosition(), 16);
    }

    private static boolean outsider(Player p,Band band) {
        return p != null && p.level() instanceof ServerLevel level && p.isAlive() && !p.isSpectator()
                && (!p.isCreative() || !BandConfig.get().wardCreative) && !BandfolkApi.isAlly(level, band, p.getUUID());
    }

    LivingEntity nearbyMonster() {
        boolean canShoot = combat.hasUsableBow();
        return nearbyMonster(null, NpcSight.VIEW_RANGE, candidate ->
                candidate.getTarget() == hand || canIntercept(candidate, hand.position(), canShoot));
    }

    private boolean canIntercept(LivingEntity target, Vec3 post, boolean canShoot) {
        int radius = isIntruder(target) ? INTRUDER_RADIUS : NpcSight.VIEW_RANGE;
        return target.position().subtract(post).horizontalDistanceSqr() <= radius * radius
                || canShoot && combat.inBowRange(target);
    }

    private LivingEntity nearbyMonster(@Nullable Band band, int radius, Predicate<Mob> eligible) {
        var area = hand.getBoundingBox().inflate(radius, Math.max(radius, 16), radius)
                .expandTowards(0, Math.max(0, NpcCombat.MAX_RAISED_HEIGHT - Math.max(radius, 16)), 0);
        var nearby = hand.level().getEntitiesOfClass(Mob.class, area,
                mob -> mob instanceof Enemy && canEngage(mob) && mob.isAlive()
                        && NpcCombat.inReachOfPursuit(hand, mob, radius));
        nearby.sort(Comparator.comparing((Mob mob) -> mob.getTarget() != hand)
                .thenComparing(mob -> band == null ? !threatensVillage(mob) : !targetsCrewMember(mob, band))
                .thenComparingDouble(hand::distanceToSqr));
        Mob watched = null;
        for (Mob candidate : nearby) {
            if (eligible.test(candidate)) {
                if (canAcquire(candidate)) return candidate;
            } else if (watched == null && canAcquire(candidate)) {
                watched = candidate;
            }
        }
        if (watched != null) hand.getLookControl().setLookAt(watched, 30, 30);
        return null;
    }

    private static boolean targetsCrewMember(Mob mob, @Nullable Band band) {
        var target = mob.getTarget();
        return band != null && target != null
                && (target instanceof ServerPlayer player && BandfolkApi.isAlly(player.serverLevel(), band, target.getUUID())
                    || target instanceof HandEntity && band.hands.containsKey(target.getUUID()));
    }

    void lockOn(LivingEntity target) {
        if (lockedTarget == target) return;
        lockedTarget = target;
        lockedFromAssistance = false;
        lastSeen = hand.tickCount;
    }

    LivingEntity retainTarget() {
        return retainTarget(null);
    }

    private LivingEntity retainTarget(@Nullable LivingEntity assisted) {
        var target = lockedTarget;
        if (!inCombatRange(target) || target != assisted && !canEngage(target)) return null;
        if (canAcquire(target)) {
            lastSeen = hand.tickCount;
            return target;
        }
        int hiddenTicks = hand.tickCount - lastSeen;
        if (NpcCombat.isStealthyThief(target)) {
            if (hiddenTicks < NpcCombat.THIEF_SIGHT_MEMORY_TICKS) return target;
            lockOn(null);
            return null;
        }
        int memory = NpcCombat.isRaised(hand, target) ? NpcCombat.RAISED_TARGET_MEMORY_TICKS : SIGHT_GRACE_TICKS;
        if (combat.diggingFor(target) || hiddenTicks < memory
                || hiddenTicks < SIGHT_GRACE_TICKS * 2 && closedDoorBetween(target))
            return target;
        lockOn(null);
        return null;
    }

    boolean canAcquire(LivingEntity target) {
        return NpcCombat.canNotice(hand, target);
    }

    private boolean closedDoorBetween(LivingEntity target) {
        var level = hand.level();
        var hit = level.clip(new ClipContext(hand.getEyePosition(), target.getEyePosition(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, hand));
        if (hit.getType() != HitResult.Type.BLOCK) return false;
        var state = level.getBlockState(hit.getBlockPos());
        return state.is(BlockTags.WOODEN_DOORS) && state.getBlock() instanceof DoorBlock && !state.getValue(DoorBlock.OPEN);
    }

    LivingEntity immediateThreat() {
        int radius = NpcSight.VIEW_RANGE;
        var area = hand.getBoundingBox().inflate(radius, 16, radius)
                .expandTowards(0, NpcCombat.MAX_RAISED_HEIGHT - 16, 0);
        return hand.level().getEntitiesOfClass(Mob.class, area,
                        mob -> mob instanceof Enemy && !NpcCombat.isStealthyThief(mob) && mob.isAlive()
                                && threatensVillage(mob) && canEngage(mob)
                                && canAcquire(mob))
                .stream().min(Comparator.comparingDouble(hand::distanceToSqr)).orElse(null);
    }

    private boolean threatensVillage(Mob mob) {
        var victim = mob.getTarget();
        if (victim == hand || victim instanceof HandEntity resident && sameVillage(resident)) return true;
        return mob.getLastHurtByMob() instanceof HandEntity defender && defender.getTarget() == mob
                && sameVillage(defender);
    }

    private boolean sameVillage(HandEntity resident) {
        return resident.commander() == null && !resident.wasHired() && !hand.wasHired()
                && hand.homeVillage() != null && Objects.equals(hand.homeVillage(), resident.homeVillage());
    }

    @Nullable LivingEntity villageSupport() {
        if (hand.isSleeping()) return null;
        return combat.supportTarget(ally -> ally instanceof HandEntity fellow && sameVillage(fellow),
                target -> target instanceof Enemy && canEngage(target)
                        || (target instanceof ServerPlayer || target instanceof HandEntity) && VillageRules.withinPursuit(hand, target));
    }

    @Nullable LivingEntity visibleIntruder(Vec3 post) {
        double reach = INTRUDER_RADIUS * INTRUDER_RADIUS;
        return hand.level().getEntitiesOfClass(Mob.class, hand.getBoundingBox().inflate(INTRUDER_RADIUS),
                        mob -> isIntruder(mob) && mob.isAlive() && canEngage(mob)
                                && hand.distanceToSqr(mob) <= reach && mob.distanceToSqr(post) <= reach
                                && canAcquire(mob))
                .stream().min(Comparator.comparingDouble(hand::distanceToSqr)).orElse(null);
    }

    static boolean isIntruder(@Nullable LivingEntity target) {
        return target instanceof Enemy && target.getType().is(CREW_ENEMIES);
    }

    boolean canEngage(LivingEntity target) {
        if (hand.isAlliedTo(target)) return false;
        if (target instanceof Enemy)
            return !(target instanceof NeutralMob neutral) || neutral.isAngryAt(hand) || neutral.getTarget() == hand;
        return hand.commander() == null || target instanceof ServerPlayer player
                && angerTicks > 0 && player.getUUID().equals(anger);
    }

    boolean isOrderedTarget(LivingEntity target) {
        return lockedFromAssistance && lockedTarget == target;
    }

    private @Nullable ServerPlayer issuer(LivingEntity target) {
        return hand.commander() != null && isOrderedTarget(target) ? follow.issuer(target) : null;
    }

    private boolean canDefendAtPost(@Nullable LivingEntity target, Vec3 post, boolean canAdvance, boolean canShoot) {
        if (!inCombatRange(target) || !canEngage(target)) return false;
        if (withinMeleeReach(target)) return true;
        if (target instanceof ServerPlayer)
            return NpcCombat.inReachOfPursuit(hand, target, NpcSight.VIEW_RANGE);
        if (!canAdvance) return canShoot && combat.inBowRange(target);
        int leash = isIntruder(target) ? INTRUDER_RADIUS : NpcSight.VIEW_RANGE;
        return hand.distanceToSqr(post) <= leash * leash && target instanceof Mob attacker
                && (attacker.getTarget() == hand || canIntercept(target, post, canShoot))
                && NpcCombat.inReachOfPursuit(hand, target, NpcSight.VIEW_RANGE);
    }

    void prepareTeleport() {
        stopScavenging();
        hand.recovery.stopSeeking();
        hand.jobs.interrupt(hand);
        stopVillageDefense();
        follow.clearAssistance();
    }

    private boolean withinMeleeReach(LivingEntity target) {
        return hand.distanceToSqr(target) <= 4 && NpcCombat.hasMeleeOpening(hand, target);
    }

    private boolean inCombatRange(@Nullable LivingEntity target) {
        return target != null && target.isAlive() && target.level() == hand.level()
                && NpcCombat.inReachOfPursuit(hand, target, 48);
    }

    private boolean squadMate(PathfinderMob other) {
        if (!(other instanceof HandEntity fellow) || fellow.protectedResident() || fellow.getTradingPlayer() != null) return false;
        if (hand.commander() == null) return !hand.protectedResident() && sameVillage(fellow);
        if (!hand.commander().equals(fellow.commander())) return false;
        var band = BandData.get((ServerLevel)hand.level()).owned(hand.commander());
        return band != null && band.hands.containsKey(hand.getUUID()) && band.hands.containsKey(fellow.getUUID());
    }

    private void fight(LivingEntity target, boolean canAdvance) {
        hand.getLookControl().setLookAt(target,30,30);
        hand.setTarget(target);
        if (hand.getTarget() != target) {
            stopVillageDefense();
            return;
        }
        boolean cooperate = canAdvance && !hand.protectedResident() && !hand.isBaby();
        if (cooperate) formation.engaged(target);
        hand.setCombatReady(true);
        if (!hand.rangedStance() && !hand.isUsingItem()) hand.readyMeleeWeapon();
        var level = (ServerLevel)hand.level();
        boolean mayExcavate = hand.commander() == null && !hand.protectedResident();
        if (mayExcavate && canAdvance && combat.finishAscentStep(level, target)) return;
        if (mayExcavate && combat.continueDescent()) return;
        if (mayExcavate && canAdvance && (combat.digUnderTarget(level, target) || combat.digRaisedSupport(level, target))) {
            stopRangedAttack();
            hand.readyMeleeWeapon();
            return;
        }
        if (!withinMeleeReach(target)) {
            if (cooperate && formation.survey(level, target, this::squadMate,
                    other -> other instanceof HandEntity fellow && hand.recovery.canGiveFieldAid(fellow),
                    other -> other instanceof HandEntity fellow && hand.recovery.fieldAid(fellow),
                    other -> other instanceof HandEntity fellow ? hand.recovery.cover(fellow) : null,
                    pos -> !lockedFromAssistance && formationAllowed(pos))) {
                stopRangedAttack();
                combat.stopDig();
                return;
            }
            boolean finishingMeleeSwing = hand.swinging && hand.swingingArm == InteractionHand.MAIN_HAND
                    && HandEntity.isMeleeWeapon(hand.getMainHandItem());
            boolean closingForMelee = canAdvance && !hand.needsWeapon() && combat.shouldCloseForMelee(target);
            if (!finishingMeleeSwing && !closingForMelee && combat.shoot(level, target, issuer(target))) {
                hand.setRangedStance(true);
                combat.stopDig();
                return;
            }
            if (closingForMelee) {
                stopRangedAttack();
                combat.stopDig();
                if (cooperate && approachInFormation(level, target)) return;
                walk(target.blockPosition(), 1.15);
                return;
            }
            stopRangedAttack();
            if (!canAdvance) {
                combat.stopDig();
                hand.getNavigation().stop();
                return;
            }
            if (combat.openBlockingDoor(level, target)) {
                blockedDestinations.remove(target.blockPosition());
                nextPath = 0;
                return;
            }
            var village = VillageRules.home(hand);
            if (!finishingMeleeSwing && combat.takeFiringPosition(level, target, pos -> village == null || village.canRespondFrom(pos))) {
                hand.setRangedStance(true);
                combat.stopDig();
                return;
            }
            if (cooperate && approachInFormation(level, target)) {
                combat.stopDig();
                return;
            }
            if (!mayExcavate) {
                if (target.getY() - hand.getY() >= 1.4) {
                    if (!combat.inBowRange(target) && combat.hasUsableBow() && combat.approachPillar(target, 1.15)) return;
                    hand.getNavigation().stop();
                } else if (!walk(target.blockPosition(), 1.15)) hand.getNavigation().stop();
                return;
            }
            if (combat.diggingFor(target) && combat.dig(level, target)) return;
            if (walk(target.blockPosition(), 1.15)) combat.stopDig();
            else if (combat.descendToward(level, target)) combat.stopDig();
            else if (!combat.climbTo(level, target, pos -> canClearCover(target, pos))
                    && !combat.dig(level, target)) combat.approachPillar(target, 1.15);
            return;
        }
        stopRangedAttack();
        combat.stopDig();
        hand.getNavigation().stop();
        strike(target);
    }

    private boolean formationAllowed(BlockPos pos) {
        var village = VillageRules.home(hand);
        return village == null || village.canRespondFrom(pos);
    }

    private boolean approachInFormation(ServerLevel level, LivingEntity target) {
        return formation.approach(level, target, this::formationAllowed);
    }

    private void strike(LivingEntity target) {
        if (hand.tickCount - lastAttack < 20 || hand.swinging) return;
        hand.readyMeleeWeapon();
        hand.swing(InteractionHand.MAIN_HAND);
        combat.strike(target, issuer(target));
        lastAttack = hand.tickCount;
    }

    void defendVillage(LivingEntity target) {
        if (NpcCombat.inReachOfPursuit(hand, target, 32)) {
            fight(target, true);
            return;
        }
        stopRangedAttack();
        hand.setCombatReady(true);
        var direction = target.position().subtract(hand.position());
        if (NpcCombat.isRaised(hand, target)) direction = direction.multiply(1, 0, 1);
        var toward = direction.normalize().scale(24);
        walk(BlockPos.containing(hand.position().add(toward)), 1.15);
        hand.setTarget(target);
    }

    void stopVillageDefense() {
        clearCombat();
        hand.getNavigation().stop();
        usePathDoors();
        nextPath = 0;
    }

    boolean shouldRetreat(LivingEntity danger, boolean alreadyRetreating) {
        if (hand.commander() != null) return false;
        if (hand.isBaby()) return true;
        if (hand.profession() == Profession.WARDEN) return false;
        return combat.shouldRetreat(danger, alreadyRetreating,
                ally -> ally instanceof HandEntity fellow && sameVillage(fellow) && fellow.getTradingPlayer() == null,
                other -> other instanceof Enemy && canEngage(other) && threatensVillage(other));
    }

    void flee(LivingEntity danger) {
        stopRangedAttack();
        hand.setCombatReady(true);
        if (!hand.getNavigation().isDone() && destination != null) {
            if (safer(Vec3.atBottomCenterOf(destination), danger)) return;
            hand.getNavigation().stop();
        }
        if (hand.tickCount < nextPath) {
            fightWhenCornered(danger);
            return;
        }
        nextPath = hand.tickCount + 12;
        if (hand.commander() == null && !hand.protectedResident()) {
            var village = VillageRules.home(hand);
            var cover = formation.behindAlly((ServerLevel)hand.level(), danger, this::squadMate,
                    pos -> village != null && village.canRespondFrom(pos));
            if (cover != null && escapeTo(cover, danger)) return;
        }
        BlockPos home = local(hand.getBrain().getMemory(MemoryModuleType.HOME).orElse(null));
        boolean night = hand.level().isNight();
        if (night && escapeTo(home, danger)) return;
        var golem = hand.level().getEntitiesOfClass(IronGolem.class, hand.getBoundingBox().inflate(12),
                        mob -> mob.isAlive() && mob.getTarget() != hand && safer(mob.position(), danger))
                .stream().min(Comparator.comparingDouble(hand::distanceToSqr)).orElse(null);
        if (golem != null && escapeTo(golem.blockPosition(), danger)) return;
        if (!night && escapeTo(home, danger)) return;
        BlockPos fallback = null;
        for (int i = 0; i < 3; i++) {
            Vec3 away = DefaultRandomPos.getPosAway(hand, 8, 3, danger.position());
            if (away == null || !safer(away, danger)) continue;
            BlockPos pos = BlockPos.containing(away);
            if (fallback == null) fallback = pos;
            var cover = hand.level().clip(new ClipContext(danger.getEyePosition(), away.add(0, hand.getEyeHeight(), 0),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, hand));
            if (cover.getType() == HitResult.Type.BLOCK && escapeTo(pos, danger)) return;
        }
        if (escapeTo(fallback, danger)) return;
        // Random positions can all fall outside a narrow strip of walkable ground.
        // Try a short path away from the threat before treating the hand as trapped.
        var origin = hand.blockPosition();
        var away = hand.position().subtract(danger.position());
        int dx = Math.abs(away.x) >= Math.abs(away.z) ? (int)Math.signum(away.x) : 0;
        int dz = dx == 0 ? (int)Math.signum(away.z) : 0;
        for (int distance = 3; distance >= 2; distance--) {
            if (escapeTo(origin.offset(dx * distance, 0, dz * distance), danger)) return;
        }
        fightWhenCornered(danger);
    }

    private boolean escapeTo(BlockPos pos, LivingEntity danger) {
        if (pos == null || !hand.level().hasChunkAt(pos) || !safer(Vec3.atBottomCenterOf(pos), danger)) return false;
        var navigation = hand.getNavigation();
        var path = navigation.createPath(pos, 0);
        if (path == null || !path.canReach()) return false;
        double minimumDistance = Math.max(0, hand.distanceTo(danger) - 1.25);
        for (int i = 0; i < Math.min(4, path.getNodeCount()); i++) {
            var node = path.getNode(i);
            if (danger.distanceToSqr(node.x + 0.5, node.y, node.z + 0.5) < minimumDistance * minimumDistance) return false;
        }
        if (!navigation.moveTo(path, 1.25)) return false;
        destination = pos;
        directedPath = navigation.getPath();
        return true;
    }

    private void fightWhenCornered(LivingEntity danger) {
        if (!hand.isBaby() && hand.distanceToSqr(danger) <= 4 && hand.hasLineOfSight(danger)) {
            hand.getLookControl().setLookAt(danger, 30, 30);
            strike(danger);
        }
    }

    private boolean safer(Vec3 candidate, LivingEntity danger) {
        return candidate.distanceToSqr(danger.position()) > hand.distanceToSqr(danger) + 9;
    }

    private void roam(BlockPos center,int radius,double speed) {
        if (!hand.getNavigation().isDone()) return;
        var rng=hand.getRandom(); walk(center.offset(rng.nextInt(2*radius+1)-radius,0,rng.nextInt(2*radius+1)-radius),speed);
    }

    private void approach(BlockPos pos,int radius,double speed) {
        if(pos==null) {roam(hand.blockPosition(),6,0.65); return;}
        if(hand.blockPosition().closerThan(pos,radius+0.5)) hand.getNavigation().stop();
        else walk(pos,speed);
    }

    void resumeAfterEscape() {
        // A route rejected from the pit floor may now be reachable. Keep the order and cargo.
        blockedDestinations.clear(); errands.clear();
        destination = null;
        directedPath = null;
        nextDecision = nextPath = 0;
        hand.jobs.resumeAfterEscape();
    }

    boolean walk(BlockPos pos,double speed) {
        return walk(pos, speed, false, null);
    }

    boolean walkToStorage(BlockPos pos, double speed) {
        return walk(pos, speed, true, null);
    }

    boolean walkToMarket(BlockPos bench, BlockPos market) {
        return walk(bench, 1.0, true, market);
    }

    boolean routeDeferred(BlockPos pos) {
        return hand.tickCount < blockedDestinations.getOrDefault(pos, 0)
                || hand.level() instanceof ServerLevel level && errands.deferred(level,hand,pos);
    }

    private boolean walk(BlockPos pos, double speed, boolean storage, @Nullable BlockPos other) {
        if (pos == null || !hand.blockPosition().closerThan(pos, 48.01) || !hand.level().hasChunkAt(pos)) return false;
        var navigation = hand.getNavigation();
        if (storage && hand.level() instanceof ServerLevel level && !routeDeferred(pos)
                && errands.repath(level,hand,pos,pos.equals(destination) ? directedPath : null)) nextPath=hand.tickCount;
        if (!navigation.isDone() && navigation.getPath() == directedPath && pos.equals(destination)) return true;
        if (hand.tickCount < nextPath || routeDeferred(pos)) return false;
        // A newly spawned follower or a worker mid-hop cannot start a ground
        // path yet. Retry on landing instead of blacklisting its destination.
        if (navigation instanceof NpcGroundNavigation ground && !ground.readyForWorkPath()) return false;
        Path path=storage ? errands.alternate((ServerLevel) hand.level(),hand,pos,other) : null;
        if (!storage && hand.getTarget() == null && navigation instanceof NpcGroundNavigation ground)
            path = ground.returnPath(java.util.Set.of(pos));
        if (path==null) path = other != null ? NpcStoragePath.approach((ServerLevel) hand.level(), hand, pos, other)
                : storage ? HandStorage.approach((ServerLevel) hand.level(), hand, pos) : navigation.createPath(pos, 1);
        if (path == null || !path.canReach() || !navigation.moveTo(path, speed)) {
            if (storage) errands.failed((ServerLevel) hand.level(),hand,pos);
            else {
                if (blockedDestinations.size() >= 8) blockedDestinations.remove(blockedDestinations.keySet().iterator().next());
                blockedDestinations.put(pos.immutable(), hand.tickCount + 100);
            }
            nextPath = hand.tickCount + 2;
            return false;
        }
        blockedDestinations.remove(pos);
        destination = pos.immutable();
        directedPath = navigation.getPath();
        nextPath = hand.tickCount + 10;
        return true;
    }

    private BlockPos local(GlobalPos pos) {
        return pos!=null && pos.dimension().equals(hand.level().dimension()) && hand.level().hasChunkAt(pos.pos()) ? pos.pos() : null;
    }

    private BlockPos closestMark(Band band,ChestMode mode) {
        return band.marks.entrySet().stream().filter(e->e.getValue()==mode).map(e->local(e.getKey()))
                .filter(java.util.Objects::nonNull).min(Comparator.comparingDouble(hand.blockPosition()::distSqr)).orElse(null);
    }

    void updateOrder(Order current) {
        if(current!=order){
            if (order == Order.WORK && !hand.level().isClientSide) HandTerrain.pause(hand, true);
            order=current; stay=current==Order.STAY?hand.blockPosition():null;
            chaseOrigin = null;
            if (current != Order.FOLLOW) stopAssisting();
            blockedDestinations.clear(); errands.clear();
            hand.getNavigation().stop(); nextDecision=nextPath=0;
        }
    }

    void assist(Band band, ServerPlayer player, LivingEntity target) {
        if (follow.offer(band, player, target)) nextDecision = 0;
    }

    void stopAssisting() {
        follow.clearAssistance();
        if (lockedFromAssistance) {
            lockOn(null);
            stopRangedAttack();
            combat.stopDig();
            combat.clearMovement();
            finishFormation();
            hand.setCombatReady(false);
            hand.setTarget(null);
            hand.getNavigation().stop();
            nextPath = 0;
        }
        nextDecision = 0;
    }

    private void stopRangedAttack() {
        combat.stopBow();
        hand.setRangedStance(false);
    }

    private void finishFormation() {
        formation.finish(this::squadMate, true, hand.valuables, hand.provisions, hand.getInventory());
    }

    private void clearCombat() {
        finishFormation();
        stopRangedAttack();
        combat.stopDig();
        combat.clearMovement();
        hand.setCombatReady(false);
        threat = null;
        defenseTicks = 0;
        chaseOrigin = null;
        lockOn(null);
        hand.setTarget(null);
    }

    private void clearWardAlert() {
        anger = null;
        angerOrigin = null;
        angerTicks = 0;
    }

    void reset() {
        clearCombat();
        clearWardAlert();
        follow.clearAssistance();
        order = null;
        stay = null;
        destination = null;
        directedPath = null;
        blockedDestinations.clear(); errands.clear();
        hand.getNavigation().stop();
        nextDecision = nextPath = 0;
    }
    void save(CompoundTag t){
        if(anger!=null)t.putUUID("angerTarget",anger);t.putInt("angerTicks",angerTicks);
        if (angerOrigin != null) {
            t.putLong("angerOrigin", angerOrigin.pos().asLong());
            t.putString("angerDimension", angerOrigin.dimension().location().toString());
            t.putLong("angerDeathCount", angerDeathCount);
        }
        if(stay!=null)t.putLong("stayPos",stay.asLong()); if(order!=null)t.putString("effectiveOrder",order.name());
    }
    void load(CompoundTag t){
        anger=t.hasUUID("angerTarget")?t.getUUID("angerTarget"):null; angerTicks=Math.max(0,t.getInt("angerTicks"));
        var dimension = ResourceLocation.tryParse(t.getString("angerDimension"));
        angerOrigin = dimension == null || !t.contains("angerOrigin") ? null
                : GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dimension), BlockPos.of(t.getLong("angerOrigin")));
        angerDeathCount = t.getLong("angerDeathCount");
        stay=t.contains("stayPos")?BlockPos.of(t.getLong("stayPos")):null;
        try{order=Order.valueOf(t.getString("effectiveOrder"));}catch(IllegalArgumentException ignored){order=null;}
    }
}
