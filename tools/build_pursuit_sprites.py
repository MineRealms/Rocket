"""Generate the two pursuit suits for the Redvault UV layout and the creative flask."""
from build_exchange import ART, NS, sprite, write


def armor(judge):
    shadow = 0x100e1c
    panel, plate, edge, accent = ((0x362235, 0x743746, 0xf1b64a, 0xff5541) if judge else
                                  (0x1b1d32, 0x333552, 0x8074d5, 0x48efd7))
    shine = 0xffedb5 if judge else 0xcbfff7

    def suit(r):
        r(0, 0, 64, 64, panel)
        # Helmet plates, narrow mirrored slit, breathing mask and crest.
        r(0, 8, 36, 8, plate)
        r(0, 9, 36, 5, shadow)
        for x in (8, 14):
            r(x, 10, 4, 1, accent)
            r(x + (2 if x == 8 else 0), 11, 2, 1, shine)
        r(12, 8, 2, 2, edge)
        r(48, 10, 12, 6, shadow)
        r(48, 0, 16, 5, edge)
        for x in (50, 53):
            r(x, 12, 1, 3, edge)
        for x in (3, 20, 30):
            r(x, 10, 3, 2, edge)
        # Armour overlaps, diagonal straps and a chest seal.
        r(0, 25, 32, 2, edge)
        r(0, 27, 32, 5, plate)
        r(0, 33, 32, 2, shadow)
        r(9, 33, 4, 2, edge)
        for i in range(5):
            r(6+i, 26+i, 1, 2, shadow)
            r(15-i, 26+i, 1, 2, shadow)
            if judge:
                r(6+i, 25+i, 1, 1, edge)
                r(15-i, 25+i, 1, 1, edge)
        r(10, 28, 2, 4, accent)
        r(9, 29, 4, 1, shine)
        r(40, 24, 23, 14, shadow)
        for y in (27, 29, 31):
            r(43, y, 8, 1, edge)
        for x in (0, 25):
            r(x, 45, 18, 3, plate)
            r(x, 48, 18, 1, edge)
            r(x, 52, 18, 3, shadow)
            r(x, 51, 18, 1, edge)
            r(x+6, 46, 2, 2, accent)
        if judge:
            for x in (8, 12, 16):
                r(x, 8, 2, 2, edge)
                r(x, 8, 1, 1, shine)

    return suit


def flask(r):
    colors = dict(k=0x170f2c, g=0xeea242, p=0x6047a6, v=0xa169ee, t=0x42e4d0, w=0xf2ffff)
    rows = [
        '......kkkk......', '.....kggggk.....', '....kggkkggk....', '.....kppppk.....',
        '.....kwvvpk.....', '....kwpkkpvk....', '...kwpkttkpvk...', '..kwpkttttkpvk..',
        '..kvkkwttwkkpk..', '..kvpkkkkkkppk..', '..kgvppkkppvgk..', '...kgvpttpvgk...',
        '....kgvttvgk....', '.....kgvvgk.....', '......kggk......', '.......kk.......']
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c != '.':
                r(x, y, 1, 1, colors[c])


if __name__ == "__main__":
    sprite(ART / "textures/entity/interstellar_assassin.png", 64, 64, armor(False))
    sprite(ART / "textures/entity/grand_judge.png", 64, 64, armor(True))
    sprite(ART / "textures/item/assassin_potion.png", 16, 16, flask)
    write(ART / "models/item/assassin_potion.json", {
        "parent": "minecraft:item/generated", "textures": {"layer0": NS + "item/assassin_potion"}})
