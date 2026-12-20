package cn.minerealms.ImmersiveAstra.frontier.mercury;

import static cn.minerealms.ImmersiveAstra.frontier.mercury.MercuryFrontier.*;

import cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

final class DeltaMob extends PathfinderMob implements ResidentBehavior.Resident {
    private static final EntityDataAccessor<Boolean> SERVICED =
            SynchedEntityData.defineId(DeltaMob.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> WINDING =
            SynchedEntityData.defineId(DeltaMob.class, EntityDataSerializers.BOOLEAN);
    private int spin;
    private Vec3 strike;
    private final ResidentBehavior resident;

    DeltaMob(EntityType<? extends DeltaMob> type, Level level) {
        super(type, level);
        if (type == CLERK.get()) resident = new ResidentBehavior(this, ResidentBehavior.Community.MERCURY, ResidentBehavior.Role.CLERK);
        else if (type == DRILL.get())
            resident = new ResidentBehavior(this, ResidentBehavior.Community.MERCURY, ResidentBehavior.Role.MACHINE, this::serviced);
        else resident = null;
        if (resident != null) resident.install(goalSelector, 3);
    }

    @Override public ResidentBehavior residentBehavior() { return resident; }

    @Override public void aiStep() {
        if (resident != null) updateSwingTime();
        super.aiStep();
    }

    static AttributeSupplier.Builder attributes(int hp, double speed, double damage) {
        return createMobAttributes().add(Attributes.MAX_HEALTH, hp).add(Attributes.MOVEMENT_SPEED, speed)
                .add(Attributes.ATTACK_DAMAGE, damage).add(Attributes.FOLLOW_RANGE, 14);
    }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(SERVICED, false);
        entityData.define(WINDING, false);
    }

    boolean serviced() { return entityData.get(SERVICED); }
    boolean winding() { return entityData.get(WINDING); }
    private boolean machine() { return getType() == DRILL.get() || getType() == CLERK.get(); }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        if (getType() == BEETLE.get()) {
            goalSelector.addGoal(1, new AvoidEntityGoal<>(this, Player.class, 5, 1.25, 1.45));
            goalSelector.addGoal(2, new PanicGoal(this, 1.5));
        } else if (getType() != CLERK.get()) {
            if (getType() == DRILL.get()) {
                targetSelector.addGoal(1, new ResidentBehavior.TallEnemyTargetGoal<>(this, Player.class, 10,
                        target -> !serviced() && ResidentBehavior.withinCombatRestriction(this, target)));
            } else {
                targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
                        target -> !serviced() && (!hasRestriction() || isWithinRestriction(target.blockPosition()))));
            }
            if (getType() == SPIDER.get()) {
                goalSelector.addGoal(1, new LeapAtTargetGoal(this, .37f));
                goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.12, false));
            }
        }
        if (machine()) goalSelector.addGoal(3, new MoveTowardsRestrictionGoal(this, 1.0));
        goalSelector.addGoal(4, new WaterAvoidingRandomStrollGoal(this, .7));
        goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 7));
        goalSelector.addGoal(6, new RandomLookAroundGoal(this));
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (!machine()) return;
        if (!hasRestriction()) restrictTo(blockPosition(), getType() == CLERK.get() ? 6 : 9);
        var target = getTarget();
        if (target != null && (!isWithinRestriction(target.blockPosition()) || !target.isAlive())) {
            setTarget(null);
            getNavigation().stop();
            target = null;
        }
        if (getType() != DRILL.get() || serviced() || !(level() instanceof ServerLevel server)) return;
        if (spin < 0) { spin++; return; }
        if (spin > 0) {
            getNavigation().stop();
            if (--spin % 4 == 0) server.sendParticles(ParticleTypes.LAVA, strike.x, strike.y + .1, strike.z, 5, .4, .1, .4, 0);
            if (spin == 0) {
                entityData.set(WINDING, false);
                playSound(SoundEvents.ANVIL_LAND, .55f, .7f);
                server.sendParticles(ParticleTypes.CRIT, strike.x, strike.y + .25, strike.z, 30, .7, .2, .7, .15);
                if (target instanceof Player player && !player.isCreative() && !player.isSpectator()
                        && player.distanceToSqr(strike) < 2.56 && distanceToSqr(player) <= 12 && hasLineOfSight(player))
                    doHurtTarget(player);
                spin = -32;
            }
        } else if (target != null) {
            if (distanceToSqr(target) <= 6.25 && hasLineOfSight(target)) {
                strike = target.position();
                spin = 20;
                entityData.set(WINDING, true);
                playSound(SoundEvents.IRON_GOLEM_REPAIR, .8f, .65f);
            } else if (tickCount % 8 == 0) {
                getNavigation().moveTo(target, 1.2);
            }
        }
    }

    void resetDrive(BlockPos sorter) {
        if (getType() != DRILL.get() || serviced()) return;
        entityData.set(SERVICED, true);
        entityData.set(WINDING, false);
        spin = 0;
        setTarget(null);
        getNavigation().stop();
        restrictTo(sorter, 8);
        playSound(SoundEvents.BEACON_ACTIVATE, .7f, 1.4f);
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator()) return InteractionResult.PASS;
        if (getType() == DRILL.get()) {
            if (!level().isClientSide) tell(player, serviced() ? "recovered" : "runaway");
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (getType() != CLERK.get() || getTarget() != null) return super.mobInteract(player, hand);
        if (level().isClientSide) return InteractionResult.SUCCESS;
        var stack = player.getItemInHand(hand);
        if (isFeed(stack) && stack.getCount() >= 4) {
            trade(player, stack, 4, new ItemStack(FERRULE.get()));
            tell(player, "route");
        } else if (stack.is(SAMPLE.get())) {
            trade(player, stack, 1, new ItemStack(player.isShiftKeyDown() ? LAMP.get() : TILE.get(), 4));
            tell(player, "polished");
        } else tell(player, "offer");
        return InteractionResult.CONSUME;
    }

    static boolean isFeed(ItemStack stack) {
        return !stack.isEmpty() && Block.byItem(stack.getItem()).defaultBlockState().is(FEED);
    }

    private void trade(Player player, ItemStack stack, int cost, ItemStack payout) {
        if (!player.getAbilities().instabuild) stack.shrink(cost);
        if (!player.addItem(payout)) player.drop(payout, false);
        playSound(SoundEvents.VILLAGER_YES, .55f, .6f);
    }

    static void tell(Player player, String key) {
        player.displayClientMessage(Component.translatable("mercury.immersiveastra." + key), false);
    }

    @Override public boolean removeWhenFarAway(double distance) { return !machine(); }
    @Override protected boolean shouldDespawnInPeaceful() {
        return getType() == SPIDER.get() || getType() == DRILL.get() && !serviced();
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("Serviced", serviced());
        if (hasRestriction()) tag.putLong("DeltaPost", getRestrictCenter().asLong());
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("DeltaPost")) restrictTo(BlockPos.of(tag.getLong("DeltaPost")), getType() == CLERK.get() ? 6 : 9);
        if (getType() == DRILL.get()) entityData.set(SERVICED, tag.getBoolean("Serviced"));
    }
}
