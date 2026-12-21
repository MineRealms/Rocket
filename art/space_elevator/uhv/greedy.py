def greedy(batches):
    from array import array

    result = {}
    for mat, (ids, faces) in batches.items():
        verts = list(ids)
        planes = {}
        original = len(faces)

        # Local integer coordinates follow the original UV basis.
        for a, b, _, d in faces:
            p, q, r = verts[a], verts[b], verts[d]
            if r[2] == p[2]:
                i, j, k = 0, 1, 2
            elif q[0] != p[0]:
                i, j, k = 0, 2, 1
            else:
                i, j, k = 1, 2, 0
            su, sv = q[i] - p[i], r[j] - p[j]
            key = (i, j, k, su, sv, p[k])
            planes.setdefault(key, []).append((su * p[i], sv * p[j]))

        del verts
        ids.clear()
        faces.clear()
        uv = array('f')
        result[mat] = uv
        area = 0
        vertex = ids.setdefault
        emit = faces.append
        tex = uv.extend

        while planes:
            (i, j, k, su, sv, level), cells = planes.popitem()
            count = len(cells)
            best = None

            if count == 1:
                u, v = cells[0]
                best = [(u, v, 1, 1)]
            else:
                # Eight greedy sweeps: both axes and all four corners.
                for swap, mirror in ((0, 1), (0, -1), (1, 1), (1, -1)):
                    if best is not None and len(best) <= 2:
                        break

                    if swap:
                        order = sorted((u, mirror * v) for u, v in cells)
                    else:
                        order = sorted((v, mirror * u) for u, v in cells)

                    for step in (1, -1):
                        if best is not None and len(best) <= 2:
                            break

                        left = set(order)
                        assert len(left) == count, (mat, level, 'duplicate faces')
                        rects = []
                        limit = len(best) if best is not None else count + 1
                        scan = order if step == 1 else reversed(order)
                        remove = left.remove

                        for y, x in scan:
                            if (y, x) not in left:
                                continue
                            if len(rects) + 1 >= limit:
                                break

                            remove((y, x))
                            end = x + step
                            while (y, end) in left:
                                remove((y, end))
                                end += step

                            xs = range(x, end, step)
                            w = len(xs)
                            top = y + step

                            if w == 1:
                                while (top, x) in left:
                                    remove((top, x))
                                    top += step
                            else:
                                while (top, x) in left:
                                    if not all((top, xx) in left for xx in xs):
                                        break
                                    for xx in xs:
                                        remove((top, xx))
                                    top += step

                            h = (top - y) * step
                            x0 = mirror * x
                            if mirror * step < 0:
                                x0 -= w - 1
                            y0 = y if step > 0 else top + 1

                            if swap:
                                rects.append((y0, x0, h, w))
                            else:
                                rects.append((x0, y0, w, h))

                            if not left:
                                break

                        if not left:
                            best = rects
                        del left, remove, scan
                    del order

            assert best is not None
            pos = [0, 0, 0]
            pos[k] = level

            for u, v, w, h in best:
                pos[i] = su * u
                pos[j] = sv * v
                a = vertex(tuple(pos), len(ids))

                pos[i] += su * w
                b = vertex(tuple(pos), len(ids))

                pos[j] += sv * h
                c = vertex(tuple(pos), len(ids))

                pos[i] -= su * w
                d = vertex(tuple(pos), len(ids))

                emit((a, b, c, d))
                tex((0, 0, w, 0, w, h, 0, h))
                area += w * h

        assert area == original, (mat, original, area)
        assert len(uv) == 8 * len(faces), mat

    return result
