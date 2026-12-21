import bpy, math, sys, os
from pathlib import Path
from mathutils import Vector

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent / 'uv'
OUT = Path(sys.argv[sys.argv.index('--') + 1]).expanduser().resolve()
OUT.mkdir(parents=True, exist_ok=True)

if not bpy.app.background:
    raise RuntimeError('This build must run in Blender background mode.')
bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene
scene.name = 'UHV Titan Space Elevator'
scene.unit_settings.system = 'METRIC'
scene.unit_settings.scale_length = 1.0

def _run_file(path, namespace):
    exec(compile(path.read_text(encoding='utf-8-sig'), str(path), 'exec'),
         namespace)

_run_file(ROOT / 'style.py', globals())
PAL['uv'] = ('D33D28', .32, .32, 0)
_run_file(ROOT / 'adapter.py', globals())

# TITAN LOW POLY OVERRIDES
_titan_box_original = _box
_titan_text_original = s

def _box(_p,_d,_m,_v,_rot=None,_uv=False):
    _d=tuple(_d)
    _v=_v if _v>=.15 and min(abs(t) for t in _d)>.8 else 0
    return _titan_box_original(_p,_d,_m,_v,_rot,_uv)

def c(x,y,z,r,depth,m,axis='Z',n=16):
    d=2*abs(r)
    dims={'X':(depth,d,d),'Y':(d,depth,d),'Z':(d,d,depth)}
    return _box((x,y,z),dims[axis],m,0)

def s(x,y,z,text,size,m,face='S'):
    curves=_D.curves
    before={t.as_pointer() for t in curves}
    result=_titan_text_original(x,y,z,text,size,m,face)
    for t in curves:
        if t.as_pointer() not in before and isinstance(t, bpy.types.TextCurve):
            t.extrude=0
            t.bevel_depth=0
            t.resolution_u=2
    return result


def _uhv_xyz(i, u, v, h):
    i %= 4
    if i == 0:
        return u, v, h
    if i == 1:
        return v, -u, h
    if i == 2:
        return -u, -v, h
    return -v, u, h

def B(i, u, v, h, du, dv, dh, m, f=.025):
    if i % 2:
        du, dv = dv, du
    return b(*_uhv_xyz(i, u, v, h), du, dv, dh, m, f)

def C(i, u, v, h, r, depth, m, axis='Z', n=16):
    if i % 2:
        axis = {'X': 'Y', 'Y': 'X', 'Z': 'Z'}[axis]
    return c(*_uhv_xyz(i, u, v, h), r, depth, m, axis, n)

def R(i, p1, p2, width, m):
    return rail(_uhv_xyz(i, *p1), _uhv_xyz(i, *p2), width, m)

def S(i, u, v, h, text, size, m):
    return s(*_uhv_xyz(i, u, v, h), text, size, m, 'NESW'[i % 4])

LANES = [
    (1, -17,  30, 1),
    (0,  17,  84, 2),
    (0, -17,  30, 3),
    (3,  17,  30, 4),
    (3, -17, 109, 5),
    (2,  17,  30, 6),
    (2, -17,  30, 7),
    (1,  17,  62, 8),
]

_run_file(HERE / 'greedy.py', globals())
_run_file(HERE / 'compact.py', globals())
for _part in ('blocks', 'core', 'tower', 'plant', 'deck', 'cars'):
    _path = HERE / (_part + '.py')
    if not _path.is_file():
        raise FileNotFoundError(f'Missing required build module: {_path}')
    _run_file(_path, globals().copy())
    if _part != 'blocks':
        flush()

for _module in ('surfaces.py', 'glb.py', 'preview_materials.py'):
    _run_file(ROOT / _module, globals())

preview_surfaces()
_run_file(HERE / 'stage.py', globals())

scene = bpy.context.scene
scene.timeline_markers.clear()
scene.frame_start = 1
scene.frame_end = len(cams)

for _frame, _cam in enumerate(cams, 1):
    _cam.data.clip_end = 3000.0
    _marker = scene.timeline_markers.new(_cam.name, frame=_frame)
    _marker.camera = _cam

scene.camera = cams[0]
scene.frame_set(1)
bpy.context.view_layer.update()

for _screen in bpy.data.screens:
    for _area in _screen.areas:
        if _area.type != 'VIEW_3D':
            continue
        _space = _area.spaces.active
        _space.shading.type = 'SOLID'
        _space.shading.light = 'STUDIO'
        _space.shading.color_type = 'TEXTURE'
        _space.overlay.show_overlays = False
        _space.clip_end = 3000.0
        _space.use_local_camera = False
        _space.camera = cams[0]
        if _space.region_3d:
            _space.region_3d.view_perspective = 'CAMERA'
            _space.region_3d.view_camera_offset = (0.0, 0.0)
            _space.region_3d.view_camera_zoom = 0.0

bpy.ops.file.pack_all()
bpy.ops.wm.save_as_mainfile(filepath=str(OUT / 'UHV-Titan.blend'))
