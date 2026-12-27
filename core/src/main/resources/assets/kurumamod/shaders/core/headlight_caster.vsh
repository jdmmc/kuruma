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
// 1 なら「下向きの地図」へ描く（下の main）
uniform float Ground;

out vec3 fromLamp;

const float TX_MIN = -1.3;
const float TX_MAX = 1.3;
const float TY_MIN = -0.45;
const float TY_MAX = 0.15;
// ランプより後ろ・すぐ手前の面は切り落とす [m]
const float NEAR = 0.05;
// 下向きの地図の範囲（headlight_volume.fsh と同じ値。片方だけ変えないこと）
const float GX_MAX = 64.0;
const float GY_MAX = 32.0;

void main() {
    vec3 v = (CasterMat * vec4(Position, 1.0)).xyz - LampPos;
    float along = dot(v, LampAxis);
    fromLamp = v;
    if (Ground > 0.5) {
        // 下向きの地図: ランプから真下を見る透視投影。横が「前へ ÷ 下へ」、縦が「右へ ÷ 下へ」。
        // ランプより低い平らな面（路面）の上で、画素の大きさがどこでも同じになる。
        // 光軸の向きの地図は路面をかすめて見るので、縦の 1 画素が遠くでは路面の数 m に伸びて影が段々になる
        float below = -dot(v, LampUp);
        gl_Position = vec4(2.0 * along / GX_MAX - below, dot(v, LampRight) / GY_MAX, below - 0.02, below);
        return;
    }
    gl_Position = vec4(
            (2.0 * dot(v, LampRight) - (TX_MAX + TX_MIN) * along) / (TX_MAX - TX_MIN),
            (2.0 * dot(v, LampUp) - (TY_MAX + TY_MIN) * along) / (TY_MAX - TY_MIN),
            along - 2.0 * NEAR,
            along);
}
