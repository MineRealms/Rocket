def stage():
    from itertools import product
    D=bpy.data
    R=scene.render
    R.engine='CYCLES'
    R.resolution_x,R.resolution_y=1920,1440
    R.resolution_percentage=100
    R.pixel_aspect_x=R.pixel_aspect_y=1
    R.film_transparent=False
    R.use_border=False
    C=scene.cycles
    C.device='CPU'
    for backend in ('OPTIX','CUDA'):
        try:
            p=bpy.context.preferences.addons['cycles'].preferences
            p.compute_device_type=backend
            p.refresh_devices()
            devices=p.get_devices_for_type(backend)
            if any(d.type==backend for d in devices):
                for d in p.devices:
                    d.use=d.type==backend
                C.device='GPU'
                break
        except Exception:
            continue
    C.samples=32
    C.use_denoising=True
    C.denoiser='OPENIMAGEDENOISE'
    C.denoising_input_passes='RGB_ALBEDO_NORMAL'
    C.use_adaptive_sampling=True
    C.adaptive_threshold=.018
    C.adaptive_min_samples=12
    C.max_bounces=7
    C.diffuse_bounces=3
    C.glossy_bounces=4
    C.transmission_bounces=5
    C.sample_clamp_indirect=6
    C.blur_glossy=.45
    V=scene.view_settings
    V.view_transform='AgX'
    V.look='AgX - Medium High Contrast'
    V.exposure=.35
    V.gamma=1

    col=D.collections.new('TITAN | Photographic Stage')
    scene.collection.children.link(col)
    def put(data,pos):
        o=D.objects.new(data.name,data)
        col.objects.link(o)
        o.location=pos
        return o
    def aim(o,target):
        o.rotation_euler=(Vector(target)-o.location).to_track_quat('-Z','Y').to_euler()

    w=D.worlds.new('Polar Studio')
    scene.world=w
    w.use_nodes=True
    bg=next(n for n in w.node_tree.nodes if n.type=='BACKGROUND')
    bg.inputs[0].default_value=(.47,.61,.82,1)
    bg.inputs[1].default_value=.62

    mesh=D.meshes.new('Seamless Slate')
    mesh.from_pydata([(-2200,-2200,0),(2200,-2200,0),
                      (2200,2200,0),(-2200,2200,0)],[],[(0,1,2,3)])
    floor=put(mesh,(0,0,-.15))
    mat=D.materials.new('Studio | Basalt Blue')
    mat.use_nodes=True
    bs=next(n for n in mat.node_tree.nodes if n.type=='BSDF_PRINCIPLED')
    bs.inputs['Base Color'].default_value=(.052,.076,.109,1)
    bs.inputs['Roughness'].default_value=.81
    bs.inputs['Specular IOR Level'].default_value=.23
    floor.data.materials.append(mat)

    def light(name,pos,color,power,size,target=(0,0,85),sun=False):
        l=D.lights.new(name,'SUN' if sun else 'AREA')
        l.energy=power
        l.color=color
        if sun:
            l.angle=math.radians(size)
        else:
            l.shape='DISK'
            l.size=size
        aim(put(l,pos),target)
    light('01 | Solar Key',(-235,-325,390),(1,.855,.715),4.25,4.2,sun=True)
    light('02 | Glacial Rim',(220,205,315),(.48,.73,1),1150000,155,(0,0,120))
    light('03 | Facade Softbox',(185,-240,144),(.75,.87,1),320000,180,(0,-38,55))
    light('04 | Crown Strip',(-155,80,320),(.84,.93,1),490000,125,(0,0,166))

    cameras=[]
    def camera(name,pos,target,lens):
        d=D.cameras.new(name)
        d.sensor_fit='HORIZONTAL'
        d.sensor_width=36
        d.lens=lens
        d.clip_start=.08
        d.clip_end=3000
        o=put(d,pos)
        aim(o,target)
        cameras.append(o)
        return o

    a,e=map(math.radians,(32,24))
    eye=Vector((math.sin(a)*math.cos(e),-math.cos(a)*math.cos(e),math.sin(e)))
    hero=camera('01 | Titan Ascendant',eye*720,(0,0,0),50)
    hero.data.type='ORTHO'
    q=hero.rotation_euler.to_quaternion()
    pts=[]
    for r,lo,hi in [(112,-.15,26),(99,26,55),(82,55,196),(32,196,252)]:
        for xyz in product((-r,r),(-r,r),(lo,hi)):
            pts.append(q.inverted()@Vector(xyz))
    X,Y=[list(t) for t in zip(*pts)][:2]
    center=Vector(((min(X)+max(X))/2,(min(Y)+max(Y))/2,0))
    hero.location=eye*720+q@center
    hero.data.ortho_scale=max(max(X)-min(X),(max(Y)-min(Y))*4/3)/.878
    camera('02 | Departure Concourse',(0,-242,78),(0,-68,42),28)
    camera('03 | Passenger 07',(17,-58.2,34.25),(17,-50,34.5),17)
    camera('04 | Thermal Exchange',(38,-132,15),(34,-88,18),34)
    camera('05 | Magnetic Spine',(41,-153,105),(8,-21,68),31)
    camera('06 | Titan Cabin',(17,-49.25,34.15),(14,-40,34.05),18)
    camera('07 | Ground Atrium',(4,-135,6),(0,-90,10),23)

    import bpy as _bpy
    for i,y in enumerate((-45.2,-37.4)):
        d=_bpy.data.lights.new(f'Cabin Softbox {i+1:02d}','AREA')
        d.shape='RECTANGLE'
        d.size=6.4
        d.size_y=5.8
        d.energy=280
        d.color=(.84,.93,1.0)
        o=put(d,(17,y,36.7))
        o.rotation_euler=(0,0,0)


    # TITAN INTERIOR PHOTOGRAPHY
    camera('08_ZPM_UV_Machine_Hall',(0,-80,6),(0,-54,9),24)
    camera('09_UHV_Dispatch_Deck',(0,-76,35.2),(0,-56,36),23)

    for idx,yy in enumerate((-74,-64,-54)):
        light('TITAN Hall Skylight %02d'%idx,
              (0,yy,23.6),(.72,.85,1.0),3800,8,
              target=(0,yy,1.2))
        for side in (-1,1):
            light('TITAN Cabinet Wash %d %d'%(idx,side),
                  (side*1.8,yy-1.8,13.5),
                  (.54,.78,1.0) if side<0 else (1.0,.77,.55),
                  775,4.6,target=(side*7.3,yy+1.6,7.0))
    light('TITAN Hall Perspective Rim',
          (0,-52,15),(.32,.68,1.0),2300,5,
          target=(0,-72,4))
    light('TITAN Hall Entrance Bounce',
          (0,-78,5.8),(.83,.91,1.0),680,5,
          target=(0,-64,8))

    light('TITAN Dispatch Key',
          (-8.6,-63.2,41.4),(.84,.92,1.0),462.5,5.4,
          target=(-1.5,-61,36.5))
    light('TITAN Dispatch Warm Fill',
          (8.8,-62.8,40.4),(1.0,.68,.42),262.5,4.2,
          target=(2,-61,35.6))
    light('TITAN Dispatch Overhead',
          (-3.4,-62.4,42.6),(.61,.81,1.0),362.5,5.6,
          target=(0,-65,32.2))
    light('TITAN Dispatch Console Bounce',
          (7.8,-64.2,37.9),(.46,.78,1.0),90,3.5,
          target=(0,-61,36.8))
    for side in (-1,1):
        light('TITAN Dispatch Rim %d'%side,
              (side*9.2,-61.8,40.2),(.36,.69,1.0),
              155,2.6,target=(side*4.5,-62,36.5))


    camera('10_UHV_Cargo_Interior',
           (-16.68,-49.36,33.72),(-17.18,-36.2,34.18),22)
    light('TITAN Cargo Entry Softbox',
          (-18.35,-46.1,36.76),(.79,.89,1.0),430,3.6,
          target=(-16.2,-43.8,32.65))
    light('TITAN Cargo Bay Softbox',
          (-15.72,-38.1,36.76),(1.0,.79,.57),510,3.8,
          target=(-17.85,-36.9,32.8))

    scene.camera=hero
    return cameras

cams=stage()
