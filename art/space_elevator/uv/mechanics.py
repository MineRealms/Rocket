"""X-60 UV lift: machinery for the two north bays, traction lines and sample cars.

Run build() inside Blender. Coordinates here are Blender XYZ (east, south, up),
in metres. Each named assembly is a separate, locally pivoted mesh.
"""

from math import cos, pi, sin, tau

import bpy
from mathutils import Vector


def _paints():
    # Linear working colours. These are solid engineering finishes, without maps.
    finishes = {
        "iron": ((.092, .115, .135), .66, .45),
        "rib": ((.195, .227, .246), .67, .39),
        "steel": ((.405, .455, .478), .77, .29),
        "nickel": ((.60, .62, .60), .72, .25),
        "rope": ((.20, .175, .155), .73, .39),
        "black": ((.023, .032, .041), .32, .53),
        "copper": ((.415, .169, .066), .68, .39),
        "ochre": ((.83, .422, .043), .32, .43),
        "enamel": ((.54, .57, .55), .29, .39),
        "glass": ((.034, .115, .155), .48, .17),
        "lamp": ((.52, .83, .93), .15, .26),
    }
    paints = {}
    for key, (rgb, metallic, roughness) in finishes.items():
        name = "UV / Machinery / " + key
        mat = bpy.data.materials.get(name) or bpy.data.materials.new(name)
        mat.diffuse_color = (*rgb, 1)
        mat.use_nodes = True
        shader = next(n for n in mat.node_tree.nodes if n.type == 'BSDF_PRINCIPLED')
        shader.inputs['Base Color'].default_value = (*rgb, 1)
        shader.inputs['Metallic'].default_value = metallic
        shader.inputs['Roughness'].default_value = roughness
        if key == "lamp":
            shader.inputs['Emission Color'].default_value = (*rgb, 1)
            shader.inputs['Emission Strength'].default_value = 2.6
        paints[key] = mat
    return paints


def _group(parent, label):
    group = bpy.data.collections.new(label)
    parent.children.link(group)
    return group


class _Part:
    """Batch the components sharing a pivot; avoid a Blender object per bolt."""

    def __init__(self, group, label, paints, at, bevel=.023):
        self.group, self.label, self.paints = group, label, paints
        self.at, self.bevel = at, bevel
        self.vertices, self.faces, self.materials, self.smooth = [], [], [], []

    def face(self, indices, paint, smooth=False):
        self.faces.append(indices)
        self.materials.append(paint)
        self.smooth.append(smooth)

    def box(self, p, dims, paint, angle=0):
        # Rotation in the north elevation (about the axle).
        x, y, z = p
        a, b, c = (v / 2 for v in dims)
        k = len(self.vertices)
        for h in (-c, c):
            for u, v in ((-a, -b), (a, -b), (a, b), (-a, b)):
                self.vertices.append((x + u*cos(angle) - h*sin(angle), y + v,
                                      z + h*cos(angle) + u*sin(angle)))
        for face in ((3, 2, 1, 0), (4, 5, 6, 7), (0, 1, 5, 4),
                     (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7)):
            self.face(tuple(k+i for i in face), paint)

    def pipe(self, points, r, paint, n=12):
        """Solid sweep with parallel transported frames, also used for bolts."""
        path = [Vector(p) for p in points]
        tangents = [(b-a).normalized() for a, b in zip(path, path[1:])]
        u = tangents[0].orthogonal().normalized()
        first = len(self.vertices)
        for j, p in enumerate(path):
            t = (tangents[max(0, j-1)] + tangents[min(j, len(tangents)-1)]).normalized()
            v = t.cross(u).normalized()
            u = v.cross(t)
            k = len(self.vertices)
            for i in range(n):
                a = tau*i/n
                self.vertices.append(tuple(p + u*(r*cos(a)) + v*(r*sin(a))))
            if j:
                for i in range(n):
                    a, b = k+i, k+(i+1) % n
                    self.face((a-n, b-n, b, a), paint, n > 8)
        self.face(tuple(reversed(range(first, first+n))), paint)
        self.face(tuple(range(k, k+n)), paint)

    def disk(self, y, r, depth, paint, x=0, z=0, n=64):
        self.pipe([(x, y-depth/2, z), (x, y+depth/2, z)], r, paint, n)

    def ring(self, y, inner, outer, depth, paint, n=64):
        k = len(self.vertices)
        for r, d in ((inner, -1), (outer, -1), (outer, 1), (inner, 1)):
            for i in range(n):
                a = tau*i/n
                self.vertices.append((r*cos(a), y+d*depth/2, r*sin(a)))
        for j in range(4):
            a, b = k+j*n, k+(j+1) % 4*n
            for i in range(n):
                q = (i+1) % n
                self.face((a+i, b+i, b+q, a+q), paint, j % 2 == 1)

    def finish(self):
        mesh = bpy.data.meshes.new(self.label)
        mesh.from_pydata(self.vertices, [], self.faces)
        slots = {}
        for key in dict.fromkeys(self.materials):
            slots[key] = len(slots)
            mesh.materials.append(self.paints[key])
        for poly, key, smooth in zip(mesh.polygons, self.materials, self.smooth):
            poly.material_index, poly.use_smooth = slots[key], smooth
        mesh.update()
        obj = bpy.data.objects.new(self.label, mesh)
        obj.location = self.at
        self.group.objects.link(obj)
        if self.bevel:
            bevel = obj.modifiers.new("Edge breaks", 'BEVEL')
            bevel.width, bevel.segments, bevel.angle_limit = self.bevel, 2, .57
            bevel.harden_normals = True
        return obj


def _rotor(group, name, paints, pivot, side):
    rotor = _Part(group, name + " / Drum and cast web", paints, pivot)
    rotor.disk(.23, 1.60, 3.18, "iron")
    rotor.disk(1.91, 2.22, .21, "rib")
    rotor.ring(1.88, 2.10, 2.28, .31, "steel")
    rotor.disk(-1.39, 2.19, .24, "iron")
    rotor.ring(-1.43, 2.11, 2.28, .36, "steel")
    rotor.ring(-1.59, 1.74, 2.15, .17, "nickel")
    rotor.ring(-1.69, 1.74, 1.82, .07, "copper")
    rotor.ring(-1.56, 1.53, 1.76, .18, "rib")
    rotor.disk(-1.68, .96, .37, "rib")
    rotor.ring(-1.88, .74, .96, .09, "steel")
    rotor.disk(-1.99, .61, .58, "nickel")
    for i in range(12):
        a = tau*i/12 + pi/12
        u, v = cos(a), sin(a)
        rotor.box((1.265*u, -1.627, 1.265*v), (.76, .22, .21), "rib", a)
        rotor.disk(-1.702, .072, .12, "nickel", 1.637*u, 1.637*v, 6)
        for offset in (0, .13):
            b = a + offset
            rotor.disk(-1.683, .045, .018, "black", 2.055*cos(b), 2.055*sin(b), 12)
    rotor.finish()

    # Fourteen consecutive turns. Both tails rise tangentially into ceiling glands.
    lines = _Part(group, name + " / Reeved rope", paints, pivot, bevel=0)
    points = []
    for j in range(14*56 + 1):
        a = tau*j/56
        points.append((side*1.721*cos(a), -1.184 + j*.206/56, 1.721*sin(a)))
    points.append((side*1.721, points[-1][1], 5))
    lines.pipe(points, .101, "rope", 10)
    lines.finish()


def _bearing(group, name, paints, pivot, side):
    bed = _Part(group, name + " / Bearings and saddle", paints, pivot)
    # Tail housing keys to the wall, and the nose rests on a forked pedestal.
    bed.box((0, 2.83, .01), (3.7, .34, 4.95), "iron")
    bed.disk(2.43, 1.48, .85, "rib")
    bed.disk(2.14, 1.18, .45, "black")
    bed.box((0, .01, -4.81), (4.73, 5.56, .38), "iron")
    for y in (2.44, -2.37):
        bed.box((0, y, -4.48), (3.91, .82, .30), "steel")
        for s in (-1, 1):
            bed.box((s*.97, y, -2.41), (.53, .66, 4.14), "rib", s*.247)
            bed.box((s*.97, y-.327, -2.41), (.13, .092, 4.12), "steel", s*.247)
            bed.pipe([(s*1.79, y, -4.37), (s*1.79, y, -4.19)], .132, "nickel", 6)
        bed.box((0, y, -3.37), (2.36, .49, .32), "iron")
    bed.disk(-2.36, .822, .65, "iron")
    bed.box((0, -2.36, -.064), (2.06, .63, .25), "steel")
    bed.ring(-2.726, .536, .808, .137, "steel")
    bed.disk(-2.76, .522, .19, "black")
    bed.disk(-2.858, .43, .13, "rib", n=12)
    bed.disk(-2.94, .27, .085, "nickel", n=12)
    for i in range(8):
        a = tau*i/8 + pi/8
        bed.disk(-2.812, .072, .091, "black", .663*cos(a), .663*sin(a), 6)
    for x in (-.92, .92):
        bed.pipe([(x, -2.36, -.24), (x, -2.36, .23)], .088, "nickel", 6)
    bed.box((0, -2.68, -3.37), (1.96, .14, .29), "ochre")
    for u in range(-2, 3):
        bed.box((u*.377, -2.756, -3.37), (.184, .023, .29), "black", -.47)
    bed.pipe([(side*1.721, 1.70, 4.53), (side*1.721, 1.70, 5)], .281, "steel")
    bed.pipe([(side*1.721, 1.70, 4.81), (side*1.721, 1.70, 5)], .413, "iron")
    bed.finish()


def _brakes(group, name, paints, at):
    part = _Part(group, name + " / Hydraulic brakes", paints, at)
    part.box((0, .15, 4.71), (10.44, 4.83, .58), "iron")
    part.box((0, -2.18, 4.69), (10.3, .22, .26), "steel")
    part.box((0, -1.44, 3.68), (1.88, 1.55, 1.71), "rib")
    part.box((0, -2.28, 3.64), (1.58, .18, 1.31), "black")
    for i in range(6):
        part.box((0, -2.38, 3.18+i*.178), (1.32, .14, .072), "steel")
    for s in (-1, 1):
        x = s*2.51
        part.box((x, -1.14, 3.49), (1.12, 1.01, 2.08), "rib")
        part.box((x, -1.42, 2.54), (1.61, 1.14, .49), "steel")
        for d in (-1.92, -.932):
            part.box((x, d, 2.127), (1.38, .40, .82), "iron")
        part.box((x, -2.115, 2.19), (1.47, .16, .523), "ochre")
        for u in (-.43, .43):
            part.disk(-2.222, .171, .126, "steel", x+u, 2.19, 12)
            part.disk(-2.314, .092, .084, "black", x+u, 2.19, 6)
        part.box((s*4.36, -1.45, 3.91), (1.16, 1.32, 1.22), "iron")
        part.box((s*4.36, -2.17, 3.91), (.93, .20, .96), "rib")
        for u in (-.237, .237):
            part.disk(-2.32, .153, .21, "copper", s*4.36+u, 3.91, 8)
            part.disk(-2.459, .096, .127, "nickel", s*4.36+u, 3.91, 6)
        # Pressure and return, with bent tubing and compression fittings.
        for i, (end, h) in enumerate(((2.33, 3.89), (2.71, 3.49))):
            line = [(s*.80, -1.94, h), (s*(end-.28), -1.94, h)]
            for j in range(1, 7):
                a = j*pi/12
                line.append((s*(end-.28+.28*sin(a)), -1.94, h-.28+.28*cos(a)))
            line.append((s*end, -1.94, 2.39))
            part.pipe(line, .095, "copper" if i == 0 else "steel")
            part.pipe([(s*.94, -1.94, h), (s*1.18, -1.94, h)], .157, "nickel", 8)
            part.pipe([(s*end, -1.94, 2.46), (s*end, -1.94, 2.73)], .141, "rib", 8)
            part.pipe([(s*2.97, -1.39, h), (s*3.86, -1.39, h)], .127, "steel")
    part.finish()


def _traction(parent, paints):
    group = _group(parent, "UV / Traction lines")
    for x in (-9, -3, 3, 9):
        part = _Part(group, "UV / Track %s" % x, paints, (x, 0, 9), bevel=0)
        for side in (-1, 1):
            for u in (-1.14, 1.14):
                z = side*.86
                part.pipe([(u, z, 0), (u, z, 73)], .162, "iron", 16)
                for a in (0, pi*2/3, pi*4/3):
                    p, q = u+.138*cos(a), z+.138*sin(a)
                    part.pipe([(p, q, 0), (p, q, 73)], .049, "steel", 8)
                for h, r, height, paint in ((0, .393, .26, "rib"), (.26, .272, .42, "steel"),
                                            (.68, .23, .19, "ochre")):
                    part.pipe([(u, z, h), (u, z, h+height)], r, paint)
        part.finish()


def _pod(parent, paints, x, side, label):
    group = _group(parent, label)
    passenger = side < 0
    body = _Part(group, label + " / Shell", paints, (x, 4*side, 9), .041)
    body.box((0, 0, 2.24), (4.58, 4.46, 4.14), "iron")
    for h in (.19, 4.31):
        body.box((0, 0, h), (4.97, 4.92, .38), "rib")
        body.box((0, 2.466*side, h), (3.94, .063, .13), "ochre")
    for s in (-1, 1):
        for d in (-1, 1):
            body.box((s*2.24, d*2.21, 2.26), (.49, .48, 3.92), "steel")
        if passenger:
            for h, height, key in ((1.08, 1.32, "enamel"), (2.63, 1.48, "glass"),
                                   (3.81, .52, "enamel")):
                body.box((s*2.321, 0, h), (.153, 3.91, height), key)
            body.box((s*2.41, 0, 2.61), (.093, .17, 1.72), "rib")
            body.box((s*1.636, side*2.31, 2.24), (.752, .24, 3.51), "enamel")
            body.box((s*1.636, side*2.434, 2.56), (.524, .075, 1.27), "glass")
        else:
            for i in range(-4, 5):
                body.box((s*2.354, i*.413, 2.27), (.215, .20, 3.48), "rib")
        for h in (1.14, 3.62):
            body.box((s*1.14, -side*2.67, h), (.46, 1.19, .41), "rib")
            body.pipe([(s*1.14, -side*3.14, h-.36), (s*1.14, -side*3.14, h+.36)],
                      .301, "steel", 12)
    body.box((0, 2.333*side, 3.98), (2.11, .23, .145), "lamp")
    body.finish()
    width = 1.13 if passenger else 1.92
    for s in (-1, 1):
        door = _Part(group, label + " / Door %s" % s, paints,
                     (x + s*(width/2+.038), 6.319*side, 9), .025)
        door.box((0, 0, 2.105), (width, .166, 3.42), "steel" if passenger else "rib")
        if passenger:
            door.box((0, side*.089, 2.564), (.808, .069, 1.33), "glass")
        else:
            for h in (.78, 1.96, 3.16):
                door.box((0, side*.095, h), (1.82, .102, .144), "iron")
            door.pipe([(s*.48, side*.122, .52), (s*.48, side*.122, 3.66)], .056, "nickel")
        door.box((-s*(width/2-.105), side*.096, 1.23), (.095, .075, .78), "ochre")
        door.finish()


def build():
    """Add the north winches, eight tracks and two docked cars to the scene."""
    paints = _paints()
    root = _group(bpy.context.scene.collection, "X-60 UV / Mechanical equipment")
    for x in (-18, 18):
        name = "UV / North winch " + ("W" if x < 0 else "E")
        group = _group(root, name)
        for s in (-1, 1):
            pivot = (x+s*2.51, -23.5, 10)
            label = name + (" / L" if s < 0 else " / R")
            _rotor(group, label, paints, pivot, s)
            _bearing(group, label, paints, pivot, s)
        _brakes(group, name, paints, (x, -23.5, 10))
    _traction(root, paints)
    _pod(root, paints, -3, -1, "UV / 03 Passenger")
    _pod(root, paints, 3, 1, "UV / 06 Cargo")
    return root
