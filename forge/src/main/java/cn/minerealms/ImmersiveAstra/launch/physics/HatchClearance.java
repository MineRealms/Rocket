package cn.minerealms.ImmersiveAstra.launch.physics;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionfc;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Space reserved for the real GT blocks and their faces, including coplanar mesh surfaces. */
public final class HatchClearance {
    private static final double MARGIN = 1.0 / 32;
    private static final String CELLS = "Hatches";
    private long[] positions = new long[0];
    private List<AABB> volumes = List.of();

    public List<AABB> volumes(CompoundTag state) {
        long[] cells = state.getLongArray(CELLS);
        if (!Arrays.equals(positions, cells)) {
            positions = cells;
            volumes = Arrays.stream(cells).mapToObj(BlockPos::of)
                    .map(pos -> new AABB(pos).inflate(MARGIN)).toList();
        }
        return volumes;
    }

    public static void write(CompoundTag state, long[] cells) {
        if (cells.length == 0) state.remove(CELLS);
        else state.putLongArray(CELLS, cells);
    }

    public static List<AABB> local(List<AABB> volumes, Vec3 origin, Quaternionfc facing, Vec3 scale) {
        if (volumes.isEmpty()) return volumes;
        return volumes.stream().map(world -> local(world, origin, facing, scale)).toList();
    }

    private static AABB local(AABB box, Vec3 origin, Quaternionfc facing, Vec3 scale) {
        double minX = Double.POSITIVE_INFINITY, minY = minX, minZ = minX;
        double maxX = -minX, maxY = -minX, maxZ = -minX;
        for (int corner = 0; corner < 8; corner++) {
            var point = new Vector3f((float) (((corner & 1) == 0 ? box.minX : box.maxX) - origin.x),
                    (float) (((corner & 2) == 0 ? box.minY : box.maxY) - origin.y),
                    (float) (((corner & 4) == 0 ? box.minZ : box.maxZ) - origin.z));
            facing.transformInverse(point);
            double x = point.x / scale.x, y = point.y / scale.y, z = point.z / scale.z;
            minX = Math.min(minX, x); maxX = Math.max(maxX, x);
            minY = Math.min(minY, y); maxY = Math.max(maxY, y);
            minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
        }
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    public static List<AABB> subtract(AABB source, List<AABB> cuts) {
        List<AABB> remaining = List.of(source);
        for (var cut : cuts) {
            if (remaining.stream().noneMatch(cut::intersects)) continue;
            var next = new ArrayList<AABB>();
            for (var box : remaining) {
                if (!box.intersects(cut)) { next.add(box); continue; }
                var intersection = box.intersect(cut);
                add(next, box.minX, box.minY, box.minZ, intersection.minX, box.maxY, box.maxZ);
                add(next, intersection.maxX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
                add(next, intersection.minX, box.minY, box.minZ, intersection.maxX, intersection.minY, box.maxZ);
                add(next, intersection.minX, intersection.maxY, box.minZ, intersection.maxX, box.maxY, box.maxZ);
                add(next, intersection.minX, intersection.minY, box.minZ, intersection.maxX, intersection.maxY, intersection.minZ);
                add(next, intersection.minX, intersection.minY, intersection.maxZ, intersection.maxX, intersection.maxY, box.maxZ);
            }
            remaining = next;
        }
        return remaining;
    }

    private static void add(List<AABB> boxes, double x, double y, double z, double x1, double y1, double z1) {
        if (x1 - x > 1e-6 && y1 - y > 1e-6 && z1 - z > 1e-6) boxes.add(new AABB(x, y, z, x1, y1, z1));
    }
}
