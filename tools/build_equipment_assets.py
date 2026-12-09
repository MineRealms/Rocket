"""Blender CLI authoring and deterministic bone-local equipment OBJ export.

blender --background --factory-startup --python tools/build_equipment_assets.py -- --render
"""
from pathlib import Path
from collections import Counter
import json
import math
import sys
import bpy
import bmesh
from mathutils import Vector

ROOT = Path(__file__).resolve().parents[1]
ART = ROOT / 'art/equipment'
OUT = ROOT / 'forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra/spacecraft/equipment'
ICON = ROOT / 'forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra/textures/item/eva_life_support_cartridge.png'
COLORS = {'ivory':(.77,.83,.85), 'metal':(.38,.47,.51), 'dark':(.035,.049,.058),
          'orange':(.96,.24,.045), 'blue':(.025,.36,.49), 'gold':(.64,.37,.055),
          'visor':(.085,.16,.18), 'screen':(.06,.56,.47), 'white':(.94,.96,.96)}
MATS = {}
PARTS = {}
CURRENT = None


def begin(name, bone=None, origin=(0,0,0)):
    global CURRENT
    col=bpy.data.collections.new(name);bpy.context.scene.collection.children.link(col)
    CURRENT={'id':name,'bone':bone,'origin':Vector(origin),'objects':[],'collection':col}
    PARTS[name]=CURRENT


def convert(v):
    return Vector((v[0], -v[2], -v[1] if CURRENT['bone'] else v[1]))


def finish(ob,name,mat):
    ob.name=CURRENT['id']+'__'+name
    for col in list(ob.users_collection):col.objects.unlink(ob)
    CURRENT['collection'].objects.link(ob)
    ob.data.materials.append(MATS[mat])
    bpy.context.view_layer.objects.active=ob
    bpy.ops.object.transform_apply(location=False,rotation=False,scale=True)
    ob.location+=CURRENT['origin']
    ob['equipment_id']=CURRENT['id'];ob['humanoid_bone']=CURRENT['bone'] or ''
    CURRENT['objects'].append(ob)
    return ob


def box(name,c,s,mat='ivory',bevel=.015):
    bpy.ops.mesh.primitive_cube_add(size=1,location=convert(c));ob=bpy.context.object
    ob.scale=(s[0],s[2],s[1]);finish(ob,name,mat)
    if bevel:
        mod=ob.modifiers.new('Manufactured edge bevel','BEVEL');mod.width=bevel;mod.segments=1
        bpy.ops.object.modifier_apply(modifier=mod.name)
    return ob


def ball(name,c,s,mat='ivory',segments=16,rings=8):
    bpy.ops.mesh.primitive_uv_sphere_add(segments=segments,ring_count=rings,radius=1,location=convert(c))
    ob=bpy.context.object;ob.scale=(s[0],s[2],s[1]);return finish(ob,name,mat)


def cylinder(name,a,b,r,mat='metal',r2=None,vertices=12):
    va,vb=convert(a),convert(b);d=vb-va
    bpy.ops.mesh.primitive_cone_add(vertices=vertices,radius1=r,radius2=r if r2 is None else r2,depth=d.length,location=(va+vb)/2)
    ob=bpy.context.object;ob.rotation_euler=d.to_track_quat('Z','Y').to_euler()
    return finish(ob,name,mat)


def hose(name,points,r=.016,mat='dark'):
    # Closed overlapping tube segments retain robust per-solid manifold topology.
    for i,(a,b) in enumerate(zip(points,points[1:])):cylinder(name+str(i),a,b,r,mat,vertices=8)
    for i,p in enumerate(points[1:-1]):ball(name+'_elbow'+str(i),p,(r,r,r),mat,8,4)


def ring(name,c,major,minor,mat='metal',axis='y'):
    bpy.ops.mesh.primitive_torus_add(major_segments=16,minor_segments=6,location=convert(c),major_radius=major,minor_radius=minor)
    ob=bpy.context.object
    if axis=='z':ob.rotation_euler.x=math.pi/2
    return finish(ob,name,mat)


def fasteners(c,s):
    for x in (-1,1):
        for y in (-1,1):cylinder('captive_fastener',(c[0]+x*s[0]*.38,c[1]+y*s[1]*.35,c[2]-.004),(c[0]+x*s[0]*.38,c[1]+y*s[1]*.35,c[2]-.014),.009,'metal',vertices=8)


def panel(c,s=(.22,.15,.025),mat='dark'):
    box('service_panel',c,s,mat,.005);fasteners(c,s)


def handle(c,width=.24):
    x,y,z=c
    for q in (-1,1):box('handle_foot',(x+q*width/2,y-.025,z),(.035,.08,.06),'metal',.006)
    box('carry_grip',(x,y+.025,z),(width+.035,.035,.06),'dark',.009)


def suit():
    begin('eva_helmet','head',(0,0,1.5))
    ball('pressure_helmet',(0,-.255,0),(.289,.30,.286),'ivory',20,10)
    # A sealed, visibly curved visor sits in the front face, clear of the neck.
    ball('visor_gasket',(0,-.265,-.215),(.253,.208,.099),'dark',20,10)
    ball('gold_coated_visor',(0,-.273,-.25),(.235,.185,.083),'gold',20,10)
    box('brow_sunshade',(0,-.466,-.20),(.47,.045,.18),'ivory',.014)
    cylinder('neck_lock',(0,-.025,0),(0,.035,0),.224,'metal',vertices=16)
    for x in (-1,1):
        box('helmet_communications',(x*.281,-.23,.005),(.055,.17,.12),'ivory',.018)
        ball('helmet_lamp',(x*.209,-.432,-.206),(.036,.025,.026),'white',8,4)
    begin('eva_torso','body',(0,0,1.5))
    box('pressure_torso',(0,.355,0),(.548,.71,.315),'ivory',.045)
    cylinder('neck_ring',(0,-.012,0),(0,.033,0),.222,'dark',vertices=16)
    box('waist_coupler',(0,.704,0),(.55,.12,.33),'dark',.025)
    box('belt_plate',(0,.701,-.181),(.25,.075,.034),'metal',.009)
    panel((0,.205,-.173),(.29,.20,.037),'metal')
    box('chest_screen',(-.027,.185,-.2),(.18,.075,.016),'screen',.004)
    for x in (-.09,-.03,.03,.09):box('control_key',(x,.266,-.203),(.027,.022,.013),'orange',.003)
    box('PLSS_rear_housing',(0,.33,.264),(.46,.59,.23),'ivory',.035)
    box('PLSS_service_spine',(0,.33,.39),(.16,.46,.045),'metal',.012)
    for x in (-1,1):
        cylinder('oxygen_reservoir',(x*.145,.13,.387),(x*.145,.51,.387),.059,'metal')
        ball('reservoir_cap',(x*.145,.13,.387),(.059,.059,.059),'metal',12,6)
        ball('reservoir_cap',(x*.145,.51,.387),(.059,.059,.059),'metal',12,6)
        hose('breathing_loop',[(x*.20,.55,.33),(x*.30,.56,.17),(x*.31,.49,-.10),(x*.19,.44,-.21)],.022,'blue')
        cylinder('front_hose_socket',(x*.19,.44,-.17),(x*.19,.44,-.232),.038,'metal')
        box('harness',(x*.205,.335,-.17),(.045,.53,.025),'dark',.006)
    for i in range(5):box('PLSS_radiator',(0,.17+i*.07,.418),(.115,.022,.012),'dark',.002)
    for side,x in [('left',-.3125),('right',.3125)]:
        begin('eva_'+side+'_arm',side+'Arm',(x,0,1.375))
        box('upper_sleeve',(0,.16,0),(.285,.48,.29),'ivory',.035)
        ball('shoulder_joint',(0,-.005,0),(.156,.145,.153),'ivory',12,6)
        for y in (.32,.36,.40):box('elbow_bellows',(0,y,0),(.288,.026,.294),'dark',.008)
        box('forearm_gauntlet',(0,.485,-.008),(.269,.24,.286),'ivory',.03)
        box('wrist_band',(0,.587,-.008),(.273,.045,.29),'orange',.01)
        box('sealed_glove',(0,.66,-.018),(.235,.15,.26),'ivory',.035)
        panel((0,.47,-.159),(.145,.095,.025),'metal')
        begin('eva_'+side+'_leg',side+'Leg',(x*.4,0,.75))
        box('thigh_pressure_layer',(0,.205,0),(.279,.44,.285),'ivory',.035)
        for y in (.38,.42,.46):box('knee_bellows',(0,y,0),(.283,.026,.292),'dark',.009)
        box('shin_guard',(0,.59,-.005),(.275,.28,.29),'ivory',.026)
        box('knee_cap',(0,.43,-.158),(.205,.14,.055),'metal',.022)
        box('thigh_pocket',(0,.21,-.17),(.19,.21,.056),'ivory',.014)
        begin('eva_'+side+'_boot',side+'Leg',(x*.4,0,.75))
        box('sealed_boot',(0,.675,-.035),(.29,.225,.365),'ivory',.025)
        box('boot_sole',(0,.782,-.035),(.304,.047,.381),'dark',.009)
        for y in (.61,.66,.71):box('boot_lace_ridge',(0,y,-.224),(.21,.016,.022),'metal',.004)


def case_body(w=.66,h=.65,d=.34,mat='ivory'):
    box('sealed_main_case',(0,.45,0),(w,h,d),mat,.035)
    box('lid_seam',(0,.45,-d*.5-.004),(w*.94,h*.94,.018),'dark',.01)
    box('lid',(0,.45,-d*.5-.021),(w*.92,h*.92,.033),mat,.025)
    for x in (-1,1):box('latch',(x*w*.34,.44,-d*.5-.055),(.055,.13,.036),'metal',.009)
    handle((0,.45+h*.5+.045,0))


def handhelds():
    names=['hv_eva_kit','hv_life_support','lunar_sample','lunar_data','docking_collar','hv_p01_engine','hv_p01_avionics','hv_p01_tank','hv_p01_recovery','hv_thermal_shield','s0_station_kit','c20_kit','hv_l10_kit']
    for idx,name in enumerate(names):
        begin(name,origin=(2+idx*1.18,0,0))
        if name=='hv_eva_kit':
            case_body(.70,.61,.38)
            box('EVA_identifier',(0,.48,-.24),(.32,.22,.023),'blue',.012)
            ring('suit_symbol',(0,.49,-.261),.073,.015,'white','z')
            for x in (-1,1):box('case_corner',(x*.33,.24,-.215),(.07,.15,.07),'dark',.008)
        elif name=='hv_life_support':
            box('PLSS_chassis',(0,.46,0),(.51,.66,.25),'ivory',.035)
            for x in (-1,1):
                cylinder('oxygen_bottle',(x*.16,.21,-.21),(x*.16,.69,-.21),.09,'metal')
                for y in (.21,.69):ball('bottle_dome',(x*.16,y,-.21),(.09,.09,.09),'metal',12,6)
                box('retaining_strap',(x*.16,.45,-.296),(.18,.055,.02),'dark',.006)
            panel((0,.48,-.32),(.11,.28,.04),'blue');handle((0,.85,0))
            hose('service_hose',[(-.23,.2,0),(-.34,.13,-.1),(-.35,.50,-.12),(-.24,.69,-.1)],.025)
        elif name=='lunar_sample':
            cylinder('sample_canister',(0,.15,0),(0,.73,0),.23,'metal',vertices=16)
            for y in (.18,.66,.75):cylinder('seal_band',(0,y-.025,0),(0,y+.025,0),.248,'dark',vertices=16)
            cylinder('pressure_lid',(0,.75,0),(0,.79,0),.235,'ivory',vertices=16)
            handle((0,.84,0),.25);panel((0,.43,-.237),(.19,.22,.03),'ivory')
            box('sample_label',(0,.44,-.258),(.12,.055,.014),'orange',.002)
        elif name=='lunar_data':
            box('recorder_body',(0,.46,0),(.43,.68,.18),'ivory',.03)
            panel((0,.54,-.104),(.34,.39,.025),'dark')
            box('display',(0,.61,-.123),(.27,.19,.012),'screen',.005)
            for x in (-.09,0,.09):
                for y in (.39,.45):box('sealed_key',(x,y,-.124),(.06,.033,.016),'metal',.004)
            cylinder('antenna',(.15,.77,0),(.15,1.02,0),.016,'dark',vertices=8)
            box('grip',(0,.20,.12),(.28,.15,.13),'dark',.025)
        elif name=='docking_collar':
            ring('pressure_seal',(0,.5,0),.31,.055,'dark','z')
            ring('docking_flange',(0,.5,.045),.345,.04,'metal','z')
            for i in range(8):
                a=i*math.tau/8;x=.35*math.cos(a);y=.5+.35*math.sin(a)
                box('capture_lug',(x,y,0),(.075,.075,.15),'orange' if i%2==0 else 'ivory',.012)
        elif name=='hv_p01_engine':
            cylinder('nozzle',(0,.14,0),(0,.43,0),.24,'metal',.10,16)
            cylinder('thrust_chamber',(0,.43,0),(0,.70,0),.10,'dark',vertices=12)
            box('mount_frame',(0,.75,0),(.55,.10,.47),'ivory',.015)
            cylinder('turbopump',(.19,.52,0),(.19,.66,0),.085,'metal')
            for x in (-1,1):hose('feed_line',[(x*.2,.78,.13),(x*.2,.48,.13),(x*.09,.44,.02)],.024,'blue' if x>0 else 'orange')
            cylinder('nozzle_exit',(0,.135,0),(0,.143,0),.208,'dark',vertices=16)
        elif name=='hv_p01_avionics':
            case_body(.58,.48,.36,'metal');panel((0,.48,-.222),(.38,.27,.027),'dark')
            for x in (-.12,0,.12):cylinder('signal_connector',(x,.43,-.235),(x,.43,-.285),.034,'gold',vertices=8)
            for i in range(5):box('cooling_fin',(.307,.30+i*.065,0),(.03,.025,.29),'dark',.003)
        elif name=='hv_p01_tank':
            cylinder('tank_body',(0,.27,0),(0,.70,0),.235,'ivory',vertices=16)
            for y in (.27,.70):ball('tank_dome',(0,y,0),(.235,.13,.235),'ivory',16,8)
            for y in (.30,.67):cylinder('tank_band',(0,y-.022,0),(0,y+.022,0),.245,'metal',vertices=16)
            cylinder('valve_stem',(0,.80,0),(0,.90,0),.035,'metal');ring('valve_wheel',(0,.91,0),.073,.014,'orange')
            panel((0,.48,-.24),(.14,.16,.02),'blue')
        elif name=='hv_p01_recovery':
            box('packed_canopy',(0,.47,0),(.55,.59,.34),'ivory',.055)
            for x in (-1,1):box('restraint_web',(x*.17,.47,-.18),(.07,.61,.025),'orange',.009)
            for y in (.26,.65):box('cross_web',(0,y,-.199),(.55,.052,.025),'dark',.008)
            box('deployment_handle',(.29,.51,-.13),(.085,.16,.08),'orange',.012)
            handle((0,.82,0),.21)
        elif name=='hv_thermal_shield':
            box('ablative_panel',(0,.48,0),(.73,.73,.095),'dark',.035)
            for x in (-1,0,1):
                for y in (-1,0,1):box('ceramic_tile',(x*.231,.48+y*.231,-.063),(.223,.223,.045),'ivory',.012)
            for x in (-1,1):box('rear_bracket',(x*.23,.48,.083),(.06,.55,.07),'metal',.009)
        else:
            widths={'s0_station_kit':(.84,.61,.46),'c20_kit':(.80,.70,.53),'hv_l10_kit':(.63,.84,.44)}
            w,h,d=widths[name];case_body(w,h,d,'metal' if name=='s0_station_kit' else 'ivory')
            accent={'s0_station_kit':'orange','c20_kit':'blue','hv_l10_kit':'dark'}[name]
            for x in (-1,1):box('reinforced_rail',(x*w*.41,.45,-d*.5-.055),(.065,h*.92,.05),accent,.009)
            panel((0,.46,-d*.5-.06),(w*.47,h*.44,.027),'dark')
            if name=='s0_station_kit':
                for y in (.37,.48,.59):box('tool_drawer',(0,y,-d*.5-.085),(.30,.07,.03),'metal',.004)
            elif name=='c20_kit':
                for x in (-.12,0,.12):box('cargo_lock',(x,.46,-d*.5-.09),(.055,.18,.035),'orange',.004)
            else:
                cylinder('coupling_fixture',(0,.46,-d*.5-.09),(0,.46,-d*.5-.15),.125,'metal',vertices=12)
                cylinder('coupling_plug',(0,.46,-d*.5-.15),(0,.46,-d*.5-.17),.07,'blue',vertices=12)


def export():
    manifest=[]
    for part in PARTS.values():
        name=part['id'];verts=[];lines=['# Bone-local metres; OBJ Z reflected for SpacecraftMesh','mtllib '+name+'.mtl'];offset=0;tris=0;validation=[]
        fallback={'part':name,'material':name,'positions':[],'normals':[],'uv':[],'indices':[]}
        image=bpy.data.images.new(name+'_atlas',width=96,height=96,alpha=True)
        pixels=[];palette=list(COLORS)
        for y in range(96):
            for x in range(96):pixels.extend((*COLORS[palette[min(8,x//32+(y//32)*3)]],1))
        image.pixels=pixels;image.filepath_raw=str(OUT/(name+'.png'));image.file_format='PNG';image.save();image.pack()
        for ob in part['objects']:
            me=ob.data;bm=bmesh.new();bm.from_mesh(me);bmesh.ops.recalc_face_normals(bm,faces=bm.faces);volume=bm.calc_volume(signed=True);assert volume>0,(ob.name,volume);bm.to_mesh(me);bm.free();me.update()
            edge_counts=Counter(tuple(sorted((p.vertices[i],p.vertices[(i+1)%len(p.vertices)]))) for p in me.polygons for i in range(len(p.vertices)))
            errors=sum(n!=2 for n in edge_counts.values());assert errors==0,(ob.name,errors)
            validation.append({'object':ob.name,'closed_edge_errors':errors,'positive_volume':round(volume,9)})
            uv=me.uv_layers.new(name='EquipmentAtlas') if not me.uv_layers else me.uv_layers.active
            idx=palette.index(ob.data.materials[0].name);u=(idx%3+.5)/3;v=(idx//3+.5)/3
            for poly in me.polygons:
                for j,li in enumerate(poly.loop_indices):uv.data[li].uv=(u+(-.12,.12,.12,-.12)[j%4],v+(-.12,-.12,.12,.12)[j%4])
            lines.append('o '+ob.name);lines.append('usemtl equipment_atlas')
            # Blender presentation coordinates are inverted back to bone-local runtime coordinates.
            for vert in me.vertices:
                p=ob.matrix_world@vert.co-part['origin'];runtime=(p.x,-p.z if part['bone'] else p.z,-p.y);verts.append(runtime)
                lines.append('v %.7f %.7f %.7f'%(runtime[0],runtime[1],-runtime[2]))
            me.calc_loop_triangles()
            for tri in me.loop_triangles:
                # Model Y-down gives Blender->OBJ positive determinant; handheld Y-up is reflected.
                ids=list(tri.vertices) if part['bone'] else list(reversed(tri.vertices))
                p=[Vector(verts[offset+i]) for i in ids];n=(p[1]-p[0]).cross(p[2]-p[0]).normalized()
                if part['bone']:n=-n
                # Face normal is obtained directly from OBJ positions, ensuring matching winding.
                objp=[Vector((q.x,q.y,-q.z)) for q in p];on=(objp[1]-objp[0]).cross(objp[2]-objp[0]).normalized()
                for du,dv in ((-.12,-.12),(.12,-.12),(0,.12)):lines.append('vt %.7f %.7f'%(u+du,v+dv))
                lines.append('vn %.7f %.7f %.7f'%tuple(on));tris+=1
                lines.append('f '+' '.join('%d/%d/%d'%(offset+i+1,(tris-1)*3+j+1,tris) for j,i in enumerate(ids)))
                # JSON consumes runtime coordinates directly; reverse OBJ's reflected winding.
                runtime_triangle=list(reversed(p))
                runtime_normal=(runtime_triangle[1]-runtime_triangle[0]).cross(runtime_triangle[2]-runtime_triangle[0]).normalized()
                for q,(du,dv) in zip(runtime_triangle,((0,.12),(.12,-.12),(-.12,-.12))):
                    fallback['indices'].append(len(fallback['positions']))
                    fallback['positions'].append([round(c,7) for c in q])
                    fallback['normals'].append([round(c,7) for c in runtime_normal])
                    # Blender/OBJ UV origin is bottom-left; Minecraft's direct PNG UV is top-left.
                    fallback['uv'].append([round(u+du,7),round(1-v-dv,7)])
            offset+=len(me.vertices)
        (OUT/(name+'.obj')).write_text('\n'.join(lines)+'\n',encoding='ascii')
        (OUT/(name+'.mtl')).write_text('newmtl equipment_atlas\nKd 1 1 1\nKa 0.2 0.2 0.2\nKs 0.2 0.2 0.2\nNs 35\nd 1\nillum 2\nmap_Kd '+name+'.png\n',encoding='ascii')
        payload={'materials':{name:{'color':[1,1,1,1],'texture':'immersiveastra:spacecraft/equipment/'+name+'.png'}},'meshes':[fallback]}
        assert len(fallback['positions'])==len(fallback['normals'])==len(fallback['uv'])==len(fallback['indices'])==tris*3
        assert all(0<=c<=1 for uvpair in fallback['uv'] for c in uvpair)
        (OUT/(name+'.json')).write_text(json.dumps(payload,separators=(',',':'))+'\n',encoding='ascii')
        bounds=[[round(fn(v[i] for v in verts),6) for i in range(3)] for fn in (min,max)]
        manifest.append({'id':name,'bone':part['bone'],'resource':'immersiveastra:spacecraft/equipment/'+name+'.obj','fallback_resource':'immersiveastra:spacecraft/equipment/'+name+'.json','bounds_runtime':bounds,'dimensions':[round(bounds[1][i]-bounds[0][i],6) for i in range(3)],'triangles':tris,'vertices':offset,'closed_edge_errors':0,'solids':len(validation),'solid_validation':validation,'preview_origin_blender':list(part['origin'])})
    data={'schema':1,'units':'metres','obj_conversion':'OBJ (runtime_x, runtime_y, -runtime_z), reflected winding; SpacecraftMesh restores runtime Z','suit_axes':'bone local +X right, +Y down, +Z back; visor faces -Z','handheld_axes':'+Y up, front -Z; nominal center (0, .5, 0)','parts':manifest,'articulation':'Helmet=head; torso=body; arms=leftArm/rightArm; legs and boots=leftLeg/rightLeg. Separate rigid meshes follow vanilla bone rotations.','limitations':'Closed individual solids may intersect by design. Runtime gameplay and animated bone fitting require in-game verification.'}
    for path in (OUT/'manifest.json',ART/'asset_manifest.json'):path.write_text(json.dumps(data,indent=2)+'\n',encoding='ascii')
    print('EQUIPMENT_EXPORT '+json.dumps({p['id']:p['triangles'] for p in manifest}))


def refill_cartridge():
    begin('eva_life_support_cartridge',origin=(2+37*1.18,0,0))
    # A replaceable consumable module, with no wearable harness or PLSS housing.
    cylinder('oxygen_pressure_bottle',(-.105,.24,0),(-.105,.66,0),.106,'ivory',vertices=16)
    for y in (.24,.66):ball('bottle_end_dome',(-.105,y,0),(.106,.068,.106),'ivory',16,8)
    cylinder('bottle_identifier_band',(-.105,.39,0),(-.105,.48,0),.11,'blue',vertices=16)
    cylinder('bottle_neck',(-.105,.70,0),(-.105,.77,0),.041,'metal',vertices=12)
    cylinder('quick_connector_body',(-.105,.77,0),(-.105,.84,0),.061,'metal',vertices=12)
    cylinder('quick_connector_lock',(-.105,.79,0),(-.105,.82,0),.073,'orange',vertices=12)
    cylinder('quick_connector_nipple',(-.105,.84,0),(-.105,.885,0),.031,'gold',vertices=12)
    for i in range(8):
        a=i*math.tau/8
        box('connector_knurl',(-.105+.062*math.cos(a),.805,.062*math.sin(a)),(.018,.034,.018),'dark',.002)
    box('absorber_cartridge',(.115,.45,.0),(.19,.43,.19),'metal',.018)
    for y in (.265,.635):box('absorber_end_cap',(.115,y,0),(.205,.045,.205),'dark',.007)
    panel((.115,.46,-.111),(.135,.23,.025),'ivory')
    for i in range(3):box('absorber_status_mark',(.115,.40+i*.05,-.129),(.083,.018,.01),'screen',.002)
    cylinder('absorber_port',(.115,.66,0),(.115,.73,0),.045,'metal',vertices=12)
    cylinder('absorber_dry_break',(.115,.73,0),(.115,.77,0),.056,'blue',vertices=12)
    box('bottom_carrier',(0,.175,0),(.48,.055,.28),'dark',.009)
    for x in (-1,1):box('impact_rail',(x*.231,.45,.065),(.035,.55,.035),'metal',.005)
    box('carrier_bridge',(0,.72,.08),(.48,.045,.045),'metal',.007)
    cylinder('pressure_gauge',(-.105,.585,-.106),(-.105,.585,-.146),.061,'metal',vertices=12)
    cylinder('gauge_face',(-.105,.585,-.147),(-.105,.585,-.156),.047,'dark',vertices=12)
    cylinder('gauge_needle',(-.105,.585,-.163),(-.078,.608,-.163),.005,'white',vertices=6)
    hose('regulated_interconnect',[(-.105,.746,.04),(-.02,.75,.06),(.065,.715,.06),(.115,.715,0)],.017,'blue')


def remaining_handhelds():
    names=['hv_p01_kit','hv_l10_stage1','hv_l10_stage2','hv_l10_payload','hv_ground_article','hv_ground_certificate','hv_flight_data','hv_guidance_data','hv_orbital_data','hv_thermal_sample','hv_seal','hv_tank_panel','hv_pv_cell','c20_stage1','c20_stage2','c20_capsule','c20_service','c20_escape','lunar_transfer_stage','lunar_lander','s0_station_core_item','hv_crew_certificate','hv_vacuum_certificate','s0_station_frame']
    for idx,name in enumerate(names):
        begin(name,origin=(2+(idx+13)*1.18,0,0))
        if name=='hv_p01_kit':
            case_body(.70,.62,.40,'metal')
            cylinder('engine_assembly_symbol',(0,.32,-.25),(0,.56,-.25),.11,'orange',.06,12)
            box('kit_top_panel',(0,.65,-.25),(.25,.055,.035),'ivory',.005)
        elif name in ('hv_l10_stage1','hv_l10_stage2','c20_stage1','c20_stage2','lunar_transfer_stage'):
            stage2='stage2' in name or name=='lunar_transfer_stage';r=.20 if stage2 else .26
            cylinder('stage_pressure_shell',(0,.23,0),(0,.83,0),r,'ivory',vertices=16)
            for y in (.24,.54,.81):cylinder('stage_structural_band',(0,y-.019,0),(0,y+.019,0),r+.01,'metal',vertices=16)
            cylinder('stage_engine',(0,.23,0),(0,.09,0),.09,'dark',.16,12)
            cylinder('sealed_nozzle_exit',(0,.087,0),(0,.092,0),.14,'dark',vertices=12)
            box('roll_mark',(0,.68,-r-.007),(.07,.19,.016),'orange' if name.startswith('hv') else 'blue',.002)
            if name=='lunar_transfer_stage':
                for x in (-1,1):
                    cylinder('outboard_propellant',(x*.25,.35,0),(x*.25,.65,0),.07,'metal')
                    ball('outboard_cap',(x*.25,.65,0),(.07,.07,.07),'metal',12,6)
                cylinder('docking_adapter',(0,.83,0),(0,.91,0),.125,'metal',vertices=12)
            else:
                for x in (-1,1):box('separation_lug',(x*(r+.012),.82,0),(.055,.10,.095),'dark',.006)
                if not stage2:
                    for x in (-1,1):box('stabilizer',(x*.29,.26,0),(.18,.25,.045),'metal',.009)
        elif name in ('hv_l10_payload','c20_capsule'):
            cylinder('capsule_heatshield',(0,.17,0),(0,.22,0),.31,'dark',vertices=16)
            cylinder('crew_pressure_capsule',(0,.22,0),(0,.70,0),.29,'ivory',.12,16)
            cylinder('docking_neck',(0,.70,0),(0,.80,0),.12,'metal',vertices=12)
            panel((0,.45,-.228),(.17,.15,.035),'visor')
            for x in (-1,1):box('RCS_cover',(x*.235,.32,0),(.12,.14,.18),'metal',.02)
        elif name=='hv_ground_article':
            box('test_stand',(0,.13,0),(.71,.11,.50),'dark',.01)
            for x in (-1,1):box('reaction_column',(x*.27,.40,0),(.07,.49,.10),'metal',.008)
            cylinder('test_chamber',(0,.35,0),(0,.70,0),.14,'ivory',vertices=12)
            box('load_cell',(0,.72,0),(.42,.07,.30),'orange',.01)
            hose('test_feed',[(.32,.13,.1),(.32,.55,.1),(.13,.55,.1)],.025,'blue')
        elif 'certificate' in name:
            box('credential_rigid_body',(0,.49,0),(.43,.61,.045),'metal',.015)
            box('laminated_record',(0,.49,-.03),(.38,.55,.016),'ivory',.007)
            accent='orange' if name=='hv_ground_certificate' else 'blue' if name=='hv_crew_certificate' else 'gold'
            box('credential_header',(0,.69,-.043),(.32,.07,.01),accent,.002)
            for i in range(4):box('record_line',(-.035,.55-i*.052,-.044),(.23-.025*(i%2),.014,.01),'metal',.001)
            cylinder('embossed_seal',(.09,.29,-.04),(.09,.29,-.059),.054,accent,vertices=12)
            box('identity_chip',(-.105,.30,-.045),(.06,.073,.012),'gold',.003)
        elif name in ('hv_flight_data','hv_guidance_data','hv_orbital_data'):
            box('data_cartridge',(0,.48,0),(.36,.53,.12),'dark',.022)
            box('cartridge_guard',(0,.48,-.068),(.32,.47,.025),'metal',.012)
            accent={'hv_flight_data':'orange','hv_guidance_data':'screen','hv_orbital_data':'blue'}[name]
            box('encoded_data_window',(0,.53,-.087),(.24,.22,.018),accent,.006)
            for i in range(5):box('contact_pin',(-.10+i*.05,.217,-.01),(.028,.06,.035),'gold',.003)
            if name=='hv_flight_data':
                for i in range(4):box('telemetry_bar',(-.08+i*.053,.51,-.101),(.02,.05+i*.027,.008),'white',.001)
            elif name=='hv_guidance_data':
                box('crosshair_h',(0,.53,-.101),(.18,.018,.008),'white',.001);box('crosshair_v',(0,.53,-.102),(.018,.15,.008),'white',.001)
            else:ring('orbital_trace',(0,.53,-.103),.076,.008,'white','z')
        elif name=='hv_thermal_sample':
            box('sample_mount',(0,.43,0),(.43,.43,.11),'metal',.018)
            for x in (-1,1):
                for y in (-1,1):box('ablative_test_coupon',(x*.095,.43+y*.095,-.081),(.175,.175,.055),'dark' if x==y else 'ivory',.01)
            box('charred_edge',(0,.65,-.05),(.30,.045,.08),'orange',.008)
        elif name=='hv_seal':
            ring('vacuum_gasket',(0,.46,0),.23,.045,'dark','z')
            ring('metal_retainer',(0,.46,.045),.255,.021,'metal','z')
            for x in (-1,1):box('seal_alignment_tab',(x*.24,.46,.03),(.08,.085,.09),'orange',.009)
        elif name=='hv_tank_panel':
            # Curved pressure-vessel panel is a true low-poly section with closed edges.
            points=[]
            for z in (-.035,.035):
                for y in (.15,.78):
                    for i in range(7):
                        a=(-.65+i*1.3/6);points.append((.49*math.sin(a),y,z+.49*(1-math.cos(a))))
            faces=[]
            for i in range(6):faces.extend([(i,i+1,8+i,7+i),(14+i,21+i,22+i,15+i)])
            for ybase in (0,7):
                for i in range(6):faces.append((ybase+i,ybase+14+i,ybase+15+i,ybase+1+i))
            faces.extend([(0,7,21,14),(6,20,27,13)])
            me=bpy.data.meshes.new('pressure_panel');me.from_pydata([convert(v) for v in points],[],faces);ob=bpy.data.objects.new('pressure_panel',me);bpy.context.scene.collection.objects.link(ob);finish(ob,'curved_pressure_panel','ivory')
            for x in (-1,1):box('panel_joiner',(x*.267,.465,.10),(.035,.64,.06),'metal',.005)
        elif name=='hv_pv_cell':
            box('solar_cell_backplate',(0,.48,0),(.53,.70,.045),'metal',.009)
            for x in (-1,1):
                for i in range(5):box('photovoltaic_cell',(x*.125,.23+i*.125,-.033),(.234,.115,.021),'blue',.003)
            box('bus_bar',(0,.48,-.049),(.012,.65,.009),'gold',.001)
        elif name=='c20_service':
            cylinder('service_module',(0,.27,0),(0,.72,0),.245,'ivory',vertices=16)
            cylinder('main_engine',(0,.28,0),(0,.11,0),.08,'metal',.15,12)
            for x in (-1,1):
                box('solar_hinge',(x*.28,.47,0),(.11,.08,.08),'metal',.008)
                box('solar_array',(x*.47,.47,0),(.30,.45,.035),'blue',.006)
                for y in (.32,.47,.62):box('array_bus',(x*.47,y,-.025),(.29,.008,.008),'gold',.001)
        elif name=='c20_escape':
            cylinder('escape_tower',(0,.28,0),(0,.87,0),.055,'ivory',.025,12)
            for x in (-1,1):
                cylinder('abort_motor',(x*.13,.31,0),(x*.13,.65,0),.065,'orange',vertices=12)
                cylinder('tower_strut',(x*.23,.18,0),(x*.04,.56,0),.019,'metal',vertices=8)
            ring('capsule_mount',(0,.18,0),.23,.025,'metal')
        elif name=='lunar_lander':
            cylinder('lander_pressure_cabin',(0,.40,0),(0,.75,0),.21,'ivory',.16,8)
            box('lander_window',(0,.61,-.177),(.18,.13,.035),'visor',.009)
            box('descent_stage',(0,.33,0),(.57,.16,.48),'gold',.018)
            for x in (-1,1):
                for z in (-1,1):
                    cylinder('landing_leg',(x*.23,.33,z*.19),(x*.38,.12,z*.29),.025,'metal',vertices=8)
                    box('landing_foot',(x*.38,.10,z*.29),(.13,.035,.13),'dark',.006)
            cylinder('descent_nozzle',(0,.26,0),(0,.15,0),.07,'dark',.13,12)
            cylinder('docking_neck',(0,.75,0),(0,.83,0),.09,'metal',vertices=12)
        elif name=='s0_station_core_item':
            cylinder('station_pressure_module',(0,.25,0),(0,.75,0),.255,'ivory',vertices=16)
            for y in (.25,.75):cylinder('station_hatch',(0,y-.035,0),(0,y+.035,0),.18,'metal',vertices=12)
            for x in (-1,1):
                box('radiator_panel',(x*.36,.5,0),(.18,.50,.05),'dark',.008)
                for i in range(6):box('radiator_channel',(x*.36,.30+i*.078,-.032),(.16,.012,.012),'metal',.002)
            panel((0,.51,-.26),(.18,.19,.03),'blue')
        elif name=='s0_station_frame':
            for x in (-1,1):
                for z in (-1,1):box('frame_longeron',(x*.25,.48,z*.20),(.045,.68,.045),'metal',.005)
            for y in (.14,.48,.82):
                for z in (-1,1):box('frame_crossbar',(0,y,z*.20),(.54,.045,.045),'metal',.005)
                for x in (-1,1):box('frame_crossbar',(x*.25,y,0),(.045,.045,.44),'metal',.005)
            cylinder('diagonal_brace',(-.25,.15,-.20),(.25,.81,-.20),.018,'orange',vertices=8)


def presentation():
    scene=bpy.context.scene
    rig_data=bpy.data.armatures.new('EVA_Humanoid_Articulation')
    rig=bpy.data.objects.new('EVA_Humanoid_Articulation',rig_data);scene.collection.objects.link(rig)
    bpy.context.view_layer.objects.active=rig;rig.select_set(True);bpy.ops.object.mode_set(mode='EDIT')
    anchors={'body':((0,0,1.5),.75),'head':((0,0,1.5),-.50),'leftArm':((-.3125,0,1.375),.625),'rightArm':((.3125,0,1.375),.625),'leftLeg':((-.125,0,.75),.75),'rightLeg':((.125,0,.75),.75)}
    for name,(origin,length) in anchors.items():
        bone=rig_data.edit_bones.new(name);bone.head=origin;bone.tail=Vector(origin)+Vector((0,0,-length))
    for bone in rig_data.edit_bones:
        if bone.name!='body':bone.parent=rig_data.edit_bones['body']
    bpy.ops.object.mode_set(mode='OBJECT')
    for part in PARTS.values():
        if part['bone']:
            for ob in part['objects']:
                world=ob.matrix_world.copy();ob.parent=rig;ob.parent_type='BONE';ob.parent_bone=part['bone'];ob.matrix_world=world
    for bone in rig.pose.bones:
        bone.rotation_mode='XYZ';bone.keyframe_insert(data_path='rotation_euler',frame=1)
        if 'Arm' in bone.name or 'Leg' in bone.name:bone.rotation_euler.x=.45 if bone.name.startswith('left') else -.45
        bone.keyframe_insert(data_path='rotation_euler',frame=30);bone.rotation_euler=(0,0,0);bone.keyframe_insert(data_path='rotation_euler',frame=60)
    scene.frame_end=60;scene.frame_set(1);rig.show_in_front=True
    bpy.ops.mesh.primitive_plane_add(size=200,location=(8,0,-.07));floor=bpy.context.object;floor.name='studio_floor';floor.data.materials.append(MATS['dark'])
    scene.world.color=(.18,.18,.18)
    for name,loc,power,size in [('key',(4,7,8),2100,7),('fill',(-5,-1,5),1600,6),('row_light',(11,3,6),2700,10),('row_light_b',(23,3,6),2700,10),('row_light_c',(36,3,6),2700,10),('cartridge_key',(46,3,5),1000,4),('rim',(4,-5,7),2400,7)]:
        d=bpy.data.lights.new(name,'AREA');d.energy=power;d.shape='DISK';d.size=size;ob=bpy.data.objects.new(name,d);scene.collection.objects.link(ob);ob.location=loc;ob.rotation_euler=(Vector((loc[0],0,.5))-ob.location).to_track_quat('-Z','Y').to_euler()
    cameras={}
    for name,loc,target,scale in [('overview',(24,38,20),(23,0,.65),49),('suit_front',(-2,5,2.5),(0,0,1.05),2.6),('suit_back',(2,-5,2.6),(0,0,1.05),2.6),('suit_closeup',(-1.6,3,2.3),(0,0,1.5),1.5),('equipment_detail',(6,5,4),(4.9,0,.55),6.7),('cartridge_detail',(44.7,3,1.6),(45.66,0,.51),1.05)]:
        d=bpy.data.cameras.new(name);d.type='ORTHO';d.ortho_scale=scale;ob=bpy.data.objects.new(name,d);scene.collection.objects.link(ob);ob.location=loc;ob.rotation_euler=(Vector(target)-ob.location).to_track_quat('-Z','Y').to_euler();cameras[name]=ob
    scene.camera=cameras['overview'];scene.render.engine='CYCLES';scene.cycles.samples=24
    scene.render.resolution_x=3600;scene.render.resolution_y=500;scene.render.resolution_percentage=100;scene.view_settings.view_transform='AgX';scene.render.image_settings.file_format='PNG'
    bpy.context.preferences.filepaths.save_version=0
    bpy.ops.wm.save_as_mainfile(filepath=str(ART/'eva_equipment.blend'))
    if '--render' in sys.argv:
        for name,camera in cameras.items():
            scene.camera=camera;scene.render.resolution_x=3600 if name=='overview' else 1100;scene.render.resolution_y=500 if name=='overview' else 1100
            scene.render.filepath=str(ART/(name+'.png'));bpy.ops.render.render(write_still=True)
        scene.frame_set(30);scene.camera=cameras['suit_front'];scene.render.filepath=str(ART/'suit_articulation.png');bpy.ops.render.render(write_still=True);scene.frame_set(1)
        hidden=[]
        for ob in scene.objects:
            if ob.type=='MESH' and ob.get('equipment_id')!='eva_life_support_cartridge':hidden.append((ob,ob.hide_render));ob.hide_render=True
        scene.camera=cameras['cartridge_detail'];scene.render.film_transparent=True;scene.render.resolution_x=128;scene.render.resolution_y=128
        ICON.parent.mkdir(parents=True,exist_ok=True);scene.render.filepath=str(ICON);bpy.ops.render.render(write_still=True)
        scene.render.film_transparent=False
        for ob,state in hidden:ob.hide_render=state


def main():
    ART.mkdir(parents=True,exist_ok=True);OUT.mkdir(parents=True,exist_ok=True)
    bpy.ops.object.select_all(action='SELECT');bpy.ops.object.delete(use_global=False)
    for name,color in COLORS.items():
        mat=bpy.data.materials.new(name);mat.diffuse_color=(*color,1);mat.use_nodes=True;bs=mat.node_tree.nodes.get('Principled BSDF');bs.inputs['Base Color'].default_value=(*color,1);bs.inputs['Metallic'].default_value=.75 if name in ('metal','gold','visor') else .08;bs.inputs['Roughness'].default_value=.23 if name in ('gold','visor') else .43;MATS[name]=mat
    suit();handhelds();remaining_handhelds();refill_cartridge();bpy.context.view_layer.update();export();presentation()


if __name__=='__main__':main()
