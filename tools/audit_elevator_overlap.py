"""Audit the live station's exported GLB surfaces against nearby block shapes."""

import argparse
from collections import defaultdict
from itertools import product
import json
from math import floor, sqrt
from pathlib import Path
import struct

from flight_probe import request
from srg_probe import srg


ASSETS = (Path(__file__).resolve().parents[1] / "forge-1.20.1-47.4.29-mdk/src/main/resources"
          / "assets/immersiveastra/spacecraft/elevator/compiled")


def world_shapes(profile, port, dimension, lo, hi):
    token = profile / "RosettaRemoteDebugBridge/remote-token.txt"
    cells = []
    missing = set()

    def collect(start, end):
        page = read_shape_page(token, port, dimension, start, end)
        if page is not None:
            cells.extend(page["cells"])
            missing.update(map(tuple, page["missing"]))
            return
        axis = max((0, 2, 1), key=lambda i: end[i] - start[i])
        if start[axis] == end[axis]:
            raise RuntimeError(f"Rosetta truncated the block shape at {start}")
        middle = (start[axis] + end[axis]) // 2
        left_end, right_start = list(end), list(start)
        left_end[axis], right_start[axis] = middle, middle + 1
        collect(start, left_end)
        collect(right_start, end)

    collect(lo, hi)
    return {"cells": cells, "unloadedColumns": len(missing)}


def read_shape_page(token, port, dimension, lo, hi):
    code = f"""
var server=net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
var dim=net.minecraft.resources.ResourceKey.m_135785_(net.minecraft.core.registries.Registries.f_256858_,
    new net.minecraft.resources.ResourceLocation({json.dumps(dimension)}));
var level=server.m_129880_(dim);
if(level==null)throw new IllegalArgumentException("Dimension not loaded");
var cells=new com.google.gson.JsonArray();
var missing=new com.google.gson.JsonArray();
var p=new net.minecraft.core.BlockPos.MutableBlockPos();
for(int x={lo[0]};x<={hi[0]};x++)for(int z={lo[2]};z<={hi[2]};z++){{
    p.m_122178_(x,{lo[1]},z);
    if(!level.m_46805_(p)){{
        var column=new com.google.gson.JsonArray();column.add(x);column.add(z);missing.add(column);continue;
    }}
    for(int y={lo[1]};y<={hi[1]};y++){{
        p.m_122178_(x,y,z);
        var state=level.getBlockState(p);
        if(state.m_60795_()||state.m_60799_()==net.minecraft.world.level.block.RenderShape.INVISIBLE)continue;
        var parts=state.m_60808_(level,p).m_83299_();
        if(parts.isEmpty())continue;
        var row=new com.google.gson.JsonObject();
        row.addProperty("block", net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(state.m_60734_()).toString());
        row.addProperty("opaque",state.m_60804_(level,p));
        var cell=new com.google.gson.JsonArray();cell.add(x);cell.add(y);cell.add(z);row.add("cell",cell);
        var boxes=new com.google.gson.JsonArray();
        for(var b:parts){{
            var box=new com.google.gson.JsonArray();
            box.add(x+b.f_82288_);box.add(y+b.f_82289_);box.add(z+b.f_82290_);
            box.add(x+b.f_82291_);box.add(y+b.f_82292_);box.add(z+b.f_82293_);boxes.add(box);
        }}
        row.add("boxes",boxes);cells.add(row);
    }}
}}
var out=new com.google.gson.JsonObject();out.add("missing",missing);out.add("cells",cells);return out.toString()+"#complete";
"""
    result = request("exec", {"code": srg(code)}, port, token)
    if not result.get("ok"):
        raise RuntimeError(result["error"])
    payload = result["result"]["result"].rsplit("  [", 1)[0]
    if not payload.endswith("#complete"):
        return None
    return json.loads(payload.removesuffix("#complete"))


def triangles(path):
    data = path.read_bytes()
    magic, version, size, json_size, chunk = struct.unpack_from("<4sIIII", data)
    if (magic, version, size, chunk) != (b"glTF", 2, len(data), 0x4E4F534A):
        raise ValueError(f"Invalid GLB {path}")
    meta = json.loads(data[20:20 + json_size])
    binary = 28 + json_size
    if any({"translation", "rotation", "scale", "matrix"} & node.keys() for node in meta["nodes"]):
        raise ValueError(f"Expected a sector with baked transforms: {path}")

    def accessor(index):
        description = meta["accessors"][index]
        view = meta["bufferViews"][description["bufferView"]]
        offset = binary + view.get("byteOffset", 0) + description.get("byteOffset", 0)
        code = {5121: "B", 5123: "H", 5125: "I", 5126: "f"}[description["componentType"]]
        value = struct.Struct("<" + code * {"SCALAR": 1, "VEC3": 3}[description["type"]])
        stride = view.get("byteStride", value.size)
        return [value.unpack_from(data, offset + i * stride) for i in range(description["count"])]

    for mesh in meta["meshes"]:
        for primitive in mesh["primitives"]:
            # Assimp reflects Z on import, and its renderer reverses the indices.
            points = [(x, y, -z) for x, y, z in accessor(primitive["attributes"]["POSITION"])]
            order = accessor(primitive["indices"])
            for i in range(0, len(order), 3):
                yield tuple(points[order[i + j][0]] for j in (2, 1, 0))


def clipped_area(poly, rectangle):
    for axis, sign, edge in ((0, 1, rectangle[0]), (0, -1, rectangle[2]),
                             (1, 1, rectangle[1]), (1, -1, rectangle[3])):
        clipped = []
        for a, b in zip(poly, poly[1:] + poly[:1]):
            da, db = sign * (a[axis] - edge), sign * (b[axis] - edge)
            if da >= 0:
                clipped.append(a)
            if (da >= 0) != (db >= 0):
                t = da / (da - db)
                clipped.append(tuple(x + (y - x) * t for x, y in zip(a, b)))
        poly = clipped
    return abs(sum(a[0] * b[1] - a[1] * b[0] for a, b in zip(poly, poly[1:] + poly[:1]))) / 2


def uncovered(rectangle, cover):
    x0, y0, x1, y1 = rectangle
    a, b, c, d = cover
    a, b, c, d = max(x0, a), max(y0, b), min(x1, c), min(y1, d)
    if a >= c or b >= d:
        return [rectangle]
    pieces = ((x0, y0, a, y1), (c, y0, x1, y1), (a, y0, c, b), (a, d, c, y1))
    return [p for p in pieces if p[2] > p[0] and p[3] > p[1]]


def visible_rectangles(cells, cell, box, axis, sign):
    first, second = (index for index in range(3) if index != axis)

    def project(b):
        return b[first], b[second], b[first + 3], b[second + 3]

    adjacent = tuple(coord + (sign if i == axis else 0) for i, coord in enumerate(cell))
    plane = box[axis + (3 if sign > 0 else 0)]
    pieces = [project(box)]
    for site in (cell, adjacent):
        row = cells.get(site)
        if row is None or (site != cell and not row["opaque"]):
            continue
        for other in row["boxes"]:
            if other is box:
                continue
            beyond = other[axis + (3 if sign > 0 else 0)]
            if other[axis] - 1e-7 <= plane <= other[axis + 3] + 1e-7 and (beyond - plane) * sign > 1e-7:
                pieces = [piece for rectangle in pieces for piece in uncovered(rectangle, project(other))]
    return first, second, pieces


def sub(a, b):
    return tuple(x - y for x, y in zip(a, b))


def cross(a, b):
    return a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]


def penetrates(triangle, box, normal):
    """Triangle/AABB SAT. Touching a face does not count as a penetration."""
    world = ((1, 0, 0), (0, 1, 0), (0, 0, 1))
    edges = [sub(b, a) for a, b in zip(triangle, triangle[1:] + triangle[:1])]
    for axis in (*world, normal, *(cross(a, b) for a in world for b in edges)):
        length = sqrt(sum(x * x for x in axis))
        if length < 1e-8:
            continue
        values = [sum(x * d for x, d in zip(vertex, axis)) for vertex in triangle]
        lo = sum(axis[i] * box[i if axis[i] >= 0 else i + 3] for i in range(3))
        hi = sum(axis[i] * box[i + 3 if axis[i] >= 0 else i] for i in range(3))
        if max(values) <= lo + length * 1e-6 or min(values) >= hi - length * 1e-6:
            return False
    return True


def audit(faces, snapshot, limits, tolerance=.016, intersections=False):
    cells = {tuple(row["cell"]): row for row in snapshot["cells"]}
    conflicts, contacts = defaultdict(float), set()
    exposed_cache = {}
    for mesh, triangle in faces:
        low = tuple(min(v[i] for v in triangle) for i in range(3))
        high = tuple(max(v[i] for v in triangle) for i in range(3))
        normal = cross(sub(triangle[1], triangle[0]), sub(triangle[2], triangle[0]))
        axis = max(range(3), key=lambda i: abs(normal[i]))
        if abs(normal[axis]) < 1e-10:
            continue
        planar = high[axis] - low[axis] <= 1e-5
        if not planar and not intersections:
            continue
        sign = 1 if normal[axis] > 0 else -1
        for cell in product(*(range(max(floor(low[i] - tolerance), limits[0][i]),
                                     min(floor(high[i] + tolerance), limits[1][i]) + 1) for i in range(3))):
            row = cells.get(cell)
            if row is None:
                continue
            for index, box in enumerate(row["boxes"]):
                if any(high[i] < box[i] - tolerance or low[i] > box[i + 3] + tolerance for i in range(3)):
                    continue
                if intersections and penetrates(triangle, box, normal):
                    contacts.add((mesh, row["block"], cell))
                plane = box[axis + (3 if sign > 0 else 0)]
                if not planar or abs(plane - low[axis]) > tolerance:
                    continue
                key = (cell, index, axis, sign)
                if key not in exposed_cache:
                    exposed_cache[key] = visible_rectangles(cells, cell, box, axis, sign)
                first, second, rects = exposed_cache[key]
                poly = [(v[first], v[second]) for v in triangle]
                area = sum(clipped_area(poly, rectangle) for rectangle in rects)
                if area > 1e-6:
                    conflicts[mesh, row["block"], cell, axis, round(plane, 4)] += area
    return conflicts, contacts


def station_faces(family, ground, origin, turns, limits, assets=ASSETS):
    directory = assets / (family + "_station")
    manifest = json.loads((directory / "manifest.json").read_text())
    hub = .5 if family == "standard" else 0

    def world(point):
        x, y, z = point[0] - hub, point[1], point[2] - hub
        x, z = ((x, z), (z, -x), (-x, -z), (-z, x))[turns]
        return x + hub + origin[0], y + origin[1], z + hub + origin[2]

    for sector in manifest["sections"]:
        if sector["terminal"].endswith("Ground") != ground:
            continue
        a, b = world(sector["min"]), world(sector["max"])
        if any(max(a[i], b[i]) < limits[0][i] or min(a[i], b[i]) > limits[1][i] + 1 for i in range(3)):
            continue
        for triangle in triangles(directory / sector["file"]):
            yield sector["file"], tuple(world(tuple(x + y for x, y in zip(point, sector["origin"]))) for point in triangle)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--profile", type=Path, required=True)
    parser.add_argument("--assets", type=Path, default=ASSETS, help="Compiled asset directory, for comparing builds")
    parser.add_argument("--port", type=int, required=True)
    parser.add_argument("--terminal", choices=("standard_ground", "standard_orbit", "heavy_ground", "heavy_orbit"), required=True)
    parser.add_argument("--dimension", required=True)
    parser.add_argument("--origin", nargs=3, type=int, required=True, metavar=("X", "Y", "Z"))
    parser.add_argument("--center", nargs=3, type=int, required=True, metavar=("X", "Y", "Z"))
    parser.add_argument("--radius", type=int, default=10, choices=range(1, 25))
    parser.add_argument("--turn", type=int, default=0, choices=range(4))
    parser.add_argument("--tolerance", type=float, default=.016)
    parser.add_argument("--intersections", action="store_true")
    args = parser.parse_args()
    if not 0 < args.tolerance <= .125:
        parser.error("--tolerance must be greater than zero and at most 0.125 block")
    lo = tuple(v - args.radius for v in args.center)
    hi = tuple(v + args.radius for v in args.center)
    limits = (lo, hi)
    # Include neighbouring blocks when judging whether a face on the scan boundary is exposed.
    snapshot = world_shapes(args.profile, args.port, args.dimension,
                            tuple(v - 1 for v in lo), tuple(v + 1 for v in hi))
    family, terminal = args.terminal.split("_")
    conflicts, contacts = audit(station_faces(family, terminal == "ground", args.origin, args.turn, limits, args.assets), snapshot,
                                limits, args.tolerance, args.intersections)
    print(f"Scanned {len(snapshot['cells'])} visible block shapes; unloaded X/Z columns: {snapshot['unloadedColumns']}")
    print(f"{len(conflicts)} near-coplanar contacts covering {sum(conflicts.values()):.4f} square metres")
    for (mesh, block, cell, axis, plane), area in sorted(conflicts.items(), key=lambda item: item[1], reverse=True)[:20]:
        print(f"{area:.4f} m^2  {mesh}  {block} at {cell}  {'XYZ'[axis]}={plane:.4f}")
    if args.intersections:
        print(f"{len(contacts)} mesh/voxel volume contacts, including embedded surfaces that cannot z-fight")
        for mesh, block, cell in sorted(contacts)[:12]:
            print(f"  {mesh}  {block} at {cell}")


if __name__ == "__main__":
    main()
