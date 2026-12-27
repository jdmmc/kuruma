package com.jdmmc.kurumamod.config;

import com.jdmmc.kurumamod.config.ConfigSpec;


/**
 * 見た目と操作に関する設定。<b>クライアントだけが持つ</b>ので {@code ModConfig.Type.CLIENT} で
 * 登録し、{@code config/kurumamod-client.toml} へ書く。
 *
 * <p>{@link Config}（COMMON）と分けてあるのは、こちらが<b>その人の画面の好み</b>だから。
 * サーバーに配る必要も、ワールドと一緒に保存する必要もない。</p>
 *
 * <p>項目を足すときは「spec 定数」「public static フィールド」「{@link #onLoad} での代入」の
 * 3 か所を揃える。あわせて {@code KurumaMenuScreen}（H キーのメニュー）にも 1 行足す。</p>
 */
public final class ClientConfig {

    private static final ConfigSpec.Builder BUILDER = new ConfigSpec.Builder();

    public static final ConfigSpec.BooleanValue SHOW_HELP = BUILDER
            .comment("運転中に操作ヘルプ（キーと機能の一覧）を画面右下へ出すかどうか")
            .define("showHelp", true);

    public static final ConfigSpec.BooleanValue SHOW_TELEMETRY = BUILDER
            .comment("運転中に左下のテレメトリ（横G・ドリフト角・路面・タイヤの荷重）を出すかどうか。",
                    "セッティングを詰めるための数字なので、走るだけなら切ってよい")
            .define("showTelemetry", true);

    public static final ConfigSpec.BooleanValue SHOW_GAUGES = BUILDER
            .comment("運転中に速度計と回転計（円形のメーター）を出すかどうか。",
                    "H で切り替わるテレメトリの数字とは別物で、こちらは常時出る")
            .define("showGauges", true);

    public static final ConfigSpec.DoubleValue GAUGE_SCALE = BUILDER
            .comment("メーターの大きさの倍率。1.0 が既定。",
                    "画面の空きに収まるところまでは自動で縮むので、これはその上での好み")
            .defineInRange("gaugeScale", 1.0, 0.5, 2.0);

    public static final ConfigSpec.DoubleValue GAUGE_OPACITY = BUILDER
            .comment("メーターの下敷き（文字盤と中央パネル）の濃さ。1.0 で不透明。",
                    "薄くすると後ろのチャットが透けて見える。目盛りと針は薄くならない")
            .defineInRange("gaugeOpacity", 0.6, 0.15, 1.0);

    public static final ConfigSpec.DoubleValue CAMERA_DISTANCE = BUILDER
            .comment("追跡カメラの距離 [ブロック]。運転中は PageUp / PageDown でも刻める。",
                    "バニラの三人称は 4 固定だが、カメラの位置を自分で置いているので縛られない")
            .defineInRange("cameraDistance", 5.0, 1.5, 24.0);

    public static final ConfigSpec.DoubleValue CAMERA_HEIGHT = BUILDER
            .comment("追跡カメラの高さ [ブロック]。0 で車と同じ高さ、上げると見下ろす")
            .defineInRange("cameraHeight", 1.2, 0.0, 8.0);

    public static final ConfigSpec.DoubleValue CAMERA_SPEED_PULL = BUILDER
            .comment("最高速でさらに引く距離 [ブロック]。0 で常に一定。",
                    "速度感が出そうに見えるが逆で、引くほど景色の流れが遅くなるので既定は 0。",
                    "速さを見せるのは視野の広がり（speedFov）のほう")
            .defineInRange("cameraSpeedPull", 0.0, 0.0, 12.0);

    public static final ConfigSpec.DoubleValue SPEED_FOV = BUILDER
            .comment("速度で視野をどれだけ広げるか [度]。0 で広げない。",
                    "この車が出せる速度（最高段でレブまで回した速度）に対する割合で決まるので、",
                    "遅い車でも全開なら同じだけ広がる")
            .defineInRange("speedFov", 25.0, 0.0, 50.0);

    public static final ConfigSpec.DoubleValue COCKPIT_LOOK_AHEAD = BUILDER
            .comment("一人称で、グリップで曲がるときにどれだけ先の進路を見るか [秒]。0 で先読みしない。",
                    "ドリフト中（スリップ角 3〜10 度以上）は効かない（CockpitLook）")
            .defineInRange("cockpitLookAhead", 0.0, 0.0, 1.6);

    public static final ConfigSpec.DoubleValue COCKPIT_DRIFT_LOOK = BUILDER
            .comment("一人称で、横滑りしているときに進行方向をどれだけ見るか。0 で車の正面、1 で進行方向そのもの")
            .defineInRange("cockpitDriftLook", 0.7, 0.0, 1.0);

    public static final ConfigSpec.EnumValue<GaugeTheme> GAUGE_THEME = BUILDER
            .comment("メーターの配色。CLASSIC=90 年代の純正メーター（黒い縁・白い数字・橙の針）、",
                    "MODERN=銀の縁に平らな文字盤と赤い針。形は同じで色だけ変わる")
            .defineEnum("gaugeTheme", GaugeTheme.CLASSIC);

    public static final ConfigSpec.EnumValue<SpeedUnit> SPEED_UNIT = BUILDER
            .comment("速さを出す単位。KMH=km/h、MPH=mph。速度計・最高速と、性能を比べる基準の速さ（200km/h のダウンフォースなど）が変わる")
            .defineEnum("speedUnit", SpeedUnit.KMH);

    public static final ConfigSpec.BooleanValue LIVE_MIRRORS = BUILDER
            .comment("ルームミラー・ドアミラーに実際の後方の景色を映すかどうか。",
                    "映すには世界をもう 1 回描くことになるので、そのぶん重くなる（フレームあたり 1 枚ずつ",
                    "順繰りに更新するので、ミラーが何枚あっても描き直しは 1 回）。",
                    "車のモデルが mirror_* のオブジェクトを持っていないと何も起きない。",
                    "描画設定「最高」とシェーダーパックのときは自動で切れる")
            .define("liveMirrors", false);

    public static final ConfigSpec.BooleanValue GPU_CAR_MESHES = BUILDER
            .comment("車体・ホイール・タイヤを GPU に置いたまま描くかどうか（軽くなる）。",
                    "切ると、毎フレーム頂点を送り直す以前の描き方になる。見た目は同じ。",
                    "シェーダーパックを使っている間は、この設定に関係なく以前の描き方になる")
            .define("gpuCarMeshes", true);

    public static final ConfigSpec.BooleanValue SIMPLIFY_FAR_CARS = BUILDER
            .comment("遠くの車を、頂点を間引いた形で描くかどうか（軽くなる）。",
                    "simplifyFarCarsDistance より遠い車に効く。距離しか見ないので、遠くから視野角を絞って",
                    "寄せる（望遠で撮る）と粗い形が大写しになる。動画を撮るときは切る。",
                    "シェーダーパックの影は、この設定に関係なく間引いた形で描く")
            .define("simplifyFarCars", true);

    public static final ConfigSpec.DoubleValue SIMPLIFY_FAR_CARS_DISTANCE = BUILDER
            .comment("遠くの車を間引き始める距離 [ブロック]。既定は 32。",
                    "この 2 倍より遠い車は、さらに粗い形で描く（既定で 64 ブロックから）。",
                    "大きくするほど近くの車がきれいに映り、重くなる")
            .defineInRange("simplifyFarCarsDistance", 32.0, 8.0, 256.0);

    public static final ConfigSpec.DoubleValue CAR_RENDER_DISTANCE = BUILDER
            .comment("車を描く距離 [ブロック]。これより遠い車は描かない（煙・土煙・タイヤ痕も）。既定は 128。",
                    "ビデオ設定の「エンティティの描画距離」が 100% のときの距離で、そちらの割合も掛かる。",
                    "サーバーが車を配る距離（ふつう 160 ブロックまで）より遠くは、伸ばしても見えない")
            .defineInRange("carRenderDistance", 128.0, 16.0, 320.0);

    public static final ConfigSpec.BooleanValue TIME_ATTACK_GHOST = BUILDER
            .comment("タイムアタックで、そのコースの自己ベストのゴーストを一緒に走らせるかどうか。",
                    "ゴーストは周回ごとに自動で記録され、速い周が出たら置き換わる（自分のパソコンにだけ保存）")
            .define("timeAttackGhost", true);

    public static final ConfigSpec.BooleanValue VIRTUAL_WALLS = BUILDER
            .comment("階段状の壁（斜めの道の壁）や壁から飛び出した柱を、角を結んだなめらかな壁として当てるか。",
                    "切ると、ブロックの形のまま当たる（段にタイヤが引っかかる）。自分が運転している車にだけ効く")
            .define("virtualWalls", true);

    public static final ConfigSpec.BooleanValue HANDBRAKE_CLUTCH = BUILDER
            .comment("サイドブレーキを引いたら、クラッチも自動で切るか。",
                    "切ると、サイドを引いてもエンジンと後輪が繋がったままになる（クラッチは自分でキーやボタンで切る）。",
                    "自分が運転している車にだけ効く")
            .define("handbrakeClutch", true);

    public static final ConfigSpec.BooleanValue SHOW_DUST = BUILDER
            .comment("タイヤの煙と土煙を出すかどうか。",
                    "舗装路で滑ったときの白煙と、未舗装路（土・砂・砂利・雪）で舞い上げる土煙の両方")
            .define("showDust", true);

    public static final ConfigSpec.DoubleValue DUST_DENSITY = BUILDER
            .comment("タイヤの煙と土煙の量の倍率。1.0 が既定。粒の数がそのまま増えるので、重いと感じたら下げる。",
                    "0 は無い——消すのは showDust の役目。入り口が 2 つあると、",
                    "どちらが効いているのか分からなくなる")
            .defineInRange("dustDensity", 1.0, 0.25, 2.0);

    public static final ConfigSpec.BooleanValue SHOW_OWN_SKID_MARKS = BUILDER
            .comment("自分が運転している車が舗装路で滑ったときに、タイヤ痕を残すかどうか")
            .define("showOwnSkidMarks", true);

    public static final ConfigSpec.BooleanValue SHOW_OTHER_SKID_MARKS = BUILDER
            .comment("他の人の車（無人の車や、自分が助手席に乗っている車を含む）のタイヤ痕を描くかどうか")
            .define("showOtherSkidMarks", true);

    public static final ConfigSpec.DoubleValue SKID_MARK_SECONDS = BUILDER
            .comment("タイヤ痕が消えるまでの秒数。最後の 4 割で薄れていく。",
                    "長くするほど同時に残る跡が増えて重くなる")
            .defineInRange("skidMarkSeconds", 300.0, 1.0, 300.0);

    public static final ConfigSpec.EnumValue<SmokeStyle> SMOKE_STYLE = BUILDER
            .comment("タイヤの煙の描き方。VOLUMETRIC は煙の塊を体積として画素ごとに解く（陰影・日の光・ヘッドライトで照らされる）。",
                    "PARTICLES は以前の粒。軽い。体積の煙が使えないとき（シェーダーを読めない・パック使用中に切ってある）も粒になる")
            .defineEnum("smokeStyle", SmokeStyle.VOLUMETRIC);

    public static final ConfigSpec.BooleanValue GLASS_RAIN = BUILDER
            .comment("雨の日に、車のガラスへ雨粒を描くか。",
                    "速度を出すと粒が風で流れていく")
            .define("glassRain", true);

    public static final ConfigSpec.BooleanValue BODY_RAIN = BUILDER
            .comment("雨粒を車体（外板）にも描くか。glassRain が切なら描かない")
            .define("bodyRain", true);

    public static final ConfigSpec.EnumValue<RainDropShape> RAIN_DROP_SHAPE = BUILDER
            .comment("雨粒の形。SQUARE は角の丸い四角、ROUND は丸い水玉")
            .defineEnum("rainDropShape", RainDropShape.SQUARE);

    public static final ConfigSpec.EnumValue<SmokeQuality> SMOKE_QUALITY = BUILDER
            .comment("体積の煙の品質。LOW は 1/3 の解像度で 4 歩、MEDIUM は 1/2 で 6 歩、HIGH は 1/2 で 9 歩、ULTRA は等倍で 12 歩。",
                    "同時に残せる塊の数も上がる。重さはほぼ解像度で決まる")
            .defineEnum("smokeQuality", SmokeQuality.MEDIUM);

    public static final ConfigSpec.DoubleValue SMOKE_OPACITY = BUILDER
            .comment("体積の煙の濃さの倍率。1.0 が既定。量（dustDensity）は塊の数、こちらは塊 1 つの濃さ")
            .defineInRange("smokeOpacity", 1.0, 0.25, 2.0);

    public static final ConfigSpec.DoubleValue SMOKE_LIFETIME = BUILDER
            .comment("体積の煙が残る長さの倍率。1.0 で 5.5〜10 秒。長くするほど同時に残る塊が増えて重くなる")
            .defineInRange("smokeLifetime", 1.0, 0.5, 2.5);

    public static final ConfigSpec.BooleanValue SMOKE_WITH_SHADER_PACKS = BUILDER
            .comment("シェーダーパック使用中も体積の煙を描くか。切ると、パック使用中だけ粒の煙になる")
            .define("smokeWithShaderPacks", true);

    public static final ConfigSpec.DoubleValue SMOKE_PACK_BRIGHTNESS = BUILDER
            .comment("シェーダーパック使用中の体積の煙の明るさの倍率。パックによって仕上げ前の絵の明るさの約束が違うので、",
                    "煙だけ明るすぎる・暗すぎるときに合わせる")
            .defineInRange("smokePackBrightness", 1.0, 0.25, 3.0);

    public static final ConfigSpec.DoubleValue SOUND_MASTER = BUILDER
            .comment("音量の倍率（車の音（全体））。1.0 が既定。この端末だけで効き、ほかの人には関係ない")
            .defineInRange("soundMaster", 1.0, 0.0, 2.0);

    public static final ConfigSpec.DoubleValue SOUND_ENGINE = BUILDER
            .comment("音量の倍率（エンジン・排気音）。1.0 が既定。この端末だけで効き、ほかの人には関係ない")
            .defineInRange("soundEngine", 1.0, 0.0, 2.0);

    public static final ConfigSpec.DoubleValue SOUND_TURBO = BUILDER
            .comment("音量の倍率（ターボ・ブローオフ）。1.0 が既定。この端末だけで効き、ほかの人には関係ない")
            .defineInRange("soundTurbo", 1.0, 0.0, 2.0);

    public static final ConfigSpec.DoubleValue SOUND_TIRES = BUILDER
            .comment("音量の倍率（タイヤの鳴き）。1.0 が既定。この端末だけで効き、ほかの人には関係ない")
            .defineInRange("soundTires", 1.0, 0.0, 2.0);

    public static final ConfigSpec.DoubleValue SOUND_SURFACE = BUILDER
            .comment("音量の倍率（未舗装の路面音）。1.0 が既定。この端末だけで効き、ほかの人には関係ない")
            .defineInRange("soundSurface", 1.0, 0.0, 2.0);

    public static final ConfigSpec.DoubleValue SOUND_ROAD = BUILDER
            .comment("音量の倍率（ロードノイズ）。1.0 が既定。この端末だけで効き、ほかの人には関係ない")
            .defineInRange("soundRoad", 1.0, 0.0, 2.0);

    public static final ConfigSpec.DoubleValue SOUND_WIND = BUILDER
            .comment("音量の倍率（風切り音）。1.0 が既定。この端末だけで効き、ほかの人には関係ない")
            .defineInRange("soundWind", 1.0, 0.0, 2.0);

    public static final ConfigSpec.DoubleValue SOUND_SHIFT = BUILDER
            .comment("音量の倍率（変速音）。1.0 が既定。この端末だけで効き、ほかの人には関係ない")
            .defineInRange("soundShift", 1.0, 0.0, 2.0);

    public static final ConfigSpec.DoubleValue SOUND_CRASH = BUILDER
            .comment("音量の倍率（衝突音）。1.0 が既定。この端末だけで効き、ほかの人には関係ない")
            .defineInRange("soundCrash", 1.0, 0.0, 2.0);

    public static final ConfigSpec.EnumValue<CameraMode> FIRST_PERSON_CAMERA = BUILDER
            .comment("一人称のカメラモード（V で切り替え）。COCKPIT_FOLLOW=追従（車体と一緒に揺れる）、",
                    "COCKPIT_LEVEL=水平維持（視線は水平を保つ）、COCKPIT_FREE=自由（車体と一緒に揺れ、視線は追従しない）")
            .defineEnum("firstPersonCamera", CameraMode.COCKPIT_FOLLOW,
                    CameraMode.COCKPIT_FOLLOW, CameraMode.COCKPIT_LEVEL, CameraMode.COCKPIT_FREE);

    public static final ConfigSpec.EnumValue<CameraMode> THIRD_PERSON_CAMERA = BUILDER
            .comment("三人称のカメラモード（V で切り替え）。FOLLOW=追従、HEADING=車体の向きに固定、FREE=自由")
            .defineEnum("thirdPersonCamera", CameraMode.FOLLOW,
                    CameraMode.FOLLOW, CameraMode.HEADING, CameraMode.FREE);

    public static final ConfigSpec.EnumValue<GateDisplay> GATE_DISPLAY = BUILDER
            .comment("コースのゲートの見せ方。FULL=面と柱、POSTS=左右のポールのみ、HIDDEN=描かない")
            .defineEnum("gateDisplay", GateDisplay.FULL);

    // ---- ヘッドライト（L で点灯、Ctrl+L で調整画面） ----

    public static final ConfigSpec.DoubleValue HEADLIGHT_AIM = BUILDER
            .comment("ヘッドライトの光軸の下向き [度]。大きいほど手前を照らす。実車のロービームは 0.6 度前後")
            .defineInRange("headlightAim", 0.0, 0.0, 4.0);

    public static final ConfigSpec.DoubleValue HEADLIGHT_LEVELING = BUILDER
            .comment("オートレベライザーの効き。ブレーキや加速でサスが沈んだぶんの傾きを、どれだけ光軸で打ち消すか。",
                    "0 で打ち消さない（ブレーキで光が下を向く）、1 で全部打ち消す。坂道の傾きは打ち消さない")
            .defineInRange("headlightLeveling", 0.85, 0.0, 1.0);

    public static final ConfigSpec.DoubleValue HEADLIGHT_FOG = BUILDER
            .comment("晴れているときの霧の濃さ [1/m]。濃いほど光線がはっきり見えるが奥まで届かない。雨と雷ではこれに足される")
            .defineInRange("headlightFog", 0.025, 0.0, 0.15);

    public static final ConfigSpec.DoubleValue HEADLIGHT_BRIGHTNESS = BUILDER
            .comment("ヘッドライトの明るさ（路面を照らす光とビームの両方に掛かる倍率）。1.0 で既定")
            .defineInRange("headlightBrightness", 1.0, 0.0, 2.5);

    public static final ConfigSpec.DoubleValue HEADLIGHT_SMOKE = BUILDER
            .comment("光の中のタイヤの煙・土煙の光り方")
            .defineInRange("headlightSmoke", 4.0, 0.0, 10.0);

    public static final ConfigSpec.DoubleValue HEADLIGHT_CARS = BUILDER
            .comment("路面を照らす光と霧の中の光線を描く車の台数（近い順・128 ブロック以内）。多いほど重い。1 台 = ヘッドライト 2 灯。",
                    "11 で無制限（天井は GPU のテクスチャの大きさで、普通は 64 台）")
            .defineInRange("headlightCars", 11.0, 1.0, 11.0);

    // シェーダーパック使用中だけ効く強さ（仮置き。値を詰めたら定数へ戻すかもしれない）
    public static final ConfigSpec.DoubleValue HEADLIGHT_PACK_CONTRAST = BUILDER
            .comment("シェーダーパック使用中: 照らされた所のコントラストの上げ幅（明るさだけ。色の比は変えない）")
            .defineInRange("headlightPackContrast", 0.0, 0.0, 1.5);

    public static final ConfigSpec.DoubleValue HEADLIGHT_PACK_TINT = BUILDER
            .comment("シェーダーパック使用中: 月明かりの色かぶり（画面の平均色）を照らされた所から取る強さ")
            .defineInRange("headlightPackTint", 0.0, 0.0, 1.0);

    public static final ConfigSpec.DoubleValue HEADLIGHT_PACK_ADD = BUILDER
            .comment("シェーダーパック使用中: 照らされた所に光の色をそのまま足す量（0 で足さない）")
            .defineInRange("headlightPackAdd", 0.0, 0.0, 1.0);

    public static final ConfigSpec.BooleanValue HEADLIGHT_PACK_PRE_COMPOSITE = BUILDER
            .comment("シェーダーパック使用中: 路面を照らす光を、パックの仕上げ（霧・トーンマップ）の前に入れるか。",
                    "入れるとブロックの色が残る。パックによっては仕上げの前に照らされた絵が無く光が見えなくなる（Bliss など）ので、そのときは切る",
                    "（切ると仕上がった画面に重ねる。色は褪せるが、どのパックでも見える）")
            .define("headlightPackPreComposite", true);

    public static final ConfigSpec.EnumValue<HeadlightColor> HEADLIGHT_COLOR = BUILDER
            .comment("ヘッドライトが照らす光の色（路面・光線・光芒）")
            .defineEnum("headlightColor", HeadlightColor.HALOGEN);

    public static final ConfigSpec.BooleanValue HEADLIGHT_WITH_SHADER_PACKS = BUILDER
            .comment("シェーダーパック（Oculus / Iris / OptiFine）を使っている間も、ヘッドライトの光（路面の照り返し・光線・光芒）を描くか。",
                    "パックによっては合成が崩れるので、そのときは切る（レンズが光るだけになる）")
            .define("headlightWithShaderPacks", true);

    public static final ConfigSpec.BooleanValue HEADLIGHT_BLOCK_SHADOWS = BUILDER
            .comment("ヘッドライトの光がブロックに遮られて影を落とすか。",
                    "切ると光はブロックを突き抜けて、見えている面をどれも照らす（影の計算をしないぶん軽い）")
            .define("headlightBlockShadows", true);

    public static final ConfigSpec.BooleanValue HEADLIGHT_ENTITY_SHADOWS = BUILDER
            .comment("ヘッドライトの光がエンティティ（他の車）に遮られて影を落とすか。",
                    "切ると光は車を突き抜けて、その奥も照らす")
            .define("headlightEntityShadows", true);

    public static final ConfigSpec.DoubleValue HEADLIGHT_SHADOW_SOFTNESS = BUILDER
            .comment("ヘッドライトが落とすエンティティ（車・人）の影の、縁のぼけ具合。",
                    "0 でくっきり（ぼかさない。既定）、大きいほど遮るものから離れた影がやわらかくなる。")
            .defineInRange("headlightShadowSoftness", 0.0, 0.0, 6.0);

    public static final ConfigSpec.DoubleValue HEADLIGHT_RANGE = BUILDER
            .comment("光の届く距離 [m]。これより遠い路面・光線・影は計算しない（手前 30% でなめらかに消す）。",
                    "短いほど軽い。光は距離の 2 乗で弱まるので、遠くはもともと暗い")
            .defineInRange("headlightRange", 100.0, 16.0, 192.0);

    // ---- ミニマップ（道路だけを白い線で描く。置き場所と大きさは H の「ミニマップ」から動かす） ----

    public static final ConfigSpec.BooleanValue SHOW_MINIMAP = BUILDER
            .comment("乗っている間、ミニマップを出すかどうか。道路（タグ kurumamod:minimap_road。既定は Roads のアスファルト）だけを",
                    "白い線で描く。範囲に道路が 1 つも無ければ出ない")
            .define("showMinimap", true);

    public static final ConfigSpec.DoubleValue MINIMAP_RANGE = BUILDER
            .comment("ミニマップに出す距離 [ブロック]。地図の中心から縁まで。",
                    "読み込まれているチャンクより遠くは、走って近づくまで出ない")
            .defineInRange("minimapRange", 96.0, 32.0, 256.0);

    public static final ConfigSpec.DoubleValue MINIMAP_SIZE = BUILDER
            .comment("ミニマップの直径 [GUI の画素]")
            .defineInRange("minimapSize", 80.0, 40.0, 240.0);

    public static final ConfigSpec.DoubleValue MINIMAP_X = BUILDER
            .comment("ミニマップの横の位置。0 で画面の左端、1 で右端")
            .defineInRange("minimapX", 0.015, 0.0, 1.0);

    public static final ConfigSpec.DoubleValue MINIMAP_Y = BUILDER
            .comment("ミニマップの縦の位置。0 で画面の上端、1 で下端")
            .defineInRange("minimapY", 0.03, 0.0, 1.0);

    public static final ConfigSpec.BooleanValue MINIMAP_ROTATE = BUILDER
            .comment("ミニマップを車の向きに合わせて回すか（進む向きが上）。切ると北が上")
            .define("minimapRotate", true);

    public static final ConfigSpec SPEC = BUILDER.build();

    /** {@code config/} の中のファイル名。NeoForge の設定の仕組みを使っていた頃と同じ名前（それまでの値がそのまま読める）。 */
    private static final String FILE = "kurumamod-client.toml";

    /** 運転中に操作ヘルプを出すか。 */
    public static boolean showHelp = true;

    /** 左下のテレメトリを出すか。 */
    public static boolean showTelemetry = true;

    /** 速度計と回転計を出すか。 */
    public static boolean showGauges = true;

    /** メーターの大きさの倍率。 */
    public static double gaugeScale = 1.0;

    /** メーターの下敷きの濃さ。 */
    public static double gaugeOpacity = 0.6;

    /** 追跡カメラの距離 [ブロック]。 */
    public static double cameraDistance = 5.0;

    /** 追跡カメラの高さ [ブロック]。 */
    public static double cameraHeight = 1.2;

    /** 最高速でさらに引く距離 [ブロック]。 */
    public static double cameraSpeedPull = 0.0;

    /** 速度で視野をどれだけ広げるか [度]。 */
    public static double speedFov = 25.0;

    /** 一人称の先読み [秒]。 */
    public static double cockpitLookAhead = 0.0;

    /** 一人称で、横滑り中に進行方向を見る割合。 */
    public static double cockpitDriftLook = 0.7;

    /** メーターの配色。 */
    public static GaugeTheme gaugeTheme = GaugeTheme.CLASSIC;
    /** 速さを出す単位。 */
    public static SpeedUnit speedUnit = SpeedUnit.KMH;

    /** ミラーに実際の景色を映すか。 */
    public static boolean liveMirrors = false;

    /** 車のメッシュを GPU に置いたまま描くか（{@code CarMeshes}）。 */
    public static boolean gpuCarMeshes = true;

    /** 遠くの車を間引いた形で描くか（{@code CarObjRenderer#lodLevel}）。 */
    public static boolean simplifyFarCars = true;
    /** 遠くの車を間引き始める距離 [ブロック]。 */
    public static double simplifyFarCarsDistance = 32.0;
    /** 車を描く距離 [ブロック]（{@code CarEntity#shouldRenderAtSqrDistance}）。 */
    public static double carRenderDistance = 128.0;

    /** タイムアタックで自己ベストのゴーストを走らせるか。 */
    public static boolean timeAttackGhost = true;

    /** 見えない壁を使うか。物理（{@code CarEntity}）がそのまま読む（サーバーでは読み込まないので既定の true）。 */
    public static boolean virtualWalls = true;

    /** サイドブレーキを引いたらクラッチも自動で切るか（{@code DriverInput} が運転入力に載せる）。 */
    public static boolean handbrakeClutch = true;

    /** タイヤの煙と土煙を出すか。キーの名前（showDust）は保存済みの設定のために据え置いている。 */
    public static boolean showDust = true;

    /** タイヤの煙と土煙の量の倍率。消すのは {@link #showDust} の役目なので 0 にはならない。 */
    public static double dustDensity = 1.0;

    /** 自分が運転している車のタイヤ痕を残すか。 */
    public static boolean showOwnSkidMarks = true;

    /** 他の人の車のタイヤ痕を描くか。 */
    public static boolean showOtherSkidMarks = true;

    /** タイヤ痕が消えるまでの秒数。 */
    public static double skidMarkSeconds = 300.0;

    /** タイヤの煙の描き方。 */
    public static SmokeStyle smokeStyle = SmokeStyle.VOLUMETRIC;
    /** 体積の煙の品質。 */
    public static SmokeQuality smokeQuality = SmokeQuality.MEDIUM;
    /** ガラスに雨粒を描くか（{@code GlassRainRenderer}）。 */
    public static boolean glassRain = true;
    /** 雨粒を車体（外板）にも描くか。 */
    public static boolean bodyRain = true;
    /** 雨粒の形。 */
    public static RainDropShape rainDropShape = RainDropShape.SQUARE;
    /** 体積の煙の濃さの倍率。 */
    public static double smokeOpacity = 1.0;
    /** 体積の煙が残る長さの倍率。 */
    public static double smokeLifetime = 1.0;
    /** シェーダーパック使用中も体積の煙を描くか。 */
    public static boolean smokeWithShaderPacks = true;
    /** シェーダーパック使用中の体積の煙の明るさ。 */
    public static double smokePackBrightness = 1.0;

    /**
     * 音量の倍率。{@code soundMaster} は車の音すべて、ほかは種類ごと（{@code CarSound}・{@code CarImpact}・
     * {@code CarTurbo} が掛ける）。クライアントだけの好みなのでサーバーには置かない。
     */
    public static double soundMaster = 1.0;
    public static double soundEngine = 1.0;
    public static double soundTurbo = 1.0;
    public static double soundTires = 1.0;
    public static double soundSurface = 1.0;
    public static double soundRoad = 1.0;
    public static double soundWind = 1.0;
    public static double soundShift = 1.0;
    public static double soundCrash = 1.0;

    /** コースのゲートの見せ方。 */
    public static GateDisplay gateDisplay = GateDisplay.FULL;

    /** 一人称のカメラモード。 */
    public static CameraMode firstPersonCamera = CameraMode.COCKPIT_FOLLOW;
    /** 三人称のカメラモード。 */
    public static CameraMode thirdPersonCamera = CameraMode.FOLLOW;

    /** ヘッドライトの光軸の下向き [度]。 */
    public static double headlightAim = 0.0;
    /** オートレベライザーの効き 0..1。 */
    public static double headlightLeveling = 0.85;
    /** 晴れのときの霧の濃さ [1/m]。 */
    public static double headlightFog = 0.025;
    /** ヘッドライトの明るさ（路面とビームに掛かる倍率）。 */
    public static double headlightBrightness = 1.0;
    /** 光の中の煙の光り方。 */
    public static double headlightSmoke = 4.0;
    /** 画素ごとの光を描く車の台数。{@link #UNLIMITED_HEADLIGHT_CARS} 以上で無制限。 */
    public static int headlightCars = 11;
    /** 光の届く距離 [m]。 */
    public static double headlightRange = 100.0;
    /** シェーダーパックを使っている間も光を描くか。 */
    public static boolean headlightWithShaderPacks = true;
    /** ヘッドライトの光がブロックに遮られて影を落とすか。 */
    public static boolean headlightBlockShadows = true;
    /** ヘッドライトの光がエンティティ（他の車）に遮られて影を落とすか。 */
    public static boolean headlightEntityShadows = true;
    /** エンティティの影の縁のぼけ具合（0 でくっきり。既定）。 */
    public static double headlightShadowSoftness = 0.0;
    /** シェーダーパック使用中の強さ。 */
    public static double headlightPackContrast = 0.0;
    public static double headlightPackTint = 0.0;
    public static double headlightPackAdd = 0.0;
    /** シェーダーパックの仕上げの前に路面の光を入れるか。 */
    public static boolean headlightPackPreComposite = true;
    /** 照らす光の色。 */
    public static HeadlightColor headlightColor = HeadlightColor.HALOGEN;
    /** ミニマップを出すか。 */
    public static boolean showMinimap = true;
    /** ミニマップに出す距離 [ブロック]。 */
    public static double minimapRange = 96.0;
    /** ミニマップの直径 [GUI の画素]。 */
    public static double minimapSize = 80.0;
    /** ミニマップの位置 0..1（動かせる幅に対する割合）。 */
    public static double minimapX = 0.015;
    public static double minimapY = 0.03;
    /** ミニマップを車の向きに合わせて回すか。 */
    public static boolean minimapRotate = true;
    /** 「光を描く台数」のこの値は無制限を意味する（スライダーの右端）。 */
    public static final int UNLIMITED_HEADLIGHT_CARS = 11;

    private ClientConfig() {
    }

    /**
     * spec の値を static フィールドへ写す。
     *
     * <p><b>設定を書き換えた側が自分で呼ぶこと。</b>{@code ModConfigEvent} が飛んでくるのを
     * 当てにしてはいけない——ゲーム内から {@code SPEC.save()} でファイルを書いたときにこの
     * イベントを起こすのは <b>Forge のファイル監視スレッド</b>で、OS の通知が届いてからに
     * なるため、遅れるうえ届かないこともある。</p>
     *
     * <p>実際、以前の設定画面（Cloth Config で組んでいたもの）は spec へ書いて保存するだけ
     * だったので、<b>ゲートの表示を変えても再起動するまで反映されなかった</b>。
     * カメラの距離だけ効いていたのは、PageUp / PageDown の側が static フィールドも
     * 一緒に書いていたから。いまの {@code KurumaMenuScreen} は値を変えるたびに
     * これを呼んでいる。</p>
     */
    public static void refresh() {
        showHelp = SHOW_HELP.get();
        showTelemetry = SHOW_TELEMETRY.get();
        showGauges = SHOW_GAUGES.get();
        gaugeScale = GAUGE_SCALE.get();
        gaugeOpacity = GAUGE_OPACITY.get();
        cameraDistance = CAMERA_DISTANCE.get();
        cameraHeight = CAMERA_HEIGHT.get();
        cameraSpeedPull = CAMERA_SPEED_PULL.get();
        speedFov = SPEED_FOV.get();
        cockpitLookAhead = COCKPIT_LOOK_AHEAD.get();
        cockpitDriftLook = COCKPIT_DRIFT_LOOK.get();
        gaugeTheme = GAUGE_THEME.get();
        speedUnit = SPEED_UNIT.get();
        liveMirrors = LIVE_MIRRORS.get();
        gpuCarMeshes = GPU_CAR_MESHES.get();
        simplifyFarCars = SIMPLIFY_FAR_CARS.get();
        simplifyFarCarsDistance = SIMPLIFY_FAR_CARS_DISTANCE.get();
        carRenderDistance = CAR_RENDER_DISTANCE.get();
        timeAttackGhost = TIME_ATTACK_GHOST.get();
        virtualWalls = VIRTUAL_WALLS.get();
        handbrakeClutch = HANDBRAKE_CLUTCH.get();
        showDust = SHOW_DUST.get();
        dustDensity = DUST_DENSITY.get();
        showOwnSkidMarks = SHOW_OWN_SKID_MARKS.get();
        showOtherSkidMarks = SHOW_OTHER_SKID_MARKS.get();
        skidMarkSeconds = SKID_MARK_SECONDS.get();
        smokeStyle = SMOKE_STYLE.get();
        smokeQuality = SMOKE_QUALITY.get();
        glassRain = GLASS_RAIN.get();
        bodyRain = BODY_RAIN.get();
        rainDropShape = RAIN_DROP_SHAPE.get();
        smokeOpacity = SMOKE_OPACITY.get();
        smokeLifetime = SMOKE_LIFETIME.get();
        smokeWithShaderPacks = SMOKE_WITH_SHADER_PACKS.get();
        smokePackBrightness = SMOKE_PACK_BRIGHTNESS.get();
        soundMaster = SOUND_MASTER.get();
        soundEngine = SOUND_ENGINE.get();
        soundTurbo = SOUND_TURBO.get();
        soundTires = SOUND_TIRES.get();
        soundSurface = SOUND_SURFACE.get();
        soundRoad = SOUND_ROAD.get();
        soundWind = SOUND_WIND.get();
        soundShift = SOUND_SHIFT.get();
        soundCrash = SOUND_CRASH.get();
        gateDisplay = GATE_DISPLAY.get();
        firstPersonCamera = FIRST_PERSON_CAMERA.get();
        thirdPersonCamera = THIRD_PERSON_CAMERA.get();
        headlightAim = HEADLIGHT_AIM.get();
        headlightLeveling = HEADLIGHT_LEVELING.get();
        headlightFog = HEADLIGHT_FOG.get();
        headlightBrightness = HEADLIGHT_BRIGHTNESS.get();
        headlightSmoke = HEADLIGHT_SMOKE.get();
        headlightCars = (int) Math.round(HEADLIGHT_CARS.get());
        headlightRange = HEADLIGHT_RANGE.get();
        headlightWithShaderPacks = HEADLIGHT_WITH_SHADER_PACKS.get();
        headlightBlockShadows = HEADLIGHT_BLOCK_SHADOWS.get();
        headlightEntityShadows = HEADLIGHT_ENTITY_SHADOWS.get();
        headlightShadowSoftness = HEADLIGHT_SHADOW_SOFTNESS.get();
        headlightPackContrast = HEADLIGHT_PACK_CONTRAST.get();
        headlightPackTint = HEADLIGHT_PACK_TINT.get();
        headlightPackAdd = HEADLIGHT_PACK_ADD.get();
        headlightPackPreComposite = HEADLIGHT_PACK_PRE_COMPOSITE.get();
        headlightColor = HEADLIGHT_COLOR.get();
        showMinimap = SHOW_MINIMAP.get();
        minimapRange = MINIMAP_RANGE.get();
        minimapSize = MINIMAP_SIZE.get();
        minimapX = MINIMAP_X.get();
        minimapY = MINIMAP_Y.get();
        minimapRotate = MINIMAP_ROTATE.get();
    }

    /**
     * ファイルを読んで、static フィールドへ写す。クライアントで起動時に 1 回だけ呼ぶ（Forge・NeoForge 版は
     * {@code Kurumamod} のコンストラクタ、Fabric 版は {@code onInitializeClient}）。{@code configDir} は
     * ゲームの {@code config/}。<b>サーバーでは呼ばない</b>
     * （画面の好みなので、サーバーにファイルを置かない）。ゲーム中にファイルを書き換えても読み直さない。
     */
    public static void load(java.nio.file.Path configDir) {
        SPEC.load(configDir.resolve(FILE));
        refresh();
    }
}
