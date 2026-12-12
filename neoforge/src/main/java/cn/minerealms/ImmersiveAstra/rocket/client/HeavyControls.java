package cn.minerealms.ImmersiveAstra.rocket.client;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.rocket.*;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.network.PacketDistributor;
import com.mojang.blaze3d.platform.InputConstants;

@EventBusSubscriber(modid = Astra.MOD_ID, value = Dist.CLIENT)
public final class HeavyControls {
    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.immersiveastra." + name, code, "key.categories.immersiveastra");
    }
    private static final KeyMapping CABIN = key("cabin", InputConstants.KEY_V);
    private static final KeyMapping HOLD = key("hold", InputConstants.KEY_R);
    private static final KeyMapping DOCK = key("dock", InputConstants.KEY_G);
    private static final KeyMapping LIGHTS = key("lights", InputConstants.KEY_L);
    private static final KeyMapping RETURN = key("return", InputConstants.KEY_J);
    private static final KeyMapping LOWER = key("lower", InputConstants.KEY_C);
    private static final KeyMapping[] ACTIONS = {CABIN, HOLD, DOCK, LIGHTS, RETURN};

    @SubscribeEvent public static void register(RegisterKeyMappingsEvent event) {
        for (var key : ACTIONS) event.register(key);
        event.register(LOWER);
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        int input = 0;
        for (int i = 0; i < ACTIONS.length; i++) while (ACTIONS[i].consumeClick()) input |= 64 << i;
        if (mc.player == null || mc.level == null || mc.isPaused()) return;
        for (var craft : mc.level.getEntitiesOfClass(RocketEntity.class, mc.player.getBoundingBox().inflate(220))) {
            if (craft.throttle() == 0 || craft.stage() == MissionPhase.DEORBIT) continue;
            double depth = switch (craft.stage()) {
                case ASCENT1 -> 113;
                case ASCENT2 -> 69;
                default -> 37;
            };
            for (int i = 0; i < 8; i++) {
                var rng = mc.level.random;
                mc.level.addParticle(i < 4 ? ParticleTypes.FLAME : ParticleTypes.CAMPFIRE_COSY_SMOKE,
                        craft.getX() + rng.nextGaussian() * 2, craft.getY() - depth,
                        craft.getZ() + rng.nextGaussian() * 2, 0, -.8, 0);
            }
        }
        if (!(mc.player.getVehicle() instanceof RocketEntity ship) || mc.screen != null) return;
        if (input == 0 && mc.player.tickCount % 2 != 0) return;
        var opts = mc.options;
        var movement = new KeyMapping[]{opts.keyUp, opts.keyDown, opts.keyLeft, opts.keyRight, opts.keyJump, LOWER};
        for (int i = 0; i < movement.length; i++) if (movement[i].isDown()) input |= 1 << i;
        PacketDistributor.sendToServer(new HeavySystems.Control(ship.getId(), input));
    }

    @SubscribeEvent public static void hud(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || !(mc.player.getVehicle() instanceof RocketEntity ship)) return;
        var state = ship.state();
        var gui = event.getGuiGraphics();
        var text = Component.translatable("astra.launch.hud", ship.stage().name(),
                Math.round(100 * state.getDouble("Fuel")), Math.round(100 * state.getDouble("RCS")),
                Math.round(100 * state.getDouble("Power")));
        gui.drawString(mc.font, text, 8, gui.guiHeight()-48, 0xff92e7c0);
        if (ship.stage() == MissionPhase.ORBIT) {
            var hints = Component.translatable("astra.launch.keys",
                    CABIN.getTranslatedKeyMessage(), HOLD.getTranslatedKeyMessage(), DOCK.getTranslatedKeyMessage(),
                    LIGHTS.getTranslatedKeyMessage(), RETURN.getTranslatedKeyMessage());
            gui.drawString(mc.font, hints, 8, gui.guiHeight()-60, 0xffe1b76e);
        }
    }
}
