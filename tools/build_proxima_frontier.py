"""Regenerate the Proxima b structures, vanilla block models and biome hooks."""
import gzip
import json
from pathlib import Path

from build_civilization_structures import encode

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / 'forge-1.20.1-47.4.29-mdk/src/main/resources'
DATA = RES / 'data/immersiveastra'
ASSETS = RES / 'assets/immersiveastra'
STAGE = ROOT / '.local-cache/p0/proxima'
PREFIX = 'immersiveastra:proxima_'
PLANET = 'gcyr:proxima_centauri_b_'
BLOCK = 'immersiveastra:block/proxima_'


def save(base, path, obj):
    path = base / (path + '.json')
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2, ensure_ascii=False) + '\n', 'utf8')


def data(path, obj):
    save(DATA, path, obj)


def model(path, obj):
    save(ASSETS, path, obj)


def optional(ids):
    return dict(replace=False, values=[dict(id=s, required=False) for s in ids])


names = {
    'block': {
        'veilwood': ('垂帷木原木', 'Veilwood Log'),
        'veilwood_planks': ('垂帷木板', 'Veilwood Planks'),
        'veil_fronds': ('垂帷树冠', 'Veilwood Fronds'),
        'gloam_tile': ('暝岩饰砖', 'Gloam Tile'),
        'pollen_lantern': ('花粉织灯', 'Woven Pollen Lantern'),
        'reed_lattice': ('织芦屏', 'Reed Lattice'),
        'dusk_briar': ('暮光莓丛', 'Dusk Briar'),
        'frost_colony': ('霜灯菌床', 'Frostcap Colony'),
    },
    'item': {
        'dusk_berry': ('暮光莓', 'Dusk Berry'),
        'frost_cap': ('霜灯菌', 'Frostcap'),
        'seed_knot': ('种契结', 'Seed Knot'),
        'night_loaf': ('长夜菌饼', 'Night Loaf'),
    },
    'entity': {
        'night_guide': ('守夜引路人', 'Night Guide'),
        'grove_tender': ('林帷育种师', 'Grove Tender'),
        'veil_deer': ('夜帷鹿', 'Veil Deer'),
        'suncrest': ('日冠蜥', 'Suncrest Lizard'),
    },
    'structure': {
        'seed_court': ('林帷种庭', 'Veilwood Seed Court'),
        'night_lodge': ('永夜灯驿', 'Night Beacon Lodge'),
    },
}
for index, language in enumerate(['zh_cn', 'en_us']):
    save(STAGE, language, {f'{category}.immersiveastra.proxima_{key}': value[index]
                           for category, rows in names.items() for key, value in rows.items()})
save(STAGE, 'pickaxe', dict(values=[PREFIX + 'gloam_tile']))
save(STAGE, 'axe', dict(values=[PREFIX + n for n in ('veilwood','veilwood_planks','pollen_lantern','reed_lattice')]))
save(STAGE, 'hoe', dict(values=[PREFIX + 'veil_fronds']))
data('tags/blocks/proxima_soil', optional(['gcyr:' + n for n in ('proximian_turf', 'grassy_proximian_turf',
     'proximian_stone', 'proximian_regolith', 'hardened_proximian_turf')]))
for key, suffixes in {'grove_surface':['middle', 'light_side', 'dark_side'], 'caves':['underground'],
                      'suncrest':['middle', 'light_side'], 'veil_deer':['middle', 'dark_side']}.items():
    data('tags/worldgen/biome/proxima_'+key, optional([PLANET+s for s in suffixes]))
for animal, size in [('veil_deer', 2), ('suncrest', 1)]:
    data('forge/biome_modifier/proxima_'+animal, dict(type='forge:add_spawns', biomes='#'+PREFIX+animal,
         spawners=dict(type=PREFIX+animal, weight=1, minCount=size, maxCount=size)))
data('worldgen/configured_feature/proxima_veil_grove', dict(type=PREFIX+'veil_grove', config={}))
for kind in ['grove_surface', 'caves']:
    cave = kind == 'caves'
    height = dict(type='minecraft:height_range', height=dict(type='minecraft:uniform',
                  min_inclusive=dict(absolute=-30), max_inclusive=dict(absolute=80))) if cave else dict(
                  type='minecraft:heightmap', heightmap='WORLD_SURFACE_WG')
    data('worldgen/placed_feature/proxima_'+kind, dict(feature=PREFIX+'veil_grove', placement=[
        dict(type='minecraft:count', count=10 if cave else 5), dict(type='minecraft:in_square'),
        height, dict(type='minecraft:biome')]))
    data('forge/biome_modifier/proxima_'+kind, dict(type='forge:add_features', biomes='#'+PREFIX+kind,
        features=[PREFIX+kind], step='vegetal_decoration'))

for b in names['block']:
    plant = b in ('dusk_briar','frost_colony')
    path = 'proxima_' + b
    out = {'dusk_briar':'dusk_berry', 'frost_colony':'frost_cap'}.get(b, b)
    pools = [dict(rolls=1, entries=[dict(type='minecraft:item', name=PREFIX+out)],
                  conditions=[dict(condition='minecraft:survives_explosion')])]
    if plant:
        pools.append(dict(rolls=1, entries=[dict(type='minecraft:item', name=PREFIX+out)], conditions=[
            dict(condition='minecraft:block_state_property', block=PREFIX+b, properties=dict(age='2')),
            dict(condition='minecraft:survives_explosion')]))
    data('loot_tables/blocks/'+path, dict(type='minecraft:block', pools=pools))
    variants = {'':dict(model=BLOCK+b)}
    if plant:
        variants = {}
        for age in range(3):
            name = b+'_'+str(age)
            variants['age='+str(age)] = dict(model=BLOCK+name)
            model('models/block/proxima_'+name, dict(parent='minecraft:block/cross', render_type='minecraft:cutout',
                  textures=dict(cross=BLOCK+name)))
    else:
        if b == 'veilwood':
            variants = {'axis=y':dict(model=BLOCK+b),'axis=x':dict(model=BLOCK+b, x=90, y=90),
                        'axis=z':dict(model=BLOCK+b, x=90)}
            config = dict(parent='minecraft:block/cube_column', textures=dict(side=BLOCK+b,end=BLOCK+b+'_top'))
        else:
            config = dict(parent='minecraft:block/cube_all', textures=dict(all=BLOCK+b))
            if b == 'veil_fronds':
                config['render_type'] = 'minecraft:cutout_mipped'
        model('models/block/'+path, config)
        model('models/item/'+path, dict(parent=BLOCK+b))
    model('blockstates/'+path, dict(variants=variants))
for i in names['item']:
    model('models/item/proxima_'+i, dict(parent='minecraft:item/generated',
          textures=dict(layer0='immersiveastra:item/proxima_'+i)))
for out, amount, sources in [('veilwood_planks',4,['veilwood']), ('reed_lattice',2,['veilwood_planks','veil_fronds']),
                             ('pollen_lantern',1,['reed_lattice','dusk_berry','frost_cap'])]:
    data('recipes/proxima_'+out, dict(type='minecraft:crafting_shapeless', category='building',
         ingredients=[dict(item=PREFIX+s) for s in sources], result=dict(item=PREFIX+out,count=amount)))

def village(night):
    name = 'night_lodge' if night else 'seed_court'
    ident = PREFIX + name
    path = 'proxima_'+name
    data('tags/worldgen/biome/has_structure/'+path, optional([PLANET+('dark_side' if night else 'middle')]))
    data('worldgen/structure/'+path, dict(type='minecraft:jigsaw', biomes='#immersiveastra:has_structure/'+path,
         step='surface_structures', spawn_overrides={}, terrain_adaptation='beard_box', start_pool=ident, size=1,
         start_height=dict(absolute=-2), project_start_to_heightmap='WORLD_SURFACE_WG',
         max_distance_from_center=48, use_expansion_hack=False))
    data('worldgen/structure_set/'+path, dict(structures=[dict(structure=ident,weight=1)],
         placement=dict(type='minecraft:random_spread',spacing=25 if night else 23,separation=10,salt=8845407+night)))
    data('worldgen/template_pool/'+path, dict(name=ident,fallback='minecraft:empty',
         elements=[dict(weight=1,element=dict(element_type='minecraft:single_pool_element',location=ident,
         processors='minecraft:empty',projection='rigid'))]))
    palette, blocks, entities = [], {}, []
    def put(x,y,z,b,**props):
        entry = {'Name':(8, PREFIX+b if ':' not in b else b)}
        if props:
            entry['Properties'] = (10,{k:(8,str(v)) for k,v in props.items()})
        if entry not in palette:
            palette.append(entry)
        blocks[x,y,z] = palette.index(entry)
    def actor(x,z,id):
        entities.append({'pos':(9,(6,[x+.5,3.,z+.5])), 'blockPos':(9,(3,[x,3,z])),
                        'nbt':(10,{'id':(8,PREFIX+id),'PersistenceRequired':(1,1)})})
    # Shallow chamfered terraces. The rear wings open onto the central aisle.
    for x in range(23):
        for z in range(19):
            if abs(x-11)+abs(z-9)>17: continue
            for y in range(3):
                put(x,y,z,'gloam_tile' if y<2 or x in (9,13) or z in (5,14) else 'veilwood_planks')
            for y in range(3,11):
                put(x,y,z,'minecraft:air')
            if (x in (0,22) or z in (0,18)) and abs(x-11)>2:
                put(x,3,z,'reed_lattice')
    # Side nurseries and pattern-woven partition screens.
    for c in (5,17):
        for z in range(4,15):
            for x in range(c-3,c+4):
                if (x in (c-3,c+3) and z in (4,14)):
                    for y in range(3,9):
                        put(x,y,z,'pollen_lantern' if y==6 else 'veilwood',**({} if y==6 else dict(axis='y')))
                elif z==14 or x in (2,20):
                    for y in range(3,7):
                        put(x,y,z,'reed_lattice' if y in (4,5) else 'gloam_tile')
                if abs(x-c)==2 and z in range(6,13):
                    put(x,2,z,'minecraft:dirt')
                    put(x,3,z,'frost_colony' if night else 'dusk_briar',age=2)
        for z in range(3,16):
            for x in range(c-4,c+5):
                edge = abs(x-c)
                y=10-edge//2
                b='veilwood' if edge in (0,4) else ('gloam_tile' if night else 'veil_fronds')
                put(x,y,z,b,**(dict(axis='z') if b=='veilwood' else {}))
        for z in (6,12):
            put(c,9,z,'pollen_lantern')
            put(c,8,z,'reed_lattice')
        put(c,3,12,'veilwood_planks')
        put(c,4,12,'pollen_lantern')
    if night:
        # Asymmetric beacon spires, visible over the dark ridges.
        for x,h in [(9,12),(13,15)]:
            for y in range(3,h+1): put(x,y,15,'gloam_tile' if y%3 else 'pollen_lantern')
            for dx,dz in [(-1,0),(1,0),(0,-1),(0,1)]:
                put(x+dx,h-1,15+dz,'pollen_lantern')
        for x in range(9,14):
            put(x,8,15,'reed_lattice')
        actor(11,10,'night_guide')
        actor(5,8,'veil_deer')
    else:
        # An old veilwood tree at the head of the seed market.
        for y in range(3,12): put(11,y,13,'veilwood',axis='y')
        for y,r in ((10,4),(11,5),(12,3),(13,2)):
            for dx in range(-r,r+1):
                for dz in range(-r,r+1):
                    if dx*dx+dz*dz<=r*r and (dx or dz or y>=12):
                        put(11+dx,y,13+dz,'veil_fronds')
        for dx,dz in ((0,3),(0,-3),(2,-2),(-2,-2)):
            put(11+dx,9,13+dz,'pollen_lantern')
        actor(5,8,'grove_tender')
        actor(17,8,'grove_tender')
    for x in (8,14):
        for y in range(3,6): put(x,y,1,'veilwood',axis='y')
        put(x,6,1,'pollen_lantern')
    for x in range(8,15): put(x,7,1,'reed_lattice')
    records = [{'pos':(9,(3,list(pos))), 'state':(3,k)} for pos,k in blocks.items()]
    root = {'DataVersion':(3,3465),'size':(9,(3,[23,16,19])),'palette':(9,(10,palette)),
            'blocks':(9,(10,records)), 'entities':(9,(10,entities))}
    (DATA/'structures'/(path+'.nbt')).write_bytes(gzip.compress(bytes([10,0,0])+encode(10,root),mtime=0))


village(False)
village(True)
