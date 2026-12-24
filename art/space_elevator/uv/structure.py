"""X-60 UV ground works. Integer Minecraft cells; north (-Z) faces the winches."""


def build(put):
    # Build each quadrant in positive radial coordinates. Sign changes mirror the
    # load paths; the two north caissons carry the winding engines instead of fans.
    blocks = {}
    for sx in (-1, 1):
        for sz in (-1, 1):
            corner = ('North' if sz < 0 else 'South') + ('west' if sx < 0 else 'east')

            def box(x0, x1, y0, y1, z0, z1, material):
                for x in range(x0, x1 + 1):
                    for z in range(z0, z1 + 1):
                        for y in range(y0, y1 + 1):
                            blocks[sx*x, y, sz*z] = material, group

            group = corner + ' | Foundation'
            # L-shaped toe around the existing terminal. Leave a full service
            # aisle outside both hatch walls, even behind the engine backplates.
            for y, a, b, c, mat in (
                    (0, 10, 18, 27, 'concrete'), (1, 10, 18, 27, 'concrete'),
                    (2, 11, 18, 26, 'tungsten'), (3, 12, 19, 26, 'concrete'),
                    (4, 12, 19, 26, 'steel')):
                box(a, c, y, y, b, c, mat)
                box(b, c, y, y, a, b-1, mat)
            for u in (12, 18, 24):
                box(u, u+1, 1, 2, 26, 27, 'dark')
                box(26, 27, 1, 2, u, u+1, 'dark')
                box(u, u+1, 3, 3, 26, 26, 'stainless')
                box(26, 26, 3, 3, u, u+1, 'stainless')
            box(12, 25, 4, 4, 20, 26, 'tungsten')
            box(13, 23, 4, 4, 26, 26, 'yellow')
            box(18, 25, 5, 14, 14, 19, 'tungsten')
            box(19, 24, 5, 14, 12, 13, 'grate')
            # Side intakes sit behind projecting mullions, below a deep sill.
            for z in (12, 16, 20, 24):
                box(24, 26, 5, 12, z, z, 'steel')
                box(25, 26, 5, 6, z, z, 'stainless')
                box(24, 25, 13, 14, z, z, 'steel')
            for z in (13, 17, 21):
                box(25, 25, 7, 11, z, z+2, 'vent')
                box(25, 25, 12, 12, z, z+2, 'dark')
                box(25, 25, 6, 6, z, z+2, 'steel')
                box(25, 25, 13, 13, z+1, z+1, 'lamp')
            box(18, 25, 14, 14, 12, 19, 'steel')

            group = corner + (' | Hoist cradle' if sz < 0 else ' | Compressor hall')
            box(12, 24, 5, 14, 19, 20, 'dark')
            box(13, 23, 5, 14, 20, 20, 'grate')
            for x in (12, 24):
                box(x, x, 5, 14, 20, 25, 'tungsten')
                box(x, x, 5, 14, 25, 25, 'titanium')
                for y in (5, 6, 12, 13, 14):
                    box(x, x, y, y, 26, 26, 'steel')
                box(x, x, 8, 10, 26, 26, 'red')
                box(x, x, 11, 11, 26, 26, 'lamp')
            if sz > 0:
                box(13, 23, 5, 14, 21, 23, 'tungsten')
                for x in (13, 17, 21):
                    box(x, x+2, 6, 12, 24, 24, 'vent')
                    box(x, x+2, 13, 13, 24, 24, 'copper')
                    box(x, x+2, 14, 14, 24, 24, 'dark')
                for x in (16, 20):
                    box(x, x, 5, 14, 24, 25, 'steel')
                    box(x, x, 9, 10, 26, 26, 'titanium')
            box(11, 25, 15, 15, 18, 26, 'steel')
            box(11, 25, 15, 15, 26, 26, 'stainless')
            box(18, 26, 15, 15, 11, 25, 'steel')
            for x in (14, 21):
                box(x, x+1, 15, 15, 26, 26, 'lamp')

            group = corner + ' | Tapered thrust pier'
            # Each pier has a pair of heavy chords and a recessed ribbed web.
            # Three lower offsets transition from the caisson to the flying knee.
            for y in range(16, 45):
                step = sum(y >= h for h in (18, 21, 24, 30, 35, 39, 42))
                u = 19 - step
                v = 20 - step
                box(u-3, u+3, y, y, v-3, v+3, 'tungsten')
                box(u-4, u-3, y, y, v-4, v+4, 'steel')
                box(u+3, u+4, y, y, v-4, v+4, 'steel')
                box(u-4, u-3, y, y, v+5, v+5, 'titanium')
                box(u+3, u+4, y, y, v+5, v+5, 'titanium')
                box(u+5, u+5, y, y, v-4, v-3, 'stainless')
                box(u+5, u+5, y, y, v+3, v+4, 'stainless')
                box(u-2, u+2, y, y, v+3, v+3, 'dark')
                box(u, u, y, y, v+4, v+4, 'copper')
                box(u+4, u+4, y, y, v-1, v+1, 'vent')
                if y in (17, 23, 30, 37, 43):
                    box(u-4, u+4, y, y, v+4, v+5, 'tungsten')
                    box(u+4, u+5, y, y, v-4, v+4, 'tungsten')
                    box(u-1, u+1, y, y, v+5, v+5, 'yellow')
                if y in (16, 17, 18):
                    box(u-6, u-5, y, y, v-1, v+2, 'titanium')
                    box(u-1, u+2, y, y, v-6, v-4, 'steel')

            group = corner + ' | Service gallery'
            # The lower linking beams terminate at either side of the front
            # loading court. Only the two long sides have a continuous gallery.
            for i in range(4):
                box(18, 21, 13+i, 13+i, 10-2*i, 13, 'tungsten')
            box(17, 22, 17, 17, 0, 16, 'steel')
            box(17, 22, 18, 18, 0, 16, 'grate')
            box(22, 22, 18, 18, 0, 15, 'stainless')
            box(22, 22, 19, 19, 0, 14, 'frame')
            box(18, 21, 19, 21, 0, 9, 'glass')
            box(17, 22, 22, 22, 0, 10, 'tungsten')
            for z in (0, 4, 9):
                box(21, 22, 19, 21, z, z, 'titanium')
                box(22, 22, 21, 21, z, z, 'lamp')
            for x in (12, 13, 22, 23):
                box(x, x, 16, 16, 23, 25, 'tungsten')
            box(12, 23, 16, 16, 25, 25, 'grate')

            group = corner + ' | Hydraulic knuckle'
            # Short crosshead projecting beyond the main chords; concentric
            # journals are stepped on the square grid, their axes point outward.
            for a in range(-5, 6):
                for b in range(-5, 6):
                    d = a*a+b*b
                    if d > 28:
                        continue
                    box(15+a, 15+a, 31+b, 31+b, 18, 21, 'tungsten')
                    if d < 21:
                        mat = 'steel' if d > 10 else 'dark'
                        box(15+a, 15+a, 31+b, 31+b, 22, 22, mat)
                    if d <= 5:
                        box(15+a, 15+a, 31+b, 31+b, 23, 23, 'titanium')
                    if d <= 1:
                        box(15+a, 15+a, 31+b, 31+b, 24, 24, 'tungsten')
            for x in (12, 18):
                box(x, x, 28, 28, 22, 22, 'yellow')
                box(x, x, 34, 34, 22, 22, 'yellow')

            group = corner + ' | Shoulder saddle'
            for j in range(5):
                box(9-j, 16, 39+j, 39+j, 11, 15, 'steel')
                box(12, 15, 39+j, 39+j, 10-j, 14, 'tungsten')
            box(7, 18, 44, 44, 8, 18, 'tungsten')
            box(8, 17, 45, 45, 9, 17, 'stainless')
            box(9, 16, 46, 46, 10, 16, 'dark')

            group = corner + ' | Crown box girders'
            # Two continuous bridge girders straddle the eight car shafts.
            # Wide flanges, deep shadow webs and solid bearing diaphragms.
            box(0, 18, 47, 47, 8, 17, 'titanium')
            box(0, 18, 48, 48, 8, 17, 'tungsten')
            box(0, 17, 49, 51, 9, 10, 'steel')
            box(0, 17, 49, 51, 15, 15, 'dark')
            box(0, 18, 52, 52, 8, 17, 'steel')
            box(0, 18, 53, 53, 8, 17, 'grate')
            box(0, 18, 53, 53, 17, 17, 'stainless')
            for x in (0, 5, 10, 15, 17):
                box(x, x, 49, 51, 10, 16, 'steel')
                box(x, x, 49, 51, 17, 17, 'titanium')
            for x in (1, 6, 11):
                box(x, x+3, 50, 50, 16, 16, 'vent')
                box(x, x+1, 48, 48, 17, 17, 'lamp')
            box(12, 17, 47, 47, 0, 8, 'titanium')
            box(13, 16, 48, 51, 0, 8, 'tungsten')
            box(12, 17, 52, 52, 0, 8, 'steel')
            box(12, 17, 53, 53, 0, 8, 'grate')
            for z in (0, 4, 8, 12, 16):
                box(17, 18, 48, 51, z, z, 'steel')
                box(18, 18, 49, 50, z, z, 'red')

            group = corner + ' | Brake machinery'
            box(8, 16, 54, 54, 9, 16, 'dark')
            box(9, 15, 55, 56, 10, 15, 'vent')
            for x in (9, 12, 15):
                box(x, x, 55, 56, 9, 16, 'steel')
            box(8, 16, 57, 57, 9, 16, 'titanium')
            box(10, 14, 58, 58, 11, 14, 'grate')
            box(15, 15, 58, 58, 15, 15, 'red')
            box(15, 15, 59, 59, 15, 15, 'lamp')

    # Continue the north maintenance shaft through the centre diaphragm.
    for y in range(47, 54):
        del blocks[0, y, -13]
    for (x, y, z), (material, group) in blocks.items():
        put(x, y, z, material, group)
