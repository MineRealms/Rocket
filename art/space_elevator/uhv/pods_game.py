def _pods_game():
    import re

    def cars_edit(src):
        start = "x=e*(4.54 if Z==30 else 1.5)"
        end = "B(e*4.9,0,6.95"
        assert src.count(start) == src.count(end) == 1
        src = src.replace(start, "g('DoorLeft' if e==1 else 'DoorRight')\n        x=e*1.5")
        src = src.replace(end, "g('Titan Hull')\n        " + end)
        src = src.replace("'TITAN  /  %02d'%num", "'TITAN  /  UHV'")
        src = src.replace("9,5.04,'%02d'%num,1.83",
                          "9.025,5.04,('PAX' if P else 'UHV'),1.32")
        src = src.replace("8.985,7.57,", "9.005,7.57,")
        src = src.replace("-7.61,4.5,", "-7.59,4.5,")
        # Leave a clear sliding pocket behind the outer fascia.
        src = src.replace("5.14,8.74,4.47,4.25,.48",
                          "5.14,8.89,4.47,4.25,.14")
        src = src.replace("3.2,8.51,4.45,.39,.94",
                          "3.2,8.91,4.45,.39,.18")
        src = src.replace("3.48,8.986,", "3.48,8.989,")
        return src

    def interior_edit(src):
        return re.sub(r'(?<!def )\bG(?=\s*\()', '_pod_grid', src)

    colors = {
        'ub':'base', 'coil':'copper', 'uvh':'uv', 'pall':'steel',
        'mk2':'ivory', 'power':'gold', 'zb':'ink', 'cold':'ice',
        'casing':'base', 'motor':'steel', 'pipe':'copper',
        'panel':'ivory', 'screen':'teal', 'grate':'ink'
    }

    def local(vs):
        return [(x,y-41,z) for x,y,z in vs]

    def count(parts):
        return sum(len(v) for v,f,m in parts)

    def machines(cells, pax):
        shell, trim = [], []
        for p, material in sorted(cells.items()):
            x,y,z = p
            mat = colors.get(material, material if material in PAL else 'steel')
            for k in range(3):
                for sign in (-1,1):
                    n = list(p)
                    n[k] += sign
                    if tuple(n) in cells or (k == 2 and sign < 0 and z == 2):
                        continue
                    a,b = (k+1)%3,(k+2)%3

                    def quad(dst,u,v,w,h,offset,m):
                        vs = []
                        for du,dv in ((0,0),(w,0),(w,h),(0,h)):
                            t = list(p)
                            t[k] += (1 if sign > 0 else 0) + sign*offset
                            t[a] += u+du
                            t[b] += v+dv
                            vs.append(tuple(t))
                        if sign < 0:
                            vs.reverse()
                        dst.append((vs,[(0,1,2,3)],m))

                    quad(shell,0,0,1,1,0,mat)
                    if k != 0 or sign*(x+.5) >= 0:
                        continue
                    if (abs(x+.5)+.5+y+z)%3:
                        continue
                    quad(trim,.17,.17,.66,.66,.012,'ink')
                    for j in range(3):
                        quad(trim,.25,.27+.18*j,.5,.085,.024,
                             ('ice' if pax else 'amber') if j == 2 else 'steel')
        return shell,trim

    def _fit_y(y):
        return y-.02*max(0.,y-7.)

    def _fit_z(z):
        return z+.032*min(1.,max(0.,(z-1.6)/.2))

    def _fit_part(part):
        mapping = isinstance(part,dict)
        out = part.copy() if mapping else list(part)
        keys = out if mapping else range(len(out))
        for k in keys:
            v = out[k]
            if not isinstance(v,(tuple,list)) or not v:
                continue
            r = v[0]
            if not hasattr(r,'__len__') or len(r)!=3:
                continue
            if not isinstance(r[0],(float,int)):
                continue
            out[k] = type(v)(type(q)((q[0],_fit_y(q[1]),_fit_z(q[2])))
                             for q in v)
            return out if mapping else type(part)(out)
        raise ValueError(('Unknown Titan mesh layout',type(part)))

    def export(stem,suffix,core,*extras):
        parts = list(core)
        used = count(parts)
        for extra in extras:
            size = count(extra)
            if used+size < 65536:
                parts.extend(extra)
                used += size
        assert 0 < used < 65536, (stem,suffix,used)
        fitted = [_fit_part(part) for part in parts]
        write_glb(MO/(stem+suffix+'.glb'),fitted,PAL)

    def collisions(name,pax):
        def box(x,y,z,w,d,h,tag):
            y0,y1 = _fit_y(y-d/2),_fit_y(y+d/2)
            z0,z1 = _fit_z(z-h/2),_fit_z(z+h/2)
            hit(name,(x,(y0+y1)/2,(z0+z1)/2),
                (w,y1-y0,z1-z0),tag)

        box(0,0,1,17.8,17.92,2,'floor')
        box(0,0,7.775,17.55,17.6,1.55,'ceiling')
        box(0,0,15.24,16.12,16.12,13.4,'upper')
        box(0,0,22.69,17.78,17.78,1.5,'roof')
        box(0,-8.22,4.5,15,.85,5,'rear')
        box(0,8.42,6.95,6,.78,.1,'lintel')
        for e in (-1,1):
            box(e*8.07,0,4.5,1.34,14.2,5,'side')
            box(e*5.25,8.18,4.5,4.5,1.62,5,'frame')
            for f in (-1,1):
                box(e*7.85,f*7.85,4.5,2.26,2.26,5,'pillar')
            if pax:
                box(e*6.48,-.6,2.5,1.51,11,1,'seat')
                box(e*7.18,-.6,3.65,.35,11,1.9,'backrest')
                for y in (-6.25,5.08):
                    box(e*5.63,y,4.5,.17,.17,5,'rail')
            else:
                for y,h in ((-5,4),(0,3),(5,4)):
                    box(e*5.42,y,2+h/2,3.36,4.12,h,'cargo')
                    for f in (-1,1):
                        box(e*3.66,y+f*1.91,2.28,.68,.42,.56,'anchor')

    MO.mkdir(parents=True,exist_ok=True)
    for num,kind in ((1,'passenger'),(2,'cargo')):
        pax = num == 1
        name = 'pod_'+kind
        stem = 'heavy_'+name
        cells = {}

        def grid(i,u,v,z,m):
            cells[(int(u),int(v)-41,int(z))] = m

        env = dict(LANES=[(0,0,0,num)],_pod_grid=grid,G=grid)
        hull, cabin, far, interior = [],[],[],[]
        doors = {'DoorLeft':[], 'DoorRight':[]}

        for group,vs,fs,m in collect('cars',env,cars_edit):
            vs = local(vs)
            part = (vs,fs,m)
            if group in doors:
                doors[group].append(part)
                continue
            hull.append(part)
            if is_far(vs,m):
                far.append(part)
            zs = [p[2] for p in vs]
            if min(zs) <= 8.56 and max(zs) >= 1.74:
                cabin.append(part)

        for group,vs,fs,m in collect('interiors',env,interior_edit):
            interior.append((local(vs),fs,m))

        shell,trim = machines(cells,pax)
        assert doors['DoorLeft'] and doors['DoorRight']
        assert far and cabin
        export(stem,'',hull+shell,interior,trim)
        export(stem,'_far',far)
        export(stem,'_inside',cabin+shell,interior,trim)

        for group,suffix in (('DoorLeft','_left'),('DoorRight','_right')):
            parts = doors[group]
            export(stem,suffix,parts)
            export(stem,'_inside'+suffix,parts)

        collisions(name,pax)

_pods_game()
del _pods_game
