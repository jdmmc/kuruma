package com.jdmmc.kurumamod.physics;

/**
 * 車両の諸元。走行中に変わらない値だけを持つ。
 *
 * <p>刻々と変わる値は {@link CarState} 側。物理を分解していくとこちらのフィールドは
 * どんどん増えるので（トルク曲線・ギア比など）、増えるものと増えないものを
 * 最初から分けてある。</p>
 *
 * <p>不変なので車種ごとに 1 つ作って使い回してよい。値を振って挙動を観察したいときは
 * {@link #toBuilder()} で一部だけ差し替えた諸元を作る:</p>
 *
 * <pre>{@code
 * for (double grip : new double[]{0.8, 1.0, 1.2}) {
 *     CarSpec spec = CarSpec.DEFAULT.toBuilder().tireFriction(grip).build();
 *     // ... 時間ステップを回して観察する
 * }
 * }</pre>
 *
 * <p>単位はメートル・キログラム・秒・ラジアン・ニュートン。</p>
 *
 * <p><b>他の諸元が決まれば決まってしまう値は、ここに持たない。</b>バネ・ダンパー・
 * バンプストップ・重心高・慣性モーメント・車輪の慣性・登坂できる段差・終減速比・
 * 制動配分・ブレーキとサイドの効き・変速点・バックの最高速は、下の「諸元から決まる値」で
 * メソッドとして解いている。独立に持つと、片方だけ動かしたときに取り残されて
 * <b>物理的に成り立たない車が黙って作れてしまう</b>（車重を 2 倍にしたのにバネがそのまま、
 * タイヤを 2 倍にしたのにファイナルがそのまま、など）。</p>
 *
 * @param wheelBase            ホイールベース（前後輪の距離） [m]
 * @param frontTrackWidth      前のトレッド（前の左右輪の距離） [m]
 * @param rearTrackWidth       後ろのトレッド [m]
 * @param mass                 車両重量 [kg]
 * @param weightBias           前軸が受け持つ静的荷重の割合。0.5 で前後中央、大きいほど前が重い
 * @param wheelRadius          タイヤ半径 [m]
 * @param suspensionMaxLength  サスペンションの伸びきり長（ハードポイントから車軸まで） [m]
 * @param staticSag            停車時の沈み込みがストロークの何割か（沈み込み率）。バネの硬さはここから決まる。
 * @param bodyClearance        車体の当たり判定の地上高 [m]（車種の元の車高で）。上げるほど段差で腹を擦らない。
 *                             見た目の車体は変わらない（{@link CarBody}）
 *                             大きいほど柔らかく、伸び側（タイヤが下へ追いかける量）が増える
 * @param frontAntiRollStiffness 前輪のスタビライザー [N/m]。左右のサス変位の差に掛ける
 * @param rearAntiRollStiffness  後輪のスタビライザー [N/m]。同上
 * @param frontSolidAxle       前軸の形式。0 で独立懸架、1 でリジッドアクスル（左右を 1 本の車軸でつなぐ）。
 *                             {@link #isSolidAxle} を参照
 * @param rearSolidAxle        後軸の形式。同上
 * @param frontRollCenter      前軸のロールセンター高。<b>重心高に対する割合</b>。0 で地面（すべての荷重移動がバネを通る）。
 *                             {@link #rollCenterHeight} を参照
 * @param rearRollCenter       後軸のロールセンター高。同上
 * @param frontBumpDamping     前輪ダンパーの縮み側の減衰比（臨界減衰に対する割合）。{@link #suspensionDamping} を参照
 * @param frontReboundDamping  前輪ダンパーの伸び側の減衰比。同上
 * @param rearBumpDamping      後輪ダンパーの縮み側の減衰比。同上
 * @param rearReboundDamping   後輪ダンパーの伸び側の減衰比。同上
 * @param ackermann            アッカーマン率。1 で内輪が幾何どおり深く切れる、0 で平行、負でアンチ。{@link #staticSteer} を参照
 * @param frontToe             前輪の静的トー [rad]（片輪あたり）。正でトーイン
 * @param rearToe              後輪の静的トー [rad]（片輪あたり）。正でトーイン
 * @param frontRollSteer       前軸のロールステア [rad/rad]。ロール 1 あたりに前輪が切れる量。正でアンダー（旋回の外へ切れる）
 * @param rearRollSteer        後軸のロールステア [rad/rad]。正でアンダー（前輪と同じ向き＝旋回の内へ切れる）
 * @param frontComplianceSteer 前軸の横力コンプライアンスステア [rad/G]。軸の横力を停車時の軸荷重で割ったもの 1 あたり。正でアンダー
 * @param rearComplianceSteer  後軸の横力コンプライアンスステア [rad/G]。同上
 * @param caster               前輪のキャスター角 [rad]。舵を切ると前輪が曲がる側へ傾く（キャンバーが付く）。ハンドルの戻る力（FFB）の
 *                             メカニカルトレールもここから決まる。{@link #casterLean} を参照
 * @param frontCamber          前輪の静的キャンバー [rad]。負でネガティブ（タイヤの上が車の内側へ倒れる）
 * @param rearCamber           後輪の静的キャンバー [rad]。同上
 * @param corneringStiffness   コーナリングパワー係数 [1/rad]。接地荷重に掛けて N/rad になる
 * @param longitudinalStiffness 縦方向のすべり剛性 [1/-]。接地荷重に掛けて滑り率 1 あたりの N になる
 * @param driveLayout          駆動方式。0 で FF、1 で FR、2 で 4WD（間の値は丸めて読む）。{@link #driveBias} を参照
 * @param torqueSplit          4WD の前後トルク配分（後輪の割合）。FF・FR では使わない
 * @param tireFriction         タイヤの摩擦係数。接地荷重に掛けたものがグリップの上限。
 *                             調整画面では {@link #REFERENCE_FRICTION} を 1.00 とした相対値で出す
 * @param tireFalloff          ピークを越えて滑ったときに失うグリップの割合。0 で落ちない（ピークで頭打ち）
 * @param tireLoadSensitivity  タイヤの荷重感度。荷重を増やしてもグリップが比例して増えない度合い。
 *                             0 で比例（荷重移動がバランスに効かない）。{@link #tireLoadFactor} を参照
 * @param steerGripMargin      切れ角上限に対する余裕。1 を超えるとグリップを超えて切れる（＝滑らせられる）
 * @param visualSlipLimit      滑っている間に、前軸の進む向きから舵を切れる角度 [rad]。0 で無効。
 *                             物理（カウンター中の舵の範囲）と見た目のタイヤ角の両方に効く
 * @param rearUnwind           後ろが出たときに、曲がる側の舵を戻す補助の強さ。0 で無効、1 で前輪の横力 0 まで戻す
 * @param maxSteerAngle        前輪の最大切れ角 [rad]
 * @param steerRateSeconds     中立からいま使える上限まで舵を入れるのにかかる時間 [s]。0 で即座
 * @param steerReturnSeconds   舵を放してから戻るまでの時間 [s]
 * @param selfAligning         セルフアライニングの強さ。1 で放すと前輪が完全に進行方向を向く。0 で中立へ戻る
 * @param pedalPressSeconds    アクセル／ブレーキを踏みきるまでの時間 [s]
 * @param pedalReleaseSeconds  アクセル／ブレーキを戻しきるまでの時間 [s]
 * @param handbrakePressSeconds キーボードでサイドブレーキが効ききるまでの時間 [s]。0 で即座。放すと即座に抜ける
 * @param peakTorque           最大トルク [N*m]
 * @param peakTorqueRpm        最大トルクが出る回転数 [rpm]
 * @param peakPowerRpm         最高出力が出る回転数 [rpm]。最大トルク回転数との比でトルク曲線の形が決まる
 * (torquePlateau は部品のターボから決まる。{@link #torquePlateau()})        最大トルクを保つ幅 [rpm]。最大トルク回転数からこの幅だけ平らに続く。0 で台地なし（放物線 1 本）
 * @param idleRpm              アイドル回転数 [rpm]。停止中でもここまでは回っている
 * @param redlineRpm           レブリミット [rpm]
 * @param engineBrakeTorque    アクセルを戻したときのエンジンブレーキ（レブリミット時） [N*m]
 * @param engineInertia        エンジンと変速機の慣性モーメント [kg*m^2]
 * @param gearCount            前進ギアの段数
 * @param firstGearRatio       1 速のギア比
 * @param topGearRatio         最高段のギア比。間の段は等比で割り付ける
 * @param drivetrainEfficiency 駆動系の伝達効率
 * @param shiftSeconds         変速にかかる時間 [s]。この間は駆動力が抜ける
 * @param tractionControl      トラクションコントロールの強さ。0 で無効、1 で最も介入する
 * @param abs                  ABS の強さ。0 で無効、1 で最も介入する
 * @param diffPreload          差動制限のイニシャルトルク [N*m]。無入力でも効く分
 * @param diffLockRatio        駆動トルクのうち差動制限に回る割合。0 でオープンデフ
 * @param diffCoastRatio       アクセルを戻したときの効きの倍率。0 で 1way、0.5 で 1.5way、1 で 2way
 * @param centerDiffLock       センターデフの締結の強さ（0〜1）。0 でオープン（{@code torqueSplit} どおりの固定配分）、
 *                             1 で前後の回転を毎回揃えきる（直結）。{@link #centerDiffLockFraction} を参照
 * @param manualTransmission   0 でオートマ、1 でマニュアル
 * @param revMatch             マニュアルのシフトダウンで回転を自動で合わせるか。0 で合わせない、1 で合わせる。
 *                             合わせないと、繋いだ瞬間に回転差のぶん駆動輪へトルクが掛かる（シフトロック）
 * @param rollingResistance    転がり抵抗による減速度 [m/s^2]
 * @param dragArea             空気抵抗の面積 Cd×前面投影面積 [m^2]。空気抵抗の力は {@link #dragForce}
 * @param frontDownforceArea   前軸のダウンフォースの面積 −Cl×面積 [m^2]。前軸の位置に下向きに掛かる
 * @param rearDownforceArea    後軸のダウンフォースの面積 [m^2]。後軸の位置に下向きに掛かる
 */
public record CarSpec(
        double wheelBase,
        double frontTrackWidth,
        double rearTrackWidth,
        double mass,
        double weightBias,
        double wheelRadius,
        double suspensionMaxLength,
        double staticSag,
        double bodyClearance,
        double frontAntiRollStiffness,
        double rearAntiRollStiffness,
        double frontSolidAxle,
        double rearSolidAxle,
        double frontRollCenter,
        double rearRollCenter,
        double frontBumpDamping,
        double frontReboundDamping,
        double rearBumpDamping,
        double rearReboundDamping,
        double ackermann,
        double frontToe,
        double rearToe,
        double frontRollSteer,
        double rearRollSteer,
        double frontComplianceSteer,
        double rearComplianceSteer,
        double caster,
        double frontCamber,
        double rearCamber,
        double corneringStiffness,
        double longitudinalStiffness,
        double driveLayout,
        double torqueSplit,
        double tireFriction,
        double tireFalloff,
        double tireLoadSensitivity,
        double steerGripMargin,
        double visualSlipLimit,
        double rearUnwind,
        double maxSteerAngle,
        double steerRateSeconds,
        double steerReturnSeconds,
        double selfAligning,
        double pedalPressSeconds,
        double pedalReleaseSeconds,
        double handbrakePressSeconds,
        double peakTorque,
        double peakTorqueRpm,
        double peakPowerRpm,
        double idleRpm,
        double redlineRpm,
        double engineBrakeTorque,
        double engineInertia,
        double gearCount,
        double firstGearRatio,
        double topGearRatio,
        double drivetrainEfficiency,
        double shiftSeconds,
        double tractionControl,
        double abs,
        double diffPreload,
        double diffLockRatio,
        double diffCoastRatio,
        double centerDiffLock,
        double manualTransmission,
        double revMatch,
        double rollingResistance,
        double dragArea,
        double frontDownforceArea,
        double rearDownforceArea,
        // ターボ。<b>調整画面の項目ではなく部品から来る</b>（Tunables には無いので保存も同期もされず、
        // CarEntity が装着している部品から毎回載せ直す）。既定は無し
        Turbo turbo,
        // タイヤ。ターボと同じく部品から来る。既定はノーマル（すべて 1 倍）
        Tire tire,
        // 空力部品が足すダウンフォース。ターボと同じく部品から来る。既定は無し
        PartAero partAero,
        // あいだの段の割り付け。既定は無し（等比）。車種の gear_ratios から来て、調整画面には出ない
        GearSpacing gearSpacing,
        // ファイナルの倍率。タイヤ半径から決まるファイナルに掛ける。既定は 1（半径から決まる値そのまま）
        double finalDriveScale) {

    /**
     * 基準の摩擦係数。<b>調整画面の「グリップ」1.00 がこの値</b>で、既定の車もここに置いてある。
     *
     * <p>物理が読むのは {@link #tireFriction()}（＝実際のμ）そのままで、
     * 相対値にしてあるのは調整画面の目盛りだけ。1.00 を基準にしておくと、
     * スライダーを動かした人が「既定からどれだけ増減させたか」を一目で読める。</p>
     *
     * <p><b>1.08 にしていたが 1.0 へ戻した。</b>グリップは加速には効いていない——
     * 四駆でも駆動力を決めているのはエンジンのほうで、1.08 と 1.00 で 0-100km/h も
     * 最大加速も滑り率も<b>まったく同じ</b>（5.34 秒・0.80G・0.05）。動くのは
     * 制動距離（18.0→19.2m）と最大横 G（1.08→1.00G）だけなので、
     * <b>上げても「曲がって止まる」ほうが強くなるだけだった</b>。
     * 実車の乗用車用タイヤとしても 1.0 のほうが素直な値。</p>
     */
    public static final double REFERENCE_FRICTION = 1.0;

    /** 空気の密度 [kg/m^3]。海面・15 度。高度や気温では変えない。 */
    public static final double AIR_DENSITY = 1.225;

    /**
     * ダウンフォースと、それを作るのに増える空気抵抗の比（揚抗比）。
     *
     * <p>ダウンフォースはタダでは出ない。ウイングは翼端渦で誘導抗力を生み、
     * 押し付ける力を作るほど空気抵抗も増える（GT の「空気抵抗を減らすと揚力が増し、
     * 揚力を減らすと空気抵抗が増す」）。ウイング単体は 4 前後だが、床下とディフューザーは
     * ずっと効率がよく、GT3 クラスの車が ClA 3 前後で CdA 0.9〜1.0 に収まっているのに合わせて 6。
     * 4 にすると前後合わせて 1.6m² で最高速が 255→216km/h まで落ち、ウイングが罰にしか見えなかった。
     * <b>諸元にしない。</b>独立に持つと「抵抗の増えないダウンフォース」が作れてしまう。</p>
     */
    public static final double DOWNFORCE_PER_DRAG = 6.0;

    /** 補助がいちばん緩いときに許す滑り率。 */
    private static final double LOOSEST_AID_SLIP = 0.35;
    /** 補助がいちばん厳しいときに許す滑り率。 */
    private static final double STRICTEST_AID_SLIP = 0.05;

    // ------------------------------------------------------------------
    // 導出の係数
    //
    // ここから下は「他の諸元が決まれば決まる値」を作るための比。どれも
    // 単位を持たない（あるいは 1 つの寸法あたりの量）ので、車の大小に依らない。
    // ------------------------------------------------------------------

    /** バンプストップが停車時荷重ぶんを受け止めるまでの縮み [m]。 */
    private static final double BUMP_STOP_TRAVEL = 0.015;

    /** ヨーの回転半径をホイールベースの何倍で見るか。 */
    private static final double YAW_GYRATION = 0.50;
    /** ピッチの回転半径をホイールベースの何倍で見るか。 */
    private static final double PITCH_GYRATION = 0.52;
    /** ロールの回転半径をトレッドの何倍で見るか。 */
    private static final double ROLL_GYRATION = 0.43;

    /** タイヤ 1 本の等価質量 [kg]。車輪の慣性 {@code I = m r^2 / 2} はここから決まる。 */
    private static final double WHEEL_MASS = 22.7;

    /**
     * リジッドアクスルのバネの間隔を、トレッドの何倍とするか。バネはタイヤより内側に付く
     * （実車のリンク式でトレッドの 6〜7 割）。狭いほど軸の傾きに逆らう力が弱く、
     * 対角の輪が浮きにくい（倍率の 2 乗で効く）。
     */
    public static final double SOLID_AXLE_SPRING_SPAN = 0.65;

    /**
     * 乗り越えられる段差の下限 [m]。
     *
     * <p>地形の段差は 1m 刻みなので、それより少しだけ高く取る。ちょうど 1m にすると、
     * ブレーキで前が沈んで判定の基準が数 cm 下がっただけで「登れない壁」に変わってしまう。</p>
     */
    private static final double MIN_CLIMB_STEP = 1.05;

    /**
     * ファイナルをタイヤ半径 1m あたりでいくつにするか。ギアリングに効くのは 総減速比÷半径。
     *
     * <p>実車の 2L スポーツクーペ（ファイナル 3.692・タイヤ 205/55R16＝半径 31.6cm）に合わせてある。
     * 実車の段のギア比を写した車は、タイヤの大きさに関わらず、段ごとの速度が実車と合う。
     * 以前は 4.92 / 0.45 で、それより 6.9% 低い（加速寄り）。</p>
     */
    private static final double FINAL_DRIVE_PER_RADIUS = 3.692 / 0.316;

    /**
     * シフトアップ回転数の上限はレブリミットの何割か。
     *
     * <p>レブちょうどにはできない。リミッターでトルクが切れるので、回転が<b>そこへ届かず</b>
     * いつまでも上がらない。1 速では 1 ティックの 4 分の 1 で 40rpm ほど上がるので、
     * それより十分大きく空ける。</p>
     */
    private static final double UPSHIFT_CEILING = 0.98;

    /** 変速点を探す刻み [rpm]。見つけた区間の中は直線で補う。 */
    private static final double UPSHIFT_SEARCH_STEP = 25.0;

    /** 落ち方で形を持っていた頃の既定。何も書かれていない古いデータはこの形で読む。 */
    public static final double LEGACY_TORQUE_FALLOFF = 0.45;

    /** 落ち方の範囲。以前のスライダーの範囲と同じ。 */
    private static final double MIN_TORQUE_FALLOFF = 0.1;
    private static final double MAX_TORQUE_FALLOFF = 0.9;

    /**
     * 台地がある車の、高回転側の落ち方の上限。{@link #MAX_TORQUE_FALLOFF} はアイドルのトルクを守るための
     * 上限で、台地の先（高回転側）には要らない。そのまま掛けると、台地の終わりと最高出力回転数が近い車
     * （ターボ車はたいていそう）で出力の山が設定より上へずれる。20 は比 1.024 にあたる。
     */
    private static final double MAX_PLATEAU_FALLOFF = 20.0;

    /** シフトダウン回転数は「シフトアップ後に落ちる回転数」の何割か。1 を超えるとハンチングする。 */
    private static final double DOWNSHIFT_FRACTION = 0.60;

    /** ブレーキの効きが μg の何倍か。1 を超えていないとタイヤの限界まで踏めない。 */
    private static final double BRAKE_MARGIN = 1.22;

    /** サイドブレーキの効きが後軸のグリップの何倍か。1 を超えていないと後輪をロックできない。 */
    private static final double HANDBRAKE_MARGIN = 1.40;

    /** 既定の諸元。 */
    public static final CarSpec DEFAULT = builder().build();

    public static Builder builder() {
        return new Builder();
    }

    /** この諸元を出発点に、一部だけ差し替えた諸元を作る。 */
    public Builder toBuilder() {
        return new Builder(this);
    }

    // ------------------------------------------------------------------
    // 諸元から決まる値
    // ------------------------------------------------------------------

    /**
     * 車体基準での車輪の前後位置 [m]。前が正。<b>原点は重心</b>。
     *
     * <p>重心から前軸までの距離は「<b>後ろ側</b>の荷重配分 × ホイールベース」。
     * 前が重いほど重心は前軸へ寄るので、掛ける相手が入れ替わることに注意。</p>
     */
    public double wheelForwardOffset(Wheel wheel) {
        return (wheel.isFront() ? 1.0 - weightBias : -weightBias) * wheelBase;
    }

    /**
     * 重心から見た前後輪の中点の位置 [m]。前が正。
     *
     * <p><b>車体メッシュの原点は前後輪の中点、エンティティの原点は重心</b>という食い違いを
     * 埋めるための値。前が重いほど重心は前軸へ寄るので、中点は相対的に後ろへ下がる（負になる）。
     * 車体の描画と座席の位置がこれを使う。</p>
     */
    public double axleMidpointOffset() {
        return (0.5 - weightBias) * wheelBase;
    }

    /** その軸が受け持つ静的荷重の割合。 */
    public double weightShare(Wheel wheel) {
        return wheel.isFront() ? weightBias : 1.0 - weightBias;
    }

    /** その輪が付いている軸のトレッド [m]。 */
    public double trackWidth(Wheel wheel) {
        return wheel.isFront() ? frontTrackWidth : rearTrackWidth;
    }

    /**
     * 前後のトレッドの平均 [m]。車全体の幅を 1 つの数で見るところ（ロール慣性・車体の箱）で使う。
     * 軸ごとの計算（輪の位置・ロール剛性・荷重移動）には {@link #trackWidth(Wheel)} を使うこと。
     */
    public double trackWidth() {
        return (frontTrackWidth + rearTrackWidth) / 2.0;
    }

    /** 車体基準での車輪の左右位置 [m]。右が正。 */
    public double wheelRightOffset(Wheel wheel) {
        return (wheel.isLeft() ? -0.5 : 0.5) * trackWidth(wheel);
    }

    /** 前進ギアの段数（整数）。 */
    public int forwardGears() {
        return Math.max(1, (int) Math.round(gearCount));
    }

    /**
     * ギア比。段の間は等比で割り付ける（実車の変速機もおおむねこの並び）。
     *
     * @param gear 1 から {@link #forwardGears()} までの前進ギア。-1 で後退（1 速と同じ比）
     */
    public double gearRatio(int gear) {
        if (gear <= 0) {
            return gear == -1 ? firstGearRatio : 0.0;
        }
        int gears = forwardGears();
        if (gears == 1 || gear >= gears) {
            return gear >= gears ? topGearRatio : firstGearRatio;
        }
        // 割り付けがあれば、その段の位置に置く。1 速と最高段を動かしても形を保って伸び縮みする
        double step = gearSpacing.matches(gears) ? gearSpacing.at(gear) : (double) (gear - 1) / (gears - 1);
        return firstGearRatio * Math.pow(topGearRatio / firstGearRatio, step);
    }

    /** 総減速比。車輪 1 回転あたりエンジンが何回転するか。 */
    public double totalRatio(int gear) {
        return gearRatio(gear) * finalDriveRatio();
    }

    /**
     * エンジンが出すトルク [N*m]。
     *
     * <p>最大トルク回転数を頂点にした放物線。3 つの諸元だけで
     * 「低回転は細く、高回転で頭打ち」という形を作れる。</p>
     *
     * <p>{@link #torquePlateau} があれば、最大トルク回転数からその幅だけ最大トルクを保ち、台地の終わりを
     * 頂点にした放物線で落とす（過給圧を一定に抑えたターボの形。放物線 1 本では「2 つの回転数が離れているのに
     * 最高出力までトルクが落ちない」車を作れない）。<b>幅が 0 なら以前とまったく同じ曲線。</b></p>
     */
    public double engineTorque(double rpm) {
        return engineTorque(rpm, turbo);
    }

    /** そのターボを付けたときの曲線（過給の倍率は掛けない）。換装画面が、付ける前の部品で曲線を見るのに使う。 */
    public double engineTorque(double rpm, Turbo fitted) {
        double plateauEnd = torquePlateauEndRpm(fitted);
        if (rpm <= peakTorqueRpm || plateauEnd <= peakTorqueRpm) {
            double offset = (rpm - peakTorqueRpm) / peakTorqueRpm;
            return Math.max(0.0, peakTorque * (1.0 - torqueFalloff() * offset * offset));
        }
        if (rpm <= plateauEnd) {
            return peakTorque;
        }
        double offset = (rpm - plateauEnd) / plateauEnd;
        return Math.max(0.0, peakTorque * (1.0 - highTorqueFalloff(fitted) * offset * offset));
    }

    /**
     * 最大トルクを保つ幅 [rpm]。<b>部品のターボから決まる</b>（{@link Turbo#hold} × アイドル〜レブの幅）。
     * ターボが無ければ 0（放物線 1 本）。調整画面の項目だったが、タービンと過給圧の制御で決まるものなので部品へ移した。
     */
    public double torquePlateau() {
        return torquePlateau(turbo);
    }

    private double torquePlateau(Turbo fitted) {
        return fitted.present() ? fitted.hold() * Math.max(0.0, redlineRpm - idleRpm) : 0.0;
    }

    /** 最大トルクを保つ区間の終わり [rpm]。台地が無ければ最大トルク回転数そのもの。 */
    public double torquePlateauEndRpm() {
        return torquePlateauEndRpm(turbo);
    }

    private double torquePlateauEndRpm(Turbo fitted) {
        return peakTorqueRpm + Math.max(0.0, torquePlateau(fitted));
    }

    /**
     * 台地の先（高回転側）の落ち方。<b>最高出力回転数と台地の終わりの比から決まる</b>
     * （{@link #torqueFalloff()} と同じ式で、基準が最大トルク回転数から台地の終わりへ替わるだけ）。
     *
     * <p>台地が無ければ {@link #torqueFalloff()} と同じ値。最高出力回転数が台地の終わり以下なら上限で落とす
     * （出力は台地の終わりで最大になる）。</p>
     */
    public double highTorqueFalloff() {
        return highTorqueFalloff(turbo);
    }

    private double highTorqueFalloff(Turbo fitted) {
        double plateauEnd = torquePlateauEndRpm(fitted);
        if (plateauEnd <= peakTorqueRpm) {
            return torqueFalloff();
        }
        double ratio = peakPowerRpm / plateauEnd;
        if (ratio <= 1.0) {
            return MAX_PLATEAU_FALLOFF;
        }
        double falloff = 1.0 / ((ratio - 1.0) * (3.0 * ratio - 1.0));
        return Math.max(MIN_TORQUE_FALLOFF, Math.min(MAX_PLATEAU_FALLOFF, falloff));
    }

    /**
     * トルク曲線の落ち方。<b>最大トルク回転数と最高出力回転数の比から決まる。</b>
     *
     * <p>諸元表に載っているのは「最大トルク ○N·m／○rpm・最高出力 ○ps／○rpm」なので、
     * 形はこの 2 つの回転数で指定する。放物線 {@code T = T0·(1 − f·(x−1)²)}（x は最大トルク
     * 回転数との比）の出力 {@code x·T} が最大になる x を解くと {@code f = 1/((x−1)(3x−1))}。</p>
     *
     * <p>以前の範囲（0.1〜0.9）で頭打ちにする。尖らせすぎると<b>アイドルでトルクが 0 になって
     * 発進できない</b>（最大トルク 8000rpm・落ち方 2.7 ならアイドル 800rpm で 0）。</p>
     */
    public double torqueFalloff() {
        double ratio = peakPowerRpm / peakTorqueRpm;
        if (ratio <= 1.0) {
            return MAX_TORQUE_FALLOFF;
        }
        double falloff = 1.0 / ((ratio - 1.0) * (3.0 * ratio - 1.0));
        return Math.max(MIN_TORQUE_FALLOFF, Math.min(MAX_TORQUE_FALLOFF, falloff));
    }

    /**
     * 落ち方から最高出力回転数を求める（{@link #torqueFalloff()} の逆）。
     *
     * <p>形を落ち方で持っていた頃のデータを読むためにある。{@code torque_falloff} しか
     * 書かれていないプリセットやカーパック、何も書かれていないものは
     * {@link #LEGACY_TORQUE_FALLOFF} で、ここを通して読み替える。</p>
     */
    public static double peakPowerRpmFor(double peakTorqueRpm, double torqueFalloff) {
        double falloff = Math.max(1e-6, torqueFalloff);
        return peakTorqueRpm * (2.0 + Math.sqrt(1.0 + 3.0 / falloff)) / 3.0;
    }

    /**
     * 実際に最高出力が出る回転数 [rpm] と、その出力 [W]。
     *
     * <p>{@link #peakPowerRpm} と違って、落ち方の頭打ちとレブリミットを反映した値。
     * レブより上に置いた最高出力は回しきれないので出ない。</p>
     */
    public double[] actualPeakPower() {
        double bestRpm = idleRpm;
        double best = 0.0;
        for (double rpm = idleRpm; rpm <= redlineRpm; rpm += 10.0) {
            double power = engineTorque(rpm) * rpm * 2.0 * Math.PI / 60.0;
            if (power > best) {
                best = power;
                bestRpm = rpm;
            }
        }
        return new double[]{bestRpm, best};
    }

    /**
     * 補助が許す滑り率。強さ 0 で無効（無限に許す）、1 で最も厳しい。
     *
     * <p>スライダーは「強さ」で持つ。許す滑り率のまま出すと、<b>大きいほど効かない</b>という
     * 直感に反する目盛りになり、1.00 が「ほぼ無効」を意味してしまうため。</p>
     */
    private static double allowedSlip(double strength) {
        if (strength <= 0.0) {
            return Double.POSITIVE_INFINITY;
        }
        double clamped = Math.min(1.0, strength);
        return LOOSEST_AID_SLIP - (LOOSEST_AID_SLIP - STRICTEST_AID_SLIP) * clamped;
    }

    /** マニュアルなら true。 */
    public boolean isManual() {
        return manualTransmission >= 0.5;
    }

    /** 変速で回転を自動で合わせるなら true。オートマは常に合わせる。 */
    public boolean isRevMatching() {
        return !isManual() || revMatch >= 0.5;
    }

    /** トラクションコントロールが許す駆動輪の滑り率。無効なら無限大。 */
    public double tractionControlSlip() {
        return allowedSlip(tractionControl);
    }

    /** ABS が許す制動時の滑り率。無効なら無限大。 */
    public double absSlip() {
        return allowedSlip(abs);
    }

    /** 駆動方式。 */
    public enum Layout { FF, FR, AWD }

    /** 駆動方式（{@code driveLayout} を丸めたもの）。 */
    public Layout layout() {
        int index = (int) Math.round(Math.max(0.0, Math.min(2.0, driveLayout)));
        return Layout.values()[index];
    }

    /** 4WD か。センターデフはこのときだけ効く。 */
    public boolean isAwd() {
        return layout() == Layout.AWD;
    }

    /**
     * 駆動力の後輪配分。0 で FF、1 で FR、4WD なら前後トルク配分。
     *
     * <p><b>駆動方式と配分を 1 つの数字で持っていた頃の名残</b>だが、物理はこの形のほうが扱いやすいので
     * アクセサとして残してある。諸元として持つのは方式（{@code driveLayout}）と配分（{@code torqueSplit}）。
     * 1 本で持っていた頃は 0 と 1 だけ「方式の選択」で間が「4WD の配分」と意味が違い、
     * FR と FF を行き来するのにスライダーを端まで動かす必要があった。</p>
     */
    public double driveBias() {
        return switch (layout()) {
            case FF -> 0.0;
            case FR -> 1.0;
            case AWD -> torqueSplit;
        };
    }

    /** その輪が受け持つ駆動力の割合。 */
    public double driveShare(Wheel wheel) {
        double bias = driveBias();
        return (wheel.isFront() ? 1.0 - bias : bias) / 2.0;
    }

    /** その輪が受け持つ制動力の割合。 */
    public double brakeShare(Wheel wheel) {
        return (wheel.isFront() ? brakeBias() : 1.0 - brakeBias()) / 2.0;
    }

    /** 停車時にその輪へかかる荷重 [N]。前後で違うので輪ごとに聞くこと。 */
    public double staticWheelLoad(Wheel wheel) {
        return mass * CarPhysics.GRAVITY * weightShare(wheel) / 2.0;
    }

    /** その輪が付いている軸のスタビライザーの強さ [N/m]。 */
    public double antiRollStiffness(Wheel wheel) {
        return wheel.isFront() ? frontAntiRollStiffness : rearAntiRollStiffness;
    }

    /**
     * その輪が付いている軸がリジッドアクスルか。
     *
     * <p>リジッドは左右の輪を 1 本の車軸でつなぎ、バネはタイヤより内側
     * （{@link #SOLID_AXLE_SPRING_SPAN}）で車軸と車体の間に入る。縮みきりと伸びきりはタイヤの位置にあり、
     * タイヤが動ける範囲は独立懸架と同じ 0〜ストローク。片輪が段に乗ると軸ごと傾き、
     * 内側のバネは軸の傾きに逆らう力が弱いので、対角の輪が浮きにくい。
     * スタビは軸と車体の傾きの差に効く。解き方は {@code CarPhysics#solveSolidAxle}。</p>
     */
    public boolean isSolidAxle(Wheel wheel) {
        return (wheel.isFront() ? frontSolidAxle : rearSolidAxle) >= 0.5;
    }

    /**
     * リジッドアクスルの軸の、車体に対する傾き [rad]。左右のタイヤの位置でのサス長から。
     * 正で「左が高い」（左のサス長が短い）＝軸は右下がりで、タイヤの上は右へ倒れる。
     * 描画（{@code CarObjRenderer}）とタイヤの当たり判定（{@link CarBody#tireRims}）が同じ式で傾ける。
     */
    public double solidAxleTilt(Wheel wheel, double leftLength, double rightLength) {
        return Math.atan2(rightLength - leftLength, trackWidth(wheel));
    }

    /**
     * その輪が付いている軸のロールセンター高 [m]（接地面から）。
     *
     * <p><b>横力のうちロールセンターの高さぶんは、バネを通らずリンクを通って直接タイヤへ届く</b>
     * （幾何学的な荷重移動、Balkwill『Performance Vehicle Dynamics』）。軸の横力を {@code Fy}、
     * ロールセンター高を {@code h_rc} とすると {@code Fy · h_rc / トレッド} が外輪へ即座に移り、
     * 残りの腕（重心高 − ロール軸の高さ）ぶんだけが車体を傾けてバネ・スタビ経由で移る。</p>
     *
     * <ul>
     *   <li><b>荷重移動の合計は変わらない</b>（{@code m·ay·h/t} で決まっている）。変わるのは
     *       前後の配分と、ロールを待たずに移るぶんの割合</li>
     *   <li>前を高くすると前へ多く移ってアンダー、後ろを高くするとオーバー。
     *       スタビと同じ向きに効くが、<b>ロールを増やさずに</b>配分を動かせる</li>
     *   <li>ロールを待たないので、舵を入れた瞬間の配分が定常と違う（過渡の性格が変わる）</li>
     * </ul>
     *
     * <p><b>重心高に対する割合で持つ。</b>重心高は車高から決まる値なので、メートルで持つと
     * タイヤ半径やストロークを動かしたときに取り残され、<b>ロールセンターが重心より上</b>
     * （旋回で内側へ傾く車）が黙って作れてしまう。</p>
     */
    public double rollCenterHeight(Wheel wheel) {
        return (wheel.isFront() ? frontRollCenter : rearRollCenter) * cgHeight();
    }

    /**
     * 重心の位置でのロール軸の高さ [m]。前後のロールセンターを結んだ線を重心で読む。
     * 車体を傾ける腕は {@code cgHeight() − これ}。
     */
    public double rollAxisHeight() {
        double front = rollCenterHeight(Wheel.FRONT_LEFT);
        double rear = rollCenterHeight(Wheel.REAR_LEFT);
        // 重心から前軸までの距離の割合だけ、前から後ろへ寄る
        return front + (rear - front) * wheelForwardOffset(Wheel.FRONT_LEFT) / wheelBase;
    }

    /**
     * 軸ごとのロール剛性 [N*m/rad]。バネは {@code k·t²/2}、スタビは {@code k·t²}
     * （左右で逆向きに効くぶん腕が 2 倍）。
     */
    public double rollStiffness(Wheel wheel) {
        double track = trackWidth(wheel);
        double track2 = track * track;
        return suspensionStiffness(wheel) * track2 / 2.0 + antiRollStiffness(wheel) * track2;
    }

    /**
     * 定常旋回での<b>横方向の荷重移動のうち前軸が受け持つ割合</b>（LLTD）。
     *
     * <p>アンダーかオーバーかを決める数字。ロールセンターが地面にあるときは
     * ロール剛性の前後配分そのものになる。</p>
     *
     * <pre>
     *   前のモーメントの割合 M = (前軸の横力の割合 × 前の RC 高 + ロール剛性の前配分 × (重心高 − ロール軸)) / 重心高
     *   前 = (M / 前トレッド) / (M / 前トレッド + (1 − M) / 後トレッド)
     * </pre>
     *
     * <p>軸が受け持つのはモーメントで、<b>荷重に直すときにその軸のトレッドで割る</b>。同じモーメントでも
     * トレッドの狭い軸ほど多くの荷重が動く。前後のトレッドが同じなら {@code M} そのもの。</p>
     */
    public double frontLoadTransferShare() {
        double h = cgHeight();
        double front = rollStiffness(Wheel.FRONT_LEFT);
        double total = front + rollStiffness(Wheel.REAR_LEFT);
        double elasticShare = total > 0.0 ? front / total : 0.5;
        if (h <= 0.0) {
            double frontLoad = elasticShare / frontTrackWidth;
            return frontLoad / (frontLoad + (1.0 - elasticShare) / rearTrackWidth);
        }
        // 定常では前軸の横力は重心の前後位置で割り付く（静的な荷重配分と同じ比）
        double geometric = weightBias * rollCenterHeight(Wheel.FRONT_LEFT);
        double elastic = elasticShare * (h - rollAxisHeight());
        double moment = (geometric + elastic) / h;
        double frontLoad = moment / frontTrackWidth;
        return frontLoad / (frontLoad + (1.0 - moment) / rearTrackWidth);
    }

    /**
     * 定常旋回での 1G あたりのロール角 [rad/G]（ロールグラディエント）。
     * 車体を傾けるのは {@code 重心高 − ロール軸} の腕だけ。
     */
    public double rollGradient() {
        double total = rollStiffness(Wheel.FRONT_LEFT) + rollStiffness(Wheel.REAR_LEFT);
        if (total <= 0.0) {
            return 0.0;
        }
        return mass * CarPhysics.GRAVITY * (cgHeight() - rollAxisHeight()) / total;
    }

    // ------------------------------------------------------------------
    // ステアリングのジオメトリ（Balkwill『Performance Vehicle Dynamics』）
    // ------------------------------------------------------------------

    /**
     * その輪の、ハンドルの角度から<b>幾何だけで</b>決まる切れ角 [rad]。正で右。
     * アッカーマンとトー。ロールや横力で変わるぶんは {@link CarPhysics} が足す。
     *
     * <p><b>アッカーマン。</b>後軸の延長線上に旋回中心を置いたとき、内輪はそこへ向くのに
     * 外輪より深く切れていなければならない（{@code tan δ = L / (R ∓ t/2)}）。
     * 1 でこの幾何どおり、0 で左右平行、負で内輪のほうが浅い（アンチ）。
     * 幾何どおりが正しいのはタイヤが滑らない低速だけで、<b>横 G が掛かると内輪は荷重が
     * 抜け、荷重感度のぶん小さいスリップ角でピークを迎える</b>。そこで内輪を浅く切るほうが
     * 両輪をそろってピーク付近で使える、というのが Balkwill の議論。
     * 高速の小さな切れ角では左右差が {@code δ²·t/L} 程度しか付かないので、
     * 効くのはヘアピン・駐車・フルカウンターのドリフトのような大舵角の場面。</p>
     *
     * <p><b>トー。</b>片輪あたりの角度で、正でトーイン（左輪は右へ、右輪は左へ向く）。
     * 左右で打ち消し合うので直進では横力の合計は 0 だが、荷重移動で外輪が重くなると
     * 釣り合いが崩れる。後ろのトーインは、重くなった外後輪が旋回の内へ向くので安定側。
     * タイヤが互いに押し合うぶん、転がり抵抗も増える（力の向きから自然に出る）。</p>
     *
     * @param steer ハンドルの角度（前輪の平均的な切れ角）[rad]。後輪には 0 を渡す
     */
    public double staticSteer(Wheel wheel, double steer) {
        double toe = wheel.isFront() ? frontToe : rearToe;
        double angle = wheel.isLeft() ? toe : -toe;
        if (!wheel.isFront()) {
            return angle;
        }
        if (ackermann != 0.0 && steer != 0.0) {
            // 旋回中心は後軸の延長線上、車体中心から R = L / tan δ。
            // その輪の左右位置 y から見た向きが幾何どおりの切れ角。
            // tan を使わず atan2 で解くのは、切れ角が 90 度に近づいても発散させないため。
            // 内輪は旋回中心が自分の内側へ入った時点で幾何の角度が 90 度を越えるので、そこで頭打ちにする
            double sin = Math.sin(steer);
            double ideal = Math.atan2(wheelBase * sin,
                    wheelBase * Math.cos(steer) - wheelRightOffset(wheel) * sin);
            ideal = Math.max(-Math.PI / 2.0, Math.min(Math.PI / 2.0, ideal));
            steer += ackermann * (ideal - steer);
        }
        return steer + angle;
    }

    /**
     * ロールステアと横力コンプライアンスステアが作る、定常旋回での<b>アンダーステア勾配の上乗せ</b> [rad/G]。
     *
     * <p>定常旋回で必要なハンドル角は {@code L/R + (前スリップ角 − 後スリップ角)} に加えて、
     * 前輪が旋回の外へ逃げたぶんと、後輪が旋回の内へ向いたぶん（後輪が前輪と同じ向きに切れると
     * 車はそれだけ曲がらなくなる）を足したものになる。どちらも横 G に比例するので、
     * 係数の合計がそのまま勾配に乗る。ロールステアはロール角 × 係数なので、
     * 1G あたりのロール角（{@link #rollGradient}）を掛けて同じ単位にそろえる。</p>
     *
     * <p>Balkwill の言う「アンダーステア勾配はタイヤだけで決まるのではない」の中身。
     * タイヤの横剛性が荷重に比例しているこのモデルでは、タイヤと荷重配分だけだと
     * 勾配がほぼ 0 になる（ニュートラル）ので、実車らしい弱アンダーはここで作れる。</p>
     */
    public double steerUndersteerGradient() {
        return frontSteerUndersteerGradient()
                + rearComplianceSteer + rearRollSteer * rollGradient();
    }

    /** 上のうち前軸のぶん [rad/G]。前輪がハンドル角より浅くなる量。 */
    public double frontSteerUndersteerGradient() {
        return frontComplianceSteer + frontRollSteer * rollGradient();
    }

    /** その輪の静的キャンバー [rad]。負でネガティブ。 */
    public double camber(Wheel wheel) {
        return wheel.isFront() ? frontCamber : rearCamber;
    }

    /**
     * キャスターで前輪が傾く量 [rad]（右へ傾くのが正）。タイヤの切れ角 {@code steer}（正で右）に対して
     * {@code sin(キャスター)·sin(切れ角)}。
     *
     * <p><b>左右とも曲がる側へ傾く。</b>外輪はネガティブキャンバーが、内輪はポジティブキャンバーが付くのと同じことで、
     * どちらも路面に対しては旋回の内へ倒れる。切れ角に比例するので、効くのは低速の小回りと大きく切ったとき。
     * 100km/h のコーナー（切れ角 2〜3°）では 0.3° ほどしか付かない。</p>
     *
     * <p>キングピン傾角は入れていない（左右とも外へ倒す向きで、切れ角の 2 乗に比例する。小回りでキャスターを少し打ち消す）。</p>
     */
    public double casterLean(double steer) {
        return Math.sin(caster) * Math.sin(steer);
    }

    /**
     * その輪のバネ定数 [N/m]。
     *
     * <p><b>停車時の沈み込みがストロークの一定割合（{@link #staticSag}）になる硬さ</b>として決まる。バネは
     * 「何 N/m か」より「どれだけ沈むか」で性格が決まるうえ、独立に持つと
     * <b>車重や荷重配分を変えたときに追従せず、前下がりになったり底付きしたりする</b>。
     * この形にしておくと、荷重に比例して硬さが動くので沈み込みも固有振動数も前後で揃い、
     * 車重を 2 倍にしても姿勢が変わらない。</p>
     */
    public double suspensionStiffness(Wheel wheel) {
        return staticWheelLoad(wheel) / (staticSag * suspensionMaxLength);
    }

    /** 前輪のバネ定数 [N/m]。 */
    public double frontSuspensionStiffness() {
        return suspensionStiffness(Wheel.FRONT_LEFT);
    }

    /** 後輪のバネ定数 [N/m]。 */
    public double rearSuspensionStiffness() {
        return suspensionStiffness(Wheel.REAR_LEFT);
    }

    /**
     * その輪のダンパー減衰係数 [N*s/m]。{@code rebound} が true なら伸び側、false なら縮み側。
     *
     * <p>諸元が持つのは<b>減衰比</b>（臨界減衰に対する割合）で、係数は
     * <b>その輪のバネと分担荷重から</b>解く（{@code c = 2 * ζ * sqrt(k * m)}）。
     * N*s/m で持つと、ストロークや車重を動かしたときに減衰だけが取り残される
     * （バネはストロークと荷重から決まるので、同じ係数でも減衰比が勝手に変わる）。
     * 前後共通の 1 つの係数で持っていた頃は、荷重配分を入れた時点で前 0.40／後 0.51 とずれていた。</p>
     */
    public double suspensionDamping(Wheel wheel, boolean rebound) {
        double cornerMass = mass * weightShare(wheel) / 2.0;
        return 2.0 * dampingRatio(wheel, rebound) * Math.sqrt(suspensionStiffness(wheel) * cornerMass);
    }

    /**
     * センターデフが、前後の回転を揃えるのに要るトルクのうち何割を移すか。締結の強さの 2 乗。
     *
     * <p><b>強さをそのまま割合にすると、目盛りの下の方に変化が詰まる。</b>揃えきれなかった
     * 回転差は {@code (1−割合)/割合} で残るので、0.1 で既にかなり締まり、0.5 から上はほぼ直結になる。
     * 2 乗にすると、駆動配分 0.65 の車が砂利で舵＋全開したときの最大スリップ角が
     * 0.3 で 20°、0.5 で 10°、0.7 で 7° と、0〜0.7 にかけてなめらかに締まる。</p>
     */
    public double centerDiffLockFraction() {
        return centerDiffLock * centerDiffLock;
    }

    /**
     * タイヤの横剛性 [1/rad]（荷重 1N あたり）。調整画面の値に、履いているタイヤの剛性の倍率を掛けたもの。
     * <b>物理はこちらを使う</b>（{@code corneringStiffness()} は調整画面の値そのもの）。
     */
    public double effectiveCorneringStiffness() {
        return corneringStiffness * tire.stiffness();
    }

    /** タイヤの縦剛性（荷重 1N あたり）。横と同じくタイヤの剛性の倍率を掛けたもの。 */
    public double effectiveLongitudinalStiffness() {
        return longitudinalStiffness * tire.stiffness();
    }

    /** その輪の減衰比。{@code rebound} が true なら伸び側。 */
    public double dampingRatio(Wheel wheel, boolean rebound) {
        if (wheel.isFront()) return rebound ? frontReboundDamping : frontBumpDamping;
        return rebound ? rearReboundDamping : rearBumpDamping;
    }

    /**
     * その輪のバンプストップのバネ定数 [N/m]。縮みきった先で受け止める硬さ。
     *
     * <p>停車時荷重ぶんを {@link #BUMP_STOP_TRAVEL} で受け止める硬さ。車重に追従しないと、
     * 重い車では底付きした先が素通しになって<b>旋回中に横転する</b>。</p>
     */
    public double bumpStopStiffness(Wheel wheel) {
        return staticWheelLoad(wheel) / BUMP_STOP_TRAVEL;
    }

    /**
     * 停車時に落ち着くサスペンションの長さ [m]。
     *
     * <p>バネを荷重から決めているので、沈み込みは常にストロークの
     * {@link #staticSag} 倍。前後で揃うので停車中に車体は傾かない。</p>
     */
    public double staticSuspensionLength(Wheel wheel) {
        return suspensionMaxLength - staticWheelLoad(wheel) / suspensionStiffness(wheel);
    }

    /**
     * 停車時のシャシー基準面の地上高 [m]。スポーン位置を決めるのに使う。
     * 前後で硬さが違うと車体は傾くので、その中間を取る。
     */
    /**
     * タイヤが「実際に働かせる」荷重 [N]。グリップの上限も、横と縦の剛性もこれに比例する。
     *
     * <p>実車のタイヤは荷重を倍にしてもグリップが倍にならない（荷重感度）。
     * <b>荷重移動が操縦性を変えるのはこの性質があるから</b>で、比例のままだと
     * 内輪から外輪へ荷重を移しても軸の合計は変わらず、スタビの前後配分がアンダー／オーバーに
     * ほとんど効かない（実測で前のロール剛性配分を 31%→76% に振っても、0.8G の
     * アンダーステア勾配が 0.31→0.41 deg/g しか動かなかった）。</p>
     *
     * <p>{@code Fz0 · (Fz / Fz0)^(1 − 感度)}。基準の {@code Fz0} は<b>その輪の停車時荷重</b>なので、
     * 停車時と直進では感度をいくつにしても何も変わらず、係数は車格に依らない無次元のまま。
     * グリップと剛性を同じ割合で下げるので、ピークに達するスリップ角と滑り率も変わらない。</p>
     */
    public double tireLoadFactor(Wheel wheel, double load) {
        double reference = staticWheelLoad(wheel);
        if (tireLoadSensitivity <= 0.0 || load <= 0.0 || reference <= 0.0) {
            return load;
        }
        return reference * Math.pow(load / reference, 1.0 - tireLoadSensitivity);
    }

    public double staticRideHeight() {
        double front = staticSuspensionLength(Wheel.FRONT_LEFT);
        double rear = staticSuspensionLength(Wheel.REAR_LEFT);
        return (front + rear) / 2.0 + wheelRadius;
    }

    /**
     * 重心高（接地面から） [m]。
     *
     * <p><b>停車時の車高そのもの。</b>重心はシャシー基準面のあたりに来るので、
     * タイヤを大きくしてもストロークを伸ばしても、重心は車体と一緒に上がる。
     * 独立に持っていると、タイヤ半径 110cm の車で<b>重心が車軸より下</b>という
     * 組み合わせが作れてしまう。</p>
     */
    public double cgHeight() {
        return staticRideHeight();
    }

    /** ヨー方向の慣性モーメント [kg*m^2]。回転半径をホイールベースの半分で見る。 */
    public double yawInertia() {
        return mass * square(YAW_GYRATION * wheelBase);
    }

    /** ピッチ方向の慣性モーメント [kg*m^2]。 */
    public double pitchInertia() {
        return mass * square(PITCH_GYRATION * wheelBase);
    }

    /** ロール方向の慣性モーメント [kg*m^2]。腕はホイールベースではなくトレッド。 */
    public double rollInertia() {
        return mass * square(ROLL_GYRATION * trackWidth());
    }

    /**
     * 車輪 1 本の慣性モーメント [kg*m^2]。
     *
     * <p>半径の 2 乗で効く。エンジンと変速機のぶんは {@code engineInertia} として別に持ち、
     * 総減速比の 2 乗を掛けて車輪側へ換算する（ギアによって効き方が変わるので混ぜられない）。</p>
     */
    public double wheelInertia() {
        return 0.5 * WHEEL_MASS * square(wheelRadius);
    }

    /**
     * タイヤが乗り越えられる段差の高さ [m]。これより上まで続くものは壁として扱う。
     *
     * <p>剛体の車輪が越えられる段差の幾何的な上限は<b>半径そのもの</b>（接触点が車軸の
     * 高さに来ると必要な力が発散する）。ただし Minecraft の地形は 1m 刻みなので、
     * 小さいタイヤでも 1 ブロックは登れないと平地で詰む。両方の下からの制約を取る。</p>
     */
    public double maxClimbStep() {
        return Math.max(MIN_CLIMB_STEP, wheelRadius);
    }

    /**
     * 制動力の前輪配分。
     *
     * <p><b>1G で制動しているときの前軸荷重の割合。</b>静的な配分に、荷重移動ぶん
     * （重心高 ÷ ホイールベース）が乗る。固定にしておくと、荷重配分や重心高を変えた
     * ときに後輪だけ先にロックして尻が出る。</p>
     */
    public double brakeBias() {
        return Math.min(0.95, weightBias + cgHeight() / wheelBase);
    }

    /**
     * ブレーキの減速度 [m/s^2]。
     *
     * <p>タイヤが出せるのは μg までなので、それを少し超える踏力を用意する
     * （超えていないとタイヤの限界まで踏めず、ABS も介入しない）。</p>
     */
    public double brakeDecel() {
        return tireFriction * CarPhysics.GRAVITY * BRAKE_MARGIN;
    }

    /**
     * サイドブレーキの減速度 [m/s^2]。後輪だけに掛かり、ABS を通さない。
     *
     * <p>後輪を<b>ロックさせて車を回すための装置</b>なので、後軸のグリップを
     * 上回っていなければ意味がない。効くのは後軸だけなので、後軸の荷重割合で決まる。</p>
     */
    public double handbrakeDecel() {
        return tireFriction * CarPhysics.GRAVITY * (1.0 - weightBias) * HANDBRAKE_MARGIN;
    }

    /**
     * 終減速比。<b>ギアリングに効くのは 総減速比 ÷ タイヤ半径</b>なので、半径に比例させる。
     *
     * <p>そこへ {@link #finalDriveScale}（既定 1）を掛ける。全部の段をまとめて低く・高くする入り口で、
     * 倍率で持つのは、<b>タイヤ半径を変えても加速とレブでの速度が変わらない</b>性質を残すため
     * （比そのもので持つと、半径を変えたときにギアリングごと動く）。</p>
     */
    public double finalDriveRatio() {
        return baseFinalDriveRatio() * (finalDriveScale > 0.0 ? finalDriveScale : 1.0);
    }

    /** 倍率を掛ける前の終減速比（タイヤ半径から決まる値）。車種の {@code final_drive} を倍率に直すのに使う。 */
    public double baseFinalDriveRatio() {
        return FINAL_DRIVE_PER_RADIUS * wheelRadius;
    }

    /**
     * その段から 1 つ上の段への比。等比の車はどの段でも {@link #gearStep()} と同じ。
     * 割り付けのある車（{@link #gearSpacing}）は段ごとに違う。
     */
    public double gearStep(int gear) {
        int gears = forwardGears();
        if (gear < 1 || gear >= gears || !gearSpacing.matches(gears)) {
            return gearStep();
        }
        return gearRatio(gear + 1) / gearRatio(gear);
    }

    /** 隣り合う段の比。等比で割り付けたときの値で、割り付けのある車では段をならした値になる。 */
    public double gearStep() {
        int gears = forwardGears();
        if (gears <= 1) {
            return topGearRatio / firstGearRatio;
        }
        return Math.pow(topGearRatio / firstGearRatio, 1.0 / (gears - 1));
    }

    /**
     * 自動でシフトアップする回転数 [rpm]。<b>次の段へ上げたほうが駆動力が大きくなる回転数</b>。
     *
     * <p>車輪の回転が同じなら、段 n の駆動力は {@code T(r)·R}、次の段は
     * {@code T(r·s)·R·s}（s は段の比）。前者が後者を下回った瞬間が上げどき
     * （Balkwill『Performance Vehicle Dynamics』の駆動力の包絡線）。
     * 最大トルク回転数より下では必ず今の段のほうが強いので、そこから探す。</p>
     *
     * <p>以前は一律にレブの 88.6% だったが、既定の曲線では<b>レブまで回しても今の段のほうが
     * 強い</b>（7000rpm で 280 対 233N·m 相当）ので、上げるたびに駆動力を捨てていた。
     * 見つからなければレブの手前（{@link #UPSHIFT_CEILING}）で上げる。</p>
     */
    public double upshiftRpm() {
        return upshiftRpmFor(gearStep());
    }

    /** その段から上げる回転数 [rpm]。段の比が段ごとに違う車では、段ごとに上げどきが変わる。 */
    public double upshiftRpm(int gear) {
        return upshiftRpmFor(gearStep(gear));
    }

    private double upshiftRpmFor(double step) {
        double ceiling = redlineRpm * UPSHIFT_CEILING;
        if (forwardGears() <= 1) {
            return ceiling;
        }
        double previousRpm = Math.min(peakTorqueRpm, ceiling);
        double previousMargin = upshiftMargin(previousRpm, step);
        for (double rpm = previousRpm + UPSHIFT_SEARCH_STEP; rpm <= ceiling; rpm += UPSHIFT_SEARCH_STEP) {
            double margin = upshiftMargin(rpm, step);
            if (margin < 0.0) {
                // 符号が変わった区間の中を直線で補う
                double t = previousMargin / (previousMargin - margin);
                return previousRpm + t * (rpm - previousRpm);
            }
            previousRpm = rpm;
            previousMargin = margin;
        }
        return ceiling;
    }

    /** 今の段の駆動力から、次の段へ上げたときの駆動力を引いたもの（トルク換算）。 */
    private double upshiftMargin(double rpm, double step) {
        // 上げた先の回転がアイドルを割るなら、アイドルで下支えされる
        return engineTorque(rpm) - step * engineTorque(Math.max(idleRpm, rpm * step));
    }

    /**
     * 自動でシフトダウンする回転数 [rpm]。
     *
     * <p><b>シフトアップ直後に落ちる回転数（アップ回転数 × 段の比）より下</b>でなければ、
     * 上げた瞬間に下げ条件が成立して往復する。段数やギア比を変えると段の比が変わるので、
     * そこから決める。アイドルは下回らせない。</p>
     */
    public double downshiftRpm() {
        return Math.max(idleRpm * 1.3, upshiftRpm() * gearStep() * DOWNSHIFT_FRACTION);
    }

    /** その段から下げる回転数 [rpm]。<b>1 つ下の段から上げた直後に落ちる回転数</b>より下に置く。 */
    public double downshiftRpm(int gear) {
        if (gear <= 1) {
            return downshiftRpm();
        }
        return Math.max(idleRpm * 1.3, upshiftRpm(gear - 1) * gearStep(gear - 1) * DOWNSHIFT_FRACTION);
    }

    /**
     * 最高段でレブリミットまで回しきったときの速度 [m/s]。
     *
     * <p><b>この車が構造上出せる速度</b>。駆動輪はレブリミットで回転を抑えているので、
     * これより速くは走れない（{@code CarPhysics} が前進の上限にも使う）。実際の最高速は
     * 抵抗と釣り合う速度で決まり、ふつうはこれより下。</p>
     */
    public double topGearSpeed() {
        double ratio = totalRatio(forwardGears());
        if (ratio <= 0.0) {
            return 0.0;
        }
        return redlineRpm * 2.0 * Math.PI / 60.0 / ratio * wheelRadius;
    }

    /**
     * グリップで決まる最大の前後加速度 [m/s^2]。前後の荷重移動を入れた値。
     *
     * <p>加速すると荷重が {@code m·a·h/L} だけ後ろへ移る。駆動輪 i が受け持つ駆動力
     * {@code F·d_i} がその輪のグリップ {@code μ·W_i} に届いたところが上限なので、
     * 後軸は {@code μg(1−配分)/(d_r − μh/L)}、前軸は {@code μg·配分/(d_f + μh/L)}。
     * 後輪駆動は移った荷重でむしろ得をし、前輪駆動は損をする。</p>
     *
     * <p>荷重感度・ロール・路面は入れていない。舗装路を直進するときの目安。</p>
     */
    public double tractionLimitAccel() {
        double mu = tireFriction;
        double transfer = mu * cgHeight() / wheelBase;
        double rearShare = driveBias();
        double frontShare = 1.0 - rearShare;
        double limit = mu * CarPhysics.GRAVITY; // 全輪を使いきってもこれ以上は出ない
        if (rearShare > transfer) {
            limit = Math.min(limit, mu * CarPhysics.GRAVITY * (1.0 - weightBias) / (rearShare - transfer));
        }
        if (frontShare > 0.0) {
            limit = Math.min(limit, mu * CarPhysics.GRAVITY * weightBias / (frontShare + transfer));
        }
        return limit;
    }

    /**
     * その速度でエンジンが出せる最大の加速度 [m/s^2]。いちばん速く加速できる段で見た値。グリップは入れない。
     *
     * <p><b>回転部分の慣性を見かけの質量として足すこと。</b>エンジンの慣性は総減速比の 2 乗で
     * 車輪側へ効くので（{@code CarPhysics#effectiveWheelInertia} と同じ換算）、既定の 1 速では
     * {@code 0.25 × 20.7² / 0.45² ≈ 530kg} も車が重くなったのと同じになる。入れないと、
     * 200N·m の車で実測 0.42G のところを 0.65G と見積もった。</p>
     *
     * <p>転がり抵抗と空気抵抗も引いてある（実際に出る加速度と比べられるように）。
     * レブを超える段は使えない。回転がアイドルを割る速度ではアイドルで下支えされる。</p>
     */
    /**
     * 平らな舗装路で全開を続けたときの最高速の目安 [m/s]。<b>エンジンの力が抵抗に勝てなくなる速度</b>で、
     * 最高段でレブまで回した速度（{@link #topGearSpeed}）が上限。
     *
     * <p>換装画面で空力部品の最高速への影響を見せるためのもの。ターボは全開で回転を保ったときのブースト
     * （{@code CarPhysics#updateBoost} が落ち着く先）で数える。ダウンフォースで増える転がり抵抗は入れていない
     * （空気抵抗に比べて小さい）。</p>
     */
    public double estimatedTopSpeed() {
        double best = 0.0;
        double limit = topGearSpeed();
        for (double speed = 0.5; speed <= limit; speed += 0.25) {
            double resistance = mass * resistanceAccel(speed);
            boolean ahead = false;
            for (int gear = 1; gear <= forwardGears() && !ahead; gear++) {
                double ratio = totalRatio(gear);
                double rpm = speed / wheelRadius * ratio * 60.0 / (2.0 * Math.PI);
                if (rpm >= redlineRpm) {
                    continue;
                }
                double force = fullThrottleTorque(Math.max(idleRpm, rpm)) * ratio * drivetrainEfficiency / wheelRadius;
                ahead = force > resistance;
            }
            if (ahead) {
                best = speed;
            }
        }
        return best;
    }

    /**
     * 全開で回したときの最高出力 [W]。<b>ターボはブーストが乗りきった先で数える</b>。
     *
     * <p>{@link #actualPeakPower()} はエンジン単体（ブースト無し）の値。レースの
     * レギュレーションで比べるのは、実際に路面へ出せる力なのでこちら。</p>
     */
    public double peakPowerWithBoost() {
        // 刻みは 10rpm の倍数に固定する。アイドルから数えると、アイドルを動かすだけで刻みがずれて
        // 値が細かく揺れ、上限の際で「アイドル回転数で出力が変わる」ように見えてしまう
        double best = fullThrottleTorque(redlineRpm) * redlineRpm * 2.0 * Math.PI / 60.0;
        for (double rpm = Math.ceil(idleRpm / 10.0) * 10.0; rpm <= redlineRpm; rpm += 10.0) {
            best = Math.max(best, fullThrottleTorque(rpm) * rpm * 2.0 * Math.PI / 60.0);
        }
        return best;
    }

    /** 全開で回転を保ったときのトルク [N*m]。ターボはブーストが落ち着いた先で数える。 */
    private double fullThrottleTorque(double rpm) {
        double torque = engineTorque(rpm);
        if (!turbo.present()) {
            return torque;
        }
        double span = Math.max(1.0, redlineRpm - idleRpm);
        double rev = Math.max(0.0, Math.min(1.0, (rpm - idleRpm) / span));
        double spool = Math.max(0.0, Math.min(1.0, (rev - turbo.spoolFrom()) / (turbo.spoolFull() - turbo.spoolFrom())));
        return torque * (1.0 + turbo.boostGain() * spool * spool * (3.0 - 2.0 * spool));
    }

    public double engineLimitAccel(double speed) {
        double best = 0.0;
        for (int gear = 1; gear <= forwardGears(); gear++) {
            double ratio = totalRatio(gear);
            double rpm = Math.abs(speed) / wheelRadius * ratio * 60.0 / (2.0 * Math.PI);
            if (rpm >= redlineRpm) {
                continue;
            }
            double force = engineTorque(Math.max(idleRpm, rpm)) * ratio * drivetrainEfficiency / wheelRadius;
            double rotating = (Wheel.VALUES.length * wheelInertia() + engineInertia * ratio * ratio)
                    / square(wheelRadius);
            double accel = (force - mass * resistanceAccel(speed)) / (mass + rotating);
            best = Math.max(best, accel);
        }
        return best;
    }

    /**
     * その速度で、エンジンがグリップをどれだけ上回っているか [m/s^2]。正ならグリップ律速。
     *
     * <p>エンジン側は抵抗を引いた実際の加速度なので、グリップ側からも同じだけ引いて比べる。</p>
     */
    public double tractionMargin(double speed) {
        return engineLimitAccel(speed) - (tractionLimitAccel() - resistanceAccel(speed));
    }

    /** 転がり抵抗と空気抵抗による減速度 [m/s^2]（舗装路・直進）。 */
    private double resistanceAccel(double speed) {
        return rollingResistance + dragForce(speed) / mass;
    }

    /**
     * その速度での空気抵抗 [N]。½ρ・CdA・v²。
     *
     * <p><b>力で持つこと。</b>減速度で持つと、車重を変えても空気抵抗による減速が同じになり、
     * 重い車ほど空気に負けにくいという当たり前の性質が消える。</p>
     */
    public double dragForce(double speed) {
        return 0.5 * AIR_DENSITY * effectiveDragArea() * speed * speed;
    }

    /**
     * 実際に効いている空気抵抗の面積 [m^2]。車体のぶんに、ダウンフォースを作るために
     * 増えるぶん（{@link #DOWNFORCE_PER_DRAG}）を足したもの。
     */
    public double effectiveDragArea() {
        return dragArea + (effectiveDownforceArea(true) + effectiveDownforceArea(false)) / DOWNFORCE_PER_DRAG;
    }

    /**
     * 実際に効いている前軸（または後軸）のダウンフォースの面積 [m^2]。
     * 調整画面のぶん（車体そのもの）に、付けている空力部品のぶん（{@link #partAero}）を足したもの。
     */
    public double effectiveDownforceArea(boolean front) {
        return front ? frontDownforceArea + partAero.front() : rearDownforceArea + partAero.rear();
    }

    /** その速度で前軸（または後軸）に掛かるダウンフォース [N]。½ρ・ClA・v²。 */
    public double downforce(boolean front, double speed) {
        return 0.5 * AIR_DENSITY * effectiveDownforceArea(front) * speed * speed;
    }

    /** 前軸と後軸を合わせたダウンフォース [N]。 */
    public double totalDownforce(double speed) {
        return downforce(true, speed) + downforce(false, speed);
    }

    /** ダウンフォースのうち前軸が受け持つ割合。ダウンフォースが無ければ 0。 */
    public double downforceFrontShare() {
        double front = effectiveDownforceArea(true);
        double total = front + effectiveDownforceArea(false);
        return total > 0.0 ? front / total : 0.0;
    }

    /**
     * ダウンフォースでグリップが何倍になるか（車全体）。ダウンフォースが無ければ 1。
     *
     * <p>グリップは荷重に比例しない（{@link #tireLoadFactor}）ので、荷重が増えたぶんを
     * 同じ荷重感度で割り引く。μg を前提にしている運転補助とブレーキの効きは、
     * これを掛けないと<b>グリップが増えたのに舵とブレーキだけ車重ぶんのまま</b>になる。</p>
     */
    public double aeroGripFactor(double speed) {
        double weight = mass * CarPhysics.GRAVITY;
        return loadGain((weight + totalDownforce(speed)) / weight);
    }

    /** 前軸（または後軸）だけで見た {@link #aeroGripFactor}。 */
    public double axleAeroGripFactor(boolean front, double speed) {
        double weight = mass * CarPhysics.GRAVITY * (front ? weightBias : 1.0 - weightBias);
        if (weight <= 0.0) {
            return 1.0;
        }
        return loadGain((weight + downforce(front, speed)) / weight);
    }

    /** 荷重が {@code ratio} 倍になったとき、タイヤの力が何倍になるか。 */
    private double loadGain(double ratio) {
        return tireLoadSensitivity <= 0.0 ? ratio : Math.pow(ratio, 1.0 - tireLoadSensitivity);
    }

    /**
     * 駆動輪が空転しうる速度の上限 [m/s]。0 なら<b>どの速度でもエンジン律速</b>。
     *
     * <p><b>0km/h から続く区間とは限らない。</b>発進の瞬間はアイドルのトルクしか無いうえ
     * 1 速の慣性が重いので、少し走ってから駆動力のほうが勝つことがある。</p>
     *
     * <p>ここより遅い間はエンジンを強くしても TCS が絞るか空転するだけで、
     * ここより速い間はグリップを上げても速くならない。どちらを触るべきかがこれで分かる。</p>
     *
     * <p>四駆は例外がある。駆動の配分が固定なので、先に空転するのは片方の軸だけで、
     * TCS を切れば<b>もう片方の軸がまだ押せる</b>（実測で既定の四駆 550N·m は 0.99G まで出る）。
     * ここで言う上限は「どこかの輪が空転しはじめる」ところ。</p>
     */
    public double tractionLimitedSpeed() {
        double grip = tractionLimitAccel();
        double top = topGearSpeed();
        double limited = 0.0;
        for (double speed = 0.0; speed <= top; speed += 0.25) {
            if (tractionMargin(speed) >= 0.0) {
                limited = speed;
            }
        }
        return limited;
    }

    /**
     * バックの最高速度 [m/s]。
     *
     * <p>バックは 1 速と同じギア比なので、<b>レブリミットで回りきったときの速度</b>が
     * そのまま上限になる。エンジンが回れる以上には進めない。</p>
     */
    public double maxReverseSpeed() {
        double ratio = Math.abs(totalRatio(-1));
        if (ratio <= 0.0) {
            return 0.0;
        }
        return redlineRpm * 2.0 * Math.PI / 60.0 / ratio * wheelRadius;
    }

    private static double square(double value) {
        return value * value;
    }

    /**
     * 諸元の組み立て。項目が多く順序で渡すと読めないため、
     * レコードのコンストラクタを直接使わずこちらを通す。
     */
    public static final class Builder {

        private Turbo turbo = Turbo.NONE;
        private PartAero partAero = PartAero.NONE;
        private Tire tire = Tire.NORMAL;
        // 何も書いていない車は、既定の車（S15 スペック R 風）と同じエンジン・変速機・車重・空気抵抗になる（2026-12-26）。
        // 寸法だけは Blender のゲージの値のまま（モデルの縮尺の基準なので動かせない）。
        // 変速機は実車の 6 速。変速機を一部だけ書いた古いデータは等比で読む（Tunables#migrateLegacy）
        private GearSpacing gearSpacing = GearSpacing.of(new double[]{3.626, 2.200, 1.541, 1.213, 1.000, 0.767});
        private double finalDriveScale = 1.0;

        // 実車の 1.2 倍。Minecraft のプレイヤーはずんぐりしているので、実寸どおり
        // （ホイールベース 2.6m）だと車が小さく見える。tools/blender_gauge.py の
        // SCALE と揃えること
        private double wheelBase = 3.12;
        private double frontTrackWidth = 2.00;
        private double rearTrackWidth = 2.00;
        private double mass = 1240.0;
        // 前 56：後 44。エンジンが前にある車の実測に近く、これがあってはじめて
        // 「前を厚くするとアンダー」というセッティングが意味を持つ（前後中央だと対称で効かない）
        private double weightBias = 0.56;
        private double wheelRadius = 0.45; // 直径 0.90m。こちらも実車の 1.2 倍
        // ストロークは足の硬さの入り口でもある。沈み込みがストロークの一定割合になるよう
        // バネを決めているので、短くすればバネもダンパーも比例して硬くなる
        // （30cm で 28,000/22,000N/m・固有振動数 1.45Hz。ここを 15cm にすると 56,000N/m 相当）
        private double suspensionMaxLength = 0.30;
        // 停車時の沈み込みがストロークの何割か。4 割弱。これより柔らかいとバンプストップに
        // 乗ったまま走ることになり、硬いと伸び側が足りずに段差でタイヤが浮く。
        // 車重にも荷重配分にも依らないので、車重を変えても沈み込みと固有振動数は前後で揃う
        private double staticSag = 0.3924;
        // 車体の当たり判定の地上高。見た目の車体どおり低い。上げると段差で腹を擦らなくなる
        private double bodyClearance = 0.25;
        // スタビライザー。左右のサス変位の差に掛ける（左右が同じだけ沈む動きには効かない）。
        // バネを緩めた状態でロール量と前後バランスを別々に決めるための装置で、
        // 前を強くするとアンダー、後ろを強くするとオーバーになる
        private double frontAntiRollStiffness = 2500.0;
        private double rearAntiRollStiffness = 1500.0;
        // 既定は前後とも独立懸架。リジッドは段差で対角の輪が浮きにくい（オフロード向き）
        private double frontSolidAxle = 0.0;
        private double rearSolidAxle = 0.0;
        // ロールセンター。重心高に対する割合で持つ。前後同じ 40% なので配分はほぼ動かさず
        // （LLTD 56.9→56.5%）、ロールだけを 3.68→2.21°/G へ減らす。0 にすると入れる前と同じ
        private double frontRollCenter = 0.4;
        private double rearRollCenter = 0.4;
        // ダンパーの減衰比（臨界減衰に対する割合）。前後 × 縮み／伸び。係数ではなく比で持つので、
        // ストロークや車重を変えてもバネに追従する。既定は導出だった頃の 0.45 のまま
        // （どれを動かしても既定の車の挙動は変わらない）。実車は伸びを縮みの 1.5〜3 倍にすることが多い
        private double frontBumpDamping = 0.45;
        private double frontReboundDamping = 0.45;
        private double rearBumpDamping = 0.45;
        private double rearReboundDamping = 0.45;
        // ステアリングのジオメトリ（Balkwill）。ロールステアとコンプライアンスステアで
        // アンダーステア勾配を 0 前後から 1°/G ほどへ上げる（実車は 1〜4°/G）。タイヤと荷重配分
        // だけだとこの車はほぼニュートラルで、限界で尻が出る向きに崩れていた。
        // 100km/h で舵を入れたときの横 G の t90 が 2.14→0.65 秒、30m/s でヨーの外乱が
        // 収まるまで 1.05→0.55 秒。全部 0 にすると入れる前と同じ
        private double ackermann = 0.5;   // 50%。低速の小回り（半径 5.05→4.69m）と制動＋舵の落ち着きの両立
        private double frontToe = 0.0;
        private double rearToe = 0.0;
        private double frontRollSteer = 0.05;
        private double rearRollSteer = 0.08;
        private double frontComplianceSteer = Math.toRadians(0.5);
        private double rearComplianceSteer = Math.toRadians(0.2);
        // キャスターとキャンバー。乗用車の標準的な値
        private double caster = Math.toRadians(6.0);
        private double frontCamber = Math.toRadians(-1.0);
        private double rearCamber = Math.toRadians(-1.0);
        // 荷重 1N あたり 12N/rad。乗用車のタイヤとして標準的な範囲
        private double corneringStiffness = 12.0;
        // 縦は横よりグリップの立ち上がりが速いのが実タイヤの性質
        private double longitudinalStiffness = 18.0;
        private double driveLayout = 2.0; // 駆動方式。0 で FF、1 で FR、2 で 4WD
        private double torqueSplit = 0.5; // 4WD の後輪配分。0.5 で前後等分
        private double tireFriction = REFERENCE_FRICTION;
        // 滑りきると限界の 9 割。乾いた舗装でロックさせたタイヤは限界の 75〜85% なので、現実よりは甘い。
        // 0.20 にすると現実に近いが、サイドブレーキで振り出したあとの振り返しが大きくなり、落ち着かなかった
        // （乗って確かめて 0.10 にした。0 だった頃はロックしても ABS と同じ距離で止まれた）。
        // 落ち方は CarPhysics#slideGripFactor
        private double tireFalloff = 0.10;
        private double tireLoadSensitivity = 0.15; // 0.30 では四駆の制動＋フルロックがスピンする
        // 前輪のスリップ角の上限（ピークの角度）に掛ける倍率。1.0 は「前輪がピークの横力を
        // 出すところまでしか切らせない」で、教科書どおりの位置。測るのは前軸の進行方向からなので、
        // 振り出した車ではカウンター側にも同じだけ切れる。上げると前輪をピークの先まで使える
        // （前が逃げるだけになりやすい）。下げると舵の効き始めが穏やかになり、切り返しで回りにくい
        private double steerGripMargin = 1.0;
        // 見た目だけの上限。進行方向に対して測るので、通常の走行（数度）には効かない
        private double visualSlipLimit = Math.toRadians(45.0);
        // 後ろが出たら曲がる側の舵を戻す（CarPhysics#rearUnwind）。惰性で切り続けて回り込むのを止める。
        // 下げると浅いドリフトを内側へ切ったまま保てる（戻すのは運転者の手になる）
        private double rearUnwind = 1.0;
        private double maxSteerAngle = Math.toRadians(35.0);
        // キーは 0/100 でも、舵とペダルが動く速さには限りがある。ここを有限にしておくと
        // 「押している長さ」でアナログに操作できるようになる（0 にすると従来の即座）。
        // 基準は最大切れ角ではなく<b>いま使える切れ角の範囲</b>なので、
        // 「中立からその速度で許される上限まで入れるのにかかる時間」を表す。
        // 0.18 秒で 100km/h に 3 段・60km/h に 5 段の刻みが取れる（0.30 秒なら 5 段だが
        // 立ち上がりが 0.65→0.76 秒と鈍る）。走らせて決めた既定は入れ・戻しとも 0.25 秒（2026-10-30）
        private double steerRateSeconds = 0.25;
        private double steerReturnSeconds = 0.25;
        // 実車は舵を放すと前輪が自分から進行方向を向く。滑っているときはこれがカウンターになる。
        // 既定は無効（中立へ戻る）。使いたい人が入れる
        private double selfAligning = 0.0;
        private double pedalPressSeconds = 0.15;
        private double pedalReleaseSeconds = 0.15;
        // キーボードでサイドを「少しだけ」掛けられるよう、効ききるまで 0.15 秒（2026-10-30。それまでは即座）。
        // アナログ入力（ハンコンのサイドレバー）は位置をそのまま使うので読まない
        private double handbrakePressSeconds = 0.15;
        // 281ps 相当。四駆（driveBias 0.5）なので駆動輪のグリップから決まる上限は
        // mu*g = 約 10.6m/s^2 あり、350N·m でも最大加速 0.80G と 26% 余る
        // （実測で滑り率 0.05・TCS は一度も介入しない）。0-100km/h は 5.63 秒。
        // 220N·m だった頃は 8.96 秒・0.45G で、グリップを半分も使えていなかった。
        // 後輪駆動（driveBias 1.0。0 が前輪駆動）へ振るときは上限が mu*後軸荷重/車重 = 約 4.9m/s^2 まで
        // 落ちるので、そのままでは直進でも後輪が空転しきる
        private double peakTorque = 275.0;
        private double peakTorqueRpm = 4800.0;
        // 最大トルク回転数だけを書いた古いデータは、その 1.59 倍（落ち方 0.45 の放物線）で読む（Tunables#migrateLegacy）
        private double peakPowerRpm = 6400.0;
        private double idleRpm = 800.0;
        private double redlineRpm = 7500.0;
        private double engineBrakeTorque = 90.0;
        // 2L のエンジン相当。0.25 だと 1 速で 400kg を超える重さになり、加速の 3 割を食っていた
        private double engineInertia = 0.15;
        private double gearCount = 6.0;
        private double firstGearRatio = 3.626;
        private double topGearRatio = 0.767;
        private double drivetrainEfficiency = 0.9;
        private double shiftSeconds = 0.35;
        // 0/100 のアクセルだと旋回中に必ず後輪が空転しきってスピンするので、既定では効かせておく。
        // 0 にすれば無効になり、アクセルで自由に流せる
        private double tractionControl = 1.0;
        // ブレーキ配分は固定なので、荷重が前へ移ると後輪だけロックして尻が出る。
        // 0 にすれば無効になり、ロックさせられる
        private double abs = 0.7;
        // 機械式 LSD。既定はオープンデフ（イニシャルと差動制限率が 0）。
        // 入れると片輪が浮いたときの脱出は良くなるが、後輪により多くの駆動力を掛けられる
        // ぶん横のグリップを食い、旋回中の全開でテールハッピーになる。ドリフト向けの装備
        private double diffPreload = 0.0;
        private double diffLockRatio = 0.0;
        private double diffCoastRatio = 0.5; // 1.5way
        // センターデフ（四駆の前後）。既定はオープン＝torqueSplit どおりの固定配分で、入れる前と同じ。
        // 締めると空転しかけた軸から掴んでいる軸へトルクが移る（ラリーの四駆はここが効く）
        private double centerDiffLock = 0.0;
        // 0 でオートマ、1 でマニュアル
        private double manualTransmission = 0.0;
        // 0 で回転を合わせない（シフトロックが出る）、1 で合わせる。マニュアルだけに効く
        private double revMatch = 1.0;
        // 実車の転がり抵抗はおよそ 0.012G、空気抵抗は 100km/h で 0.03G 程度。
        // 抽象モデル時代の値（1.2 と 0.0035）は 10 倍ほど過大で、
        // 実トルクを入れると最高速に届かなくなる
        private double rollingResistance = 0.15;
        // Cd 0.30 × 前面投影面積 2.6m²（実車の 1.2 倍の車格）。1200kg なら 100km/h で 0.03G。
        // 減速度で持っていた頃の 0.0004 [1/m] とほぼ同じ（換算すると 0.784）
        // S15 相当（Cd 0.33 相当）。以前は 0.78（Cd 0.30 × 2.6m²）
        private double dragArea = 0.63;
        // ダウンフォース。既定は無し（入れる前と同じ）。量産車の多くは実際には揚力が出ているが、
        // ここでは負にできない（浮く向きの力は扱わない）
        private double frontDownforceArea = 0.0;
        private double rearDownforceArea = 0.0;

        private Builder() {
        }

        private Builder(CarSpec spec) {
            turbo = spec.turbo;
            partAero = spec.partAero;
            tire = spec.tire;
            gearSpacing = spec.gearSpacing;
            finalDriveScale = spec.finalDriveScale;
            wheelBase = spec.wheelBase;
            frontTrackWidth = spec.frontTrackWidth;
            rearTrackWidth = spec.rearTrackWidth;
            mass = spec.mass;
            weightBias = spec.weightBias;
            wheelRadius = spec.wheelRadius;
            suspensionMaxLength = spec.suspensionMaxLength;
            staticSag = spec.staticSag;
            bodyClearance = spec.bodyClearance;
            frontAntiRollStiffness = spec.frontAntiRollStiffness;
            rearAntiRollStiffness = spec.rearAntiRollStiffness;
            frontSolidAxle = spec.frontSolidAxle;
            rearSolidAxle = spec.rearSolidAxle;
            frontRollCenter = spec.frontRollCenter;
            rearRollCenter = spec.rearRollCenter;
            frontBumpDamping = spec.frontBumpDamping;
            frontReboundDamping = spec.frontReboundDamping;
            rearBumpDamping = spec.rearBumpDamping;
            rearReboundDamping = spec.rearReboundDamping;
            ackermann = spec.ackermann;
            frontToe = spec.frontToe;
            rearToe = spec.rearToe;
            frontRollSteer = spec.frontRollSteer;
            rearRollSteer = spec.rearRollSteer;
            frontComplianceSteer = spec.frontComplianceSteer;
            rearComplianceSteer = spec.rearComplianceSteer;
            caster = spec.caster;
            frontCamber = spec.frontCamber;
            rearCamber = spec.rearCamber;
            corneringStiffness = spec.corneringStiffness;
            longitudinalStiffness = spec.longitudinalStiffness;
            driveLayout = spec.driveLayout;
            torqueSplit = spec.torqueSplit;
            tireFriction = spec.tireFriction;
            tireFalloff = spec.tireFalloff;
            tireLoadSensitivity = spec.tireLoadSensitivity;
            steerGripMargin = spec.steerGripMargin;
            visualSlipLimit = spec.visualSlipLimit;
            rearUnwind = spec.rearUnwind;
            maxSteerAngle = spec.maxSteerAngle;
            steerRateSeconds = spec.steerRateSeconds;
            steerReturnSeconds = spec.steerReturnSeconds;
            selfAligning = spec.selfAligning;
            pedalPressSeconds = spec.pedalPressSeconds;
            pedalReleaseSeconds = spec.pedalReleaseSeconds;
            handbrakePressSeconds = spec.handbrakePressSeconds;
            peakTorque = spec.peakTorque;
            peakTorqueRpm = spec.peakTorqueRpm;
            peakPowerRpm = spec.peakPowerRpm;
            idleRpm = spec.idleRpm;
            redlineRpm = spec.redlineRpm;
            engineBrakeTorque = spec.engineBrakeTorque;
            engineInertia = spec.engineInertia;
            gearCount = spec.gearCount;
            firstGearRatio = spec.firstGearRatio;
            topGearRatio = spec.topGearRatio;
            drivetrainEfficiency = spec.drivetrainEfficiency;
            shiftSeconds = spec.shiftSeconds;
            tractionControl = spec.tractionControl;
            abs = spec.abs;
            diffPreload = spec.diffPreload;
            diffLockRatio = spec.diffLockRatio;
            diffCoastRatio = spec.diffCoastRatio;
            centerDiffLock = spec.centerDiffLock;
            manualTransmission = spec.manualTransmission;
            revMatch = spec.revMatch;
            rollingResistance = spec.rollingResistance;
            dragArea = spec.dragArea;
            frontDownforceArea = spec.frontDownforceArea;
            rearDownforceArea = spec.rearDownforceArea;
        }

        public Builder wheelBase(double value) {
            wheelBase = value;
            return this;
        }

        public Builder frontTrackWidth(double value) {
            frontTrackWidth = value;
            return this;
        }

        public Builder rearTrackWidth(double value) {
            rearTrackWidth = value;
            return this;
        }

        public Builder mass(double value) {
            mass = value;
            return this;
        }

        public Builder weightBias(double value) {
            weightBias = value;
            return this;
        }

        public Builder wheelRadius(double value) {
            wheelRadius = value;
            return this;
        }

        public Builder suspensionMaxLength(double value) {
            suspensionMaxLength = value;
            return this;
        }

        public Builder staticSag(double value) {
            staticSag = value;
            return this;
        }

        public Builder bodyClearance(double value) {
            bodyClearance = value;
            return this;
        }

        public Builder frontAntiRollStiffness(double value) {
            frontAntiRollStiffness = value;
            return this;
        }

        public Builder rearAntiRollStiffness(double value) {
            rearAntiRollStiffness = value;
            return this;
        }

        public Builder frontSolidAxle(double value) {
            frontSolidAxle = value;
            return this;
        }

        public Builder rearSolidAxle(double value) {
            rearSolidAxle = value;
            return this;
        }

        public Builder frontRollCenter(double value) {
            frontRollCenter = value;
            return this;
        }

        public Builder rearRollCenter(double value) {
            rearRollCenter = value;
            return this;
        }

        public Builder frontBumpDamping(double value) {
            frontBumpDamping = value;
            return this;
        }

        public Builder frontReboundDamping(double value) {
            frontReboundDamping = value;
            return this;
        }

        public Builder rearBumpDamping(double value) {
            rearBumpDamping = value;
            return this;
        }

        public Builder rearReboundDamping(double value) {
            rearReboundDamping = value;
            return this;
        }

        public Builder ackermann(double value) {
            ackermann = value;
            return this;
        }

        public Builder frontToe(double value) {
            frontToe = value;
            return this;
        }

        public Builder rearToe(double value) {
            rearToe = value;
            return this;
        }

        public Builder frontRollSteer(double value) {
            frontRollSteer = value;
            return this;
        }

        public Builder rearRollSteer(double value) {
            rearRollSteer = value;
            return this;
        }

        public Builder frontComplianceSteer(double value) {
            frontComplianceSteer = value;
            return this;
        }

        public Builder rearComplianceSteer(double value) {
            rearComplianceSteer = value;
            return this;
        }

        public Builder caster(double value) {
            caster = value;
            return this;
        }

        public Builder frontCamber(double value) {
            frontCamber = value;
            return this;
        }

        public Builder rearCamber(double value) {
            rearCamber = value;
            return this;
        }

        public Builder corneringStiffness(double value) {
            corneringStiffness = value;
            return this;
        }

        public Builder longitudinalStiffness(double value) {
            longitudinalStiffness = value;
            return this;
        }

        public Builder driveLayout(double value) {
            driveLayout = value;
            return this;
        }

        public Builder torqueSplit(double value) {
            torqueSplit = value;
            return this;
        }

        /**
         * 後輪配分 1 つから方式と配分をまとめて入れる。0 以下で FF、1 以上で FR、間なら 4WD。
         * 実験コードと、1 本で持っていた頃の値（{@code drive_bias}）の読み替え用。
         */
        public Builder driveBias(double value) {
            if (value <= 0.0) {
                driveLayout = Layout.FF.ordinal();
            } else if (value >= 1.0) {
                driveLayout = Layout.FR.ordinal();
            } else {
                driveLayout = Layout.AWD.ordinal();
                torqueSplit = value;
            }
            return this;
        }



        public Builder tireFriction(double value) {
            tireFriction = value;
            return this;
        }

        public Builder tireFalloff(double value) {
            tireFalloff = value;
            return this;
        }

        public Builder tireLoadSensitivity(double value) {
            tireLoadSensitivity = value;
            return this;
        }


        public Builder visualSlipLimit(double value) {
            visualSlipLimit = value;
            return this;
        }

        public Builder rearUnwind(double value) {
            rearUnwind = value;
            return this;
        }

        public Builder steerGripMargin(double value) {
            steerGripMargin = value;
            return this;
        }

        public Builder maxSteerAngle(double radians) {
            maxSteerAngle = radians;
            return this;
        }

        public Builder steerRateSeconds(double value) {
            steerRateSeconds = value;
            return this;
        }

        public Builder steerReturnSeconds(double value) {
            steerReturnSeconds = value;
            return this;
        }

        public Builder selfAligning(double value) {
            selfAligning = value;
            return this;
        }

        public Builder pedalPressSeconds(double value) {
            pedalPressSeconds = value;
            return this;
        }

        public Builder pedalReleaseSeconds(double value) {
            pedalReleaseSeconds = value;
            return this;
        }

        public Builder handbrakePressSeconds(double value) {
            handbrakePressSeconds = value;
            return this;
        }

        /** 切れ角は度で指定した方が読みやすいことが多いので、度で渡す口も用意しておく。 */
        public Builder maxSteerAngleDegrees(double degrees) {
            maxSteerAngle = Math.toRadians(degrees);
            return this;
        }

        public Builder peakTorque(double value) {
            peakTorque = value;
            return this;
        }

        public Builder peakTorqueRpm(double value) {
            peakTorqueRpm = value;
            return this;
        }

        public Builder peakPowerRpm(double value) {
            peakPowerRpm = value;
            return this;
        }

        public Builder finalDriveScale(double value) {
            finalDriveScale = value;
            return this;
        }

        public Builder idleRpm(double value) {
            idleRpm = value;
            return this;
        }

        public Builder redlineRpm(double value) {
            redlineRpm = value;
            return this;
        }

        public Builder engineBrakeTorque(double value) {
            engineBrakeTorque = value;
            return this;
        }

        public Builder engineInertia(double value) {
            engineInertia = value;
            return this;
        }

        public Builder gearCount(double value) {
            gearCount = value;
            return this;
        }

        public Builder firstGearRatio(double value) {
            firstGearRatio = value;
            return this;
        }

        public Builder topGearRatio(double value) {
            topGearRatio = value;
            return this;
        }

        public Builder drivetrainEfficiency(double value) {
            drivetrainEfficiency = value;
            return this;
        }

        public Builder shiftSeconds(double value) {
            shiftSeconds = value;
            return this;
        }

        public Builder tractionControl(double value) {
            tractionControl = value;
            return this;
        }

        public Builder abs(double value) {
            abs = value;
            return this;
        }

        public Builder diffPreload(double value) {
            diffPreload = value;
            return this;
        }

        public Builder diffLockRatio(double value) {
            diffLockRatio = value;
            return this;
        }

        public Builder diffCoastRatio(double value) {
            diffCoastRatio = value;
            return this;
        }

        public Builder centerDiffLock(double value) {
            centerDiffLock = value;
            return this;
        }


        public Builder manualTransmission(double value) {
            manualTransmission = value;
            return this;
        }

        public Builder revMatch(double value) {
            revMatch = value;
            return this;
        }


        public Builder rollingResistance(double value) {
            rollingResistance = value;
            return this;
        }

        public Builder dragArea(double value) {
            dragArea = value;
            return this;
        }

        public Builder frontDownforceArea(double value) {
            frontDownforceArea = value;
            return this;
        }

        public Builder rearDownforceArea(double value) {
            rearDownforceArea = value;
            return this;
        }

        public Builder partAero(PartAero value) {
            partAero = value == null ? PartAero.NONE : value;
            return this;
        }

        public Builder gearSpacing(GearSpacing value) {
            gearSpacing = value == null ? GearSpacing.NONE : value;
            return this;
        }

        /** あいだの段 1 つの位置を置く（調整項目として 1 つずつ読み書きするための口）。 */
        public Builder gearSpacing(int gear, double position) {
            gearSpacing = gearSpacing.with(gear, position);
            return this;
        }

        public Builder turbo(Turbo value) {
            turbo = value == null ? Turbo.NONE : value;
            return this;
        }

        public Builder tire(Tire value) {
            tire = value == null ? Tire.NORMAL : value;
            return this;
        }


        public CarSpec build() {
            return new CarSpec(
                    wheelBase, frontTrackWidth, rearTrackWidth, mass, weightBias, wheelRadius, suspensionMaxLength, staticSag, bodyClearance,
                    frontAntiRollStiffness, rearAntiRollStiffness,
                    frontSolidAxle, rearSolidAxle,
                    frontRollCenter, rearRollCenter,
                    frontBumpDamping, frontReboundDamping, rearBumpDamping, rearReboundDamping,
                    ackermann, frontToe, rearToe,
                    frontRollSteer, rearRollSteer, frontComplianceSteer, rearComplianceSteer,
                    caster, frontCamber, rearCamber,
                    corneringStiffness, longitudinalStiffness,
                    driveLayout, torqueSplit, tireFriction, tireFalloff, tireLoadSensitivity,
                    steerGripMargin, visualSlipLimit, rearUnwind,
                    maxSteerAngle, steerRateSeconds, steerReturnSeconds, selfAligning,
                    pedalPressSeconds, pedalReleaseSeconds, handbrakePressSeconds,
                    peakTorque, peakTorqueRpm, peakPowerRpm, idleRpm, redlineRpm,
                    engineBrakeTorque, engineInertia,
                    gearCount, firstGearRatio, topGearRatio, drivetrainEfficiency, shiftSeconds,
                    tractionControl, abs,
                    diffPreload, diffLockRatio, diffCoastRatio,
                    centerDiffLock,
                    manualTransmission, revMatch, rollingResistance, dragArea,
                    frontDownforceArea, rearDownforceArea, turbo, tire, partAero, gearSpacing, finalDriveScale);
        }
    }
}
