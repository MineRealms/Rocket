"""Draw the original orbital magic sprites from integer coordinates. Requires Pillow."""
import json
from pathlib import Path

from PIL import Image, ImageDraw


ASSETS = (
    Path(__file__).resolve().parents[1]
    / "forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra/textures"
)
STEEL = ("#141622", "#233044", "#36475c", "#667f89")
BRASS = ("#241b25", "#4c3136", "#875344", "#cd9362")
VIOLET = ("#160f28", "#32204c", "#644187", "#ad7dd3")
ICE = ("#233b61", "#397995", "#67cad5", "#c0fbec")
AMBER = ("#5d253a", "#a64a40", "#f5a457", "#ffe9a2")
MANA = ("#342450", "#7349ab", "#c189eb", "#f5dbff")


def face(palette=STEEL):
    dark, base, edge, light = palette
    image = Image.new("RGBA", (16, 16), dark)
    draw = ImageDraw.Draw(image)
    draw.polygon([(2, 1), (13, 1), (15, 3), (15, 12), (12, 15), (3, 15), (0, 12), (0, 3)], fill=base)
    draw.line([(1, 12), (1, 3), (3, 1), (12, 1)], fill=edge)
    draw.line([(14, 4), (14, 12), (12, 14), (4, 14)], fill=dark)
    draw.rectangle((3, 3, 12, 12), outline=dark)
    draw.point([(2, 2), (13, 2), (2, 13), (13, 13)], fill=light)
    return image, draw


def save(kind, name, frames, frame_ticks=4):
    path = ASSETS / kind / "orbital_magic" / f"{name}.png"
    path.parent.mkdir(parents=True, exist_ok=True)
    width, height = frames[0].size
    sheet = Image.new("RGBA", (width, height * len(frames)))
    for index, frame in enumerate(frames):
        sheet.paste(frame, (0, height * index))
    sheet.save(path)
    if len(frames) > 1:
        path.with_suffix(".png.mcmeta").write_text(
            json.dumps({"animation": {"frametime": frame_ticks, "interpolate": False}}) + "\n",
            encoding="utf-8",
        )


def star(draw, x, y, outline, core):
    draw.point([(x - 1, y), (x + 1, y), (x, y - 1), (x, y + 1)], fill=outline)
    draw.point((x, y), fill=core)


def observatory():
    image, draw = face()
    draw.line([(3, 11), (3, 8), (6, 5), (11, 5), (12, 6)], fill=STEEL[3])
    draw.line([(5, 10), (10, 10), (12, 8)], fill=ICE[1])
    save("block", "observatory_case", [image])

    image, draw = face()
    draw.rectangle((0, 1, 15, 2), fill=STEEL[2])
    draw.rectangle((0, 14, 15, 14), fill=STEEL[2])
    draw.line((0, 1, 15, 1), fill=STEEL[3])
    for x in (2, 6, 10, 14):
        draw.point([(x, 2), (x, 14)], fill=ICE[2])
    save("block", "observatory_rim", [image])

    image, draw = face()
    draw.ellipse((4, 4, 11, 11), fill=ICE[0], outline=ICE[1])
    draw.ellipse((5, 5, 10, 10), fill=ICE[1])
    draw.line([(5, 8), (7, 6), (8, 6)], fill=ICE[3])
    draw.line([(7, 10), (9, 10), (10, 8)], fill=ICE[0])
    save("block", "observatory_lens", [image])

    frames = []
    for phase in range(-1, 8):
        image = Image.new("RGBA", (16, 16), STEEL[0])
        draw = ImageDraw.Draw(image)
        draw.rectangle((1, 2, 14, 13), fill="#121e32", outline=ICE[0])
        draw.ellipse((4, 4, 11, 11), outline=ICE[1 if phase >= 0 else 0])
        draw.point([(2, 5), (3, 11), (12, 5), (13, 8)], fill=ICE[1])
        if phase >= 0:
            x, y = [(8, 4), (10, 5), (11, 8), (10, 10), (8, 11), (5, 10), (4, 8), (5, 5)][phase]
            star(draw, 8, 8, ICE[1], ICE[2])
            draw.line((8, 8, x, y), fill=ICE[2])
            draw.point((x, y), fill=ICE[3])
        else:
            draw.line((6, 8, 9, 8), fill=ICE[1])
        frames.append(image)
    save("block", "observatory_display", frames[:1])
    save("block", "observatory_tracking", frames[1:], 3)


def thermoregulator():
    image, draw = face(BRASS)
    draw.ellipse((3, 3, 12, 12), fill=BRASS[0], outline=BRASS[3])
    draw.ellipse((5, 5, 10, 10), outline=AMBER[1])
    draw.rectangle((7, 7, 8, 8), fill=AMBER[2])
    save("block", "thermoregulator_cap", [image])

    frames = []
    for phase in range(-1, 6):
        image, draw = face(BRASS)
        draw.rectangle((4, 4, 11, 11), fill=BRASS[0])
        for y in (4, 7, 10):
            draw.line([(2, y), (4, y), (5, y + 1), (10, y + 1), (11, y), (13, y)], fill=BRASS[3])
            draw.line((5, y + 1, 10, y + 1), fill=AMBER[1 if phase >= 0 else 0])
            if phase >= 0:
                x = 5 + (phase + y) % 6
                draw.point((x, y + 1), fill=AMBER[3])
                if x < 10:
                    draw.point((x + 1, y + 1), fill=AMBER[2])
        frames.append(image)
    save("block", "thermoregulator_inactive", frames[:1])
    save("block", "thermoregulator_armed", frames[1:], 4)


def rift_blocks():
    image, draw = face(VIOLET)
    draw.line([(3, 4), (5, 4), (5, 6), (10, 6), (10, 4), (12, 4)], fill=VIOLET[3])
    draw.line([(3, 11), (5, 11), (5, 9), (10, 9), (10, 11), (12, 11)], fill=VIOLET[2])
    draw.point([(7, 7), (8, 8)], fill=BRASS[3])
    save("block", "rift_side", [image])

    frames = []
    for phase in range(-1, 8):
        image, draw = face(VIOLET)
        draw.ellipse((3, 3, 12, 12), fill=VIOLET[0], outline=MANA[1])
        draw.line([(7, 4), (9, 6), (7, 8), (8, 10), (7, 11)], fill=MANA[2 if phase >= 0 else 1])
        if phase >= 0:
            x, y = [(7, 3), (10, 4), (12, 7), (11, 10), (8, 12), (5, 11), (3, 8), (4, 5)][phase]
            draw.point((x, y), fill=MANA[3])
            draw.point((7, 8), fill=MANA[3])
        frames.append(image)
    save("block", "rift_gate", frames[:1])
    save("block", "rift_gate_open", frames[1:], 3)

    for name, palette, glyph in (
        ("seal", AMBER, [(5, 6), (5, 10), (10, 10), (10, 6), (8, 4), (5, 6)]),
        ("exit", ICE, [(5, 8), (8, 5), (11, 8), (8, 5), (8, 11)]),
        ("sample", MANA, [(8, 4), (11, 8), (8, 11), (4, 8), (8, 4)]),
    ):
        image, draw = face(VIOLET)
        draw.rectangle((3, 3, 12, 12), fill=VIOLET[0], outline=palette[0])
        draw.line(glyph, fill=palette[2])
        draw.point((8, 8), fill=palette[3])
        save("block", f"rift_{name}", [image])


def item_sprites():
    for name, palette in (("orbital_spectrum", ICE), ("orbital_rift_echo", MANA)):
        image = Image.new("RGBA", (16, 16))
        draw = ImageDraw.Draw(image)
        if name == "orbital_spectrum":
            draw.polygon([(3, 4), (9, 2), (13, 5), (13, 11), (7, 14), (3, 11)], fill=STEEL[0])
            draw.polygon([(4, 5), (9, 3), (12, 5), (7, 8)], fill=palette[2])
            draw.polygon([(4, 6), (7, 9), (7, 12), (4, 10)], fill=palette[1])
            draw.polygon([(8, 9), (12, 6), (12, 10), (8, 12)], fill=MANA[1])
            draw.line([(5, 5), (9, 4), (10, 5)], fill=palette[3])
        else:
            draw.polygon([(8, 1), (13, 4), (14, 9), (10, 14), (5, 13), (2, 9), (4, 5)], fill=palette[0])
            draw.polygon([(8, 2), (12, 5), (13, 8), (10, 12), (6, 12), (3, 9)], fill=palette[1])
            draw.line([(9, 4), (6, 7), (10, 9), (8, 12)], fill=palette[2], width=2)
            star(draw, 7, 7, palette[2], palette[3])
            draw.point([(2, 3), (13, 1), (2, 13)], fill=palette[2])
        save("item", name, [image])

    for name, palette in (("orbital_rift_reagent", MANA), ("thaumic_injector", AMBER)):
        image = Image.new("RGBA", (16, 16))
        draw = ImageDraw.Draw(image)
        draw.polygon([(2, 11), (2, 14), (5, 14), (12, 7), (14, 6), (14, 3), (11, 1), (9, 3), (9, 4)], fill=STEEL[0])
        draw.polygon([(3, 11), (8, 6), (11, 8), (5, 13), (3, 13)], fill=palette[1])
        draw.line([(4, 11), (8, 7), (9, 8)], fill=palette[2])
        draw.line([(5, 11), (7, 9)], fill=palette[3])
        draw.line([(10, 4), (11, 2), (13, 3), (13, 5), (12, 6)], fill=BRASS[3])
        if name == "thaumic_injector":
            draw.line((1, 14, 0, 15), fill=STEEL[3])
            draw.line((6, 7, 10, 11), fill=STEEL[2])
        save("item", name, [image])

    for name, palette in (("starlight_focus", ICE), ("alfheim_navigator", ("#283e38", "#537d58", "#9fc76e", "#f3e3aa"))):
        image = Image.new("RGBA", (16, 16))
        draw = ImageDraw.Draw(image)
        draw.polygon([(6, 1), (9, 1), (14, 6), (14, 10), (9, 15), (6, 15), (1, 10), (1, 6)], fill=STEEL[0])
        draw.ellipse((2, 2, 13, 13), fill=palette[0], outline=BRASS[3])
        draw.ellipse((4, 4, 11, 11), outline=palette[1])
        if name == "starlight_focus":
            draw.line([(5, 8), (8, 5), (11, 8), (8, 11), (5, 8)], fill=palette[2])
            star(draw, 8, 8, palette[1], palette[3])
        else:
            draw.polygon([(5, 10), (6, 7), (10, 5), (9, 9)], fill=palette[2])
            draw.line((5, 10, 9, 6), fill=palette[3])
        save("item", name, [image])

    for family, palette in (("thaumic", MANA), ("starlight", ICE)):
        for tier in ("ev", "iv"):
            image = Image.new("RGBA", (16, 16))
            draw = ImageDraw.Draw(image)
            draw.polygon([(4, 1), (11, 1), (13, 3), (13, 9), (15, 13), (13, 15), (2, 15), (0, 13), (2, 9), (2, 3)], fill=STEEL[0])
            draw.rectangle((4, 2, 11, 9), fill=STEEL[2])
            draw.polygon([(3, 10), (12, 10), (14, 13), (12, 14), (3, 14), (1, 13)], fill=STEEL[2])
            draw.line((3, 12, 12, 12), fill=STEEL[3])
            draw.rectangle((6, 3, 9, 9), fill=palette[1])
            draw.line((7, 4, 7, 8), fill=palette[3])
            draw.line((4, 14, 11, 14), fill=palette[2])
            trim = BRASS[3] if tier == "iv" else STEEL[3]
            draw.line((3, 3, 3, 9), fill=trim)
            draw.line((12, 3, 12, 9), fill=trim)
            if tier == "iv":
                draw.line((5, 1, 10, 1), fill=trim)
            save("item", f"{family}_engine_{tier}", [image])


def effects():
    image = Image.new("RGBA", (32, 32))
    draw = ImageDraw.Draw(image)
    draw.polygon([(17, 1), (18, 7), (24, 11), (25, 17), (22, 23), (16, 25), (13, 31),
                  (12, 25), (7, 21), (8, 15), (12, 11), (12, 6)], fill=VIOLET[1])
    draw.polygon([(17, 3), (17, 9), (23, 12), (23, 17), (21, 21), (16, 24), (14, 28),
                  (14, 23), (9, 20), (10, 16), (14, 11), (14, 6)], fill=MANA[1])
    draw.polygon([(16, 6), (16, 11), (22, 13), (21, 18), (18, 21), (15, 25),
                  (15, 21), (11, 19), (12, 16), (15, 13)], fill=MANA[2])
    draw.line([(16, 9), (16, 14), (20, 15), (17, 19), (16, 22)], fill=MANA[3], width=2)
    star(draw, 5, 14, MANA[1], MANA[2])
    star(draw, 27, 21, ICE[1], ICE[3])
    draw.point([(6, 22), (25, 8), (11, 27), (22, 26), (10, 4)], fill=MANA[2])
    save("effect", "rift", [image])

    image = Image.new("RGBA", (32, 32))
    draw = ImageDraw.Draw(image)
    draw.ellipse((2, 2, 29, 29), outline=MANA[1])
    draw.polygon([(16, 3), (28, 16), (16, 28), (3, 16)], outline=MANA[2])
    for x, y in ((8, 5), (26, 8), (23, 26), (5, 23)):
        star(draw, x, y, MANA[2], MANA[3])
    for x, y in ((16, 1), (30, 16), (16, 30), (1, 16)):
        star(draw, x, y, ICE[1], ICE[3])
    save("effect", "rift_ring", [image])


if __name__ == "__main__":
    save("block", "station_plate", [face()[0]])
    observatory()
    thermoregulator()
    rift_blocks()
    item_sprites()
    effects()
