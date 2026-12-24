package com.jdmmc.kurumamod.physics;

/**
 * 運転操作の入力。
 *
 * <p>Minecraft のクラスに依存させないため、キーバインドではなく値として持つ。</p>
 *
 * <h2>キーボードとコントローラ</h2>
 *
 * <p>キーボードは 0/100 しかないので、真偽値で受けて<b>変化率に上限を掛けて</b>アナログに
 * 近づける（{@code pedalPressSeconds} / {@code steerRateSeconds}）。コントローラは
 * 最初からアナログなので、<b>その必要が無いどころか、掛けると操作が遅れる</b>。
 * {@code analog} でどちらかを区別し、物理側で扱いを変える。</p>
 *
 * <p>真偽値の側も残してあるのは、段の選択やブレーキとバックの判定が「踏んでいるか」で
 * 分岐しているため。アナログのときは軸の値から導く。</p>
 *
 * <p>変速の 2 つだけは押しっぱなしではなく<b>押した瞬間の 1 回</b>を表す。物理は 1 ティックを
 * 4 分割して解くので、2 刻み目以降には {@link #withoutShift()} を渡すこと（でないと 1 回の操作で
 * 4 段ぶん要求したことになる）。</p>
 *
 * @param throttle     アクセルを踏んでいるか
 * @param brake        ブレーキを踏んでいるか（後退の判定にも使う）
 * @param left         左ステア
 * @param right        右ステア
 * @param shiftUp      シフトアップ。押した瞬間だけ true
 * @param shiftDown    シフトダウン。押した瞬間だけ true
 * @param handbrake    サイドブレーキ
 * @param throttleAxis アクセルの踏み込み量 0..1。{@code analog} のときだけ意味を持つ
 * @param brakeAxis    ブレーキの踏み込み量 0..1。同上
 * @param steerAxis    ステアの位置 -1..1。正で右。同上
 * @param handbrakeAxis サイドブレーキの引き量 0..1。同上。ハンコンのサイドレバーのように無段階に引ける入力
 * @param analog       コントローラなど、位置をそのまま渡せる入力か
 * @param gearSelect   H シフターで選んでいる段（バック -1・ニュートラル 0・1 速〜）。H シフターを使っていなければ
 *                     {@link #NO_GEAR_SELECT}。押した瞬間ではなく<b>今入っている位置</b>なので、刻みごとに渡してよい
 * @param directSteer  ハンコンの直結。{@code steerAxis} をそのままハンドルの角度にし（± 最大切れ角）、
 *                     舵の変化率・切れ角の上限・自動カウンター・舵戻しを掛けない。{@code analog} のときだけ意味を持つ
 * @param clutchAxis   クラッチペダルの踏み込み量 0..1（1 で切れきる）。ペダルを割り当てていなければ {@link #NO_CLUTCH}
 *                     で、クラッチは今までどおり自動で切れる（サイドブレーキ・止まりかけのブレーキ）。
 *                     マニュアルの車だけに効く。押した瞬間ではなく<b>今の位置</b>なので、刻みごとに渡してよい
 * @param handbrakeClutch サイドブレーキを引いたらクラッチも自動で切るか（既定は切る）。運転者の好み
 *                     （H メニュー）。切らないと、後輪を駆動する車ではサイドがエンジンと引っ張り合う
 */
public record CarInput(boolean throttle, boolean brake, boolean left, boolean right,
                       boolean shiftUp, boolean shiftDown, boolean handbrake,
                       double throttleAxis, double brakeAxis, double steerAxis, double handbrakeAxis,
                       boolean analog, int gearSelect, boolean directSteer, double clutchAxis,
                       boolean handbrakeClutch) {

    /** 軸がこの値を超えたら「踏んでいる」と見なす。 */
    public static final double AXIS_THRESHOLD = 0.05;

    /** H シフターを使っていない（段はシフトアップ・ダウンで動かす）。 */
    public static final int NO_GEAR_SELECT = Integer.MIN_VALUE;

    /** クラッチペダルを使っていない（クラッチは自動）。 */
    public static final double NO_CLUTCH = -1.0;

    /** H シフター無し・直結無し。 */
    public CarInput(boolean throttle, boolean brake, boolean left, boolean right,
                    boolean shiftUp, boolean shiftDown, boolean handbrake,
                    double throttleAxis, double brakeAxis, double steerAxis, double handbrakeAxis,
                    boolean analog) {
        this(throttle, brake, left, right, shiftUp, shiftDown, handbrake,
                throttleAxis, brakeAxis, steerAxis, handbrakeAxis, analog, NO_GEAR_SELECT, false, NO_CLUTCH, true);
    }

    /** H シフターで段を選んでいるか。 */
    public boolean hasGearSelect() {
        return gearSelect != NO_GEAR_SELECT;
    }

    /** H シフターの段を載せたもの。 */
    public CarInput withGearSelect(int gear) {
        if (gear == gearSelect) {
            return this;
        }
        return new CarInput(throttle, brake, left, right, shiftUp, shiftDown, handbrake,
                throttleAxis, brakeAxis, steerAxis, handbrakeAxis, analog, gear, directSteer, clutchAxis, handbrakeClutch);
    }

    /** クラッチペダルを使っているか。使っていなければクラッチは自動。 */
    public boolean hasClutch() {
        return clutchAxis >= 0.0;
    }

    /** クラッチペダルの踏み込み量を載せたもの。{@link #NO_CLUTCH} で自動へ戻す。 */
    public CarInput withClutch(double pedal) {
        double value = pedal < 0.0 ? NO_CLUTCH : clamp01(pedal);
        if (value == clutchAxis) {
            return this;
        }
        return new CarInput(throttle, brake, left, right, shiftUp, shiftDown, handbrake,
                throttleAxis, brakeAxis, steerAxis, handbrakeAxis, analog, gearSelect, directSteer, value, handbrakeClutch);
    }

    /** サイドブレーキでクラッチを自動で切るかを載せたもの。 */
    public CarInput withHandbrakeClutch(boolean cut) {
        if (cut == handbrakeClutch) {
            return this;
        }
        return new CarInput(throttle, brake, left, right, shiftUp, shiftDown, handbrake,
                throttleAxis, brakeAxis, steerAxis, handbrakeAxis, analog, gearSelect, directSteer, clutchAxis, cut);
    }

    /** ハンコンの直結にしたもの。 */
    public CarInput withDirectSteer(boolean direct) {
        if (direct == directSteer) {
            return this;
        }
        return new CarInput(throttle, brake, left, right, shiftUp, shiftDown, handbrake,
                throttleAxis, brakeAxis, steerAxis, handbrakeAxis, analog, gearSelect, direct, clutchAxis, handbrakeClutch);
    }

    /** キーボード相当。変速もサイドブレーキも使わない。実験用のコードがそのまま通るように残してある。 */
    public CarInput(boolean throttle, boolean brake, boolean left, boolean right) {
        this(throttle, brake, left, right, false, false, false);
    }

    /** キーボード相当。 */
    public CarInput(boolean throttle, boolean brake, boolean left, boolean right,
                    boolean shiftUp, boolean shiftDown, boolean handbrake) {
        this(throttle, brake, left, right, shiftUp, shiftDown, handbrake,
                throttle ? 1.0 : 0.0, brake ? 1.0 : 0.0,
                (right ? 1.0 : 0.0) - (left ? 1.0 : 0.0), handbrake ? 1.0 : 0.0, false);
    }

    /**
     * コントローラ相当。軸の値から真偽値を導く。
     *
     * @param throttleAxis 0..1
     * @param brakeAxis    0..1
     * @param steerAxis    -1..1。正で右
     */
    public static CarInput analog(double throttleAxis, double brakeAxis, double steerAxis,
                                  boolean shiftUp, boolean shiftDown, boolean handbrake) {
        return analog(throttleAxis, brakeAxis, steerAxis, shiftUp, shiftDown, handbrake ? 1.0 : 0.0);
    }

    /**
     * コントローラ相当で、サイドブレーキも軸で渡す。
     *
     * @param handbrakeAxis 0..1。ボタンに割り当てていれば 0 か 1
     */
    public static CarInput analog(double throttleAxis, double brakeAxis, double steerAxis,
                                  boolean shiftUp, boolean shiftDown, double handbrakeAxis) {
        double th = clamp01(throttleAxis);
        double br = clamp01(brakeAxis);
        double st = Math.max(-1.0, Math.min(1.0, steerAxis));
        double hb = clamp01(handbrakeAxis);
        return new CarInput(th > AXIS_THRESHOLD, br > AXIS_THRESHOLD,
                st < -AXIS_THRESHOLD, st > AXIS_THRESHOLD,
                shiftUp, shiftDown, hb > AXIS_THRESHOLD, th, br, st, hb, true);
    }

    private static double clamp01(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }

    /**
     * 変速の要求だけを落とした入力。1 ティックを分割して解くとき、2 刻み目以降に渡す。
     *
     * <p>変速の要求は押した瞬間の 1 回なので、刻みごとに同じ入力を渡すと 4 回押したことになる。
     * ふだんは変速時間（{@code shiftTimer}）が 2 回目以降を弾くが、変速時間を 0 にすると
     * 弾かれず、1 回押しただけで 4 段動く。</p>
     */
    public CarInput withoutShift() {
        if (!shiftUp && !shiftDown) {
            return this;
        }
        return new CarInput(throttle, brake, left, right, false, false, handbrake,
                throttleAxis, brakeAxis, steerAxis, handbrakeAxis, analog, gearSelect, directSteer, clutchAxis, handbrakeClutch);
    }

    /** 無操作。誰も乗っていない車や、運転していない側で使う。 */
    public static final CarInput NONE = new CarInput(false, false, false, false);
}
