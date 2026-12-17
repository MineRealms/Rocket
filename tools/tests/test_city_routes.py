import sys
import unittest
from collections import deque
from pathlib import Path
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import build_city_states as cities


class CityRoutes(unittest.TestCase):
    def test_all_streets_stay_connected(self):
        for variant, palette in cities.PALETTES.items():
            with self.subTest(variant=variant), patch.object(cities.Template, "save", autospec=True) as save:
                cities.city_state(variant, palette, "test")
                city = save.call_args.args[0]
                self.check_routes(city)

    def check_routes(self, city):
        states = list(city.palette)

        def at(x, y, z):
            index = city.blocks.get((x, y, z))
            return states[index][0].split(":")[1] if index is not None else "air"

        def openable(x, z):
            return (0 <= x < cities.SIZE and 0 <= z < cities.SIZE and at(x, 5, z) != "air"
                    and all(at(x, y, z) == "air" or at(x, y, z).endswith("_door") for y in (6, 7)))

        # No jumping over beds, benches, planters or the strips of farmland.
        start = (cities.CENTER + 1, 0)
        seen = {start}
        queue = deque([start])
        while queue:
            x, z = queue.popleft()
            for dest in ((x - 1, z), (x + 1, z), (x, z - 1), (x, z + 1)):
                if dest not in seen and openable(*dest):
                    seen.add(dest)
                    queue.append(dest)
        doors = {(x, z) for x, y, z in city.blocks if y == 6 and at(x, y, z).endswith("_door")}
        self.assertEqual(48, len(doors))
        self.assertFalse(doors - seen, f"Unreachable doorways {doors - seen}")
        self.assertEqual(44, len(city.entities))
        for resident in city.entities:
            x, _, z = resident["blockPos"][1][1]
            self.assertIn((x, z), seen)
        for x, y, z in city.blocks:
            if y == 6 and (x, y, z) in city.block_entities and at(x, y, z) == "barrel":
                self.assertTrue(any((x + dx, z + dz) in seen for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1))))
            if at(x, y, z) == "lantern":
                direction = 1 if dict(states[city.blocks[x, y, z]][1]).get("hanging") == "true" else -1
                self.assertNotEqual("air", at(x, y + direction, z), (x, y, z))
        for step in range(6):
            for axis in (10 - step, cities.SIZE - 11 + step):
                for x, z in ((40, axis), (axis, 40)):
                    self.assertTrue(at(x, 6 + step, z).endswith("_stairs"))
                    for y in (7 + step, 8 + step):
                        self.assertEqual("air", at(x, y, z), (x, y, z))


if __name__ == "__main__":
    unittest.main()
