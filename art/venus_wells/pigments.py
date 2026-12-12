"""Pixel art for the Venus wells. Run with Python and Pillow before build.py."""
from pathlib import Path
from random import Random
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]/'forge-1.20.1-47.4.29-mdk/src/main'
TEX = ROOT/'resources/assets/immersiveastra/textures'
INK = '#171626'
GOLD = '#dda658'
GLOW = '#fff2ba'
PATINA = '#498e87'
PALE = '#94ffd7'
VIOLET = '#c585fc'
NAMES = ['well_patrol','light_gatherer','silent_priest','echo_guard','blind_prelate','mirror_moth','rift_borer','well_listener']

def tile(key, base, fleck, bevel):
    rng = Random(key)
    img = Image.new('RGB',(16,16),base)
    pen = ImageDraw.Draw(img)
    for _ in range(24):
        u,v=rng.randrange(16),rng.randrange(16)
        pen.line((u,v,u+rng.randrange(3),v),fill=fleck)
    pen.rectangle((0,0,15,15),outline=INK)
    pen.line((1,14,1,1,14,1),fill=bevel)
    return img, pen

def masonry():
    for name in ('well_tile','well_frieze','well_lantern'):
        img,p=tile(name,'#383044','#42394d','#635365')
        if name=='well_tile':
            p.line((2,12,2,2,13,2),fill='#4d4458')
            for i in [2,13]:
                for j in [2,13]:
                    p.point((i,j),fill='#bc875a')
        elif name=='well_frieze':
            for y in [2,13]:
                p.line((0,y,15,y),fill=GOLD)
            p.line((0,6,3,6,7,10,9,10,13,6,15,6),fill=PATINA,width=2)
            p.line((0,10,3,10,7,6,9,6,13,10,15,10),fill=GOLD)
        else:
            p.rectangle((2,2,13,13),fill='#a06144',outline=GOLD)
            for y in [4,7,10]:
                p.rectangle((4,y,11,y+1),fill=GLOW)
            p.line((7,1,7,14),fill='#c17c47')
        img.save(TEX/'block'/f'{name}.png')
    for key,stone,shade,edge,core in [
            ('prism_glass','#894531','#af5b31','#f58e46','#ffefa0'),
            ('chant_brick','#492743','#663457','#a24b84','#ff97ce'),
            ('well_conduit','#254446','#305458','#418677','#a4ffd7')]:
        img,p=tile(key,stone,shade,edge)
        if key=='prism_glass':
            p.polygon([(2,7),(7,1),(13,5),(10,14),(5,14)],fill=edge,outline=GOLD)
            p.line((5,12,4,7,7,4,9,4),fill=core,width=2)
            p.line((10,5,8,10,9,13),fill=shade)
        elif key=='chant_brick':
            p.rectangle((2,2,13,13),outline='#301f34')
            p.line((4,4,6,6,6,10,8,12,10,10,10,6,12,4),fill=edge)
            p.line((8,3,8,8),fill=core)
            p.point((8,10),fill=core)
            p.line((0,14,15,14),fill=GOLD)
        else:
            for x in [2,12]:
                p.rectangle((x,0,x+1,15),fill='#b57c54')
            p.line((7,0,7,4,5,6,5,9,7,11,7,15),fill=core)
            p.line((9,0,9,4,11,6,11,9,9,11,9,15),fill=edge)
            p.rectangle((7,7,9,8),fill=GOLD)
        img.save(TEX/'block'/f'{key}.png')
    marks = {'prism_station':(GOLD,'eye'),'rift_chime':(VIOLET,'bell'),'blind_well':(VIOLET,'star'),
             'amber_resonator':(GOLD,'eye'),'slate_resonator':(VIOLET,'bell'),'nickel_resonator':(PALE,'ring')}
    for name,(hue,symbol) in marks.items():
        for lit in (False,True):
            img,p=tile(name,'#242135','#322e44',GOLD if lit else '#57444c')
            p.rectangle((2,2,13,13),outline='#725657')
            col=hue if lit else '#987c69'
            if symbol=='eye':
                p.polygon([(2,8),(7,4),(9,4),(13,8),(9,11),(6,11)],outline=col)
                p.rectangle((7,6,8,9),fill=col)
            elif symbol=='bell':
                p.line((3,10,5,8,6,5,9,5,10,8,12,10,3,10),fill=col)
                p.rectangle((7,11,8,12),fill=col)
            else:
                p.ellipse((4,4,11,11),outline=col)
                for x,y in [(4,4),(11,4),(4,11),(11,11)]:
                    p.point((x,y),fill=col)
                if symbol=='star':
                    p.line((2,8,13,8),fill=col)
                    p.line((8,2,8,13),fill=col)
            if lit:
                p.rectangle((7,7,8,8),fill=GLOW)
                for x,y in [(2,2),(13,2),(2,13),(13,13)]: p.point((x,y),fill=hue)
            img.save(TEX/'block'/(name+('_lit' if lit else '')+'.png'))

def icons():
    for name in ('amber_refractor','nickel_halo','glyph_bell','echo_seal','well_pass','cracked_clapper','echo_shard'):
        img=Image.new('RGBA',(16,16))
        p=ImageDraw.Draw(img)
        if name=='amber_refractor':
            p.line((2,14,10,6),fill=INK,width=4)
            p.line((2,14,10,6),fill='#865138',width=2)
            p.line((2,13,9,6),fill=GOLD)
            p.polygon([(6,4),(11,1),(14,2),(14,6),(10,9),(6,8)],fill=GOLD,outline=INK)
            p.rectangle((8,3,12,6),fill='#f47a27')
            p.line((9,6,11,3),fill=GLOW,width=2)
        elif name=='nickel_halo':
            p.ellipse((1,1,14,14),fill=PATINA,outline=INK)
            p.ellipse((3,2,13,12),outline=PALE)
            p.ellipse((5,5,10,10),fill=(0,0,0,0),outline=INK)
            for x,y in [(7,1),(12,7),(7,12),(1,7)]: p.rectangle((x,y,x+1,y+1),fill=GOLD)
        elif name=='glyph_bell':
            p.rectangle((6,1,9,14),fill=GOLD,outline=INK)
            p.polygon([(2,12),(4,8),(5,4),(10,4),(11,8),(13,12)],fill='#685179',outline=INK)
            p.line((3,10,12,10),fill=GOLD)
            p.line((6,7,8,9,10,7),fill=VIOLET)
            p.line((6,5,5,8),fill='#eee1ff')
        elif name in ('echo_seal','well_pass'):
            p.polygon([(3,3),(11,1),(13,3),(13,12),(5,14),(3,12)],fill='#435368',outline=INK)
            p.line((4,4,11,2,12,3),fill=GOLD)
            p.line((5,11,10,11,11,10),fill=GOLD)
            p.line((6,7,8,5,10,7,8,9,6,7),fill=VIOLET if name=='echo_seal' else PALE)
            if name=='well_pass': p.line((8,4,8,10),fill=GOLD)
        elif name=='cracked_clapper':
            p.line((5,12,11,3),fill=INK,width=4)
            p.line((5,12,11,3),fill=GOLD,width=2)
            p.ellipse((2,8,9,14),fill='#876058',outline=INK)
            p.line((4,9,6,10,4,12),fill=VIOLET)
        else:
            p.polygon([(3,13),(6,4),(12,1),(11,9),(7,14)],fill='#663997',outline=INK)
            p.line((4,12,7,5,11,2),fill=VIOLET)
            p.line((7,12,10,5),fill='#e4c3fe')
        img.save(TEX/'item'/f'{name}.png')

def models():
    tones = [('365355','62c8ae','cb9855'), ('995735','f7c672','65d7d4'),
             ('54293e','eb6479','b688e5'), ('35455c','97dced','cd9754'),
             ('432446','df94ff','eeb258'), ('a4562b','ffdb7e','f0884b'),
             ('514155','c996fe','945a59'), ('31565c','9bffe0','d19672')]
    for name,colors in zip(NAMES,tones):
        rng=Random(name)
        base,accent,trim=['#'+c for c in colors]
        img=Image.new('RGB',(128,128),INK)
        p=ImageDraw.Draw(img)
        # Material bands each cover a 64 x 32 UV rectangle.
        for i,color in enumerate((base,'#2d2639',trim,accent,'#594252',GOLD,'#101222','#ffedbf')):
            x=i%2*64
            y=i//2*32
            p.rectangle((x,y,x+63,y+31),fill=color)
            for _ in range(210):
                u=x+rng.randrange(62)
                v=y+rng.randrange(32)
                factor=rng.choice((.78,.88,1.1,1.17))
                shade=tuple(min(255,int(int(color[k:k+2],16)*factor)) for k in (1,3,5))
                p.line((u,v,u+1,v),fill=shade)
            if i in [0,1]:
                for row in (4,10,16,24):
                    p.line((x,y+row,x+63,y+row),fill=INK if i==1 else '#483943')
                    p.line((x,y+row+1,x+63,y+row+1),fill=trim)
        # Chiselled shoulder plates, articulated cuffs and alternating metal trim.
        for row in range(32,60,6):
            p.line((0,row,58,row),fill='#664640')
            p.line((0,row+1,58,row+1),fill=GOLD)
            for x in range(2,58,6):
                p.rectangle((x,row+2,x+1,row+3),fill=INK)
                p.point((x,row+2),fill=accent)
        for row in (2,5,8,12,17,23):
            for x in range(3,44,6):
                p.line((x,row,x+1,row+1),fill='#483441')
                p.point((x+2,row+1),fill=trim)
        # Mask inlay.
        p.rectangle((8,8,15,15),fill=INK)
        p.line((8,8,15,8),fill=trim)
        for u in (9,13):
            p.rectangle((u,11,u+1,11),fill=accent)
            p.point((u,10),fill=GLOW)
        if name in ('silent_priest','blind_prelate'):
            p.line((11,9,11,15),fill=trim)
            p.line((12,10,12,14),fill=accent)
        img.save(TEX/'entity'/f'{name}.png')

if __name__=='__main__':
    masonry()
    icons()
    models()
