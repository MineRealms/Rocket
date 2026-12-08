"""Bake the authored HV OBJ geometry for the existing non-Assimp fallback renderer."""
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra/spacecraft"


def bake(directory, part):
    source = directory / part["obj"]
    positions, normals, texcoords = [], [], []
    materials, groups = {}, {}
    material = "ceramic"
    for line in (directory / "proto.mtl").read_text().splitlines():
        fields = line.split()
        if fields and fields[0] == "newmtl":
            material = fields[1]
            materials[material] = {"color": [1, 1, 1, 1]}
        elif fields and fields[0] == "map_Kd":
            materials[material]["texture"] = f"immersiveastra:spacecraft/{directory.name}/{fields[1]}"
    for line in source.read_text().splitlines():
        fields = line.split()
        if not fields:
            continue
        if fields[0] in ("v", "vn"):
            vector = [float(n) for n in fields[1:4]]
            vector[2] = -vector[2]
            (positions if fields[0] == "v" else normals).append(vector)
        elif fields[0] == "vt":
            texcoords.append([float(fields[1]), 1 - float(fields[2])])
        elif fields[0] == "usemtl":
            material = fields[1]
        elif fields[0] == "f":
            mesh = groups.setdefault(material, {"part": part["id"], "material": material,
                "positions": [], "normals": [], "uv": [], "indices": []})
            corners = fields[1:]
            for end in range(2, len(corners)):
                # The Assimp path reflects Z. Reverse winding here for the same surface orientation.
                for corner in (corners[0], corners[end], corners[end - 1]):
                    vertex, uv, normal = (int(n) for n in corner.split("/"))
                    assert vertex > 0 and uv > 0 and normal > 0
                    mesh["indices"].append(len(mesh["positions"]))
                    mesh["positions"].append(positions[vertex - 1])
                    mesh["normals"].append(normals[normal - 1])
                    mesh["uv"].append(texcoords[uv - 1])
    triangles = sum(len(mesh["indices"]) // 3 for mesh in groups.values())
    assert triangles == part["triangles"], (source, triangles, part["triangles"])
    (directory / (source.stem + ".json")).write_text(json.dumps({"materials": materials,
        "meshes": list(groups.values())}, separators=(",", ":")) + "\n", encoding="utf-8")
    return triangles


def main():
    count = triangles = 0
    for name in ("proto", "light"):
        directory = ASSETS / name
        manifest = json.loads((directory / "manifest.json").read_text())
        for part in manifest["parts"]:
            triangles += bake(directory, part)
            count += 1
    print(f"HV fallback geometry: {count} parts, {triangles} triangles, exact authored OBJ geometry")


if __name__ == "__main__":
    main()
