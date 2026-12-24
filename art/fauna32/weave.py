"""Original 32 px/block pixel artwork. Paint each face in the live ModelPart UV layout."""
from geometry import ART, OUT, extract
from PIL import Image, ImageDraw
from random import Random
from zipfile import ZipFile, ZIP_DEFLATED
import json

# ground, trim, luminous inlay and motif. Each line is a distinct material brief.
BRIEFS = """
lunar_villager 799dc7 d59f6e 9be9ff regolith
seam_mender 8696ab e9e2ca 81ffdf scanner
mirror_sentry 4c486a b7b1df ffb457 optics
lunar_ward 60576c e3b779 ffe7a2 eclipse
archive_guardian 514864 dabe84 ff8260 atlas
pump_engineer 346269 e0aa63 ffc956 pump
ice_porter 965b37 f3bd76 83f3eb freight
ice_factor 30516b c0dbd0 9cffff ledger
vent_mechanic 735047 d98946 ffe291 vent
mars_city_grower 2c7671 85cdb2 ffdf73 leaf
mars_city_brinemaster 305575 83cce4 81ffed drop
mars_city_ceramist 924131 ed9564 ffe383 kiln
mars_city_waymaster 71425b e49f76 9dfff1 arrow
mars_city_warden 513842 d6854e ffc164 badge
fissure_lurker 834131 db7651 ffe376 carapace
ice_pack_beast 94664c f2ddb2 77eae3 wool
salt_swarm 9d5040 f1c592 fffff0 salt
venus_resident 2c554d d6a353 fff59d foundry
well_patrol 206363 ebad59 65f4cb sun
light_gatherer a15933 6ccabd ffe27c prism
echo_guard 364265 cf9547 94eaff echo
silent_priest 672b59 efba69 fa7786 vow
blind_prelate 422554 f2be63 d199ff crown
mirror_moth 9b442d f29a48 fff0a1 fire
well_listener 225762 eebb69 87ffdf orbit
rift_borer 763538 d9884b d38eff vein
sulfur_glider 854533 ecb546 fff9ac sulfur
mercury_solar_clerk 554e60 e9a956 60f5d6 plates
mercury_drill_walker 524963 c87746 ff692c magma
mercury_drill_walker_serviced 524963 c87746 6effe5 reset
mercury_scree_beetle 64453e c9956f f7dd92 basalt
mercury_rift_spider 453742 c26349 ff6a29 fault
proxima_grove_tender 853354 e5a657 86f9b5 bud
proxima_night_guide 245272 daa550 94f7ff star
mossback 775363 90ab53 f7ef8d moss
proxima_veil_deer 28527a 64b9be a3ffe6 stars
proxima_suncrest af602b e24d45 ffe476 solar
redlight_skimmer 972750 ff6781 fff298 wing
iceshell_stalker 3d607f 93c5e8 c2fcff frost
"""
# Woven badges are rows of five pixels, read from the most significant bit.
MARKS = dict(pump=[14,17,21,17,14],freight=[4,14,21,14,4],ledger=[31,16,27,16,31],
 vent=[10,10,10,10,10],leaf=[7,9,21,18,12],drop=[4,4,10,17,14],kiln=[4,6,10,21,14],
 arrow=[8,4,30,4,8],badge=[31,21,21,10,4],sun=[4,21,10,21,4],prism=[4,10,21,17,31],
 echo=[4,10,17,10,4],vow=[17,10,4,14,4],crown=[21,31,14,4,14],
 bud=[17,27,14,4,4],star=[4,4,31,4,4],foundry=[31,17,14,10,14],
 eclipse=[14,24,24,24,14],atlas=[4,14,31,14,4],regolith=[14,17,21,10,4])
WELLS='sun prism echo vow crown fire orbit vein'.split()
WILD='carapace wool salt fire vein sulfur basalt fault moss stars solar wing frost'.split()
FABRIC='pump freight ledger vent leaf drop kiln arrow foundry regolith bud star'.split()

def color(s):
    return tuple(bytes.fromhex(s))

def mix(a,b,t):
    return tuple(round(x*(1-t)+y*t) for x,y in zip(a,b))

def collect(part):
    name,_,boxes,children=part
    for idx,b in enumerate(boxes):
        u,v,_,_,_,w,h,d=map(int,b[:8])
        # The largest area owns the detail in shared material tiles.
        yield (w*h+w*d+h*d,name,idx,u,v,w,h,d)
    for c in children:
        yield from collect(c)

def faces(u,v,w,h,d):
    yield 'top',u+d,v,w,d
    yield 'bottom',u+d+w,v,w,d
    yield 'side',u,v+d,d,h
    yield 'side',u+d+w,v+d,d,h
    yield 'back',u+2*d+w,v+d,w,h
    yield 'front',u+d,v+d,w,h

def paint(entry,model):
    name,ground,edge,light,m=entry.split()
    A,B,L=map(color,(ground,edge,light))
    W,H,tree=model
    assert Image.open(ART/'original'/f'{name}.png').size==(W,H)
    dst=Image.new('RGBA',(W*2,H*2))
    ink=(24,20,37)
    white=(255,249,225)
    dark=mix(A,ink,.63)
    alloy=mix(A,B,.36)
    rng=Random('drill' if m=='reset' or m=='magma' else name)
    well=m in WELLS
    wild=m in WILD
    boxes=sorted(set(collect(tree)))
    for area,part,idx,u,v,w,h,d in boxes:
        for side,x0,y0,width,height in faces(u,v,w,h,d):
            X,Y,x0,y0=width*2,height*2,x0*2,y0*2
            base=A
            front=side=='front'
            top=side=='top'
            face=part=='head' and front and idx==0
            limb=any(s in part for s in ('leg','arm','limb'))
            if well:
                base={(0,0):A,(64,0):dark,(0,32):B,(64,32):L,(0,64):alloy,
                      (64,64):B,(0,96):ink,(64,96):white}.get((u,v),A)
            elif m=='regolith' and part!='head' and part!='nose':
                base=(104,67,58)
            elif part in ('pack','cargo','dispatch_satchel','air_filter_left','air_filter_right'):
                base=mix(A,(153,99,57),.65)
            elif part in ('spine','legs','plinth','dais','respirator') or limb and not wild: base=mix(A,ink,.31)
            elif part.startswith(('horn','fang')) or part=='crown':base=B
            elif idx>0 and part in ('body','torso','head'):base=B if idx==1 else dark
            if m=='moss' and part=='torso' and idx>0:base=B
            if m=='wool' and (part=='head' or idx==1 and part=='body'):base=B
            if m=='sulfur' and part in ('left','right','rudder'):base=B
            if m=='stars' and part=='head' and idx>=2:base=L
            if part in ('core','antenna') and not well:base=L
            if part=='head' and m=='regolith':base=A
            tile=Image.new('RGB',(X,Y),base)
            dr=ImageDraw.Draw(tile)
            def line(x,y,r,s,c): dr.line((x,y,r,s),fill=c)
            def rect(x,y,r,s,c):
                if x<=r and y<=s:dr.rectangle((x,y,r,s),fill=c)
            def dot(x,y,c): dr.point((x,y),fill=c)
            def mark(cx,cy,symbol,paint):
                for j,row in enumerate(MARKS[symbol]):
                    for i in range(5):
                        if row & (16>>i):dot(cx-2+i,cy-2+j,paint)
            def jewel(cx,cy,r):
                for dy in range(-r,r+1):
                    t=r-abs(dy)
                    line(cx-t,cy+dy,cx+t,cy+dy,ink if t<1 else B)
                    if t>0:line(cx-t+1,cy+dy,cx+t-1,cy+dy,L)
                dot(cx,cy,white)
            mid=X//2
            cy=Y//2
            if side=='bottom':base=mix(base,ink,.25)
            if top:base=mix(base,white,.08)
            # Paint short grain clusters, casting at the lower edge of each plate.
            for y in range(Y):
                for x in range(X):
                    t=(rng.randrange(-3,4)+((x//3*7+y//2*11)%5-2))*0.012
                    if y==Y-1:t-=.16
                    if y==0:t+=.09
                    dot(x,y,mix(base,white if t>0 else ink,min(1,abs(t)*(1 if t>0 else 1.6))))
            if min(X,Y)>=4 and not wild:
                shadow=mix(base,ink,.51)
                hi=mix(base,white,.29)
                line(0,Y-1,X-1,Y-1,shadow)
                line(X-1,0,X-1,Y-1,shadow)
                line(1,0,X-2,0,hi)
                if min(X,Y)>=8:
                    for x in (1,X-2):
                        for y in (1,Y-2):
                            dot(x,y,shadow);dot(x,y-1,hi)
            if m in FABRIC or m=='badge':
                if limb and Y>=10:
                    rect(0,Y-6,X-1,Y-1,dark)
                    line(0,Y-6,X-1,Y-6,B)
                    line(1,Y-4,X-2,Y-4,alloy)
                    if 'arm' in part or part in ('limb0','limb1'):
                        line(0,3,X-1,3,B);line(0,4,X-1,4,dark)
                        if front:line(mid-1,6,mid+1,6,L)
                    elif front:rect(1,cy-2,X-2,cy+1,alloy)
                if part in ('body','arms','insulated_collar') and not top and Y>=6:
                    belt=Y-5 if Y>=12 else Y-2
                    rect(0,belt,X-1,belt+2,dark)
                    line(0,belt,X-1,belt,B)
                    if front and X>=10:
                        if Y>=12:
                            rect(mid-1,0,mid,Y-1,dark)
                            line(mid,1,mid,belt-1,B)
                            for yy in range(3,belt-1,4):dot(mid-1,yy,white)
                            for x in (2,X-4):line(x,0,x,3,alloy)
                            rect(mid-2,belt,mid+2,belt+2,B);rect(mid-1,belt+1,mid+1,belt+1,ink)
                            if m in MARKS:
                                mark(X-5,6,m,ink);mark(X-5,5,m,L)
                            if X>=14:
                                rect(2,5,5,9,dark);rect(2,5,5,6,B);dot(4,7,L)
                        else:
                            jewel(mid,cy-1,2)
                    if m in ('regolith','bud','star'):
                        for x in range(X):
                            y=Y-3-abs((x%6)-3)
                            dot(x,y,B);dot(x,y-1,dark)
                if part=='head' and idx==0 and not top:
                    if m=='regolith':
                        if front:
                            rect(1,5,X-2,6,dark)
                            for x in (3,X-6):
                                rect(x,7,x+2,9,ink);line(x,7,x+2,7,L);dot(x,8,white)
                            line(4,15,X-5,15,dark)
                        else:
                            for x in range(2,X-1,4):
                                rect(x,3,x+1,6,mix(A,B,.25))
                    elif m in ('bud','star'):
                        if front:
                            rect(2,2,X-3,Y-2,dark);rect(3,4,X-4,Y-4,ink)
                            for x in (4,X-6):
                                rect(x,6,x+1,9,L);dot(x,6,white)
                            mark(mid,2,m,B)
                        else:
                            for x in range(1,X-1,4):line(x,2,x,Y-4,alloy)
                    elif Y>=9:
                        y=Y//2-4
                        line(0,y,X-1,y,B);line(0,y+5,X-1,y+5,dark)
                        if front:
                            rect(1,y,X-2,y+5,ink);rect(2,y+1,X-3,y+3,mix(L,ink,.32))
                            line(2,y+1,X-3,y+1,L)
                            for x in (3,4,X-6):line(x,y+3,x+2,y+1,white)
                            for x in range(mid-3,mid+4,2):line(x,Y-4,x,Y-2,ink)
                        else:
                            rect(mid-3,y,mid+2,y+5,dark)
                            rect(mid-2,y+1,mid+1,y+4,alloy)
                            line(mid-1,y+2,mid,y+2,L)
                if part=='head' and idx==1 and m not in ('regolith','bud','star') and front:
                    rect(0,0,X-1,Y-1,dark)
                    if m in ('foundry','badge'):
                        rect(1,1,X-2,Y-2,ink);line(2,2,X-3,2,L);line(mid,1,mid,Y-2,white)
                    else:
                        for x in range(1,X-1,2):line(x,1,x,Y-2,B)
                if part in ('air_filter_left','air_filter_right','cargo','dispatch_satchel','respirator') or part=='body' and idx==1 and m in ('leaf','kiln','arrow','drop'):
                    if not top:
                        for y in range(2,Y-1,3):
                            line(1,y,X-2,y,dark);line(1,y+1,X-2,y+1,B)
                        if min(X,Y)>8:jewel(mid,cy,3)
            if m in ('atlas','eclipse','scanner','optics','plates','magma','reset','badge'):
                if min(X,Y)>=8 and (m not in ('badge',) or part=='body'):
                    for x in (2,X-3):
                        line(x,2,x,Y-3,dark)
                        line(x,2,x,4,B);line(x,Y-6,x,Y-4,B)
                    for y in (2,Y-3):line(3,y,X-4,y,alloy)
                    if not top and not face and X>=10:
                        if m in ('magma','reset','plates'):
                            for y in range(4,Y-2,3):
                                line(4,y,X-5,y,ink);dot(4,y,L)
                            line(0,Y-4,X-1,Y-4,B)
                        elif m in ('atlas','eclipse'):
                            jewel(mid,cy,min(5,mid-2))
                            if Y>17:
                                line(mid,2,mid,cy-4,B);line(mid,cy+4,mid,Y-3,B)
                        else:
                            rect(4,cy-2,X-5,cy+1,dark)
                            for x in range(5,X-5,3):line(x,cy-1,x,cy,B)
                    if top and min(X,Y)>=10:
                        for y in range(3,Y-3,3):line(4,y,X-5,y,dark)
                if face and m!='badge':
                    rect(1,cy-3,X-2,cy+2,ink)
                    line(1,cy-3,X-2,cy-3,B)
                    if m=='scanner':
                        for x in (3,mid,X-4):rect(x-1,cy-1,x,cy,L);dot(x,cy-1,white)
                    else:
                        line(3,cy-1,X-4,cy-1,L);rect(mid-2,cy-2,mid+1,cy+1,L)
                        line(mid-1,cy-2,mid-1,cy+1,white)
                if part=='core' and front:jewel(mid,cy,min(mid,cy)-1)
            if well:
                if (u,v)==(0,0) and min(X,Y)>6:
                    for x in (1,X-2):
                        line(x,1,x,Y-2,dark)
                        for y in range(2,Y-1,5):line(x,y,x,y+1,B)
                    if front and Y>10:
                        for x in range(2,X-2):
                            y=2+min(x,X-1-x)//2
                            dot(x,y,B);dot(x,y+1,dark)
                        if m in MARKS:mark(mid,cy,m,L)
                        if m=='orbit':jewel(mid,cy,5)
                if (u,v)==(0,32) and min(X,Y)>=3:
                    for x in range(1,X,4):
                        dot(x,cy,dark);dot(x+1,cy,white)
                if (u,v)==(0,96) and min(X,Y)>=6 and front:
                    for x in (2,X-3):line(x,1,x,Y-3,B)
                    if m in ('vow','crown','orbit'):jewel(mid,cy,min(4,cy-1))
                if (u,v)==(64,0) and front and Y>=6:
                    line(1,Y-2,X-2,Y-2,B)
                    for x in range(2,X-2,4):dot(x,Y-3,L)
            if wild:
                if (top or side=='side') and min(X,Y)>=5:
                    for x in range(X):
                        for y in range(Y):
                            dist=abs(x-mid)
                            if m in ('stars','wool','moss'):
                                if m=='stars' and (x*13+y*7+x*y)%37==2:
                                    dot(x,y,L); dot(x-1,y,B)
                                if m=='stars' and y==cy+(x//3)%3:dot(x,y,B)
                                if m=='wool' and y%6==(x//2)%3:dot(x,y,mix(base,white,.24))
                                if m=='moss' and (x//2+y//3*3)%5<2:
                                    dot(x,y,mix(base,B,.48));dot(x,y+1,mix(base,B,.68))
                            elif m in ('wing','sulfur','fire'):
                                if (x+2*y)%9<2:dot(x,y,dark)
                                if (x+2*y)%9==2:dot(x,y,B)
                                if x+y==8:dot(x,y,L)
                            else:
                                z=(y+dist//2)%8
                                if z<2:dot(x,y,mix(base,dark,.64))
                                elif z==2:dot(x,y,B)
                                if z==4 and x%7==3:dot(x,y,L)
                    if m in ('wing','sulfur','fire') and top and X>=10:
                        jewel(mid,cy,min(3,cy-1))
                    if m in ('fault','basalt','carapace','salt','solar') and top:
                        line(mid,0,mid,Y-1,ink);line(mid-1,0,mid-1,Y-1,B)
                if face and X>=6:
                    ey=max(1,cy-1)
                    for x in (1,X-4):
                        rect(x,ey-1,x+2,ey+1,ink)
                        line(x,ey,x+1,ey,L);dot(x,ey,white)
                    if m in ('fault','carapace'):dot(mid-1,ey-1,L);dot(mid+1,ey-1,L)
                    if Y>6:line(mid-1,Y-2,mid+1,Y-2,dark)
                if m=='sulfur' and idx==1 and front:
                    for x in (1,X-3):rect(x,1,x+1,2,L);dot(x,1,white)
                if m=='wool' and part=='pack' and min(X,Y)>5:
                    rect(1,1,X-2,Y-2,dark);rect(2,2,X-3,Y-3,alloy)
                    line(1,cy,X-2,cy,B);rect(mid-1,cy-1,mid+1,cy+1,L)
            # Separate eye covers and badges have their own UV islands.
            if m=='badge' and part=='body' and idx==1 and front:
                rect(0,0,X-1,Y-1,ink)
                jewel(mid,cy,5)
                jewel(mid,cy,2)
            if m=='salt' and part=='head' and idx==1 and front:
                rect(0,0,X-1,Y-1,ink)
                for x in (1,X-3):line(x,0,x+1,0,L)
            if m=='wool' and part=='head' and idx in (2,3) and front:
                rect(0,0,X-1,Y-1,ink);line(1,0,X-2,0,L)
            if m=='wool' and part=='head' and idx==1 and front:
                for x in (2,X-4):rect(x,1,x+1,2,dark)
            if m=='stars' and face:
                for x in (1,X-3):line(x,2,x+1,2,L)
            if m=='moss' and part=='torso' and idx>0:
                for x in range(0,X,2):
                    for y in range(0,Y,3):
                        if rng.random()>.52:
                            rect(x,y,x+1,y+1,mix(B,dark,.34))
                            dot(x,y-1,mix(B,white,.46))
                if top and X>10:
                    for x,y in ((4,6),(14,15),(3,16),(16,4)):
                        line(x-1,y,x+1,y,white);line(x,y-1,x,y+1,white);dot(x,y,(255,177,46))
            if m in ('leaf','kiln','drop','arrow') and part=='head' and idx==0 and front:
                rect(1,4,X-2,9,ink)
                for x in (4,X-7):
                    rect(x,5,x+2,8,mix(L,ink,.3))
                    line(x,5,x+2,5,L);line(x,5,x,7,white)
                line(1,4,mid-2,4,B);line(mid+1,4,X-2,4,B)
            dst.paste(tile,(x0,y0))
    # A few original meshes wrap their UVs past the right edge. The game repeats
    # there, so keep the wrapped region opaque too.
    under=Image.new('RGBA',dst.size,(*dark,255))
    under.alpha_composite(dst)
    under.save(OUT/(name+'.png'),optimize=True)

if __name__=='__main__':
    data=extract()
    briefs=BRIEFS.strip().splitlines()
    before={s.split()[0]:data[s.split()[0]] for s in briefs}
    assert set(before)=={p.stem for p in (ART/'original').glob('*.png')}
    for entry in briefs:paint(entry,data[entry.split()[0]])
    from bandfolk import uniforms, DEST, roles, humanoid, classic_face
    uniforms()
    uniforms(acting=True)
    data.update({role:humanoid() for role in roles})
    cache=ART.parents[1]/'.local-cache/p1'
    cache.mkdir(exist_ok=True,parents=True)
    (cache/'geometry.json').write_text(json.dumps({**before,**data}))
    for key,path in [('classic',ART/'original'),('32x',OUT)]:
        with ZipFile(cache/f'Astra-fauna-{key}.zip','w',ZIP_DEFLATED) as pack:
            pack.writestr('pack.mcmeta',json.dumps({'pack':{'pack_format':15,'description':f'Immersive Astra  /  Fauna  /  {key}'}}))
            for name in before:
                pack.write(path/f'{name}.png',f'assets/immersiveastra/textures/entity/{name}.png')
            if key == '32x':
                pack.write(OUT/'resident_faces.v1', 'assets/immersiveastra/textures/entity/resident_faces.v1')
            for name in roles:
                skins=ART/'bandfolk' if key=='classic' else DEST
                pack.write(skins/f'{name}.png',f'assets/bandfolk/textures/entity/{name}.png')
                if name.startswith('hand_'):
                    clean=classic_face(name) if key=='classic' else (DEST/'acting'/f'{name}.png').read_bytes()
                    pack.writestr(f'assets/bandfolk/textures/entity/acting/{name}.png',clean)
    # The archive of original skins includes aliens with older UV layouts.
    # A uniforms-only pack can coexist with the two supported Frontier packs.
    with ZipFile(cache/'Astra-fauna-classic.zip') as archive, \
            ZipFile(cache/'Bandfolk-Hands-16x.zip', 'w', ZIP_DEFLATED) as pack:
        pack.writestr('pack.mcmeta', json.dumps({'pack': {'pack_format': 15,
                'description': 'Bandfolk | 16x hand uniforms and expressions'}}))
        for asset in archive.namelist():
            if asset.startswith('assets/bandfolk/'):
                pack.writestr(asset, archive.read(asset))
    print(len(before)+len(roles),'UV skins and three switchable packs')
