package cn.minerealms.ImmersiveAstra.fauna;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

public final class Mossback extends PathfinderMob {
    Mossback(EntityType<? extends Mossback> type, Level level) {
        super(type, level);
    }

    static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 12)
                .add(Attributes.MOVEMENT_SPEED, 0.22).add(Attributes.FOLLOW_RANGE, 8);
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        cn.minerealms.ImmersiveAstra.frontier.proxima.Forage.visit(this, false);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new PanicGoal(this, 1.35));
        goalSelector.addGoal(2, new AvoidEntityGoal<>(this, Player.class,
                entity -> entity instanceof Player player && !player.isCreative() && !player.isSpectator()
                        && !player.isShiftKeyDown(),
                4.0f, 1.0, 1.35, player -> true));
        goalSelector.addGoal(3, new WaterAvoidingRandomStrollGoal(this, 0.7));
    }
}
