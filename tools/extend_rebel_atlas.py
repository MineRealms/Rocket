"""Extend an existing Forge 1.20.1 atlas_jump test atlas without renumbering its links.

Use a saved survey copy of the SAME world after /locate structure and loading
both sites. Pass the two X/Z pairs reported by /locate, not the yard centres.
With the target closed, run:
  uv run --with nbtlib python tools/extend_rebel_atlas.py SAVE SURVEY --prison X Z --mountain X Z
For an already issued guide, hold volume one and run /function atlas:refresh_rebel_routes.
The script never writes player data or copies chunks from the survey.
"""
import argparse
import ast
import io
import json
import re
import zlib
from pathlib import Path

import nbtlib as n


def read_start(world, x, z, name):
    cx, cz = x // 16, z // 16
    with (world/'region'/f'r.{cx//32}.{cz//32}.mca').open('rb') as f:
        f.seek(4 * (cx % 32 + 32 * (cz % 32)))
        sector = int.from_bytes(f.read(3),'big')
        if not sector:
            raise ValueError(f'{name} has not generated at {x} {z}')
        f.seek(4096*sector)
        size = int.from_bytes(f.read(4),'big')
        if f.read(1)!=bytes([2]):
            raise ValueError('Expected zlib-compressed 1.20.1 region')
        chunk = n.File.parse(io.BytesIO(zlib.decompress(f.read(size - 1))))
    return chunk['structures']['starts']['bandfolk:'+name]['Children'][0]


def landing(piece, prison):
    x1, y, z1, x2, _, z2 = map(int, piece["BB"])
    span = 62 if prison else 40
    if x2 - x1 != span or z2 - z1 != span:
        raise ValueError("Unexpected stronghold dimensions")
    # Inside the gate, looking between the gun and the vehicle. The mountain
    # approach is five blocks clear of the patrol lane, facing all three ports.
    quarter = ["NONE", "CLOCKWISE_90", "CLOCKWISE_180", "COUNTERCLOCKWISE_90"].index(piece["rotation"])
    dx, dz = 0, -19
    for _ in range(quarter):
        dx, dz = -dz, dx
    return (x1 + span // 2 + dx + .5, y + 5, z1 + span // 2 + dz + .5,
            quarter * 90 - (16 if prison else 0), 3)


def compact(value):
    return json.dumps(value, ensure_ascii=False, separators=(",", ":"))


def update(target, survey, prison, mountain):
    seeds = [n.load(path / "level.dat")["Data"]["WorldGenSettings"]["seed"] for path in (target, survey)]
    if seeds[0] != seeds[1]:
        raise ValueError("The survey and target seeds differ")
    matches = list((target / "datapacks").glob("*/data/atlas/functions/dispatch.mcfunction"))
    if len(matches) != 1:
        raise ValueError("Expected exactly one unpacked atlas_jump guide")
    dispatch = matches[0]
    functions = dispatch.parent
    books = functions / "books.mcfunction"
    lines = dispatch.read_text(encoding="utf8").splitlines()
    links = {name: int(number) for number, name in re.findall(
        r"atlas_jump matches (\d+) run function atlas:go/(\w+)", "\n".join(lines))}
    reset = "scoreboard players set @s atlas_jump 0"
    if reset not in lines or "city" not in links or "frontier_research_outpost" not in links:
        raise ValueError("Expected city and research links in the existing atlas")
    volumes = books.read_text(encoding="utf8").splitlines()
    first = next(i for i, line in enumerate(volumes) if "一 · 城邦与文明" in line)
    before, rest = volumes[first].split("pages:", 1)
    pages, after = rest.rsplit("]}", 1)
    existing = ast.literal_eval(pages + "]")
    heading = "反叛者据点\n"
    if json.loads(existing[0])["extra"][0]["text"] == heading:
        existing.pop(0)
    if len(existing) >= 100:
        raise ValueError("No free page in volume one")
    entries = [{"text": heading, "bold": True, "color": "dark_blue"},
               {"text": "点击绿字前往\n\n", "color": "dark_gray"}]

    def link(name, label, hint):
        entries.append({"text": label + "\n", "color": "dark_green", "underlined": True,
                        "clickEvent": {"action": "run_command", "value": f"/trigger atlas_jump set {links[name]}"}})
        if hint:
            entries.append({"text": hint + "\n\n", "color": "dark_gray"})

    outputs = {}
    for name, coords, label, hint in [
            ("rebel_prison", prison, "反叛者牢狱", "中庭机枪与装甲车"),
            ("mountain_base", mountain, "山体基地", "三处火力点与巡逻车")]:
        spot = landing(read_start(survey, *coords, name), name == "rebel_prison")
        if name not in links:
            links[name] = max(links.values()) + 1
            lines.insert(lines.index(reset),
                         f"execute if score @s atlas_jump matches {links[name]} run function atlas:go/{name}")
        dest = " ".join(map(str, spot))
        outputs[functions / "go" / (name + ".mcfunction")] = (
            "execute in minecraft:overworld run tp @s " + dest + "\n"
            + "title @s actionbar " + compact({"text": label, "color": "aqua"}))
        print(name, links[name], dest)
        link(name, label, hint)
    link("frontier_research_outpost", "边境研究所", "")
    link("city", "返回城邦广场", "")
    pages = [compact({"text": "", "extra": entries})] + existing
    snbt = "[" + ",".join("'" + pg.replace("\\", "\\\\").replace("'", "\\'") + "'" for pg in pages) + "]"
    volumes[first] = before + "pages:" + snbt + "}" + after
    outputs[books] = "\n".join(volumes)
    outputs[dispatch] = "\n".join(lines)
    outputs[functions.parent / "item_modifiers" / "rebel_routes.json"] = compact({
        "function": "minecraft:set_nbt", "tag": "{resolved:0b,pages:" + snbt + "}"})
    outputs[functions / "refresh_rebel_routes.mcfunction"] = (
        'execute if entity @s[nbt={SelectedItem:{id:"minecraft:written_book",'
        'tag:{author:"Astra",title:"一 · 城邦与文明"}}}] run item modify entity @s weapon.mainhand atlas:rebel_routes')
    for path, body in outputs.items():
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(body + "\n", encoding="utf8", newline="\n")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("target", type=Path)
    parser.add_argument("survey", type=Path)
    parser.add_argument("--prison", type=int, nargs=2, required=True)
    parser.add_argument("--mountain", type=int, nargs=2, required=True)
    args = parser.parse_args()
    update(args.target, args.survey, args.prison, args.mountain)
