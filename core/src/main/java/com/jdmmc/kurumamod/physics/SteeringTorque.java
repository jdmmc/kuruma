package com.jdmmc.kurumamod.physics;

/**
 * ハンドルに返ってくる力（セルフアライニングトルク）。フォースフィードバックの元になる。
 * <b>物理の結果を読むだけで、物理には何も返さない。</b>
 *
 * <p>前輪の横力が、タイヤの接地面の中心より後ろ（トレール）で働くので、タイヤを進む向きへ戻すねじりが生じる。
 * トレールは 2 つ:</p>
 * <ul>
 *   <li><b>ニューマチックトレール</b> … 接地面の中で横力の重心が後ろへずれるぶん。スリップ角が小さいうちは大きく、
 *       ピークに近づくにつれて 0 へ縮む。<b>限界の手前でハンドルが軽くなるのはこれ</b>で、運転者はそれで
 *       切りすぎに気づく</li>
 *   <li><b>メカニカルトレール</b> … キャスター角（{@link CarSpec#caster}）で決まる一定のぶん。滑りきっても残るので、後ろが出て前輪が
 *       進む向きへ戻ろうとする力（カウンター側へハンドルが回る力）が消えない。長さはタイヤ半径 × tan(キャスター) で、
 *       既定の 6° を 1 とした比で持つ（キャスター 0 なら 0、10° なら 1.68）</li>
 * </ul>
 *
 * <p>値は無次元の -1〜1 で返す。1 は「前軸の停車時荷重 × μ の横力が、2 つのトレールの和の
 * {@link #REFERENCE_SHARE} 倍の腕で働いた」ときで、車の大小に依らない。既定の車・80km/h で切り増していくと、
 * 限界の手前（前輪のスリップ角 4°）で 0.74、越えると 0.39 とおよそ半分に落ちる（2026-11-13 実測）。
 * <b>正はハンドルを右へ回す向き</b>（{@code CarInput#steerAxis} と同じ）。右へ切って曲がっていれば負（中央へ戻す）、
 * 右旋回で後ろが出れば負のまま（カウンター側へ回す）。</p>
 *
 * <p><b>ニューマチックトレールが縮む角度は、その輪の足元のグリップ（路面・濡れ・タイヤの倍率。
 * {@link GroundContact#gripScale}）で決める。</b>物理（{@code CarPhysics}）の横力のピーク角と同じ。乾いた舗装の値で決めていた頃は、
 * 氷の上で限界ぎりぎり（0.14G、限界 0.15G）まで曲がっても手応えが舗装と同じで、軽くなるのは限界を大きく越えてからだった
 * （2026-11-16 に実験で見つけて直した。舗装路では何も変わらない）。</p>
 */
public final class SteeringTorque {

    /** ニューマチックトレール（スリップ角 0 のとき）の、キャスター 6° のメカニカルトレールに対する比。実車で 2〜3 倍。 */
    private static final double PNEUMATIC_TRAIL = 3.0;
    /** メカニカルトレールを 1 とするキャスター角。既定の車の値。 */
    private static final double REFERENCE_CASTER = Math.toRadians(6.0);
    /**
     * ニューマチックトレールが 0 になるスリップ角の、横力のピーク角に対する比。
     * ピークの少し先で 0 になる（ピークでは横力はまだ増えているので、手応えのピークはその手前に来る）。
     */
    private static final double TRAIL_ZERO_RATIO = 1.3;
    /**
     * 正規化の基準に掛ける比。トレールの最大（スリップ角 0 のときの和）に対して、限界の手前の手応えが
     * 1 に張り付かない（0.7 前後に来る）ところ。張り付くと、限界の手前で増えていく手応えが消える。
     */
    private static final double REFERENCE_SHARE = 0.6;
    /**
     * 解いたときの横力が直線（剛性 × スリップ角）からこれ以内（グリップの上限に対する比）なら、摩擦円で削られて
     * いなかったとみなす。直線からのずれはキャンバースラストで、上限はグリップの 2 割（{@code CarPhysics} の
     * キャンバースラストの上限）。少し余裕を足してある。
     */
    private static final double SOLVED_LINEAR_SHARE = 0.25;
    /**
     * 「限界の重さ」100% のとき、前輪がグリップの上限をちょうど使いきったところで届く力（-1〜1 の尺度）。
     * 素のセルフアライニングトルクは限界の手前で最大になり、限界では 1 割ほど軽くなる。そこから先も重くなり
     * 続けるように、<b>素の力からここまでの残り</b>を、グリップを使っている割合に応じて埋める。決まった量を足すと、
     * 素の力が大きいとき（「戻す力」を上げている・前輪の荷重が増えている）に限界の手前で ±1 に張り付き、
     * 限界へ向かって重くなる手応えが平らになった。1 より少し下なのは、路面の凹凸で跳ねるぶんの余裕
     * （実測は {@code docs/input.md}）。
     *
     * <p><b>乾いた舗装・停車時の荷重での値。</b>前輪の「路面のグリップ × 荷重」に比例して下げる。
     * 氷の上でも舗装と同じ重さまで足すと足元の滑りやすさが手から消え、前輪の荷重が抜けた場面では素の力が
     * 消えているのに足した力だけが残る。</p>
     */
    private static final double LIMIT_BUILD_TARGET = 0.95;
    /**
     * 足す力の立ち上がり（グリップを使っている割合の何乗か）。大きいほど、ふだんの旋回では足さず、限界の近くでだけ
     * 重くなる。1 だと横力に比例するだけで、キャスターを増やしたのと同じ形になる。
     */
    private static final double LIMIT_BUILD_POWER = 3.0;
    /**
     * 限界を越えたあと、足した力が抜けきるまでのスリップ角の幅（横力のピーク角に対する比）。
     * 越えたら早く抜く——重いままだと、前輪が滑り出した（アンダー）ことが手に伝わらない。
     */
    private static final double LIMIT_BUILD_FADE = 0.5;

    private SteeringTorque() {
    }

    /**
     * 今の状態でハンドルに返る力。
     *
     * @param contact 足元（輪ごとのグリップの倍率を読む）。null なら乾いた舗装として扱う
     * @param caster  メカニカルトレール（諸元のキャスター角から決まる）に掛ける、プレイヤーの好みの倍率（FFB の「戻す力」）。1 で既定。上げると、滑ってもカウンター側へ回る力が残る
     *                割合が増え、限界の手前で軽くなる差は小さくなる。<b>正規化の基準にも同じ倍率を掛ける</b>ので、全体の
     *                重さはおよそ保ったまま手応えの形だけが変わる（全体の重さは FFB の「強さ」で決める）。基準を 1 のまま
     *                にすると、2 倍で限界の手前から上限に張り付き、3 倍では限界の手前で軽くなる手応えが消えた
     * @param limitBuild 「限界の重さ」（0〜1。プレイヤーの好み）。前輪が横のグリップの上限に近づくほど、中央へ戻す向きの
     *                力を足す。素の手応えは限界の手前で最大になってから軽くなるが、これを上げると限界まで重くなり続け、
     *                越えたところで抜ける。0 で素のまま。<b>実車には無い足し算</b>で、ブレーキや加速にグリップを
     *                使っているぶんと、前輪の荷重が抜けているぶんは足さない（そこは実車どおり軽い）
     * @return -1〜1。正でハンドルを右へ回す向き
     */
    public static double of(CarSpec spec, CarState state, GroundContact contact, double caster, double limitBuild) {
        return of(spec, state, contact, caster, limitBuild, state.steerAngle);
    }

    /**
     * ハンドルが {@code steerAngle} にあるとしたときにハンドルに返る力。<b>物理の刻みの合間に、手元のハンドルの今の
     * 位置で手応えを出し直す</b>ためのもの（{@code ForceFeedback} が毎フレーム呼ぶ）。
     *
     * <p>セルフアライニングトルクは「前輪が進んでいる向き」へハンドルを引くバネとして働く。物理は 1 秒に 20 回しか
     * 進まないので、その結果だけで力を出すと、バネが手の動きに最大 50ms 遅れて付いてくる。遅れたバネは振動を育てる
     * （手を離すとハンドルが行き過ぎて往復する）。車の動き（速度・ヨー）は最後に解いたままにして、<b>ハンドルを動かした
     * ぶんだけ前輪のスリップ角を動かし</b>、横力とトレールを求め直す。</p>
     * <ul>
     *   <li>スリップ角は物理（{@code CarPhysics#wheelContact}）と同じ式で、切れ角だけ変えて求め、その差を記録に足す</li>
     *   <li>横力はスリップ角に比例して動かす（剛性は物理と同じ）。上限は、解いたときに滑っていたならそのときの力、
     *       滑っていなかったならグリップの上限</li>
     * </ul>
     * <p>{@code steerAngle} が解いたときの値（{@link CarState#steerAngle}）と同じなら、{@link #of(CarSpec, CarState,
     * GroundContact, double, double)} と同じ値になる。</p>
     *
     * @param steerAngle ハンドルの角度（{@link CarState#steerAngle} と同じ単位。前輪の切れ角 [rad]、正で右）
     */
    public static double of(CarSpec spec, CarState state, GroundContact contact, double caster, double limitBuild,
                            double steerAngle) {
        double peak = spec.tireFriction() / Math.max(spec.effectiveCorneringStiffness(), 1e-6);
        // メカニカルトレール。諸元のキャスター角で決まり、FFB の「戻す力」（プレイヤーの好み）を掛ける
        double mechanical = Math.tan(Math.max(0.0, spec.caster())) / Math.tan(REFERENCE_CASTER) * Math.max(0.0, caster);
        boolean moved = Double.isFinite(steerAngle) && steerAngle != state.steerAngle;
        double torque = 0.0;
        double reference = 0.0;
        // 「限界の重さ」。輪ごとに求めて、荷重で重みを付けて平均する（旋回中は外の輪が主役）
        double build = 0.0;
        double buildWeight = 0.0;
        // 前輪の「路面のグリップ × 荷重」と、乾いた舗装・停車時の荷重でのそれ。荷重は荷重感度を通さない実際の値で
        // 持つ——通すと、旋回の左右の荷重移動だけで（外の輪が割り引かれて）届く先が 1 割近く下がり、限界の手前から軽くなる
        double available = 0.0;
        double staticAvailable = 0.0;
        for (Wheel wheel : Wheel.VALUES) {
            if (!wheel.isFront()) {
                continue;
            }
            int index = wheel.ordinal();
            double grip = contact != null ? contact.gripScale(wheel) : 1.0;
            double zero = peak * Math.max(grip, 0.01) * TRAIL_ZERO_RATIO;
            double slipAngle = state.wheelSlipAngle[index];
            double force = state.wheelLateralForce[index];
            if (moved && state.wheelLoad[index] > 0.0) {
                double turned = spec.staticSteer(wheel, steerAngle) - spec.staticSteer(wheel, state.steerAngle);
                double steer = state.wheelSteerAngle[index];
                double shifted = slipAngleAt(spec, state, wheel, steer + turned) - slipAngleAt(spec, state, wheel, steer);
                force = lateralForceAt(spec, state, wheel, grip, slipAngle, force, slipAngle + shifted);
                slipAngle += shifted;
            }
            double pneumatic = PNEUMATIC_TRAIL * Math.max(0.0, 1.0 - Math.abs(slipAngle) / zero);
            // 横力はタイヤの右向きが正。後ろのトレールで働く右向きの力は、タイヤを左へ回す（＝負）
            torque -= force * (pneumatic + mechanical);
            double load = state.wheelLoad[index];
            staticAvailable += spec.staticWheelLoad(wheel);
            if (limitBuild > 0.0 && load > 0.0) {
                double tireLoad = spec.tireLoadFactor(wheel, load);
                available += Math.max(grip, 0.0) * load;
                // 物理が摩擦円に使った上限そのもの（キャンバーで縮んだぶんも入っている）。式を書き写すと、キャンバーで
                // グリップが落ちている車では使いきっても割合が 1 に届かず、抜き始める角度も実際の限界より先になった
                double gripLimit = gripLimit(spec, state, wheel, grip, tireLoad);
                double stiffness = spec.effectiveCorneringStiffness() * tireLoad;
                if (gripLimit > 0.0 && stiffness > 0.0) {
                    // グリップを使っている割合。縦の力（加速・制動）に食われているぶんは横力に出ないので、そのぶん軽い
                    // （実車のハンドルも、ブレーキで前輪を使いきっている間は軽い）
                    double use = Math.min(1.0, Math.abs(force) / gripLimit);
                    // 横力が上限に届くスリップ角
                    double limitAngle = gripLimit / stiffness;
                    double over = Math.max(0.0, Math.abs(slipAngle) - limitAngle) / (limitAngle * LIMIT_BUILD_FADE);
                    build -= Math.signum(force) * Math.pow(use, LIMIT_BUILD_POWER) * Math.max(0.0, 1.0 - over) * load;
                    buildWeight += load;
                }
            }
            reference += spec.staticWheelLoad(wheel) * spec.tireFriction()
                    * (PNEUMATIC_TRAIL + mechanical) * REFERENCE_SHARE;
        }
        if (reference <= 0.0) {
            return 0.0;
        }
        double result = torque / reference;
        if (buildWeight > 0.0 && staticAvailable > 0.0) {
            double level = build / buildWeight;
            double direction = Math.signum(level);
            // 届く先は、前輪の「路面のグリップ × 荷重」に比例して下げる。使っている割合は路面にも荷重にも依らない（横力も上限も
            // 一緒に縮む）ので、そのままだと氷の上や前が浮きかけた場面でも舗装と同じ重さまで足してしまう
            double target = LIMIT_BUILD_TARGET * Math.min(1.0, available / staticAvailable);
            // 素の力から届く先までの残りを埋める。素の力がすでに越えていれば足さない
            double room = Math.max(0.0, target - direction * result);
            result += direction * Math.min(1.0, limitBuild) * Math.abs(level) * room;
        }
        return Math.max(-1.0, Math.min(1.0, result));
    }

    /**
     * その輪のグリップの上限 [N]。物理が解いたときの値（{@link CarState#wheelGripLimit}）を読む。記録が無い
     * （手元で解いていない）ときは、キャンバー抜きの式で求める。
     */
    private static double gripLimit(CarSpec spec, CarState state, Wheel wheel, double grip, double tireLoad) {
        double solved = state.wheelGripLimit[wheel.ordinal()];
        return solved > 0.0 ? solved : spec.tireFriction() * Math.max(grip, 0.0) * tireLoad;
    }

    /** その輪の切れ角が {@code steer} のときのスリップ角 [rad]。{@code CarPhysics#wheelContact} と同じ測り方。 */
    private static double slipAngleAt(CarSpec spec, CarState state, Wheel wheel, double steer) {
        double wheelForward = state.forwardSpeed - spec.wheelRightOffset(wheel) * state.yawRate;
        double wheelRight = state.lateralSpeed + spec.wheelForwardOffset(wheel) * state.yawRate;
        double rolling = wheelForward * Math.cos(steer) + wheelRight * Math.sin(steer);
        double sliding = -wheelForward * Math.sin(steer) + wheelRight * Math.cos(steer);
        return Math.atan2(sliding, Math.max(Math.abs(rolling), CarPhysics.SLIP_REFERENCE_SPEED));
    }

    /**
     * 解いたときの横力が、スリップ角だけ動いたらどうなるか [N]。
     *
     * <p>物理の横力は「剛性 × スリップ角（＋キャンバースラスト）」を摩擦円で削ったもの。解いたときに削られて
     * いなければ、直線のまま動かしてグリップの上限で止める（キャンバースラストのぶんは記録との差として持ち越す）。
     * 削られていた（滑っていた）なら、そのときの力を上限にする——縦の力に食われているぶんも、滑りで落ちたぶんも
     * そこに入っている。</p>
     *
     * @param solvedAngle 解いたときのスリップ角 [rad]
     * @param solvedForce 解いたときの横力 [N]
     * @param angle       動かしたあとのスリップ角 [rad]
     */
    private static double lateralForceAt(CarSpec spec, CarState state, Wheel wheel, double grip,
                                         double solvedAngle, double solvedForce, double angle) {
        double tireLoad = spec.tireLoadFactor(wheel, state.wheelLoad[wheel.ordinal()]);
        double stiffness = spec.effectiveCorneringStiffness() * tireLoad;
        double gripLimit = gripLimit(spec, state, wheel, grip, tireLoad);
        double offset = solvedForce + stiffness * solvedAngle;
        if (Math.abs(offset) <= SOLVED_LINEAR_SHARE * gripLimit) {
            double limit = Math.max(gripLimit, Math.abs(solvedForce));
            return Math.max(-limit, Math.min(limit, -stiffness * angle + offset));
        }
        double limit = Math.abs(solvedForce);
        return Math.max(-limit, Math.min(limit, -stiffness * angle));
    }
}
