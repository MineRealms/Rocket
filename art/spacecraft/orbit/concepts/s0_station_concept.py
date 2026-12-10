from pathlib import Path
import math

import bpy
from mathutils import Vector

OUT = Path(__file__).resolve().parent
bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene
scene.unit_settings.system = 'METRIC'


def material(name, rgb):
    mat = bpy.data.materials.new(name)
    mat.diffuse_color = (*rgb, 1)
    return mat


frame = material('Gunmetal structural frames', (.088, .112, .131))
hull = material('Grey ceramic pressure panels', (.58, .63, .62))
equipment = material('Olive bay panels', (.29, .33, .27))
midgray = material('Machined bulkhead plates', (.35, .39, .42))
orange = material('Oxide paint and handling markings', (.70, .26, .10))
glass = material('Blue observation laminate', (.09, .28, .38))
inset = material('Inner hull panels', (.47, .51, .49))
solar = material('Anodized photovoltaic arrays', (.15, .22, .38))
inside = bpy.data.collections.new('1 m internal block grid')
scene.collection.children.link(inside)


def finish(obj, name, mat, bevel):
    obj.name = name
    obj.data.materials.append(mat)
    if bevel:
        modifier = obj.modifiers.new('Machined edges', 'BEVEL')
        modifier.width = bevel
        modifier.segments = 2
        obj.modifiers.new('Panel normals', 'WEIGHTED_NORMAL')
    return obj


def plate(name, center, size, mat, bevel=.08):
    bpy.ops.mesh.primitive_cube_add(size=1, location=center)
    obj = bpy.context.object
    obj.dimensions = size
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    return finish(obj, name, mat, bevel)


def torus(name, center, radius, depth, mat):
    bpy.ops.mesh.primitive_torus_add(major_segments=48, minor_segments=8,
                                    location=center, rotation=(math.pi/2, 0, 0),
                                    major_radius=radius, minor_radius=depth)
    return finish(bpy.context.object, name, mat, 0)


def shell(name, x0, x1, radius, inner, mat, axis='X'):
    def section(r):
        diagonal = r-.08 if r <= 3.5 else r-1.8
        points = [(-diagonal, -r), (diagonal, -r), (r, -diagonal), (r, diagonal),
                  (diagonal, r), (-diagonal, r), (-r, diagonal), (-r, -diagonal)]
        return points

    verts = []
    for axial, contour in ((x0, section(radius)), (x1, section(radius)),
                           (x0, section(inner)), (x1, section(inner))):
        for side, up in contour:
            verts.append((axial, side, up) if axis == 'X' else (side, axial, up))
    faces = []
    for i in range(8):
        j = (i+1)%8
        faces.extend(((i, j, j+8, i+8), (i+16, i+24, j+24, j+16),
                      (i, i+16, j+16, j), (i+8, j+8, j+24, i+24)))
    obj_data = bpy.data.meshes.new(name)
    obj_data.from_pydata(verts, [], faces)
    obj_data.update()
    obj = bpy.data.objects.new(name, obj_data)
    scene.collection.objects.link(obj)
    return finish(obj, name, mat, .08)


def end_cap(x, name, mat):
    points = [(-3.70,-5.50),(3.70,-5.50),(5.50,-3.70),(5.50,3.70),
              (3.70,5.50),(-3.70,5.50),(-5.50,3.70),(-5.50,-3.70)]
    corners=[(end,y,z) for end in (x-.17,x+.17) for y,z in points]
    faces=[tuple(reversed(range(8))),tuple(range(8,16))]
    faces.extend((i,(i+1)%8,(i+1)%8+8,i+8) for i in range(8))
    mesh=bpy.data.meshes.new(name)
    mesh.from_pydata(corners,[],faces)
    obj=bpy.data.objects.new(name,mesh)
    scene.collection.objects.link(obj)
    finish(obj,name,mat,.12)
    side=1 if x>0 else -1
    plate('Sealed expansion cover',(x+side*.36,0,.25),(.43,4.8,4.4),frame,.23)
    plate('Expansion hatch pressure plate',(x+side*.65,0,.25),(.22,2.25,2.4),midgray,.14)
    for y in (-1.85,1.85):
        plate('Expansion lock receiver',(x+side*.66,y,.25),(.19,.46,3.05),orange,.04)


for name, bounds, mat in (('Habitation pressure module',(-22,-5),hull),
                          ('Equipment pressure module',(5,22),equipment)):
    start, end = bounds
    shell(name, start, end, 5.50, 3.5, mat)
    for axial in (start+.08, start+3.5, start+8.5, start+13.5, end-.65):
        shell(name+' reinforcement ring',axial,axial+.50,5.72,5.32,frame)
    for x in range(start+2,end-1,2):
        for side in (-1,1):
            plate('Long pressure plate seam',(x,side*5.52,-1.25),(1.85,.08,.14),midgray,.015)
            plate('External systems guard',(x,side*4.9,3.75),(1.63,.23,.42),frame,.04)
            if mat==hull and x in (start+2,start+4,start+8,start+10,start+12):
                plate('Observation window recess',(x,side*5.55,.7),(1.68,.24,1.30),frame,.11)
                plate('Observation window',(x,side*5.69,.7),(1.31,.05,.89),glass,.06)
            if mat==equipment:
                plate('External equipment bay',(x,side*5.76,.8),(1.40,.60,2.50),midgray,.1)
    for side in (-1,1):
        plate('Orange hull access stripe',((start+end)/2,side*5.523,-2.2),(end-start-.8,.045,.42),orange,.025)

shell('Cross-junction hull',-5,5,5.85,3.5,midgray)
end_cap(-21.96,'Habitation end pressure bulkhead',hull)
end_cap(21.96,'Service end pressure bulkhead',equipment)
for x in (-4.6,4.1):
    shell('Cross-junction flange',x,x+.50,6.08,5.6,frame)
for side in (-1,1):
    start,end=sorted((side*5.5,side*15))
    shell('Sealed docking tunnel',start,end,2.7,1.6,hull,axis='Y')
    for index, y in enumerate((side*8,side*12,side*15)):
        torus('Pressure door frame' if index<2 else 'Capture collar', (0,y,0),
              2.16 if index<2 else 2.1,.29,frame)
    for x in (-2.4,2.4):
        plate('Conduit guard rail',(x,side*10.3,0),(.4,8.4,.65),midgray,.06)
        plate('Capture indicator',(x,side*15.08,0),(.48,.18,.70),orange,.04)
    for x,z in ((0,1.98),(0,-1.98),(-1.98,0),(1.98,0)):
        plate('Mechanical capture engagement',(x,side*15.25,z),(.36,.61,.36),orange,.045)
    for side_panel in (-1,1):
        plate('Solar panel truss',(side_panel*14,side*8.12,-2.5),(13.8,.52,.58),frame,.07)
        for index in range(6):
            for part in range(4):
                plate('Photovoltaic panel',(side_panel*(10.5+index*1.33),side*(8.8+part*1.34),-2.49),
                      (1.22,1.22,.17),solar,.025)

for x in range(-22,22):
    for y in range(-3,4):
        obj=plate('Reserved internal build cell',(x+.5,y,-3.55),(.986,.986,.095),inset,.015)
        inside.objects.link(obj)
        for collection in list(obj.users_collection):
            if collection!=inside:
                collection.objects.unlink(obj)


def craft(side, name, color):
    # Outline volumes demonstrate berth separation. Real flight hardware retains its authored geometry.
    for label,y,radius,depth,mat in (
            ('capture interface',15.70,1.56,.65,frame),
            ('pressure capsule',18.77,2.48,5.50,color),
            ('propulsion and utility section',23.1,2.14,3.15,midgray),
            ('engine skirt',26.11,2.38,2.83,frame)):
        p,q=sorted((side*(y-depth/2),side*(y+depth/2)))
        shell(name+' '+label,p,q,radius,radius*.70,mat,axis='Y')
    for sx in (-1,1):
        plate(name+' RCS cluster',(sx*2.43,side*19.75,1.49),(.43,.60,.41),frame,.04)
        plate(name+' identification panel',(sx*2.51,side*18.7,.65),(.06,2.11,.55),orange,.02)
    a,b=sorted((side*27.44,side*28.14))
    shell(name+' engine bell',a,b,1.26,.88,midgray,axis='Y')


craft(-1,'Crew outline',hull)
craft(1,'Freight outline',equipment)
scene.render.engine='BLENDER_WORKBENCH'
shade=scene.display.shading
shade.color_type='MATERIAL'
shade.light='STUDIO'
shade.show_cavity=True
shade.cavity_type='BOTH'
shade.show_shadows=True
shade.background_type='WORLD'
scene.world=bpy.data.worlds.new('Deep space survey')
scene.world.color=(.025,.032,.040)
scene.render.resolution_x=1400
scene.render.resolution_y=840
scene.render.resolution_percentage=100
camera_data=bpy.data.cameras.new('Three-quarter docking survey')
camera=bpy.data.objects.new(camera_data.name,camera_data)
scene.collection.objects.link(camera)
camera.location=(49,-67,50)
camera.rotation_euler=(Vector((0,0,-.5))-camera.location).to_track_quat('-Z','Y').to_euler()
camera.data.type='ORTHO'
camera.data.ortho_scale=66
scene.camera=camera
for screen in bpy.data.screens:
    for area in screen.areas:
        if area.type=='VIEW_3D':
            space=area.spaces.active
            space.shading.color_type='MATERIAL'
            space.region_3d.view_rotation=camera.rotation_euler.to_quaternion()
            space.region_3d.view_distance=66
            space.region_3d.view_location=(0,0,0)
            space.region_3d.view_perspective='ORTHO'
scene.render.filepath=str(OUT/'s0_station_concept.png')
bpy.ops.wm.save_as_mainfile(filepath=str(OUT/'s0_station_concept.blend'),compress=True)
bpy.ops.render.render(write_still=True)
