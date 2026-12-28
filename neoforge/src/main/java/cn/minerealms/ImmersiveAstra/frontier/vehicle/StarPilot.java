package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.level.Level;

/** A real passenger. No automatic target search, including while on foot. */
public final class StarPilot extends PathfinderMob {
    public StarPilot(EntityType<? extends StarPilot> type, Level level) {
        super(type, level);
    }

    static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.ARMOR, 8)
                .add(Attributes.MOVEMENT_SPEED, .26);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new PanicGoal(this, 1.2));
        goalSelector.addGoal(2, new WaterAvoidingRandomStrollGoal(this, .8));
    }

    @Override public boolean hurt(DamageSource source, float damage) {
        var craft = getVehicle();
        if (!super.hurt(source, damage)) return false;
        if (craft instanceof Aircraft plane) plane.retaliate(source.getEntity());
        return true;
    }

    @Override public void rideTick() {
        super.rideTick();
        if (getVehicle() instanceof Aircraft plane) {
            setYRot(plane.getYRot());
            setYBodyRot(getYRot());
            setYHeadRot(getYRot());
            setXRot(plane.getXRot());
        }
    }
}
