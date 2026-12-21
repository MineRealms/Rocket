# far.py
import sys
from pathlib import Path

sys.dont_write_bytecode = True
_here = Path(__file__).resolve().parent
_build = _here / 'build.py'
_blocks = _here / 'blocks.py'

_src = _build.read_text(encoding='utf-8-sig')
_blk = _blocks.read_text(encoding='utf-8-sig')

_i = _blk.index('for filename in (')
_j = _blk.index('):', _i) + 2
_blk = _blk.replace(
    _blk[_i:_j],
    "for filename in ('drive.py', 'ties.py', 'access.py'):",
    1,
)
_block_code = compile(_blk, str(_blocks), 'exec')

_patch = r'''
_far_original_box = _box
_far_original_s = s
_far_original_run = _run_file

def _run_file(path, namespace):
    if Path(path).resolve() == (HERE / 'blocks.py').resolve():
        exec(_far_block_code, namespace)
    else:
        _far_original_run(path, namespace)

def _box(_p, _d, _m, _v, _rot=None, _uv=False):
    a, d, L = sorted(abs(float(q)) for q in _d)
    if a < .00001:
        return

    # Preserve textured GregTech masses and their original UV mapping.
    if _uv:
        return _far_original_box(_p, _d, _m, 0.0, _rot, _uv)

    k = _far_density
    area = d * L
    light = _m in ('ice', 'amber', 'white', 'red')
    paint = _m in ('uv', 'ivory', 'gold', 'teal')

    # Structural members, diagonal grille blades and bridge supports.
    structural = (
        (a >= .475 and L >= 3.75) or
        (a >= .29 and L >= 7.5) or
        (a >= .19 and L >= 15) or
        (d >= .78 and L >= 6 and a >= .105)
    )

    # Main linear electromagnetic guideways and navigation lights.
    luminous = light and (
        (L >= 5.5 and d >= .075) or
        (L >= 2.4 * k and d >= .145) or
        (area >= .84 * k and d >= .42)
    )

    # Architectural silhouette, armor surfaces and large inset panels.
    shell = (
        (a >= .72 * k and d >= .85 * k and L >= 1.15 * k) or
        (area >= 5.4 * k and a >= .105 * k and d >= .85) or
        (area >= 13 * k and a >= .045 and d >= 1.35) or
        (paint and area >= 3.6 * k and d >= .65 and a >= .085) or
        (_m == 'glass' and area >= 2.8 * k and d >= .75)
    )

    if structural or luminous or shell:
        return _far_original_box(_p, _d, _m, 0.0, _rot, _uv)

def s(x, y, z, text, size, m, face='S'):
    if size < .62 * min(_far_density, 1.35):
        return
    if len(str(text)) > 22 and size < 1.05:
        return
    return _far_original_s(x, y, z, text, size, m, face)

def _far_fonts():
    for cu in bpy.data.curves:
        if isinstance(cu, bpy.types.TextCurve):
            cu.extrude = 0.0
            cu.bevel_depth = 0.0
            cu.bevel_resolution = 0
            cu.resolution_u = 1
            cu.render_resolution_u = 1
'''

def _replace(old, new):
    global _src
    if old not in _src:
        raise RuntimeError('Missing build.py anchor: ' + old)
    _src = _src.replace(old, new, 1)

_anchor = 'for _part in ('
_replace(_anchor, _patch + '\n' + _anchor)
_replace('preview_surfaces()', '_far_fonts()\npreview_surfaces()')
_replace(
    'scene.timeline_markers.clear()',
    '''_far_fonts()
cams = cams[:1]
scene.timeline_markers.clear()''',
)
_replace('UHV-Titan.blend', 'UHV-Titan-LOD.blend')

# Defer packing and saving until the final geometry pass.
_save_anchor = 'bpy.ops.file.pack_all()'
if _save_anchor not in _src:
    raise RuntimeError('Missing packing stage in build.py')

_body, _tail = _src.split(_save_anchor, 1)
_code = compile(_body, str(_build), 'exec')
_save = compile(_save_anchor + _tail, str(_build), 'exec')

def _triangles(ns):
    bpy = ns['bpy']
    bpy.context.view_layer.update()
    dg = bpy.context.evaluated_depsgraph_get()
    total = 0
    for ob in bpy.context.scene.objects:
        if ob.type not in {'MESH', 'FONT', 'CURVE'}:
            continue
        ev = ob.evaluated_get(dg)
        if ob.type == 'MESH':
            me = ev.data
            total += len(me.loops) - 2 * len(me.polygons)
        else:
            me = ev.to_mesh()
            if me is not None:
                total += len(me.loops) - 2 * len(me.polygons)
                ev.to_mesh_clear()
    return total

_density = 1.0
for _attempt in range(2):
    _ns = {
        '__name__': '__main__',
        '__file__': str(_build),
        '_far_block_code': _block_code,
        '_far_density': _density,
    }
    exec(_code, _ns)
    _tris = _triangles(_ns)
    print(f'[Titan LOD] triangles={_tris:,} density={_density:.3f}',
          flush=True)
    if _tris <= 68000 or _attempt == 1:
        break
    _density = min(2.4, max(1.18, (_tris / 60000) ** .85))
    del _ns

_ns['bpy'].context.preferences.filepaths.save_version = 0
exec(_save, _ns)
