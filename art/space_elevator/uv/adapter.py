import bpy as _bpy, math as _math
from mathutils import Vector as _V

_D=_bpy.data
_root=scene.collection
_C=_root
_groups={}
_buf={}
_mats={}
_font=_D.fonts.get('Bfont Regular') or next(iter(_D.fonts),None)


def _lin(_x):
    _x/=255
    return _x/12.92 if _x<=.04045 else ((_x+.055)/1.055)**2.4

def _mat(_k,_h,_metal=.38,_rough=.45,_emit=0,_tex=False):
    _m=_D.materials.new(_k)
    _mats[_k]=_m
    _rgba=tuple(_lin(_x) for _x in bytes.fromhex(_h.lstrip('#')))+(1,)
    _m.diffuse_color=_rgba
    _m.metallic=_metal
    _m.roughness=_rough
    _m.use_nodes=True
    _nt=_m.node_tree
    _bs=next(n for n in _nt.nodes if n.type=='BSDF_PRINCIPLED')
    _in=_bs.inputs
    _in['Base Color'].default_value=_rgba
    _in['Metallic'].default_value=_metal
    _in['Roughness'].default_value=_rough
    if _emit:
        _in['Emission Color'].default_value=_rgba
        _in['Emission Strength'].default_value=_emit
    if _tex and not globals().get("EXPORT"):
        _im=_D.images.load(str(ROOT/'textures'/(_k+'.png')),check_existing=True)
        _im.colorspace_settings.name='sRGB'
        _im.alpha_mode='NONE'
        _im.pack()
        _t=_nt.nodes.new('ShaderNodeTexImage')
        _t.image=_im
        _t.interpolation='Closest'
        _t.extension='EXTEND'
        _t.location=(-480,240)
        _nt.links.new(_t.outputs['Color'],_in['Base Color'])

for _k,_p in PAL.items():
    _mat(_k,*_p)
for _k,_h in dict(case='77658F',vent='384753',power='686B86',
                  port='627A88',control='687584',deck='53616E',
                  armor='85909C').items():
    _mat(_k,_h,_tex=True)

def g(_name):
    global _C
    if _name not in _groups:
        _groups[_name]=_D.collections.new(_name)
        _root.children.link(_groups[_name])
    _C=_groups[_name]

def _add(_vs,_fs,_m,_uv=False):
    _a,_f,_ids,_slots=_buf.setdefault((_C,_uv),([],[],[],{}))
    _off=len(_a)
    _a.extend(_vs)
    _f.extend(tuple(_off+_i for _i in _face) for _face in _fs)
    _ids.extend([_slots.setdefault(_m,len(_slots))]*len(_fs))

def flush():
    for (_col,_uv),(_vs,_fs,_ids,_slots) in _buf.items():
        _name=_col.name+(' | Tiles' if _uv else ' | Structure')
        _me=_D.meshes.new(_name)
        _me.from_pydata(_vs,[],_fs)
        for _k in _slots:
            _me.materials.append(_mats[_k])
        _me.polygons.foreach_set('material_index',_ids)
        if _uv:
            _layer=_me.uv_layers.new(name='UVMap',do_init=False)
            _layer.uv.foreach_set('vector',[0.,0.,1.,0.,1.,1.,0.,1.]*len(_fs))
        _me.update()
        _ob=_D.objects.new(_name,_me)
        _col.objects.link(_ob)
    _buf.clear()

_signs=[tuple(1 if _i&(1<<_j) else -1 for _j in range(3))
        for _i in range(8)]
_faces=((0,1,5,4),(1,3,7,5),(3,2,6,7),
        (2,0,4,6),(4,5,7,6),(2,3,1,0))

# 24-vertex chamfer topology
def _chamfer():
    _out=[]
    _edges={}
    for _axis,_face in zip((1,0,1,0,2,2),_faces):
        _a=8*_axis
        _out.append(tuple(_a+_i for _i in _face))
        for _i,_j in zip(_face,_face[1:]+_face[:1]):
            if (_j,_i) in _edges:
                _b=_edges[_j,_i]
                _out.append((_a+_j,_a+_i,_b+_i,_b+_j))
            else:
                _edges[_i,_j]=_a
    for _i in range(8):
        _t=(_i,_i+8,_i+16)
        _out.append(_t if _i.bit_count()%2 else _t[::-1])
    return _out

_bevel=_chamfer()

def _box(_p,_d,_m,_v,_rot=None,_uv=False):
    _d=tuple(abs(_x)*.5 for _x in _d)
    if min(_d)<1e-7:
        return
    _v=0 if globals().get("EXPORT") else max(0,min(_v,min(_d)*.98))
    _vs=[]
    for _a in range(3 if _v else 1):
        _dx,_dy,_dz=(_d[_j]-(_v if _j!=_a else 0) for _j in range(3))
        for _x,_y,_z in _signs:
            _q=(_x*_dx,_y*_dy,_z*_dz)
            if _rot is not None:
                _q=_rot@_V(_q)
            _vs.append((_p[0]+_q[0],_p[1]+_q[1],_p[2]+_q[2]))
    _add(_vs,_bevel if _v else _faces,_m,_uv)

def b(x,y,z,dx,dy,dz,m,v=.025):
    _box((x,y,z),(dx,dy,dz),m,v)

def rail(_a,_b,w,m):
    _a,_b=_V(_a),_V(_b)
    _d=_b-_a
    if _d.length>1e-6:
        _box((_a+_b)*.5,(w,w,_d.length),m,min(.018,w*.12),
             _d.to_track_quat('Z','Y'))

def tile(i,j,k,m):
    _box((i+.5,j+.5,k+.5),(1,1,1),m,0,_uv=True)

def c(x,y,z,r,depth,m,axis='Z',n=16):
    n=max(3,int(n))
    _a='ZYX'.index(axis)
    _vs=[]
    for _h in (-depth*.5,depth*.5):
        for _i in range(n):
            _t=_math.tau*_i/n
            _q=(r*_math.cos(_t),r*_math.sin(_t),_h)
            _u,_v,_w=_q[_a:]+_q[:_a]
            _vs.append((x+_u,y+_v,z+_w))
    _fs=[tuple(reversed(range(n))),tuple(range(n,2*n))]
    for _i in range(n):
        _j=(_i+1)%n
        _fs.append((_i,_j,n+_j,n+_i))
    _add(_vs,_fs,m)

def s(x,y,z,text,size,m,face='S'):
    _t=_D.curves.new(str(text),'FONT')
    if _font: _t.font=_font
    _t.body=str(text)
    _t.align_x='CENTER'
    _t.align_y='CENTER'
    _t.size=size
    _t.resolution_u=6
    _t.extrude=min(.002,size*.012)
    _t.materials.append(_mats[m])
    _o=_D.objects.new(str(text),_t)
    _o.location=(x,y,z)
    if face!='UP':
        _h=_math.pi*.5
        _o.rotation_euler=(_h,0,{'S':0,'E':1,'N':2,'W':-1}[face]*_h)
    _C.objects.link(_o)
