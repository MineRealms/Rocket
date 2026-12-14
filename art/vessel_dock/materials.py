"""Original relief plates. Run with Python 3 + Pillow and numpy after export.py."""
from pathlib import Path
from PIL import Image,ImageDraw,ImageColor
import numpy as np
import json,math,zlib
here=Path(__file__).resolve().parent
root=here.parents[1]/'common/src/main/resources/assets/immersiveastra/textures'
tiers=['#566879','#a69ebe','#508776','#578fab','#514b67']
white='#d7dfe4';hi='#f3f6f8';gray='#a2b1bb';metal='#748899';dark='#34424d';black='#1b2630'
orange='#e4a055';light='#77e6fb'
def create(name,edge,idx):
    front=name.endswith('_front');item='small_engine' in name
    img=Image.new('RGBA',(128,128));h=Image.new('L',img.size);spec=Image.new('RGBA',img.size)
    def paint(fn,box,c,depth,r=0):
        alloy=c in [metal,gray,dark,edge]
        for canvas,color in [(img,c),(h,depth),(spec,(192 if alloy else 127,230 if alloy else 11,0,192 if c==light else 0))]:
            draw=ImageDraw.Draw(canvas)
            if fn=='r':draw.rounded_rectangle(box,r,fill=color)
            elif fn=='e':draw.ellipse(box,fill=color)
            else:draw.polygon(box,fill=color)
    def rect(x,y,u,v,c,d=165,r=0):paint('r',(x,y,u,v),c,d,r)
    def disc(x,y,r,c,d):paint('e',(x-r,y-r,x+r,y+r),c,d)
    def bolt(x,y):
        disc(x,y,4,dark,124);disc(x,y,3,gray,174);rect(x-2,y,x+2,y,metal,148)
    if name=='spent_pair':
        for x in [30,48,66,84]:rect(x,13,x+10,113,metal,160,4);rect(x+2,16,x+6,112,orange,175)
        rect(16,27,108,99,dark,150,7);rect(21,32,103,94,gray,165,5)
        rect(27,37,97,88,edge,170,4);rect(31,44,93,81,black,133,4)
        for x in [37,47,57,67,77,87]:rect(x,49,x+3,72,metal,150)
        for x in [25,100]:
            for y in [34,91]:bolt(x,y)
        paint('p',[(48,24),(57,24),(77,53),(57,73),(77,102),(67,102),(45,71),(64,52)],dark,118)
        paint('p',[(49,24),(54,24),(73,53),(53,73),(73,101),(68,101),(48,72),(68,53)],'#da6439',134)
    elif item:
        rect(33,5,94,118,dark,130,9)
        for x in [21,91]:
            rect(x,32,x+16,91,dark,150,7);rect(x+3,34,x+12,83,gray,170,5)
            for y in [39,74]:rect(x,y,x+16,y+5,edge,174,2)
        rect(39,9,88,58,white,193,7)
        for i in range(6):rect(42,42+6*i,85,45+6*i,edge,166,1)
        for i in range(4):rect(30,18+i*5,97,21+i*5,metal,202)
        paint('p',[(39,76),(88,76),(106,117),(21,117)],edge,154)
        for x in range(7):paint('p',[(41+x*7,77),(44+x*7,77),(31+x*11,115),(27+x*11,115)],gray,166)
        rect(19,112,108,121,dark,170,3);rect(26,116,101,118,light,166)
        rect(32,61,95,70,orange,192,3)
        for i in range(idx):rect(40+10*i,62,45+10*i,69,black,171)
    else:
        rim=5 if 'frame' in name else 10
        rect(0,0,127,127,dark,124);rect(1,1,126,126,edge,155,6)
        rect(rim,rim,127-rim,127-rim,black,126,9)
        rect(rim+2,rim+2,125-rim,125-rim,white,179,8)
        if 'frame' in name:
            rect(9,9,118,118,gray,161,8);rect(10,10,117,117,white,180,8)
            rect(49,4,78,9,edge,164,2);rect(49,118,78,123,edge,164,2)
        elif front and ('rcs' in name or 'drive' in name or 'engine' in name):
            n=4 if 'rcs' in name else 1
            jet=orange if name in ['rcs_front','drive_front'] else '#b999ed' if 'plasma' in name else light
            for x,y in ([(42,42),(85,42),(42,85),(85,85)] if n==4 else [(64,64)]):
                for r,c,d in [(48,dark,153),(45,gray,185),(41,edge,180),(36,metal,198),(33,black,120),(28,dark,116),(24,black,100),(19,jet,98),(16,black,91),(10,dark,94)]:
                    disc(x,y,round(r/(2.36 if n==4 else 1)),c,d)
                if n==1:
                    for i in range(16):
                        a=math.pi*i/8;disc(round(x+39*math.cos(a)),round(y+39*math.sin(a)),2,gray,204)
        elif front and 'helm' in name:
            rect(18,23,109,93,black,132,8);rect(23,28,104,86,'#163949',150,3)
            for j in range(4):rect(28,35+6*j,58-6*j,36+6*j,light)
            for i in (21,15,10):disc(78,55,i,light,156);disc(78,55,i-2,dark,155)
            rect(41,60,44,80,orange);rect(29,69,56,71,orange)
            for x in range(30,100,10):rect(x,98,x+5,102,metal if x<80 else light)
        elif front or name in ['mate','arm_base']:
            rect(22,23,105,104,dark,131,9);rect(28,29,99,98,edge,175,6)
            if 'cargo' in name:
                for y in range(34,95,10):rect(32,y,95,y+6,gray,192,2)
                rect(55,46,72,80,dark,201,2);rect(59,52,68,73,orange,206)
            else:
                for r,c,d in [(33,metal,160),(31,gray,190),(28,dark,174),(21,black,124),(17,edge,154),(13,metal,189)]:disc(64,64,r,c,d)
                for x in [28,93]:rect(x,38,x+5,89,orange,201)
        else:
            rect(20,20,107,107,gray,151,8);rect(22,22,105,105,white,180,7)
            if 'shell' in name or name=='base':
                for x in [40,85]:rect(x,24,x+2,103,gray,162)
            else:
                for y in range(33,82,8):
                    rect(33,y,94,y+5,dark,134,2);rect(34,y,93,y+2,metal,160)
                rect(35,90,55,94,light,187);rect(60,90,92,94,edge)
        if 'frame' not in name:
            for i in range(idx):rect(48+i*7,5,51+i*7,8,hi,170)
        for x in [rim+9,118-rim]:
            for y in [rim+9,118-rim]:bolt(x,y)
    a=np.array(img);heights=np.asarray(h,dtype=float)
    y,x=np.gradient(heights)
    grain=np.random.default_rng(zlib.crc32(name.encode())).normal(0,1.45,(128,128))
    a[:,:,:3]=np.clip(a[:,:,:3].astype(float)+(np.clip((x+y)*.67,-33,27)+grain)[:,:,None],0,255)
    normal=np.stack([128-x*1.5,128+y*1.5,226+np.minimum(29,heights/6),heights],2)
    for suffix,image in [('',Image.fromarray(a)),('_n',Image.fromarray(np.clip(normal,0,255).astype('uint8'))),('_s',spec)]:
        image.save(root/'block'/('vessel_'+name+suffix+'.png'))
def run():
    for i,c in enumerate(tiers,1):
        for k in ['frame','shell','engine','cargo_module','small_engine']:
            create(f'{k}_mk{i}',c,i)
            if k in ['engine','cargo_module']:create(f'{k}_mk{i}_front',c,i)
    for k in ['arm_base','mate','base','drive','rcs','electric_rcs','plasma_rcs','helm']:
        c={'plasma_rcs':tiers[1],'electric_rcs':tiers[3]}.get(k,tiers[0])
        create(k,c,0)
        if k not in ['arm_base','mate','base']:create(k+'_front',c,0)
    create('spent_pair',tiers[0],0)
    colors=json.loads((here/'palette.json').read_text())
    for suf in ['','_n','_s']:
        tex=Image.new('RGBA',(128,128))
        for i,(name,r,g,b) in enumerate(colors):
            color=(r,g,b,255) if not suf else (128,128,255,186) if suf=='_n' else (201 if i<4 else 128,230 if i<4 else 10,0,206 if i==5 else 0)
            tex.paste(color,(32*(i%4),32*(i//4),32*(i%4+1),32*(i//4+1)))
        tex.save(root/'entity'/('vessel_gear'+suf+'.png'))
if __name__=='__main__':run()
