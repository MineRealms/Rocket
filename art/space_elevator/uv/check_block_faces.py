"""Check game-space GLB triangles against exposed faces of the UV GregTech shells."""
from pathlib import Path
import collections
import json
import math
import struct
import sys

ROOT = Path(__file__).resolve().parents[3]
COMPILED = ROOT / 'forge/src/main/resources/assets/immersiveastra/spacecraft/elevator/compiled'
EPS = 1e-5


from block_shell import blocks, panels


def faces(path):
    data = path.read_bytes()
    n = struct.unpack_from('<I', data, 12)[0]
    doc = json.loads(data[20:20+n])
    def array(i, fmt):
        view = doc['bufferViews'][doc['accessors'][i]['bufferView']]
        start = 28+n+view['byteOffset']
        return list(struct.iter_unpack(fmt, data[start:start+view['byteLength']]))
    prim = doc['meshes'][0]['primitives'][0]
    coords = array(prim['attributes']['POSITION'], '<fff')
    uvs = array(prim['attributes']['TEXCOORD_0'], '<ff')
    for a,b,c in array(prim['indices'], '<HHH'):
        u,v = uvs[a]
        yield [(coords[i][0], coords[i][1], -coords[i][2]) for i in (a,b,c)], int(u*4)+int(v*4)*4


def overlap(poly, u, v):
    for ax,limit,sign in ((0,u,1),(0,u+1,-1),(1,v,1),(1,v+1,-1)):
        nxt = []
        for i,b in enumerate(poly):
            a = poly[i-1]
            inside = (b[ax]-limit)*sign>=0
            if inside != ((a[ax]-limit)*sign>=0):
                t = (limit-a[ax])/(b[ax]-a[ax])
                nxt.append(tuple(x+t*(y-x) for x,y in zip(a,b)))
            if inside:
                nxt.append(b)
        poly = nxt
        if len(poly)<3:
            return 0
    return abs(sum(x*poly[i-1][1]-y*poly[i-1][0] for i,(x,y) in enumerate(poly)))/2


def conflicts(paths, grid, transform):
    hits = collections.Counter()
    for path in paths:
        for raw,mat in faces(path):
            tri = [transform(*v) for v in raw]
            for axis in range(3):
                plane = round(tri[0][axis])
                if max(abs(p[axis]-plane) for p in tri)>EPS:
                    continue
                tiles = grid.get((axis,plane))
                if not tiles:
                    continue
                poly = [(p[(axis+1)%3],p[(axis+2)%3]) for p in tri]
                xs,ys = zip(*poly)
                for u in range(math.floor(min(xs)),math.ceil(max(xs))):
                    for v in range(math.floor(min(ys)),math.ceil(max(ys))):
                        if (u,v) not in tiles:
                            continue
                        area = overlap(poly,u,v)
                        if area>1e-7:
                            hits[path.stem,'xyz'[axis],plane,mat]+=area
    return hits


if __name__ == '__main__':
    failed = False
    for name in ('ground','orbit','module'):
        if name=='module':
            paths = (COMPILED/'standard_modules').glob('standard_module_*.glb')
            transform = lambda x,y,z: (x+.5,y,z)
        else:
            paths = (COMPILED/'standard_station').glob(f'se_{name}_*.glb')
            transform = lambda x,y,z: (x,y,z)
        hits = conflicts(paths, panels(set(blocks(name))), transform)
        failed |= bool(hits)
        print(name, len(hits), round(sum(hits.values()),5))
        for k,v in hits.most_common(20):
            print(*k,round(v,5))
    tests = [('ground', (COMPILED/'standard_station').glob('se_ground*.glb'),
              panels(set(blocks('ground', access=False))), lambda x,y,z: (x,y,z))]
    for kind, to_world in [('assembly',lambda x,y,z: (13+z,y,.5-x)),
                            ('extraction',lambda x,y,z: (-12-z,y,.5+x)),
                            ('mining',lambda x,y,z: (.5+x,y,9+z))]:
        module = COMPILED/'standard_modules'/('standard_module_'+kind+'.glb')
        station = (COMPILED/'standard_station').glob('se_orbit_*.glb')
        tests.append((kind+' at station', [module], panels(set(blocks('orbit'))), to_world))
        occupied = {tuple(math.floor(c) for c in to_world(x,y+.5,z+.5))
                    for x,y,z in blocks('module')}
        tests.append(('station at '+kind,station,panels(occupied),lambda x,y,z: (x,y,z)))
    for label, paths, mask, to_world in tests:
        hits = conflicts(paths,mask,to_world)
        failed |= bool(hits)
        print(label, 'overlaps', len(hits), hits.most_common(3) if hits else '')
    sys.exit(int(failed))
