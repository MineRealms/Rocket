#ifndef ASTRA_PLANET_UNIFORMS
#define ASTRA_PLANET_UNIFORMS
uniform float AstraPlanetActive;
uniform vec3 AstraPlanetSky;
uniform vec3 AstraPlanetFog;
uniform vec3 AstraPlanetSun;
uniform vec3 AstraPlanetSunDirection;
uniform float AstraPlanetDaylight;
uniform vec3 AstraPlanetSunDisc;    // Angular radius, visible fraction, one display point in radians.
uniform vec3 AstraPlanetParentDirection;
uniform vec3 AstraPlanetSkyBody;    // Parent angular radius, parent style, orbital view flag.
uniform float AstraPlanetHaze;
#endif

vec3 astraGiantSurface(vec3 normal, vec3 pole, bool saturn) {
    float latitude = dot(normal, pole);
    vec3 longitude = normalize(cross(pole, vec3(1.0, 0.0, 0.0)));
    float ripple = sin(dot(normal, longitude) * 18.0 + latitude * 21.0) * 0.023;
    float belts = sin((latitude + ripple) * (saturn ? 34.0 : 24.0));
    float wisps = sin(latitude * 67.0 + sin(dot(normal, longitude) * 29.0) * 0.4);
    float band = smoothstep(-0.62, 0.62, belts * 0.83 + wisps * 0.17);
    float poles = smoothstep(0.62, 1.0, abs(latitude));
    if (saturn) {
        vec3 surface = mix(vec3(0.54, 0.42, 0.22), vec3(0.94, 0.82, 0.58), band * 0.64 + 0.24);
        return mix(surface, vec3(0.53, 0.54, 0.43), poles * 0.45);
    }
    vec3 surface = mix(vec3(0.36, 0.16, 0.09), vec3(0.81, 0.65, 0.43), band * 0.83 + 0.12);
    float storm = 1.0 - smoothstep(0.55, 1.05,
            length(vec2((latitude + 0.31) * 20.0, (dot(normal, longitude) - 0.4) * 9.0)));
    surface = mix(surface, vec3(0.75, 0.24, 0.13), storm * 0.6);
    return mix(surface, vec3(0.38, 0.34, 0.32), poles * 0.42);
}

vec4 astraGiantBody(vec3 ray, vec3 sun, float radius, vec3 direction, bool saturn) {
    vec3 center = direction / sin(radius);
    vec3 pole = saturn ? normalize(vec3(0.22, 0.53, 0.82)) : normalize(vec3(-0.12, 0.84, -0.53));
    float hit = astraBodyHit(ray, center);
    vec4 body = vec4(0.0);
    if (hit > 0.0) {
        vec3 normal = normalize(ray * hit - center);
        float illumination = 0.035 + 0.965 * max(dot(normal, sun), 0.0);
        float rim = pow(1.0 - max(0.0, dot(normal, -ray)), 4.0);
        vec3 surface = astraGiantSurface(normal, pole, saturn);
        body = vec4(surface * illumination + surface * rim * illumination * 0.12, 1.0);
    }
    if (saturn) {
        float plane = dot(ray, pole);
        float distance = dot(center, pole) / (abs(plane) < 0.001 ? 0.001 : plane);
        float r = length(ray * distance - center);
        float edge = smoothstep(1.21, 1.26, r) * (1.0 - smoothstep(2.24, 2.30, r));
        float gap = 0.18 + 0.82 * smoothstep(0.022, 0.052, abs(r - 1.89));
        float alpha = edge * gap * smoothstep(0.004, 0.035, abs(plane)) * 0.88;
        if (distance > 0.0 && (hit < 0.0 || distance < hit) && alpha > 0.0) {
            vec3 ringColor = mix(vec3(0.54, 0.41, 0.24), vec3(0.84, 0.73, 0.52),
                    0.5 + 0.25 * cos(r * 53.0) + 0.15 * cos(r * 111.0));
            vec3 fromHit = ray * distance - center;
            float sunlight = astraBodyHit(sun, -fromHit) < 0.0 ? 1.0 : 0.16;
            ringColor *= 0.16 + 0.84 * abs(dot(pole, sun)) * sunlight;
            // Premultiplied ring color keeps the gaps transparent off the limb.
            body = vec4(body.rgb * (1.0 - alpha) + ringColor * alpha, mix(body.a, 1.0, alpha));
        }
    }
    return body;
}

// Linear scene color shared by the native renderer and the RocketFlow tonemapper.
vec3 astraPlanetSky(vec3 ray, bool hasStationScene) {
    vec3 sky = pow(AstraPlanetSky, vec3(2.2));
    vec3 fog = pow(AstraPlanetFog, vec3(2.2));
    float haze = clamp(AstraPlanetHaze, 0.0, 1.0);
    float horizon = exp(-abs(ray.y) * mix(12.0, 3.1, haze));
    float daylight = mix(0.19, 1.0, AstraPlanetDaylight);
    vec3 air = mix(sky, fog, horizon * mix(0.35, 0.8, haze)) * daylight;
    vec3 color = air;
    color += vec3(0.0013, 0.0021, 0.0032) * (0.5 + horizon);
    vec3 sun = normalize(AstraPlanetSunDirection);
    vec3 sunColor = pow(AstraPlanetSun, vec3(2.2));
    float aboveHorizon = AstraPlanetSkyBody.z > 0.5 ? 1.0 : smoothstep(-0.016, 0.003, ray.y);
    float sunRadius = clamp(AstraPlanetSunDisc.x, 0.000001, 0.25);
    float displayRadius = max(sunRadius, clamp(AstraPlanetSunDisc.z, 0.00015, 0.015));
    float visibleFraction = clamp(AstraPlanetSunDisc.y, 0.0, 1.0);
    float parentRadius = AstraPlanetSkyBody.x;
    vec3 parent = AstraPlanetParentDirection;
    bool lunarStation = hasStationScene && AstraPlanetSkyBody.y == 3.0;
    if (lunarStation) {
        parent = normalize(AstraEarth);
        parentRadius = asin(clamp(1.0 / length(AstraEarth), 0.0, 1.0));
    }
    bool hasParent = parentRadius > 0.0 && dot(parent, parent) > 0.5
            && (lunarStation || (AstraPlanetSkyBody.y > 0.0 && AstraPlanetSkyBody.y < 3.0));
    float separation = hasParent ? atan(length(cross(parent, sun)), dot(parent, sun)) : 4.0;
    bool resolvedEclipse = hasParent && separation < parentRadius + sunRadius && displayRadius <= sunRadius * 1.01;
    float discVisibility = resolvedEclipse && visibleFraction > 0.0 ? 1.0 : visibleFraction;
    float alignment = dot(ray, sun);
    float offset = length(cross(ray, sun));
    float feather = clamp(fwidth(offset) * 0.54, 0.000002, displayRadius * 0.68);
    float disc = (1.0 - smoothstep(sin(displayRadius) - feather, sin(displayRadius) + feather, offset))
            * step(0.0, alignment);
    float halo = pow(max(alignment, 0.0), mix(320.0, 34.0, haze)) * (0.01 + 0.27 * haze);
    color += sunColor * (halo * visibleFraction + disc * discVisibility * mix(2.3, 0.53, haze)) * aboveHorizon;
    float star = step(0.9989, astraHash(floor(ray * 800.0)));
    float visible = 1.0 - smoothstep(0.015, 0.28, max(color.r, max(color.g, color.b)));
    color += star * visible * aboveHorizon * (1.0 - haze * 0.86) * vec3(0.38, 0.45, 0.57);
    // Main belt dust. World-space directions keep the band fixed during free look.
    // No extra draw, depth write or terrain read. Shared with RocketFlow.
    if (AstraPlanetSkyBody.y == 4.0) {
        vec3 normal = normalize(vec3(0.168, 1.0, -0.237));
        float lat = dot(ray, normal);
        float track = dot(ray, vec3(0.67, 0.0, 0.74));
        float lane = lat + 0.011 * sin(5.0 * track);
        float dust = exp(-abs(lane) * 14.0);
        float gap = smoothstep(0.002, 0.009, abs(lane + 0.019));
        float wisp = 0.57 + 0.21 * sin(lane * 235.0 + track * 8.0) + 0.12 * sin(lane * 421.0);
        float scatter = 0.24 + 0.76 * pow(max(0.0, dot(ray, sun)), 3.0);
        float grain = astraHash(floor(ray * 560.0));
        float ice = smoothstep(0.990, 1.0, grain) * 0.16;
        color += mix(vec3(0.80, 0.86, 1.0), vec3(1.0, 0.79, 0.57), scatter)
                * dust * gap * (wisp * (0.084 + 0.14 * scatter) + ice);
    }
    vec4 body = vec4(0.0);
    if (lunarStation) body = astraStationBody(ray, sun);
    else if (hasParent && dot(ray, parent) > 0.0)
        body = astraGiantBody(ray, sun, clamp(parentRadius, 0.00001, 1.56), normalize(parent), AstraPlanetSkyBody.y == 2.0);
    float transmission = aboveHorizon * (1.0 - haze * 0.83);
    return color * (1.0 - body.a * transmission) + (body.rgb + air * body.a * haze) * transmission;
}
