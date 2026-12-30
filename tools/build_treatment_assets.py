# Original 32 px GT controller overlays. Run from any directory with Python and Pillow.
import json
import random
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1] / 'common/src/main/resources/assets/immersiveastra'
PLANTS = {
    'exhaust_scrubbing_tower': 'inert_ptfe',
    'water_reclamation_works': 'stable_titanium',
    'deep_backfill_station': 'robust_tungstensteel',
    'atmospheric_regulator': 'sturdy_hsse',
    'oasis_life_support': 'sturdy_hsse',
    'district_life_support': 'sturdy_hsse',
    'orbital_gravity_works': 'sturdy_hsse',
    'orbital_thermal_works': 'sturdy_hsse',
    'freight_packing_line': 'robust_tungstensteel',
    'sterile_culture_line': 'robust_tungstensteel',
    'biofat_turbine': 'stable_titanium',
    'spectrum_interferometer': 'robust_tungstensteel',
    'rift_stabilizer': 'sturdy_hsse',
    'defense_power_plant': 'robust_tungstensteel',
    'vessel_main_drive_mk1': 'robust_tungstensteel',
    'vessel_main_drive_mk2': 'sturdy_hsse',
    'vessel_main_drive_mk3': 'sturdy_hsse',
    'vessel_main_drive_mk4': 'sturdy_hsse',
    'vessel_main_drive_mk5': 'sturdy_hsse',
}
STATES = {'idle': ('', '#70b2c7'), 'suspend': ('_paused', '#ffb64c'),
          'waiting': ('_waiting', '#ff6041'), 'working': ('_active', '#72ffce')}


def save(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2) + '\n', encoding='utf8')


def draw(index, status, frame):
    base = Image.new('RGBA', (32, 32))
    glow = base.copy()
    d, g = ImageDraw.Draw(base), ImageDraw.Draw(glow)
    rng = random.Random(4582 + index)
    ink, light, grey, rim = '#162331', '#e4edf1', '#637782', '#a5b5be'
    accent = ['#59dbcb', '#63b8ed', '#ffac47', '#9c93ff',
              '#66d5a8','#80f1d3','#92acff','#ffc278','#efa655','#8febaf','#f6cb6e','#84deff',
              '#be83ef','#ff805d','#7199d6','#f0acbc','#7fd7a8','#81dcef','#fae385'][index]
    lamp = '#ed694a' if status == 'unformed' else STATES[status][1]
    active = status == 'working'

    def box(x, y, w, h, color):
        d.rectangle((x, y, x+w-1, y+h-1), color)

    def led(x, y, w, h, color, on=True):
        box(x, y, w, h, color)
        if on:
            g.rectangle((x, y, x+w-1, y+h-1), color)

    def rail(x, y, w, h):
        box(x, y, w, h, ink)
        box(x+1, y+1, w-2, h-2, grey)
        if h > w:
            box(x+1, y+1, 1, h-2, light)
            box(x+2, y+1, 1, h-2, rim)
        else:
            box(x+1, y+1, w-2, 1, light)
            box(x+1, y+2, w-2, 1, rim)

    # Leave the GT casing and its connected border visible.
    d.rounded_rectangle((3, 3, 28, 29), 3, ink)
    d.rounded_rectangle((3, 2, 28, 27), 2, light, ink)
    d.rounded_rectangle((4, 4, 27, 27), 1, grey)
    box(5, 5, 22, 21, '#344754')
    box(6, 6, 20, 15, ink)
    for x in (4, 26):
        for y in (4, 26):
            box(x, y, 2, 2, ink)
            box(x, y, 1, 1, rim)
    box(7, 4, 9, 1, accent)
    if index == 0:
        # Recessed cyclone, paired feed pipes and a manometer.
        for x in (6, 20):
            rail(x, 8, 5, 12)
            for y in (10, 16):
                rail(x-1, y, 7, 3)
        d.polygon([(10, 11), (20, 11), (16, 18), (16, 20), (14, 20), (14, 18)], rim, ink)
        rail(10, 7, 11, 7)
        for i in range(3):
            led(12, 8+i*2, 7, 1, accent if i == frame//2 else '#31716e', active and i == frame//2)
        box(14, 14, 2, 3, light)
    elif index == 1:
        # Ceramic plate pack over an open recovery trough.
        for x in (6, 10, 14, 18, 22):
            rail(x, 7, 4, 10)
            box(x+1, 9, 2, 5, '#5f859a')
            led(x+1, 15+(frame+x)%3, 1, 1, accent, active)
        rail(5, 10, 22, 4)
        box(7, 18, 18, 2, '#23618a')
        for x in range(7, 23, 6):
            led(x+frame//2, 18, 2, 1, accent, active)
    elif index == 2:
        # Twin hydraulic pistons and descending auger.
        for x in (6, 21):
            rail(x, 7, 5, 13)
            for y in (8, 16):
                box(x, y, 5, 2, accent)
        rail(13, 6, 6, 15)
        for i in range(4):
            y = 7+i*3+frame//2
            d.line((12, y+2, 19, y), ink, 2)
            d.line((12, y+1, 19, y-1), accent)
    elif index in (4,5):
        # Life support. Separate water and gas columns flank the pressure gauge.
        for x in (6,22):
            rail(x,7,4,14)
            box(x+1,9,2,10,ink)
            led(x+1,12-frame//2,2,7+frame//2,accent,active)
        d.ellipse((10,8,21,19),ink,rim)
        d.line((16,9,16,18),light,2)
        d.line((12,13,20,13),light,2)
        if index==5:
            for x in (12,18):
                led(x,6,3,1,accent)
    elif index in (6,11,12):
        # Field coils, lens and containment cage.
        for r in (7,5,2):
            d.ellipse((16-r,13-r,16+r,13+r),ink,accent if r!=5 else grey)
        for x in (6,24):
            rail(x,8,3,11)
        if index==6:
            d.line((11,10,16,16,21,10),light,2)
        elif index==11:
            d.line((10,19,22,7),light)
        else:
            d.line((18,6,13,12,18,14,14,20),light,2)
        led(15,8+frame*2,2,2,accent,active)
    elif index in (7,9):
        for x in (7,14,21):
            rail(x,6,5,15)
            box(x+1,8,3,10,ink)
            led(x+1,10+(frame+x)%5,3,4,accent,active)
        if index==7:
            for y in (9,15):
                rail(6,y,21,3)
        else:
            for x in (7,14,21):
                box(x+1,18,3,1,light)
    elif index==8:
        for y in (7,18):
            rail(6,y,20,3)
        for x in (7,14,21):
            box(x,11,5,6,accent)
            box(x+1,12,3,4,ink)
            led(x+1,12+frame//2,3,1,light,active)
    elif index==10:
        import math
        d.ellipse((8,6,23,21),ink,rim)
        for blade in range(6):
            a=math.pi*(blade+frame/6)/3
            d.line((16,13,16+round(6*math.cos(a)),13+round(6*math.sin(a))),accent,2)
        d.ellipse((14,11,18,15),grey,light)
    elif index==13:
        for x in (6,21):
            rail(x,7,5,14)
            box(x+1,10,3,8,accent)
        d.polygon([(16,6),(11,14),(15,14),(14,20),(21,11),(17,11)],light)
    elif index>=14:
        # Drive throat and thrust vanes. Pips indicate engine generation.
        for r in (7,5,3):
            d.regular_polygon((16,13,r),8,rotation=22.5,fill=ink,outline=rim if r==7 else accent)
        for x in (6,24):
            rail(x,9,3,9)
        for i in range(index-13):
            box(10+3*i,20,2,1,accent)
        led(15,12,3,3,accent if active else grey,active)
        if active:
            led(14,8+frame*2,5,1,light)
    else:
        # Orbit indicator and paired pressure bars.
        d.ellipse((9, 7, 22, 19), '#283a63', accent)
        d.ellipse((13, 7, 18, 19), outline='#6599b9')
        d.line((10, 13, 21, 13), '#6599b9')
        d.line((8, 17, 23, 9), light)
        led(8+3*frame, 16-round(frame*1.6), 2, 2, '#9efefa', active)
        for x in (6, 24):
            for i in range(4):
                led(x, 9+i*3, 2, 2, accent if i else rim, active and i >= 2)
    box(7, 22, 18, 4, ink)
    for j in range(6):
        led(8+j*2, 23, 1, 2, accent if j <= (frame if active else index) else grey, active and j <= frame)
    led(21, 23, 3, 2, lamp)
    # Subtle metal grain and labPBR normals/specular, per frame to prevent boundary seams.
    normal, spec = base.copy(), base.copy()
    def height(x, y):
        pixel = base.getpixel((x, y))
        return 0 if not pixel[3] else 0.20 + pixel[1]/450
    for y in range(1, 31):
        for x in range(1, 31):
            r, v, b, a = base.getpixel((x, y))
            if not a:
                continue
            emissive = glow.getpixel((x, y))[3] > 0
            noise = 0 if emissive else rng.randint(-4, 4)
            base.putpixel((x, y), tuple(max(0, min(255, t+noise)) for t in (r, v, b)) + (255,))
            nx = round(128+64*(height(x-1, y)-height(x+1, y)))
            ny = round(128+64*(height(x, y+1)-height(x, y-1)))
            normal.putpixel((x, y), (nx, ny, 255, 255))
            metal = v > 90 and abs(b-r) < 54
            spec.putpixel((x, y), (156+noise if metal else 90, 230 if metal else 10, 0, 140 if emissive else 0))
    return base, glow, normal, spec

def generate(name, texture, index):
    prefix = 'immersiveastra:block/multiblock/' + name + '/overlay_front'
    folder = ROOT / 'textures/block/multiblock' / name
    folder.mkdir(parents=True, exist_ok=True)
    for status, suffix in [('unformed', '_unformed')] + [(k, v[0]) for k, v in STATES.items()]:
        n = 6 if status == 'working' else 1
        frames = [draw(index, status, i) for i in range(n)]
        for j, tail in enumerate(('', '_emissive', '_n', '_s')):
            out = Image.new('RGBA', (32, 32*n))
            for i in range(n):
                out.paste(frames[i][j], (0, 32*i))
            path = folder / ('overlay_front' + suffix + tail + '.png')
            out.save(path)
            if n > 1:
                save(path.with_suffix('.png.mcmeta'), {'animation': {'frametime': 2}})

    model = 'immersiveastra:block/machine/' + name
    save(ROOT / 'blockstates' / (name+'.json'), {'variants': {
        'facing='+side: {'model': model, 'y': i*90} for i, side in enumerate(['north','east','south','west'])}})
    save(ROOT / 'models/item' / (name+'.json'), {'parent': model})
    casing = 'gtceu:block/casings/solid/machine_casing_' + texture
    variants = {}
    for formed in ('true', 'false'):
        for status, (suffix, _) in STATES.items():
            front = prefix + (suffix if formed == 'true' else '_unformed')
            variants[f'is_formed={formed},recipe_logic_status={status}'] = {'model': {
                'parent': 'gtceu:block/machine/template/cube_all/sided',
                'textures': {'all': casing, 'overlay_front': front, 'overlay_front_emissive': front + '_emissive'}}}
    save(ROOT / 'models/block/machine' / (name+'.json'), {'parent': 'minecraft:block/block',
         'loader': 'gtceu:machine', 'machine': 'immersiveastra:'+name, 'texture_overrides': {'all': casing},
         'variants': variants})


def matrix(i, tier):
    name=tier+'_process_matrix'
    model='immersiveastra:block/'+name
    save(ROOT/'blockstates'/(name+'.json'),{'variants':{'':{'model':model}}})
    save(ROOT/'models/item'/(name+'.json'),{'parent':model})
    save(ROOT/'models/block'/(name+'.json'),{'parent':'minecraft:block/cube_all','textures':{'all':model}})
    accent=['#b18bea','#7199d6','#f0acbc','#7fd7a8','#81dcef','#fae385'][i]
    rng=random.Random(12033+i)
    base=Image.new('RGB',(32,32),'#283748')
    d=ImageDraw.Draw(base)
    for r,color in enumerate(['#303842','#a8b5ba','#78818d','#535b69','#1e2934']):
        d.rectangle((r,r,31-r,31-r),outline=color)
    for x in (3,25):
        for y in (3,25):
            d.rectangle((x,y,x+3,y+3),'#414858','#c7cbcd')
            d.line((x+1,y+1,x+2,y+2),'#1d2735')
    for x in range(8,25,3):
        d.rectangle((x,5,x+1,26),'#687684','#838d99')
        d.line((x,8,x,23),'#c4cbd0')
    for y in (7,22):
        d.rectangle((3,y,28,y+2),'#1b2734')
        d.line((4,y+1,27,y+1),accent)
    d.rectangle((7,10,24,21),'#192433','#d2d6db')
    d.rectangle((9,12,22,19),'#505c6d',accent)
    for j in range(i+1):
        d.line((11+2*j,14,11+2*j,17),'#fcf5e5')
    normal=Image.new('RGB',(32,32))
    spec=Image.new('RGBA',(32,32))
    for y in range(32):
        for x in range(32):
            noise=rng.randint(-4,4)
            def h(a,b):
                return base.getpixel((a%32,b%32))[1]//5
            normal.putpixel((x,y),(128+h(x-1,y)-h(x+1,y),128+h(x,y+1)-h(x,y-1),255))
            spec.putpixel((x,y),(110+h(x,y)+noise,230,0,0))
            base.putpixel((x,y),tuple(min(255,p+noise) for p in base.getpixel((x,y))))
    for tail,image in [('',base),('_n',normal),('_s',spec)]:
        image.save(ROOT/'textures/block'/(name+tail+'.png'))

if __name__ == '__main__':
    for i,tier in enumerate(('ev','iv','luv','zpm','uv','uhv')):
        matrix(i,tier)
    for index, (name, casing) in enumerate(PLANTS.items()):
        generate(name, casing, index)
