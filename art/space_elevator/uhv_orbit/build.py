from pathlib import Path

_entry = __file__
OSRC = Path(_entry).resolve().parent
_src = OSRC.parent / 'uhv' / 'build.py'
_prefix = _src.read_text(encoding='utf-8-sig')
_prefix = _prefix[:_prefix.index('for _part in (')]
try:
    __file__ = str(_src)
    exec(compile(_prefix, str(_src), 'exec'), globals())
finally:
    __file__ = _entry

scene.name = 'TITAN / KEPLER - UHV Orbital Terminal'

for _key, _hex, _metal, _rough in (
    ('cell',   '234682', .50, .36),
    ('wafer',  '648FC4', .42, .32),
    ('foil',   'CE963D', .78, .34),
    ('chalk',  'E4E2D9', .12, .56),
    ('carbon', '303944', .28, .62),
):
    _mat(_key, _hex, _metal, _rough)

LANES = [
    (1, -17, -14, 1),
    (0,  17, -14, 2),
    (0, -17, -48, 3),
    (3,  17, -14, 4),
    (3, -17, -14, 5),
    (2,  17, -14, 6),
    (2, -17, -14, 7),
    (1,  17, -72, 8),
]

_bp = HERE / 'blocks.py'
_code = _bp.read_text(encoding='utf-8-sig')
_a = _code.index('    mapping = {')
_z = _code.index('    cap_materials = ', _a)
_code = _code[:_a] + _code[_z:]

_a = _code.index('    for filename in (')
_z = _code.index('    new_count = ', _a)
_code = _code[:_a] + '''
    _shafts = set()
    for _u in (-1, 0):
        for _v in (87, 88):
            _x, _y = _u, _v
            for _i in range(4):
                _shafts.update((_x, _y, _h) for _h in range(52))
                _x, _y = _y, -1 - _x

    for _folder, _files in (
        (OSRC, ('shell', 'frames', 'wings', 'plant', 'boarding', 'inside', 'land', 'hall', 'roof', 'hab', 'supplemental')),
        (HERE, ('cars', 'interiors')),
    ):
        for filename in _files:
            _before = len(blocks)
            g(filename)
            _path = _folder / (filename + '.py')
            _module = _path.read_text(encoding='utf-8-sig')
            if filename == 'cars':
                _module = _module.replace('Z==30', 'Z==-14')
            exec(compile(_module, str(_path), 'exec'), dict(globals(), G=G))
            flush()
            for _xyz in _shafts:
                blocks.pop(_xyz, None)
            module_counts[filename] = len(blocks) - _before

''' + _code[_z:]

try:
    __file__ = str(_bp)
    exec(compile(_code, str(_bp), 'exec'), globals())
finally:
    __file__ = _entry

for _name in ('surfaces', 'glb', 'preview_materials'):
    _run_file(ROOT / (_name + '.py'), globals())

preview_surfaces()
_run_file(OSRC / 'stage.py', globals())
_run_file(OSRC / 'world.py', globals())

_views = list(cams.values()) if isinstance(cams, dict) else list(cams)
scene.timeline_markers.clear()
scene.frame_start = 1
scene.frame_end = max(1, len(_views))

for _frame, _cam in enumerate(_views, 1):
    if isinstance(_cam, (tuple, list)):
        _cam = next((_o for _o in _cam
                     if getattr(_o, 'type', None) == 'CAMERA'), _cam[-1])
    if isinstance(_cam, str):
        _cam = bpy.data.objects[_cam]
    _marker = scene.timeline_markers.new(_cam.name, frame=_frame)
    _marker.camera = _cam
    if _frame == 1:
        scene.camera = _cam

scene.frame_set(1)
for _screen in bpy.data.screens:
    for _area in _screen.areas:
        if _area.type != 'VIEW_3D':
            continue
        _space = _area.spaces.active
        _space.clip_end = 10000
        _space.camera = scene.camera
        _space.region_3d.view_perspective = 'CAMERA'
        _space.shading.type = 'SOLID'
        _space.shading.color_type = 'TEXTURE'
        _space.overlay.show_overlays = False

OUT.mkdir(parents=True, exist_ok=True)
bpy.ops.file.pack_all()
bpy.ops.wm.save_as_mainfile(filepath=str(OUT / 'Kepler.blend'))
