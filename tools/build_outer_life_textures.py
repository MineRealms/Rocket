"""Rebuild the ten 32 px OuterModel atlases using only the standard library."""
from pathlib import Path
import struct
import zlib

OUT = Path(__file__).resolve().parents[1] / "common/src/main/resources/assets/immersiveastra/textures/entity/outer"

# Shadow, body, shell highlight, trim, lens. Keep adjacent families distinct in dim light.
PALETTE = {
    "cinder":    "301b25 782d25 ca5321 f4ae2a fff499",
    "leech":     "251934 523370 846295 d85687 87f8ef",
    "relic":     "1a2734 466583 9dbcc8 de7528 77eafa",
    "filter":    "122e48 227b8c 69b7b4 e29564 b8ffdc",
    "grazer":    "242335 60425e 9f6967 b68d51 91f6d8",
    "artisan":   "1b2738 236078 64b5b0 e6ac42 c0fbff",
    "probe":     "242637 655a76 c4b6ac c76c33 64eafa",
    "spore":     "30213f 683464 ad6088 8ec445 ebff99",
    "scavenger": "3b2833 975341 e2a768 f0d6a4 78e8dc",
    "leviathan": "10182f 283964 5060a2 39b9b6 a0ffed",
}


def mix(a, b, fraction):
    return tuple(round(x + (y - x) * fraction) for x, y in zip(a, b))


def atlas(kind):
    shadow, body, highlight, trim, lens = [bytes.fromhex(s) for s in PALETTE[kind].split()]
    industrial = kind in {"artisan", "probe", "relic"}

    def material(x, y):
        # UV rectangles match the five material origins in OuterModel.
        if y >= 24:
            if x < 16:
                return mix(shadow, body, .50 if y in (25, 29) else .15)
            if industrial and y > 27 and (x + y) % 6 < 2:
                return shadow
            return mix(trim, highlight, .23 if (x + 2 * y) % 5 else .05)
        if y >= 14 and x >= 24:
            return mix(lens, (255, 255, 255), .42 if (x + y) % 5 == 1 else .04)
        if y >= 14:
            if industrial:
                if y in (14, 21) or x % 8 == 7:
                    return body
                if x % 8 == 1 and y in (15, 20):
                    return shadow
            if kind == "grazer":
                return mix(trim, body, ((x // 2 + y * 3) % 5) * .12)
            return mix(highlight, body, .16 if (x + 2 * y) % 7 > 2 else .32)
        if industrial:
            if x % 8 in (0, 7) and y not in (0, 6):
                return mix(body, shadow, .63)
            if y in (0, 6, 12) or x % 8 == 1:
                return mix(body, highlight, .62)
            if y in (2, 8) and x % 8 in (2, 5):
                return shadow
            if kind == "relic" and y > 9 and (x - y) % 7 < 3:
                return trim
            if kind == "artisan" and y == 9:
                return trim
            return mix(body, highlight, .24 if y < 9 else .02)
        # Stagger the flecks in clusters so that downsampling retains bands of colour.
        tile = ((x + 2 * (y // 3)) // 3 + 5 * (y // 3)) % 9
        if kind == "cinder":
            if (x + y // 3 - y // 5) % 8 == 1 or (y == 10 and x % 6 > 1):
                return trim
            return mix(shadow, body, .9 if tile < 5 else .55)
        if kind == "leviathan":
            if (x + abs(y - 5)) % 12 in (0, 1):
                return trim if y < 8 else highlight
            if (7 * x + 19 * y) % 41 == 1:
                return lens
            return mix(body, shadow, .45 if tile < 3 else .07)
        if kind == "spore" and (x + 3 * (y // 4)) % 7 < 2 and y % 4 < 2:
            return trim
        if kind in {"filter", "leech"} and y % 4 == 1:
            return mix(trim, body, .43)
        if kind == "scavenger" and (x + y // 2) % 8 in (0, 1):
            return mix(highlight, trim, .42)
        return mix(body, highlight, .45 if tile < 3 else .21 if tile < 6 else .04)

    rows = bytearray()
    for y in range(32):
        rows.append(0)
        for x in range(32):
            grain = ((x * 43 + y * 97 + x * y * 71) % 17) - 8
            rows.extend(max(0, min(255, component + grain)) for component in material(x, y))
            rows.append(255)
    return rows


def chunk(tag, data):
    return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data))


if __name__ == "__main__":
    OUT.mkdir(exist_ok=True, parents=True)
    for kind in PALETTE:
        header = struct.pack(">2I5B", 32, 32, 8, 6, 0, 0, 0)
        image = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(atlas(kind), 9))
        (OUT / (kind + ".png")).write_bytes(image + chunk(b"IEND", b""))
