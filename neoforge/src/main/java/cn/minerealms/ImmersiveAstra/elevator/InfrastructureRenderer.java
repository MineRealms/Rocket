package cn.minerealms.ImmersiveAstra.elevator;

import cn.minerealms.ImmersiveAstra.client.elevator.LiftAnimation;
import cn.minerealms.ImmersiveAstra.mining.SpaceMiningMachine;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** The GLB meshes follow the GT controllers. No per-frame chunk walks, GL state changes or shader overrides. */
@EventBusSubscriber(modid = "immersiveastra", value = Dist.CLIENT)
public final class InfrastructureRenderer {
    private record Section(String asset, String farAsset, boolean ground, Vec3 origin, AABB bounds) {}
    private static final AABB TITAN_BOUNDS = new AABB(-100, 0, -100, 100, 252, 100);
    private static final AABB KEPLER_BOUNDS = new AABB(-96, -14, -121, 96, 165, 96);
    private record Frame(Vec3 camera, PoseStack poses, MultiBufferSource buffers, Frustum frustum, int light) {}
    private static final Map<String, CompletableFuture<InfrastructureMesh>> CACHE = new HashMap<>();
    private static final Map<String, List<Section>> SECTIONS = new HashMap<>();
    private static final String[] STAGE = {"i", "ii", "iii", "iv"};

    @SubscribeEvent public static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) manager -> clear());
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        ElevatorSystems.CLIENT_MACHINES.clear();
        clear();
    }

    private static void clear() {
        for (var future : CACHE.values()) future.cancel(false);
        CACHE.clear();
        SECTIONS.clear();
    }

    private static Vec3 vector(JsonArray array) {
        return new Vec3(array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble());
    }

    private static List<Section> manifest(String family) {
        var list = new ArrayList<Section>();
        String directory = family + "_station/";
        var resource = ResourceLocation.fromNamespaceAndPath("immersiveastra",
                "spacecraft/elevator/compiled/" + directory + "manifest.json");
        try (var reader = Minecraft.getInstance().getResourceManager().openAsReader(resource)) {
            for (var item : JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("sections")) {
                var entry = item.getAsJsonObject();
                String file = entry.get("file").getAsString();
                if (!file.matches("[a-z0-9_]+\\.glb")) throw new IOException("Invalid section filename");
                boolean ground = entry.get("terminal").getAsString().endsWith("Ground");
                String farAsset = null;
                var lod = entry.get("lod");
                if ("heavy".equals(family) && lod != null && lod.isJsonPrimitive()
                        && lod.getAsJsonPrimitive().isString()) {
                    String farFile = lod.getAsString();
                    if (farFile.matches("[a-z0-9_]+\\.glb"))
                        farAsset = directory + farFile.substring(0, farFile.length() - 4);
                }
                list.add(new Section(directory + file.substring(0, file.length() - 4),
                        farAsset, ground,
                        vector(entry.getAsJsonArray("origin")),
                        new AABB(vector(entry.getAsJsonArray("min")), vector(entry.getAsJsonArray("max")))));
            }
        } catch (RuntimeException | IOException error) {
            LogUtils.getLogger().error("Failed to load elevator manifest {}", resource, error);
        }
        return list;
    }

    private static CompletableFuture<InfrastructureMesh> load(String asset) {
        ResourceManager resources = Minecraft.getInstance().getResourceManager();
        return CompletableFuture.supplyAsync(() -> {
            try {
                return InfrastructureMesh.read(resources, asset);
            } catch (IOException | RuntimeException error) {
                LogUtils.getLogger().error("Failed to load infrastructure section {}", asset, error);
                return null;
            }
        }, Util.backgroundExecutor());
    }

    public static void drawYard(String key, PoseStack poses, MultiBufferSource buffers, int light) {
        var mesh = CACHE.computeIfAbsent("shipyard/" + key, InfrastructureRenderer::load).getNow(null);
        if (mesh != null) mesh.draw(poses, buffers, light);
    }

    private static InfrastructureMesh lodMesh(String asset, String fallback) {
        var mesh = CACHE.computeIfAbsent(asset, InfrastructureRenderer::load).getNow(null);
        if (mesh != null || fallback == null) return mesh;
        var other = CACHE.get(fallback);
        return other == null ? null : other.getNow(null);
    }

    private static String cabinKey(boolean heavy, boolean cargo, boolean inside) {
        String type = heavy ? "heavy" : "standard";
        return type + "_modules/" + type + "_pod_" + (cargo ? "cargo" : "passenger") + (inside ? "_inside" : "");
    }

    /** Share the station GLB cache. The interior leaves the windows open for the rider. */
    public static void drawCabin(ElevatorCabinEntity cabin, boolean inside, PoseStack poses, MultiBufferSource buffers, int light, float partial) {
        String asset = cabinKey(cabin.heavy(), cabin.cargo(), inside);
        var player = Minecraft.getInstance().player;
        boolean far = cabin.heavy() && !inside && player != null && player.distanceToSqr(cabin) > 112.0 * 112.0;
        var mesh = far ? lodMesh(asset + "_far", asset) : lodMesh(asset, null);
        if (mesh != null) mesh.draw(poses, buffers, light);
        double shift=LiftAnimation.door(cabin,partial);
        for(int side=-1;side<=1;side+=2) {
            var door=CACHE.computeIfAbsent(asset+(side<0?"_left":"_right"),InfrastructureRenderer::load).getNow(null);
            if(door==null) continue;
            poses.pushPose();
            poses.translate(side*shift,0,0);
            door.draw(poses,buffers,light);
            poses.popPose();
        }
        LiftAnimation.lights(poses,buffers,cabin.heavy(),cabin.cargo(),shift,cabin.tickCount+partial);
    }

    private static void draw(Frame frame, String asset, Vec3 world, float angle) {
        draw(frame, asset, null, world, angle);
    }

    private static void draw(Frame frame, String asset, String fallback, Vec3 world, float angle) {
        var mesh = lodMesh(asset, fallback);
        if (mesh == null) return;
        var rel = world.subtract(frame.camera);
        frame.poses.pushPose();
        frame.poses.translate(rel.x, rel.y, rel.z);
        frame.poses.mulPose(Axis.YP.rotationDegrees(angle));
        mesh.draw(frame.poses, frame.buffers, frame.light);
        frame.poses.popPose();
    }

    private static boolean visible(Frame frame, AABB bounds, double range) {
        return bounds.distanceToSqr(frame.camera) <= range * range
                && (frame.frustum == null || frame.frustum.isVisible(bounds));
    }

    private static void terminal(Frame frame, boolean heavy, boolean ground, BlockPos datum, int turns) {
        String family = heavy ? "heavy" : "standard";
        // Decode the two passenger views in the background before boarding, not during the handoff.
        CACHE.computeIfAbsent(cabinKey(heavy,false,true), InfrastructureRenderer::load);
        CACHE.computeIfAbsent(cabinKey(heavy,false,false), InfrastructureRenderer::load);
        for(String suffix:List.of("_left","_right")) {
            CACHE.computeIfAbsent(cabinKey(heavy,false,true)+suffix,InfrastructureRenderer::load);
            CACHE.computeIfAbsent(cabinKey(heavy,false,false)+suffix,InfrastructureRenderer::load);
        }
        Vec3 origin = Vec3.atLowerCornerOf(datum);
        double hub = heavy ? 0 : .5;
        Vec3 pivot = origin.add(hub, 0, hub);
        float rotation = (float) Math.toRadians(turns * 90);
        // Quarter turns preserve the square tower bounds. Select once per terminal.
        boolean farTower = heavy
                && (ground ? TITAN_BOUNDS : KEPLER_BOUNDS).distanceToSqr(frame.camera.subtract(pivot)) > 56.0 * 56.0;
        for (var part : SECTIONS.computeIfAbsent(family, InfrastructureRenderer::manifest)) {
            if (part.ground != ground) continue;
            Vec3 min = part.bounds.getMinPosition().subtract(hub, 0, hub).yRot(rotation).add(pivot);
            Vec3 max = part.bounds.getMaxPosition().subtract(hub, 0, hub).yRot(rotation).add(pivot);
            if (!visible(frame, new AABB(min, max), heavy && !ground ? 432 : 192)) continue;
            boolean far = farTower && part.farAsset != null;
            draw(frame, far ? part.farAsset : part.asset, far ? part.asset : part.farAsset,
                    part.origin.subtract(hub, 0, hub).yRot(rotation).add(pivot), turns * 90);
        }
        var cable = family + "_modules/" + family + "_cable_32m";
        int width = heavy ? 32 : 15;
        int deck = ground ? heavy ? 30 : 9 : heavy ? -14 : -10;
        int near = (int) Math.floor((frame.camera.y - origin.y - deck) / 32);
        int first = Math.max(ground ? 0 : -256, near - 10);
        int last = Math.min(ground ? 255 : -1, near + 10);
        for (int section = first; section <= last; section++) {
            Vec3 position = origin.add(0, deck + 32 * section, 0);
            var bounds = new AABB(position.add(-width, 0, -width), position.add(width, 32, width));
            if (!visible(frame, bounds, 320)) continue;
            double squared = bounds.distanceToSqr(frame.camera);
            String lod = squared < 48 * 48 ? "" : squared < 144 * 144 ? "_lod1" : "_lod2";
            draw(frame, cable + lod, position, turns * 90);
            if(squared<105*105) {
                var local=position.subtract(frame.camera);
                frame.poses.pushPose();
                frame.poses.translate(local.x,local.y,local.z);
                frame.poses.mulPose(Axis.YP.rotationDegrees(turns*90));
                var mc=Minecraft.getInstance();
                LiftAnimation.rail(frame.poses,frame.buffers,heavy,mc.player.tickCount+mc.getTimer().getGameTimeDeltaPartialTick(false),32);
                frame.poses.popPose();
            }
        }
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        var client = Minecraft.getInstance();
        var level = client.level;
        if (level == null || client.player == null) return;
        var cabin = client.player.getVehicle() instanceof ElevatorCabinEntity c ? c : null;
        var camera = event.getCamera().getPosition();
        var poses = event.getPoseStack();
        var buffers = client.renderBuffers().bufferSource();
        if (cabin != null) {
            var frame = new Frame(camera, poses, buffers, event.getFrustum(), LevelRenderer.getLightColor(level, cabin.blockPosition()));
            terminal(frame, cabin.heavy(), cabin.ground(), cabin.datum(cabin.ground()), cabin.turns(cabin.ground()));
        }
        synchronized (ElevatorSystems.CLIENT_MACHINES) {
            for (var machine : ElevatorSystems.CLIENT_MACHINES.keySet()) {
                if (machine == null || machine.getLevel() != level) continue;
                if (machine instanceof cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyardMachine dock
                        ? !dock.renderFormed() : machine instanceof cn.minerealms.ImmersiveAstra.shipyard.DriveBayMachine bay
                        ? !bay.renderFormed() : !machine.isFormed()) continue;
                BlockPos pos = machine.getPos();
                if (!level.hasChunkAt(pos) || MetaMachine.getMachine(level, pos) != machine) continue;
                var frame = new Frame(camera, poses, buffers, event.getFrustum(), LevelRenderer.getLightColor(level, pos));
                var facing = machine.getFrontFacing();
                float angle = 180 - facing.toYRot();
                Vec3 center = Vec3.atBottomCenterOf(pos).subtract(0, 1, 0);
                if (machine instanceof ElevatorTerminalMachine end) {
                    boolean heavy = end.layout.heavy, ground = end.layout.ground;
                    var datum = heavy && !ground ? pos.offset(0, -26, 83) : end.layout.groundDatum(pos, facing);
                    if (cabin != null && cabin.datum(ground).equals(datum)) continue;
                    terminal(frame, heavy, ground, datum, heavy ? 0 : Math.floorMod(2 - facing.get2DDataValue(), 4));
                } else if (machine instanceof cn.minerealms.ImmersiveAstra.shipyard.DriveBayMachine bay) {
                    var origin=Vec3.atCenterOf(pos);
                    if(bay.model()==0 || origin.distanceToSqr(camera)>128*128)continue;
                    poses.pushPose();
                    poses.translate(origin.x-camera.x,origin.y-camera.y,origin.z-camera.z);
                    poses.mulPose(Axis.YP.rotationDegrees(angle));
                    poses.translate(0,0,2.5);
                    // The shipyard GLB convention maps the exhaust axis to local -Z.
                    poses.mulPose(Axis.YP.rotationDegrees(180));
                    drawYard("drive_"+bay.model(),poses,buffers,frame.light);
                    poses.popPose();
                } else if (machine instanceof cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyardMachine yard) {
                    var origin = Vec3.atBottomCenterOf(pos);
                    var end = origin.add(Vec3.atLowerCornerOf(facing.getNormal()).scale(-yard.yard().length()));
                    var bounds = new AABB(origin, end).inflate(yard.yard().width() * .55);
                    if (yard.isDeparting()) bounds = bounds.expandTowards(end.subtract(origin).scale(3)).expandTowards(0,180,0);
                    if (!visible(frame, bounds, 192)) continue;
                    float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
                    poses.pushPose();
                    poses.translate(origin.x-camera.x, origin.y-camera.y, origin.z-camera.z);
                    poses.mulPose(Axis.YP.rotationDegrees(angle));
                    cn.minerealms.ImmersiveAstra.shipyard.shared.YardScene.render(yard, poses,
                            (key,p,l) -> drawYard(key,p,buffers,l),frame.light,level.getGameTime() % 100000 + partial, partial);
                    poses.popPose();
                } else if (machine instanceof SpaceMiningMachine miner) {
                    var rig = miner.rig();
                    double radius = rig.width / 2.0;
                    Vec3 base = center.add(Vec3.atLowerCornerOf(facing.getNormal()).scale(1 - radius));
                    if (visible(frame, new AABB(base.add(-radius, 0, -radius), base.add(radius, rig.height + 2, radius)), 128))
                        draw(frame, "mining/" + rig.id, center, angle);
                } else if (machine instanceof HeavyElevatorModuleMachine.Drive drive) {
                    Vec3 base = center.add(Vec3.atLowerCornerOf(facing.getNormal()).scale(-15));
                    if (visible(frame, new AABB(base.add(-16, 0, -16), base.add(16, 21, 16)), 128))
                        draw(frame, "heavy_modules/heavy_drive_" + STAGE[drive.stage() - 1], base, angle);
                } else if (machine instanceof HeavyElevatorModuleMachine module) {
                    var bay = module.bay();
                    String family = bay.heavy ? "heavy" : "standard";
                    String name = switch (bay.kind) { case 1 -> "assembly"; case 2 -> "extraction"; default -> "mining"; };
                    Vec3 base = center.add(Vec3.atLowerCornerOf(facing.getNormal()).scale(-bay.depth / 2.0 + .5));
                    if (visible(frame, new AABB(base.add(-14, 0, -14), base.add(14, 18, 14)), 128))
                        draw(frame, family + "_modules/" + family + "_module_" + name, base, angle);
                }
            }
        }
    }
}
