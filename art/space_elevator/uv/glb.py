def face_uv(points, face, normal, index, *, blender=False):
    from math import sqrt

    def sub(a, b):
        return (a[0] - b[0], a[1] - b[1], a[2] - b[2])

    def dot(a, b):
        return a[0]*b[0] + a[1]*b[1] + a[2]*b[2]

    def cross(a, b):
        return (
            a[1]*b[2] - a[2]*b[1],
            a[2]*b[0] - a[0]*b[2],
            a[0]*b[1] - a[1]*b[0],
        )

    def unit(a):
        length = sqrt(dot(a, a))
        if length < 1e-15:
            return (0.0, 0.0, 0.0)
        return (a[0]/length, a[1]/length, a[2]/length)

    if not 0 <= index < 15:
        raise ValueError("Invalid atlas tile index")

    verts = [points[i] for i in face]
    n = unit(normal)
    metal = index in (0, 1, 2, 9)

    up = (0.0, 0.0, 1.0) if blender else (0.0, 1.0, 0.0)
    depth = (0.0, 1.0, 0.0) if blender else (0.0, 0.0, -1.0)

    cx = (index % 4) * 128.0 + 64.0
    cy = (index // 4) * 128.0 + 64.0
    usable = 128.0 - 2.0 * 4.5

    if len(verts) < 3 or dot(n, n) < 1e-15:
        return lambda p: (cx / 512.0, cy / 512.0)

    if metal:
        ref = depth if abs(dot(n, up)) >= 0.999 else up
        u_axis = unit(cross(ref, n))
        v_axis = unit(cross(n, u_axis))
    else:
        edges = [
            sub(verts[(i + 1) % len(verts)], verts[i])
            for i in range(len(verts))
        ]
        u_axis = unit(max(edges, key=lambda e: dot(e, e)))
        v_axis = unit(cross(n, u_axis))

    projected = [(dot(p, u_axis), dot(p, v_axis)) for p in verts]

    u0 = min(q[0] for q in projected)
    u1 = max(q[0] for q in projected)
    v0 = min(q[1] for q in projected)
    v1 = max(q[1] for q in projected)

    face_du = u1 - u0
    face_dv = v1 - v0

    if metal and len(projected) == 3:
        for i in range(3):
            a = projected[i]
            b = projected[(i + 1) % 3]
            c = projected[(i + 2) % 3]

            bx, by = b[0] - a[0], b[1] - a[1]
            dx, dy = c[0] - a[0], c[1] - a[1]
            lengths = sqrt((bx*bx + by*by) * (dx*dx + dy*dy))

            if lengths > 1e-24 and abs(bx*dx + by*dy) <= 1e-5 * lengths:
                fourth_u = b[0] + c[0] - a[0]
                fourth_v = b[1] + c[1] - a[1]

                ru0, ru1 = min(u0, fourth_u), max(u1, fourth_u)
                rv0, rv1 = min(v0, fourth_v), max(v1, fourth_v)

                if usable * face_du >= 60.0 * (ru1 - ru0):
                    u0, u1 = ru0, ru1
                if usable * face_dv >= 60.0 * (rv1 - rv0):
                    v0, v1 = rv0, rv1
                break

    du = u1 - u0
    dv = v1 - v0
    mid_u = (u0 + u1) * 0.5
    mid_v = (v0 + v1) * 0.5
    common_scale = usable / max(du, dv, 1e-15)

    def axis_scale(span, face_span, minimum):
        if span <= 1e-15 or face_span <= 1e-15:
            return 0.0
        return min(usable / span, max(common_scale, minimum / face_span))

    su = axis_scale(du, face_du, 60.0 if metal else 0.0)
    sv = axis_scale(dv, face_dv, 60.0 if metal else 16.0)

    half = usable * 0.5

    def f(p):
        x = (dot(p, u_axis) - mid_u) * su
        y = (dot(p, v_axis) - mid_v) * sv
        return (
            (cx + max(-half, min(half, x))) / 512.0,
            (cy + max(-half, min(half, y))) / 512.0,
        )

    return f


def write_glb(path, solids, PAL):
    import math, struct, json

    pack = struct.pack
    keys = list(PAL)
    peak = max([1.] + [float(p[3]) for p in PAL.values()])

    vertices = bytearray()
    indices = bytearray()
    lookup = {}
    lo = [math.inf] * 3
    hi = [-math.inf] * 3

    def vertex(p, normal, tex):
        key = pack("<8f", *p, *normal, *tex)
        idx = lookup.get(key)
        if idx is None:
            idx = len(lookup)
            lookup[key] = idx
            vertices.extend(key)
            for k in range(3):
                lo[k] = min(lo[k], p[k])
                hi[k] = max(hi[k], p[k])
        return idx

    for verts, faces, m in solids:
        points = [struct.unpack("<3f", pack("<3f", x, z, -y))
                  for x, y, z in verts]
        index = keys.index(m)
        for face in faces:
            if len(face) < 3:
                continue
            a = points[face[0]]
            triangles = []
            best = 0.
            for i in range(1, len(face) - 1):
                b, c = points[face[i]], points[face[i + 1]]
                x, y, z = (b[k] - a[k] for k in range(3))
                u, v, w = (c[k] - a[k] for k in range(3))
                cross = (y*w - z*v, z*u - x*w, x*v - y*u)
                length = math.hypot(*cross)
                if length <= 1e-14 or not math.isfinite(length):
                    continue
                triangles.append((a, b, c))
                if length > best:
                    best = length
                    normal = tuple(q / length for q in cross)
            if not triangles:
                continue
            tex = face_uv(points, face, normal, index)
            for tri in triangles:
                indices.extend(pack("<3H", *(vertex(p, normal, tex(p)) for p in tri)))

    data = bytearray()
    views = []

    def view(blob, **kwargs):
        views.append(dict(buffer=0, byteOffset=len(data),
                          byteLength=len(blob), **kwargs))
        data.extend(blob)
        data.extend(b"\0" * (-len(data) % 4))
        return len(views) - 1

    doc = dict(asset={"version": "2.0"}, scene=0, scenes=[{}])
    count = len(lookup)
    if count:
        assert count < 65536, (path, count)
        accessors = []
        for offset, kind, length in [(0,'VEC3',12),(12,'VEC3',12),(24,'VEC2',8)]:
            stream=b''.join(vertices[i:i+length] for i in range(offset,len(vertices),32))
            accessors.append(dict(bufferView=view(stream,target=34962),componentType=5126,count=count,type=kind))
        accessors[0].update(min=lo, max=hi)
        accessors.append(dict(bufferView=view(indices,target=34963), componentType=5123,count=len(indices)//2,type="SCALAR"))
        directory=path.parent.parent.parent/path.parent.name
        directory=directory/'palette'
        directory.mkdir(exist_ok=True,parents=True)
        base_png, emissive_png, orm_png, normal_png = surface_maps(PAL)
        (directory / 'uv_railport.png').write_bytes(base_png)

        images = [
            dict(name=name, bufferView=view(blob), mimeType='image/png')
            for name, blob in (
                ('BaseColor', base_png),
                ('Emissive', emissive_png),
                ('ORM', orm_png),
                ('Normal', normal_png),
            )
        ]

        mat = dict(
            name='uv_railport',
            pbrMetallicRoughness=dict(
                baseColorTexture=dict(index=0),
                baseColorFactor=[1.0, 1.0, 1.0, 1.0],
                metallicRoughnessTexture=dict(index=2),
                metallicFactor=1.0,
                roughnessFactor=1.0,
            ),
            emissiveTexture=dict(index=1),
            emissiveFactor=[1.0, 1.0, 1.0],
            occlusionTexture=dict(index=2, strength=1.0),
            normalTexture=dict(index=3, scale=1.0),
        )
        if peak > 1:
            ext = "KHR_materials_emissive_strength"
            doc["extensionsUsed"] = [ext]
            mat["extensions"] = {ext: {"emissiveStrength": peak}}
        primitive = dict(attributes=dict(POSITION=0, NORMAL=1, TEXCOORD_0=2),
                         indices=3, material=0, mode=4)
        doc.update(
            scenes=[dict(nodes=[0])], nodes=[dict(mesh=0)],
            meshes=[dict(primitives=[primitive])], materials=[mat],
            samplers=[dict(magFilter=9728, minFilter=9728,
                           wrapS=33071, wrapT=33071)],
            textures=[dict(source=i, sampler=0) for i in range(4)],
            images=images, accessors=accessors, bufferViews=views,
            buffers=[dict(byteLength=len(data))])

    js = json.dumps(doc, separators=(",", ":"), allow_nan=False).encode("utf8")
    js += b" " * (-len(js) % 4)
    total = 20 + len(js) + (8 + len(data) if data else 0)
    with path.open("wb") as f:
        f.write(pack("<4sIII4s", b"glTF", 2, total, len(js), b"JSON"))
        f.write(js)
        if data:
            f.write(pack("<I4s", len(data), b"BIN\0"))
            f.write(data)
    return len(indices) // 6
