"""Build three additional isolated fixtures to check GT/native orientation agreement."""
import json
import time
import gzip

from launch_complex_suite import ROOT, operate
from launch_foundation_suite import request, srg


def position_methods():
    mapping = ROOT / 'forge-1.20.1-47.4.29-mdk/.gradle/mavenizer/repo/net/minecraft/mappings_official/1.20.1-20230612.114412/mappings_official-1.20.1-20230612.114412-map2srg.tsrg.gz'
    wanted = {
        ('net/minecraft/core/Vec3i', 'getX', '()I'),
        ('net/minecraft/core/Vec3i', 'getY', '()I'),
        ('net/minecraft/core/Vec3i', 'getZ', '()I'),
        ('net/minecraft/core/Direction', 'getStepX', '()I'),
        ('net/minecraft/core/Direction', 'getStepZ', '()I'),
        ('net/minecraft/core/BlockPos', 'relative', '(Lnet/minecraft/core/Direction;I)Lnet/minecraft/core/BlockPos;'),
        ('net/minecraft/core/BlockPos', 'above', '(I)Lnet/minecraft/core/BlockPos;'),
    }
    result = {}
    with gzip.open(mapping, 'rt', encoding='utf-8') as stream:
        owner = None
        for line in stream:
            row = line.split()
            if not line.startswith('\t'):
                owner = row[0]
            elif not line.startswith('\t\t') and len(row) == 3 and (owner, row[0], row[1]) in wanted:
                result[row[0]] = row[2]
    assert len(result) == len(wanted), result
    return result


def orientation(action, facing):
    code = (ROOT / 'tools/probes/launch_orientation.java').read_text('utf-8')
    for name in ('x', 'y', 'z'):
        code = code.replace('cell.' + name + '()', 'cell.probe_' + name + '()')
    code = code.replace('.getParts().size()', '.getParts().probe_size()')
    special = position_methods()
    for name in special:
        code = code.replace('.' + name + '(', '.position_' + name + '(')
    code = srg(code)
    for name, mapped in special.items():
        code = code.replace('.position_' + name + '(', '.' + mapped + '(')
    for name in ('x', 'y', 'z', 'size'):
        code = code.replace('probe_' + name + '()', name + '()')
    response = request('exec', {'code': code, 'args': [action, facing]})
    if not response.get('ok'):
        raise RuntimeError(json.dumps(response))
    return json.loads(response['result']['result'].rsplit('  [', 1)[0])


def main():
    results = []
    try:
        for facing in ('EAST', 'SOUTH', 'WEST'):
            orientation('prepare', facing)
            deadline = time.monotonic() + 60
            while time.monotonic() < deadline:
                state = orientation('build', facing)
                if state.get('commissioned') and state.get('liftSupport'):
                    break
                time.sleep(1)
            else:
                raise AssertionError(state)
            assert state['formed'] and state['ports'] == 6, state
            assert all(state[k] for k in ('liftSupport', 'openShaft', 'casingHidden', 'portVisible')), state
            results.append(state)
            print(json.dumps(state), flush=True)
        (ROOT / '.local-cache/launch-orientations.json').write_text(
            json.dumps(results, indent=2) + '\n', encoding='utf-8')
    finally:
        operate('view')


if __name__ == '__main__':
    main()
