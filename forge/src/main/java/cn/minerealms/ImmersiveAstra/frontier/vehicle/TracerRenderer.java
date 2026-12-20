package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.IA;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayDeque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/** Short-lived luminous streaks, depth tested and batched once for the entire scene. */
@Mod.EventBusSubscriber(modid = IA.MODID, value = Dist.CLIENT)
public final class TracerRenderer {
    private record Shot(Vec3 start, Vec3 end, int color, long tick) {}
    private static final ArrayDeque<Shot> shots = new ArrayDeque<>();
    private static ClientLevel world;
    private TracerRenderer() {}

    static void add(Vec3 start, Vec3 end, int color) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        if (world != level) shots.clear();
        world = level;
        if (shots.size() >= 128) shots.removeFirst();
        shots.addLast(new Shot(start, end, color, level.getGameTime()));
    }

    @SubscribeEvent public static void clear(net.minecraftforge.event.level.LevelEvent.Unload event) {
        if (event.getLevel() == world) { shots.clear(); world = null; }
    }

    @SubscribeEvent public static void draw(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || shots.isEmpty()) return;
        var client = Minecraft.getInstance();
        if (world != client.level || world == null) return;
        long tick = world.getGameTime();
        while (!shots.isEmpty() && tick - shots.peekFirst().tick >= 4) shots.removeFirst();
        if (shots.isEmpty()) return;
        var origin = event.getCamera().getPosition();
        var buffers = client.renderBuffers().bufferSource();
        var type = RenderType.lightning();
        var vertices = buffers.getBuffer(type);
        var mat = event.getPoseStack().last().pose();
        for (var shot : shots) {
            float age = (tick - shot.tick + event.getPartialTick()) / 4f;
            var a = shot.start.subtract(origin);
            var b = shot.end.subtract(origin);
            var axis = b.subtract(a);
            var side = axis.cross(a).normalize();
            if (side.lengthSqr() < .1) side = new Vec3(1,0,0);
            var tail = a.lerp(b, Math.max(0, age * 1.45 - .5));
            var head = a.lerp(b, Math.min(1, age * 1.45 + .15));
            double width = .055 + Math.min(.13, tail.length() * .002);
            strip(mat, vertices, a, b, side.scale(width * .53), shot.color, (int)(105 * (1-age)));
            strip(mat, vertices, tail, head, side.scale(width * 1.8), shot.color, 165);
            strip(mat, vertices, tail, head, side.scale(width * .51), 0xfff9dc, 255);
        }
        buffers.endBatch(type);
    }

    private static void strip(Matrix4f mat, VertexConsumer v, Vec3 a, Vec3 b, Vec3 side, int rgb, int alpha) {
        point(mat, v, a.subtract(side), rgb, alpha);
        point(mat, v, b.subtract(side), rgb, alpha);
        point(mat, v, b.add(side), rgb, alpha);
        point(mat, v, a.add(side), rgb, alpha);
    }

    private static void point(Matrix4f mat, VertexConsumer v, Vec3 p, int rgb, int alpha) {
        v.vertex(mat, (float)p.x, (float)p.y, (float)p.z)
                .color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, alpha).endVertex();
    }
}
