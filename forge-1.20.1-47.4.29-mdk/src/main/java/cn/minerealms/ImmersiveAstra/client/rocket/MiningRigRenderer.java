package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.launch.LaunchMeshes;
import cn.minerealms.ImmersiveAstra.mining.MiningAppearance;
import cn.minerealms.ImmersiveAstra.mining.SpaceMining;
import cn.minerealms.ImmersiveAstra.mining.SpaceMiningMachine;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

public final class MiningRigRenderer {
    private static final Set<SpaceMiningMachine> LOADED = Collections.newSetFromMap(new WeakHashMap<>());

    private MiningRigRenderer() {}

    public static void init() { MinecraftForge.EVENT_BUS.register(MiningRigRenderer.class); }

    public static void track(SpaceMiningMachine rig) {
        if (LaunchMeshes.available()) Minecraft.getInstance().execute(() -> LOADED.add(rig));
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { LOADED.clear(); }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || !LaunchMeshes.available()
                || !MiningAppearance.ASSIMP.get() || LOADED.isEmpty()) return;
        var client = Minecraft.getInstance();
        if (client.level == null) return;
        var camera = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        var buffers = client.renderBuffers().bufferSource();
        for (var rig : LOADED) {
            if (rig.getLevel() != client.level || !rig.isFormed()) continue;
            var pos = rig.getPos();
            var front = rig.getFrontFacing();
            var center = Vec3.atBottomCenterOf(pos).add(0, -1, 0);
            var footprint = center.add(Vec3.atLowerCornerOf(front.getNormal()).scale(1 - rig.rig().width / 2.0));
            if (footprint.distanceToSqr(camera) > 128 * 128 || !client.level.hasChunkAt(pos)
                    || MetaMachine.getMachine(client.level, pos) != rig) continue;
            double half = rig.rig().width / 2.0;
            if (event.getFrustum() != null && !event.getFrustum().isVisible(new AABB(footprint.x - half, center.y,
                    footprint.z - half, footprint.x + half, center.y + rig.rig().height + 2, footprint.z + half))) continue;
            pose.pushPose();
            pose.translate(center.x - camera.x, center.y - camera.y, center.z - camera.z);
            pose.mulPose(Axis.YP.rotationDegrees(180 - front.toYRot()));
            NativeLaunchRenderer.drawAsset(SpaceMining.id("mining/" + rig.rig().id + ".glb"), pose, buffers,
                    LevelRenderer.getLightColor(client.level, pos), event.getPartialTick());
            pose.popPose();
        }
    }
}
