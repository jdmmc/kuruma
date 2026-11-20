package com.jdmmc.kurumamod.client.input;

import com.jdmmc.kurumamod.car.CarCore;
import com.jdmmc.kurumamod.physics.CarPhysics;
import com.jdmmc.kurumamod.physics.CarState;
import com.jdmmc.kurumamod.physics.Wheel;

/**
 * ロードエフェクト（路面の段差を越えた一打ち）の拾い方。FFB（{@link ForceFeedback}）とパッドの振動（{@link Rumble}）が
 * 同じものを使う。
 *
 * <p><b>見るのは各輪の真下の地面が 1 ティックで上がった量</b>（{@link CarCore#roadBump}。上りだけ。下りの段は着地として拾う）。物理へ渡す地面は先読みの斜面で
 * ならしてあるので、サスの動きや荷重から拾うと低い段ほどぼやける。こちらはならす前の高さなので、1/16 ブロックの段も
 * 0.0625m として出る。</p>
 *
 * <p><b>着地も同じ一打ちにする</b>（2026-11-20、ユーザーの判断。「地面からの衝撃」なので衝突ではなくこちら）。浮いていた輪が
 * 接地した瞬間の落ちる速さ（{@link CarCore#landingSpeed}）を、その速さになるまで落ちた高さ（v²/2g）に直して段差と同じに扱う。
 * <b>強さの計算は段差と共通、閾値は別</b>（2026-11-20、ユーザーの判断）——着地の閾値 3/16 なら 1.9 m/s より遅い着地
 * （段を降りただけ）では震えない。
 * 着地は横の速さで弱めない（真上から落ちても感じる）。底を打つほどの着地では、衝突の一打ちも一緒に出る。</p>
 *
 * <p><b>閾値より低い段は無視する。</b>ブロックの路面は段だらけで、1/16 の層のブロックで作った坂や、草と土の道（15/16）の
 * 境目でも跳ぶ。全部拾うと走っている間ずっと震える（2026-11-16 に荷重の変化で試して外したのはこれ）。閾値は J の画面で
 * 1/16 ブロック単位で、上り（{@link ControllerInput#stepThreshold}）と着地（{@link ControllerInput#landingThreshold}）を別々に
 * 決める（将来は固定するかもしれない）。</p>
 */
public final class RoadBump {

    /** ロードエフェクトが始まる速さ [m/s]。縁石と同じ。 */
    static final double MIN_SPEED = 1.5;
    /** この高さの段で一打ちがいちばん強くなる [m]。 */
    static final double FULL_HEIGHT = 0.5;
    /** 閾値ちょうどの段の強さ（{@link #FULL_HEIGHT} の段を 1 として）。閾値を越えたのに感じない、とならないように。 */
    static final double MIN_LEVEL = 0.35;
    /** この速さで一打ちが満額になる [m/s]。止まりかけでは半分。 */
    static final double FULL_SPEED = 15.0;
    /** 後輪だけが越えたときの割合。 */
    static final double REAR_SHARE = 0.6;
    /** 閾値と比べるときの遊び [m]。層の高さの丸め（0.0625 が 0.06249… になる）で外れないように。 */
    private static final double EPSILON = 1.0e-3;

    /**
     * 一打ち。
     *
     * @param level 強さ（0〜1）。段を越えていなければ 0
     * @param side  越えた側。前輪の左だけなら -1、右だけなら 1、両方・後輪だけなら 0
     */
    public record Hit(double level, int side) {
        static final Hit NONE = new Hit(0.0, 0);
    }

    private RoadBump() {
    }

    /**
     * このティックの一打ち。閾値は {@link ControllerInput} の設定（上り・着地）。
     */
    public static Hit of(CarCore car) {
        return of(car, ControllerInput.stepThreshold() / 16.0, ControllerInput.landingThreshold() / 16.0);
    }

    /**
     * このティックの一打ち。
     *
     * @param stepThreshold    上りの段の閾値 [m]。これより低い段は無視する
     * @param landingThreshold 着地の閾値 [m]。この高さから落ちたのと同じ速さより遅い着地は無視する
     */
    public static Hit of(CarCore car, double stepThreshold, double landingThreshold) {
        CarState state = car.state();
        double speed = Math.hypot(state.forwardSpeed, state.lateralSpeed);
        // 下りの段では輪が一瞬浮くので、輪ごとの荷重ではなく車が地面にいるかで見る
        if (!state.isGrounded()) {
            return Hit.NONE;
        }
        // 段差は走っているときだけ。着地は止まっていても（真上から落ちても）感じる
        boolean moving = speed >= MIN_SPEED;
        double speedScale = 0.5 + 0.5 * Math.min(1.0, speed / FULL_SPEED);
        double front = 0.0;
        double rear = 0.0;
        double left = 0.0;
        double right = 0.0;
        for (Wheel wheel : Wheel.VALUES) {
            double step = moving ? car.roadBump(wheel) : 0.0;
            double fall = car.landingSpeed(wheel);
            double drop = fall > 0.0 ? fall * fall / (2.0 * CarPhysics.GRAVITY) : 0.0;
            double level = Math.max(levelOf(step, stepThreshold) * speedScale, levelOf(drop, landingThreshold));
            if (level <= 0.0) {
                continue;
            }
            if (wheel.isFront()) {
                front = Math.max(front, level);
                if (wheel.isLeft()) {
                    left = level;
                } else {
                    right = level;
                }
            } else {
                rear = Math.max(rear, level * REAR_SHARE);
            }
        }
        double level = Math.max(front, rear);
        if (level <= 0.0) {
            return Hit.NONE;
        }
        int side = left > 0.0 && right == 0.0 ? -1 : right > 0.0 && left == 0.0 ? 1 : 0;
        return new Hit(Math.min(1.0, level), side);
    }

    /** その高さ [m] の段（か、その高さを落ちたのと同じ着地）の強さ。閾値より低ければ 0。 */
    private static double levelOf(double height, double threshold) {
        if (!(height + EPSILON >= threshold) || height <= EPSILON) {
            return 0.0;
        }
        return MIN_LEVEL + (1.0 - MIN_LEVEL) * Math.min(1.0, height / FULL_HEIGHT);
    }
}
