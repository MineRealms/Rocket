"""Run after :frontier16ResourcePack for the optional archive checks."""
import io
import json
import math
import unittest
import zipfile
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
ART = ROOT / 'forge/src/main/resources/assets/immersiveastra'
PACK = ROOT / 'forge/build/distributions/Immersive-Astra-Frontier-16x.zip'
TILES = {'enamel', 'steel', 'rubber', 'glass', 'optic'}


def layers():
    masks = ROOT / 'art/frontier'
    paths = {f.relative_to(masks) for f in masks.glob('*/*.png')}
    paths.update(Path('entity/frontier')/(s+'.png') for s in TILES)
    paths.update(Path('item/frontier')/(s+'.png') for s in ['hull','track','spring','egg','egg_spots'])
    for path in sorted(paths):
        yield [ART/'textures'/path.with_name(path.stem+suffix+'.png') for suffix in ('','_n','_s')]


class FrontierTextures(unittest.TestCase):
    def test_maps(self):
        for base, normal, spec in layers():
            with self.subTest(name=base.name), Image.open(base) as a, Image.open(normal) as n, Image.open(spec) as s:
                size = 32
                if base.parent.name == 'entity':
                    size = 512 if base.stem == 'armored_vehicle' else 128
                self.assertEqual(a.size, (size,size))
                self.assertEqual(a.size, n.size)
                self.assertEqual(a.size, s.size)
                self.assertEqual(n.mode, 'RGBA')
                self.assertEqual(s.mode, 'RGBA')
                self.assertGreater(s.getextrema()[0][1], 0)
                self.assertLess(s.getextrema()[3][1], 255)
                self.assertGreater(n.getextrema()[0][0], 0)
                self.assertLess(n.getextrema()[1][1], 255)

    def test_panels(self):
        for folder in ['emplacements','airframes']:
            for f in (ART/folder).glob('*.json'):
                rows = json.loads(f.read_text())
                self.assertTrue(rows)
                for v in rows:
                    self.assertEqual(len(v),14)
                    u,w = ([v[i+j]-v[2+j] for j in range(3)] for i in (5,8))
                    area = [u[i]*w[i-1]-u[i-1]*w[i] for i in range(3)]
                    self.assertTrue(math.isfinite(sum(area)))
                    self.assertGreater(max(map(abs,area)), 1e-6, (f.name,v))

    @unittest.skipUnless(PACK.exists(), 'build frontier16ResourcePack first')
    def test_optional_pack(self):
        with zipfile.ZipFile(PACK) as pack:
            self.assertEqual(json.loads(pack.read('pack.mcmeta'))['pack']['pack_format'],15)
            expected = {'pack.mcmeta'}
            for group in layers():
                for f in group:
                    entry = f.relative_to(ART.parents[1]).as_posix()
                    expected.add(entry)
                    with Image.open(f) as src, Image.open(io.BytesIO(pack.read(entry))) as dst:
                        self.assertEqual(dst.size, tuple(i//2 for i in src.size))
                        for x,y in [(0,0),(3,4),(dst.width//2,dst.height//2)]:
                            self.assertEqual(dst.getpixel((x,y)),src.getpixel((2*x,2*y)))
            self.assertEqual(set(pack.namelist()),expected)
