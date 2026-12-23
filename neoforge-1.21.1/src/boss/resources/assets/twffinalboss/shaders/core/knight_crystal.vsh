#version 150

// Origin.w is the palette index. Velocity.xyz already includes launch speed.
in vec4 Origin;
in vec4 Velocity;
uniform mat4 Transform;
uniform vec3 Left;
uniform vec3 Up;
uniform vec3 Look;
uniform vec2 Glow;
uniform vec4 Crown;  // camera-relative chest, opacity
uniform vec4 Flight; // server tick, partial tick, base speed, acceleration
uniform vec3 Lower;
uniform vec3 Upper;
uniform int Pass;

out vec4 tint;
out vec2 veil;

const int FACE[4]  = int[4](0x50dfff, 0xc383ff, 0xffc34c, 0xff5c36);
const int SHADE[4] = int[4](0x2548aa, 0x50269d, 0xb14b18, 0x981b42);
const int TAIL[4]  = int[4](0x305bff, 0x7436ff, 0xff6324, 0xef2269);
const int HOT[4]   = int[4](0xc5ffff, 0xffd9ff, 0xfff3bd, 0xffd782);

vec3 rgb(int c) {
    return vec3(c >> 16, (c >> 8) & 255, c & 255) / 255.0;
}

float unit(float v) { return clamp(v, 0.0, 1.0); }
float travel(float t) { return t * (Flight.z + Flight.w * t); }

void main() {
    gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
    tint = vec4(0.0);
    veil = vec2(0.0);

    // LastSalvo checks the start of the segment. Keep the entire exit tick.
    float t = Flight.x - Velocity.w;
    vec3 a = Origin.xyz + Velocity.xyz * travel(t);
    if (any(lessThan(a, Lower)) || any(greaterThan(a, Upper))) return;
    vec3 delta = Velocity.xyz * (travel(t + 1.0) - travel(t));
    vec3 local = a + delta * Flight.y;
    vec3 p = Crown.xyz + local;
    float depth = dot(p, Look);
    float range = length(p);
    if (depth <= 0.14 || range > 182.0 || abs(dot(p, Up)) >= 1.52 * depth + 4.0 ||
        abs(dot(p, Left)) >= 3.5 * depth + 4.0) return;

    bool distant = range > 48.0;
    int band = gl_VertexID / 10;
    if (Pass == 1 && distant && band > 0) return;
    if (Pass == 2 && (range > 28.0 || range < 0.5 || depth < 0.18)) return;
    float r = min(range * 0.126, 0.382);
    float d2 = dot(local, local);
    float age = Flight.x - 1.0 + Flight.y;
    float ending = range > 6.0 ? unit((age - 576.0) / 7.0) * unit((196.0 - d2) / 136.0) : 0.0;
    float light = Crown.w * unit((182.0 - range) / 52.0) * (1.0 - 0.72 * ending)
                  * unit((range - 0.39) / 1.13) * unit((depth - 0.14) * 2.6);
    if (light < 0.012) return;
    int i = int(Origin.w);
    vec3 face = rgb(FACE[i]);
    vec3 flight = normalize(delta);
    if (Pass == 2) {
        // The warning is visible through cover only for a nearby incoming crystal.
        float closing = -dot(p, flight) / range;
        float strength = 0.76 * light * unit(4.0 * (1.0 - range / 28.0)) * unit((closing - 0.66) * 4.0);
        if (strength < 2.0 / 255.0) return;
        veil = gl_VertexID == 0 ? vec2(-1.0, 0.0) : gl_VertexID == 1 ? vec2(0.0, 1.0) :
               gl_VertexID == 2 ? vec2(0.0, -1.0) : vec2(1.0, 0.0);
        p += (Left * veil.x + Up * veil.y * 1.32) * min(range * 0.092, r * 1.6);
        tint = vec4(face, strength);
        gl_Position = Transform * vec4(p, 1.0);
        return;
    }

    vec3 side = cross(flight, p);
    float width = length(side);
    float broadside = width / range;
    side = width < 0.0001 ? Left : side / width;
    vec3 wing = side * r;
    vec3 axis = cross(p, side) * (r * (1.0 + broadside * 0.45) / range);
    vec3 front = p + axis;
    vec3 heel = p - axis * 0.83;
    if (Pass == 0) {
        int v = gl_VertexID;
        vec3 point = v == 0 || v == 3 ? front : v == 1 ? p + wing : v == 5 ? p - wing : heel;
        tint = vec4(v < 3 && !distant ? rgb(SHADE[i]) : face, floor(light * 244.0) / 255.0);
        gl_Position = Transform * vec4(point, 1.0);
        return;
    }

    // Both halves share the same diagonal as Radiance.stroke, including at a zero-width tip.
    // Duplicating the endpoints disconnects the five bands in the strip.
    int v = clamp(gl_VertexID % 10 - 1, 0, 7);
    float x = v == 0 || v == 2 ? -1.0 : v == 5 || v == 7 ? 1.0 : 0.0;
    bool end = v >= 2 && v <= 5;
    light *= (0.24 + 0.76 * unit(d2 / 36.0)) * (1.0 - 0.96 * ending);
    vec3 hot = rgb(HOT[i]);
    vec3 point;
    float reach;
    if (band < 2) {
        if (broadside <= 0.035) return;
        float span = min(1.92 * length(delta), min(3.15, range * 0.76));
        vec3 tail = p - flight * span;
        float z = dot(tail, Look);
        if (z < 0.14) tail = mix(p, tail, (depth - 0.14) / (depth - z));
        float glow = light * min(1.0, 24.0 / range);
        if (band == 0) {
            point = end ? tail : p;
            reach = end ? 0.055 : 0.91;
            tint = end ? vec4(rgb(TAIL[i]), 0.0) : vec4(face, glow * 0.77);
        } else {
            point = end ? mix(p, tail, 0.74) : p;
            reach = end ? 0.0 : 0.30;
            tint = end ? vec4(face, 0.0) : vec4(hot, glow * 0.79);
        }
    } else if (band == 2) {
        point = (end ? p : front) * 0.999;
        reach = end ? 0.49 : 0.0;
        tint = vec4(hot, light * (end ? 0.76 : 0.89));
    } else if (band == 3) {
        point = (end ? heel : p) * 0.999;
        reach = end ? 0.0 : 0.49;
        tint = end ? vec4(face, light * 0.39) : vec4(hot, light * 0.76);
    } else {
        if (Glow.x <= 0.0 || Glow.y <= 0.0) return;
        point = (end ? heel : front) * 0.999;
        reach = 1.85 * Glow.y;
        float haze = light * 0.28 * Glow.x * min(1.0, 18.0 / range);
        tint = end ? vec4(rgb(TAIL[i]), haze * 0.6) : vec4(face, haze);
    }
    tint.a = floor(tint.a * 255.0) / 255.0 * (1.0 - abs(x));
    gl_Position = Transform * vec4(point + wing * (x * reach), 1.0);
}
