package cn.minerealms.ImmersiveAstra.telemetry.client;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.freight.ReturnDockMachine;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid = Astra.MOD_ID, value = Dist.CLIENT)
public final class ReturnDockPresentation {
    private static TelemetryMesh deck;
    private static boolean failed;

    private ReturnDockPresentation() {}

    static void reset() { deck=null; failed=false; }

    private static boolean ready(Minecraft client) {
        if (failed) return false;
        if (deck != null) return true;
        try {
            deck = TelemetryMesh.read(client.getResourceManager(),"return_dock/deck");
            return true;
        } catch (Exception error) {
            failed = true;
            com.mojang.logging.LogUtils.getLogger().warn("Return dock overlay unavailable",error);
            return false;
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || failed) return;
        var client = Minecraft.getInstance();
        var world = client.level;
        if (world == null) return;
        var camera = event.getCamera().getPosition();
        for (var dock : ReturnDockMachine.loadedClient(world)) {
            if (dock.heavy() || !dock.renderFormed() || !dock.landing().closerToCenterThan(camera, 96)) continue;
            if (event.getFrustum() != null && !event.getFrustum().isVisible(new AABB(dock.landing()).inflate(6, 1, 6))) continue;
            if (!ready(client)) break;
            var pose = event.getPoseStack();
            var offset = Vec3.atBottomCenterOf(dock.getPos()).subtract(camera);
            pose.pushPose();
            pose.translate(offset.x, offset.y, offset.z);
            pose.mulPose(Axis.YP.rotationDegrees(180 - dock.getFrontFacing().toYRot()));
            deck.draw(pose, client.renderBuffers().bufferSource(), LevelRenderer.getLightColor(world, dock.landing()));
            pose.popPose();
        }
    }
}
