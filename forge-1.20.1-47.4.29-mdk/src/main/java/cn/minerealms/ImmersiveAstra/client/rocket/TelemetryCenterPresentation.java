package cn.minerealms.ImmersiveAstra.client.rocket;

import com.gregtechceu.gtceu.api.GTValues;
import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.launch.LaunchMeshes;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenter;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenterMachine;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryLayout;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryScreenNetwork;
import cn.minerealms.ImmersiveAstra.ui.FlightProcedure;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID, value = Dist.CLIENT)
public final class TelemetryCenterPresentation {
    private static final String EXTERIOR = "telemetry_center/exterior.glb", INTERIOR = "telemetry_center/interior.glb";
    private static final double MODEL_RANGE = 144;
    private static final int WALL_TEXT_WIDTH = 113;
    private static final int PROCEDURE_COLUMN_GAP = 7;
    private static final Map<BlockPos, Seen> LIVE = new HashMap<>();
    private static volatile Mask mask = new Mask(null, Map.of());
    private record Mask(ClientLevel world, Map<BlockPos, Site> sites) {}
    private record Seen(long time, CompoundTag data) {}
    private record Site(BlockPos controller, BlockPos origin, Direction facing, int tier) {
        Vec3 translation() { return new Vec3(origin.getX() + .5, origin.getY(), origin.getZ() + .5); }
        AABB bounds() { return new AABB(controller).inflate(39, 10, 39); }
    }

    private TelemetryCenterPresentation() {}

    public static void receive(CompoundTag tag) {
        var world = Minecraft.getInstance().level;
        if (world == null || !world.dimension().location().toString().equals(tag.getString("Dimension"))) return;
        LIVE.put(BlockPos.of(tag.getLong("Controller")), new Seen(world.getGameTime(), tag));
    }

    static boolean hidden(BlockAndTintGetter view, BlockPos pos, BlockState state) {
        var current = mask;
        if (current.world == null || (view instanceof Level level && current.world != level)) return false;
        for (var site : current.sites.values()) {
            if (exposedBay(site, pos)) continue;
            char symbol = TelemetryLayout.symbol(site.origin, site.facing, pos);
            if (symbol == 'R') {
                var delta = pos.subtract(site.origin);
                var right = site.facing.getClockWise();
                var back = site.facing.getOpposite();
                int x = delta.getX() * right.getStepX() + delta.getZ() * right.getStepZ();
                int z = delta.getX() * back.getStepX() + delta.getZ() * back.getStepZ();
                if (!TelemetryCenter.rackRequired(site.tier, x, z)) continue;
            }
            var block = TelemetryCenter.expected(symbol);
            if (block != null && state.is(block)) return true;
        }
        return false;
    }

    private static boolean exposedBay(Site site, BlockPos pos) {
        if (pos.getY() != site.controller.getY()) return false;
        var right = site.facing.getClockWise();
        return pos.equals(site.controller.relative(right)) || pos.equals(site.controller.relative(right, 11))
                || pos.equals(site.controller.relative(right, 12));
    }

    public static boolean covers(BlockAndTintGetter view, BlockPos pos) {
        var current = mask;
        if (current.world == null || (view instanceof Level level && current.world != level)) return false;
        for (var site : current.sites.values()) {
            if (exposedBay(site, pos)) continue;
            char symbol = TelemetryLayout.symbol(site.origin, site.facing, pos);
            if (symbol == 'C' || symbol == 'E') return true;
        }
        return false;
    }

    private static Site placement(TelemetryCenterMachine controller) {
        var facing = controller.getFrontFacing();
        return new Site(controller.getPos().immutable(), TelemetryLayout.origin(controller.getPos(), facing), facing, controller.workflowTier());
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !ModList.get().isLoaded("gtceu")) return;
        var client = Minecraft.getInstance();
        var world = client.level;
        if (world == null || client.player == null) return;
        LIVE.entrySet().removeIf(entry -> world.getGameTime() - entry.getValue().time > 45);
        var next = new HashMap<BlockPos, Site>();
        if (TelemetryVisualConfig.enabled() && LaunchMeshes.available()) {
            double viewRange = Math.min(MODEL_RANGE, client.options.getEffectiveRenderDistance() * 16.0 + 8);
            for (var controller : TelemetryCenterMachine.loaded(world)) {
                if (controller.modularCore() || !controller.renderFormed() || !controller.getPos().closerToCenterThan(client.player.position(), viewRange)) continue;
                if (controller.workflowTier() > GTValues.EV && !NativeLaunchRenderer.modelReady("telemetry_center/plant.glb")) continue;
                if (!NativeLaunchRenderer.modelReady(EXTERIOR) || !NativeLaunchRenderer.modelReady(INTERIOR) || !NativeLaunchRenderer.modelReady("telemetry_center/rack.glb")) break;
                next.put(controller.getPos(), placement(controller));
            }
        }
        update(world, next);
    }

    private static void update(ClientLevel world, Map<BlockPos, Site> next) {
        var previous = mask;
        if (previous.world == world && previous.sites.equals(next)) return;
        mask = new Mask(world, Map.copyOf(next));
        if (world == null) return;
        if (previous.world == world) previous.sites.forEach((pos, site) -> {
            if (!site.equals(next.get(pos))) rebuild(site);
        });
        next.forEach((pos, site) -> {
            if (previous.world != world || !site.equals(previous.sites.get(pos))) rebuild(site);
        });
    }

    private static void rebuild(Site site) {
        var renderer = Minecraft.getInstance().levelRenderer;
        var bounds = site.bounds();
        for (int x = (int)Math.floor(bounds.minX) >> 4; x <= (int)Math.floor(bounds.maxX) >> 4; x++) {
            for (int y = (int)Math.floor(bounds.minY) >> 4; y <= (int)Math.floor(bounds.maxY) >> 4; y++) {
                for (int z = (int)Math.floor(bounds.minZ) >> 4; z <= (int)Math.floor(bounds.maxZ) >> 4; z++) {
                    renderer.setSectionDirtyWithNeighbors(x, y, z);
                }
            }
        }
    }

    @SubscribeEvent public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        update(null, Map.of());
        LIVE.clear();
    }

    static void reload() {
        update(Minecraft.getInstance().level, Map.of());
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || !ModList.get().isLoaded("gtceu")) return;
        var client = Minecraft.getInstance();
        var world = client.level;
        if (world == null) return;
        var camera = event.getCamera().getPosition();
        var buffer = client.renderBuffers().bufferSource();
        boolean failed = false;
        for (var center : TelemetryCenterMachine.loaded(world)) {
            if (center.modularCore() || !center.renderFormed()) continue;
            var site = placement(center);
            if (event.getFrustum() != null && !event.getFrustum().isVisible(site.bounds())) continue;
            boolean imported = mask.world == world && mask.sites.containsKey(site.controller);
            boolean visibleText = site.origin.closerToCenterThan(camera, 52);
            if (!imported && !visibleText) continue;
            var pose = event.getPoseStack();
            pose.pushPose();
            var shift = site.translation().subtract(camera);
            pose.translate(shift.x, shift.y, shift.z);
            pose.mulPose(Axis.YP.rotationDegrees(180 - site.facing.toYRot()));
            if (imported) {
                int light = LevelRenderer.getLightColor(world, site.origin.above(3));
                failed |= !NativeLaunchRenderer.drawModel(EXTERIOR, pose, buffer, light, event.getPartialTick());
                failed |= !NativeLaunchRenderer.drawModel(INTERIOR, pose, buffer, light, event.getPartialTick());
                int width = TelemetryCenter.extensionWidth(center.workflowTier());
                int segments = (width + 3) / 4;
                for (int i = 0; i < segments; i++) {
                    pose.pushPose();
                    int segmentWidth = Math.min(4, width - i * 4);
                    pose.translate(-16.5 - i * 4 - segmentWidth * .5, 0, 0);
                    pose.scale(segmentWidth / 4f, 1, 1);
                    failed |= !NativeLaunchRenderer.drawModel("telemetry_center/plant.glb", pose, buffer, light, event.getPartialTick());
                    pose.popPose();
                }
                for (int z : new int[]{6, 10, 14, 18, 21}) {
                    for (int x : new int[]{-14, -10, -6}) {
                        if (!TelemetryCenter.rackRequired(center.workflowTier(), x, z)) continue;
                        pose.pushPose();
                        pose.translate(x + .5, 0, z);
                        failed |= !NativeLaunchRenderer.drawModel("telemetry_center/rack.glb", pose, buffer, light, event.getPartialTick());
                        pose.popPose();
                    }
                }
            }
            if (visibleText) drawScreens(center, site, pose, buffer, camera);
            pose.popPose();
        }
        if (failed) update(world, Map.of());
    }

    private static void drawScreens(TelemetryCenterMachine center, Site site, PoseStack pose, MultiBufferSource buffer, Vec3 camera) {
        var received = LIVE.get(site.controller);
        var data = received == null || !center.powered() ? new CompoundTag() : received.data;
        for (int i = 0; i < TelemetryScreenNetwork.SCREENS.size(); i++) {
            String category = TelemetryScreenNetwork.SCREENS.get(i);
            pose.pushPose();
            pose.translate(2.94 + 3.75 * i, 5.23, 22.404);
            pose.scale(-.026f, -.026f, .026f);
            label(pose, buffer, title(category), 0, 0x85e4ef, WALL_TEXT_WIDTH);
            if (!center.powered() || received == null) {
                label(pose, buffer, title(center.powered() ? "no_link" : "unpowered"), 22, 0xe6b273, WALL_TEXT_WIDTH);
            } else if (i == 1 && data.contains("Procedure")) {
                drawWallProcedure(pose, buffer, FlightProcedure.read(data.getCompound("Procedure")));
            } else {
                var lines = data.getList(i == 1 && data.contains("Focus") ? "Focus" : category, Tag.TAG_STRING);
                label(pose, buffer, Integer.toString(data.getInt(category + "Total")), 15, 0xf3a872, WALL_TEXT_WIDTH);
                for (int row = 0; row < lines.size(); row++) {
                    var component = Component.Serializer.fromJson(lines.getString(row));
                    if (component != null) label(pose, buffer, component.getString(),
                            30 + row * 15, row % 2 == 0 ? 0xe9f1f4 : 0x90b9bf, WALL_TEXT_WIDTH);
                }
            }
            pose.popPose();
        }
        if (center.powered() && received != null) {
            drawConsoles(site, pose, buffer, camera, data);
            drawFreightWall(site, pose, buffer, camera, data);
        }
    }

    private static void drawWallProcedure(PoseStack pose, MultiBufferSource buffer, FlightProcedure flow) {
        fitLabel(pose, buffer, flow.label().getString(), 0, 12, 0xe9f1f4, WALL_TEXT_WIDTH);
        int rows = (flow.steps().size() + 1) / 2;
        int columnWidth = (WALL_TEXT_WIDTH - PROCEDURE_COLUMN_GAP) / 2;
        int columnStride = columnWidth + PROCEDURE_COLUMN_GAP;
        for (int step = 0; step < flow.steps().size(); step++) {
            var state = flow.at(step);
            String mark = switch (state) {
                case COMPLETE -> "✓ ";
                case RUNNING -> "▶ ";
                case HELD -> "Ⅱ ";
                case FAILED -> "× ";
                case WAITING -> "· ";
            };
            // The outer pose has already oriented the text. Positive local X advances across the same screen.
            fitLabel(pose, buffer, mark + flow.steps().get(step).label().getString(),
                    step / rows * columnStride, 27 + step % rows * 13, state.color, columnWidth);
        }
    }

    private static void fitLabel(PoseStack pose, MultiBufferSource buffer, String text, int x, int y, int color, int width) {
        Font font = Minecraft.getInstance().font;
        float fit = Math.min(1f, width / (float) Math.max(1, font.width(text)));
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(fit, fit, 1);
        font.drawInBatch(text, 0, 0, color, false, pose.last().pose(), buffer,
                Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }

    private static void drawFreightWall(Site site, PoseStack pose, MultiBufferSource buffer, Vec3 camera, CompoundTag data) {
        var world = Minecraft.getInstance().level;
        if (world == null || !site.origin.relative(site.facing.getClockWise(), -9)
                .relative(site.facing.getOpposite(), 23).closerToCenterThan(camera, 16)) return;
        var lines = data.getList("freight", Tag.TAG_STRING);
        int row = 0;
        for (int x = -13; x <= -5; x++) for (int y = 1; y <= 3; y++) {
            var screen = site.origin.relative(site.facing.getClockWise(), x).relative(site.facing.getOpposite(), 23).above(y);
            if (!world.getBlockState(screen).is(cn.minerealms.ImmersiveAstra.freight.FreightBlocks.CONSOLE.get())) continue;
            pose.pushPose();
            pose.translate(x + .32, y + .76, 22.493);
            pose.scale(-.0047f, -.0047f, .0047f);
            label(pose, buffer, Component.translatable("immersiveastra.freight.console").getString(), 0, 0x85e4ef, 135);
            label(pose, buffer, Integer.toString(data.getInt("freightTotal")), 16, 0xf3a872, 135);
            if (lines.size() >= 2) {
                int pair = 2 * (row++ % (lines.size() / 2));
                var name = Component.Serializer.fromJson(lines.getString(pair));
                var status = Component.Serializer.fromJson(lines.getString(pair + 1));
                if (name != null) label(pose, buffer, name.getString(), 37, 0xe9f1f4, 135);
                if (status != null) label(pose, buffer, status.getString(), 55, 0x90b9bf, 135);
            }
            pose.popPose();
        }
    }

    private static void drawConsoles(Site site, PoseStack pose, MultiBufferSource buffer, Vec3 camera, CompoundTag data) {
        for (int z : new int[]{8, 12, 16, 19}) {
            for (int x : new int[]{4, 9, 13}) {
                var world = site.origin.relative(site.facing.getClockWise(), x)
                        .relative(site.facing.getOpposite(), z).above();
                if (!world.closerToCenterThan(camera, 7.5)) continue;
                for (int screen = 0; screen < 3; screen++) {
                    String key = TelemetryScreenNetwork.SCREENS.get((z + x + screen) % TelemetryScreenNetwork.SCREENS.size());
                    var display = data.getList(key.equals("flight") && data.contains("Focus") ? "Focus" : key, Tag.TAG_STRING);
                    String value = Integer.toString(data.getInt(key + "Total"));
                    if (key.equals("flight") && display.size() > 1 && data.contains("Focus")) {
                        var line = Component.Serializer.fromJson(display.getString(1));
                        if (line != null) value = line.getString();
                    }
                    pose.pushPose();
                    pose.translate(x + (screen - 1) * .94 + .34, 1.939, z - .011);
                    pose.scale(-.0043f, -.0043f, .0043f);
                    label(pose, buffer, title(key), 0, 0xb3ebf6, 151);
                    label(pose, buffer, value, 14, 0xf2c090, 151);
                    pose.popPose();
                }
            }
        }
    }

    private static String title(String name) { return Component.translatable("immersiveastra.telemetry." + name).getString(); }

    private static void label(PoseStack pose, MultiBufferSource buffer, String text, int y, int color, int width) {
        Font font = Minecraft.getInstance().font;
        String lines = font.width(text) > width ? font.plainSubstrByWidth(text, width - 8) + "…" : text;
        font.drawInBatch(lines, 0, y, color, false, pose.last().pose(), buffer,
                Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
    }
}
