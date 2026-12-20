"""Verify the packaged IA resources after both Gradle builds. Python 3.10+, no game runtime needed."""
from pathlib import Path
from zipfile import ZipFile
import json
import struct

ROOT = Path(__file__).resolve().parents[1]
SITES = list(json.loads((ROOT / 'tools/planet_content_design.json').read_text(encoding='utf-8')))
OUTER = set(SITES) - {'luna', 'mars', 'venus', 'mercury', 'proxima_centauri_b', 'asteroid_belt'}
GROUND = OUTER - {'saturn_rings', 'jupiter_orbit'}
ASSETS = 'assets/immersiveastra/'
DATA = 'data/immersiveastra/'
assert len(SITES) == 16 and len(GROUND) == 8


def verify(jar, neo):
    with ZipFile(jar) as z:
        names = set(z.namelist())
        assert not any(n.endswith('PlanetProbe.class') for n in names)
        for cls in ('PlanetContent', 'SurveySite', 'FieldStation', 'PlanetProcess', 'PlanetaryRecipes',
                    'ExpeditionBedrockTierMixin', 'PlanetMiningFluids'):
            assert any(n.endswith('/' + cls + '.class') for n in names), cls
        assert any(b'ExpeditionBedrockTierMixin' in z.read(n) for n in names if n.endswith('.json') and 'mixin' in n)
        meta = z.read(ASSETS + 'mining/space_miner_uv.glb')
        assert struct.unpack('<4sII', meta[:12]) == (b'glTF', 2, len(meta))
        assert json.loads(meta[20:20 + struct.unpack('<I', meta[12:16])[0]])['meshes']
        langs = [json.loads(z.read(ASSETS + 'lang/' + lang + '.json')) for lang in ('zh_cn', 'en_us')]
        for site in SITES:
            for slot in range(1, 11):
                key = f'geo_{site}_{slot:02d}'
                kind = 'block' if slot <= 6 else 'item'
                assert all(lang.get(f'{kind}.immersiveastra.{key}') for lang in langs), key
                json.loads(z.read(ASSETS + f'models/item/{key}.json'))
                if slot <= 6:
                    json.loads(z.read(ASSETS + f'blockstates/{key}.json'))
                    table = 'loot_table' if neo else 'loot_tables'
                    assert ('immersiveastra:' + key).encode() in z.read(DATA + f'{table}/blocks/{key}.json')
            assert all(lang.get(f'ia.geo.bonus.{site}') for lang in langs)
        images = [n for n in names if n.startswith(ASSETS + 'textures/') and n.endswith('.png')
                  and ('/geo_' in n or '/krypton_' in n)]
        assert len(images) == 258, len(images)
        for name in images:
            assert struct.unpack('>II', z.read(name)[16:24]) == (32, 32), name
        for site in OUTER:
            for folder in ('dimension', 'planet_climate/immersiveastra'):
                json.loads(z.read(DATA + f'{folder}/{site}.json'))
        for site in GROUND:
            tags = 'block' if neo else 'blocks'
            values = json.loads(z.read(DATA + f'tags/{tags}/planet_rock/{site}.json'))['values']
            assert f'immersiveastra:geo_{site}_02' in {v if isinstance(v, str) else v['id'] for v in values}
            for kind in ('configured_feature', 'placed_feature'):
                paths = [n for n in names if n.startswith(DATA + f'worldgen/{kind}/planet_mining/{site}_')]
                assert len(paths) == 2, (site, paths)
        for folder in (('bedrock_ore', 'bedrock_fluid') if neo else ('bedrock_ore_veins', 'fluid_veins')):
            defs = [json.loads(z.read(n)) for n in names
                    if n.startswith(DATA + f'gtceu/{folder}/mining/') and n.endswith('.json')]
            new = [d for d in defs if any('immersiveastra:' + site in d['dimension_filter']
                                          for site in OUTER | {'asteroid_belt'})]
            assert len(new) == 19, (folder, len(new))
            if 'fluid' in folder:
                assert {'immersiveastra:barnard_c_unknown_liquid', 'gtceu:krypton'} <= {d['fluid'] for d in new}
        print(f'{jar.name}: 16 sites, 96 self-drops, 258 textures, 38 deposits, 16 ore features, UV rig OK')


if __name__ == '__main__':
    for folder, is_neo in (('forge', False), ('neoforge/versions/1.21.1-neoforge', True)):
        releases = [p for p in (ROOT / folder / 'build/libs').glob('immersiveastra-*.jar')
                    if not p.stem.endswith(('-sources', '-unobfuscated', '-dev', '-javadoc'))]
        verify(max(releases, key=lambda p: p.stat().st_mtime), is_neo)
