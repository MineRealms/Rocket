"""blender --background --factory-startup --python art/fauna32/studio.py"""
from pathlib import Path
import bpy, math, json, sys
from mathutils import Matrix, Vector, Euler
from math import radians

root=Path(__file__).resolve().parents[2]
work=root/'.local-cache/p1'
assets=root/'forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra/textures/entity'
data=json.loads((work/'geometry.json').read_text())
scene=bpy.context.scene
bpy.ops.wm.read_factory_settings(use_empty=True)
scene=bpy.context.scene
scene.name='Astra | Field studies'
scene.render.engine='CYCLES'
scene.cycles.samples=12
scene.cycles.max_bounces=2
scene.cycles.use_denoising=False
scene.cycles.use_adaptive_sampling=False
scene.render.film_transparent=True
scene.render.image_settings.file_format='PNG'
scene.render.image_settings.color_mode='RGBA'
scene.render.resolution_percentage=100
scene.view_settings.view_transform='Standard'
scene.world=bpy.data.worlds.new('Ambient')
scene.world.color=(.47,.52,.64)
def sun(name,angles,power,c):
    light=bpy.data.lights.new(name,'SUN')
    light.energy=power
    light.color=c
    light.angle=.22
    obj=bpy.data.objects.new(name,light)
    scene.collection.objects.link(obj)
    obj.rotation_euler=Euler(tuple(map(radians,angles)))
sun('Warm key',(43,-34,-17),2.12,(1,.91,.78))
sun('Glacial rim',(-54,38,10),2.6,(.59,.84,1))
sun('Fill',(66,39,0),.62,(.72,.86,1))

def material(path,suffix):
    mat=bpy.data.materials.new(path.stem+suffix)
    mat.use_nodes=True
    n=mat.node_tree.nodes
    n.clear()
    out=n.new('ShaderNodeOutputMaterial')
    out.location=(240,0)
    shader=n.new('ShaderNodeBsdfDiffuse')
    tex=n.new('ShaderNodeTexImage')
    tex.image=bpy.data.images.load(str(path))
    tex.image.pack()
    tex.interpolation='Closest'
    tex.location=(-330,0)
    mat.node_tree.links.new(tex.outputs['Color'],shader.inputs['Color'])
    mat.node_tree.links.new(shader.outputs[0],out.inputs[0])
    return mat

def geometry(name,W,H,tree,reverse=False):
    points,faces,uv=[],[],[]
    def part(node,transform):
        p,(x,y,z,a,b,c),boxes,children=node
        if name=='well_listener' and p.startswith('shell'):
            b=int(p[-1])*math.pi/2+math.pi/4
            a=-.35
        if name=='mirror_moth' and p in ('right','left'):c=.30 if p=='right' else -.30
        if name=='lunar_ward' and p=='petal':a=.31
        if name=='archive_guardian' and p.startswith('shield'):
            x,c=(-5,-.34) if p=='shield0' else (5,.34)
        if name=='blind_prelate' and p=='halo':c=.36
        if name.startswith('proxima_') and ('guide' in name or 'tender' in name) and p in ('limb0','limb1'):a=-.26
        if name in ('silent_priest','well_patrol','echo_guard','light_gatherer','blind_prelate') and p=='right_arm':a=-.42
        if name=='corona_jelly' and p.startswith('arm'):a=.39
        if name.startswith('venus_') and p.startswith('limb'):c=(-1 if int(p[-1])%2 else 1)*(.26 if name.endswith('oracle') else .52)
        t=transform@Matrix.Translation((x,y,z))@Euler((a,b,c),'XYZ').to_matrix().to_4x4()
        for u,v,x,y,z,w,h,d,g,mirror in boxes:
            x1,y1,z1=x+w+g,y+h+g,z+d+g
            x,y,z=x-g,y-g,z-g
            if mirror:x,x1=x1,x
            start=len(points)
            for zz in (z,z1):
                for xx,yy in [(x,y),(x1,y),(x1,y1),(x,y1)]:
                    pt=t@Vector((xx,yy,zz))
                    points.append(Vector((pt.x,pt.z,-pt.y)))
            def quad(ids,s,t,s1,t1):
                if mirror:ids=ids[::-1]
                faces.append(tuple(i+start for i in ids))
                coords=[(s1,t),(s,t),(s,t1),(s1,t1)]
                if mirror:coords.reverse()
                uv.extend([((u+i)/W,1-(v+j)/H) for i,j in coords])
            quad([5,4,0,1],d,0,d+w,d)
            quad([2,3,7,6],d+w,d,d+2*w,0)
            quad([0,4,7,3],0,d,d,d+h)
            quad([1,0,3,2],d,d,d+w,d+h)
            quad([5,1,2,6],d+w,d,2*d+w,d+h)
            quad([4,5,6,7],2*d+w,d,2*d+2*w,d+h)
        for child in children:part(child,t)
    part(tree,Matrix.Identity(4))
    flying=name in ('mirror_moth','redlight_skimmer','sulfur_glider')
    low=name in ('fissure_lurker','salt_swarm','mercury_scree_beetle','mercury_rift_spider','iceshell_stalker','mossback','rift_borer','proxima_suncrest','seam_mender')
    angle=43 if flying else 26 if low else 12
    rot=Matrix.Rotation(radians(angle),3,'X')@Matrix.Rotation(radians(-142 if reverse else 25 if not low else 34),3,'Z')
    points=[rot@pt for pt in points]
    lo=Vector(min(v[i] for v in points) for i in range(3))
    hi=Vector(max(v[i] for v in points) for i in range(3))
    center=(lo+hi)*.5
    scale=1.78/max(hi.x-lo.x,hi.z-lo.z)
    mesh=bpy.data.meshes.new(name)
    mesh.from_pydata([(pt-center)*scale for pt in points],[],faces)
    layer=mesh.uv_layers.new()
    for loop,coord in zip(layer.data,uv,strict=True):loop.uv=coord
    mesh.update()
    return mesh

names=list(data)
pages={'luna':names[:5],'mars':names[5:17],'venus':names[17:27],'mercury':names[27:32],'proxima':names[32:39],'bandfolk':names[42:],'new':names[39:42]}
(work/'pages.json').write_text(json.dumps(pages))
cams={}
for index,(page,items) in enumerate(pages.items()):
    coll=bpy.data.collections.new(page.upper())
    scene.collection.children.link(coll)
    offset=index*14
    for j,name in enumerate(items):
        mesh=geometry(name,*data[name])
        folders=(root/'art/fauna32/original',assets)
        if page=='bandfolk':
            folders=(root/'art/fauna32/bandfolk',root/'forge-1.20.1-47.4.29-mdk/astra-civilization/src/main/resources/assets/bandfolk/textures/entity')
        for k,folder in enumerate(folders):
            if page=='new':
                tag=' / dorsal' if k else ' / front'
                folder=assets
                if k:mesh=geometry(name,*data[name],reverse=True)
            else:tag=' / 32x' if k else ' / 16x'
            obj=bpy.data.objects.new(name+tag,mesh.copy() if k else mesh)
            coll.objects.link(obj)
            obj.data.materials.clear()
            obj.data.materials.append(material(folder/(name+'.png'),tag))
            obj.location=(offset+4*(j%2)+2*k,0,-2*(j//2))
    cam=bpy.data.cameras.new(page)
    cam.type='ORTHO'
    obj=bpy.data.objects.new('Camera | '+page,cam)
    coll.objects.link(obj)
    rows=(len(items)+1)//2
    obj.location=(offset+3,-12,1-rows)
    obj.rotation_euler[0]=math.pi/2
    cam.ortho_scale=max(8,rows*2)
    cams[page]=(obj,rows)
    marker=scene.timeline_markers.new(page,frame=index+1)
    marker.camera=obj
    scene.render.resolution_x=4*448
    scene.render.resolution_y=rows*448
    cam.ortho_scale=12
scene.render.resolution_y=6*448
scene.frame_start=1
scene.frame_end=len(pages)
scene.frame_set(1)
scene.camera=cams['luna'][0]
for screen in bpy.data.screens:
    for area in screen.areas:
        if area.type=='VIEW_3D':
            area.spaces.active.region_3d.view_perspective='CAMERA'
            area.spaces.active.shading.color_type='TEXTURE'
            area.spaces.active.overlay.show_overlays=False
bpy.context.preferences.filepaths.save_version=0
bpy.ops.wm.save_as_mainfile(filepath=str(work/'Astra-Fauna-AB.blend'),compress=True)
for i,(page,(cam,rows)) in enumerate(cams.items()):
    if '--' in sys.argv and page not in sys.argv[sys.argv.index('--')+1:]:continue
    scene.frame_set(i+1)
    scene.camera=cam
    scene.render.resolution_y=rows*448
    cam.data.ortho_scale=max(8,rows*2)
    scene.render.filepath=str(work/f'{page}_raw.png')
    bpy.ops.render.render(write_still=True)
