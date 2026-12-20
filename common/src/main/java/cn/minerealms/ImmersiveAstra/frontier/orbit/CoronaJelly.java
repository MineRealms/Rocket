package cn.minerealms.ImmersiveAstra.frontier.orbit;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Floats around the severed cargo cable. Dazzles nearby explorers after a visible warning. */
final class CoronaJelly extends PathfinderMob {
    private BlockPos origin;

    CoronaJelly(EntityType<? extends CoronaJelly> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 22)
                .add(Attributes.KNOCKBACK_RESISTANCE, .85).add(Attributes.MOVEMENT_SPEED, .15);
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (origin != null) tag.putLong("DriftOrigin",origin.asLong());
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("DriftOrigin")) origin=BlockPos.of(tag.getLong("DriftOrigin"));
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (!(level() instanceof ServerLevel level)) return;
        if (origin==null) origin=blockPosition();
        var tag=getPersistentData();
        boolean calm=false;
        if (tag.hasUUID(OrbitalSalvage.STATION)) {
            var signal = SalvageData.get(level).find(tag.getUUID(OrbitalSalvage.STATION));
            calm=signal==null || signal.has(SalvageData.EAST);
        }
        double t = tickCount * .035;
        var target=Vec3.atBottomCenterOf(origin).add(1.35*Math.cos(t),.65+.45*Math.sin(t*1.7),1.1*Math.sin(t));
        Vec3 delta=target.subtract(position());
        setDeltaMovement(delta.scale(Math.min(.1,.17/Math.max(.01,delta.length()))));
        if (level.getDifficulty()==Difficulty.PEACEFUL || calm) return;
        int phase=tickCount%120;
        if (phase>=100 && phase%4==0) {
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK,getX(),getY()+.9,getZ(),9,.65,.5,.65,.03);
        } else if (phase==0) {
            level.playSound(null, blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, .5F, .65F);
            for (Player player:level.getEntitiesOfClass(Player.class,getBoundingBox().inflate(4))) {
                if (player.isCreative() || player.isSpectator() || distanceToSqr(player)>16 || !hasLineOfSight(player)) continue;
                player.addEffect(new MobEffectInstance(MobEffects.DARKNESS,50));
                player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,40));
            }
        }
    }
}
