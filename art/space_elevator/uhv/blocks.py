def _build_gt_blocks():
    import json
    from array import array

    group = 'GT Machine Block Grid'
    col = g(group)
    if not isinstance(col, bpy.types.Collection):
        col = bpy.data.collections.get(group)
    if col is None:
        col = bpy.data.collections.new(group)
        scene.collection.children.link(col)

    colors = {
        'gt_steel': '687784',
        'gt_robust': '354555',
        'gt_deck': '53616D',
        'gt_drive': '475A69',
        'gt_frame': '86939B',
        'gt_power': '80533B',
        'gt_control': '425C68',
        'gt_zpm': '669AAB',
        'gt_zpm_top': '669AAB',
        'gt_zpm_bottom': '669AAB',
        'gt_uvh': 'A5B5CC',
        'gt_uvh_top': 'A5B5CC',
        'gt_uvh_bottom': 'A5B5CC',
        'gt_zb': '427E91',
        'gt_zb_top': '427E91',
        'gt_ub': '657CA8',
        'gt_ub_top': '657CA8',
        'gt_mk2': '788B9E',
        'gt_mk3': 'A2B1BF',
        'gt_coil': '517E8C',
        'gt_pall': 'A7A9B1',
        'gt_vent': '465968',
        'gt_cpu': '546B80',
        'gt_assembly': '687E8D',
        'gt_cold': 'A9CFDC',
    }
    for key, color in colors.items():
        if key not in _mats:
            mat = _mat(key, color, _tex=False)
            if key not in _mats:
                _mats[key] = mat
        mat = _mats[key]
        mat.use_nodes = True
        nt = mat.node_tree
        bs = next(n for n in nt.nodes if n.type == 'BSDF_PRINCIPLED')
        tex = next((n for n in nt.nodes if n.type == 'TEX_IMAGE'), None)
        if tex is None:
            tex = nt.nodes.new('ShaderNodeTexImage')
            tex.location = (bs.location.x - 340, bs.location.y + 80)
        path = HERE / 'textures' / (key + '.png')
        if tex.image is None or tex.image.filepath.split('/')[-1] != path.name:
            tex.image = bpy.data.images.load(str(path.resolve()), check_existing=True)
        tex.interpolation = 'Closest'
        tex.extension = 'REPEAT'
        tex.projection = 'FLAT'
        if not tex.image.packed_file:
            tex.image.pack()
        if not any(l.from_node == tex for l in bs.inputs['Base Color'].links):
            nt.links.new(tex.outputs['Color'], bs.inputs['Base Color'])

    blocks = {}
    put = blocks.setdefault
    mapping = {
        'steel': 'gt_steel',
        'reinforced': 'gt_robust',
        'deck': 'gt_deck',
        'drive': 'gt_drive',
        'frame': 'gt_frame',
        'power': 'gt_power',
        'control': 'gt_control',
    }
    src = HERE.parents[2] / 'forge/src/main/resources/data/immersiveastra/heavy_ground_structure.json'
    for part in json.loads(src.read_text(encoding='utf-8')):
        x0, z0, y0 = part['min']
        x1, z1, y1 = part['max']
        m = mapping[part['material']]
        for z in range(z0, z1):
            for y in range(y0, y1):
                for x in range(x0, x1):
                    put((x, y, z), m)

    for z in range(6):
        for y in range(-95, -84):
            for x in range(-6, 7):
                if not (abs(x) == 6 or y in (-95, -85) or z in (0, 5)):
                    continue
                if y == -95 and abs(x) <= 2 and 1 <= z <= 3:
                    continue
                power = abs(x) == 6 and y in (-93, -87) and z in (2, 3)
                put((x, y, z), 'gt_power' if power else 'gt_robust')
    blocks[0, -95, 1] = 'gt_control'

    for a, d in ((1, 0), (0, 1), (-1, 0), (0, -1)):
        def rot(u, v):
            return a*u + d*v, a*v - d*u

        for u0, u1, v0, v1 in (
            (-11, -5, 78, 88),
            (-77, 77, 68, 77),
            (-21, -13, 50, 67),
            (13, 21, 50, 67),
        ):
            for v in range(v0, v1 + 1):
                for u in range(u0, u1 + 1):
                    x, y = rot(u, v)
                    put((x, y, 31), 'gt_deck')

        x, y = rot(-8, 86)
        bx, by = rot(-8, 87)
        for z in range(33):
            blocks.pop((x, y, z), None)
            blocks[bx, by, z] = 'gt_robust'


    # Unified GT extension grid.
    cap_materials = {'gt_zpm': ('gt_zpm_bottom', 'gt_zpm_top'), 'gt_uvh': ('gt_uvh_bottom', 'gt_uvh_top'), 'gt_zb': ('gt_zb_top', 'gt_zb_top'), 'gt_ub': ('gt_ub_top', 'gt_ub_top')}
    auxiliary = {k for pair in cap_materials.values() for k in pair}
    grid_types = {k[3:]: k for k in colors if k not in auxiliary}
    added = dict.fromkeys(grid_types, 0)
    module_counts = {}
    initial_count = len(blocks)

    def G(i, u, v, z, m):
        if m not in grid_types:
            raise ValueError('Unknown GT grid material: %r' % (m,))
        if any(int(t) != t for t in (i, u, v, z)):
            raise ValueError('GT cells require integer coordinates: %r'
                             % ((i, u, v, z),))
        i, u, v, z = int(i) % 4, int(u), int(v), int(z)
        # Rotate the complete unit cell, retaining its minimum corner.
        if i == 0:
            x, y = u, v
        elif i == 1:
            x, y = v, -u-1
        elif i == 2:
            x, y = -u-1, -v-1
        else:
            x, y = -v-1, u
        pos = (x, y, z)
        if pos in blocks:
            return False
        put(pos, grid_types[m])
        added[m] += 1
        return True

    for filename in ('machine.py', 'interiors.py', 'hall.py',
                     'drive.py', 'ties.py', 'access.py'):
        script = HERE / filename
        before = len(blocks)
        source = script.read_text(encoding='utf-8-sig')
        env = dict(globals(), G=G)
        if filename in ('drive.py', 'ties.py', 'access.py'):
            env['tile'] = lambda x,y,z,m: G(0,x,y,z,m[3:])
        if filename == 'interiors.py':
            g('GT Interior Systems')
        elif filename == 'hall.py':
            g('GT Passenger and Cargo Halls')
        exec(compile(source, str(script), 'exec'), env)
        flush()
        module_counts[filename] = len(blocks) - before
        print('GT extension %s: +%d cells' % (
            filename, module_counts[filename]))

    new_count = len(blocks) - initial_count
    assert sum(added.values()) == new_count
    scene['gt_new_blocks'] = new_count
    scene['gt_new_by_type'] = json.dumps(added, sort_keys=True)
    scene['gt_new_by_module'] = json.dumps(module_counts, sort_keys=True)
    for name, count in added.items():
        scene['gt_new_' + name] = count
    print('GT extension: %d cells %s' % (
        new_count, json.dumps(added, sort_keys=True)))

    # Counterclockwise exterior winding; vertical UV always rises toward +Z.
    sides = (
        ((0,-1,0), ((0,0,0),(1,0,0),(1,0,1),(0,0,1))),
        ((1,0,0),  ((1,0,0),(1,1,0),(1,1,1),(1,0,1))),
        ((0,1,0),  ((1,1,0),(0,1,0),(0,1,1),(1,1,1))),
        ((-1,0,0), ((0,1,0),(0,0,0),(0,0,1),(0,1,1))),
        ((0,0,1),  ((0,0,1),(1,0,1),(1,1,1),(0,1,1))),
        ((0,0,-1), ((0,1,0),(1,1,0),(1,0,0),(0,0,0))),
    )
    batches = {m: ({}, []) for m in colors}
    for (x, y, z), m in blocks.items():
        caps = cap_materials.get(m)
        for (dx, dy, dz), corners in sides:
            if (x+dx, y+dy, z+dz) in blocks:
                continue
            face_mat = caps[dz > 0] if dz and caps else m
            ids, faces = batches[face_mat]
            index = ids.setdefault
            faces.append(tuple(
                index((x+i, y+j, z+k), len(ids))
                for i, j, k in corners
            ))

    scene['gt_unit_faces'] = sum(len(faces) for ids, faces in batches.values())
    uvs = greedy(batches)
    total = 0
    for m, (ids, faces) in batches.items():
        if not faces:
            continue
        n = len(faces)
        total += n
        mesh = bpy.data.meshes.new('GTGrid_' + m)
        mesh.from_pydata(list(ids), [], faces)
        mesh.materials.append(_mats[m])
        uv = mesh.uv_layers.new(name='UVMap', do_init=False)
        uv.uv.foreach_set('vector', uvs[m])
        mesh.update()
        obj = bpy.data.objects.new('GTGrid_' + m, mesh)
        col.objects.link(obj)
        obj['gt_grid'] = True
        obj['exposed_faces'] = n
        ids.clear()
        faces.clear()

    scene['gt_blocks'] = len(blocks)
    scene['gt_faces'] = total
    print('GT grid: %d blocks, %d exposed quads' % (len(blocks), total))

_build_gt_blocks()
del _build_gt_blocks
