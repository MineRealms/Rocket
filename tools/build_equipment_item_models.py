"""Generate builtin/entity item models for the handheld equipment parts."""
import argparse
import json
import math
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra"
EQUIPMENT = ASSETS / "spacecraft/equipment"
ICONS = ASSETS / "textures/item"
MODELS = ASSETS / "models/item"


def item_model(item_id):
    return {
        "parent": "builtin/entity",
        "gui_light": "front",
        "textures": {"particle": "immersiveastra:item/" + item_id},
        "display": {
            "gui": {"rotation": [25, -35, 0], "translation": [0, 0, 0], "scale": [.9, .9, .9]},
            "ground": {"translation": [0, 2, 0], "scale": [.5, .5, .5]},
            "fixed": {"rotation": [0, 180, 0], "scale": [.8, .8, .8]},
            "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [.55, .55, .55]},
            "thirdperson_lefthand": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [.55, .55, .55]},
            "firstperson_righthand": {"rotation": [0, -15, 0], "translation": [1, 1, 0], "scale": [.7, .7, .7]},
            "firstperson_lefthand": {"rotation": [0, 15, 0], "translation": [-1, 1, 0], "scale": [.7, .7, .7]},
        },
    }


def collect_items(data):
    seen = set()
    items = []
    for part in data["parts"]:
        item_id = part["id"]
        if item_id in seen:
            raise ValueError("duplicate part id: " + item_id)
        seen.add(item_id)
        bounds = part["bounds_runtime"]
        if len(bounds) != 2 or any(len(corner) != 3 for corner in bounds):
            raise ValueError("invalid bounds for " + item_id)
        if not all(math.isfinite(v) for corner in bounds for v in corner):
            raise ValueError("non-finite bounds for " + item_id)
        if max(bounds[1][i] - bounds[0][i] for i in range(3)) <= 0:
            raise ValueError("non-positive bounds extent for " + item_id)
        if part["triangles"] <= 0:
            raise ValueError("non-positive triangles for " + item_id)
        if part.get("bone") is None:
            items.append(part)
    return items


def has_mesh(part):
    path = ASSETS / part["resource"].split(":", 1)[-1]
    return path.parent == EQUIPMENT and (path.is_file() or (EQUIPMENT / (part["id"] + ".json")).is_file())


def main():
    parser = argparse.ArgumentParser(description="Generate item models for null-bone equipment parts")
    parser.add_argument("--check", action="store_true", help="verify generated models without writing")
    args = parser.parse_args()

    data = json.loads((EQUIPMENT / "manifest.json").read_text(encoding="utf-8"))
    try:
        items = collect_items(data)
    except ValueError as error:
        print("ERROR " + str(error), file=sys.stderr)
        return 1

    errors = []
    for part in items:
        item_id = part["id"]
        if not has_mesh(part):
            errors.append("missing mesh source for " + item_id)
        if not (ICONS / (item_id + ".png")).is_file():
            errors.append("missing texture icon: immersiveastra:item/" + item_id)
        expected = json.dumps(item_model(item_id), indent=2) + "\n"
        path = MODELS / (item_id + ".json")
        if args.check:
            if not path.is_file():
                errors.append("missing model: " + str(path))
            elif path.read_text(encoding="utf-8") != expected:
                errors.append("stale model: " + str(path))
        else:
            path.write_text(expected, encoding="utf-8")

    triangles = sum(part["triangles"] for part in items)
    print("items=%d triangles=%d max_mesh_triangles=%d" % (
        len(items), triangles, max((part["triangles"] for part in items), default=0)))
    for error in errors:
        print("ERROR " + error, file=sys.stderr)
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
