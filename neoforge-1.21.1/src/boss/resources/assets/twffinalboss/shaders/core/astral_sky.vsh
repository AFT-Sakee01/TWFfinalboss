#version 150
in vec3 Position;
uniform mat4 RayMatrix;
out vec3 worldRay;

void main() {
    worldRay = (RayMatrix * vec4(Position.xy, 0.0, 1.0)).xyz;
    gl_Position = vec4(Position.xy, 0.999999, 1.0);
}
