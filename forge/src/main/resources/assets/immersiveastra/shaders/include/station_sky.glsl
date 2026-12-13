uniform float AstraSceneActive;
uniform vec3 AstraSun;
uniform float AstraSunRadius;
uniform vec3 AstraEarth;
uniform vec3 AstraMoon;
uniform vec3 AstraLocalBody;
uniform float AstraLocalRadius;
uniform vec3 AstraLocalColor;
uniform vec3 AstraSurfaceAir;

float astraHash(vec3 p) {
    p = fract(p * vec3(.1031, .11369, .13787));
    p += dot(p, p.yzx + 19.19);
    return fract((p.x + p.y) * p.z);
}

float astraBodyHit(vec3 ray, vec3 center) {
    float b = dot(ray, center);
    vec3 lateral = cross(ray, center);
    float d = 1.0 - dot(lateral, lateral);
    return b > 0.0 && d >= 0.0 ? b - sqrt(max(d, 0.0)) : -1.0;
}

vec3 astraLunarSurface(vec3 normal) {
    vec3 a = abs(normal);
    vec2 uv = a.y >= max(a.x, a.z) ? normal.xz / a.y
            : a.x >= a.z ? normal.yz / a.x : normal.xy / a.z;
    vec2 p = uv * 28.0, cell = floor(p);
    float crater = 0.0;
    for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) {
        vec2 q = cell + vec2(x, y);
        vec2 jitter = vec2(astraHash(vec3(q, 1)), astraHash(vec3(q, 2)));
        float r = length(p - q - jitter) / mix(.25, .65, astraHash(vec3(q, 3)));
        crater += .12 * (smoothstep(.65, .8, r) - smoothstep(.8, 1.0, r))
                - .06 * (1.0 - smoothstep(.0, .8, r));
    }
    float terrain = astraHash(floor(normal * 240.0)) * .025;
    return vec3(.30, .295, .28) + crater + terrain;
}

// Reuse the existing Earth and Moon surfaces for the lunar sky.
vec4 astraStationBody(vec3 ray, vec3 sun) {
    float earthHit = astraBodyHit(ray, AstraEarth);
    float moonHit = astraBodyHit(ray, AstraMoon);
    float localHit = AstraLocalRadius > 0.0 ? astraBodyHit(ray, AstraLocalBody) : -1.0;
    float earthDistance = earthHit > 0.0 ? earthHit * 6371000.0 : 1e30;
    float moonDistance = moonHit > 0.0 ? moonHit * 1737400.0 : 1e30;
    bool localBody = localHit > 0.0 && localHit * AstraLocalRadius < min(earthDistance, moonDistance);
    bool earth = earthHit > 0.0 && earthDistance < moonDistance && !localBody;
    bool moon = moonHit > 0.0 && !earth && !localBody;
    if (localBody) {
        vec3 normal = normalize(ray * localHit - AstraLocalBody);
        float variation = .81 + .24 * astraHash(floor(normal * 13.0));
        return vec4(AstraLocalColor * variation * (.025 + 1.15 * max(dot(normal, sun), 0.0)), 1.0);
    }
    if (earth || moon) {
        vec3 normal = normalize(ray * (earth ? earthHit : moonHit) - (earth ? AstraEarth : AstraMoon));
        float lighting = .025 + 1.15 * max(dot(normal, sun), 0.0);
        if (earth) {
            vec4 terrain = texture(AstraEarthMap, clamp(normal.xz * .48 + .5, .01, .99));
            vec3 surface = mix(vec3(.12, .17, .20), terrain.rgb, step(.001, terrain.a));
            vec3 color = pow(surface, vec3(2.2)) * lighting;
            float limb = pow(1.0 - max(0.0, dot(normal, -ray)), 5.0);
            color += vec3(.035, .11, .21) * limb * max(.1, dot(normal, sun));
            return vec4(color, 1.0);
        }
        return vec4(astraLunarSurface(normal) * lighting, 1.0);
    }
    return vec4(0.0);
}

// This is the same sky for the native renderer and the RocketFlow extension.
vec3 astraStationSky(vec3 ray) {
    vec3 sun = normalize(AstraSun);
    vec4 body = astraStationBody(ray, sun);
    vec3 color = body.rgb;
    if (body.a == 0.0) {
        float sunDisc = smoothstep(cos(AstraSunRadius * 1.12), cos(AstraSunRadius * .88), dot(ray, sun));
        color += vec3(5.5, 4.9, 3.9) * sunDisc;
        float hash = astraHash(floor(ray * 850.0));
        float stars = step(.9991, hash);
        color += stars * mix(vec3(.65, .75, 1), vec3(1, .88, .72), astraHash(floor(ray * 851.0))) * .65;
        float earthAngle = acos(clamp(dot(ray, normalize(AstraEarth)), -1.0, 1.0));
        float edge = asin(clamp(1.0 / length(AstraEarth), 0.0, 1.0));
        float air = exp(-max(0.0, earthAngle - edge) / .003) * step(earthAngle, edge + .02);
        color += vec3(.025, .09, .19) * air / max(1.0, length(AstraEarth) * .7);
    }
    float path = exp(-max(0.0, ray.y) * 2.4);
    float daylight = smoothstep(-.16, .22, sun.y);
    color = color * exp(-length(AstraSurfaceAir) * (1.0 + 6.0 * path))
            + AstraSurfaceAir * daylight * (.42 + 1.25 * path);
    return max(color, vec3(0.0));
}
