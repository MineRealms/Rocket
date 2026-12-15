"""Inspect both assembled IA mods, the shipped shaderpack and the art-only studies. Python 3.10+."""
import json
from pathlib import Path
import re
import struct
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
DATA = 'data/immersiveastra/celestial/environments.json'
GLSL = 'assets/immersiveastra/shaders/include/planet_sky.glsl'
ORBIT = 'assets/immersiveastra/shaders/include/station_sky.glsl'
SKY = (ROOT / 'forge/src/main/resources' / ORBIT).read_text(encoding='utf8')
PROFILES = json.loads((ROOT / 'forge/src/main/resources' / DATA).read_text(encoding='utf8'))['dimensions']
ART = ROOT / 'art/planetary58'


def release(folder):
    paths = [p for p in (ROOT / folder / 'build/libs').glob('immersiveastra-*.jar')
             if not p.stem.endswith(('-unobfuscated', '-sources', '-javadoc', '-dev'))]
    return max(paths, key=lambda p: p.stat().st_mtime)


def check(jar):
    with ZipFile(jar) as z:
        names = set(z.namelist())
        assert json.loads(z.read(DATA))['dimensions'] == PROFILES
        assert 'test/PlanetProbe.class' not in names
        for cls in ['PlanetEnvironment', 'PlanetLightmapMixin', 'PlanetDetectorMixin',
                    'PlanetGasRecipes', 'GtcaElevatorTakeoverMixin', 'PlanetAtmospheres']:
            assert any(n.endswith('/' + cls + '.class') for n in names), cls
        registered = set()
        for name in names:
            if name.endswith('.mixins.json'):
                obj = json.loads(z.read(name))
                for kind in ('mixins', 'client'):
                    registered.update(obj.get(kind, []))
        assert {'PlanetLightmapMixin', 'PlanetDetectorMixin', 'GtcaElevatorTakeoverMixin'} <= registered
        assert z.read(GLSL).replace(b'\r\n', b'\n') == (ROOT / 'forge/src/main/resources' / GLSL).read_bytes().replace(b'\r\n', b'\n')
        assert z.read(ORBIT).decode('utf8').replace('\r\n', '\n') == SKY
        print(jar.name, 'environment data, mixins and shader OK')


def main():
    assert len(PROFILES) == 17
    assert len({(p['sky'], p['fog'], p['sun']) for p in PROFILES.values()}) == 17
    for p in PROFILES.values():
        assert 0 <= sum(p['gases'].values()) <= 1.000001
        assert 0 <= p['transmission'] <= 1 and p['spinHours'] != 0
    for folder in ('forge', 'neoforge/versions/1.21.1-neoforge'):
        check(release(folder))
    with ZipFile(ROOT / 'forge/libs/shaderpacks/RocketFlow_ROCKET.zip') as z:
        assert z.testzip() is None
        assert z.read('shaders/lib/rocket/station_sky.glsl').decode('utf8').replace('\r\n', '\n') == SKY
        assert 'astraOrbitEarth(' in SKY and 'texture(AstraEarthMap' not in SKY
        assert b'ROCKET_ORBIT_TARGET_GUARD' in z.read('shaders/program/composite5.glsl')
        deferred = z.read('shaders/program/deferred1.glsl')
        assert deferred.count(b'ROCKET_WINDOW_SKY') == 1
        assert deferred.index(b'astraStationSky(windowRay)') < deferred.index(b'// End of Actual Sky')
        assert any(row.startswith('entity.52010=') and 'immersiveastra:orbital_ferry' in row.split()
                   for row in z.read('shaders/entity.properties').decode('utf8').splitlines())
        assert len(z.namelist()) == len(set(z.namelist()))
        joined = b'\n'.join(z.read(n) for n in z.namelist() if n.endswith(('.fsh', '.glsl', '.vsh')))
        for key in (b'AstraPlanetDaylight', b'AstraPlanetSunDirection', b'astraGiantBody', b'ASTRA_PLANET_ENVIRONMENT'):
            assert key in joined, key
    for folder in ('machines', 'relics'):
        paths = list((ART / folder).glob('*.glb'))
        assert len(paths) == 4, folder
        for path in paths:
            data = path.read_bytes()
            assert struct.unpack('<4sII', data[:12]) == (b'glTF', 2, len(data))
            scene = json.loads(data[20:20+struct.unpack('<I', data[12:16])[0]])
            assert scene['meshes'] and scene['scenes'][0]['nodes']
    for md in (ROOT / 'docs').rglob('58-*.md'):
        for link in re.findall(r'\]\(([^)]+)\)', md.read_text(encoding='utf8')):
            if not link.startswith(('http', '#')):
                assert (md.parent / link.partition('#')[0]).exists(), link
    print('17 profiles, RocketFlow, eight GLBs and local 58-* references OK')


if __name__ == '__main__':
    main()
