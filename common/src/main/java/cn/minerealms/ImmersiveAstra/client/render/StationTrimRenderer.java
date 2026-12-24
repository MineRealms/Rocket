package cn.minerealms.ImmersiveAstra.client.render;

import cn.minerealms.ImmersiveAstra.station.StationTrimPlan.Piece;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Exterior fittings are visual only. The current station supplies the plan, the actual hull supplies the mounts. */
public final class StationTrimRenderer {
    private static final ResourceLocation MODEL = ResourceLocation.fromNamespaceAndPath(
            "immersiveastra", "spacecraft/station_trim/fittings.glb");
    private static final double RANGE = 192;

    /** Last world pass, for in-game diagnostics. Counts refer to individual planned fittings. */
    public record Stats(int meshes, int planned, int missing, int distant, int behind, int outside,
                        int blocked, int drawn, int ports, int triangles, boolean failed) {}
    private static final Stats EMPTY = new Stats(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, false);
    private static Stats last = EMPTY;
    public static Stats stats() { return last; }

    @FunctionalInterface interface Draw {
        void submit(PoseStack pose, MultiBufferSource buffers, ResourceLocation palette, int light);
    }
    @FunctionalInterface interface Palette {
        ResourceLocation get() throws ReflectiveOperationException;
    }
    private record Mesh(int triangles, Draw draw) {}

    /** The authored GLB has identity nodes, one opaque material and one primitive per named part. */
    static final class Model {
        final Palette palette;
        private final Map<String, Mesh> meshes = new HashMap<>();
        private int material = -1;

        Model(Palette palette) { this.palette = palette; }

        void add(String name, int index, int triangles, Draw draw) {
            if (material < 0) material = index;
            if (index != material || name.isBlank() || triangles <= 0
                    || meshes.putIfAbsent(name, new Mesh(triangles, draw)) != null)
                throw new IllegalArgumentException("Invalid station fitting: " + name);
        }
    }

    private record Mount(BlockPos host, BlockPos air, Direction face, Vec3 center, AABB bounds,
                         Quaternionf rotation, Mesh mesh, boolean window, boolean port) {}
    private static Model model;
    private static BlockPos origin;
    private static List<Piece> plan = List.of();
    private static final List<Mount> mounts = new ArrayList<>();
    private static boolean hasPort, failed;

    private StationTrimRenderer() {}

    static void reload() {
        model = null;
        failed = false;
        clearPlan();
    }

    private static void clearPlan() {
        origin = null;
        plan = List.of();
        mounts.clear();
        hasPort = false;
        last = EMPTY;
    }

    // Use asset availability, not camera visibility: the old round capture must not pop back at grazing angles.
    static boolean replacesDock(BlockPos anchor) {
        return hasPort && !failed && anchor.equals(origin);
    }

    private static Quaternionf orientation(Direction face, int turns) {
        Direction right = face.getAxis().isVertical() ? Direction.EAST : face.getCounterClockWise();
        Direction up = switch (face) {
            case UP -> Direction.NORTH;
            case DOWN -> Direction.SOUTH;
            default -> Direction.UP;
        };
        var basis = new Matrix3f(right.getStepX(), right.getStepY(), right.getStepZ(),
                up.getStepX(), up.getStepY(), up.getStepZ(), face.getStepX(), face.getStepY(), face.getStepZ());
        return new Quaternionf().setFromNormalized(basis).rotateZ((turns & 3) * (float) (Math.PI / 2));
    }

    private static void bind(BlockPos anchor, List<Piece> pieces) {
        clearPlan();
        origin = anchor;
        plan = pieces;
        var missing = new HashSet<String>();
        for (Piece piece : pieces) {
            Mesh mesh = model.meshes.get(piece.mesh());
            if (mesh == null) {
                missing.add(piece.mesh());
                continue;
            }
            Direction face = piece.face();
            BlockPos pos = anchor.offset(piece.pos());
            Vec3 center = Vec3.atCenterOf(pos).relative(face, .5);
            boolean port = piece.mesh().startsWith("port_");
            hasPort |= port;
            mounts.add(new Mount(pos, pos.relative(face), face, center, new AABB(pos).inflate(.5),
                    orientation(face, piece.turns()), mesh, piece.mesh().equals("window"), port));
        }
        if (!missing.isEmpty()) LogUtils.getLogger().warn("Missing station fittings in {}: {}", MODEL, missing);
    }

    private static boolean supports(BlockState state, boolean window) {
        // Accept all three StationSkin pressure panels, but never attach to generic industrial steel casings.
        var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (!id.getNamespace().equals("immersiveastra")) return false;
        return switch (id.getPath()) {
            case "s0_window" -> window;
            case "s0_casing", "s0_rib", "s0_thermal", "s0_shield" -> !window;
            default -> false;
        };
    }

    static void render(PoseStack poses, Vec3 eye, Frustum frustum) {
        var client = Minecraft.getInstance();
        var anchor = ClientStationScene.trimOrigin;
        var pieces = ClientStationScene.trimPieces;
        if (anchor == null || pieces.isEmpty() || !ClientStationScene.active()) {
            if (origin != null) clearPlan();
            return;
        }
        if (failed) return;
        try {
            if (model == null) model = StationTrimClient.load(client.getResourceManager(), MODEL);
            if (plan != pieces || !anchor.equals(origin)) bind(anchor, pieces);
            submit(client, poses, eye, frustum);
        } catch (Exception | LinkageError error) {
            failed = true;
            last = new Stats(0, pieces.size(), 0, 0, 0, 0, 0, 0, 0, 0, true);
            LogUtils.getLogger().error("Station fittings unavailable until resource reload: {}", MODEL, error);
        }
    }

    private static void submit(Minecraft client, PoseStack poses, Vec3 eye, Frustum frustum)
            throws ReflectiveOperationException {
        var level = client.level;
        var buffers = client.renderBuffers().bufferSource();
        ResourceLocation palette = null;
        int distant = 0, behind = 0, outside = 0, blocked = 0, drawn = 0, ports = 0, triangles = 0;
        // Reuse a single stack entry and the shared Assimp triangle batch. Minecraft owns the flush.
        var base = poses.last();
        poses.pushPose();
        try {
            for (Mount mount : mounts) {
                var p = mount.center;
                if (eye.distanceToSqr(p) > RANGE * RANGE) { distant++; continue; }
                var face = mount.face;
                double x = p.x - eye.x, y = p.y - eye.y, z = p.z - eye.z;
                if (x * face.getStepX() + y * face.getStepY() + z * face.getStepZ() >= 0) { behind++; continue; }
                if (frustum != null && !frustum.isVisible(mount.bounds)) { outside++; continue; }
                if (!level.hasChunkAt(mount.host) || !level.hasChunkAt(mount.air)
                        || !supports(level.getBlockState(mount.host), mount.window) || !level.isEmptyBlock(mount.air)) {
                    blocked++;
                    continue;
                }
                if (palette == null) palette = model.palette.get();
                poses.last().pose().set(base.pose());
                poses.last().normal().set(base.normal());
                poses.translate(x, y, z);
                poses.mulPose(mount.rotation);
                mount.mesh.draw.submit(poses, buffers, palette, LevelRenderer.getLightColor(level, mount.air));
                drawn++;
                if (mount.port) ports++;
                triangles += mount.mesh.triangles;
            }
        } finally {
            poses.popPose();
        }
        last = new Stats(model.meshes.size(), plan.size(), plan.size() - mounts.size(), distant, behind, outside,
                blocked, drawn, ports, triangles, false);
    }
}
