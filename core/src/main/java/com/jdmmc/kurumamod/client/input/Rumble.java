package com.jdmmc.kurumamod.client.input;

import com.jdmmc.kurumamod.car.CarCore;
import com.jdmmc.kurumamod.physics.CarState;
import com.jdmmc.kurumamod.physics.Wheel;

/**
 * パッドの振動を決めるところ。<b>振動させるのは版の {@link Output}</b>（SDL の {@code SDL_RumbleJoystick}）。
 * フォースフィードバック（{@link ForceFeedback}）のハンコン版にあたる、パッドで運転している人向けの手応え。
 *
 * <p><b>振動させるのは衝突・縁石・タイヤの滑り・段差</b>（2026-11-16、ユーザーの判断。段差は 2026-11-20 に閾値付きで足した）。
 * 種類ごとに J の「振動」のページで切り替え・強さを決められる（{@link Kind}）。</p>
 *
 * <ul>
 *   <li>衝突: 衝突の強さ（{@link #impact}）。来た瞬間がいちばん強く、{@link #KICK_DECAY_SECONDS} で抜ける。左（重い）
 *   モーターを主に、右（軽い）モーターも半分</li>
 *   <li>縁石: どれかの輪がタグ {@code kurumamod:curb} のブロック（既定はカーペット）に乗っている間、ガガガと脈打つ。
 *   <b>段差ではなく、乗っているブロックで決める</b>（カーペットは 1/16 ブロックしかなく、荷重の変化では拾えない）。
 *   脈の速さは車速に合わせる（1 ブロックごとに 1 回、{@link #CURB_HZ_MIN}〜{@link #CURB_HZ_MAX}）。
 *   1 回ごとに左を短く強く回して間を空け（{@link #CURB_PULSE_SECONDS}）、右は頭に一瞬だけ鳴らす
 *   （{@link #CURB_CLICK_SECONDS}）。どこどこどこ、と 1 回ずつ分かれて感じるように</li>
 *   <li>タイヤの滑り: ホイールスピン・ブレーキのロック・前輪の横滑り（アンダー）・後輪の横滑り（{@link #SLIDE_MAX} 倍）。
 *   右（軽い）モーター。<b>滑っている間ずっと</b>震える（ハンコンのスリップエフェクトと同じ決まり。2026-11-19 に「慣れ」を
 *   外した。以前は滑り始めだけ震わせていた）。ドリフト中にうるさい人は J の振動のページで「タイヤの滑り」を切る。
 *   <b>階段・半ブロックの坂で震え続けないように</b>、荷重が停車時の {@link TireSlip#MIN_LOAD} より軽い輪は見ない・
 *   {@link TireSlip#HOLD_TICKS} ティック続いた滑りだけ数える</li>
 *   <li>段差（ロードエフェクト）: 輪の真下の地面が閾値（J の画面、1/16 ブロック単位）より大きく跳んだら、左（重い）モーターを
 *   ゴツッと一打ち（{@link #BUMP_DECAY_SECONDS} で抜く）。拾い方は {@link RoadBump}。FFB のロードエフェクトと同じ閾値</li>
 * </ul>
 *
 * <p>入れなかったもの（2026-11-16 に試して外した）:</p>
 * <ul>
 *   <li>段差を輪の荷重の急な変化で拾う: ブロックでできた路面では 1 ブロックの段がどこにでもあり、震えてばかりでしんどかった。
 *   2026-11-20 に、地面の高さの跳びと閾値で拾い直した（{@link RoadBump}）</li>
 *   <li>路面のざらつき: 草が路面の「土」なので草の上でずっと震えた</li>
 *   <li>ABS: 衝突・縁石・滑りで十分とした</li>
 *   <li>TC: キーボードやパッドで全開にしてもスピンしないための補助としていつも効いているので、はじめから振動させない</li>
 * </ul>
 *
 * <p><b>振動させるのはパッドで運転しているときだけ</b>（ハンドルが「ハンコン（直結）」でないとき）。ハンコンには
 * フォースフィードバックがあるので重ねない。相手はハンドルを割り当てた機器。運転していない・画面を開いている・
 * ウィンドウが手前にない・一時停止のときは止める。</p>
 */
public final class Rumble {

    /** 衝突の振動が始まる速さ [m/s]。車の衝突の音・火花と同じ下限。 */
    static final double IMPACT_MIN = 2.5;
    /** これだけの速さでぶつかると、いちばん強く振動する [m/s]。 */
    static final double IMPACT_FULL = 12.0;
    /** 衝突の振動が抜けていく時定数 [s]。 */
    static final double KICK_DECAY_SECONDS = 0.12;
    /** 縁石の振動が始まる速さ [m/s]。 */
    static final double CURB_MIN_SPEED = 1.5;
    /**
     * 縁石の脈の速さの下限・上限 [回/秒]。<b>上限は 11 まで。</b>以前の 20 では速いと 1 回 1 回が分からず、
     * 右のモーターを回し続けていたのと合わせて細かいビリビリにつぶれた（「どこどこどこ」にならなかった）
     */
    static final double CURB_HZ_MIN = 4.0;
    static final double CURB_HZ_MAX = 11.0;
    /** 縁石の 1 回ぶんで左（重い）モーターを回す長さ [s]。脈の間隔の {@link #CURB_PULSE_SHARE} までに収める。 */
    static final double CURB_PULSE_SECONDS = 0.055;
    static final double CURB_PULSE_SHARE = 0.55;
    /** 1 回の頭で右（軽い）モーターを鳴らす長さ [s]。当たりの硬さだけを出す。回し続けると脈がつぶれる */
    static final double CURB_CLICK_SECONDS = 0.02;
    /** 縁石の振動の強さ（左の脈・右の頭の一打ち）。強さ 100% で速いときに左がいっぱいまで回る。 */
    static final double CURB_LOW = 1.0;
    static final double CURB_HIGH = 0.4;
    /** 後輪の横滑りの振動の最大（空転・ロック・前輪の横滑りを 1 としたとき）。FFB の {@code SLIP_REAR_SHARE} と同じ。 */
    static final double SLIDE_MAX = 0.8;
    /** 段差の一打ちが抜けていく時定数 [s]。衝突より短く、ゴツッと 1 回で終わる。 */
    static final double BUMP_DECAY_SECONDS = 0.07;
    /** 段差の一打ちで右（軽い）モーターを回す割合（左に対して）。当たりの硬さだけ足す。 */
    static final double BUMP_HIGH_SHARE = 0.4;

    /**
     * 振動させる口。版が {@link #setOutput} で置く。
     *
     * <p><b>{@link #rumble} は短い時間で切れるように出すこと</b>（呼ばれなくなったら止まる、という形にしておく）。
     * 例外は投げないこと。</p>
     */
    public interface Output {
        /**
         * @param pad  振動させる機器
         * @param low  左（重い）モーター 0〜1
         * @param high 右（軽い）モーター 0〜1
         */
        void rumble(ControllerInput.Pad pad, double low, double high);

        /** 振動を止める。何度呼んでもよい。 */
        void stopRumble();
    }

    /** 振動の種類。J の「振動」のページで種類ごとに切り替え・強さを決める。 */
    public enum Kind {
        /** 衝突。 */
        IMPACT("impact", 0.6),
        /** 縁石（タグ {@code kurumamod:curb}）に乗っている。 */
        CURB("curb", 0.3),
        /** タイヤの滑り。 */
        SLIP("slip", 0.5),
        /** 段差（ロードエフェクト）。 */
        ROAD("road", 0.4);

        private final String key;
        private final double defaultStrength;

        Kind(String key, double defaultStrength) {
            this.key = key;
            this.defaultStrength = defaultStrength;
        }

        /** 保存のキーと、画面の文字の鍵の末尾。 */
        public String key() {
            return key;
        }

        public double defaultStrength() {
            return defaultStrength;
        }
    }

    /** いま振動させられるか（J の「振動」のページに出す）。 */
    public enum Status {
        /** 振動させられる。 */
        READY,
        /** 設定で切ってある。 */
        DISABLED,
        /** ハンドルが「ハンコン（直結）」。FFB を使うので振動させない。 */
        DIRECT_STEER,
        /** ハンドルを割り当てていない・その機器がつながっていない。 */
        NO_DEVICE
    }

    /** いまの状態と、振動させる相手（いなければ null）。 */
    public record State(Status status, ControllerInput.Pad pad) {
    }

    private static Output output;

    /** 衝突の振動。来たときに上げ、毎フレーム抜いていく。 */
    private static double kick;
    private static boolean driving;
    private static boolean running;
    private static long lastNanos;
    /** 縁石に乗っている輪があるときの車速 [m/s]。乗っていなければ 0。 */
    private static double curbSpeed;
    /** 縁石の脈の位相（0〜1）。速さが変わっても脈が飛ばないよう、毎フレーム進める。 */
    private static double curbPhase;
    /** 段差の一打ち（0〜1）。来たときに上げ、毎フレーム抜いていく。 */
    private static double bump;
    /** 滑りの振動（右、0〜1）。 */
    private static double buzz;
    /** タイヤの滑り（続いたティック数を数えるので、振動用に 1 つ持つ）。 */
    private static final TireSlip SLIP = new TireSlip();

    private Rumble() {
    }

    public static void setOutput(Output out) {
        output = out;
    }

    /** この版で振動させられるか。 */
    public static boolean available() {
        return output != null;
    }

    /** 振動させられるか、だめならなぜか。 */
    public static State state() {
        if (!ControllerInput.isEnabled() || !ControllerInput.rumbleEnabled()) {
            return new State(Status.DISABLED, null);
        }
        if (ControllerInput.isDirectSteer()) {
            return new State(Status.DIRECT_STEER, null);
        }
        ControllerInput.Pad pad = ControllerInput.padOf(
                ControllerInput.binding(ControllerInput.Setup.PAD, ControllerAction.STEER));
        return pad == null ? new State(Status.NO_DEVICE, null) : new State(Status.READY, pad);
    }

    /** 運転している車がぶつかった。運転している側で、ぶつかるたびに呼ぶ。 */
    public static void impact(double speed) {
        if (speed < IMPACT_MIN || !ControllerInput.rumbleEnabled(Kind.IMPACT)) {
            return;
        }
        double level = 0.3 + 0.7 * Math.min(1.0, (speed - IMPACT_MIN) / (IMPACT_FULL - IMPACT_MIN));
        kick = Math.max(kick, level);
    }

    /** 毎ティック（車の物理が進んだあと）。運転している車。運転していなければ null。 */
    public static void tick(CarCore car) {
        if (car == null) {
            driving = false;
            curbSpeed = 0.0;
            buzz = 0.0;
            bump = 0.0;
            SLIP.reset();
            return;
        }
        driving = true;
        CarState state = car.state();
        boolean onCurb = false;
        for (Wheel wheel : Wheel.VALUES) {
            onCurb |= state.wheelLoad[wheel.ordinal()] > 0.0 && car.isOnCurb(wheel);
        }
        double speed = Math.hypot(state.forwardSpeed, state.lateralSpeed);
        curbSpeed = onCurb && speed > CURB_MIN_SPEED && ControllerInput.rumbleEnabled(Kind.CURB) ? speed : 0.0;

        // タイヤの滑り: 空転・ロック・前輪と後輪の横滑り。滑っている間ずっと
        SLIP.update(car);
        buzz = ControllerInput.rumbleEnabled(Kind.SLIP) ? SLIP.level(SLIDE_MAX) : 0.0;

        // 段差: 閾値より大きく跳んだ輪があれば一打ち
        if (ControllerInput.rumbleEnabled(Kind.ROAD)) {
            bump = Math.max(bump, RoadBump.of(car, ControllerInput.roadThresholdMeters()).level());
        }
    }



    /**
     * 毎フレーム。振動を出す。
     *
     * @param active 画面を開いておらず、ウィンドウが手前にあり、一時停止していないか
     */
    public static void frame(boolean active) {
        if (output == null) {
            return;
        }
        long now = System.nanoTime();
        double dt = lastNanos == 0L ? 0.0 : Math.min(0.1, (now - lastNanos) / 1.0e9);
        lastNanos = now;
        kick *= Math.exp(-dt / KICK_DECAY_SECONDS);
        if (kick < 0.01) {
            kick = 0.0;
        }

        ControllerInput.Pad pad = active && driving ? rumblePad() : null;
        if (pad == null) {
            halt();
            return;
        }
        double impactStrength = ControllerInput.rumbleStrength(Kind.IMPACT);
        double curbStrength = ControllerInput.rumbleStrength(Kind.CURB);
        double level = clamp01(kick) * impactStrength;
        double low = level;
        double high = Math.max(level * 0.5, buzz * ControllerInput.rumbleStrength(Kind.SLIP));
        double road = bump * ControllerInput.rumbleStrength(Kind.ROAD);
        low = Math.max(low, road);
        high = Math.max(high, road * BUMP_HIGH_SHARE);
        // 段差は出したあとに抜く。先に抜くと 1 フレーム目が fps しだいで削られる（FFB のロードエフェクトと同じ。30fps で 6 割）
        bump *= Math.exp(-dt / BUMP_DECAY_SECONDS);
        if (bump < 0.01) {
            bump = 0.0;
        }
        if (curbSpeed > 0.0) {
            // 1 ブロック（1m）ごとに 1 回の脈。頭で左を短く強く回し、残りは止めて間を空ける
            double hz = Math.max(CURB_HZ_MIN, Math.min(CURB_HZ_MAX, curbSpeed));
            curbPhase = (curbPhase + dt * hz) % 1.0;
            double since = curbPhase / hz;
            double pulse = Math.min(CURB_PULSE_SECONDS, CURB_PULSE_SHARE / hz);
            // フレームが粗い（30fps で 33ms）と頭の一打ちが 1 フレームにも当たらず飛ぶので、最低 1 フレームぶんは取る
            double click = Math.max(CURB_CLICK_SECONDS, dt * 1.01);
            double grow = 0.7 + 0.3 * Math.min(1.0, curbSpeed / 20.0);
            if (since < pulse) {
                // 当たった瞬間がいちばん強く、回している間に少し抜ける
                low = Math.max(low, CURB_LOW * grow * curbStrength * (1.0 - 0.35 * since / pulse));
            }
            if (since < click) {
                high = Math.max(high, CURB_HIGH * grow * curbStrength);
            }
        } else {
            // 次に縁石へ乗った瞬間に 1 回目を鳴らす
            curbPhase = 0.0;
        }
        running = true;
        try {
            output.rumble(pad, clamp01(low), clamp01(high));
        } catch (RuntimeException | LinkageError e) {
            // 振動できなくても運転は続ける
        }
    }

    /** 振動させる相手。パッドで運転していて（ハンコンの直結でない）、設定で有効なとき、ハンドルの機器。 */
    private static ControllerInput.Pad rumblePad() {
        return state().pad();
    }

    private static void halt() {
        kick = 0.0;
        bump = 0.0;
        if (running) {
            running = false;
            try {
                output.stopRumble();
            } catch (RuntimeException | LinkageError e) {
                // 止められなくても、短い時間で切れる振動として出しているので止まる
            }
        }
    }

    private static double clamp01(double value) {
        return Double.isFinite(value) ? Math.max(0.0, Math.min(1.0, value)) : 0.0;
    }
}
