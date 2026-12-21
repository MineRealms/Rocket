def preview_surfaces():
    from pathlib import Path
    from tempfile import TemporaryDirectory
    from functools import cache

    roles = ("baseColor", "emissive", "ORM", "normal")
    images = {}
    with TemporaryDirectory(prefix="astra_pbr_") as tmp:
        for role, png in zip(roles, surface_maps(PAL), strict=True):
            path = Path(tmp) / f"Astra_{role}.png"
            path.write_bytes(png)
            img = bpy.data.images.load(str(path), check_existing=False)
            img.colorspace_settings.name = "sRGB" if role in roles[:2] else "Non-Color"
            img.filepath_raw = f"//textures/{path.name}"
            img.pack(data=png, data_len=len(png))
            images[role] = img

    @cache
    def pbr(source):
        mat = source.copy()
        mat.name = f"{source.name}_PBR"
        tree = mat.node_tree
        nodes, link = tree.nodes, tree.links.new
        bs = next(n for n in nodes if n.bl_idname == "ShaderNodeBsdfPrincipled")
        out = next(n for n in nodes if n.bl_idname == "ShaderNodeOutputMaterial")
        bs.location, out.location = (100, 320), (480, 320)

        def node(kind, x, y):
            n = nodes.new("ShaderNode" + kind)
            n.location = (x, y)
            return n

        tex = {}
        for role, y in zip(("baseColor", "ORM", "normal", "emissive"), (650, 260, -130, -520)):
            t = node("TexImage", -920, y)
            t.image, t.label = images[role], role
            t.interpolation, t.extension = "Closest", "EXTEND"
            tex[role] = t.outputs["Color"]

        orm = node("SeparateColor", -570, 260)
        orm.mode = "RGB"
        link(tex["ORM"], orm.inputs[0])
        ao = node("MixRGB", -260, 520)
        ao.blend_type, ao.label = "MULTIPLY", "Base Color × AO"
        ao.inputs[0].default_value = 0.35
        link(tex["baseColor"], ao.inputs[1])
        link(orm.outputs[0], ao.inputs[2])
        link(ao.outputs[0], bs.inputs["Base Color"])
        link(orm.outputs[1], bs.inputs["Roughness"])
        link(orm.outputs[2], bs.inputs["Metallic"])
        normal = node("NormalMap", -260, -130)
        normal.space = "TANGENT"
        link(tex["normal"], normal.inputs["Color"])
        link(normal.outputs["Normal"], bs.inputs["Normal"])
        link(tex["emissive"], bs.inputs["Emission Color"])
        bs.inputs["Emission Strength"].default_value = 3.6
        return mat

    indices = {_mats[name]: i for i, name in enumerate(PAL) if name in _mats}
    for obj in scene.objects:
        if obj.type != "MESH" or len(obj.data.uv_layers):
            continue
        slots = {i: s.material for i, s in enumerate(obj.material_slots) if s.material in indices}
        if not slots:
            continue
        if obj.data.users > 1:
            obj.data = obj.data.copy()
        mesh = obj.data
        points = [tuple(v.co) for v in mesh.vertices]
        uv = mesh.uv_layers.new(name="Astra_PBR", do_init=False).uv
        for poly in mesh.polygons:
            src = slots.get(poly.material_index)
            if src is None:
                continue
            project = face_uv(points, tuple(poly.vertices), tuple(poly.normal), indices[src], blender=True)
            for li in poly.loop_indices:
                u, v = project(points[mesh.loops[li].vertex_index])
                uv[li].vector = (u, 1.0 - v)
        for i, src in slots.items():
            obj.material_slots[i].material = pbr(src)
        mesh.update()
