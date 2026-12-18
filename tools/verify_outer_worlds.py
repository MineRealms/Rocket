"""Check the outer expedition data graph, shared sources, and probe expectations without running Minecraft."""
import json
import re
from pathlib import Path

root = Path(__file__).resolve().parents[1]
source = root / 'forge/src/main/resources/data/immersiveastra'
orbit = {'jupiter_orbit', 'saturn_rings'}
name_order = ('ceres', 'jupiter_orbit', 'io', 'europa', 'ganymede', 'saturn_rings',
              'enceladus', 'titan', 'pluto', 'barnarda_c')
legacy = [
    ('MARS', 'gcyr:mars', 'argon', 'IV', '2', '160'),
    ('BELT_SURVEY', 'immersiveastra:asteroid_belt', 'argon', 'IV', '3', '200'),
    ('VENUS', 'gcyr:venus', 'xenon', 'LuV', '3', '240'),
    ('MERCURY', 'gcyr:mercury', 'xenon', 'LuV', '4', '300'),
    ('PROXIMA', 'gcyr:proxima_centauri_b', 'helium', 'ZPM', '8', '500'),
]
common_java = root / 'common/src/main/java/cn/minerealms/ImmersiveAstra'
java = (common_java / 'expedition/Expeditions.java').read_text(encoding='utf-8')
platforms = [
    root / loader / 'src/main/java/cn/minerealms/ImmersiveAstra/expedition/ExpeditionPlatform.java'
    for loader in ['forge', 'neoforge']
]
data_paths = set()

def load(path):
    file = source / (path + '.json')
    data_paths.add(file)
    return json.loads(file.read_text(encoding='utf-8'))

def path_from_key(key):
    assert key.startswith('immersiveastra:'), key
    return key.partition(':')[2]

def members(tree, key):
    if isinstance(tree, list):
        for item in tree:
            yield from members(item, key)
    if isinstance(tree, dict):
        for name, value in tree.items():
            if name == key:
                yield value
            else:
                yield from members(value, key)

routes = re.findall(r'([A-Z_]+)\("([^"]+)","([^"]+)","([^"]+)",([0-9]+),([0-9]+)(?:,([A-Z_]+))?\)', java)
assert [row[:6] for row in routes[:5]] == legacy
assert [path_from_key(row[1]) for row in routes[5:]] == list(name_order)
assert all(row[0].lower() == path_from_key(row[1]) for row in routes[5:])
assert [int(row[4]) for row in routes[5:]] == [4,4,5,5,6,4,5,6,8,12]
assert [row[2] for row in routes[5:]] == ['xenon'] + ['helium'] * 4 + ['krypton'] * 5
assert all(row[6] == ('HOT_GEAR' if row[0] == 'IO' else 'COLD_GEAR') for row in routes[5:])
slots = list(map(int, re.search(r'ROUTE_SLOTS = \{([^}]+)', java)[1].split(',')))
assert len(routes) == len(slots) == len(set(slots))
assert all(0 <= slot < 34 for slot in slots)
assert 'MenuType.GENERIC_9x4' in java and 'RETURN_SLOT = 34' in java
probe = (root / 'neoforge/probe/ExpeditionProbe.java').read_text(encoding='utf-8')
probe_rows = re.findall(r'new Trip\(Route\.([A-Z_]+), "([^"]+)", "([^"]+)", (\d+), (\d+), Suit\.([A-Z]+), (\d+)\)', probe)
expected_rows = [(route, motor, tier, fare, ticks, gear.removesuffix('_GEAR') or 'STANDARD', str(slot))
                 for (route, _, motor, tier, fare, ticks, gear), slot in zip(routes, slots, strict=True)]
assert probe_rows == expected_rows, 'Live probe expectations differ from the available routes'
series = (common_java / 'planetary/PlanetSeries.java').read_text(encoding='utf-8')
planets = re.search(r'PLANETS = \{([^}]+)}', series)[1]
assert tuple(re.findall(r'"([^"]+)"', planets)[-len(name_order):]) == name_order
assert (common_java / 'expedition/OuterOrbitFeature.java').is_file()
content = (root / 'common/src/main/java/cn/minerealms/ImmersiveAstra/planetary/PlanetContent.java').read_text(encoding='utf-8')
assert 'PLANET_BLOCKS.put(id, block)' in content and 'PlanetSeries.ALL' in content
for platform in platforms:
    registration = platform.read_text(encoding='utf-8')
    assert 'features.register("outer_orbit", OuterOrbitFeature::new)' in registration
    assert '"geo_"' not in registration, 'Duplicate terrain block registration'
    adapters = list((platform.parent.parent / 'platform').glob('*/PlanetRegistration.java'))
    assert len(adapters) == 1 and 'PlanetContent.register(' in adapters[0].read_text(encoding='utf-8')
    assert '"krypton_drive", "krypton_cell"' in registration

neo = (root / 'neoforge/build.gradle').read_text(encoding='utf-8')
assert all("'" + world + "'" in neo for world in name_order)
assert all("'" + scope + "'" in neo for scope in
           ('dimension','worldgen/biome','worldgen/noise','worldgen/noise_settings','worldgen/configured_feature',
            'worldgen/placed_feature','planet_climate/immersiveastra'))
assert 'dimension_type/outer_*.json' in neo and 'worldgen/noise_settings/outer_world_orbit.json' in neo

for name in name_order:
    dimension = load(f'dimension/{name}')
    config = dimension['generator']
    assert config['type'] == 'minecraft:noise'
    regions = config['biome_source']
    if name in orbit:
        assert regions == {'type': 'minecraft:fixed', 'biome': 'immersiveastra:' + name}
    else:
        assert regions['type'] == 'minecraft:multi_noise'
        points = regions['biomes']
        assert [row['parameters']['temperature'] for row in points] == [-.48, 0, .48]
        keys = [path_from_key(row['biome']) for row in points]
        assert keys[1] == name and len(set(keys)) == 3
        shared = root/'common/src/main/resources/data/immersiveastra'
        for key in (keys[0],keys[2]):
            assert key.startswith(name+'_')
            for loader in ['forge','neoforge']:
                platform = root/loader/'src/main/resources/data/immersiveastra'
                tag = json.loads((platform/f'tags/worldgen/biome/planet_mining/{name}.json').read_text())
                assert {row['id'] for row in tag['values']} == {'immersiveastra:'+k for k in keys}
                base = platform if name == 'europa' else shared
                section = json.loads((base/f'worldgen/biome/{key}.json').read_text())
                assert 'immersiveastra:weather_outcrop' in section['features'][9]
                if name == 'europa':
                    original = json.loads((base/'worldgen/biome/europa.json').read_text())
                    assert section['spawners'] == original['spawners']
                    assert all(set(a).issubset(b) for a,b in zip(original['features'],section['features'], strict=True))
                    europa = json.loads((base/'dimension/europa.json').read_text())['generator']
                    assert europa['biome_source'] == regions
                    assert europa['settings'] == ('immersiveastra:europa_ocean' if loader == 'forge' else 'immersiveastra:europa')
                else:
                    assert section['spawners'] == {}
        assert load('worldgen/noise_settings/'+name)['noise_router']['temperature']['noise'] == 'immersiveastra:'+name
    dim = load('dimension_type/' + path_from_key(dimension['type']))
    biome = load('worldgen/biome/' + name)
    settings = load('worldgen/noise_settings/' + path_from_key(config['settings']))
    climate = load('planet_climate/immersiveastra/' + name)
    assert climate == {'temperature': 'hot' if name == 'io' else 'cold', 'oxygen': False}
    assert settings['disable_mob_generation'] and not settings['aquifers_enabled'] and not settings['ore_veins_enabled']
    assert not biome['carvers'] and not biome['has_precipitation']
    if name == 'europa':
        assert {mob['type'] for mob in biome['spawners']['monster']} == {
            'immersiveastra:europa_giant_krill', 'immersiveastra:europa_super_jellyfish'}
    else:
        assert not biome['spawners']
    assert (dim['min_y'], dim['height']) == (settings['noise']['min_y'], settings['noise']['height'])
    assert dim['height'] == 256 and not dim['bed_works'] and not dim['respawn_anchor_works']
    if name == 'europa':
        assert settings['default_fluid']['Name'] == 'minecraft:water' and settings['sea_level'] == 50
        assert settings['noise_router']['temperature']['noise'] == 'immersiveastra:europa'
        assert settings['noise_router']['initial_density_without_jaggedness']['min_inclusive'] == -40
        settings = load('worldgen/noise_settings/europa')  # NeoForge's existing dry profile
    assert settings['default_fluid']['Name'] == 'minecraft:air'
    if name in orbit:
        assert dim['min_y'] == 0 and not dim['has_skylight']
        assert settings['noise_router']['final_density'] == -1
        assert [i for i,f in enumerate(biome['features']) if f] == [4]
        for feature in biome['features'][4]:
            placed = load('worldgen/placed_feature/' + path_from_key(feature))
            configured = load('worldgen/configured_feature/' + path_from_key(placed['feature']))
            assert not placed['placement'] and configured == {'type': 'immersiveastra:outer_orbit', 'config': {}}
    else:
        assert dim['min_y'] == -64 and dim['has_skylight']
        assert [feature for group in biome['features'] for feature in group] == (
            ['immersiveastra:europa_seafloor'] if name == 'europa' else [])
        assert settings['default_block']['Name'] == f'immersiveastra:geo_{name}_02'
        assert f'immersiveastra:geo_{name}_01' in set(members(settings['surface_rule'], 'Name'))
        assert 'minecraft:bedrock' in set(members(settings['surface_rule'], 'Name'))
        surface_noise = set(members(settings['surface_rule'], 'noise'))
        router_noise = set(members(settings['noise_router'], 'noise'))
        for custom in surface_noise | router_noise:
            if custom.startswith('immersiveastra:'):
                assert Path(path_from_key(custom)).name == name
                params = load('worldgen/noise/' + path_from_key(custom))
                assert set(params) == {'firstOctave', 'amplitudes'} and params['amplitudes'][0] > 0
        assert f'immersiveastra:{name}' in surface_noise & router_noise
        density = settings['noise_router']['final_density']['argument']
        # Vertical term is monotone and the clipped relief cannot create unsupported pillars or sky islands.
        gradient, relief = density['argument1'], density['argument2']
        assert gradient['type'] == 'minecraft:y_clamped_gradient' and relief['type'] == 'minecraft:clamp'
        slope = (gradient['to_value'] - gradient['from_value']) / (gradient['to_y'] - gradient['from_y'])
        assert slope < 0
        low = gradient['from_y'] - (gradient['from_value'] + relief['min']) / slope
        high = gradient['from_y'] - (gradient['from_value'] + relief['max']) / slope
        assert dim['min_y'] + 80 < low < high < dim['min_y'] + dim['height'] - 40
        print(f'{name}: land surface bounded by y={low:.0f}..{high:.0f}')

for file in source.joinpath('worldgen/noise').glob('*.json'):
    if file.stem in name_order:
        assert file in data_paths
print(f'{len(data_paths)} referenced JSON files, {len(routes)} distinct chart entries, 10 new destinations')
