#version 330
#extension GL_ARB_separate_shader_objects : require

// A whole texture with rounded corners. vertexColor.r is the corner radius as a share of half the side.
uniform sampler2D Sampler0;

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;

layout(location = 0) out vec4 fragColor;

void main() {
    vec2 q = max((abs(texCoord0 - 0.5) * 2.0 - 1.0) / max(vertexColor.r, 0.01) + 1.0, 0.0);
    float d = length(q);
    float px = max(length(vec2(dFdx(d), dFdy(d))), 1e-5);
    vec4 color = texture(Sampler0, texCoord0);
    color.a *= vertexColor.a * clamp((1.0 - d) / px + 0.5, 0.0, 1.0);
    if (color.a <= 0.0) discard;
    fragColor = color;
}
