// Run with Node to regenerate both Proxima colony templates and their data.
const fs = require("node:fs");
const path = require("node:path");
const {gzipSync} = require("node:zlib");

const root = path.join(__dirname, "../forge/src/main/resources");
const data = path.join(root, "data/immersiveastra");
const assets = path.join(root, "assets/immersiveastra");
const id = name => "immersiveastra:proxima_" + name;
const rock = "minecraft:packed_mud";
const lantern = id("pollen_lantern");

function json(base, name, value) {
    const file = path.join(base, name + ".json");
    fs.mkdirSync(path.dirname(file), {recursive: true});
    fs.writeFileSync(file, JSON.stringify(value, null, 2) + "\n");
}

function extendTag(name, values) {
    const file = path.join(data, name + ".json");
    const tag = fs.existsSync(file) ? JSON.parse(fs.readFileSync(file)) : {replace: false, values: []};
    for (const value of values) {
        const key = typeof value === "string" ? value : value.id;
        if (!tag.values.some(entry => (typeof entry === "string" ? entry : entry.id) === key)) tag.values.push(value);
    }
    json(data, name, tag);
}

function binary(size, write) {
    const buffer = Buffer.alloc(size);
    write(buffer);
    return buffer;
}
function string(value) {
    const raw = Buffer.from(value);
    return Buffer.concat([binary(2, buf => buf.writeUInt16BE(raw.length)), raw]);
}
function encode(type, value) {
    switch (type) {
        case 1: return Buffer.from([value]);
        case 3: return binary(4, buf => buf.writeInt32BE(value));
        case 6: return binary(8, buf => buf.writeDoubleBE(value));
        case 8: return string(value);
        case 9: {
            const [child, entries] = value;
            return Buffer.concat([Buffer.from([child]), encode(3, entries.length), ...entries.map(entry => encode(child, entry))]);
        }
        case 10: return Buffer.concat([...Object.entries(value).flatMap(([name, [tag, entry]]) =>
            [Buffer.from([tag]), string(name), encode(tag, entry)]), Buffer.from([0])]);
        default: throw new Error("Unsupported NBT type " + type);
    }
}

class Site {
    constructor(size) {
        this.size = size;
        this.blocks = new Map();
        this.palette = [];
        this.states = new Map();
        this.entities = [];
        this.verticalOffset = 0;
    }

    block(x, y, z, block, props = {}) {
        y += this.verticalOffset;
        if ([x, y, z].some((coord, axis) => coord < 0 || coord >= this.size[axis]))
            throw new Error("Block out of bounds " + [x, y, z]);
        const name = block.includes(":") ? block : "minecraft:" + block;
        const key = JSON.stringify([name, props]);
        if (!this.states.has(key)) {
            const state = {Name: [8, name]};
            if (Object.keys(props).length) {
                state.Properties = [10, Object.fromEntries(Object.entries(props).map(([k, v]) => [k, [8, String(v)]]))];
            }
            this.states.set(key, this.palette.length);
            this.palette.push(state);
        }
        this.blocks.set([x, y, z].join(","), {pos: [9, [3, [x, y, z]]], state: [3, this.states.get(key)]});
    }

    room(x0, z0, x1, z1, floor, ceiling, shell, tiles) {
        for (let z = z0; z <= z1; z++) {
            for (let x = x0; x <= x1; x++) {
                for (let y = floor; y <= ceiling; y++) {
                    const wall = x === x0 || x === x1 || z === z0 || z === z1;
                    this.block(x, y, z, y === floor ? tiles : wall || y === ceiling ? shell : "air");
                }
            }
        }
    }

    corridor(x0, z0, x1, z1, floor, shell, tiles) {
        this.room(x0, z0, x1, z1, floor, floor + 3, shell, tiles);
        // The carved passage is exactly two wide and two high, including the doorways.
        for (let z = z0; z <= z1; z++) {
            for (let x = x0; x <= x1; x++) {
                const inside = x1 - x0 > z1 - z0 ? z > z0 && z < z1 : x > x0 && x < x1;
                if (inside) {
                    this.block(x, floor + 1, z, "air");
                    this.block(x, floor + 2, z, "air");
                }
            }
        }
    }

    stairs(x, z, firstFloor, count, direction, material, walls, width = 2, clearance = 2) {
        const sign = direction === "south" ? 1 : -1;
        for (let i = 0; i < count; i++) {
            const floor = firstFloor + i;
            const row = z + i * sign;
            for (let a = x; a < x + width; a++) {
                this.block(a, floor - 1, row, walls);
                this.block(a, floor, row, material, {facing: direction, half: "bottom", shape: "straight", waterlogged: false});
                for (let dy = 1; dy <= clearance; dy++) this.block(a, floor + dy, row, "air");
                this.block(a, floor + clearance + 1, row, i >= count - 2 ? "air" : walls);
            }
            if (i < count - 2) {
                for (const a of [x - 1, x + width]) {
                    for (let dy = 1; dy <= clearance; dy++) this.block(a, floor + dy, row, walls);
                }
            }
        }
    }

    inhabitant(x, y, z, role) {
        y += this.verticalOffset;
        this.entities.push({
            pos: [9, [6, [x + .5, y, z + .5]]],
            blockPos: [9, [3, [x, y, z]]],
            nbt: [10, {id: [8, id(role)], PersistenceRequired: [1, 1]}]
        });
    }

    save(name, output = path.join(data, "structures/proxima_" + name + ".nbt")) {
        const content = {DataVersion: [3, 3465], size: [9, [3, this.size]], palette: [9, [10, this.palette]],
            blocks: [9, [10, [...this.blocks.values()]]], entities: [9, [10, this.entities]]};
        fs.writeFileSync(output, gzipSync(Buffer.concat([Buffer.from([10, 0, 0]), encode(10, content)])));
    }
}

const nestSize = [62, 36, 62];
const nestFloor = "mud_bricks";

function surfaceLanding(nest, firstX) {
    for (let z = 36; z < 40; z++) {
        for (let x = firstX; x < firstX + 9; x++) {
            nest.block(x, 17, z, nestFloor);
            for (let y = 18; y <= 21; y++) nest.block(x, y, z, "air");
        }
    }
    for (const x of [firstX + 1, firstX + 7]) {
        nest.block(x, 18, 37, "honeycomb_block");
        nest.block(x, 19, 37, lantern);
    }
}

function makeNest() {
    const nest = new Site(nestSize);
    const floor = nestFloor;
    nest.verticalOffset = 12;
    nest.room(13, 12, 24, 22, 4, 10, rock, floor);
    nest.room(2, 12, 10, 23, 4, 9, rock, floor);
    nest.room(14, 2, 23, 9, 4, 9, rock, floor);
    nest.room(28, 12, 36, 22, 4, 9, rock, floor);
    nest.room(13, 26, 24, 36, 4, 11, rock, id("gloam_tile"));
    nest.corridor(9, 15, 14, 18, 4, rock, floor);
    nest.corridor(16, 9, 19, 12, 4, rock, floor);
    nest.corridor(24, 15, 28, 18, 4, rock, floor);
    nest.corridor(16, 22, 19, 26, 4, rock, floor);
    nest.stairs(5, 23, 5, 13, "south", "mud_brick_stairs", rock, 3, 4);
    surfaceLanding(nest, 3);
    for (const [x, z] of [[4,14], [8,20], [16,4], [21,7], [14,15], [22,20], [31,14], [34,20], [15,30], [22,32]]) {
        nest.block(x, 5, z, lantern);
    }
    for (const z of [15, 17, 19]) {
        for (const x of [3, 4, 8, 9]) {
            nest.block(x, 4, z, "rooted_dirt");
            nest.block(x, 5, z, x < 5 ? id("dusk_briar") : id("frost_colony"), {age: (x + z) % 3});
        }
    }
    for (const [x, z] of [[30, 14], [30, 17], [34, 17], [34, 19]]) nest.block(x, 5, z, "barrel", {facing: "up", open: false});
    for (const [x, z] of [[16,4], [18,4], [20,4], [22,4]]) {
        nest.block(x, 5, z, "orange_bed", {facing: "south", part: "foot", occupied: false});
        nest.block(x, 5, z + 1, "orange_bed", {facing: "south", part: "head", occupied: false});
    }
    for (const [x, z] of [[16, 30], [21, 30], [16, 34], [21, 34]]) {
        nest.block(x, 5, z, "honeycomb_block");
        nest.block(x, 6, z, lantern);
    }
    nest.inhabitant(5, 5, 16, "ant_grower");
    nest.inhabitant(7, 5, 19, "ant_grower");
    nest.inhabitant(18, 5, 16, "ant_scout");
    nest.inhabitant(31, 5, 18, "ant_scout");
    nest.inhabitant(18, 5, 32, "ant_queen");
    nest.inhabitant(5, 18, 38, "ant_watch");
    nest.inhabitant(9, 18, 38, "ant_watch");
    expandNest(nest);
    nest.save("ant_nest");
}

function expandNest(nest) {
    nest.verticalOffset = 12;
    nest.room(42, 10, 57, 23, 4, 10, rock, nestFloor);
    nest.corridor(35, 15, 43, 18, 4, rock, nestFloor);
    nest.stairs(47, 23, 5, 13, "south", "mud_brick_stairs", rock, 3, 4);
    surfaceLanding(nest, 45);
    for (const [x, z] of [[44, 12], [54, 12], [44, 20], [54, 20]]) nest.block(x, 5, z, lantern);
    for (const x of [46, 48, 50, 52]) {
        nest.block(x, 5, 12, "orange_bed", {facing: "south", part: "foot", occupied: false});
        nest.block(x, 5, 13, "orange_bed", {facing: "south", part: "head", occupied: false});
    }
    nest.inhabitant(49, 5, 17, "ant_scout");
    nest.inhabitant(46, 18, 38, "ant_watch");
    nest.inhabitant(51, 18, 38, "ant_watch");

    // Lower food gardens and workshops form a loop with the two upper galleries.
    nest.verticalOffset = 0;
    nest.room(8, 37, 28, 58, 4, 11, rock, nestFloor);
    nest.room(37, 35, 60, 56, 4, 11, rock, nestFloor);
    nest.room(29, 49, 39, 60, 4, 10, rock, id("gloam_tile"));
    nest.corridor(26, 43, 39, 46, 4, rock, nestFloor);
    nest.corridor(36, 51, 42, 54, 4, rock, nestFloor);
    nest.stairs(18, 39, 5, 12, "north", "mud_brick_stairs", rock, 3, 4);
    nest.stairs(54, 36, 5, 12, "north", "mud_brick_stairs", rock, 3, 4);
    // Join the east staircase to the upper gallery without leaving a ledge or a low lintel.
    for (let x = 54; x <= 56; x++) {
        nest.block(x, 16, 24, nestFloor);
        for (let y = 17; y <= 20; y++) {
            nest.block(x, y, 24, "air");
            nest.block(x, y, 23, "air");
        }
    }
    for (const x of [11, 12, 15, 16, 23, 24]) {
        for (let z = 42; z <= 55; z++) {
            nest.block(x, 4, z, "rooted_dirt");
            nest.block(x, 5, z, x < 17 ? id("dusk_briar") : id("frost_colony"), {age: (x + z) % 3});
        }
    }
    for (const [x, z] of [[10,39], [14,46], [22,46], [26,54], [39,37], [48,38], [58,39], [40,53], [48,52], [33,51], [35,58]]) {
        nest.block(x, 7, z, lantern);
        nest.block(x, 8, z, rock);
    }
    for (const [x, z] of [[39,38], [43,38], [47,38], [49,53], [53,53], [57,53]])
        nest.block(x, 5, z, "barrel", {facing: "up", open: false});
    nest.inhabitant(14, 5, 45, "ant_grower");
    nest.inhabitant(22, 5, 53, "ant_grower");
    nest.inhabitant(43, 5, 42, "ant_scout");
    nest.inhabitant(34, 5, 56, "ant_scout");
}

function makeMushroom() {
    const grove = new Site([30, 34, 30]);
    const stem = "mushroom_stem";
    grove.room(4, 10, 24, 25, 2, 9, "deepslate_tiles", id("gloam_tile"));
    grove.room(8, 3, 20, 8, 2, 8, "brown_mushroom_block", "mycelium");
    grove.corridor(12, 7, 15, 11, 2, "brown_mushroom_block", "mycelium");
    grove.room(10, 7, 18, 17, 13, 24, stem, "brown_mushroom_block");
    grove.stairs(13, 23, 3, 11, "north", "dark_oak_stairs", stem);
    // Reopen the bridge from the lower hall to the stone stair and the stem entrance.
    for (let x = 13; x <= 14; x++) {
        for (let y = 14; y <= 16; y++) grove.block(x, y, 17, "air");
        for (let y = 14; y <= 16; y++) grove.block(x, y, 7, "air");
    }
    for (let y = 23; y <= 30; y++) {
        const radius = [7, 11, 13, 13, 12, 10, 8, 5][y - 23];
        for (let z = 14 - radius; z <= 14 + radius; z++) {
            for (let x = 14 - radius; x <= 14 + radius; x++) {
                const dist = Math.hypot(x - 14, z - 14);
                if (dist > radius + .2) continue;
                if (y >= 25 && y <= 28 && dist < radius - 2) continue;
                const mottled = ((x * 17 + z * 11 + y * 7) % 31 === 0) || Math.hypot(x - 19, z - 12) < 2
                        || Math.hypot(x - 10, z - 17) < 2;
                grove.block(x, y, z, y <= 24 ? "brown_mushroom_block" : mottled ? "shroomlight" : "red_mushroom_block");
            }
        }
    }
    for (const [x, z] of [[6,13], [9,22], [19,13], [21,21], [12,6], [17,6]]) {
        grove.block(x, 3, z, "crimson_nylium");
        grove.block(x, 4, z, "red_mushroom");
        grove.block(x, 7, z, "shroomlight");
    }
    for (const [x, z] of [[9, 5], [19, 5], [11, 11], [17, 11]]) {
        grove.block(x, z < 7 ? 3 : 17, z, "shroomlight");
    }
    grove.inhabitant(14, 3, 16, "fungal_king");
    grove.inhabitant(8, 3, 19, "fungal_guard");
    grove.inhabitant(20, 3, 17, "fungal_guard");
    grove.inhabitant(12, 3, 6, "fungal_guard");
    grove.inhabitant(16, 14, 10, "fungal_guard");
    grove.save("fungal_colony");
}

if (process.argv[2] === "--preview-extension") {
    const output = path.resolve(process.argv[3]);
    const extension = new Site(nestSize);
    expandNest(extension);
    fs.mkdirSync(path.dirname(output), {recursive: true});
    extension.save("ant_nest_extension", output);
    process.exit(0);
}

const structures = [["ant_nest", -28], ["fungal_colony", -12]];
for (const [name, offset] of structures) {
    const key = "proxima_" + name;
    json(data, "tags/worldgen/biome/has_structure/" + key, {replace: false, values: ["middle", "dark_side", "light_side"]
        .map(zone => ({id: "gcyr:proxima_centauri_b_" + zone, required: false}))});
    json(data, "worldgen/structure/" + key, {type: "minecraft:jigsaw", biomes: "#immersiveastra:has_structure/" + key,
        step: "surface_structures", spawn_overrides: {}, terrain_adaptation: "none", start_pool: id(name), size: 1,
        start_height: {absolute: offset}, project_start_to_heightmap: "WORLD_SURFACE_WG",
        max_distance_from_center: 64, use_expansion_hack: false});
    json(data, "worldgen/template_pool/" + key, {name: id(name), fallback: "minecraft:empty", elements: [{
        weight: 1, element: {element_type: "minecraft:single_pool_element", location: id(name),
            processors: "minecraft:empty", projection: "rigid"}
    }]});
}
json(data, "worldgen/structure_set/proxima_colonies", {
    structures: structures.map(([name]) => ({structure: id(name), weight: 1})),
    placement: {type: "minecraft:random_spread", spacing: 19, separation: 8, salt: 20261213}
});
extendTag("tags/worldgen/structure/alien_settlements", structures.map(([name]) => id(name)));
extendTag("tags/worldgen/structure/proxima_survey_sites", [
    "#immersiveastra:alien_settlements", "#minecraft:village", "minecraft:ancient_city", "minecraft:stronghold",
    "minecraft:mineshaft", "minecraft:desert_pyramid", "minecraft:trail_ruins", "minecraft:fortress",
    "minecraft:bastion_remnant", "minecraft:end_city", {id: "bandfolk:frontier_research_outpost", required: false}
]);
extendTag("tags/blocks/proxima_transformable_mushrooms", ["minecraft:red_mushroom", "minecraft:brown_mushroom",
    "minecraft:crimson_fungus", "minecraft:warped_fungus", id("frost_colony")]);
for (const [name, weight] of [["ant_scout", 6], ["fungal_guard", 7]]) {
    json(data, "forge/biome_modifier/proxima_cave_" + name, {type: "forge:add_spawns", biomes: "#immersiveastra:proxima_caves",
        spawners: {type: id(name), weight, minCount: 1, maxCount: 2}});
}
for (const [boss, reward] of [["ant_queen", "mind_controller"], ["fungal_king", "mycelial_scepter"]]) {
    json(data, "loot_tables/entities/proxima_" + boss, {type: "minecraft:entity",
        pools: [{rolls: 1, entries: [{type: "minecraft:item", name: id(reward)}]}]});
}
for (const name of ["survey_tracker", "mind_controller", "mycelial_scepter"]) {
    json(assets, "models/item/proxima_" + name, {parent: "minecraft:item/generated", textures: {layer0: id(name).replace(":", ":item/")}});
}
for (const name of ["ant_grower", "ant_scout", "ant_watch", "ant_queen", "fungal_guard", "fungal_king"]) {
    json(assets, "models/item/proxima_" + name + "_spawn_egg", {parent: "minecraft:item/template_spawn_egg"});
}
makeNest();
makeMushroom();
