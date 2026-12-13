"""Regenerate the planetary mining datapack entries and GT controller model resources."""

import json
from pathlib import Path


REPO = Path(__file__).resolve().parents[1]
ROOT = REPO / 'forge/src/main/resources'
DATA = ROOT / 'data/immersiveastra'
ASSETS = ROOT / 'assets/immersiveastra'

# Biome and rock IDs match the GCyR snapshot pinned in libs/bundle.json.
PLANETS = {
    'luna': ('ev', 'lunar_stone', ['lunar_mare', 'lunar_plains'],
             [('ilmenite', 'bauxite'), ('cassiterite', 'magnetite')], ['gtceu:helium_3', 'minecraft:water'],
             ['gtceu:ilmenite_ore', 'gtceu:cassiterite_ore']),
    'mars': ('iv', 'martian_rock', ['martian_wastelands', 'martian_canyon_creek', 'martian_polar_caps'],
             [('hematite', 'pyrolusite'), ('nickel', 'cobaltite')], ['gtceu:methane', 'minecraft:water'],
             ['gtceu:hematite_ore', 'gtceu:pyrolusite_ore']),
    'mercury': ('luv', 'mercurian_rock', ['mercury_deltas'],
                [('cinnabar', 'pyrite'), ('scheelite', 'tungstate')], ['gtceu:mercury', 'gtceu:helium'],
                ['gtceu:cinnabar_ore', 'gtceu:scheelite_ore']),
    'venus': ('luv', 'venusian_rock', ['venus_eroded_plains', 'venus_barren_plains'],
              [('sulfur', 'sphalerite'), ('pyrite', 'tetrahedrite')], ['gtceu:sulfuric_acid', 'gtceu:sulfur_dioxide'],
              ['gtceu:sulfur_ore', 'gtceu:sphalerite_ore']),
    'proxima_centauri_b': ('zpm', 'proximian_stone',
                          ['proxima_centauri_b_middle', 'proxima_centauri_b_dark_side',
                           'proxima_centauri_b_light_side', 'proxima_centauri_b_underground'],
                          [('naquadah', 'pitchblende'), ('platinum', 'cooperite')], ['gtceu:helium', 'gtceu:argon'],
                          ['gtceu:naquadah_ore', 'gtceu:cooperite_ore']),
}
CASINGS = {'ev': 'stable_titanium', 'iv': 'robust_tungstensteel', 'luv': 'sturdy_hsse', 'zpm': 'palladium_substation'}

# Solid entries are (materials, weight, yield, depletion cost). Each batch yields one raw ore
# type, selected by the weights in materials. Fluid entries give minimum and maximum mB before
# the rig multiplier, plus the cost charged against the shared GT reservoir.
EXPEDITION_VEINS = {
    'asteroid_belt': ('iv',
        [(('nickel', 'magnetite'), 65, 2, 1000), (('olivine', 'pentlandite'), 35, 2, 1000)],
        [('minecraft:water', 100, 75, 120, 1000)]),
    'ceres': ('luv',
        [(('rock_salt', 'salt'), 70, 3, 900), (('barite', 'magnesite'), 30, 2, 1200)],
        [('minecraft:water', 100, 170, 250, 850)]),
    'jupiter_orbit': ('zpm', [],
        [('gtceu:hydrogen', 55, 280, 420, 700), ('gtceu:helium', 25, 180, 260, 850),
         ('gtceu:krypton', 20, 85, 125, 1200)]),
    'io': ('zpm',
        [(('sulfur', 'pyrite'), 75, 3, 850), (('chalcocite', 'galena'), 25, 2, 1200)],
        [('gtceu:sulfur_dioxide', 85, 180, 285, 850), ('gtceu:sulfuric_acid', 15, 130, 180, 1200)]),
    'europa': ('zpm',
        [(('salt', 'rock_salt'), 70, 2, 900), (('magnesite', 'barite'), 30, 2, 1100)],
        [('minecraft:water', 100, 320, 460, 750)]),
    'ganymede': ('zpm',
        [(('magnetite', 'nickel'), 65, 3, 850), (('chromite', 'pentlandite'), 35, 2, 1100)],
        [('gtceu:argon', 35, 100, 160, 1100), ('minecraft:water', 65, 150, 220, 1000)]),
    'saturn_rings': ('uv',
        [(('magnetite', 'olivine'), 100, 1, 1200)],
        [('minecraft:water', 100, 220, 310, 1000)]),
    'enceladus': ('uv',
        [(('salt', 'rock_salt'), 75, 2, 1000), (('sodalite', 'barite'), 25, 1, 1400)],
        [('minecraft:water', 70, 330, 480, 800), ('gtceu:ammonia', 30, 105, 170, 1100)]),
    'titan': ('uv',
        [(('coal', 'graphite'), 75, 2, 950), (('magnesite', 'sodalite'), 25, 1, 1300)],
        [('gtceu:methane', 60, 310, 440, 900), ('gtceu:ethane', 40, 215, 330, 1000)]),
    'pluto': ('uv',
        [(('quartzite', 'olivine'), 65, 2, 1000), (('chromite', 'graphite'), 35, 1, 1400)],
        [('gtceu:nitrogen', 75, 190, 300, 950), ('gtceu:methane', 25, 85, 160, 1250)]),
    'barnarda_c': ('uv',
        [(('barite', 'quartzite'), 70, 1, 1300), (('galena', 'sodalite'), 30, 1, 1500)],
        [('immersiveastra:barnard_c_unknown_liquid', 70, 55, 90, 1350),
         ('gtceu:argon', 30, 110, 150, 1100)]),
}

# Existing GT ores in IA host rock. The low count leaves virtual deposits as the bulk source.
EXPEDITION_ORES = {
    'ceres': ('rock_salt', 'barite'),
    'io': ('sulfur', 'chalcocite'),
    'europa': ('salt', 'magnesite'),
    'ganymede': ('magnetite', 'chromite'),
    'enceladus': ('salt', 'sodalite'),
    'titan': ('coal', 'magnesite'),
    'pluto': ('quartzite', 'chromite'),
    'barnarda_c': ('barite', 'galena'),
}



def put(base, file, value):
    path = base / (file + '.json')
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2) + '\n', encoding='utf8')


def virtual(tier, name, dimensions, solids, fluids):
    for index, materials in enumerate(solids):
        put(DATA, f'gtceu/bedrock_ore_veins/mining/{tier}/{name}_{materials[0]}', {
            'dimension_filter': dimensions, 'weight': 70 if index == 0 else 30,
            'size': 1, 'yield': 3 if index == 0 else 2, 'depletion_amount': 800,
            'depletion_chance': 100, 'depleted_yield': 0,
            'materials': [{'material': 'gtceu:' + material, 'weight': weight}
                          for material, weight in zip(materials, (75, 25), strict=True)],
        })
    for index, fluid in enumerate(fluids):
        put(DATA, f'gtceu/fluid_veins/mining/{tier}/{name}_{fluid.split(":")[1]}', {
            'dimension_filter': dimensions, 'weight': 70 if index == 0 else 30,
            'fluid': fluid, 'yield': {'min': 150 if index == 0 else 240, 'max': 230 if index == 0 else 330},
            'depletion_amount': 800, 'depletion_chance': 100, 'depleted_yield': 0,
        })


def physical(name, rock, biomes, ores):
    conditions = [{'type': 'forge:mod_loaded', 'modid': mod} for mod in ('gcyr', 'gtceu')]
    put(DATA, f'tags/blocks/planet_rock/{name}', {'values': [{'id': f'gcyr:{rock}', 'required': False}]})
    put(DATA, f'tags/worldgen/biome/planet_mining/{name}', {
        'values': [{'id': f'gcyr:{biome}', 'required': False} for biome in biomes],
    })
    features = []
    for index, ore in enumerate(ores):
        feature = f'planet_mining/{name}_{ore.split(":")[1]}_{index + 1}'
        features.append(f'immersiveastra:{feature}')
        put(DATA, f'worldgen/configured_feature/{feature}', {'forge:conditions': conditions, 'type': 'minecraft:ore', 'config': {
            'size': 8 if index == 0 else 5, 'discard_chance_on_air_exposure': 0.45,
            'targets': [{'target': {'predicate_type': 'minecraft:tag_match', 'tag': f'immersiveastra:planet_rock/{name}'},
                         'state': {'Name': ore}}],
        }})
        put(DATA, f'worldgen/placed_feature/{feature}', {'forge:conditions': conditions, 'feature': f'immersiveastra:{feature}', 'placement': [
            {'type': 'minecraft:count', 'count': 6 if index == 0 else 3}, {'type': 'minecraft:in_square'},
            {'type': 'minecraft:height_range', 'height': {'type': 'minecraft:uniform',
             'min_inclusive': {'above_bottom': 8}, 'max_inclusive': {'above_bottom': 112 if index == 0 else 72}}},
            {'type': 'minecraft:biome'},
        ]})
    put(DATA, f'forge/biome_modifier/planet_mining/{name}', {'forge:conditions': conditions, 'type': 'forge:add_features',
        'biomes': f'#immersiveastra:planet_mining/{name}', 'features': features, 'step': 'underground_ores'})


def expeditions():
    for platform in ('forge', 'neoforge'):
        root = REPO / platform / 'src/main/resources'
        data = root / 'data/immersiveastra'
        ore_dir = 'bedrock_ore_veins' if platform == 'forge' else 'bedrock_ore'
        fluid_dir = 'fluid_veins' if platform == 'forge' else 'bedrock_fluid'
        for name, (tier, solids, fluids) in EXPEDITION_VEINS.items():
            dimension = [f'immersiveastra:{name}']
            for materials, weight, quantity, cost in solids:
                put(data, f'gtceu/{ore_dir}/mining/{tier}/{name}_{materials[0]}', {
                    'dimension_filter': dimension, 'weight': weight, 'size': 1, 'yield': quantity,
                    'depletion_amount': cost, 'depletion_chance': 100, 'depleted_yield': 0,
                    'materials': [{'material': f'gtceu:{material}', 'weight': chance}
                                  for (material, chance) in zip(materials, (75, 25), strict=True)],
                })
            for fluid, weight, minimum, maximum, cost in fluids:
                put(data, f'gtceu/{fluid_dir}/mining/{tier}/{name}_{fluid.split(":")[1]}', {
                    'dimension_filter': dimension, 'weight': weight, 'fluid': fluid,
                    'yield': {'min': minimum, 'max': maximum},
                    'depletion_amount': cost, 'depletion_chance': 100, 'depleted_yield': 0,
                })
        for name, materials in EXPEDITION_ORES.items():
            expedition_ores(data, platform, name, materials)


def expedition_ores(data, platform, name, materials):
    is_forge = platform == 'forge'
    conditions = {f'{platform}:conditions': [{'type': f'{platform}:mod_loaded', 'modid': 'gtceu'}]}
    tags = 'blocks' if is_forge else 'block'
    put(data, f'tags/{tags}/planet_rock/{name}', {'values': [
        {'id': f'immersiveastra:geo_{name}_02', 'required': False},
    ]})
    put(data, f'tags/worldgen/biome/planet_mining/{name}', {'values': [
        {'id': f'immersiveastra:{name}', 'required': False},
    ]})
    features = []
    for index, material in enumerate(materials):
        name_path = f'planet_mining/{name}_{material}_ore'
        feature = f'immersiveastra:{name_path}'
        features.append(feature)
        put(data, f'worldgen/configured_feature/{name_path}', {
            **conditions, 'type': 'minecraft:ore',
            'config': {'size': 5 if index == 0 else 3, 'discard_chance_on_air_exposure': 0.55,
                       'targets': [{'target': {'predicate_type': 'minecraft:tag_match',
                                               'tag': f'immersiveastra:planet_rock/{name}'},
                                    'state': {'Name': f'gtceu:{material}_ore'}}]},
        })
        put(data, f'worldgen/placed_feature/{name_path}', {
            **conditions, 'feature': feature,
            'placement': [
                {'type': 'minecraft:count', 'count': 3 if index == 0 else 2},
                {'type': 'minecraft:in_square'},
                {'type': 'minecraft:height_range',
                 'height': {'type': 'minecraft:uniform', 'min_inclusive': {'above_bottom': 12},
                            'max_inclusive': {'above_bottom': 112 if index == 0 else 78}}},
                {'type': 'minecraft:biome'},
            ],
        })
    put(data, f'{platform}/biome_modifier/planet_mining/{name}', {
        **conditions, 'type': f'{platform}:add_features', 'biomes': f'#immersiveastra:planet_mining/{name}',
        'features': features, 'step': 'underground_ores',
    })


def models():
    for tier, casing in CASINGS.items():
        name = f'space_miner_{tier}'
        model = f'immersiveastra:block/machine/{name}'
        put(ASSETS, f'blockstates/{name}', {'variants': {
            f'facing={direction}': {'model': model, **({'y': yaw} if yaw else {})}
            for direction, yaw in zip(('north', 'east', 'south', 'west'), (0, 90, 180, 270), strict=True)}})
        put(ASSETS, f'models/item/{name}', {'parent': model})
        casing_texture = f'gtceu:block/casings/solid/machine_casing_{casing}'
        front = 'gtceu:block/multiblock/assembly_line/overlay_front'
        put(ASSETS, f'models/block/machine/{name}', {'parent': 'minecraft:block/block', 'loader': 'gtceu:machine',
            'machine': f'immersiveastra:{name}', 'texture_overrides': {'all': casing_texture},
            'variants': {'': {'model': {'parent': 'gtceu:block/machine/template/cube_all/sided',
                                       'textures': {'all': casing_texture, 'overlay_front': front,
                                                    'overlay_front_emissive': front + '_emissive'}}}}})


def expedition_models():
    name = 'space_miner_uv'
    model = f'immersiveastra:block/machine/{name}'
    casing = 'gtceu:block/casings/solid/machine_casing_palladium_substation'
    front = 'gtceu:block/multiblock/bedrock_ore_miner/overlay_front'
    textures = {'all': casing, 'overlay_front': front, 'overlay_front_emissive': front + '_emissive'}
    base_model = {'parent': 'gtceu:block/machine/template/cube_all/sided', 'textures': textures}
    liquid = 'barnard_c_unknown_liquid'
    for platform in ('forge', 'neoforge'):
        assets = REPO / platform / 'src/main/resources/assets/immersiveastra'
        put(assets, f'blockstates/{name}', {'variants': {
            f'facing={direction}': {'model': model, **({'y': yaw} if yaw else {})}
            for direction, yaw in zip(('north', 'east', 'south', 'west'), (0, 90, 180, 270), strict=True)}})
        put(assets, f'models/item/{name}', {'parent': model})
        if platform == 'forge':
            put(assets, f'models/block/machine/{name}', {
                'parent': 'minecraft:block/block', 'loader': 'gtceu:machine',
                'machine': f'immersiveastra:{name}', 'texture_overrides': {'all': casing},
                'variants': {'': {'model': base_model}},
            })
        else:
            put(assets, f'models/block/machine/{name}', {'parent': f'immersiveastra:block/machine/base/{name}'})
            put(assets, f'models/block/machine/base/{name}', base_model)
        put(assets, f'blockstates/{liquid}', {'variants': {'': {'model': f'immersiveastra:block/{liquid}'}}})
        put(assets, f'models/block/{liquid}', {'textures': {'particle': 'minecraft:block/water_still'}})
        put(assets, f'models/item/{liquid}_bucket', {
            'parent': 'minecraft:item/generated', 'textures': {'layer0': f'immersiveastra:item/{liquid}_bucket'}
        })


if __name__ == '__main__':
    for planet, (tier, rock, biomes, solids, fluids, ores) in PLANETS.items():
        virtual(tier, planet, [f'gcyr:{planet}', f'gcyr:{planet}_orbit'], solids, fluids)
        physical(planet, rock, biomes, ores)
    virtual('iv', 'earth_orbit', ['gcyr:overworld_orbit', 'immersiveastra:space'],
            [('ilmenite', 'magnetite'), ('nickel', 'platinum')], ['gtceu:hydrogen', 'gtceu:helium_3'])
    models()
    expeditions()
    expedition_models()
