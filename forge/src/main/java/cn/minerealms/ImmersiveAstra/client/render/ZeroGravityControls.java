package cn.minerealms.ImmersiveAstra.client.render;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.dimension.FlightGravity;
import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import net.minecraft.world.effect.MobEffects;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = IA.MODID, value = Dist.CLIENT)
public final class ZeroGravityControls {
    private ZeroGravityControls() {}

    @SubscribeEvent
    public static void move(MovementInputUpdateEvent event) {
        var player = event.getEntity();
        if (!PlanetRegistry.zeroGravity(player.level()) || !player.isNoGravity()
                || player.getAbilities().flying || player.isSpectator() || player.isPassenger()
                || !player.isAlive() || player.isSleeping() || player.isFallFlying()
                || player.isInWaterOrBubble() || player.isInLava() || player.hasEffect(MobEffects.LEVITATION)) return;

        var input = event.getInput();
        if (!input.jumping && !input.shiftKeyDown) return;
        var motion = player.getDeltaMovement();
        double y = FlightGravity.verticalThrust(motion.y, input.jumping, input.shiftKeyDown);
        player.setDeltaMovement(motion.x, y, motion.z);
        player.fallDistance = 0;
    }
}
