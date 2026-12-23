package cn.minerealms.ImmersiveAstra.venus;

import cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior;
import static cn.minerealms.ImmersiveAstra.venus.DeepVenus.Kind.*;
import cn.minerealms.ImmersiveAstra.venus.DeepVenus.Kind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

class VenusActor extends PathfinderMob implements ResidentBehavior.Resident {
    static final class Foe extends VenusActor implements Enemy {
        Foe(EntityType<? extends VenusActor> type, Level level, Kind kind) { super(type, level, kind); }
        @Override protected boolean shouldDespawnInPeaceful() { return true; }
    }

    private static final EntityDataAccessor<Boolean> CASTING =
            SynchedEntityData.defineId(VenusActor.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> EXPOSED =
            SynchedEntityData.defineId(VenusActor.class, EntityDataSerializers.BOOLEAN);
    final Kind kind;
    private final ServerBossEvent bar;
    private BlockPos home;
    private int cooldown = 25;
    private int revealed;
    private int distracted;
    private int cycle;
    private final ResidentBehavior resident;

    VenusActor(EntityType<? extends VenusActor> type, Level level, Kind kind) {
        super(type, level);
        this.kind = kind;
        resident = kind.wild() || kind == BLIND_PRELATE ? null : new ResidentBehavior(this,
                kind.friendly() ? ResidentBehavior.Community.VENUS : ResidentBehavior.Community.VENUS_CHOIR,
                ResidentBehavior.Role.CASTER, () -> !casting() && distracted == 0);
        bar = kind == BLIND_PRELATE ? new ServerBossEvent(getDisplayName(), BossEvent.BossBarColor.PURPLE,
                BossEvent.BossBarOverlay.NOTCHED_10) : null;
        if (kind.focus != null) {
            setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(kind.focus.item.get()));
            setDropChance(EquipmentSlot.MAINHAND, 0);
        }
        goalSelector.addGoal(0, new FloatGoal(this));
        if (bar == null) {
            goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.05, false) {
                @Override public boolean canUse() {
                    return !casting() && distracted == 0 && super.canUse();
                }
                @Override public boolean canContinueToUse() {
                    return !casting() && distracted == 0 && super.canContinueToUse();
                }
            });
            goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, .55, 160));
            goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 7));
        }
        targetSelector.addGoal(1, new ResidentBehavior.TallEnemyTargetGoal<>(this, LivingEntity.class, 10, this::hostileTo));
        if (resident != null) resident.install(goalSelector, 4);
    }

    @Override public ResidentBehavior residentBehavior() { return resident; }

    @Override public void aiStep() {
        if (resident != null) updateSwingTime();
        super.aiStep();
    }

    static AttributeSupplier.Builder attributes(Kind kind) {
        return createMobAttributes().add(Attributes.MAX_HEALTH, kind.health)
                .add(Attributes.MOVEMENT_SPEED, kind == BLIND_PRELATE ? 0 : .23)
                .add(Attributes.FOLLOW_RANGE, 14).add(Attributes.ATTACK_DAMAGE, kind.wild() ? 3 : 5)
                .add(Attributes.KNOCKBACK_RESISTANCE, kind == BLIND_PRELATE ? 1 : .1);
    }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(CASTING, false);
        entityData.define(EXPOSED, false);
    }

    boolean casting() { return entityData.get(CASTING); }
    boolean exposed() { return entityData.get(EXPOSED); }
    void reveal() { revealed = 100; }
    boolean stationedAt(BlockPos pos) { return pos.equals(home); }
    void station(BlockPos pos) {
        home = pos.immutable();
        setPersistenceRequired();
        restrictTo(home, 12);
    }

    private boolean hostileTo(LivingEntity other) {
        if (distracted > 0 || other == this) return false;
        if (kind.friendly() && (other instanceof Player || other instanceof net.minecraft.world.entity.npc.Villager))
            return resident.wantsToDefend(other);
        if (!ResidentBehavior.withinCombatRestriction(this, other)) return false;
        if (kind.friendly()) return other instanceof Enemy;
        if (other instanceof Player player) return !player.isCreative() && !player.isSpectator();
        if (bar != null) return false;
        if (other instanceof VenusActor actor)
            return actor.kind.friendly() || (actor.kind != BLIND_PRELATE && actor.kind.wild() != kind.wild());
        return other instanceof VenusResident;
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (!(level() instanceof ServerLevel level)) return;
        // Structure templates have no absolute world position until their first server tick.
        if (home == null && kind.friendly() && isPersistenceRequired()) station(blockPosition());
        if (home != null && !level.hasChunkAt(home)) return;
        if (bar != null && home != null) {
            if (!level.getBlockState(home).is(DeepVenus.ALTAR.get()) || level.getDifficulty() == Difficulty.PEACEFUL) {
                discard();
                return;
            }
            bar.setProgress(getHealth() / getMaxHealth());
            if (tickCount % 5 == 0) {
                entityData.set(EXPOSED, Resonator.activeCount(level, home) <= 1);
                if (tickCount % 10 == 0) Resonator.trace(level, home, getEyePosition());
            }
        } else {
            if (revealed > 0) revealed--;
            entityData.set(EXPOSED, revealed > 0);
        }
        if (home != null && !isWithinRestriction(blockPosition())
                && !(resident != null && resident.wantsToDefend(getTarget()))) {
            setTarget(null);
            getNavigation().moveTo(home.getX()+.5, home.getY(), home.getZ()+.5, 1);
            return;
        }
        entityData.set(CASTING, Resonance.busy(this));
        if (distracted > 0) { distracted--; return; }
        if (cooldown > 0) cooldown--;
        var target = getTarget();
        if (target == null) return;
        if (!hostileTo(target) || !target.isAlive()) { setTarget(null); return; }
        if (casting()) getNavigation().stop();
        if (cooldown > 0 || casting() || distanceToSqr(target) > 196 || !hasLineOfSight(target)) return;
        if (resident != null && resident.diggingUnderTarget(target)) return;
        getLookControl().setLookAt(target);
        if (kind.focus != null) {
            if (Resonance.castHeld(this)) cooldown = kind.focus.cooldown;
            return;
        }
        if (kind == RIFT_BORER) slip(level, target);
        if (kind == MIRROR_MOTH && !exposed()) {
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, getX(), getY()+.6, getZ(), 18, .8, .3, .8, .05);
        }
        var spell = switch (kind) {
            case BLIND_PRELATE -> Resonator.nextSpell(level, home, cycle++);
            case RIFT_BORER -> Resonance.BELL;
            case MIRROR_MOTH -> Resonance.LENS;
            default -> Resonance.SEAL;
        };
        spell.cast(level, this, target);
        cooldown = bar == null ? 90 : 54;
    }

    private void slip(ServerLevel level, LivingEntity target) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos spot = target.blockPosition().relative(side, 2);
            if (!isWithinRestriction(spot) || !level.hasChunkAt(spot) || !level.getBlockState(spot.below()).isSolid()
                    || !level.getFluidState(spot).isEmpty()) continue;
            Vec3 point = Vec3.atBottomCenterOf(spot);
            if (!level.noCollision(this, getBoundingBox().move(point.subtract(position())))) continue;
            level.sendParticles(ParticleTypes.PORTAL, getX(), getY(), getZ(), 28, .3, .5, .3, .1);
            teleportTo(point.x, point.y, point.z);
            break;
        }
    }

    static void attractListeners(ServerLevel level, BlockPos pos) {
        for (var listener : level.getEntities(WELL_LISTENER.type.get(), new AABB(pos).inflate(14), Mob::isAlive)) {
            if (!listener.isWithinRestriction(pos)) continue;
            listener.distracted = 55;
            listener.setTarget(null);
            listener.getNavigation().moveTo(pos.getX()+.5, pos.getY(), pos.getZ()+.5, 1.15);
            listener.playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1, .65f);
        }
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        if (bar != null && home != null && !exposed()
                && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        return super.hurt(source, amount);
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (!kind.friendly()) return super.mobInteract(player, hand);
        if (level() instanceof ServerLevel server) Resonator.trade(server, player, hand, kind, home);
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override protected void dropCustomDeathLoot(DamageSource source, int looting, boolean hit) {
        super.dropCustomDeathLoot(source, looting, hit);
        if (!hit || !(level() instanceof ServerLevel server)) return;
        if (kind == SILENT_PRIEST) spawnAtLocation(DeepVenus.CLAPPER.get());
        if (kind == WELL_LISTENER || kind == ECHO_GUARD) spawnAtLocation(DeepVenus.SHARD.get());
        if (bar != null && home != null && getKillCredit() instanceof Player player) {
            if (server.getBlockState(home).is(DeepVenus.ALTAR.get())
                    && server.getBlockState(home).getValue(Resonator.CLEARED)) spawnAtLocation(net.minecraft.world.item.Items.AMETHYST_SHARD);
            Resonator.victory(server, home, player);
        }
    }

    @Override public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        if (bar != null) bar.addPlayer(player);
    }

    @Override public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        if (bar != null) bar.removePlayer(player);
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (home != null) tag.putLong("Post", home.asLong());
        tag.putInt("CastDelay", cooldown);
        tag.putInt("Verse", cycle);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("Post")) station(BlockPos.of(tag.getLong("Post")));
        cooldown = tag.getInt("CastDelay");
        cycle = tag.getInt("Verse");
    }
}
