#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec2 UV0;
layout(location = 2) in vec4 Color;

layout(location = 0) out vec3 dir;
layout(location = 1) out vec2 corner;
layout(location = 2) out vec4 radius;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    corner = UV0;
    radius = Color;
    // Color.b zooms in on the planet for the banner.
    float zoom = mix(0.75, 0.33, Color.b);
    // Color.rg holds the corner radius relative to half the card's width and height.
    dir = vec3(UV0.x * zoom * Color.g / Color.r - 0.1 * Color.b, mix(0.42, 0.66, Color.b) - UV0.y * zoom, -1.0);
}
