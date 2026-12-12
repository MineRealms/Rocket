"""HV L-10 / LP-1. Run with Blender --background --factory-startup --python this_file -- --render."""
from pathlib import Path
from collections import Counter
import importlib.util
import json
import math
import sys

ROOT=Path(__file__).resolve().parents[1]
spec=importlib.util.spec_from_file_location('p01_geometry',ROOT/'tools/build_p01_assets.py')
g=importlib.util.module_from_spec(spec);spec.loader.exec_module(g)
ART=ROOT/'art/spacecraft/light'
OUT=ROOT/'forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra/spacecraft/light'
ORIGINS={'l10_stage1':(0,0,0),'l10_stage2':(0,0,19.22),
         'l10_fairing_left':(0,0,29.02),'l10_fairing_right':(0,0,29.02),
         'l10_payload':(0,0,29.05),'l10_parachute':(0,0,33),
         'lp1_base':(0,0,0),'lp1_mast':(5.7,0,4),'lp1_umbilical':(5.7,0,18.3)}
box,beam,square,tube,mesh=g.box,g.beam,g.square,g.tube,g.mesh


def engine(part,z,r,h):
    # Real double-wall, closed-throat nozzle; exhaust alone remains open.
    before=len(g.PARTS.get(part,[]))
    tube(part,'bell_'+str(z),[(z,r),(z+h*.45,r*.73),(z+h,r*.25)],segments=20,
         inner=[(z,r-.10),(z+h*.45,r*.73-.09),(z+h-.05,r*.18)])
    tube(part,'thrust_chamber_'+str(z),[(z+h,r*.3),(z+h+.65,r*.35)],'carbon')
    box(part,'engine_mount_'+str(z),(0,0,z+h+.85),(r*2.4,r*2.4,.28),'carbon')
    for x in (-1,1):
        beam(part,'pump_feed_'+str((z,x)),(x*r*.8,.45,z+h+.8),(x*r*.8,.45,z+h*.6),.16,'fuel' if x<0 else 'oxygen')
        beam(part,'thrust_strut_'+str((z,x)),(x*r,0,z+h+.8),(x*r*.3,0,z+h),.17)
    return before


def rocket():
    engine('l10_stage1',0,1.45,2.35)
    square('l10_stage1','closed_aft_deck',3.25,3.6,2.5,2.5,'carbon')
    square('l10_stage1','closed_fuel_vessel',3.62,10.7,2.5,2.5)
    square('l10_stage1','closed_oxygen_vessel',10.72,18.1,2.5,2.5)
    square('l10_stage1','sealed_stage1_forward_adapter',18.12,19.2,2.5,2.15,'carbon')
    # Four individually closed skirt walls surround the upper nozzle in assembly;
    # the lower stage retains its sealed forward bulkhead after separation.
    for side in (-1,1):
        box('l10_stage1','interstage_skirt_x_'+str(side),(side*2.10,0,20.515),(.10,4.10,2.59),'ceramic')
        box('l10_stage1','interstage_skirt_y_'+str(side),(0,side*2.10,20.515),(4.30,.10,2.59),'ceramic')
    engine('l10_stage2',19.22,1.03,1.7)
    square('l10_stage2','closed_upper_aft_deck',21.85,22.1,2.15,2.15,'carbon')
    square('l10_stage2','upper_fuel_vessel',22.12,25.3,2.15,2.15)
    square('l10_stage2','upper_oxygen_vessel',25.32,28.75,2.15,2.15)
    square('l10_stage2','sealed_payload_deck',28.77,29,2.15,2.15,'carbon')
    for part,zs,r in [('l10_stage1',(3.8,10.7,17.8),2.5),('l10_stage2',(22.4,25.3,28.5),2.15)]:
        for z in zs:
            for s in (-1,1):
                box(part,'collar_x_'+str((z,s)),(s*(r+.018),0,z),(.036,2*r-.16,.16),'alloy')
                box(part,'collar_y_'+str((z,s)),(0,s*(r+.018),z),(2*r-.16,.036,.16),'alloy')
        for x in (-1,1):box(part,'roll_reference_'+str(x),(x*r*.64,-r-.022,zs[-1]-1.8),(.32,.044,2.5),'carbon')
        for s in (-1,1):box(part,'vehicle_identifier_'+str(s),(0,s*(r+.025),zs[1]-2),(2,.05,.5),'orange')
    for x in (-1,1):
        for y in (-1,1):box('l10_stage1','stage_release_lock_'+str((x,y)),(x*1.8,y*1.8,18.95),(.22,.22,.30),'orange')
    for z in (6.2,13.8):box('l10_stage1','fill_port_'+str(z),(2.54,.6,z),(.16,.34,.34),'carbon')
    # Each fairing half is a closed thin shell, with a real interior around payload.
    # Half-square perimeter travels from front centre around the outboard side.
    for side,part in [(-1,'l10_fairing_left'),(1,'l10_fairing_right')]:
        path=[(0,-1),(1,-1),(1,1),(0,1)]
        verts=[]
        rings=[(29.02,2.15),(31.8,2.15),(33.96,.09)]
        for inner in (False,True):
            for z,r in rings:
                r=max(.025,r-(.10 if inner else 0))
                for x,y in path:verts.append((side*(x*r+.012),y*r,z))
        faces=[]
        for j in range(2):
            for i in range(3):
                a=j*4+i;faces += [(a,a+1,a+5,a+4),(a+12,a+16,a+17,a+13)]
        for i in range(3):faces += [(i,i+12,i+13,i+1),(8+i,9+i,21+i,20+i)]
        for j in range(2):
            a=j*4;faces += [(a,a+4,a+16,a+12),(a+3,a+15,a+19,a+7)]
        if side<0:faces=[tuple(reversed(f)) for f in faces]
        # Correct full-shell orientation from signed volume below.
        volume=0
        for f in faces:
            a=verts[f[0]]
            for k in range(1,len(f)-1):
                b,c=verts[f[k]],verts[f[k+1]]
                volume+=sum(a[i]*(b[(i+1)%3]*c[(i+2)%3]-b[(i+2)%3]*c[(i+1)%3]) for i in range(3))/6
        if volume<0:faces=[tuple(reversed(f)) for f in faces]
        mesh(part,'closed_fairing_half_'+str(side),verts,faces,'ceramic')
        for z in (29.25,31.3):box(part,'separation_latch_'+str(z),(side*.13,-2.17,z),(.16,.12,.22),'orange')
    square('l10_payload','unmanned_return_heatshield',29.05,29.25,1.10,1.10,'carbon')
    square('l10_payload','sealed_instrument_unit',29.27,30.9,1.08,1.08,'alloy')
    square('l10_payload','parachute_compartment',30.92,31.7,1.08,.50)
    box('l10_payload','optical_sensor',(0,-1.10,30.1),(.65,.08,.40),'glass')
    box('l10_payload','telemetry_patch',(1.10,0,30.3),(.08,.60,.45),'carbon')
    tube('l10_parachute','recovery_canopy',[(34,3.8),(35.5,2.8),(36,.4)],'cloth',20)
    for i in range(8):
        a=i*math.tau/8;beam('l10_parachute','suspension_'+str(i),(0,0,31.7),(3.8*math.cos(a),3.8*math.sin(a),34),.03,'cloth')
    for p in g.PARTS['l10_parachute']:p['hidden']=True;p['collision']='none'


def pad():
    p='lp1_base'
    box(p,'west_closed_foundation',(-5.85,0,2),(5.3,17,4),'concrete')
    box(p,'east_closed_foundation',(5.85,0,2),(5.3,17,4),'concrete')
    box(p,'front_closed_foundation',(0,-6.6,2),(6.4,3.8,4),'concrete')
    verts=[(-3.2,-4.7,0),(3.2,-4.7,0),(3.2,8.5,0),(-3.2,8.5,0),
           (-3.2,-4.7,3.5),(3.2,-4.7,3.5),(3.2,8.5,.35),(-3.2,8.5,.35)]
    mesh(p,'solid_flame_deflector',verts,[(0,3,2,1),(4,5,6,7),(0,1,5,4),(1,2,6,5),(2,3,7,6),(3,0,4,7)],'refractory')
    for x in (-3.35,3.35):box(p,'channel_safety_edge_'+str(x),(x,1.9,3.94),(.20,13.2,.12),'yellow')
    for x in (-5.8,5.8):
        for y in (-5.8,-1.8,2.2,6.2):box(p,'deck_panel_'+str((x,y)),(x,y,4.025),(3.6,3.3,.05),'alloy')
    for x in (-1,1):
        for y in (-1,1):
            box(p,'hold_down_pedestal_'+str((x,y)),(x*2.9,y*2.1,5.85),(.70,.70,3.7),'alloy')
            beam(p,'release_jaw_'+str((x,y)),(x*2.9,y*2.1,7.7),(x*2.45,y*2.1,7.7),.22,'orange')
    for i,mat in enumerate(('fuel','oxygen','screen','yellow')):
        box(p,'wall_interface_'+str(i),(-2.6+i*1.7,-8.53,2),(.95,.10,1.1),'carbon')
        box(p,'wall_interface_indicator_'+str(i),(-2.6+i*1.7,-8.60,2.2),(.65,.06,.22),mat)
    box(p,'ground_telemetry_cabinet',(-6.3,-5.7,5),(1.3,.8,2),'ceramic')
    box(p,'telemetry_display',(-6.3,-6.12,5.3),(.95,.04,.55),'screen')
    p='lp1_mast'
    for x in (5.4,6.5):
        for y in (-.65,.65):beam(p,'mast_column_'+str((x,y)),(x,y,4),(x,y,20),.20,'alloy')
    for z in (4,8,12,16,20):
        for y in (-.65,.65):beam(p,'mast_crossbar_'+str((z,y)),(5.4,y,z),(6.5,y,z),.16)
        if z<20:
            beam(p,'mast_brace_'+str(z),(6.5,-.65,z),(6.5,.65,z+4),.12,'carbon')
    for z,mat,y in ((10.5,'fuel',.40),(18.1,'oxygen',.80)):
        beam(p,mat+'_ground_pipe',(8,y,4.20),(6.1,y,4.20),.18,mat)
        beam(p,mat+'_mast_pipe',(6.1,y,4.20),(6.1,y,z),.18,mat)
        beam(p,mat+'_pipe_elbow',(6.1,y,z),(5.7,.6,z),.18,mat)
    p='lp1_umbilical'
    # One retractable arm frame carries two independently connected propellant lines.
    beam(p,'single_supply_arm',(5.7,0,18.3),(3.1,0,18.3),.24,'carbon')
    for z,mat in ((10.5,'fuel'),(18.1,'oxygen')):
        beam(p,mat+'_arm_sleeve',(5.7,.6,z),(3.8,.6,z),.24,'carbon')
        beam(p,mat+'_telescopic_line',(3.8,.6,z),(2.62,.6,z),.14,mat)
        box(p,mat+'_quick_disconnect',(2.62,.6,z),(.18,.34,.34),'alloy')
    beam(p,'vertical_arm_frame',(4.6,0,10.5),(4.6,0,18.3),.16,'alloy')


def export():
    ART.mkdir(parents=True,exist_ok=True);OUT.mkdir(parents=True,exist_ok=True)
    rocket();pad();parts=[]
    for name,color in g.COLORS.items():g.tex_png(OUT/(name+'.png'),color)
    (OUT/'proto.mtl').write_text('\n'.join(line for name in g.COLORS for line in ['newmtl '+name,'Kd 1 1 1','Ks .15 .15 .15','Ns 32','illum 2','map_Kd '+name+'.png','']),encoding='ascii')
    for part,pieces in g.PARTS.items():
        g.export_obj(OUT/(part+'.obj'),pieces,ORIGINS[part],ground=part.startswith('lp1_'));validation=[]
        for p in pieces:
            edges=Counter(tuple(sorted((a,b))) for f in p['faces'] for a,b in zip(f,f[1:]+f[:1]))
            bad=sum(v!=2 for v in edges.values());assert bad==0,(p['name'],bad)
            directed=Counter((a,b) for f in p['faces'] for a,b in zip(f,f[1:]+f[:1]))
            inconsistent=sum(c!=directed[(b,a)] for (a,b),c in directed.items())
            assert inconsistent==0,(p['name'],'inconsistent winding',inconsistent)
            vol=0
            for f in p['faces']:
                a=p['verts'][f[0]]
                for k in range(1,len(f)-1):
                    b,c=p['verts'][f[k]],p['verts'][f[k+1]]
                    vol+=sum(a[i]*(b[(i+1)%3]*c[(i+2)%3]-b[(i+2)%3]*c[(i+1)%3]) for i in range(3))/6
            assert vol>0,(p['name'],vol)
            validation.append(dict(name=p['name'],boundary_errors=bad,inconsistent_winding_edges=inconsistent,positive_signed_volume=round(vol,6),uv=True,explicit_obj_normals=True))
        pts=[v for p in pieces for v in p['verts']];origin=ORIGINS[part]
        parts.append(dict(id=part,obj=part+'.obj',origin_blender=list(origin),origin_minecraft=[origin[0],origin[2],-origin[1]],
            parent='l10' if part.startswith('l10') else 'lp1',triangles=sum(len(f)-2 for p in pieces for f in p['faces']),
            bounds_blender=[[min(v[i] for v in pts) for i in range(3)],[max(v[i] for v in pts) for i in range(3)]],
            hidden=part=='l10_parachute',collision='none' if part=='l10_parachute' else 'surface' if part.startswith('lp1') or 'fairing' in part or part=='l10_stage1' else 'solid',
            closed_mesh_edge_errors=0,mesh_validation=validation))
    for prefix in ('l10','lp1'):g.export_obj(OUT/(prefix+'_assembled.obj'),[p for name,items in g.PARTS.items() if name.startswith(prefix) for p in items if not p['hidden']],ground=prefix=='lp1')
    flight=sum(p['triangles'] for p in parts if p['parent']=='l10' and not p['hidden']);ground=sum(p['triangles'] for p in parts if p['parent']=='lp1')
    assert flight<=5000 and ground<=9000
    manifest=dict(schema=1,technology_tier='HV',units='metres / Minecraft blocks',parts=parts,
        coordinates='Blender (x,y,z) -> OBJ (x,z,y), reversed winding; existing Assimp Z reflection -> MC (x,z,-y)',
        obj_coordinates='Each part rebased to listed origin; assembled origin is stage1 engine exit / pad base',
        dimensions={'l10_height':34,'l10_core_width':5,'lp1_base':[17,17,4]},
        assembly={'rocket_foot_minecraft':[0,4.3,0],'pad_base_minecraft':[0,0,0]},
        seams=[{'lower':'l10_stage1','upper':'l10_stage2','height':19.21,'gap':.02},
               {'lower':'l10_stage2','upper':'l10_payload','height':29.025,'gap':.05}],
        hardpoints={'stage1_engine_exit':{'position':[0,0,0],'direction':[0,-1,0],'radius':1.35},
                    'stage2_engine_exit':{'position':[0,19.22,0],'direction':[0,-1,0],'radius':.93},
                    'payload_attach':[0,29.05,0],'chute_attach':[0,31.7,0],
                    'fuel_port':[2.62,6.2,-.6],'oxygen_port':[2.62,13.8,-.6]},
        animation={'l10_fairing_left':{'release_direction_minecraft':[-1,0,0]},'l10_fairing_right':{'release_direction_minecraft':[1,0,0]},
                   'lp1_umbilical':{'translation_minecraft':[2.2,0,0]}},
        collision_note='Closed child meshes validated; stage1 skirt, complete pad/mast/umbilical and fairing halves require surface fitting to preserve nozzle clearance, exhaust channel and payload cavity. Runtime fitting unverified.',
        triangles={'l10_flight':flight,'l10_recovery':sum(p['triangles'] for p in parts if p['hidden']),'lp1':ground},lod='LOD0')
    for target in (OUT/'manifest.json',ART/'asset_manifest.json'):target.write_text(json.dumps(manifest,indent=2)+'\n',encoding='ascii')
    print(json.dumps(manifest['triangles']));return manifest


def blender_source():
    import bpy
    from mathutils import Vector
    bpy.ops.object.select_all(action='SELECT');bpy.ops.object.delete(use_global=False)
    scene=bpy.context.scene;scene.name='L10_LP1_ASSEMBLY';mats={}
    for name,color in g.COLORS.items():
        m=bpy.data.materials.new(name);m.use_nodes=True;m.diffuse_color=(*color,1)
        bs=m.node_tree.nodes.get('Principled BSDF');bs.inputs['Metallic'].default_value=.55 if name=='alloy' else .05;bs.inputs['Roughness'].default_value=.58
        t=m.node_tree.nodes.new('ShaderNodeTexImage');t.image=bpy.data.images.load(str(OUT/(name+'.png')));t.image.pack();m.node_tree.links.new(t.outputs['Color'],bs.inputs['Base Color']);mats[name]=m
    for part,pieces in g.PARTS.items():
        col=bpy.data.collections.new(part);scene.collection.children.link(col)
        pivot=bpy.data.objects.new(part+'_ROOT',None);col.objects.link(pivot);origin=Vector(ORIGINS[part]);pivot.location=origin+Vector((0,0,4.3 if part.startswith('l10') else 0))
        pivot['part_id']=part;pivot['obj_resource']='immersiveastra:spacecraft/light/'+part+'.obj'
        for p in pieces:
            me=bpy.data.meshes.new(p['name']);me.from_pydata([Vector(v)-origin for v in p['verts']],[],p['faces']);me.update();me.materials.append(mats[p['material']]);uv=me.uv_layers.new(name='UVMap')
            for poly in me.polygons:
                for li, coord in zip(poly.loop_indices, g.face_uv(p['verts'], p['faces'][poly.index], p['material'], part.startswith('lp1_'))):
                    uv.data[li].uv=coord
            ob=bpy.data.objects.new(p['name'],me);col.objects.link(ob);ob.parent=pivot;ob.hide_render=p['hidden'];ob.hide_set(p['hidden'])
        pivot.keyframe_insert(data_path='location',frame=1)
        if part.startswith('l10'):pivot.location.x += {'l10_stage1':-7,'l10_stage2':2,'l10_fairing_left':-9,'l10_fairing_right':11,'l10_payload':3,'l10_parachute':0}[part]
        pivot.keyframe_insert(data_path='location',frame=80)
    scene.frame_end=80;scene.frame_set(1);scene.world.use_nodes=True
    scene.world.node_tree.nodes['Background'].inputs['Color'].default_value=(.13,.16,.17,1);scene.world.node_tree.nodes['Background'].inputs['Strength'].default_value=.6
    for name,loc,power,size in [('key',(20,-28,44),11000,20),('fill',(-20,-10,30),6500,18),('rim',(10,16,35),9500,14)]:
        d=bpy.data.lights.new(name,'AREA');d.energy=power;d.size=size;ob=bpy.data.objects.new(name,d);scene.collection.objects.link(ob);ob.location=loc;ob.rotation_euler=(Vector((0,0,18))-ob.location).to_track_quat('-Z','Y').to_euler()
    cameras={}
    for name,loc,target,scale in [('assembly',(45,-60,43),(0,0,19),49),('separation',(55,-70,45),(1,0,20),52),('pad_detail',(26,-31,25),(0,0,10),28)]:
        d=bpy.data.cameras.new(name);d.type='ORTHO';d.ortho_scale=scale;ob=bpy.data.objects.new(name,d);scene.collection.objects.link(ob);ob.location=loc;ob.rotation_euler=(Vector(target)-ob.location).to_track_quat('-Z','Y').to_euler();cameras[name]=ob
    scene.camera=cameras['assembly'];scene.render.engine='CYCLES';scene.cycles.samples=24;scene.render.resolution_x=1100;scene.render.resolution_y=1250;scene.render.resolution_percentage=100;scene.view_settings.view_transform='AgX'
    bpy.context.preferences.filepaths.save_version=0;bpy.ops.wm.save_as_mainfile(filepath=str(ART/'l10_light.blend'))
    if '--render' in sys.argv:
        for name,camera in cameras.items():scene.frame_set(80 if name=='separation' else 1);scene.camera=camera;scene.render.filepath=str(ART/(name+'.png'));bpy.ops.render.render(write_still=True)


if __name__=='__main__':
    export()
    try:import bpy
    except ImportError:pass
    else:blender_source()
