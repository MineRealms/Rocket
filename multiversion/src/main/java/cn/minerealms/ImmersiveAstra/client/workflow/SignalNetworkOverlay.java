package cn.minerealms.ImmersiveAstra.client.workflow;

import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.component.DataComponents;
import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.workflow.WorkflowFacilities;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import java.util.LinkedHashMap;
import java.util.Map;

@EventBusSubscriber(modid = Astra.MOD_ID, value = Dist.CLIENT)
public final class SignalNetworkOverlay {
    private static Inspection inspection;

    private SignalNetworkOverlay() {}

    public static void receive(CompoundTag data) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || !data.hasUUID("Center")) {
            inspection = null;
            return;
        }
        var points = new LinkedHashMap<BlockPos, Mark>();
        for (var entry : data.getList("Points", Tag.TAG_COMPOUND)) {
            var point = (CompoundTag) entry;
            points.put(BlockPos.of(point.getLong("Pos")),
                    new Mark(point.getString("Kind"), point.getString("State"), point.getInt("Value")));
        }
        inspection = new Inspection(mc.level, data.getString("Dimension"), data.getString("Mode"),
                data.getInt("Hidden"), mc.level.getGameTime() + 65, data.getUUID("Center"), points);
    }

    private static Inspection active(Minecraft mc) {
        if (inspection == null || mc.level != inspection.level || mc.player == null || mc.options.hideGui
                || mc.level.getGameTime() > inspection.until
                || !mc.level.dimension().location().toString().equals(inspection.dimension)) return null;
        var stack = mc.player.getMainHandItem();
        if (!stack.is(WorkflowFacilities.INSPECTOR.get())) stack = mc.player.getOffhandItem();
        if (!stack.is(WorkflowFacilities.INSPECTOR.get())) return null;
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return tag.hasUUID("InspectorCenter")
                && inspection.center.equals(tag.getUUID("InspectorCenter")) && tag.getInt("InspectorMode") > 0
                ? inspection : null;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        var mc = Minecraft.getInstance();
        var current = active(mc);
        if (current == null || current.points.isEmpty()) return;
        var camera = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        var buffers = mc.renderBuffers().bufferSource();
        var lines = buffers.getBuffer(RenderType.lines());
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        for (var entry : current.points.entrySet()) {
            var pos = entry.getKey();
            var mark = entry.getValue();
            int color = mark.color();
            var bounds = new AABB(pos).inflate(mark.wire() ? -.22 : .023);
            if (mark.wire()) bounds = new AABB(bounds.minX, pos.getY() + .03, bounds.minZ,
                    bounds.maxX, pos.getY() + .16, bounds.maxZ);
            LevelRenderer.renderLineBox(pose, lines, bounds, (color >> 16 & 255) / 255F,
                    (color >> 8 & 255) / 255F, (color & 255) / 255F, mark.wire() ? .8F : 1F);
        }
        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }

    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        var current = active(mc);
        if (current == null) return;
        var graphics = event.getGuiGraphics();
        graphics.drawString(mc.font, text("summary", text(current.mode), current.points.size()), 8, 8, 0xffe5ecf2);
        var kinds = new LinkedHashMap<String, Mark>();
        current.points.values().forEach(mark -> kinds.putIfAbsent(
                mark.state.equals("online") ? mark.kind : mark.state, mark));
        int line = 19;
        for (var entry : kinds.entrySet()) {
            graphics.drawString(mc.font, text(entry.getKey()), 8, line, entry.getValue().color());
            line += 10;
        }
        if (current.hidden > 0) graphics.drawString(mc.font, text("hidden", current.hidden), 8, line, 0xffe5ecf2);
        Mark mark = mc.hitResult instanceof BlockHitResult hit ? current.points.get(hit.getBlockPos()) : null;
        if (mark != null) {
            Component description = mark.value < 0 ? Component.empty().append(text(mark.kind)).append("  ").append(text(mark.state))
                    : text("signal_value", text(mark.kind), text(mark.state), mark.value);
            int x = (graphics.guiWidth() - mc.font.width(description)) / 2;
            graphics.drawString(mc.font, description, x, graphics.guiHeight() / 2 + 16, mark.color());
        }
    }

    private static Component text(String id, Object... args) {
        return Component.translatable("immersiveastra.workflow.inspector." + id, args);
    }

    private record Mark(String kind, String state, int value) {
        boolean wire() { return kind.equals("red") || kind.equals("green"); }

        int color() {
            if (state.equals("missing")) return 0xffff636d;
            if (state.equals("offline")) return 0xffffb263;
            return switch (kind) {
                case "red" -> 0xffea7182;
                case "green" -> 0xff64db75;
                case "core" -> 0xffe8f7ff;
                case "signal_in" -> 0xff61caff;
                case "signal_out" -> 0xffb9f885;
                case "processor", "relay_tx", "relay_rx" -> 0xffffd58a;
                case "sealed_send", "sealed_receive" -> 0xff77e4e6;
                case "item_input", "item_output", "fluid_input" -> 0xff4fe29d;
                case "public_send", "public_receive" -> 0xffa8abff;
                default -> 0xffdb9fff;
            };
        }
    }

    private record Inspection(net.minecraft.client.multiplayer.ClientLevel level, String dimension, String mode,
                              int hidden, long until, java.util.UUID center, Map<BlockPos, Mark> points) {}
}
