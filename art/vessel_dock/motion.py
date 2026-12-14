import bpy,sys
from pathlib import Path
sc=bpy.context.scene
sc.render.resolution_x=1024
sc.render.resolution_y=624
sc.render.fps=12
sc.cycles.samples=3
sc.cycles.max_bounces=3
sc.cycles.use_denoising=True
sc.cycles.use_adaptive_sampling=False
sc.render.use_persistent_data=True
sc.render.image_settings.file_format='PNG'
sc.render.image_settings.compression=8
try:
    prefs=bpy.context.preferences.addons['cycles'].preferences
    prefs.compute_device_type='OPTIX'
    prefs.get_devices()
    for dev in prefs.devices:dev.use=dev.type=='OPTIX'
    if any(dev.use for dev in prefs.devices):sc.cycles.device='GPU'
    print([(d.name,d.use) for d in prefs.devices],flush=True)
except Exception as exc:print(exc)
target=Path(sys.argv[-1]);target.mkdir(exist_ok=True,parents=True)
cams=[o for o in sc.objects if o.type=='CAMERA']
for n in range(84):
    t=n*2+1
    sc.frame_set(t)
    key='02' if n<39 else '05' if n<60 else '03' if n<74 else '01'
    sc.camera=next(c for c in cams if c.name.startswith(key))
    if key=='03':
        sc.camera.data.ortho_scale=9.7
        from mathutils import Vector
        sc.camera.location=Vector((-32,8,1.5))
        sc.camera.rotation_euler=(Vector((-3.35,6.7,0))-sc.camera.location).to_track_quat('-Z','Y').to_euler()
    p=target/f'{n:04}.png'
    if p.exists():continue
    sc.render.filepath=str(p)
    bpy.ops.render.render(write_still=True)
