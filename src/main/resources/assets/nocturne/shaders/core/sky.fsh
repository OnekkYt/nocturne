#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>
#include <minecraft:dynamictransforms.glsl>

// SKY picks the scene, see Sky.java. PREVIEW is the rounded card in the menu.
layout(location = 0) in vec3 dir;
#ifdef PREVIEW
layout(location = 1) in vec2 corner;
layout(location = 2) in vec4 radius;
#endif

layout(location = 0) out vec4 fragColor;

const float PI = 3.14159265;

float hash(vec3 p) {
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.x + p.y) * p.z);
}

float noise(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(mix(hash(i), hash(i + vec3(1, 0, 0)), f.x), mix(hash(i + vec3(0, 1, 0)), hash(i + vec3(1, 1, 0)), f.x), f.y),
        mix(mix(hash(i + vec3(0, 0, 1)), hash(i + vec3(1, 0, 1)), f.x), mix(hash(i + vec3(0, 1, 1)), hash(i + vec3(1, 1, 1)), f.x), f.y),
        f.z);
}

float fbm(vec3 p) {
    float v = 0.0, a = 0.5;
    for (int i = 0; i < 5; i++) {
        v += a * noise(p);
        p = p * 2.03 + vec3(17.1, 9.2, 4.7);
        a *= 0.5;
    }
    return v;
}

float time() { return GameTime * 1200.0; }

vec3 turn(vec3 d, float a) {
    float c = cos(a), s = sin(a);
    return vec3(c * d.x - s * d.z, d.y, s * d.x + c * d.z);
}

// amount: 0..1 share of cells that hold a star
vec3 stars(vec3 d, float scale, float amount) {
    vec3 p = d * scale, id = floor(p);
    float r = hash(id);
    if (r > amount) return vec3(0.0);
    vec3 at = vec3(hash(id + 3.1), hash(id + 7.7), hash(id + 11.3)) * 0.6 + 0.2;
    float size = 0.09 + 0.24 * pow(hash(id + 5.5), 3.0);
    float glow = smoothstep(size, 0.0, length(fract(p) - at));
    float twinkle = 0.7 + 0.3 * sin(time() * (1.0 + 3.0 * hash(id + 1.9)) + r * 900.0);
    return glow * twinkle * 1.35 * mix(vec3(0.75, 0.85, 1.0), vec3(1.0, 0.88, 0.75), hash(id + 2.2));
}

vec3 starfield(vec3 d) {
    return stars(d, 80.0, 0.11) * 0.8 + stars(d, 45.0, 0.06) * 1.2;
}

vec3 nebula(vec3 d, vec3 base, vec3 c1, vec3 c2) {
    vec3 p = d * 1.7 + vec3(0.0, time() * 0.004, 0.0);
    float warp = fbm(p * 1.3 + 4.0);
    float a = fbm(p + warp * 1.8);
    float b = fbm(p * 1.6 - warp * 1.4 + 20.0);
    vec3 col = base;
    col += c1 * pow(smoothstep(0.32, 0.85, a), 1.5) * 1.5;
    col += c2 * pow(smoothstep(0.38, 0.85, b), 1.6) * 1.5;
    col += (c1 + c2) * 0.35 * pow(smoothstep(0.55, 0.8, a * b * 2.4), 2.0);
    return col;
}

// Soft streaky clouds on a colour gradient, for the day and sunset skies.
vec3 cloudy(vec3 d, vec3 low, vec3 mid, vec3 high, vec3 cloud, float amount) {
    float h = clamp(d.y, 0.0, 1.0);
    vec3 col = mix(low, mid, smoothstep(0.0, 0.28, h));
    col = mix(col, high, smoothstep(0.22, 0.9, h));
    vec2 q = d.xz / (max(d.y, 0.0) + 0.22);
    float n = fbm(vec3(q.x * 0.8 + time() * 0.012, q.y * 2.2, time() * 0.006));
    n += 0.35 * (fbm(vec3(q * 3.0, 3.0)) - 0.5);
    return mix(col, cloud, smoothstep(0.45, 0.85, n) * amount * smoothstep(-0.02, 0.12, d.y));
}

vec3 sun(vec3 d, vec3 at, float size, vec3 col) {
    float a = max(dot(d, normalize(at)), 0.0);
    return col * (smoothstep(cos(size * 1.05), cos(size * 0.95), a) + 0.45 * pow(a, 60.0) + 0.22 * pow(a, 8.0));
}

// Flat coordinates around a point in the sky, z > 0 in front.
vec3 around(vec3 d, vec3 at) {
    vec3 f = normalize(at), r = normalize(cross(vec3(0, 1, 0), f)), u = cross(f, r);
    return vec3(dot(d, r), dot(d, u), dot(d, f));
}

float meteor(vec3 d, float seed, float speed) {
    float t = time() * speed + seed * 7.31, n = floor(t), f = fract(t);
    float yaw = hash(vec3(n, seed, 1.0)) * 2.0 * PI;
    vec3 p = around(d, vec3(sin(yaw), 0.5 + 0.7 * hash(vec3(n, seed, 2.0)), cos(yaw)));
    if (p.z < 0.0) return 0.0;
    vec2 dirn = normalize(vec2(-1.0, -0.55));
    vec2 q = p.xy - dirn * (f * 1.6 - 0.6);
    float along = dot(q, -dirn), side = abs(dot(q, vec2(-dirn.y, dirn.x)));
    float tail = smoothstep(0.0, 0.01, along) * smoothstep(0.38, 0.0, along);
    return tail * smoothstep(0.0045 * (1.0 - along * 2.0) + 0.001, 0.0, side) * sin(f * PI) * 1.6;
}

vec3 aurora(vec3 d, vec3 a, vec3 b) {
    vec3 col = mix(vec3(0.01, 0.05, 0.06), vec3(0.0, 0.01, 0.03), smoothstep(0.0, 0.6, d.y)) + starfield(d);
    if (d.y <= 0.0) return col;
    vec3 sum = vec3(0.0);
    for (int i = 0; i < 11; i++) {
        float h = 0.55 + float(i) * 0.075;
        vec2 q = d.xz / (d.y + 0.25) * h * 1.6;
        float bend = noise(vec3(q * 0.55, time() * 0.03)) * 4.0;
        float curtain = abs(sin(q.x * 0.55 + bend + time() * 0.02));
        float line = pow(1.0 - curtain, 5.0) * (0.4 + 0.6 * noise(vec3(q * 5.0, time() * 0.15)));
        sum += line * mix(a, b, float(i) / 10.0) * exp(-float(i) * 0.15);
    }
    return col + sum * 0.8 * smoothstep(0.02, 0.22, d.y);
}

vec3 saturn(vec3 d) {
    vec3 milky = nebula(d * 0.8, vec3(0.012, 0.01, 0.03), vec3(0.16, 0.12, 0.14), vec3(0.07, 0.06, 0.15));
    vec3 p = around(d, vec3(0.35, 0.62, -1.0));
    vec3 back = milky + starfield(d);
    if (p.z < 0.0) return back;
    float tilt = 0.42;
    vec2 q = mat2(cos(tilt), -sin(tilt), sin(tilt), cos(tilt)) * p.xy;
    float R = 0.17, r = length(q);
    vec3 light = normalize(vec3(0.75, 0.35, 0.55));
    vec2 ringAt = vec2(q.x, q.y / 0.3);
    float ring = length(ringAt) / R;
    float bands = 0.55 + 0.45 * noise(vec3(ring * 22.0, 0.0, 0.0));
    float ringA = smoothstep(1.28, 1.34, ring) * smoothstep(2.28, 2.2, ring) * bands;
    ringA *= 1.0 - 0.85 * smoothstep(0.05, 0.0, abs(ring - 1.95));
    vec3 ringCol = mix(vec3(0.80, 0.68, 0.48), vec3(0.55, 0.47, 0.38), smoothstep(1.3, 2.2, ring));
    bool front = q.y < 0.0;
    vec3 col = back;
    if (!front) col = mix(col, ringCol, ringA * 0.9);
    float disc = smoothstep(R, R - 0.004, r);
    if (disc > 0.0) {
        vec3 n = vec3(q / R, sqrt(max(1.0 - r * r / (R * R), 0.0)));
        float lat = n.y + 0.12 * n.z;
        float stripe = noise(vec3(lat * 11.0, 1.0, 2.0)) * 0.7 + noise(vec3(lat * 30.0, n.x * 1.5, 5.0)) * 0.3;
        vec3 body = mix(vec3(0.62, 0.46, 0.28), vec3(0.97, 0.86, 0.64), stripe);
        body *= 0.05 + 1.05 * smoothstep(-0.15, 0.9, dot(n, light));
        col = mix(col, body, disc);
    }
    if (front) col = mix(col, ringCol, ringA * 0.95);
    return col;
}

vec3 galaxy(vec3 d) {
    vec3 col = vec3(0.012, 0.01, 0.035) + starfield(d);
    vec3 axis = normalize(vec3(0.55, 0.75, 0.3));
    float band = dot(d, axis);
    float n = fbm(d * 3.0 + 2.0), dust = fbm(d * 6.0 + 9.0);
    float glow = exp(-band * band * 14.0) * (0.35 + n);
    col += glow * mix(vec3(0.32, 0.22, 0.55), vec3(1.0, 0.74, 0.52), exp(-band * band * 60.0) * n * 1.7) * 0.75;
    col *= 1.0 - 0.75 * smoothstep(0.45, 0.75, dust) * exp(-band * band * 45.0);
    col += stars(d, 130.0, 0.22 * exp(-band * band * 20.0));
    return col;
}

vec3 trails(vec3 d) {
    vec3 col = mix(vec3(0.05, 0.09, 0.17), vec3(0.01, 0.015, 0.05), smoothstep(0.0, 0.8, d.y));
    vec3 p = around(d, vec3(0.0, 0.75, -1.0));
    float r = acos(clamp(p.z, -1.0, 1.0)) * 85.0, a = atan(p.y, p.x) / (2.0 * PI) + 0.5;
    float id = floor(r), h = hash(vec3(id, 2.0, 7.0));
    float f = fract(a * floor(1.0 + 4.0 * h) + h * 7.0 + time() * 0.004);
    float line = smoothstep(0.5, 0.1, abs(fract(r) - 0.5)) * smoothstep(0.0, 0.5, f) * step(f, 0.55 + 0.35 * h) * step(0.45, hash(vec3(id, 9.0, 1.0)));
    return col + line * mix(vec3(0.6, 0.75, 1.0), vec3(1.0, 0.8, 0.6), hash(vec3(id, 4.0, 4.0))) * 0.75;
}

vec3 comet(vec3 d) {
    vec3 col = mix(vec3(0.03, 0.10, 0.18), vec3(0.005, 0.02, 0.06), smoothstep(0.0, 0.8, d.y)) + starfield(d);
    vec3 p = around(d, vec3(-0.4, 0.55, -1.0));
    if (p.z < 0.0) return col;
    vec2 t = normalize(vec2(0.85, 0.5));
    float along = dot(p.xy, t), side = dot(p.xy, vec2(-t.y, t.x));
    float width = 0.012 + max(along, 0.0) * 0.20;
    float tail = exp(-pow(side / width, 2.0)) * smoothstep(-0.012, 0.02, along) * exp(-max(along, 0.0) * 3.6);
    tail *= 0.65 + 0.6 * noise(vec3(side * 60.0 / (1.0 + along * 8.0), along * 4.0 - time() * 0.5, 0.0));
    col += tail * mix(vec3(0.8, 0.97, 1.0), vec3(0.2, 0.5, 1.0), clamp(along * 2.5, 0.0, 1.0));
    return col + vec3(0.8, 0.95, 1.0) * (0.00035 / (dot(p.xy, p.xy) + 0.0002));
}

vec3 hyperspace(vec3 d) {
    vec3 p = around(d, vec3(0.0, 0.45, -1.0));
    float a = atan(p.y, p.x), r = acos(clamp(p.z, -1.0, 1.0));
    vec3 col = vec3(0.005, 0.01, 0.04) + vec3(0.10, 0.22, 0.6) * exp(-r * 4.0);
    for (int i = 0; i < 3; i++) {
        float rays = 70.0 + float(i) * 55.0, id = floor((a / (2.0 * PI) + 0.5) * rays);
        float h = hash(vec3(id, float(i), 3.0));
        float f = fract(log(r + 0.02) * 0.5 - time() * (0.25 + 0.35 * h) + h * 9.0);
        float w = abs(fract((a / (2.0 * PI) + 0.5) * rays) - 0.5);
        col += smoothstep(0.32, 0.0, w) * smoothstep(0.75, 1.0, f) * step(0.45, h) * smoothstep(0.03, 0.4, r) * mix(vec3(0.5, 0.7, 1.0), vec3(1.0), h);
    }
    return col;
}

vec3 blackHole(vec3 d) {
    vec3 p = around(d, vec3(0.25, 0.6, -1.0));
    float r = length(p.xy), R = 0.13;
    if (p.z < 0.0) return vec3(0.01, 0.005, 0.015) + starfield(d);
    // Stars bend around the hole.
    vec3 bent = normalize(d - (d - normalize(vec3(0.25, 0.6, -1.0))) * (R * R / (r * r + 0.004)) * 0.9);
    vec3 col = nebula(bent, vec3(0.012, 0.006, 0.015), vec3(0.16, 0.06, 0.03), vec3(0.05, 0.03, 0.10)) + starfield(bent);
    col *= smoothstep(R * 0.98, R * 1.03, r);
    vec3 hot = vec3(1.0, 0.62, 0.25);
    col += hot * exp(-pow((r - R * 1.12) / (R * 0.09), 2.0)) * 1.3;
    col += hot * 0.35 * exp(-max(r - R, 0.0) * 9.0) * step(R, r);
    vec2 q = vec2(p.x, (p.y + p.x * 0.18) / 0.13);
    float ring = length(q) / R, swirl = atan(q.y, q.x) - time() * 0.5 / max(ring, 0.5);
    float disc = smoothstep(1.2, 1.5, ring) * smoothstep(3.4, 1.9, ring) * (0.45 + 0.8 * noise(vec3(ring * 9.0, cos(swirl) * 2.0, sin(swirl) * 2.0)));
    if (q.y > 0.0) disc *= smoothstep(R * 0.98, R * 1.05, r);
    return col + disc * mix(vec3(1.0, 0.9, 0.7), hot, smoothstep(1.3, 2.8, ring)) * (1.15 - p.x * 2.2);
}

vec3 synthwave(vec3 d) {
    vec3 col = mix(vec3(0.95, 0.22, 0.55), vec3(0.16, 0.03, 0.32), smoothstep(0.0, 0.42, d.y));
    col = mix(col, vec3(0.03, 0.01, 0.10), smoothstep(0.35, 0.95, d.y)) + starfield(d) * smoothstep(0.15, 0.5, d.y);
    vec3 p = around(d, vec3(0.0, 0.26, -1.0));
    float r = length(p.xy);
    if (p.z > 0.0) {
        col += vec3(1.0, 0.25, 0.55) * 0.35 * exp(-r * 5.0);
        float gaps = p.y < 0.03 ? smoothstep(0.0, 0.05, fract((p.y + time() * 0.002) * 26.0) - 0.5 + (p.y + 0.24) * 1.4) : 1.0;
        col = mix(col, mix(vec3(1.0, 0.2, 0.55), vec3(1.0, 0.85, 0.3), smoothstep(-0.2, 0.2, p.y)), smoothstep(0.24, 0.236, r) * gaps);
    }
    return col;
}

vec3 sakura(vec3 d) {
    vec3 col = cloudy(d, vec3(1.0, 0.86, 0.86), vec3(0.98, 0.70, 0.80), vec3(0.62, 0.55, 0.86), vec3(1.0, 0.94, 0.96), 0.7);
    for (int i = 0; i < 3; i++) {
        float s = 9.0 + float(i) * 5.0;
        vec3 p = turn(d, time() * 0.02 * float(i + 1)) * s + vec3(0.0, time() * (0.25 + 0.1 * float(i)), 0.0);
        vec3 id = floor(p), f = fract(p) - 0.5;
        float h = hash(id + float(i) * 13.0), spin = time() * (0.5 + h) + h * 40.0;
        vec2 q = mat2(cos(spin), -sin(spin), sin(spin), cos(spin)) * f.xy;
        float petal = smoothstep(0.14, 0.11, length(vec3(q.x * 1.0, q.y * 2.1, f.z * 0.7)));
        col = mix(col, vec3(1.0, 0.50, 0.66), petal * step(h, 0.16) * 0.9);
    }
    return col;
}

vec3 bigMoon(vec3 d, vec3 sky, vec3 moon) {
    vec3 col = sky + starfield(d) * 0.7;
    vec3 p = around(d, vec3(0.3, 0.55, -1.0));
    float r = length(p.xy), R = 0.17;
    if (p.z < 0.0) return col;
    col += moon * 0.45 * exp(-max(r - R, 0.0) * 7.0);
    float craters = fbm(vec3(p.xy * 14.0, 3.0)) * 0.6 + 0.55;
    col = mix(col, moon * craters * (1.0 - 0.35 * pow(r / R, 3.0)), smoothstep(R, R - 0.004, r));
    return mix(col, sky * 1.4, smoothstep(0.5, 0.8, fbm(d * vec3(2.0, 7.0, 2.0) + time() * 0.01)) * 0.6);
}

vec3 eclipse(vec3 d) {
    vec3 p = around(d, vec3(0.2, 0.62, -1.0));
    float r = length(p.xy), R = 0.12, a = atan(p.y, p.x);
    vec3 col = mix(vec3(0.20, 0.12, 0.10), vec3(0.015, 0.02, 0.05), smoothstep(0.0, 0.45, d.y)) + starfield(d);
    if (p.z < 0.0) return col;
    float rays = 0.5 + 0.8 * noise(vec3(cos(a) * 3.0, sin(a) * 3.0, time() * 0.05));
    col += vec3(1.0, 0.90, 0.76) * exp(-max(r - R, 0.0) * 13.0 / rays) * 0.95;
    col = mix(col, vec3(0.004), smoothstep(R, R - 0.004, r));
    return col + vec3(1.0, 0.95, 0.85) * 0.0012 / (pow(length(p.xy - vec2(R, R) * 0.707), 2.0) + 0.0008);
}

vec3 storm(vec3 d) {
    vec3 col = cloudy(d, vec3(0.16, 0.20, 0.23), vec3(0.09, 0.11, 0.15), vec3(0.03, 0.04, 0.07), vec3(0.27, 0.30, 0.36), 0.9);
    float n = floor(time() * 0.8), on = step(0.72, hash(vec3(n, 1.0, 5.0)));
    float yaw = hash(vec3(n, 8.0, 2.0)) * 2.0 * PI;
    float flash = on * exp(-fract(time() * 0.8) * 7.0) * pow(max(dot(d, normalize(vec3(sin(yaw), 0.4, cos(yaw)))), 0.0), 5.0);
    return col + vec3(0.55, 0.62, 0.95) * flash * (0.35 + fbm(d * 5.0)) * 0.8;
}

vec3 scene(vec3 d) {
#if SKY == 0
    return saturn(d);
#elif SKY == 1
    return aurora(d, vec3(0.15, 1.0, 0.55), vec3(0.40, 0.25, 0.95));
#elif SKY == 2
    return galaxy(d);
#elif SKY == 3
    return nebula(d, vec3(0.035, 0.012, 0.075), vec3(0.50, 0.12, 0.85), vec3(0.85, 0.16, 0.65)) + starfield(d);
#elif SKY == 4
    vec3 c = mix(vec3(0.10, 0.07, 0.22), vec3(0.015, 0.012, 0.06), smoothstep(0.0, 0.7, d.y)) + starfield(d);
    for (int i = 0; i < 9; i++) c += meteor(d, float(i), 0.16 + 0.03 * float(i)) * vec3(0.9, 0.9, 1.0);
    return c;
#elif SKY == 5
    return trails(d);
#elif SKY == 6
    return comet(d);
#elif SKY == 7
    return hyperspace(d);
#elif SKY == 8
    return cloudy(d, vec3(1.0, 0.62, 0.36), vec3(0.96, 0.42, 0.44), vec3(0.42, 0.24, 0.52), vec3(1.0, 0.72, 0.62), 0.75) + sun(d, vec3(0.2, 0.10, -1.0), 0.07, vec3(1.0, 0.75, 0.45));
#elif SKY == 9
    return cloudy(d, vec3(1.0, 0.76, 0.42), vec3(0.96, 0.60, 0.28), vec3(0.80, 0.42, 0.18), vec3(1.0, 0.82, 0.56), 0.7) + sun(d, vec3(0.2, 0.12, -1.0), 0.06, vec3(1.0, 0.85, 0.5));
#elif SKY == 10
    return cloudy(d, vec3(1.0, 0.80, 0.86), vec3(0.96, 0.58, 0.80), vec3(0.62, 0.38, 0.78), vec3(1.0, 0.86, 0.94), 0.75);
#elif SKY == 11
    return nebula(d, vec3(0.055, 0.006, 0.02), vec3(0.75, 0.05, 0.10), vec3(0.80, 0.26, 0.08)) + starfield(d) * 0.8;
#elif SKY == 12
    return blackHole(d);
#elif SKY == 13
    return synthwave(d);
#elif SKY == 14
    return sakura(d);
#elif SKY == 15
    return bigMoon(d, mix(vec3(0.24, 0.03, 0.04), vec3(0.04, 0.005, 0.02), smoothstep(0.0, 0.6, d.y)), vec3(1.0, 0.24, 0.14));
#elif SKY == 16
    return cloudy(d, vec3(0.72, 0.87, 1.0), vec3(0.42, 0.68, 0.98), vec3(0.16, 0.42, 0.86), vec3(1.0), 0.85) + sun(d, vec3(0.5, 0.7, -1.0), 0.04, vec3(1.0, 0.95, 0.8));
#elif SKY == 17
    return storm(d);
#elif SKY == 18
    return eclipse(d);
#else
    return nebula(d, vec3(0.005, 0.03, 0.06), vec3(0.03, 0.55, 0.70), vec3(0.10, 0.28, 0.90)) + starfield(d);
#endif
}

void main() {
    vec3 d = normalize(dir);
    // Below the horizon the colours simply continue, only seen past the edge of the world.
    vec3 col = scene(d.y < 0.0 ? normalize(vec3(d.x, d.y * 0.25, d.z)) : d);
    // Fine noise hides banding in the dark gradients.
    col += (hash(vec3(gl_FragCoord.xy, 1.0)) - 0.5) / 255.0;
#ifdef PREVIEW
    vec2 q = max((abs(corner) - 1.0) / radius.rg + 1.0, 0.0);
    float edge = length(q);
    float px = max(length(vec2(dFdx(edge), dFdy(edge))), 1e-5);
    fragColor = vec4(col, radius.a * clamp((1.0 - edge) / px + 0.5, 0.0, 1.0));
#else
    // ColorModulator.r dims the sky while it rains.
    fragColor = vec4(col * ColorModulator.r, 1.0);
#endif
}
