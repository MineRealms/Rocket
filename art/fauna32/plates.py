"""Compose the transparent Blender renders into field guide plates (Pillow)."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
import json, os
from geometry import ART, MAIN

work=ART.parents[1]/'.local-cache/p1'
out=ART.parents[1]/'docs/validation/fauna32'
out.mkdir(parents=True,exist_ok=True)
lang=json.loads((MAIN/'resources/assets/immersiveastra/lang/zh_cn.json').read_text(encoding='utf8'))
from bandfolk import roles
lang.update({'entity.immersiveastra.'+n:v[0] for n,v in roles.items()})
pages=json.loads((work/'pages.json').read_text())
titles={'bandfolk':('村庄与伙计','BANDFOLK','f1c086'),'luna':('月球','LUNA','a699f5'),'mars':('火星','MARS','ffa778'),'venus':('金星','VENUS','ffcd7c'),
        'mercury':('水星','MERCURY','84ded8'),'proxima':('比邻星 b','PROXIMA  b','90dfb6'),
        'new':('新增生物','NEW SPECIES','c199ff'),'picks':('生物贴图对照','FIELD NOTES','8ee2d6')}
sources={}
for group,names in pages.items():
    raw=Image.open(work/f'{group}_raw.png')
    assert raw.width==4*448 and raw.height==448*((len(names)+1)//2)
    for i,name in enumerate(names):
        x,y=i%2*896,i//2*448
        pair=raw.crop((x,y,x+896,y+448))
        assert pair.crop((0,0,448,448)).getbbox() and pair.crop((448,0,896,448)).getbbox()
        if group!='new':
            assert pair.crop((0,0,448,448)).getchannel('A').tobytes()!=bytes(448**2)
            assert pair.crop((0,0,448,448)).tobytes()!=pair.crop((448,0,896,448)).tobytes()
        sources[name]=pair
pages['picks']=['mars_city_grower','silent_priest','proxima_veil_deer','redlight_skimmer','archive_guardian','mercury_drill_walker']
def font(size,heavy=False):
    return ImageFont.truetype(os.environ.get('ASTRA_CJK_BOLD' if heavy else 'ASTRA_CJK','C:/Windows/Fonts/msyhbd.ttc' if heavy else 'C:/Windows/Fonts/msyh.ttc'),size)
for group,names in pages.items():
    title,caption,tint=titles[group]
    accent='#'+tint
    rows=(len(names)+1)//2
    iw=1900
    ih=rows*544+204
    bg='#0b1420'
    pic=Image.new('RGB',(iw,ih),bg)
    d=ImageDraw.Draw(pic)
    def text(x,y,s,size,fill='#f1f6ff',bold=False,align='lm'):
        d.text((x,y),s,fill,font=font(size,bold),anchor=align)
    d.rectangle((42,42,50,113),accent)
    text(76,45,'IMMERSIVE  ASTRA     /     '+caption,23,accent,True)
    text(74,97,title,45,bold=True)
    label='正面  /  背面' if group=='new' else '左侧原版 16×     /     右侧新版 32×'
    text(iw-43,91,label,29,align='rm')
    for i,name in enumerate(names):
        shift=458 if i==len(names)-1 and i%2==0 else 0
        x,y=42+916*(i%2)+shift,148+544*(i//2)
        d.rounded_rectangle((x,y,x+900,y+526),radius=14,fill='#202e3e',outline='#344556',width=2)
        d.line((x+450,y+83,x+450,y+498),fill='#38495d',width=2)
        d.line((x+20,y+63,x+880,y+63),fill='#38495d',width=2)
        text(x+24,y+30,'%02d'%(i+1),22,accent,True)
        title=lang.get('entity.immersiveastra.'+name,'掘进机 · 已修复')
        text(x+81,y+29,title,27,bold=True)
        text(x+875,y+30,name.upper().replace('_','  '),18,'#adbdcf',align='rm')
        pair=sources[name]
        pic.paste(pair,(x+2,y+70),pair)
    text(42,ih-36,'BLENDER    /    CYCLES                       IMMERSIVE ASTRA     •     1.20.1',18,'#94aac2',True)
    text(iw-40,ih-36,'单组同尺度拍摄，组间比例独立' if group!='new' else '三种新模型均为 32× 密度',19,'#a9bbcf',align='rm')
    if group=='picks':pic=pic.resize((1100,round(ih*1100/iw)),Image.Resampling.LANCZOS)
    pic.save(out/(group+'.jpg'),quality=94,subsampling=0)
