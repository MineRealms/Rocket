"""GPU ray/sphere regression. Run with ModernGL and NumPy; no Minecraft instance needed."""
import itertools
import json
import math
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2]
SHADERS = ROOT / 'forge/src/main/resources/assets/immersiveastra/shaders'
PACK = ROOT / 'shaderpack-extension/overrides/shaders/lib/rocket/rocket_atmosphere.glsl'
TRIANGLE = '''#version 330
out vec2 uv;
void main() {
    uv = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
    gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
}'''


class EarthProjection(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        try:
            import moderngl
            import numpy
        except ImportError as error:
            raise unittest.SkipTest('Requires ModernGL and NumPy') from error
        cls.gl, cls.np = moderngl, numpy
        cls.ctx = moderngl.create_standalone_context(require=330)

    @classmethod
    def tearDownClass(cls):
        cls.ctx.release()

    def sources(self):
        station = (SHADERS / 'include/station_sky.glsl').read_text(encoding='utf8')
        planet = (SHADERS / 'include/planet_sky.glsl').read_text(encoding='utf8')
        native = (SHADERS / 'core/orbit_sky.fsh').read_text(encoding='utf8')
        native = native.replace('#moj_import <immersiveastra:station_sky.glsl>', station)
        native = native.replace('#moj_import <immersiveastra:planet_sky.glsl>', planet)
        pack = PACK.read_text(encoding='utf8')
        pack = pack.replace('#include "/lib/rocket/station_sky.glsl"', station)
        pack = pack.replace('#include "/lib/rocket/planet_sky.glsl"', planet)
        return native, pack

    def native_screen(self, program):
        vertices = self.np.array([(-1, -1, 0), (3, -1, 0), (-1, 3, 0)], dtype='f4')
        buffer = self.ctx.buffer(vertices.tobytes())
        self.addCleanup(buffer.release)
        return self.ctx.vertex_array(program, [(buffer, '3f', 'Position')])

    def test_actual_ray_paths_against_analytic_sphere(self):
        np, ctx = self.np, self.ctx
        native, pack = self.sources()
        # Preserve the production main's ray preparation, including any future transforms.
        native = native[:native.index('    if (AstraPlanetActive > .5 || AstraSceneActive > .5)')]
        native += 'fragColor=vec4(view,float(astraBodyHit(view,AstraEarth)>0.0));\n}'
        vertex = (SHADERS / 'core/orbit_sky.vsh').read_text(encoding='utf8')
        normal = ctx.program(vertex_shader=vertex, fragment_shader=native)
        self.addCleanup(normal.release)
        pack = pack[:pack.index('    #ifdef ASTRA_PLANET_ENVIRONMENT')]
        pack += 'return ray;\n}'
        fragment = '''#version 330
        #define OVERWORLD
        uniform mat4 gbufferProjectionInverse, gbufferModelViewInverse;
        uniform int rocketWorldTime, rocketSpacePass, isEyeInWater;
        const float sunPathRotation=0.0;
        in vec2 uv;
        out vec4 result;
        ''' + pack + '''
        void main() {
            vec3 ray=rocketAtmosphere(vec3(0),rocketViewRay(uv),vec3(0,1,0));
            result=vec4(ray,float(astraBodyHit(ray,AstraEarth)>0.0));
        }'''
        rocket = ctx.program(vertex_shader=TRIANGLE, fragment_shader=fragment)
        self.addCleanup(rocket.release)
        screen = self.native_screen(normal)
        full = ctx.vertex_array(rocket, [])
        self.addCleanup(screen.release)
        self.addCleanup(full.release)
        target = ctx.texture((96, 64), 4, dtype='f4')
        frame = ctx.framebuffer([target])
        self.addCleanup(frame.release)
        self.addCleanup(target.release)
        frame.use()
        ctx.disable(self.gl.DEPTH_TEST | self.gl.CULL_FACE | self.gl.BLEND)
        grid = np.stack(np.meshgrid((np.arange(96)+.5)/96*2-1,
                                    (np.arange(64)+.5)/64*2-1), axis=-1)
        clips = np.concatenate([grid, np.ones((64, 96, 2))], axis=-1)
        def rotation(axis, angle):
            x, y, z = np.array(axis)/np.linalg.norm(axis)
            cross = np.array([[0,-z,y], [z,0,-x], [-y,x,0]])
            return np.eye(3)+math.sin(angle)*cross+(1-math.cos(angle))*(cross@cross)

        bob = np.eye(4)
        bob[:3,:3] = rotation((1,.3,.2), math.radians(3))
        bob[:3,3] = [.12, -.07, .02]
        for pitch, yaw, roll, fov, aspect, cabin in itertools.product(
                (0, 20, 60, 90), (0, 137), (0, 27), (45, 70, 110), (9/16, 16/9), (False, True)):
            p, y, r = map(math.radians, (pitch, yaw, roll))
            forward = np.array([-math.sin(y)*math.cos(p), -math.sin(p), math.cos(y)*math.cos(p)])
            right = np.array([-math.cos(y), 0, -math.sin(y)])
            up = np.cross(right, forward)
            rolled_right, rolled_up = right*math.cos(r)+up*math.sin(r), up*math.cos(r)-right*math.sin(r)
            camera = np.eye(4)
            camera[:3, :3] = np.column_stack([rolled_right, rolled_up, -forward])
            scene = np.eye(4)
            if cabin:
                scene[:3,:3] = rotation((.3,1,.2),math.radians(67))
            sky_view = camera.T @ scene
            sky_view[:3,3] = [-.04, .09, .03]
            world_camera = camera @ np.linalg.inv(bob)
            scale = 1/math.tan(math.radians(fov)/2)
            projection = np.array([[scale/aspect,0,.013,0], [0,scale,-.009,0],
                                   [0,0,-1.00002,-.100001], [0,0,-1,0]])
            inverse = np.linalg.inv(projection)
            expected = (clips @ inverse.T)[..., :3] @ world_camera[:3, :3].T
            expected /= np.linalg.norm(expected, axis=-1, keepdims=True)
            # Both loaders bake the bob into the projection. SkyProjection uses only
            # clip x, y, w of a direction, independently of the far plane and translation.
            clip = (projection @ bob).astype('f4') @ sky_view.astype('f4')
            sky_inverse = np.linalg.inv(clip[[0, 1, 3], :3])
            for program, name, matrix in [(normal,'SkyViewProjectionInverse',sky_inverse),
                    (rocket,'gbufferProjectionInverse',inverse), (rocket,'gbufferModelViewInverse',world_camera)]:
                program[name].write(matrix.T.astype('f4').tobytes())
            for altitude in (100, 400, 10000, 35786, 100000):
                center = np.array([0, -(6371+altitude)/6371, 0])
                tangent = math.sqrt(center @ center-1)
                for program, vao in [(normal, screen), (rocket, full)]:
                    body = center if vao is screen else scene[:3,:3] @ center
                    ray = expected @ scene[:3,:3] if vao is screen else expected
                    cosine = ray @ body
                    analytic = cosine > tangent
                    program['AstraEarth'] = tuple(body)
                    if 'AstraSceneActive' in program:
                        program['AstraSceneActive'] = 1
                    frame.clear()
                    vao.render(vertices=3)
                    pixels = np.frombuffer(frame.read(components=4,dtype='f4'), dtype='f4').reshape(64,96,4)
                    with self.subTest(pitch=pitch,yaw=yaw,roll=roll,fov=fov,aspect=aspect,cabin=cabin,altitude=altitude,path='native' if vao is screen else 'RocketFlow'):
                        tolerance = 2e-6
                        self.assertLess(float(np.max(np.abs(pixels[...,:3]-ray))), tolerance)
                        away_from_limb = np.abs(cosine-tangent) > tolerance * np.linalg.norm(center)
                        self.assertTrue(np.array_equal(pixels[...,3][away_from_limb]>.5, analytic[away_from_limb]))

    def sky_programs(self):
        native, pack = self.sources()
        normal = self.ctx.program(vertex_shader=(SHADERS/'core/orbit_sky.vsh').read_text(encoding='utf8'), fragment_shader=native)
        self.addCleanup(normal.release)
        fragment = '''#version 330
        #define OVERWORLD
        #define ASTRA_PLANET_ENVIRONMENT
        uniform mat4 gbufferProjectionInverse, gbufferModelViewInverse;
        uniform int rocketWorldTime, rocketSpacePass, isEyeInWater;
        const float sunPathRotation=-40.0;
        in vec2 uv;
        out vec4 result;
        ''' + pack + '''
        void main() {result=vec4(rocketAtmosphere(vec3(.2),rocketViewRay(uv),rocketSunVector()),1);}
        '''
        shader = self.ctx.program(vertex_shader=TRIANGLE, fragment_shader=fragment)
        self.addCleanup(shader.release)
        return normal, shader

    def test_complete_native_and_rocketflow_shaders_compile(self):
        normal, _ = self.sky_programs()
        descriptor = json.loads((SHADERS / 'core/orbit_sky.json').read_text(encoding='utf8'))
        matrices = {u['name']: u for u in descriptor['uniforms'] if u['type'].startswith('matrix')}
        self.assertEqual(set(matrices), {'SkyViewProjectionInverse'})
        self.assertEqual(matrices['SkyViewProjectionInverse']['type'], 'matrix3x3')
        self.assertEqual(matrices['SkyViewProjectionInverse']['count'], normal['SkyViewProjectionInverse'].dimension)

    def vertical_camera(self, program, scale, direction):
        # Looking straight up (+1) or down (-1), with an adjustable angular field.
        view = self.np.array([[1,0,0,0], [0,0,-direction,0], [0,direction,0,0], [0,0,0,1]], dtype='f4')
        projection = self.np.array([[scale,0,0,0], [0,scale,0,0], [0,0,0,-1], [0,0,-10,10.001]], dtype='f4')
        if 'SkyViewProjectionInverse' in program:
            rays = (view @ projection)[:3, [0,1,3]]
            program['SkyViewProjectionInverse'].write(rays.T.tobytes())
        else:
            program['gbufferProjectionInverse'].write(projection.T.tobytes())
            program['gbufferModelViewInverse'].write(view.T.tobytes())

    def test_solar_disc_during_orbital_blend(self):
        # Above the atmospheric shell, look at the zenith so only the solar disc
        # is bright. Dynamic small-angle cosines rounded to one on Iris Xe.
        np, ctx = self.np, self.ctx
        target = ctx.texture((129,129), 4, dtype='f4')
        frame = ctx.framebuffer([target])
        self.addCleanup(target.release)
        self.addCleanup(frame.release)
        frame.use()
        normal, rocket = self.sky_programs()
        masks = {}
        for program in (normal, rocket):
            native = program is normal
            vao = self.native_screen(program) if native else ctx.vertex_array(program, [])
            self.addCleanup(vao.release)
            program['AstraSun'] = (0,1,0)
            program['AstraEarth'] = (0,-1.063,0)
            program['AstraMoon'] = (0,-100,0)
            if native:
                program['SkyOpacity'] = 1
                program['SunDirection'] = (0,1,0)
                program['EarthAltitudeKm'] = 400
            else:
                program['rocketSpacePass'] = 1
                program['rocketWorldTime'] = 6000
                program['rocketEarthAltitudeKm'] = 400
            for radius in (.00465, .00465/2.6, .00015):
                program['AstraSunRadius'] = radius
                self.vertical_camera(program, 1.6*radius, 1)
                for height in (1160, 1320, 1510):
                    program['ReferenceAltitude' if native else 'rocketReferenceAltitude'] = height
                    vao.render(vertices=3)
                    red = np.frombuffer(frame.read(components=1,dtype='f4'),dtype='f4').reshape(129,129)
                    # Translate the native red threshold back to scene-linear radiance.
                    disc = red > (.9 if native else -math.log(1-.9**2.2)/1.4)
                    with self.subTest(path='native' if native else 'RocketFlow',radius=radius,height=height):
                        self.assertTrue(np.isfinite(red).all())
                        self.assertTrue(disc[64,64])
                        self.assertFalse(disc[64,0])
                        self.assertTrue(np.array_equal(disc, masks.setdefault(radius,disc)))

    def test_orbital_scene_activation_preserves_sphere_and_sky(self):
        # At the first elevator scene packet the geometric altitude is already GEO-like.
        # Both branches must draw the same sky when given the same celestial observation.
        normal, rocket = self.sky_programs()
        for program, uniforms in [(normal, {'ReferenceAltitude':1600.,'SkyOpacity':1.}),
                                  (rocket, {'rocketReferenceAltitude':1600.,'rocketSpacePass':1})]:
            self.vertical_camera(program, .3, -1)
            vao = self.native_screen(program) if program is normal else self.ctx.vertex_array(program, [])
            self.addCleanup(vao.release)
            target = self.ctx.texture((48,32),4,dtype='f4')
            frame = self.ctx.framebuffer([target])
            self.addCleanup(frame.release)
            self.addCleanup(target.release)
            frame.use()
            uniforms.update(AstraSun=(.3,.9,.1), AstraSunRadius=.00465,
                            AstraMoon=(0,1000,0), AstraLocalRadius=0.)
            for name,value in uniforms.items():
                if name in program: program[name]=value
            for altitude in (400,35786*(7599/8192)**2.05,35786*(7600/8192)**2.05,35786):
                program['AstraEarth']=(0,-1-altitude/6371,0)
                program['AstraSceneActive']=0
                vao.render(vertices=3)
                before=self.np.frombuffer(frame.read(components=4,dtype='f4'),dtype='f4')
                program['AstraSceneActive']=1
                vao.render(vertices=3)
                after=self.np.frombuffer(frame.read(components=4,dtype='f4'),dtype='f4')
                self.assertTrue(self.np.isfinite(before).all() and self.np.isfinite(after).all())
                self.assertGreater(float(before.reshape(-1,4)[:,:3].max()), 0.0)
                self.assertLess(float(self.np.max(self.np.abs(before-after))),1e-6)


if __name__ == '__main__':
    unittest.main()
