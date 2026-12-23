#version 150

in vec4 tint;
in vec2 uv;
flat in vec3 radii;
flat in vec3 weights;
out vec4 fragColor;

void main() {
    if (tint.a >= 0.0) {
        fragColor = tint;
        return;
    }
    // The original fans have eight equal faces. On a beam uv.y is zero.
    vec2 a = abs(uv);
    float d = max(a.x, a.y) + 0.41421356 * min(a.x, a.y);
    vec3 light = weights * max(vec3(0.0), 1.0 - d * radii);
    fragColor = vec4(tint.rgb, dot(light, vec3(1.0)));
}
