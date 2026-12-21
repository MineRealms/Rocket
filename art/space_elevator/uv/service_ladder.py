# art/space_elevator/uv/service_ladder.py
# Astra XHIGH | Original procedural materials | 32x32 | LabPBR
import json
from pathlib import Path
from random import Random

from PIL import Image

ROOT = Path(__file__).resolve().parents[3]
ASSETS = ROOT / "forge/src/main/resources/assets/immersiveastra"
NAME = "elevator_service_ladder"
MODEL = f"immersiveastra:block/{NAME}"

# Albedo, perceptual smoothness, F0/metal, emission
TI = ((159, 174, 192), 148, 255, 0)
CARBON = ((43, 51, 63), 76, 13, 0)
YELLOW = ((246, 184, 30), 108, 10, 0)
VIOLET = ((173, 91, 255), 205, 11, 210)

rng = Random(0xA57A32)
albedo = Image.new("RGB", (32, 32))
normal = Image.new("RGBA", (32, 32))
specular = Image.new("RGBA", (32, 32))


def clamp(v):
    return max(0, min(255, int(v)))


def patch(x, y, w, h, sample, seamless=False):
    pixels = [[sample(u, v) for u in range(w)] for v in range(h)]
    if seamless:
        pixels[-1] = pixels[0]

    def depth(u, v):
        u = max(0, min(w - 1, u))
        v = v % h if seamless else max(0, min(h - 1, v))
        return pixels[v][u][2]

    albedo_px = albedo.load()
    normal_px = normal.load()
    specular_px = specular.load()
    for v, row in enumerate(pixels):
        for u, (material, light, d) in enumerate(row):
            rgb, smooth, metal, emission = material
            p = (x + u, y + v)
            dx = depth(u + 1, v) - depth(u - 1, v)
            dy = depth(u, v + 1) - depth(u, v - 1)
            albedo_px[p] = tuple(clamp(c + light) for c in rgb)
            normal_px[p] = (clamp(128 + dx * 3), clamp(128 + dy * 3),
                         clamp(255 - d * 2), 255 - d)
            specular_px[p] = (clamp(smooth + light // 5), metal, 0, emission)


def titanium(u, v):
    # 纵向拉丝、抛光棱边、微细加工纹。
    grain = ((u * 17 + (v // 6) * 7) % 11) - 5
    light = (-47, 43, 16, 2, 9, -7, -21, -59)[u]
    return TI, light + grain + rng.randint(-3, 3), (9, 1, 0, 1, 0, 1, 3, 10)[u]


def graphite(u, v):
    light = (12, 0, -5, -12, -12, -5, 0, 9)[u]
    return CARBON, light + rng.randint(-3, 3), (2, 1, 2, 6, 6, 2, 1, 2)[u]


def rung(u, v):
    edge = min(u, 15 - u)
    if edge == 0 or edge == 2 + v // 2:
        return CARBON, (15, 3, -3, -12)[v], 4
    return YELLOW, (39, 9, -3, -38)[v] + rng.randint(-3, 3), (3, 0, 1, 6)[v]


def tread(u, v):
    if v in (0, 7) or u in (0, 15):
        return YELLOW, 12 if v == 0 else -16, 3
    ridge = (u + abs(v * 2 - 7) // 2) % 4
    return CARBON, (22, 6, -8, -14)[ridge], (0, 2, 7, 9)[ridge]


def bolt(u, v):
    r = (2 * u - 7) ** 2 + (2 * v - 7) ** 2
    if r > 58:
        return CARBON, -9, 12
    if r <= 10:
        return CARBON, -17 if v < 4 else 3, 19
    return TI, 41 - v * 10 + (13 if u == 1 else 0), 5 if r >= 50 else 0


def indicator(u, v):
    if u in (0, 7) or v in (0, 7):
        return CARBON, 8 if v == 0 else -8, 6
    if u in (1, 6) or v in (1, 6):
        return CARBON, -15, 10
    return VIOLET, 48 if v in (3, 4) else -9, 0


patch(0, 0, 8, 32, titanium, True)
patch(8, 0, 8, 32, graphite, True)
for i in range(4):
    patch(16, i * 4, 16, 4, rung)
patch(16, 16, 16, 8, tread)
patch(16, 24, 8, 8, bolt)
patch(24, 24, 8, 8, indicator)

texture_dir = ASSETS / "textures/block"
texture_dir.mkdir(parents=True, exist_ok=True)
for suffix, image in (("", albedo), ("_n", normal), ("_s", specular)):
    image.save(texture_dir / f"{NAME}{suffix}.png", compress_level=9)

# UV 使用实际纹素坐标，写入模型时转换到 Minecraft 的 0..16。
RAIL = (0, 0, 8, 32)
SIDE = (8, 0, 16, 32)
DARK = (8, 8, 16, 16)
GRIP = (16, 16, 32, 24)
BOLT = (16, 24, 24, 32)
LED = (24, 24, 32, 32)
elements = []


def box(lo, hi, front, side=DARK, top=None, omit=()):
    surfaces = {
        "north": front, "south": front,
        "west": side, "east": side,
        "up": top or side, "down": side,
    }
    faces = {}
    for direction, uv in surfaces.items():
        if direction in omit:
            continue
        face = {"texture": "#all", "uv": [n / 2 for n in uv]}
        if ((direction == "south" and hi[2] == 16)
                or (direction == "up" and hi[1] == 16)
                or (direction == "down" and lo[1] == 0)):
            face["cullface"] = direction
        faces[direction] = face
    elements.append({"from": lo, "to": hi, "faces": faces})


# North：正面朝 -Z，背面固定于南墙。竖梁贯穿整块，踏棍节距为 4。
for x in (2, 14):
    box((x - 1, 0, 13.5), (x + 1, 16, 15.5), RAIL, SIDE, DARK)

    # 后置石墨墙座，删除与竖梁接触的内部面。
    for y in (2, 14):
        box((x - .875, y - 1, 15.5), (x + .875, y + 1, 16),
            DARK, omit=("north",))

    # 独立内六角紧固件及紫色状态指示器。
    for y in (2, 6, 10, 14):
        box((x - .5625, y - .5625, 13), (x + .5625, y + .5625, 13.5),
            BOLT, omit=("south",))
    box((x - .625, 7.5, 13.1875), (x + .625, 8.5, 13.5),
        LED, omit=("south",))

for i, y in enumerate((2, 6, 10, 14)):
    # 两端承力套筒；仅保留接合面的一侧，避免共面闪烁。
    for a, b, outer in ((3, 3.75, "west"), (12.25, 13, "east")):
        box((a, y - .8125, 13.625), (b, y + .8125, 15.375),
            DARK, omit=(outer,))

    # 四根独立安全黄踏棍，上表面为石墨人字防滑纹。
    uv = (16, i * 4, 32, i * 4 + 4)
    box((3.75, y - .625, 13.75), (12.25, y + .625, 15.25),
        uv, DARK, GRIP, omit=("west", "east"))


def write_json(folder, data):
    path = ASSETS / folder / f"{NAME}.json"
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")


write_json("models/block", {
    "ambientocclusion": True,
    "textures": {"all": MODEL, "particle": MODEL},
    "elements": elements,
})

write_json("blockstates", {
    "variants": {
        f"facing={direction}": {"model": MODEL, "y": angle}
        for direction, angle in (
            ("north", 0), ("east", 90), ("south", 180), ("west", 270)
        )
    }
})

# 约定：已注册 immersiveastra:elevator_service_ladder，具有水平 facing 属性。
# 无光影时使用基础色贴图；支持 LabPBR 的光影读取同名 _n、_s 材质。
