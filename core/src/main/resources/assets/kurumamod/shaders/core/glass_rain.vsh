#version 150

// ガラスの雨粒（検証用）。頂点は NEW_ENTITY の並びをそのまま使い、中身だけ読み替える:
//   Color.rgb … 車体の座標での法線（-1..1 を 0..1 に詰めたもの。+X 右・+Y 上・+Z 後ろ）
//   Color.a   … 水平な面として軸を作ったか（GlassRain#plane と同じ分かれ目を使うため）
//   UV0       … 面の上の座標 [m]（V が面に沿って上る向き）
//   UV1.x     … 0 = ガラス、1 = 車体（外板）
//   Normal    … 視点基準の法線
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec2 planeUv;
// 面の上の座標の軸（車体の座標）。車体の座標の向きを面の上の向きへ直すのに使う
out vec3 axisU;
out vec3 axisV;
out float slope;
out float exposure;
// 車体の面が視点のほうを向いているか（負なら裏から見ている）。ガラスは常に 1
out float bodyFacing;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPos;
    bodyFacing = UV1.x > 0 ? dot(normalize(Normal), normalize(-viewPos.xyz)) : 1.0;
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
