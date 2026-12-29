"""Check the two full-pack CatalogAudit outputs. Paths are the server working directories."""
from argparse import ArgumentParser
from collections import Counter
from pathlib import Path
import csv
import json
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]


def read_dump(folder):
    entities = {}
    for line in (folder / "entities.tsv").read_text(encoding="utf-8").splitlines():
        key, category, impl, mob, enemy, health, title = line.split("|")
        if mob != "true" or key in entities or float(health) <= 0:
            raise ValueError(f"invalid entity {line}")
        entities[key] = category, impl, enemy, float(health), title
    spawns = Counter(tuple(row.split("|")) for row in
                     (folder / "spawns.tsv").read_text(encoding="utf-8").splitlines())
    for key, biome, low, high in spawns:
        if key not in entities or not 0 < int(low) <= int(high):
            raise ValueError(f"invalid spawn {key} in {biome}")
    return entities, spawns


def tables(loader):
    paths = [ROOT / loader, ROOT / "common"]
    paths.extend((ROOT / loader / ("addons" if loader == "neoforge" else "")).glob("astra-*"))
    result = {}
    for base in paths:
        for file in (base / "src/main/resources/data").glob("*/loot_table*/entities/*.json"):
            result[file.parents[2].name + ":" + file.stem] = json.loads(file.read_text(encoding="utf-8-sig"))
    return result


def names(loader, locale):
    neo = loader == "neoforge"
    base = ROOT / loader
    main = base / "versions/1.21.1-neoforge" if neo else base
    projects = [main, *(base / ("addons" if neo else "")).glob("astra-*")]
    labels = {}
    for project in projects:
        for jar in (project / "build/libs").glob("*.jar"):
            if jar.stem.endswith(("-sources", "-dev", "-javadoc", "-unobfuscated")):
                continue
            with ZipFile(jar) as archive:
                for path in archive.namelist():
                    if path.endswith(f"/lang/{locale}.json"):
                        labels.update(json.loads(archive.read(path)))
    return labels


def compare(forge, neo):
    left, a = read_dump(forge)
    right, b = read_dump(neo)
    if len(left) < 83 or left != right:
        raise ValueError(f"registry drift: {sorted(set(left.items()) ^ set(right.items()))}")
    if not a or not b:
        raise ValueError("empty spawn table")
    # A scout is only injected where the loaded pack supplies a chicken entry.
    allowed = ("bandfolk:rebel", "minecraft:grove", "1", "1")
    diff = (a - b) + (b - a)
    if diff and not (diff == Counter({allowed: 1}) and a[allowed] == 1):
        raise ValueError(f"spawn drift: {diff}")
    f, n = tables("forge"), tables("neoforge")
    if set(f) != set(n):
        raise ValueError(f"loot table drift: {sorted(set(f) ^ set(n))}")
    if not all(k in left for k in f):
        raise ValueError(f"loot for unknown mobs: {set(f) - set(left)}")
    return left, a, b, f


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("forge", type=Path)
    parser.add_argument("neo", type=Path)
    parser.add_argument("--csv", type=Path)
    parser.add_argument("--check-jars", action="store_true", help="Require all release jar translations")
    args = parser.parse_args()
    entries, a, b, loot = compare(args.forge, args.neo)
    zh = names("forge", "zh_cn")
    if args.check_jars:
        for loader in ("forge", "neoforge"):
            for lang in ("zh_cn", "en_us"):
                labels = names(loader, lang)
                missing = [v[-1] for v in entries.values() if not labels.get(v[-1])]
                if missing:
                    raise ValueError(f"{loader} {lang}: {missing}")
    print(f"PASS mobs={len(entries)} entity_loot={len(loot)} spawns={a.total()}/{b.total()}")
    if a != b:
        print("Pack difference: bandfolk:rebel in minecraft:grove only on Forge")
    if args.csv:
        with args.csv.open("w", encoding="utf-8-sig", newline="") as out:
            writer = csv.writer(out)
            writer.writerow(["名称", "实体 ID", "分类", "运行类", "Enemy 接口", "生命值", "翻译键",
                             "Forge 刷怪条目", "NeoForge 刷怪条目", "独立掉落表"])
            for key in sorted(entries):
                writer.writerow([zh.get(entries[key][-1], ""), key, *entries[key], *[sum(v for k, v in rows.items() if k[0] == key)
                                                      for rows in (a, b)], key in loot])


if __name__ == "__main__":
    main()
