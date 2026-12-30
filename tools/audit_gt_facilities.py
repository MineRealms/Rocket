# Cross-check IA controllers in two eco fixture logs against their shipped block models.
import argparse
from collections import Counter
import csv
import json
from pathlib import Path
import re
from zipfile import ZipFile


def canonical(name):
    # Only aliases known to differ between the loaders. Do not conflate Neo's legacy pads.
    if name in {f'gt_{size}_launch_pad' for size in ('proto', 'light', 'medium', 'heavy')}:
        return name[3:]
    if name.startswith('station_'):
        return name.removesuffix('_controller')
    return name


def controller_ids(log):
    text = log.read_text(encoding='utf-8', errors='replace')
    matches = re.findall(r'IA_GT_CONTROLLERS ([a-z0-9_,]+)', text)
    if len(matches) != 1 or 'IA_ECO_COMPLETE failures=0' not in text or 'IA_ECO_FAIL' in text:
        raise ValueError(f'{log}: expected one completed, passing eco fixture')
    names = matches[0].split(',')
    ids = {canonical(name): name for name in names}
    if len(ids) != len(names):
        raise ValueError(f'{log}: ambiguous controller alias')
    return ids


def info(jar, name):
    root = 'assets/immersiveastra/'
    block = json.loads(jar.read(root + 'blockstates/' + name + '.json'))
    paths = {entry['model'] for entry in block['variants'].values()}
    if len(paths) != 1:
        raise ValueError(f'{name}: inspect the directional models separately')
    path = paths.pop()
    seen = set()
    while path.startswith('immersiveastra:'):
        if path in seen:
            raise ValueError(f'{name}: cyclic model parent')
        seen.add(path)
        model = json.loads(jar.read(root + 'models/' + path.split(':')[1] + '.json'))
        path = model.get('parent', '')
    variants = model.get('variants', {})
    choices = [v['model'] for v in variants.values()] or [model]
    fronts = {m['textures'].get('overlay_front', m['textures'].get('north')) for m in choices}
    if not fronts or None in fronts:
        raise ValueError(f'{name}: missing front texture')
    base = min(fronts, key=lambda x: (len(x), x))
    return base, len(fronts)


def main():
    cli = argparse.ArgumentParser(description="Compare GT controller registrations and front textures.")
    for loader in ('forge', 'neo'):
        cli.add_argument(loader + '_log', type=Path)
        cli.add_argument(loader + '_jar', type=Path)
    cli.add_argument('--csv', type=Path)
    args = cli.parse_args()
    rows = {}
    header = ['family_id']
    for loader in ('forge', 'neo'):
        ids = controller_ids(getattr(args, loader + '_log'))
        if rows and set(rows) != set(ids):
            raise ValueError(f'Controller differences: {sorted(set(rows) ^ set(ids))}')
        header.extend(loader + '_' + suffix for suffix in ('id', 'front', 'distinct_fronts'))
        with ZipFile(getattr(args, loader + '_jar')) as jar:
            counts = Counter()
            for key, name in sorted(ids.items()):
                texture, total = info(jar, name)
                counts['multiple' if total > 1 else 'single'] += 1
                if texture.startswith('gtceu:block/multiblock/assembly_line/'):
                    counts['assembly_line'] += 1
                rows.setdefault(key, [key]).extend([name, texture, total])
            print(loader, len(ids), dict(counts))
    print('different front texture paths:', sum(r[2] != r[5] for r in rows.values()))
    if args.csv:
        with args.csv.open('w', encoding='utf-8', newline='') as file:
            data = csv.writer(file, lineterminator='\n')
            data.writerow(header)
            data.writerows(rows.values())


if __name__ == '__main__':
    main()
