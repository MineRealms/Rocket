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
assert len(scene.timeline_markers)==13
for n in range(1,14):
    scene.frame_set(n)
    assert scene.camera==next(m.camera for m in scene.timeline_markers if m.frame==n)
scene.frame_set(1)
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
    for off in (-.31,0,.31):
        check('shaft',i,(off,87.55,-11.7),(off,87.55,50.86))
        for h in (-12,26,49):
            for ht in (.24,1.66,1.86):
                check('access',i,(off,{-12:83,26:66,49:40}[h],h+ht),(off,87.55,h+ht))
                if h==26: check('hall',i,(-51,68+off,h+ht),(51,68+off,h+ht))
            for j in range({-12:82,26:66,49:40}[h],87):
                check('floor',i,(off,j+.5,h+.32),(off,j+.5,h-.15),True)
        for t in (-17,17):
            away=(i,t) in [(0,-17),(1,17)]
            stop=51 if away else 41
            for ht in (.24,1.66,1.86):
                check('door',i,(t+off,stop,ht-12),(t+off,83,ht-12))
                check('aisle',i,(t,83+off,ht-12),(0,83+off,ht-12))
            for j in range(stop,83):
                check('floor',i,(t+off,j+.5,-11.68),(t+off,j+.5,-12.17),True)
            if away: check('closed',i,(t+off,51,-10.4),(t+off,49,-10.4),True)
print('RESULT',stats['rays'],stats['issues'])
assert not stats['issues']
