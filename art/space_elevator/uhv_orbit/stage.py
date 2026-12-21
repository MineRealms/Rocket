def bridge_camera(shot,panel,interior):
    shot('KEPLER | Departure Watch',(-10.55,-57.18,59.33),(-25,-62.3,58.86),22)
    for x in (15,26,37,48):
        panel(interior,'Bridge skylight',(-x,-59,62.66),None,9,5,1250,(.78,.89,1))
        panel(interior,'Flight fill',(-x,-49,62),(-x,-54,52),8,5,1650,(1,.88,.76))

def _stage():
    sc = scene
    sc.render.engine = 'CYCLES'
    r = sc.render
    r.resolution_x, r.resolution_y = 2160, 1350
    r.resolution_percentage = 100
    r.pixel_aspect_x = r.pixel_aspect_y = 1
    r.use_border = False
    cy = sc.cycles
    cy.samples = 32
    cy.use_denoising = True
    cy.use_adaptive_sampling = True
    cy.adaptive_threshold = .035
    cy.adaptive_min_samples = 8
    cy.max_bounces = 8
    cy.diffuse_bounces = 3
    cy.glossy_bounces = 4
    cy.transmission_bounces = 6
    cy.sample_clamp_indirect = 8
    cy.blur_glossy = .5
    vs = sc.view_settings
    vs.view_transform = 'AgX'
    vs.look = 'AgX - Medium High Contrast'
    vs.exposure = .3
    vs.gamma = 1

    def group(name):
        col = bpy.data.collections.new(name)
        sc.collection.children.link(col)
        return col

    rig = group('STAGE | Orbital Illumination')
    interior = group('STAGE | Architectural Lighting')
    shots = group('STAGE | KEPLER Cameras')

    def mount(col, data, pos, target=None):
        ob = bpy.data.objects.new(data.name, data)
        col.objects.link(ob)
        ob.location = pos
        if target is not None:
            d = Vector(target) - Vector(pos)
            ob.rotation_euler = d.to_track_quat('-Z', 'Y').to_euler()
        return ob

    def sun(name, pos, energy, rgb, angle):
        light = bpy.data.lights.new(name, 'SUN')
        light.energy = energy
        light.color = rgb
        light.angle = math.radians(angle)
        mount(rig, light, pos, (0, 0, 32))

    sun('Sol | Ceramic Key', (-440,-580,695),
        4.35, (1,.925,.815), 3.2)
    sun('Limb | Glacial Edge', (520,420,246),
        3.15, (.43,.71,1), 4.5)
    sun('Earth | Ocean Albedo', (105,-210,-520),
        1.45, (.53,.73,1), 44)
    sun('Sky | Forward Scatter', (385,-615,115),
        .65, (.76,.875,1), 32)

    def panel(col, name, pos, target, w, h, power, rgb):
        light = bpy.data.lights.new(name, 'AREA')
        light.shape = 'RECTANGLE'
        light.size = w
        light.size_y = h
        light.energy = power
        light.color = rgb
        return mount(col, light, pos, target)

    # Broad reflection cards for graphite armor and exposed guideways.
    panel(rig, 'Apron | Port Softbox', (-145,-195,102),
          (-38,-76,31), 105,54,58000, (.79,.89,1))
    panel(rig, 'Apron | Starboard Return', (163,-162,54),
          (49,-86,27), 78,38,32000, (1,.86,.71))
    panel(rig, 'Keel | Rail Wash', (68,-104,-64),
          (5,-16,-7), 64,32,33500, (.52,.77,1))

    for j,(y,z,power) in enumerate([
            (-56,-7.9,310), (-46,-7.6,390), (-38,-7.7,285)]):
        panel(interior, 'P07 | Ceiling %02d' % (j+1),
              (17,y,z), None, 3.6,5.4,power,
              (.79,.91,1) if j != 1 else (1,.935,.84))

    for j,x in enumerate(range(-56,57,14)):
        panel(interior, 'Concourse | Skylight %02d' % (j+1),
              (x,-66,42.6), None, 10,3.2,3150,
              (.79,.90,1) if j%3 else (1,.925,.81))
    for j,x in enumerate((-48,-16,16,48)):
        panel(interior, 'Concourse | Interior Bounce %02d' % (j+1),
              (x,-65,37.5), (x,-72,28.5),
              12,2.4,950, (.64,.82,1))

    cameras = []
    def shot(name, pos, aim, lens, ortho=0):
        data = bpy.data.cameras.new(name)
        data.sensor_fit = 'HORIZONTAL'
        data.sensor_width = 36
        data.clip_start = .08
        data.clip_end = 20000
        data.lens = lens
        data.dof.use_dof = False
        data.dof.focus_distance = (Vector(pos)-Vector(aim)).length
        if ortho:
            data.type = 'ORTHO'
            data.ortho_scale = ortho
        ob = mount(shots, data, pos, aim)
        if pos[:2] == aim[:2]:
            ob.rotation_euler = (0,0,0)
        cameras.append(ob)

    shot('01 TITAN | Orbital Arrival',
         (350,-1100,505), (0,0,35), 68)
    shot('02 KEPLER | Eight Car Ascension',
         (112,-154,-77), (5,-8,7), 34)
    shot('03 TITAN | Zenith Plan',
         (0,0,1150), (0,0,30), 50, 606)
    shot('04 KEPLER | Industrial Apron',
         (84,-153,65), (43,-96,34), 36)
    shot('05 P07 | Passenger Cabin',
         (17,-61,-10.3), (17,-46,-9.75), 18)
    shot('06 KEPLER | Departure Concourse',
         (24,-66,28), (-10,-71,31), 20)
    shot('07 TITAN | Crown Assembly',
         (116,-246,158), (0,0,108), 47)
    shot('08 TITAN | Front Elevation',
         (0,-1050,30.5), (0,0,30.5), 50, 590)
    bridge_camera(shot,panel,interior)
    shot('10 TITAN - Command Bastion',(-42,-184,-24),(22,-103,18),28.5)
    shot('11 KEPLER - Departures Hall',(18.0,-71.5,27.6),(16.15,-59.3,31.3),20.5)
    shot('12 TITAN | Threshold of Orbit',(-108,-238,83),(0,0,39),20)
    shot('13 KEPLER | Earthside Anchorage',(228,-191,213),(24,-22,53),23.5)
    sc.camera = cameras[0]
    return cameras

cams = _stage()
