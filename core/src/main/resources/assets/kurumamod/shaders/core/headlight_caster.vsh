#version 150

// ヘッドライトの影を落とす車のメッシュを、ランプから見た距離の地図（headlight_shadow.fsh が描いたもの）へ描く。
// 頂点は車を描くときに GPU へ置いたものをそのまま使う（CarMeshes）。
//
// 地図は横が光軸からの正接 tx・縦が ty（範囲は headlight_shadow.fsh / headlight_volume.fsh と同じ値。
// 片方だけ変えないこと）。正接は「光軸方向の距離で割る」＝透視投影そのものなので、w に光軸方向の距離を
// 入れれば三角形はそのまま正しく塗られる。書く距離はフラグメントで測る（headlight_caster.fsh）

in vec3 Position;

// メッシュの座標 → カメラを原点にした世界の向きの座標
uniform mat4 CasterMat;
// ランプの位置（カメラ基準）と、光軸・右・上
uniform vec3 LampPos;
uniform vec3 LampAxis;
uniform vec3 LampRight;
uniform vec3 LampUp;

out vec3 fromLamp;

const float TX_MIN = -1.3;
const float TX_MAX = 1.3;
const float TY_MIN = -0.45;
const float TY_MAX = 0.15;
// ランプより後ろ・すぐ手前の面は切り落とす [m]
const float NEAR = 0.05;

void main() {
    vec3 v = (CasterMat * vec4(Position, 1.0)).xyz - LampPos;
    float along = dot(v, LampAxis);
    fromLamp = v;
    gl_Position = vec4(
            (2.0 * dot(v, LampRight) - (TX_MAX + TX_MIN) * along) / (TX_MAX - TX_MIN),
            (2.0 * dot(v, LampUp) - (TY_MAX + TY_MIN) * along) / (TY_MAX - TY_MIN),
            along - 2.0 * NEAR,
            along);
}
