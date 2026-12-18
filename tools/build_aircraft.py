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
        self.box(0,16 if b else 15,z,10,4,13,ink,dark)
        self.box(0,19.8,z-5.45,7.6,5.6,1.6,dark,alloy)
        self.box(0,22.8,z-5.45,5,.55,1.6,accent)
        for s in (-1,1):
            self.box(s*5.2,17,z,1.55,2.8,13.8,body,cheek)
            self.box(s*5.4,18.42,z-2.4,.7,.35,5,accent)
            self.box(s*3.6,15.4,z+7,2,1.3,.9,0xfff5c9,None,-1)
        # Glaze only the exposed faces. Both lower rails sit inside the sill, with
        # the windscreen toe and the headrest fairing flush against the end frames.
        def arch(d, top, width, shoulder):
            return [(x,y,z+d) for x,y in [(-4.95,18.24),(-4.82,shoulder),(-width,top),
                                         (width,top),(4.82,shoulder),(4.95,18.24)]]
        arches = [arch(-6.7,19.6,4.1,18.9), arch(-4.1,25.55,3.5,23.7),
                  arch(0,26.2,3.65,24), arch(3.9,25.45,3.45,23.6),
                  arch(6.7,19.1,4.05,18.65)]
        for a, c in zip(arches, arches[1:]):
            for j, tint in enumerate((0x197ca2,glass,0x80e2f4,glass,0x197ca2)):
                self.face(tint, [a[j],c[j],c[j+1],a[j+1]], 82)
        self.cap(arches[0], alloy)
        self.cap(arches[-1][::-1], dark)
        self.box(0,17.5,z+6.7,10,1.7,1.25,accent)
        self.box(0,17.45,z-6.7,10,1.8,1.25,alloy)
        self.box(0,17,z-11,5,1.4,8,body,dark)
        for i in range(3):
            self.box(0,17.8,z-13+i*1.6,3,.38,.65,ink)
        # Raised access covers, hinge bars, intake vanes and interrupted panel stripes.
        for s in (-1, 1):
            x = s * (14 if b else 9)
            wing = s * (22 if b else 16)
            y = 12.88 if b else 12.48
            self.box(wing,y,-10,4.8,.14,5.4,dark)
            self.box(wing,y+.09,-10,4.15,.09,4.8,cheek)
            for i in range(3):
                self.box(wing,y+.18,-11.4+1.3*i,3.2,.15,.57,ink)
            self.box(wing,y,-13.6,5,.18,.52,accent)
            self.box(x,16.8,-3,1,.32,3.2,rim)
            for j in (-1, 1):
                self.box(x+j*w*.44,10.6,front+.46,.42,5.2,.4,cheek)
                self.box(x+j*w*.75,11,back-1.06,.48,2.6,2.45,alloy)
                self.box(x+j*1.54,1.7,-10,.42,1.6,2.6,alloy,ink)
            self.box(s*4.5,18.8,z-4.3,.85,.9,2.4,alloy)
            self.box(s*4.6,18.95,z+2,.42,.5,6.3,dark)
            self.box(s*2.65,19.3,z+4.95,1.9,.66,1.2,ink)
            self.box(s*2.65,19.68,z+4.95,1.45,.14,.75,flame,None,-1)
            # Canopy hoop follows the rear shoulder of the glass.
            self.box(s*4.81,21,z-4,.45,5.8,.55,dark)
            rail = [(s*x,y) for x,y in [(4.57,23.5),(5.1,23.6),(3.78,25.8),(3.3,25.65)]]
            self.skin([(x,y,z-4.3) for x,y in rail], [(x,y,z-3.74) for x,y in rail], alloy)
        self.box(0,25.62,z-4,7.5,.37,.58,alloy,dark)
        return self.faces


def emplacement_mesh(aa):
    """Three local frames: fixed foundation, yaw carriage, recoiling elevation group."""
    base, cradle, gun = (Mesh(False) for _ in range(3))
    paint = 0x516783 if aa else 0x657550
    edge = 0x93a7b8 if aa else 0x9da882
    stripe = 0xff6438 if aa else 0xffb631
    pivot = 24 if aa else 22

    def pad(m, y, x, z, h, c, e):
        m.plate([(-x+.25*x,-z),(x-.25*x,-z),(x,-.72*z),(x,.72*z),
                 (x-.25*x,z),(-x+.25*x,z),(-x,.72*z),(-x,-.72*z)], y,h,c,e)

    # Broad adjustable outriggers on the flak mount, three splayed legs on the field gun.
    def leg(end_x, end_z, w):
        def ring(x,y,z):
            return [(x-w,y-1.6,z),(x-w,y+1.6,z),(x+w,y+1.6,z),(x+w,y-1.6,z)]
        base.skin(ring(0,8,0), ring(end_x,2.5,end_z), (dark,alloy,dark,ink))
        base.box(end_x,1,end_z,2*w+2,2,6,ink,dark)
        base.box(end_x,2.4,end_z,2*w+1,1,5,paint,alloy)
        base.box(end_x,3.35,end_z,2.4,1,2.4,stripe,ink)

    for side in (-1,1):
        for fore in ((-1,1) if aa else (-1,)):
            leg(side*(15 if aa else 12),fore*(13 if aa else 11),3 if aa else 2.3)
    if not aa:
        leg(0,16,2.4)
    if aa:
        pad(base,4,13,12,3,alloy,ink)
        pad(base,6,12,11,2,paint,dark)
    pad(base,9,10 if aa else 7,9 if aa else 6,4,dark,alloy)
    pad(base,10,9 if aa else 6,8 if aa else 5,1,rim,ink)
    pad(cradle,13,13 if aa else 9,10 if aa else 7,3,paint,dark)
    # Open rear station, operator footplate and fork-shaped trunnion.
    cradle.box(0,3,-12,14,1.4,11,dark,alloy)
    cradle.box(0,10,-15,5,9,5,alloy,ink)
    cradle.box(0,13.5,-15,12,2,9,ink,paint)
    cradle.box(0,18,-20,11,10,2,ink,paint)
    cradle.box(0,20.5,-21.1,7,1,.3,stripe)
    for side in (-1,1):
        x = side*(11 if aa else 7)
        cradle.box(x, (pivot+12)/2,0,4.2,pivot-10,9,alloy,paint)
        cradle.box(x+side*2.3,pivot-1,0,1.2,7,7,ink,alloy)
        cradle.box(x+side*3.1,pivot-1,0,.9,4,4,rim,dark)
        cradle.box(side*5,7,-8,2,7,3,alloy,ink)
        if aa:
            # Angled shield cheeks with hazard stripe, optics and recessed vents.
            for low,high,shade in [(11,26,paint),(26,28,stripe),(28,31,edge)]:
                x0 = 9 if low < 26 else 11
                outline = [(side*a,b) for a,b in [(x0,8),(18,4),(18,7),(x0,11)]]
                cradle.plate(outline,high,high-low,shade,shade)
            for i in range(3):
                cradle.box(side*18.1,15+i*2.4,5.55,.35,1,2.5,ink)
            cradle.box(side*15,17,-6,7,10,9,dark,paint)
            cradle.box(side*15,22,-6,7.5,1.5,9.5,alloy,ink)
            cradle.box(side*15,17,-10.65,4,2,.4,stripe)
            cradle.box(side*14,28.9,8.85,2.6,1,.5,flame,None,-1)
    gun.box(0,0,-1,20 if aa else 14,4,5,alloy,dark)
    gun.box(0,0,-4,9,7,9,paint,dark)
    for s in (-1,1):
        gun.box(s*3,0,-9,1.4,5,1.6,ink,alloy)
    # Raised collimator. The lens is inset in a dark frame.
    gun.box(0,4,0,4.2,2.2,6,dark,ink)
    gun.box(0,5.9,-1.5,3.6,2,1,alloy,ink)
    gun.box(0,6,-2.05,2.4,.9,.2,flame,None,-1)
    if not aa:
        gun.box(-10,-1,4,8,9,10,paint,dark)
        gun.box(-10,3.5,4,8.5,1,10.5,edge,alloy)
        gun.box(-10,-1,9.1,5,1,.3,gold)
        for i in range(6):
            x,y = -11+i*1.45, 4.4+min(i,5-i)*.58
            gun.box(x,y,4,1,1,4.2,0xf2c469,0xbe8939)
            gun.box(x,y,6.4,.75,.75,1,orange)
        gun.box(5,0,5,2,4,8,alloy,ink)
    # Tapered receivers, ribbed cooling shrouds and open muzzle brakes.
    for x in ([-5,5] if aa else [0]):
        length = 44 if aa else 37
        gun.shell(x,[(-6,0,3.3,3.4),(0,0,4.1,4.1),(11,0,4.1,4.1),(14,0,3.2,3.2)],
                  (edge,paint,paint,dark,ink,dark,paint,paint),dark)
        gun.box(x,4.1,6,5.2,.8,8,alloy,dark)
        gun.box(x,4.6,8,5,.3,1.8,stripe)
        gun.shell(x,[(13,0,3,3),(17,0,3,3),(length-9,0,2.2,2.2)],alloy,ink)
        for j in range(5):
            radius = 3.13 - j*.16
            z = 16+j*(3.6 if aa else 2.5)
            gun.shell(x,[(z,0,radius,radius),(z+1.25,0,radius,radius)],ink,dark)
        gun.shell(x,[(length-10,0,1.65,1.65),(length-4,0,1.65,1.65)],dark,ink)
        gun.shell(x,[(length-5,0,2.5,2.5),(length-1,0,2.5,2.5),(length,0,2.1,2.1)],alloy,rim)
        gun.shell(x,[(length-4.6,0,2.58,2.58),(length-3.3,0,2.58,2.58)],stripe,ink)
        for s in (-1,1):
            gun.box(x+s*2.51,0,length-2.1,.1,1.65,1.3,ink)
        gun.shell(x,[(length,0,1.55,1.55),(length+.1,0,1.55,1.55)],ink,ink)
    for s in (-1,1):
        # Bearing collars, handling rails and the flexible feed side of the carriage.
        x = s*(11 if aa else 7)
        for j in (-1,1):
            cradle.box(x+s*3.61,pivot-1,j*1.3,.35,.7,.65,ink)
            cradle.box(x+s*2.19,15,j*3,.65,5,.55,rim)
        cradle.box(s*5,16.8,-18,1,1,7,alloy)
        cradle.box(s*5,15,-15,1,4,1,paint)
        for i in range(3):
            base.box(s*(7 if aa else 4),10.22,-2.6+i*2.6,.9,.54,.85,alloy)
        if aa:
            for j in range(4):
                cradle.box(s*15,14+j*1.8,-10.64,5,.55,.4,ink)
            gun.box(s*5,4.4,3,3,.54,1.4,edge)
            gun.box(s*5,4.51,3,1,.55,1.45,ink)
    return base.faces, cradle.faces, gun.faces


def payload():
    """Compact ceramic cargo shell. Model only, no change to hitbox or behaviour."""
    p = Mesh(False)
    p.shell(0,[(-7,0,2,2),(-5,0,4,4),(3,0,4,4),(5,0,3,3),(7,0,2,2)],alloy,dark)
    for z,c,w in [(-4,gold,4.12),(-3,ink,4.14),(1,dark,4.12),(2,orange,4.15)]:
        p.shell(0,[(z,0,w,w),(z+.78,0,w,w)],c,c)
    for side in (-1,1):
        p.box(side*4,0,-4.4,4.1,.8,5.2,dark,alloy)
        p.box(0,side*4,-4.4,.8,4.1,5.2,dark,alloy)
        p.box(side*4.1,0,0,.3,1,1.35,orange,None,-1)
    for row in p.faces:
        for i in range(2,14,3):
            x,y,z=row[i:i+3]
            row[i:i+3]=[x,round(8-z,3),y]
    return p.faces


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


def ammunition(aa):
    def draw(r):
        # A single belted steel shell or a pair of narrower copper cartridges.
        shadow, case, highlight = (alloy, rim, white) if aa else (0x84442d, 0xd17a4b, 0xffbc7c)
        for x in ([4] if aa else [1, 8]):
            width = 8 if aa else 7
            r(x, 7, width, 8, ink)
            r(x+1, 5, width-2, 3, ink)
            r(x+2, 2, width-4, 4, ink)
            r(x+3, 1, width-6, 1, ink)
            r(x+3, 2, width-6, 1, white)
            r(x+3, 3, width-6, 3, orange if aa else gold)
            r(x+2, 6, width-4, 2, shadow)
            r(x+1, 8, width-2, 4, shadow)
            r(x+1, 8, width-3, 4, case)
            r(x+2, 8, 1, 4, highlight)
            r(x+1, 13, width-2, 1, case)
            if aa:
                r(x+1, 9, width-2, 1, red)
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
    (path / "impact_bomb.json").write_text(json.dumps(payload(), separators=(',',':')) + "\n")
    path = ART / "emplacements"
    path.mkdir(parents=True, exist_ok=True)
    for aa, key in [(True, "anti_air_gun"), (False, "ground_machine_gun")]:
        for part, faces in zip(("base","cradle","barrels"), emplacement_mesh(aa)):
            assert all(len(row) == 14 for row in faces)
            (path / f"{key}_{part}.json").write_text("[\n" + ",\n".join(json.dumps(row,separators=(',',':')) for row in faces) + "\n]\n")
    sprite(ART / "textures/item/anti_air_round.png",16,16,ammunition(True))
    sprite(ART / "textures/item/ground_machine_gun_round.png",16,16,ammunition(False))
    sprite(ART / "textures/item/anti_air_gun_kit.png",16,16,emplacement(True))
    sprite(ART / "textures/item/ground_machine_gun_kit.png",16,16,emplacement(False))
    sprite(ART / "textures/entity/star_pilot.png",64,64,pilot)
