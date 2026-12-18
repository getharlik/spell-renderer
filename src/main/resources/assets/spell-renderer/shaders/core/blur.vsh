#version 330
#extension GL_ARB_separate_shader_objects : require

// Fullscreen triangle generated from gl_VertexIndex, draw with 3 vertices and no attributes.

layout(location = 0) out vec2 vUV;

void main() {
    vec2 pos = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
    vUV = pos;
    gl_Position = vec4(pos * 2.0 - 1.0, 0.0, 1.0);
}
