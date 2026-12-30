"""Check IA's language tables as packaged by each loader, not only source fragments."""
import argparse
import json
from pathlib import Path
import re
import subprocess
import sys
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
LANGUAGES = ('en_us', 'zh_cn')
CALL = re.compile(r'\b(?:Component\.translatable(?:WithFallback)?|I18n\.get)\s*\(\s*"([a-z0-9_./:-]+)"\s*(?=[,)])', re.I)
FORMAT = re.compile(r'%(?:(\d+)\$)?([sd%])')
CHINESE = re.compile(r'[\u3400-\u9fff]')


def arguments(value):
    indexes = set()
    index = 0
    for position, marker in FORMAT.findall(value):
        if marker != '%':
            if not position:
                index += 1
            indexes.add(int(position) if position else index)
    return indexes


def audit(loader, jars, verbose):
    translations = {lang: {} for lang in LANGUAGES}
    problems = []
    for jar in jars:
        with ZipFile(jar) as archive:
            for name in archive.namelist():
                match = re.fullmatch(r'assets/[^/]+/lang/(en_us|zh_cn)\.json', name)
                if not match:
                    continue
                table = translations[match[1]]
                for key, value in json.loads(archive.read(name)).items():
                    if key.startswith('_'):
                        continue
                    if key in table and table[key] != value:
                        problems.append(f'{name}: conflicting definitions of {key}')
                    if not isinstance(value, str):
                        problems.append(f'{name}: not text: {key}')
                        continue
                    table[key] = value
    en, zh = translations.values()
    if not en:
        problems.append('Empty language table')
    for key in sorted(zh.keys() ^ en.keys()):
        problems.append(f'{"en_us" if key in zh else "zh_cn"} missing {key}')
    for key in sorted(zh.keys() & en.keys()):
        if arguments(zh[key]) != arguments(en[key]):
            problems.append(f'arguments: {key} {en[key]!r} / {zh[key]!r}')
        if verbose and CHINESE.search(en[key]):
            print('Review English:', key, en[key])
    # String concatenations, IDs, log lines and command syntax need separate review.
    paths = ['common/src/main/java', loader + '/src/main/java']
    grep = subprocess.run(['git', 'grep', '--untracked', '-n', '-E', r'Component\.translatable|I18n\.get|Component\.literal', '--', *paths],
                          cwd=ROOT, stdout=subprocess.PIPE)
    if grep.returncode not in (0, 1):
        raise RuntimeError('git grep failed')
    typed = set()
    for line in grep.stdout.decode('utf-8').splitlines():
        path, number, source = line.split(':', 2)
        if path.endswith(('Tests.java', 'Fixture.java', 'Verification.java')):
            continue
        if verbose and re.search(r'Component\.literal\(\s*"[^"]*(?:[\u3400-\u9fff]|[A-Za-z]{3,} )', source):
            print(f'Review literal: {path}:{number} {source.strip()[:150]}')
        for key in CALL.findall(source):
            if key.startswith(('ia.', 'astra.', 'immersiveastra.', 'ia_', 'bandfolk.crew.mood.', 'bandfolk.crew.emotion.', 'itemGroup.immersiveastra.', 'item.immersiveastra.',
                               'block.immersiveastra.', 'entity.immersiveastra.', 'key.immersiveastra.')):
                typed.add(key)
    for key in sorted(typed - en.keys() - zh.keys()):
        problems.append(f'no translation: {key}')
    print(f'{loader}: en_us={len(en)} zh_cn={len(zh)} direct references={len(typed)} errors={len(problems)}')
    for problem in problems:
        print(problem)
    return bool(problems)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('loader', choices=['forge', 'neoforge'])
    parser.add_argument('jars', nargs='+', type=Path)
    parser.add_argument('--review', action='store_true', help='Also list potential hard-coded display strings')
    opts = parser.parse_args()
    sys.exit(audit(opts.loader, opts.jars, opts.review))
