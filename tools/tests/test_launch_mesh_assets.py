"""Contract checks for generated launch-complex meshes and server collision assets."""
import json
import math
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / 'forge-1.20.1-47.4.29-mdk/src/main/resources'
ASSETS = RES / 'assets/immersiveastra/spacecraft/native'
COLL = RES / 'data/immersiveastra/assimp_collision_models/launch'
PROFILES = RES / 'data/immersiveastra/assimp_mesh_collisions'
LIMIT = 64.0
SURFACE = {'lift', 'bridge', 'landing', 'rocket_cabin', 'rocket_hatch'}

def manifest():
    return json.loads((ASSETS / 'manifest.json').read_text('utf-8'))

def vertices(path):
    return [tuple(map(float, line.split()[1:4]))
            for line in path.read_text('utf-8').splitlines()
            if line.startswith('v ')]

def profile(part):
    path = PROFILES / ('launch_' + part + '.json')
    assert path.is_file(), 'missing collision profile: ' + str(path)
    return json.loads(path.read_text('utf-8'))

class LaunchAssetContracts(unittest.TestCase):
    def test_imported_native_bounds_match_authored_minecraft_coordinates(self):
        for entry in manifest():
            vs = [(x, y, -z) for x, y, z in vertices(ASSETS / (entry['part'] + '.obj'))]
            for axis in range(3):
                self.assertAlmostEqual(min(v[axis] for v in vs), entry['min'][axis], delta=1e-5)
                self.assertAlmostEqual(max(v[axis] for v in vs), entry['max'][axis], delta=1e-5)
            if entry['collision']:
                fitted = [(x, y, -z) for x, y, z in vertices(COLL / (entry['part'] + '.obj'))]
                self.assertEqual(len(vs), len(fitted))
                for authored, local in zip(vs, fitted):
                    for axis in range(3):
                        self.assertAlmostEqual(authored[axis] - entry['center'][axis], local[axis], delta=2e-6)

    def test_native_meshes_exist_for_every_manifest_part(self):
        parts = manifest()
        self.assertTrue(parts, 'native manifest is empty')
        for entry in parts:
            part = entry['part']
            mesh = ASSETS / (part + '.obj')
            self.assertTrue(mesh.is_file(), 'missing native mesh: ' + str(mesh))
            self.assertTrue(vertices(mesh), 'mesh has no vertices: ' + part)

    def test_collidable_parts_have_matching_server_assets(self):
        server = json.loads((COLL / 'manifest.json').read_text('utf-8'))
        self.assertEqual(server, manifest(), 'server collision manifest drifted from native')
        for entry in manifest():
            part = entry['part']
            obj = COLL / (part + '.obj')
            if entry['collision']:
                cfg = profile(part)
                self.assertTrue(obj.is_file(), 'missing server collision mesh: ' + str(obj))
                self.assertEqual(cfg['model'], 'immersiveastra:assimp_collision_models/launch/' + part + '.obj', 'model reference mismatch: ' + part)
                ns, _, rel = cfg['model'].partition(':')
                self.assertTrue((RES / 'data' / ns / rel).is_file(),
                                'broken model reference: ' + cfg['model'])
            else:
                self.assertFalse(obj.is_file(), 'non-collidable part has collision mesh: ' + part)
                self.assertFalse((PROFILES / ('launch_' + part + '.json')).is_file(),
                                 'non-collidable part has profile: ' + part)

    def test_server_vertices_stay_within_assimp_limit_and_are_recentered(self):
        for entry in manifest():
            if not entry['collision']:
                continue
            part = entry['part']
            vs = vertices(COLL / (part + '.obj'))
            self.assertTrue(vs, 'empty collision mesh: ' + part)
            for v in vs:
                for axis, value in enumerate(v):
                    self.assertGreaterEqual(value, -LIMIT, f'{part} axis {axis} below -64: {value}')
                    self.assertLessEqual(value, LIMIT, f'{part} axis {axis} above +64: {value}')
            for axis in range(3):
                mid = (min(v[axis] for v in vs) + max(v[axis] for v in vs)) / 2
                self.assertAlmostEqual(mid, 0.0, delta=1e-3, msg=f'{part} axis {axis} not recentered: {mid}')

    def test_fit_settings_respect_profile_limits(self):
        for entry in manifest():
            part = entry['part']
            if not entry['collision']:
                continue
            cfg = profile(part)
            self.assertEqual(cfg['version'], 1, 'unexpected profile version: ' + part)
            self.assertIs(cfg['mergeBoxes'], True, 'mergeBoxes must be enabled: ' + part)
            self.assertIn(cfg['fill'], ('solid', 'surface'), 'invalid fill mode: ' + part)
            cell = cfg['cubeSize']
            self.assertGreaterEqual(cell, 1 / 64, 'cubeSize too small: ' + part)
            self.assertLessEqual(cell, 1, 'cubeSize too large: ' + part)
            for i in range(3):
                self.assertLessEqual(math.ceil((entry['max'][i] - entry['min'][i]) / cell), 512,
                                     'voxel axis limit exceeded: ' + part)
            voxels = math.prod(math.ceil((entry['max'][i] - entry['min'][i]) / cell)
                               for i in range(3))
            self.assertLessEqual(voxels, cfg['maxVoxels'],
                                 f'{part} needs {voxels} voxels, limit {cfg["maxVoxels"]}')
            self.assertLessEqual(cfg['maxVoxels'], 4_000_000, 'voxel budget too large: ' + part)
            self.assertLessEqual(cfg['maxBoxes'], 4096, 'box budget too large: ' + part)

    def test_required_parts_use_surface_fill(self):
        parts = {entry['part']: entry for entry in manifest()}
        for name in sorted(SURFACE):
            self.assertIn(name, parts, 'required part missing: ' + name)
            self.assertTrue(parts[name]['collision'], 'required part not collidable: ' + name)
            self.assertEqual(profile(name)['fill'], 'surface',
                             'required part must preserve interior: ' + name)
if __name__ == '__main__':
    unittest.main()
