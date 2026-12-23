"""32px-per-block uniforms for the separate civilization module."""
from random import Random
from PIL import Image,ImageDraw
from geometry import MAIN,ART

DEST=MAIN.parents[1]/'astra-civilization/src/main/resources/assets/bandfolk/textures/entity'
# Standard wide PLAYER rig used by HumanoidModel. The transparent hat layer is empty.
def humanoid():
    parts=[]
    def box(name,u,v,x,y,z,w,h,d):
        parts.append([name,[x,y,z,0,0,0],[[u,v,-w/2,0,-d/2,w,h,d,0,0]],[]])
    box('head',0,0,0,-8,0,8,8,8)
    box('body',16,16,0,0,0,8,12,4)
    box('right_arm',40,16,-6,0,0,4,12,4)
    box('left_arm',32,48,6,0,0,4,12,4)
    box('right_leg',0,16,-1.9,12,0,4,12,4)
    box('left_leg',16,48,1.9,12,0,4,12,4)
    return [64,64,['root',[0]*6,[],parts]]

roles={
 'hand_farmhand':('田手','617345','dcb968','622f21','e1a574',[4,21,14,4,4]),
 'hand_hauler':('搬运','a65430','ffcd88','472b20','b87a50',[14,17,31,17,31]),
 'hand_lord':('村庄领主','225d56','ffc853','42323a','cf9067',[21,31,14,14,4]),
 'hand_trader':('货郎','364875','deb25d','995c3c','e0aa80',[4,14,27,14,4]),
 'hand_warden':('守箱人','773540','c9ae86','322934','ab704c',[31,17,21,10,4]),
 'rebel':('反叛者','4c4243','ed6243','312132','d3976b',[17,10,4,10,17])}

# The first two rows in the unused corner above the right temple hold the
# swatches used by NpcActing. One unit here is one UV unit of the PLAYER rig.
def swatches(atlas,name):
    from weave import mix,color
    _,_,_,hair,skin,_=roles[name]
    hair,skin=map(color,(hair,skin))
    ink=(34,24,33)
    iris=color({'hand_lord':'287775','hand_trader':'36587b','hand_warden':'805844',
                'hand_hauler':'886033','hand_farmhand':'597144'}[name])
    colors=[mix(hair,ink,.38),ink,(255,237,204),iris,(255,253,231),
            mix((80,29,36),skin,.16),(55,25,35),(213,108,96),
            mix(skin,(207,72,59),.46),mix(hair,skin,.54),(167,212,219)]
    scale=atlas.width//64
    for index,col in enumerate(colors):
        x,y=index%8*scale,index//8*scale
        atlas.paste((*col,255),(x,y,x+scale,y+scale))

def classic_face(name):
    """Compose a clean classic (16px/block) rig with the same palette UVs."""
    from io import BytesIO
    atlas=Image.open(ART/'bandfolk'/(name+'.png')).convert('RGBA')
    assert atlas.size==(64,64)
    atlas.paste(atlas.getpixel((8,10)),(8,10,16,16))
    swatches(atlas,name)
    data=BytesIO()
    atlas.save(data,'PNG',optimize=True)
    return data.getvalue()

def uniforms(acting=False):
    from weave import faces,mix,color
    assert set(roles)=={p.stem for p in (ART/'bandfolk').glob('*.png')}
    dest=DEST/'acting' if acting else DEST
    dest.mkdir(parents=True,exist_ok=True)
    for name,(_,cloth,trim,hair,skin,symbol) in roles.items():
        if acting and name=='rebel': continue
        cloth,trim,hair,skin=map(color,(cloth,trim,hair,skin))
        rng=Random(name)
        ink=(29,25,33)
        boot=(65,40,30)
        cream=(255,230,183)
        dark=mix(cloth,ink,.5)
        leather=(124,76,44)
        atlas=Image.new('RGBA',(128,128))
        for part,_,boxes,_ in humanoid()[2][-1]:
            u,v,_,_,_,w,h,d,_,_=boxes[0]
            for face,x0,y0,width,height in faces(u,v,w,h,d):
                W,H=width*2,height*2
                front=face=='front'
                side=face=='side'
                head=part=='head'
                leg=part.endswith('leg')
                body=part=='body'
                base=(skin if head and face!='top' else hair if head else (65,63,68) if leg else cloth)
                panel=Image.new('RGB',(W,H),base)
                draw=ImageDraw.Draw(panel)
                def rect(x,y,x1,y1,col):draw.rectangle((x,y,x1,y1),fill=col)
                def line(x,y,x1,y1,col):draw.line((x,y,x1,y1),fill=col)
                def dot(x,y,c):draw.point((x,y),fill=c)
                if head:
                    if front:
                        rect(0,0,15,3,hair)
                        for x in range(16):
                            end=rng.randint(3,5) if x<5 else 3
                            if acting:end=min(4,end)
                            line(x,1,x,end,hair)
                        if not acting:
                            for x in (2,10):
                                line(x,7,x+3,7,hair)
                                rect(x,9,x+3,10,cream)
                                rect(x+1,9,x+2,10,ink)
                                dot(x+1,9,mix(trim,ink,.48))
                            line(6,13,9,13,mix(hair,skin,.48))
                        rect(7,10,8,11,mix(hair,skin,.68))
                        if name in ('hand_lord','hand_hauler','hand_warden'):
                            for x in range(16):
                                chin=15 if acting and 5<=x<=10 else 14
                                rect(x,11 if x<2 or x>13 else chin,x,15,hair)
                            if acting:
                                for x in (2,11):line(x,12,x+2,12,hair)
                                for x in (2,12):line(x,13,x+1,13,hair)
                            else:line(5,12,10,12,hair)
                        if name=='hand_trader':
                            rim=mix(trim,ink,.58) if acting else trim
                            for x in (1,9):
                                draw.rectangle((x,8,x+5,11),outline=rim)
                                if acting:
                                    line(x+1,8,x+4,8,trim)
                                    dot(x,9,cream)
                            line(7,9,8,9,rim)
                        if name=='rebel':
                            rect(0,11,15,15,dark)
                            for x in range(0,16,2):dot(x,12+x%3,trim)
                    elif side or face=='back':
                        rect(0,0,15,12,hair)
                        if side:
                            rect(6,8,9,11,skin)
                            line(6,12,8,12,trim)
                    if face not in ('top','bottom'):
                        rect(0,3,15,4,trim if name!='rebel' else (136,40,34))
                        if name=='hand_lord':
                            line(0,2,15,2,cream)
                            if front:
                                rect(6,1,9,5,trim)
                                rect(7,2,8,4,(84,228,196))
                elif face not in ('top','bottom'):
                    if body:
                        rect(0,18,W-1,21,boot)
                        line(0,18,W-1,18,leather)
                        if front:
                            for y in range(7):
                                line(y+1,y,14-y,y,cream)
                                dot(y+1,y,trim);dot(14-y,y,trim)
                            line(7,6,7,17,dark)
                            for y in (7,11,15):dot(8,y,trim)
                            for y,bits in enumerate(symbol):
                                for x in range(5):
                                    if bits&(16>>x):dot(10+x,6+y,trim)
                            if name in ('hand_hauler','hand_lord','rebel'):
                                for y in range(18):
                                    xx=12-y*2//3
                                    line(xx,y,xx+2,y,trim if name!='hand_hauler' else leather)
                                    dot(xx-1,y,dark)
                            if name=='hand_farmhand':
                                rect(3,9,12,17,leather);line(3,10,12,10,trim)
                                rect(5,13,10,17,boot);line(5,13,10,13,cream)
                            rect(6,18,9,21,trim);rect(7,19,8,20,ink)
                        if face=='back':
                            line(0,4,15,4,trim)
                            for x in (1,14):line(x,1,x,17,dark)
                    elif leg:
                        line(0,1,7,1,dark)
                        rect(0,17,7,23,boot)
                        line(0,17,7,17,leather);line(0,23,7,23,ink)
                        if front:rect(1,10,6,13,dark);dot(5,11,trim)
                    else:
                        rect(0,0,7,3,dark);line(0,3,7,3,trim)
                        rect(0,15,7,23,skin);rect(0,12,7,15,cream)
                        line(0,15,7,15,trim)
                        if name in ('hand_warden','hand_hauler','rebel'):
                            rect(0,18,7,23,boot);line(0,18,7,18,trim)
                        if side:line(1,7,6,7,trim)
                for y in range(H):
                    for x in range(W):
                        t=rng.uniform(-.085,.044)-(.12 if y==H-1 or x==W-1 else 0)
                        dot(x,y,mix(panel.getpixel((x,y)),cream if t>0 else ink,abs(t)))
                atlas.paste(panel,(x0*2,y0*2))
        if acting:swatches(atlas,name)
        atlas.save(dest/(name+'.png'),optimize=True)

if __name__=='__main__':
    uniforms(acting=True)
