"""Regenerate the planetary mining datapack entries and GT controller model resources."""

import json
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1] / 'forge-1.20.1-47.4.29-mdk/src/main/resources'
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


if __name__ == '__main__':
    for planet, (tier, rock, biomes, solids, fluids, ores) in PLANETS.items():
        virtual(tier, planet, [f'gcyr:{planet}', f'gcyr:{planet}_orbit'], solids, fluids)
        physical(planet, rock, biomes, ores)
    virtual('iv', 'earth_orbit', ['gcyr:overworld_orbit', 'immersiveastra:space'],
            [('ilmenite', 'magnetite'), ('nickel', 'platinum')], ['gtceu:hydrogen', 'gtceu:helium_3'])
    models()
