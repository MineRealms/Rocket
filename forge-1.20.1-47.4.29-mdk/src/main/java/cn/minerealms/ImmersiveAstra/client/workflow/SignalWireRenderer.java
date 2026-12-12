package cn.minerealms.ImmersiveAstra.client.workflow;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID, value = Dist.CLIENT)
public final class SignalWireRenderer {
    private static ClientLevel world;
    private static List<List<Vec3>> spans = List.of();

    private SignalWireRenderer() {}

    public static void receive(CompoundTag data) {
        var level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().toString().equals(data.getString("Dimension"))) return;
        world = level;
        var updated = new ArrayList<List<Vec3>>();
        for (var entry : data.getList("Wires", Tag.TAG_COMPOUND)) {
            var tag = (CompoundTag) entry;
            updated.add(catenary(anchor(tag.getLong("A"), tag.getInt("ASide"), tag.getDouble("AOffset")),
                    anchor(tag.getLong("B"), tag.getInt("BSide"), tag.getDouble("BOffset"))));
        }
        spans = List.copyOf(updated);
    }

    private static Vec3 anchor(long packed, int face, double offset) {
        var pos = BlockPos.of(packed);
        if (face == 0) return Vec3.atBottomCenterOf(pos).add(0, .78, 0);
        var normal = net.minecraft.core.Direction.from3DDataValue(face - 1).getNormal();
        return Vec3.atCenterOf(pos).add(normal.getX() * offset, normal.getY() * offset, normal.getZ() * offset);
    }

    private static List<Vec3> catenary(Vec3 start, Vec3 end) {
        double horizontal = Math.hypot(end.x - start.x, end.z - start.z);
        if (horizontal < .001) return List.of(start, end);
        double rise = end.y - start.y;
        double length = start.distanceTo(end) + horizontal * .035;
        double span = Math.sqrt((length - rise) * (length + rise));
        double low = horizontal / 48, high = horizontal * 50;
        for (int i = 0; i < 24; i++) {
            double a = (low + high) * .5;
            if (2 * a * Math.sinh(horizontal / (2 * a)) > span) low = a;
            else high = a;
        }
        double a = (low + high) * .5;
        double shift = Math.log((rise + length) / span);
        double baseline = Math.cosh(shift - horizontal / (2 * a));
        int segments = Math.max(6, (int) Math.ceil(length * 2));
        var points = new ArrayList<Vec3>(segments + 1);
        points.add(start);
        for (int i = 1; i < segments; i++) {
            double t = (double) i / segments;
            var point = start.lerp(end, t);
            double y = start.y + a * (Math.cosh(shift + horizontal * (t - .5) / a) - baseline);
            points.add(new Vec3(point.x, y, point.z));
        }
        points.add(end);
        return points;
    }

    @SubscribeEvent
    public static void disconnect(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        world = null;
        spans = List.of();
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || world != mc.level || spans.isEmpty()) return;
        var camera = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        var buffer = mc.renderBuffers().bufferSource();
        var lines = buffer.getBuffer(RenderType.lines());
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        var transform = pose.last();
        for (var span : spans) {
            for (int i = 1; i < span.size(); i++) {
                var start = span.get(i - 1);
                var end = span.get(i);
                var tangent = end.subtract(start).normalize();
                vertex(lines, transform, start, tangent);
                vertex(lines, transform, end, tangent);
            }
        }
        pose.popPose();
        buffer.endBatch(RenderType.lines());
    }

    private static void vertex(VertexConsumer lines, PoseStack.Pose pose, Vec3 point, Vec3 normal) {
        lines.vertex(pose.pose(), (float) point.x, (float) point.y, (float) point.z)
                .color(201, 119, 53, 255)
                .normal(pose.normal(), (float) normal.x, (float) normal.y, (float) normal.z).endVertex();
    }
}
