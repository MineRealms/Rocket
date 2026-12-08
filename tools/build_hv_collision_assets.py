"""Create server HV collision sources from the authored part-local visual OBJs.

No Blender, native Assimp invocation, recentering, or coordinate reflection occurs.
"""
from pathlib import Path
import hashlib
import json
import math
import shutil

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / 'forge-1.20.1-47.4.29-mdk/src/main/resources'
DATA = RES / 'data/immersiveastra'
MODELS = DATA / 'assimp_collision_models/hv'
DEFINITIONS = DATA / 'assimp_mesh_collisions'
SOURCE_TEXTURE = ROOT.parent / 'GTOCoreGithub/GTOCore/src/main/resources/assets/gtocore/textures/block/energetic_photovoltaic_block.png'
TEXTURE = RES / 'assets/immersiveastra/textures/block/hv_photovoltaic_panel.png'
TEXTURE_SHA256 = '566b52112132b2278a7240daff19e252d78aa84a6428358eeb74831df439aaf0'


def sha256(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def validate_obj(lines):
    vertices = []
    faces = []
    for line in lines:
        words = line.split()
        if not words:
            continue
        if words[0] == 'v':
            point = tuple(float(v) for v in words[1:4])
            assert len(point) == 3 and all(math.isfinite(v) for v in point)
            vertices.append(point)
        elif words[0] == 'f':
            faces.append([int(v.split('/')[0]) for v in words[1:]])
    assert vertices and faces
    assert all(len(f) >= 3 and all(1 <= v <= len(vertices) for v in f) for f in faces)
    return vertices, sum(len(f) - 2 for f in faces)


def generate():
    MODELS.mkdir(parents=True, exist_ok=True)
    DEFINITIONS.mkdir(parents=True, exist_ok=True)
    records = []
    for family in ('proto', 'light'):
        source = RES / 'assets/immersiveastra/spacecraft' / family
        manifest = json.loads((source / 'manifest.json').read_text(encoding='utf-8'))
        for part in manifest['parts']:
            fill = part['collision']
            if fill == 'none':
                continue
            assert fill in ('solid', 'surface')
            name = part['id']
            assert '/' not in name and '\\' not in name
            # Preserve all geometry, indices, UVs and normals byte-for-byte by line.
            original = (source / part['obj']).read_text(encoding='ascii').splitlines()
            lines = [line for line in original if not line.split() or line.split()[0] not in ('mtllib', 'usemtl')]
            verts, triangles = validate_obj(lines)
            assert triangles == part['triangles'], name
            assert verts == validate_obj(original)[0], name
            (MODELS / (name + '.obj')).write_text('\n'.join(lines) + '\n', encoding='ascii')
            # The channel and complete service assemblies must never be solid filled.
            if name in ('lp0_base', 'lp0_services', 'lp1_base', 'lp1_mast', 'lp1_umbilical'):
                fill = 'surface'
            profile = dict(version=1, model='immersiveastra:assimp_collision_models/hv/' + name + '.obj',
                           cubeSize=.5 if name.startswith('lp') else .25, mergeBoxes=True,
                           maxBoxes=4096, maxVoxels=4000000, fill=fill)
            path = DEFINITIONS / ('hv_' + name + '.json')
            path.write_text(json.dumps(profile, indent=2) + '\n', encoding='ascii')
            center = part['origin_minecraft']
            assert len(center) == 3 and all(math.isfinite(v) for v in center)
            records.append(dict(part=name, center=center, collision=True))
    assert len({p['part'] for p in records}) == len(records)
    (MODELS / 'manifest.json').write_text(json.dumps(records, indent=2) + '\n', encoding='ascii')
    for record in records:
        profile = json.loads((DEFINITIONS / ('hv_' + record['part'] + '.json')).read_text())
        namespace, resource = profile['model'].split(':', 1)
        model = RES / 'data' / namespace / resource
        assert model.is_file()
        assert profile['version'] == 1 and profile['fill'] in ('surface', 'solid')
        assert profile['cubeSize'] in (.25, .5)
        assert profile['mergeBoxes'] and profile['maxBoxes'] == 4096 and profile['maxVoxels'] == 4000000
        validate_obj(model.read_text(encoding='ascii').splitlines())
    assert SOURCE_TEXTURE.is_file(), SOURCE_TEXTURE
    assert sha256(SOURCE_TEXTURE) == TEXTURE_SHA256, 'Upstream texture changed; refresh provenance before copying'
    TEXTURE.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(SOURCE_TEXTURE, TEXTURE)
    assert sha256(TEXTURE) == TEXTURE_SHA256
    print(json.dumps(dict(collision_parts=len(records), definitions=len(records),
        coordinates='Unchanged part-local OBJ; no second Z reflection', texture_sha256=sha256(TEXTURE),
        validation='Numeric/index/material stripping/reference checks passed; native Assimp fitting not run'), indent=2))


if __name__ == '__main__':
    generate()
