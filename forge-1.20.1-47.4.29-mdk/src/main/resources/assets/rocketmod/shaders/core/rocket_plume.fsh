#version 150
uniform float GameTime;
in vec2 plumeUv;
in vec4 plumeColor;
out vec4 fragColor;
float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1,311.7))) * 43758.5453); }
float noise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f*f*(3.0-2.0*f);
    return mix(mix(hash(i),hash(i+vec2(1,0)),f.x), mix(hash(i+vec2(0,1)),hash(i+vec2(1,1)),f.x),f.y);
}
void main() {
    float time = GameTime * 24000.0;
    vec2 cylindrical = vec2(plumeUv.x*12.0,plumeUv.y*30.0-time*2.3);
    float turbulence = noise(cylindrical)*.65 + noise(cylindrical*2.1)*.35;
    float cells = pow(.5+.5*cos(plumeUv.y*58.0-time*.18),7.0);
    float core = exp(-plumeUv.y*5.0);
    float tail = pow(max(0.0,1.0-plumeUv.y),1.7);
    float density = tail * (.25+.75*turbulence) * (.65+.35*cells);
    vec3 hot = mix(plumeColor.rgb,vec3(1.0,.97,.86),clamp(core*.95+cells*.55,0.0,1.0));
    float alpha = plumeColor.a*density;
    if(alpha<.004) discard;
    fragColor = vec4(hot*(1.25+core),alpha);
}
