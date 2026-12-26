#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec2 vSize;
layout(location = 1) in vec4 vColor;
layout(location = 2) in vec4 vRadius;
layout(location = 3) in float vSmooth;
layout(location = 4) in vec2 vUV;
layout(location = 5) in vec4 vStrokeColor;
layout(location = 6) in float vStrokeWidth;

uniform sampler2D uTexture;

layout(location = 0) out vec4 fragColor;

float squircleSDF(vec2 p, vec2 halfSize, float r, float s) {
    float ext = r * (1.0 + s);
    ext = min(ext, min(halfSize.x, halfSize.y));

    float n = 2.0 + s * 6.0;

    vec2 q = abs(p) - halfSize + ext;
    vec2 qMax = max(q, 0.0);

    float outer = pow(pow(qMax.x, n) + pow(qMax.y, n), 1.0 / n);
    float inner = min(max(q.x, q.y), 0.0);
    return outer + inner - ext;
}

// Inside stroke: blends the stroke color over the fill within vStrokeWidth of the edge.
vec4 applyStroke(vec4 fill, float dist, float aa) {
    if (vStrokeWidth <= 0.0) return fill;
    float t = smoothstep(-aa, aa, dist + vStrokeWidth);
    float a = mix(fill.a, vStrokeColor.a, t);
    if (a <= 0.0) return vec4(fill.rgb, 0.0);
    return vec4(mix(fill.rgb * fill.a, vStrokeColor.rgb * vStrokeColor.a, t) / a, a);
}

void main() {
    vec4 textureColor = texture(uTexture, vUV / vSize);
    vec4 color = textureColor * vColor;

    vec2 halfSize = vSize * 0.5;
    vec2 p = vUV - halfSize;

    float r;
    if (p.x < 0.0 && p.y < 0.0) r = vRadius.x;
    else if (p.x >= 0.0 && p.y < 0.0) r = vRadius.y;
    else if (p.x >= 0.0 && p.y >= 0.0) r = vRadius.z;
    else r = vRadius.w;

    float dist = squircleSDF(p, halfSize, r, vSmooth);

    float aa = fwidth(dist);
    float alpha = 1.0 - smoothstep(-aa, aa, dist);
    if (alpha <= 0.0) discard;

    color = applyStroke(color, dist, aa);
    fragColor = vec4(color.rgb, color.a * alpha);
}
