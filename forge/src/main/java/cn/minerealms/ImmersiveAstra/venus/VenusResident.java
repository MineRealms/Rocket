package cn.minerealms.ImmersiveAstra.venus;

import cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior;
import cn.minerealms.ImmersiveAstra.storage.NpcCombat;
import cn.minerealms.ImmersiveAstra.storage.NpcLoot;
import cn.minerealms.ImmersiveAstra.civilization.ResidentRest;
import java.util.Comparator;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.TradeWithPlayerGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;

public final class VenusResident extends AbstractVillager implements ResidentBehavior.Resident {
    private static final String POST = "VenusPost";
    private static final String CATALOG = "VenusCatalog";
    private static final String RESTOCK = "VenusRestock";
    private static final String COMBAT_TUNED = "VenusCombatTuned";
    private static final double BASE_HEALTH = 24;
    private static final double BASE_ATTACK_DAMAGE = 3.5;
    private static final int POST_RADIUS = 12;
    private final VenusResidentSupplies supplies = new VenusResidentSupplies(this);
    private final ResidentBehavior resident = new ResidentBehavior(this, ResidentBehavior.Community.VENUS, ResidentBehavior.Role.TERRITORY_ONLY);
    private String catalog = "";
    private long lastRestock = Long.MIN_VALUE;
    private int lastSeenThreat;
    private int spellDelay;

    VenusResidentSupplies supplies() { return supplies; }
    @Override public boolean onPersonalErrand() { return supplies.running; }
    @Override public ResidentBehavior residentBehavior() { return resident; }

    @Override public void aiStep() {
        updateSwingTime();
        super.aiStep();
    }

    void equipFoundGear(ItemStack stack) {
        setItemSlotAndDropWhenKilled(getEquipmentSlotForItem(stack), stack);
    }

    VenusResident(EntityType<? extends VenusResident> type, Level level) {
        super(type, level);
        resident.install(goalSelector, 5);
        setCanPickUpLoot(true);
        goalSelector.addGoal(3, new ResidentRest(this,
                () -> restTime(level()) && getTarget() == null && !isTrading(), resident::claimBed));
        goalSelector.addGoal(5, supplies.storeRun());
        if (getNavigation() instanceof GroundPathNavigation ground) ground.setCanOpenDoors(true);
    }

    static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, BASE_HEALTH).add(Attributes.MOVEMENT_SPEED, 0.24)
                .add(Attributes.ATTACK_DAMAGE, BASE_ATTACK_DAMAGE).add(Attributes.FOLLOW_RANGE, POST_RADIUS);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new Retreat());
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.1, true) {
            @Override protected void checkAndPerformAttack(LivingEntity target, double distance) {
                if (getSensing().hasLineOfSight(target)) super.checkAndPerformAttack(target, distance);
            }
        });
        goalSelector.addGoal(2, new OpenDoorGoal(this, true));
        goalSelector.addGoal(4, new TradeWithPlayerGoal(this));
        goalSelector.addGoal(5, new MoveTowardsRestrictionGoal(this, 0.8));
        goalSelector.addGoal(6, new Scavenge());
        goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.55) {
            @Override public boolean canUse() { return !restTime(level()) && !isSleeping() && super.canUse(); }
        });
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 7));
        goalSelector.addGoal(9, new RandomLookAroundGoal(this));

        targetSelector.addGoal(1, new ResidentBehavior.TallEnemyTargetGoal<>(this, Mob.class, 20,
                target -> target instanceof Enemy && ResidentBehavior.withinCombatRestriction(this, target)) {
            @Override public boolean canUse() {
                return !isSleeping() && getTarget() == null && super.canUse();
            }
        });
    }

    static boolean restTime(Level level) {
        return ResidentRest.night(level);
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (!hasRestriction()) restrictTo(blockPosition(), POST_RADIUS);
        var target = getTarget();
        if (target == null || NpcCombat.canSee(this, target)) lastSeenThreat = tickCount;
        if (target != null && (!(target instanceof Player player) || !resident.wantsToDefend(player))
                && (!canDefendAgainst(target) || tickCount - lastSeenThreat > 80
                || target instanceof Player player && resident.withinTerritory(blockPosition()))) setTarget(null);
        if (getTarget() != null && isTrading()) setTradingPlayer(null);
        if (isSleeping() && (!restTime(level()) || getTarget() != null)) stopSleeping();
        if (spellDelay > 0) spellDelay--;
        if (spellDelay == 0 && getTarget() != null && !isSleeping() && !isTrading()
                && !resident.diggingUnderTarget(getTarget()) && getHealth() > getMaxHealth() * .35f
                && Resonance.castHeld(this)) {
            spellDelay = ((Resonance.Focus) getMainHandItem().getItem()).spell.cooldown;
        }
        supplies.tick();
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        if (!super.hurt(source, amount)) return false;
        if (level() instanceof ServerLevel level && isAlive()) {
            supplies.damaged();
            if (source.getEntity() instanceof LivingEntity attacker && canDefendAgainst(attacker)
                    && (!(attacker instanceof Player) || !resident.withinTerritory(blockPosition()))) {
                if (getTarget() == null || !canDefendAgainst(getTarget())) {
                    setTarget(attacker);
                    lastSeenThreat = tickCount;
                }
                setTradingPlayer(null);
                for (var neighbor : level.getEntitiesOfClass(VenusResident.class, getBoundingBox().inflate(8, 4, 8),
                        resident -> resident != this && !resident.isSleeping() && resident.getTarget() == null
                                && resident.canDefendAgainst(attacker) && NpcCombat.canNotice(resident, attacker))) {
                    neighbor.setTarget(attacker);
                    neighbor.setTradingPlayer(null);
                }
            }
        }
        return true;
    }

    private boolean canDefendAgainst(LivingEntity target) {
        return target != this && !(target instanceof VenusResident) && target.isAlive()
                && EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(target) && !isAlliedTo(target)
                && ResidentBehavior.withinCombatRestriction(this, target) && NpcCombat.inReachOfPursuit(this, target, POST_RADIUS);
    }

    @Override public boolean wantsToPickUp(ItemStack stack) {
        if (isSleeping() || isTrading()) return false;
        return canEquipLoot(stack) || (VenusResidentSupplies.collectible(stack) || supplies.acceptsSupply(stack))
                && getInventory().canAddItem(stack);
    }

    private boolean canEquipLoot(ItemStack stack) {
        if (!VenusResidentSupplies.combatGear(stack)) return false;
        var old = getItemBySlot(getEquipmentSlotForItem(stack));
        if (stack.getItem() instanceof Resonance.Focus && old.isEmpty()) return true;
        return canReplaceCurrentItem(stack, old) && (old.isEmpty() || getInventory().canAddItem(old));
    }

    @Override protected void pickUpItem(ItemEntity item) {
        var stack = item.getItem();
        if (!hasLineOfSight(item) || !wantsToPickUp(stack) || !NpcLoot.available(item, this)) return;
        int before = stack.getCount();
        final ItemStack remaining;
        if (canEquipLoot(stack)) {
            EquipmentSlot slot = getEquipmentSlotForItem(stack);
            var old = getItemBySlot(slot);
            if (!old.isEmpty()) {
                var leftover = getInventory().addItem(old);
                if (!leftover.isEmpty()) {
                    setItemSlot(slot, leftover);
                    return;
                }
            }
            equipFoundGear(stack.split(1));
            remaining = stack;
        } else {
            remaining = getInventory().addItem(stack);
        }
        int count = before - remaining.getCount();
        if (count <= 0) return;
        onItemPickup(item);
        take(item, count);
        if (remaining.isEmpty()) item.discard();
        else item.setItem(remaining);
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (!isAlive() || isTrading() || isSleeping() || getTarget() != null || player.isSpectator())
            return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        var current = VenusTradeData.offers();
        String signature = VenusTradeData.signature(current);
        if (!signature.equals(catalog)) {
            catalog = signature;
            offers = new MerchantOffers();
            offers.addAll(current);
        }
        if (getOffers().isEmpty()) {
            player.displayClientMessage(Component.translatable("trade.immersiveastra.venus_empty"), true);
        } else {
            long day = level().getGameTime() / 24000L;
            if (day > lastRestock) {
                getOffers().forEach(MerchantOffer::resetUses);
                lastRestock = day;
            }
            setTradingPlayer(player);
            openTradingScreen(player, getDisplayName(), 1);
        }
        return InteractionResult.CONSUME;
    }

    @Override protected void updateTrades() {
        var current = VenusTradeData.offers();
        catalog = VenusTradeData.signature(current);
        getOffers().addAll(current);
    }

    @Override protected void rewardTradeXp(MerchantOffer offer) {}

    @Override public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) {
        return null;
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (hasRestriction()) tag.putLong(POST, getRestrictCenter().asLong());
        tag.putString(CATALOG, catalog);
        tag.putLong(RESTOCK, lastRestock);
        tag.putBoolean(COMBAT_TUNED, true);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (!tag.getBoolean(COMBAT_TUNED)) {
            // Residents with equipped gear can have the old base attributes serialized in the save.
            var maxHealth = getAttribute(Attributes.MAX_HEALTH);
            var attackDamage = getAttribute(Attributes.ATTACK_DAMAGE);
            if (maxHealth.getBaseValue() == 22) maxHealth.setBaseValue(BASE_HEALTH);
            if (attackDamage.getBaseValue() == 3) attackDamage.setBaseValue(BASE_ATTACK_DAMAGE);
        }
        if (tag.contains(POST)) restrictTo(BlockPos.of(tag.getLong(POST)), POST_RADIUS);
        setCanPickUpLoot(true);
        catalog = tag.getString(CATALOG);
        lastRestock = tag.contains(RESTOCK) ? tag.getLong(RESTOCK) : Long.MIN_VALUE;
    }

    private final class Scavenge extends Goal {
        private ItemEntity drop;
        private Path route;
        private int nextSearch;

        Scavenge() {
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override public boolean canUse() {
            if (getTarget() != null || isSleeping() || isTrading() || restTime(level()) || tickCount < nextSearch)
                return false;
            nextSearch = tickCount + 60 + getRandom().nextInt(30);
            if (!ForgeEventFactory.getMobGriefingEvent(level(), VenusResident.this)) return false;
            var nearby = level().getEntitiesOfClass(ItemEntity.class, getBoundingBox().inflate(6, 2, 6),
                    item -> item.isAlive() && !item.hasPickUpDelay() && isWithinRestriction(item.blockPosition())
                            && wantsToPickUp(item.getItem()));
            nearby.sort(Comparator.comparingDouble(VenusResident.this::distanceToSqr));
            int routes = 0;
            for (var item : nearby) {
                if (!getSensing().hasLineOfSight(item)) continue;
                var path = getNavigation().createPath(item.blockPosition(), 0);
                if (path != null && path.canReach() && !path.isDone()) {
                    drop = item;
                    route = path;
                    return true;
                }
                if (++routes == 3) break;
            }
            return false;
        }

        @Override public void start() {
            getNavigation().moveTo(route, 0.85);
        }

        @Override public boolean canContinueToUse() {
            return drop != null && drop.isAlive() && getTarget() == null && !isTrading() && !isSleeping()
                    && !restTime(level()) && wantsToPickUp(drop.getItem()) && !getNavigation().isDone();
        }

        @Override public void stop() {
            if (getNavigation().getPath() == route) getNavigation().stop();
            drop = null;
            route = null;
        }
    }

    private final class Retreat extends Goal {
        private int nextRoute;
        private Vec3 destination;

        Retreat() {
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override public boolean canUse() {
            var threat = getTarget();
            if (threat == null || getHealth() > getMaxHealth() * 0.35f || tickCount < nextRoute) return false;
            nextRoute = tickCount + 20;
            destination = DefaultRandomPos.getPosAway(VenusResident.this, 7, 4, threat.position());
            return destination != null;
        }

        @Override public void start() {
            getNavigation().moveTo(destination.x, destination.y, destination.z, 1.35);
        }

        @Override public boolean canContinueToUse() {
            return getTarget() != null && getHealth() <= getMaxHealth() * 0.35f && !getNavigation().isDone();
        }
    }

}
