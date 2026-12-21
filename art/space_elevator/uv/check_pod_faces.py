"""Detect coplanar, same-facing, axis-aligned triangles within exported UV car meshes."""
from collections import defaultdict
from itertools import chain

from check_block_faces import COMPILED, EPS, faces


def edges(triangle):
    for i, (x, y) in enumerate(triangle):
        a, b = triangle[i - 1]
        yield x - a, y - b


def intersects(left, right):
    # A shared edge is legal. Require a positive interval on every separating axis.
    for dx, dy in chain(edges(left), edges(right)):
        u = [x * dy - y * dx for x, y in left]
        v = [x * dy - y * dx for x, y in right]
        if min(max(u), max(v)) - max(min(u), min(v)) <= 1e-7:
            return False
    return True


def check(path):
    planes = defaultdict(list)
    for vertices, slot in faces(path):
        for axis in range(3):
            height = vertices[0][axis]
            if any(abs(point[axis] - height) > EPS for point in vertices):
                continue
            triangle = [(p[(axis + 1) % 3], p[(axis + 2) % 3]) for p in vertices]
            normal = sum(triangle[i-1][0]*y - triangle[i-1][1]*x for i, (x, y) in enumerate(triangle))
            if abs(normal) <= 1e-7:
                continue
            plane = axis, round(height, 5), normal > 0
            for other, mat in planes[plane]:
                if intersects(triangle, other):
                    raise ValueError(f"{path.name} overlapping faces at {plane}, material slots {slot} and {mat}")
            planes[plane].append((triangle, slot))


if __name__ == "__main__":
    cars = sorted((COMPILED / "standard_modules").glob("standard_pod_*.glb"))
    assert len(cars) == 12
    for car in cars:
        check(car)
    print("PASS: 12 UV passenger, freight and door meshes without same-facing axial overlaps")
