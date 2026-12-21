"""Run with Python 3 from any directory after the Blender export."""
import json
import struct
from pathlib import Path

res = Path(__file__).resolve().parents[3] / 'forge/src/main/resources'
base = res / 'assets/immersiveastra/spacecraft/elevator'
station = base / 'compiled/standard_station'
modules = base / 'compiled/standard_modules'
sections = json.loads((station/'manifest.json').read_text())['sections']
assert {s['file'] for s in sections} == {p.name for p in station.glob('*.glb')}
assert len(sections) == 22
assert len(list(modules.glob('*.glb'))) == 18
triangles = vertical_edges = 0
reference = None
for path in [*station.glob('*.glb'), *modules.glob('*.glb')]:
    data = path.read_bytes()
    magic, version, total, n, typ = struct.unpack_from('<4sIII4s', data)
    assert (magic, version, total, typ) == (b'glTF', 2, len(data), b'JSON'), path
    glb = json.loads(data[20:20+n])
    pos, normal, uv, idx = glb['accessors']
    count = pos['count']
    assert 0 < count == normal['count'] == uv['count'] < 65536, path
    assert idx['componentType'] == 5123 and idx['count'] % 3 == 0
    def view(i):
        v = glb['bufferViews'][i]
        offset = 28+n+v['byteOffset']
        return data[offset:offset+v['byteLength']]
    values = struct.unpack('<%dH'%idx['count'], view(idx['bufferView']))
    assert max(values) < count
    palette = base/path.parent.name/'palette/uv_railport.png'
    assert palette.read_bytes() == view(glb['images'][0]['bufferView']), path
    raw_pos = view(pos['bufferView'])
    mat = glb['materials'][0]
    pbr = mat['pbrMetallicRoughness']
    assert [pbr['baseColorTexture']['index'], mat['emissiveTexture']['index'],
            pbr['metallicRoughnessTexture']['index'], mat['normalTexture']['index']] == [0, 1, 2, 3]
    assert mat['occlusionTexture']['index'] == 2
    assert pbr['metallicFactor'] == pbr['roughnessFactor'] == 1
    maps = tuple(view(item['bufferView']) for item in glb['images'])
    assert len(maps)==4 and all(struct.unpack_from('>II', png, 16)==(512,512) for png in maps)
    if reference is None:
        reference = maps
    assert maps == reference, path
    coords = list(struct.iter_unpack('<ff', view(uv['bufferView'])))
    assert all(4.49 <= t*512 % 128 <= 123.51 and 0 < t < 1 for pair in coords for t in pair), path
    for i in range(0, len(values), 3):
        corners = [coords[k] for k in values[i:i+3]]
        slots = {int(u*4)+4*int(v*4) for u,v in corners}
        assert len(slots)==1 and 15 not in slots, path
        if next(iter(slots)) in (0,1,2,9):
            xyz = [struct.unpack_from('<fff', raw_pos, k*12) for k in values[i:i+3]]
            # A vertical edge of a metal plate must follow a single texture column.
            for k,(x,y,z) in enumerate(xyz):
                X,Y,Z = xyz[k-1]
                if x==X and z==Z and abs(y-Y)>.01:
                    assert abs(corners[k][0]-corners[k-1][0])<.00001, path
                    vertical_edges += 1
    if path.parent == station:
        sector = next(s for s in sections if s['file'] == path.name)
        assert sector['triangles'] == idx['count']//3
        expected = [*pos['min'][:2],-pos['max'][2],*pos['max'][:2],-pos['min'][2]]
        assert max(abs(x-y) for x,y in zip(expected, sector['min']+sector['max'])) < .0001, path
        triangles += sector['triangles']
    elif '_pod_' in path.name:
        assert pos['min'][2] > -2.6 and pos['max'][2] < 2.6, path
        assert -2.65 < pos['min'][0] < pos['max'][0] < 2.65, path
    elif '_cable_' in path.name:
        assert pos['min'][1] >= -.001 and pos['max'][1] <= 32.001, path

coll = json.loads((res/'data/immersiveastra/elevator_collision.json').read_text())
assert len(coll['standard_cable']['boxes']) == 10
stairs = [b for b in coll['standard_orbit']['boxes'] if b['mesh']=='Steps' and b['half'][0]==.5]
assert sorted(round(b['center'][1]+b['half'][1],3) for b in stairs)==[-9.5+i*.5 for i in range(22)]
print('PASS: 40 GLBs, %d station triangles, both palettes, 10 guides and 22 half steps'%triangles)
assert vertical_edges > 1000
print('PBR maps and vertical grain checked on', vertical_edges, 'edges')
