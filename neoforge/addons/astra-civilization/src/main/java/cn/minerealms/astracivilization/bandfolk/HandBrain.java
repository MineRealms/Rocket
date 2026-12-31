package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcSight;
import java.util.Comparator;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.InteractWithDoor;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import cn.minerealms.astracivilization.bandfolk.BandData.*;

final class HandBrain {
    private static final TagKey<EntityType<?>> CREW_ENEMIES = TagKey.create(Registries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath(Bandfolk.ID, "crew_enemies"));
    private static final TagKey<EntityType<?>> STEALTHY_THIEVES = TagKey.create(Registries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath(Bandfolk.ID, "stealthy_thieves"));
    private static final int SIGHT_GRACE_TICKS = 40;
    private final HandEntity hand;
    private final HandFollow follow;
    private final BehaviorControl<LivingEntity> doors = InteractWithDoor.create();
    private UUID anger, threat;
    private int angerTicks, defenseTicks, pathFailures;
    private long nextDecision, nextPath, lastAttack;
    private long nextLootScan, lootDeadline, nextShelterSearch, nextVillageDuty;
    private BlockPos destination, stay;
    private ItemEntity supply;
    private LivingEntity lockedTarget, lastLostTarget;
    private boolean lockedFromAssistance;
    private int lastSeen;
    private Order order;
    HandBrain(HandEntity hand) {
        this.hand = hand;
        this.follow = new HandFollow(hand);
    }

    boolean congested(BlockPos pos) {
        return routeDeferred(pos) && pathFailures >= 5;
    }

    void arrived(BlockPos pos) {
        if (pos != null && pos.equals(destination)) {
            destination = null;
            pathFailures = 0;
        }
    }

    void prepareTeleport() {
        stopScavenging();
        hand.recovery.stopSeeking();
        hand.jobs.interrupt(hand);
        stopVillageDefense();
        follow.clearAssistance();
    }

    boolean armFromGround(boolean canLeave) {
        return hand.needsWeapon() && scavenge();
    }

    boolean isWorkingHauler() {
        return hand.commander() != null && hand.profession() == Profession.HAULER && order == Order.WORK;
    }

    boolean scavenge() {
        if (supply != null) {
            if (hand.tickCount < lootDeadline && hand.canGather(supply) && hand.distanceToSqr(supply) <= 36
                    && !hand.getNavigation().isDone()) {
                hand.getLookControl().setLookAt(supply, 30, 30);
                return true;
            }
            stopScavenging();
        }
        if (hand.tickCount < nextLootScan) return false;
        nextLootScan = hand.tickCount + 20 + hand.getRandom().nextInt(12);
        if (!EventHooks.canEntityGrief(hand.level(), hand)) return false;
        var nearby = hand.level().getEntitiesOfClass(ItemEntity.class, hand.getBoundingBox().inflate(6, 2, 6), item -> {
            var stack = item.getItem();
            return hand.distanceToSqr(item) <= 36
                    && HandEntity.isCollectible(stack)
                    && hand.hasLineOfSight(item) && hand.canGather(item);
        }).stream().min(Comparator.comparing((ItemEntity item) -> !HandEntity.isCombatGear(item.getItem()))
                .thenComparingDouble(hand::distanceToSqr)).orElse(null);
        if (nearby == null) return false;
        var path = hand.getNavigation().createPath(nearby.blockPosition(), 0);
        if (path == null || !path.canReach() || !hand.getNavigation().moveTo(path, 0.9)) return false;
        supply = nearby;
        lootDeadline = hand.tickCount + 65;
        return true;
    }

    void stopScavenging() {
        if (supply == null) return;
        supply = null;
        hand.getNavigation().stop();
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
            var destination = LandRandomPos.getPos(hand, 8, 3, pos -> village.contains(pos) && level.hasChunkAt(pos)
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
        if (anger != null) {
            var player = level.getPlayerByUUID(anger);
            if (--angerTicks <= 0 || !outsider(player,band)) anger = null;
        }
        if (defenseTicks > 0) defenseTicks--;
        if (hand.tickCount < nextDecision) return;
        nextDecision=hand.tickCount + (long)BandConfig.get().brainInterval * (hand.loyalty()<20 ? 2 : 1);
        updateOrder(band.effectiveOrder(hand.getUUID()));
        var leader = follow.leader(level, band);
        if (leader != null) {
            var landing = follow.catchUpPosition(level, leader);
            if (landing != null) {
                stopScavenging();
                hand.recovery.stopSeeking();
                hand.jobs.interrupt(hand);
                stopVillageDefense();
                follow.clearAssistance();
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
        boolean selectedAssistance = false;
        boolean canFollowOrder = inCombatRange(assisted) && canAcquire(assisted);
        if (!canFollowOrder && inCombatRange(assisted)) {
            hand.getLookControl().setLookAt(assisted, 30, 30);
            if (!hand.isSleeping() && !assisted.getType().is(STEALTHY_THIEVES) && hand.hasLineOfSight(assisted)) {
                hand.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, assisted.getEyePosition());
                canFollowOrder = canAcquire(assisted);
            }
        }
        if (opponent == null || (lockedFromAssistance && opponent != assisted)
                || !lockedFromAssistance && (canFollowOrder || !withinMeleeReach(opponent))) {
            lockedFromAssistance = false;
            var current = hand.getTarget();
            if (canFollowOrder) {
                opponent = assisted;
                selectedAssistance = true;
            } else if (defenseTicks > 0 && canDefendAgainst(danger)) opponent = danger;
            else if (canDefendAgainst(current)) opponent = current;
            else opponent = nearbyMonster(true, band, 2);
        }
        lockOn(opponent);
        lockedFromAssistance |= selectedAssistance;
        if (opponent != null) {
            stopScavenging();
            hand.recovery.stopSeeking();
            hand.recovery.combatSupplies(level, band, true);
            hand.jobs.interrupt(hand); fight(opponent); return;
        }
        if (hand.getTarget() != null) stopVillageDefense();
        if (hand.recovery.seek(level, band, order == Order.WORK || order == Order.PATROL)) {
            hand.jobs.interrupt(hand);
            return;
        }
        if (hand.hunger() >= 80 && (order == Order.WORK || order == Order.PATROL)) {
            hand.jobs.interrupt(hand);
            roam(hand.blockPosition(), 5, 0.55);
            return;
        }
        if (order != Order.WORK) hand.jobs.interruptWork(hand);
        boolean canLeaveForSupplies = (order == Order.WORK || order == Order.PATROL)
                && (guard || !level.isNight() || !level.canSeeSky(hand.blockPosition()));
        if (hand.getTradingPlayer() == null && (canLeaveForSupplies && scavenge()
                || hand.jobs.storeSupplies(level, hand, band, canLeaveForSupplies))) return;
        stopScavenging();
        if (order==Order.STAY) { approach(stay,1,0.8); return; }
        if (order == Order.FOLLOW) {
            if (leader != null && hand.distanceToSqr(leader) > HandFollow.STOP_DISTANCE_SQUARED)
                walk(leader.blockPosition(), HandFollow.WALK_SPEED);
            else hand.getNavigation().stop();
            return;
        }
        if (order==Order.PATROL) {
            var center=local(band.strongbox);
            if (center!=null) roam(center, Math.min(48,BandConfig.get().patrolRadius),0.75);
            else roam(hand.blockPosition(),8,0.65);
            return;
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
        if (order == Order.WORK && HandTerrain.work(level, hand, band)) {
            hand.jobs.interrupt(hand);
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
            defenseTicks = 100;
            nextDecision = 0;
        }
    }

    boolean markAngry(Player player,int duration) {
        if (hand.commander()==null || hand.profession()!=Profession.WARDEN) return false;
        var band=BandData.get((ServerLevel)hand.level()).owned(hand.commander());
        if (band==null || !outsider(player,band)) return false;
        return rememberAnger(player, duration);
    }

    boolean markAngry(Player player, int duration, GlobalPos ignored) { return markAngry(player, duration); }

    private boolean rememberAnger(Player player, int duration) {
        boolean changed=!player.getUUID().equals(anger);
        anger=player.getUUID(); angerTicks=Math.max(duration,changed?0:angerTicks); nextDecision=0;
        return changed;
    }

    private static boolean outsider(Player p,Band band) {
        return p != null && p.level() instanceof ServerLevel level && p.isAlive() && !p.isSpectator()
                && (!p.isCreative() || !BandConfig.get().wardCreative) && !BandfolkApi.isAlly(level, band, p.getUUID());
    }

    LivingEntity nearbyMonster(boolean allHostiles, @Nullable Band band) {
        return nearbyMonster(allHostiles, band, 12);
    }

    LivingEntity nearbyMonster() { return nearbyMonster(true, null, 12); }
    LivingEntity villageSupport() { return null; }

    private LivingEntity nearbyMonster(boolean allHostiles, @Nullable Band band, int radius) {
        return hand.level().getEntitiesOfClass(Mob.class,hand.getBoundingBox().inflate(radius),
                m -> m instanceof Enemy && (allHostiles || m.getTarget() == hand || targetsCrewMember(m, band)
                        || m instanceof RebelEntity || m.getType().is(CREW_ENEMIES) || isZombie(m))
                        && canEngage(m) && m.isAlive() && hand.distanceToSqr(m) <= radius * radius)
                .stream().sorted(Comparator.comparing((Mob mob) -> mob.getTarget() != hand)
                        .thenComparing(mob -> !targetsCrewMember(mob, band))
                        .thenComparingDouble(hand::distanceToSqr))
                .filter(mob -> radius > 2 ? canAcquire(mob) : hand.hasLineOfSight(mob)).findFirst().orElse(null);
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
        if (hiddenTicks < SIGHT_GRACE_TICKS || hiddenTicks < SIGHT_GRACE_TICKS * 2 && closedDoorBetween(target))
            return target;
        lastLostTarget = target;
        lockOn(null);
        return null;
    }

    boolean canAcquire(LivingEntity target) {
        if (target.getType().is(STEALTHY_THIEVES)) return NpcSight.spotsThief(hand, target);
        if (!NpcSight.isFacing(hand, target.getEyePosition())) return false;
        if (hand.hasLineOfSight(target)) return true;
        return target != lastLostTarget && closedDoorBetween(target);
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
        return hand.level().getEntitiesOfClass(Mob.class, hand.getBoundingBox().inflate(6),
                        mob -> mob instanceof Enemy && mob.isAlive() && mob.getTarget() == hand
                                && hand.distanceToSqr(mob) <= 36 && canAcquire(mob))
                .stream().min(Comparator.comparingDouble(hand::distanceToSqr)).orElse(null);
    }

    private static boolean isZombie(LivingEntity mob) { return mob instanceof Zombie && !(mob instanceof ZombifiedPiglin); }

    boolean canEngage(LivingEntity target) {
        return hand.commander() == null || target instanceof Enemy && !hand.isAlliedTo(target)
                && (!(target instanceof NeutralMob neutral) || neutral.isAngryAt(hand));
    }

    boolean isOrderedTarget(LivingEntity target) {
        return lockedFromAssistance && lockedTarget == target;
    }

    private boolean canDefendAgainst(@Nullable LivingEntity target) {
        return inCombatRange(target) && canEngage(target) && withinMeleeReach(target);
    }

    private boolean withinMeleeReach(LivingEntity target) {
        return hand.distanceToSqr(target) <= 4 && hand.hasLineOfSight(target);
    }

    private boolean inCombatRange(@Nullable LivingEntity target) {
        return target != null && target.isAlive() && target.level() == hand.level()
                && hand.distanceToSqr(target) <= 48 * 48;
    }

    private void fight(LivingEntity target) {
        hand.getLookControl().setLookAt(target,30,30);
        if (!withinMeleeReach(target)) {
            hand.setTarget(target);
            walk(target.blockPosition(), 1.15);
            return;
        }
        hand.setTarget(target);
        hand.getNavigation().stop();
        strike(target);
    }

    private void strike(LivingEntity target) {
        if (hand.tickCount - lastAttack < 20) return;
        hand.swing(InteractionHand.MAIN_HAND);
        hand.doHurtTarget(target);
        lastAttack = hand.tickCount;
    }

    void defendVillage(LivingEntity target) {
        if (hand.distanceToSqr(target) <= 32 * 32) {
            fight(target);
            return;
        }
        var toward = target.position().subtract(hand.position()).normalize().scale(24);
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
        if (hand.getHealth() <= hand.getMaxHealth() * (alreadyRetreating ? 0.6 : 0.35)) return true;
        float damage = danger.getAttribute(Attributes.ATTACK_DAMAGE) == null ? 0
                : CombatRules.getDamageAfterAbsorb(hand, (float)danger.getAttributeValue(Attributes.ATTACK_DAMAGE), danger.damageSources().mobAttack(danger),
                        hand.getArmorValue(), (float)hand.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
        return damage >= hand.getHealth()
                || hand.getMainHandItem().isEmpty() && damage * 3 >= hand.getHealth()
                        && danger.getHealth() > hand.getHealth()
                || hand.level().getEntitiesOfClass(Mob.class, hand.getBoundingBox().inflate(6),
                        mob -> mob != danger && mob.isAlive() && mob instanceof Enemy && mob.getTarget() == hand).size() >= 2;
    }

    void flee(LivingEntity danger) {
        if (!hand.getNavigation().isDone() && destination != null) {
            if (safer(Vec3.atBottomCenterOf(destination), danger)) return;
            hand.getNavigation().stop();
        }
        if (hand.tickCount < nextPath) {
            fightWhenCornered(danger);
            return;
        }
        nextPath = hand.tickCount + 12;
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
        if (!escapeTo(fallback, danger)) fightWhenCornered(danger);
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

    boolean walk(BlockPos pos,double speed) {
        if(pos==null || !hand.blockPosition().closerThan(pos,48.01) || !hand.level().hasChunkAt(pos)) return false;
        if (!hand.getNavigation().isDone() && pos.equals(destination)) return true;
        if (hand.tickCount<nextPath) return false;
        var path=hand.getNavigation().createPath(pos,1);
        nextPath=hand.tickCount+10;
        if (path==null || !path.canReach() || !hand.getNavigation().moveTo(path,speed)) {
            if (++pathFailures>=5) {pathFailures=0; nextPath=hand.tickCount+200; hand.getNavigation().stop();}
            return false;
        }
        destination=pos.immutable(); pathFailures=0; return true;
    }

    boolean walkToStorage(BlockPos pos, double speed) {
        return walk(pos, speed);
    }

    boolean routeDeferred(BlockPos pos) {
        return pos != null && pos.equals(destination) && hand.tickCount < nextPath;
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
            order=current; stay=current==Order.STAY?hand.blockPosition():null;
            if (current != Order.FOLLOW) stopAssisting();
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
            hand.setTarget(null);
            hand.getNavigation().stop();
            nextPath = 0;
        }
        nextDecision = 0;
    }

    private void clearCombat() {
        anger = threat = null;
        angerTicks = defenseTicks = 0;
        lockOn(null);
        hand.setTarget(null);
    }

    void reset(){clearCombat(); follow.clearAssistance(); order=null; stay=null; hand.getNavigation().stop(); nextDecision=nextPath=0;}
    void save(CompoundTag t){
        if(anger!=null)t.putUUID("angerTarget",anger);t.putInt("angerTicks",angerTicks);
        if(stay!=null)t.putLong("stayPos",stay.asLong()); if(order!=null)t.putString("effectiveOrder",order.name());
    }
    void load(CompoundTag t){
        anger=t.hasUUID("angerTarget")?t.getUUID("angerTarget"):null; angerTicks=Math.max(0,t.getInt("angerTicks"));
        stay=t.contains("stayPos")?BlockPos.of(t.getLong("stayPos")):null;
        try{order=Order.valueOf(t.getString("effectiveOrder"));}catch(IllegalArgumentException ignored){order=null;}
    }
}
