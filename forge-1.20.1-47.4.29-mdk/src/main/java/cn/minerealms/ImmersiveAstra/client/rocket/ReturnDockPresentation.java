package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.freight.ReturnDockMachine;
import cn.minerealms.ImmersiveAstra.launch.LaunchMeshes;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID, value = Dist.CLIENT)
public final class ReturnDockPresentation {
    private ReturnDockPresentation() {}

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES
                || !ModList.get().isLoaded("gtceu") || !LaunchMeshes.available()) return;
        var client = Minecraft.getInstance();
        var world = client.level;
        if (world == null) return;
        var camera = event.getCamera().getPosition();
        for (var dock : ReturnDockMachine.loadedClient(world)) {
            if (!dock.renderFormed() || !dock.landing().closerToCenterThan(camera, 96)) continue;
            if (event.getFrustum() != null && !event.getFrustum().isVisible(new AABB(dock.landing()).inflate(6, 1, 6))) continue;
            var pose = event.getPoseStack();
            var offset = Vec3.atBottomCenterOf(dock.getPos()).subtract(camera);
            pose.pushPose();
            pose.translate(offset.x, offset.y, offset.z);
            pose.mulPose(Axis.YP.rotationDegrees(180 - dock.getFrontFacing().toYRot()));
            if (!dock.heavy()) NativeLaunchRenderer.drawModel("return_dock/deck.glb", pose, client.renderBuffers().bufferSource(),
                    LevelRenderer.getLightColor(world, dock.landing()), event.getPartialTick());
            pose.popPose();
        }
    }
}
