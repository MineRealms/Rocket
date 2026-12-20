"""IA planetary weather. Build both resource formats and original 32px geological materials."""
from pathlib import Path
import json
import math
import random

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
NS = 'immersiveastra:'
SHARED = ROOT/'common/src/main/resources'
ASSETS = SHARED/'assets/immersiveastra'
FORGE = ROOT/'forge/src/main/resources/data/immersiveastra'
NEO = ROOT/'neoforge/src/main/resources/data/immersiveastra'
LANG = {'zh_cn': {}, 'en_us': {}}


def add(key, zh, en):
    LANG['zh_cn'][key] = zh
    LANG['en_us'][key] = en


def put(base, name, obj):
    file = base/(name+'.json')
    file.parent.mkdir(parents=True, exist_ok=True)
    file.write_text(json.dumps(obj, indent=2, ensure_ascii=False)+'\n', encoding='utf8')


def get(base, name):
    return json.loads((base/(name+'.json')).read_text(encoding='utf8'))


# Two new bands around a retained legacy biome. The sampler uses the terrain's own horizontal noise.
bodies = {
    'io': ('caldera', '火山口带', 'Caldera Belt', 'sulfur_flats', '硫黄平原', 'Sulfur Flats', '熔结硫华岩', 'Sulfur Spatter', '483432', 'e79737'),
    'europa': ('fractures', '冰裂走廊', 'Fracture Corridors', 'ice_plain', '冰盖平原', 'Ice Sheet', '铁盐冰壳', 'Ferric Ice Breccia', '537e95', 'c9fcff'),
    'titan': ('methane_basin', '甲烷洼地', 'Methane Basins', 'dunes', '有机砂丘', 'Organic Dunes', '烃蜡结壳', 'Hydrocarbon Crust', '755135', 'd2a65a'),
    'enceladus': ('fissures', '虎纹喷裂谷', 'Tiger Stripe Fissures', 'snowfield', '冰晶雪原', 'Crystal Snowfield', '羽流盐冰', 'Plume Salt Ice', '7399b3', 'e1ffff'),
    'ceres': ('ice_faults', '冰卤断层', 'Brine Faults', 'salt_pans', '盐碱浅盆', 'Salt Pans', '水合盐华', 'Hydrated Salt Sinter', '686768', 'e3dfcb'),
    'pluto': ('nitrogen_flats', '氮冰浅原', 'Nitrogen Flats', 'ridges', '冻脊高地', 'Frost Ridges', '氮霜晶壳', 'Nitrogen Rime', '8e797b', 'e9d6d5'),
    'ganymede': ('aurora_belt', '极光带', 'Auroral Belt', 'old_crust', '古老暗壳', 'Ancient Dark Crust', '磁性条带岩', 'Magnetic Bandstone', '48515e', '92bcb9'),
    'barnarda_c': ('seep', '墨潮渗流地', 'Ink Seeps', 'highlands', '干燥高原', 'Dry Highlands', '墨质渗积岩', 'Ink Travertine', '392d48', 'be77a6'),
}
vents = {
    'sulfur_fumarole': ('io', '硫熔岩喷口', 'Sulfur Fumarole', 'ff6420'),
    'methane_geyser': ('titan', '甲烷间歇泉口', 'Methane Geyser', '68c2ce'),
    'ice_geyser': ('enceladus', '冰晶喷口', 'Ice Plume Vent', 'b5fafc'),
    'brine_fumarole': ('ceres', '卤水汽孔', 'Brine Fumarole', '9cbacd'),
}


def regions():
    data = SHARED/'data/immersiveastra'
    put(data, 'worldgen/configured_feature/weather_outcrop', dict(type=NS+'weather_outcrop', config={}))
    put(data, 'worldgen/placed_feature/weather_outcrop', dict(feature=NS+'weather_outcrop', placement=[]))
    for body, spec in bodies.items():
        paths = [body+'_'+spec[0], body, body+'_'+spec[3]]
        source = {'type':'minecraft:multi_noise', 'biomes':[]}
        for key, value in zip(paths, [-.48, 0, .48]):
            params = dict(temperature=value, humidity=0, continentalness=0, erosion=0, depth=0, weirdness=0, offset=0)
            source['biomes'].append({'biome':NS+key, 'parameters':params})
        for directory in [FORGE,NEO]:
            tag = 'tags/worldgen/biome/planet_mining/'+body
            minerals = get(directory,tag)
            for key in paths:
                if not any(row['id'] == NS+key for row in minerals['values']):
                    minerals['values'].append({'id':NS+key,'required':False})
            put(directory,tag,minerals)
        if body == 'europa':
            colony = get(FORGE, 'worldgen/structure/europa_glass_colony')
            colony['biomes'] = [NS+path for path in paths]
            put(FORGE,'worldgen/structure/europa_glass_colony',colony)
        for directory in ([FORGE, NEO] if body == 'europa' else [FORGE]):
            dim = get(directory,'dimension/'+body)
            dim['generator']['biome_source'] = source
            put(directory, 'dimension/'+body, dim)
            for index in (0, 3):
                key = body+'_'+spec[index]
                biome = get(directory, 'worldgen/biome/'+body)
                biome['features'][9].append(NS+'weather_outcrop')
                biome['effects']['fog_color'] = int(spec[8 if index == 0 else 9],16)
                location = directory if body == 'europa' else data
                put(location,'worldgen/biome/'+key,biome)
                add('biome.immersiveastra.'+key, spec[index+1], spec[index+2])
        settings = get(FORGE, 'worldgen/noise_settings/'+body)
        settings['noise_router']['temperature'] = {'type':'minecraft:noise','noise':NS+body,'xz_scale':1,'y_scale':0}
        put(FORGE, 'worldgen/noise_settings/'+body,settings)
        if body == 'europa':
            ocean = get(FORGE,'worldgen/noise_settings/europa_ocean')
            ocean['noise_router']['temperature'] = settings['noise_router']['temperature']
            put(FORGE,'worldgen/noise_settings/europa_ocean',ocean)


def rgb(value):
    return tuple(bytes.fromhex(value))


def mix(a, b, f):
    return tuple(round(x*(1-f)+y*f) for x,y in zip(a,b))


def save(image, relative):
    file = ASSETS/('textures/'+relative+'.png')
    file.parent.mkdir(parents=True, exist_ok=True)
    image.save(file)


def stone(name, base, mineral, variant, opening=False):
    """Tileable Voronoi fragments with crystalline seams, stratified bands and bevels."""
    rng = random.Random(name)
    dots = [(rng.randrange(32), rng.randrange(32), rng.uniform(-.06,.35)) for _ in range(17+variant%4*4)]
    image = Image.new('RGB',(32,32))
    for x in range(32):
        for y in range(32):
            u = x + 1.6*math.sin((y+variant)*math.pi/8)
            v = y + 1.3*math.sin((x+variant)*math.pi/16)
            cells = sorted((math.hypot((u-cx+16)%32-16, (v-cy+16)%32-16),tone) for cx,cy,tone in dots)
            d, tone = cells[0]
            edge = cells[1][0]-d
            if variant in [0,1,3,7]:
                f = .8 if edge < .55 else .01 if edge < 1 else tone
            else:
                band = math.sin((2*v + u*(variant%2))*math.pi/8)
                f = .75 if band > .89 else tone*.7+.12*band+.13
            if opening:
                radius = math.hypot(x-15.5,y-15.5) + rng.uniform(-.6,.6)
                f = 1 if radius < 4.2 else .67 if radius < 6 or edge < .4 else .09
                if radius < 2.6:
                    f = .15
            shade = rng.randint(-8,8) + (6 if d < 2 else 0)
            image.putpixel((x,y),tuple(max(0,min(255,ch+shade)) for ch in mix(rgb(base),rgb(mineral),f)))
    save(image, 'block/'+name)


def element(x0,y0,z0,x1,y1,z1,top):
    faces = {}
    for face in ('up','down','north','south','east','west'):
        faces[face] = {'texture':'#'+(top if face == 'up' else 'rock')}
        if face == 'down' or (y0 == 0 and face != 'up'):
            faces[face]['cullface'] = face
    return {'from':[x0,y0,z0], 'to':[x1,y1,z1], 'faces':faces}


def material(key,zh,en,model):
    add('block.immersiveastra.'+key,zh,en)
    put(ASSETS, 'blockstates/'+key, {'variants':{'':{'model':NS+'block/'+key}}})
    put(ASSETS, 'models/block/'+key, model)
    put(ASSETS, 'models/item/'+key, {'parent':NS+'block/'+key})
    drop = {'type':'minecraft:block','pools':[{'rolls':1,'entries':[{'type':'minecraft:item','name':NS+key}],
                                                'conditions':[{'condition':'minecraft:survives_explosion'}]}]}
    put(FORGE,'loot_tables/blocks/'+key,drop)
    put(NEO,'loot_table/blocks/'+key,drop)


def assets():
    for i,(body, spec) in enumerate(bodies.items()):
        key = body+'_sinter'
        stone(key, spec[8], spec[9], i)
        material(key,spec[6],spec[7],{'parent':'minecraft:block/cube_all','textures':{'all':NS+'block/'+key}})
    for i,(key,(body,zh,en,glow)) in enumerate(vents.items()):
        stone(key,bodies[body][8],glow,i,True)
        rock = NS+'block/'+body+'_sinter'
        elements = [element(0,0,0,16,12,16,'throat'), element(1,12,1,15,13,15,'throat')]
        # Offset octagonal rim, deliberately broken on one side.
        for k,(x,z,w,d) in enumerate(((4,0,8,3),(12,2,3,3),(13,5,3,6),(11,11,4,3),
                                      (4,13,8,3),(1,11,3,3),(0,4,3,7),(2,1,3,3))):
            elements.append(element(x,13,z,x+w,14+(k+i)%3,z+d,'rock'))
        material(key,zh,en,{'textures':{'particle':rock,'rock':rock,'throat':NS+'block/'+key},'elements':elements})
    image = Image.new('RGBA',(32,32))
    d = ImageDraw.Draw(image)
    d.polygon([(3,9),(9,3),(22,3),(28,9),(28,21),(21,28),(9,28),(3,22)],'#18242f')
    d.rounded_rectangle((5,5,26,25),4,'#70818c','#dedac9',2)
    d.rounded_rectangle((7,7,24,23),3,'#263844','#30495b')
    for x in range(10,24,4):
        for y in range(10,22,4):
            d.polygon([(x-2,y),(x,y-2),(x+2,y),(x,y+2)],'#446878','#699ea7')
    d.line([(9,16),(13,16),(15,12),(17,19),(19,16),(23,16)],'#b4fff6',2)
    for x in [9,14,19]:
        d.rectangle((x,25,x+2,27),'#d29c54')
    save(image,'item/field_screen')
    put(ASSETS,'models/item/field_screen',{'parent':'minecraft:item/generated','textures':{'layer0':NS+'item/field_screen'}})
    add('item.immersiveastra.field_screen','野外复合防护屏','Field Exposure Screen')
    for directory,plural in [(FORGE,'s'),(NEO,'')]:
        ids = [NS+body+'_sinter' for body in bodies]
        put(directory,'tags/block'+plural+'/weather_minerals',{'replace':False,'values':ids})
        put(directory,'tags/item'+plural+'/weather_minerals',{'replace':False,'values':ids})
        path = 'tags/block'+plural+'/mineable/pickaxe'
        tags = get(directory.parent/'minecraft',path)
        for entry in ['#'+NS+'weather_minerals'] + [NS+k for k in vents]:
            if entry not in tags['values']:
                tags['values'].append(entry)
        put(directory.parent/'minecraft',path,tags)
        result = 'item' if plural else 'id'
        recipe = {'type':'minecraft:crafting_shaped','category':'equipment','pattern':['PMP','RGR','PMP'],
                  'key':{'P':{'item':'gtceu:aluminium_plate'},'M':{'tag':NS+'weather_minerals'},
                         'R':{'item':'gtceu:rubber_plate'},'G':{'item':NS+'ground_optical_glass'}},
                  'result':{result:NS+'field_screen','count':1}}
        put(directory,'recipe'+plural+'/field_screen',recipe)


def translations():
    events = {
        'overworld': ('地磁极光','Geomagnetic aurora','夜间仰望北天','Look up at night'),
        'luna': ('月尘扬起','Lunar ejecta','离开采掘面或寻找掩体','Move away from excavation or take cover'),
        'mercury': ('太阳风粒子增强','Solar particle influx','进入深层岩体','Take shelter under eight blocks of rock'),
        'venus': ('硫雾与热气逸出','Sulfur haze and thermal gas','避开地下热泉，寻找封闭舱室','Avoid vents and enter a sealed habitat'),
        'mars': ('区域沙尘暴','Regional dust storm','进入峡谷或有顶工棚，检查光伏余量','Shelter in a canyon or shed and check solar reserves'),
        'ceres': ('卤冰蒸气喷发','Brine vapour release','撤离断层，寻找顶盖','Leave the fault and find cover'),
        'jupiter_orbit': ('木星辐射带','Jovian radiation belt','返回中央平台或离开辐射高度','Return to the central deck or leave the belt altitude'),
        'io': ('火山抛射与硫灰','Volcanic fallout','远离喷口，躲进岩棚','Move away from vents and under rock'),
        'europa': ('冰壳震波','Icequake','潜行稳住脚步，撤离裂带','Crouch to brace and leave the fractures'),
        'ganymede': ('磁暴极光','Auroral disturbance','离开极光带或进入密封舱','Leave the auroral belt or enter a sealed habitat'),
        'saturn_rings': ('环面冰屑流','Ring ice stream','改变高度，离开环面','Change altitude to clear the ring plane'),
        'enceladus': ('冰晶羽流','Cryovolcanic plume','离开喷裂谷，进入掩体','Move away from fissures and take cover'),
        'titan': ('甲烷阵雨与间歇泉','Methane showers and jets','远离泉口，前往有顶平台','Leave the geyser and move under a roof'),
        'pluto': ('氮霜沉积','Nitrogen frost','前往冻脊或封闭舱','Head to ridges or a sealed shelter'),
        'proxima_centauri_b': ('比邻星耀斑','Proxima flare','进入地下十二格或密封舱','Descend twelve blocks or enter a sealed habitat'),
        'barnarda_c': ('墨潮','Ink tide','撤出渗流湿地，登上干燥高地','Leave wet seeps for dry high ground'),
    }
    for key,(zh,en,tip,help_text) in events.items():
        add('ia.weather.'+key,zh,en)
        add('ia.weather.'+key+'.tip',tip,help_text)
    add('ia.weather.rich','喷出物富集，采样翻倍','Vent fallout yields two samples')
    add('ia.weather.disturbed','仪器受扰，只回收基础样本','Interference limits recovery to one sample')
    add('ia.weather.warning','%1$s  /  预计 %2$s 秒后抵达  ·  %3$s','%1$s  /  ETA %2$s s  ·  %3$s')
    add('ia.weather.quiet','%1$s  /  当前平静  ·  %2$s','%1$s  /  Quiet  ·  %2$s')
    add('ia.weather.live','%1$s  /  当地强度 %2$s  ·  剩余 %3$s 秒  ·  %4$s','%1$s  /  Local severity %2$s  ·  %3$s s left  ·  %4$s')
    add('ia.weather.demo','演示  /  %1$s  ·  强度 %2$s  ·  剩余 %3$s 秒  ·  %4$s','Preview  /  %1$s  ·  Severity %2$s  ·  %3$s s left  ·  %4$s')
    add('ia.weather.none','此处无行星预报。空间站使用 /ia station risk，主带飞船使用 /ia vessel hull。',
        'No planetary forecast here. Use /ia station risk on stations or /ia vessel hull in the belt.')
    add('ia.weather.preview','已开启本地特效演示。','Local visual preview enabled.')
    add('ia.weather.resume','已结束本地特效演示。','Local visual preview ended.')
    for lang,strings in LANG.items():
        put(SHARED/'assets/ia_weather/lang',lang,strings)


if __name__ == '__main__':
    regions()
    assets()
    translations()
