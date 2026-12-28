uniform float AstraSceneActive;
uniform vec3 AstraSun;
uniform float AstraSunRadius;
uniform vec3 AstraEarth;
uniform vec3 AstraMoon;
// The native camera already carries the attitude. Unset uniforms also work with older clients.
uniform vec3 AstraCabinX;
uniform vec3 AstraCabinY;
vec3 astraExterior(vec3 v) {
    if (dot(AstraCabinX, AstraCabinX) < .5) return v;
    return vec3(dot(v, AstraCabinX), dot(v, AstraCabinY), dot(v, cross(AstraCabinX, AstraCabinY)));
}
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

// World-fixed galactic dust, with a dark central lane and localized emission.
vec3 astraNebula(vec3 ray) {
    float d = dot(ray, normalize(vec3(.38,.86,-.34)));
    if (abs(d) > .62) return vec3(0.0);
    vec3 p = ray * 7.0 + vec3(3,12,17);
    float swirl = astraField(p);
    p.y += swirl * 1.8;
    float lace = .54*astraField(p*1.8) + .28*astraField(p.zxy*4.5)
               + .13*astraField(p*12.3) + .05*astraField(p.yzx*28.0);
    float lane = d + .19*(swirl-.5) + .12*(lace-.5);
    float dust = exp(-lane*lane*19.0) * smoothstep(.24,.75,lace);
    dust *= .25 + .75*smoothstep(.01,.09,abs(lane));
    vec3 tint = mix(vec3(.015,.034,.077), vec3(.074,.026,.060), smoothstep(.35,.79,swirl));
    float knots = smoothstep(.57,.81,lace) * exp(-lane*lane*36.0);
    return (dust*tint + vec3(.044,.054,.083)*knots) * (1.0-smoothstep(.42,.62,abs(d)));
}

vec3 astraOrbitEarth(vec3 n, vec3 sun, vec3 ray) {
    float incidence = dot(n,sun);
    float day = smoothstep(-.20,.29,incidence);
    float grazing = 1.0 - clamp(dot(n,-ray),0.0,1.0);
    vec3 p = n * 5.6 + vec3(9,13,2);
    float relief = .51*astraField(p) + .26*astraField(p.yzx*2.1)
                 + .13*astraField(p.zxy*4.5) + .06*astraField(p*10.2)
                 + .028*astraField(p*23.2) + .012*astraField(p*52.0);
    // Break up the coast, mountain ridges and ocean glint at low orbital altitudes.
    float closeUp = 1.0-smoothstep(1.15,1.85,length(AstraEarth));
    closeUp *= smoothstep(.04, .32, 1.0-grazing);
    vec3 detailPos = n*355.0;
    float detail = .5;
    if (closeUp > 0.0) {
        detail = mix(detail, .56*astraField(detailPos) + .29*astraField(detailPos.yzx*2.3)
                     + .15*astraField(detailPos.zxy*5.7), closeUp);
    }
    relief += (detail-.5)*.026;
    float land = smoothstep(.515,.521,relief);
    float shelf = smoothstep(.46,.521,relief);
    vec3 sea = mix(vec3(.008,.054,.196),vec3(.012,.26,.34),shelf*shelf);
    float ripples = .63*detail + .37*astraField(n*122.0);
    sea *= .85 + .34*ripples;
    sea += vec3(.85,.80,.62)*pow(max(0.0,dot(reflect(ray,n),sun)),69.0)*(.05+.34*ripples*ripples);
    float ridge = abs(2.0*(.5*astraField(p*29.0)+.5*detail)-1.0);
    float peaks = smoothstep(.54,.69,relief) * (1.0-ridge);
    vec3 rock = mix(vec3(.042,.149,.073),vec3(.42,.29,.156),smoothstep(.56,.74,relief));
    rock = mix(rock,vec3(.85,.89,.93),smoothstep(.67,.93,peaks));
    vec3 surface = mix(sea,rock*(.57+.84*ridge+.52*detail),land);
    // Evaluate weather on a slightly larger shell, not painted onto the terrain.
    float cosView = max(0.0,dot(n,-ray));
    vec3 cloudN = normalize(n - ray * (sqrt(cosView*cosView+.004)-cosView));
    vec3 q = cloudN*17.0;
    q.z += 1.55*sin(q.x*.71 + q.y*.38) + 1.7*astraField(q*.63);
    q.y *= 2.4;
    if (closeUp > 0.0)
        q += .32*closeUp*vec3(astraField(q*2.4),astraField(q.zxy*3.6),astraField(q.yzx*5.2));
    float storm = .46*astraField(q) + .27*astraField(q*2.25) + .15*astraField(q*5.1)
                + .08*astraField(q*12.5) + .04*astraField(q*31.0);
    if (closeUp > 0.0) {
        vec3 billow = cloudN*335.0 + q*3.2;
        float flecks = .54*astraField(billow) + .30*astraField(billow.yzx*2.1) + .16*astraField(billow.zxy*5.3);
        storm += closeUp * (.25*(flecks-.49) + .12*(astraField(q*7.7)-.5));
    }
    float cloud = smoothstep(.43+.044*closeUp,.705-.034*closeUp,storm);
    float shadow = smoothstep(.43,.65,storm + .16*(astraField(q + sun*.32)-.5));
    surface *= 1.0 - shadow*.54;
    vec3 clouds = mix(vec3(.44,.56,.68),vec3(1.18,1.23,1.28),smoothstep(.48,.74,storm));
    vec3 ground = mix(surface,clouds,cloud*.95) * (.30 + .24*day + .98*max(incidence,0.0));
    vec3 air = mix(vec3(.028,.084,.18), vec3(.064,.31,.72),day);
    return ground + air*(.13 + .42*grazing*grazing + .73*pow(grazing,6.0));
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
        float variation = .81 + .24 * astraHash(floor(astraExterior(normal) * 13.0));
        return vec4(AstraLocalColor * variation * (.025 + 1.15 * max(dot(normal, sun), 0.0)), 1.0);
    }
    if (earth || moon) {
        vec3 normal = normalize(ray * (earth ? earthHit : moonHit) - (earth ? AstraEarth : AstraMoon));
        float lighting = .025 + 1.15 * max(dot(normal, sun), 0.0);
        if (earth) {
            return vec4(astraOrbitEarth(astraExterior(normal), astraExterior(sun), astraExterior(ray)), 1.0);
        }
        return vec4(astraLunarSurface(astraExterior(normal)) * lighting, 1.0);
    }
    return vec4(0.0);
}

// The two small-angle cosines can both round to 1 on integrated GPUs.
// The cross product resolves angular separation even at the disc centre.
float astraSunDisc(vec3 ray, vec3 sun) {
    float radius = max(AstraSunRadius, 1e-6);
    float separation = length(cross(ray, sun));
    return step(0.0, dot(ray, sun)) * (1.0 - smoothstep(.88 * radius, 1.12 * radius, separation));
}

// This is the same sky for the native renderer and the RocketFlow extension.
vec3 astraStationSky(vec3 ray) {
    vec3 sun = normalize(AstraSun);
    vec4 body = astraStationBody(ray, sun);
    vec3 color = body.rgb;
    if (body.a == 0.0) {
        float sunDisc = astraSunDisc(ray, sun);
        color += vec3(5.5, 4.9, 3.9) * sunDisc;
        vec3 exterior = astraExterior(ray);
        color += astraNebula(exterior);
        float hash = astraHash(floor(exterior * 850.0));
        float stars = step(.9991, hash);
        color += stars * mix(vec3(.65, .75, 1), vec3(1, .88, .72), astraHash(floor(exterior * 851.0))) * .65;
        float earthAngle = acos(clamp(dot(ray, normalize(AstraEarth)), -1.0, 1.0));
        float edge = asin(clamp(1.0 / length(AstraEarth), 0.0, 1.0));
        float width = min(.017, .018*edge);
        float dist = max(0.0,earthAngle-edge) / max(width,.00001);
        vec3 limb = vec3(.085,.39,.88)*exp(-dist*2.9) + vec3(.015,.064,.23)*exp(-dist*.7);
        color += limb * (.36 + .64*smoothstep(-.20,.29,dot(ray-normalize(AstraEarth),sun)));
    }
    float path = exp(-max(0.0, ray.y) * 2.4);
    float daylight = smoothstep(-.16, .22, sun.y);
    color = color * exp(-length(AstraSurfaceAir) * (1.0 + 6.0 * path))
            + AstraSurfaceAir * daylight * (.42 + 1.25 * path);
    return max(color, vec3(0.0));
}
