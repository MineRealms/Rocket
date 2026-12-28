// ROCKET station fixtures. Vanilla lightmap gates spill outside lit spaces.
uniform int rocketFixtureCount;
uniform vec3 rocketFixturePos0;
uniform vec3 rocketFixtureColor0;
uniform vec3 rocketFixturePos1;
uniform vec3 rocketFixtureColor1;
uniform vec3 rocketFixturePos2;
uniform vec3 rocketFixtureColor2;
uniform vec3 rocketFixturePos3;
uniform vec3 rocketFixtureColor3;
uniform vec3 rocketFixturePos4;
uniform vec3 rocketFixtureColor4;
uniform vec3 rocketFixturePos5;
uniform vec3 rocketFixtureColor5;

vec3 rocketFixtureTerm(vec3 position, vec3 diffuse, vec3 playerPos, vec3 surfaceNormal) {
    vec3 delta = position - playerPos;
    float squared = dot(delta, delta);
    if (squared >= 81.0) return vec3(0.0);
    float distanceToLight = sqrt(max(squared, 0.0025));
    float facing = max(dot(surfaceNormal, delta / distanceToLight), 0.0);
    float falloff = 1.0 - distanceToLight / 9.0;
    return diffuse * (falloff * falloff) * (0.24 + 0.72 * facing);
}

vec3 rocketLighting(vec3 playerPos, vec3 surfaceNormal, float blockLight) {
    if (rocketFixtureCount == 0 || blockLight < 0.04) return vec3(0.0);
    vec3 irradiance = vec3(0.0);
    if (rocketFixtureCount > 0) irradiance += rocketFixtureTerm(rocketFixturePos0, rocketFixtureColor0, playerPos, surfaceNormal);
    if (rocketFixtureCount > 1) irradiance += rocketFixtureTerm(rocketFixturePos1, rocketFixtureColor1, playerPos, surfaceNormal);
    if (rocketFixtureCount > 2) irradiance += rocketFixtureTerm(rocketFixturePos2, rocketFixtureColor2, playerPos, surfaceNormal);
    if (rocketFixtureCount > 3) irradiance += rocketFixtureTerm(rocketFixturePos3, rocketFixtureColor3, playerPos, surfaceNormal);
    if (rocketFixtureCount > 4) irradiance += rocketFixtureTerm(rocketFixturePos4, rocketFixtureColor4, playerPos, surfaceNormal);
    if (rocketFixtureCount > 5) irradiance += rocketFixtureTerm(rocketFixturePos5, rocketFixtureColor5, playerPos, surfaceNormal);
    return min(irradiance, vec3(0.95)) * smoothstep(0.06, 0.48, blockLight);
}


// Earth fills much of the lower hemisphere. In the pack's squared diffuse
// calculation add its reflected irradiance before the final square root.
// The normal is world-space, so rotating the camera never rotates the light.
uniform float rocketReferenceAltitude;
uniform vec3 AstraSun;

vec3 rocketOrbitalFill(vec3 normal, float ao, float viewDistance) {
    float down = clamp(.5 - .5*normal.y, 0.0, 1.0);
    vec3 fill = mix(vec3(.45,.50,.59), vec3(.65,.77,.90), down);
    // At instrument distance retain readable controls even on the shadow side.
    float nearby = 1.0 - smoothstep(2.0, 5.0, viewDistance);
    fill = mix(fill, vec3(.88,.92,.98), nearby*.8);
    fill *= mix(.53, 1.0, clamp(ao, 0.0, 1.0));
    return fill*fill;
}
