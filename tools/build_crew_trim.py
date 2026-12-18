"""Build close-range visual trim only. Keep the pressure shells and collision exports intact.
Run with Python 3 and Pillow >= 10.1 from anywhere. Coordinates use each vehicle's payload frame.
"""
from math import cos, sin, tau, hypot
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

OUT = Path(__file__).resolve().parents[1] / 'forge/src/main/resources/assets/immersiveastra/spacecraft/cockpit'
OUT.mkdir(parents=True, exist_ok=True)
atlas = Image.new('RGB', (1024, 512))
tiles = {}


def tile(name, color, detail=None):
    image = Image.new('RGB', (128, 128), '#' + color)
    d = ImageDraw.Draw(image)
    if detail in ('plate', 'grill', 'switches'):
        d.rectangle((3, 3, 124, 124), outline='#627482', width=2)
        d.line((6, 6, 121, 6), '#ecf0ea', 2)
        for x in (11, 116):
            for y in (11, 116):
                d.ellipse((x-4, y-4, x+4, y+4), '#66747d')
                d.line((x-2, y+1, x+2, y-1), '#25313f', 2)
    if detail == 'grill':
        for y in range(21, 112, 10):
            d.rectangle((14, y, 113, y+6), '#1e2d3b')
            d.line((14, y+7, 113, y+7), '#dee6e9', 2)
    if detail == 'hazard':
        for x in range(-128, 128, 32):
            d.polygon([(x,127), (x+15,127), (x+143,0), (x+128,0)], '#232b32')
    if detail == 'switches':
        for x in (25, 51, 77, 103):
            for y in (33, 66, 99):
                d.rectangle((x-9, y-12, x+9, y+9), '#101c25')
                d.rectangle((x-6, y-9, x+6, y+3), '#afbbc0' if y != 33 else '#e3a446')
                d.line((x-5, y-8, x+5, y-8), '#fbf2d3', 2)
    if detail == 'lcd':
        for y in range(0, 128, 4):
            d.line((0, y, 127, y), '#112130')
        d.rectangle((0, 0, 127, 21), '#18384a')
        d.line((0, 22, 127, 22), '#2b7c88', 2)
        d.line((0, 97, 127, 97), '#285162', 1)
    if detail == 'label':
        d.text((64, 63), name, fill='#e7ede8', font=ImageFont.load_default(size=29), anchor='mm')
    u, v = len(tiles) % 8 * 128, len(tiles) // 8 * 128
    atlas.paste(image, (u, v))
    tiles[name] = [((u+x)/1024, 1-(v+y)/512) for x,y in ((2,126),(126,126),(126,2),(2,2))]


for key, rgb in dict(white='d8deda', edge='eef3ea', metal='91a0a9', gray='546574',
                     slate='354653', rubber='17232e', ink='0c141d', gold='ffa931',
                     red='da573f', cyan='90ede7', light='f3fff8', blue='387991').items():
    tile(key, rgb)
tile('plate', 'c1cbd0', 'plate')
tile('vent', '84929b', 'grill')
tile('switches', '53616a', 'switches')
tile('hazard', 'f3af36', 'hazard')
tile('lcd', '09151e', 'lcd')
for badge in ('S-50', 'C-20', 'HATCH', 'RCS', 'ECS', 'MAIN', 'BUS A', 'BUS B', 'AUX'):
    tile(badge, '263a47', 'label')
atlas.save(OUT / 'trim.png')
(OUT / 'trim.mtl').write_text('newmtl trim\nKd 1 1 1\nd 1\nillum 2\nmap_Kd trim.png\n', encoding='ascii')


class Mesh:
    """Author a single textured Assimp mesh. Face the camera along local +Z."""
    def __init__(self, name):
        self.name = name
        self.vertices = {}
        self.faces = []
        self.frame()

    def frame(self, x=0, y=0, z=0, angle=0):
        self.origin = x,y,z
        self.c, self.s = round(cos(angle),8), round(sin(angle),8)

    def point(self, x,y,z):
        a,b,c = self.origin
        # Assimp reflects Z on import, so reverse face winding too.
        p = (a + self.c*x + self.s*z, b+y, -c + self.s*x - self.c*z)
        return self.vertices.setdefault(tuple(round(v,5) for v in p), len(self.vertices)+1)

    def box(self, x,y,z, w,h,d, material, sides=None, roll=0):
        assert min(w,h,d) > 0
        vs = [self.point(x+i*w*cos(roll)/2-j*h*sin(roll)/2, y+i*w*sin(roll)/2+j*h*cos(roll)/2, z+k*d/2)
              for k in (-1,1) for i,j in ((-1,-1),(1,-1),(1,1),(-1,1))]
        self.faces.append(([vs[i] for i in (4,5,6,7)],material))
        self.faces.append(([vs[i] for i in (1,0,3,2)],sides or material))
        for i in range(4):
            j = (i+1)%4
            self.faces.append(([vs[t] for t in (i,j,j+4,i+4)],sides or material))

    def rim(self, x,y,z, w,h, trim,d, material):
        for side in (-1,1):
            self.box(x+side*(w+trim)/2,y,z,trim,h,d,material)
            self.box(x,y+side*(h+trim)/2,z,w+2*trim,trim,d,material)

    def export(self):
        assert len(tiles) <= 32
        points = list(self.vertices)
        normals = {}
        refs = []
        for face, mat in self.faces:
            a,b,c = (points[i-1] for i in reversed(face[1:]))
            u = [v-o for v,o in zip(b,a)]
            v = [v-o for v,o in zip(c,a)]
            n = tuple(u[i-2]*v[i-1] - u[i-1]*v[i-2] for i in range(3))
            length = hypot(*n)
            assert length > 1e-8 and len(set(face)) == 4, (self.name, face)
            normal = tuple(round(x/length, 4) for x in n)
            refs.append(normals.setdefault(normal,len(normals)+1))
        if self.name in ('c20_door','c20_frame'):
            assert max(p[0] for p in points) <= 2.55
        with (OUT / (self.name + '.obj')).open('w', encoding='ascii', newline='\n') as f:
            f.write('mtllib trim.mtl\no '+self.name+'\nusemtl trim\ns off\n')
            for x,y,z in self.vertices:
                f.write(f'v {x:g} {y:g} {z:g}\n')
            for coords in tiles.values():
                for u,v in coords:
                    f.write(f'vt {u:.7f} {v:.7f}\n')
            for x,y,z in normals:
                f.write(f'vn {x:g} {y:g} {z:g}\n')
            for (face, mat), ref in zip(self.faces,refs):
                uv = list(tiles).index(mat)*4+1
                f.write('f '+' '.join(f'{face[i]}/{i+uv}/{ref}' for i in (3,2,1,0))+'\n')
        print(self.name, len(self.faces)*2, 'triangles')


def display(m, x,y,z, w,h, badge):
    # The panel's visible face is at z. Keys sit below the glass.
    b=m.box
    b(x,y-.14*h,z-.066,w*1.22,h*1.61,.115,'slate','rubber')
    b(x,y,z-.008,w,h,.016,'lcd','ink')
    m.rim(x,y,z+.002,w,h,.036*w,.04,'ink')
    m.rim(x,y,z-.006,w*1.072,h+.072*w,.018*w,.024,'metal')
    b(x,y+h*.62,z+.012,w*1.22,h*.074,.10,'gray','slate')
    b(x,y+h*.62,z+.065,w*.25,h*.064,.009,'blue')
    ky=y-.784*h
    b(x,ky,z,w*1.14,h*.235,.026,'gray','metal')
    b(x-w*.39,ky,z+.022,w*.26,h*.182,.023,badge,'rubber')
    for k in range(5):
        a=x+w*(k*.125-.16)
        b(a,ky,z+.028,w*.086,h*.125,.058,'edge' if k<4 else 'gold','rubber')
    for i in (-1,1):
        b(x+i*w*.522,ky,z+.028,w*.045,h*.16,.04,'rubber')
        b(x+i*w*.522,ky,z+.056,w*.032,h*.065,.024,'metal')


def window(m, x,y,z, w,h):
    m.rim(x,y,z+.043,w,h,.065,.112,'rubber')
    m.rim(x,y,z+.058,w+.13,h+.13,.085,.157,'metal')
    m.rim(x,y,z+.026,w+.30,h+.30,.050,.086,'white')
    for s in (-1,1):
        for j in (-1,1):
            m.box(x+s*(w/2+.093),y+j*(h/2+.088),z+.106,.11,.10,.09,'gray')
            m.box(x+s*(w/2+.093),y+j*(h/2+.088),z+.159,.054,.054,.025,'edge',roll=tau/8)


def avionics(m,x,y,z,w,h,label):
    b=m.box
    b(x,y,z+.038,w,h,.10,'plate','gray')
    b(x,y+.36*h,z+.105,w*.70,h*.108,.047,label,'slate')
    b(x,y+.122*h,z+.112,w*.76,h*.29,.07,'vent','slate')
    b(x,y-.21*h,z+.106,w*.68,h*.317,.05,'switches','rubber')
    b(x,y-.43*h,z+.091,w*.58,h*.035,.029,'gold')


def seat(m,x,y,z,w):
    for s in (-1,1):
        m.box(x+s*w*.39,y,z,.15,.83,.22,'slate','gray')
        m.box(x+s*w*.31,y-.22,z+.111,.072,.152,.042,'metal')
        m.box(x+s*w*.31,y-.22,z+.141,.045,.07,.03,'red')
    m.box(x,y+.52,z+.015,.56,.24,.24,'slate','rubber')
    m.box(x,y+.53,z+.141,.46,.144,.028,'gray')


def cabin(c20):
    m = Mesh('c20_deck' if c20 else 's50_deck')
    b=m.box
    if c20:
        # Crew look south (+Z) in the C-20 and north (-Z) in the S-50.
        m.frame(angle=tau/2)
        window(m,0,2.55,-2.12,1.72,1.1)
        for s in (-1,1):
            avionics(m,s*1.53,2.27,-2.12,.79,1.67,'ECS' if s==1 else 'RCS')
            b(s*1.515,3.42,-2.07,.90,.46,.125,'plate','metal')
            b(s*1.515,3.42,-1.99,.78,.30,.067,'vent','gray')
            b(s*.79,1.68,-1.72,.48,.47,.69,'gray')
            b(s*1.061,1.53,-1.52,.056,.73,.474,'metal')
        b(0,1.62,-1.72,1.54,.54,.693,'slate')
        # Guarded circuit breakers and ventilation slots on the glare shield.
        for k in (-1,0,1):
            b(k*.67,1.936,-1.68,.584,.036,.36,'gray','metal')
            for j in range(7):
                b(k*.67+(j-3)*.068,1.955,-1.748,.05,.019,.14,'rubber')
            for j in range(5):
                b(k*.67+(j-2)*.093,1.965,-1.571,.063,.049,.057,
                  'gold' if j==4 else 'edge','slate')
            b(k*.67,1.045,-1.335,.553,.288,.081,'vent','gray')
        b(0,3.5,-2.04,2,.31,.20,'white','gray')
        b(0,3.5,-1.93,.52,.236,.03,'C-20','slate')
        for i in (-1,0,1):
            display(m,i*.703,1.623,-1.30,.563,.397,('RCS','MAIN','ECS')[i+1])
        for x in (0,1.30):
            seat(m,x,1.675,.776,.88)
        for s in (-1,1):
            b(s*1.43,4.39,0,.55,.17,3.94,'plate','gray')
            b(s*1.43,4.265,0,.36,.11,3.55,'slate')
            b(s*1.43,4.198,0,.23,.039,3.26,'light')
            b(s*1.62,1.26,2.04,.85,1.77,.227,'plate','metal')
            avionics(m,s*1.62,1.32,1.913,.71,1.5,'AUX')
    else:
        for i in (-1,0,1):
            window(m,i*2.2,.45,-3.78,.6 if i else 1.30,1.46)
            display(m,i*1.55,-.30,-1.058,1.17,.638,('RCS','MAIN','ECS')[i+1])
            seat(m,i*1.55,-.54,1.72,1.15)
        for s in (-1,1):
            avionics(m,s*1.267,.444,-3.78,.781,1.65,'BUS A' if s<0 else 'BUS B')
            avionics(m,s*3.232,.302,-3.78,.757,1.91,'RCS' if s<0 else 'ECS')
            b(s*2.355,-.606,-1.372,.158,1.518,.748,'plate','gray')
            b(s*2.355,-.186,-.96,.092,.236,.143,'gold')
            b(s*1.71,1.613,-2.861,2.535,.207,.304,'metal','gray')
            b(s*1.71,1.587,-2.681,2.261,.083,.087,'light')
            b(s*1.71,1.503,-2.837,2.224,.038,.19,'light')
            m.frame(3.78*s,0,0,-s*tau/4)
            window(m,-s*2.075,.45,0,.85,1.46)
            avionics(m,-s*1.1,.22,0,.636,1.83,'AUX')
            m.frame()
        b(0,1.684,-2.804,.963,.276,.236,'S-50','gray')
        b(0,2.705,0,1.787,.173,1.787,'slate')
        b(0,2.614,0,1.471,.048,1.471,'light')
    m.export()

def hatch(c20):
    # These are separate meshes so that the interior release and the outer face
    # follow the SAME translation as the pressure door, including during egress.
    x,y,z,w,h = (2.30,1.58,0,1.35,2.30) if c20 else (3.89,-.35,.825,1.65,2.90)
    door = Mesh('c20_door' if c20 else 's50_door')
    for side in (-1,1):
        door.frame(x,y,z,side*tau/4)
        t=.09 if c20 else .11
        b=door.box
        door.rim(0,0,t+.015,w-.21,h-.21,.07,.054,'rubber')
        for s in (-1,1):
            b(s*(w/2-.18),0,t+.031,.10,h-.32,.086,'metal','slate')
            for r in (-1,1):
                b(s*(w/2-.18),r*(h/2-.277),t+.077,.145,.167,.078,'gray','rubber')
                b(s*(w/2-.18),r*(h/2-.277),t+.127,.076,.081,.047,'gold')
        b(0,.27*h,t+.042,.706,.42,.098,'slate','metal')
        b(0,.27*h,t+.099,.606,.253,.038,'HATCH','rubber')
        b(0,-.29*h,t+.047,.777,.287,.10,'vent','slate')
        b(0,-h*.427,t+.038,w-.39,.078,.055,'hazard','rubber')
        # C-20 already has a yellow interior release. Trim its seats and
        # retain enough space for the exterior pull inside the contact plane.
        px, py = (.125,-.08) if c20 and side < 0 else (0,0)
        b(px,py,t+.018,.659,.207,.042,'slate','metal')
        for s in (-1,1):
            b(px+s*.235,py,t+.071,.058,.075,.085,'rubber')
        if not c20 or side > 0:
            b(0,0,t+.111,.56,.064,.06,'gold')
    door.export()

    m = Mesh('c20_frame' if c20 else 's50_frame')
    m.frame(x,y,z,-tau/4)
    m.rim(0,0,.177 if c20 else .183,w+.04,h+.034,.088,.119,'gray')
    m.rim(0,0,.177 if c20 else .183,w+.224,h+.218,.063,.082,'metal')
    for s in (-1,1):
        m.box(s*(w/2+.062),0,.241,.046,h*.68,.023,'gold')
    if c20:
        # Side collar at x=2.55. Reinforce the eight original gasket segments
        # from behind it; never cross the mating face or narrow the aperture.
        m.frame(2.30,1.63,0,tau/4)
        m.rim(0,.11,.101,1.63,2.41,.162,.15,'slate')
        for s in (-1,1):
            for i in range(7):
                m.box(s*.903,-.742+i*.29,.187,.103,.101,.077,'metal',roll=tau/8)
            m.box(s*1.04,.097,.056,.116,2.18,.104,'metal','slate')
            for r in (-1,1):
                m.box(s*1.04,.097+r*.653,.14,.172,.236,.145,'rubber')
                m.box(s*1.04,.097+r*.653,.212,.119,.143,.052,'gold')
        m.box(0,1.508,.052,1.55,.24,.13,'hazard','slate')
        m.box(0,1.50,.127,.62,.211,.048,'C-20','rubber')
    m.export()


for medium in (True, False):
    cabin(medium)
    hatch(medium)


def outer_capsule():
    """Hull fittings in payload-local space. The +X mating face is at 2.55."""
    m = Mesh('c20_shell')
    b = m.box
    for side in range(4):
        m.frame(angle=side*tau/4)
        for height, thickness, color in ((.30,.17,'gray'),(.47,.09,'gold'),(4.31,.21,'slate'),(4.55,.115,'metal')):
            b(0,height,2.34,4.58,thickness,.132,color)
        for s in (-1,1):
            b(s*2.154,2.35,2.347,.172,3.77,.166,'metal','gray')
            for y in (.75,2.87,3.97):
                b(s*2.154,y,2.43,.259,.22,.12,'slate')
                b(s*2.154,y,2.499,.122,.12,.04,'edge',roll=tau/8)
            b(s*1.82,2.36,2.332,.105,3.66,.114,'gray')
            b(s*1.65,2.36,2.343,.082,3.66,.115,'gold' if s<0 else 'metal')
            for y in (1.22,2.87,3.77):
                b(s*1.734,y,2.416,.334,.102,.095,'slate')
            if side != 1:
                for y in (1.17,2.53,3.77):
                    b(s*1.323,y,2.323,.51,1.02,.092,'plate','gray')
        if side == 0:
            m.rim(0,2.55,2.369,1.74,1.12,.095,.217,'rubber')
            m.rim(0,2.55,2.36,1.93,1.31,.078,.16,'metal')
            b(0,3.375,2.426,2.28,.127,.342,'gray')
            b(0,3.866,2.337,1.727,.49,.09,'C-20','slate')
            b(0,1.117,2.339,1.904,.915,.132,'plate','metal')
            b(0,1.12,2.423,1.4,.548,.073,'vent','slate')
        elif side != 1:
            b(0,2.28,2.377,2.03,3.202,.222,'slate')
            for k in (-1,1):
                b(k*.483,2.758,2.513,.91,2.077,.137,'plate','gray')
                b(k*.483,1.21,2.52,.92,.81,.123,'vent','metal')
            b(0,2.7,2.601,1.813,.515,.07,'C-20')
        else:
            b(0,3.735,2.347,1.913,.675,.125,'vent','slate')
            for s in (-1,1):
                b(s*1.344,1.75,2.351,.307,2.39,.143,'plate','gray')
        # Four radial rails support the nose flange outside its open bore.
        b(0,4.687,1.46,.417,.136,1.058,'metal')
        b(0,4.77,1.48,.234,.117,1.282,'gray')
        for s in (-1,1):
            b(s*1.196,4.688,1.501,1.415,.12,1.081,'plate','metal')
            b(s*1.895,4.758,.811,.166,.171,1.539,'gray')
    for i in range(16):
        m.frame(angle=i*tau/16)
        b(0,4.729,1.062,.426,.182,.151,'slate')
        b(0,4.843,1.062,.19,.089,.124,'gold' if i%4==0 else 'metal')
    m.export()


def flight_shell():
    # Ground access panel is blanked off during flight. The tunnel in the roof remains open.
    m = Mesh('c20_flight_skin')
    m.frame(angle=tau/4)
    m.box(0,1.6,2.276,1.36,2.32,.225,'white','plate')
    m.box(0,1.69,2.403,2.03,2.68,.115,'slate')
    for side in (-1,1):
        for row in range(3):
            m.box(.494*side,.83+row*.865,2.483,.959,.84,.073,
                  'vent' if row==0 else 'plate','gray')
        m.box(1.04*side,1.69,2.45,.052,2.64,.1,'edge','gray')
    for row in range(3):
        m.box(0,.81+.781*row,2.144,1.38,.754,.069,'plate','gray')
    m.export()


flight_shell()


def payload_adapter():
    # Lower-stage coordinates. Keep the centre clear (bell radius 0.9 m).
    m = Mesh('c20_adapter')
    for side in range(4):
        m.frame(angle=side*tau/4)
        for sign in (-1,1):
            m.box(sign*1.095,13.73,2.126,2.19,1.962,.114,'white','metal')
            m.box(sign*2.246,13.73,2.22,.19,1.958,.24,'gray')
            m.box(sign*1.035,13.73,2.226,.096,2.413,.09,'metal',roll=sign*.88)
            m.box(sign*1.94,13.674,2.253,.12,1.78,.113,'gold')
        for y in (12.846,14.61):
            m.box(0,y,2.246,4.774,.206,.22,'slate')
            m.box(0,y+.033,2.395,4.82,.057,.10,'edge')
        m.box(0,13.70,2.24,.22,1.81,.13,'metal')
        m.box(0,13.64,2.332,.643,.58,.096,'vent','gray')
    m.export()


payload_adapter()


def station_hardware():
    # North-facing in world space. Capture plane 240 mm ahead of armor.
    m = Mesh('p1_capture')
    m.rim(0,0,.027,1.01,1.01,.98,.064,'slate')
    m.rim(0,0,.069,1.08,1.08,.88,.055,'plate')
    m.rim(0,0,.104,2.74,2.74,.085,.045,'metal')
    m.rim(0,0,.09,1.01,1.01,.061,.13,'rubber')
    for i in range(12):
        a = tau*(i+.5)/12
        for r,z,w,d,mat in ((.84,.162,.15,.156,'edge'),(.705,.181,.07,.113,'rubber'),(1.002,.119,.145,.071,'gray')):
            m.box(r*sin(a),r*cos(a),z,2*r*sin(tau/24)/cos(tau/24),w,d,mat,roll=-a)
        if i%3==0:
            b = tau*i/12
            m.box(.99*sin(b),.99*cos(b),.173,.20,.18,.134,'gold',roll=-b)
            m.box(1.23*sin(b),1.23*cos(b),.123,.37,.06,.06,'light',roll=-b)
    for i in (-1,1):
        for j in (-1,1):
            m.box(i*1.078,j*1.078,.132,.48,.48,.082,'gray')
            m.box(i*1.078,j*1.078,.18,.34,.34,.049,'vent')
            m.box(i*1.078,j*.86,.182,.32,.036,.028,'cyan')
            m.box(i*1.23,j*.42,.112,.143,.61,.041,'hazard')
    m.export()
    m = Mesh('p1_pressure_leaf')
    m.box(0,0,-.16,.999,.999,.43,'plate','gray')
    m.rim(0,0,.066,.78,.78,.07,.04,'metal')
    m.box(0,.24,.078,.36,.13,.04,'HATCH')
    for i in range(8):
        a=tau*i/8
        m.box(.17*sin(a),-.09+.17*cos(a),.111,.146,.037,.054,'gold',roll=-a)
    for i in range(3):
        m.box(0,-.09,.089,.35,.026,.036,'gray',roll=i*tau/6)
    m.box(0,-.09,.119,.088,.088,.057,'metal')
    m.export()
    # The drive axis and spar centreline pass through the block centre.
    m = Mesh('array_drive')
    for side in (-1,1):
        for x,r,dx,mat in ((.49,.59,.15,'slate'),(.607,.54,.094,'edge'),(.692,.48,.083,'gold'),(.795,.44,.123,'metal')):
            m.box(side*x,0,0,dx,r*2,r*2,mat)
        m.box(0,.529*side,0,1.86,.147,.42,'white')
        m.box(0,.19*side,-.525,.83,.25,.068,'vent')
        m.box(0,.405*side,-.531,.75,.041,.04,'cyan')
    m.export()


def propulsion():
    # Each assembly is emitted in the original part's frame. The stage-2
    # truss leaves with its tank, exposing the service engine after release.
    for part, r, bottom, split, top, engine in (
            ('stage1',3.50,3.18,13.35,24.10,2.55),
            ('stage2',3.10,2.98,7.78,12.46,2.25),
            ('service',2.40,1.88,3.37,4.98,1.22)):
        m = Mesh('c20_'+part+'_trim')
        b = m.box
        for side in range(4):
            m.frame(angle=side*tau/4)
            for level in (bottom+.28,split,top-.20):
                b(0,level,r+.045,r*2,.231,.142,'slate')
                b(0,level+.094,r+.127,r*2,.066,.046,'metal')
            for s in (-1,1):
                b(s*(r-.214),(top+bottom)/2,r+.061,.166,top-bottom,.151,'metal','gray')
                for y in (bottom+.28,split,top-.20):
                    b(s*(r-.214),y,r+.162,.327,.334,.155,'gray')
                    b(s*(r-.214),y,r+.246,.212,.115,.033,'gold')
            if part=='service':
                for s in (-1,1):
                    b(s*1.946,3.38,2.462,.205,2.602,.195,'plate','gray')
                    b(s*1.793,3.38,2.541,.101,2.551,.122,'gold')
                    if side%2==0:
                        b(s*1.24,3.371,2.491,.732,2.023,.211,'vent','slate')
                if side%2==0:
                    b(0,3.38,2.534,1.357,1.547,.149,'plate','gray')
                    b(0,3.38,2.617,.969,1.247,.11,'switches','rubber')
            else:
                for i in range(-2,3):
                    b(i*.979,bottom+.816,r+.059,.831,.607,.124,'vent','metal')
                for j in range(2):
                    y0,y1=(bottom+1.36,split-.261) if j==0 else (split+.23,top-.401)
                    mid=(y0+y1)*.5
                    for s in (-1,1):
                        b(s*(r-.663),mid,r+.082,.123,y1-y0,.217,'gray')
                        b(s*(r-.89),mid,r+.128,.116,y1-y0,.148,'metal' if s<0 else 'gold')
                        for k in (-1,0,1):
                            b(s*(r-.777),mid+k*(y1-y0)*.378,r+.188,.499,.152,.168,'slate')
                    if side%2:
                        b(0,mid,r+.076,2.82,min(2.64,y1-y0),.158,'plate','gray')
                        b(0,mid,r+.168,2.48,1.046,.088,'C-20' if j else 'vent','slate')
                    else:
                        b(0,mid,r+.11,.312,y1-y0,.231,'metal','gray')
                        for s in (-1,1):
                            b(s*1.28,mid,r+.041,1.29,min(2.20,y1-y0),.098,'plate','metal')
            if part=='stage2':
                # 38.0 to 39.9 in launch coordinates. Open lattice around the bell.
                for y in (12.816,14.586):
                    b(0,y,2.309,4.773,.219,.238,'slate')
                    b(0,y,2.433,4.77,.076,.071,'metal')
                for k in (-1,0,1):
                    b(k*2.197,13.688,2.311,.226,1.87,.199,'metal')
                    b(k*2.197,14.561,2.472,.303,.227,.153,'gold')
                for s in (-1,1):
                    b(s*1.092,13.669,2.321,.198,2.748,.174,'white','gray',roll=-s*.91)
                    b(s*1.603,13.69,2.058,.134,1.805,.131,'gold')
            if part=='stage1':
                b(0,26.697,3.112,.419,2.917,.12,'metal')
                b(0,27.92,3.149,6.22,.268,.107,'slate')
                for k in (-1,1):
                    b(k*2.205,26.697,3.141,.201,2.928,.143,'gray')
                    b(k*1.085,26.697,3.122,.135,3.416,.114,'metal',roll=-k*.652)
        for x in ((-1.65,1.65) if part=='stage1' else (0,)):
            for z in ((-1.65,1.65) if part=='stage1' else (0,)):
                m.frame(x,0,z)
                b(0,bottom-.088,0,1.784,.251,1.784,'gray')
                b(0,(bottom+engine)/2,0,.728,bottom-engine,.728,'slate')
                for i in range(4):
                    m.frame(x,0,z,i*tau/4)
                    b(.625,bottom-.43,.365,.15,1.29,.137,'metal',roll=-.655)
                    b(.744,bottom-.32,.67,.146,.932,.145,'gold')
                    b(.644,bottom-.547,.659,.37,.121,.131,'gray')
        m.export()


outer_capsule()
station_hardware()
propulsion()


# Black transparent gutters avoid a glowing rectangle under additive blending.
glyphs = Image.new('RGBA', (512,256))
draw = ImageDraw.Draw(glyphs)
font = ImageFont.load_default(size=25)
for code in range(33,127):
    x,y = code%16*32, code//16*32
    draw.text((x+16,y+25),chr(code),font=font,fill='white',anchor='ms',stroke_width=1)
draw.rectangle((0,0,31,31), fill='white')
glyphs.save(OUT / 'instruments.png')
