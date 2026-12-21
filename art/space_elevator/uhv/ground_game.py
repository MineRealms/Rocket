from collections import defaultdict
from math import floor, hypot


def build_ground(manifest, collect, game_cells, clear_faces, write_glb,
                 xyz, write_cable_cells):
    equipment, ties = {}, {}
    sectors = defaultdict(list)
    cable = [[], [], []]
    collision = set()

    def rotate(i, x, y, cell=False):
        for _ in range(i % 4):
            x, y = y, -x - int(cell)
        return x, y

    def bounds(vs):
        axes = tuple(zip(*vs))
        return tuple(map(min, axes)), tuple(map(max, axes))

    def add(mesh):
        vs, fs, m = mesh
        if not vs or not fs:
            return
        lo, hi = bounds(vs)
        x, y, z = ((a + b) * .5 for a, b in zip(lo, hi))
        band = sum(z >= h for h in (32, 96, 164))
        sectors[band, x >= 0, y >= 0].append(mesh)

    def column(x, y, w, d, h, m, bevel=0, z=0,
               bottom=False, top=False):
        a, b = w / 2, d / 2
        r = min(float(bevel or 0), a * .49, b * .49)
        ring = ([(-a+r, -b), (a-r, -b), (a, -b+r), (a, b-r),
                 (a-r, b), (-a+r, b), (-a, b-r), (-a, -b+r)]
                if r else [(-a, -b), (a, -b), (a, b), (-a, b)])
        n = len(ring)
        vs = [(x+u, y+v, t) for t in (z, z+h) for u, v in ring]
        fs = [(j, (j+1) % n, (j+1) % n+n, j+n) for j in range(n)]
        if bottom:
            fs.append(tuple(reversed(range(n))))
        if top:
            fs.append(tuple(range(n, 2*n)))
        return vs, fs, m

    def G(i, u, v, z, m):
        x, y = rotate(i, int(u), int(v), True)
        equipment[x, int(z), y] = m

    def tile(x, y, z, m):
        x, y, z = int(x), int(y), int(z)
        if part == 'ties':
            ties[x, y, z] = 'copper' if m in (
                'gt_power', 'gt_copper', 'power', 'copper') else 'base'
        elif not (m == 'gt_control' and z == 32):
            equipment[x, z, y] = m[3:] if m.startswith('gt_') else m

    def setup(env):
        if part in ('machine', 'hall'):
            env['G'] = G
        if part in ('ties', 'access'):
            env['tile'] = tile
        if part == 'hall':
            old_s = env['s']

            def s(*args, **kw):
                def label(v):
                    return ('GATE' if isinstance(v, str) and
                            v.strip().upper() in ('DOCKED', 'IN FLIGHT')
                            else v)
                return old_s(*map(label, args),
                             **{k: label(v) for k, v in kw.items()})
            env['s'] = s

        if part == 'core':
            old_b, old_g = env['b'], env['g']
            group = ''

            def g(name, *args, **kw):
                nonlocal group
                group = name
                return old_g(name, *args, **kw)

            def b(x, y, z, w, d, h, m, *args, **kw):
                if (group == 'Core - Linear Synchronous Drives'
                        and abs(h-252) < .001 and abs(z-126) < .001):
                    r = args[0] if args else kw.get('bevel', 0)
                    add(column(x, y, w, d, 30, m, r, bottom=True))
                    cable[0].append(column(x, y, w, d, 32, m, r))
                    return
                return old_b(x, y, z, w, d, h, m, *args, **kw)

            env.update(g=g, b=b)
        return env

    for part in ('core', 'tower', 'plant', 'deck', 'ties',
                 'machine', 'hall', 'access'):
        for mesh in collect(part, setup):
            add(mesh)

    for x, y, z in sorted(ties):
        m = ties.pop((x, y, z), None)
        if m is None:
            continue
        dx = int(abs(x+.5) > abs(y+.5))
        dy = 1-dx
        n = 1
        while ties.get((x+n*dx, y+n*dy, z)) == m:
            del ties[x+n*dx, y+n*dy, z]
            n += 1
        w, d = 1+(n-1)*dx, 1+(n-1)*dy
        add(column(x+w/2, y+d/2, w, d, 1, m,
                   z=z, bottom=True, top=True))

    grid = game_cells(equipment)
    if not cable[0]:
        raise RuntimeError('Missing Core - Linear Synchronous Drives')

    for i in range(4):
        for a in (-1, 1):
            for e in (-1, 1):
                u = a*17+e*5.5
                x, y = rotate(i, floor(u), 30, True)
                collision.update((x, h, y) for h in range(32))

                def rail(level, p, q, w, d, m):
                    x, y = rotate(i, p, q)
                    if i % 2:
                        w, d = d, w
                    cable[level].append(column(x, y, w, d, 32, m))

                rail(1, u, 27.34, 3.65, 4.14, 'ink')
                rail(1, u, 30.19, 1.94, 1.62, 'steel')
                rail(1, u-e*1.92, 28.77, 1.39, 1.48, 'base')
                rail(1, u+e*1.025, 30.37, .115, .16, 'ice')
                rail(2, u-e*.32, 28.13, 4.45, 5.74, 'steel')

    for suffix, meshes in zip(('', '_lod1', '_lod2'), cable):
        write_glb('heavy_cable_32m'+suffix+'.glb', meshes)
    write_cable_cells(sorted(collision))

    sections = manifest['sections']
    sections[:] = [s for s in sections
                   if not s.get('terminal', '').endswith('Ground')]
    serial = 0

    def metric(p, m):
        lo, hi = bounds(p)
        length = hypot(*(b-a for a, b in zip(lo, hi)))
        normal = [0., 0., 0.]
        for a, b in zip(p, p[1:]+p[:1]):
            for k in range(3):
                j = (k+1) % 3
                normal[k] += a[k]*b[j]-a[j]*b[k]
        area = hypot(*normal)*.5
        width = area/max(length, 1e-9)
        light = m in ('ice', 'uv', 'white', 'ivory', 'cyan',
                      'amber', 'glow', 'red')
        keep = (area >= 2.5 or (length >= 3 and width >= .16)
                or (light and (area >= .095 or length >= 1.5))
                or (hi[2] >= 96 and area >= .65))
        return area, keep

    def emit(rows):
        nonlocal serial
        if not rows:
            return
        tris = sum(len(p)-2 for p, _, _, _ in rows)
        lo, hi = bounds(v for p, _, _, _ in rows for v in p)
        if tris*3 > 65535:
            if len(rows) == 1:
                raise ValueError('Oversized polygon')
            axis = max(range(3), key=lambda k: hi[k]-lo[k])
            rows.sort(key=lambda r: sum(v[axis] for v in r[0])/len(r[0]))
            mid = len(rows)//2
            emit(rows[:mid])
            emit(rows[mid:])
            return

        near, far = [], []
        for p, m, area, keep in rows:
            mesh = (p, [tuple(range(len(p)))], m)
            near.append(mesh)
            if keep:
                far.append(mesh)
        if not far:
            far.append(near[max(range(len(rows)), key=lambda j: rows[j][2])])

        stem = 'he_titan_%02d' % serial
        serial += 1
        fn, farfn = stem+'.glb', stem+'_far.glb'
        write_glb(fn, near)
        write_glb(farfn, far)
        sections.append(dict(file=fn, lod=farfn, terminal='HE_Ground',
                             origin=[0, 0, 0], min=xyz(lo), max=xyz(hi),
                             triangles=tris))

    for key in sorted(sectors):
        rows = []
        for vs, fs, m in clear_faces(sectors.pop(key), grid):
            for f in fs:
                p = [vs[j] for j in f]
                if len(p) >= 3:
                    area, keep = metric(p, m)
                    if area > 1e-8:
                        rows.append((p, m, area, keep))
        emit(rows)

    return equipment, collision

# 接口约定：collect(name, setup) 在执行前用 setup(env) 注入回调，
# 返回 Blender 坐标网格；write_glb(filename, meshes) 沿用原 UV 导出器；
# write_cable_cells(cells) 写入局部 MC 坐标碰撞，导轨实例从高度 30 起铺设。

def _titan_ground_adapter():
    import ast

    class DeckEdit(ast.NodeTransformer):
        def visit_Name(self, node):
            if isinstance(node.ctx, ast.Load) and node.id.upper() in (
                'PREVIEW', 'SHOW_PREVIEW', 'PREVIEW_STATUS', 'SHOW_STATUS'
            ):
                return ast.copy_location(ast.Constant(False), node)
            return node

        def visit_Call(self, node):
            if isinstance(node.func, ast.Name) and node.func.id == 's':
                if any(
                    isinstance(n, ast.Constant) and isinstance(n.value, str)
                    and any(t in n.value.upper() for t in ('DOCKED', 'IN FLIGHT', 'PREVIEW'))
                    for n in ast.walk(node)
                ):
                    return ast.copy_location(ast.Constant(None), node)
            return self.generic_visit(node)

    def collect_ground(part, setup):
        env = setup(dict(globals()))
        if part in ('machine', 'hall'):
            env['g'](part)

        def edit(src):
            if part == 'hall':
                return src.replace('DOCKED', 'GATE').replace('IN FLIGHT', 'GATE')
            if part == 'deck':
                tree = DeckEdit().visit(ast.parse(src))
                return ast.unparse(ast.fix_missing_locations(tree))
            return src

        return [(vs, fs, m) for _, vs, fs, m in collect(part, env, edit)]

    def save(fn, meshes):
        path = (MO if fn.startswith('heavy_cable') else ST) / fn
        return write_glb(path, meshes, PAL)

    def cable_cells(cells):
        for x, y in sorted({(x, y) for x, h, y in cells}):
            hit('cable', (x + .5, y + .5, 16), (1, 1, 32), 'guide')

    build_ground(manifest, collect_ground, game_cells, clear_faces,
                 save, xyz, cable_cells)

    hit('ground', (0, 0, 16), (8, 8, 32), 'core')
    for side in range(4):
        for lane in (-17, 17):
            for offset in (-3.53, 3.53):
                u, v = lane + offset, 50.85
                x, y = ((u, v), (-v, u), (-u, -v), (v, -u))[side]
                w, d = (1.46, .93) if side % 2 else (.93, 1.46)
                hit('ground', (x, y, 35.1), (w, d, 6.2), 'gate_frame')


_titan_ground_adapter()
