"""Blender -b IA-IV-01.blend -P export.py. Bake rigid groups, leaving the capture stroke for runtime."""
import bpy,struct,json,math
from pathlib import Path
root=Path(__file__).resolve().parents[2]/'common/src/main/resources/assets/immersiveastra'
def xyz(p):return (p.x,p.z,-p.y)
scene=bpy.context.scene
scene.frame_set(155)
palette=[]
groups={}
data=[]
for o in sorted(scene.objects,key=lambda a:a.name):
    if o.type!='MESH' or o.users_collection[0].name[:2] not in {'22','23','24'}:continue
    parent=o.parent.name
    group=(1 if parent.startswith('Soft capture') else 2 if parent.startswith('Hydraulic extension') else
           3 if parent.startswith('Port clamp') else 4 if parent.startswith('Starboard clamp') else 5 if parent.startswith('Coolant') else 0)
    mat=o.active_material
    c=[round(255*min(1,max(0,x))**(1/2.2)) for x in mat.diffuse_color[:3]]
    color=[mat.name,*c]
    if color not in palette:palette.append(color)
    mesh=o.data
    normals=o.matrix_world.to_3x3().inverted().transposed()
    vertices=[tuple(round(1024*f) for f in xyz(o.matrix_world@v.co)) for v in mesh.vertices]
    for face in mesh.polygons:
        n=tuple(round(i*127) for i in xyz((normals@face.normal).normalized()))
        points=[vertices[i] for i in face.vertices]
        quads=[points] if len(points)==4 else [[points[0],points[i],points[i+1],points[i+1]] for i in range(1,len(points)-1)]
        for quad in quads:
            data.append(struct.pack('>BB3b12h',group,palette.index(color),*n,*(a for v in quad for a in v)))
            groups[group]=groups.get(group,0)+1
assert len(groups)==6 and len(palette)<16
out=root/'models/vessel/gantry.bin'
out.parent.mkdir(exist_ok=True,parents=True)
out.write_bytes(struct.pack('>I',len(data))+b''.join(data))
Path(__file__).with_name('palette.json').write_text(json.dumps(palette,indent=2)+'\n')
print('GANTRY',len(data),groups,palette)