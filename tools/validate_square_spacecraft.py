"""Check the exported runtime asset, including its renderer and flight interfaces."""
from collections import Counter
import json
import math
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
RESOURCES = ROOT / "forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra"
ASSET = RESOURCES / "spacecraft/saturn_square.json"
PARTS = set("s1 interstage12 s2 interstage23 s3 iu adapter sm cm cabin les hatch "
            "chute_drogue chute_pilot chute_main recovery adapter1 adapter2 adapter3 adapter4".split())


def require(condition, message):
    if not condition:
        raise ValueError(message)


def finite_vector(value, length):
    return len(value) == length and all(isinstance(v, (int, float)) and math.isfinite(v) for v in value)


def main():
    data = json.loads(ASSET.read_text(encoding="utf-8"))
    require(data["anchor_blender"] == [0, 0, 113], "Entity root changed")
    require(data["cabin"]["eye"] == [0, .45, .9], "Camera interface changed")
    require(data["cabin"]["seat"] == [0, -1.17, .9], "Seat interface changed")
    require(data["cabin"]["exit"] == [4.7, -1.95, .85], "Exit interface changed")
    counts, batches, names = Counter(), set(), set()
    for material, spec in data["materials"].items():
        require(finite_vector(spec["color"], 4), f"Invalid material: {material}")
        texture = spec["texture"]
        require(texture.startswith("immersiveastra:"), f"Unexpected texture namespace: {texture}")
        path = RESOURCES / texture.split(":", 1)[1]
        require(path.is_file(), f"Missing texture: {path}")
        require(path.read_bytes()[:8] == b"\x89PNG\r\n\x1a\n", f"Invalid PNG: {path}")
    for box in data["boxes"]:
        require(finite_vector(box["from"], 3) and finite_vector(box["to"], 3), f"Invalid box: {box['name']}")
        require(all(a < b for a, b in zip(box["from"], box["to"])), f"Empty box: {box['name']}")
    for item in data["boxes"] + data["meshes"]:
        name, part, material = item["name"], item["part"], item["material"]
        require(name not in names, f"Duplicate object: {name}")
        names.add(name)
        require(part in PARTS, f"Unknown part: {part}")
        require(material in data["materials"], f"Missing material: {name}")
        spec = data["materials"][material]
        batches.add((part, spec["texture"], spec["color"][3] < .99))
        counts[part] += len(item["indices"]) // 3 if "indices" in item else 12
    for mesh in data["meshes"]:
        positions, normals, uv, indices = (mesh[k] for k in ("positions", "normals", "uv", "indices"))
        require(len(positions) == len(normals) == len(uv), f"Vertex stream mismatch: {mesh['name']}")
        require(len(indices) % 3 == 0, f"Incomplete triangle: {mesh['name']}")
        require(all(finite_vector(p, 3) for p in positions + normals), f"Invalid vector: {mesh['name']}")
        require(all(finite_vector(t, 2) and all(0 <= v <= 1 for v in t) for t in uv), f"Invalid UV: {mesh['name']}")
        require(all(abs(sum(v*v for v in n)-1) < 1e-4 for n in normals), f"Invalid normal: {mesh['name']}")
        require(all(isinstance(i, int) and 0 <= i < len(positions) for i in indices), f"Invalid index: {mesh['name']}")
        for start in range(0, len(indices), 3):
            ia, ib, ic = indices[start:start+3]
            a, b, c = positions[ia], positions[ib], positions[ic]
            u, v = [b[i]-a[i] for i in range(3)], [c[i]-a[i] for i in range(3)]
            cross = [u[1]*v[2]-u[2]*v[1], u[2]*v[0]-u[0]*v[2], u[0]*v[1]-u[1]*v[0]]
            require(sum(x*x for x in cross) > 1e-12, f"Degenerate face: {mesh['name']}")
            require(sum(cross[i]*normals[ia][i] for i in range(3)) > 0, f"Inverted winding: {mesh['name']}")
    require(set(counts) == PARTS, "Missing flight or recovery parts")
    engines = Counter()
    point_names = set()
    for point in data["hardpoints"]:
        require(point["name"] not in point_names, f"Duplicate hardpoint: {point['name']}")
        point_names.add(point["name"])
        require(point["part"] in PARTS and finite_vector(point["position"], 3), f"Invalid hardpoint: {point['name']}")
        if "engine" not in point:
            continue
        require(finite_vector(point["direction"], 3), f"Invalid thrust direction: {point['name']}")
        require(sum(v*v for v in point["direction"]) > 1e-8, f"Zero thrust direction: {point['name']}")
        require(math.isfinite(point["radius"]) and point["radius"] > 0, f"Invalid plume radius: {point['name']}")
        engines[(point["part"], point["engine"])] += 1
        if point["engine"] in ("f1", "j2", "sps"):
            require(point["direction"] == [0, -1, 0], f"Main engine points into the craft: {point['name']}")
    for pair, expected in {("s1", "f1"): 5, ("s2", "j2"): 5, ("s3", "j2"): 1,
                           ("sm", "sps"): 1, ("sm", "sm_rcs"): 16, ("cm", "cm_rcs"): 12}.items():
        require(engines[pair] == expected, f"Engine interface mismatch: {pair}")
    for part in ("hatch", "adapter1", "adapter2", "adapter3", "adapter4"):
        hinge = data["animations"][part]
        require(finite_vector(hinge["pivot"], 3) and finite_vector(hinge["axis"], 3), f"Invalid hinge: {part}")
        require(abs(sum(v*v for v in hinge["axis"])-1) < 1e-4, f"Invalid hinge axis: {part}")
        require(math.isfinite(hinge["open_degrees"]), f"Invalid hinge angle: {part}")
    total = sum(counts.values())
    require(total <= 8000, f"Exceeded 8000 triangle budget: {total}")
    visible = sum(v for k, v in counts.items() if k not in data["default_hidden"])
    print(json.dumps(dict(result="PASS", total_triangles=total, assembled_triangles=visible,
                         parts=len(counts), hardpoints=len(point_names), material_batches=len(batches)), indent=2))


if __name__ == "__main__":
    main()
