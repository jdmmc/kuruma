#version 330
#extension GL_ARB_separate_shader_objects : require

// ガラスと車体の雨粒（検証用。GlassRainRenderer）。26.3 版。
// 頂点は POSITION_COLOR_TEX_LIGHTMAP の並びをそのまま使い、中身だけ読み替える:
//   Position … カメラを原点にした世界の向きの位置（CPU で車の姿勢を掛け終えたもの）
//   Color.rgb … 車体の座標での法線（-1..1 を 0..1 に詰めたもの。+X 右・+Y 上・+Z 後ろ）
//   Color.a   … 水平な面として軸を作ったか（GlassRain#plane と同じ分かれ目を使うため）
//   UV0       … 面の上の座標 [m]（V が面に沿って上る向き）
//   UV2.x     … 0 = ガラス、1 = 車体（外板）
//   UV2.y     … 面が視点のほうを向いているか（-1..1 の 8192 倍。CPU で求めたもの）
//
// 車ごとの値は DynamicTransforms の空き枠で受ける（glass_rain.fsh が読む。並びは GlassRainRenderer#writeTransform）。
// ModelViewMat は視点の回転だけ。射影は Projection のブロックから取る（画面の揺れが入っているのはこちら）

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV2;

layout(location = 0) out vec2 planeUv;
// 面の上の座標の軸（車体の座標）。車体の座標の向きを面の上の向きへ直すのに使う
layout(location = 1) out vec3 axisU;
layout(location = 2) out vec3 axisV;
layout(location = 3) out float slope;
layout(location = 4) out float exposure;
// 車体の面が視点のほうを向いているか（負なら裏から見ている）。ガラスは常に 1
layout(location = 5) out float bodyFacing;

// 車体の面と深度がぶつからないよう、視点の側へ少し寄せる（1.21.1 の VIEW_OFFSET_Z_LAYERING と同じ割合）
const float VIEW_SCALE = 1.0 - 1.0 / 4096.0;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position * VIEW_SCALE, 1.0);
    bodyFacing = UV2.x > 0 ? float(UV2.y) / 8192.0 : 1.0;
    planeUv = UV0;

    // GlassRain#plane と同じ作り方
    vec3 n = normalize(Color.rgb * 2.0 - 1.0);
    vec3 v = Color.a > 0.5
            ? vec3(n.x * n.z, n.y * n.z, -1.0 + n.z * n.z)
            : vec3(-n.x * n.y, 1.0 - n.y * n.y, -n.z * n.y);
    float len = length(v);
    v = len < 1.0e-4 ? vec3(1.0, 0.0, 0.0) : v / len;
    axisV = v;
    axisU = cross(v, n);
    slope = sqrt(max(0.0, 1.0 - n.y * n.y));
    // 下を向いた面には雨が当たらない
    exposure = smoothstep(-0.3, 0.1, n.y);
}
