#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform SpellProjection {
    mat4 uProjection;
};

layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aSize;
layout(location = 2) in vec4 aColor;
layout(location = 3) in vec4 aRadius;
layout(location = 4) in float aSmooth;
layout(location = 5) in vec2 aUV;
layout(location = 6) in vec4 aGlass;
layout(location = 7) in float aHighlight;
layout(location = 8) in vec4 aStrokeColor;
layout(location = 9) in float aStrokeWidth;

layout(location = 0) out vec2 vSize;
layout(location = 1) out vec4 vColor;
layout(location = 2) out vec4 vRadius;
layout(location = 3) out float vSmooth;
layout(location = 4) out vec2 vUV;
layout(location = 5) out vec4 vGlass;
layout(location = 6) out float vHighlight;
layout(location = 7) out vec2 vScreenUV; // 0..1 across the target, row 0 at the bottom on both GL and Vulkan
layout(location = 8) out vec4 vStrokeColor;
layout(location = 9) out float vStrokeWidth;

void main() {
    gl_Position = uProjection * vec4(aPos, 0.0, 1.0);
    vColor = aColor;
    vSize = aSize;
    vRadius = aRadius;
    vSmooth = aSmooth;
    vUV = aUV;
    vGlass = aGlass;
    vHighlight = aHighlight;
    vStrokeColor = aStrokeColor;
    vStrokeWidth = aStrokeWidth;
    vScreenUV = gl_Position.xy * 0.5 + 0.5;
}
