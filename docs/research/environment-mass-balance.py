"""Reproduce the dust transport example in planet-environment-loop.md.

This offline mass balance has no Minecraft dependencies. It measures no tick times.
Run with Python 3.10 or later. Quantities are arbitrary units, not game balance.
"""
from collections import defaultdict
from math import isclose

Cell = tuple[int, int]
NEIGHBORS = ((-1, 0), (1, 0), (0, -1), (0, 1))


def simulate(sources: list[Cell], efficiency: float):
    """Run 40 minutes of production followed by 20 minutes of settling."""
    air = defaultdict(float)
    captured = emitted = settled = 0.0
    peak_cells = 0
    samples = {}
    for step in range(1, 361):
        if step <= 240:
            for pos in sources:
                emitted += 1
                captured += efficiency
                air[pos] += 1 - efficiency

        # Read the old state only. Each outward transfer has a matching receipt.
        delta = defaultdict(float)
        for (x, z), mass in air.items():
            if mass <= 0:
                continue
            for dx, dz in NEIGHBORS:
                neighbor = (x + dx, z + dz)
                if max(map(abs, neighbor)) > 8:  # Closed boundary of the loaded area.
                    continue
                flow = 0.025 * mass
                delta[neighbor] += flow
                delta[x, z] -= flow
        for pos, change in delta.items():
            air[pos] += change

        for pos, mass in air.items():
            assert mass >= 0
            settled += mass * 0.02
            air[pos] = mass * 0.98
            if air[pos] < 0.01:
                settled += air[pos]
                air[pos] = 0
        air = defaultdict(float, {p: v for p, v in air.items() if v > 0})
        total = sum(air.values())
        assert isclose(emitted, total + captured + settled, rel_tol=0, abs_tol=1e-8)
        peak_cells = max(peak_cells, len(air))
        if step in (60, 240, 360):
            samples[step // 6] = (max(air.values(), default=0), total, settled, captured)
    return peak_cells, samples


if __name__ == "__main__":
    concentrated = [(0, 0)] * 4
    dispersed = [(-2, -2), (2, 2), (2, -2), (-2, 2)]
    print("layout,minute,peak_concentration,air,settled,captured,peak_active_cells")
    for name, sites, ratio in [
        ("concentrated", concentrated, 0),
        ("dispersed", dispersed, 0),
        ("filter", concentrated, 0.75),
        ("closed", concentrated, 1),
    ]:
        peak, rows = simulate(sites, ratio)
        for minute, values in rows.items():
            print(name, minute, *(f"{v:.2f}" for v in values), peak, sep=",")
