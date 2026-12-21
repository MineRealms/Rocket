def compact(buf):
    from math import floor
    from itertools import product

    E = 1e-6
    pattern = ((0,1,5,4),(1,3,7,5),(3,2,6,7),
               (2,0,4,6),(4,5,7,6),(2,3,1,0))

    for vs, fs, ids, slots in buf.values():
        if len(fs) < 12:
            continue

        boxes = []
        grids = {}
        i = 0
        while i + 5 < len(fs):
            h = fs[i][0]
            if (fs[i+1][0] != h+1 or fs[i+2][0] != h+3
                    or fs[i+4][0] != h+4 or h+7 >= len(vs)
                    or any(fs[i+j] != (h+a,h+b,h+c,h+d)
                           for j,(a,b,c,d) in enumerate(pattern))):
                i += 1
                continue

            start = i
            i += 6
            p = vs[h:h+8]
            x,y,z = p[0]
            X,Y,Z = p[7]

            if (x < X and y < Y and z < Z
                    and p[1] == (X,y,z) and p[2] == (x,Y,z)
                    and p[3] == (X,Y,z) and p[4] == (x,y,Z)
                    and p[5] == (X,y,Z) and p[6] == (x,Y,Z)):
                order = (3,0,5,1,2,4)
            else:
                # Accept axis permutations and exact right-angle rotations.
                xx,yy,zz = zip(*p)
                x,X = min(xx),max(xx)
                y,Y = min(yy),max(yy)
                z,Z = min(zz),max(zz)
                if min(X-x,Y-y,Z-z) <= 0:
                    continue
                if set(p) != set(product((x,X),(y,Y),(z,Z))):
                    continue
                order = [-1]*6
                high = (X,Y,Z)
                for j,(a,b,c,d) in enumerate(pattern):
                    for k in range(3):
                        t = p[a][k]
                        if t == p[b][k] == p[c][k] == p[d][k]:
                            order[k+3*(t == high[k])] = j
                            break
                if -1 in order:
                    continue

            idx = len(boxes)
            tol = min(E, .24*min(X-x,Y-y,Z-z))
            pair = ((x,y,z,X,Y,Z,idx,tol),
                    (-X,-Y,-Z,-x,-y,-z,idx,tol))
            boxes.append((pair,tuple(start+j for j in order)))

            # Adaptive spatial hash: bound insertion cost for long girders.
            step = 1
            while True:
                a,b,c = (floor((v-E)/step) for v in (x,y,z))
                A,B,C = (floor((v+E)/step) for v in (X,Y,Z))
                if (A-a+1)*(B-b+1)*(C-c+1) <= 48:
                    break
                step *= 4
            grid = grids.setdefault(step,{})
            for key in product(range(a,A+1),range(b,B+1),range(c,C+1)):
                grid.setdefault(key,[]).append(pair)

        if len(boxes) < 2:
            continue

        drop = bytearray(len(fs))
        levels = tuple(grids.items())

        for pair, faces in boxes:
            # Each of the three negative faces contains the minimum corner.
            # Mirror coordinates to reuse the same test for positive faces.
            for flip in (0,1):
                x,y,z,X,Y,Z,i,et = pair[flip]
                fx,fy,fz = faces[3*flip:3*flip+3]
                px,py,pz = (-x,-y,-z) if flip else (x,y,z)

                for step,grid in levels:
                    key = (floor(px/step),floor(py/step),floor(pz/step))
                    for other in grid.get(key,()):
                        u,v,w,U,V,W,j,ot = other[flip]
                        if i == j:
                            continue
                        e = min(et,ot)
                        if (u > x+e or v > y+e or w > z+e
                                or U < x-e or V < y-e or W < z-e):
                            continue

                        cx,cy,cz = U >= X-e, V >= Y-e, W >= Z-e
                        first = j < i

                        # Strict outward coverage, or coplanar containment.
                        # Equal projected rectangles retain the earlier face.
                        if (not drop[fx] and cy and cz
                                and (u < x-e or first
                                     or v < y-e or w < z-e
                                     or V > Y+e or W > Z+e)):
                            drop[fx] = 1

                        if (not drop[fy] and cx and cz
                                and (v < y-e or first
                                     or u < x-e or w < z-e
                                     or U > X+e or W > Z+e)):
                            drop[fy] = 1

                        if (not drop[fz] and cx and cy
                                and (w < z-e or first
                                     or u < x-e or v < y-e
                                     or U > X+e or V > Y+e)):
                            drop[fz] = 1

                        if drop[fx] and drop[fy] and drop[fz]:
                            break
                    if drop[fx] and drop[fy] and drop[fz]:
                        break

        if not any(drop):
            continue

        fs[:] = [f for j,f in enumerate(fs) if not drop[j]]
        ids[:] = [m for j,m in enumerate(ids) if not drop[j]]

        used = bytearray(len(vs))
        for f in fs:
            for k in f:
                used[k] = 1

        remap = [0]*len(vs)
        n = 0
        for k,keep in enumerate(used):
            if keep:
                remap[k] = n
                vs[n] = vs[k]
                n += 1
        del vs[n:]
        fs[:] = [tuple(remap[k] for k in f) for f in fs]


def flush(_original=flush, _compact=compact):
    _compact(_buf)
    return _original()
