import sys
from pathlib import Path

_ORBIT = Path(__file__).resolve()
_TITAN = _ORBIT.parent.parent / 'uhv' / 'export_titan.py'
__file__ = str(_TITAN)
try:
    exec(compile(
        _TITAN.read_text(encoding='utf-8-sig')
        .split("for name in ('ground','cable'")[0]
        .replace('uhv_titan', 'uhv_kepler'),
        str(_TITAN), 'exec'), globals())
finally:
    __file__ = str(_ORBIT)

import json
import re
from mathutils import Vector

sys.path.insert(0, str(_ORBIT.parent))
from orbit_cells import prepare

LANES = [
    (1,-17,-14,1), (0,17,-14,2),
    (0,-17,-14,3), (3,17,-14,4),
    (3,-17,-14,5), (2,17,-14,6),
    (2,-17,-14,7), (1,17,-14,8),
]

cells = {}

def G(i, u, v, h, m):
    x, z = int(u), int(v)
    for _ in range(i % 4):
        x, z = z, -1-x
    cells.setdefault((x, int(h), z), m)

def from_group(label):
    def edit(src):
        marker = "g('" + label + "')"
        start = src.index(marker)
        first = re.search(r"""(?m)^g\(['"]""", src)
        return src[:first.start()] + src[start:]
    return edit

def edit_plant(src):
    door = '   if not t:\n    p(j*2.5'
    gate = '  if not t: continue'
    if door not in src or gate not in src:
        raise ValueError('Unexpected plant.py layout')
    return src.replace(
        door, '   if not t:\n    continue\n    p(j*2.5'
    ).replace(gate, '  if t!=4: continue')

def export_kepler():
    aliases = {
        'cell': 'glass', 'wafer': 'teal',
        'chalk': 'ivory', 'foil': 'gold', 'carbon': 'base',
    }
    edits = {
        'boarding': from_group('Kepler Transfer Concourse'),
        'supplemental': from_group('TITAN - Corner navigation outriggers'),
        'plant': edit_plant,
    }
    glyph = re.compile(
        r'glyph|lettering|typography|wordmark|\btext\b|'
        r'caption|inscription|numeral|pixel font',
        re.I,
    )
    faces, lettering = [], set()
    for name in (
        'guide_tip', 'frames', 'shell', 'wings', 'inside', 'land',
        'hall', 'roof', 'hab', 'boarding', 'supplemental', 'plant',
    ):
        parts = collect(
            '../uhv_orbit/' + name,
            {'G': G, 'LANES': LANES},
            edits.get(name),
        )
        for group, vs, fs, m in parts:
            m = aliases.get(m, m)
            faces.append((vs, fs, m))
            if glyph.search(str(group)):
                lettering.add(tuple(map(tuple, vs)))

    prepare(cells, DATA)
    grid = panels(set(cells))
    clean = clear_faces(faces, grid)
    rows = []

    for vs, fs, m in clean:
        tris = sum(len(f)-2 for f in fs)
        if not tris or not vs:
            continue
        lo = tuple(map(min, zip(*vs)))
        hi = tuple(map(max, zip(*vs)))
        center = tuple((a+b)*0.5 for a,b in zip(lo, hi))
        span = max(b-a for a,b in zip(lo, hi))
        vv = list(map(Vector, vs))
        area = 0.0
        for f in fs:
            a = vv[f[0]]
            for j in range(1, len(f)-1):
                area += (vv[f[j]]-a).cross(vv[f[j+1]]-a).length*0.5
        width = area / max(span, 1e-8)
        accent = m in ('glass', 'teal', 'gold', 'ivory')
        keep = (
            area >= 2.0 or
            (area >= 0.38 and width >= 0.16) or
            (span >= 3.0 and width >= 0.065) or
            (accent and area >= 0.12 and width >= 0.08)
        ) and tuple(map(tuple, vs)) not in lettering
        rows.append((center, tris, (vs, fs, m), lo, hi, keep, area))

    def partition(batch, n):
        if not batch:
            return
        total = sum(r[1] for r in batch)
        n = min(len(batch), max(n, (total+20989)//20990))
        if n <= 1:
            if total >= 21000:
                raise ValueError('Oversized face batch')
            yield batch
            return
        axis = 2 if n > 4 else (0 if n >= 3 else 1)
        left = 4 if n >= 8 else n//2
        batch.sort(key=lambda r: (
            r[0][axis], r[0][(axis+1)%3], r[0][(axis+2)%3]
        ))
        acc = 0
        for cut, row in enumerate(batch, 1):
            acc += row[1]
            if acc*n >= total*left:
                break
        cut = max(left, min(cut, len(batch)-(n-left)))
        yield from partition(batch[:cut], left)
        yield from partition(batch[cut:], n-left)

    sections = [
        s for s in manifest['sections']
        if s.get('terminal', '').endswith('Ground')
    ]
    ST.mkdir(parents=True, exist_ok=True)
    for index, batch in enumerate(partition(rows, 20)):
        fn = f'he_kepler_{index:02d}.glb'
        farfn = f'he_kepler_{index:02d}_far.glb'
        near = [r[2] for r in batch]
        far = [r[2] for r in batch if r[5]]
        if not far:
            far = [max(batch, key=lambda r: r[6])[2]]
        tris = sum(r[1] for r in batch)
        lo = tuple(map(min, zip(*(r[3] for r in batch))))
        hi = tuple(map(max, zip(*(r[4] for r in batch))))
        write_glb(ST / fn, near, PAL)
        write_glb(ST / farfn, far, PAL)
        sections.append(dict(
            file=fn, lod=farfn, terminal='HE_Orbit',
            origin=[0,0,0], min=xyz(lo), max=xyz(hi),
            triangles=tris,
        ))
        print(fn, tris, 'triangles, far:',
              sum(len(f)-2 for _,fs,_ in far for f in fs))

    manifest['sections'] = sections
    (ST / 'manifest.json').write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2) + '\n',
        encoding='utf-8',
    )

export_kepler()
