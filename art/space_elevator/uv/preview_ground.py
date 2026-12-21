import bpy,math,sys,os
from pathlib import Path
from mathutils import Vector
ROOT=Path(__file__).resolve().parent
if not bpy.app.background: raise RuntimeError('Build in a fresh background Blender instance')
bpy.ops.wm.read_factory_settings(use_empty=True)
scene=bpy.context.scene
scene.name="UV | Railport 01"
def run_file(stem,ns):
    src=ROOT/(stem+'.py')
    exec(compile(src.read_text(encoding='utf-8-sig'),str(src),'exec'),ns)
run_file('style',globals())
run_file('adapter',globals())
for k in ('base','deck','rail','guard','patch'):
    if not (ROOT/(k+'.py')).exists(): continue
    run_file(k,globals().copy())
flush()
for source in ('surfaces','glb','preview_materials'): run_file(source,globals())
preview_surfaces()
cams=stage()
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
        sp.region_3d.view_location=(16.5,16.5,10)
        sp.region_3d.view_distance=53
        sp.region_3d.view_rotation=cams[0].rotation_euler.to_quaternion()
        sp.region_3d.view_perspective='CAMERA'
        sp.region_3d.view_camera_zoom=24
bpy.ops.file.pack_all()
scene['design']='UV / 33 x 33 / linear guides / odd passenger · even cargo'
scene['cameras']='Frames 1-4: terminal, modules, passenger, ascent'
scene['design_scope']='UV ground station including GT preview tiles'
bpy.context.preferences.filepaths.save_version=0
bpy.ops.wm.save_as_mainfile(filepath=str(Path(sys.argv[sys.argv.index('--')+1])/'UV-Railport.blend'),compress=True)
print('Built',len(scene.objects), 'meshes',len(bpy.data.meshes),'faces',sum(len(m.polygons) for m in bpy.data.meshes))
