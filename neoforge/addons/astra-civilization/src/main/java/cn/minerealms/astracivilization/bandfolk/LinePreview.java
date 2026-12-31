package cn.minerealms.astracivilization.bandfolk;

import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** A local ghost view. No fake block entities or client-side world writes. */
@net.neoforged.fml.common.EventBusSubscriber(modid = Bandfolk.ID, value = Dist.CLIENT)
public final class LinePreview {
    private static final int READY = 0x38ebbb, MISSING = 0xffbc40, BLOCKED = 0xff504f;
    private static final Direction[] SIDES = Direction.values();
    private static final String KEY = "ledger.bandfolk.preview.";
    private record Ghost(BandNetwork.Marker mark, ItemStack item, AABB bounds) {
        Ghost(BandNetwork.Marker mark) {
            this(mark, new ItemStack(mark.state().getBlock()), new AABB(mark.pos()));
        }

        boolean directional() {
            return mark.links() == 0 && (mark.front() != Direction.UP || mark.state().hasProperty(BlockStateProperties.FACING));
        }
    }

    private static List<Ghost> ghosts = List.of();
    private static Ghost selected, firstIssue;
    private static ClientLevel world;
    private static long until;
    private static String name;
    private static Component counts;

    static void show(BandNetwork.Preview packet) {
        var level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(packet.dimension())) return;
        clear();
        if (packet.cells().isEmpty()) return;
        world = level;
        until = level.getGameTime() + 2400;
        name = packet.name();
        ghosts = packet.cells().stream().limit(LinePlan.LIMIT).map(Ghost::new).toList();
        int missing = 0, blocked = 0;
        for (var ghost : ghosts) {
            if (ghost.mark.color() == BLOCKED) {
                if (blocked++ == 0) firstIssue = ghost;
            } else if (ghost.mark.color() == MISSING) {
                if (firstIssue == null) firstIssue = ghost;
                missing++;
            }
        }
        counts = Component.empty()
                .append(count("ready", "就绪 %s", ghosts.size() - missing - blocked, READY))
                .append("   ").append(count("missing", "缺料 %s", missing, MISSING))
                .append("   ").append(count("blocked", "受阻 %s", blocked, 0xff7977));
    }

    private static Component count(String key, String fallback, int value, int color) {
        return Component.translatableWithFallback(KEY + key, fallback, value).withStyle(s -> s.withColor(color));
    }

    private static void clear() {
        ghosts = List.of();
        selected = firstIssue = null;
        world = null;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    @SubscribeEvent
    public static void label(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (ghosts.isEmpty() || mc.level != world || mc.player == null || mc.options.hideGui || mc.screen != null) return;
        var gui = event.getGuiGraphics();
        var font = mc.font;
        var detail = selected != null ? selected : firstIssue;
        boolean held = BandLedger.held(mc.player);
        int width = Math.min(180, gui.guiWidth() / 2 - 34);
        int x = 12, y = Math.max(49, gui.guiHeight() / 5);
        int rows = 2 + (held ? 2 : 1) + (detail == null ? 0 : detail.mark.issue().isEmpty() ? 2 : 3);
        int bottom = y + rows * 12 + 6;
        gui.fill(x - 7, y - 5, x + width + 6, bottom, 0xdc0c1923);
        gui.fill(x - 7, y - 5, x - 5, bottom, 0xff000000 | (firstIssue == null ? READY : firstIssue.mark.color()));
        line(gui, font, Component.literal(name), x, y, width, 0xfff4faff);
        line(gui, font, counts, x, y + 12, width, 0xffffffff);
        y += 25;
        if (detail != null) {
            var mark = detail.mark;
            var facing = detail.directional() ? Component.translatableWithFallback(KEY + "facing", "朝%s",
                    Component.translatableWithFallback(KEY + mark.front().getName(), mark.front().getName())) : Component.empty();
            int space = width - font.width(facing);
            var title = detail.item.getHoverName().getString();
            if (font.width(title) > space - 4) title = font.plainSubstrByWidth(title, space - 4 - font.width("…")) + "…";
            gui.drawString(font, title, x, y, 0xfff4faff, false);
            gui.drawString(font, facing, x + space, y, 0xff9cecff, false);
            y += 12;
            if (!mark.issue().isEmpty()) {
                line(gui, font, Component.literal(mark.issue()), x, y, width, mark.color() == BLOCKED ? 0xffff7977 : 0xffffc763);
                y += 12;
            }
            line(gui, font, Component.literal(mark.pos().toShortString()), x, y, width, 0xffb8cfda);
            y += 12;
        }
        gui.fill(x, y, x + width, y + 1, 0x556e9ab4);
        y += 5;
        if (held) {
            var use = mc.options.keyUse.getTranslatedKeyMessage();
            line(gui, font, Component.translatableWithFallback(KEY + "open", "%s打开蓝图", use), x, y, width, 0xff9cecff);
            line(gui, font, Component.translatableWithFallback(KEY + "move", "%s+%s地面移位",
                    mc.options.keyShift.getTranslatedKeyMessage(), use), x, y + 12, width, 0xffd2e4ec);
        } else {
            line(gui, font, Component.translatableWithFallback(KEY + "hold", "手持伙计账册操作"), x, y, width, 0xff9cecff);
        }
    }

    private static void line(GuiGraphics gui, Font font, Component text, int x, int y, int width, int color) {
        int length = font.width(text);
        if (length <= width) {
            gui.drawString(font, text, x, y, color, false);
            return;
        }
        // Allow long remapped key names and localized totals to fit on small screens.
        float scale = (float) width / length;
        gui.pose().pushPose();
        gui.pose().translate(x, y + (1 - scale) * font.lineHeight / 2, 0);
        gui.pose().scale(scale, scale, 1);
        gui.drawString(font, text, 0, 0, color, false);
        gui.pose().popPose();
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ghosts.isEmpty()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != world || world.getGameTime() > until) {
            clear();
            return;
        }
        if (mc.options.hideGui) return;
        var eye = event.getCamera().getPosition();
        var end = eye.add(new Vec3(event.getCamera().getLookVector()).scale(32));
        var visible = new ArrayList<Ghost>();
        selected = null;
        double distance = Double.POSITIVE_INFINITY;
        for (var ghost : ghosts) {
            if (!ghost.mark.pos().closerToCenterThan(eye, 48) || !event.getFrustum().isVisible(ghost.bounds)) continue;
            visible.add(ghost);
            var hit = ghost.bounds.clip(eye, end);
            if (hit.isPresent() && eye.distanceToSqr(hit.get()) < distance) {
                selected = ghost;
                distance = eye.distanceToSqr(hit.get());
            }
        }
        if (visible.isEmpty()) return;
        var pose = event.getPoseStack();
        var buffers = Layers.BUFFERS;
        var fill = buffers.getBuffer(Layers.FILL);
        var lines = buffers.getBuffer(Layers.EDGES);
        var hidden = buffers.getBuffer(Layers.HIDDEN);
        for (var ghost : visible) {
            var mark = ghost.mark;
            var pos = mark.pos();
            pose.pushPose();
            pose.translate(pos.getX() + .5 - eye.x, pos.getY() + .5 - eye.y, pos.getZ() + .5 - eye.z);
            box(pose, fill, -.48, -.48, -.48, .48, .48, .48, mark.color(),
                    ghost == selected ? .23f : mark.color() == BLOCKED ? .17f : .075f);
            frame(pose, lines, .482, mark.color(), 1);
            if (ghost == selected) frame(pose, lines, .52, 0xffffff, 1);
            if (mark.color() == BLOCKED) {
                frame(pose, hidden, .482, BLOCKED, .8f);
                pose.pushPose();
                pose.mulPose(event.getCamera().rotation());
                cross(pose, lines);
                cross(pose, hidden);
                pose.popPose();
            }
            if (mark.links() != 0) cable(pose, fill, mark.links());
            boolean vanilla = mark.state().is(Blocks.BARREL) || mark.state().is(Blocks.HOPPER);
            if (ghost.directional()) {
                if (vanilla) pose.pushPose();
                var front = mark.front();
                if (front.getAxis().isHorizontal()) pose.mulPose(Axis.YP.rotationDegrees(180 - front.toYRot()));
                else pose.mulPose(Axis.XP.rotationDegrees(90 * front.getStepY()));
                arrow(pose, fill);
                if (vanilla) pose.popPose();
            }
            float size = mark.links() == 0 ? .86f : .35f;
            pose.scale(size, size, size);
            if (vanilla) {
                // The hopper item is flat. Both vanilla block models already include their state rotation.
                pose.translate(-.5, -.5, -.5);
                mc.getBlockRenderer().renderSingleBlock(mark.state(), pose, buffers, LightTexture.FULL_BRIGHT,
                        OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
            } else {
                mc.getItemRenderer().renderStatic(ghost.item, ItemDisplayContext.NONE, LightTexture.FULL_BRIGHT,
                        OverlayTexture.NO_OVERLAY, pose, buffers, mc.level, 0);
            }
            pose.popPose();
        }
        buffers.endLastBatch();
        buffers.endBatch(Layers.FILL);
        buffers.endBatch(Layers.EDGES);
        buffers.endBatch(Layers.HIDDEN);
    }

    private static void frame(PoseStack pose, VertexConsumer lines, double r, int rgb, float alpha) {
        LevelRenderer.renderLineBox(pose, lines, -r, -r, -r, r, r, r,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    }

    private static void cross(PoseStack pose, VertexConsumer lines) {
        var p = pose.last();
        for (int sign = -1; sign <= 1; sign += 2) {
            lines.addVertex(p.pose(), -.16f, -.16f * sign, 0).setColor(255, 80, 79, 255).setNormal(p, 1, sign, 0);
            lines.addVertex(p.pose(), .16f, .16f * sign, 0).setColor(255, 80, 79, 255).setNormal(p, 1, sign, 0);
        }
    }

    private static void box(PoseStack pose, VertexConsumer fill, double x, double y, double z,
                            double x2, double y2, double z2, int rgb, float alpha) {
        LevelRenderer.addChainedFilledBoxVertices(pose, fill, x, y, z, x2, y2, z2,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    }

    private static void cable(PoseStack pose, VertexConsumer fill, int links) {
        for (var side : SIDES) {
            if ((links & LinePlan.bit(side)) == 0) continue;
            pose.pushPose();
            pose.mulPose(side.getRotation());
            box(pose, fill, -.095, 0, -.095, .095, .55, .095, 0x31ccff, .82f);
            box(pose, fill, -.12, .37, -.12, .12, .43, .12, 0xe2fbff, 1);
            pose.popPose();
        }
    }

    // GT's inventory model faces north. Place a chevron on top and a matching tab on its front.
    private static void arrow(PoseStack pose, VertexConsumer fill) {
        box(pose, fill, -.15, .34, -.46, .15, .4, -.44, 0xe2fbff, 1);
        pose.pushPose();
        pose.translate(0, .456, -.38);
        pose.mulPose(Axis.YP.rotationDegrees(45));
        box(pose, fill, -.032, -.012, -.032, .032, .012, .23, 0xe2fbff, 1);
        box(pose, fill, -.23, -.012, -.032, .032, .012, .032, 0xe2fbff, 1);
        pose.popPose();
    }

    // Own all batches. Only draw the red warning through obstructions and never write overlay depth.
    private static final class Layers extends RenderType {
        private Layers(String name, VertexFormat format, VertexFormat.Mode mode, int size, boolean crumbling,
                       boolean sort, Runnable setup, Runnable clear) {
            super(name, format, mode, size, crumbling, sort, setup, clear);
        }

        static final RenderType FILL = create("bandfolk_preview_fill", DefaultVertexFormat.POSITION_COLOR,
                VertexFormat.Mode.TRIANGLE_STRIP, 32768, false, false, CompositeState.builder()
                        .setShaderState(POSITION_COLOR_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setWriteMaskState(COLOR_WRITE).createCompositeState(false));
        static final RenderType EDGES = edges("bandfolk_preview_edges", LEQUAL_DEPTH_TEST);
        static final RenderType HIDDEN = edges("bandfolk_preview_blocked", GREATER_DEPTH_TEST);
        static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediateWithBuffers(
                new java.util.LinkedHashMap<RenderType, ByteBufferBuilder>() {{
                    put(FILL, new ByteBufferBuilder(32768));
                    put(EDGES, new ByteBufferBuilder(32768));
                    put(HIDDEN, new ByteBufferBuilder(8192));
                }}, new ByteBufferBuilder(65536));

        private static RenderType edges(String name, DepthTestStateShard depth) {
            return create(name, DefaultVertexFormat.POSITION_COLOR_NORMAL, VertexFormat.Mode.LINES, 32768, false, false,
                    CompositeState.builder().setShaderState(RENDERTYPE_LINES_SHADER)
                            .setLineState(new LineStateShard(OptionalDouble.empty())).setDepthTestState(depth)
                            .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setCullState(NO_CULL)
                            .setWriteMaskState(COLOR_WRITE).createCompositeState(false));
        }
    }
}
