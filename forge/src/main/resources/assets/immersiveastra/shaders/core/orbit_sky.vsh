#version 150
in vec3 Position;
noperspective out vec2 skyNdc;

void main() {
    skyNdc = Position.xy;
    gl_Position = vec4(skyNdc, 0.9999, 1.0);
}
