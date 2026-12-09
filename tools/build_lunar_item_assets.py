"""Generate distinct 32x32 pixel item icons, item models and lunar locales."""
import json
import math
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra"

EDGE = "#14202a"
WHITE = "#dfe7e6"
ALLOY = "#8d9ca3"
DARK = "#33434b"
GOLD = "#d8a13c"
COPPER = "#b9743c"
ORANGE = "#e4682a"
CYAN = "#49b7c9"
BLUE = "#3c6fa8"
GREEN = "#62b56d"
RED = "#b4483f"
CHAR = "#26282d"
GLASS = "#9ad7dd"

NAMES = {
    "c20_stage1": ("C-20 First Stage", "C-20 一级火箭"),
    "c20_stage2": ("C-20 Upper Stage", "C-20 上面级"),
    "c20_capsule": ("C-20 Crew Capsule", "C-20 载人返回舱"),
    "c20_service": ("C-20 Service Module", "C-20 服务舱"),
    "c20_escape": ("C-20 Escape Tower", "C-20 逃逸塔"),
    "c20_kit": ("C-20 Launch Vehicle Kit", "C-20 运载火箭套件"),
    "lunar_transfer_stage": ("Lunar Transfer Stage", "月球转移级"),
    "lunar_lander": ("Lunar Lander", "月球着陆器"),
    "docking_collar": ("Docking Collar", "对接环"),
    "s0_station_core_item": ("S-0 Station Core", "S-0 空间站核心舱"),
    "s0_station_kit": ("S-0 Station Deployment Kit", "S-0 空间站部署套件"),
    "hv_life_support": ("HV Life Support Unit", "HV 生命保障装置"),
    "hv_thermal_shield": ("HV Ablative Heat Shield", "HV 烧蚀热盾"),
    "hv_eva_kit": ("HV EVA Pressure Suit", "HV 舱外宇航服"),
    "lunar_sample": ("Lunar Sample", "月球样本"),
    "lunar_data": ("Lunar Mission Data", "月球任务数据"),
    "hv_crew_certificate": ("Crew Certification", "乘员认证"),
    "hv_vacuum_certificate": ("Vacuum Certification", "真空环境认证"),
    "s0_station_frame": ("Station Frame", "空间站框架"),
}


def rect(d, box, fill, outline=EDGE):
    d.rectangle(box, fill=fill, outline=outline, width=1)


def poly(d, points, fill, outline=EDGE):
    d.polygon(points, fill=fill, outline=outline, width=1)


def disk(d, box, fill, outline=EDGE):
    d.ellipse(box, fill=fill, outline=outline, width=1)


def line(d, points, fill, width=1):
    d.line(points, fill=fill, width=width)


def rivets(d, points, fill=ALLOY):
    for x, y in points:
        d.point((x, y), fill=fill)


def stage1(d):
    poly(d, [(8, 27), (12, 21), (12, 29)], ALLOY)
    poly(d, [(24, 27), (20, 21), (20, 29)], ALLOY)
    poly(d, [(12, 25), (20, 25), (22, 30), (10, 30)], CHAR)
    poly(d, [(14, 26), (18, 26), (19, 29), (13, 29)], COPPER)
    rect(d, (12, 4, 20, 26), WHITE)
    rect(d, (11, 4, 21, 7), DARK)
    rect(d, (13, 17, 19, 19), ORANGE)
    rect(d, (10, 20, 11, 25), COPPER)
    rect(d, (21, 20, 22, 25), COPPER)
    rivets(d, [(14, 9), (18, 9), (14, 14), (18, 14), (14, 22), (18, 22)])


def stage2(d):
    poly(d, [(16, 2), (20, 9), (12, 9)], WHITE)
    poly(d, [(13, 23), (19, 23), (21, 29), (11, 29)], CHAR)
    poly(d, [(15, 24), (17, 24), (18, 28), (14, 28)], COPPER)
    rect(d, (12, 8, 20, 24), WHITE)
    rect(d, (11, 8, 21, 10), DARK)
    rect(d, (13, 12, 19, 15), BLUE)
    rect(d, (14, 13, 18, 14), CYAN)
    rect(d, (13, 20, 19, 21), ORANGE)
    rivets(d, [(14, 17), (18, 17), (16, 19)])


def capsule(d):
    poly(d, [(16, 3), (24, 20), (8, 20)], WHITE)
    poly(d, [(8, 20), (24, 20), (22, 26), (10, 26)], CHAR)
    line(d, [(10, 21), (22, 21)], ORANGE, 2)
    poly(d, [(13, 11), (19, 11), (20, 16), (12, 16)], DARK)
    rect(d, (14, 12, 18, 15), GLASS)
    rect(d, (14, 17, 18, 20), ALLOY)
    disk(d, (15, 18, 17, 20), GOLD)
    line(d, [(16, 3), (10, 8), (8, 14)], ALLOY)
    line(d, [(16, 3), (22, 8), (24, 14)], ALLOY)


def service(d):
    rect(d, (6, 12, 9, 21), ALLOY)
    rect(d, (23, 12, 26, 21), ALLOY)
    rect(d, (8, 7, 24, 25), ALLOY)
    rect(d, (10, 9, 15, 18), WHITE)
    rect(d, (17, 9, 22, 18), WHITE)
    disk(d, (13, 19, 19, 25), COPPER)
    disk(d, (15, 21, 17, 23), CHAR)
    rect(d, (10, 22, 12, 24), GOLD)
    rect(d, (20, 22, 22, 24), CYAN)
    for x in (7, 25):
        line(d, [(x, 14), (x, 19)], DARK, 2)


def escape(d):
    rect(d, (15, 6, 17, 27), DARK)
    poly(d, [(16, 2), (19, 7), (13, 7)], ORANGE)
    rect(d, (14, 7, 18, 13), WHITE)
    poly(d, [(14, 8), (9, 13), (14, 14)], ALLOY)
    poly(d, [(18, 8), (23, 13), (18, 14)], ALLOY)
    rect(d, (13, 24, 19, 27), CHAR)
    rect(d, (14, 25, 18, 26), GLASS)
    poly(d, [(11, 29), (21, 29), (16, 24)], GOLD)
    rivets(d, [(15, 10), (17, 10), (15, 16), (17, 16)])


def kit(d):
    rect(d, (4, 5, 28, 28), DARK)
    for x in (6, 26):
        line(d, [(x, 7), (x, 26)], ALLOY)
    poly(d, [(16, 7), (18, 12), (14, 12)], WHITE)
    rect(d, (15, 11, 17, 23), WHITE)
    poly(d, [(14, 22), (18, 22), (19, 25), (13, 25)], CHAR)
    poly(d, [(15, 22), (12, 26), (15, 25)], ALLOY)
    poly(d, [(17, 22), (20, 26), (17, 25)], ALLOY)
    for y in (11, 15, 19):
        rect(d, (8, y, 12, y + 1), GOLD if y == 15 else WHITE)
    line(d, [(22, 23), (24, 26), (27, 20)], GREEN, 2)
    rivets(d, [(6, 6), (26, 6), (6, 27), (26, 27)], CYAN)


def transfer(d):
    rect(d, (10, 6, 22, 24), WHITE)
    poly(d, [(11, 23), (15, 23), (16, 29), (10, 29)], CHAR)
    poly(d, [(17, 23), (21, 23), (22, 29), (16, 29)], CHAR)
    poly(d, [(12, 24), (14, 24), (15, 28), (11, 28)], ORANGE)
    poly(d, [(18, 24), (20, 24), (21, 28), (17, 28)], ORANGE)
    poly(d, [(8, 10), (10, 12), (8, 14)], COPPER)
    poly(d, [(24, 10), (22, 12), (24, 14)], COPPER)
    d.point((7, 12), fill=CYAN)
    d.point((25, 12), fill=CYAN)
    rect(d, (12, 12, 20, 15), BLUE)
    rect(d, (13, 13, 19, 14), CYAN)
    rect(d, (12, 19, 20, 21), GOLD)
    rivets(d, [(13, 17), (19, 17), (16, 22)], ALLOY)


def lander(d):
    poly(d, [(10, 10), (22, 10), (25, 14), (25, 20), (22, 24), (10, 24), (7, 20), (7, 14)], GOLD)
    line(d, [(11, 23), (7, 29)], ALLOY, 2)
    line(d, [(21, 23), (25, 29)], ALLOY, 2)
    rect(d, (5, 29, 10, 30), ALLOY)
    rect(d, (22, 29, 27, 30), ALLOY)
    poly(d, [(14, 23), (18, 23), (20, 28), (12, 28)], CHAR)
    poly(d, [(15, 24), (17, 24), (18, 27), (14, 27)], ORANGE)
    rect(d, (11, 14, 14, 17), GLASS)
    rect(d, (18, 14, 21, 17), GLASS)
    line(d, [(16, 10), (16, 5)], ALLOY, 2)
    line(d, [(12, 6), (20, 6)], ALLOY)
    rivets(d, [(9, 16), (23, 16), (12, 22), (20, 22)], DARK)


def collar(d):
    disk(d, (4, 5, 28, 27), ALLOY)
    disk(d, (10, 10, 22, 22), CHAR)
    disk(d, (13, 13, 19, 19), DARK)
    for x, y in [(8, 8), (16, 7), (24, 8), (7, 16), (25, 16), (8, 24), (16, 25), (24, 24)]:
        disk(d, (x - 1, y - 1, x + 1, y + 1), GOLD)
    rect(d, (14, 5, 18, 8), DARK)
    rect(d, (14, 24, 18, 27), DARK)
    rect(d, (4, 14, 7, 18), DARK)
    rect(d, (25, 14, 28, 18), DARK)
    poly(d, [(16, 11), (18, 14), (14, 14)], CYAN)
    poly(d, [(16, 21), (18, 18), (14, 18)], CYAN)


def station_core(d):
    rect(d, (2, 12, 10, 20), BLUE)
    rect(d, (22, 12, 30, 20), BLUE)
    for x in (4, 7, 24, 27):
        line(d, [(x, 12), (x, 20)], CYAN)
    line(d, [(2, 16), (10, 16)], CYAN)
    line(d, [(22, 16), (30, 16)], CYAN)
    rect(d, (14, 7, 18, 11), ALLOY)
    rect(d, (14, 21, 18, 25), ALLOY)
    rect(d, (10, 10, 22, 22), WHITE)
    disk(d, (13, 13, 19, 19), GLASS)
    disk(d, (15, 15, 17, 17), DARK)
    line(d, [(16, 7), (16, 3)], ALLOY, 2)
    line(d, [(13, 4), (19, 4)], ALLOY)


def station_kit(d):
    line(d, [(6, 25), (16, 7)], ALLOY, 2)
    line(d, [(26, 25), (16, 7)], ALLOY, 2)
    line(d, [(9, 19), (23, 19)], ALLOY)
    line(d, [(11, 13), (21, 13)], DARK)
    rect(d, (9, 20, 23, 27), GOLD)
    line(d, [(14, 20), (14, 17), (18, 17), (18, 20)], DARK, 2)
    poly(d, [(16, 4), (20, 10), (18, 10), (18, 14), (14, 14), (14, 10), (12, 10)], CYAN)
    rivets(d, [(11, 23), (21, 23), (16, 25)], DARK)


def life_support(d):
    rect(d, (8, 7, 24, 25), WHITE)
    disk(d, (10, 9, 15, 19), GLASS)
    disk(d, (17, 9, 22, 19), GLASS)
    line(d, [(12, 10), (12, 18)], CYAN)
    line(d, [(19, 10), (19, 18)], CYAN)
    rect(d, (10, 20, 22, 24), DARK)
    rect(d, (11, 21, 13, 23), GREEN)
    rect(d, (15, 21, 17, 23), CYAN)
    rect(d, (19, 21, 21, 23), RED)
    line(d, [(24, 10), (27, 10), (27, 22), (24, 22)], COPPER, 2)


def thermal_shield(d):
    disk(d, (4, 4, 28, 28), ORANGE)
    disk(d, (6, 6, 26, 26), CHAR)
    disk(d, (9, 9, 23, 23), "#3b3837")
    for angle in range(0, 360, 45):
        rad = math.radians(angle)
        line(d, [(16, 16), (16 + 11 * math.cos(rad), 16 + 11 * math.sin(rad))], DARK)
    for x, y in [(11, 11), (21, 11), (11, 21), (21, 21)]:
        disk(d, (x - 1, y - 1, x + 1, y + 1), GOLD)
    disk(d, (14, 14, 18, 18), COPPER)
    rivets(d, [(9, 16), (16, 9), (23, 16), (16, 23)], ORANGE)


def eva_kit(d):
    rect(d, (7, 15, 11, 25), ALLOY)
    rect(d, (21, 15, 25, 25), ALLOY)
    rect(d, (10, 16, 22, 26), WHITE)
    rect(d, (6, 18, 10, 26), WHITE)
    rect(d, (22, 18, 26, 26), WHITE)
    disk(d, (10, 3, 22, 16), WHITE)
    disk(d, (12, 6, 20, 14), DARK)
    rect(d, (13, 7, 19, 13), GLASS)
    rect(d, (13, 18, 19, 23), ORANGE)
    rect(d, (14, 19, 18, 21), CYAN)
    rect(d, (11, 26, 15, 29), ALLOY)
    rect(d, (17, 26, 21, 29), ALLOY)
    d.point((15, 9), fill=WHITE)


def lunar_sample(d):
    rect(d, (12, 5, 20, 27), GLASS)
    rect(d, (13, 12, 19, 25), "#8c8275")
    rect(d, (11, 3, 21, 7), GOLD)
    rect(d, (11, 26, 21, 29), ALLOY)
    rect(d, (13, 15, 19, 20), WHITE)
    rect(d, (13, 16, 19, 17), BLUE)
    poly(d, [(14, 22), (16, 19), (18, 22)], DARK)
    rivets(d, [(15, 4), (18, 4), (15, 28), (18, 28)], CHAR)
    line(d, [(13, 9), (19, 9)], CYAN)


def lunar_data(d):
    rect(d, (12, 6, 20, 27), DARK)
    rect(d, (14, 3, 18, 7), GOLD)
    line(d, [(14, 10), (18, 10), (18, 13), (14, 13)], CYAN)
    line(d, [(14, 16), (18, 16)], CYAN)
    rect(d, (14, 19, 18, 23), ALLOY)
    disk(d, (15, 20, 17, 22), GOLD)
    line(d, [(15, 19), (15, 18)], GOLD)
    line(d, [(17, 19), (17, 18)], GOLD)
    rivets(d, [(14, 25), (18, 25)], BLUE)
    rect(d, (13, 8, 14, 9), GREEN)


def crew_cert(d):
    poly(d, [(5, 5), (27, 5), (27, 24), (23, 27), (5, 27)], "#e8ddc0")
    for y in (10, 13, 16, 19, 22):
        line(d, [(8, y), (17, y)], DARK)
    disk(d, (19, 17, 26, 24), GOLD)
    line(d, [(22, 19), (23, 22), (20, 20), (25, 20), (22, 22)], "#fff4cf")
    poly(d, [(8, 7), (10, 7), (11, 9), (9, 9)], ORANGE)
    line(d, [(8, 24), (12, 24)], COPPER)


def vacuum_cert(d):
    poly(d, [(5, 5), (27, 5), (27, 24), (23, 27), (5, 27)], "#dfe9ee")
    for y in (10, 13, 16, 19, 22):
        line(d, [(8, y), (16, y)], DARK)
    disk(d, (19, 17, 26, 24), BLUE)
    disk(d, (21, 19, 24, 22), WHITE)
    d.point((22, 20), fill=CYAN)
    disk(d, (8, 8, 13, 13), ALLOY)
    line(d, [(10, 12), (12, 10)], CYAN)


def station_frame(d):
    rect(d, (4, 11, 28, 14), ALLOY)
    rect(d, (4, 20, 28, 23), ALLOY)
    rect(d, (5, 6, 8, 27), ALLOY)
    rect(d, (24, 6, 27, 27), ALLOY)
    for x in (10, 16, 22):
        line(d, [(x, 14), (x + 5, 20)], DARK)
        line(d, [(x + 5, 14), (x, 20)], DARK)
    for x, y in [(6, 12), (6, 21), (26, 12), (26, 21), (16, 12), (16, 21)]:
        disk(d, (x - 1, y - 1, x + 1, y + 1), GOLD)
    line(d, [(6, 8), (26, 8)], DARK)
    line(d, [(6, 25), (26, 25)], DARK)


ICONS = {
    "c20_stage1": stage1,
    "c20_stage2": stage2,
    "c20_capsule": capsule,
    "c20_service": service,
    "c20_escape": escape,
    "c20_kit": kit,
    "lunar_transfer_stage": transfer,
    "lunar_lander": lander,
    "docking_collar": collar,
    "s0_station_core_item": station_core,
    "s0_station_kit": station_kit,
    "hv_life_support": life_support,
    "hv_thermal_shield": thermal_shield,
    "hv_eva_kit": eva_kit,
    "lunar_sample": lunar_sample,
    "lunar_data": lunar_data,
    "hv_crew_certificate": crew_cert,
    "hv_vacuum_certificate": vacuum_cert,
    "s0_station_frame": station_frame,
}


def shade(image):
    px = image.load()
    for y in range(32):
        for x in range(32):
            r, g, b, a = px[x, y]
            if not a:
                continue
            factor = 1.0 + 0.10 * (15.5 - x) / 15.5 - 0.07 * (y - 15.5) / 15.5
            px[x, y] = (min(255, round(r * factor)), min(255, round(g * factor)),
                        min(255, round(b * factor)), a)


def make_icon(draw_fn):
    image = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    draw_fn(ImageDraw.Draw(image))
    shade(image)
    return image


def write_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def main():
    assert set(ICONS) == set(NAMES), "icon and name sets must match"
    seen = {}
    for item_id, draw_fn in ICONS.items():
        image = make_icon(draw_fn)
        pixels = image.tobytes()
        opaque = sum(1 for p in image.getdata() if p[3] == 255)
        assert 120 < opaque < 900, (item_id, "silhouette coverage", opaque)
        assert image.getpixel((0, 0))[3] == 0 and image.getpixel((31, 31))[3] == 0, item_id
        assert pixels not in seen.values(), ("duplicate icon", item_id)
        seen[item_id] = pixels
        texture = ASSETS / "textures/item" / f"{item_id}.png"
        texture.parent.mkdir(parents=True, exist_ok=True)
        image.save(texture)
        model_path = ASSETS / "models/item" / f"{item_id}.json"
        if not model_path.exists() or json.loads(model_path.read_text(encoding="utf-8")).get("parent") != "builtin/entity":
            write_json(model_path, {
                "parent": "minecraft:item/generated",
                "textures": {"layer0": f"immersiveastra:item/{item_id}"},
            })
    for index, language in enumerate(("en_us", "zh_cn")):
        write_json(ASSETS / "lang" / f"lunar_{language}.json", {
            f"item.immersiveastra.{item_id}": names[index] for item_id, names in NAMES.items()
        })
    print(f"Lunar item assets: {len(ICONS)} icons, models and 2 locales generated")


if __name__ == "__main__":
    main()
