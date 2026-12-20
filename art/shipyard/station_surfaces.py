"""Rebuild IA station textures, multipart glazing, and matching LabPBR maps. Run with Python, numpy and Pillow."""
import json
from pathlib import Path
import numpy as np
from PIL import Image

ROOT=Path(__file__).resolve().parents[2]
TARGETS=[ROOT/mod/'src/main/resources/assets/immersiveastra' for mod in ('forge','neoforge')]
SIZE=128
Y,X=np.indices((SIZE,SIZE))
rng=np.random.default_rng(2271)
fine=rng.normal(0,.94,X.shape)
brush=rng.normal(0,.89,(SIZE,1))
grain=fine+brush
def write(path,data):
    for target in TARGETS:
        if target==TARGETS[1] and ('hv_photovoltaic' in path or path=='textures/item/hv_pv_string.png'):continue
        p=target/path
        p.parent.mkdir(exist_ok=True,parents=True)
        if isinstance(data,dict):
            p.write_text(json.dumps(data,separators=(',',':'))+'\n',encoding='utf8')
        else:Image.fromarray(np.clip(data,0,255).astype('uint8')).save(p)

class Surface:
    def __init__(self,rgb,polish=110,f0=11):
        self.rgb=np.zeros((SIZE,SIZE,4))
        self.height=np.zeros_like(fine)
        self.spec=self.rgb.copy()
        self.coat(X>=0,rgb,0,polish,f0)
    def coat(self,mask,color,height,gloss=134,metal=11,alpha=255,texture=1):
        self.rgb[mask,:3]=np.array(color,dtype=float)+grain[mask,None]*texture
        self.rgb[mask,3]=alpha
        self.height[mask]=height
        self.spec[mask,0]=gloss+grain[mask]*texture
        self.spec[mask,1]=metal
    def rect(self,x,y,u,v,*paint):
        self.coat((X>=x)&(X<u)&(Y>=y)&(Y<v),*paint)
    def bolt(self,x,y):
        r=(X-x)**2+(Y-y)**2
        self.coat(r<=10,(64,73,77),-.48,80)
        self.coat(r<=6,(165,173,177),.16,181,230)
        self.coat(r<=1,(74,82,86),-.19,92)
    def export(self,name):
        height=self.height
        dy,dx=np.gradient(height)
        length=np.sqrt(1+dx*dx+dy*dy)
        normal=np.stack((128-116*dx/length+fine*.67,128+116*dy/length+brush*.76,
                         254+np.minimum(0,height)*12,249+height*4),axis=-1)
        for suffix,data in [('',self.rgb),('_n',normal),('_s',self.spec)]:
            write('textures/block/'+name+suffix+'.png',data)

def sheet():
    t=Surface((107,118,124),135,230)
    # Recessed perimeter seal, a folded edge, and flush fasteners on a cool porcelain face.
    a=np.abs(X-63.5); b=np.abs(Y-63.5)
    e=np.maximum(np.maximum(a,b),.5*(a+b+6))
    for limit,c,z,gloss,metal in [(62,149,-.46,105,230),(61,192,-.22,145,12),
                               (60,224,.1,133,12),(59,205,.18,133,12)]:
        t.coat(e<=limit,(c,c+4,c+5),z,gloss,metal)
    t.coat((e<57)&(e>56),(193,198,201),.08,126)
    for x in (10,117):
        for y in (10,117):t.bolt(x,y)
    for j in range(5):
        t.rect(97+3*j,114,98+3*j,118-(j%3),(117,128,132),.11,105)
    t.rect(82,115,94,117,(147,157,160),.11)
    t.export('s0_casing')

def ribs():
    t=Surface((73,82,88),120,230)
    for d,c,h in [(2,128,-.45),(3,174,-.12),(5,203,.19),(7,168,.1),(11,152,-.13),(12,173,.13)]:
        t.rect(d,d,128-d,128-d,(c,c+5,c+7),h,163,230)
    for y in (15,109):
        t.rect(8,y,120,y+4,(125,135,142),-.34,143,230)
        t.rect(8,y,120,y+1,(200,205,207),.13,167,230)
    for x in (10,117):
        for y in (10,117):t.bolt(x,y)
    for x in (21,101):
        t.rect(x,39,x+6,89,(85,96,102),-.53,95)
        t.rect(x+1,40,x+5,88,(123,131,137),-.35,115,230)
        for y in (44,83):t.bolt(x+3,y)
    t.export('cabin_rib')
    for tag in 'tuv':
        write('blockstates/cabin_frame_'+tag+'.json',{'variants':{'':{'model':'immersiveastra:block/cabin_rib'}}})
    write('models/block/cabin_rib.json',{'parent':'minecraft:block/cube_all','textures':{'all':'immersiveastra:block/cabin_rib'}})

def solar():
    t=Surface((152,164,169),155,230)
    t.rect(2,2,126,126,(56,68,77),-.41,102)
    t.rect(4,4,124,124,(117,134,150),0,185)
    for x in range(4,124,20):
        for y in range(4,124,30):
            s=(X>=x)&(Y>=y)&(X<x+19)&(Y<y+29)&(abs(X-x-9)+abs(Y-y-14)<22)
            t.coat(s,(35,57,78),.19,196,16)
            t.coat(s&((X-x)%5==2),(47,70,90),.17,188,16)
            t.coat(s&((Y-y)%14==7),(88,109,124),.24,166,230)
    t.export('hv_photovoltaic_panel')
    write('models/block/hv_photovoltaic_panel.json',{'parent':'minecraft:block/cube','textures':{
        f:'immersiveastra:block/'+('hv_photovoltaic_panel' if f in ('up','particle') else 's0_casing')
        for f in ('north','south','east','west','up','down','particle')}})

def glazing():
    # Face-local +U, -U, -V, +V follow vanilla block-model rotations, with UV lock disabled.
    orientations=[(0,0,'west east up down'),(0,90,'north south up down'),
                  (0,180,'east west up down'),(0,270,'south north up down'),
                  (90,0,'west east north south'),(270,0,'west east south north')]
    parts=[]
    for mask in range(16):
        t=Surface((76,105,122))
        t.coat(X>=0,(119,158,178),0,225,10,32,0)
        # Keep the pane interior exactly constant across UV, mip and chunk boundaries.
        edge=np.full(X.shape,256)
        for i,distance in enumerate([127-X,X,Y,127-Y]):
            if not mask&(1<<i):edge=np.minimum(edge,distance)
        for width,c,h,g,m in [(12,39,-.64,67,11),(10,83,-.41,99,13),(9,151,-.12,168,230),
                                  (8,211,.37,175,230),(7,175,.42,149,230),(2,201,.2,145,230),(1,100,-.2,127,230)]:
            t.coat(edge<width,(c,c+5,c+7),h,g,m)
        # No micro-normal noise on the transparent optic.
        name='s0_window' if mask==0 else 'porthole/glass_%02d'%mask
        t.export(name)
        path='immersiveastra:block/'+name
        ref='porthole/face_%02d'%mask
        write('models/block/'+ref+'.json',{'render_type':'minecraft:translucent','ambientocclusion':False,
            'textures':{'particle':path,'window':path},'elements':[{'from':[0,0,0],'to':[16,16,16],
            'faces':{'north':{'uv':[0,0,16,16],'texture':'#window','cullface':'north'}}}]})
        for x,y,dirs in orientations:
            when={direction:str(bool(mask&(1<<i))).lower() for i,direction in enumerate(dirs.split())}
            parts.append({'when':when,'apply':{'model':'immersiveastra:block/'+ref,'x':x,'y':y}})
    write('blockstates/s0_window.json',{'multipart':parts})

def drives():
    t=Surface((75,84,90),148,230)
    for i in (4,37,70,103):
        t.rect(0,i,128,i+16,(62,69,73),-.4,140,230)
        t.rect(0,i+1,128,i+13,(96,105,110),.05,157,230)
        t.rect(0,i+1,128,i+3,(126,134,138),.21,170,230)
    t.export('cabin_drive')
    for step in range(2):
        parts=[]
        def part(lo,hi,tex):
            parts.append({'from':lo,'to':hi,'faces':{side:{'texture':'#'+tex} for side in ('up','down','north','south','east','west')}})
        part([0,0,0],[16,1,16],'rib')
        part([2,1,2],[14,2,14],'motor')
        part([3,2,3],[13,3,13],'rib')
        part([3,3,4],[8,12,12],'shell')
        for z in (3.25,12):
            part([3.5,4,z],[5,11,z+.75],'motor')
            part([6,4,z],[6.5,11,z+.75],'rib')
        end=14+7*step
        for z in (4,9):
            part([3,10,z],[end,13,z+3],'shell')
            part([4,13,z+.5],[end,13.5,z+1],'motor')
            part([4,13,z+2],[end,13.5,z+2.5],'rib')
            for x in (6,end-2):part([x,12.75,z],[x+.5,13.75,z+3],'motor')
        for x in (5,end-1):
            part([x-1.5,10,3.5],[x+1.5,13,12.5],'motor')
            part([x-1,10.5,3],[x+1,12.5,13],'rib')
        part([end-2,8,6],[end,10,10],'motor')
        for z in (5,10):part([end-2,5,z],[end,9,z+1],'rib')
        write('models/block/cabin_manipulator_'+str(step)+'.json',{'textures':{'particle':'immersiveastra:block/s0_casing',
              'shell':'immersiveastra:block/s0_casing','motor':'immersiveastra:block/cabin_drive','rib':'immersiveastra:block/cabin_rib'},'elements':parts})

def layers():
    for kind in ('rib','thermal','shield'):
        t=Surface((87,99,106),142,230)
        e=np.maximum(abs(X-63.5),abs(Y-63.5))
        t.coat(e<61,(163,173,180),.3,160,230)
        t.coat(e<57,(83,95,102),-.5,105,230)
        if kind=='rib':
            t.coat(e<55,(130,141,147),-.14,143,230)
            for a in (X,Y):
                t.coat((e<56)&(abs(a-63.5)<10),(174,183,187),.12,160,230)
                t.coat((e<56)&(abs(a-63.5)<5),(198,205,209),.36,135,12)
            for x in (20,80):
                for y in (20,80):
                    t.rect(x-5,y-5,x+33,y+33,(98,108,114),-.44,100)
                    t.rect(x-3,y-3,x+31,y+31,(153,164,170),-.24,145,230)
                    t.bolt(x+14,y+14)
        if kind=='thermal':
            d=np.minimum(abs((X+Y)%42-21),abs((X-Y)%42-21))
            t.coat(e<56,(207,214,216),.21,159,230)
            t.coat((e<56)&(d<2),(184,194,200),.07,136,230)
            t.height[e<55]+=np.minimum(d[e<55],10)*.032
            for x in (17,110):
                t.rect(x-3,53,x+4,75,(132,143,148),.22,108)
                t.bolt(x,64)
        if kind=='shield':
            t.coat(e<54,(226,230,231),.41,130)
            t.coat(e<52,(198,204,208),.55,121)
            for a in (24,94):
                t.rect(27,a,101,a+10,(157,168,175),.21,159,230)
                t.rect(29,a+2,99,a+8,(221,225,228),.58,129)
            for a in (42,84):
                for b in (48,79): t.bolt(a,b)
        for a in (8,119):
            for b in (8,119): t.bolt(a,b)
        name='s0_'+kind
        t.export(name)
        ref='immersiveastra:block/'+name
        write('blockstates/'+name+'.json',{'variants':{'':{'model':ref}}})
        write('models/block/'+name+'.json',{'parent':'minecraft:block/cube_all','textures':{'all':ref}})
        write('models/item/'+name+'.json',{'parent':ref})
    for name in ('s0_mli_blanket','hv_pv_string'):
        art=np.zeros((64,64,4))
        def fill(x,y,w,h,c):
            art[y:y+h,x:x+w]=(*c,255)
        for k in range(2,-1,-1):
            x,y=6+k*3,9+k*6
            fill(x,y,46,34,(49,61,73))
            fill(x+2,y+2,42,30,(139,155,166))
            if name=='s0_mli_blanket':
                fill(x+2,y+2,42,26,(203,214,218))
                for i in range(4):
                    fill(x+5+10*i,y+3,4,24,(232,238,239))
                    fill(x+9+10*i,y+3,2,24,(173,188,199))
                fill(x+2,y+29,42,2,(99,116,126))
            else:
                for i in range(3):
                    for j in range(2):
                        a,b=x+3+14*i,y+3+15*j
                        fill(a,b,12,13,(29,58,104))
                        for l in range(3):fill(a+2+l*3,b,1,13,(70,106,152))
                        fill(a,b+6,12,1,(170,194,206))
                fill(x-4,y+8,7,3,(223,162,105))
                fill(x-4,y+23,7,3,(223,162,105))
        write('textures/item/'+name+'.png',art)
        write('models/item/'+name+'.json',{'parent':'minecraft:item/generated','textures':{'layer0':'immersiveastra:item/'+name}})

if __name__=='__main__':
    layers()
    sheet()
    solar()
    ribs()
    glazing()
    drives()
