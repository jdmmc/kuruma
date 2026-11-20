package com.jdmmc.kurumamod.client.input;

import com.jdmmc.kurumamod.car.CarCore;
import com.jdmmc.kurumamod.physics.CarSpec;
import com.jdmmc.kurumamod.physics.CarState;
import com.jdmmc.kurumamod.physics.Wheel;

/**
 * タイヤの滑りの強さ（0〜1）を毎ティック読む。パッドの振動（{@link Rumble}）とフォースフィードバックのスリップエフェクト
 * （{@link ForceFeedback}）が 1 つずつ持つ（続いたティック数を数えるので、状態は使う側ごと）。
 *
 * <ul>
 *   <li>空転・ロック（{@link #spin}）… 接地している輪の縦の滑り率が {@link #SPIN_START} を越えたぶん</li>
 *   <li>横滑り（{@link #frontSlide}・{@link #rearSlide}）… 前輪・後輪のスリップ角が横力のピークを越えたぶん（3 m/s 以上）</li>
 * </ul>
 *
 * <p><b>階段・半ブロックの坂で鳴り続けないように</b>（段を越えるたびに輪が浮いて一瞬空転する）、荷重が停車時の
 * {@link #MIN_LOAD} より軽い輪は見ず、{@link #HOLD_TICKS} ティック続いた滑りだけ数える。</p>
 *
 * <p><b>路面で弱める</b>（2026-11-20、ユーザーの判断）。舗装では今のまま、土・砂・雪・氷では滑りの手応えが小さい
 * （{@link com.jdmmc.kurumamod.surface.RoadSurface#slipFeel}）。輪ごとに、その輪の路面の倍率を掛けてから一番強いものを取る。</p>
 *
 * <p><b>「慣れ」は持たない</b>（2026-11-19、ユーザーの判断）。以前のパッドの振動は、続く滑りに慣れて滑り始めだけ震わせて
 * いたが、AC と同じく<b>滑っている間ずっと</b>出すことにした。ドリフト中にうるさい人は J で切る（パッドは種類ごとの切り替え、
 * ハンコンはスリップエフェクトを 0%）。</p>
 */
final class TireSlip {

    /** ホイールスピン・ロックが始まる滑り率と、最大になるまでの幅。 */
    static final double SPIN_START = 0.12;
    static final double SPIN_RANGE = 0.3;
    /** 横滑りが最大になるまでの幅（ピーク角に対する比で、ピークを越えたぶん）。 */
    static final double SLIDE_RANGE = 1.5;
    /** 横滑りを見る下限の速さ [m/s]。 */
    static final double SLIDE_MIN_SPEED = 3.0;
    /** 滑りとして数えるまでに続かなければならないティック数。段で輪が浮いた一瞬の空転を外す。 */
    static final int HOLD_TICKS = 3;
    /** これより荷重の軽い輪（停車時に対する割合）の滑りは見ない。浮きかけ・跳ねている輪は空転して当たり前。 */
    static final double MIN_LOAD = 0.5;

    private double spin;
    private double frontSlide;
    private double rearSlide;
    private int spinTicks;
    private int frontTicks;
    private int rearTicks;

    /** 運転していない。数えていたものを捨てる。 */
    void reset() {
        spin = 0.0;
        frontSlide = 0.0;
        rearSlide = 0.0;
        spinTicks = 0;
        frontTicks = 0;
        rearTicks = 0;
    }

    /** 毎ティック（車の物理が進んだあと）。 */
    void update(CarCore car) {
        CarState state = car.state();
        CarSpec spec = car.spec();
        double speed = Math.hypot(state.forwardSpeed, state.lateralSpeed);
        double peak = spec.tireFriction() / Math.max(spec.effectiveCorneringStiffness(), 1e-6);
        double s = 0.0;
        double front = 0.0;
        double rear = 0.0;
        for (Wheel wheel : Wheel.VALUES) {
            int i = wheel.ordinal();
            if (state.wheelLoad[i] < MIN_LOAD * spec.staticWheelLoad(wheel)) {
                continue;
            }
            // 倍率は 0〜1 に収めてから掛ける（先に掛けると、深く滑っているときに上限に張り付いて弱まらない）
            double feel = car.getRenderSurface(wheel).slipFeel();
            s = Math.max(s, clamp01((Math.abs(state.wheelSlipRatio[i]) - SPIN_START) / SPIN_RANGE) * feel);
            if (speed > SLIDE_MIN_SPEED) {
                double slide = clamp01((Math.abs(state.wheelSlipAngle[i]) / peak - 1.0) / SLIDE_RANGE) * feel;
                if (wheel.isFront()) {
                    front = Math.max(front, slide);
                } else {
                    rear = Math.max(rear, slide);
                }
            }
        }
        spinTicks = s > 0.0 ? spinTicks + 1 : 0;
        frontTicks = front > 0.0 ? frontTicks + 1 : 0;
        rearTicks = rear > 0.0 ? rearTicks + 1 : 0;
        spin = spinTicks >= HOLD_TICKS ? clamp01(s) : 0.0;
        frontSlide = frontTicks >= HOLD_TICKS ? clamp01(front) : 0.0;
        rearSlide = rearTicks >= HOLD_TICKS ? clamp01(rear) : 0.0;
    }

    /** 空転・ロック（0〜1）。 */
    double spin() {
        return spin;
    }

    /** 前輪の横滑り（0〜1。アンダー）。 */
    double frontSlide() {
        return frontSlide;
    }

    /** 後輪の横滑り（0〜1。オーバー・ドリフト）。 */
    double rearSlide() {
        return rearSlide;
    }

    /**
     * 滑りの強さをまとめて 1 つに（0〜1）。空転・ロック・前輪の横滑りは満額、後輪の横滑りは {@code rearShare} 倍。
     * パッドの振動とスリップエフェクトで同じ決まりにする。
     */
    double level(double rearShare) {
        return Math.max(Math.max(spin, frontSlide), rearSlide * rearShare);
    }

    private static double clamp01(double value) {
        return Double.isFinite(value) ? Math.max(0.0, Math.min(1.0, value)) : 0.0;
    }
}
