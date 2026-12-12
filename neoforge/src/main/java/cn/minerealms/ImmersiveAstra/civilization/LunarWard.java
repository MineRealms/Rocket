package cn.minerealms.ImmersiveAstra.civilization;

import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

public final class LunarWard extends PathfinderMob {
    private static final EntityDataAccessor<Boolean> OPEN =
            SynchedEntityData.defineId(LunarWard.class, EntityDataSerializers.BOOLEAN);
    private UUID intruder;
    private int charge;

    public LunarWard(EntityType<? extends LunarWard> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 26)
                .add(Attributes.MOVEMENT_SPEED, 0).add(Attributes.KNOCKBACK_RESISTANCE, 1);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);

        builder.define(OPEN, false);
    }

    public boolean isOpen() {
        return entityData.get(OPEN);
    }

    @Override public boolean isPushable() {
        return false;
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (tickCount % 4 != 0) return;
        var server = (ServerLevel) level();
        Player target = server.getDifficulty() == Difficulty.PEACEFUL ? null :
                server.getNearestPlayer(getX(), getY(), getZ(), 5, entity -> entity instanceof Player player
                        && player.isAlive() && !player.isCreative() && !player.isSpectator()
                        && !player.isShiftKeyDown() && hasLineOfSight(player));
        if (target == null) {
            intruder = null;
            charge = 0;
            entityData.set(OPEN, false);
            return;
        }
        if (!target.getUUID().equals(intruder)) {
            intruder = target.getUUID();
            charge = 0;
        }
        entityData.set(OPEN, true);
        getLookControl().setLookAt(target, 30, 20);
        if (charge == 0 || charge == 16 || charge == 32) {
            playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.8f, 0.7f + charge / 40f);
            server.sendParticles(ParticleTypes.END_ROD, getX(), getY()+1.1, getZ(), 4, 0.16, 0.08, 0.16, 0.015);
        }
        charge += 4;
        if (charge == 40) {
            playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1, 0.65f);
            server.sendParticles(ParticleTypes.END_ROD, getX(), getY()+1, getZ(), 18, 0.2, 0.2, 0.2, 0.12);
            if (target.hurt(damageSources().mobAttack(this), 3))
                target.knockback(0.65, getX()-target.getX(), getZ()-target.getZ());
        }
        if (charge >= 64) charge = 0;
    }
}
