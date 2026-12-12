package cn.minerealms.ImmersiveAstra.telemetry.client;

import cn.minerealms.ImmersiveAstra.telemetry.*;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import java.util.*;

@EventBusSubscriber(modid = "immersiveastra", value = Dist.CLIENT)
public final class TelemetryCenterPresentation {
    private static TelemetryMesh exterior, interior, rack, plant;
    private static boolean failed;
    private static final ModelProperty<Boolean> HIDDEN = new ModelProperty<>();
    private static final Set<String> COMPONENTS = Set.of("telemetry_shell", "telemetry_glass", "telemetry_light",
            "telemetry_desk", "telemetry_wall_display", "telemetry_rack");
    private static volatile Mask mask = new Mask(null, Map.of());
    private record Mask(ClientLevel world, Map<BlockPos, Site> sites) {}

    // Delegate every vanilla model operation except geometry inside a successfully loaded hall.
    @SubscribeEvent public static void models(ModelEvent.ModifyBakingResult event) {
        event.getModels().replaceAll((id,model) -> id.id().getNamespace().equals("immersiveastra")
                && COMPONENTS.contains(id.id().getPath()) && !"inventory".equals(id.variant()) ? new Facade(model) : model);
    }

    private static final class Facade extends BakedModelWrapper<BakedModel> {
        Facade(BakedModel original) { super(original); }

        @Override public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
            var base = super.getModelData(level,pos,state,data);
            return hidden(level,pos,state) ? base.derive().with(HIDDEN,true).build() : base;
        }

        @Override public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random,
                                                   ModelData data, RenderType layer) {
            return data.has(HIDDEN) ? List.of() : super.getQuads(state,side,random,data,layer);
        }
    }

    @SubscribeEvent public static void reload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) resources -> {
            update(null, Map.of());
            TelemetryMesh.release();
            ReturnDockPresentation.reset();
            exterior = interior = plant = rack = null;
            failed = false;
        });
    }

    private static boolean ready(Minecraft client) {
        if (failed) return false;
        if (exterior != null) return true;
        var resources = client.getResourceManager();
        try {
            exterior = TelemetryMesh.read(resources,"telemetry_center/exterior");
            interior = TelemetryMesh.read(resources,"telemetry_center/interior");
            plant = TelemetryMesh.read(resources,"telemetry_center/plant");
            rack = TelemetryMesh.read(resources,"telemetry_center/rack");
            return true;
        } catch (Exception error) {
            failed = true;
            com.mojang.logging.LogUtils.getLogger().warn("Telemetry hall mesh unavailable, retaining block models", error);
            return false;
        }
    }

    private record Site(BlockPos controller, BlockPos origin, Direction facing, int tier) {
        Vec3 translation() { return new Vec3(origin.getX() + .5, origin.getY(), origin.getZ() + .5); }
        AABB bounds() { return new AABB(controller).inflate(39, 10, 39); }
    }

    private TelemetryCenterPresentation() {}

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
                if (!TelemetrySystems.rackRequired(site.tier, x, z)) continue;
            }
            var block = TelemetrySystems.expected(symbol);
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

    private static Site placement(TelemetryCenterMachine controller) {
        var facing = controller.getFrontFacing();
        return new Site(controller.getPos().immutable(), TelemetryLayout.origin(controller.getPos(), facing), facing, controller.workflowTier());
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var client = Minecraft.getInstance();
        var world = client.level;
        if (world == null || client.player == null || world.getGameTime()%5 != 0) return;
        double range = Math.min(112, client.options.getEffectiveRenderDistance() * 16.0);
        var next = new HashMap<BlockPos, Site>();
        for (var machine : TelemetryCenterMachine.loaded(world)) {
            if (machine.modularCore() || !machine.renderFormed()
                    || !machine.getPos().closerToCenterThan(client.player.position(),range)) continue;
            if (!ready(client)) break;
            next.put(machine.getPos(), placement(machine));
        }
        update(world, Map.copyOf(next));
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
        update(null,Map.of());
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || mask.sites.isEmpty()) return;
        var client = Minecraft.getInstance();
        var world = client.level;
        if (world == null || mask.world != world) return;
        var camera = event.getCamera().getPosition();
        var buffer = client.renderBuffers().bufferSource();
        var pose = event.getPoseStack();
        for (var site : mask.sites.values()) {
            if (event.getFrustum() != null && !event.getFrustum().isVisible(site.bounds())) continue;
            pose.pushPose();
            var shift = site.translation().subtract(camera);
            pose.translate(shift.x, shift.y, shift.z);
            pose.mulPose(Axis.YP.rotationDegrees(180 - site.facing.toYRot()));
            int light = LevelRenderer.getLightColor(world, site.origin.above(3));
            exterior.draw(pose,buffer,light);
            int width = TelemetrySystems.extensionWidth(site.tier);
            for (int i = 0; i < width; i+=4) {
                pose.pushPose();
                int segmentWidth = Math.min(4,width-i);
                pose.translate(-16.5-i-segmentWidth*.5,0,0);
                pose.scale(segmentWidth/4f,1,1);
                plant.draw(pose,buffer,light);
                pose.popPose();
            }
            if (shift.lengthSqr() < 64*64) {
                interior.draw(pose,buffer,light);
                for (int z : new int[]{6,10,14,18,21}) for (int x : new int[]{-14,-10,-6}) {
                    if (!TelemetrySystems.rackRequired(site.tier,x,z)) continue;
                    pose.pushPose();
                    pose.translate(x+.5,0,z);
                    rack.draw(pose,buffer,light);
                    pose.popPose();
                }
            }
            pose.popPose();
        }
    }
}
