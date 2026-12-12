"""Draw the Astra console frames, control skins and pixel symbols. Requires Pillow."""
from pathlib import Path

from PIL import Image, ImageDraw


ROOT = (
    Path(__file__).resolve().parents[1]
    / "forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra/textures/gui/console"
)


def plate(name, size, bevel, face, edge, light, *, style):
    w, h = size
    image = Image.new("RGBA", size)
    draw = ImageDraw.Draw(image)
    draw.polygon(
        [(bevel, 0), (w - 1 - bevel, 0), (w - 1, bevel), (w - 1, h - 1 - bevel),
         (w - 1 - bevel, h - 1), (bevel, h - 1), (0, h - 1 - bevel), (0, bevel)],
        fill=face, outline=edge,
    )
    draw.line([(1, h - 1 - bevel), (1, bevel), (bevel, 1), (w - 1 - bevel, 1)], fill=light)
    draw.line([(w - 2, bevel), (w - 2, h - 1 - bevel), (w - 1 - bevel, h - 2), (bevel, h - 2)], fill=edge)
    if style == "shell":
        draw.line((6, 3, w - 7, 3), fill="#243951")
        draw.line((6, h - 4, w - 7, h - 4), fill="#29425b")
        for x in (4, w - 5):
            for y in (5, h - 6):
                draw.point((x, y), fill="#668095")
    elif style == "header":
        draw.line((4, h - 3, w - 5, h - 3), fill="#365972")
        draw.line((3, 7, 3, h - 8), fill="#74ded8")
        draw.line((w - 5, 4, w - 5, 6), fill="#49718a")
        draw.line((w - 4, 6, w - 4, 9), fill="#365972")
    elif style == "button":
        draw.line((4, h - 4, w - 5, h - 4), fill=edge)
        draw.line((3, 7, 3, h - 8), fill=light)
        draw.point((w - 4, h - 5), fill=light)
    image.save(ROOT / f"{name}.png")


def symbols():
    # Slot order matches CockpitButton.Symbol. Each symbol is plotted at one pixel per grid step.
    shapes = [
        [(3, 10), (3, 6), (6, 2), (9, 6), (9, 10), (7, 8), (5, 8), (3, 10)],  # launch
        [(3, 3), (3, 9), (4, 9), (4, 3), (3, 3)],  # hold
        [(2, 4), (4, 4), (7, 8), (10, 8), (10, 5), (8, 5), (5, 9), (2, 9), (2, 4)],  # harness
        [(6, 1), (6, 4), (9, 6), (6, 9), (6, 12)],  # attitude
        [(2, 4), (4, 6), (8, 6), (10, 9), (7, 9), (10, 9), (10, 6)],  # return
        [(6, 2), (9, 4), (9, 7), (7, 9), (7, 11), (5, 11), (5, 9), (3, 7), (3, 4), (6, 2)],  # lights
        [(3, 3), (9, 9)],  # close
        [(2, 8), (2, 4), (4, 4), (4, 2), (8, 2), (8, 4), (10, 4), (10, 8), (8, 8),
         (8, 10), (4, 10), (4, 8), (2, 8)],  # cockpit
    ]
    accents = {
        0: [[(5, 10), (6, 12), (7, 10)]],
        1: [[(8, 3), (8, 9), (9, 9), (9, 3), (8, 3)]],
        3: [[(1, 6), (4, 6), (6, 4)], [(4, 6), (6, 9)], [(9, 6), (12, 6)]],
        6: [[(9, 3), (3, 9)]],
        7: [[(5, 5), (7, 5), (7, 7), (5, 7), (5, 5)]],
    }
    sheet = Image.new("RGBA", (16 * len(shapes), 16))
    for index, shape in enumerate(shapes):
        sprite = Image.new("RGBA", (16, 16))
        pen = ImageDraw.Draw(sprite)
        pen.line(shape, fill="white")
        for stroke in accents.get(index, ()):
            pen.line(stroke, fill="white")
        sheet.paste(sprite, (index * 16 + 1, 1))
    sheet.save(ROOT / "symbols.png")


if __name__ == "__main__":
    ROOT.mkdir(parents=True, exist_ok=True)
    plate("shell", (48, 48), 5, "#101c2c", "#456178", "#244058", style="shell")
    plate("header", (32, 24), 3, "#1c3448", "#294a62", "#456e85", style="header")
    plate("inset", (24, 24), 3, "#0b1725", "#294056", "#172c40", style="inset")
    plate("button", (32, 20), 3, "#192d42", "#325069", "#548c9e", style="button")
    plate("button_hover", (32, 20), 3, "#25485d", "#6fcac8", "#a8f4ea", style="button")
    plate("button_pressed", (32, 20), 3, "#173342", "#569b9d", "#499095", style="button")
    plate("button_primary", (32, 20), 3, "#3b2c20", "#8f6741", "#dbab70", style="button")
    plate("button_primary_hover", (32, 20), 3, "#553c25", "#edb575", "#ffe0a1", style="button")
    plate("button_disabled", (32, 20), 3, "#121e2c", "#243246", "#344559", style="button")
    symbols()
