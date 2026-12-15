package cn.minerealms.ImmersiveAstra.frontier.proxima;

import cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior;
import cn.minerealms.ImmersiveAstra.environment.PlanetClimate;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;

class ProximaColonist extends PathfinderMob implements ResidentBehavior.Resident {
    private static final int QUEEN_HEALTH = 90;
    private static final double QUEEN_DAMAGE = 7;
    private static final double QUEEN_ARMOR = 4;
    private static final double QUEEN_KNOCKBACK_RESISTANCE = .4;
    private static final String QUEEN_COMBAT_UPGRADED = "ProximaQueenCombatUpgraded";

    enum Kind {
        GROWER(false, false), SCOUT(false, false), WATCH(false, false), QUEEN(false, true),
        FUNGUS(true, false), KING(true, true);

        final boolean fungal;
        final boolean royal;

        Kind(boolean fungal, boolean royal) {
            this.fungal = fungal;
            this.royal = royal;
        }
    }

    static final class Foe extends ProximaColonist implements Enemy {
        Foe(EntityType<? extends ProximaColonist> type, Level level, Kind kind) { super(type, level, kind); }
        @Override protected boolean shouldDespawnInPeaceful() { return true; }
    }

    private final Kind kind;
    private final ResidentBehavior resident;
    @Nullable private final ServerBossEvent boss;
    private int spellReady;

    ProximaColonist(EntityType<? extends ProximaColonist> type, Level level, Kind kind) {
        super(type, level);
        this.kind = kind;
        resident = new ResidentBehavior(this, kind.fungal ? ResidentBehavior.Community.PROXIMA_FUNGI
                : ResidentBehavior.Community.PROXIMA, kind.fungal ? ResidentBehavior.Role.CASTER : ResidentBehavior.Role.CIVILIAN,
                () -> !MindController.controlled(this));
        boss = kind.royal && !level.isClientSide
                ? new ServerBossEvent(getDisplayName(), kind == Kind.QUEEN ? BossEvent.BossBarColor.YELLOW
                        : BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.PROGRESS) : null;
        goalSelector.addGoal(0, new FloatGoal(this));
        resident.install(goalSelector, 3);
        if (kind.fungal) {
            goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.1, true));
            targetSelector.addGoal(2, new ResidentBehavior.TallEnemyTargetGoal<>(this, LivingEntity.class, 5,
                    target -> !MindController.controlled(this) && recognizesEnemy(target)));
        }
        if (kind == Kind.GROWER) goalSelector.addGoal(4, new TendBeds());
        goalSelector.addGoal(5, new MoveTowardsRestrictionGoal(this, .9));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, .75) {
            @Override protected Vec3 getPosition() {
                var next = super.getPosition();
                if (kind != Kind.WATCH || next == null || !hasRestriction()) return next;
                return Math.abs(next.y - getRestrictCenter().getY()) <= 1
                        && getRestrictCenter().closerToCenterThan(next, 9) ? next : null;
            }
        });
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 7));
    }

    @Override public ResidentBehavior residentBehavior() { return resident; }
    @Override public int territoryLeaderPriority() { return kind.royal ? 1 : 0; }
    @Override public ResidentBehavior.Species leadershipSpecies() {
        return ant() ? ResidentBehavior.Species.PROXIMA_ANT : ResidentBehavior.Species.PROXIMA_FUNGI;
    }
    @Override public boolean standsGround() { return kind == Kind.QUEEN; }
    boolean ant() { return !kind.fungal; }

    @Override public boolean mayPursueInTerritory(Player target) {
        int height = target.getBlockY() - getRestrictCenter().getY();
        return kind != Kind.WATCH || height >= -3 && height <= 16;
    }

    @Override public boolean isAlliedTo(Entity other) {
        return super.isAlliedTo(other) || other instanceof ProximaColonist colonist && colonist.kind.fungal == kind.fungal
                || !kind.fungal && other instanceof CanopyKeeper;
    }

    @Override public boolean recognizesEnemy(LivingEntity target) {
        if (target == this || isAlliedTo(target) || !target.isAlive()
                || !EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(target)) return false;
        return kind.fungal ? (target instanceof Mob || target instanceof Player) && ResidentBehavior.withinCombatRestriction(this, target)
                : target instanceof ProximaColonist colonist && colonist.kind.fungal;
    }

    static AttributeSupplier.Builder attributes(Kind kind) {
        int health = switch (kind) {
            case QUEEN -> QUEEN_HEALTH;
            case KING -> 96;
            case WATCH, FUNGUS -> 28;
            default -> 22;
        };
        var attributes = createMobAttributes().add(Attributes.MAX_HEALTH, health)
                .add(Attributes.MOVEMENT_SPEED, kind.royal ? .21 : .26)
                .add(Attributes.ATTACK_DAMAGE, kind == Kind.QUEEN ? QUEEN_DAMAGE : kind == Kind.KING ? 7
                        : kind == Kind.GROWER ? 2.5 : 4)
                .add(Attributes.FOLLOW_RANGE, 18);
        if (kind == Kind.QUEEN) attributes.add(Attributes.ARMOR, QUEEN_ARMOR)
                .add(Attributes.KNOCKBACK_RESISTANCE, QUEEN_KNOCKBACK_RESISTANCE);
        return attributes;
    }

    static boolean caveSpawn(EntityType<ProximaColonist> type, ServerLevelAccessor level, MobSpawnType reason,
                             BlockPos pos, RandomSource random) {
        return level.getLevel().dimension().location().equals(ProximaFrontier.PLANET)
                && level.getDifficulty() != Difficulty.PEACEFUL && !level.canSeeSky(pos)
                && level.getRawBrightness(pos, 0) <= 7 && Mob.checkMobSpawnRules(type, level, reason, pos, random);
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (!(level() instanceof ServerLevel server)) return;
        if (isPersistenceRequired() && !hasRestriction()) restrictTo(blockPosition(), kind == Kind.WATCH ? 9 : 22);
        if (!kind.fungal) PlanetClimate.tickExposedResident(this);
        if (boss != null) boss.setProgress(getHealth() / getMaxHealth());
        var target = getTarget();
        if (kind.fungal && target != null && !MindController.controlled(this) && !resident.diggingUnderTarget(target))
            castSpores(server, target);
    }

    void castSpores(ServerLevel level, LivingEntity target) {
        if (tickCount < spellReady || !hasLineOfSight(target) || distanceToSqr(target) > 100) return;
        int duration = kind.royal ? 120 : 80;
        target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, duration), this);
        if (kind.royal) target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80), this);
        level.sendParticles(ParticleTypes.MYCELIUM, target.getX(), target.getY(.65), target.getZ(), 20, .5, .55, .5, .06);
        spellReady = tickCount + (kind.royal ? 120 : 180);
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (kind != Kind.SCOUT || getTarget() != null || hand != InteractionHand.MAIN_HAND || isSleeping())
            return super.mobInteract(player, hand);
        var payment = player.getItemInHand(hand);
        if (!payment.is(Items.EMERALD)) return super.mobInteract(player, hand);
        if (!level().isClientSide) {
            if (payment.getCount() < 24) player.displayClientMessage(Component.translatable("proxima.immersiveastra.survey_price"), true);
            else {
                if (!player.getAbilities().instabuild) payment.shrink(24);
                var tracker = new ItemStack(ProximaFrontier.SURVEYOR.get());
                if (!player.addItem(tracker)) player.drop(tracker, false);
            }
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        if (boss != null) boss.addPlayer(player);
    }

    @Override public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        if (boss != null) boss.removePlayer(player);
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (hasRestriction()) tag.putLong("ProximaPost", getRestrictCenter().asLong());
        if (kind == Kind.QUEEN) tag.putBoolean(QUEEN_COMBAT_UPGRADED, true);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("ProximaPost")) restrictTo(BlockPos.of(tag.getLong("ProximaPost")), kind == Kind.WATCH ? 9 : 22);
        if (kind == Kind.QUEEN && !tag.getBoolean(QUEEN_COMBAT_UPGRADED) && tag.contains("Health", Tag.TAG_ANY_NUMERIC))
            upgradeQueenCombat(tag);
    }

    private void upgradeQueenCombat(CompoundTag tag) {
        float previousMax = getMaxHealth();
        boolean savedMax = tag.getList("Attributes", Tag.TAG_COMPOUND).stream()
                .anyMatch(entry -> ((CompoundTag)entry).getString("Name").equals("minecraft:generic.max_health"));
        if (!savedMax) previousMax = 52;
        upgradeAttribute(Attributes.MAX_HEALTH, 52, QUEEN_HEALTH);
        upgradeAttribute(Attributes.ATTACK_DAMAGE, 4, QUEEN_DAMAGE);
        upgradeAttribute(Attributes.ARMOR, 0, QUEEN_ARMOR);
        upgradeAttribute(Attributes.KNOCKBACK_RESISTANCE, 0, QUEEN_KNOCKBACK_RESISTANCE);
        if (getMaxHealth() > previousMax) setHealth(getHealth() * getMaxHealth() / previousMax);
    }

    private void upgradeAttribute(Attribute attribute, double oldBase, double newBase) {
        var instance = getAttribute(attribute);
        if (instance != null && instance.getBaseValue() == oldBase) instance.setBaseValue(newBase);
    }

    private final class TendBeds extends Goal {
        private BlockPos crop;
        private int nextSearch;

        TendBeds() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override public boolean canUse() {
            if (tickCount < nextSearch || getTarget() != null || isSleeping() || !hasRestriction()) return false;
            nextSearch = tickCount + 80 + (getId() & 31);
            if (!ForgeEventFactory.getMobGriefingEvent(level(), ProximaColonist.this)) return false;
            crop = BlockPos.findClosestMatch(getRestrictCenter(), 9, 2, this::needsWork).orElse(null);
            return crop != null;
        }

        private boolean needsWork(BlockPos pos) {
            if (!level().hasChunkAt(pos) || !resident.withinTerritory(pos)
                    || !level().getBlockState(pos.below()).is(Blocks.ROOTED_DIRT)) return false;
            var state = level().getBlockState(pos);
            return state.isAir() || (state.is(ProximaFrontier.SHRUB.get()) || state.is(ProximaFrontier.FUNGUS.get()))
                    && state.getValue(Forage.AGE) == 2;
        }

        @Override public void start() { getNavigation().moveTo(crop.getX() + .5, crop.getY(), crop.getZ() + .5, .85); }

        @Override public boolean canContinueToUse() {
            return crop != null && getTarget() == null && !isSleeping()
                    && (crop.closerToCenterThan(position(), 2) || !getNavigation().isDone());
        }

        @Override public void tick() {
            if (!crop.closerToCenterThan(position(), 2)) return;
            if (needsWork(crop) && ForgeEventFactory.getMobGriefingEvent(level(), ProximaColonist.this)) {
                var state = level().getBlockState(crop);
                if (state.isAir()) {
                    var plant = (crop.getX() & 1) == 0 ? ProximaFrontier.SHRUB.get() : ProximaFrontier.FUNGUS.get();
                    if (plant.defaultBlockState().canSurvive(level(), crop))
                        level().setBlock(crop, plant.defaultBlockState(), Block.UPDATE_ALL);
                } else {
                    var produce = state.is(ProximaFrontier.FUNGUS.get()) ? ProximaFrontier.CAP : ProximaFrontier.BERRY;
                    level().setBlock(crop, state.setValue(Forage.AGE, 0), Block.UPDATE_ALL);
                    Block.popResource(level(), crop, new ItemStack(produce.get(), 2));
                }
                swing(InteractionHand.MAIN_HAND);
            }
            crop = null;
        }

        @Override public void stop() { crop = null; getNavigation().stop(); }
    }
}
