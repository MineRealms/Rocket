"""UV shells in block coordinates. Matches ElevatorTerminalLayout, ElevatorGroundAccess and HeavyElevatorModules.bayCell."""
import collections


def blocks(kind, *, access=True):
    ground = kind == 'ground'
    module = kind == 'module'
    width, depth = (33, 33) if ground else (13, 17) if module else (25, 17)
    for i in range(width):
        x = i-width//2
        for j in range(depth):
            z = j-depth//2
            for y in range(6 if ground else 7):
                bottom_or_top = y == 0 or y == 6
                end = j in (0, depth-1)
                side = i in (0, width-1)
                if bottom_or_top:
                    pass
                elif side or end:
                    if y <= 3 and ((side and not module and abs(z)<=1)
                                    or (end and (not module or not j) and
                                        abs(x)<=(2 if ground and not j else 1))):
                        continue
                elif kind == 'orbit' and abs(z) == 2:
                    if y <= 3 and i%8 in (3,4,5):
                        continue
                elif kind == 'orbit' and abs(x) == 4 and abs(z)>2:
                    pass
                else:
                    continue
                yield (x, y, j if module else z)
            if ground and access and (max(abs(x),abs(z))>=12 or abs(z)>=7 or z in (0,1)):
                yield (x,8,z)
    if ground and access:
        for y in range(1,10):
            yield (0,y,-14)
        for y in range(3,7):
            for x in (-1,1):
                yield (x,y,-13)
        for x in (-7,-1,5,11):
            for z in (-8,8):
                yield (x,9,z)


def panels(cells):
    lookup = collections.defaultdict(set)
    for p in cells:
        for dim in range(3):
            for d in (-1,1):
                neighbor = list(p)
                neighbor[dim] += d
                if tuple(neighbor) not in cells:
                    lookup[dim,p[dim]+int(d>0)].add((p[(dim+1)%3], p[(dim+2)%3]))
    return lookup


def clear_faces(solids, grid, *, module=False):
    dx = 0.5 if module else 0.0
    cache, result = {}, []

    def rectangles(key):
        if key not in cache:
            cells = set(grid[key])
            boxes = cache[key] = []
            for x, y in sorted(cells):
                if (x, y) not in cells:
                    continue
                r, t = x + 1, y + 1
                while (r, y) in cells:
                    r += 1
                while all((i, t) in cells for i in range(x, r)):
                    t += 1
                cells.difference_update((i, j) for i in range(x, r)
                                        for j in range(y, t))
                boxes.append((x, r, y, t))
        return cache[key]

    def clean(p):
        p = [b for a, b in zip(p[-1:] + p, p)
             if max(abs(a[0] - b[0]), abs(a[1] - b[1])) > 1e-10]
        if len(p) < 3:
            return []
        x, y = p[0]
        area = sum((a-x)*(d-y) - (b-y)*(c-x)
                   for (a, b), (c, d) in zip(p[1:], p[2:]))
        return p if abs(area) > 1e-12 else []

    def subtract(poly, box):
        l, r, b, t = box
        xs, ys = zip(*poly)
        if max(xs) <= l or min(xs) >= r or max(ys) <= b or min(ys) >= t:
            return [poly]
        p, pieces = poly, []
        for i, k, sign in ((0,l,1), (0,r,-1), (1,b,1), (1,t,-1)):
            inside, outside = [], []
            for a, c in zip(p[-1:] + p, p):
                da, dc = sign*(a[i]-k), sign*(c[i]-k)
                if da * dc < 0:
                    j = 1 - i
                    w = a[j] + (c[j]-a[j]) * da / (da-dc)
                    q = (w, k) if i else (k, w)
                    inside.append(q)
                    outside.append(q)
                if dc >= 0:
                    inside.append(c)
                if dc <= 0:
                    outside.append(c)
            p = clean(inside)
            if not p:
                return [poly]  # 无实际面积交集，保留原面
            outside = clean(outside)
            if outside:
                pieces.append(outside)
        return pieces

    for vs, fs, mat in solids:
        game = [(x+dx, h, d) for x, d, h in vs]
        verts, faces = list(vs), []
        ids = {p: i for i, p in enumerate(vs)}
        changed = False
        for f in fs:
            for a in range(3):
                n = round(game[f[0]][a])
                key = (a, n)
                if not grid.get(key) or any(abs(game[i][a]-n) > 1e-5 for i in f):
                    continue
                u, v = (a+1) % 3, (a+2) % 3
                poly = [(game[i][u], game[i][v]) for i in f]
                parts = [poly]
                for box in rectangles(key):
                    parts = [q for p in parts for q in subtract(p, box)]
                    if not parts:
                        break
                if len(parts) == 1 and parts[0] is poly:
                    continue
                changed = True
                for p in parts:
                    face = []
                    for s, t in p:
                        x, h, d = ((n,s,t), (t,n,s), (s,t,n))[a]
                        pt = (x-dx, d, h)
                        idx = ids.setdefault(pt, len(verts))
                        if idx == len(verts):
                            verts.append(pt)
                        face.append(idx)
                    faces.append(tuple(face))
                break
            else:
                faces.append(f)
        if not changed:
            result.append((vs, fs, mat))
        elif faces:
            used = sorted({i for f in faces for i in f})
            remap = {i: j for j, i in enumerate(used)}
            result.append(([verts[i] for i in used],
                           [tuple(remap[i] for i in f) for f in faces], mat))
    return result
