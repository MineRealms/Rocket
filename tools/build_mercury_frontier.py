"""Generate Mercury's two rigid sites, content data and authored 32px pixel sprites."""
import gzip
import json
from pathlib import Path

from build_civilization_structures import encode

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / 'forge-1.20.1-47.4.29-mdk/src/main/resources'
DATA = RES / 'data/immersiveastra'
ART = RES / 'assets/immersiveastra'
MERGE = ROOT / '.local-cache/p0/mercury'
NS = 'immersiveastra:'
prefix = 'mercury_'
blocks = {
    'sintered_basalt': ('水星烧结玄武岩', 'Mercurian Sinter'),
    'pitch_bricks': ('水星沥黑岩砖', 'Pitchstone Bricks'),
    'cermet_plate': ('水星金陶镶板', 'Cermet Panel'),
    'radiator': ('水星散热栅', 'Radiator Grille'),
    'heat_bus': ('水星导热排', 'Heat Bus'),
    'arc_lamp': ('水星弧光灯', 'Arc Lantern'),
    'sun_dial': ('巡日机盘', 'Heliostat Disc'),
    'iridescent_tile': ('水星虹彩釉砖', 'Iridescent Tile'),
    'cooling_fin': ('水星散热片', 'Cooling Fin'),
    'ore_sorter': ('水星热差分选机', 'Thermal Ore Sorter'),
}
items = {
    'ceramic_ferrule': ('隔热陶瓷套环', 'Ceramic Ferrule'),
    'prism_grit': ('虹晶砂', 'Prismatic Grit'),
}
mobs = {
    'solar_clerk': ('巡光书记机', 'Solar Clerk'),
    'drill_walker': ('失控掘进机', 'Rogue Drill Walker'),
    'scree_beetle': ('碎岩甲虫', 'Scree Beetle'),
    'rift_spider': ('裂隙岩蛛', 'Rift Spider')
}
messages = {
    'offer': ('巡日调度令 · 四块玄武岩、黑石或水星岩换一枚隔热陶瓷套环。带虹晶砂回来换釉砖，潜行交易则换弧光灯。',
              'Sun ledger • Four basalt, blackstone or Mercurian rocks for one ferrule. Bring grit for tiles or sneak for lanterns.'),
    'route': ('寻找带三座桁架的自动分选矿场。打开分选机两侧的散热片，再将套环装入分选机。',
              'Find the three trusses of a sorting yard. Open both fins, then fit the ferrule to its sorter.'),
    'polished': ('已收录虹晶样品。欢迎返回矿场轮值。','Spectrum logged. You may return to your shift.'),
    'runaway': ('驱动失控！避开火星四溅的落点。修复附近的分选机可复位驱动。','Drive fault! Dodge the sparks. Restore the nearby sorter to reset the walker.'),
    'recovered': ('驱动已复位。进料桶每次至少投放两块同类岩石。','Drive restored. Feed at least two matching rocks per stack.'),
    'vented': ('散热片已展开。','Cooling fin deployed.'),
    'closed': ('散热片已收拢。','Cooling fin retracted.'),
    'fins': ('分选机左右两侧各需两块导热排，末端各接一块展开的散热片。','Fit two heat buses on each side and deploy a cooling fin at each end.'),
    'barrels': ('沿箭头前后各放一只木桶，箭头所指为出料桶。','Place barrels in front and behind the arrow. It points at the output.'),
    'wrong_planet': ('缺少水星的热差环境。','Mercurian thermal gradients required.'),
    'ferrule': ('缺少隔热陶瓷套环。到巡日调度台找书记机，用四块玄武岩、黑石或水星岩交换。','Trade four basalt, blackstone or Mercurian rocks for a ceramic ferrule at a solar dispatch.'),
    'paused': ('已受红石信号锁定。','Stopped by redstone.'),
    'working': ('热差分选已启用。后桶放入玄武岩、黑石或水星岩，每五秒两块换一份虹晶砂。箭头指向出料桶。','Sorting enabled. Put basalt, blackstone or Mercurian rock in the rear barrel. Two rocks yield one grit every five seconds. The arrow points to the output.')
}


def dump(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, ensure_ascii=False, indent=2) + '\n', encoding='utf8')


def tag(path, values):
    dump(path, {'replace': False, 'values': values})


def assets():
    for i, lang in enumerate(('zh_cn', 'en_us')):
        names = {}
        for category, content in [('block', blocks), ('item', items), ('entity', mobs)]:
            for key, values in content.items():
                names[category+'.immersiveastra.'+prefix+key] = values[i]
                if category == 'entity':
                    names['item.immersiveastra.'+prefix+key+'_spawn_egg'] = values[i]+('刷怪蛋', ' Spawn Egg')[i]
        names.update({'mercury.immersiveastra.'+k: v[i] for k, v in messages.items()})
        names['structure.immersiveastra.mercury_solar_dispatch'] = ('巡日调度台', 'Solar Dispatch')[i]
        names['structure.immersiveastra.mercury_sorting_yard'] = ('自动分选矿场', 'Sorting Yard')[i]
        dump(MERGE / (lang+'.json'), names)
    tag(MERGE / 'pickaxe.json', [NS+prefix+k for k in blocks])
    for key in ['ignore_oxygen', 'ignore_temperature']:
        tag(MERGE / (key+'.json'), [NS+prefix+k for k in mobs])
    tag(DATA / 'tags/worldgen/biome/mercury_deltas.json', [{'id': 'gcyr:mercury_deltas', 'required': False}])
    feed = ['minecraft:basalt', 'minecraft:blackstone', {'id':'gcyr:mercurian_rock', 'required': False}]
    tag(DATA / 'tags/blocks/mercury_feed.json', feed)
    tag(DATA / 'tags/blocks/mercury_regolith.json', ['#'+NS+'mercury_feed','minecraft:gravel'])
    for key, high in [('scree_beetle', 3), ('rift_spider', 1)]:
        dump(DATA / ('forge/biome_modifier/'+prefix+key+'.json'),
             {'type':'forge:add_spawns','biomes':'#'+NS+'mercury_deltas',
              'spawners':{'type':NS+prefix+key, 'weight':1, 'minCount':1,'maxCount':high}})
    for key in mobs:
        dump(ART / ('models/item/'+prefix+key+'_spawn_egg.json'), {'parent':'minecraft:item/template_spawn_egg'})
    for key in items:
        dump(ART / ('models/item/'+prefix+key+'.json'), {'parent':'minecraft:item/generated','textures':{'layer0':NS+'item/'+prefix+key}})
    for key in blocks:
        name = prefix+key
        path = NS+'block/'+name
        variants = {}
        if key in ('ore_sorter','cooling_fin'):
            for lit in ('false','true'):
                suffix = '_on' if lit == 'true' else ''
                for turn, facing in enumerate(('north','east','south','west')):
                    variants[f'facing={facing},lit={lit}'] = {'model':path+suffix, 'y':90*turn}
                dump(ART / ('models/block/'+name+suffix+'.json'), {
                    'parent':'minecraft:block/cube_bottom_top',
                    'textures':{'bottom':NS+'block/mercury_cermet_plate','top':path+suffix+'_top','side':path+suffix}})
        else:
            variants[''] = {'model': path}
            dump(ART / ('models/block/'+name+'.json'), {'parent':'minecraft:block/cube_all','textures':{'all':path}})
        dump(ART / ('blockstates/'+name+'.json'), {'variants':variants})
        dump(ART / ('models/item/'+name+'.json'), {'parent':path})
        dump(DATA / ('loot_tables/blocks/'+name+'.json'), {'type':'minecraft:block','pools':[
            {'rolls':1,'entries':[{'type':'minecraft:item','name':NS+name}],'conditions':[{'condition':'minecraft:survives_explosion'}]}]})
    for output in ('sintered_basalt', 'pitch_bricks', 'cermet_plate', 'radiator','heat_bus','sun_dial'):
        dump(DATA / ('recipes/'+prefix+output+'.json'), {
            'type':'minecraft:stonecutting', 'ingredient':{'item':NS+'mercury_iridescent_tile'}, 'result':NS+prefix+output, 'count':1})


def site(mine):
    name = 'mercury_sorting_yard' if mine else 'mercury_solar_dispatch'
    ref = NS+name
    dump(DATA / ('worldgen/structure/'+name+'.json'), {
        'type':'minecraft:jigsaw','biomes':'#'+NS+'mercury_deltas','step':'surface_structures',
        'spawn_overrides':{}, 'terrain_adaptation':'beard_thin','start_pool':ref,'size':1,
        'start_height':{'absolute':-2}, 'project_start_to_heightmap':'WORLD_SURFACE_WG',
        'max_distance_from_center':40,'use_expansion_hack':False})
    dump(DATA / ('worldgen/structure_set/'+name+'.json'), {
        'structures':[{'structure':ref,'weight':1}], 'placement':{'type':'minecraft:random_spread',
        'spacing':23 if mine else 19, 'separation':10, 'salt':9160722 if mine else 9160723}})
    dump(DATA / ('worldgen/template_pool/'+name+'.json'), {
        'name':ref,'fallback':'minecraft:empty','elements':[{'weight':1,'element':{
        'element_type':'minecraft:single_pool_element','location':ref,'processors':'minecraft:empty','projection':'rigid'}}]})

    palette, grid, actors = [], {}, []
    w,d = (25,21) if mine else (17,17)
    cx,cz = w//2,d//2

    def put(x,y,z,key,**props):
        assert 0 <= x < w and 0 <= z < d and 0 <= y <= 16
        block = {'Name': (8, 'minecraft:'+key if key in ('air','barrel') else NS+prefix+key)}
        if props: block['Properties'] = (10,{k:(8,v) for k,v in props.items()})
        if block not in palette: palette.append(block)
        grid[x,y,z] = palette.index(block)

    def mob(x,z,key):
        actors.append({'pos':(9,(6,[x+.5,2.,z+.5])),'blockPos':(9,(3,[x,2,z])),
                       'nbt':(10,{'id':(8,NS+prefix+key),'PersistenceRequired':(1,1)})})

    wall,frame,gridplate,light,wire = 'pitch_bricks','cermet_plate','radiator','arc_lamp','heat_bus'
    for x in range(w):
        for z in range(d):
            edge = min(x,w-1-x,z,d-1-z)
            if min(x,w-1-x)+min(z,d-1-z) < 3: continue
            put(x,0,z,'sintered_basalt')
            floor = wall if edge == 0 else frame if edge == 1 else 'sintered_basalt'
            if abs(x-cx)==2 or abs(z-cz)==2: floor = gridplate
            if (x==cx and z%4==1) or (edge==1 and (x+z)%5==0): floor = light
            put(x,1,z,floor)
            for y in range(2,9): put(x,y,z,'air')
            if edge == 0 and abs(x-cx)>2 and abs(z-cz)>2: put(x,2,z,wall)
    if mine:
        # Three outlined trusses over an east/west line of core racks.
        for idx,x in enumerate((4,12,20)):
            high = 12 if idx==1 else 9
            for z in (4,16):
                side = 1 if z==4 else -1
                for y in range(2,high):
                    put(x,y,z,wire if y%3==0 else frame)
                    if y<5: put(x+1,y,z,wall)
                    if y>=high-3: put(x,y,z+side*(y-high+4),gridplate)
                put(x,high+1,z,light)
            for z in range(4,17):
                put(x,high,z,wire if z in (7,13) else frame)
            if idx!=1:
                for y in range(4,high): put(x,y,10,gridplate)
                for dx in (-1,0,1):
                    for z in range(9,12): put(x+dx,2,z,wire if dx==0 else frame)
                put(x,3,10,'sun_dial')
                put(x,5,9,light)
            else:
                for z in (9,10,11): put(x,high-1,z,light)
        for z in (5,15):
            for x in range(6,19):
                if abs(x-cx)>2: put(x,2,z,gridplate if x%2 else frame)
        for x in range(9,16):
            if x==cx: put(x,2,10,'ore_sorter',facing='north',lit='false')
            elif abs(x-cx)==3: put(x,2,10,'cooling_fin',facing='north',lit='false')
            else: put(x,2,10,wire)
        for z in (9,11): put(12,2,z,'barrel',facing='up',open='false')
        mob(12,6,'drill_walker')
        mob(17,13,'rift_spider')
    else:
        # An elevated annulus of segmented collectors encloses a shaded counting hall.
        for x in range(2,15):
            for z in range(2,15):
                r2 = (x-cx)**2 + (z-cz)**2
                if 22 <= r2 <= 41:
                    put(x,7,z,frame if r2<32 else wire)
                    if r2>=36 and (x+z)%2==0: put(x,8,z,gridplate)
                if 12<=r2<=18: put(x,1,z,wire)
        for x in (4,12):
            for z in (4,12):
                for y in range(2,7):
                    put(x,y,z,light if y==5 else frame if y%2 else wall)
        for y in range(2,14): put(cx,y,cz,frame if y%2 else wire)
        for a,b in ((0,1),(0,-1),(1,0),(-1,0)):
            for i in range(1,6):
                put(cx+a*i,7,cz+b*i,light if i==4 else gridplate)
            put(cx+a,12,cz+b,'sun_dial')
            put(cx+a,2,cz+b,'sun_dial')
        put(cx,14,cz,light)
        for x in (3,13):
            for z in range(6,11):
                put(x,2,z,frame)
                put(x,3,z,gridplate if z%2 else 'sun_dial')
        mob(8,5,'solar_clerk')
        mob(8,11,'solar_clerk')

    dump(MERGE / (name+'.json'), [[x,y,z,palette[index]['Name'][1]] for (x,y,z),index in grid.items() if palette[index]['Name'][1] != 'minecraft:air'])
    records = [{'pos':(9,(3,list(coords))), 'state':(3,state)} for coords,state in grid.items()]
    for a in actors:
        x,y,z = a['blockPos'][1][1]
        assert all(palette[grid[x,y+i,z]]['Name'][1]=='minecraft:air' for i in (0,1))
    root = {'DataVersion':(3,3465), 'size':(9,(3,[w,max(y for x,y,z in grid)+1,d])),
            'palette':(9,(10,palette)), 'blocks':(9,(10,records)), 'entities':(9,(10,actors))}
    (DATA / ('structures/'+name+'.nbt')).write_bytes(gzip.compress(bytes([10,0,0])+encode(10,root),mtime=0))


if __name__ == '__main__':
    assets()
    site(True)
    site(False)
