"""Audit final GLB triangles against real GT block faces in Minecraft space."""
from pathlib import Path
import sys, json, collections, struct
HERE = Path(__file__).resolve().parent
sys.path.insert(0,str(HERE.parent / 'uv'))
from check_block_faces import conflicts, faces, COMPILED
from block_shell import panels
from cells import footprint, access, wells, rotate
DATA = HERE.parents[2]/'forge/src/main/resources/data/immersiveastra'
ST=COMPILED/'heavy_station'
MO=COMPILED/'heavy_modules'
def check():
    station=json.loads((ST/'manifest.json').read_text())
    base=footprint(DATA)
    extra=access()|wells()
    seen=set()
    for x,X,h,z,m in json.loads((DATA/'heavy_titan_fitout.json').read_text()):
        for k in range(x,X):
            cell=(k,h,z)
            assert cell not in seen and cell not in base and cell not in extra,cell
            seen.add(cell)
    print('fitout',len(seen),flush=True)
    grid=panels(base)
    for p in extra|seen:
        for a in range(3):
            for sign in (0,1):
                grid[a,p[a]+sign].add((p[(a+1)%3],p[(a+2)%3]))
    identity=lambda x,y,z:(x,y,z)
    total=collections.Counter()
    for tag in ('file','lod'):
        paths=[ST/s[tag] for s in station['sections'] if s['terminal'].endswith('Ground')]
        assert len(paths)>0 and len(set(paths))==len(paths)
        hits=conflicts(paths,grid,identity)
        tris=set()
        dup=0
        for path in paths:
            for tri,_ in faces(path):
                key=tuple(sorted(tri))
                if key in tris:dup+=1
                tris.add(key)
        print(tag,len(paths),len(tris),'duplicates',dup,'overlaps',len(hits),hits.most_common(6),flush=True)
        total.update(hits)
    for lane,(i,t) in enumerate([(1,-17),(0,17),(0,-17),(3,17),(3,-17),(2,17),(2,-17),(1,17)]):
        kind='passenger' if lane%2==0 else 'cargo'
        path=MO/('heavy_pod_'+kind)
        for suffix in ('','_far','_inside','_left','_right'):
            shift={'_left':-3.04,'_right':3.04}.get(suffix,0)
            def transform(x,y,z):
                a,b=rotate(i,t+x+shift,41+z)
                return a,30+y,b
            total.update(conflicts([Path(str(path)+suffix+'.glb')],grid,transform))
    total.update(conflicts(MO.glob('heavy_cable_32m*.glb'),grid,lambda x,y,z:(x,y+30,z)))
    print('MC intersections',len(total),total.most_common(10))
    assert not total
if __name__=='__main__':check()
