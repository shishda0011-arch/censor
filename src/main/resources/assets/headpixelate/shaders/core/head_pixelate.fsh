#version 330
#extension GL_ARB_separate_shader_objects : require

// Копия готового кадра (без нашей замазки). Читаем через texelFetch.
uniform sampler2D InSampler;
// Атлас пользовательских картинок (клетки по CELL x CELL пикселей).
uniform sampler2D ImageAtlas;

layout(std140) uniform PixelateData {
    // x = количество голов, y = клеток мозаики на сторону, z = режим (0 = мозаика, 1 = цвет, 2 = картинка)
    vec4 Header;
    // rgb = цвет сплошного квадрата
    vec4 Color;
    // x = колонок в атласе, y = размер клетки атласа в пикселях
    vec4 Atlas;
    // xy = левый нижний угол в пикселях (начало координат внизу слева, как gl_FragCoord), zw = размер
    vec4 Rects[32];
    // x = номер картинки в атласе
    vec4 Extras[32];
};

layout(location = 0) out vec4 fragColor;

vec4 fetchAtlas(vec2 p, vec2 cellOrigin, float cellSize) {
    ivec2 lo = ivec2(cellOrigin);
    ivec2 hi = lo + ivec2(int(cellSize) - 1);
    return texelFetch(ImageAtlas, clamp(ivec2(p), lo, hi), 0);
}

// Билинейная выборка картинки внутри её клетки. uv: (0,0) внизу слева.
vec4 sampleImage(vec2 uv, float index) {
    float cols = max(Atlas.x, 1.0);
    float cs = Atlas.y;
    vec2 origin = vec2(mod(index, cols), floor(index / cols)) * cs;
    vec2 p = vec2(uv.x, 1.0 - uv.y) * cs - 0.5;
    vec2 base = floor(p);
    vec2 f = p - base;
    vec2 q = origin + base;
    vec4 a = fetchAtlas(q, origin, cs);
    vec4 b = fetchAtlas(q + vec2(1.0, 0.0), origin, cs);
    vec4 c = fetchAtlas(q + vec2(0.0, 1.0), origin, cs);
    vec4 d = fetchAtlas(q + vec2(1.0, 1.0), origin, cs);
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

void main() {
    vec2 frag = gl_FragCoord.xy;
    int count = int(Header.x + 0.5);
    int mode = int(Header.z + 0.5);

    for (int i = 0; i < count && i < 32; i++) {
        vec4 r = Rects[i];
        vec2 local = frag - r.xy;

        if (local.x < 0.0 || local.y < 0.0 || local.x >= r.z || local.y >= r.w) {
            continue;
        }

        // Режим "сплошной цвет"
        if (mode == 1) {
            fragColor = vec4(Color.rgb, 1.0);
            return;
        }

        // Режим "картинка": картинка поверх кадра с учётом её прозрачности
        if (mode == 2) {
            vec3 scene = texelFetch(InSampler, ivec2(frag), 0).rgb;
            vec4 img = sampleImage(local / r.zw, Extras[i].x);
            fragColor = vec4(mix(scene, img.rgb, img.a), 1.0);
            return;
        }

        // Режим "мозаика": каждая клетка заливается средним цветом
        // из 3x3 выборок исходного кадра внутри этой клетки.
        vec2 cell = r.zw / max(Header.y, 1.0);
        vec2 idx = floor(local / cell);
        vec2 center = r.xy + (idx + 0.5) * cell;
        ivec2 maxCoord = textureSize(InSampler, 0) - ivec2(1);

        vec3 sum = vec3(0.0);
        for (int sx = -1; sx <= 1; sx++) {
            for (int sy = -1; sy <= 1; sy++) {
                vec2 p = center + vec2(float(sx), float(sy)) * cell / 3.0;
                ivec2 ip = clamp(ivec2(p), ivec2(0), maxCoord);
                sum += texelFetch(InSampler, ip, 0).rgb;
            }
        }

        fragColor = vec4(sum / 9.0, 1.0);
        return;
    }

    // Вне голов кадр не трогаем.
    discard;
}
