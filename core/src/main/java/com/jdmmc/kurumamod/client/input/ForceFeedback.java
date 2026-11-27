package com.jdmmc.kurumamod.client.input;

import com.jdmmc.kurumamod.car.CarCore;
import com.jdmmc.kurumamod.physics.CarState;
import com.jdmmc.kurumamod.physics.Wheel;

/**
 * フォースフィードバック（ハンコンへ返す力）を決めるところ。<b>力を出すのは版の {@link Output}</b>
 * （26.3 は Minecraft が持っている SDL3 の haptic。1.20.1・1.21.1 は別 MOD の KurumaMod Controller Feedback Add-on が
 * 持ち込んだ SDL3 の haptic（{@link ControllerAddon}）。アドオンが入っていなければ置かない）。
 *
 * <p>元になる力は物理の {@code SteeringTorque}（セルフアライニングトルク）で、毎ティック {@link #tick} で受け取る。
 * 出すのは毎フレーム（{@link #frame}）。物理は 1 秒に 20 回しか進まないので、そのまま出すと力が階段状に変わる。
 * フレームごとに目標へ寄せていく（変化の速さの上限）ことで、滑らかにするのと安全策を兼ねる。</p>
 *
 * <h2>手の動きにはフレームごとに応える（2026-11-22）</h2>
 * <p>セルフアライニングトルクは、前輪が進んでいる向きへハンドルを引くバネとして働く。ティックで求めた力を次のティックまで
 * 持ち続けると、このバネが手の動きに最大 50ms 遅れ、<b>遅れたバネは振動を育てる</b>（手を離したハンドルが行き過ぎて往復し、
 * 内部の摩擦が少ない DD では振れが育ってロックまで回った。ゲーム抜きの閉じた輪の実験。{@code docs/input.md}）。</p>
 * <ul>
 *   <li><b>ハンドルの位置は毎フレーム読み直す</b>（{@link ControllerInput#steerNow}）。車の動きは最後に解いたままにして、
 *       ハンドルを動かしたぶんだけ力を求め直す（{@code CarCore#steeringTorque(double, double, double)}）。低速のセンタリングと
 *       ソフトロックも同じ位置で求める。<b>運転の入力はティックで読んだ値のまま</b>——変わるのは力だけ</li>
 *   <li><b>ダンパー</b>（{@link #damperLevel}）… ハンドルが回る速さに逆らう力。実車のステアリングの摩擦・パワステの抵抗・
 *       タイヤのジャイロにあたる。これが無いと、戻す力だけが働いて行き過ぎる。回る速さは毎フレームの読みの差から求め、
 *       <b>変化の速さの上限を通したあとに足す</b>（通すと遅れて、逆らうはずの力が後押しになる）。その代わり大きさを
 *       ゲインの {@link #DAMPER_MAX_SHARE} で抑え、合わせた値も強さの上限で切る。機器のダンパー効果（DirectInput の
 *       damper）は使わない——効きの単位が機器ごとに違い、ドライバーの設定で 0 にされていることも多い。
 *       <b>車が横滑りしている間は抜く</b>（{@link #DAMPER_SLIDE_START}）。カウンター側へ回るのを遅らせないため</li>
 * </ul>
 *
 * <h2>安全策</h2>
 * <p>DD ハンコンは手首を痛めるほどの力を出せる。ゲームの側でおかしな値が出ても、手元のハンドルが
 * 急に回らないようにする。</p>
 * <ul>
 *   <li><b>強さの上限</b> … 出力は「強さ」（既定 30%）を超えない。機器が出せる最大に対する割合</li>
 *   <li><b>強める向きの変化の速さの上限</b> … {@link #RISE_PER_SECOND}。力が増えるのは 0 から上限まで最短 0.25 秒。
 *       弱める向き（0 へ近づく）は速くてよい——急に力が抜けても怪我はしない。向きが反転するときは、
 *       いったん 0 まで速く抜けてから、反対側へはゆっくり立ち上がる</li>
 *   <li><b>立ち上がり</b> … 運転を始めた・画面を閉じた・ウィンドウへ戻った直後は、上限そのものを
 *       {@link #FADE_IN_SECONDS} かけて 0 から上げる。<b>フレームの間が {@link #STALL_NANOS} 空いたあとも 0 から</b>
 *       （機器の力はもう切れているので、止まる前の値をいきなり送らない）。こちらは運転の途中なので
 *       {@link #STALL_FADE_SECONDS} で上げる</li>
 *   <li><b>止める場面</b> … 運転していない・画面を開いている・ウィンドウが手前にない・ハンドルの割り当てが
 *       ハンコンでない、のどれかで即座に 0（{@link Output#stop}）</li>
 *   <li><b>ゲームが止まったら力も止まる</b> … 版の {@link Output} は、短い時間で切れる力として出し、毎フレーム
 *       出し直すこと。ゲームが固まったり落ちたりすれば出し直しが止まり、力はひとりでに消える</li>
 *   <li><b>手放す</b> … 力を出していない状態が {@link #RELEASE_NANOS} 続いたら機器を閉じる（{@link Output#release}）。
 *       開いたままだとオートセンターが切れたままで、降りたあともハンドルがだらんとする</li>
 * </ul>
 *
 * <h2>最小加重と縁石エフェクト（2026-11-19）</h2>
 * <p>AC（Content Manager）の Minimum force・Kerb effect にあたる。J の FFB のページで決める。</p>
 * <ul>
 *   <li><b>最小加重</b>（{@link #withMinimumForce}）… ベルト・ギア式のハンコンは弱い力が内部の摩擦に負けて手に届かないので、
 *       0 でない力に下駄を履かせる。機器のフルスケールに対する値で、ゲインを掛けたあと・変化の速さの上限の手前で足す
 *       （下駄のぶんもいきなりは来ない）。最大は変えない（強さの上限は守る）。中央をまたぐたびに ±下駄へ跳ぶと直進中に
 *       カタつくので、元の力の {@link #MINIMUM_FORCE_RAMP} までは 0 から下駄まで滑らかにつなぐ</li>
 *   <li><b>縁石エフェクト</b>（{@link #kerbLevel}）… 縁石（タグ {@code kurumamod:curb}）に乗っている間、左右へ交互に小さく押す。
 *       1 ブロックごとに 1 回（{@link #KERB_HZ_MIN}〜{@link #KERB_HZ_MAX} 回/秒）で、行って戻るので車の向きは変えない。
 *       前輪が乗っていれば満額、後輪だけなら半分。<b>変化の速さの上限を通したあとに足す</b>——通すと 0.25 秒かけて
 *       立ち上がるので、脈が速いほど削られて消える。その代わり振れ幅を別に抑える（ゲインの {@link #EFFECT_GAIN_SHARE}、
 *       かつ機器の最大の {@link #EFFECT_MAX}。小さな往復で、大きな力がいきなり来るのとは違う）。立ち上がり・即座の停止・
 *       強さの上限はそのまま掛かる</li>
 *   <li><b>スリップエフェクト</b>（{@link #slipLevel}。AC の Slip effect）… タイヤが滑っている間、{@link #SLIP_HZ} 回/秒で
 *       細かく左右に震わせる。空転・ロック・前輪の横滑り（アンダー）は満額、後輪の横滑りは {@link #SLIP_REAR_SHARE} 倍。
 *       <b>AC と同じく滑っている間ずっと</b>震える（2026-11-19、ユーザーの判断。パッドの振動も同じ決まりにした）。
 *       ドリフト中にうるさい人は 0% にする。縁石と同じく速さの上限を通したあとに足し、振れ幅も同じに抑える。
 *       <b>震わせる細かさは fps で決まる</b>（毎フレーム送るので、30fps では 15 回/秒が上限）</li>
 *   <li><b>衝突エフェクト</b>（{@link #impactLevel}）… ぶつかった瞬間に左右へ揺さぶり、{@link #IMPACT_DECAY_SECONDS} で抜く。
 *       強さはぶつかった速さ（{@link #IMPACT_MIN}〜{@link #IMPACT_FULL} m/s）。パッドの振動の衝突と同じ下限・上限</li>
 *   <li><b>ロードエフェクト</b>（{@link #roadLevel}。AC の Road effect。2026-11-20）… 輪の真下の地面が閾値より大きく跳んだら、
 *       ハンドルをコツッと揺さぶって {@link #ROAD_DECAY_SECONDS} で抜く。拾い方は {@link RoadBump}（パッドの振動の段差と同じ閾値）。
 *       前輪の片側だけが越えたら、最初の一押しはその側へ（段に取られる向き）。両輪・後輪だけなら 1 回ごとに向きを入れ替える。
 *       着地も同じ一打ち。<b>閾値は上りと着地で別々に、1/16 ブロック単位</b>——ブロックの路面は低い段だらけなので、全部拾うと走っている間ずっと震える</li>
 * </ul>
 * <p>縁石・スリップ・衝突・ロードは合わせても {@link #EFFECT_MAX} まで。</p>
 */
public final class ForceFeedback {

    /** 強める向きの変化の速さの上限 [フルスケール/秒]。 */
    static final double RISE_PER_SECOND = 4.0;
    /** 弱める向き（0 へ近づく）の変化の速さの上限 [フルスケール/秒]。 */
    static final double FALL_PER_SECOND = 30.0;
    /** 立ち上がりにかける時間 [秒]（運転を始めた・画面を閉じた・ウィンドウへ戻った直後）。 */
    static final double FADE_IN_SECONDS = 1.5;
    /**
     * フレームの間が空いた（{@link #STALL_NANOS}）あとの立ち上がり [秒]。運転の途中なので短くする。
     * 1.5 秒のままだと、チャンクの読み込みなどで 0.2 秒止まるたびに 1.5 秒ほど手応えが弱いままだった
     * （vJoy で、舵を切ってから力の 90% が届くまで 1.4 秒。ふだんは 0.12 秒。2026-11-16）。
     * 強める向きの変化の速さの上限（{@link #RISE_PER_SECOND}）はそのまま効くので、いきなり強い力は来ない
     */
    static final double STALL_FADE_SECONDS = 0.3;
    /**
     * 1 フレームとして扱う時間の上限 [秒]。固まったあとの最初のフレームで一気に寄せないため。
     * 0.1 秒にしていたら、固まった直後の 1 フレームで 0 から 0.4 まで跳んだ（強めの衝撃）。0.02 秒なら 1 回で 0.08 まで。
     * 50fps を割ると立ち上がりがそのぶん遅くなるが、遅いのは安全な側
     */
    private static final double MAX_FRAME_SECONDS = 0.02;
    /**
     * エフェクト（縁石・スリップ・衝突）の揺れを進める 1 フレームの上限 [秒]。<b>{@link #MAX_FRAME_SECONDS} を使わないこと</b>——
     * あちらは安全策のための切り詰めで、揺れの時間をそれで進めると 30fps で 6 割の速さになる（縁石の脈が 11 回/秒のところ
     * 6.6 回/秒、衝突の揺さぶりが 2 倍近く長く続いた。2026-11-19 に vJoy で見つけた）。固まったあとに位相が飛びすぎないだけの上限
     */
    private static final double MAX_EFFECT_FRAME_SECONDS = 0.1;

    /**
     * フレームの間がこれだけ空いたら、機器の力は切れているとみなして立ち上がりからやり直す [ns]。
     * 版の {@link Output} は 150ms で切れる力として出すので、それより少し短くしておく。やり直さないと、
     * チャンクの読み込みなどで止まったあとの最初のフレームで、0 に落ちていた機器へ止まる前の力をいきなり送ることになる
     */
    static final long STALL_NANOS = 120_000_000L;

    /**
     * 運転していない状態がこれだけ続いたら、機器を手放す [ns]（{@link Output#release}）。
     * 開いたままだとオートセンターが切れたままで、降りたあと・メニューの間もハンドルがだらんとする
     */
    static final long RELEASE_NANOS = 3_000_000_000L;

    /** 止まっている・ゆっくり動いているときのセンタリング（力の元が 0 になるので、ハンドルがだらんとしないように）。 */
    static final double LOW_SPEED_CENTERING = 0.25;
    /** センタリングが抜けきる速さ [m/s]。これより速ければセルフアライニングトルクだけ。 */
    static final double LOW_SPEED_FADE = 5.0;

    /** 最小加重を 0 から満額までつなぐ幅（元の力 -1〜1 に対して）。これより弱い力は下駄も比例して小さくする。 */
    static final double MINIMUM_FORCE_RAMP = 0.05;

    /** 縁石エフェクトが始まる速さ [m/s]。振動と同じ。 */
    static final double KERB_MIN_SPEED = 1.5;
    /** 縁石の脈の速さの下限・上限 [回/秒]。振動と同じ（1 ブロックごとに 1 回）。 */
    static final double KERB_HZ_MIN = 4.0;
    static final double KERB_HZ_MAX = 11.0;
    /** 1 回ぶんの押す長さ [s]。脈の間隔の {@link #KERB_PULSE_SHARE} までに収める。 */
    static final double KERB_PULSE_SECONDS = 0.055;
    static final double KERB_PULSE_SHARE = 0.55;
    /** 縁石・スリップエフェクト 100% のときの振れ幅（ゲインに対する割合）。 */
    static final double EFFECT_GAIN_SHARE = 0.5;
    /** 縁石・スリップエフェクトの振れ幅の上限（機器の最大に対する割合。合わせてもこれまで）。ゲインを上げてもこれより大きくしない。 */
    static final double EFFECT_MAX = 0.15;
    /** 後輪だけが乗っているときの割合。 */
    static final double KERB_REAR_SHARE = 0.5;
    /** スリップエフェクトの震える速さ [回/秒]。縁石（4〜11）と混ざらない細かさ。60fps で 1 往復に 2.4 フレーム。 */
    static final double SLIP_HZ = 25.0;
    /** 後輪の横滑りの割合。空転・ロック・前輪の横滑りを 1 として。パッドの振動（{@code Rumble.SLIDE_MAX}）と同じ。 */
    static final double SLIP_REAR_SHARE = 0.8;
    /** 衝突エフェクトが始まる速さ・最大になる速さ [m/s]。パッドの振動と同じ。 */
    static final double IMPACT_MIN = 2.5;
    static final double IMPACT_FULL = 12.0;
    /** 衝突の揺さぶりが抜けていく時定数 [s]。 */
    static final double IMPACT_DECAY_SECONDS = 0.12;
    /** 衝突の揺さぶりの速さ [回/秒]。30fps でも 1 往復に 2 フレーム取れる。 */
    static final double IMPACT_HZ = 15.0;
    /** ロードエフェクトの一打ちが抜けていく時定数 [s]。衝突より短く、1〜2 往復で消える。 */
    static final double ROAD_DECAY_SECONDS = 0.06;
    /** ロードエフェクトの揺さぶりの速さ [回/秒]。 */
    static final double ROAD_HZ = 15.0;

    /**
     * ダンパー 100% のときの係数 [ゲインに対する割合 / (rad/s)]。ハンドルが 1 rad/s（57°/秒）で回っているとき、ゲインの
     * この割合の力で逆らう。<b>ゲインに比例させる</b>のは、抑えたい相手（戻す力のバネ）がゲインに比例して硬くなるため。
     * 既定の 30% で、DD（8・20Nm）・ベルト・ギアのどれでも、30° ずらして手を離したハンドルが往復せずに落ち着いた
     */
    static final double DAMPER_FULL = 0.2;
    /** ダンパーの力の上限（ゲインに対する割合）。変化の速さの上限を通さないので、大きさで抑える。 */
    static final double DAMPER_MAX_SHARE = 0.5;
    /**
     * 車が横滑りしている間はダンパーを抜く。車の横滑りの角度がこの始まり [rad] から幅 [rad] のあいだで 0 まで下げる。
     * <b>滑っているときのハンドルは、戻す力でカウンター側へ速く回ってほしい</b>——ダンパーを掛けたままだと、30% で
     * 250°/秒ほどで頭打ちになり（要るのは 1000°/秒ほど）、ドリフトのプリセットの車は手を離しても必ず回りきった
     * （12Nm の DD・ゲイン 30〜80%。抜くとダンパー 0% のときと同じだけ立て直せる）。行き過ぎて振れるのを抑えたいのは
     * 滑っていないときなので、直進で 30° ずらして離したあとの収まりは変わらない
     */
    static final double DAMPER_SLIDE_START = Math.toRadians(6.0);
    static final double DAMPER_SLIDE_WIDTH = Math.toRadians(8.0);
    /**
     * 回る速さをならす時定数 [s]。機器の報告の刻み（125 回/秒など）とフレームがずれると、同じ速さで回していても
     * 1 フレームごとの読みの差が 0 と 2 倍を行き来する。長くすると遅れて効かなくなる（30fps で振動が残った）
     */
    static final double DAMPER_SMOOTH_SECONDS = 0.010;
    /**
     * 1 フレームでこれより大きく動いた読みは、回ったのではなく読みが跳んだものとして捨てる [度]。
     * 手を離した DD が勢いよく回っても、30fps で 1 フレーム 60° ほど
     */
    static final double DAMPER_JUMP_DEGREES = 90.0;

    /**
     * 力を出す口。版が {@link #setOutput} で置く。
     *
     * <p><b>{@link #send} の力は短い時間（0.2 秒以下）で切れるように出すこと。</b>毎フレーム呼ばれるので、
     * 呼ばれなくなったら止まる、という形にしておく。例外は投げないこと。</p>
     */
    public interface Output {
        /**
         * 機器へ力を出す。
         *
         * @param pad   ハンドルの割り当ての機器
         * @param level -1〜1。正でハンドルを右へ回す向き（機器が出せる最大に対する割合）
         */
        void send(ControllerInput.Pad pad, double level);

        /** 力を止める。何度呼んでもよい。 */
        void stop();

        /**
         * 力を出す前の重い準備（ライブラリの読み込みなど）。ハンドルがハンコンで割り当ててあれば、最初のフレームで
         * 1 回だけ呼ぶ。<b>走り出した瞬間に止まらないように、先に済ませておく</b>ためのもの。
         * 機器はまだ開かないこと（開くとオートセンターが切れ、走っていない間もハンドルがだらんとする）。
         */
        default void prepare() {
        }

        /**
         * 機器を手放す（閉じてオートセンターを戻す）。運転していない状態がしばらく続いたら呼ぶ。
         * 次に {@link #send} が来たら開き直すこと。
         */
        default void release() {
        }

        /**
         * この機器へ力を出せそうか（J の画面の状態の行）。<b>機器を開かずに調べること</b>（開くとオートセンターが切れる）。
         * 開いて分かること（一定の力が出せない・ほかのアプリが使っていて開けない）は、前に開こうとしたときの結果を返す。
         * メインスレッドから呼ぶ。
         *
         * @return {@link Status#READY}、または出せない理由（{@link Status#NO_SDL}・{@link Status#NO_DEVICE}・
         *         {@link Status#NOT_HAPTIC}・{@link Status#NO_CONSTANT}・{@link Status#BUSY}）
         */
        default Status check(ControllerInput.Pad pad) {
            return Status.READY;
        }
    }

    /** J の画面の FFB のページに出す状態。 */
    public enum Status {
        /** 出せる（運転を始めると力を出す）。 */
        READY,
        /** 設定でフォースフィードバックを切っている（コントローラごと切っているときも）。 */
        DISABLED,
        /** ハンドルが「ハンコン（直結）」で割り当てられていない。 */
        NOT_WHEEL,
        /** ハンドルの機器がつながっていない。 */
        NO_DEVICE,
        /** SDL3 が使えない（読み込めなかった・GLFW で読んでいる）。 */
        NO_SDL,
        /** 機器がフォースフィードバックに対応していない。 */
        NOT_HAPTIC,
        /** 機器が一定の力（constant）を出せない。 */
        NO_CONSTANT,
        /** 機器を開けなかった（ほかのアプリが使っているなど）。 */
        BUSY
    }

    /**
     * いまの状態と、ハンドルの機器（無ければ null）。
     */
    public record State(Status status, ControllerInput.Pad pad) {
    }

    /** J の画面の状態の行。メインスレッドから呼ぶ。 */
    public static State state() {
        if (!ControllerInput.isEnabled() || !ControllerInput.feedbackEnabled()) {
            return new State(Status.DISABLED, null);
        }
        // 画面の状態の行なので、いまどちらで運転しているかではなく、ハンコンの組の割り当てで見る
        if (!ControllerInput.wheelSteerBound()) {
            return new State(Status.NOT_WHEEL, null);
        }
        ControllerInput.Pad pad = ControllerInput.padOf(
                ControllerInput.binding(ControllerInput.Setup.WHEEL, ControllerAction.STEER));
        if (pad == null) {
            return new State(Status.NO_DEVICE, null);
        }
        if (output == null) {
            return new State(Status.NO_SDL, pad);
        }
        Status status;
        try {
            status = output.check(pad);
        } catch (RuntimeException | LinkageError e) {
            status = Status.NO_SDL;
        }
        return new State(status == null ? Status.READY : status, pad);
    }

    private static Output output;

    /** 物理から受け取った目標（-1〜1、強さを掛ける前）。 */
    private static double target;
    /**
     * ハンドルの位置（-1〜1。車のロックで ±1）から、いまの車の状態での元の力（-1〜1）を求めるもの。{@link #tick} が
     * 運転している車のもの（{@code CarCore#steeringTorque(double, double, double)}）を置く。フレームごとに、手元のハンドルの
     * 今の位置で力を求め直すのに使う。無ければティックで受け取った力のまま
     */
    private static java.util.function.DoubleUnaryOperator live;
    /** ティックで受け取った車の速さ [m/s]。 */
    private static double drivenSpeed;
    /** ダンパーを残す割合（0〜1）。車が横滑りしている間は下がる（{@link #DAMPER_SLIDE_START}）。 */
    private static double damperKeep = 1.0;
    /** 前のフレームで読んだ手元のハンドルの角度 [度]（無ければ NaN）と、ならした回る速さ [rad/s]。 */
    private static double lastDegrees = Double.NaN;
    private static double turning;
    /** いま出している値（強さ・立ち上がりを掛けたあと）。 */
    private static double current;
    /** 立ち上がりの進み（0〜1）。 */
    private static double fade;
    /** いまの立ち上がりにかける時間 [秒]（{@link #FADE_IN_SECONDS} か {@link #STALL_FADE_SECONDS}）。 */
    private static double fadeSeconds = FADE_IN_SECONDS;
    /** 毎ティックの目標が来ているか（運転しているか）。 */
    private static boolean driving;
    private static long lastNanos;
    /** {@link Output#prepare} を呼んだか。 */
    private static boolean prepared;
    /** 力を出していない状態が始まった時刻（出しているあいだは 0）。 */
    private static long idleSince;
    /** {@link Output#release} を呼んでから、まだ出していないか。 */
    private static boolean released = true;
    /** 縁石に乗っているときの車速 [m/s]。乗っていなければ 0。 */
    private static double kerbSpeed;
    /** 縁石に乗っている輪の割合（前輪なら 1、後輪だけなら {@link #KERB_REAR_SHARE}）。 */
    private static double kerbShare;
    /** 縁石の脈の位相（0〜1）と、次の 1 回を押す向き。 */
    private static double kerbPhase;
    private static double kerbSign = 1.0;
    /** タイヤの滑り（FFB 用に 1 つ持つ）と、いまの滑りの強さ（0〜1）、震えの位相（0〜1）。 */
    private static final TireSlip SLIP = new TireSlip();
    private static double slip;
    private static double slipPhase;
    /** 衝突の強さ（0〜1。来たときに上げ、毎フレーム抜く）と揺さぶりの位相（0〜1）。 */
    private static double kick;
    private static double kickPhase;
    /** ロードエフェクトの強さ（0〜1。段を越えたときに上げ、毎フレーム抜く）・位相（0〜1）・最初に押す向き。 */
    private static double roadKick;
    private static double roadPhase;
    private static double roadSign = 1.0;

    private ForceFeedback() {
    }

    public static void setOutput(Output out) {
        output = out;
    }

    /** この版で力を出せるか（画面で設定を出すか決める）。 */
    public static boolean available() {
        return output != null;
    }

    /**
     * ソフトロックの壁が立ち上がりきるまでの角度 [度]。車のロックをこれだけ越えたところで壁の力が最大になる。
     * 0 にすると、ロックを 1° 越えただけで最大の力が掛かる（壁に当たる衝撃が強すぎる）。
     */
    static final double SOFT_LOCK_RAMP_DEGREES = 15.0;

    /**
     * 毎ティック（車の物理が進んだあと）。元になる力（セルフアライニングトルク）と縁石を読む。
     * 手元のハンドルの位置とロックの越え方は {@link ControllerInput} から読む。
     *
     * @param car 運転している車。運転していなければ null
     */
    public static void tick(CarCore car) {
        if (car == null) {
            live = null;
            driving = false;
            target = 0.0;
            kerbSpeed = 0.0;
            slip = 0.0;
            kick = 0.0;
            roadKick = 0.0;
            SLIP.reset();
            return;
        }
        CarState state = car.state();
        boolean front = false;
        boolean rear = false;
        for (Wheel wheel : Wheel.VALUES) {
            if (state.wheelLoad[wheel.ordinal()] > 0.0 && car.isOnCurb(wheel)) {
                front |= wheel.isFront();
                rear |= !wheel.isFront();
            }
        }
        SLIP.update(car);
        double slipping = SLIP.level(SLIP_REAR_SHARE);
        drive(car.steeringTorque(ControllerInput.feedbackCaster(), ControllerInput.feedbackLimitBuild()),
                Math.hypot(state.forwardSpeed, state.lateralSpeed),
                front ? 1.0 : rear ? KERB_REAR_SHARE : 0.0, slipping);
        live = axis -> car.steeringTorque(ControllerInput.feedbackCaster(), ControllerInput.feedbackLimitBuild(), axis);
        double side = Math.atan2(Math.abs(state.lateralSpeed), Math.max(Math.abs(state.forwardSpeed), 3.0));
        damperKeep = 1.0 - Math.max(0.0, Math.min(1.0, (side - DAMPER_SLIDE_START) / DAMPER_SLIDE_WIDTH));
        RoadBump.Hit hit = RoadBump.of(car);
        bump(hit.level(), hit.side());
    }

    /**
     * 段を越えた（ロードエフェクト）。{@link #tick} から呼ぶ（ゲーム抜きで vJoy へ流して確かめるときは直接呼ぶ）。
     *
     * @param level 強さ（0〜1）。0 なら何もしない
     * @param side  越えた側。前輪の左だけなら -1、右だけなら 1、両方・後輪だけなら 0（前の一打ちと逆の向きから）
     */
    static void bump(double level, int side) {
        if (!(level > 0.0) || level < roadKick) {
            return;
        }
        // 新しい一打ちは頭（いちばん強い向き）から揺さぶり直す
        roadKick = Math.min(1.0, level);
        roadPhase = 0.0;
        roadSign = side != 0 ? side : -roadSign;
    }

    /**
     * {@link #tick} の中身。車から読んだ値を受け取る（ゲーム抜きで vJoy へ流して確かめるときはここを直接呼ぶ）。
     *
     * @param aligning 物理のセルフアライニングトルク（-1〜1）
     * @param speed    車の速さ [m/s]
     * @param kerb     縁石に乗っている輪の割合（前輪なら 1、後輪だけなら {@link #KERB_REAR_SHARE}、乗っていなければ 0）
     * @param slipping タイヤの滑りの強さ（0〜1）
     */
    static void drive(double aligning, double speed, double kerb, double slipping) {
        live = null;
        damperKeep = 1.0;
        driving = true;
        drivenSpeed = speed;
        target = targetOf(aligning, speed, ControllerInput.value(ControllerAction.STEER),
                ControllerInput.beyondLockDegrees());
        kerbShare = kerb;
        kerbSpeed = kerb > 0.0 && speed > KERB_MIN_SPEED ? speed : 0.0;
        slip = Double.isFinite(slipping) ? Math.max(0.0, Math.min(1.0, slipping)) : 0.0;
    }

    /**
     * {@link #drive} に続けて呼ぶ。フレームごとに力を求め直す口を置く（ゲーム抜きで確かめるとき。{@link #tick} は車のものを置く）。
     *
     * @param torqueAt ハンドルの位置（-1〜1。車のロックで ±1）から元の力（-1〜1）を求めるもの
     */
    static void live(java.util.function.DoubleUnaryOperator torqueAt) {
        live = torqueAt;
    }

    /**
     * 元になる力から目標を決める。低速ではセンタリングを足し、車のロックを越えていればソフトロック（壁）を足す。
     *
     * <p><b>壁も安全策の内側にある。</b>強さの上限・変化の速さの上限を通るので、ロックに勢いよく当てても、
     * 手元に返る力は設定の強さを超えず、立ち上がりも 0.25 秒かかる。</p>
     *
     * @param steerAxis  手元のハンドルの位置（-1〜1）
     * @param beyondLock 車のロックを越えている量 [度]（正で右へ越えている）
     */
    static double targetOf(double aligning, double speed, double steerAxis, double beyondLock) {
        double low = Math.max(0.0, 1.0 - Math.abs(speed) / LOW_SPEED_FADE);
        double value = aligning - steerAxis * LOW_SPEED_CENTERING * low;
        if (beyondLock != 0.0) {
            // 越えた向きと逆へ押し返す。越えるほど強く、SOFT_LOCK_RAMP_DEGREES で最大。ほかの力より優先する
            double wall = Math.min(1.0, Math.abs(beyondLock) / SOFT_LOCK_RAMP_DEGREES);
            value = value * (1.0 - wall) - Math.signum(beyondLock) * wall;
        }
        return Double.isFinite(value) ? Math.max(-1.0, Math.min(1.0, value)) : 0.0;
    }

    /**
     * 毎フレーム。力を寄せて出す。
     *
     * @param active 画面を開いておらず、ウィンドウが手前にあるか
     */
    public static void frame(boolean active) {
        if (output == null) {
            return;
        }
        if (!prepared && ControllerInput.isEnabled() && ControllerInput.feedbackEnabled()
                && ControllerInput.wheelSteerBound()) {
            // ハンコンで割り当ててあれば、走る前（タイトル画面や J の画面）に準備を済ませる
            prepared = true;
            try {
                output.prepare();
            } catch (RuntimeException | LinkageError e) {
                // 準備できなくても、出すときにもう一度試す（そこでも失敗すれば出さない）
            }
        }
        long now = System.nanoTime();
        boolean stalled = lastNanos != 0L && now - lastNanos > STALL_NANOS;
        double sinceLast = lastNanos == 0L ? 0.0 : (now - lastNanos) / 1.0e9;
        double dt = lastNanos == 0L ? 0.0 : Math.min(MAX_FRAME_SECONDS, (now - lastNanos) / 1.0e9);
        double elapsed = lastNanos == 0L ? 0.0 : Math.min(MAX_EFFECT_FRAME_SECONDS, (now - lastNanos) / 1.0e9);
        lastNanos = now;

        ControllerInput.Pad pad = active && driving ? wheelPad() : null;
        if (pad == null) {
            halt();
            if (idleSince == 0L) {
                idleSince = now;
            } else if (!released && now - idleSince > RELEASE_NANOS) {
                released = true;
                try {
                    output.release();
                } catch (RuntimeException | LinkageError e) {
                    // 手放せなくても力は止まっている
                }
            }
            return;
        }
        idleSince = 0L;
        released = false;
        if (stalled) {
            // 機器の力はもう切れている。止まる前の値をいきなり送らず、0 から立ち上げ直す
            current = 0.0;
            fade = 0.0;
            fadeSeconds = STALL_FADE_SECONDS;
            // 止まっていた間の動きを「回る速さ」にしない
            lastDegrees = Double.NaN;
            turning = 0.0;
        }
        fade = Math.min(1.0, fade + dt / fadeSeconds);
        double limit = ControllerInput.feedbackStrength() * fade;
        double sign = ControllerInput.feedbackInvert() ? -1.0 : 1.0;
        // 手元のハンドルの今の位置。力（バネ）を求め直し、回る速さからダンパーを出す
        double steer = ControllerInput.steerNow();
        double damper = 0.0;
        if (Double.isFinite(steer)) {
            double degrees = steer * ControllerInput.wheelRotation() / 2.0;
            if (live != null) {
                target = targetOf(live.applyAsDouble(degrees / ControllerInput.CAR_LOCK_DEGREES),
                        drivenSpeed, steer, ControllerInput.beyondLockDegrees(degrees));
            }
            damper = damperLevel(degrees, sinceLast, ControllerInput.feedbackDamper() * damperKeep, limit);
        }
        double goal = sign * withMinimumForce(target, ControllerInput.feedbackMinimumForce() * fade, limit);
        current = approach(current, goal, dt);
        // 縁石・滑りは変化の速さの上限を通したあとに足す（振れ幅は合わせて EFFECT_MAX まで）。合わせても強さの上限は越えない
        double effects = kerbLevel(elapsed, ControllerInput.feedbackKerb(), limit)
                + slipLevel(elapsed, ControllerInput.feedbackSlip(), limit)
                + impactLevel(elapsed, ControllerInput.feedbackImpact(), limit)
                + roadLevel(elapsed, ControllerInput.feedbackRoad(), limit);
        effects = Math.max(-EFFECT_MAX, Math.min(EFFECT_MAX, effects));
        double level = Math.max(-limit, Math.min(limit, current + effects + sign * damper));
        try {
            output.send(pad, level);
        } catch (RuntimeException | LinkageError e) {
            // 出せなくても運転は続ける
        }
    }

    /**
     * ダンパーの今の値（機器の最大に対する割合。正でハンドルを右へ回す向き）。毎フレーム呼ぶ（読みを覚える）。
     * ハンドルが回っている向きと逆へ、回る速さに比例して押す。大きさはゲインの {@link #DAMPER_MAX_SHARE} まで。
     *
     * @param degrees 手元のハンドルの今の角度 [度]（正で右）
     * @param seconds 前のフレームからの時間 [s]（切り詰めない実際の値）
     * @param setting ダンパーの設定（0〜1）
     * @param limit   強さ（ゲイン × 立ち上がり）
     */
    static double damperLevel(double degrees, double seconds, double setting, double limit) {
        double previous = lastDegrees;
        lastDegrees = degrees;
        if (!Double.isFinite(previous) || !(seconds > 0.0) || seconds > MAX_EFFECT_FRAME_SECONDS
                || Math.abs(degrees - previous) > DAMPER_JUMP_DEGREES) {
            // 前の読みが無い・間が空いた・読みが跳んだ。速さが分からないので、ならした値も捨てる
            turning = 0.0;
            return 0.0;
        }
        double measured = Math.toRadians(degrees - previous) / seconds;
        turning += (measured - turning) * (1.0 - Math.exp(-seconds / DAMPER_SMOOTH_SECONDS));
        if (!(setting > 0.0) || !(limit > 0.0)) {
            return 0.0;
        }
        double max = limit * DAMPER_MAX_SHARE;
        return Math.max(-max, Math.min(max, -turning * DAMPER_FULL * setting * limit));
    }

    /**
     * 最小加重を履かせた出力（機器の最大に対する割合、向きは元の力のまま）。
     *
     * <p>{@code |out| = m·r + |x|·limit·(1 − m/limit)}（r は元の力が {@link #MINIMUM_FORCE_RAMP} に届くまで 0→1）。
     * 元の力が 0 なら 0、1 なら {@code limit} のまま。m はゲイン（{@code limit}）を越えない。</p>
     *
     * @param x       元の力（-1〜1）
     * @param minimum 最小加重（機器の最大に対する割合）
     * @param limit   強さ（ゲイン × 立ち上がり）
     */
    static double withMinimumForce(double x, double minimum, double limit) {
        double scaled = x * limit;
        if (minimum <= 0.0 || limit <= 0.0 || x == 0.0) {
            return scaled;
        }
        double m = Math.min(minimum, limit);
        double ramp = Math.min(1.0, Math.abs(x) / MINIMUM_FORCE_RAMP);
        return Math.signum(x) * (m * ramp + Math.abs(scaled) * (1.0 - m / limit));
    }

    /**
     * 運転している車がぶつかった。運転している側で、ぶつかるたびに呼ぶ（パッドの振動の {@link Rumble#impact} と同じ所から）。
     *
     * @param speed ぶつかった速さ [m/s]
     */
    public static void impact(double speed) {
        if (!(speed >= IMPACT_MIN)) {
            return;
        }
        double level = 0.3 + 0.7 * Math.min(1.0, (speed - IMPACT_MIN) / (IMPACT_FULL - IMPACT_MIN));
        if (level > kick) {
            // 新しい衝突は頭（いちばん強い向き）から揺さぶり直す
            kick = level;
            kickPhase = 0.0;
        }
    }

    /**
     * 衝突エフェクトの今の値（機器の最大に対する割合）。毎フレーム呼ぶ（抜いていく・位相を進める）。
     *
     * @param setting 衝突エフェクトの設定（0〜1）
     * @param limit   強さ（ゲイン × 立ち上がり）
     */
    private static double impactLevel(double dt, double setting, double limit) {
        kick *= Math.exp(-dt / IMPACT_DECAY_SECONDS);
        if (kick < 0.01 || setting <= 0.0) {
            kick = kick < 0.01 ? 0.0 : kick;
            return 0.0;
        }
        kickPhase = (kickPhase + flickerStep(dt, IMPACT_HZ)) % 1.0;
        double amplitude = Math.min(EFFECT_MAX, limit * EFFECT_GAIN_SHARE) * setting * kick;
        return kickPhase < 0.5 ? amplitude : -amplitude;
    }

    /**
     * ロードエフェクトの今の値（機器の最大に対する割合）。毎フレーム呼ぶ（抜いていく・位相を進める）。
     * 最初の半周期は {@link #roadSign} の向きへ押し、あとは入れ替えながら抜ける。
     *
     * @param setting ロードエフェクトの設定（0〜1）
     * @param limit   強さ（ゲイン × 立ち上がり）
     */
    private static double roadLevel(double dt, double setting, double limit) {
        if (roadKick < 0.01 || setting <= 0.0) {
            roadKick = 0.0;
            return 0.0;
        }
        double amplitude = Math.min(EFFECT_MAX, limit * EFFECT_GAIN_SHARE) * setting * roadKick;
        double value = roadSign * (roadPhase < 0.5 ? amplitude : -amplitude);
        // 位相を進めるのも抜くのも出したあと。先にやると 1 フレーム目が fps しだいで削られ（vJoy で 30fps 0.086・
        // 60fps 0.113・144fps 0.133。2026-11-20）、30fps では半周先（逆の向き）にもなる
        roadPhase = (roadPhase + flickerStep(dt, ROAD_HZ)) % 1.0;
        roadKick *= Math.exp(-dt / ROAD_DECAY_SECONDS);
        return value;
    }

    /**
     * 細かい往復の 1 フレームぶんの位相の進み。<b>半周で頭打ちにする</b>——fps が揺れの 2 倍に届かないと、1 フレームで半周より
     * 先へ進んで見かけの遅い揺れに化ける（25 回/秒を 30fps で刻むと 5 回/秒になった。車輪が逆回りに見えるのと同じ）。
     * 頭打ちにすれば毎フレーム向きが入れ替わる、その fps で出せるいちばん細かい揺れになる（30fps で 15 回/秒）
     */
    private static double flickerStep(double dt, double hz) {
        return Math.min(0.5, dt * hz);
    }

    /**
     * スリップエフェクトの今の値（機器の最大に対する割合）。滑っていなければ 0。毎フレーム呼ぶ（位相を進める）。
     * 半周期ごとに向きを入れ替える矩形の震え（細かい往復なので、正弦にしてもフレームの刻みで角が立つ）。
     *
     * @param setting スリップエフェクトの設定（0〜1）
     * @param limit   強さ（ゲイン × 立ち上がり）
     */
    private static double slipLevel(double dt, double setting, double limit) {
        if (slip <= 0.0 || setting <= 0.0) {
            slipPhase = 0.0;
            return 0.0;
        }
        slipPhase = (slipPhase + flickerStep(dt, SLIP_HZ)) % 1.0;
        double amplitude = Math.min(EFFECT_MAX, limit * EFFECT_GAIN_SHARE) * setting * slip;
        return slipPhase < 0.5 ? amplitude : -amplitude;
    }

    /**
     * 縁石エフェクトの今の値（機器の最大に対する割合）。縁石に乗っていなければ 0。毎フレーム呼ぶ（脈の位相を進める）。
     * 1 回ごとに押す向きを左右で入れ替え、押している間に少し抜く（当たった瞬間がいちばん強い）。
     *
     * @param setting 縁石エフェクトの設定（0〜1）
     * @param limit   強さ（ゲイン × 立ち上がり）
     */
    private static double kerbLevel(double dt, double setting, double limit) {
        if (kerbSpeed <= 0.0 || setting <= 0.0) {
            // 次に縁石へ乗った瞬間に 1 回目を押す
            kerbPhase = 0.0;
            return 0.0;
        }
        double hz = Math.max(KERB_HZ_MIN, Math.min(KERB_HZ_MAX, kerbSpeed));
        double next = kerbPhase + dt * hz;
        if (next >= 1.0) {
            kerbSign = -kerbSign;
        }
        kerbPhase = next % 1.0;
        double since = kerbPhase / hz;
        // フレームが粗い（30fps で 33ms）と 1 回ぶんが 1 フレームにも当たらず飛ぶので、最低 1 フレームぶんは取る
        double pulse = Math.max(Math.min(KERB_PULSE_SECONDS, KERB_PULSE_SHARE / hz), dt * 1.01);
        if (since >= pulse) {
            return 0.0;
        }
        double grow = 0.7 + 0.3 * Math.min(1.0, kerbSpeed / 20.0);
        double amplitude = Math.min(EFFECT_MAX, limit * EFFECT_GAIN_SHARE) * setting * kerbShare * grow;
        return kerbSign * amplitude * (1.0 - 0.35 * since / pulse);
    }

    /**
     * 安全策の変化の速さで寄せる。0 へ近づく向きは速く、離れる向きはゆっくり。
     * 向きが反転するときは、まず 0 まで速く抜く。
     */
    static double approach(double from, double to, double dt) {
        if (from != 0.0 && Math.signum(to) != Math.signum(from)) {
            // 反対側（か 0）へ: 0 まで速く抜く
            double step = FALL_PER_SECOND * dt;
            return Math.abs(from) <= step ? 0.0 : from - Math.signum(from) * step;
        }
        double diff = to - from;
        boolean rising = Math.abs(to) > Math.abs(from);
        double step = (rising ? RISE_PER_SECOND : FALL_PER_SECOND) * dt;
        return Math.abs(diff) <= step ? to : from + Math.signum(diff) * step;
    }

    /** 力を出す相手。いまハンコンで運転していて（パッドを触っている間は出さない）、その機器がつながっていて、設定で有効なとき。 */
    private static ControllerInput.Pad wheelPad() {
        if (!ControllerInput.isEnabled() || !ControllerInput.feedbackEnabled() || !ControllerInput.isDirectSteer()) {
            return null;
        }
        return ControllerInput.padOf(ControllerInput.binding(ControllerInput.Setup.WHEEL, ControllerAction.STEER));
    }

    /** 即座に止め、次に出すときは立ち上がりからやり直す。 */
    private static void halt() {
        boolean wasOutput = current != 0.0 || fade > 0.0;
        current = 0.0;
        fade = 0.0;
        fadeSeconds = FADE_IN_SECONDS;
        // 止めている間の衝突・段差は、戻ったときに出さない
        kick = 0.0;
        roadKick = 0.0;
        // 止めている間にハンドルを動かしたぶんを、戻ったときの「回る速さ」にしない
        lastDegrees = Double.NaN;
        turning = 0.0;
        if (wasOutput) {
            try {
                output.stop();
            } catch (RuntimeException | LinkageError e) {
                // 止められなくても、出し直しが止まるので力は切れる
            }
        }
    }
}
