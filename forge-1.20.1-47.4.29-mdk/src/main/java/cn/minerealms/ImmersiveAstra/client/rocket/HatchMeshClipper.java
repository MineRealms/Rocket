package cn.minerealms.ImmersiveAstra.client.rocket;

import net.minecraft.world.phys.AABB;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Subtracts occupied block volumes from authored surfaces while preserving normals and UVs. */
final class HatchMeshClipper {
    record Geometry(float[] positions, float[] normals, float[] uv, int[] triangles) {}

    private record Vertex(float x, float y, float z, float nx, float ny, float nz,
                          float u, float v, float padX, float padY, float padZ) {
        Vertex(float[] positions, float[] normals, float[] uv, int index, Matrix4fc frame) {
            this(positions, normals, uv, index, frame.transformPosition(
                    new Vector3f(positions[index * 3], positions[index * 3 + 1], positions[index * 3 + 2])));
        }

        private Vertex(float[] positions, float[] normals, float[] uv, int index, Vector3f pad) {
            this(positions[index * 3], positions[index * 3 + 1], positions[index * 3 + 2],
                    normals == null ? 0 : normals[index * 3], normals == null ? 1 : normals[index * 3 + 1],
                    normals == null ? 0 : normals[index * 3 + 2], uv == null ? 0 : uv[index * 2],
                    uv == null ? 0 : uv[index * 2 + 1], pad.x, pad.y, pad.z);
        }

        float axis(int axis) { return axis == 0 ? padX : axis == 1 ? padY : padZ; }

        Vertex lerp(Vertex next, float t) {
            return new Vertex(mix(x, next.x, t), mix(y, next.y, t), mix(z, next.z, t),
                    mix(nx, next.nx, t), mix(ny, next.ny, t), mix(nz, next.nz, t),
                    mix(u, next.u, t), mix(v, next.v, t), mix(padX, next.padX, t),
                    mix(padY, next.padY, t), mix(padZ, next.padZ, t));
        }
    }

    private HatchMeshClipper() {}

    /** Null means the original model can be drawn through its unchanged fast path. */
    static Geometry clip(float[] positions, float[] normals, float[] uv, int[] indices,
                         Matrix4fc frame, List<AABB> cuts) {
        if (cuts.isEmpty() || indices.length == 0) return null;
        var vertices = new Vertex[positions.length / 3];
        for (int i = 0; i < vertices.length; i++) vertices[i] = new Vertex(positions, normals, uv, i, frame);
        var bounds = bounds(List.of(vertices));
        var nearby = cuts.stream().filter(cut -> overlaps(bounds, cut)).toList();
        if (nearby.isEmpty()) return null;

        boolean changed = false;
        var triangles = new ArrayList<Vertex>();
        for (int i = 0; i < indices.length; i += 3) {
            var original = List.of(vertices[indices[i]], vertices[indices[i + 1]], vertices[indices[i + 2]]);
            List<List<Vertex>> pieces = List.of(original);
            for (var cut : nearby) {
                if (pieces.isEmpty()) break;
                var next = new ArrayList<List<Vertex>>();
                for (var polygon : pieces) {
                    changed |= subtract(polygon, cut, next);
                }
                pieces = next;
            }
            for (var polygon : pieces) {
                for (int k = 1; k + 1 < polygon.size(); k++) {
                    if (!hasArea(polygon.get(0), polygon.get(k), polygon.get(k + 1))) continue;
                    triangles.add(polygon.get(0)); triangles.add(polygon.get(k)); triangles.add(polygon.get(k + 1));
                }
            }
        }
        if (!changed) return null;
        float[] points = new float[triangles.size() * 3], directions = new float[points.length],
                coordinates = new float[triangles.size() * 2];
        int[] output = new int[triangles.size()];
        for (int i = 0; i < output.length; i++) {
            var vert = triangles.get(i);
            points[i * 3] = vert.x; points[i * 3 + 1] = vert.y; points[i * 3 + 2] = vert.z;
            directions[i * 3] = vert.nx; directions[i * 3 + 1] = vert.ny; directions[i * 3 + 2] = vert.nz;
            coordinates[i * 2] = vert.u; coordinates[i * 2 + 1] = vert.v;
            output[i] = i;
        }
        return new Geometry(points, directions, coordinates, output);
    }

    private static boolean subtract(List<Vertex> polygon, AABB cut, List<List<Vertex>> output) {
        if (!overlaps(bounds(polygon), cut)) { output.add(polygon); return false; }
        var outside = new ArrayList<List<Vertex>>();
        double[] planes = {cut.minX, cut.maxX, cut.minY, cut.maxY, cut.minZ, cut.maxZ};
        var inside = polygon;
        for (int plane = 0; plane < planes.length; plane++) {
            var inner = new ArrayList<Vertex>();
            var outer = new ArrayList<Vertex>();
            int axis = plane / 2;
            double sign = plane % 2 == 0 ? 1 : -1;
            var previous = inside.get(inside.size() - 1);
            double last = (previous.axis(axis) - planes[plane]) * sign;
            for (var vertex : inside) {
                double distance = (vertex.axis(axis) - planes[plane]) * sign;
                if ((last < 0) != (distance < 0)) {
                    var intersection = previous.lerp(vertex, (float) (last / (last - distance)));
                    inner.add(intersection);
                    outer.add(intersection);
                }
                (distance < 0 ? outer : inner).add(vertex);
                previous = vertex;
                last = distance;
            }
            if (inner.size() < 3) { output.add(polygon); return false; }
            if (outer.size() >= 3) outside.add(outer);
            inside = inner;
        }
        output.addAll(outside);
        return true;
    }

    private static boolean hasArea(Vertex a, Vertex b, Vertex c) {
        double abX = b.x - a.x, abY = b.y - a.y, abZ = b.z - a.z;
        double acX = c.x - a.x, acY = c.y - a.y, acZ = c.z - a.z;
        double x = abY * acZ - abZ * acY, y = abZ * acX - abX * acZ, z = abX * acY - abY * acX;
        return x * x + y * y + z * z > 1e-12;
    }

    private static AABB bounds(List<Vertex> vertices) {
        double x = Double.POSITIVE_INFINITY, y = x, z = x, x1 = -x, y1 = -x, z1 = -x;
        for (var v : vertices) {
            x = Math.min(x, v.padX); y = Math.min(y, v.padY); z = Math.min(z, v.padZ);
            x1 = Math.max(x1, v.padX); y1 = Math.max(y1, v.padY); z1 = Math.max(z1, v.padZ);
        }
        return new AABB(x, y, z, x1, y1, z1);
    }

    static AABB bounds(float[] positions) {
        double x = Double.POSITIVE_INFINITY, y = x, z = x, x1 = -x, y1 = -x, z1 = -x;
        for (int i = 0; i < positions.length; i += 3) {
            x = Math.min(x, positions[i]); y = Math.min(y, positions[i + 1]); z = Math.min(z, positions[i + 2]);
            x1 = Math.max(x1, positions[i]); y1 = Math.max(y1, positions[i + 1]); z1 = Math.max(z1, positions[i + 2]);
        }
        return new AABB(x, y, z, x1, y1, z1);
    }

    static boolean intersects(AABB bounds, Matrix4fc frame, List<AABB> hatches) {
        var min = new Vector3f(Float.POSITIVE_INFINITY);
        var max = new Vector3f(Float.NEGATIVE_INFINITY);
        var corner = new Vector3f();
        for (int i = 0; i < 8; i++) {
            corner.set((float) ((i & 1) == 0 ? bounds.minX : bounds.maxX),
                    (float) ((i & 2) == 0 ? bounds.minY : bounds.maxY),
                    (float) ((i & 4) == 0 ? bounds.minZ : bounds.maxZ));
            frame.transformPosition(corner);
            min.min(corner);
            max.max(corner);
        }
        var transformed = new AABB(min.x, min.y, min.z, max.x, max.y, max.z);
        return hatches.stream().anyMatch(hatch -> overlaps(transformed, hatch));
    }

    private static boolean overlaps(AABB surface, AABB volume) {
        // A rendered triangle commonly has zero thickness on one axis.
        return surface.maxX >= volume.minX && surface.minX <= volume.maxX
                && surface.maxY >= volume.minY && surface.minY <= volume.maxY
                && surface.maxZ >= volume.minZ && surface.minZ <= volume.maxZ;
    }

    private static float mix(float a, float b, float t) { return a + (b - a) * t; }
}
