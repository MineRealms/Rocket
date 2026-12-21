"""Blender -b -t 6 -P export_uv.py. GT owns all patterned blocks, including actual I/O."""
import bpy, math, json, sys
from mathutils import Vector
from pathlib import Path
from collections import defaultdict
ROOT=Path(__file__).resolve().parent
RES=ROOT.parents[2]/'forge/src/main/resources'
A=RES/'assets/immersiveastra/spacecraft/elevator'
ST=A/'compiled/standard_station'
MO=A/'compiled/standard_modules'
COL=RES/'data/immersiveastra/elevator_collision.json'
assert bpy.app.background
bpy.ops.wm.read_factory_settings(use_empty=True)
scene=bpy.context.scene
EXPORT=True
def run(name,ns):
    p=ROOT/(name+'.py')
    exec(compile(p.read_text(encoding='utf-8-sig'),str(p),'exec'),ns)
for source in ['style','adapter','surfaces','glb','bridgeart','block_shell']: run(source,globals())
coll=json.loads(COL.read_text())
manifest=json.loads((ST/'manifest.json').read_text())
manifest['sections']=[]
# Keep connector names used by assembly tools. Number the berths in game lane order.
for anchor in manifest['anchors']:
    x,y,z=anchor['position']
    label=anchor['name']
    if ' Cabin Dock ' in label or ' Rail ' in label:
        lane=2*round((x+8.5)/6)+(1 if z<0 else 2)
        anchor['name']=label[:-2]+f'{lane:02}'
    if 'Tether Joint' in label:
        anchor['role']='repeatable_guide_origin'
    if label.startswith('SE Orbital Player Lift'):
        anchor['name']=label.replace('Player Lift','Concourse Stairs')
        anchor['role']='stair_landing'
        anchor['position']=[-10.5,-10,-11.75] if label.endswith('Lower') else [.5,1,-9.25]
bins=defaultdict(list)
parts=defaultdict(list)
def xyz(p): return [round(float(p[i]),5) for i in (0,2,1)]
def hit(name,center,size,tag):
    coll['standard_'+name]['boxes'].append(dict(mesh=tag,center=xyz(center),half=xyz([v/2 for v in size]),axes=[[1,0,0],[0,1,0],[0,0,1]]))
def reset(name):
    coll['standard_'+name]=dict(boxes=[],surfaces=[])
for name in ('ground','orbit','cable','pod_passenger','pod_cargo'):reset(name)
def push(name,vs,fs,m):
    if name in ('ground','orbit'):
        p=vs[0]
        if name=='ground':
            idx=(int(p[0]>=0)+2*int(p[1]>=0)) if p[2]<15 else 4+min(4,int((p[2]-15)//19))*2+int(p[0]>=0)
        else: idx=14+int(p[0]>=0)+2*int(p[1]>=0)+4*int(p[2]>=0)
        bins[name,idx].append((vs,fs,m))
    else:parts[name].append((vs,fs,m))
def _add(vs,fs,m,_uv=False):
    key=_C.name
    if _uv or key in ('Transit EVA','08 Boarding Shaft'):return
    low=tuple(map(min,zip(*vs)))
    high=tuple(map(max,zip(*vs)))
    x,y,z=mid=[(a+b)/2 for a,b in zip(low,high)]
    size=[b-a for a,b in zip(low,high)]
    w,d,h=size
    if current=='ground':
        if key=='Linear Motor Guides':
            if z>41 and h<90:return
            if h>90:vs=[(a,b,min(k,41)) for a,b,k in vs]
            offset=(16.5,16.5,9)
            name='cable'
        else:
            if key=='Boarding Gates' and z>9.1 and z<10.02 and abs(y-16.5)>7.52 and abs(y-16.5)<8.45:return
            name='ground'
            offset=(16,16,0)
    elif current=='orbit':
        name='orbit'
        offset=(12,8,0)
    else:
        offset=(0,0,0)
        name=current
        if key.startswith('Door '):name+='_'+key.split()[-1].lower()
    vs=[(p[0]-offset[0],p[1]-offset[1],p[2]-offset[2]) for p in vs]
    ctr=[v-q for v,q in zip(mid,offset)]
    push(name,vs,fs,m)
    if name=='ground':
        if key=='Upper Deck':hit(name,ctr,size,key)
        if key in ('South Entry','Docking Sumps','Utility Skids','Triple Extraction','Ore Hopper','Assembly Manipulator','Outboard Load Frames','07 Concourse','Transfer Structure','Open Transverse Trusses','Fall Protection','Service Walk Guards','Platform Interlocks','Boarding Gates') and h>=.12 and (min(w,d)>.28 or (h>.4 and max(w,d)>.7)) and not (max(w,d)>2 and h>2):
            hit(name,ctr,size,key)
    elif name=='orbit':
        if key=='Steps' and h>.4 or key=='Handrails' and h>1 and max(w,d)<.2 or key in ('PAX Platform','CARGO Platform','Transit Ring','Suspension Truss','Handrails') and h>.23 and (max(w,d)>1 or min(w,d)>.12) and not (h>2 and max(w,d)>1.6) or key in ('Zenith Command','Helios Arrays') and max(w,d)>3 and min(w,d)>1:
            hit(name,ctr,size,key)
    elif name.startswith('module_') and min(w,d,h)>.26 and max(w,d)>1:
        hit(name,ctr,size,'UV equipment')
    if name.startswith('pod_') and m!='glass':
        push(current+'_inside'+name[len(current):],vs,fs,m)
def tile(i,j,k,m):
    if k!=8 or current!='ground': return
    x,y=i-16,j-16
    r=max(abs(x),abs(y))
    if r>=12 or abs(y)>=7 or y in (0,1):
        m='steel' if r==16 and (i+j)%2 else 'base'
        b(i+.5,j+.5,8.5,.998,.998,.93,m)
    else:
        b(i+.5,j+.5,8.49,.998,.998,1,'steel')
def label(x,y,z,text,size,material,face='S'):
    if current not in ('orbit','ground') or _C.name=='08 Boarding Shaft' or size<.22:return
    # Preserve directions after mirroring the glyphs.
    text = {'CONCOURSE  >>': '<<  CONCOURSE', 'UP  >>': '<<  UP', '<<  UP': 'UP  >>'}.get(text, text)
    s(x,y,z,text,size,material,face)
    obj=list(_C.objects)[-1]
    obj.data.extrude=0
    obj.data.resolution_u=2
    mesh=obj.to_mesh()
    trans=obj.rotation_euler.to_matrix()
    # Minecraft views the lettering from the opposite handed coordinate system.
    trans.col[0].negate()
    v=[tuple((trans@a.co)+obj.location) for a in mesh.vertices]
    mesh.calc_loop_triangles()
    if v:_add(v,[tuple(t.vertices)[::-1] for t in mesh.loop_triangles],material)
    obj.to_mesh_clear()
for current,files in [('ground',['base','deck','guard','patch','rail']),('orbit',['orb','crown','underside','stairs'])]:
    for source in files:
        env=dict(globals(),s=label)
        run(source,env)
        if source=='rail':car=env['capsule']
for x in (-12,-6,0,6,12):
    for y in (-4,4):hit('cable',(x,y,16),(.8,1.6,32),'UV guide')
for row in (-1,1):
    for x in (-12,-6,0,6,12):hit('orbit',(x+.5,.5+row*4,-5),(.75,1.3,10),'Dock guide')
for kind in ('cargo','passenger'):
    current='pod_'+kind
    car(0,1,0,'UV',False,kind=='cargo')
    for z in (-.23,3.96):hit(current,(0,0,z),(4.9,4.94,.46),'Cabin deck')
    for a in (-1,1):
        hit(current,(a*2.22,0,1.88),(.47,4.8,3.76),'Cabin wall')
        hit(current,(a*1.8,2.25,1.62),(1.38,.45,3.24),'Jamb')
    hit(current,(0,-2.27,1.85),(4.18,.22,3.74),'Back')
    hit(current,(0,2.29,3.48),(4.32,.38,.59),'Header')
for kind in ('assembly','extraction','mining'):
    current='module_'+kind
    coll['standard_'+current]['boxes']=[b for b in coll['standard_'+current]['boxes'] if b['mesh']!='UV equipment']
    topside(kind)
    industrial_shell(current,push)
segments=parts.pop('cable')
parts['cable_32m']=segments
parts['cable_32m_lod1']=[p for p in segments if max(map(lambda v:v[2],p[0]))-min(v[2] for v in p[0])>1.8]
parts['cable_32m_lod2']=[p for p in segments if p[2]=='ink' and max(v[2] for v in p[0])-min(v[2] for v in p[0])>30]
grids={kind:panels(set(blocks(kind))) for kind in ('ground','orbit','module')}
# At the docking plane the station wall extends beyond each bay's cladding.
grids['module'][2,0].update((x,h) for x in range(-8,9) for h in range(7)
                            if h not in (1,2,3) or abs(x)>1)
# The upper deck, shaft and kiosks may not have been installed yet.
for plane, tiles in panels(set(blocks('ground',access=False))).items():
    grids['ground'][plane].update(tiles)
for key,data in parts.items():
    if key.startswith('module_'):
        data=clear_faces(data,grids['module'],module=True)
    print(key,len(data),flush=True)
    write_glb(MO/('standard_'+key+'.glb'),data,PAL)
for (name,idx),data in sorted(bins.items()):
    data=clear_faces(data,grids[name])
    fn='se_%s_%03d.glb'%(name,idx)
    print(fn,len(data),flush=True)
    tris=write_glb(ST/fn,data,PAL)
    bounds=list(zip(*(v for vs,_,_ in data for v in vs)))
    manifest['sections'].append(dict(file=fn,terminal='SE_'+name.title(),origin=[0,0,0],min=xyz(list(map(min,bounds))),max=xyz(list(map(max,bounds))),triangles=tris))
(ST/'manifest.json').write_text(json.dumps(manifest,indent=2)+'\n',encoding='utf-8')
COL.write_text(json.dumps(coll,separators=(',',':'))+'\n',encoding='utf-8')
