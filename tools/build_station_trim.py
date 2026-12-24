"""Blender -b --factory-startup --python-exit-code 1 -P tools/build_station_trim.py

One indexed primitive per fitting and one shared 32x32 LabPBR palette.
Coordinates in the design functions are metres about a block face centre,
X right, Y up and Z out. Each fitting can be turned in 90 degree steps.
"""
import json
from pathlib import Path
import struct
import zlib

import bpy


OUT = Path(__file__).resolve().parents[1] / "common/src/main/resources/assets/immersiveastra/spacecraft/station_trim"

# Four 8 px swatches per row. Each UV island leaves a generous gutter.
# Pigment, smoothness, F0, emission. Last two swatches are guide lights.
SWATCH = {
    "teal":   ("097d79", 121, 11, 0),
    "blue":   ("135877", 129, 11, 0),
    "orange": ("f46325", 122, 11, 0),
    "gold":   ("d68c35", 131, 11, 0),
    "white":  ("fcf9ee",  98, 11, 0),
    "rim":    ("d4e2e4", 154, 231, 0),
    "silver": ("97aebd", 146, 231, 0),
    "steel":  ("627989", 111, 230, 0),
    "iron":   ("394d60",  95, 11, 0),
    "ash":    ("233744",  80, 11, 0),
    "seal":   ("101c2a",  42,  9, 0),
    "foil":   ("f6bd68", 150, 11, 0),
    "grip":   ("e9a140",  81, 11, 0),
    "inlet":  ("244961",  90, 11, 0),
    "lamp":   ("ffcc80", 165, 11, 194),
    "beacon": ("89f3ff", 181, 11, 211),
}


def png(filename, pixels):
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    raw = b"".join(b"\0" + bytes(c for pixel in row for c in pixel) for row in pixels)
    header = struct.pack(">IIBBBBB", 32, 32, 8, 6, 0, 0, 0)
    (OUT / filename).write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header)
                                 + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


def palette():
    images = {key: [[] for _ in range(32)] for key in ("", "_n", "_s")}
    for y in range(32):
        for x in range(32):
            rgb, gloss, f0, glow = list(SWATCH.values())[4 * (y // 8) + x // 8]
            # Brushed directional foil; soft enamel panels and frosted lenses.
            noise = (x * 5 + y * 3 + x * y) % 7 - 3
            grain = noise + (5 if f0 > 200 and y % 2 else 0)
            if glow:
                grain += 8 if y % 8 in (3, 4) else -4
            images[""][y].append([max(0, min(255, c + grain)) for c in bytes.fromhex(rgb)] + [255])
            images["_s"][y].append([gloss + noise, f0, 0, glow])
            images["_n"][y].append([128 + noise, 128 - noise, 255, 250 + noise])
    for suffix, pixels in images.items():
        png("palette" + suffix + ".png", pixels)


# 5x7 stencils. Separate strokes on zero, O, one and I avoid bay ambiguity.
STENCIL = {
    "0": "0e11131519110e", "1": "040c040404040e", "2": "0e11010204081f",
    "3": "1e01010e01011e", "4": "02060a121f0202", "5": "1f10101e01011e",
    "6": "0e10101e11110e", "7": "1f010204080808", "8": "0e11110e11110e",
    "9": "0e11110f01010e", "A": "0e11111f111111", "B": "1e11111e11111e",
    "C": "0f10101010100f", "D": "1e11111111111e", "E": "1f10101e10101f",
    "F": "1f10101e101010", "G": "0f10101711110f", "H": "1111111f111111",
    "I": "1f04040404041f", "J": "0702020202120c", "K": "11121418141211",
    "L": "1010101010101f", "M": "111b1515111111", "N": "11191915131311",
    "O": "0e11111111110e", "P": "1e11111e101010", "Q": "0e11111115120d",
    "R": "1e11111e141211", "S": "0f10100e01011e", "T": "1f040404040404",
    "U": "1111111111110e", "V": "11111111110a04", "W": "1111111515150a",
    "X": "11110a040a1111", "Y": "11110a04040404", "Z": "1f01020408101f",
}


class Fitting:
    def __init__(self, name):
        self.name = name
        self.points = []
        self.uv = []
        self.faces = []

    def quad(self, colour, *points):
        index = list(SWATCH).index(colour)
        ox, oy = 8 * (index % 4), 8 * (index // 4)
        first = len(self.points)
        for (x, y, z), (u, v) in zip(points, ((2, 6), (6, 6), (6, 2), (2, 2))):
            assert abs(x) <= .5 and abs(y) <= .5 and .002 <= z <= .15
            # Blender (X,Z,Y) becomes glTF (X,Y,-Z). AssimpLoader reflects Z
            # on import and draws indices in reverse, restoring our face frame.
            self.points.append((x, z, y))
            self.uv.append(((ox + u) / 32, 1 - (oy + v) / 32))
        self.faces.append((first, first + 3, first + 2, first + 1))

    def front(self, colour, x0, y0, x1, y1, z):
        self.quad(colour, (x0, y0, z), (x1, y0, z), (x1, y1, z), (x0, y1, z))

    def bar(self, colour, x0, y0, x1, y1, top, base=.003, side=None, back=False):
        assert x0 < x1 and y0 < y1 and base < top
        self.front(colour, x0, y0, x1, y1, top)
        p = [(x0, y0), (x1, y0), (x1, y1), (x0, y1)]
        for i in range(4):
            a, b = p[i], p[(i + 1) % 4]
            self.quad(side or colour, (*a, base), (*b, base), (*b, top), (*a, top))
        if back:
            self.quad(side or colour, *((*a, base) for a in reversed(p)))

    def stencil(self, letter, x, y, pitch, z, colour="white"):
        # Merge adjacent pixels into rectangular strips. Painted strokes need
        # only one outward-facing quad per strip, not six faces per pixel.
        pixels = {(i, j) for j, mask in enumerate(bytes.fromhex(STENCIL[letter]))
                  for i in range(5) if mask & (16 >> i)}
        while pixels:
            i, j = min(pixels, key=lambda pos: pos[::-1])
            w = h = 1
            while (i + w, j) in pixels:
                w += 1
            while all((i + k, j + h) in pixels for k in range(w)):
                h += 1
            pixels.difference_update((i + a, j + b) for a in range(w) for b in range(h))
            x0, y1 = x + (i - 2.5) * pitch, y + (3.5 - j) * pitch
            self.front(colour, x0, y1 - h * pitch, x0 + w * pitch, y1, z)

    def finish(self):
        mesh = bpy.data.meshes.new(self.name)
        mesh.from_pydata(self.points, [], self.faces)
        layer = mesh.uv_layers.new()
        for loop in mesh.loops:
            layer.data[loop.index].uv = self.uv[loop.vertex_index]
        obj = bpy.data.objects.new(self.name, mesh)
        bpy.context.collection.objects.link(obj)


def painted(colour):
    # A straight rail is used far more than any other part; omit its blind back.
    f = Fitting("edge_" + colour)
    f.bar(colour, -.485, .14, .485, .44, .037, side="iron")
    f.finish()

    f = Fitting("corner_" + colour)
    f.bar(colour, .14, -.485, .44, .44, .048, side="iron")
    f.bar(colour, -.485, .14, .14, .44, .048, side="iron")
    f.bar("foil", .205, .205, .375, .375, .077, .048, "steel")
    f.front("ash", .262, .262, .318, .318, .083)
    f.finish()

    f = Fitting("plate_" + colour)
    f.bar(colour, -.47, -.445, .47, .445, .029, side="iron")
    f.front("ash", -.47, -.445, -.417, .445, .035)
    f.front("white", -.47, .23, -.417, .35, .042)
    f.front("white", -.47, .045, -.417, .165, .042)
    f.finish()


def lamp(f, horizontal, x, y, light):
    def part(colour, u, v, du, dv, height, base):
        if horizontal:
            a, b, w, h = x + u, y + v, du / 2, dv / 2
        else:
            a, b, w, h = x + v, y + u, dv / 2, du / 2
        f.bar(colour, a - w, b - h, a + w, b + h, height, base)
    part("ash", 0, 0, .948, .31, .045, .003)
    part(light, 0, 0, .76, .165, .087, .045)
    for sign in (-1, 1):
        part("rim", sign * .423, 0, .083, .239, .101, .045)


def hardware():
    # Window frame ends meet after quarter turns without overlapping.
    f = Fitting("window")
    f.bar("inlet", -.488, .383, .383, .488, .062)
    f.front("rim", -.488, .425, .383, .474, .07)
    f.finish()
    f = Fitting("clamp")
    f.bar("rim", -.154, .095, .154, .485, .078, .038, "steel")
    f.bar("iron", -.089, .205, .089, .375, .099, .078)
    f.front("silver", -.05, .257, .05, .323, .105)
    f.finish()

    for name, colour in (("guide", "lamp"), ("caution", "orange")):
        f = Fitting(name)
        lamp(f, True, 0, .29, colour)
        f.finish()

    f = Fitting("vent")
    f.bar("ash", -.461, -.37, .461, .37, .036)
    for i in range(-2, 3):
        y = .132 * i
        f.bar("silver", -.401, y - .036, .401, y + .036, .099, .036, "steel")
    f.finish()
    f = Fitting("handle")
    for x in (-.315, .315):
        f.bar("iron", x - .073, -.098, x + .073, .098, .088)
    f.bar("grip", -.373, -.051, .373, .051, .146, .088, back=True)
    f.finish()


def ports():
    # Each mesh fits an adjacent casing tile. Leave the hatch aperture clear.
    f = Fitting("port_corner")
    f.bar("blue", -.393, -.396, -.053, .36, .054, side="ash")
    f.bar("blue", -.053, -.396, .233, -.052, .054, side="ash")
    f.bar("beacon", -.317, -.307, -.139, -.129, .093, .054, "iron")
    for i in range(3):
        x = .095 + i * .127
        f.bar("orange", x - .037, .10, x + .037, .38, .047)
    f.finish()

    f = Fitting("port_side")
    lamp(f, False, -.29, 0, "lamp")
    for y in (-.306, .306):
        f.bar("iron", .072, y - .068, .242, y + .068, .093)
    f.bar("grip", .108, -.35, .206, .35, .147, .093, back=True)
    f.finish()

    f = Fitting("port_top")
    lamp(f, True, 0, -.29, "lamp")
    f.bar("rim", -.449, -.092, .449, .43, .024, side="steel")
    for x, letter in ((-.174, "P"), (.174, "1")):
        f.stencil(letter, x, .169, .063, .037, "ash")
    f.finish()

    f = Fitting("port_bottom")
    lamp(f, True, 0, .29, "lamp")
    f.bar("ash", -.448, -.39, .448, -.025, .042)
    for x in (-.367, -.077, .213):
        f.front("orange", x, -.39, x + .145, -.025, .052)
    f.finish()


def pack_glb():
    # Read the Blender meshes directly. Native glTF export embeds images in
    # GLBs, which would hide the sibling LabPBR maps from AssimpLoader.
    meshes, nodes, accessors, views = [], [], [], []
    data = bytearray()

    def accessor(values, dim, index=False):
        data.extend(b"\0" * (-len(data) % 4))
        raw = struct.pack("<" + str(len(values)) + ("H" if index else "f"), *values)
        view = {"buffer": 0, "byteLength": len(raw), "byteOffset": len(data),
                "target": 34963 if index else 34962}
        acc = {"bufferView": len(views), "componentType": 5123 if index else 5126,
               "count": len(values) // dim, "type": "SCALAR" if index else "VEC" + str(dim)}
        if dim == 3:
            acc["min"] = [min(values[i::dim]) for i in range(dim)]
            acc["max"] = [max(values[i::dim]) for i in range(dim)]
        views.append(view)
        accessors.append(acc)
        data.extend(raw)
        return len(accessors) - 1

    def yup(v):
        return v.x, v.z, -v.y

    for mesh in sorted(bpy.data.meshes, key=lambda item: item.name):
        # Keep UV seams and hard normals. One index per loop is sufficient
        # because each rectangular face owns its four vertices.
        uv, positions, normals = [], [], []
        for face in mesh.polygons:
            for i in face.loop_indices:
                vertex = mesh.vertices[mesh.loops[i].vertex_index]
                positions.extend(yup(vertex.co))
                normals.extend(yup(face.normal))
                u, v = mesh.uv_layers.active.data[i].uv
                uv.extend((u, 1 - v))
        indices = [i for tri in mesh.loop_triangles for i in tri.loops]
        attributes = {"POSITION": accessor(positions, 3), "NORMAL": accessor(normals, 3),
                      "TEXCOORD_0": accessor(uv, 2)}
        primitive = {"attributes": attributes, "indices": accessor(indices, 1, True), "material": 0}
        nodes.append({"name": mesh.name, "mesh": len(meshes)})
        meshes.append({"name": mesh.name, "primitives": [primitive]})
    scene = {
        "asset": {"version": "2.0", "generator": "Immersive Astra / Blender station fittings"},
        "scene": 0, "scenes": [{"nodes": list(range(len(nodes)))}],
        "nodes": nodes, "meshes": meshes, "accessors": accessors, "bufferViews": views,
        "buffers": [{"byteLength": len(data)}],
        "images": [{"uri": "palette.png"}], "textures": [{"source": 0}],
        "materials": [{"name": "station_enamel", "pbrMetallicRoughness": {
            "baseColorTexture": {"index": 0}, "metallicFactor": .15, "roughnessFactor": .55,
        }}],
    }
    meta = json.dumps(scene, separators=(",", ":")).encode("utf8")
    meta += b" " * (-len(meta) % 4)
    data.extend(b"\0" * (-len(data) % 4))
    with (OUT / "fittings.glb").open("wb") as stream:
        stream.write(struct.pack("<4sII", b"glTF", 2, 28 + len(meta) + len(data)))
        stream.write(struct.pack("<I4s", len(meta), b"JSON"))
        stream.write(meta)
        stream.write(struct.pack("<I4s", len(data), b"BIN\0"))
        stream.write(data)
    print(f"Station fittings: {len(meshes)} meshes, {sum(len(m.loop_triangles) for m in bpy.data.meshes)} triangles.")


def main():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    OUT.mkdir(parents=True, exist_ok=True)
    palette()
    for colour in ("teal", "blue", "orange", "gold"):
        painted(colour)
    for letter in STENCIL:
        f = Fitting("glyph_" + letter)
        f.stencil(letter, 0, 0, .099, .044)
        f.finish()
    hardware()
    ports()
    pack_glb()


if __name__ == "__main__":
    main()
