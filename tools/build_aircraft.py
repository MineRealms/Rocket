"""Source meshes and sprites for the two single-seat aircraft. Run with Python 3.10+."""
import json
from build_exchange import ART, sprite

ink, dark, alloy, rim, white = 0x101825, 0x283649, 0x596e82, 0x9fb4bf, 0xe0edf0
flame, blue, gold, orange = 0x72f6ff, 0x167cab, 0xffc04f, 0xe85421
glass, red = 0x48cfef, 0xff4337


class Mesh:
    def __init__(self, bomber):
        self.faces = []
        self.bomber = bomber

    def face(self, color, points, alpha=255):
        if len(points) == 3:
            points = [*points, points[-1]]
        assert len(points) == 4
        self.faces.append([color, alpha, *(round(v, 3) for p in points for v in p)])

    def skin(self, a, b, color, alpha=255):
        for i in range(len(a)):
            j = (i + 1) % len(a)
            self.face(color[i] if isinstance(color, tuple) else color, [a[i], b[i], b[j], a[j]], alpha)

    def cap(self, ring, color, alpha=255):
        if len(ring) <= 4:
            self.face(color, ring, alpha)
        else:
            for i in range(1, len(ring)-1):
                self.face(color, [ring[0], ring[i], ring[i+1]], alpha)

    def shell(self, x, sections, colors, end, alpha=255):
        # Octagonal cross sections, from aft to nose. Width and height are half extents.
        def ring(section):
            z, y, w, h = section
            return [(x+w*dx, y+h*dy, z) for dx, dy in
                    [(-.6,1),(.6,1),(1,.5),(1,-.55),(.56,-1),(-.56,-1),(-1,-.55),(-1,.5)]]
        rings = [ring(s) for s in sections]
        self.cap(rings[0], end, alpha)
        for a, b in zip(rings, rings[1:]):
            self.skin(a, b, colors, alpha)
        self.cap(rings[-1][::-1], end, alpha)

    def plate(self, outline, y, thick, color, edge=dark, alpha=255):
        # Convex planform. The upper surface faces +Y on both mirrored halves.
        if sum(x*z2-z*x2 for (x,z),(x2,z2) in zip(outline, outline[1:]+outline[:1])) > 0:
            outline = outline[::-1]
        top = [(x, y, z) for x,z in outline]
        self.cap(top, color, alpha)
        if thick:
            base = [(x, y-thick, z) for x,z in outline]
            self.cap(base[::-1], edge if color == dark else color, alpha)
            self.skin(base, top, edge, alpha)

    def box(self, x, y, z, w, h, d, color, edge=None, alpha=255):
        self.plate([(x-w/2,z-d/2),(x-w/2,z+d/2),(x+w/2,z+d/2),(x+w/2,z-d/2)],
                   y+h/2, h, color, color if edge is None else edge, alpha)

    def vane(self, x, side, outline, width, color, edge):
        # A canted stabilizer, coordinates are (z, y).
        if sum(z*v-y*w for (z,y),(w,v) in zip(outline,outline[1:]+outline[:1])) > 0:
            outline = outline[::-1]
        right = [(x+width/2+side*(y-14)*.20,y,z) for z,y in outline]
        left = [(a-width,b,c) for a,b,c in right]
        self.cap(right, color)
        self.cap(left[::-1], color)
        self.skin(left, right, edge)

    def assemble(self):
        b = self.bomber
        body, accent, light = (0x485769, gold, 0xff8635) if b else (white, orange, flame)
        cheek = 0x768c9f if b else 0xb1cbd5
        # A recessed seat, broad shoulder armour and a separately tapered bow.
        panels = (body,cheek,body,alloy,dark,alloy,body,cheek)
        if b:
            self.shell(0,[(-32,12,5,3),(-21,12,9,6),(8,12,9,6),(26,12,7,5),(34,11,4,3)],panels,dark)
            self.box(0,6,0,14,6,24,alloy,ink)
            for s in (-1,1):
                self.box(s*3.3,2.8,0,6.2,.7,23,dark)
                self.box(s*6.8,4.8,0,.8,1,16,accent)
            self.box(0,11,34.7,4,2,1.4,ink)
            self.box(0,11,35.5,2,1,.3,light,None,-1)
        else:
            self.shell(0,[(-25,11,4,3),(-12,11,6.8,5),(9,11,6.7,5),(20,11,4.4,3.6),(28,10,.9,1)],panels,dark)
            self.box(0,10,28.5,1.2,1.2,2.4,alloy)
            self.plate([(-1.6,13),(1.6,13),(.45,26),(-.45,26)],14.4,0,orange)
        # Double swept planforms and inlaid high-visibility unit markings.
        for side in (-1,1):
            def plate(points,y,h,c,e=dark):
                self.plate([(side*x,z) for x,z in points], y,h,c,e)
            if b:
                plate([(5,22),(35,-1),(35,-14),(5,-24)],12.4,3.6,body,ink)
                plate([(7,22),(35,.55),(35,-2),(7,18)],12.6,2,rim,alloy)
                plate([(17,9),(30,-1),(30,-13),(17,-17)],12.8,.6,alloy,dark)
                plate([(26,7.1),(29,4.8),(29,-16),(26,-17.1)],13,.75,accent)
                plate([(30,4),(31.3,3),(31.3,-15),(30,-15.5)],13,.7,white)
                plate([(32,2),(35,0),(35,-14),(32,-15)],13.2,3.4,dark)
                self.vane(5*side,side,[(-12,14),(-28,28),(-33,28),(-30,13)],1.9,body,ink)
                self.vane(5*side,side,[(-23.4,24),(-26,26),(-32.4,26),(-32,24)],2.1,accent,accent)
                plate([(3,-19),(17,-27),(16,-31),(3,-29)],15.2,1.8,cheek)
            else:
                plate([(5,13),(29,-11),(28,-19),(5,-15)],12.1,2.2,body,alloy)
                plate([(7,12),(29,-10),(29,-12),(7,9)],12.35,1.6,rim,dark)
                plate([(11,3),(23,-9),(19,-16),(11,-14)],12.4,.55,0x41637e,alloy)
                plate([(20,-.8),(23,-3.8),(23,-18.2),(20,-17.7)],12.6,.6,accent)
                plate([(24,-4.8),(25,-5.8),(25,-18.4),(24,-18.2)],12.6,.6,ink)
                self.vane(side*10,side,[(-8,14),(-22,26),(-27,26),(-24,14)],1.6,body,dark)
                self.vane(side*10,side,[(-17.1,22),(-20,24.5),(-26.6,24.5),(-26,22)],1.8,accent,accent)
                plate([(5,-16),(20,-23),(18,-26),(5,-24)],13.1,1.5,alloy)
                # Exhaust shrouds and twin forward cannon barrels.
                self.box(side*6.2,9,15,2,2,13,dark,ink)
                self.box(side*6.2,9,21.8,2.2,2.1,2,alloy)
                self.box(side*6.2,9,23,.9,.9,.5,flame,None,-1)
            tip = 34.6 if b else 28.7
            self.box(side*tip,12,-7 if b else -14,1.65,2.6,10,dark)
            self.box(side*tip,12,-1.8 if b else -8.8,1.45,1.7,.6,red if side==1 else flame,None,-1)
            # Engine blocks, layered rear nozzle and segmented intake grille.
            x = side*(14 if b else 9)
            w = 5.7 if b else 3.7
            back = -31 if b else -25
            front = 13 if b else 8
            self.shell(x,[(back,11,w*.8,3.4),(-16,11,w,5.6),(front-5,11,w,5.3),(front,10,w*.85,4)],
                       (cheek,body,dark,alloy,ink,alloy,dark,body),ink)
            self.shell(x,[(back-2,11,.74*w,3.1),(back+.3,11,.84*w,3.5)],alloy,ink)
            self.shell(x,[(back-2.25,11,.57*w,2.4),(back-2.1,11,.57*w,2.4)],light,light,-1)
            self.box(x,11,back-2.4,w*.59,2,.4,0xfff5d5,None,-1)
            for y in [8.4,10,11.6]:
                self.box(x,y,front+.12,1.26*w,.53,.6,alloy)
            for i in range(4):
                self.box(x,16.68,-14+i*2.45,w, .45,1.2,ink)
            self.box(x,16.64,-3,w*.94,.42,3,accent)
            self.box(x,4,-10,2.5,5,3,alloy)
            self.box(x,1.55,-10,3.1,2.7,7,ink,ink)
            self.box(x,1.2,-10,3.25,.6,5.5,rim)
        self.box(0,4.6,15,2.6,6,3,alloy)
        self.box(0,1.55,15,3.1,2.7,6,ink)
        # Recessed cockpit and angled glazed windscreen. Keep the camera clear of opaque bars.
        z = 6 if b else 3
        self.box(0,16 if b else 15,z,12,4,15,ink,dark)
        self.box(0,20,z-6.8,9,9,2,dark,alloy)
        self.box(0,24.7,z-6.8,6,1,2,accent)
        for s in (-1,1):
            self.box(s*6.2,17,z,1.4,3,16,body,cheek)
            self.box(s*6.3,18.6,z-3,1,.5,6,accent)
            self.box(s*4,15.4,z+8,2.3,1.3,.9,0xfff5c9,None,-1)
        self.shell(0,[(z-8,19,5.7,2),(z-5,25,7.1,8),(z+4,25,7.1,8),(z+11,19,5.2,2)],
                   (glass,glass,0x147699,blue,blue,blue,0x147699,glass),glass,90)
        self.box(0,17,z+9,11,1.4,1.4,accent)
        self.box(0,17,z-12,5,1.4,6,body,dark)
        for i in range(3):
            self.box(0,17.8,z-13+i*1.6,3,.38,.65,ink)
        return self.faces


def kit(bomber):
    def draw(r):
        accent = gold if bomber else orange
        for z in range(14):
            wing = [0,0,1,2,3,5,7,7,7,7,7,4,2,2][z] if bomber else [0,0,1,1,1,2,3,4,5,6,7,7,2,2][z]
            r(6-wing+min(wing,2),z+1,min(16,4+2*max(0,wing-2)),1,ink)
            r(8-wing,z+1,wing*2,1,alloy if bomber else rim)
        r(6,2,4,12,dark if bomber else white)
        r(7,1,2,3,accent)
        r(7,4,2,4,blue)
        r(7,4,2,1,flame)
        for x in [3,10]:
            r(x,8,3,7,ink)
            r(x+1,8,1,5,accent)
            r(x+1,14,1,1,flame)
    return draw


def emplacement(aa):
    def draw(r):
        mark = orange if aa else 0xa1ac65
        r(6,9,4,5,ink)
        r(7,9,1,5,alloy)
        r(2,13,12,2,ink)
        r(4,13,8,1,rim)
        for i in range(4):
            r(4-i,10+i,2,2,dark)
            r(10+i,10+i,2,2,dark)
        for offset in ([0,3] if aa else [0]):
            for i in range(6):
                x,y = 6+i+offset,6-i if aa else 5
                r(x,y,2,3,ink)
                r(x,y,1,1,rim)
            r(11+offset,1 if aa else 5,2,2,mark)
        r(1,5,8,6,ink)
        r(2,6,6,3,alloy)
        r(2,6,5,1,mark)
        r(6,8,2,2,gold)
    return draw


def pilot(r):
    r(0,0,64,64,dark)
    r(0,8,36,9,white)
    r(0,9,36,6,ink)
    r(8,10,10,4,blue)
    r(9,10,5,1,flame)
    r(48,0,16,6,orange)
    r(48,10,14,7,alloy)
    r(50,12,4,1,ink)
    r(0,25,32,11,orange)
    r(0,32,32,3,dark)
    for x in [7,13]:
        r(x,25,2,10,white)
    r(9,28,4,5,ink)
    r(10,29,2,1,flame)
    for x in [0,25]:
        r(x,45,18,5,orange)
        r(x,48,18,1,white)
        r(x,52,18,1,alloy)


if __name__ == "__main__":
    path = ART / "airframes"
    path.mkdir(parents=True, exist_ok=True)
    for bomber, key in enumerate(["space_fighter","space_bomber"]):
        mesh = Mesh(bomber).assemble()
        for row in mesh:
            assert len(row) == 14
            assert max(map(abs,row[2::3]+row[4::3])) <= (36 if bomber else 30)
            assert min(row[3::3]) >= 0 and max(row[3::3]) < 3*16
            a,b,c = (row[i:i+3] for i in [2,5,8])
            u,v = ([p-q for p,q in zip(v,a)] for v in (b,c))
            assert any(abs(u[i]*v[i-1]-v[i]*u[i-1]) > 1e-6 for i in range(3)), row
        (path / f"{key}.json").write_text("[\n" + ",\n".join(json.dumps(row,separators=(',',':')) for row in mesh) + "\n]\n")
        sprite(ART / f"textures/item/{key}_kit.png",16,16,kit(bomber))
    sprite(ART / "textures/item/anti_air_gun_kit.png",16,16,emplacement(True))
    sprite(ART / "textures/item/ground_machine_gun_kit.png",16,16,emplacement(False))
    sprite(ART / "textures/entity/star_pilot.png",64,64,pilot)
    sprite(ART / "textures/entity/aircraft_white.png",2,2,lambda r:r(0,0,2,2,0xffffff))
