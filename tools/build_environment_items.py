"""Generate the 32 px treatment line items, tangents and LabPBR maps. Pillow only."""
from pathlib import Path
import json
import random
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1] / 'common/src/main/resources/assets/immersiveastra'
D = '#102131'
B = '#344c61'
F = '#7593a7'
S = '#b9cbd4'
W = '#edf6f7'
O = '#d9854a'
L = '#ffd885'
T = '#20b8bc'
G = '#95ffec'


def icon(name):
    im = Image.new('RGBA', (32, 32))
    d = ImageDraw.Draw(im)

    def r(x, y, w, h, color, border=D):
        d.rectangle((x, y, x+w-1, y+h-1), color, border)

    def poly(points, color, border=D):
        d.polygon(points, color, border)

    def pipe(points, color=O, light=L):
        for width, shade in [(5, D), (3, color), (1, light)]:
            d.line(points, shade, width, joint='curve')

    def metal(x, y, w, h, color=S):
        r(x, y, w, h, F)
        r(x+1, y+1, max(1,w-4), h-3, color, None)
        d.line([(x+1, y+h-3), (x+1, y+1), (x+w-3, y+1)], W)
        if w > 7:
            d.line([(x+3, y+1), (x+3, y+h-3)], W)
            d.point((x+w-3, y+2), B)

    def skid():
        for x in (4, 22):
            r(x, 24, 6, 6, B)
        metal(2, 22, 28, 6, F)
        for i in range(4, 27, 5):
            d.line((i, 26, i+2, 24), D)

    if name == 'cyclone_separator':
        pipe([(25, 25), (25, 11), (6, 11), (6, 23)], F, S)
        skid()
        pipe([(15, 10), (15, 4), (23, 4)])
        poly([(8, 13), (23, 13), (18, 23), (18, 26), (13, 26), (13, 23)], F)
        poly([(10, 15), (18, 15), (15, 23)], W, None)
        metal(7, 7, 17, 9)
        r(6, 13, 19, 3, O)
        metal(2, 8, 8, 6)
        r(12, 23, 8, 3, T)
    elif name == 'wet_scrubber':
        pipe([(6, 25), (6, 7), (24, 7), (24, 23)])
        skid()
        metal(10, 3, 12, 23)
        r(8, 6, 16, 3, B)
        r(8, 20, 16, 3, B)
        r(12, 9, 8, 11, '#186577')
        for i in [10, 13, 16]:
            d.line((13, i+1, 18, i), G)
        r(12, 17, 7, 2, T, None)
        metal(2, 15, 7, 7)
        r(22, 11, 7, 7, B)
        r(24, 13, 3, 3, G, None)
    elif name == 'filter_press':
        skid()
        pipe([(4, 17), (4, 5), (24, 5), (24, 16)], F, W)
        metal(2, 10, 28, 9, O)
        for i in range(7, 22, 3):
            r(i, 7, 4, 17, F)
            d.line((i+1, 9, i+1, 21), W if i % 2 else G)
        metal(22, 8, 6, 15)
        r(3, 13, 24, 3, O)
        r(10, 23, 11, 3, T)
    elif name == 'heat_exchanger':
        metal(5, 4, 22, 24)
        for x in range(7, 26, 3):
            r(x, 7, 2, 18, B, None)
        for j in range(4):
            y = 8+j*5
            pipe([(3 if j % 2 else 28, y), (25 if j % 2 else 6, y)], *[(O, L), (T, G)][j % 2])
        for x in [9, 20]:
            metal(x, 3, 4, 26)
    elif name == 'backfill_pump':
        skid()
        pipe([(5, 22), (5, 7), (17, 7), (17, 16)])
        metal(3, 10, 25, 13)
        for j in range(7, 13, 2):
            d.line((j, 12, j, 20), B)
        for size, color in [(9, D), (8, O), (7, S), (6, B), (4, D), (3, T)]:
            d.ellipse((19-size, 16-size, 19+size, 16+size), color)
        r(22, 4, 7, 9, S)
        r(21, 3, 9, 4, O)
        d.line((18, 14, 20, 14), G)
    elif name == 'alkaline_charge':
        metal(12, 3, 8, 7)
        r(11, 2, 10, 4, T)
        poly([(11, 7), (20, 7), (25, 11), (25, 27), (23, 29), (8, 29), (6, 27), (6, 11)], F)
        metal(6, 10, 20, 18)
        r(7, 14, 18, 10, '#2f697a')
        poly([(16, 15), (20, 21), (12, 21)], L, None)
        d.line((9, 16, 9, 21), G)
    elif name == 'filter_cake':
        for y in [20, 14, 8]:
            poly([(4, y), (19, y-4), (28, y), (28, y+5), (12, y+9), (4, y+5)], '#6c5345')
            poly([(5, y), (19, y-3), (27, y), (12, y+4)], '#d2af84', None)
            d.line((13, y+6, 26, y+3), '#ba8155')
            d.line((6, y+2, 10, y+4), L)
            for x in range(9, 21, 4):
                d.point((x, y+(x % 3)-1), '#86604c')
    else:
        wet = name == 'saline_sludge'
        metal(4, 10, 24, 18)
        r(3, 8, 26, 5, B)
        r(6, 15, 20, 10, '#384452')
        rng = random.Random(30)
        for x, y in [(16, 7), (11, 9), (21, 9), (9, 18), (14, 20), (21, 19)]:
            color = '#4f9691' if wet else '#92624c'
            d.ellipse((x-4, y-3, x+4, y+3), color)
            for _ in range(12):
                d.point((x+rng.randint(-3, 3), y+rng.randint(-2, 2)), rng.choice((G, S, B) if wet else (O, L, B)))
        r(3, 11, 26, 3, T if wet else O)

    normal = Image.new('RGBA', im.size)
    spec = Image.new('RGBA', im.size)
    rng = random.Random(name)
    for y in range(32):
        for x in range(32):
            a, b, c, alpha = im.getpixel((x, y))
            if not alpha:
                continue
            steel = a > 90 and abs(a-c) < 60 and name != 'filter_cake'
            amp = 2 if steel else 4
            noise = rng.randint(-amp, amp)
            im.putpixel((x, y), tuple(min(255,max(0,v+noise)) for v in (a,b,c))+(255,))
            normal.putpixel((x, y), (128+noise,128+rng.randint(-amp,amp),255,0))
            spec.putpixel((x, y), ((175 if steel else 86)+noise,230 if steel else 10,0,255))
    return im, normal, spec


if __name__ == '__main__':
    for key in ('cyclone_separator', 'wet_scrubber', 'filter_press', 'heat_exchanger',
                'backfill_pump', 'alkaline_charge', 'captured_silt', 'saline_sludge', 'filter_cake'):
        for suffix, image in zip(('', '_n', '_s'), icon(key)):
            image.save(ROOT / 'textures/item' / (key + suffix + '.png'))
        model = {'parent': 'minecraft:item/generated', 'textures': {'layer0': 'immersiveastra:item/'+key}}
        (ROOT / 'models/item' / (key+'.json')).write_text(json.dumps(model, indent=2)+'\n', encoding='utf8')
