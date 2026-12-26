#version 330
#extension GL_ARB_separate_shader_objects : require

// ガラスと車体の雨粒（検証用）。26.3 版。面の上の座標から粒を手続き的に作り、粒の向こうの景色を
// レンズのように曲げて写す。粒は 3 種類（GlassRain と同じ分け方）:
//   止まっている粒（大小 2 層）・重力で垂れる粒・風で流れる粒（剥がれにくさの違う 3 層）
//
// 「粒 1 つの結果」から下は 1.20.1・1.21.1 の core/glass_rain.fsh と同じ。片方だけ変えないこと。
// 違うのは値の受け方だけ: ばらの uniform は書けないので、車ごとの値は DynamicTransforms の空き枠で受け
// （並びは GlassRainRenderer#writeTransform）、粒の形（四角か丸か）はパイプラインの定義 SQUARE_DROPS で受ける。

#include <minecraft:dynamictransforms.glsl>

uniform sampler2D SceneSampler;   // 粒を描く直前の画面の写し

#define ScreenSize (vec2(textureSize(SceneSampler, 0)))
// x: 濡れ具合, y: 止まっている粒の濃さ, z: 垂れる粒の濃さ, w: 時刻 [s]
#define Rain ColorModulator
// 粒が流れた量 [m]（車体の座標の変位）。0: 重力で垂れる粒, 1〜3: 風の粒
#define Travel0 (TextureMat[0].xyz)
#define Travel1 (TextureMat[1].xyz)
#define Travel2 (TextureMat[2].xyz)
#define Travel3 (TextureMat[3].xyz)
// いま流れている向き（車体の座標）。0: 垂れる粒（旋回・加減速で傾く）, 1: 風の粒（横滑りで斜めになる）
#define Flow0 (vec3(ModelOffset.x, -1.0, ModelOffset.y))
#define Flow1 (vec3(ModelOffset.z, 0.0, TextureMat[0].w))
// x: 粒の形（0 = 丸、1 = 四角）, yzw: 風の粒の尾の伸び 0..1
#ifdef SQUARE_DROPS
#define DROP_SHAPE 1.0
#else
#define DROP_SHAPE 0.0
#endif
#define Stretch (vec4(DROP_SHAPE, TextureMat[1].w, TextureMat[2].w, TextureMat[3].w))

layout(location = 0) in vec2 planeUv;
layout(location = 1) in vec3 axisU;
layout(location = 2) in vec3 axisV;
layout(location = 3) in float slope;
layout(location = 4) in float exposure;
layout(location = 5) in float bodyFacing;

layout(location = 0) out vec4 fragColor;

// 粒 1 つの結果。xy: 粒の中心からのずれ（半径で割ったもの。縁で長さ 1）, z: 濃さ, w: 半径 [m]
const vec4 NONE = vec4(0.0);

vec3 hash32(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yxz + 33.33);
    return fract((p3.xxy + p3.yzz) * p3.zyx);
}

float hash11(float p) {
    p = fract(p * 0.1031);
    p *= p + 33.33;
    p *= p + p;
    return fract(p);
}

// 粒の形。丸ならそのまま。四角なら、縁（長さ 1）が角の丸い四角になるようにずれを伸ばす（8 乗のノルム）。
// 四角の辺は面の座標の軸（横と、面に沿った上）に揃う
vec2 shaped(vec2 d) {
    if (Stretch.x < 0.5) {
        return d;
    }
    float l2 = dot(d, d);
    if (l2 < 1.0e-8) {
        return d;
    }
    vec2 q = d * d;
    q *= q;
    return d * (pow(dot(q, q), 0.125) / sqrt(l2));
}

// 面の座標の、画面での傾き。分岐の中で微分を取ると値が決まらないので、main の頭で 1 回だけ取る
mat2 toPlane;
// 画面の 1 画素が面の上で何 m か。粒が画素より小さくなったら消す（遠くでちらつくため）
float footprint;

float visibleAt(float radius) {
    return smoothstep(0.7, 2.2, radius / max(footprint, 1.0e-6));
}

// 粒を並べる面の座標 [m]
vec2 P;

// 流れる粒。向き dir の列に分け、列ごとに少し違う速さで流す
const float RUN_SCALE = 22.0;   // 列の幅の逆数 [1/m]（1 列 約 4.5cm）
const float RUN_CELL = 7.0;     // 列の中の 1 区切りの長さ（列の幅で数えて）。粒が跡を残せる長さの上限

// 粒の通り道（列の中での横の位置）。ガラスの上で決まった形にして、頭も尾も同じ道をなぞる
float runPath(float g, float hc) {
    return 0.5 + 0.11 * sin(g * 1.3 + hc * 6.28) + 0.04 * sin(g * 3.1 + hc * 17.0);
}

// 点 uv が流れる粒のどこにあるか。粒が無い区切りなら false。
// cell: x 列の中の横の位置 0..1, y 頭より後ろ（通り過ぎた側）への距離, z ガラスの上の縦の位置, w 列の乱数
// head: x 頭の半径, y 頭の横の位置, z 頭の位置（区切りの中）
// travel: x 列を横切る向きに流れた量, y 列に沿って流れた量 [m]。shift: 隣の列を見るときの列のずれ
bool runCell(vec2 uv, vec2 dir, vec2 travel, float density, float seed, float jerk, float shift,
             out vec4 cell, out vec3 head) {
    // x: 流れを横切る向き, y: 流れる向き
    vec2 q = vec2(dot(uv, vec2(dir.y, -dir.x)), dot(uv, dir)) * RUN_SCALE;
    // 横へ流れたぶんは、列ごとずらす（列を回すと、向きが変わるたびに粒が面ごと振り回される）
    q.x -= travel.x * RUN_SCALE;
    float column = floor(q.x) + shift;
    float hc = hash11(column * 1.37 + seed);
    float glassY = q.y;
    float moved = travel.y * RUN_SCALE * mix(0.6, 1.4, hc);
    // 垂れる粒は一定の速さでは落ちない。溜まっては滑る（傾きは常に正なので逆戻りはしない）
    float phase = moved * 0.45 + hc * 40.0;
    moved += jerk * 0.85 * sin(phase) / 0.45;
    q.y -= moved;
    q.y += hc * 91.0;
    float id = floor(q.y / RUN_CELL);
    vec3 h = hash32(vec2(column + seed * 7.0, id));
    if (h.z > density) {
        return false;
    }
    float along = q.y - id * RUN_CELL;
    float headY = mix(5.0, 6.4, h.y);
    // 止まっている間に水を集めて太り、滑り出すと痩せる
    float radius = mix(0.16, 0.28, h.x) * (1.0 - 0.22 * jerk * cos(phase));
    cell = vec4(q.x - column, headY - along, glassY, hc);
    head = vec3(radius, runPath(glassY + (headY - along), hc), headY);
    return true;
}

// 点 uv の粒が、流れる粒に呑まれているか 0..1。reach は粒の大きさ（列の幅で数えて）。
// 流れる粒が通った跡では 1（＝粒は合流して無くなる）、跡の終わりへ向けて 0 に戻る（また雨が付く）
float wake(vec2 uv, vec2 dir, vec2 travel, float density, float seed, float jerk, float shear, float reach) {
    float strength = length(dir);
    if (strength < 0.12 || density <= 0.0) {
        return 0.0;
    }
    vec4 cell;
    vec3 head;
    if (!runCell(uv, dir / strength, travel, density, seed, jerk, 0.0, cell, head)) {
        return 0.0;
    }
    float back = cell.y;
    // 頭が触れたところから呑む。斜めに流れているときは、跡も斜め
    if (back < -(head.x + reach)
            || abs(cell.x - runPath(cell.z, cell.w) + shear * max(back, 0.0)) > head.x + reach) {
        return 0.0;
    }
    return (1.0 - smoothstep(0.5, 1.0, back / head.z)) * smoothstep(0.12, 0.4, strength);
}

// 流れる粒の向きと量（main が入れる。止まっている粒が、どれに呑まれるかを調べるのに使う）
vec2 runDir[4];
vec2 runTravel[4];
// 列に対して、粒がどれだけ斜めに流れているか（横 ÷ 縦）
float runShear[4];
float runDensity[4];
float runSeed[4];
float runJerk[4];

float swallowed(vec2 uv, float reach) {
    float w = 0.0;
    for (int i = 0; i < 4; i++) {
        w = max(w, wake(uv, runDir[i], runTravel[i], runDensity[i], runSeed[i], runJerk[i], runShear[i], reach));
    }
    return w;
}

// 止まっている粒。升目 1 つに 1 粒。粒は周期ごとに別の場所へ入れ替わる（雨が当たり続けている感じ）
vec4 restDrops(float scale, float density, float minRadius, float maxRadius, float sagMax) {
    vec2 p = P * scale;
    vec2 id = floor(p);
    vec2 f = fract(p);
    vec3 h = hash32(id);
    float phase = Rain.w / mix(7.0, 19.0, h.x) + h.y * 13.0;
    float cycle = floor(phase);
    float k = fract(phase);
    vec3 h2 = hash32(id + cycle * vec2(17.3, 5.7));
    if (h2.z > density) {
        return NONE;
    }
    // 当たった瞬間に広がり、周期の終わりで縮んで消える
    float life = smoothstep(0.0, 0.03, k) * (1.0 - smoothstep(0.9, 1.0, k));
    float radius = mix(minRadius, maxRadius, h.z) * life;
    // 傾いた面では、粒は下が丸く上がすぼまったしずく形になる（上へ薄く引きずる）。水平な面では丸いまま
    float sag = slope * sagMax * mix(0.35, 1.0, h2.z / max(density, 1.0e-3));
    vec2 centre = vec2(mix(maxRadius, 1.0 - maxRadius, h2.x),
            mix(maxRadius, 1.0 - maxRadius * (1.0 + sagMax), h2.y));
    // 流れてきた粒に触れたら合流して無くなる。粒の真ん中で調べるので、粒はまるごと呑まれる
    radius *= 1.0 - swallowed((id + centre) / scale, radius / scale * RUN_SCALE);
    if (radius < 1.0e-3) {
        return NONE;
    }
    vec2 d = (f - centre) / radius;
    float up = max(d.y, 0.0) / (1.0 + sag);
    if (Stretch.x < 0.5) {
        d = vec2(d.x * (1.0 + 0.9 * sag * up), d.y > 0.0 ? up : d.y);
        // 輪郭を少し崩す。真円が並ぶと、球を置いたように見える
        float angle = atan(d.y, d.x);
        d /= 1.0 + 0.10 * sin(angle * 3.0 + h.x * 6.28) + 0.05 * sin(angle * 5.0 + h.y * 6.28);
    } else {
        // 四角い粒は上へ伸びるだけ（すぼめず、輪郭も崩さない。辺がまっすぐなのが四角らしさ）
        d = shaped(vec2(d.x, d.y > 0.0 ? up : d.y));
    }
    float m = 1.0 - dot(d, d);
    if (m <= 0.0) {
        return NONE;
    }
    float metres = radius / scale;
    return vec4(d, m * visibleAt(metres), metres);
}

// 流れる粒を描く。stretch が大きいほど尾を引く。tailGain: 尾の濃さ
vec4 runDrops(int i, float stretch, float tailGain) {
    vec2 dir = runDir[i];
    float strength = length(dir);
    if (strength < 0.12 || runDensity[i] <= 0.0) {
        return NONE;
    }
    dir /= strength;
    float shear = runShear[i];
    float tail = stretch * 2.8;
    // 斜めに流れているときは、尾が隣の列へはみ出す。そのときだけ両隣の列の粒も調べる
    int reach = abs(shear) * tail > 0.15 ? 1 : 0;
    vec2 best = vec2(0.0);
    float m = 0.0;
    float radius = 0.2;
    for (int n = -reach; n <= reach; n++) {
        vec4 cell;
        vec3 head;
        if (!runCell(P, dir, runTravel[i], runDensity[i], runSeed[i], runJerk[i], float(n), cell, head)) {
            continue;
        }
        vec2 d = shaped(vec2(cell.x - head.y, -cell.y) / head.x);
        float dm = 1.0 - dot(d, d);
        if (dm > m) {
            m = dm;
            best = d;
            radius = head.x;
        }
        // 尾。頭の後ろへ、通ってきた道をなぞって細くなりながら伸びる
        float back = cell.y / max(tail, 1.0e-3);
        if (tail > 0.05 && back > 0.0 && back < 1.0) {
            float width = head.x * mix(0.85, 0.15, back);
            float t = (cell.x - runPath(cell.z, cell.w) + shear * cell.y) / width;
            // 尾は薄い水の筋なので、頭より淡く、後ろへ行くほど消える。後ろのほうは途切れて小さな粒が残る
            float beads = mix(1.0, 0.35 + 0.65 * smoothstep(-0.2, 0.6, sin(cell.z * 7.0 + cell.w * 30.0)), back);
            // 四角い粒の尾は、断面も角張らせる
            float t2 = t * t;
            float profile = Stretch.x < 0.5 ? 1.0 - t2 : 1.0 - t2 * t2 * t2 * t2;
            float tm = profile * (1.0 - back) * tailGain * beads;
            if (tm > m) {
                m = tm;
                best = vec2(t, 0.0) * 0.8;
                radius = head.x;
            }
        }
    }
    if (m <= 0.0) {
        return NONE;
    }
    // 粒のずれを面の座標へ戻す
    vec2 onPlane = vec2(dir.y, -dir.x) * best.x + dir * best.y;
    float metres = radius / RUN_SCALE;
    return vec4(onPlane, m * visibleAt(metres) * smoothstep(0.12, 0.4, strength), metres);
}

// 車体の座標の向きを、面の上の向きへ落とす
vec2 onSurface(vec3 v) {
    return vec2(dot(v, axisU), dot(v, axisV));
}

// 流れる粒の 1 層を用意する。base: 列を並べる向き（まっすぐ走っているとき・傾いていないときに流れる向き）,
// moved: 流れた量, flow: いま流れている向き（どれも車体の座標）
void setRun(int i, vec3 base, vec3 moved, vec3 flow, float density, float seed, float jerk) {
    vec2 dir = onSurface(base);
    float strength = length(dir);
    vec2 along = strength > 1.0e-4 ? dir / strength : vec2(0.0, 1.0);
    vec2 across = vec2(along.y, -along.x);
    vec2 m = onSurface(moved);
    vec2 f = onSurface(flow);
    runDir[i] = dir;
    runTravel[i] = vec2(dot(m, across), dot(m, along));
    runShear[i] = clamp(dot(f, across) / max(dot(f, along), 0.25), -1.3, 1.3);
    runDensity[i] = density;
    runSeed[i] = seed;
    runJerk[i] = jerk;
}

vec4 pick(vec4 a, vec4 b) {
    return b.z > a.z ? b : a;
}

void main() {
    toPlane = mat2(dFdx(planeUv), dFdy(planeUv));
    footprint = max(length(toPlane[0]), length(toPlane[1]));

    // 車体は表からだけ。面は両面とも描かれるので、裏も描くと屋根の粒が車内の天井に出る。
    // ガラスは車内からも見えてほしいので両面
    float wet = Rain.x * exposure;
    if (wet <= 0.002 || bodyFacing < 0.0) {
        discard;
    }
    float density = Rain.y * exposure;
    P = planeUv;

    // 0: 重力で垂れる粒。面に沿って下へ。旋回・加減速の G で斜めになる
    // 1〜3: 風で流れる粒。剥がれやすい層から順に動き出す。横滑りしていれば斜めに流れる
    setRun(0, vec3(0.0, -1.0, 0.0), Travel0, Flow0, wet * Rain.z * 0.65, 3.0, 1.0);
    setRun(1, vec3(0.0, 0.0, 1.0), Travel1, Flow1, wet * 0.40, 11.0, 0.0);
    setRun(2, vec3(0.0, 0.0, 1.0), Travel2, Flow1, wet * 0.40, 23.0, 0.0);
    setRun(3, vec3(0.0, 0.0, 1.0), Travel3, Flow1, wet * 0.40, 37.0, 0.0);

    // 細かい粒（約 1〜3mm）と、ふつうの粒（約 4〜10mm）
    vec4 drop = restDrops(95.0, density * 0.85, 0.14, 0.30, 0.25);
    drop = pick(drop, restDrops(28.0, density * 0.55, 0.12, 0.26, 0.85));
    drop = pick(drop, runDrops(0, 0.95 * Rain.z, 0.5));
    drop = pick(drop, runDrops(1, Stretch.y, 0.22));
    drop = pick(drop, runDrops(2, Stretch.z, 0.22));
    drop = pick(drop, runDrops(3, Stretch.w, 0.22));

    if (drop.z <= 0.001) {
        discard;
    }

    vec2 d = drop.xy;
    float r2 = min(dot(d, d), 1.0);

    // レンズ。粒の中心を挟んで反対側の景色を写す（水滴の向こうは上下左右が逆に見える）。
    // 面の上のずれ [m] を画面の画素へ直すのに、面の座標の画面での傾きを逆に解く
    // 粒は球ではなく、ガラスに貼り付いた平たい水。中ほどはあまり曲げず、縁で強く曲げる
    vec2 shift = -d * drop.w * mix(0.5, 1.7, r2);
    float det = toPlane[0][0] * toPlane[1][1] - toPlane[0][1] * toPlane[1][0];
    vec2 pixels = vec2(0.0);
    if (abs(det) > 1.0e-14) {
        pixels = inverse(toPlane) * shift;
        float far = length(pixels);
        if (far > 90.0) {
            pixels *= 90.0 / far;
        }
    }
    vec2 uv = clamp((gl_FragCoord.xy + pixels) / ScreenSize, vec2(0.001), vec2(0.999));
    vec3 scene = texture(SceneSampler, uv).rgb;

    // 縁は暗く、中は少し明るく。左上に小さな照り
    float rim = smoothstep(0.6, 1.0, r2);
    vec3 color = scene * mix(1.06, 0.70, rim);
    // 照りは粒が数画素より大きいときだけ（細かい粒に付けると白い点の集まりになる）
    vec2 toGlint = d - vec2(-0.32, 0.38);
    float glintDistance = Stretch.x < 0.5 ? length(toGlint) : max(abs(toGlint.x), abs(toGlint.y));
    float glint = smoothstep(0.38, 0.0, glintDistance)
            * smoothstep(2.0, 5.0, drop.w / max(footprint, 1.0e-6));
    float bright = dot(scene, vec3(0.299, 0.587, 0.114));
    color += vec3(glint * (0.04 + 0.26 * bright));

    float alpha = smoothstep(0.0, 0.22, drop.z);
    fragColor = vec4(color, alpha);
}
