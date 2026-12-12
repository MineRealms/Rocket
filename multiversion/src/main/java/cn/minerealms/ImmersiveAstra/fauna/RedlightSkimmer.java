package cn.minerealms.ImmersiveAstra.fauna;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class RedlightSkimmer extends AmbientCreature {
    private Vec3 glide = Vec3.ZERO;

    RedlightSkimmer(EntityType<? extends RedlightSkimmer> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 4).add(Attributes.MOVEMENT_SPEED, 0.10);
    }

    @Override protected void customServerAiStep() {
        if ((tickCount + getId()) % 8 == 0 || horizontalCollision || verticalCollision) {
            double angle = glide.horizontalDistanceSqr() < 0.001 || horizontalCollision
                    ? random.nextDouble() * Mth.TWO_PI : Math.atan2(glide.z, glide.x) + (random.nextDouble() - 0.5);
            double dx = Math.cos(angle) * 0.14;
            double dz = Math.sin(angle) * 0.14;
            BlockPos forward = BlockPos.containing(getX() + dx * 7, getY(), getZ() + dz * 7);
            if (!level().hasChunkAt(forward)) {
                glide = Vec3.ZERO;
            } else {
                glide = new Vec3(dx, altitudeCorrection(forward), dz);
                setYRot((float)(angle * Mth.RAD_TO_DEG) - 90.0f);
                yBodyRot = getYRot();
                yHeadRot = getYRot();
            }
        }
        cn.minerealms.ImmersiveAstra.frontier.proxima.Forage.visit(this, false);
        setDeltaMovement(glide);
    }

    private double altitudeCorrection(BlockPos forward) {
        if (!level().getBlockState(forward).isAir()) return level().getBlockState(forward.above()).isAir() ? 0.10 : 0;
        for (int depth = 1; depth <= 4; depth++) {
            if (!level().getBlockState(forward.below(depth)).isAir())
                return Mth.clamp((forward.getY() - depth + 2.05 - getY()) * 0.16, -0.11, 0.10);
        }
        return -0.08;
    }
}
