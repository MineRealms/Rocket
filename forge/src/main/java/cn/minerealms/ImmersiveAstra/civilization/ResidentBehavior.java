package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.storage.NpcAid;
import cn.minerealms.ImmersiveAstra.storage.NpcCombat;
import cn.minerealms.ImmersiveAstra.storage.NpcLoadout;
import cn.minerealms.ImmersiveAstra.storage.NpcMedicine;
import cn.minerealms.ImmersiveAstra.storage.NpcStorageLids;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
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
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.BowItem;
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
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = IA.MODID)
public final class ResidentBehavior {
    public interface Resident {
        @Nullable ResidentBehavior residentBehavior();
        default int territoryLeaderPriority() { return 0; }
        @Nullable default Species leadershipSpecies() {
            var behavior = residentBehavior();
            if (behavior == null || behavior.role == Role.MACHINE || behavior.role == Role.GUARD) return null;
            return behavior.community.species;
        }
        default boolean standsGround() { return false; }
        default boolean recognizesEnemy(LivingEntity other) { return false; }
        default boolean mayPursueInTerritory(Player target) { return true; }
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

    private static final int REACH = 8;
    private static final int CIVILIAN_WATCH_RADIUS = 16;
    private static final double INTERACTION = 2.75;
    private static final String SUPPLIES = "AstraResidentItems";
    private final PathfinderMob mob;
    private final Community community;
    private final Role role;
    private final BooleanSupplier active;
    private final NpcAid<PathfinderMob> aid;
    private final NpcCombat combat;
    private SimpleContainer supplies;
    private int useAgain, recoveredAfter, lastInjury;
    private AlienTerritory.Claim claim;
    private long nextClaim;
    private BlockPos claimCenter;
    private boolean busy;

    public ResidentBehavior(PathfinderMob mob, Community community, Role role) {
        this(mob, community, role, () -> true);
    }

    public ResidentBehavior(PathfinderMob mob, Community community, Role role, BooleanSupplier active) {
        this.mob = mob;
        this.community = community;
        this.role = role;
        this.active = active;
        aid = new NpcAid<>(mob, PathfinderMob.class, other -> of(other).aid);
        combat = new NpcCombat(mob, () -> List.of(inventory()), this::mayClearObstruction);
    }

    public void install(GoalSelector goals, int carePriority) {
        goals.addGoal(0, new TerritoryDefense());
        if (role == Role.CASTER || role == Role.GUARD || role == Role.TERRITORY_ONLY)
            goals.addGoal(0, new RaisedTargetDefense());
        if (role == Role.TERRITORY_ONLY) {
            goals.addGoal(1, new Defend(true));
            return;
        }
        if (mob.getNavigation() instanceof GroundPathNavigation ground) {
            ground.setCanOpenDoors(true);
            goals.addGoal(2, new OpenDoorGoal(mob, true));
        }
        if (role == Role.CIVILIAN || role == Role.CLERK || role == Role.MACHINE) {
            goals.addGoal(1, new Defend(false));
        }
        if (role == Role.CIVILIAN) goals.addGoal(2, new ResidentRest(mob,
                () -> active() && mob.getTarget() == null && !trading() && ResidentRest.night(mob.level()),
                this::claimBed));
        goals.addGoal(carePriority, new SuppliesRun());
    }

    @Nullable static ResidentBehavior of(PathfinderMob mob) {
        return mob instanceof Resident resident ? resident.residentBehavior() : null;
    }

    @SubscribeEvent
    public static void equipNewResidents(MobSpawnEvent.FinalizeSpawn event) {
        if (event.getEntity() instanceof PathfinderMob mob) equipResident(mob);
    }

    @SubscribeEvent
    public static void equipReturningResidents(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() && !event.getLevel().isClientSide() && event.getEntity() instanceof PathfinderMob mob)
            equipResident(mob);
    }

    private static void equipResident(PathfinderMob mob) {
        if (!(mob instanceof Resident resident)) return;
        var behavior = of(mob);
        if (behavior == null || behavior.community == Community.LUNAR || !behavior.biological()
                || resident.leadershipSpecies() == null) return;
        NpcLoadout.equip(mob, resident.standsGround(), behavior.role != Role.CASTER);
    }

    boolean active() { return active.getAsBoolean(); }
    public boolean busy() { return busy; }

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
    boolean biological() { return role != Role.CLERK && role != Role.MACHINE && role != Role.GUARD; }

    boolean sameGroup(ResidentBehavior other) {
        if (other == null || other.community != community || mob.level() != other.mob.level()) return false;
        if (!(mob.level() instanceof ServerLevel level)) return false;
        var first = claim(level);
        var second = other.claim(level);
        if (first != null && second != null && first.structure() != null && second.structure() != null)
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

    @Nullable AlienSettlementLaw.District district(ServerLevel level) {
        var territory = !mob.isNoAi() && mob.level() == level ? claim(level) : null;
        return territory == null ? null : new AlienSettlementLaw.District(community, territory);
    }

    public boolean wantsToDefend(Player player) {
        if (!(player instanceof ServerPlayer suspect) || !(mob.level() instanceof ServerLevel level)) return false;
        var district = district(level);
        if (district == null) return false;
        long until = AlienSettlementLaw.get(level).wantedUntil(district, player.getUUID());
        return until > level.getGameTime() && AlienSettlementLaw.eligible(district, mob, suspect, until == Long.MAX_VALUE);
    }

    public boolean withinTerritory(BlockPos pos) {
        if (!(mob.level() instanceof ServerLevel level)) return false;
        var district = district(level);
        return district != null && district.contains(pos);
    }

    private boolean legalTarget(@Nullable LivingEntity target) {
        return target != null && target.isAlive() && target.level() == mob.level()
                && EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(target)
                && !mob.isAlliedTo(target) && withinCombatRestriction(mob, target)
                && NpcCombat.inReachOfPursuit(mob, target, combatReach())
                && (!(target instanceof PathfinderMob resident) || !sameGroup(of(resident)));
    }

    private int combatReach() {
        return role == Role.CIVILIAN || role == Role.CLERK ? CIVILIAN_WATCH_RADIUS : REACH;
    }

    public static boolean withinCombatRestriction(PathfinderMob mob, LivingEntity target) {
        var pos = target.blockPosition();
        return mob.isWithinRestriction(pos) || NpcCombat.isRaised(mob, target)
                && mob.isWithinRestriction(pos.atY(mob.getBlockY()));
    }

    public static class TallEnemyTargetGoal<T extends LivingEntity> extends NearestAttackableTargetGoal<T> {
        public TallEnemyTargetGoal(PathfinderMob mob, Class<T> type, int interval, Predicate<LivingEntity> hostile) {
            super(mob, type, interval, true, false, target ->
                    hostile.test(target) && (!(target instanceof NeutralMob neutral) || neutral.isAngryAt(mob))
                            && (!NpcCombat.isStealthyThief(target) || NpcCombat.canSee(mob, target)));
        }

        @Override protected AABB getTargetSearchArea(double range) {
            return mob.getBoundingBox().inflate(range, Math.max(8, range), range);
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

    private void pursue(ServerLevel level, LivingEntity target, boolean replan) {
        if (combat.shoot(level, target)) {
            combat.stopDig();
            return;
        }
        if (combat.diggingFor(target) && combat.dig(level, target) || !replan) return;
        var route = mob.getNavigation().createPath(target, 0);
        if (route != null && route.canReach() && mob.getNavigation().moveTo(route, 1.1)) return;
        if (!combat.dig(level, target) && !combat.approachPillar(target, 1.1) && route != null)
            mob.getNavigation().moveTo(route, 1.1);
    }

    private void stopRangedAndDigging() {
        combat.stopBow();
        combat.stopDig();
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
        return Mob.getEquipmentSlotForItem(stack).isArmor() || stack.getItem() instanceof SwordItem
                || stack.getItem() instanceof AxeItem || stack.getItem() instanceof TridentItem;
    }

    private boolean gear(ItemStack stack) {
        // A caster keeps its issued focus. It can still put on armor.
        return biological() && (role == Role.CASTER ? Mob.getEquipmentSlotForItem(stack).isArmor() : weapon(stack));
    }

    private boolean valuable(ItemStack stack) {
        return biological() && (weapon(stack) || stack.getItem() instanceof BowItem || stack.getItem() instanceof ArrowItem
                || stack.is(Tags.Items.GEMS) || stack.is(Items.ENCHANTED_BOOK)
                || stack.is(Items.GOLD_INGOT) || stack.is(Items.ENCHANTED_GOLDEN_APPLE));
    }

    private boolean acceptsDrop(ItemStack stack) {
        return (valuable(stack) || (biological() ? NpcMedicine.safeFood(stack, mob) || NpcMedicine.healingPotion(stack)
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
            if (box.getItem(slot).is(Items.COPPER_INGOT)) return slot;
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
        var equipment = Mob.getEquipmentSlotForItem(stack);
        var previous = mob.getItemBySlot(equipment);
        if (!previous.isEmpty()) inventory().addItem(previous);
        mob.setItemSlot(equipment, stack);
        mob.setDropChance(equipment, 2);
        box.setChanged();
        return true;
    }

    @SubscribeEvent
    public static void tick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof PathfinderMob mob) || !(mob.level() instanceof ServerLevel level)
                || mob.isNoAi() || !mob.isAlive() || mob.tickCount % 20 != (mob.getId() & 15)) return;
        var mind = of(mob);
        if (mind == null) return;
        var district = mind.district(level);
        if (district != null) AlienSettlementLaw.get(level).tickResident(district, mob);
        else AlienSettlementLaw.updateTitle(mob, false);
        if (mind.active()) mind.tickSupplies(level);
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
        boolean critical = mob.getHealth() <= mob.getMaxHealth() * .4f;
        boolean treated = (!aid.assigned() || critical) && treat(inventory());
        equip(inventory());
        // Under attack, use only the supplies already within arm's reach.
        if (!treated && critical && mob.getTarget() != null && needsCare() && ForgeEventFactory.getMobGriefingEvent(level, mob)) {
            for (var pos : boxes(level).stream().limit(4).toList()) {
                if (!reaches(level, pos)) continue;
                var box = storage(level, pos);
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
        for (int x = SectionPos.blockToSectionCoord(center.getX() - REACH);
                x <= SectionPos.blockToSectionCoord(center.getX() + REACH); x++) {
            for (int z = SectionPos.blockToSectionCoord(center.getZ() - REACH);
                    z <= SectionPos.blockToSectionCoord(center.getZ() + REACH); z++) {
                var chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                chunk.getBlockEntities().forEach((pos, entity) -> {
                    if ((entity instanceof ChestBlockEntity || entity instanceof BarrelBlockEntity)
                            && territory.contains(pos) && pos.closerToCenterThan(mob.position(), REACH)
                            && mob.isWithinRestriction(pos)) found.add(pos);
                });
            }
        }
        found.sort(Comparator.comparingDouble(pos -> pos.distToCenterSqr(mob.position())));
        return found;
    }

    private static boolean unlocked(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity container))
            return false;
        var data = container.saveWithoutMetadata();
        return data.getString("Lock").isEmpty() && !data.contains("LootTable")
                && !container.getPersistentData().getBoolean("astrathief:generated_loot");
    }

    @Nullable private static Container storage(ServerLevel level, BlockPos pos) {
        if (!unlocked(level, pos)) return null;
        var state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock chest) {
            if (state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                    && !unlocked(level, pos.relative(ChestBlock.getConnectedDirection(state)))) return null;
            return ChestBlock.getContainer(chest, state, level, pos, false);
        }
        return level.getBlockEntity(pos) instanceof BarrelBlockEntity barrel ? barrel : null;
    }

    private boolean reaches(ServerLevel level, BlockPos pos) {
        if (!pos.closerToCenterThan(mob.position(), INTERACTION) || !level.hasChunkAt(pos)) return false;
        var ray = level.clip(new ClipContext(mob.getEyePosition(), Vec3.atCenterOf(pos),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mob));
        return ray.getType() == HitResult.Type.MISS || ray.getBlockPos().equals(pos);
    }

    private boolean canCarryToStore(Container box) {
        for (int i = 0; i < box.getContainerSize(); i++) {
            if (box.getItem(i).isEmpty()) return true;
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

    private final class SuppliesRun extends Goal {
        @Nullable private BlockPos box;
        @Nullable private ItemEntity drop;
        @Nullable private PathfinderMob patient;
        @Nullable private Path route;
        private int nextSearch, deadline;
        private boolean done;

        SuppliesRun() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        private boolean calm() {
            return active() && !mob.isSleeping() && !trading() && mob.getTarget() == null
                    && (!mob.hasRestriction() || mob.isWithinRestriction());
        }

        private boolean eligible(PathfinderMob other) {
            var mind = of(other);
            return mind != null && mind.active() && mind.role != Role.TERRITORY_ONLY && mind.biological() == biological()
                    && sameGroup(mind) && !other.isSleeping() && !mind.trading() && other.getTarget() == null
                    && mind.needsCare() && mob.getHealth() / mob.getMaxHealth() > other.getHealth() / other.getMaxHealth();
        }

        @Override public boolean canUse() {
            if (!calm() || mob.tickCount < nextSearch || !(mob.level() instanceof ServerLevel level)) return false;
            nextSearch = mob.tickCount + 40 + (mob.getId() & 15);
            boolean allowed = ForgeEventFactory.getMobGriefingEvent(level, mob);
            List<BlockPos> stores = null;
            boolean urgent = mob.getHealth() <= mob.getMaxHealth() * .4f;
            if (urgent && needsCare() && allowed) {
                stores = boxes(level);
                if (findBox(level, stores, candidate -> medicine(candidate) >= 0)) return true;
            }
            if (!urgent) {
                patient = aid.select(level, true, this::eligible);
                if (patient != null) {
                    var care = of(patient);
                    if (care.medicine(inventory()) >= 0) return true;
                    if (stores == null && allowed) stores = boxes(level);
                    if (stores != null && findBox(level, stores, candidate -> {
                        int slot = care.medicine(candidate);
                        return slot >= 0 && inventory().canAddItem(candidate.getItem(slot).copyWithCount(1));
                    })) return true;
                    aid.stop();
                    patient = null;
                }
            }
            boolean carrying = inventory().hasAnyMatching(ResidentBehavior.this::valuable);
            if (!allowed) return false;
            if (needsCare() || carrying || needsGear()) {
                if (stores == null) stores = boxes(level);
                if (findBox(level, stores, candidate -> medicine(candidate) >= 0
                        || equipmentSlot(candidate) >= 0 || carrying && canCarryToStore(candidate))) return true;
            }
            var items = level.getEntitiesOfClass(ItemEntity.class, mob.getBoundingBox().inflate(6, 2, 6),
                    item -> validDrop(item) && mob.hasLineOfSight(item));
            items.sort(Comparator.comparingDouble(mob::distanceToSqr));
            for (var item : items.stream().limit(3).toList()) {
                if (mob.distanceToSqr(item) <= 3 || plan(item.blockPosition(), 0)) {
                    drop = item;
                    return true;
                }
            }
            return false;
        }

        private boolean validDrop(ItemEntity item) {
            return item.isAlive() && !item.hasPickUpDelay() && mob.isWithinRestriction(item.blockPosition())
                    && acceptsDrop(item.getItem());
        }

        private boolean findBox(ServerLevel level, List<BlockPos> stores, Predicate<Container> useful) {
            int routes = 0;
            for (var pos : stores.stream().limit(12).toList()) {
                var inventory = storage(level, pos);
                if (inventory == null || !useful.test(inventory)) continue;
                if (reaches(level, pos)) {
                    box = pos;
                    return true;
                }
                if (routes++ >= 3) break;
                if (plan(pos, 1)) {
                    box = pos;
                    return true;
                }
            }
            return false;
        }

        private boolean plan(BlockPos pos, int distance) {
            var candidate = mob.getNavigation().createPath(pos, distance);
            if (candidate == null || !candidate.canReach() || candidate.isDone()) return false;
            route = candidate;
            return true;
        }

        @Override public void start() {
            done = false;
            busy = true;
            deadline = mob.tickCount + 145;
            if (route != null && !mob.getNavigation().moveTo(route, .85)) done = true;
        }

        @Override public boolean canContinueToUse() {
            return !done && calm() && mob.tickCount < deadline && (drop == null || validDrop(drop));
        }

        @Override public void tick() {
            var level = (ServerLevel) mob.level();
            if (patient != null && aid.select(level, true, this::eligible) != patient) { done = true; return; }
            if (box != null) {
                if (!reaches(level, box)) { done = mob.getNavigation().isDone(); return; }
                var container = storage(level, box);
                if (container == null || !ForgeEventFactory.getMobGriefingEvent(level, mob)) { done = true; return; }
                boolean used;
                if (patient == null) {
                    used = treat(container);
                    used |= equip(container);
                    used |= deposit(container);
                    done = true;
                } else {
                    int slot = of(patient).medicine(container);
                    used = slot >= 0 && inventory().canAddItem(container.getItem(slot).copyWithCount(1));
                    if (used) {
                        inventory().addItem(container.removeItem(slot, 1));
                        container.setChanged();
                    } else done = true;
                }
                if (used) NpcStorageLids.open(level, box, mob);
                releaseRoute();
                box = null;
            } else if (patient != null) {
                if (aid.inReach(patient)) {
                    if (of(patient).treat(inventory())) {
                        mob.getLookControl().setLookAt(patient);
                        mob.swing(InteractionHand.MAIN_HAND);
                    }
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
                    }
                    done = true;
                } else if (mob.getNavigation().isDone()) done = true;
            }
        }

        @Override public void stop() {
            busy = false;
            releaseRoute();
            aid.stop();
            box = null;
            drop = null;
            patient = null;
        }

        private void releaseRoute() {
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

    private final class TerritoryDefense extends Goal {
        private ServerPlayer target;
        private int nextLook, nextMove, nextHit;
        private boolean retreat;

        TerritoryDefense() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override public boolean canUse() {
            if (!active() || mob.isBaby() || mob.isNoAi() || mob.tickCount < nextLook
                    || !(mob.level() instanceof ServerLevel level)) return false;
            nextLook = mob.tickCount + 10 + (mob.getId() & 7);
            var district = district(level);
            if (district == null || !district.contains(mob.blockPosition())) return false;
            var law = AlienSettlementLaw.get(level);
            target = law.target(level, district, mob);
            return target != null && (!mob.isSleeping() || law.wantedUntil(district, target.getUUID()) == Long.MAX_VALUE);
        }

        @Override public void start() {
            if (mob.isSleeping()) mob.stopSleeping();
            mob.setTarget(target);
            if (mob instanceof AbstractVillager villager && villager.isTrading()) villager.setTradingPlayer(null);
            nextMove = 0;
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
            mob.getLookControl().setLookAt(target, 30, 30);
            double danger = target.getAttribute(Attributes.ATTACK_DAMAGE) == null ? 0
                    : target.getAttributeValue(Attributes.ATTACK_DAMAGE);
            retreat = role != Role.GUARD && !standsGround() && (mob.getHealth() <= mob.getMaxHealth() * (retreat ? .55 : .35)
                    || danger >= mob.getHealth());
            boolean visible = mob.hasLineOfSight(target);
            if (retreat) {
                stopRangedAndDigging();
                if (mob.tickCount >= nextMove) {
                    nextMove = mob.tickCount + 12;
                    var escape = DefaultRandomPos.getPosAway(mob, 7, 4, target.position());
                    if (escape != null && withinTerritory(BlockPos.containing(escape))) {
                        mob.getNavigation().moveTo(escape.x, escape.y, escape.z, 1.2);
                        return;
                    }
                }
                if ((!visible || mob.distanceToSqr(target) > 4) || !mob.getNavigation().isDone()) return;
            }
            if (visible && mob.distanceToSqr(target) <= 4) {
                stopRangedAndDigging();
                mob.getNavigation().stop();
                if (mob.tickCount >= nextHit) {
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
            return legalTarget(current) && NpcCombat.isRaised(mob, current)
                    && mob.distanceToSqr(current) > 4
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
            mob.getLookControl().setLookAt(target, 30, 30);
            boolean replan = mob.tickCount >= nextMove;
            if (replan) nextMove = mob.tickCount + 12;
            pursue(level, target, replan);
        }

        @Override public void stop() {
            stopRangedAndDigging();
            target = null;
        }

        @Override public boolean requiresUpdateEveryTick() { return true; }
    }

    private final class Defend extends Goal {
        private final boolean thievesOnly;
        private LivingEntity target;
        private int nextLook, lastSeen, nextMove, nextHit;
        private boolean retreat;

        Defend(boolean thievesOnly) {
            this.thievesOnly = thievesOnly;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override public boolean canUse() {
            if (!active() || mob.isSleeping() || mob.tickCount < nextLook || !(mob.level() instanceof ServerLevel level))
                return false;
            nextLook = mob.tickCount + 10 + (mob.getId() & 7);
            var attacker = mob.getLastHurtByMob();
            if (!thievesOnly && mob.tickCount - mob.getLastHurtByMobTimestamp() <= 120 && legalTarget(attacker)
                    && (NpcCombat.canSee(mob, attacker) || NpcCombat.isRaised(mob, attacker))
                    && (!(attacker instanceof Player) || district(level) == null)) target = attacker;
            else {
                int radius = thievesOnly ? 4 : combatReach();
                boolean resting = role == Role.CIVILIAN && ResidentRest.night(level);
                boolean armedAtRange = !thievesOnly && !resting && combat.hasUsableBow();
                target = level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(radius, 16, radius),
                                other -> other != mob && threatening(other, armedAtRange, resting)
                                        && legalTarget(other) && NpcCombat.canSee(mob, other))
                        .stream().min(Comparator.comparingDouble(mob::distanceToSqr)).orElse(null);
            }
            return target != null;
        }

        private boolean threatening(Mob other, boolean armedAtRange, boolean resting) {
            if (NpcCombat.isStealthyThief(other)) return true;
            if (thievesOnly) return false;
            if (mob instanceof Resident resident && resident.recognizesEnemy(other)) return true;
            var victim = other.getTarget();
            if (victim == mob || victim instanceof PathfinderMob ally && sameGroup(of(ally))) return true;
            if (resting) return false;
            int interceptRadius = role == Role.CIVILIAN || role == Role.CLERK ? REACH : 4;
            return other instanceof Enemy && (!(other instanceof NeutralMob neutral) || neutral.isAngryAt(mob))
                    && (NpcCombat.inReachOfPursuit(mob, other, interceptRadius)
                    || armedAtRange && combat.inBowRange(other));
        }

        @Override public void start() {
            mob.setTarget(target);
            if (mob instanceof AbstractVillager villager && villager.isTrading()) villager.setTradingPlayer(null);
            lastSeen = mob.tickCount;
            nextMove = 0;
            retreat = false;
        }

        @Override public boolean canContinueToUse() {
            if (!active() || !legalTarget(target)) return false;
            int memory = NpcCombat.isStealthyThief(target) ? NpcCombat.THIEF_SIGHT_MEMORY_TICKS
                    : NpcCombat.isRaised(mob, target) ? NpcCombat.RAISED_TARGET_MEMORY_TICKS : 40;
            return NpcCombat.canSee(mob, target) || combat.diggingFor(target) || mob.tickCount - lastSeen < memory;
        }

        @Override public void tick() {
            if (NpcCombat.canSee(mob, target)) lastSeen = mob.tickCount;
            double danger = target.getAttribute(Attributes.ATTACK_DAMAGE) == null ? 0
                    : target.getAttributeValue(Attributes.ATTACK_DAMAGE);
            retreat = !standsGround() && (role == Role.MACHINE
                    || mob.getHealth() <= mob.getMaxHealth() * (retreat ? .55 : .35) || danger >= mob.getHealth());
            mob.getLookControl().setLookAt(target, 30, 30);
            if (!retreat && mob.distanceToSqr(target) <= 4 && mob.hasLineOfSight(target)) {
                stopRangedAndDigging();
                mob.getNavigation().stop();
                if (mob.tickCount >= nextHit) {
                    mob.swing(InteractionHand.MAIN_HAND);
                    mob.doHurtTarget(target);
                    nextHit = mob.tickCount + 20;
                }
            } else {
                boolean replan = mob.tickCount >= nextMove;
                if (replan) nextMove = mob.tickCount + 12;
                if (retreat) {
                    stopRangedAndDigging();
                    if (!replan) return;
                    var escape = DefaultRandomPos.getPosAway(mob, 7, 3, target.position());
                    if (escape != null) {
                        var pos = BlockPos.containing(escape);
                        if (mob.level().hasChunkAt(pos) && mob.level().getFluidState(pos).isEmpty()
                                && mob.level().getBlockState(pos.below()).isFaceSturdy(mob.level(), pos.below(), Direction.UP))
                            mob.getNavigation().moveTo(escape.x, escape.y, escape.z, 1.2);
                    }
                } else if (mob.level() instanceof ServerLevel level) pursue(level, target, replan);
            }
        }

        @Override public void stop() {
            stopRangedAndDigging();
            if (mob.getTarget() == target) mob.setTarget(null);
            mob.getNavigation().stop();
            target = null;
        }

        @Override public boolean requiresUpdateEveryTick() { return true; }
    }
}
