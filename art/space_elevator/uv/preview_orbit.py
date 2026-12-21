"""Blender background only. Assemble UV orbit from its source parts and GT layout."""
import bpy,sys,math
from mathutils import Vector
from pathlib import Path
assert bpy.app.background
ROOT=Path(__file__).resolve().parent
OUT=Path(sys.argv[sys.argv.index('--')+1])
A=ROOT.parents[2]/'forge/src/main/resources/assets/immersiveastra/spacecraft/elevator'
bpy.ops.wm.read_factory_settings(use_empty=True)
scene=bpy.context.scene
scene.name='UV | Orbital Interchange'
def run(stem,ns):
    p=ROOT/(stem+'.py')
    exec(compile(p.read_text(encoding='utf-8-sig'),str(p),'exec'),ns)
for file in ['style','adapter','bridgeart']:run(file,globals())
g('GregTech | UV Orbital Terminal')
for x in range(25):
    for y in range(17):
        for z in range(7):
            if z in (0,6):m='case'
            elif (x,y,z)==(10,0,1):m='control'
            elif x in (0,24) or y in (0,16):
                if z<=3 and (abs(x-12)<=1 or abs(y-8)<=1):continue
                m='case'
            elif y in (6,10):
                if z<=3 and x%8 in (3,4,5):continue
                m='case'
            elif x in (8,16) and (y<6 or y>10):m='case'
            else:continue
            tile(x,y,z,m)
for file in ['orb','underside','stairs','crown']:run(file,globals().copy())
for kind,angle,pos in [('assembly',-1,(25,8.5,0)),('extraction',1,(0,8.5,0)),('mining',0,(12.5,17,0))]:
    topside(kind)
    current='module_'+kind
    def push(_,v,f,m): _add(v,f,m)
    industrial_shell(current,push)

    flush()
    for ob in _C.objects:
        ob.location=Vector(pos)+Vector((-angle*ob.location.y,angle*ob.location.x,ob.location.z) if angle else ob.location)
        ob.rotation_euler.z+=angle*math.pi/2
env=dict(globals(),EXPORT=True)
run('rail',env)
env['EXPORT']=False
for i,x in enumerate([7.5,13.5,19.5,25.5]):
    for d in (-1,1):
        lane=2*i+int(d==1)
        z=[-10,-40,-29,-10,-10,-19,-47,-32][lane]
        env['capsule'](x,d,z,'%02d'%(lane+1),z==-10 and d<0)
flush()
for key,group in _groups.items():
    if key in ('Outboard Load Frames','Open Transverse Trusses'):
        for ob in list(group.objects):bpy.data.objects.remove(ob,do_unlink=True)
    elif key.startswith(('Passenger ','Freight ')) or key=='Linear Motor Guides':
        for ob in group.objects:ob.location+=Vector((-4,-8,-115 if key=='Linear Motor Guides' else 0))
for source in ('surfaces','glb','preview_materials'): run(source,globals())
preview_surfaces()
cams=stage()
bpy.data.objects.remove(bpy.data.objects['Graphite Ground'],do_unlink=True)
for cam,(name,eye,target,lens) in zip(cams,light_coordinates()):
    cam.name=name
    cam.location=eye
    cam.rotation_euler=(Vector(target)-cam.location).to_track_quat('-Z','Y').to_euler()
    cam.data.lens=lens
bpy.context.view_layer.update()
scene.render.resolution_percentage=75
scene.cycles.samples=40
scene.render.image_settings.file_format='PNG'
scene.render.use_file_extension=True
scene.render.filepath='//UV-view.png'
for idx,cam in enumerate(cams):
    marker=scene.timeline_markers.new(cam.name,frame=idx+1)
    marker.camera=cam
scene.frame_end=len(cams)
scene.frame_set(1)
for screen in bpy.data.screens:
    for area in screen.areas:
        if area.type!='VIEW_3D': continue
        sp=area.spaces.active
        sp.clip_end=1800
        sp.overlay.show_overlays=False
        sp.shading.type='SOLID'
        sp.shading.color_type='TEXTURE'
        sp.shading.light='STUDIO'
        sp.shading.studio_light='paint.sl'
        sp.shading.show_cavity=True
        sp.shading.cavity_type='BOTH'
        sp.shading.curvature_ridge_factor=1.15
        sp.shading.curvature_valley_factor=1.35
        sp.region_3d.view_location=(12.5,8.5,0)
        sp.region_3d.view_distance=53
        sp.region_3d.view_rotation=cams[0].rotation_euler.to_quaternion()
        sp.region_3d.view_perspective='CAMERA'
        sp.region_3d.view_camera_zoom=24
bpy.ops.file.pack_all()
scene['design']='UV / 25 x 17 / linear guides / odd passenger · even cargo'
scene['cameras']='Frames 1-4: orbit, underdeck, passenger, industry'
scene['design_scope']='Preview with all three optional modules fitted'
bpy.context.preferences.filepaths.save_version=0
bpy.ops.wm.save_as_mainfile(filepath=str(OUT/'UV-Orbit.blend'),compress=True)
print('Built',len(scene.objects), 'meshes',len(bpy.data.meshes),'faces',sum(len(m.polygons) for m in bpy.data.meshes))
