package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static net.minecraft.core.Direction.*;

/** Exterior fittings in the construction grid, rebuilt only when the installed geometry changes. */
public final class StationTrimPlan {
    private StationTrimPlan() {}

    /** pos is the supporting block relative to the station anchor, never a world position. */
    public record Piece(BlockPos pos, Direction face, String mesh, int turns) {}

    private record Bay(String code, String color, Direction.Axis axis, Map<BlockPos, Character> hull) {}

    public static List<Piece> build(StationTrimSnapshot snapshot) {
        var bays = new ArrayList<Bay>();
        var occupied = new HashSet<BlockPos>();
        var layout = snapshot.layout();
        var core = new LinkedHashMap<BlockPos, Character>();
        for (int z = 0; z < layout.serviceLength; z++) {
            for (int x = StationTemplate.coreMin(layout); x <= StationTemplate.coreMax(layout); x++) {
                for (int y = StationTemplate.coreMin(layout); y <= StationTemplate.coreMax(layout); y++) {
                    char role = StationTemplate.symbol(x, y, z, layout);
                    if (wall(role)) core.put(new BlockPos(x, y, z), role);
                }
            }
        }
        bays.add(new Bay("S0", "blue", Direction.Axis.Z, core));
        for (var m : StationModule.values()) {
            if (!snapshot.has(m) || !m.supported(layout)) continue;
            var shell = new LinkedHashMap<BlockPos, Character>();
            for (int z = m.startDepth(layout); z < m.length(layout); z++) {
                for (int x = m.min(layout); x <= m.max(layout); x++) {
                    for (int y = m.min(layout); y <= m.max(layout); y++) {
                        char role = m.symbol(x, y, z, layout);
                        if (!wall(role)) continue;
                        var p = m.cell(BlockPos.ZERO, x, y, z, layout);
                        if (z < 0) occupied.add(p); // Access neck, not a second end cap.
                        else shell.put(p, role);
                    }
                }
            }
            String code = switch (m) {
                case HV_WORKSHOP -> "HV";
                case EV_WORKSHOP -> "EV";
                case ASSEMBLY -> "A4";
                case SMELTERY -> "S4";
                case GRAVITY -> "G1";
                case VACUUM -> "V6";
                case MATERIALS -> "M6";
                case CLEANROOM -> "C7";
                case PRECISION -> "P7";
                case GRAVITY_CONTROL -> "GC";
            };
            String color = switch (m) {
                case SMELTERY, ASSEMBLY, EV_WORKSHOP, HV_WORKSHOP -> "orange";
                case PRECISION, VACUUM -> "blue";
                case GRAVITY, MATERIALS -> "gold";
                default -> "teal";
            };
            bays.add(new Bay(code, color, m.facing(layout).getAxis(), shell));
        }

        int index = 0;
        for (var annex : snapshot.annexes()) {
            var spec = annex.design();
            var heading = annex.parent().outward();
            var shell = new LinkedHashMap<BlockPos, Character>();
            var geometry = annex.geometry();
            var cells = geometry.walls();
            var start = geometry.entrance().lower();
            cells.forEach((p, role) -> {
                if (dot(p, heading) >= dot(start, heading)) shell.put(p, role);
                else occupied.add(p);
            });
            if (spec != null) {
                occupied.addAll(spec.fittings(annex.parent(), annex.roll(), 0).keySet());
                // CabinYard replaces the starter's original window only when installation finishes.
                if (CabinYard.STARTER.contains(annex.parent())) {
                    if (spec.wide()) core.putAll(CabinDesign.starterAdapter(annex.parent()));
                    else core.put(annex.parent().lower(), 'P');
                }
            }
            String type = spec == null ? (annex.kind() == StationAnnex.Kind.NODE ? "N" : "C")
                    : switch (spec.kind()) {
                        case CabinDesign.FACTORY -> "F";
                        case CabinDesign.THROUGH -> "T";
                        default -> "S";
                    };
            String color = switch (type) {
                case "F" -> "orange";
                case "C" -> "gold";
                case "T", "N" -> "blue";
                default -> "teal";
            };
            // This is the build sequence within the station, not a reserved berth number.
            bays.add(new Bay(type + Character.toUpperCase(Character.forDigit(++index, 36)), color, heading.getAxis(), shell));
        }
        for (var bay : bays) occupied.addAll(bay.hull.keySet());
        var pieces = new ArrayList<Piece>();
        for (var bay : bays) {
            for (Direction normal : Direction.values()) new Projection(bay, normal).decorate(occupied, pieces);
        }
        var dock = snapshot.dock();
        if (dock != null) addDock(dock, pieces);
        return List.copyOf(pieces);
    }

    private static boolean wall(char role) {
        return role != ' ' && role != 'A';
    }

    private static int dot(BlockPos p, Direction direction) {
        return p.getX() * direction.getStepX() + p.getY() * direction.getStepY() + p.getZ() * direction.getStepZ();
    }

    /** Each ray contributes only its outermost tile. A circular rib therefore follows the
     * stepped hull, and a door or machine never exposes the back wall behind it. */
    private static final class Projection {
        private final Bay bay;
        private final Direction face, right, up;
        private final Map<Long, BlockPos> tiles = new HashMap<>();
        private int minU = Integer.MAX_VALUE, maxU = Integer.MIN_VALUE;
        private int minV = Integer.MAX_VALUE, maxV = Integer.MIN_VALUE;

        Projection(Bay bay, Direction face) {
            this.bay = bay;
            this.face = face;
            right = face.getAxis().isVertical() ? EAST : face.getCounterClockWise();
            up = face == UP ? NORTH : face == DOWN ? SOUTH : UP;
            for (var p : bay.hull.keySet()) {
                int u = dot(p, right), v = dot(p, up);
                minU = Math.min(minU, u);
                maxU = Math.max(maxU, u);
                minV = Math.min(minV, v);
                maxV = Math.max(maxV, v);
                long key = key(u, v);
                var old = tiles.get(key);
                if (old == null || dot(p, face) > dot(old, face)) tiles.put(key, p);
            }
        }

        private static long key(int u, int v) {
            return ((long)u << 32) | (v & 0xffffffffL);
        }

        private BlockPos at(int u, int v) {
            return tiles.get(key(u, v));
        }

        private boolean blank(BlockPos p) {
            return p != null && "CRBTZ".indexOf(bay.hull.get(p)) >= 0;
        }

        private boolean window(BlockPos p, Direction d) {
            return bay.hull.getOrDefault(p.relative(d), ' ') == 'W';
        }

        /** Keep the two glyphs together on a flat pair. Prefer the centre of a wide panel,
         * but search the entire surface for an uninterrupted patch around windows. */
        private BlockPos label(Set<BlockPos> occupied) {
            if (face.getAxis().isVertical()) return null;
            int width = maxU - minU + 1;
            if (width < 5 || maxV - minV < 3) return null;
            BlockPos best = null;
            int score = Integer.MAX_VALUE;
            for (int v = minV + 1; v < maxV; v++) {
                for (int u = minU + 1; u + 1 < maxU; u++) {
                    var a = at(u, v);
                    var b = at(u+1, v);
                    if (!blank(a) || !blank(b) || !a.relative(right).equals(b)
                            || occupied.contains(a.relative(face)) || occupied.contains(b.relative(face))) continue;
                    int rank = Math.abs(5 * (u - minU) - 3 * (width - 2)) + 4 * Math.abs(2*v - minV - maxV);
                    if (rank < score) { score = rank; best = a; }
                }
            }
            return best;
        }

        void decorate(Set<BlockPos> occupied, List<Piece> out) {
            if (tiles.isEmpty()) return;
            var first = label(occupied);
            var second = first == null ? null : first.relative(right);
            boolean end = bay.axis == face.getAxis();
            for (int v = minV; v <= maxV; v++) {
                for (int u = minU; u <= maxU; u++) {
                    var p = at(u,v);
                    if (p == null || occupied.contains(p.relative(face))) continue;
                    char role = bay.hull.get(p);
                    if (role == 'W') {
                        if (!window(p, up)) out.add(new Piece(p, face, "window", 0));
                        if (!window(p, up.getOpposite())) out.add(new Piece(p, face, "window", 2));
                        if (!window(p, right)) out.add(new Piece(p, face, "window", 3));
                        if (!window(p, right.getOpposite())) out.add(new Piece(p, face, "window", 1));
                        continue;
                    }
                    if (!blank(p)) continue;
                    if (p.equals(first) || p.equals(second)) {
                        out.add(new Piece(p, face, "plate_" + bay.color, 0));
                        out.add(new Piece(p, face, "glyph_" + bay.code.charAt(p.equals(first) ? 0 : 1), 0));
                        continue;
                    }
                    int x = at(u+1,v) == null ? 1 : at(u-1,v) == null ? -1 : 0;
                    int y = at(u,v+1) == null ? 1 : at(u,v-1) == null ? -1 : 0;
                    int along = Math.min(u-minU, maxU-u);
                    int height = Math.min(v-minV, maxV-v);
                    if (x != 0 && y != 0) {
                        out.add(new Piece(p, face, "corner_" + bay.color, corner(x, y)));
                    } else if (x != 0 || y != 0) {
                        int turn = y > 0 ? 0 : y < 0 ? 2 : x > 0 ? 3 : 1;
                        int distance = y != 0 ? along : height;
                        if (distance == 1) {
                            out.add(new Piece(p, face, v >= minV + (maxV-minV)/2 ? "guide" : "caution", turn));
                        } else if (end || y != 0 || distance % 3 != 0) {
                            out.add(new Piece(p, face, "edge_" + bay.color, turn));
                            if ((role == 'B' || role == 'R') && distance % 2 == 0)
                                out.add(new Piece(p, face, "clamp", turn));
                        }
                    } else if (height >= 2 && along >= 2 && !end) {
                        if (v == maxV-2 && (u == minU+2 || u == minU+3))
                            out.add(new Piece(p, face, "vent", 0));
                        else if ((role == 'B' || role == 'R') && (v-minV) % 4 == 2 && face.getAxis().isHorizontal())
                            out.add(new Piece(p, face, "handle", 0));
                    }
                }
            }
        }
    }

    private static int corner(int x, int y) {
        return y > 0 ? (x > 0 ? 0 : 1) : (x > 0 ? 3 : 2);
    }

    private static void addDock(StationTopology.Port dock, List<Piece> out) {
        var normal = dock.outward();
        var right = normal.getCounterClockWise();
        int height = dock.panels().size();
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= height; y++) {
                var p = dock.lower().relative(right, x).above(y);
                if (y == -1 || y == height) {
                    if (x == 0) out.add(new Piece(p, normal, y < 0 ? "port_bottom" : "port_top", 0));
                    else out.add(new Piece(p, normal, "port_corner", corner(x, y)));
                } else if (x != 0) {
                    out.add(new Piece(p, normal, "port_side", x > 0 ? 0 : 2));
                }
            }
        }
    }
}
