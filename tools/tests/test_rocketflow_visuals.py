"""Release and optional offscreen checks for the RocketFlow launch visuals."""
from hashlib import sha256
import json
from pathlib import Path
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
LIBS = ROOT / 'forge/libs'
ASSETS = ROOT / 'forge/src/main/resources/assets/immersiveastra'
PACK = LIBS / 'shaderpacks/RocketFlow_ROCKET.zip'


class RocketFlowVisuals(unittest.TestCase):
    def test_elevator_steel(self):
        from struct import unpack_from
        for family in ('heavy', 'standard'):
            for tier in (1, 2):
                name = f'{family}_cable_32m_lod{tier}.glb'
                glb = (ASSETS/'spacecraft/elevator/compiled'/f'{family}_modules'/name).read_bytes()
                self.assertEqual(unpack_from('<I', glb, 8)[0], len(glb))
                model = json.loads(glb[20:20+unpack_from('<I', glb, 12)[0]])
                for mesh in model['meshes']:
                    for part in mesh['primitives']:
                        attrs = part['attributes']
                        self.assertEqual(model['accessors'][attrs['POSITION']]['count'],
                                         model['accessors'][attrs['TEXCOORD_0']]['count'])
                        pbr = model['materials'][part['material']]['pbrMetallicRoughness']
                        image = model['textures'][pbr['baseColorTexture']['index']]['source']
                        self.assertEqual(model['images'][image]['mimeType'], 'image/png')
        with ZipFile(PACK) as pack:
            self.assertIn(b'0.25 * iaCable', pack.read('shaders/program/gbuffers_entities.glsl'))
            self.assertIn(b'IA_CABLE_FOG', pack.read('shaders/program/deferred1.glsl'))

    def test_packaged_sources(self):
        bundle = json.loads((LIBS / 'bundle.json').read_text(encoding='utf8'))
        entry = next(item for item in bundle['resources'] if item['file'] == PACK.relative_to(LIBS).as_posix())
        self.assertEqual(entry['size'], PACK.stat().st_size)
        self.assertEqual(entry['sha256'], sha256(PACK.read_bytes()).hexdigest())
        with ZipFile(PACK) as pack:
            self.assertIsNone(pack.testzip())
            self.assertEqual(len(pack.namelist()), len(set(pack.namelist())))
            for path in [ASSETS / 'shaders/include/station_sky.glsl',
                         ASSETS / 'shaders/include/planet_sky.glsl',
                         ROOT / 'shaderpack-extension/overrides/shaders/lib/rocket/rocket_atmosphere.glsl',
                         ROOT / 'shaderpack-extension/overrides/shaders/lib/rocket/station_lighting.glsl']:
                actual = pack.read('shaders/lib/rocket/' + path.name).decode().replace('\r\n', '\n')
                self.assertEqual(actual, path.read_text(encoding='utf8'), path.name)
            for shader in ['gbuffers_entities', 'gbuffers_spidereyes']:
                source = pack.read(f'shaders/program/{shader}.glsl')
                self.assertEqual(source.count(b'ROCKET_VAPOR_SCATTERING'), 1)
            window = pack.read('shaders/program/deferred1.glsl')
            self.assertNotIn(b'astraSkyRay', window)
            self.assertIn(b'normalize(mat3(gbufferModelViewInverse) * nViewPos)', window)

    def context(self):
        try:
            import moderngl as gl
        except ImportError:
            self.skipTest('Requires ModernGL')
        try:
            ctx = gl.create_standalone_context()
        except Exception as error:
            self.skipTest(f'No offscreen OpenGL context: {error}')
        self.addCleanup(ctx.release)
        return ctx

    def test_off_axis_earth_disc(self):
        ctx = self.context()
        with ZipFile(PACK) as pack:
            shared = pack.read('shaders/lib/rocket/station_sky.glsl').decode()
        vertex = """#version 330
        out vec2 uv;
        void main() {
            uv = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
            gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
        }"""
        fragment = """#version 330
        in vec2 uv;
        out float result;
        """ + shared + """
        void main() {
            vec2 plane = (uv * 2.0 - 1.0) * vec2(16.0/9.0, 1.0) * .70;
            vec3 ray = normalize(vec3(plane,1));
            result = float(astraBodyHit(ray, vec3(2.65,0,3.6)) > 0.0);
        }"""
        program = ctx.program(vertex_shader=vertex, fragment_shader=fragment)
        target = ctx.simple_framebuffer((800, 450), components=1)
        target.use()
        ctx.vertex_array(program, []).render(vertices=3)
        data = target.read(components=1)
        indices = [i for i, value in enumerate(data) if value]
        x = [i % 800 for i in indices]
        y = [i // 800 for i in indices]
        self.assertGreater(min(x), 400)
        self.assertLess(max(x), 799)
        self.assertGreater(max(y)-min(y), 120)
        # A sphere away from the optical axis projects to an ellipse in a pinhole camera.
        self.assertGreater(max(x)-min(x), max(y)-min(y))

    def test_ascent_diffuse_crossing(self):
        ctx = self.context()
        with ZipFile(PACK) as pack:
            source = pack.read('shaders/lib/lighting/mainLighting.glsl').decode()
        start = source.index('// ROCKET_CONTINUOUS_SUN')
        fragment = """#version 330
        #define OVERWORLD
        uniform float rocketReferenceAltitude, incoming;
        out vec4 color;
        void main() {
            int rocketSpacePass=1, isEyeInWater=0;
            float AstraPlanetActive=0.;
            vec3 sceneLighting = vec3(incoming), lightHighlight=vec3(0.);
            vec3 worldGeoNormal = vec3(0,0,1);
        """ + source[start:source.index('vec3 finalDiffuse =', start)] + """
            color = vec4(sceneLighting,1);
        }"""
        shader = ctx.program(vertex_shader="""#version 330
        void main() {
            vec2 xy=vec2((gl_VertexID<<1)&2,gl_VertexID&2);
            gl_Position=vec4(xy*2.-1.,0.,1.);
        }""",fragment_shader=fragment)
        target=ctx.simple_framebuffer((1,1))
        target.use()
        vao=ctx.vertex_array(shader,[])
        def sample(height,light):
            shader['rocketReferenceAltitude']=height
            shader['incoming']=light
            vao.render(vertices=3)
            return list(target.read())
        self.assertNotEqual(sample(64,.1),sample(64,.9))
        self.assertEqual(sample(448,.1),sample(448,.9))
        self.assertEqual(sample(850,.1),sample(850,.9))
        self.assertEqual(sample(1599,.1),sample(1600,.9))
        ramp=[sample(h,.12)[0] for h in range(155,418,2)]
        self.assertTrue(all(0<=b-a<=4 for a,b in zip(ramp,ramp[1:])))

    def test_orbital_fill(self):
        ctx = self.context()
        with ZipFile(PACK) as pack:
            helpers = pack.read('shaders/lib/rocket/station_lighting.glsl').decode()
            lighting = pack.read('shaders/lib/lighting/mainLighting.glsl').decode()
        fill = lighting[lighting.index('// ROCKET_ORBITAL_FILL'):lighting.index('finalDiffuse = sqrt')]
        vertex = """#version 330
        void main() {
            vec2 uv = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
            gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
        }"""
        fragment = """#version 330
        #define OVERWORLD
        out vec4 result;
        uniform int rocketSpacePass, isEyeInWater;
        uniform float AstraPlanetActive, lViewPos;
        """ + helpers + """
        void main() {
            vec3 worldGeoNormal = vec3(0,0,1);
            float vanillaAO = 1.0;
            vec3 finalDiffuse = vec3(.01);
        """ + fill + """
            result = vec4(sqrt(finalDiffuse), 1);
        }"""
        program = ctx.program(vertex_shader=vertex, fragment_shader=fragment)
        target = ctx.simple_framebuffer((1, 1))
        target.use()
        vao = ctx.vertex_array(program, [])

        def sample(height, distance=12, earth=1, water=0, planet=0.0):
            program['rocketSpacePass'] = earth
            program['rocketReferenceAltitude'] = height
            program['AstraPlanetActive'] = planet
            program['isEyeInWater'] = water
            program['lViewPos'] = distance
            vao.render(vertices=3)
            return list(target.read())

        surface = sample(64)
        self.assertEqual(surface, sample(1600, water=1))
        self.assertEqual(surface, sample(1600, earth=0))
        self.assertEqual(surface, sample(1600, planet=1.0))
        high, orbit, cabin = sample(1000), sample(1600), sample(1600, distance=1)
        self.assertTrue(all(a < b < c < d < 255 for a, b, c, d in zip(surface, high, orbit, cabin)))
        self.assertGreater(orbit[0], 120)
        self.assertGreater(orbit[2], orbit[0])

    def test_vacuum_jet_does_not_cover_sky_with_faint_pixels(self):
        ctx = self.context()
        import moderngl as gl
        from array import array
        try:
            from PIL import Image
        except ImportError:
            self.skipTest('Requires Pillow')
        with ZipFile(PACK) as pack:
            source = pack.read('shaders/program/gbuffers_spidereyes.glsl').decode()
        effect = source[source.index('// ROCKET_PLASMA_COVERAGE'):source.index('// ROCKET_VAPOR_END')]
        vertex = """#version 330
        void main() {
            vec2 uv=vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
            gl_Position=vec4(uv*2.0-1.0,0,1);
        }"""
        fragment = """#version 330
        uniform sampler2D tex;
        uniform float opacity;
        out vec4 result;
        void main() {
            vec4 glColor=vec4(.5,.7,1,.22);
            vec4 color=vec4(glColor.rgb,opacity);
        """ + effect.replace('gl_FragData[0]', 'result') + """
            result=vec4(1,0,1,1);
        }"""
        program=ctx.program(vertex_shader=vertex, fragment_shader=fragment)
        with Image.open(ASSETS / 'textures/effect/exhaust.png') as atlas:
            tex=ctx.texture(atlas.size, 4, atlas.convert('RGBA').tobytes())
        tex.use(0)
        vao=ctx.vertex_array(program, [])
        target=ctx.simple_framebuffer((64,64))
        target.use()
        ctx.enable(gl.DEPTH_TEST)
        def coverage(alpha):
            target.clear(.12,.3,.4,1,depth=1)
            program['opacity']=alpha
            vao.render(vertices=3)
            depth=array('f',target.read(attachment=-1,components=1,dtype='f4'))
            return sum(z<.99 for z in depth)/len(depth)
        self.assertEqual(coverage(.004),0)
        self.assertAlmostEqual(coverage(.0675),.5,delta=.03)
        self.assertEqual(coverage(.14),1)

    def test_vapor_against_water_depth(self):
        ctx = self.context()
        import moderngl as gl
        try:
            from PIL import Image
        except ImportError:
            self.skipTest('Requires Pillow')
        with ZipFile(PACK) as pack:
            source = pack.read('shaders/program/gbuffers_spidereyes.glsl').decode()
        effect = source[source.index('// ROCKET_VAPOR_SCATTERING'):source.index('// ROCKET_PLASMA_COVERAGE')]
        vertex = """#version 330
        uniform float z;
        out vec2 uv;
        void main() {
            uv = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
            gl_Position = vec4(uv * 2.0 - 1.0, z, 1.0);
        }"""
        fragment = """#version 330
        uniform sampler2D tex;
        in vec2 uv;
        out vec4 result;
        void main() {
            float timeAngle = 0.25;
            vec4 color = texture(tex, uv * .25) * vec4(1, .99, .99, .60);
        """ + effect.replace('gl_FragData[0]', 'result') + """
            result = vec4(1, 0, 1, 1);
        }"""
        program = ctx.program(vertex_shader=vertex, fragment_shader=fragment)
        with Image.open(ASSETS / 'textures/effect/launch_vapor.png') as atlas:
            texture = ctx.texture(atlas.size, 4, atlas.tobytes())
        texture.use(0)
        vao = ctx.vertex_array(program, [])
        target = ctx.simple_framebuffer((192, 192))
        target.use()
        target.clear(.018, .23, .50, 1, depth=.5)
        water = target.read()
        depth = target.read(attachment=-1, components=1, dtype='f4')
        ctx.enable(gl.DEPTH_TEST | gl.BLEND)
        ctx.blend_func = gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA
        target.depth_mask = False
        program['z'] = .2
        vao.render(vertices=3)
        self.assertEqual(water, target.read())
        program['z'] = -.3
        vao.render(vertices=3)
        center = (96 * 192 + 96) * 3
        first = target.read()
        self.assertEqual(water[:3], first[:3])
        self.assertGreater(first[center], water[center] + 90)
        program['z'] = -.1
        for _ in range(5):
            vao.render(vertices=3)
        rgb = target.read()[center:center+3]
        self.assertGreater(min(rgb), 225)
        self.assertLess(max(rgb)-min(rgb), 8)
        self.assertEqual(depth, target.read(attachment=-1, components=1, dtype='f4'))


if __name__ == '__main__':
    unittest.main()
