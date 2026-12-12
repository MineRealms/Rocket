package cn.minerealms.ImmersiveAstra.civilization;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class ArchiveGuardian extends PathfinderMob {
    private static final EntityDataAccessor<Boolean> EXPOSED =
            SynchedEntityData.defineId(ArchiveGuardian.class, EntityDataSerializers.BOOLEAN);
    private final ServerBossEvent bar = new ServerBossEvent(getDisplayName(), BossEvent.BossBarColor.BLUE,
            BossEvent.BossBarOverlay.NOTCHED_6);
    private BlockPos console;
    private int window, charge;

    public ArchiveGuardian(EntityType<? extends ArchiveGuardian> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 80).add(Attributes.KNOCKBACK_RESISTANCE, 1)
                .add(Attributes.MOVEMENT_SPEED, 0);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);

        builder.define(EXPOSED, false);
    }

    public boolean isExposed() { return entityData.get(EXPOSED); }
    @Override public boolean isPushable() { return false; }

    static String activate(ServerLevel level, BlockPos pos, BlockState state, Player player, ItemStack key) {
        if (!player.isShiftKeyDown() || !key.is(Civilization.STANDARD.get())) return "guardian_ready";
        if (level.getDifficulty() == Difficulty.PEACEFUL) return "guardian_peaceful";
        if (!level.getEntities(Civilization.ARCHIVE_GUARDIAN.get(), new AABB(pos).inflate(3),
                mob -> pos.equals(mob.console) && !mob.isRemoved()).isEmpty()) return "guardian_active";
        if (!aligned(level, pos, state.getValue(DialBlock.FACING), false)) return "guardian_align";
        var guardian = Civilization.ARCHIVE_GUARDIAN.get().create(level);
        if (guardian == null) return "guardian_blocked";
        guardian.console = pos.immutable();
        guardian.setPos(Vec3.atBottomCenterOf(pos.above()));
        if (!level.noCollision(guardian) || !level.addFreshEntity(guardian)) return "guardian_blocked";
        guardian.playSound(SoundEvents.BEACON_ACTIVATE, 0.9f, 0.65f);
        return "guardian_started";
    }

    private static boolean aligned(ServerLevel level, BlockPos pos, Direction front, boolean outward) {
        Direction side = front.getClockWise();
        for (Direction ray : new Direction[]{side, side.getOpposite()}) {
            BlockPos dial = pos.relative(ray, 3);
            if (!level.hasChunkAt(dial)) return false;
            var state = level.getBlockState(dial);
            if (!state.is(Civilization.MIRROR.get()) || state.getValue(DialBlock.FACING) != (outward ? ray : ray.getOpposite())) return false;
        }
        return true;
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (!(level() instanceof ServerLevel level) || console == null) return;
        var state = level.getBlockState(console);
        if (!state.is(Civilization.ARCHIVE.get()) || !state.getValue(BlockStateProperties.LIT)
                || level.getDifficulty() == Difficulty.PEACEFUL) { discard(); return; }

        var anchor = Vec3.atBottomCenterOf(console.above());
        if (distanceToSqr(anchor) > 0.001) {
            stopRiding();
            setDeltaMovement(Vec3.ZERO);
            setPos(anchor);
        }
        bar.setProgress(getHealth() / getMaxHealth());
        var front = state.getValue(DialBlock.FACING);
        // Let the optical circuit sleep at a chunk border until both sides are loaded.
        var side = front.getClockWise();
        if (!level.hasChunkAt(console.relative(side, 3)) || !level.hasChunkAt(console.relative(side.getOpposite(), 3))) return;
        if (window == 0 && tickCount % 5 == 0 && aligned(level, console, front, true)) {
            window = 100;
            charge = 0;
            entityData.set(EXPOSED, true);
            playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1, 1.5f);
        }
        if (window > 0) {
            if (--window == 0) {
                for (Direction ray : new Direction[]{side, side.getOpposite()}) {
                    BlockPos dial = console.relative(ray, 3);
                    var mirror = level.getBlockState(dial);
                    if (mirror.is(Civilization.MIRROR.get()))
                        level.setBlockAndUpdate(dial, mirror.setValue(DialBlock.FACING, ray.getOpposite()));
                }
                entityData.set(EXPOSED, false);
            }
            return;
        }

        Player target = level.getNearestPlayer(getX(), getY(), getZ(), 10,
                p -> p instanceof Player candidate && !candidate.isCreative() && !candidate.isSpectator() && hasLineOfSight(candidate));
        if (target == null) { charge = 0; return; }
        getLookControl().setLookAt(target);
        if (++charge % 15 == 0) {
            level.sendParticles(ParticleTypes.END_ROD, target.getX(), target.getY()+1, target.getZ(), 6, 0.3, 0.45, 0.3, 0.02);
            playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.8f, 0.6f + charge / 75f);
        }
        if (charge >= 60) {
            target.hurt(damageSources().mobAttack(this), 5);
            charge = 0;
        }
    }

    @Override public boolean hurt(DamageSource source, float damage) {
        return (isExposed() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) && super.hurt(source, damage);
    }

    @Override protected void dropCustomDeathLoot(ServerLevel server, DamageSource source, boolean recentlyHit) {
        super.dropCustomDeathLoot(server, source, recentlyHit);
        if (console != null && level() instanceof ServerLevel level && recentlyHit && getKillCredit() instanceof Player player) {
            boolean first = ArchiveRecords.get(level).firstRecovery(console);
            var reward = new ItemStack(first ? Civilization.ARCHIVE_CHART.get() : Items.AMETHYST_SHARD);
            if (first) {
                var dimension = level.dimension().location().toString();
                CustomData.update(DataComponents.CUSTOM_DATA, reward, tag -> {
                    tag.putLong("Archive", console.asLong());
                    tag.putString("Dimension", dimension);
                });
                reward.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(
                        java.util.List.of(Component.translatable("site.immersiveastra.archive_coordinates",
                                dimension, console.getX(), console.getY(), console.getZ()))));
            }
            if (!player.getInventory().add(reward)) player.drop(reward, false);
        }
    }

    @Override public void startSeenByPlayer(ServerPlayer player) { super.startSeenByPlayer(player); bar.addPlayer(player); }
    @Override public void stopSeenByPlayer(ServerPlayer player) { super.stopSeenByPlayer(player); bar.removePlayer(player); }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (console != null) tag.putLong("Console", console.asLong());
        tag.putInt("Window", window);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        console = tag.contains("Console") ? BlockPos.of(tag.getLong("Console")) : null;
        window = Math.min(100, Math.max(0, tag.getInt("Window")));
        entityData.set(EXPOSED, window > 0);
    }
}
