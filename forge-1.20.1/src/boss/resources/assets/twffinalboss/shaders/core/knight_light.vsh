#version 150

in vec4 Start;
in vec4 End;
in vec4 EdgeA;
in vec4 EdgeB;
uniform mat4 Transform;
uniform vec3 Left;
uniform vec3 Up;
uniform vec3 Look;
uniform vec2 Glow;

out vec4 tint;
out vec2 uv;
flat out vec3 radii;
flat out vec3 weights;

vec3 color(float packedRGB) {
    int c = int(packedRGB);
    return vec3(c >> 16, (c >> 8) & 255, c & 255) / 255.0;
}

void main() {
    // Six vertices form two strips with a shared, bright centre line.
    float x = float(gl_VertexID / 2 - 1);
    bool end = (gl_VertexID & 1) != 0;
    vec3 p = Start.xyz;
    uv = vec2(x, 0.0);
    radii = vec3(1.0);
    weights = vec3(0.0);
    gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
    if (End.w >= 0.0) {
        vec4 point = end ? End : Start;
        vec4 wing = end ? EdgeB : EdgeA;
        p = point.xyz + wing.xyz * x;
        tint = vec4(color(wing.w), point.w * (1.0 - abs(x)) / 255.0);
        gl_Position = Transform * vec4(p, 1.0);
        return;
    }

    float mode = End.w;
    float power = Start.w;
    float size = EdgeA.x;
    vec3 other = End.xyz;
    if (mode == -4.0) {
        int section = gl_InstanceID % int(End.x);
        if (section >= int(EdgeA.z)) return;
        float stepAngle = 6.28318530718 / EdgeA.z;
        float a = float(section) * stepAngle;
        float b = float(section + 1) * stepAngle;
        other = p + EdgeA.y * vec3(cos(b), 0.0, sin(b));
        p += EdgeA.y * vec3(cos(a), 0.0, sin(a));
        mode = -1.0;
    } else if (mode == -5.0) {
        // SpiritTrail ballistic decay, sampled at the same partial tick as the scene.
        float t = Start.w;
        float drag = pow(0.936, t);
        float slide = (1.0 - drag) / 0.064;
        p += End.xyz * slide - vec3(0.0, 0.236 * (t - slide), 0.0);
        if (dot(p, p) < 0.8 || p.y < Start.y - 0.42) return;
        other = p - (End.xyz * drag - vec3(0.0, 0.236 * (1.0 - drag), 0.0)) * 1.5;
        bool trail = (gl_InstanceID & 1) == 0;
        mode = trail ? -1.0 : -2.0;
        size = trail ? 0.076 : 0.21;
        power = pow(max(0.0, 1.0 - t / EdgeA.x), EdgeA.y) * (trail ? 1.0 : 0.6);
    }
    vec3 layers;
    if (mode == -1.0) {
        vec3 axis = other - p;
        if (dot(axis, axis) < 1e-7 || (dot(p, Look) < 0.0 && dot(other, Look) < 0.0)) return;
        vec3 side = cross(axis, p);
        side = dot(side, side) < 1e-7 ? Left : normalize(side);
        float limit = max(0.01, min(length(p), length(other)) * 0.12);
        size = min(limit, size);
        layers = vec3(size * 0.35, min(limit, size * 1.32 * Glow.y), 0.0);
        weights = vec3(1.0, 0.4 * Glow.x, 0.0);
        p = end ? other : p;
        p += side * x * (Glow.x > 0.0 ? max(layers.x, layers.y) : layers.x);
    } else {
        float distance = length(p);
        if (distance < 0.44 || dot(p, Look) < 0.12) return;
        float r = min(size, distance * 0.25);
        power *= min(1.0, (distance - 0.44) * 1.3);
        layers = r * vec3(0.36, Glow.y, 0.66 * Glow.y);
        weights = vec3(1.0, 0.42 * Glow.x, 0.24 * Glow.x);
        uv.y = end ? 1.0 : -1.0;
        vec3 offset = mode == -2.0 ? Left * x + Up * uv.y : vec3(x, 0.0, uv.y);
        p += offset * (Glow.x > 0.0 ? max(layers.x, layers.y) : layers.x);
    }
    float span = Glow.x > 0.0 ? max(layers.x, layers.y) : layers.x;
    radii = span / max(layers, vec3(1e-10));
    weights = floor(clamp(weights * power, 0.0, 1.0) * 255.0) / 255.0;
    if (Glow.y == 0.0) weights.yz = vec2(0.0);
    tint = vec4(color(EdgeA.w), -1.0);
    gl_Position = Transform * vec4(p, 1.0);
}
