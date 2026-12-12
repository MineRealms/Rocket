"""Build P-01 / LP-0 sources without touching an interactive Blender session.

blender --background --factory-startup --python tools/build_p01_assets.py -- --render
Geometry authoring: Blender Z up, metres. OBJ: (x,z,y), reverse winding;
Assimp's established Z reflection yields Minecraft (x,z,-y).
"""
from pathlib import Path
from collections import Counter
import json
import math
import struct
import sys
import zlib

sys.path.insert(0, str(Path(__file__).resolve().parent))
from surface_grain import albedo_png, planar_uv

ROOT = Path(__file__).resolve().parents[1]
ART = ROOT / 'art/spacecraft/proto'
OUT = ROOT / 'forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra/spacecraft/proto'
PARTS = {}
ORIGINS = {'p01_propulsion': (0, 0, 0), 'p01_tank': (0, 0, 3.0),
           'p01_interstage': (0, 0, 13.6), 'p01_instrument_return': (0, 0, 14.2),
           'p01_parachute_cover': (0, 0, 16.4), 'p01_recovery_parachute': (0, 0, 18.5),
           'lp0_base': (0, 0, 0), 'lp0_guide': (2.35, 0, 3),
           'lp0_support_left': (-1.8, 0, 3.2), 'lp0_support_right': (1.8, 0, 3.2),
           'lp0_umbilical': (3.5, .8, 4.5), 'lp0_services': (0, 0, 0)}
COLORS = {'ceramic': (.83,.87,.86), 'carbon': (.045,.061,.066),
          'alloy': (.43,.51,.54), 'orange': (.89,.28,.08),
          'glass': (.08,.31,.37), 'concrete': (.30,.34,.35),
          'yellow': (.94,.66,.12), 'fuel': (.65,.36,.12),
          'oxygen': (.16,.54,.66), 'screen': (.05,.20,.17),
          'cloth': (.88,.90,.85), 'refractory': (.20,.23,.24)}
SURFACES = {
    'alloy': 'metal', 'carbon': 'carbon', 'ceramic': 'ceramic',
    'concrete': 'mineral', 'refractory': 'mineral', 'cloth': 'fabric',
}


def mesh(part, name, verts, faces, mat='alloy', collision='solid', hidden=False):
    PARTS.setdefault(part, []).append(dict(name=name, verts=verts, faces=faces,
        material=mat, collision=collision, hidden=hidden))


def box(part, name, center, size, mat='alloy'):
    verts=[tuple(center[i]+size[i]*p[i]/2 for i in range(3))
           for p in [(-1,-1,-1),(1,-1,-1),(1,1,-1),(-1,1,-1),
                     (-1,-1,1),(1,-1,1),(1,1,1),(-1,1,1)]]
    mesh(part,name,verts,[(0,3,2,1),(4,5,6,7),(0,1,5,4),(1,2,6,5),(2,3,7,6),(3,0,4,7)],mat)


def square(part,name,z0,z1,r0,r1,mat='ceramic'):
    # Broad planar square walls with narrow manufactured edge chamfers.
    def ring(r,z):
        c=min(.085,r*.3)
        return [(x,y,z) for x,y in [(-r+c,-r),(r-c,-r),(r,-r+c),(r,r-c),
                (r-c,r),(-r+c,r),(-r,r-c),(-r,-r+c)]]
    verts=ring(r0,z0)+ring(r1,z1)
    faces=[tuple(reversed(range(8))),tuple(range(8,16))]
    faces += [(i,(i+1)%8,(i+1)%8+8,i+8) for i in range(8)]
    mesh(part,name,verts,faces,mat)


def beam(part,name,a,b,width,mat='alloy'):
    d=[b[i]-a[i] for i in range(3)]; length=math.sqrt(sum(v*v for v in d));d=[v/length for v in d]
    t=(0,0,1) if abs(d[2])<.9 else (0,1,0)
    u=[d[1]*t[2]-d[2]*t[1],d[2]*t[0]-d[0]*t[2],d[0]*t[1]-d[1]*t[0]]
    l=math.sqrt(sum(v*v for v in u));u=[v/l*width/2 for v in u]
    v=[d[1]*u[2]-d[2]*u[1],d[2]*u[0]-d[0]*u[2],d[0]*u[1]-d[1]*u[0]]
    pts=[tuple(p[i]+s*u[i]+q*v[i] for i in range(3)) for p in (a,b) for s,q in [(-1,-1),(1,-1),(1,1),(-1,1)]]
    mesh(part,name,pts,[(0,3,2,1),(4,5,6,7),(0,1,5,4),(1,2,6,5),(2,3,7,6),(3,0,4,7)],mat)


def tube(part,name,stations,mat='alloy',segments=16,inner=None):
    verts=[(r*math.cos(k*math.tau/segments),r*math.sin(k*math.tau/segments),z)
           for z,r in stations for k in range(segments)]
    faces=[]
    for j in range(len(stations)-1):
        for i in range(segments):
            a=j*segments+i;b=j*segments+(i+1)%segments
            faces.append((a,b,b+segments,a+segments))
    if inner:
        offset=len(verts)
        verts += [(r*math.cos(k*math.tau/segments),r*math.sin(k*math.tau/segments),z)
                  for z,r in inner for k in range(segments)]
        for j in range(len(inner)-1):
            for i in range(segments):
                a=offset+j*segments+i;b=offset+j*segments+(i+1)%segments
                faces.append((a,a+segments,b+segments,b))
        for i in range(segments):
            n=(i+1)%segments
            faces.append((i,offset+i,offset+n,n))
        # Both throat faces are closed, leaving only the visible bell cavity.
        faces += [tuple(range((len(stations)-1)*segments,len(stations)*segments)),
                  tuple(reversed(range(offset+(len(inner)-1)*segments,len(verts))))]
    else:
        faces += [tuple(reversed(range(segments))),tuple(range(len(verts)-segments,len(verts)))]
    mesh(part,name,verts,faces,mat)


def rocket():
    p='p01_propulsion'
    tube(p,'nozzle_double_wall',[(0,.83),(.48,.67),(1.12,.28),(1.48,.25)],inner=[(0,.76),(.48,.60),(1.12,.22),(1.43,.18)])
    tube(p,'closed_thrust_chamber',[(1.45,.27),(2.12,.36),(2.38,.31)],'carbon')
    box(p,'thrust_mount',(0,0,2.65),(2.7,2.7,.28),'carbon')
    for x in (-1,1):
        beam(p,'engine_strut_'+str(x),(x*1.2,0,2.75),(x*.4,0,1.85),.17)
        beam(p,'feed_riser_'+str(x),(x*.75,.6,2.91),(x*.75,.6,1.85),.13,'fuel' if x<0 else 'oxygen')
        beam(p,'feed_elbow_'+str(x),(x*.75,.6,1.85),(x*.28,.1,1.85),.13)
    square(p,'aft_engine_housing',2.4,3.0,1.5,1.5)
    # Each pressure vessel includes its own end caps; no open tank buckets.
    square('p01_tank','fuel_pressure_vessel',3.02,8.2,1.5,1.5)
    square('p01_tank','oxidizer_pressure_vessel',8.22,13.58,1.5,1.5)
    for z in (3.2,8.2,13.35):
        for side in (-1,1):
            box('p01_tank','collar_x_'+str((z,side)),(side*1.508,0,z),(.035,2.82,.12),'alloy')
            box('p01_tank','collar_y_'+str((z,side)),(0,side*1.508,z),(2.82,.035,.12),'alloy')
    for side in (-1,1):
        box('p01_tank','roll_reference_'+str(side),(side*.95,-1.508,11),(.22,.035,3.7),'carbon')
        box('p01_tank','orange_identifier_'+str(side),(0,side*1.512,6.1),(1.35,.04,.45),'orange')
    for z in (3.8,8.6):
        box('p01_tank','fill_socket_'+str(z),(1.53,.8,z),(.12,.30,.30),'carbon')
    for side in (-1,1):
        box(p,'launch_shoe_'+str(side),(side*1.46,0,2.7),(.18,.48,.32),'alloy')
        verts=[(-1.48,-.09,2.9),(-1.48,-.09,5.5),(-2.12,-.09,2.9),
               (-1.48,.09,2.9),(-1.48,.09,5.5),(-2.12,.09,2.9)]
        if side>0:verts=[(-x,-y,z) for x,y,z in verts]
        mesh(p,'solid_fin_'+str(side),verts,[(0,1,2),(3,5,4),(0,3,4,1),(1,4,5,2),(2,5,3,0)],'carbon')
    square('p01_interstage','closed_separation_adapter',13.6,14.18,1.5,1.24,'carbon')
    for x in (-1,1):
        for y in (-1,1):box('p01_interstage','release_lock_'+str((x,y)),(x*1.18,y*1.18,13.95),(.19,.19,.30),'orange')
    p='p01_instrument_return'
    box(p,'closed_recovery_heatshield',(0,0,14.29),(2.48,2.48,.18),'carbon')
    # Side walls frame genuine sealed instrument windows and a usable cavity.
    box(p,'rear_wall',(0,1.15,15.32),(2.48,.18,1.88))
    for x in (-1,1):box(p,'side_wall_'+str(x),(x*1.15,0,15.32),(.18,2.12,1.88),'ceramic')
    box(p,'window_sill',(0,-1.15,14.76),(2.48,.18,.76),'ceramic')
    box(p,'window_header',(0,-1.15,16.01),(2.48,.18,.50),'ceramic')
    for x in (-1,1):box(p,'window_jamb_'+str(x),(x*1.005,-1.15,15.45),(.47,.18,.62),'ceramic')
    box(p,'sealed_telemetry_window',(0,-1.15,15.45),(1.54,.18,.62),'glass')
    box(p,'closed_parachute_bulkhead',(0,0,16.32),(2.48,2.48,.12),'alloy')
    box(p,'instrument_deck',(0,0,14.6),(1.8,1.8,.16),'alloy')
    box(p,'flight_computer',(0,.15,14.93),(.86,.75,.5),'carbon')
    box(p,'telemetry_display',(0,-.235,14.95),(.62,.025,.29),'screen')
    square('p01_parachute_cover','sealed_pyramidal_nose',16.4,17.85,1.24,.12)
    square('p01_parachute_cover','nose_terminal',17.85,18,.12,.04,'orange')
    # Recovery geometry is independently named and excluded from launch exports.
    tube('p01_recovery_parachute','packed_main_canopy',[(18.5,2.8),(19.5,2.2),(20,.5)],'cloth',16)
    for i in range(8):
        a=i*math.tau/8
        beam('p01_recovery_parachute','suspension_'+str(i),(0,0,16.4),(2.8*math.cos(a),2.8*math.sin(a),18.5),.025,'cloth')
    for item in PARTS['p01_recovery_parachute']:item['hidden']=True;item['collision']='none'


def pad():
    p='lp0_base'
    box(p,'west_closed_mass',(-3.05,0,1.5),(2.9,9,3),'concrete')
    box(p,'east_closed_mass',(3.05,0,1.5),(2.9,9,3),'concrete')
    box(p,'front_closed_mass',(0,-3.15,1.5),(3.2,2.7,3),'concrete')
    # Wedge remains solid; the open channel above it must use surface fitting.
    verts=[(-1.6,-1.8,0),(1.6,-1.8,0),(1.6,4.5,0),(-1.6,4.5,0),
           (-1.6,-1.8,2.3),(1.6,-1.8,2.3),(1.6,4.5,.35),(-1.6,4.5,.35)]
    mesh(p,'solid_sloped_flame_deflector',verts,[(0,3,2,1),(4,5,6,7),(0,1,5,4),(1,2,6,5),(2,3,7,6),(3,0,4,7)],'refractory')
    for x in (-1.7,1.7):
        box(p,'trench_edge_'+str(x),(x,1.35,2.85),(.2,6.3,.3),'yellow')
    for x in (-3.2,3.2):
        for y in (-3.1,3.1):box(p,'deck_plate_'+str((x,y)),(x,y,3.015),(1.8,2.2,.03),'alloy')
    for x in (-1,1):
        p='lp0_support_left' if x<0 else 'lp0_support_right'
        box(p,'hold_down_pedestal',(x*1.94,0,3.7),(.64,.86,1.4),'alloy')
        box(p,'retracting_clamp',(x*1.62,0,5.95),(.3,.50,.32),'orange')
        beam(p,'support_stem',(x*1.94,0,4.3),(x*1.94,0,5.95),.24)
        beam(p,'clamp_slide',(x*1.94,0,5.95),(x*1.62,0,5.95),.16,'carbon')
    p='lp0_guide'
    for y in (-.35,.35):
        beam(p,'tilt_guide_'+str(y),(2.35,y,3.2),(2.35,y,10.9),.16)
    for z in (3.5,5.4,7.3,9.2,10.8):beam(p,'guide_tie_'+str(z),(2.35,-.35,z),(2.35,.35,z),.10)
    beam(p,'rail_brace',(3.9,0,3),(2.35,0,7.5),.16,'carbon')
    box(p,'pitch_pivot',(2.35,0,3.2),(.65,1,.32),'orange')
    p='lp0_umbilical'
    # Two telescopic sleeves terminate exactly at the rocket fill sockets.
    for z,mat,y in ((7.05,'fuel',.52),(11.85,'oxygen',1.08)):
        beam('lp0_services',mat+'_ground_feed',(4.1,y,3.18),(3.5,y,3.18),.14,mat)
        beam('lp0_services',mat+'_riser',(3.5,y,3.18),(3.5,y,z),.14,mat)
        beam('lp0_services',mat+'_elbow',(3.5,y,z),(3.5,.8,z),.14,mat)
        beam(p,mat+'_outer_sleeve',(3.5,.8,z),(2.45,.8,z),.19,'carbon')
        beam(p,mat+'_inner_pipe',(2.45,.8,z),(1.59,.8,z),.12,mat)
        box(p,mat+'_coupler',(1.59,.8,z),(.16,.29,.29),'alloy')
    p='lp0_services'
    box(p,'ground_telemetry_cabinet',(-3.5,-2.9,3.65),(1.05,.7,1.3),'ceramic')
    box(p,'telemetry_screen',(-3.5,-3.263,3.87),(.72,.028,.37),'screen')
    for i,mat in enumerate(('screen','fuel','oxygen','yellow')):
        box(p,'sidewall_interface_'+str(i),(-2.7+i*.84,-4.51,1.58),(.62,.06,.76),'carbon')
        box(p,'interface_indicator_'+str(i),(-2.7+i*.84,-4.55,1.78),(.40,.04,.14),mat)
    beam(p,'telemetry_conduit',(-3.5,-2.9,3.02),(-3.5,.8,3.02),.10,'carbon')
    beam(p,'telemetry_to_rail',(-3.5,.8,3.02),(3.5,.8,3.02),.10,'carbon')


def tex_png(path,color):
    if path.stem in SURFACES:
        albedo_png(path, color, SURFACES[path.stem])
        return
    rows=[]
    for y in range(128):
        row=bytearray()
        for x in range(128):
            grain=((x*13+y*29)%17-8)/1500
            edge=-.055 if x<2 or y<2 or x>125 or y>125 else 0
            rivet=-.22 if any((x-a)**2+(y-b)**2<4 for a in (7,120) for b in (7,120)) else 0
            row.extend(max(0,min(255,round((c+grain+edge+rivet)*255))) for c in color)
        rows.append(b'\0'+bytes(row))
    def chunk(t,d):return struct.pack('>I',len(d))+t+d+struct.pack('>I',zlib.crc32(t+d)&0xffffffff)
    path.write_bytes(b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>2I5B',128,128,8,2,0,0,0))+chunk(b'IDAT',zlib.compress(b''.join(rows)))+chunk(b'IEND',b''))


def normal(verts,face):
    a,b,c=[verts[i] for i in face[:3]];u=[b[i]-a[i] for i in range(3)];v=[c[i]-a[i] for i in range(3)]
    n=[u[1]*v[2]-u[2]*v[1],u[2]*v[0]-u[0]*v[2],u[0]*v[1]-u[1]*v[0]]
    length=math.sqrt(sum(x*x for x in n));return [x/length for x in n]


def face_uv(verts, face, mat, ground):
    if ground and mat in SURFACES:
        direction = normal(verts, face)
        return [planar_uv(verts[index], direction) for index in face]
    return [((.03,.97,.97,.03)[j%4],(.03,.03,.97,.97)[j%4]) for j in range(len(face))]


def export_obj(path,pieces,origin=(0,0,0),*,ground=False):
    lines=['# P01 metre units; OBJ Y up; existing Assimp Z reflection contract','mtllib proto.mtl'];vi=ti=ni=0
    for item in pieces:
        lines += ['o '+item['name'],'usemtl '+item['material']]
        for x,y,z in item['verts']:lines.append('v %.6f %.6f %.6f'%(x-origin[0],z-origin[2],y-origin[1]))
        for face in item['faces']:
            n=normal(item['verts'],face);lines.append('vn %.6f %.6f %.6f'%(n[0],n[2],n[1]));ni+=1
            for uv in face_uv(item['verts'], face, item['material'], ground):lines.append('vt %.6f %.6f'%uv)
            lines.append('f '+' '.join(f'{vi+i+1}/{ti+j+1}/{ni}' for j,i in reversed(list(enumerate(face)))))
            ti+=len(face)
        vi+=len(item['verts'])
    path.write_text('\n'.join(lines)+'\n',encoding='ascii')


def export():
    ART.mkdir(parents=True,exist_ok=True);OUT.mkdir(parents=True,exist_ok=True)
    rocket();pad();manifest=[]
    for name,color in COLORS.items():tex_png(OUT/(name+'.png'),color)
    mtl=[]
    for name in COLORS:mtl += ['newmtl '+name,'Kd 1 1 1','Ks .15 .15 .15','Ns 32','illum 2','map_Kd '+name+'.png','']
    (OUT/'proto.mtl').write_text('\n'.join(mtl),encoding='ascii')
    for part,pieces in PARTS.items():
        origin=ORIGINS[part];export_obj(OUT/(part+'.obj'),pieces,origin,ground=part.startswith('lp0_'))
        boundary=0;volume=0;mesh_validation=[]
        for p in pieces:
            edges=Counter(tuple(sorted((a,b))) for f in p['faces'] for a,b in zip(f,f[1:]+f[:1]))
            boundary+=sum(c!=2 for c in edges.values())
            object_volume=0
            for f in p['faces']:
                a=p['verts'][f[0]]
                for k in range(1,len(f)-1):
                    b,c=[p['verts'][i] for i in (f[k],f[k+1])]
                    object_volume+=sum(a[i]*(b[(i+1)%3]*c[(i+2)%3]-b[(i+2)%3]*c[(i+1)%3]) for i in range(3))/6
            assert object_volume>0,(p['name'],object_volume)
            volume+=object_volume
            mesh_validation.append(dict(name=p['name'],boundary_errors=sum(c!=2 for c in edges.values()),
                positive_signed_volume=round(object_volume,8),uv=True,explicit_obj_normals=True))
        assert boundary==0,(part,boundary)
        assert volume>0,(part,volume)
        pts=[v for p in pieces for v in p['verts']]
        manifest.append(dict(id=part,obj=part+'.obj',origin_blender=list(origin),
            origin_minecraft=[origin[0],origin[2],-origin[1]],parent='p01' if part.startswith('p01') else 'lp0',
            triangles=sum(len(f)-2 for p in pieces for f in p['faces']),
            bounds_blender=[[min(v[i] for v in pts) for i in range(3)],[max(v[i] for v in pts) for i in range(3)]],
            collision='none' if part=='p01_recovery_parachute' else 'surface' if part in ('lp0_base','p01_instrument_return','lp0_guide','lp0_umbilical') else 'solid',
            closed_mesh_edge_errors=boundary,signed_volume=round(volume,6),hidden=pieces[0]['hidden'],
            objects=[p['name'] for p in pieces],mesh_validation=mesh_validation))
    for prefix,name in [('p01','p01_assembled'),('lp0','lp0_assembled')]:
        export_obj(OUT/(name+'.obj'),[p for part,pieces in PARTS.items() if part.startswith(prefix) for p in pieces if not p['hidden']],ground=prefix=='lp0')
    flight=sum(p['triangles'] for p in manifest if p['id'].startswith('p01') and not p['hidden'])
    ground=sum(p['triangles'] for p in manifest if p['id'].startswith('lp0'))
    assert flight<=2500 and ground<=6000
    contract=dict(schema=1,technology_tier='HV',units='metres / Minecraft blocks',parts=manifest,
        coordinates='Blender (x,y,z) -> OBJ (x,z,y), reversed winding; existing Assimp Z reflection -> MC (x,z,-y)',
        obj_coordinates='Each part is rebased by its listed origin; assembled OBJ uses rocket foot / pad base origin',
        assembly={'rocket_foot_minecraft':[0,3.25,0],'pad_base_minecraft':[0,0,0]},
        seams=[{'lower':'p01_propulsion','upper':'p01_tank','height':3.01,'gap':.02},
               {'lower':'p01_tank','upper':'p01_interstage','height':13.59,'gap':.02},
               {'lower':'p01_interstage','upper':'p01_instrument_return','height':14.19,'gap':.02},
               {'lower':'p01_instrument_return','upper':'p01_parachute_cover','height':16.39,'gap':.02}],
        hardpoints={'engine_exit':{'position':[0,0,0],'direction':[0,-1,0],'radius':.76},
                    'return_attach':[0,14.2,0],'main_chute_attach':[0,16.4,0],
                    'fuel_port':[1.59,3.8,-.8],'oxygen_port':[1.59,8.6,-.8]},
        animation={'lp0_umbilical':{'translation_minecraft':[1.3,0,0]},
                   'lp0_support_left':{'translation_minecraft':[-.45,0,0]},
                   'lp0_support_right':{'translation_minecraft':[.45,0,0]},
                   'lp0_guide':{'pivot_minecraft':[2.35,3.2,0],'axis_minecraft':[0,0,1],'pitch_degrees':8}},
        collision_note='Closed primitives validated individually. Use surface for the complete LP0 channel and return cavity; fit closed solid children separately. Runtime fitting remains unverified.',
        lod='LOD0 only; no runtime loader integration in this asset batch',
        triangles={'p01_flight':flight,'p01_recovery':sum(p['triangles'] for p in manifest if p['hidden']),'lp0':ground})
    for target in (ART/'asset_manifest.json',OUT/'manifest.json'):target.write_text(json.dumps(contract,indent=2)+'\n',encoding='ascii')
    print(json.dumps(contract['triangles']));return contract


def blender_source(contract):
    import bpy
    from mathutils import Vector
    bpy.ops.object.select_all(action='SELECT');bpy.ops.object.delete(use_global=False)
    scene=bpy.context.scene;scene.name='P01_LP0_ASSEMBLY'
    mats={}
    for name,color in COLORS.items():
        mat=bpy.data.materials.new(name);mat.use_nodes=True;mat.diffuse_color=(*color,1)
        bs=mat.node_tree.nodes.get('Principled BSDF');bs.inputs['Metallic'].default_value=.65 if name=='alloy' else .05
        bs.inputs['Roughness'].default_value=.42 if name=='alloy' else .68
        tex=mat.node_tree.nodes.new('ShaderNodeTexImage');tex.image=bpy.data.images.load(str(OUT/(name+'.png')));tex.image.pack()
        mat.node_tree.links.new(tex.outputs['Color'],bs.inputs['Base Color']);mats[name]=mat
    pivots={}
    for part,pieces in PARTS.items():
        col=bpy.data.collections.new(part);scene.collection.children.link(col)
        pivot=bpy.data.objects.new(part+'_ROOT',None);col.objects.link(pivot);pivots[part]=pivot
        origin=Vector(ORIGINS[part]);pivot.location=origin+Vector((0,0,3.25 if part.startswith('p01') else 0))
        pivot['part_id']=part;pivot['obj_resource']='immersiveastra:spacecraft/proto/'+part+'.obj'
        for item in pieces:
            me=bpy.data.meshes.new(item['name']);me.from_pydata([Vector(p)-origin for p in item['verts']],[],item['faces']);me.update()
            me.materials.append(mats[item['material']]);uv=me.uv_layers.new(name='UVMap')
            for poly in me.polygons:
                for li, coord in zip(poly.loop_indices, face_uv(item['verts'], item['faces'][poly.index], item['material'], part.startswith('lp0_'))):
                    uv.data[li].uv=coord
            ob=bpy.data.objects.new(item['name'],me);col.objects.link(ob);ob.parent=pivot;ob.hide_render=item['hidden'];ob.hide_set(item['hidden'])
            ob['collision_strategy']=item['collision']
    for part,pivot in pivots.items():
        pivot.keyframe_insert(data_path='location',frame=1)
        if part.startswith('p01'):
            pivot.location.x += {'p01_propulsion':-5,'p01_tank':0,'p01_interstage':4,'p01_instrument_return':7,'p01_parachute_cover':10,'p01_recovery_parachute':0}[part]
        pivot.keyframe_insert(data_path='location',frame=80)
    scene.frame_end=80;scene.frame_set(1)
    scene.world.use_nodes=True;scene.world.node_tree.nodes['Background'].inputs['Color'].default_value=(.14,.17,.18,1);scene.world.node_tree.nodes['Background'].inputs['Strength'].default_value=.5
    for name,loc,power,size in [('key',(10,-14,25),4600,12),('fill',(-12,-4,16),2400,10),('rim',(3,8,19),3500,8)]:
        d=bpy.data.lights.new(name,'AREA');d.energy=power;d.shape='DISK';d.size=size
        ob=bpy.data.objects.new(name,d);scene.collection.objects.link(ob);ob.location=loc;ob.rotation_euler=(Vector((0,0,10))-ob.location).to_track_quat('-Z','Y').to_euler()
    cameras={}
    for name,loc,target,scale in [('assembly',(29,-37,27),(0,0,11),27),('pad_detail',(15,-18,14),(0,0,5.5),14),('separation',(30,-45,27),(2,0,12),29)]:
        d=bpy.data.cameras.new(name);d.type='ORTHO';d.ortho_scale=scale
        ob=bpy.data.objects.new(name,d);scene.collection.objects.link(ob);ob.location=loc;ob.rotation_euler=(Vector(target)-ob.location).to_track_quat('-Z','Y').to_euler();cameras[name]=ob
    scene.camera=cameras['assembly'];scene.render.engine='CYCLES';scene.cycles.samples=24
    scene.render.resolution_x=1100;scene.render.resolution_y=1250;scene.render.resolution_percentage=100
    scene.view_settings.view_transform='AgX';scene.render.image_settings.file_format='PNG'
    for screen in bpy.data.screens:
        for area in screen.areas:
            if area.type=='VIEW_3D':area.spaces.active.region_3d.view_distance=32;area.spaces.active.region_3d.view_location=(0,0,11)
    bpy.context.preferences.filepaths.save_version=0
    bpy.ops.wm.save_as_mainfile(filepath=str(ART/'p01_proto.blend'))
    if '--render' in sys.argv:
        for name,camera in cameras.items():
            scene.frame_set(80 if name=='separation' else 1);scene.camera=camera;scene.render.filepath=str(ART/(name+'.png'));bpy.ops.render.render(write_still=True)
        scene.frame_set(1);scene.camera=cameras['assembly']


if __name__=='__main__':
    manifest=export()
    try:import bpy
    except ImportError:pass
    else:blender_source(manifest)
