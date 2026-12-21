PAL={
    'ink':    ('192D40',.48,.37,0),
    'base':   ('465667',.62,.39,0),
    'steel':  ('91A6B8',.76,.29,0),
    'ivory':  ('E3E7E5',.19,.31,0),
    'uv':     ('6544AD',.39,.32,0),
    'violet': ('AF78FF',.12,.24,3.2),
    'ice':    ('65E5FF',.12,.23,3.6),
    'amber':  ('FFAA42',.15,.26,2.8),
    'gold':   ('EBA634',.41,.34,0),
    'copper': ('BF7950',.74,.32,0),
    'glass':  ('163D59',.52,.145,0),
    'black':  ('101B26',.27,.44,0),
    'red':    ('FF483D',.12,.26,2.6),
    'white':  ('F1FAFF',.08,.26,2.1),
    'teal':   ('20616B',.43,.34,0),
}

def stage():
    r=scene.render
    r.engine='CYCLES'
    r.resolution_x=2560
    r.resolution_y=1600
    r.resolution_percentage=100
    r.film_transparent=False
    cy=scene.cycles
    cy.device='GPU'
    cy.samples=160
    cy.use_adaptive_sampling=True
    cy.adaptive_threshold=.012
    cy.use_denoising=True
    cy.max_bounces=8
    cy.diffuse_bounces=3
    cy.glossy_bounces=4
    cy.sample_clamp_indirect=6
    vs=scene.view_settings
    vs.view_transform='AgX'
    vs.look='AgX - Medium High Contrast'
    vs.exposure=.25

    col=bpy.data.collections.new('STAGE | Architectural')
    scene.collection.children.link(col)
    def put(name,data,pos):
        o=bpy.data.objects.new(name,data)
        col.objects.link(o)
        o.location=pos
        return o
    def aim(o,p):
        o.rotation_euler=(Vector(p)-o.location).to_track_quat('-Z','Y').to_euler()
        return o

    world=bpy.data.worlds.new('Polar Skylight')
    scene.world=world
    world.use_nodes=True
    nt=world.node_tree
    bg=next(n for n in nt.nodes if n.type=='BACKGROUND')
    bg.inputs[0].default_value=(.29,.405,.59,1)
    bg.inputs[1].default_value=.52
    path=nt.nodes.new('ShaderNodeLightPath')
    mix=nt.nodes.new('ShaderNodeMixRGB')
    mix.inputs[1].default_value=(.29,.405,.59,1)
    mix.inputs[2].default_value=(.075,.115,.185,1)
    nt.links.new(path.outputs['Is Camera Ray'],mix.inputs[0])
    nt.links.new(mix.outputs[0],bg.inputs[0])

    mesh=bpy.data.meshes.new('Infinite Slab')
    mesh.from_pydata([(-5000,-5000,0),(5000,-5000,0),
                      (5000,5000,0),(-5000,5000,0)],[],[(0,1,2,3)])
    floor=put('Graphite Ground',mesh,(0,0,-.035))
    mat=bpy.data.materials.new('Satin Basalt')
    mat.use_nodes=True
    bs=next(n for n in mat.node_tree.nodes if n.type=='BSDF_PRINCIPLED')
    bs.inputs['Base Color'].default_value=(.048,.071,.106,1)
    bs.inputs['Roughness'].default_value=.63
    bs.inputs['Metallic'].default_value=.13
    mesh.materials.append(mat)

    def light(name,pos,target,power,color,w,h=0):
        d=bpy.data.lights.new(name,'AREA' if h else 'SUN')
        d.energy=power
        d.color=color
        if h:
            d.shape='RECTANGLE'
            d.size=w
            d.size_y=h
        else:
            d.angle=math.radians(w)
        return aim(put(name,d,pos),target)

    core=(16.5,16.5,9)
    light('01 | Warm Solar',(-38,-22,78),core,3.15,
          (1,.885,.735),6.5)
    light('02 | Sky Softbox',(29,-24,39),core,18500,
          (.72,.86,1),34,24)
    light('03 | Arctic Edge',(42,48,38),core,30500,
          (.47,.71,1),25,18)
    light('04 | West Bounce',(-22,22,18),core,9500,
          (.79,.88,1),18,25)
    light('05 | Rail Strip',(42,35,65),(16,16,54),31000,
          (.55,.72,1),12,76)

    def cam(name,pos,target,lens):
        d=bpy.data.cameras.new(name)
        d.type='PERSP'
        d.sensor_fit='HORIZONTAL'
        d.sensor_width=36
        d.lens=lens
        d.clip_start=.08
        d.clip_end=1500
        d.dof.use_dof=False
        return aim(put(name,d,pos),target)

    cams=[
        cam('01 | UV Terminal Hero',(-35.5,-63.5,44.8),
            (16.5,16.5,5.8),59),
        cam('02 | Industrial Modules',(46,71,35),
            (16.5,24.5,10.7),49),
        cam('03 | Passenger Concourse',(7.5,5.2,10.68),
            (19.5,13.2,11.95),25),
        cam('04 | Orbital Ascent',(-102.5,-167.5,86),
            (16.5,16.5,50),37)
    ]
    scene.camera=cams[0]
    return cams
