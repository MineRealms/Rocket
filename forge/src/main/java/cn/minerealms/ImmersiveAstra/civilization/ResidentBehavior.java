package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.storage.NpcLifeMap;
import cn.minerealms.ImmersiveAstra.storage.NpcSupplyLesson;
import cn.minerealms.ImmersiveAstra.storage.NpcErrand;
import cn.minerealms.ImmersiveAstra.storage.NpcPassage;
import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.diplomacy.Envoys;
import cn.minerealms.ImmersiveAstra.frontier.raid.StarRaider;
import cn.minerealms.ImmersiveAstra.storage.NpcAid;
import cn.minerealms.ImmersiveAstra.environment.Habitats;
import cn.minerealms.ImmersiveAstra.storage.NpcFarm;
import cn.minerealms.ImmersiveAstra.storage.ResidentMind;
import cn.minerealms.ImmersiveAstra.storage.NpcSocial;
import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeGuard;
import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeMerchant;
import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeLaw;
import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeSecurity;
import cn.minerealms.ImmersiveAstra.storage.NpcCombat;
import cn.minerealms.ImmersiveAstra.storage.NpcFormation;
import cn.minerealms.ImmersiveAstra.storage.NpcEmergency;
import cn.minerealms.ImmersiveAstra.storage.NpcGroundNavigation;
import cn.minerealms.ImmersiveAstra.storage.NpcRescue;
import cn.minerealms.ImmersiveAstra.storage.NpcSight;
import cn.minerealms.ImmersiveAstra.storage.NpcLoadout;
import cn.minerealms.ImmersiveAstra.storage.NpcLoot;
import cn.minerealms.ImmersiveAstra.storage.NpcMedicine;
import cn.minerealms.ImmersiveAstra.storage.NpcStorageLids;
import cn.minerealms.ImmersiveAstra.storage.NpcStoragePath;
import cn.minerealms.ImmersiveAstra.storage.NpcSpatial;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = IA.MODID)
public final class ResidentBehavior {
    public static void exposeResidentsToThieves(net.minecraftforge.fml.event.lifecycle.InterModEnqueueEvent event) {
        net.minecraftforge.fml.InterModComms.sendTo("astrathief", "civilian_detection",
                () -> (Predicate<LivingEntity>) entity -> entity instanceof Resident);
        net.minecraftforge.fml.InterModComms.sendTo("astrathief", "exchange_protection",
                () -> (java.util.function.BiPredicate<ServerLevel, BlockPos>) ExchangeLaw::protectedBlock);
    }

    public interface Resident {
        @Nullable ResidentBehavior residentBehavior();
        default int territoryLeaderPriority() { return 0; }
        default boolean onPersonalErrand() { return false; }
        @Nullable default Species leadershipSpecies() {
            var behavior = residentBehavior();
            if (behavior == null || behavior.role == Role.MACHINE || behavior.role == Role.GUARD) return null;
            return behavior.community.species;
        }
        default boolean standsGround() { return false; }
        default boolean recognizesEnemy(LivingEntity other) { return false; }
        default boolean mayPursueInTerritory(LivingEntity target) { return true; }
    }

    public enum Species { LUNAR_VILLAGER, MARTIAN, MERCURY_CLERK, PROXIMA_CANOPY, PROXIMA_ANT, PROXIMA_FUNGI, VENUSIAN, EUROPA_MEDUSAN }

    public enum Community {
        LUNAR(Species.LUNAR_VILLAGER), MARTIAN(Species.MARTIAN), MERCURY(Species.MERCURY_CLERK),
        PROXIMA(Species.PROXIMA_CANOPY), PROXIMA_FUNGI(Species.PROXIMA_FUNGI), VENUS(Species.VENUSIAN),
        VENUS_CHOIR(Species.VENUSIAN), EUROPA(Species.EUROPA_MEDUSAN);

        final Species species;

        Community(Species species) { this.species = species; }
    }
    public enum Role { CIVILIAN, CLERK, GUARD, MACHINE, CASTER, TERRITORY_ONLY }

    private static final int MACHINE_DEFENSE_RANGE = 8;
    private static final double INTERACTION = 2.75;
    private static final String SUPPLIES = "AstraResidentItems";
    private final PathfinderMob mob;
    private final Community community;
    private final Role role;
    private final BooleanSupplier active;
    private final NpcAid<PathfinderMob> aid;
    private final NpcCombat combat;
    private final NpcFormation formation;
    private final NpcEmergency emergency;
    private final NpcRescue rescue;
    private SimpleContainer supplies;
    private int useAgain, recoveredAfter, lastInjury;
    private final ResidentMind learning;
    private AlienTerritory.Claim claim;
    private AlienSettlementLaw.District district;
    private long nextClaim;
    private BlockPos claimCenter;
    private boolean busy;
    private AlienFarming farming;

    public ResidentBehavior(PathfinderMob mob, Community community, Role role) {
        this(mob, community, role, () -> true);
    }

    public ResidentBehavior(PathfinderMob mob, Community community, Role role, BooleanSupplier active) {
        this.mob = mob;
        this.community = community;
        this.role = role;
        this.active = active;
        learning = new ResidentMind(mob);
        learning.social.membership(this::civilId, community!=Community.PROXIMA_FUNGI
                && community!=Community.VENUS_CHOIR && role!=Role.GUARD && role!=Role.MACHINE);
        learning.social.culture(this::civilCulture,role.name());
        learning.social.market(visitor -> {
            var other=of(visitor);
            if (other==null || !active() || !other.active() || !available(visitor,other)
                    || !civilian() || !other.civilian()) return null;
            return other.learning.social;
        });
        learning.social.life.supplies(this::inventory, !biological());
        learning.social.life.duty(role == Role.GUARD || role == Role.MACHINE);
        aid = new NpcAid<>(mob, PathfinderMob.class, other -> of(other).aid);
        combat = new NpcCombat(mob, () -> List.of(inventory()), this::mayClearObstruction);
        formation = new NpcFormation(mob);
        if (role == Role.CIVILIAN && mob.getNavigation() instanceof NpcGroundNavigation ground) ground.errandGrounds(this::local);
        emergency = new NpcEmergency(mob, () -> List.of(inventory())).woodworking(
                worker -> worker == mob ? inventory() : belongsToMyGroup(worker) ? of(worker).inventory() : null,
                (level, pos) -> storage(level, pos, true), this::canDoCivilianWork).learn(new ResidentMind(mob));
        rescue = new NpcRescue(mob, () -> List.of(inventory()), () -> true, pos -> {
            var level = (ServerLevel) mob.level();
            return AlienTerritory.permitsRescue(level, district(level), pos);
        });
    }

    // Reuse known boundaries only. Do not ask structure management to load a district for a chat.
    private String civilId() {
        if (!active()) return "";
        var pos=claim!=null && claim.structure()!=null ? claim.min()
                : mob.hasRestriction() ? mob.getRestrictCenter() : null;
        if (pos==null) return "";
        return civilCulture()+"/"+pos.asLong();
    }

    private String civilCulture() {
        return community==Community.PROXIMA && mob instanceof Resident resident && resident.leadershipSpecies()==Species.PROXIMA_ANT
                ? "PROXIMA_ANT" : community.name();
    }

    public void install(GoalSelector goals, int carePriority) {
        goals.addGoal(-2, new AvoidBlast());
        goals.addGoal(-1, new EmergencyResponse(true));
        goals.addGoal(0, new TerritoryDefense());
        // The server-side coordinator owns navigation only for a short, renewable emergency shift.
        goals.addGoal(0, new Goal() {
            { setFlags(EnumSet.of(Flag.MOVE)); }
            @Override public boolean canUse() {
                return mob.getPersistentData().contains("BandfolkResponse") && mob.getTarget()==null
                        && mob.getPersistentData().getCompound("BandfolkResponse").getLong("Until")>mob.level().getGameTime();
            }
        });
        if (role == Role.CASTER || role == Role.GUARD || role == Role.TERRITORY_ONLY)
            goals.addGoal(0, new RaisedTargetDefense());
        goals.addGoal(1, new Defend(!hasGeneralDefense()));
        goals.addGoal(1, new TerrainRecovery());
        farming = new AlienFarming(mob, this);
        goals.addGoal(3, farming);
        if (role == Role.CIVILIAN || role == Role.TERRITORY_ONLY)
            goals.addGoal(9, learning.social.life.stroll(() -> active() && !mob.isBaby() && mob.hasRestriction()
                    && available(mob, this) && !needsCare() && !ResidentRest.night(mob.level())));
        if (role == Role.TERRITORY_ONLY) {
            goals.addGoal(1, new EmergencyResponse(false));
            return;
        }
        if (mob.getNavigation() instanceof GroundPathNavigation ground) {
            ground.setCanOpenDoors(true);
            goals.addGoal(2, new OpenDoorGoal(mob, true));
        }
        goals.addGoal(1, new EmergencyResponse(false));
        if (role == Role.CIVILIAN) goals.addGoal(2, new ResidentRest(mob,
                () -> active() && mob.getTarget() == null && !trading() && ResidentRest.night(mob.level()),
                this::claimBed));
        goals.addGoal(carePriority, new SuppliesRun());
    }

    private boolean respondingToPatrol(Mob other) {
        return other instanceof StarRaider raider
                && raider.onIndustrialPatrol() && raider.getTarget() instanceof ServerPlayer victim
                && mob.isWithinRestriction(victim.blockPosition()) && legalTarget(raider)
                && mob.hasLineOfSight(raider);
    }

    public boolean industrialWitness(ServerLevel level, BlockPos source) {
        var territory = claim(level);
        return active() && territory != null && territory.contains(mob.blockPosition())
                && NpcSight.isFacing(mob, source.getCenter());
    }

    /** Civilian affiliation is stable even when a resident retaliates or is defending a settlement. */
    public boolean civilian() {
        return role != Role.MACHINE && role != Role.GUARD && community != Community.PROXIMA_FUNGI
                && community != Community.VENUS_CHOIR;
    }

    boolean availableForFarming() { return active() && !trading(); }

    boolean canBecomeCultivator() { return canDoCivilianWork(); }

    private boolean canDoCivilianWork() {
        var key = ForgeRegistries.ENTITY_TYPES.getKey(mob.getType());
        if (key == null || key.getPath().equals("interstellar_banker")) return false;
        return role == Role.CIVILIAN || role == Role.CLERK || role == Role.TERRITORY_ONLY
                || key.getPath().equals("proxima_fungal_guard");
    }

    @Nullable static ResidentBehavior of(PathfinderMob mob) {
        return mob instanceof Resident resident ? resident.residentBehavior() : null;
    }

    @SubscribeEvent
    public static void equipNewResidents(MobSpawnEvent.FinalizeSpawn event) {
        if (event.getEntity() instanceof PathfinderMob mob) equipResident(mob);
    }

    @SubscribeEvent
    public static void prepareResidents(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.isCanceled()) return;
        if (event.getEntity() instanceof PrimedTnt tnt) {
            for (var candidate : level.getEntitiesOfClass(PathfinderMob.class,
                    tnt.getBoundingBox().inflate(NpcEmergency.EXPLOSION_RANGE), resident -> resident.isAlive()
                            && resident.distanceToSqr(tnt) <= NpcEmergency.EXPLOSION_RANGE * NpcEmergency.EXPLOSION_RANGE)) {
                var mind = of(candidate);
                if (mind != null) mind.emergency.heardFuse(tnt);
            }
        }
        if (!(event.getEntity() instanceof PathfinderMob mob)) return;
        var behavior = of(mob);
        if (behavior == null) return;
        equipResident(mob);

        var followRange = mob.getAttribute(Attributes.FOLLOW_RANGE);
        if (followRange != null && followRange.getBaseValue() < NpcSight.VIEW_RANGE)
            followRange.setBaseValue(NpcSight.VIEW_RANGE);
    }

    private boolean hasGeneralDefense() {
        return role == Role.CIVILIAN || role == Role.CLERK || role == Role.MACHINE;
    }

    private static void equipResident(PathfinderMob mob) {
        if (!(mob instanceof Resident resident)) return;
        var behavior = of(mob);
        if (behavior == null) return;
        if (behavior.role == Role.CLERK || behavior.community == Community.LUNAR) {
            NpcLoadout.equipSidearm(mob, Items.STONE_SWORD);
        } else if (behavior.biological()) {
            NpcLoadout.equip(mob, resident.standsGround(), behavior.role != Role.CASTER);
        }
    }

    boolean active() { return active.getAsBoolean() && !ExchangeSecurity.staff(mob); }
    public boolean busy() { return busy; }

    public boolean diggingUnderTarget(LivingEntity target) {
        return combat.diggingUnderTarget(target);
    }

    private boolean standsGround() {
        return mob instanceof Resident resident && resident.standsGround();
    }

    public void claimBed(BlockPos bed) {
        var home = mob.getPersistentData();
        home.putLong("AstraResidentBed", bed.asLong());
        home.putString("AstraResidentBedDimension", mob.level().dimension().location().toString());
        nextClaim = 0;
    }
    boolean trading() { return mob instanceof AbstractVillager villager && villager.isTrading(); }
    public boolean biological() { return role != Role.CLERK && role != Role.MACHINE && role != Role.GUARD; }

    boolean sameGroup(ResidentBehavior other) {
        if (other == null || other.community != community || mob.level() != other.mob.level()) return false;
        if (!(mob.level() instanceof ServerLevel level)) return false;
        var first = claim(level);
        var second = other.claim(level);
        if (first != null && second != null && (first.structure() != null || second.structure() != null))
            return first.equals(second);
        return mob.hasRestriction() && other.mob.hasRestriction()
                && mob.getRestrictCenter().distSqr(other.mob.getRestrictCenter()) <= 144;
    }

    @Nullable AlienTerritory.Claim claim(ServerLevel level) {
        if (level.getGameTime() >= nextClaim || !mob.getRestrictCenter().equals(claimCenter)) {
            nextClaim = level.getGameTime() + 100 + (mob.getId() & 31);
            claimCenter = mob.getRestrictCenter().immutable();
            claim = AlienTerritory.choose(level, mob);
            district = claim == null ? null : new AlienSettlementLaw.District(community, claim);
        }
        return claim;
    }

    /** A workstation keeps a resident close by, but its errands may cover the whole settlement. */
    private boolean local(BlockPos pos) {
        if (mob.isWithinRestriction(pos)) return true;
        if (role != Role.CIVILIAN || !(mob.level() instanceof ServerLevel level)) return false;
        var home = claim(level);
        return home != null && home.contains(pos);
    }

    @Nullable AlienSettlementLaw.District district(ServerLevel level) {
        var territory = !mob.isNoAi() && mob.level() == level ? claim(level) : null;
        return territory == null ? null : district;
    }

    public boolean wantsToDefend(Player player) {
        return wantsToDefend((LivingEntity)player);
    }

    public boolean wantsToDefend(@Nullable LivingEntity suspect) {
        if (!(mob.level() instanceof ServerLevel level) || !(suspect instanceof ServerPlayer
                || suspect instanceof net.minecraft.world.entity.npc.Villager)) return false;
        if (suspect instanceof ServerPlayer player && player.level() == level && ExchangeLaw.hostile(player)
                && NpcCombat.inReachOfPursuit(mob, player, NpcSight.VIEW_RANGE)) return true;
        var district = district(level);
        if (district == null) return false;
        long until = AlienSettlementLaw.get(level).wantedUntil(district, suspect.getUUID());
        return until > level.getGameTime() && AlienSettlementLaw.eligible(district, mob, suspect, until == Long.MAX_VALUE);
    }

    public boolean withinTerritory(BlockPos pos) {
        if (!(mob.level() instanceof ServerLevel level)) return false;
        var district = district(level);
        return district != null && district.contains(pos);
    }

    private boolean legalTarget(@Nullable LivingEntity target) {
        return target != null && target.isAlive() && target.level() == mob.level()
                && (!(target instanceof net.minecraft.world.entity.Mob other) || !ThreatPolicy.protectedMob(other))
                && (!(target instanceof net.minecraft.server.level.ServerPlayer sponsor)
                    || !cn.minerealms.ImmersiveAstra.diplomacy.Envoys.protectedFrom(sponsor, mob))
                && EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(target)
                && !mob.isAlliedTo(target) && withinCombatRestriction(mob, target)
                && NpcCombat.inReachOfPursuit(mob, target, NpcSight.VIEW_RANGE)
                && (!(target instanceof PathfinderMob resident) || !sameGroup(of(resident)));
    }

    public static boolean withinCombatRestriction(PathfinderMob mob, LivingEntity target) {
        var pos = target.blockPosition();
        return mob.isWithinRestriction(pos) || NpcCombat.isRaised(mob, target)
                && mob.isWithinRestriction(pos.atY(mob.getBlockY()));
    }

    public static class TallEnemyTargetGoal<T extends LivingEntity> extends NearestAttackableTargetGoal<T> {
        private final TargetingConditions raisedConditions;
        private final int interval;
        private int nextScan;

        public TallEnemyTargetGoal(PathfinderMob mob, Class<T> type, int interval, Predicate<LivingEntity> hostile) {
            super(mob, type, 0, true, false, target ->
                    hostile.test(target) && (!(target instanceof NeutralMob neutral) || neutral.isAngryAt(mob))
                            && NpcCombat.canNotice(mob, target));
            this.interval = Math.max(1, interval);
            raisedConditions = targetConditions.copy().range(-1).ignoreLineOfSight();
        }

        @Override public boolean canUse() {
            if (mob.tickCount < nextScan) return false;
            // Bound the delay for a visible enemy. Keep the average scan rate and stagger later checks.
            nextScan = mob.tickCount + interval + (mob.getId() & 3);
            return super.canUse();
        }

        @Override protected double getFollowDistance() { return NpcSight.VIEW_RANGE; }

        @Override protected AABB getTargetSearchArea(double range) {
            return mob.getBoundingBox().inflate(range);
        }

        @Override protected void findTarget() {
            super.findTarget();
            if (target != null) return;
            double range = getFollowDistance();
            var raisedArea = mob.getBoundingBox().inflate(range, 0, range)
                    .expandTowards(0, NpcCombat.MAX_RAISED_HEIGHT, 0);
            target = mob.level().getEntitiesOfClass(targetType, raisedArea,
                            other -> isVisibleRaisedTarget(other, range) && raisedConditions.test(mob, other))
                    .stream().min(Comparator.comparingDouble(mob::distanceToSqr)).orElse(null);
        }

        @Override public boolean canContinueToUse() {
            var current = mob.getTarget();
            if (current == target && current != null && !mob.isSleeping()
                    && isVisibleRaisedTarget(current, getFollowDistance()) && raisedConditions.test(mob, current)) return true;
            return super.canContinueToUse();
        }

        private boolean isVisibleRaisedTarget(LivingEntity other, double range) {
            double visibleRange = Math.max(2, range * other.getVisibilityPercent(mob));
            return NpcCombat.isRaised(mob, other) && NpcCombat.inReachOfPursuit(mob, other, visibleRange)
                    && NpcCombat.canNotice(mob, other);
        }
    }

    private boolean mayClearObstruction(LivingEntity target, BlockPos pos) {
        var level = (ServerLevel) mob.level();
        if (AlienTerritory.isPost(level.getBlockState(pos))) return false;
        var area = claim(level);
        if (area != null && area.contains(pos)) return true;
        if (!NpcCombat.isRaised(mob, target) || pos.getX() != target.getBlockX() || pos.getZ() != target.getBlockZ())
            return false;
        return area == null || area.contains(mob.blockPosition()) && pos.getY() > area.max().getY()
                && area.contains(pos.atY(area.max().getY()));
    }

    private boolean canGiveFieldAid(PathfinderMob patient) {
        var care = of(patient);
        return care != null && care.role != Role.TERRITORY_ONLY && role != Role.TERRITORY_ONLY
                && care.biological() == biological() && care.medicine(inventory()) >= 0;
    }

    private boolean fieldAid(PathfinderMob patient) {
        var care = of(patient);
        if (care == null || care.role == Role.TERRITORY_ONLY || role == Role.TERRITORY_ONLY
                || care.biological() != biological() || !care.needsCare()
                || !aid.fieldAid(patient, () -> care.treat(inventory()))) return false;
        learning.aided(patient, 0);
        mob.getLookControl().setLookAt(patient);
        mob.swing(InteractionHand.MAIN_HAND);
        return true;
    }

    private boolean withdraw(ServerLevel level, LivingEntity target, java.util.function.Predicate<BlockPos> allowed) {
        var cover = formation.behindAlly(level, target, this::belongsToMyGroup, allowed);
        return combat.retreatToSafety(level, target, allowed, cover);
    }

    private void pursue(ServerLevel level, LivingEntity target, boolean replan) {
        if (combat.finishAscentStep(level, target) || combat.continueDescent()) return;
        if (combat.digUnderTarget(level, target) || combat.digRaisedSupport(level, target)) return;
        java.util.function.Predicate<BlockPos> allowed = pos -> mob.isWithinRestriction(pos)
                && (!(target instanceof ServerPlayer) || withinTerritory(pos));
        if (formation.survey(level, target, this::belongsToMyGroup, this::canGiveFieldAid, this::fieldAid,
                aid::cover, allowed)) {
            combat.stopBow();
            combat.stopDig();
            return;
        }
        boolean closing = meleeWeapon(mob.getMainHandItem()) && (mob.swinging
                && mob.swingingArm == InteractionHand.MAIN_HAND || combat.shouldCloseForMelee(target));
        if (closing) combat.stopBow();
        else if (combat.shoot(level, target)) {
            combat.stopDig();
            return;
        }
        if (combat.diggingFor(target) && combat.dig(level, target) || !replan) return;
        if (combat.openBlockingDoor(level, target)) return;
        if (!closing && combat.takeFiringPosition(level, target, allowed)) return;
        if (formation.approach(level, target, allowed)) return;
        var route = mob.getNavigation().createPath(target, 0);
        if (route != null && route.canReach() && mob.getNavigation().moveTo(route, 1.1)) {
            combat.stopDig();
            return;
        }
        if (combat.descendToward(level, target)
                || combat.climbTo(level, target, pos -> AlienTerritory.permitsRescue(level, district(level), pos))) return;
        if (!combat.dig(level, target) && !combat.approachPillar(target, 1.1) && route != null)
            mob.getNavigation().moveTo(route, 1.1);
    }

    private void stopRangedAndDigging() {
        combat.stopBow();
        combat.stopDig();
        combat.clearMovement();
    }

    // Local volunteers can share supplies and operate an authorized interface. This never hires them.
    public static boolean volunteer(PathfinderMob mob) {
        var mind=of(mob);
        return mind!=null && mind.community!=Community.PROXIMA_FUNGI && mind.active()
                && !mob.isBaby() && mob.isAlive() && !mob.isSleeping() && mob.getTarget()==null
                && available(mob,mind);
    }

    public static String conversation(PathfinderMob mob,net.minecraft.server.level.ServerPlayer player,boolean comfort) {
        return conversation(mob,player,comfort?"安慰":"心情");
    }

    public static String conversation(PathfinderMob mob,ServerPlayer player,String topic) {
        if (!volunteer(mob) && !(mob instanceof ExchangeGuard || mob instanceof ExchangeMerchant)) return "";
        var mind=social(mob);
        if (mind==null) return "";
        String answer=mind.ask(player,topic);
        if (topic.equals("刚才发生了什么") && !answer.isBlank()) {
            var host=of(mob);
            var level=player.serverLevel();
            var home=host==null?null:host.district(level);
            if (home!=null && home.contains(player.blockPosition()) && home.contains(mob.blockPosition())
                    && AlienSettlementLaw.get(level).wantedUntil(home,player.getUUID())>level.getGameTime())
                return "这里正在通缉你。"+answer;
        }
        return answer;
    }

    public static String interview(PathfinderMob mob) {
        return volunteer(mob) ? of(mob).learning.social.report() : "";
    }

    public static boolean sponsor(PathfinderMob mob, ItemStack sample) {
        var mind = of(mob);
        return mind != null && mind.active() && available(mob,mind) && mob.isAlive() && mob.getTarget()==null
                && mind.learning.social.life.sponsor(sample);
    }

    SimpleContainer inventory() {
        if (mob instanceof AbstractVillager villager) return villager.getInventory();
        if (supplies == null) {
            supplies = new SimpleContainer(8);
            supplies.fromTag(mob.getPersistentData().getList(SUPPLIES, Tag.TAG_COMPOUND));
            supplies.addListener(changed -> mob.getPersistentData().put(SUPPLIES, supplies.createTag()));
        }
        return supplies;
    }

    private static boolean weapon(ItemStack stack) {
        return Mob.getEquipmentSlotForItem(stack).isArmor() || meleeWeapon(stack);
    }

    private static boolean meleeWeapon(ItemStack stack) {
        return stack.getItem() instanceof SwordItem || stack.getItem() instanceof AxeItem || stack.getItem() instanceof TridentItem;
    }

    private boolean holdsWeapons() {
        return role == Role.CLERK || biological() && role != Role.CASTER;
    }

    private void readyMeleeWeapon() {
        if (!holdsWeapons() || meleeWeapon(mob.getMainHandItem())) return;
        var main = mob.getMainHandItem();
        var off = mob.getOffhandItem();
        if (meleeWeapon(off)) {
            mob.setItemInHand(InteractionHand.MAIN_HAND, off);
            mob.setItemInHand(InteractionHand.OFF_HAND, main);
            return;
        }
        var stock = inventory();
        int slot = NpcMedicine.gearSlot(stock, mob, ResidentBehavior::meleeWeapon, stack -> true);
        if (slot < 0) return;
        var weapon = stock.getItem(slot);
        stock.setItem(slot, main);
        mob.setItemInHand(InteractionHand.MAIN_HAND, weapon);
        mob.setDropChance(EquipmentSlot.MAINHAND, 2);
    }

    private boolean gear(ItemStack stack) {
        // A caster keeps its issued focus. It can still put on armor.
        if (role == Role.CLERK) return meleeWeapon(stack);
        return biological() && (role == Role.CASTER ? Mob.getEquipmentSlotForItem(stack).isArmor() : weapon(stack));
    }

    private boolean valuable(ItemStack stack) {
        return role != Role.MACHINE && (weapon(stack) || NpcLoot.priority(stack) > 0);
    }

    private boolean acceptsDrop(ItemStack stack) {
        return (valuable(stack) || (biological() ? NpcMedicine.safeFood(stack, mob) || NpcMedicine.healingPotion(stack)
                || NpcFarm.supply(stack) || cn.minerealms.ImmersiveAstra.storage.NpcKitchen.supply(mob, stack)
                : stack.is(Items.COPPER_INGOT))) && inventory().canAddItem(stack);
    }

    private boolean needsCare() {
        return mob.tickCount >= useAgain && mob.getMaxHealth() - mob.getHealth() >= (biological() ? 2 : 4)
                && !mob.hasEffect(MobEffects.REGENERATION);
    }

    private int medicine(Container box) {
        if (!needsCare()) return -1;
        if (biological()) return NpcMedicine.treatmentSlot(box, mob, false);
        for (int slot = 0; slot < box.getContainerSize(); slot++)
            if (box.getItem(slot).is(Items.COPPER_INGOT)
                    && cn.minerealms.ImmersiveAstra.storage.NpcFood.ordinary(box.getItem(slot))) return slot;
        return -1;
    }

    private boolean treat(Container box) {
        int slot = medicine(box);
        if (slot < 0) return false;
        var dose = box.removeItem(slot, 1);
        if (dose.isEmpty()) return false;
        box.setChanged();
        if (biological()) NpcMedicine.administer(dose, mob);
        else {
            mob.heal(6);
            mob.playSound(net.minecraft.sounds.SoundEvents.IRON_GOLEM_REPAIR, .6f, 1);
        }
        useAgain = mob.tickCount + 60;
        recoveredAfter = 0;
        return true;
    }

    private int equipmentSlot(Container box) {
        return biological() || role == Role.CLERK ? NpcMedicine.gearSlot(box, mob, this::gear, inventory()::canAddItem) : -1;
    }

    private boolean equip(Container box) {
        int slot = equipmentSlot(box);
        if (slot < 0) return false;
        var stack = box.removeItem(slot, 1);
        var equipment = Mob.getEquipmentSlotForItem(stack);
        var previous = mob.getItemBySlot(equipment);
        if (!previous.isEmpty()) inventory().addItem(previous);
        mob.setItemSlot(equipment, stack);
        mob.setDropChance(equipment, 2);
        box.setChanged();
        return true;
    }

    /** Cheap lookup for pose changes. Never query territory, load chunks or change a duty assignment. */
    @Nullable public static NpcSocial expressionOwner(PathfinderMob mob) {
        if (mob instanceof ExchangeGuard guard) {
            var mind=guard.social();
            mind.culture(()->"EXCHANGE","GUARD");
            return mind;
        }
        if (mob instanceof ExchangeMerchant trader) {
            var mind=trader.social();
            mind.culture(()->"EXCHANGE","CLERK");
            return mind;
        }
        var resident = of(mob);
        return resident == null || resident.learning == null ? null : resident.learning.social;
    }

    public static boolean canObserve(PathfinderMob mob) {
        return of(mob)!=null || mob instanceof ExchangeGuard || mob instanceof ExchangeMerchant;
    }

    @Nullable static NpcSocial social(PathfinderMob mob) {
        if (mob instanceof ExchangeGuard || mob instanceof ExchangeMerchant) return expressionOwner(mob);
        var behavior = of(mob);
        if (behavior == null) return null;
        behavior.learning.social.life.duty(behavior.role == Role.GUARD || behavior.role == Role.MACHINE
                || ExchangeSecurity.staff(mob));
        return behavior.learning.social;
    }

    @Nullable private static NpcSocial companion(PathfinderMob self, PathfinderMob other, boolean leisure) {
        var peer = social(other);
        if (peer == null) return null;
        var b = of(other);
        if (leisure && !available(other, b)) return null;
        if (ExchangeSecurity.staff(self) || ExchangeSecurity.staff(other))
            return ExchangeSecurity.staff(self) && ExchangeSecurity.staff(other) ? peer : null;
        if (self instanceof ExchangeMerchant || other instanceof ExchangeMerchant)
            return self instanceof ExchangeMerchant && other instanceof ExchangeMerchant ? peer : null;
        var a = of(self);
        return a != null && a.active() && a.sameGroup(b) && b.active() ? peer : null;
    }

    private static boolean available(PathfinderMob mob, @Nullable ResidentBehavior mind) {
        if (mob instanceof net.minecraft.world.item.trading.Merchant trader && trader.getTradingPlayer() != null)
            return false;
        if (mob instanceof Resident r && r.onPersonalErrand()) return false;
        return mind == null || (mind.active() || ExchangeSecurity.staff(mob)) && !mind.busy
                && (mind.farming == null || !mind.farming.working()) && !mind.aid.assigned()
                && !mind.emergency.hasLiveFuse() && !mind.emergency.isWorking() && !mind.emergency.isEvading()
                && !mind.rescue.isRecovering();
    }

    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void rememberAttack(net.minecraftforge.event.entity.living.LivingDamageEvent event) {
        if (event.getAmount() <= 0 || !(event.getEntity() instanceof Mob victim)
                || !(victim.level() instanceof ServerLevel level) || !(event.getSource().getEntity() instanceof LivingEntity attacker)
                || event.getSource().is(net.minecraft.world.damagesource.DamageTypes.THORNS)) return;
        if (attacker instanceof ServerPlayer player) Envoys.assault(player, victim);
        if (!(victim instanceof PathfinderMob mob)) return;
        var memory = social(mob);
        if (memory != null && memory.offended(attacker, false))
            memory.witnesses(level, PathfinderMob.class, attacker, peer -> companion(mob, peer, false));
    }

    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void rememberLoss(net.minecraftforge.event.entity.living.LivingDeathEvent event) {
        if (!(event.getEntity() instanceof PathfinderMob lost) || !(lost.level() instanceof ServerLevel level)
                || social(lost) == null) return;
        for (var peer : level.getEntitiesOfClass(PathfinderMob.class, lost.getBoundingBox().inflate(12),
                e -> e != lost && e.isAlive() && !e.isNoAi() && !e.isSleeping())) {
            var memory = companion(lost, peer, false);
            if (memory != null && memory.bond(lost.getUUID()) > 0 && NpcCombat.canNotice(peer, lost))
                memory.mourn(lost);
        }
    }

    @SubscribeEvent
    public static void tick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof PathfinderMob mob) || !(mob instanceof Resident
                || mob instanceof ExchangeGuard || mob instanceof ExchangeMerchant)
                || !(mob.level() instanceof ServerLevel level) || mob.isNoAi() || !mob.isAlive()) return;
        var mind = of(mob);
        if (mind == null && !(mob instanceof ExchangeGuard || mob instanceof ExchangeMerchant)) return;
        if ((mob.tickCount + mob.getId()) % 20 == 0) NpcLifeMap.tick(mob);
        if (mob.tickCount >= 80 && NpcLifeMap.visitDue(mob,40) && available(mob, mind)) {
            var memory = social(mob);
            if (memory != null) memory.idle(level, PathfinderMob.class, peer -> companion(mob, peer, true));
        }
        if (mind == null) return;
        var target = mob.getTarget();
        boolean defending = target != null && target.isAlive() && !mob.isSleeping();
        if (mob.isAggressive() != defending) mob.setAggressive(defending);
        if (mob.tickCount % 20 != (mob.getId() & 15)) return;
        if (NpcLifeMap.routine(mob) && NpcLifeMap.leisure(mob,4)) mind.learning.social.life.surroundings(level);
        if (mind.lastInjury != mob.getLastHurtByMobTimestamp()) {
            mind.learning.injury();
            mind.recoveredAfter = 0;
            mind.lastInjury = mob.getLastHurtByMobTimestamp();
        }

        equipResident(mob);
        var district = mind.district(level);
        if (district != null) {
            AlienSettlementLaw.get(level).tickResident(district, mob);
            AlienFarming.census(level, district);
        } else AlienSettlementLaw.updateTitle(mob, false);
        if (mind.active() && (mind.aid.assigned() || NpcLifeMap.routine(mob))) mind.tickSupplies(level);
    }

    private void tickSupplies(ServerLevel level) {
        if (role == Role.TERRITORY_ONLY) return;
        if (mob.getTarget() != null || !needsCare()) recoveredAfter = 0;
        else if ((recoveredAfter += 20) >= 600) {
            mob.heal(1);
            recoveredAfter = 0;
        }
        if (mob.isSleeping() || trading()) return;
        boolean critical = mob.getHealth() <= mob.getMaxHealth() * .4f;
        boolean treated = (!aid.assigned() || critical) && treat(inventory());
        equip(inventory());
        // Under attack, use only the supplies already within arm's reach.
        if (!treated && critical && mob.getTarget() != null && needsCare() && ForgeEventFactory.getMobGriefingEvent(level, mob)) {
            for (var pos : boxes(level).stream().limit(4).toList()) {
                if (!reaches(level, pos)) continue;
                var box = storage(level, pos, true);
                if (box != null && treat(box)) {
                    NpcStorageLids.open(level, pos, mob);
                    break;
                }
            }
        }
    }

    @SubscribeEvent
    public static void dropSupplies(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof PathfinderMob mob) || mob instanceof AbstractVillager) return;
        var mind = of(mob);
        if (mind == null || mind.role == Role.TERRITORY_ONLY) return;
        var stash = mind.inventory();
        for (int slot = 0; slot < stash.getContainerSize(); slot++) {
            var stack = stash.removeItemNoUpdate(slot);
            if (!stack.isEmpty()) event.getDrops().add(new ItemEntity(mob.level(), mob.getX(), mob.getY(), mob.getZ(), stack));
        }
        stash.setChanged();
    }

    private List<BlockPos> boxes(ServerLevel level) {
        var center = mob.blockPosition();
        var territory = claim(level);
        if (territory == null) return List.of();
        List<BlockPos> found = new ArrayList<>();
        for (int x = SectionPos.blockToSectionCoord(center.getX() - NpcLoot.STORAGE_RADIUS);
                x <= SectionPos.blockToSectionCoord(center.getX() + NpcLoot.STORAGE_RADIUS); x++) {
            for (int z = SectionPos.blockToSectionCoord(center.getZ() - NpcLoot.STORAGE_RADIUS);
                    z <= SectionPos.blockToSectionCoord(center.getZ() + NpcLoot.STORAGE_RADIUS); z++) {
                var chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                chunk.getBlockEntities().forEach((pos, entity) -> {
                    if ((entity instanceof ChestBlockEntity || entity instanceof BarrelBlockEntity)
                            && territory.contains(pos) && pos.closerToCenterThan(mob.position(), NpcLoot.STORAGE_RADIUS)
                            && (mob.isWithinRestriction(pos) || role == Role.CIVILIAN)) found.add(pos);
                });
            }
        }
        learning.rankStores(found);
        return found;
    }

    private static boolean unlocked(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity container))
            return false;
        var data = container.saveWithoutMetadata();
        return data.getString("Lock").isEmpty() && !data.contains("LootTable")
                && !container.getPersistentData().getBoolean("astrathief:generated_loot");
    }

    // Selection may use the cached district. Re-resolve the home before every transfer.
    @Nullable private Container storage(ServerLevel level, BlockPos pos, boolean transfer) {
        var home = transfer ? AlienTerritory.choose(level, mob) : claim(level);
        if (home == null || !allowedStore(home, pos) || !unlocked(level, pos)) return null;
        var state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock chest) {
            if (state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
                var partner = pos.relative(ChestBlock.getConnectedDirection(state));
                if (!allowedStore(home, partner) || !unlocked(level, partner)) return null;
            }
            return ChestBlock.getContainer(chest, state, level, pos, false);
        }
        return level.getBlockEntity(pos) instanceof BarrelBlockEntity barrel ? barrel : null;
    }

    private boolean allowedStore(AlienTerritory.Claim home, BlockPos pos) {
        return home.contains(pos) && (role == Role.CIVILIAN || mob.isWithinRestriction(pos));
    }

    private boolean reaches(ServerLevel level, BlockPos pos) {
        if (!pos.closerToCenterThan(mob.position(), INTERACTION) || !level.hasChunkAt(pos)) return false;
        var ray = level.clip(new ClipContext(mob.getEyePosition(), Vec3.atCenterOf(pos),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mob));
        return ray.getType() == HitResult.Type.MISS || ray.getBlockPos().equals(pos);
    }

    private boolean canCarryToStore(Container box) {
        var carried = inventory();
        for (int i = 0; i < carried.getContainerSize(); i++) {
            // Each matching stack can be topped up even when every slot is occupied.
            var stack = carried.getItem(i);
            if (valuable(stack) && NpcLoot.canDeposit(box, stack)) return true;
        }
        return false;
    }

    private boolean deposit(Container box) {
        var stash = inventory();
        boolean moved = false;
        for (int slot = 0; slot < stash.getContainerSize(); slot++) {
            var stack = stash.getItem(slot);
            if (!valuable(stack)) continue;
            var rest = HopperBlockEntity.addItem(stash, box, stack.copy(), null);
            if (rest.getCount() != stack.getCount()) {
                stash.setItem(slot, rest);
                moved = true;
            }
        }
        return moved;
    }

    final class SuppliesRun extends Goal {
        @Nullable private BlockPos box;
        @Nullable private ItemEntity drop;
        @Nullable private PathfinderMob patient;
        @Nullable private Path route;
        private final NpcStoragePath.Progress progress = new NpcStoragePath.Progress();
        private int nextSearch, deadline;
        private boolean done, redirected;

        SuppliesRun() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        private boolean calm() {
            return active() && !mob.isSleeping() && !trading() && mob.getTarget() == null && local(mob.blockPosition());
        }

        private boolean eligible(PathfinderMob other) {
            var mind = of(other);
            return mind != null && mind.active() && mind.role != Role.TERRITORY_ONLY && mind.biological() == biological()
                    && !other.isSleeping() && !mind.trading() && other.getTarget() == null && mind.needsCare()
                    && mob.getHealth() / mob.getMaxHealth() > other.getHealth() / other.getMaxHealth() && sameGroup(mind);
        }

        private SimpleContainer volunteer(PathfinderMob peer) {
            var helper = of(peer);
            return helper != null && helper.active() && helper.role != Role.TERRITORY_ONLY
                    && helper.biological() == biological() && sameGroup(helper)
                    && available(peer, helper) && !helper.needsCare() ? helper.inventory() : null;
        }

        private void callForSupplies() {
            if (patient != null) aid.requestSupport(this::volunteer, of(patient)::medicine);
        }

        @Override public boolean canUse() {
            if (!calm() || !(mob.level() instanceof ServerLevel level)) return false;
            boolean called = aid.summoned(level);
            if (!called && mob.tickCount < nextSearch) return false;
            // Minor injuries after a bulk reload used to bypass the entire
            // allocation. Critical injuries and direct calls can bypass a cold start.
            if (mob.getHealth()>mob.getMaxHealth()*.4f && !mob.isOnFire()
                    && !called && !aid.assigned() && !NpcLifeMap.survey(mob)) return false;
            nextSearch = mob.tickCount + 24 + (mob.getId() & 15);
            boolean allowed = ForgeEventFactory.getMobGriefingEvent(level, mob);
            List<BlockPos> stores = null;
            boolean urgent = mob.getHealth() <= mob.getMaxHealth() * .4f;
            if (urgent && needsCare() && allowed) {
                stores = boxes(level);
                if (findBox(level, stores, candidate -> medicine(candidate) >= 0)) return true;
            }
            if (!urgent && planAid(level, allowed)) return true;
            boolean carrying = inventory().hasAnyMatching(ResidentBehavior.this::valuable);
            if (!allowed) return false;
            if (needsCare() || carrying || needsGear()) {
                if (stores == null) stores = boxes(level);
                if (findBox(level, stores, candidate -> medicine(candidate) >= 0
                        || equipmentSlot(candidate) >= 0 || carrying && canCarryToStore(candidate))) return true;
            }
            for (var item : NpcLoot.visibleDrops(mob, NpcLoot.PICKUP_RADIUS, this::validDrop)) {
                if (mob.distanceToSqr(item) <= 3 || plan(item.blockPosition(), 0)) {
                    drop = item;
                    return true;
                }
            }
            return false;
        }

        boolean planAid(ServerLevel level, boolean allowed) {
            if (role == Role.TERRITORY_ONLY || !calm() || mob.level() != level || mob.isBaby()
                    || mob.getHealth() <= mob.getMaxHealth() * .4F) return false;
            patient = aid.select(level, true, this::eligible, learning::careCost, learning.social,
                    other -> of(other).medicine(inventory()) >= 0);
            if (patient != null) {
                var care = of(patient);
                if (care.medicine(inventory()) >= 0
                        || aid.askNearby(level, inventory(), this::volunteer, care::medicine)) return true;
                if (allowed && findMedicine(level, boxes(level), care)) return true;
                callForSupplies();
                aid.stop();
                patient = null;
            }
            return false;
        }

        private Container medicalStore(ServerLevel level, BlockPos pos, boolean transfer) {
            return NpcAid.mayFetch(level, pos, half -> Habitats.mayModify(level, half, mob.getUUID()))
                    ? storage(level, pos, transfer) : null;
        }

        private boolean findMedicine(ServerLevel level, List<BlockPos> stores, ResidentBehavior care) {
            purpose=NpcErrand.CARE;
            var choices = aid.supplies(level, stores, pos -> local(pos) ? medicalStore(level, pos, false) : null,
                    candidate -> {
                        int i = care.medicine(candidate);
                        return i >= 0 && inventory().canAddItem(candidate.getItem(i).copyWithCount(1)) ? i : -1;
                    }, point -> learning.storeCost(point) + .23 * NpcStoragePath.delay(level, mob, point)
                            + NpcSpatial.floorCost(mob.position(), point) + NpcPassage.estimate(mob,point) + NpcSupplyLesson.rank(mob,point,true) + NpcErrand.cost(mob,point,purpose));
            int attempts = 0;
            for (var at : choices) {
                if (!reaches(level, at)) {
                    if (progress.deferred(level, mob, at) || attempts++ >= 3) continue;
                    var approach = NpcStoragePath.approach(level, mob, at);
                    if (approach == null || !approach.canReach() || approach.isDone()) {
                        progress.failed(level, mob, at);
                        if (!progress.congested(at)) NpcSupplyLesson.blocked(mob,at);
                        if (cn.minerealms.ImmersiveAstra.storage.NpcWayfinder.pending(mob,at)) continue;
                        learning.blocked(at);
                        aid.missed(at, true);
                        continue;
                    }
                    route = approach;
                }
                box = at;
                aid.collecting(at, choices.size());
                return true;
            }
            return false;
        }

        private boolean validDrop(ItemEntity item) {
            return local(item.blockPosition()) && acceptsDrop(item.getItem())
                    && NpcLoot.available(item, mob);
        }

        private String purpose=NpcErrand.FETCH;

        private ItemStack carried() {
            for (int i=0;i<inventory().getContainerSize();i++) {
                var stack=inventory().getItem(i);
                if (!stack.isEmpty() && valuable(stack)) return stack;
            }
            return ItemStack.EMPTY;
        }

        private BlockPos learnedShelf;

        private BlockPos lesson(ServerLevel level,List<BlockPos> sites,ItemStack carried) {
            if (!purpose.equals(NpcErrand.STORE) || carried.isEmpty()
                    || inventory().hasAnyMatching(stack->valuable(stack) && stack!=carried)) return null;
            return NpcSupplyLesson.nextShelf(mob,sites.stream().limit(12).toList(),carried,null,pos->storage(level,pos,true));
        }

        private double intention(BlockPos at, ItemStack carried) {
            double preference=at.equals(learnedShelf)?-50:purpose.equals(NpcErrand.STORE)
                    ? NpcSupplyLesson.destination(mob,at,carried,null):0;
            return NpcErrand.cost(mob,at,purpose)+preference;
        }

        private boolean findBox(ServerLevel level, List<BlockPos> stores, Predicate<Container> useful) {
            var carried=carried();
            purpose=patient!=null || needsCare()?NpcErrand.CARE:carried.isEmpty()?NpcErrand.FETCH:NpcErrand.STORE;
            learnedShelf=lesson(level,stores,carried);
            int routes = 0;
            record Stop(BlockPos pos,double cost) {}
            var ranked=new ArrayList<Stop>();
            for (var point:stores.stream().limit(12).toList()) {
                if (!level.hasChunkAt(point) || !local(point)) continue;
                int delay=NpcStoragePath.delay(level,mob,point);
                double stairs = NpcSpatial.floorCost(mob.position(), point);
                ranked.add(new Stop(point,learning.storeCost(point)+.23*delay+stairs
                        + NpcPassage.estimate(mob,point) + NpcSupplyLesson.rank(mob,point,patient!=null || needsCare()) + intention(point,carried)));
            }
            ranked.sort(Comparator.comparingDouble(Stop::cost));
            cn.minerealms.ImmersiveAstra.storage.NpcDecision.ranked(mob,ranked,Stop::cost);
            for (var candidate:ranked) {
                var pos=candidate.pos();
                var inventory = storage(level, pos, false);
                if (inventory == null || !useful.test(inventory)) continue;
                if (reaches(level, pos)) {
                    box = pos;
                    return true;
                }
                if (progress.deferred(level,mob,pos)) continue;
                if (routes++ >= 3) break;
                var approach = NpcStoragePath.approach(level, mob, pos);
                if (approach != null && approach.canReach() && !approach.isDone()) {
                    route = approach;
                    box = pos;
                    return true;
                }
                progress.failed(level,mob,pos);
                if (!progress.congested(pos)) NpcSupplyLesson.blocked(mob,pos);
                if (cn.minerealms.ImmersiveAstra.storage.NpcWayfinder.pending(mob,pos)) continue;
                learning.blocked(pos);
            }
            return false;
        }

        private boolean plan(BlockPos pos, int distance) {
            var candidate = distance == 0 && mob.getNavigation() instanceof NpcGroundNavigation ground
                    ? ground.workPath(java.util.Set.of(pos))
                    : mob.getNavigation().createPath(pos, distance);
            if (candidate == null || !candidate.canReach() || candidate.isDone()) return false;
            route = candidate;
            return true;
        }

        @Override public void start() {
            done = false;
            redirected = false;
            busy = true;
            if (drop != null) NpcLoot.reserve(drop, mob);
            deadline = mob.tickCount + 145;
            if (box!=null && NpcErrand.defer(mob,box,purpose)) { done=true; return; }
            if (box!=null) NpcErrand.depart(mob,box,purpose);
            if (box != null) learning.depart(box);
            if (route != null && !mob.getNavigation().moveTo(route, .85)) {
                learning.arrive(false);
                done = true;
            }
        }

        @Override public boolean canContinueToUse() {
            return !done && calm() && mob.tickCount < deadline && (drop == null || validDrop(drop));
        }

        @Override public void tick() {
            var level = (ServerLevel) mob.level();
            if (patient != null && aid.select(level, true, this::eligible) != patient) { done = true; return; }
            if (box != null) {
                if (NpcErrand.defer(mob,box,purpose)) { done=true; return; }
                if (!reaches(level, box)) {
                    if (!level.hasChunkAt(box)) { done=true; return; }
                    if (progress.repath(level,mob,box,route)) {
                        if (progress.deferred(level,mob,box)) { done=true; return; }
                        var next=progress.alternate(level,mob,box,null);
                        if (next==null) next=NpcStoragePath.approach(level,mob,box);
                        if (next!=null && next.canReach() && !next.isDone() && mob.getNavigation().moveTo(next,.85)) {
                            route=mob.getNavigation().getPath();
                            return;
                        }
                    }
                    done = mob.getNavigation().isDone();
                    if (done) {
                        progress.failed(level,mob,box);
                        if (!progress.congested(box)) {
                            learning.arrive(false);
                            NpcErrand.fail(mob,box,purpose,true);
                            NpcSupplyLesson.blocked(mob,box);
                        }
                    }
                    return;
                }
                progress.clear();
                learning.arrive(true);
                if (!ForgeEventFactory.getMobGriefingEvent(level, mob) || !local(box)) { done = true; return; }
                var container = patient == null ? storage(level, box, true) : medicalStore(level, box, true);
                if (container == null) { replaceSource(level); return; }
                if (!NpcStoragePath.turn(level,mob,box,patient!=null || mob.getHealth()<=.4f*mob.getMaxHealth())) return;
                if (box.equals(learnedShelf) && !box.equals(lesson(level,boxes(level),carried()))) {
                    done=true;
                    return;
                }
                int supply=NpcSupplyLesson.amount(mob,box,container);
                boolean used;
                if (patient == null) {
                    used = treat(container);
                    used |= equip(container);
                    used |= deposit(container);
                    done = true;
                } else {
                    int slot = of(patient).medicine(container);
                    used = aid.pack(level, container, slot, inventory());
                    if (used) {
                        aid.collected(box);
                    } else {
                        if (slot<0) NpcSupplyLesson.arrived(mob,box,container,supply,false,mob.tickCount+145-deadline);
                        replaceSource(level);
                        return;
                    }
                }
                if (used) NpcErrand.finish(mob,box,purpose);
                else NpcErrand.fail(mob,box,purpose,false);
                NpcSupplyLesson.arrived(mob,box,container,supply,used,mob.tickCount+145-deadline);
                if (used) NpcStorageLids.open(level, box, mob);
                releaseRoute();
                box = null;
            } else if (patient != null) {
                if (aid.inReach(patient)) {
                    if (of(patient).treat(inventory())) {
                        learning.aided(patient, mob.tickCount + 145 - deadline);
                        mob.getLookControl().setLookAt(patient);
                        mob.swing(InteractionHand.MAIN_HAND);
                    } else callForSupplies();
                    done = true;
                } else if (!aid.approach(level, patient, true)) done = true;
            } else if (drop != null) {
                if (mob.distanceToSqr(drop) <= 3 && mob.hasLineOfSight(drop)
                        && ForgeEventFactory.getMobGriefingEvent(level, mob)) {
                    var stack = drop.getItem();
                    var left = inventory().addItem(stack);
                    int picked = stack.getCount() - left.getCount();
                    if (picked > 0) {
                        mob.take(drop, picked);
                        if (left.isEmpty()) drop.discard(); else drop.setItem(left);
                        nextSearch = mob.tickCount + 2;
                    }
                    done = true;
                } else if (mob.getNavigation().isDone()) done = true;
            }
        }

        private void replaceSource(ServerLevel level) {
            if (box!=null) NpcErrand.fail(mob,box,purpose,false);
            if (patient == null || redirected || deadline - mob.tickCount < 15) {
                callForSupplies();
                done = true;
                return;
            }
            redirected = true;
            var previous = box;
            aid.missed(previous, false);
            releaseRoute();
            box = null;
            var alternatives = new ArrayList<>(boxes(level));
            alternatives.remove(previous);
            if (!findMedicine(level, alternatives, of(patient))) {
                callForSupplies();
                done = true;
                return;
            }
            NpcErrand.depart(mob,box,purpose);
            learning.depart(box);
            if (route != null && !mob.getNavigation().moveTo(route, .85)) {
                learning.arrive(false);
                done = true;
            }
        }

        @Override public void stop() {
            busy = false;
            learnedShelf = null;
            if (box != null && mob.tickCount >= deadline && calm() && mob.level().hasChunkAt(box))
                learning.arrive(false);
            else learning.interrupt();
            releaseRoute();
            aid.stop();
            box = null;
            if (drop != null) NpcLoot.release(drop, mob);
            drop = null;
            patient = null;
        }

        private void releaseRoute() {
            NpcErrand.release(mob,box);
            if (route != null && mob.getNavigation().getPath() == route) mob.getNavigation().stop();
            route = null;
        }
    }

    private boolean needsGear() {
        if (role == Role.CLERK) return !meleeWeapon(mob.getMainHandItem()) && !meleeWeapon(mob.getOffhandItem());
        if (!biological()) return false;
        if (role != Role.CASTER && !weapon(mob.getMainHandItem())) return true;
        for (var slot : EquipmentSlot.values()) {
            if (slot.isArmor() && mob.getItemBySlot(slot).isEmpty()) return true;
        }
        return false;
    }

    private final class TerrainRecovery extends Goal {
        TerrainRecovery() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        private boolean available() { return active() && mob.getTarget() == null && !trading(); }

        @Override public boolean canUse() {
            return available() && mob.level() instanceof ServerLevel level && rescue.tick(level);
        }

        @Override public boolean canContinueToUse() { return available() && rescue.isRecovering(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }

        @Override public void tick() {
            if (mob.level() instanceof ServerLevel level) rescue.tick(level);
        }

        @Override public void stop() { rescue.stop(); }
    }

    private final class AvoidBlast extends Goal {
        AvoidBlast() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() { return active() && emergency.hasLiveFuse(); }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void tick() { emergency.fleeBlast((ServerLevel) mob.level()); }
        @Override public void stop() { emergency.stopEvading(); }
    }

    private final class EmergencyResponse extends Goal {
        private final boolean urgent;
        private final NpcEmergency work;

        EmergencyResponse(boolean urgent) {
            this.urgent = urgent;
            work = urgent ? new NpcEmergency(mob, () -> List.of(inventory())) : emergency;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        private boolean available() {
            return active() && !trading() && (urgent || mob.getTarget() == null && !needsCare()
                    && !(role == Role.CIVILIAN && ResidentRest.night(mob.level())));
        }

        @Override public boolean canUse() {
            if (!available() || !(mob.level() instanceof ServerLevel level)) return false;
            var district = district(level);
            if (district == null) return false;
            Predicate<BlockPos> boundary = pos -> AlienTerritory.coversAction(level, district, pos);
            long settlement = district.claim().min().asLong();
            return urgent ? work.beginUrgent(level, boundary, settlement)
                    : work.begin(level, boundary, settlement);
        }

        @Override public boolean canContinueToUse() {
            return work.isWorking() && available();
        }

        @Override public void tick() {
            if (mob.level() instanceof ServerLevel level) {
                var district = district(level);
                if (district == null) {
                    work.stop();
                    return;
                }
                Predicate<BlockPos> boundary = pos -> AlienTerritory.coversAction(level, district, pos);
                if (urgent) work.beginUrgent(level, boundary, district.claim().min().asLong());
                work.advance(level, boundary);
            }
        }

        @Override public void stop() { work.stop(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }

    }

    private boolean belongsToMyGroup(PathfinderMob other) {
        var behavior = of(other);
        return sameGroup(behavior) && behavior.active() && !behavior.trading();
    }

    private boolean attacksMyGroup(Mob threat) {
        var victim = threat.getTarget();
        return victim == mob || victim instanceof PathfinderMob ally && sameGroup(of(ally));
    }

    boolean shouldRetreat(LivingEntity target, boolean retreating) {
        if (role == Role.GUARD || standsGround()) return false;
        return combat.shouldRetreat(target, retreating, this::belongsToMyGroup, this::attacksMyGroup);
    }

    private final class TerritoryDefense extends Goal {
        private LivingEntity target;
        private int nextLook, nextMove, nextHit, nextJudgment;
        private boolean retreat;

        TerritoryDefense() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override public boolean canUse() {
            if (!active() || mob.isBaby() || mob.isNoAi() || mob.tickCount < nextLook
                    || !(mob.level() instanceof ServerLevel level)) return false;
            nextLook = mob.tickCount + 10 + (mob.getId() & 7);
            target = ExchangeLaw.nearbyWanted(mob, level);
            if (target != null && !mob.isSleeping()) return true;
            var district = district(level);
            if (district == null || !district.claim().canRespondFrom(mob.blockPosition())) return false;
            var law = AlienSettlementLaw.get(level);
            target = law.target(level, district, mob);
            return target != null && (!mob.isSleeping() || law.wantedUntil(district, target.getUUID()) == Long.MAX_VALUE);
        }

        @Override public void start() {
            if (mob.isSleeping()) mob.stopSleeping();
            mob.setTarget(target);
            readyMeleeWeapon();
            if (mob instanceof AbstractVillager villager && villager.isTrading()) villager.setTradingPlayer(null);
            nextMove = nextJudgment = 0;
            retreat = false;
        }

        @Override public boolean canContinueToUse() {
            return target != null && wantsToDefend(target);
        }

        @Override public void tick() {
            if (!(mob.level() instanceof ServerLevel level) || !wantsToDefend(target)) return;
            // Caster effects may suspend movement while keeping the existing target and spell.
            if (!active()) {
                stopRangedAndDigging();
                return;
            }
            if (mob.getTarget() != target) mob.setTarget(target);
            if (mob.getTarget() != target) return;
            formation.engaged(target);
            mob.getLookControl().setLookAt(target, 30, 30);
            if (mob.tickCount >= nextJudgment) {
                boolean withdrawing = shouldRetreat(target, retreat);
                if (withdrawing && !retreat) {
                    mob.getNavigation().stop();
                    nextMove = mob.tickCount;
                }
                retreat = withdrawing;
                nextJudgment = mob.tickCount + 10;
            }
            boolean visible = NpcCombat.canNotice(mob, target);
            if (retreat) {
                stopRangedAndDigging();
                if (mob.tickCount >= nextMove) {
                    nextMove = mob.tickCount + 12;
                    if (withdraw(level, target, ResidentBehavior.this::withinTerritory)) return;
                }
                if ((!visible || mob.distanceToSqr(target) > 4) || !mob.getNavigation().isDone()) return;
            }
            if (visible && mob.distanceToSqr(target) <= 4 && NpcCombat.hasMeleeOpening(mob, target)) {
                if (!retreat && combat.digUnderTarget(level, target)) return;
                stopRangedAndDigging();
                mob.getNavigation().stop();
                if (mob.tickCount >= nextHit && !mob.swinging) {
                    readyMeleeWeapon();
                    mob.swing(InteractionHand.MAIN_HAND);
                    mob.doHurtTarget(target);
                    nextHit = mob.tickCount + 20;
                }
                return;
            }
            boolean replan = mob.tickCount >= nextMove;
            if (replan) nextMove = mob.tickCount + 12;
            pursue(level, target, replan);
        }

        @Override public void stop() {
            stopRangedAndDigging();
            formation.finish(ResidentBehavior.this::belongsToMyGroup, biological(), inventory());
            if (mob.getTarget() == target) mob.setTarget(null);
            mob.getNavigation().stop();
            target = null;
        }

        @Override public boolean requiresUpdateEveryTick() { return true; }
    }

    private final class RaisedTargetDefense extends Goal {
        private LivingEntity target;
        private int nextMove, lastSeen;

        RaisedTargetDefense() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override public boolean canUse() {
            var current = mob.getTarget();
            if (!active() || mob.isSleeping() || !canEngage(current)) return false;
            target = current;
            nextMove = 0;
            lastSeen = mob.tickCount;
            return true;
        }

        private boolean canEngage(@Nullable LivingEntity current) {
            return legalTarget(current) && (NpcCombat.isRaised(mob, current)
                    || role != Role.CASTER && combat.inBowRange(current) && combat.hasUsableBow()
                    && !combat.shouldCloseForMelee(current))
                    && (mob.distanceToSqr(current) > 4
                        || mob.level() instanceof ServerLevel level && combat.canDigUnderTarget(level, current))
                    && (role == Role.GUARD || standsGround() || mob.getHealth() > mob.getMaxHealth() * .35f);
        }

        @Override public boolean canContinueToUse() {
            var current = mob.getTarget();
            return (current == null || current == target) && canEngage(target)
                    && (NpcCombat.canSee(mob, target) || combat.diggingFor(target)
                    || mob.tickCount - lastSeen < NpcCombat.RAISED_TARGET_MEMORY_TICKS);
        }

        @Override public void tick() {
            if (!active() || !(mob.level() instanceof ServerLevel level)) {
                stopRangedAndDigging();
                return;
            }
            if (NpcCombat.canSee(mob, target)) lastSeen = mob.tickCount;
            if (mob.getTarget() == null) mob.setTarget(target);
            if (mob.getTarget() != target) return;
            formation.engaged(target);
            mob.getLookControl().setLookAt(target, 30, 30);
            boolean replan = mob.tickCount >= nextMove;
            if (replan) nextMove = mob.tickCount + 12;
            pursue(level, target, replan);
        }

        @Override public void stop() {
            stopRangedAndDigging();
            formation.finish(ResidentBehavior.this::belongsToMyGroup, biological(), inventory());
            target = null;
        }

        @Override public boolean requiresUpdateEveryTick() { return true; }
    }

    private final class Defend extends Goal {
        private final boolean respondToThreatsOnly;
        private LivingEntity target;
        private int nextLook, lastSeen, nextMove, nextHit, nextJudgment;
        private boolean retreat;

        Defend(boolean respondToThreatsOnly) {
            this.respondToThreatsOnly = respondToThreatsOnly;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override public boolean canUse() {
            if (!active() || mob.isSleeping() || respondToThreatsOnly && mob.getTarget() != null
                    || mob.tickCount < nextLook || !(mob.level() instanceof ServerLevel level)) return false;
            nextLook = mob.tickCount + 10 + (mob.getId() & 7);
            var attacker = mob.getLastHurtByMob();
            target = null;
            if (mob.tickCount - mob.getLastHurtByMobTimestamp() <= 120 && legalTarget(attacker)
                    && (!(attacker instanceof Player) || district(level) == null || mob.distanceToSqr(attacker) <= 16)) {
                if (NpcCombat.canNotice(mob, attacker)) target = attacker;
                else mob.getLookControl().setLookAt(attacker, 30, 30);
            }
            if (target == null) {
                // The first passive wide scan is expensive if a whole district
                // has just loaded. Do not defer a retaliation or a law alert.
                if (attacker==null && mob.tickCount<(mob.getId()&7)) {
                    nextLook=0;
                    return false;
                }
                boolean resting = role == Role.CIVILIAN && ResidentRest.night(level);
                boolean armedAtRange = !respondToThreatsOnly && !resting && combat.hasUsableBow();
                var area = mob.getBoundingBox().inflate(NpcSight.VIEW_RANGE);
                // A single spatial query for both ally distress and direct threats.
                var nearby = level.getEntitiesOfClass(Mob.class, area, other -> other != mob
                        && (other.getTarget() != null || threatening(other, armedAtRange, resting)));
                if (nearby.isEmpty()) return false;
                target = combat.supportTarget(nearby, ResidentBehavior.this::belongsToMyGroup, other -> legalTarget(other)
                        && (other instanceof Enemy || wantsToDefend(other)));
                if (target == null) {
                    double best = Double.POSITIVE_INFINITY;
                    for (var other : nearby) {
                        double distance = mob.distanceToSqr(other);
                        if (distance >= best || other.getTarget() != null && !threatening(other, armedAtRange, resting)
                                || !legalTarget(other) || !NpcCombat.canNotice(mob, other)) continue;
                        target = other;
                        best = distance;
                    }
                }
            }
            return target != null;
        }

        private boolean threatening(Mob other, boolean armedAtRange, boolean resting) {
            if (!resting && respondingToPatrol(other)) return true;
            if (NpcCombat.isStealthyThief(other)) return true;
            if (attacksMyGroup(other)) return true;
            if (respondToThreatsOnly) return false;
            if (mob instanceof Resident resident && resident.recognizesEnemy(other)) return true;
            if (resting) return false;
            int interceptRadius = role == Role.MACHINE ? MACHINE_DEFENSE_RANGE : NpcSight.VIEW_RANGE;
            return other instanceof Enemy && (!(other instanceof NeutralMob neutral) || neutral.isAngryAt(mob))
                    && (NpcCombat.inReachOfPursuit(mob, other, interceptRadius)
                    || armedAtRange && combat.inBowRange(other));
        }

        @Override public void start() {
            mob.setTarget(target);
            readyMeleeWeapon();
            if (mob instanceof AbstractVillager villager && villager.isTrading()) villager.setTradingPlayer(null);
            lastSeen = mob.tickCount;
            nextMove = nextJudgment = 0;
            retreat = false;
        }

        @Override public boolean canContinueToUse() {
            if (!active() || !legalTarget(target) || mob.getTarget() != target) return false;
            int memory = NpcCombat.isStealthyThief(target) ? NpcCombat.THIEF_SIGHT_MEMORY_TICKS
                    : NpcCombat.isRaised(mob, target) ? NpcCombat.RAISED_TARGET_MEMORY_TICKS : 40;
            return NpcCombat.canSee(mob, target) || combat.diggingFor(target) || mob.tickCount - lastSeen < memory;
        }

        @Override public void tick() {
            if (mob.getTarget() != target) return;
            formation.engaged(target);
            if (NpcCombat.canSee(mob, target)) lastSeen = mob.tickCount;
            if (mob.tickCount >= nextJudgment) {
                boolean withdrawing = role == Role.MACHINE || shouldRetreat(target, retreat);
                if (withdrawing && !retreat) {
                    mob.getNavigation().stop();
                    nextMove = mob.tickCount;
                }
                retreat = withdrawing;
                nextJudgment = mob.tickCount + 10;
            }
            mob.getLookControl().setLookAt(target, 30, 30);
            boolean replan = mob.tickCount >= nextMove;
            if (replan) nextMove = mob.tickCount + 12;
            if (!(mob.level() instanceof ServerLevel level)) return;
            if (retreat) {
                stopRangedAndDigging();
                if (replan && withdraw(level, target, mob::isWithinRestriction)) return;
                if (!mob.getNavigation().isDone()) return;
            }
            if (mob.distanceToSqr(target) <= 4 && NpcCombat.canNotice(mob, target) && NpcCombat.hasMeleeOpening(mob, target)) {
                if (!retreat && combat.digUnderTarget(level, target)) return;
                stopRangedAndDigging();
                mob.getNavigation().stop();
                if (mob.tickCount >= nextHit && !mob.swinging) {
                    readyMeleeWeapon();
                    mob.swing(InteractionHand.MAIN_HAND);
                    mob.doHurtTarget(target);
                    nextHit = mob.tickCount + 20;
                }
            } else if (!retreat) {
                pursue(level, target, replan);
            }
        }

        @Override public void stop() {
            stopRangedAndDigging();
            formation.finish(ResidentBehavior.this::belongsToMyGroup, biological(), inventory());
            if (mob.getTarget() == target) mob.setTarget(null);
            mob.getNavigation().stop();
            target = null;
        }

        @Override public boolean requiresUpdateEveryTick() { return true; }
    }
}
