import sys,json,re
from pathlib import Path
EXPORT=True
p=Path(__file__).with_name('build.py')
exec(re.sub(r'(?m)^EXPORT\s*=.*$', 'EXPORT=True',
    p.read_text(encoding='utf-8-sig').split('for _part in (')[0]),globals())
sys.path.insert(0,str(ROOT))
_run_file(ROOT/'surfaces.py',globals())
exec((ROOT/'glb.py').read_text(encoding='utf-8-sig').replace('uv_railport','uhv_titan'),globals())
from block_shell import panels,clear_faces
from mathutils import Vector

_uhv_original_s=s
_letters=[]
def s(*a,**kw):
    _uhv_original_s(*a,**kw)
    o=list(_C.objects)[-1]
    d=o.data
    if d.size>=.22:
        d.extrude=d.bevel_depth=0
        d.resolution_u=1
        _letters.append((_C.name,o))
    else:
        bpy.data.objects.remove(o,do_unlink=True)

def collect(file,env=None,edit=None):
    _buf.clear()
    _letters.clear()
    p=HERE/(file+'.py')
    src=p.read_text(encoding='utf-8-sig')
    exec(compile(edit(src) if edit else src,str(p),'exec'),
         dict(globals(),**(env or {})))
    compact(_buf)
    out=[]
    for (c,uv),(vs,fs,ids,slots) in _buf.items():
        names={i:m for m,i in slots.items()}
        for f,i in zip(fs,ids):
            out.append((c.name,[tuple(vs[j]) for j in f],
                        [tuple(range(len(f)))],names[i]))
    _buf.clear()
    bpy.context.view_layer.update()
    for name,o in _letters:
        M=o.matrix_world.copy()
        M.col[0].negate()
        mesh=o.to_mesh()
        mesh.calc_loop_triangles()
        vs=[tuple(M@v.co) for v in mesh.vertices]
        for t in mesh.loop_triangles:
            out.append((name,[vs[i] for i in t.vertices],
                        [(2,1,0)],o.active_material.name))
        o.to_mesh_clear()
        bpy.data.objects.remove(o,do_unlink=True)
    _letters.clear()
    return out

def is_far(vs,m):
    v=list(map(Vector,vs))
    if max((a-b).length for a,b in zip(v,v[1:]+v[:1]))<.5:
        return False
    return sum((a-v[0]).cross(b-v[0]).length
               for a,b in zip(v[1:],v[2:]))>=.16

RES=HERE.parents[2]/'forge/src/main/resources'
A=RES/'assets/immersiveastra/spacecraft/elevator'
ST=A/'compiled/heavy_station'
MO=A/'compiled/heavy_modules'
DATA=RES/'data/immersiveastra'
COL=DATA/'elevator_collision.json'
coll=json.loads(COL.read_text(encoding='utf8'))
manifest=json.loads((ST/'manifest.json').read_text(encoding='utf8'))

def xyz(p):
    return [p[0],p[2],p[1]]

def hit(name,center,size,tag):
    coll['heavy_'+name]['boxes'].append(dict(mesh=tag,center=xyz(center),
        half=xyz([v/2 for v in size]),axes=[[1,0,0],[0,1,0],[0,0,1]]))

for name in ('ground','cable','pod_passenger','pod_cargo'):
    coll['heavy_'+name]=dict(boxes=[],surfaces=[])

_run_file(HERE/'cells.py',globals())
_run_file(HERE/'ground_game.py',globals().copy())
_run_file(HERE/'pods_game.py',globals().copy())
(ST/'manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n',encoding='utf8')
COL.write_text(json.dumps(coll,ensure_ascii=False,separators=(',',':')),encoding='utf8')
