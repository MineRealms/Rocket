"""Block volumes for the heavy ground terminal, in local Minecraft metres."""

import json
from pathlib import Path


def volumes():
    def block(name, material, low, high):
        return {"name": name, "material": material, "min": list(low), "max": list(high)}

    def around(name, material, left, right, inner, outer, bottom, top):
        corners = (((left, inner), (right, outer)), ((inner, -right), (outer, -left)),
                   ((-right, -outer), (-left, -inner)), ((-outer, left), (-inner, right)))
        for (x0, z0), (x1, z1) in corners:
            yield block(name, material, (x0, bottom, z0), (x1, top, z1))

    yield block("Foundation deck slab", "steel", (-112, -1, -112), (112, 0, 112))
    yield block("Foundation cast bed", "steel", (-112, -12, -112), (112, -11, 112))
    yield from around("Retaining foundation", "reinforced", -110, 110, 110, 112, -11, -1)
    for x in (-105, 105):
        for z in (-105, 105):
            x0, x1 = (-112, -97) if x < 0 else (97, 112)
            z0, z1 = (-112, -97) if z < 0 else (97, 112)
            yield block("Cable anchor foundation", "reinforced", (x0, -11, z0), (x1, 7, z1))

    for left, right in ((-97, -81), (-80, -64), (-63, -47), (-46, -30),
                        (30, 46), (47, 63), (64, 80), (81, 97)):
        yield from around("Freight machinery base", "reinforced", left, right, 91, 100, 0, 3)
        yield from around("Freight machinery body", "steel", left, right, 94, 100, 3, 11)
    for left, right in ((-73, -45), (-39, -16), (16, 39), (45, 73)):
        yield from around("Heat rejection machinery", "reinforced", left, right, 82, 88, 11, 26)
        yield from around("Plant rooftop steelwork", "steel", left + 2, right - 2, 82, 86, 26, 29)
        yield from around("Heat rejection lower support", "steel", left + 2, left + 6, 84, 89, 0, 11)
        yield from around("Heat rejection lower support", "steel", right - 6, right - 2, 84, 89, 0, 11)

    # Leave the centre clear for the terminal and its access shafts.
    for left in (-51, -30, 24, 45):
        yield from around("Concourse load column foot", "reinforced", left - 1, left + 7, 69, 77, 0, 4)
        yield from around("Concourse load column", "steel", left, left + 6, 70, 76, 4, 28)
        yield from around("Concourse column head", "reinforced", left - 1, left + 7, 68, 78, 28, 30)

    for sx in (-1, 1):
        for sz in (-1, 1):
            def corner(name, material, inner, outer, bottom, top):
                x = (inner, outer) if sx > 0 else (-outer, -inner)
                z = (inner, outer) if sz > 0 else (-outer, -inner)
                return block(name, material, (x[0], bottom, z[0]), (x[1], top, z[1]))

            yield corner("Main bearing piled foundation", "reinforced", 65, 81, -11, 8)
            yield corner("Main bearing lower shaft", "reinforced", 74, 80, 8, 26)
            yield corner("Main bearing corbel", "steel", 68, 80, 26, 32)
            yield corner("Main bearing upper shaft", "reinforced", 67, 72, 32, 56)
            yield corner("Drive well raised foundation", "steel", 42, 74, 6, 8)
            yield corner("Drive well central plinth", "reinforced", 50, 66, 0, 6)

    yield from around("Concourse plate", "steel", -68, 68, 67, 80, 30, 32)
    yield from around("Concourse inside gallery", "deck", -54, 54, 54, 67, 30, 32)
    for left in (-21, 13):
        yield from around("Passenger boarding bridge", "deck", left, left + 8, 50, 54, 30, 32)
    for left, right in ((-75, -50), (-47, -31), (31, 47), (50, 75)):
        yield from around("Berthing gallery lower wall", "steel", left, right, 78, 80, 32, 38)
        yield from around("Berthing gallery header", "reinforced", left, right, 78, 80, 49, 54)


if __name__ == "__main__":
    destination = (Path(__file__).resolve().parents[2] / "forge-1.20.1-47.4.29-mdk/src/main/resources"
                   / "data/immersiveastra/heavy_ground_structure.json")
    destination.write_text(json.dumps(list(volumes()), separators=(",", ":")) + "\n", encoding="utf-8")
