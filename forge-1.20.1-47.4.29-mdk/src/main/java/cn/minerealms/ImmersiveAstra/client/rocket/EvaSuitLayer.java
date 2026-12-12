package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.equipment.EvaSuitItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RenderArmEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.List;
import java.util.Map;
import java.util.ArrayDeque;
import java.util.IdentityHashMap;

/** Rigid pieces follow vanilla bones, including crouching, swimming and slim player skins. */
public final class EvaSuitLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private EvaSuitLayer(PlayerRenderer renderer) { super(renderer); }

    static boolean wearing(AbstractClientPlayer player) { return player.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof EvaSuitItem; }

    private static void bone(String asset, ModelPart bone, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        try { bone.translateAndRotate(pose); EquipmentRenderer.draw(asset, pose, buffers, light); }
        finally { pose.popPose(); }
    }

    @Override public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player,
            float walk, float amount, float partial, float age, float yaw, float pitch) {
        if (!wearing(player) || player.isInvisible() || player.isSpectator()) return;
        var model = getParentModel();
        bone("eva_helmet", model.head, pose, buffers, light);
        bone("eva_torso", model.body, pose, buffers, light);
        bone("eva_left_arm", model.leftArm, pose, buffers, light);
        bone("eva_right_arm", model.rightArm, pose, buffers, light);
        bone("eva_left_leg", model.leftLeg, pose, buffers, light);
        bone("eva_right_leg", model.rightLeg, pose, buffers, light);
        bone("eva_left_boot", model.leftLeg, pose, buffers, light);
        bone("eva_right_boot", model.rightLeg, pose, buffers, light);
    }

    @Mod.EventBusSubscriber(modid=ExampleMod.MODID, bus=Mod.EventBusSubscriber.Bus.MOD, value=Dist.CLIENT)
    public static final class Registration {
        @SubscribeEvent public static void layers(EntityRenderersEvent.AddLayers event) {
            for (String skin : event.getSkins()) {
                PlayerRenderer renderer = event.getPlayerSkin(skin);
                if (renderer != null) renderer.addLayer(new EvaSuitLayer(renderer));
            }
        }
    }

    @Mod.EventBusSubscriber(modid=ExampleMod.MODID, value=Dist.CLIENT)
    public static final class Hands {
        private static final ModelPart RIGHT = new ModelPart(List.of(), Map.of());
        private static final ModelPart LEFT = new ModelPart(List.of(), Map.of());
        private static final Map<PlayerModel<?>, ArrayDeque<boolean[]>> VISIBILITY = new IdentityHashMap<>();
        static { RIGHT.setPos(-5, 2, 0); LEFT.setPos(5, 2, 0); }
        private static List<ModelPart> skin(PlayerModel<?> model) {
            return List.of(model.head, model.hat, model.body, model.leftArm, model.rightArm, model.leftLeg,
                    model.rightLeg, model.leftSleeve, model.rightSleeve, model.leftPants, model.rightPants, model.jacket);
        }
        @SubscribeEvent public static void beforePlayer(RenderPlayerEvent.Pre event) {
            if (!(event.getEntity() instanceof AbstractClientPlayer player) || !wearing(player) || player.isSpectator()) return;
            var model = event.getRenderer().getModel(); var parts = skin(model); boolean[] visible = new boolean[parts.size()];
            for (int i = 0; i < parts.size(); i++) { visible[i] = parts.get(i).visible; parts.get(i).visible = false; }
            VISIBILITY.computeIfAbsent(model, ignored -> new ArrayDeque<>()).push(visible);
        }
        @SubscribeEvent public static void afterPlayer(RenderPlayerEvent.Post event) {
            var model = event.getRenderer().getModel(); var history = VISIBILITY.get(model);
            if (history == null || history.isEmpty()) return;
            boolean[] visible = history.pop(); var parts = skin(model);
            for (int i = 0; i < parts.size(); i++) parts.get(i).visible = visible[i];
            if (history.isEmpty()) VISIBILITY.remove(model);
        }
        @SubscribeEvent public static void arm(RenderArmEvent event) {
            if (!wearing(event.getPlayer()) || event.getPlayer().isInvisible()) return;
            boolean right = event.getArm() == HumanoidArm.RIGHT;
            bone(right ? "eva_right_arm" : "eva_left_arm", right ? RIGHT : LEFT,
                    event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight());
            event.setCanceled(true);
        }
    }
}
