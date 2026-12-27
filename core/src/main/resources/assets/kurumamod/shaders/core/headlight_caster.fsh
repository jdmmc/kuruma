#version 150

// 車のメッシュの、ランプからの距離を地図へ書く。深度にも同じ距離を書くので、いちばん手前の面が残る
// （ブロックまでの距離は headlight_shadow.fsh が先に深度へ書いてある。ブロックの奥の車は描かれない）。
//
// 色の 4 つ: RG = ブロックと車を合わせた距離（霧の光線と煙が読む）、BA = 車だけの距離（路面が読む。
// 路面はブロックの影を格子で辿るので、地図から読むのは車のぶんだけ）

uniform float MaxDistance;
// ランプからこれより近い面は描かない [m]（自分のレンズやバンパーで自分の光を遮らない）
uniform float MinDistance;

in vec3 fromLamp;

out vec4 fragColor;

void main() {
    float distance = length(fromLamp);
    if (distance < MinDistance) {
        discard;
    }
    float n = clamp(distance / MaxDistance, 0.0, 1.0);
    float scaled = n * 255.0;
    float high = floor(scaled);
    vec2 encoded = vec2(high / 255.0, scaled - high);
    fragColor = vec4(encoded, encoded);
    gl_FragDepth = n;
}
