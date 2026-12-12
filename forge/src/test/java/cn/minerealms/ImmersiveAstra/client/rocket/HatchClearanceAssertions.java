package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.launch.physics.HatchClearance;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.List;

public final class HatchClearanceAssertions {
    private static final float[] SURFACE = {0, 0, 0, 4, 0, 0, 4, 2, 0, 0, 2, 0};
    private static final float[] NORMALS = {0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1};
    private static final float[] UV = {0, 0, 1, 0, 1, 1, 0, 1};
    private static final int[] TRIANGLES = {0, 1, 2, 0, 2, 3};

    public static void main(String[] args) {
        var cell = new AABB(1, .5, -.03125, 2, 1.5, 1.03125);
        var geometry = clip(new Matrix4f(), List.of(cell));
        check(area(geometry), 7, "The coplanar surface loses only the hatch opening");
        for (int i = 0; i < geometry.positions().length / 3; i++) {
            check(geometry.uv()[i * 2], geometry.positions()[i * 3] / 4, "Interpolated U");
            check(geometry.uv()[i * 2 + 1], geometry.positions()[i * 3 + 1] / 2, "Interpolated V");
            check(geometry.normals()[i * 3 + 2], 1, "Normal preserved");
        }
        var next = new AABB(2, .5, -.03125, 3, 1.5, 1.03125);
        check(area(clip(new Matrix4f(), List.of(cell, next))), 6, "Adjacent hatches share the edge");
        check(area(clip(new Matrix4f(), List.of(new AABB(-1, -1, -1, 5, 3, 1)))), 0, "Fully covered surface");
        if (clip(new Matrix4f(), List.of(cell.move(0, 0, 3))) != null) throw new AssertionError("Distant hatch");
        var rotated = new Matrix4f().translation(20, 0, 71).rotateY((float) (Math.PI / 2));
        var rotatedCell = new AABB(19.96875, .5, 69, 21.03125, 1.5, 70);
        check(area(clip(rotated, List.of(rotatedCell))), 7, "Rotated model cuts the world-space hatch");

        var solid = new AABB(0, 0, 0, 4, 2, 1);
        var pieces = HatchClearance.subtract(solid, List.of(cell, next));
        check(pieces.stream().mapToDouble(box -> box.getXsize() * box.getYsize() * box.getZsize()).sum(), 6,
                "Collision opening retains the neighboring support");
        if (pieces.stream().anyMatch(box -> box.intersects(cell) || box.intersects(next))) {
            throw new AssertionError("Collision still reaches the hatch");
        }
        verifySyncedVolume();
        System.out.println("Launch-pad hatch clearance assertions passed");
    }

    private static void verifySyncedVolume() {
        var tag = new CompoundTag();
        var cache = new HatchClearance();
        var first = new BlockPos(10, 5, 30);
        HatchClearance.write(tag, new long[]{first.asLong()});
        var original = cache.volumes(tag);
        if (!original.get(0).contains(Vec3.atCenterOf(first)) || original != cache.volumes(tag)) {
            throw new AssertionError("Synced hatch geometry is cached at the actual block");
        }
        var moved = first.east();
        HatchClearance.write(tag, new long[]{moved.asLong()});
        var current = cache.volumes(tag);
        if (current.get(0).contains(Vec3.atCenterOf(first)) || !current.get(0).contains(Vec3.atCenterOf(moved))) {
            throw new AssertionError("Moving a hatch clears its old opening");
        }
        for (int turn = 0; turn < 4; turn++) {
            var facing = new Quaternionf().rotateY((float) (turn * Math.PI / 2));
            var local = HatchClearance.local(current, Vec3.atBottomCenterOf(moved), facing, new Vec3(1, 1, 1)).get(0);
            check(local.getXsize(), 1.0625, "Cardinal facing preserves opening width");
            check(local.getZsize(), 1.0625, "Cardinal facing preserves opening depth");
        }
        HatchClearance.write(tag, new long[0]);
        if (!cache.volumes(tag).isEmpty()) throw new AssertionError("Removed hatch left an opening");
    }

    private static HatchMeshClipper.Geometry clip(Matrix4f frame, List<AABB> hatches) {
        return HatchMeshClipper.clip(SURFACE, NORMALS, UV, TRIANGLES, frame, hatches);
    }

    private static double area(HatchMeshClipper.Geometry geometry) {
        double area = 0;
        var p = geometry.positions();
        for (int i = 0; i < p.length; i += 9) {
            area += Math.abs((p[i + 3] - p[i]) * (p[i + 7] - p[i + 1])
                    - (p[i + 4] - p[i + 1]) * (p[i + 6] - p[i])) / 2;
        }
        return area;
    }

    private static void check(double actual, double expected, String message) {
        if (Math.abs(actual - expected) > 1e-5) throw new AssertionError(message + ": " + actual);
    }
}
