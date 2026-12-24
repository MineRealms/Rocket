"""North-facing UV ground datum. X/Z are cell centres, Y is the lower face.

The existing machine and installed platform stay separate from the proposed
industrial superstructure. The palette is for design review, not registry IDs.
"""
from collections import Counter, deque
from itertools import product
from pathlib import Path
import argparse
import json

import structure

LANES = tuple((x, z) for x in (-9, -3, 3, 9) for z in (-4, 4))
CONTROLLER = (-3, 1, -16)
PANELS = tuple((x + 2, 9, z * 2) for x, z in LANES)


def terminal():
    """ElevatorTerminalLayout.GROUND with its 33x33 floor centred at (0,0)."""
    out = {}
    for x, z in product(range(-16, 17), repeat=2):
        out[x, 0, z] = 'steel', 'GT | Base plate'
        if max(abs(x), abs(z)) != 16:
            continue
        span = abs(z if abs(x) == 16 else x)
        for y in range(1, 6):
            if y <= 3 and span <= (2 if z == -16 else 1):
                continue
            if (x, y, z) == CONTROLLER:
                out[x, y, z] = 'controller', 'GT | Controller'
            elif y in (2, 3) and 5 <= span <= 14:
                out[x, y, z] = 'port', 'GT | Replaceable hatch positions'
            else:
                out[x, y, z] = 'steel', 'GT | Casing'
    counts = Counter(m for m, _ in out.values())
    if counts != {'steel': 1526, 'port': 160, 'controller': 1}:
        raise ValueError(f'Unexpected GROUND layout: {counts}')
    return out


def access():
    """ElevatorGroundAccess.install: outer ring, landings, spine and ladder."""
    out = {}
    for x, z in product(range(-16, 17), repeat=2):
        if max(abs(x), abs(z)) >= 12 or 7 <= abs(z) <= 11 or z in (0, 1):
            out[x, 8, z] = 'grate', 'Access | Walkable deck'
    for y in range(1, 10):
        out[0, y, -14] = 'steel', 'Access | Ladder backing'
        out[0, y, -13] = 'ladder', 'Access | Ladder'
        if 3 <= y <= 6:
            for x in (-1, 1):
                out[x, y, -13] = 'steel', 'Access | Ladder backing'
    for pos in PANELS:
        out[pos] = 'panel', 'Access | Boarding panels'
    return out


def protected(x, y, z):
    if y >= 9 and abs(x) <= 11 and abs(z) <= 6:
        return 'car and cable sweep'
    if 9 <= y <= 12 and max(abs(x), abs(z)) <= 16:
        return 'boarding level'
    if 1 <= y <= 3 and min(abs(x), abs(z)) <= 2 and max(abs(x), abs(z)) >= 16:
        return 'door approach'
    if 1 <= y <= 4 and max(abs(x), abs(z)) == 17 and min(abs(x), abs(z)) <= 16:
        return 'exterior service face'
    if x == 0 and z == -13:
        return 'ladder shaft'
    if 13 <= abs(x) <= 23 and -26 <= z <= -21 and 5 <= y <= 14:
        return 'winch recess'
    return None


def proposal():
    out = {}

    def put(x, y, z, material, group):
        point = (x, y, z)
        reason = protected(*point)
        if reason or point in out:
            raise ValueError(f'{point}: {group} overlaps {reason or out[point]}')
        out[point] = material, group

    structure.build(put)
    return out


def cells():
    result = terminal()
    for part in (access(), proposal()):
        overlap = result.keys() & part.keys()
        if overlap:
            raise ValueError(f'Existing terminal or platform obstructed at {min(overlap)}')
        result.update(part)
    return result


def audit(blocks):
    """Flood fill the foundation and check walking access to all eight panels."""
    remaining = set(blocks)
    todo = deque(p for p in remaining if p[1] == 0)
    remaining.difference_update(todo)
    while todo:
        x, y, z = todo.popleft()
        for p in ((x-1,y,z), (x+1,y,z), (x,y-1,z), (x,y+1,z), (x,y,z-1), (x,y,z+1)):
            if p in remaining:
                remaining.remove(p)
                todo.append(p)
    if remaining:
        raise ValueError(f'{len(remaining)} disconnected cells, first: {min(remaining)}')
    paths = {(x,z) for x,y,z in blocks if y == 8 and (x,9,z) not in blocks
             and (x,10,z) not in blocks and max(abs(x), abs(z)) <= 16}
    reached = {(0,-13)}
    todo = deque(reached)
    while todo:
        x, z = todo.popleft()
        for p in ((x-1,z), (x+1,z), (x,z-1), (x,z+1)):
            if p in paths and p not in reached:
                reached.add(p)
                todo.append(p)
    for x, _, z in PANELS:
        if (x-1,z) not in reached:
            raise ValueError(f'Cannot reach panel at {x}, {z} from the ladder')
    for x in range(-23, 24):
        if abs(x) < 13:
            continue
        for z in range(-26, -20):
            if (x,4,z) not in blocks or (x,15,z) not in blocks:
                raise ValueError(f'Missing winch pedestal or cap at {x}, {z}')
        if not all((x,y,-20) in blocks for y in range(5,15)):
            raise ValueError(f'Missing winch backplate at {x}')


def blueprint(blocks):
    """Lossless X runs: [x_first, x_last_inclusive, y, z, material, group]."""
    runs = []
    for x,y,z in sorted(blocks, key=lambda p: (p[1], p[2], p[0])):
        attrs = [y, z, *blocks[x,y,z]]
        if runs and runs[-1][1] == x-1 and runs[-1][2:] == attrs:
            runs[-1][1] = x
        else:
            runs.append([x, x, *attrs])
    return {'format': 'uv-study-v1', 'front': 'north', 'controller': CONTROLLER,
            'panels': PANELS, 'tracks_xz': LANES, 'counts': Counter(m for m,_ in blocks.values()),
            'runs': runs}


if __name__ == '__main__':
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('--out', type=Path, help='Optional review blueprint, not an in-game resource')
    args = cli.parse_args()
    blocks = cells()
    audit(blocks)
    added = proposal()
    print('Core', len(terminal()), 'Access', len(access()), 'Additional', len(added), 'Total', len(blocks))
    print('Additional materials:', Counter(m for m,_ in added.values()))
    print('Bounds:', [(min(axis), max(axis)) for axis in zip(*blocks)])
    print('Eight paths, both winch pockets, sweeps, ports and foundations checked.')
    if args.out:
        args.out.parent.mkdir(exist_ok=True, parents=True)
        args.out.write_text(json.dumps(blueprint(blocks), separators=(',', ':')) + '\n', encoding='utf-8')
