#version 150

// ヘッドライトの光を画面の画素ごとに解く。
//
// 1. 路面の照り返し … 深度から画素の位置と面の向きを組み直し、配光から照度を求めて
//    その画素の色をそのまま明るくする。<b>見えている面にしか乗らない</b>ので、壁を透けたり
//    宙に浮いたりしない。車や人など、ブロック以外にも乗る
// 2. 霧の中の光線 … カメラから見えている面までの視線を刻んで進み、光の円錐の中にいる
//    ところで「霧がカメラへどれだけ光を散らすか」を足していく。前方散乱なので
//    ランプの方を向くほど明るい。霧は光を吸うので、奥ほど・ランプから遠いほど薄れる
//
// 3. 煙・土煙 … 粒は深度を書くので、描き終えた画面の深度で解くと煙が壁になって光線が
//    そこで止まる。光線と路面は<b>粒を描く前</b>の深度（DepthSampler）で解き、粒は
//    「描いた後 − 描く前」の色＝その粒が画素に足した色を、そこに届いている光のぶん明るくする
//
// 配光の定数は CarLights と同じ値。片方だけ変えないこと。

// 描き終えた画面（粒を含む）
uniform sampler2D SceneSampler;
uniform sampler2D FinalDepthSampler;
// 粒を描く前の画面
uniform sampler2D SolidSampler;
uniform sampler2D DepthSampler;
// ランプから見た、最初にブロックに当たるまでの距離（headlight_shadow.fsh が描く）
uniform sampler2D ShadowSampler;
uniform vec2 ShadowSize;
// 車・エンティティだけを、ランプから真下を見て描いた距離の地図（headlight_caster.vsh の Ground）。
// 灯ごとの正方形の升を並べてある。GroundLayout = (横に並ぶ升の数, 升の 1 辺の画素数)
uniform sampler2D GroundSampler;
uniform vec2 GroundLayout;
// 車・エンティティだけを、光軸の向きに<b>細かく</b>描いた距離の地図。CarLayout = (横に並ぶ升の数, 升の横, 升の縦 [画素])。
// ブロックの地図（ShadowSampler。1 灯 512×128）と同じ範囲を、車だけは 4 倍の細かさで持つ——ブロックの地図は
// 画素ごとに格子を辿るので細かくできないが、車は三角形を塗るだけなので安い。粗い地図だと影の縁がガタガタになった
uniform sampler2D CarSampler;
uniform vec3 CarLayout;
// 影の縁のぼけ具合（設定 headlightShadowSoftness。0 でぼかさない。既定 0）
uniform float ShadowSoftness;
// 描く段。0 = 1 回で全部描く。1 = 路面の明るさ（0〜1）だけを IlluminanceSampler 用の画面へ書く。
// 2 = その画面を周りの画素とならして読み、残りを描く。
// 影のぼかしは画素ごとに読む点の並びを回すので、そのままだと砂をまいたようにざらつく。明るさだけを先に描いて
// ならせば、路面の模様（色）はぼかさずにざらつきだけ消える（2026-12-28）
uniform float Stage;
uniform sampler2D IlluminanceSampler;
// ブロックの格子（HeadlightShadows）。路面は画素ごとにこれを辿って影を決める
uniform sampler2D VoxelSampler;
uniform vec3 CameraBlock;
uniform vec3 CameraFrac;
uniform vec2 GridSize;

uniform mat4 InvViewProj;
// ランプ 1 灯ぶん。列 0 = 位置（カメラ基準）と届く距離、列 1 = 光軸と強さ、列 2 = 右、列 3 = 上
uniform sampler2D LampSampler;
uniform int LampCount;
// 光の届く距離 [m]（Ctrl+L）。ランプからこれより遠い点は計算しない。手前 30% でなめらかに消す
uniform float LightRange;
uniform float FogDensity;
uniform vec2 ScreenSize;

in vec2 texCoord;

out vec4 fragColor;

// 照らす光の色（Ctrl+L で選ぶ。既定はハロゲンの暖かい白）
uniform vec3 LightColor;

// ---- 配光（CarLights と同じ） ----
const float CUTOFF = 0.010472;       // tan 0.6°
const float CUTOFF_SOFT = 0.008727;  // tan 0.5°
const float KICK_SLOPE = 0.267949;   // tan 15°
const float KICK_MAX = 0.043661;     // tan 2.5°
const float WIDE_X = 0.445229;       // tan 24°
const float WIDE_Y = 0.140541;       // tan 8°
const float WIDE_WEIGHT = 0.45;
const float SPOT_X = 0.122785;       // tan 7°
const float SPOT_Y = 0.038416;       // tan 2.2°
const float SPOT_CENTER = -0.013964; // -tan 0.8°
const float SPOT_WEIGHT = 0.80;
const float EXPOSURE_GAIN = 8600.0;
const float EXPOSURE_GAMMA = 0.6;

// ---- 路面 ----
// 照らされた画素を何倍まで明るくするか。夜の地面は昼の数 % しかないので大きく要る
// 調整画面（Ctrl+L）から渡す。既定 5.0
uniform float SurfaceGain;
// 真っ黒な面にも少しだけ光を乗せる
const float SURFACE_FLOOR = 0.03;

// ---- シェーダーパック使用中 ----
// 1 ならシェーダーパックの絵の上に重ねている。パックは夜の暗部を月明かりの青灰色まで持ち上げてから
// トーンマップ済みの絵を渡してくる。そこへバニラ向けの「最大 5 倍・(1 − 色) で伸びしろを詰める」を
// 掛けると白へ飛び（乳白色）、成分ごとにコントラストを上げると青が強調される（青くなる）。
// 実際のライトは<b>月明かりの青を、ランプの暖かい白に置き換える</b>ので、それをやる:
// 1. 画面全体の平均色（空を除く）を月明かりの色かぶりとみなし、照らされたぶんだけ割って白に戻す
// 2. コントラストは明るさ（輝度）だけで上げる。色の比は変えないので、どの色も強調されない
// 3. 明るくして、上は色相を保って丸める
// 霧の光線と煙の光は白い膜を足すだけになるので、ほぼ消す（パック自身の霧とブルームがある）
// 強さはどれも調整画面（Ctrl+L の右の列）から渡す。仮置き
//
// PackMode: 0 = パック無し（全部描く）、1 = パックの仕上げ前の絵に<b>路面だけ</b>、2 = 仕上がった絵に<b>光線だけ</b>、
// 3 = 仕上がった絵に<b>路面も光線も</b>（仕上げの前に入れない設定のとき。Bliss のように仕上げの前に照らされた絵が無いパック向け）。
// 路面は掛け算なので仕上げ前に入れればブロックの色が残る。光線は薄い足し算なので、仕上げ前に入れると
// パックの 2.2 乗や霧で潰れる（Complementary で見えなくなった）。仕上げの後に足せばどのパックでも同じに見える
uniform float PackMode;
// 輝度のコントラストの上げ幅
uniform float PackContrast;
// 色かぶりを取る強さ（0 で取らない、1 で平均色を白へ戻しきる）
uniform float PackTint;
// パック使用中のビームの倍率。仕上がった絵に足すので、パック無しと同じ強さでは白い膜になる。
// 明るさ（Ctrl+L）は路面と共通の 1 本なので、パック使用中の比はここで決めておく
const float PACK_BEAM_SCALE = 0.3;
// 照らされた所に光の色をそのまま足す量（0 で足さない）。白っぽくしたい・色を乗せたいとき
uniform float PackAdd;
const float PACK_CONTRAST_REF = 0.25;
// 色かぶりを見積もるために画面を何点で拾うか（一辺）
const int PACK_TINT_GRID = 6;

// ---- 霧 ----
// 光線の刻み数。少ないと画素ごとにずらした出だしが網目のざらつきとして見える
const int VOLUME_STEPS = 28;
// 面の向きをこの値（軸成分の cos。0.9 でおよそ 25 度）より軸に近ければ軸へ揃える
const float AXIS_SNAP = 0.9;
// 面への置き直し（refineSurface）。視線を辿る幅は「隣の画素との奥行きの差 × SCALE ＋ MIN」[m]。
// パックのずらしは半画素なので差の半分で足りるが、余裕を見て 1 画素ぶん。歩数は浅い角度の遠くで
// 幅が数 m になっても届くだけ
const float REFINE_MARGIN_SCALE = 1.0;
const float REFINE_MARGIN_MIN = 0.02;
const int REFINE_STEPS = 32;
const float VOLUME_LENGTH = 40.0;
// 前方散乱の強さ（Henyey-Greenstein の g）。0 で全方向に均等、1 に近いほど前へ集まる
const float PHASE_G = 0.6;
// 調整画面から渡す。既定 120
uniform float VolumeGain;
// 光線に入れるカットオフのぼかし。空気中の光は面の上ほど縁がはっきりしない
const float VOLUME_SOFTEN = 3.0;
// ランプのすぐ近くで距離² が 0 へ落ちて発散しないように
const float MIN_DIST2 = 0.6;
// 空（深度 1）の方向へ進む距離
const float SKY_DISTANCE = 96.0;

// ---- 煙 ----
// 粒に届いた光をどれだけの明るさに見せるか。粒は薄いので路面より強く掛ける
const float SMOKE_EXPOSURE = 100.0;
// 調整画面から渡す。既定 4.0
uniform float SmokeGain;
// 粒が画素をどれだけ覆っているかの見積もり（描く前と後の色の差から）。
// 奥の路面の照り返しと光線をそのぶん暗くする
const float SMOKE_COVERAGE_GAIN = 3.0;
const float SMOKE_COVERAGE_MAX = 0.8;

// ---- 影（headlight_shadow.fsh と同じ範囲） ----
// 距離の地図の最大の距離 = 格子の半分（headlight_shadow.fsh と同じ）
#define SHADOW_DISTANCE (GridSize.x * 0.5)
const float TX_MIN = -1.3;
const float TX_MAX = 1.3;
const float TY_MIN = -0.45;
const float TY_MAX = 0.15;
// 地図は方向を刻んでいるので、同じ面でも画素の中で距離がばらつく。遠いほど・面を浅く
// 見るほどばらつくので、そのぶん手前で当たったことにしない
const float SHADOW_BIAS = 0.12;
const float SHADOW_BIAS_PER_METER = 0.02;

// ランプは LampSampler の 1 行 = 1 灯（4 画素 = 行列の 4 列）。数の上限はテクスチャの高さだけ
mat4 lamp(int i) {
    return mat4(texelFetch(LampSampler, ivec2(0, i), 0),
                texelFetch(LampSampler, ivec2(1, i), 0),
                texelFetch(LampSampler, ivec2(2, i), 0),
                texelFetch(LampSampler, ivec2(3, i), 0));
}

float pattern(float tx, float ty, float soften) {
    // 歩道側（左 = tx が負）はカットオフが持ち上がる
    float cut = CUTOFF + min(KICK_MAX, max(0.0, -tx) * KICK_SLOPE);
    float soft = CUTOFF_SOFT * soften;
    float gate = 1.0 - smoothstep(-soft, soft, ty - cut);
    if (gate <= 0.0) {
        return 0.0;
    }
    float wx = tx / WIDE_X;
    float wy = ty / WIDE_Y;
    float sx = tx / SPOT_X;
    float sy = (ty - SPOT_CENTER) / SPOT_Y;
    return gate * (WIDE_WEIGHT * exp(-(wx * wx + wy * wy))
            + SPOT_WEIGHT * exp(-(sx * sx + sy * sy)));
}

// ナンバー灯（L[3].w が 1）。光軸のまわりに柔らかく広がる円錐で、カットオフは無い。
// 届くのは L[0].w [m] まで（プレートのまわりだけ）
const float WASH_INNER = 0.75;
const float WASH_OUTER = 0.15;

float washed(mat4 L, vec3 v, float along) {
    float distance = length(v);
    if (along <= 0.0 || distance < 1.0e-4) {
        return 0.0;
    }
    float spread = smoothstep(WASH_OUTER, WASH_INNER, along / distance);
    float reach = L[0].w;
    return spread * (1.0 - smoothstep(reach, reach * 1.6, distance)) * L[1].w;
}

// ランプ L から点 p へ出る光の強さ（距離で割る前）。v は L から p へのベクトル。
// soften が 1 なのは路面の照り返し。ナンバー灯は路面（プレートの面）だけを照らし、霧の光線と煙には出ない
float emitted(mat4 L, vec3 v, float soften) {
    float along = dot(v, L[1].xyz);
    if (L[3].w > 0.5) {
        return soften == 1.0 ? washed(L, v, along) : 0.0;
    }
    if (along <= 0.05) {
        return 0.0;
    }
    // 光軸の先で壁に当たっていれば、そこから先へは届かない
    // 届く距離より遠い点は 0。路面の照り返しは光が 0 なら影の計算（pathToLamp。距離に比例して
    // 重い）を飛ばすので、ここで切ると遠くの路面のぶんがまるごと軽くなる
    float distance = length(v);
    if (distance >= LightRange) {
        return 0.0;
    }
    float rangeFade = 1.0 - smoothstep(LightRange * 0.7, LightRange, distance);
    float reach = L[0].w;
    float blocked = (1.0 - smoothstep(reach - 0.3, reach + 0.8, along)) * rangeFade;
    float tx = dot(v, L[2].xyz) / along;
    float ty = dot(v, L[3].xyz) / along;
    return pattern(tx, ty, soften) * blocked * L[1].w;
}

// 霧の光線と煙に使う向きのランプ。L[2].w は、路面を照らす光軸から下へ傾ける角度 [rad]
// （glTF の beam_head の Empty の向き。リトラが半目なら下を向く）。路面の照り返しと影は傾けない
// ——路面は点いたライトがいつも正面を照らし、角度で変わって見えるのは霧の中の光線だけ
mat4 tilted(mat4 L) {
    float angle = L[2].w;
    if (abs(angle) < 0.0005 || L[3].w > 0.5) {
        return L;
    }
    float c = cos(angle);
    float s = sin(angle);
    mat4 T = L;
    T[1].xyz = L[1].xyz * c - L[3].xyz * s;
    T[3].xyz = L[3].xyz * c + L[1].xyz * s;
    return T;
}

float shadowDistance(int index, ivec2 texel) {
    int tile = int(ShadowSize.y) / max(LampCount, 1);
    texel = clamp(texel, ivec2(0), ivec2(int(ShadowSize.x) - 1, tile - 1));
    vec2 encoded = texelFetch(ShadowSampler, ivec2(texel.x, texel.y + index * tile), 0).rg;
    return (encoded.r + encoded.g / 255.0) * SHADOW_DISTANCE;
}

// ランプ L（番号 index）から v だけ離れた点に光が届くか。0 で影、1 で届く。
// soft なら隣の 4 画素で縁をなめらかにする（路面用。光線と煙は 1 画素で足りる）
float shadow(int index, mat4 L, vec3 v, bool soft) {
    float along = dot(v, L[1].xyz);
    if (along <= 0.05) {
        return 1.0;
    }
    float tx = dot(v, L[2].xyz) / along;
    float ty = dot(v, L[3].xyz) / along;
    if (tx < TX_MIN || tx > TX_MAX || ty < TY_MIN || ty > TY_MAX) {
        return 1.0;
    }
    float distance = length(v);
    if (distance >= SHADOW_DISTANCE - 0.5) {
        return 1.0;
    }
    float bias = SHADOW_BIAS + SHADOW_BIAS_PER_METER * distance;
    float tile = ShadowSize.y / float(max(LampCount, 1));
    vec2 px = vec2((tx - TX_MIN) / (TX_MAX - TX_MIN) * ShadowSize.x,
                   (ty - TY_MIN) / (TY_MAX - TY_MIN) * tile);
    if (!soft) {
        return shadowDistance(index, ivec2(px)) + bias >= distance ? 1.0 : 0.0;
    }
    vec2 base = floor(px - 0.5);
    vec2 f = px - 0.5 - base;
    ivec2 b = ivec2(base);
    float s00 = shadowDistance(index, b) + bias >= distance ? 1.0 : 0.0;
    float s10 = shadowDistance(index, b + ivec2(1, 0)) + bias >= distance ? 1.0 : 0.0;
    float s01 = shadowDistance(index, b + ivec2(0, 1)) + bias >= distance ? 1.0 : 0.0;
    float s11 = shadowDistance(index, b + ivec2(1, 1)) + bias >= distance ? 1.0 : 0.0;
    return mix(mix(s00, s10, f.x), mix(s01, s11, f.x), f.y);
}

// 車だけの距離（CarSampler。headlight_caster が車のメッシュを描いたもの）
float carDistance(int index, ivec2 texel) {
    ivec2 tile = ivec2(CarLayout.yz);
    int cols = max(int(CarLayout.x), 1);
    texel = clamp(texel, ivec2(0), tile - 1);
    vec2 encoded = texelFetch(CarSampler, ivec2(index % cols, index / cols) * tile + texel, 0).rg;
    return (encoded.r + encoded.g / 255.0) * SHADOW_DISTANCE;
}

// 下向きの地図の範囲（headlight_caster.vsh と同じ値。片方だけ変えないこと）
const float GX_MAX = 64.0;
const float GY_MAX = 32.0;

// 半影: ランプの光る面の半径 [m]（実物より大きめ。見た目で決めた値）、縁の幅の上限 [m]、光線に沿う向きへ伸ばす倍率の上限
const float LAMP_RADIUS = 0.2;
const float PENUMBRA_MAX = 0.8;
const float PENUMBRA_STRETCH = 2.0;
// 円の中にむらなく散らした 16 点
const vec2 POISSON[16] = vec2[16](
        vec2(-0.9420, -0.3991), vec2(0.9456, -0.7689), vec2(-0.0942, -0.9294), vec2(0.3450, 0.2939),
        vec2(-0.9159, 0.4577), vec2(-0.8154, -0.8791), vec2(-0.3828, 0.2768), vec2(0.9748, 0.7565),
        vec2(0.4432, -0.9751), vec2(0.5374, -0.4737), vec2(-0.2650, -0.4189), vec2(0.7920, 0.1909),
        vec2(-0.2419, 0.9971), vec2(-0.8141, 0.9144), vec2(0.1998, 0.7864), vec2(0.1438, -0.1410));

float groundDistance(int index, ivec2 texel) {
    int cols = max(int(GroundLayout.x), 1);
    int tile = int(GroundLayout.y);
    texel = clamp(texel, ivec2(0), ivec2(tile - 1));
    vec2 encoded = texelFetch(GroundSampler, ivec2(index % cols, index / cols) * tile + texel, 0).rg;
    return (encoded.r + encoded.g / 255.0) * SHADOW_DISTANCE;
}

// ランプ L（番号 index）から v だけ離れた<b>面の上の点</b>が、他の車のメッシュの影に入っていないか。0 で影、1 で届く。
//
// 路面はブロックの影に地図を使わない（下の pathToLamp）が、車の影は地図で足りる——縞（シャドウアクネ）は
// 「照らされる面そのものが地図に入っている」ときに出るもので、車だけの地図に路面は入っていない。
// 車の面そのものは入っているので、extra（carSelfBias）でその車の大きさぶん手前を見逃す
// ぼかしの数え直しに読む点の数。画素ごとに並びを回すので、少ないとざらつく（16 点・ならし無しでは
// 「ガビガビ」に見えた。2026-12-28）。点を増やし、1 点ごとに 4 画素をならして比べる
const int FILTER_TAPS = 32;

// 円の中に渦巻き状にむらなく並べた点（k 番目）。turn は画素ごとの回し角
vec2 vogel(int k, float turn) {
    float r = sqrt((float(k) + 0.5) / float(FILTER_TAPS));
    float a = float(k) * 2.3999632 + turn;
    return vec2(cos(a), sin(a)) * r;
}

// 地図の 1 点を、周りの 4 画素をならして比べる（0 で影、1 で届く）
float groundLit(int index, vec2 px, float bias, float distance) {
    vec2 base = floor(px - 0.5);
    vec2 f = px - 0.5 - base;
    ivec2 b = ivec2(base);
    float s00 = groundDistance(index, b) + bias >= distance ? 1.0 : 0.0;
    float s10 = groundDistance(index, b + ivec2(1, 0)) + bias >= distance ? 1.0 : 0.0;
    float s01 = groundDistance(index, b + ivec2(0, 1)) + bias >= distance ? 1.0 : 0.0;
    float s11 = groundDistance(index, b + ivec2(1, 1)) + bias >= distance ? 1.0 : 0.0;
    return mix(mix(s00, s10, f.x), mix(s01, s11, f.x), f.y);
}

float carLit(int index, vec2 px, float bias, float distance) {
    vec2 base = floor(px - 0.5);
    vec2 f = px - 0.5 - base;
    ivec2 b = ivec2(base);
    float s00 = carDistance(index, b) + bias >= distance ? 1.0 : 0.0;
    float s10 = carDistance(index, b + ivec2(1, 0)) + bias >= distance ? 1.0 : 0.0;
    float s01 = carDistance(index, b + ivec2(0, 1)) + bias >= distance ? 1.0 : 0.0;
    float s11 = carDistance(index, b + ivec2(1, 1)) + bias >= distance ? 1.0 : 0.0;
    return mix(mix(s00, s10, f.x), mix(s01, s11, f.x), f.y);
}

// soft は縁のぼけ具合（0 でぼかさない）。<b>ぼかすのは上を向いた地面だけ</b>——ぼかしの幅は「水平な面の上で
// 1 画素が何 m か」から決めているので、車の面や壁（ランプと同じくらいの高さの点）では幅が何十画素にもなり、
// まるで別の向きの光線を読んで、ギザギザと点々の偽の影が出た（2026-12-28）
//
// level = 上を向いた地面か。地面は下向きの地図で見る。それ以外（車の面・壁）は光軸の向きの地図で見て、
// ぼかしの幅は「光線に垂直な幅 ÷ 距離」＝正接から画素数に直す（こちらは面の向きに依らない）
//
// slope = 車・エンティティの面なら、面の寝かた（入射角の正接）。それ以外は 0。車の面は自分も地図に入っているので、
// ぼかしで離れた画素を読むと「同じ面の、少しランプ寄りの所」が手前にあるように見えて、自分を遮るものに数えてしまう
// （面いっぱいに織り目のようなざらつきが出た。2026-12-28）。読む点が離れるほど、面の傾きぶんだけ余裕を足す
float carShadow(int index, mat4 L, vec3 v, float extra, float soft, bool level, float slope) {
    float along = dot(v, L[1].xyz);
    if (along <= 0.05) {
        return 1.0;
    }
    float tx = dot(v, L[2].xyz) / along;
    float ty = dot(v, L[3].xyz) / along;
    if (tx < TX_MIN || tx > TX_MAX || ty < TY_MIN || ty > TY_MAX) {
        return 1.0;
    }
    float distance = length(v);
    if (distance >= SHADOW_DISTANCE - 0.5) {
        return 1.0;
    }
    float bias = SHADOW_BIAS + SHADOW_BIAS_PER_METER * distance + extra;
    // ランプより低い点は下向きの地図で見る。路面の上で画素が均等なので、遠くの影が段々にならない
    // （光軸の向きの地図は縦 1 画素が 10m 先の路面で約 0.8m、20m 先で約 3m に伸びる）
    float below = -dot(v, L[3].xyz);
    if (level && below > 0.02) {
        float gx = along / below;
        float gy = dot(v, L[2].xyz) / below;
        if (gx < GX_MAX && abs(gy) < GY_MAX) {
            vec2 gpx = vec2(gx / GX_MAX, gy / GY_MAX * 0.5 + 0.5) * GroundLayout.y;
            // 半影。ランプは点ではなく大きさのある面なので、影の縁は遮るものから離れるほどぼける。
            // まず周りで「遮っているものまでの距離」の平均を取り、そこから縁の幅を決めて、その幅で数え直す（PCSS）。
            // 地図の 1 画素は水平な面の上で metre [m]。路面はかすめて照らされるので、光線に沿う向きへは幅を伸ばす
            float metre = GX_MAX / GroundLayout.y * below;
            vec2 radial = normalize(vec2(gx, gy) + vec2(1.0e-4, 0.0));
            vec2 side = vec2(-radial.y, radial.x);
            float stretch = clamp(distance / below, 1.0, PENUMBRA_STRETCH);
            float search = max(PENUMBRA_MAX / metre, 1.5);
            // 16 点の並びを画素ごとに回す。回さないと、どの画素も同じ 16 か所を読むので、影の縁が 16 枚の
            // ずれた写しになって櫛の歯のような筋が出る（2026-12-28）。回せば筋は細かいざらつきに変わる
            float turn = 6.2831853 * fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
            mat2 spin = mat2(cos(turn), sin(turn), -sin(turn), cos(turn));
            float blockerSum = 0.0;
            float blockers = 0.0;
            // ぼかさない設定なら探さない（下の 4 点へ）
            for (int k = 0; k < (soft > 0.001 ? 16 : 0); k++) {
                vec2 q = spin * POISSON[k];
                vec2 o = (side * q.x + radial * (q.y * stretch)) * search;
                float d = groundDistance(index, ivec2(floor(gpx + o)));
                if (d + bias < distance) {
                    blockerSum += d;
                    blockers += 1.0;
                }
            }
            if (soft > 0.001 && blockers < 0.5) {
                return 1.0;
            }
            if (blockers > 15.5) {
                return 0.0;
            }
            float blocker = blockerSum / max(blockers, 1.0);
            float radius = min(LAMP_RADIUS * soft * (distance - blocker) / max(blocker, 0.5), PENUMBRA_MAX)
                    / metre;
            if (radius >= 1.0) {
                float lit = 0.0;
                for (int k = 0; k < FILTER_TAPS; k++) {
                    vec2 q = vogel(k, turn);
                    vec2 o = (side * q.x + radial * (q.y * stretch)) * radius;
                    lit += groundLit(index, gpx + o, bias, distance);
                }
                return lit / float(FILTER_TAPS);
            }
            // 縁の幅が 1 画素に満たない（遮るもののすぐ後ろ）なら、4 点をならすだけ
            vec2 gbase = floor(gpx - 0.5);
            vec2 gf = gpx - 0.5 - gbase;
            ivec2 gb = ivec2(gbase);
            float g00 = groundDistance(index, gb) + bias >= distance ? 1.0 : 0.0;
            float g10 = groundDistance(index, gb + ivec2(1, 0)) + bias >= distance ? 1.0 : 0.0;
            float g01 = groundDistance(index, gb + ivec2(0, 1)) + bias >= distance ? 1.0 : 0.0;
            float g11 = groundDistance(index, gb + ivec2(1, 1)) + bias >= distance ? 1.0 : 0.0;
            return mix(mix(g00, g10, gf.x), mix(g01, g11, gf.x), gf.y);
        }
    }
    vec2 px = vec2((tx - TX_MIN) / (TX_MAX - TX_MIN), (ty - TY_MIN) / (TY_MAX - TY_MIN)) * CarLayout.yz;
    if (!level && soft > 0.001) {
        // 車の面・壁の半影。考え方は下向きの地図と同じ（遮るものまでの距離の平均 → 縁の幅 → 数え直す）
        float perPixel = (TX_MAX - TX_MIN) / CarLayout.y * distance; // 1 画素が受ける点のところで何 m か
        float search = clamp(PENUMBRA_MAX / perPixel, 1.5, 24.0);
        float turn = 6.2831853 * fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
        mat2 spin = mat2(cos(turn), sin(turn), -sin(turn), cos(turn));
        float blockerSum = 0.0;
        float blockers = 0.0;
        for (int k = 0; k < 16; k++) {
            vec2 o = spin * POISSON[k] * search;
            float d = carDistance(index, ivec2(floor(px + o)));
            if (d + bias + (length(o) + 1.0) * perPixel * slope < distance) {
                blockerSum += d;
                blockers += 1.0;
            }
        }
        if (blockers < 0.5) {
            return 1.0;
        }
        float blocker = blockerSum / blockers;
        float radius = min(LAMP_RADIUS * soft * (distance - blocker) / max(blocker, 0.5), PENUMBRA_MAX) / perPixel;
        if (radius >= 1.0) {
            float lit = 0.0;
            for (int k = 0; k < FILTER_TAPS; k++) {
                vec2 o = vogel(k, turn) * radius;
                lit += carLit(index, px + o, bias + (length(o) + 1.0) * perPixel * slope, distance);
            }
            return lit / float(FILTER_TAPS);
        }
    }
    vec2 base = floor(px - 0.5);
    vec2 f = px - 0.5 - base;
    ivec2 b = ivec2(base);
    float s00 = carDistance(index, b) + bias >= distance ? 1.0 : 0.0;
    float s10 = carDistance(index, b + ivec2(1, 0)) + bias >= distance ? 1.0 : 0.0;
    float s01 = carDistance(index, b + ivec2(0, 1)) + bias >= distance ? 1.0 : 0.0;
    float s11 = carDistance(index, b + ivec2(1, 1)) + bias >= distance ? 1.0 : 0.0;
    return mix(mix(s00, s10, f.x), mix(s01, s11, f.x), f.y);
}

// 点 p（面の向き n）が車・エンティティの面なら 1、そうでなければ 0。
//
// 車の面は自分自身が地図に入っているので、そのまま比べると自分の影で縞になる（屋根やボンネットは
// ランプからほぼ真横に見える）。車の面では、面の傾きに応じた余裕（main の selfExtra）を足して比べる。
// 以前は「その車の大きさぶん」の余裕を足して自分の影を丸ごと見逃していたが、それだと<b>車体に遮られるはずの
// 車内（内装）まで照らされた</b>（2026-12-28）。
// 車の面かどうかは車体の箱（少し広げる。タイヤは箱の下へはみ出す）で見る。
// <b>箱の床より下で上を向いた面は地面</b>なので除く（除かないと車の下の路面にその車の影が落ちない）
const float CAR_SURFACE_MARGIN = 0.3;

int carCount();

float carSelfBias(vec3 p, vec3 n) {
    int count = carCount();
    float bias = 0.0;
    for (int j = 0; j < count; j++) {
        vec4 c = texelFetch(LampSampler, ivec2(4, j), 0);
        float radius = abs(c.w);
        vec3 d = p - c.xyz;
        float reach = radius + CAR_SURFACE_MARGIN * 2.0;
        if (dot(d, d) > reach * reach) {
            continue;
        }
        vec4 ax = texelFetch(LampSampler, ivec2(5, j), 0);
        vec4 ay = texelFetch(LampSampler, ivec2(6, j), 0);
        vec4 az = texelFetch(LampSampler, ivec2(7, j), 0);
        vec3 o = vec3(dot(d, ax.xyz), dot(d, ay.xyz), dot(d, az.xyz));
        if (any(greaterThan(abs(o), vec3(ax.w, ay.w, az.w) + CAR_SURFACE_MARGIN))) {
            continue;
        }
        if (o.y < -ay.w + 0.05 && dot(n, ay.xyz) > 0.9) {
            continue;
        }
        bias = 1.0;
    }
    return bias;
}

// ---- 路面の影：画素ごとに光線で辿る ----
//
// <b>路面に距離の地図を使ってはいけない。</b>遠くの路面はランプからほぼ真横（1〜2 度）で
// 光を受けるので、地図の 1 画素が奥行き数 m ぶんの路面にまたがる。距離を比べると画素の
// 行ごとに当たった・当たらないが入れ替わり、<b>路面に横縞が出た</b>（シャドウアクネ）。
// 点からランプへ直接辿れば、比べる地図が無いので縞は原理的に出ない。
// 光線と煙は空中の点なのでこの問題は無く、安い地図のままでよい。
// 以下の格子の読み方は headlight_shadow.fsh と同じ。片方だけ変えないこと

int wrapGrid(int v, int n) {
    int m = v - (v / n) * n;
    return m < 0 ? m + n : m;
}

// ブロックが光を遮る箱の、ブロック内での下端（xyz）と上端（xyz）。遮らなければ上端 ≦ 下端。
// 詰め方は HeadlightShadows#occlusion
void occluderBox(ivec3 local, out vec3 lo, out vec3 hi) {
    lo = vec3(0.0);
    hi = vec3(0.0);
    int n = int(GridSize.x);
    int ny = int(GridSize.y);
    if (local.x < -n / 2 || local.x >= n / 2 || local.z < -n / 2 || local.z >= n / 2
            || local.y < -ny / 2 || local.y >= ny / 2) {
        return;
    }
    ivec3 world = local + ivec3(CameraBlock);
    ivec2 texel = ivec2(wrapGrid(world.x, n) + wrapGrid(world.y, ny) * n, wrapGrid(world.z, n));
    vec4 v = texelFetch(VoxelSampler, texel, 0);
    int bx = int(v.b * 255.0 + 0.5);
    int bz = int(v.a * 255.0 + 0.5);
    lo = vec3(float(bx / 16) / 16.0, v.r, float(bz / 16) / 16.0);
    hi = vec3(float(bx - (bx / 16) * 16 + 1) / 16.0, v.g, float(bz - (bz / 16) * 16 + 1) / 16.0);
}

// 光線が t0..t1 でブロック cell を通るとき、遮る箱に入る距離。入らなければ -1
float boxHit(ivec3 cell, vec3 origin, vec3 invDir, float t0, float t1) {
    vec3 lo;
    vec3 hi;
    occluderBox(cell, lo, hi);
    if (hi.y <= lo.y) {
        return -1.0;
    }
    vec3 a = (vec3(cell) + lo - origin) * invDir;
    vec3 b = (vec3(cell) + hi - origin) * invDir;
    vec3 near = min(a, b);
    vec3 far = max(a, b);
    float enter = max(max(near.x, near.y), max(near.z, t0));
    float exit = min(min(far.x, far.y), min(far.z, t1));
    return enter <= exit ? enter : -1.0;
}

// 向きの逆数（成分が 0 でも割り算で飛ばさない）
vec3 inverseDir(vec3 dir) {
    return vec3(
            1.0 / (abs(dir.x) > 1.0e-6 ? dir.x : 1.0e-6),
            1.0 / (abs(dir.y) > 1.0e-6 ? dir.y : 1.0e-6),
            1.0 / (abs(dir.z) > 1.0e-6 ? dir.z : 1.0e-6));
}

// ---- 車体の箱（core の LightOccluders） ----
//
// <b>ブロックの格子に車は無い。</b>格子だけを見ていた頃は、車に当たった光が車体を照らしたうえで
// 突き抜け、奥の路面や壁まで照らしていた。車体を囲む箱（向きつき）を LampSampler の右側で受け取る:
// 1 行 = 1 台（ランプの行とは無関係）。画素 4 = 中心（カメラ基準）と包む球の半径、画素 5〜7 = 軸と半分の長さ、
// 画素 8 = r: その行のランプを持つ車の番号（無ければ -1）、g: 箱の数（0 行目だけ読む）
// <b>箱で遮るのは代用。</b>ふだんは車のメッシュそのものを距離の地図へ描いて影にする（headlight_caster）。
// メッシュを GPU に置いていない車（設定で切った・OptiFine）だけ、この箱が遮る
// 読み方は headlight_shadow.fsh と同じ。片方だけ変えないこと
// 出発点がこれより内側なら、その箱は見ない [m]（箱の面ちょうどにある車体の面を、自分の箱で影にしない）
const float CAR_SELF_MARGIN = 0.05;

int carCount() {
    return int(texelFetch(LampSampler, ivec2(8, 0), 0).g + 0.5);
}

// 影を落とす設定（Ctrl+L）。0 行目の画素 8 の b = ブロック、a = エンティティ（車）で、1 なら落とさない。
// 距離の地図は描く側（headlight_shadow.fsh・Java）が設定どおりに作るので、霧の光線と煙はそのままでよい。
// 路面だけ、ここを見て影の計算を飛ばす
bool blockShadowsOn() {
    return texelFetch(LampSampler, ivec2(8, 0), 0).b < 0.5;
}

bool entityShadowsOn() {
    return texelFetch(LampSampler, ivec2(8, 0), 0).a < 0.5;
}

int lampOwner(int i) {
    return int(floor(texelFetch(LampSampler, ivec2(8, i), 0).r + 0.5));
}

// from（カメラ基準）から dir（長さ 1）へ minT..maxT のあいだに、車体の箱へ入る距離。入らなければ -1。
// 見ない箱: owner の車（ランプは自分の車体の中にある）と、from を中に含む車（照らされている車そのもの。
// 見ると車体の面が自分の箱で影になる）
float carHit(vec3 from, vec3 dir, float minT, float maxT, int owner) {
    int n = carCount();
    float best = -1.0;
    for (int j = 0; j < n; j++) {
        if (j == owner) {
            continue;
        }
        // まず包む球で弾く（ほとんどの線はここで終わる）
        vec4 c = texelFetch(LampSampler, ivec2(4, j), 0);
        // 半径が負の車は、メッシュそのものが距離の地図に描かれている（headlight_caster）。箱では遮らない
        if (c.w <= 0.0) {
            continue;
        }
        vec3 oc = c.xyz - from;
        vec3 off = oc - dir * clamp(dot(oc, dir), 0.0, maxT);
        if (dot(off, off) > c.w * c.w) {
            continue;
        }
        vec4 ax = texelFetch(LampSampler, ivec2(5, j), 0);
        vec4 ay = texelFetch(LampSampler, ivec2(6, j), 0);
        vec4 az = texelFetch(LampSampler, ivec2(7, j), 0);
        vec3 ext = vec3(ax.w, ay.w, az.w);
        // 箱の座標での出発点と向き
        vec3 o = -vec3(dot(oc, ax.xyz), dot(oc, ay.xyz), dot(oc, az.xyz));
        if (all(lessThan(abs(o), ext + CAR_SELF_MARGIN))) {
            continue;
        }
        vec3 inv = inverseDir(vec3(dot(dir, ax.xyz), dot(dir, ay.xyz), dot(dir, az.xyz)));
        vec3 a = (-ext - o) * inv;
        vec3 b = (ext - o) * inv;
        vec3 tn = min(a, b);
        vec3 tf = max(a, b);
        float enter = max(max(tn.x, tn.y), max(tn.z, minT));
        float exit = min(min(tf.x, tf.y), min(tf.z, maxT));
        if (enter <= exit && (best < 0.0 || enter < best)) {
            best = enter;
        }
    }
    return best;
}

// 面上の点 p（法線 n）からランプまでの間に、光を遮るブロックが無いか
float pathToLamp(vec3 p, vec3 n, vec3 lampPos) {
    vec3 toLamp = lampPos - p;
    float length_ = length(toLamp);
    vec3 dir = toLamp / length_;
    // 面から少し浮かせて始める（自分の載っているブロックを遮りと読まない）
    vec3 origin = CameraFrac + p + n * 0.03;
    // ランプのすぐ手前は見ない（ランプが車体の近くのブロックに掛かっていても影にしない）
    float end = length_ - 0.3;
    ivec3 cell = ivec3(floor(origin));
    ivec3 stepDir = ivec3(sign(dir));
    vec3 inv = 1.0 / max(abs(dir), vec3(1.0e-6));
    vec3 invDir = inverseDir(dir);
    vec3 next = vec3(
            (dir.x > 0.0 ? float(cell.x) + 1.0 - origin.x : origin.x - float(cell.x)) * inv.x,
            (dir.y > 0.0 ? float(cell.y) + 1.0 - origin.y : origin.y - float(cell.y)) * inv.y,
            (dir.z > 0.0 ? float(cell.z) + 1.0 - origin.z : origin.z - float(cell.z)) * inv.z);
    float t = 0.0;
    // <b>出発したブロックは見ない。</b>格子は横方向を 1 ブロックいっぱいとして持つので、
    // 柱や塀（ブロックの中ほどに面がある）では、面から浮かせてもまだ自分のブロックの中にいる。
    // 見てしまうと自分で自分を影にして、<b>柱が「ブロックの境目にある面だけ」まだらに光った</b>
    ivec3 start = cell;
    // 歩数の上限。格子が最小（届く距離 96m 以下）なら以前と同じ 160。遠くまで照らすときは広げる
    int steps = GridSize.x > 96.5 ? 420 : 160;
    for (int i = 0; i < steps; i++) {
        float tExit = min(min(next.x, min(next.y, next.z)), end);
        if (cell != start && boxHit(cell, origin, invDir, t, tExit) >= 0.0) {
            return 0.0;
        }
        t = tExit;
        if (t >= end) {
            return 1.0;
        }
        if (next.x <= next.y && next.x <= next.z) {
            cell.x += stepDir.x;
            next.x += inv.x;
        } else if (next.y <= next.z) {
            cell.y += stepDir.y;
            next.y += inv.y;
        } else {
            cell.z += stepDir.z;
            next.z += inv.z;
        }
    }
    return 1.0;
}

vec3 reconstruct(vec2 uv) {
    float depth = texture(DepthSampler, uv).r;
    vec4 clip = vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 world = InvViewProj * clip;
    return world.xyz / world.w;
}

// 深度から組み立てた点 p を、視線上の<b>本当のブロックの面</b>へ置き直す。当たれば n も面の向きにして true。
//
// <b>シェーダーパックは TAA のために深度を毎フレーム半画素ずらして描く</b>（パックの頂点シェーダーの中で
// ずらすので、こちらの射影には入っていない）。水平に近い視線では半画素で奥行きが数十 cm〜1m 変わるので、
// 組み立てた点が路面の上へ浮いたり下へ潜ったりする。潜った点は足元のブロックに遮られて影になり、
// <b>照らされた路面の縁や遠くが毎フレームざわついた</b>（視点を水平にするほどひどい）。
// 視線を格子で辿って面との交点を取れば、ずれは「どの面が見えているか」の半画素ぶんだけになる。
// 辿る幅（margin）は隣の画素との奥行きの差から決めるので、正面を向いた面（車体など）ではほとんど
// 辿らず、手前のブロックを拾わない。格子に無いもの（車・人）は当たらないので元のまま
bool refineSurface(inout vec3 p, inout vec3 n, float margin) {
    float dist = length(p);
    if (dist < 1.0e-3 || margin <= 0.0) {
        return false;
    }
    vec3 dir = p / dist;
    float t = max(dist - margin, 0.0);
    float end = dist + margin;
    vec3 origin = CameraFrac;
    vec3 start = origin + dir * t;
    ivec3 cell = ivec3(floor(start));
    ivec3 stepDir = ivec3(sign(dir));
    vec3 inv = 1.0 / max(abs(dir), vec3(1.0e-6));
    vec3 invDir = inverseDir(dir);
    vec3 next = vec3(
            (dir.x > 0.0 ? float(cell.x) + 1.0 - start.x : start.x - float(cell.x)) * inv.x,
            (dir.y > 0.0 ? float(cell.y) + 1.0 - start.y : start.y - float(cell.y)) * inv.y,
            (dir.z > 0.0 ? float(cell.z) + 1.0 - start.z : start.z - float(cell.z)) * inv.z) + t;
    for (int i = 0; i < REFINE_STEPS; i++) {
        float tExit = min(min(next.x, min(next.y, next.z)), end);
        vec3 lo;
        vec3 hi;
        occluderBox(cell, lo, hi);
        if (hi.y > lo.y) {
            vec3 a = (vec3(cell) + lo - origin) * invDir;
            vec3 b = (vec3(cell) + hi - origin) * invDir;
            vec3 near = min(a, b);
            vec3 far = max(a, b);
            float enter = max(near.x, max(near.y, near.z));
            float exit = min(far.x, min(far.y, far.z));
            if (enter <= exit && exit >= t && enter <= tExit) {
                // 辿り始めがもう箱の中なら、どの面か分からないので元のまま
                if (enter < t) {
                    return false;
                }
                p = dir * enter;
                n = near.x >= near.y && near.x >= near.z ? vec3(-sign(dir.x), 0.0, 0.0)
                        : near.y >= near.z ? vec3(0.0, -sign(dir.y), 0.0)
                        : vec3(0.0, 0.0, -sign(dir.z));
                return true;
            }
        }
        t = tExit;
        if (t >= end) {
            return false;
        }
        if (next.x <= next.y && next.x <= next.z) {
            cell.x += stepDir.x;
            next.x += inv.x;
        } else if (next.y <= next.z) {
            cell.y += stepDir.y;
            next.y += inv.y;
        } else {
            cell.z += stepDir.z;
            next.z += inv.z;
        }
    }
    return false;
}

// 隣の画素との奥行きの差（近い方）。半画素のずれでどれだけ奥行きが動きうるかの目安
float depthSpread(vec3 p, vec2 uv) {
    vec2 px = 1.0 / ScreenSize;
    float dist = length(p);
    float dx = min(abs(length(reconstruct(uv + vec2(px.x, 0.0))) - dist),
            abs(length(reconstruct(uv - vec2(px.x, 0.0))) - dist));
    float dy = min(abs(length(reconstruct(uv + vec2(0.0, px.y))) - dist),
            abs(length(reconstruct(uv - vec2(0.0, px.y))) - dist));
    return max(dx, dy);
}

// 面の向き（深度から出したそのまま）。隣の画素のうち<b>近い方</b>と差を取るので、物の縁で向きが壊れにくい
vec3 rawNormal(vec3 p, vec2 uv) {
    vec2 px = 1.0 / ScreenSize;
    vec3 right = reconstruct(uv + vec2(px.x, 0.0)) - p;
    vec3 left = p - reconstruct(uv - vec2(px.x, 0.0));
    vec3 up = reconstruct(uv + vec2(0.0, px.y)) - p;
    vec3 down = p - reconstruct(uv - vec2(0.0, px.y));
    vec3 dx = dot(right, right) < dot(left, left) ? right : left;
    vec3 dy = dot(up, up) < dot(down, down) ? up : down;
    vec3 n = normalize(cross(dx, dy));
    // カメラの方を向かせる
    return dot(n, p) > 0.0 ? -n : n;
}

// 面の向き。ブロックの面のために軸へ揃える（下）
vec3 surfaceNormal(vec3 p, vec2 uv) {
    vec2 px = 1.0 / ScreenSize;
    vec3 right = reconstruct(uv + vec2(px.x, 0.0)) - p;
    vec3 left = p - reconstruct(uv - vec2(px.x, 0.0));
    vec3 up = reconstruct(uv + vec2(0.0, px.y)) - p;
    vec3 down = p - reconstruct(uv - vec2(0.0, px.y));
    vec3 dx = dot(right, right) < dot(left, left) ? right : left;
    vec3 dy = dot(up, up) < dot(down, down) ? up : down;
    vec3 n = normalize(cross(dx, dy));
    // カメラの方を向かせる
    n = dot(n, p) > 0.0 ? -n : n;
    // <b>軸に近ければ軸へ揃える。</b>深度は刻みが粗いので、隣の画素との差から出した向きは
    // 平らな地面でも段々に揺れ、光の当たり方が縞（波・ジャギー）になって見えた
    // （上から見下ろして少し傾けたときに目立つ）。ブロックの面はどれも軸に沿っているので、
    // 揃えれば誤差が消える。車や人の斜めの面は揃わない角度なのでそのまま
    vec3 a = abs(n);
    float largest = max(a.x, max(a.y, a.z));
    // <b>揃える・揃えないをきっぱり切り替えない。</b>車の面がちょうど境の角度だと、向きの揺れで画素ごとに
    // 揃ったり揃わなかったりして、面に点々の模様が出た（BMW M4 のヘッドライトの上。2026-12-28）。
    // 境の手前から少しずつ寄せる
    if (largest > AXIS_SNAP) {
        vec3 axis = a.y >= largest ? vec3(0.0, sign(n.y), 0.0)
                : a.x >= largest ? vec3(sign(n.x), 0.0, 0.0)
                : vec3(0.0, 0.0, sign(n.z));
        n = normalize(mix(n, axis, smoothstep(AXIS_SNAP, AXIS_SNAP + (1.0 - AXIS_SNAP) * 0.5, largest)));
    }
    return n;
}

float phase(float cosTheta) {
    float g2 = PHASE_G * PHASE_G;
    return (1.0 - g2) / pow(1.0 + g2 - 2.0 * PHASE_G * cosTheta, 1.5);
}

// 画素ごとにずらす刻みの出だし。刻みの縞をざらつきに変える
float interleavedGradientNoise(vec2 pixel) {
    return fract(52.9829189 * fract(dot(pixel, vec2(0.06711056, 0.00583715))));
}

vec3 reconstructFrom(float depth, vec2 uv) {
    vec4 clip = vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 world = InvViewProj * clip;
    return world.xyz / world.w;
}

float luma(vec3 c) {
    return dot(c, vec3(0.299, 0.587, 0.114));
}

// 画面全体の色かぶり（明るさ 1 に揃えた平均色）。空は月明かりの色ではないので除く
vec3 ambientTint() {
    vec3 sum = vec3(0.0);
    for (int y = 0; y < PACK_TINT_GRID; y++) {
        for (int x = 0; x < PACK_TINT_GRID; x++) {
            vec2 uv = (vec2(x, y) + 0.5) / float(PACK_TINT_GRID);
            if (texture(DepthSampler, uv).r < 1.0) {
                sum += texture(SolidSampler, uv).rgb;
            }
        }
    }
    float l = luma(sum);
    // 真っ暗・空だけのときは色かぶり無し
    return l > 1.0e-4 ? clamp(sum / l, vec3(0.25), vec3(4.0)) : vec3(1.0);
}

// 段 1 が書いた路面の明るさを、周りの 5×5 画素とならして読む。p・n はこの画素の面の点と向き。
// ならす相手は<b>同じ平面の上にある画素だけ</b>（p を通る n の面からの離れで見る）。奥行きの差で見ると、
// かすめて見る路面では隣の画素でも奥行きが大きく違うので、ならせなくなる
float denoisedLit(vec3 p, vec3 n) {
    float tolerance = 0.03 + 0.02 * length(p);
    float sum = 0.0;
    float weight = 0.0;
    for (int dy = -2; dy <= 2; dy++) {
        for (int dx = -2; dx <= 2; dx++) {
            vec2 uv = texCoord + vec2(float(dx), float(dy)) / ScreenSize;
            if (abs(dot(reconstruct(uv) - p, n)) > tolerance) {
                continue;
            }
            vec2 stored = texture(IlluminanceSampler, uv).rg;
            sum += stored.r + stored.g / 255.0;
            weight += 1.0;
        }
    }
    if (weight < 0.5) {
        vec2 stored = texture(IlluminanceSampler, texCoord).rg;
        return stored.r + stored.g / 255.0;
    }
    return sum / weight;
}

void main() {
    vec3 scene = texture(SceneSampler, texCoord).rgb;
    vec3 solidColor = texture(SolidSampler, texCoord).rgb;
    float depth = texture(DepthSampler, texCoord).r;
    float finalDepth = texture(FinalDepthSampler, texCoord).r;
    vec3 color = scene;

    // 粒がこの画素の手前にあるか。あれば、粒が足した色と、粒のある位置
    // パックを使っている間は粒の前後の絵が取れない（主画面の生の枠は使われていない）ので煙は照らさない
    bool particle = PackMode < 0.5 && finalDepth < depth - 1.0e-6;
    vec3 particleAdded = particle ? max(scene - solidColor, vec3(0.0)) : vec3(0.0);
    float coverage = particle
            ? min(SMOKE_COVERAGE_MAX, luma(abs(scene - solidColor)) * SMOKE_COVERAGE_GAIN)
            : 0.0;
    float particleDistance = particle ? length(reconstructFrom(finalDepth, texCoord)) : 1.0e9;

    vec3 surface = reconstruct(texCoord);
    bool sky = depth >= 1.0;
    vec3 rayDir = normalize(surface);
    float surfaceDistance = sky ? SKY_DISTANCE : length(surface);

    // ---- 路面の照り返し ----
    if (!sky && (PackMode < 1.5 || PackMode > 2.5)) {
        vec3 n = surfaceNormal(surface, texCoord);
        // パック使用中だけ（TAA のずれ）。パック無しの見た目は変えない
        bool blockShadows = blockShadowsOn();
        bool carShadows = entityShadowsOn();
        if (PackMode > 0.5 && blockShadows) {
            refineSurface(surface, n, REFINE_MARGIN_SCALE * depthSpread(surface, texCoord) + REFINE_MARGIN_MIN);
        }
        float illuminance = 0.0;
        // これより弱い光（1 灯ぶん）は画面の色を 1 段も動かさない。<b>影を調べるのは、照らされた点からランプまで
        // 格子を 1 マスずつ辿る</b>ので、ランプから遠い点ほど高くつく（100m 先で 100 歩以上 × 灯数）。光の届く端に
        // 立つと画面じゅうがそういう点になり、見えない光のために fps が落ちた（2026-12-28）。
        // 露光後の明るさ lit' = (照度 × EXPOSURE_GAIN)^EXPOSURE_GAMMA が、色の 1 段 ÷ 明るさのつまみ より小さいもの
        float faint = pow(0.004 / max(SurfaceGain, 1.0), 1.0 / EXPOSURE_GAMMA) / EXPOSURE_GAIN;
        float selfBias = carShadows && Stage < 1.5 ? carSelfBias(surface, n) : 0.0;
        // 段 2 では数えない（段 1 が数えたものを読む）
        if (selfBias > 0.5) {
            // 車・エンティティの面は軸へ揃えない（斜めの面を水平や垂直に倒すと、光の当たり方が変わってしまう）
            n = rawNormal(surface, texCoord);
        }
        for (int i = 0; i < (Stage < 1.5 ? LampCount : 0); i++) {
            mat4 L = lamp(i);
            vec3 v = surface - L[0].xyz;
            float dist2 = dot(v, v);
            if (dist2 < 0.01) {
                continue;
            }
            float cosIncidence = -dot(v, n) * inversesqrt(dist2);
            if (cosIncidence <= 0.0) {
                continue;
            }
            float lit = emitted(L, v, 1.0);
            // 見えないほど弱い光は、影を調べる前に捨てる（faint は下）
            if (lit * cosIncidence <= faint * dist2) {
                continue;
            }
            float open = 1.0;
            if (carShadows) {
                // 途中に他の車の車体があれば届かない。安いので、ブロックの格子を辿る前に見る
                vec3 start = surface + n * 0.03;
                vec3 toLamp = L[0].xyz - start;
                float lampDistance = length(toLamp);
                if (carHit(start, toLamp / lampDistance, 0.0, lampDistance, lampOwner(i)) >= 0.0) {
                    continue;
                }
                // 他の車のメッシュの影（距離の地図の車だけのぶん）。ナンバー灯は届く距離が短いので見ない
                // 車の面は自分も地図に入っているので、そのまま比べると自分の影で縞になる。距離の余裕を大きく取って
                // 避けると、光がほぼ真横から当たる面（ダッシュボードの上など）で余裕が 1m にもなり、<b>車体の奥の車内へ
                // 光が漏れた</b>（2026-12-28）。代わりに<b>比べる点を面から法線の向きへ少し浮かせる</b>（地図の 1 画素ぶん
                // ≒ 距離 × 0.8cm に、面の寝かたを掛ける）。浮かせた点は外板なら外板の手前、車内なら車内のままなので、
                // 余裕は小さくて済む（0.12m + 距離 × 0.5cm）
                vec3 shadowPoint = v;
                float selfExtra = 0.0;
                if (selfBias > 0.5) {
                    float lampDistance1 = sqrt(dist2);
                    float lean = sqrt(max(1.0 - cosIncidence * cosIncidence, 0.0));
                    // 地図が 4 倍細かくなったので、浮かせる量も小さくした（以前は 0.008 × 距離 + 0.02）
                    shadowPoint = v + n * min((0.003 * lampDistance1 + 0.01) * lean + 0.01, 0.12);
                    selfExtra = -0.015 * lampDistance1;
                }
                open = L[3].w > 0.5 ? 1.0 : carShadow(i, L, shadowPoint, selfExtra,
                        ShadowSoftness, selfBias < 0.5 && n.y > 0.7,
                        selfBias > 0.5 ? min(sqrt(max(1.0 - cosIncidence * cosIncidence, 0.0))
                                / max(cosIncidence, 0.2), 5.0) : 0.0);
                if (open <= 0.0) {
                    continue;
                }
            }
            if (blockShadows) {
                open *= pathToLamp(surface, n, L[0].xyz);
            }
            illuminance += lit * open * cosIncidence / dist2;
        }
        float litValue = illuminance > 0.0 ? 1.0 - exp(-pow(illuminance * EXPOSURE_GAIN, EXPOSURE_GAMMA)) : 0.0;
        if (Stage > 1.5) {
            litValue = denoisedLit(surface, n);
        } else if (Stage > 0.5) {
            // 16bit に分けて書く
            float scaled = clamp(litValue, 0.0, 1.0) * 255.0;
            fragColor = vec4(floor(scaled) / 255.0, fract(scaled), 0.0, 1.0);
            return;
        }
        if (litValue > 0.0) {
            float lit = litValue;
            // 元の色のまま明るくする（模様が残る）。明るいところほど伸びしろを小さく。
            // 明るくするのは<b>粒の奥の面</b>の色で、粒に覆われているぶんは見えない
            if (PackMode > 0.5) {
                // 月明かりの色かぶりを照らされたぶんだけ取り、輝度だけでコントラストを上げてから
                // ランプの色で明るくする。1 を超えたぶんは最も明るい成分で丸めるので色の比が残る
                vec3 tint = ambientTint();
                vec3 base = solidColor / mix(vec3(1.0), tint, lit * PackTint);
                float y = max(luma(base), 1.0e-4);
                base *= pow(y / PACK_CONTRAST_REF, PackContrast * lit);
                // 仕上げ前の絵（明るさが 1 を超えてよい）なので、上を丸めるのはパックのトーンマップに任せる
                vec3 target = base * (1.0 + SurfaceGain * lit * LightColor);
                target += LightColor * (PackAdd * lit);
                color += (target - solidColor) * (1.0 - coverage);
            } else {
                vec3 added = solidColor * SurfaceGain * lit * LightColor + SURFACE_FLOOR * lit * LightColor;
                color += added * (1.0 - solidColor) * (1.0 - coverage);
            }
        }
    }

    // ---- 霧の中の光線 ----
    if (Stage > 0.5 && Stage < 1.5) {
        // 空・路面を照らさない場面
        fragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }

    float jitter = interleavedGradientNoise(gl_FragCoord.xy);
    vec3 scattered = vec3(0.0);
    // 仕上げ前の段（PackMode 1）では光線を描かない
    int beamLamps = abs(PackMode - 1.0) < 0.5 ? 0 : LampCount;
    for (int i = 0; i < beamLamps; i++) {
        mat4 L = lamp(i);
        if (L[3].w > 0.5) {
            continue; // ナンバー灯は光線を出さない
        }
        mat4 F = tilted(L);
        vec3 origin = L[0].xyz;
        vec3 axis = F[1].xyz;
        // 光の届く範囲を包む球と視線が交わる区間だけ刻む。刻みがそこへ集まるので、
        // 少ない歩数でも光線の中が粗くならない
        float reach = min(min(VOLUME_LENGTH, LightRange), L[0].w + 0.8);
        vec3 center = origin + axis * (reach * 0.5);
        float radius = reach * 0.5 + 1.5;
        float mid = dot(center, rayDir);
        float miss = dot(center, center) - mid * mid;
        if (miss > radius * radius) {
            continue;
        }
        float chord = sqrt(radius * radius - miss);
        float t0 = max(mid - chord, 0.0);
        float t1 = min(mid + chord, surfaceDistance);
        if (t1 <= t0) {
            continue;
        }
        float dt = (t1 - t0) / float(VOLUME_STEPS);
        float sum = 0.0;
        for (int s = 0; s < VOLUME_STEPS; s++) {
            float t = t0 + (float(s) + jitter) * dt;
            vec3 p = rayDir * t;
            vec3 v = p - origin;
            float strength = emitted(F, v, VOLUME_SOFTEN);
            if (strength <= 0.0) {
                continue;
            }
            // 幹や壁の陰になった霧は光らない（木漏れ日のような光の筋になる）
            strength *= shadow(i, L, v, false);
            if (strength <= 0.0) {
                continue;
            }
            float dist2 = max(dot(v, v), MIN_DIST2);
            float fromLamp = sqrt(dist2);
            // 光はランプからここまで、散った光はここからカメラまで、どちらも霧に吸われる
            float transmittance = exp(-FogDensity * (t + fromLamp));
            // 光の進む向き（ランプ → ここ）とカメラへの向きがそろうほど強く散る
            float cosTheta = dot(v / fromLamp, -rayDir);
            // 煙より奥の光線は、煙に遮られたぶん暗く見える
            float behind = t > particleDistance ? 1.0 - coverage : 1.0;
            sum += strength * phase(cosTheta) * transmittance / dist2 * dt * behind;
        }
        scattered += vec3(sum);
    }
    scattered *= FogDensity * VolumeGain * (PackMode > 0.5 ? PACK_BEAM_SCALE : 1.0);
    color += LightColor * (1.0 - exp(-scattered));

    // ---- 煙・土煙 ----
    // 粒の位置に届いている光を、霧と同じ前方散乱で求める。光線の中の煙は光り、
    // ランプの方を向くほど強く光る
    if (particle && luma(particleAdded) > 0.001) {
        vec3 p = reconstructFrom(finalDepth, texCoord);
        float received = 0.0;
        for (int i = 0; i < LampCount; i++) {
            mat4 L = lamp(i);
            vec3 v = p - L[0].xyz;
            float strength = emitted(tilted(L), v, VOLUME_SOFTEN) * shadow(i, L, v, false);
            if (strength <= 0.0) {
                continue;
            }
            float dist2 = max(dot(v, v), MIN_DIST2);
            float cosTheta = dot(v * inversesqrt(dist2), -rayDir);
            received += strength * phase(cosTheta) / dist2;
        }
        float glow = 1.0 - exp(-received * SMOKE_EXPOSURE);
        // パック使用中はここへ来ない（particle が偽）。煙は路面の照り返しが絵ごと明るくする
        color += particleAdded * SmokeGain * glow * LightColor;
    }

    fragColor = vec4(color, 1.0);
}
