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

// Station slots use disjoint host coordinates. Never sample a moving, camera-centred
// launch terrain tile on the orbital globe: its origin changes at the handoff.
float astraField(vec3 p) {
    vec3 a = floor(p), w = fract(p);
    w = w*w*(3.0-2.0*w);
    vec4 h = vec4(astraHash(a), astraHash(a+vec3(0,1,0)),
                  astraHash(a+vec3(0,0,1)), astraHash(a+vec3(0,1,1)));
    a.x += 1.0;
    h = mix(h, vec4(astraHash(a), astraHash(a+vec3(0,1,0)),
                    astraHash(a+vec3(0,0,1)), astraHash(a+vec3(0,1,1))), w.x);
    vec2 v = mix(h.xz, h.yw, w.y);
    return mix(v.x, v.y, w.z);
}

vec3 astraOrbitEarth(vec3 n, float light, float incidence) {
    vec3 p = n * 4.8 + vec3(9,13,2);
    float relief = .54 * astraField(p) + .27 * astraField(p.yzx*2.1)
                 + .13 * astraField(p.zxy*4.5) + .06 * astraField(p*10.2);
    float land = smoothstep(.51, .55, relief);
    vec3 sea = mix(vec3(.011,.055,.174),vec3(.026,.24,.36),smoothstep(.39,.55,relief));
    vec3 rock = mix(vec3(.055,.128,.064),vec3(.35,.27,.15),smoothstep(.57,.76,relief));
    vec3 surface = mix(sea, rock, land);
    vec3 q = n * 11.0;
    q.z += 1.9*sin(q.x*.88 + q.y*.52) + relief*1.9;
    q.y *= 2.2;
    float storm = .5*astraField(q) + .28*astraField(q*2.25) + .15*astraField(q*5.1) + .07*astraField(q*12.5);
    float cloud = smoothstep(.47,.73,storm);
    vec3 air = vec3(.026,.079,.16) * (1.0 - smoothstep(-.3,.2,incidence));
    return mix(surface, vec3(.78,.84,.92), .86*cloud) * max(.064, light) + .088*air;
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
            vec3 color = astraOrbitEarth(normal, lighting, dot(normal, sun));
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
        float sunDisc = smoothstep(cos(AstraSunRadius * 1.12), max(cos(AstraSunRadius * .88), cos(AstraSunRadius * 1.12) + 1e-7), dot(ray, sun));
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
