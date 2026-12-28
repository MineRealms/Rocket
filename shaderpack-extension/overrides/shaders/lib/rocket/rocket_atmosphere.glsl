// ROCKET extension, composited in scene-linear space before the pack's tonemapper.
uniform float rocketTransitionAltitude;
uniform float rocketReferenceAltitude;
uniform float rocketTerrainHeight;
uniform float rocketEarthAltitudeKm;
uniform vec3 rocketMapInfo;
uniform vec3 rocketMapOrigin;
uniform vec3 rocketWorldMapInfo;
uniform vec3 rocketWorldMapOrigin;
uniform vec3 rocketCameraForward;
uniform vec3 rocketCameraUp;
uniform vec3 rocketCameraRight;
uniform sampler2D rocketTerrain;
uniform sampler2D rocketWorldTerrain;
#define AstraEarthMap rocketWorldTerrain
#include "/lib/rocket/station_sky.glsl"
#include "/lib/rocket/planet_sky.glsl"

vec4 rocketSurfaceSample(sampler2D terrainMap, vec2 uv, int size) {
    vec2 pixel = clamp(uv * float(size) - 0.5, vec2(0.0), vec2(float(size - 1)));
    ivec2 p = ivec2(floor(pixel));
    ivec2 q = min(p + 1, ivec2(size - 1));
    vec2 f = fract(pixel);
    vec4 a = texelFetch(terrainMap, p, 0);
    vec4 b = texelFetch(terrainMap, ivec2(q.x, p.y), 0);
    vec4 c = texelFetch(terrainMap, ivec2(p.x, q.y), 0);
    vec4 d = texelFetch(terrainMap, q, 0);
    vec4 weights = vec4((1.0 - f.x) * (1.0 - f.y), f.x * (1.0 - f.y),
                        (1.0 - f.x) * f.y, f.x * f.y)
                 * step(vec4(0.001), vec4(a.a, b.a, c.a, d.a));
    float coverage = dot(weights, vec4(1.0));
    vec3 color = (a.rgb * weights.x + b.rgb * weights.y + c.rgb * weights.z + d.rgb * weights.w)
               / max(coverage, 0.0001);
    return vec4(color, coverage);
}

float rocketLocalCoverage(vec2 uv) {
    float coverage = 0.0;
    for (int i = 0; i < 12; i++) {
        float angle = float(i) * 2.39996323;
        float radius = 20.0 * sqrt((float(i) + 0.5) / 12.0);
        vec2 sampleUV = uv + vec2(cos(angle), sin(angle)) * radius / 256.0;
        ivec2 pixel = ivec2(clamp(sampleUV * 256.0, vec2(0.0), vec2(255.0)));
        coverage += step(0.001, texelFetch(rocketTerrain, pixel, 0).a);
    }
    return smoothstep(0.25, 1.0, coverage / 12.0);
}

vec3 rocketViewRay(vec2 uv) {
    vec4 view = gbufferProjectionInverse * vec4(uv * 2.0 - 1.0, 1.0, 1.0);
    return normalize(mat3(gbufferModelViewInverse) * view.xyz);
}

vec3 rocketClockSunVector() {
    float angle = fract(float(rocketWorldTime) / 24000.0 - 0.25);
    angle = (angle + (-0.5 * cos(angle * 3.14159265) + 0.5 - angle) / 3.0) * 6.28318531;
    float tilt = radians(sunPathRotation);
    return vec3(-sin(angle), cos(angle) * cos(tilt), -cos(angle) * sin(tilt));
}

vec3 rocketSunVector() {
    // The Java sun already includes the orbital and handoff blends. Finish
    // removing the pack's ground tilt before the station sky starts to draw.
    if (AstraSceneActive > .5 || rocketReferenceAltitude >= 1160.0) return normalize(AstraSun);
    float alignment = smoothstep(980.0, 1160.0, rocketReferenceAltitude);
    return normalize(mix(rocketClockSunVector(), AstraSun, alignment));
}

float rocketSceneHeight() {
    return rocketEarthAltitudeKm;
}

uint rocketStarHash(ivec3 p) {
    uint h = uint(p.x) * 73856093u ^ uint(p.y) * 19349663u ^ uint(p.z) * 83492791u;
    h ^= h >> 16u;
    h *= 2246822519u;
    return h ^ (h >> 13u);
}

vec2 rocketShell(vec3 origin, vec3 direction, float radius) {
    float radialDistance = length(origin);
    float b = dot(origin, direction);
    // Factoring the radius difference keeps precision with a large virtual planet.
    float c = (radialDistance - radius) * (radialDistance + radius);
    float discriminant = b * b - c;
    if (discriminant < 0.0) return vec2(-1.0);
    float root = sqrt(discriminant);
    return vec2(-b - root, -b + root);
}

vec2 rocketAirDensity(vec3 position) {
    float altitude = max(length(position) - 6371.0, 0.0);
    return exp(-altitude / vec2(8.5, 1.2));
}

vec3 rocketScattering(vec3 ray, vec3 sun, out vec3 transmission) {
    const float radius = 6371.0;
    const vec3 betaRayleigh = vec3(0.0058, 0.0135, 0.0331);
    const vec3 betaMie = vec3(0.004);
    float sceneHeight = rocketSceneHeight();
    vec3 eye = vec3(0.0, radius + sceneHeight, 0.0);
    vec2 shell = rocketShell(eye, ray, radius + 100.0);
    transmission = vec3(1.0);
    if (shell.y <= 0.0) return vec3(0.0);
    float start = max(shell.x, 0.0), finish = shell.y;
    vec2 ground = rocketShell(eye, ray, radius);
    bool groundHit = ground.x > 0.0 && ground.x < finish;
    if (groundHit) finish = ground.x;
    vec2 viewDepth = vec2(0.0);
    vec3 sumRayleigh = vec3(0.0), sumMie = vec3(0.0);
    for (int i = 0; i < 12; i++) {
        float u0 = float(i) / 12.0, u1 = float(i + 1) / 12.0;
        float t0 = mix(start, finish, u0 * u0);
        float t1 = mix(start, finish, u1 * u1);
        float stepLength = t1 - t0;
        vec3 position = eye + ray * (0.5 * (t0 + t1));
        vec2 segmentDepth = rocketAirDensity(position) * stepLength;
        viewDepth += segmentDepth * 0.5;
        vec2 shadow = rocketShell(position, sun, radius);
        if (shadow.x <= 0.0) {
            float lightDistance = max(rocketShell(position, sun, radius + 100.0).y, 0.0);
            vec2 lightDepth = vec2(0.0);
            // Quadratic spacing resolves the dense air close to each sample.
            for (int j = 0; j < 4; j++) {
                float v0 = float(j) / 4.0, v1 = float(j + 1) / 4.0;
                float s0 = lightDistance * v0 * v0;
                float s1 = lightDistance * v1 * v1;
                lightDepth += rocketAirDensity(position + sun * (0.5 * (s0 + s1))) * (s1 - s0);
            }
            vec2 opticalDepth = viewDepth + lightDepth;
            vec3 attenuation = exp(-betaRayleigh * opticalDepth.x - betaMie * opticalDepth.y * 1.1);
            sumRayleigh += attenuation * segmentDepth.x;
            sumMie += attenuation * segmentDepth.y;
        }
        viewDepth += segmentDepth * 0.5;
    }
    transmission = exp(-betaRayleigh * viewDepth.x - betaMie * viewDepth.y * 1.1);
    float mu = clamp(dot(ray, sun), -1.0, 1.0);
    float phaseRayleigh = 3.0 * (1.0 + mu * mu) / (16.0 * 3.14159265);
    const float g = 0.76;
    float phaseMie = (1.0 - g * g) / (4.0 * 3.14159265 * pow(1.0 + g * g - 2.0 * g * mu, 1.5));
    return 12.0 * (betaRayleigh * phaseRayleigh * sumRayleigh + betaMie * phaseMie * sumMie);
}

vec3 rocketAtmosphere(vec3 original, vec3 ray, vec3 sun) {
    if (AstraPlanetActive < -.5) return original;
    float orbitalView = AstraSceneActive > .5 ? 1.0 : smoothstep(720.0,1400.0,rocketReferenceAltitude);
    #ifdef ASTRA_PLANET_ENVIRONMENT
        if (AstraPlanetActive > .5 && isEyeInWater == 0)
            return astraPlanetSky(ray, AstraSceneActive > .5);
    #endif
    if (AstraSceneActive > .5 && isEyeInWater == 0) return astraStationSky(ray);
    #ifndef OVERWORLD
        return original;
    #endif
    if (rocketSpacePass == 0) return original;
    float height = rocketReferenceAltitude;
    float ascent = smoothstep(180.0, 1160.0, height);
    if (ascent <= 0.0 || isEyeInWater != 0) return original;
    // Converge on the destination shading before changing world contexts.
    float orbitalSolution = smoothstep(1160.0, 1510.0, height);
    if (orbitalSolution >= 1.0) return astraStationSky(ray);
    vec3 transmission;
    vec3 sky = rocketScattering(ray, sun, transmission);
    float sceneHeight = rocketSceneHeight();
    vec3 groundEye = vec3(0.0, 6371.0 + sceneHeight, 0.0);
    vec2 groundShell = rocketShell(groundEye, ray, 6371.0);
    bool hitsGround = ray.y < -0.0001 && groundShell.x > 0.0;
    // Hand off the disc while both directions still coincide. Once aligned,
    // both the scattering and station passes draw the same apparent solar disc.
    float celestial = smoothstep(0.997, 0.9995, abs(dot(ray, sun)));
    float discWeight = smoothstep(720.0, 980.0, height);
    sky = mix(sky, max(sky, original), celestial * (1.0 - discWeight));
    if (!hitsGround) {
        sky += vec3(5.5, 4.9, 3.9) * astraSunDisc(ray, sun) * discWeight;
    }
    uint starHash = rocketStarHash(ivec3(floor(ray * 650.0)));
    float star = float(starHash % 1100u == 0u && !hitsGround);
    float starVisibility = exp(-dot(sky, vec3(0.2126, 0.7152, 0.0722)) * 18.0);
    vec3 starColor = mix(vec3(0.78, 0.86, 1.0), vec3(1.0, 0.90, 0.76), float(starHash % 37u) / 36.0);
    sky += star * starColor * 0.6 * ascent * starVisibility * transmission;

    if (!hitsGround && orbitalView > 0.0)
        sky += astraNebula(ray) * starVisibility * transmission * orbitalView;

    if (hitsGround) {
        // Both resolutions share this hit. Terrain height never moves either map.
        float worldHeight = max(rocketTerrainHeight, 1.0);
        vec2 surfaceOffset = ray.xz * groundShell.x * worldHeight / max(sceneHeight, 0.01);
        vec2 local = rocketMapInfo.xy + surfaceOffset;
        vec2 wideLocal = rocketWorldMapInfo.xy + surfaceOffset;
        vec2 wideUV = wideLocal / max(rocketWorldMapInfo.z, 1.0) + 0.5 + 0.5 / 128.0;
        float wideEdge = max(abs(wideUV.x - 0.5), abs(wideUV.y - 0.5));
        vec4 wideTerrain = rocketSurfaceSample(rocketWorldTerrain, wideUV, 128);
        float wideKnown = wideTerrain.a * (1.0 - smoothstep(0.46, 0.5, wideEdge));
        vec3 surfaceColor = mix(vec3(0.14, 0.17, 0.19), wideTerrain.rgb, wideKnown);
        float detailBlend = 1.0 - smoothstep(900.0, 1400.0, height);
        if (detailBlend > 0.0) {
            vec2 uv = local / max(rocketMapInfo.z, 1.0) + 0.5 + 0.5 / 256.0;
            float edge = max(abs(uv.x - 0.5), abs(uv.y - 0.5));
            vec4 terrain = rocketSurfaceSample(rocketTerrain, uv, 256);
            float known = terrain.a * (1.0 - smoothstep(0.28, 0.5, edge)) * rocketLocalCoverage(uv);
            surfaceColor = mix(surfaceColor, terrain.rgb, known * detailBlend);
        }
        vec3 ground = pow(surfaceColor, vec3(2.2)) * (0.025 + 1.25 * max(sun.y, 0.0));
        // Keep the sampled Minecraft terrain during ascent. Resolve the spherical
        // orbital surface as the moving local atlas loses resolution.
        if (orbitalView > 0.0) {
            vec3 normal = normalize(groundEye + ray * groundShell.x);
            ground = mix(ground, astraOrbitEarth(normal, sun, ray), orbitalView);
        }
        ground = ground * transmission + sky;
        float mapBlend = smoothstep(240.0, 640.0, height);
        sky = mix(sky, ground, mapBlend);
    }
    // Fade the remaining pack disc before its tilted trajectory separates.
    float packDisc = smoothstep(0.997, 0.9995, dot(ray, rocketClockSunVector()));
    vec3 surfaceSolution = mix(original, sky, max(ascent, packDisc * discWeight));
    if (orbitalSolution <= 0.0) return surfaceSolution;
    return mix(surfaceSolution, astraStationSky(ray), orbitalSolution);
}
