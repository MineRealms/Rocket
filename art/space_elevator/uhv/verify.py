"""Inspect the saved file without changing it. Run using Blender -b file.blend -P verify.py."""
import bpy, json
from mathutils import Vector
from collections import Counter
scene=bpy.context.scene
dg=bpy.context.evaluated_depsgraph_get()
stats=Counter()
for o in scene.objects:
    if o.type=='MESH':
        me=o.data
        stats['mesh_tri']+=len(me.loops)-2*len(me.polygons)
        stats['mesh_faces']+=len(me.polygons)
        if o.get('gt_grid'):
            stats['merged_gt_quads']+=len(me.polygons)
            assert me.uv_layers and len(me.uv_layers[0].data)==4*len(me.polygons)
    if o.type=='FONT':
        ev=o.evaluated_get(dg)
        me=ev.to_mesh()
        stats['font_tri']+=len(me.loops)-2*len(me.polygons)
        ev.to_mesh_clear()
stats['tris_with_text']=stats['mesh_tri']+stats['font_tri']
print('COUNTS',dict(stats))
print('GRID',scene.get('gt_blocks'),scene.get('gt_unit_faces'),scene.get('gt_new_by_type'),scene.get('gt_new_by_module'))
images=[im for im in bpy.data.images if im.source=='FILE' and im.users]
print('PACKED',len(images),[im.name for im in images if not im.packed_file])
assert all(im.packed_file for im in images)
assert stats['merged_gt_quads']==scene['gt_faces']
print('SHOTS',[(m.frame,m.camera.name) for m in scene.timeline_markers])
def P(i,u,v,h):
    x,y=((u,v),(v,-u),(-u,-v),(-v,u))[i]
    return Vector((x,y,h))
def check(label,i,a,b,required=False):
    p=P(i,*a)
    delta=P(i,*b)-p
    hit,loc,n,idx,obj,m=scene.ray_cast(dg,p,delta.normalized(),distance=delta.length)
    if hit!=required:
        print('ISSUE',label,i,a,b,obj.name if hit else 'AIR',tuple(round(x,2) for x in loc))
        stats['issues']+=1
    stats['rays']+=1
for i in range(4):
    u=-8+(.5,-.5,-.5,.5)[i]
    v=86+(.5,.5,-.5,-.5)[i]
    for offset in (-.27,0,.27):
        check('ladder',i,(u+offset,v-.10,.2),(u+offset,v-.10,34))
        for h in (32.38,33.68):
            check('entry',i,(u+offset,v-.10,h),(u+offset,71,h))
            check('aisle',i,(-17,71+offset,h),(17,71+offset,h))
            check('machine',i,(offset,80,h-32),(offset,51,h-32))
    for t in (-17,17):
        stop=50.55 if (i,t) in [(0,17),(1,17),(3,-17)] else 38
        for off in (-1.65,-.31,.31,1.65):
            for h in (32.25,33.62,33.89):
                check('boarding',i,(t+off,71,h),(t+off,stop,h))
            for z in range(70,int(stop),-1):
                check('floor',i,(t+off,z+.3,32.32),(t+off,z+.3,31.90),True)
print('RESULT',stats['rays'],stats['issues'])
assert not stats['issues']
