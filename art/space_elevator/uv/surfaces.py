import math
import struct
import zlib
from functools import lru_cache

_LIGHTS = frozenset(("violet", "ice", "amber", "red", "white"))
# 金属度、感知粗糙度、定向拉丝振幅
_FINISH = {
    "ink":   (.86, .56, .065), "base":   (.94, .39, .115),
    "steel": (.98, .29, .285), "ivory":  (0., .34, .012),
    "uv":    (0., .31, .018), "gold":   (0., .38, .020),
    "copper":(.99, .27, .145), "glass":  (0., .15, .000),
    "black": (0., .79, .000), "teal":   (0., .66, .025),
}


SLOT = 128
PAD = 4
INNER = 120
SIZE = 512


def _edge(i):
    return min(INNER - 1, max(0, i))


def _png(buf, srgb):
    def chunk(tag, data):
        return (struct.pack(">I", len(data)) + tag + data +
                struct.pack(">I", zlib.crc32(tag + data) & 0xffffffff))

    stride = SIZE * 3
    raw = b"".join(b"\0" + buf[i:i+stride] for i in range(0, len(buf), stride))
    head = struct.pack(">IIBBBBB", SIZE, SIZE, 8, 2, 0, 0, 0)
    space = chunk(b"sRGB", b"\0") if srgb else chunk(b"gAMA", struct.pack(">I", 100000))
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", head) + space +
            chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


def _linear(v):
    v /= 255.
    return v / 12.92 if v <= .04045 else ((v + .055) / 1.055) ** 2.4

def _byte(v):
    return max(0, min(255, int(255 * v + .5)))

def _srgb(v):
    return _byte(12.92*v if v <= .0031308 else 1.055*v**(1/2.4)-.055)


def _grain(x, y, s):
    n = (x * 0x9E3779B1 + y * 0x85EBCA77 + s * 0xC2B2AE3D) & 0xFFFFFFFF
    n = ((n ^ (n >> 16)) * 0x7FEB352D) & 0xFFFFFFFF
    n = ((n ^ (n >> 15)) * 0x846CA68B) & 0xFFFFFFFF
    return (n ^ (n >> 16)) / 2147483648. - 1.

def _silk(x, y, s):
    x %= 120
    a = _grain(x, 0, s)
    z = y / 24. + 2.5 * _grain(x, 1, s)
    j = math.floor(z)
    t = z - j
    t = t * t * (3. - 2. * t)
    v = (1. - t) * _grain(x, j % 5, s + 1) + t * _grain(x, (j + 1) % 5, s + 1)
    return (.76 * a + .36 * v) * (.84 + .34 * _grain(x, 2, s))

def _sample(k, x, y):
    if not k: return 0.,1.,0.,0.,.55,0.
    if k in _LIGHTS: return 0., 1., 0., 1., .24, 0.
    m, r, b = _FINISH[k]
    x, y = x % 120, y % 120
    s = 8 * sum((i + 1) * ord(c) for i, c in enumerate(k))
    p, q = _grain(x, y, s), _grain(x, y, s + 1)
    if m > 0.:
        # 沿 V 的非周期密疏丝纹，纵向缓变，横向保持像素级细节。
        a = _silk(x, y, s + 2)
        line = .86 * a + .14 * _silk(x - 1, y, s + 2)
        h = (.065 + .48 * b) * line + .009 * p + .004 * q
        f = 1. + (.078 + .24 * b) * line + .012 * q + .005 * p
        r = max(r, .36 + .24 * r) - .046 * line + .012 * p
        return h, f, 0., 0., max(.38, r), m
    if k == "glass":
        u, v = x % 40, y % 40
        d = min(u, 40 - u, v, 40 - v)
        seam = max(0., 1. - d / 1.5)
        wire = float(u % 8 == 4) * (1. - seam)
        cell = _grain(x // 40, y // 40, s + 2)
        h = -.075 * seam + .009 * wire + .002 * p
        f = 1. + .045 * cell - .32 * seam + .048 * wire + .005 * q
        blue = .052 + .012 * cell + .009 * wire - .025 * seam
        return h, f, blue, 0., r + .085 * seam + .006 * p, m
    # 涂漆微粒与稀疏细斑。
    h = (.016 + .45 * b) * p + .007 * q
    f = 1. + .017 * q + .009 * p + .018 * p ** 7
    r += .021 * p + .013 * q
    if k == "black":
        h *= 1.85
        f += .032 * p
        r += .025 * q
    elif k == "teal":
        d = min(abs((2 * x + v + 12) % 24 - 12) for v in (y, -y))
        ridge = .5 + .5 * math.cos(math.pi * min(1., d / 3.5))
        h += .235 * ridge
        f += .055 * ridge
        r -= .065 * ridge
    return h, f, 0., 0., r, m


@lru_cache(maxsize=4)
def _atlas(items):
    maps = [bytearray(SIZE * SIZE * 3) for _ in range(4)]
    cols = SIZE // SLOT
    count = cols * cols
    edges = tuple(_edge(i - PAD) for i in range(SLOT))
    for slot, (k, color, gain) in enumerate(items + (("", "808080", 0.),)*(count-len(items))):
        rgb = tuple(map(_linear, bytes.fromhex(color)))
        power = min(1., max(0., gain / 3.6))
        field = [[_sample(k, x, y) for x in range(INNER)] for y in range(INNER)]
        ox = SLOT * (slot % cols)
        oy = SLOT * (slot // cols)
        for j, y in enumerate(edges):
            for i, x in enumerate(edges):
                h, f, blue, emission, rough, metal = field[y][x]
                left, right = field[y][_edge(x-1)][0], field[y][_edge(x+1)][0]
                up, down = field[_edge(y-1)][x][0], field[_edge(y+1)][x][0]
                dx, dy = left-right, down-up
                inv = .5/math.sqrt(dx*dx+dy*dy+4.)
                ao = 1.-min(.115, .16*sum(max(0., v-h) for v in (left, right, up, down)))
                p = 3*((oy+j)*SIZE+ox+i)
                maps[0][p:p+3] = bytes(_srgb(c*f+blue*t) for c,t in zip(rgb,(.055,.34,1.)))
                maps[1][p:p+3] = bytes(_srgb(c*power*emission) for c in rgb)
                maps[2][p:p+3] = bytes(map(_byte, (ao, rough, metal)))
                maps[3][p:p+3] = bytes(_byte(.5+v*inv) for v in (dx, dy, 2.))
    return tuple(_png(buf, i < 2) for i, buf in enumerate(maps))


def surface_maps(PAL):
    """按插入顺序返回 baseColor、emissive、ORM、OpenGL normal 四张 RGB8 PNG。"""
    return _atlas(tuple((k, color, gain) for k, (color, _, _, gain) in PAL.items()))
