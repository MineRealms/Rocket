package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.client.elevator.LiftAnimation;
import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorMeshSolids;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorTrips;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity;
import cn.minerealms.ImmersiveAstra.launch.LaunchMeshes;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Draws the current terminal and a finite set of cable sections in camera-local coordinates. */
@Mod.EventBusSubscriber(modid = IA.MODID, value = Dist.CLIENT)
public final class ElevatorClientMeshes {
    private static final double ROUTE_LENGTH = ElevatorCabinEntity.LENGTH;
    private static final int SECTION_LENGTH = 32;
    private static boolean shadowSeen;
    private static final int CABLE_LIGHT = (239 << 16) | 27;
    private static final double MAX_RENDER_DISTANCE = 512;
    private static final double MAX_CABLE_DISTANCE = 1024;
    private static final String ROOT = "elevator/compiled/";
    private static final List<String> DRIVE_VARIANTS = List.of("i", "ii", "iii", "iv");
    private static final Map<Boolean, List<Sector>> SECTORS = new HashMap<>();
    private static final Set<String> IMPORTED = new HashSet<>();
    private static int importsThisFrame;
    private static String dimension = "";
    private static long received;
    private static List<Frame> frames = List.of();

    private ElevatorClientMeshes() {}

    private static final AABB TITAN_BOUNDS = new AABB(-100, 0, -100, 100, 252, 100);
    private static final AABB KEPLER_BOUNDS = new AABB(-96, -14, -121, 96, 165, 96);
    private record Sector(String asset, String farAsset, boolean ground, Vec3 origin, AABB bounds) {}
    private record Frame(Vec3 datum, boolean ground, boolean heavy, int facing, int viewer, Vec3 room, boolean riding, int physical,
                         int[] lanes, int[] drives, int[] modules) {}
    private record CableSection(double height, float lengthScale, String suffix) {}

    private record Visibility(Frustum frustum, Vec3 origin, double hub, int turns) {
        boolean sees(AABB local) {
            if (frustum == null) return true;
            var a = toWorld(local.minX, local.minY, local.minZ);
            var b = toWorld(local.maxX, local.maxY, local.maxZ);
            return frustum.isVisible(new AABB(a, b));
        }

        private Vec3 toWorld(double x, double y, double z) {
            x -= hub;
            z -= hub;
            var rotated = switch (turns) {
                case 1 -> new Vec3(z, y, -x);
                case 2 -> new Vec3(-x, y, -z);
                case 3 -> new Vec3(-z, y, x);
                default -> new Vec3(x, y, z);
            };
            return origin.add(rotated).add(hub, 0, hub);
        }
    }

    public static void receive(CompoundTag packet) {
        var next = new ArrayList<Frame>();
        var collision = new ArrayList<ElevatorMeshSolids.Placement>();
        for (Tag value : packet.getList("Elevators", Tag.TAG_COMPOUND)) {
            var data = (CompoundTag) value;
            var lanes = data.getIntArray("Lanes");
            if (lanes.length != 24) continue;
            int viewer = data.getInt("Viewer");
            if (viewer < -1 || viewer >= 8) continue;
            var origin = BlockPos.of(data.getLong("Datum"));
            next.add(new Frame(Vec3.atLowerCornerOf(origin), data.getBoolean("Ground"),
                    data.getBoolean("Heavy"), data.getInt("Facing"), viewer,
                    Vec3.atLowerCornerOf(BlockPos.of(data.getLong("Room"))), data.getBoolean("Riding"),
                    data.getInt("Physical"), lanes, data.getIntArray("Drives"),
                    data.getIntArray("Modules")));
            if (viewer < 0) {
                boolean ground = data.getBoolean("Ground");
                int docked = 0;
                for (int lane = 0; lane < 8; lane++) {
                    if (lanes[lane * 3] == (ground ? 0 : 1) && lanes[lane * 3 + 1] == 0) docked |= 1 << lane;
                }
                var installed = data.getIntArray(ground ? "Drives" : "Modules");
                collision.add(new ElevatorMeshSolids.Placement(origin, ground, data.getBoolean("Heavy"), data.getInt("Facing"),
                        docked, ElevatorMeshSolids.fittings(ground, installed)));
            }
        }
        frames = List.copyOf(next);
        dimension = packet.getString("Dimension");
        received = System.nanoTime();
        var world = Minecraft.getInstance().level;
        if (world != null && world.dimension().location().toString().equals(dimension)) ElevatorMeshSolids.replace(world, collision);
    }

    // Using the real draw path also primes Oculus vertex buffers and texture uploads.
    // A positive view-space Z places the warm-up geometry behind the eye, outside the clip volume.
    private static final java.util.ArrayDeque<String> destination = new java.util.ArrayDeque<>();
    private static java.util.UUID warming;
    private static boolean destinationGround;
    private static int warmCount;
    private static void resetDestination() {
        destination.clear();
        warming=null;
    }
    static void clearResources() { SECTORS.clear(); IMPORTED.clear(); resetDestination(); }

    public static boolean destinationReady(ElevatorCabinEntity cabin) {
        return !LaunchMeshes.available() || cabin.getUUID().equals(warming) && destination.isEmpty();
    }

    private static void prefetch(ElevatorCabinEntity cabin,MultiBufferSource buffers,float partial) {
        if(cabin==null) {resetDestination();return;}
        if(!cabin.getUUID().equals(warming)) {
            resetDestination();
            warming=cabin.getUUID();
            destinationGround=!cabin.ground();
            String family=cabin.heavy()?"heavy":"standard";
            String folder=ROOT+family+"_modules/"+family+"_";
            var lane=Vec3.atLowerCornerOf(ElevatorTrips.laneOffset(cabin.heavy(),cabin.lane()));
            sectors(cabin.heavy()).stream().filter(s->s.ground==destinationGround)
                    .sorted(java.util.Comparator.comparingDouble(s->s.bounds.distanceToSqr(lane)))
                    .map(Sector::asset).forEach(destination::add);
            if(!destinationGround)for(String name:List.of("assembly","extraction","mining"))
                destination.add(folder+"module_"+name);
            if(destinationGround && cabin.heavy())for(String tier:DRIVE_VARIANTS)destination.add(folder+"drive_"+tier);
            for(String type:List.of("passenger","cargo"))for(String part:List.of("","_left","_right"))
                destination.add(folder+"pod_"+type+part);
            destination.removeIf(IMPORTED::contains);
            warmCount=destination.size();
        }
        if(destination.isEmpty())return;
        long start=System.nanoTime();
        var clipped=new PoseStack();
        clipped.translate(0,0,4096);
        for(int i=0;i<2 && !destination.isEmpty();i++) {
            String model=destination.removeFirst();
            if(IMPORTED.add(model)){
                NativeLaunchRenderer.drawModel(model+".glb",clipped,buffers,LightTexture.FULL_BRIGHT,partial);
                importsThisFrame++;
            }
            if(System.nanoTime()-start>=1_500_000L)break;
        }
        if(destination.isEmpty())com.mojang.logging.LogUtils.getLogger().info(
                "Elevator destination warm ground={} models={} y={}",destinationGround,warmCount,cabin.getY());
    }

    @SubscribeEvent public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        frames = List.of();
        resetDestination();
        dimension = "";
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES
                || !LaunchMeshes.available()) return;
        var client = Minecraft.getInstance();
        if (client.level == null) return;
        boolean localFrames = client.level.dimension().location().toString().equals(dimension);
        var cabin = client.player != null && client.player.getVehicle() instanceof ElevatorCabinEntity riding ? riding : null;
        importsThisFrame = 0;
        var buffers = client.renderBuffers().bufferSource();
        prefetch(cabin,buffers,event.getPartialTick());
        if (!localFrames && cabin == null) return;
        double age = (System.nanoTime() - received) / 50_000_000.0;
        if (age > 80 && cabin == null) return;
        var camera = event.getCamera().getPosition();
        double range = Math.min(MAX_RENDER_DISTANCE, 16.0 * client.options.getEffectiveRenderDistance());
        if (localFrames) for (var frame : frames) {
            renderFrame(frame, age, camera, range, event.getFrustum(), event.getPoseStack(), buffers, event.getPartialTick());
        }
        if (cabin != null && (!localFrames || frames.stream().noneMatch(Frame::riding))) {
            var previous = frames.stream().filter(Frame::riding).findFirst().orElse(null);
            boolean ground = cabin.ground();
            var frame = new Frame(Vec3.atLowerCornerOf(cabin.datum(ground)), ground, cabin.heavy(),
                    Math.floorMod(2 - cabin.turns(ground), 4), -1, Vec3.ZERO, true, 1 << cabin.lane(),
                    previous == null ? new int[24] : previous.lanes, new int[0], previous == null ? new int[0] : previous.modules);
            renderFrame(frame, 0, camera, range, event.getFrustum(), event.getPoseStack(), buffers, event.getPartialTick());
        }
    }

    private static void renderFrame(Frame frame, double age, Vec3 camera, double range, Frustum frustum, PoseStack pose,
                                    MultiBufferSource buffers, float partial) {
        String family = frame.heavy ? "heavy" : "standard";
        double groundDeck = frame.heavy ? 30 : 9;
        double orbitDeck = frame.heavy ? -14 : -10;
        // The standard export is centred on the middle block, not on its corner.
        double hub = frame.heavy ? 0 : .5;
        boolean pocket = frame.viewer >= 0;
        Vec3 origin = frame.datum;
        double relativeToGround = frame.ground ? 0 : ROUTE_LENGTH;
        int facing = frame.facing;
        if (pocket) {
            var lane = Vec3.atLowerCornerOf(ElevatorTrips.laneOffset(frame.heavy, frame.viewer));
            relativeToGround = position(frame, frame.viewer, age);
            origin = frame.room.subtract(lane).subtract(hub, 0, hub);
            facing = 2;
        }
        // Heavy terminals and their four well controllers are placed in world axes.
        int turns = frame.heavy ? 0 : Math.floorMod(2 - facing, 4);
        float turn = turns * 90;
        var visibility = new Visibility(frustum, origin, hub, turns);
        var relative = origin.subtract(camera);
        pose.pushPose();
        pose.translate(relative.x + hub, relative.y, relative.z + hub);
        pose.mulPose(Axis.YP.rotationDegrees(turn));
        pose.translate(-hub, 0, -hub);
        Vec3 view = camera.subtract(origin).subtract(hub, 0, hub)
                .yRot((float) Math.toRadians(turn)).add(hub, 0, hub);
        if (pocket) {
            if (relativeToGround < range + 192) {
                drawStation(frame.heavy, true, -relativeToGround - groundDeck, view, range, visibility, pose, buffers, partial);
            }
            if (ROUTE_LENGTH - relativeToGround < range) {
                double y = ROUTE_LENGTH - relativeToGround - orbitDeck;
                drawStation(frame.heavy, false, y, view, range, visibility, pose, buffers, partial);
                drawModules(frame, family, y, view, range, pose, buffers, partial);
            }
        } else {
            drawStation(frame.heavy, frame.ground, 0, view, range, visibility, pose, buffers, partial);
            if (frame.riding && frame.ground && Math.abs(view.y - (groundDeck + ROUTE_LENGTH)) < range + 196) {
                double remoteOrigin = groundDeck + ROUTE_LENGTH - orbitDeck;
                drawStation(frame.heavy, false, remoteOrigin, view, range, visibility, pose, buffers, partial);
                drawModules(frame, family, remoteOrigin, view, range, pose, buffers, partial);
            }
            if (!frame.ground) drawModules(frame, family, 0, view, range, pose, buffers, partial);
            if (frame.heavy && frame.ground) {
                for (int i = 0; i < Math.min(4, frame.drives.length); i++) {
                    int tier = frame.drives[i];
                    if (tier < 1 || tier > DRIVE_VARIANTS.size()) continue;
                    var offset = ElevatorTrips.driveOffset(i);
                    draw("heavy_modules/heavy_drive_" + DRIVE_VARIANTS.get(tier - 1), offset.x, offset.y, offset.z,
                            90 * ElevatorTrips.driveQuarterTurn(i),
                            pose, buffers, partial);
                }
            }
        }
        double cableOffset = pocket ? -relativeToGround : frame.ground ? groundDeck : orbitDeck - ROUTE_LENGTH;
        // Start the same rail section at the berth and continue through the crown.
        double cableEnd = frame.heavy ? ROUTE_LENGTH - orbitDeck : ROUTE_LENGTH;
        double cableRange = Math.min(MAX_CABLE_DISTANCE, range * 3.2);
        drawCables(family, hub, frame.heavy ? 32 : 15, cableOffset, cableOffset + cableEnd, view, cableRange,
                visibility, pose, buffers, partial);
        for (int lane = 0; lane < 8; lane++) {
            if (lane == frame.viewer || (frame.physical & (1 << lane)) != 0) continue;
            double y = position(frame, lane, age) + cableOffset;
            var pos = ElevatorTrips.laneOffset(frame.heavy, lane);
            double x = pos.getX() + hub, z = pos.getZ() + hub;
            if (new Vec3(x, y, z).distanceToSqr(view) > range * range) continue;
            var angle = 90 * ElevatorTrips.podQuarterTurn(frame.heavy, pos);
            String model=family + "_modules/" + family + (lane % 2 == 0 ? "_pod_passenger" : "_pod_cargo");
            pose.pushPose();
            pose.translate(x,y,z);
            pose.mulPose(Axis.YP.rotationDegrees(angle));
            String body = model;
            if (frame.heavy) {
                Vec3 pod = new Vec3(x, y, z);
                boolean distant = pod.distanceToSqr(view) > 112.0 * 112.0;
                if (distant) {
                    var mc = Minecraft.getInstance();
                    Vec3 playerLocal = view.add(mc.player.position().subtract(
                            mc.gameRenderer.getMainCamera().getPosition()));
                    distant = pod.distanceToSqr(playerLocal) > 32.0 * 32.0;
                }
                body = selectLod(model, model + "_far", distant);
            }
            draw(body,0,0,0,0,pose,buffers,partial);
            double slide=frame.lanes[lane*3+1]==0 && lane%2==0 ? LiftAnimation.slide(frame.heavy,1):0;
            draw(model+"_left",-slide,0,0,0,pose,buffers,partial);
            draw(model+"_right",slide,0,0,0,pose,buffers,partial);
            LiftAnimation.lights(pose,buffers,frame.heavy,lane%2!=0,slide,Minecraft.getInstance().player.tickCount+partial);
            pose.popPose();
        }
        pose.popPose();
    }

    private static void drawModules(Frame frame, String family, double y, Vec3 view, double range, PoseStack pose,
                                    MultiBufferSource buffers, float partial) {
        int count = frame.heavy ? ElevatorTrips.heavyModuleBays().size() : 3;
        for (int i = 0; i < Math.min(count, frame.modules.length); i++) {
            int kind = frame.modules[i];
            if (kind < 1 || kind > 3) continue;
            String name = List.of("assembly","extraction","mining").get(kind - 1);
            var offset = ElevatorTrips.moduleOffset(frame.heavy, i).add(0, y, 0);
            if (offset.distanceToSqr(view) < range * range) {
                draw(family + "_modules/" + family + "_module_" + name, offset.x, offset.y, offset.z,
                        90 * ElevatorTrips.moduleQuarterTurn(frame.heavy, i), pose, buffers, partial);
            }
        }
    }

    private static double position(Frame frame, int lane, double age) {
        int start = frame.lanes[lane * 3];
        int remaining = frame.lanes[lane * 3 + 1];
        int duration = frame.lanes[lane * 3 + 2];
        if (remaining == 0 || duration <= 0) return start * ROUTE_LENGTH;
        double fraction = Math.max(0, Math.min(1, (duration - remaining + age) / duration));
        double eased = fraction * fraction * (3 - 2 * fraction);
        return ROUTE_LENGTH * (start == 0 ? eased : 1 - eased);
    }

    // Forge AFTER_ENTITIES is not part of the Oculus shadow map pass. Only submit the
    // load-bearing core and rails, bounded to the nearby shadow volume, not the entire tower.
    public static void shadowCables(PoseStack pose,MultiBufferSource buffers,Frustum frustum,Vec3 eye,float partial) {
        var mc=Minecraft.getInstance();
        if(mc.level==null || frames.isEmpty() || !LaunchMeshes.available()
                || System.nanoTime()-received>4_000_000_000L
                || !mc.level.dimension().location().toString().equals(dimension))return;
        for(var frame:frames) {
            if(frame.viewer>=0)continue;
            String family=frame.heavy?"heavy":"standard";
            double hub=frame.heavy?0:.5;
            int turns=frame.heavy?0:Math.floorMod(2-frame.facing,4);
            var vis=new Visibility(frustum,frame.datum,hub,turns);
            double base=frame.ground?(frame.heavy?30:9):(frame.heavy?-14:-10)-ROUTE_LENGTH;
            var rel=frame.datum.subtract(eye).add(hub,0,hub);
            if(rel.horizontalDistanceSqr()>224*224)continue;
            double top=base+ROUTE_LENGTH+(frame.heavy?14:0);
            String model=ROOT+family+"_modules/"+family+"_cable_32m_lod1.glb";
            int first=Math.max(0,(int)Math.floor((-rel.y-192-base)/SECTION_LENGTH));
            double r=frame.heavy?32:15;
            for(double y=base+first*SECTION_LENGTH;y<top&&y+rel.y<256;y+=SECTION_LENGTH) {
                double height=Math.min(SECTION_LENGTH,top-y);
                if(!vis.sees(new AABB(hub-r,y,hub-r,hub+r,y+height,hub+r)))continue;
                pose.pushPose();
                try {
                    pose.translate(rel.x,rel.y+y,rel.z);
                    if(turns!=0)pose.mulPose(Axis.YP.rotationDegrees(turns*90));
                    if(height!=SECTION_LENGTH)pose.scale(1,(float)(height/SECTION_LENGTH),1);
                    if(NativeLaunchRenderer.drawModel(model,pose,buffers,CABLE_LIGHT,partial) && !shadowSeen) {
                        shadowSeen=true;
                        com.mojang.logging.LogUtils.getLogger().info("Elevator shadow geometry submitted: {}",model);
                    }
                } finally {pose.popPose();}
            }
        }
    }

    private static void drawCables(String family, double hub, double width, double start, double end, Vec3 view,
                                   double range, Visibility visibility, PoseStack pose, MultiBufferSource buffers, float partial) {
        int first = Math.max(0, (int) Math.floor((view.y - start - range) / SECTION_LENGTH));
        int last = Math.min((int) Math.ceil((end - start) / SECTION_LENGTH) - 1,
                (int) Math.floor((view.y - start + range) / SECTION_LENGTH));
        String asset = family + "_modules/" + family + "_cable_32m";
        var sections = new ArrayList<CableSection>();
        for (int section = first; section <= last; section++) {
            double y = start + section * SECTION_LENGTH;
            double top = Math.min(y + SECTION_LENGTH, end);
            var bounds = new AABB(hub - width, y, hub - width, hub + width, top, hub + width);
            double distance = bounds.distanceToSqr(view);
            if (distance > range * range || !visibility.sees(bounds)) continue;
            String suffix = distance <= 96 * 96 ? "" : distance <= 256 * 256 ? "_lod1" : "_lod2";
            sections.add(new CableSection(y, (float) ((top - y) / SECTION_LENGTH), suffix));
        }
        if (sections.isEmpty()) return;
        for (var section:sections) {
            if(Math.abs(section.height-view.y)>105) continue;
            pose.pushPose();
            pose.translate(hub,section.height,hub);
            LiftAnimation.rail(pose,buffers,family.equals("heavy"),Minecraft.getInstance().player.tickCount+partial,32*section.lengthScale);
            pose.popPose();
        }
        float oldStart = RenderSystem.getShaderFogStart(), oldEnd = RenderSystem.getShaderFogEnd();
        var batch = buffers instanceof MultiBufferSource.BufferSource source ? source : null;
        boolean extendFog = oldEnd < range;
        if (extendFog) {
            if (batch != null) batch.endBatch();
            RenderSystem.setShaderFogStart((float) (range * .72));
            RenderSystem.setShaderFogEnd((float) range);
        }
        try {
            for (var section : sections) draw(asset + section.suffix, hub, section.height, hub, 0,
                    section.lengthScale, pose, buffers, partial);
        } finally {
            if (extendFog) {
                try {
                    if (batch != null) batch.endBatch();
                } finally {
                    RenderSystem.setShaderFogStart(oldStart);
                    RenderSystem.setShaderFogEnd(oldEnd);
                }
            }
        }
    }

    private static void drawStation(boolean heavy, boolean ground, double y, Vec3 view, double range,
                                    Visibility visibility, PoseStack pose, MultiBufferSource buffers, float partial) {
        Vec3 local = view.subtract(0, y, 0);
        boolean distant = heavy && (ground ? TITAN_BOUNDS : KEPLER_BOUNDS).distanceToSqr(local) > 56.0 * 56.0;
        for (var section : sectors(heavy)) {
            if (section.ground != ground || section.bounds.distanceToSqr(local) > (heavy && !ground ? Math.max(range * range, 432.0 * 432.0) : range * range)
                    || !visibility.sees(section.bounds.move(0, y, 0))) continue;
            String asset = selectLod(section.asset, section.farAsset, distant);
            draw(asset, section.origin.x, section.origin.y + y, section.origin.z, 0, pose, buffers, partial);
        }
    }

    private static String selectLod(String near, String far, boolean distant) {
        if (far == null) return near;
        String preferred = distant ? far : near;
        String fallback = distant ? near : far;
        if (importsThisFrame >= 6) {
            String key = preferred.startsWith(ROOT) ? preferred : ROOT + preferred;
            String other = fallback.startsWith(ROOT) ? fallback : ROOT + fallback;
            if (!IMPORTED.contains(key) && IMPORTED.contains(other)) return fallback;
        }
        return preferred;
    }

    private static List<Sector> sectors(boolean heavy) {
        return SECTORS.computeIfAbsent(heavy, variant -> {
            String folder = ROOT + (variant ? "heavy_station/" : "standard_station/");
            var resource = ResourceLocation.fromNamespaceAndPath(IA.MODID, "spacecraft/" + folder + "manifest.json");
            var files = Minecraft.getInstance().getResourceManager().getResource(resource);
            if (files.isEmpty()) return List.of();
            try (var reader = new InputStreamReader(files.get().open(), StandardCharsets.UTF_8)) {
                var list = new ArrayList<Sector>();
                for (var item : JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("sections")) {
                    var entry = item.getAsJsonObject();
                    String filename = entry.get("file").getAsString();
                    boolean ground = entry.get("terminal").getAsString().endsWith("Ground");
                    String farAsset = null;
                    if (variant && entry.has("lod") && entry.get("lod").isJsonPrimitive()) {
                        String lod = entry.get("lod").getAsString();
                        if (lod.length() > 4 && lod.endsWith(".glb"))
                            farAsset = folder + lod.substring(0, lod.length() - 4);
                    }
                    list.add(new Sector(folder + filename.substring(0, filename.length() - 4), farAsset, ground,
                            vector(entry.getAsJsonArray("origin")),
                            new AABB(vector(entry.getAsJsonArray("min")), vector(entry.getAsJsonArray("max")))));
                }
                return List.copyOf(list);
            } catch (Exception error) {
                com.mojang.logging.LogUtils.getLogger().error("Space elevator meshes unavailable", error);
                return List.of();
            }
        });
    }

    private static Vec3 vector(JsonArray array) {
        return new Vec3(array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble());
    }

    private static void draw(String asset, double x, double y, double z, float rotation,
                             PoseStack pose, MultiBufferSource buffers, float partial) {
        draw(asset, x, y, z, rotation, 1, pose, buffers, partial);
    }

    private static void draw(String asset, double x, double y, double z, float rotation, float yScale,
                             PoseStack pose, MultiBufferSource buffers, float partial) {
        if(!asset.startsWith(ROOT))asset=ROOT+asset;
        if (!IMPORTED.contains(asset)) {
            if (importsThisFrame >= 6) return;
            IMPORTED.add(asset);
            importsThisFrame++;
        }
        pose.pushPose();
        pose.translate(x, y, z);
        if (rotation != 0) pose.mulPose(Axis.YP.rotationDegrees(rotation));
        if (yScale != 1) pose.scale(1, yScale, 1);
        try {
            // Non-grid UV2 pair marks cable steel for RocketFlow. Ordinary packs see dim block light, full sky.
            int light = asset.contains("_cable_32m") ? CABLE_LIGHT : LightTexture.FULL_BRIGHT;
            NativeLaunchRenderer.drawModel(asset + ".glb", pose, buffers, light, partial);
        } finally { pose.popPose(); }
    }
}
