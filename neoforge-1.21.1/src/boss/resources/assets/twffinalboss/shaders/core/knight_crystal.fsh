#version 150

in vec4 tint;
in vec2 veil;
out vec4 fragColor;

void main() {
    fragColor = vec4(tint.rgb, tint.a * max(0.0, 1.0 - abs(veil.x) - abs(veil.y)));
}
