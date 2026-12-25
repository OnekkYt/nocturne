#version 330
#extension GL_ARB_separate_shader_objects : require

// Rounded corners: uv is measured in corner radii from the centre of the corner circle.
layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;

layout(location = 0) out vec4 fragColor;

void main() {
    float d = length(max(texCoord0, 0.0));
    float px = max(length(vec2(dFdx(d), dFdy(d))), 1e-5);
#ifdef GLOW
    float a = pow(clamp(1.0 - d, 0.0, 1.0), 2.0);
#else
    float a = clamp((1.0 - d) / px + 0.5, 0.0, 1.0);
#endif
#ifdef RING
    // About one and a half screen pixels wide at any scale.
    a *= clamp(2.0 - (1.0 - d) / px, 0.0, 1.0);
#endif
    if (a <= 0.0) discard;
    fragColor = vec4(vertexColor.rgb, vertexColor.a * a);
}
