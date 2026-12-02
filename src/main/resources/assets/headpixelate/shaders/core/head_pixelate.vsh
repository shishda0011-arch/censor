#version 330
#extension GL_ARB_separate_shader_objects : require

// Один большой треугольник на весь экран, без вершинных буферов.
// Рисуется через draw(0, 3) с пустым VertexFormat.
void main() {
    float x = float((gl_VertexIndex & 1) << 2) - 1.0;
    float y = float((gl_VertexIndex & 2) << 1) - 1.0;
    gl_Position = vec4(x, y, 0.0, 1.0);
}
