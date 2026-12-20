package cn.minerealms.ImmersiveAstra.belt.asteroid;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.concurrent.Future;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;

/** CPU-side voxel meshes. Each section owns its interior faces and one side of each shared boundary. */
final class AsteroidMesh {
    static final int SIDE = 16;
    static final Direction[] SIDES = Direction.values();

    final List<Section> sections;

    private AsteroidMesh(List<Section> sections) {
        this.sections = sections;
    }

    static AsteroidMesh bake(AsteroidShape shape, int extent) {
        int min = Math.floorDiv(-extent, SIDE), max = Math.floorDiv(extent, SIDE);
        int width = max - min + 1;
        var index = new Section[width * width * width];
        var sections = new ArrayList<Section>();
        var rock = shape.rock();
        for (int x = min; x <= max; x++) for (int y = min; y <= max; y++) for (int z = min; z <= max; z++) {
            if (Thread.currentThread().isInterrupted()) return null;
            int ax = x * SIDE, ay = y * SIDE, az = z * SIDE;
            if (!shape.mayContain(ax, ay, az, ax + SIDE - 1, ay + SIDE - 1, az + SIDE - 1)) continue;
            // Keep small debris at its true size at every distance.
            boolean debris = shape.mayContainDebris(ax, ay, az, ax + SIDE - 1, ay + SIDE - 1, az + SIDE - 1);
            int step = debris ? 1 : rock.r() < 24 ? 4 : 8;
            Section section = new Section(x, y, z, step, rock.x(), rock.y(), rock.z(), index, min, width);
            section.base = Grid.bake(shape, section, step);
            section.active = section.base;
            index[index(x, y, z, min, width)] = section;
            sections.add(section);
        }
        for (Section section : sections) for (Direction face : SIDES) {
            int x = section.x + face.getStepX(), y = section.y + face.getStepY(), z = section.z + face.getStepZ();
            if (x >= min && x <= max && y >= min && y <= max && z >= min && z <= max) {
                section.neighbors[face.ordinal()] = index[index(x, y, z, min, width)];
            }
        }
        return new AsteroidMesh(sections);
    }

    private static int index(int x, int y, int z, int min, int width) {
        return ((x - min) * width + y - min) * width + z - min;
    }

    static final class Section {
        final int x, y, z, baseStep;
        final AABB worldBounds;
        final Section[] neighbors = new Section[6];
        final Boundary[] borders = new Boundary[6];
        Grid base, detail, active;
        Future<Grid> job;
        Object jobRevision;

        private final Section[] index;
        private final int min, width;
        private IdentityHashMap<int[], short[]> exposure;

        private Section(int x, int y, int z, int step, int rockX, int rockY, int rockZ,
                        Section[] index, int min, int width) {
            this.index = index;
            this.min = min;
            this.width = width;
            this.x = x;
            this.y = y;
            this.z = z;
            baseStep = step;
            double wx = rockX + x * SIDE, wy = rockY + y * SIDE, wz = rockZ + z * SIDE;
            worldBounds = new AABB(wx, wy, wz, wx + SIDE, wy + SIDE, wz + SIDE);
        }

        double distanceSquared(double eyeX, double eyeY, double eyeZ) {
            var bounds = worldBounds;
            double dx = Math.max(0, Math.max(bounds.minX - eyeX, eyeX - bounds.maxX));
            double dy = Math.max(0, Math.max(bounds.minY - eyeY, eyeY - bounds.maxY));
            double dz = Math.max(0, Math.max(bounds.minZ - eyeZ, eyeZ - bounds.maxZ));
            return dx * dx + dy * dy + dz * dz;
        }

        private Section offset(int dx, int dy, int dz) {
            int i = x + dx - min, j = y + dy - min, k = z + dz - min;
            return i < 0 || i >= width || j < 0 || j >= width || k < 0 || k >= width
                    ? null : index[(i * width + j) * width + k];
        }

        // Every probe starts in the empty voxel next to the face and reaches
        // at most 15 blocks further. A cut or a LOD swap can therefore affect
        // the 26 surrounding sections, including diagonals across a seam.
        void invalidateLighting() {
            for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) for (int k = -1; k <= 1; k++) {
                var section = offset(i, j, k);
                if (section != null) section.exposure = null;
            }
        }

        // Called on the render thread only after the grid has become active.
        // Bits 0..5 are open sky directions, bits 6..11 are immediate occluders.
        // Read the displayed voxels so that mixed LOD boundaries agree, without
        // resampling density, reading a world or tracing rays on subsequent frames.
        short[] lighting(int step, int[] faces) {
            if (exposure == null) exposure = new IdentityHashMap<>(7);
            var cached = exposure.get(faces);
            if (cached != null) return cached;
            var masks = new short[faces.length];
            for (int i = 0; i < faces.length; i++) {
                int p = faces[i];
                var normal = SIDES[p >> 12 & 7];
                int mid = step / 2;
                int distance = normal.getAxisDirection() == Direction.AxisDirection.POSITIVE ? step - mid : mid + 1;
                int a = (p & 15) + mid + distance * normal.getStepX();
                int b = (p >> 4 & 15) + mid + distance * normal.getStepY();
                int c = (p >> 8 & 15) + mid + distance * normal.getStepZ();
                int mask = 0;
                for (var axis : SIDES) {
                    if (axis == normal.getOpposite()) continue;
                    int bit = 1 << axis.ordinal();
                    mask |= bit;
                    for (int d = 1; d < SIDE; d += step) {
                        int u = a + axis.getStepX() * d;
                        int v = b + axis.getStepY() * d;
                        int w = c + axis.getStepZ() * d;
                        Section at = offset(u >> 4, v >> 4, w >> 4);
                        if (at == null || at.active.empty) continue;
                        if (at.active.full || at.active.material(u & 15, v & 15, w & 15) != 0) {
                            mask &= ~bit;
                            if (d == 1 && axis != normal) mask |= bit << 6;
                            break;
                        }
                    }
                }
                masks[i] = (short)mask;
            }
            exposure.put(faces, masks);
            return masks;
        }

        Boundary border(Direction face) {
            int index = face.ordinal();
            Section neighbor = neighbors[index];
            Grid adjacent = neighbor == null ? null : neighbor.active;
            if (active.empty || adjacent != null && adjacent.full) return Boundary.EMPTY;
            Boundary cached = borders[index];
            if (cached == null || cached.own != active || cached.adjacent != adjacent) {
                cached = Boundary.bake(face, active, adjacent);
                borders[index] = cached;
            }
            return cached;
        }
    }

    record Grid(int step, byte[] materials, int[] faces, Object sectionRevision, boolean empty, boolean full) {
        static Grid bake(AsteroidShape shape, Section section, int step) {
            Object revision = shape.sectionRevision(section.x, section.y, section.z);
            int x0 = section.x * SIDE, y0 = section.y * SIDE, z0 = section.z * SIDE;
            int width = SIDE / step;
            var materials = new byte[width * width * width];
            if (step == 1) {
                for (int x = 0; x < SIDE; x += 4) for (int y = 0; y < SIDE; y += 4) for (int z = 0; z < SIDE; z += 4) {
                    if (!shape.mayContain(x0 + x, y0 + y, z0 + z, x0 + x + 3, y0 + y + 3, z0 + z + 3)) continue;
                    for (int dx = x; dx < x + 4; dx++) for (int dy = y; dy < y + 4; dy++) for (int dz = z; dz < z + 4; dz++) {
                        materials[cellIndex(dx, dy, dz, width)] = (byte) shape.material(x0 + dx, y0 + dy, z0 + dz);
                    }
                }
            } else {
                int middle = step / 2;
                for (int x = 0; x < width; x++) for (int y = 0; y < width; y++) for (int z = 0; z < width; z++) {
                    materials[cellIndex(x, y, z, width)] = (byte) shape.material(
                            x0 + x * step + middle, y0 + y * step + middle, z0 + z * step + middle);
                }
            }
            var faces = new IntArrayList();
            int occupied = 0;
            for (int x = 0; x < width; x++) for (int y = 0; y < width; y++) for (int z = 0; z < width; z++) {
                int material = materials[cellIndex(x, y, z, width)];
                if (material == 0) continue;
                occupied++;
                for (Direction face : SIDES) {
                    int u = x + face.getStepX(), v = y + face.getStepY(), w = z + face.getStepZ();
                    if (u >= 0 && u < width && v >= 0 && v < width && w >= 0 && w < width
                            && materials[cellIndex(u, v, w, width)] == 0) {
                        faces.add(face(x * step, y * step, z * step, face, material));
                    }
                }
            }
            return new Grid(step, materials, faces.toIntArray(), revision, occupied == 0, occupied == materials.length);
        }

        int material(int x, int y, int z) {
            return materials[cellIndex(x / step, y / step, z / step, SIDE / step)];
        }

        private static int cellIndex(int x, int y, int z, int width) {
            return (x * width + y) * width + z;
        }
    }

    record Boundary(Grid own, Grid adjacent, int step, int[] faces) {
        private static final Boundary EMPTY = new Boundary(null, null, 1, new int[0]);

        static Boundary bake(Direction face, Grid own, Grid adjacent) {
            int step = adjacent == null ? own.step : Math.min(own.step, adjacent.step);
            int edge = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? SIDE - step : 0;
            int otherEdge = SIDE - step - edge;
            var faces = new IntArrayList();
            for (int a = 0; a < SIDE; a += step) for (int b = 0; b < SIDE; b += step) {
                int x = face.getAxis() == Direction.Axis.X ? edge : a;
                int y = face.getAxis() == Direction.Axis.Y ? edge : face.getAxis() == Direction.Axis.X ? a : b;
                int z = face.getAxis() == Direction.Axis.Z ? edge : b;
                int material = own.material(x, y, z);
                if (material == 0) continue;
                int u = face.getAxis() == Direction.Axis.X ? otherEdge : x;
                int v = face.getAxis() == Direction.Axis.Y ? otherEdge : y;
                int w = face.getAxis() == Direction.Axis.Z ? otherEdge : z;
                if (adjacent == null || adjacent.material(u, v, w) == 0) {
                    faces.add(face(x, y, z, face, material));
                }
            }
            return new Boundary(own, adjacent, step, faces.toIntArray());
        }
    }

    // Four bits per local coordinate, followed by the face direction and material.
    private static int face(int x, int y, int z, Direction side, int material) {
        return x | y << 4 | z << 8 | side.ordinal() << 12 | material << 15;
    }
}
