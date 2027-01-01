package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.storage.NpcDiagnosis;
import cn.minerealms.ImmersiveAstra.storage.NpcLifeMap;
import cn.minerealms.ImmersiveAstra.storage.NpcSupplyLesson;
import cn.minerealms.ImmersiveAstra.storage.NpcErrand;
import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.crew.CrewSystems;
import cn.minerealms.ImmersiveAstra.diplomacy.Envoys;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity;
import cn.minerealms.ImmersiveAstra.freight.OrbitalFerry;
import cn.minerealms.ImmersiveAstra.frontier.raid.StarRaider;
import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeGuard;
import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeMerchant;
import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeLaw;
import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeSecurity;
import cn.minerealms.ImmersiveAstra.frontier.exchange.NpcSight;
import cn.minerealms.ImmersiveAstra.storage.NpcAid;
import cn.minerealms.ImmersiveAstra.storage.NpcFormation;
import cn.minerealms.ImmersiveAstra.storage.NpcLoot;
import cn.minerealms.ImmersiveAstra.storage.NpcPassage;
import cn.minerealms.ImmersiveAstra.storage.NpcStoragePath;
import cn.minerealms.ImmersiveAstra.storage.NpcFarm;
import cn.minerealms.ImmersiveAstra.storage.NpcFuse;
import cn.minerealms.ImmersiveAstra.storage.NpcKitchen;
import cn.minerealms.ImmersiveAstra.storage.NpcMeals;
import cn.minerealms.ImmersiveAstra.storage.NpcMedicine;
import cn.minerealms.ImmersiveAstra.storage.NpcStorageLids;
import cn.minerealms.ImmersiveAstra.environment.Habitats;
import cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

@EventBusSubscriber(modid = Astra.MOD_ID)
public final class ResidentBehavior {
    public interface Resident {
        @Nullable ResidentBehavior residentBehavior();
        default boolean onPersonalErrand() { return false; }
        default boolean protectsTerritory() { return true; }
        default void witnessedTrespass(Player player) {}
        default int territoryLeaderPriority() { return 0; }
        @Nullable default Species leadershipSpecies() { return null; }
        default boolean standsGround() { return false; }
        default boolean recognizesEnemy(LivingEntity other) { return false; }
        default boolean mayPursueInTerritory(LivingEntity target) { return true; }
    }

    public enum Species { PROXIMA_ANT, PROXIMA_FUNGI, EUROPA_MEDUSAN }
    public enum Community { LUNAR, MARTIAN, MERCURY, PROXIMA, PROXIMA_FUNGI, VENUS, VENUS_CHOIR, EUROPA }
    public enum Role { CIVILIAN, CLERK, GUARD, MACHINE, CASTER, TERRITORY_ONLY }

    private static final int REACH = 8;
    private static final double INTERACTION = 2.75;
    private static final String SUPPLIES = "AstraResidentItems";
    private final PathfinderMob mob;
    private final Community community;
    private final Role role;
    private final BooleanSupplier active;
    private final NpcAid<PathfinderMob> aid;
    private final ResidentSocial learning;
    private final NpcFormation formation;
    final NpcFuse fuse;
    private SimpleContainer supplies;
    private int useAgain, recoveredAfter, lastInjury;
    private UUID trespasser;
    private long alertUntil;
    private AlienTerritory.Claim claim;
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
        aid = new NpcAid<>(mob, PathfinderMob.class, other -> of(other).aid);
        learning = new ResidentSocial(mob);
        formation = new NpcFormation(mob);
        fuse = new NpcFuse(mob);
    }

    public void install(GoalSelector goals, int carePriority) {
        goals.addGoal(-2, new AvoidBlast());
        if (role == Role.TERRITORY_ONLY) return;
        if (role == Role.CIVILIAN || role == Role.CLERK || role == Role.MACHINE) {
            goals.addGoal(1, new Defend());
            if (mob.getNavigation() instanceof GroundPathNavigation ground) {
                ground.setCanOpenDoors(true);
                goals.addGoal(2, new OpenDoorGoal(mob, true));
            }
        }
        if (role == Role.CIVILIAN) goals.addGoal(2, new ResidentRest(mob,
                () -> active() && mob.getTarget() == null && !trading() && ResidentRest.night(mob.level()),
                this::claimBed));
        goals.addGoal(carePriority, new SuppliesRun());
        if (biological() && role != Role.CASTER) {
            farming = new AlienFarming(mob, this);
            goals.addGoal(carePriority + 1, farming);
        }
    }

    @Nullable static ResidentBehavior of(PathfinderMob mob) {
        return mob instanceof Resident resident ? resident.residentBehavior() : null;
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

    public boolean civilian() {
        return role != Role.MACHINE && role != Role.GUARD && community != Community.PROXIMA_FUNGI
                && community != Community.VENUS_CHOIR;
    }

    boolean active() { return active.getAsBoolean() && !ExchangeSecurity.staff(mob); }
    Community community() { return community; }
    Role role() { return role; }
    boolean availableForFarming() { return active() && biological() && role != Role.CASTER && !trading() && !busy; }
    public boolean busy() { return busy; }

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

    void report(Player player) {
        trespasser = player.getUUID();
        alertUntil = mob.level().getGameTime() + 240;
        if (mob instanceof Resident resident) resident.witnessedTrespass(player);
        if ((role == Role.GUARD || role == Role.CASTER) && mob.getTarget() == null && legalTarget(player)) mob.setTarget(player);
    }

    public boolean reportedPlayer(Player player) { return player.getUUID().equals(trespasser); }

    public boolean wantsToDefend(Player player) {
        if (!(mob.level() instanceof ServerLevel level) || player.level() != level || mob.isAlliedTo(player)) return false;
        if (ExchangeLaw.hostile(player) && mob.distanceToSqr(player) <= NpcSight.VIEW_RANGE * NpcSight.VIEW_RANGE) return true;
        if (!reportedPlayer(player) || level.getGameTime() >= alertUntil || !legalTarget(player)) return false;
        var territory = claim(level);
        return territory != null && territory.contains(player.blockPosition());
    }

    public static boolean withinCombatRestriction(PathfinderMob mob, LivingEntity target) {
        return mob.isWithinRestriction(target.blockPosition())
                && (!(mob instanceof Resident resident) || resident.mayPursueInTerritory(target));
    }

    private boolean legalTarget(@Nullable LivingEntity target) {
        return target != null && target.isAlive() && target.level() == mob.level()
                && (!(target instanceof net.minecraft.world.entity.Mob other) || !ThreatPolicy.protectedMob(other))
                && (!(target instanceof net.minecraft.server.level.ServerPlayer sponsor)
                    || !cn.minerealms.ImmersiveAstra.diplomacy.Envoys.protectedFrom(sponsor, mob))
                && EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(target)
                && !mob.isAlliedTo(target) && withinCombatRestriction(mob, target)
                && mob.distanceToSqr(target) <= REACH * REACH
                && (!(target instanceof PathfinderMob resident) || !sameGroup(of(resident)));
    }

    SimpleContainer inventory() {
        if (mob instanceof AbstractVillager villager) return villager.getInventory();
        if (supplies == null) {
            supplies = new SimpleContainer(8);
            supplies.fromTag(mob.getPersistentData().getList(SUPPLIES, Tag.TAG_COMPOUND), mob.registryAccess());
            supplies.addListener(changed -> mob.getPersistentData().put(SUPPLIES, supplies.createTag(mob.registryAccess())));
        }
        return supplies;
    }

    private static boolean weapon(ItemStack stack) {
        return stack.getItem() instanceof ArmorItem || stack.getItem() instanceof SwordItem
                || stack.getItem() instanceof AxeItem || stack.getItem() instanceof TridentItem;
    }

    private boolean gear(ItemStack stack) {
        // A caster keeps its issued focus. It can still put on armor.
        return biological() && (role == Role.CASTER ? stack.getItem() instanceof ArmorItem : weapon(stack));
    }

    private boolean valuable(ItemStack stack) {
        return biological() && (weapon(stack) || stack.is(Tags.Items.GEMS) || stack.is(Items.ENCHANTED_BOOK)
                || stack.is(Items.GOLD_INGOT) || stack.is(Items.ENCHANTED_GOLDEN_APPLE));
    }

    private boolean acceptsDrop(ItemStack stack) {
        return (valuable(stack) || (biological() ? NpcMedicine.safeFood(stack, mob) || NpcMedicine.healingPotion(stack)
                || NpcFarm.supply(stack) || NpcKitchen.supply(mob, stack)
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
        return biological() ? NpcMedicine.gearSlot(box, mob, this::gear, inventory()::canAddItem) : -1;
    }

    private boolean equip(Container box) {
        int slot = equipmentSlot(box);
        if (slot < 0) return false;
        var stack = box.removeItem(slot, 1);
        var equipment = mob.getEquipmentSlotForItem(stack);
        var previous = mob.getItemBySlot(equipment);
        if (!previous.isEmpty()) inventory().addItem(previous);
        mob.setItemSlot(equipment, stack);
        mob.setDropChance(equipment, 2);
        box.setChanged();
        return true;
    }

    // Exchange staff keep their own posts and inventory rules. They can
    // witness a transfer without acquiring a resident job or access to stock.
    public static boolean canObserve(PathfinderMob mob) {
        return of(mob) != null || mob instanceof ExchangeGuard || mob instanceof ExchangeMerchant;
    }

    @Nullable static ResidentSocial social(PathfinderMob mob) {
        return canObserve(mob) ? new ResidentSocial(mob) : null;
    }

    /** The shared consent gate used by optional transport and work integrations. */
    public static boolean volunteer(PathfinderMob mob) {
        var mind = of(mob);
        return mind != null && mind.community != Community.PROXIMA_FUNGI
                && mind.active() && mind.freeForHandoff() && !mob.isBaby() && mob.isAlive()
                && !mob.isSleeping() && mob.getTarget() == null;
    }

    /** A pressure source may be a station room, a sealed cabin, or a transfer vehicle. */
    public static boolean habitable(LivingEntity entity) {
        if (entity == null || !(entity.level() instanceof ServerLevel level)) return false;
        var vehicle = entity.getVehicle();
        if (vehicle instanceof LunarCraftEntity craft && craft.habitableCabin()
                || vehicle instanceof cn.minerealms.ImmersiveAstra.hv.FlightRocket rocket && rocket.habitableCabin()
                || vehicle instanceof OrbitalFerry ferry && !ferry.freighter()
                || vehicle instanceof ElevatorCabinEntity cabin && !cabin.cargo()
                || entity instanceof ServerPlayer player && CrewSystems.supplied(player)) return true;
        return StationSystems.breathable(level, BlockPos.containing(entity.getEyePosition()));
    }

    /** Exchange staff have no resident mind but still answer for what they saw. */
    public static String conversation(PathfinderMob mob, ServerPlayer player, String topic) {
        if (!volunteer(mob) && !(mob instanceof ExchangeGuard || mob instanceof ExchangeMerchant)) return "";
        var memory = social(mob);
        return memory == null ? "" : ResidentTalk.answer(memory, player, topic);
    }

    public static String interview(PathfinderMob mob) {
        return volunteer(mob) ? ResidentTalk.report(social(mob)) : "";
    }

    /** Consumes one accepted item; it never changes the resident's orders. */
    public static boolean sponsor(PathfinderMob mob, ItemStack sample) {
        return sample != null && volunteer(mob) && ResidentTalk.sponsor(mob, sample);
    }

    boolean canShareFood() { return active() && biological() && role != Role.TERRITORY_ONLY; }

    public boolean freeForHandoff() {
        return active() && free() && !trading();
    }

    boolean free() {
        return (!(mob instanceof Resident resident) || !resident.onPersonalErrand())
                && (active() || ExchangeSecurity.staff(mob)) && !busy && !aid.assigned()
                && (farming == null || !farming.working()) && !fuse.live();
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void rememberAttack(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post event) {
        if (event.getNewDamage() <= 0 || !(event.getEntity() instanceof Mob victim)
                || !(victim.level() instanceof ServerLevel level) || !(event.getSource().getEntity() instanceof LivingEntity attacker)
                || event.getSource().is(net.minecraft.world.damagesource.DamageTypes.THORNS)) return;
        if (attacker instanceof ServerPlayer player) Envoys.assault(player, victim);
        if (!(victim instanceof PathfinderMob mob)) return;
        var memory = social(mob);
        if (memory != null) memory.offended(level, attacker);
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void rememberLoss(net.neoforged.neoforge.event.entity.living.LivingDeathEvent event) {
        if (!(event.getEntity() instanceof PathfinderMob lost) || !(lost.level() instanceof ServerLevel level)) return;
        var memory = social(lost);
        if (memory != null) memory.loss(level);
    }

    @SubscribeEvent
    public static void traded(net.neoforged.neoforge.event.entity.player.TradeWithVillagerEvent event) {
        var memory = social(event.getAbstractVillager());
        if (memory != null && event.getEntity() instanceof ServerPlayer player) memory.traded(player);
    }

    @SubscribeEvent
    public static void hearFuse(EntityJoinLevelEvent event) {
        if (event.isCanceled() || !(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof PrimedTnt tnt)) return;
        for (var resident : NpcFuse.listeners(level, tnt, PathfinderMob.class)) {
            var mind = of(resident);
            if (mind != null) mind.fuse.heard(tnt);
        }
    }

    @SubscribeEvent
    public static void hearExplosion(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var center = event.getExplosion().center();
        for (var resident : level.getEntitiesOfClass(PathfinderMob.class, new AABB(center, center).inflate(NpcFuse.RANGE),
                other -> other.isAlive() && of(other) != null)) {
            if (resident.distanceToSqr(center) > NpcFuse.RANGE * NpcFuse.RANGE) continue;
            if (resident.isSleeping()) resident.stopSleeping();
            resident.getLookControl().setLookAt(center.x, center.y, center.z, 30, 30);
        }
    }

    @SubscribeEvent
    public static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof PathfinderMob mob) || !(mob.level() instanceof ServerLevel level)
                || mob.isNoAi() || !mob.isAlive()) return;
        if (mob.tickCount % 20 != (mob.getId() & 15)) {
            if ((mob.tickCount&1)==0 && (mob instanceof Resident || mob instanceof ExchangeGuard || mob instanceof ExchangeMerchant))
                NpcLifeMap.moving(mob);
            return;
        }
        var mind = of(mob);
        if (mind!=null || mob instanceof ExchangeGuard || mob instanceof ExchangeMerchant)
            NpcLifeMap.tick(mob);
        if (mind != null) {
            if (mind.active() && !mind.trading() && mob.getTarget()==null && !mob.isSleeping()
                    && NpcLifeMap.leisure(mob,6)) {
                for (var peer:level.getEntitiesOfClass(PathfinderMob.class,mob.getBoundingBox().inflate(3),
                        p->p!=mob && p instanceof Resident)) {
                    var tutor=of(peer);
                    if (tutor!=null && tutor.active() && !tutor.trading() && mind.sameGroup(tutor)
                            && NpcLifeMap.consult(mob,peer)) break;
                }
            }
        }
        if (mind != null && mind.active()) {
            ColonyLeadership.tick(level, mob, mind);
            if (mind.aid.assigned() || NpcLifeMap.routine(mob)) mind.tickSupplies(level);
        }
        if (mob.tickCount >= 80 && NpcLifeMap.leisure(mob,4)) {
            var memory = social(mob);
            if (memory != null) memory.idle(level);
        }
    }

    private void tickSupplies(ServerLevel level) {
        if (role == Role.TERRITORY_ONLY) return;
        if (lastInjury != mob.getLastHurtByMobTimestamp() || mob.getTarget() != null || !needsCare()) recoveredAfter = 0;
        else if ((recoveredAfter += 20) >= 600) {
            mob.heal(1);
            recoveredAfter = 0;
        }
        lastInjury = mob.getLastHurtByMobTimestamp();
        if (mob.isSleeping() || trading()) return;
        if (biological() && !aid.assigned() && mob.getTarget() == null) NpcMeals.tick(mob, inventory(), -1, amount -> {});
        boolean critical = mob.getHealth() <= mob.getMaxHealth() * .4f;
        boolean treated = (!aid.assigned() || critical) && treat(inventory());
        equip(inventory());
        // Under attack, use only the supplies already within arm's reach.
        if (!treated && critical && mob.getTarget() != null && needsCare() && EventHooks.canEntityGrief(level, mob)) {
            for (var pos : boxes(level).stream().limit(4).toList()) {
                if (!reaches(level, pos)) continue;
                var box = storage(level, pos, true);
                if (box != null && treat(box)) {
                    NpcStorageLids.open(level, pos, mob);
                    break;
                }
            }
        }
        if (mob.getTarget() instanceof Player player && (role == Role.GUARD || role == Role.CASTER)
                && reportedPlayer(player) && player != mob.getLastHurtByMob() && !wantsToDefend(player)) mob.setTarget(null);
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
        NpcSupplyLesson.sort(mob,found,needsCare(),pos->NpcDiagnosis.rank(mob,pos));
        return found;
    }

    private static boolean unlocked(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity container))
            return false;
        var data = container.saveWithoutMetadata(level.registryAccess());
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
        for (int i = 0; i < box.getContainerSize(); i++) {
            var stored=box.getItem(i);
            if (stored.isEmpty()) return true;
            if (stored.getCount()>=Math.min(box.getMaxStackSize(),stored.getMaxStackSize())) continue;
            if (inventory().hasAnyMatching(stack->valuable(stack) && ItemStack.isSameItemSameComponents(stack,stored)))
                return true;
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

    private final class AvoidBlast extends Goal {
        AvoidBlast() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() { return active() && fuse.live(); }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void tick() { fuse.flee((ServerLevel) mob.level()); }
        @Override public void stop() { fuse.stop(); }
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
                    && helper.freeForHandoff() && !helper.needsCare() ? helper.inventory() : null;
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
            boolean allowed = EventHooks.canEntityGrief(level, mob);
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
            patient = aid.select(level, true, this::eligible, learning::careCost, learning,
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
                    }, point -> Math.sqrt(point.distToCenterSqr(mob.position())) + .23 * NpcStoragePath.delay(level, mob, point)
                            + NpcStoragePath.floorCost(mob.position(), point) + NpcPassage.estimate(mob,point) + NpcSupplyLesson.rank(mob,point,true) + NpcErrand.cost(mob,point,purpose));
            int attempts = 0;
            for (var at : choices) {
                if (!reaches(level, at)) {
                    if (progress.deferred(level, mob, at) || attempts++ >= 3) continue;
                    var approach = NpcStoragePath.approach(level, mob, at);
                    if (approach == null || !approach.canReach() || approach.isDone()) {
                        progress.failed(level, mob, at);
                        if (!progress.congested(at)) NpcSupplyLesson.blocked(mob,at);
                        if (cn.minerealms.ImmersiveAstra.storage.NpcWayfinder.pending(mob,at)) continue;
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
                double stairs = NpcStoragePath.floorCost(mob.position(), point);
                ranked.add(new Stop(point,Math.sqrt(point.distToCenterSqr(mob.position())) + NpcDiagnosis.extra(mob,point)+.23*delay+stairs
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
                NpcDiagnosis.failed(mob,pos);
            }
            return false;
        }

        private boolean plan(BlockPos pos, int distance) {
            var candidate = mob.getNavigation().createPath(pos, distance);
            if (candidate == null || !candidate.canReach())
                candidate = cn.minerealms.ImmersiveAstra.storage.NpcWayfinder.detour(mob,pos,distance);
            if (candidate == null || !candidate.canReach() || candidate.isDone()) {
                if (mob.onGround() && !pos.closerThan(mob.blockPosition(),3)) NpcDiagnosis.failed(mob,pos);
                return false;
            }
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
            if (route != null && !mob.getNavigation().moveTo(route, .85)) {
                if (box != null) NpcDiagnosis.failed(mob,box);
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
                            if (box != null) NpcDiagnosis.failed(mob,box);
                            NpcErrand.fail(mob,box,purpose,true);
                            NpcSupplyLesson.blocked(mob,box);
                        }
                    }
                    return;
                }
                progress.clear();
                NpcDiagnosis.arrived(mob,box);
                if (!EventHooks.canEntityGrief(level, mob) || !local(box)) { done = true; return; }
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
                        social(patient).aidedBy(mob, mob.tickCount + 145 - deadline);
                        mob.getLookControl().setLookAt(patient);
                        mob.swing(InteractionHand.MAIN_HAND);
                    } else callForSupplies();
                    done = true;
                } else if (!aid.approach(level, patient, true)) done = true;
            } else if (drop != null) {
                if (mob.distanceToSqr(drop) <= 3 && mob.hasLineOfSight(drop)
                        && EventHooks.canEntityGrief(level, mob)) {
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
            if (route != null && !mob.getNavigation().moveTo(route, .85)) {
                if (box != null) NpcDiagnosis.failed(mob,box);
                done = true;
            }
        }

        @Override public void stop() {
            busy = false;
            learnedShelf = null;
            if (box != null && mob.tickCount >= deadline && calm() && mob.level().hasChunkAt(box))
                NpcDiagnosis.failed(mob,box);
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
        if (!biological()) return false;
        if (role != Role.CASTER && !weapon(mob.getMainHandItem())) return true;
        for (var slot : EquipmentSlot.values()) {
            if (slot.isArmor() && mob.getItemBySlot(slot).isEmpty()) return true;
        }
        return false;
    }

    private boolean belongsToMyGroup(PathfinderMob other) {
        var behavior = of(other);
        return sameGroup(behavior) && behavior.active() && !behavior.trading();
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
        social(patient).aidedBy(mob, 0);
        mob.getLookControl().setLookAt(patient);
        mob.swing(InteractionHand.MAIN_HAND);
        return true;
    }

    private final class Defend extends Goal {
        private LivingEntity target;
        private int nextLook, lastSeen, nextMove, nextHit;
        private boolean retreat, enforcing;

        Defend() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override public boolean canUse() {
            if (!active() || mob.isSleeping() || mob.tickCount < nextLook || !(mob.level() instanceof ServerLevel level))
                return false;
            nextLook = mob.tickCount + 10 + (mob.getId() & 7);
            var wanted = ExchangeLaw.nearbyWanted(mob, level);
            var attacker = mob.getLastHurtByMob();
            var player = trespasser == null ? null : level.getPlayerByUUID(trespasser);
            enforcing = false;
            if (wanted != null && wantsToDefend(wanted)) {
                target = wanted;
                enforcing = true;
            }
            else if (mob.tickCount - mob.getLastHurtByMobTimestamp() <= 120 && legalTarget(attacker)
                    && mob.hasLineOfSight(attacker)) target = attacker;
            else if (player != null && wantsToDefend(player) && mob.hasLineOfSight(player)) {
                target = player;
                enforcing = true;
            }
            else if (attacker==null && mob.tickCount<(mob.getId()&7)) {
                // Stagger only the first passive search, after checking alarms.
                nextLook=0;
                return false;
            }
            else target = level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(6, 3, 6),
                            other -> other != mob && threatening(other) && legalTarget(other) && mob.hasLineOfSight(other))
                    .stream().min(Comparator.comparingDouble(mob::distanceToSqr)).orElse(null);
            return target != null;
        }

        private boolean threatening(Mob other) {
            if (respondingToPatrol(other)) return true;
            if (mob instanceof Resident resident && resident.recognizesEnemy(other)) return true;
            var victim = other.getTarget();
            if (victim == mob || victim instanceof PathfinderMob ally && sameGroup(of(ally))) return true;
            return other instanceof Enemy && mob.distanceToSqr(other) <= 16
                    && (!(other instanceof NeutralMob neutral) || neutral.isAngryAt(mob));
        }

        @Override public void start() {
            mob.setTarget(target);
            formation.engaged(target);
            if (mob instanceof AbstractVillager villager && villager.isTrading()) villager.setTradingPlayer(null);
            lastSeen = mob.tickCount;
            nextMove = 0;
            retreat = false;
        }

        @Override public boolean canContinueToUse() {
            return active() && (enforcing ? target instanceof Player player && wantsToDefend(player) : legalTarget(target))
                    && (mob.hasLineOfSight(target) || mob.tickCount - lastSeen < 40);
        }

        @Override public void tick() {
            if (mob.hasLineOfSight(target)) lastSeen = mob.tickCount;
            double danger = target.getAttribute(Attributes.ATTACK_DAMAGE) == null ? 0
                    : target.getAttributeValue(Attributes.ATTACK_DAMAGE);
            retreat = !(mob instanceof Resident resident && resident.standsGround())
                    && (role == Role.MACHINE || mob.getHealth() <= mob.getMaxHealth() * (retreat ? .55 : .35)
                    || danger >= mob.getHealth());
            mob.getLookControl().setLookAt(target, 30, 30);
            if (!retreat && mob.level() instanceof ServerLevel level
                    && formation.survey(level, target, ResidentBehavior.this::belongsToMyGroup,
                        ResidentBehavior.this::canGiveFieldAid, ResidentBehavior.this::fieldAid,
                        aid::cover, mob::isWithinRestriction)) return;
            if (!retreat && mob.distanceToSqr(target) <= 4 && mob.hasLineOfSight(target)) {
                mob.getNavigation().stop();
                if (mob.tickCount >= nextHit) {
                    mob.swing(InteractionHand.MAIN_HAND);
                    mob.doHurtTarget(target);
                    nextHit = mob.tickCount + 20;
                }
            } else if (mob.tickCount >= nextMove) {
                nextMove = mob.tickCount + 12;
                if (retreat) {
                    var escape = DefaultRandomPos.getPosAway(mob, 7, 3, target.position());
                    if (escape != null) {
                        var pos = BlockPos.containing(escape);
                        if (mob.level().hasChunkAt(pos) && mob.level().getFluidState(pos).isEmpty()
                                && mob.level().getBlockState(pos.below()).isFaceSturdy(mob.level(), pos.below(), Direction.UP))
                            mob.getNavigation().moveTo(escape.x, escape.y, escape.z, 1.2);
                    }
                } else if (!formation.approach((ServerLevel) mob.level(), target, mob::isWithinRestriction))
                    mob.getNavigation().moveTo(target, 1.1);
            }
        }

        @Override public void stop() {
            formation.finish(ResidentBehavior.this::belongsToMyGroup, biological(), inventory());
            if (mob.getTarget() == target) mob.setTarget(null);
            mob.getNavigation().stop();
            target = null;
        }

        @Override public boolean requiresUpdateEveryTick() { return true; }
    }
}
