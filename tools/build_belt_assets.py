"""Original 32px main-belt materials and flight instruments. No source images required."""
from pathlib import Path
import json
import math
import random
from PIL import Image, ImageDraw, ImageColor

root = Path(__file__).resolve().parents[1]
res = root / 'forge/src/main/resources'
assets = res / 'assets/immersiveastra'
blocks = {
 "carbon_crust": [
  "碳质薄层岩",
  "Carbonaceous Shale",
  "#494246"
 ],
 "silicate_crust": [
  "辉石角砾岩",
  "Pyroxene Breccia",
  "#887264"
 ],
 "meteoric_iron": [
  "陨铁母岩",
  "Meteoritic Ironstone",
  "#4a5861"
 ],
 "frost_breccia": [
  "暗冰角砾岩",
  "Rime Breccia",
  "#638798"
 ],
 "void_breccia": [
  "异相熔壳",
  "Anomalous Fusion Crust",
  "#51435f"
 ],
 "carbon_seam": [
  "多孔碳脉",
  "Porous Carbon Seam",
  "#39363f",
  "#bba485"
 ],
 "olivine_seam": [
  "橄榄石脉",
  "Olivine Seam",
  "#7d6959",
  "#b3cd68"
 ],
 "nickel_seam": [
  "镍铁结核",
  "Nickel-Iron Nodule",
  "#4e525e",
  "#e1cb8c"
 ],
 "ice_seam": [
  "封存冰透镜",
  "Buried Ice Lens",
  "#4e6c7e",
  "#abf6ff"
 ],
 "resonant_seam": [
  "共振晶脉",
  "Resonant Vein",
  "#413955",
  "#df93fb"
 ],
 "salvage_bulkhead": [
  "远征舱壁",
  "Expedition Bulkhead",
  "#546475"
 ],
 "salvage_deck": [
  "防滑铸纹甲板",
  "Treadplate Deck",
  "#635b56"
 ],
 "salvage_rib": [
  "抗扭舱梁",
  "Torsion Rib",
  "#66554c"
 ],
 "relay_strip": [
  "嵌入式航标灯",
  "Recessed Approach Light",
  "#2a505d"
 ],
 "relay_console": [
  "失联中继台",
  "Silent Relay",
  "#315160"
 ],
 "survey_cache": [
  "勘探密封匣",
  "Survey Cache",
  "#a65c30"
 ],
 "corsair_skiff": [
  "拾荒者短艇",
  "Salvager Skiff",
  "#974d35"
 ],
 "transfer_pod": [
  "远征返回舱",
  "Expedition Return Pod",
  "#567487"
 ]
}
items = {
 "orbital_atlas": [
  "轨道航图仪",
  "Orbital Atlas",
  "#52e3e5"
 ],
 "belt_pack": [
  "小行星带机动背包",
  "Belt Maneuvering Pack",
  "#f5a555"
 ],
 "argon_drive": [
  "氩离子转移级 · IV",
  "Argon Transfer Stage · IV",
  "#7dd6ec"
 ],
 "xenon_drive": [
  "氙离子转移级 · LuV",
  "Xenon Transfer Stage · LuV",
  "#d19ded"
 ],
 "helium_drive": [
  "氦三深空转移级 · ZPM",
  "Helium-3 Deep Space Stage · ZPM",
  "#ffb64f"
 ],
 "argon_cell": [
  "密封氩工质舱",
  "Sealed Argon Cell",
  "#85c9f6"
 ],
 "xenon_cell": [
  "密封氙工质舱",
  "Sealed Xenon Cell",
  "#cb9af6"
 ],
 "helium_cell": [
  "密封氦三舱",
  "Sealed Helium-3 Cell",
  "#ffb55a"
 ],
 "survey_record": [
  "主带勘探记录",
  "Main Belt Survey Record",
  "#67d5b7"
 ],
 "phase_sample": [
  "相位矿芯",
  "Phase Core Sample",
  "#bd85fa"
 ]
}

def save(p, data):
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(json.dumps(data, indent=2, ensure_ascii=False)+'\n', encoding='utf8')

def tone(c, delta):
    return tuple(max(0,min(255,int(v+delta))) for v in ImageColor.getrgb(c))

def texture(name,data,isblock):
    rng=random.Random('ia-expedition-'+name)
    im=Image.new('RGBA',(32,32))
    draw=ImageDraw.Draw(im)
    rect=draw.rectangle
    line=draw.line
    base=data[2]
    trim='#a2b5bf'
    sky='#8bf5ef'
    shade='#111d29'
    if isblock and list(blocks).index(name)<10:
        seeds=[(rng.randrange(32),rng.randrange(32),rng.randrange(-19,19)) for i in range(36)]
        for x in range(32):
            for y in range(32):
                def dist(s):
                    dx=abs(s[0]-x)
                    dy=abs(s[1]-y)
                    return min(dx,32-dx)**2+min(dy,32-dy)**2*1.65
                closest=sorted(seeds,key=dist)
                value=closest[0][2]+rng.randrange(-6,7)
                if dist(closest[1])-dist(closest[0])<3:value-=10
                value+=6*math.sin((x+2*y)*math.pi/16)
                if 'iron' in name or 'nickel' in name:value+=9*math.sin((x-y)*math.pi/8)
                im.putpixel((x,y),tone(base,value)+(255,))
        for _ in range(13):
            x,y=rng.randrange(30),rng.randrange(30)
            draw.line((x,y,x+1,y),tone(base,-23))
            draw.point((x+1,y+1),tone(base,19))
        if len(data)>3:
            for i in range(13):
                x,y=rng.randint(2,26),rng.randint(2,27)
                k=rng.choice([2,3,4])
                rect((x-1,y-1,x+k,y+k),tone(base,-26))
                rect((x,y,x+k-1,y+k-1),tone(data[3],rng.randrange(-21,3)))
                line((x,y,x+k-2,y),tone(data[3],50))
                line((x+1,y+k-1,x+k,y+k-1),tone(data[3],-49))
    elif isblock:
        rect((0,0,31,31),shade)
        rect((1,1,30,30),tone(base,22))
        rect((2,2,30,30),tone(base,-21))
        rect((2,2,29,29),base)
        for _ in range(140):
            x,y=rng.randint(3,28),rng.randint(3,28)
            draw.point((x,y),tone(base,rng.randrange(-7,7)))
        if name=='salvage_rib':
            for x in (4,12,20):
                rect((x,0,x+5,31),tone(base,-35));line((x,0,x,31),tone(base,47))
        elif name=='salvage_deck':
            for y in range(4,28,6):
                for x in range(4,28,6):
                    a=3 if ((x+y)//6)%2 else -3
                    line((x, y+2, x+3,y+2+a),tone(base,-38),2)
                    line((x, y+1, x+3,y+1+a),tone(base,31))
        elif name=='relay_strip':
            rect((2,6,29,25),shade)
            for x in (4,12,20):
                rect((x,8,x+6,23),'#3fadae')
                rect((x,10,x+6,21),sky)
                rect((x+1,11,x+5,20),'#effffc')
        elif name=='relay_console':
            rect((3,5,28,23),shade)
            for r in (4,8):draw.ellipse((15-r,14-r,15+r,14+r),outline='#27656b')
            line((15,14,21,8),sky)
            rect((11,11,12,12),sky);rect((18,15,19,16),'#ffac58')
            for x in range(5,26,5):rect((x,25,x+2,26),trim if x<20 else sky)
        elif name=='survey_cache':
            for x in (4,23):
                rect((x,0,x+4,31),shade);rect((x,1,x+3,30),trim)
            rect((1,13,30,16),shade);rect((11,10,20,20),shade);rect((13,12,18,18),trim)
            rect((14,13,17,15),sky)
        else:
            for x in (4,25):line((x,4,x,27),tone(base,-24),2)
            rect((8,5,22,26),tone(base,-17));rect((9,6,21,25),tone(base,14))
            rect((10,19,20,20),'#d68340');rect((10,21,20,23),shade)
            rect((11,22,14,22),sky)
        for x in (2,28):
            for y in (2,28):
                rect((x,y,x+1,y+1),shade);draw.point((x,y),trim)
    else:
        def box(x,y,w,h,c):
            rect((x,y,x+w-1,y+h-1),shade)
            rect((x+1,y+1,x+w-2,y+h-2),tone(c,-33))
            rect((x+1,y+1,x+w-3,y+h-3),c)
            line((x+1,y+1,x+w-3,y+1),tone(c,48))
        if name=='orbital_atlas' or name=='survey_record':
            box(4,3,24,26,'#54616f')
            rect((7,6,24,21),'#102032')
            for i in range(24):draw.point((rng.randint(8,23),rng.randint(7,20)),trim)
            draw.ellipse((8,10,22,17),outline=base)
            draw.ellipse((13,10,18,15),fill=base)
            rect((19,8,21,10),'#ffaa52')
            line((8,24,14,24),base,2);line((19,24,23,24),trim,2)
        elif name=='phase_sample':
            draw.polygon([(5,22),(7,12),(20,3),(26,10),(25,22),(12,29)],fill=shade)
            draw.polygon([(7,21),(9,13),(19,5),(24,11),(13,25)],fill=base)
            line((9,14,18,7),tone(base,54),2);line((13,25,24,11),tone(base,-49),2)
        elif name.endswith('_drive'):
            box(8,3,16,7,trim);box(5,9,22,12,'#4b6174')
            for x in (8,14,20):box(x,7,5,15,base)
            draw.polygon([(10,21),(21,21),(26,29),(5,29)],fill=shade)
            rect((9,25,22,26),base)
        elif name=='belt_pack':
            box(9,4,14,22,trim)
            for x in (3,22):box(x,8,7,20,base)
            box(10,10,12,12,'#4d6d86');line((13,14,18,14),sky,2)
        else:
            box(11,2,10,6,trim);box(7,6,18,23,'#596c7a')
            box(9,9,14,15,base)
            line((12,11,12,20),tone(base,53),2)
            rect((9,24,22,26),trim)
    path=assets/('textures/block' if isblock else 'textures/item')/('belt_'+name+'.png')
    path.parent.mkdir(exist_ok=True,parents=True)
    im.save(path)
    return im

def craft(name):
    body='immersiveastra:block/belt_'+name
    textures={'particle':body,'hull':body,'glass':'immersiveastra:block/belt_relay_console',
              'engine':'immersiveastra:block/belt_relay_strip','metal':'immersiveastra:block/belt_salvage_rib'}
    elements=[]
    def box(a,b,tex):
        faces={k:{'texture':'#'+tex,'uv':[0,0,16,16]} for k in ('north','south','up','down','west','east')}
        elements.append({'from':a,'to':b,'faces':faces})
    box([4,3,1],[12,9,14],'hull')
    box([5,8,3],[11,11,10],'glass')
    box([5.5,11,4],[10.5,12,9],'metal')
    box([5,5,0],[11,8,1],'metal')
    for x in (0,12):
        box([x,4,7],[x+4,7,13],'hull')
        box([x+.5,3,5],[x+3.5,8,15],'metal')
        box([x+1,4,15],[x+3,7,16],'engine')
        box([x+.5,1,6],[x+3.5,3,8],'metal')
        box([x,0,5],[x+4,1,10],'metal')
    if name=='corsair_skiff':
        box([2,7,8],[3,14,13],'hull');box([13,7,8],[14,14,13],'hull')
    else:box([4,9,10],[12,13,14],'hull')
    return {'parent':'minecraft:block/block','textures':textures,'elements':elements}

samples = {}
for isblock,group in [(True,blocks),(False,items)]:
    for name,data in group.items():
        samples[name] = texture(name,data,isblock)
        if isblock:
            model='immersiveastra:block/belt_'+name
            save(assets/f'blockstates/{name}.json',{'variants':{'':{'model':model}}})
            save(assets/f'models/block/belt_{name}.json',craft(name) if name in ('transfer_pod','corsair_skiff')
                 else {'parent':'minecraft:block/cube_all','textures':{'all':model}})
            save(assets/f'models/item/{name}.json',{'parent':model})
            for loader,folder in (('forge','loot_tables'),('neoforge','loot_table')):
                drop={'relay_console':'salvage_bulkhead','survey_cache':'salvage_deck','corsair_skiff':'salvage_rib'}.get(name,name)
                save(root/f'{loader}/src/main/resources/data/immersiveastra/{folder}/blocks/{name}.json',
                     {'type':'minecraft:block','pools':[{'rolls':1,'entries':[{'type':'minecraft:item','name':'immersiveastra:'+drop}],
                       'conditions':[{'condition':'minecraft:survives_explosion'}]}]})
        else:
            save(assets/f'models/item/{name}.json',{'parent':'minecraft:item/generated','textures':{'layer0':'immersiveastra:item/belt_'+name}})

# Optional field-guide plate, rendered directly from the pixel functions above.
def field_guide():
    from PIL import ImageFont
    sheet = Image.new('RGB',(1192,684),'#111923')
    pen = ImageDraw.Draw(sheet)
    def font(size):
        for family in ['msyh.ttc', 'NotoSansCJK-Regular.ttc', 'PingFang.ttc']:
            try:
                return ImageFont.truetype(family, size)
            except OSError:
                continue
        raise RuntimeError("Install a Chinese font to build the optional guide")
    heading, label, small = font(30), font(17), font(15)
    pen.rectangle((25,27,30,61),'#77e5d7')
    pen.text((47,21),'主带勘探图鉴',font=heading,fill='#f2f5f7')
    pen.text((1164,46),'IMMERSIVE ASTRA    /    32 × 32',font=label,anchor='rm',fill='#8dcbcf')
    for i,(name,im) in enumerate(samples.items()):
        x,y=24+i%7*164,88+i//7*148
        base=(blocks if name in blocks else items)[name]
        pen.rectangle((x,y,x+157,y+141),fill='#1c2938')
        pen.rectangle((x,y,x+157,y+2),fill=base[2])
        for a in range(32):
            for b in range(32):
                r,g,bl,alpha=im.getpixel((a,b))
                if alpha:
                    u,v=x+31+3*a,y+11+3*b
                    pen.rectangle((u,v,u+2,v+2),fill=(r,g,bl))
        caption=base[0].split(' · ')[0]
        pen.text((x+79,y+122),caption,font=small if len(caption)>8 else label,anchor='mm',fill='#dfebf7')
    out=root/'docs/validation/belt/field-guide.png'
    out.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(out)

if __name__ == '__main__':
    import sys
    if '--guide' in sys.argv:
        field_guide()
