#version 150
uniform mat3 SkyViewProjectionInverse;
uniform float AirHeight;
uniform float EarthAltitudeKm;
uniform vec3 SunDirection;
uniform float SkyOpacity;
uniform float MoonPhase;
uniform float OrbitFade;
uniform float RainWeight;
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform float MapWidth;
uniform float MapTexel;
uniform vec2 MapOffset;
uniform float NearAltitude;
uniform float TerrainBlend;
uniform float ReferenceAltitude;
uniform vec3 WideMapInfo;
noperspective in vec2 skyNdc;
out vec4 fragColor;
#define AstraEarthMap Sampler1
#moj_import <immersiveastra:station_sky.glsl>
#moj_import <immersiveastra:planet_sky.glsl>

const float PI = 3.14159265359;
// All atmosphere distances are kilometres; station body centres use body radii.
const float EARTH = 6371.0;
const float TOP = EARTH + 100.0;
const vec3 BETA_R = vec3(0.0058, 0.0135, 0.0331);
const vec3 BETA_M = vec3(0.004);

vec2 sphereHit(vec3 origin, vec3 direction, float radius) {
    float radial = length(origin), b = dot(origin, direction);
    float d = b * b - (radial - radius) * (radial + radius);
    if (d < 0.0) return vec2(-1.0);
    float root = sqrt(d);
    return vec2(-b - root, -b + root);
}

vec2 density(vec3 position) {
    return exp(-max(length(position) - EARTH, 0.0) / vec2(8.5, 1.2));
}

vec3 scatter(vec3 origin, vec3 view, vec3 sun, out vec3 transmission) {
    vec2 hit = sphereHit(origin, view, TOP);
    float start = max(0.0, hit.x), end = hit.y;
    vec2 ground = sphereHit(origin, view, EARTH);
    if (ground.x > 0.0) end = min(end, ground.x);
    transmission = vec3(1.0);
    if (end <= start) return vec3(0.0);
    vec2 viewDepth = vec2(0.0);
    vec3 sumR = vec3(0.0), sumM = vec3(0.0);
    for (int i = 0; i < 12; i++) {
        float u0 = float(i) / 12.0, u1 = float(i + 1) / 12.0;
        float t0 = mix(start, end, u0 * u0), t1 = mix(start, end, u1 * u1);
        vec3 position = origin + view * (0.5 * (t0 + t1));
        vec2 local = density(position) * (t1 - t0);
        viewDepth += local * 0.5;
        if (sphereHit(position, sun, EARTH).x <= 0.0) {
            float lightDistance = max(sphereHit(position, sun, TOP).y, 0.0);
            vec2 sunDepth = vec2(0.0);
            for (int j = 0; j < 4; j++) {
                float v0 = float(j) / 4.0, v1 = float(j + 1) / 4.0;
                float s0 = lightDistance * v0 * v0, s1 = lightDistance * v1 * v1;
                sunDepth += density(position + sun * (0.5 * (s0 + s1))) * (s1 - s0);
            }
            vec2 opticalDepth = viewDepth + sunDepth;
            vec3 extinction = exp(-BETA_R * opticalDepth.x - BETA_M * opticalDepth.y * 1.1);
            sumR += local.x * extinction;
            sumM += local.y * extinction;
        }
        viewDepth += local * 0.5;
    }
    transmission = exp(-BETA_R * viewDepth.x - BETA_M * viewDepth.y * 1.1);
    float mu = clamp(dot(view, sun), -1.0, 1.0), g = 0.76;
    float phaseR = 3.0 * (1.0 + mu * mu) / (16.0 * PI);
    float phaseM = (1.0 - g * g) / (4.0 * PI * pow(1.0 + g * g - 2.0 * g * mu, 1.5));
    return 12.0 * (sumR * BETA_R * phaseR + sumM * BETA_M * phaseM);
}

uint starHash(ivec3 p) {
    uint h = uint(p.x) * 73856093u ^ uint(p.y) * 19349663u ^ uint(p.z) * 83492791u;
    h ^= h >> 16u;
    h *= 2246822519u;
    return h ^ (h >> 13u);
}

vec4 surfaceSample(sampler2D terrainMap, vec2 uv, int size) {
    vec2 pixel = clamp(uv * float(size) - 0.5, vec2(0.0), vec2(float(size - 1)));
    ivec2 p = ivec2(floor(pixel)), q = min(p + 1, ivec2(size - 1));
    vec2 f = fract(pixel);
    vec4 a = texelFetch(terrainMap, p, 0), b = texelFetch(terrainMap, ivec2(q.x, p.y), 0);
    vec4 c = texelFetch(terrainMap, ivec2(p.x, q.y), 0), d = texelFetch(terrainMap, q, 0);
    vec4 weights = vec4((1.0-f.x)*(1.0-f.y), f.x*(1.0-f.y), (1.0-f.x)*f.y, f.x*f.y)
                 * step(vec4(0.001), vec4(a.a, b.a, c.a, d.a));
    float coverage = dot(weights, vec4(1.0));
    return vec4((a.rgb*weights.x+b.rgb*weights.y+c.rgb*weights.z+d.rgb*weights.w) / max(coverage, 0.0001), coverage);
}

float localCoverage(vec2 uv) {
    float coverage = 0.0;
    for (int i = 0; i < 12; i++) {
        float angle = float(i) * 2.39996323;
        float radius = 20.0 * sqrt((float(i) + 0.5) / 12.0);
        ivec2 pixel = ivec2(clamp((uv + vec2(cos(angle), sin(angle)) * radius * MapTexel) * 256.0, vec2(0.0), vec2(255.0)));
        coverage += step(0.001, texelFetch(Sampler0, pixel, 0).a);
    }
    return smoothstep(0.25, 1.0, coverage / 12.0);
}

vec3 groundScene(vec3 view, float hitDistance, float sceneHeight, vec3 sun) {
    // Both LOD maps sample one surface, without stacked planes or height displacement.
    vec2 offset = view.xz * hitDistance * max(NearAltitude, 1.0) / max(sceneHeight, 0.01);
    vec2 wideUV = (WideMapInfo.xy + offset) / WideMapInfo.z + 0.5 + 0.5 / 128.0;
    float edge = max(abs(wideUV.x - 0.5), abs(wideUV.y - 0.5));
    vec4 wide = surfaceSample(Sampler1, wideUV, 128);
    vec3 color = mix(vec3(0.14, 0.17, 0.19), wide.rgb, wide.a * (1.0 - smoothstep(0.46, 0.5, edge)));
    float detail = 1.0 - smoothstep(900.0, 1400.0, ReferenceAltitude);
    if (detail > 0.0) {
        vec2 uv = (MapOffset + offset) / MapWidth + 0.5 + 0.5 / 256.0;
        float localEdge = max(abs(uv.x - 0.5), abs(uv.y - 0.5));
        vec4 local = surfaceSample(Sampler0, uv, 256);
        float known = local.a * (1.0 - smoothstep(0.28, 0.5, localEdge)) * localCoverage(uv);
        color = mix(color, local.rgb, known * detail);
    }
    return pow(color, vec3(2.2)) * (0.025 + 1.25 * max(sun.y, 0.0));
}

void main() {
    vec3 view = normalize(SkyViewProjectionInverse * vec3(skyNdc, 1.0));
    vec3 sun = normalize(SunDirection);
    float orbitalView = AstraSceneActive > .5 ? 1.0 : smoothstep(720.0,1400.0,ReferenceAltitude);
    if (AstraPlanetActive > .5 || AstraSceneActive > .5) {
        vec3 color = AstraPlanetActive > .5
                ? astraPlanetSky(view, AstraSceneActive > .5)
                : astraStationSky(view);
        color = pow(max(vec3(1.0) - exp(-color * 1.4), vec3(0.0)), vec3(1.0/2.2));
        fragColor = vec4(color, SkyOpacity);
        return;
    }
    float orbitalSolution = smoothstep(1160.0, 1510.0, ReferenceAltitude);
    if (orbitalSolution >= 1.0) {
        vec3 color = astraStationSky(view);
        color = pow(max(vec3(1.0) - exp(-color * 1.4), vec3(0.0)), vec3(1.0/2.2));
        fragColor = vec4(color, SkyOpacity);
        return;
    }
    float sceneHeight = EarthAltitudeKm;
    vec3 origin = vec3(0.0, EARTH + sceneHeight, 0.0), transmission;
    vec3 color = scatter(origin, view, sun, transmission) * (1.0 - .18*OrbitFade);
    vec2 groundHit = sphereHit(origin, view, EARTH);
    bool hitsGround = view.y < -0.0001 && groundHit.x > 0.0;
    float weather = RainWeight * exp(-AirHeight / 6.0);
    float day = smoothstep(-0.12, 0.12, sun.y), clearSky = 1.0 - weather;
    if (hitsGround) {
        vec3 ground = groundScene(view, groundHit.x, sceneHeight, sun);
        if (orbitalView > 0.0) {
            vec3 normal = normalize(origin + view * groundHit.x);
            ground = mix(ground, astraOrbitEarth(normal, sun, view), orbitalView);
        }
        color += ground * transmission * TerrainBlend;
    } else {
        color += vec3(5.5, 4.9, 3.9) * astraSunDisc(view, sun) * clearSky;
        vec3 moon = -sun;
        vec2 point = vec2(dot(view, vec3(0,0,1)), dot(view, cross(moon, vec3(0,0,1)))) / 0.009;
        float radius = dot(point, point);
        if (dot(view, moon) > 0.0 && radius < 1.0) {
            float phase = MoonPhase * PI / 4.0;
            float lit = smoothstep(-0.04, 0.04, dot(vec3(point, sqrt(1.0-radius)), vec3(sin(phase),0,cos(phase))));
            color += vec3(0.45,0.48,0.54) * lit * (1.0-smoothstep(0.90,1.0,radius)) * clearSky;
        }
        uint hash = starHash(ivec3(floor(view * 650.0)));
        float star = float(hash % 1100u == 0u);
        float visible = exp(-dot(color, vec3(0.2126,0.7152,0.0722)) * 18.0);
        float night = mix(1.0, smoothstep(15.0,75.0,AirHeight), day);
        vec3 starColor = mix(vec3(0.78,0.86,1.0), vec3(1.0,0.90,0.76), float(hash % 37u)/36.0);
        color += star * starColor * 0.6 * visible * night * transmission * clearSky;
        if (orbitalView > 0.0) color += astraNebula(view) * visible * orbitalView * transmission * clearSky;
    }
    color = mix(color, vec3(dot(color,vec3(0.21,0.72,0.07))) * 0.72, weather);
    if (orbitalSolution > 0.0) color = mix(color, astraStationSky(view), orbitalSolution);
    color = pow(max(vec3(1.0) - exp(-color * 1.4), vec3(0.0)), vec3(1.0/2.2));
    fragColor = vec4(color, SkyOpacity);
}
