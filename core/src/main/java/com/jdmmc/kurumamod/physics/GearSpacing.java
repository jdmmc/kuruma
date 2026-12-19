package com.jdmmc.kurumamod.physics;

/**
 * あいだの段の割り付け。<b>1 速と最高段のあいだの、どこに各段を置くか</b>（比の対数で 0 が 1 速、1 が最高段）。
 *
 * <p>段は 1 速と最高段のあいだを等比で割り付けるのが既定で、そのときここは全部 0（{@link #NONE}）。
 * 実車の比を写したいカーパックだけが、車種の {@code gear_ratios} で指定する。比そのものではなく位置で持つのは、
 * <b>調整画面の 1 速と最高段のスライダーを生かすため</b>——比のまま持つと、スライダーを動かしたときに
 * あいだの段が取り残されて順番が入れ替わる。位置なら、動かしたぶんだけ形を保って伸び縮みする。</p>
 *
 * <p>持てるのは 2 速から 7 速まで（段数の上限は 8）。<b>いまの段数とちょうど合っているときだけ使う</b>
 * （{@link #matches}）。段数を変えた車は等比へ戻る。</p>
 */
public record GearSpacing(double p2, double p3, double p4, double p5, double p6, double p7) {

    public static final GearSpacing NONE = new GearSpacing(0.0, 0.0, 0.0, 0.0, 0.0, 0.0);

    /** 位置を持てる最初の段と最後の段。 */
    public static final int FIRST_GEAR = 2;
    public static final int LAST_GEAR = 7;

    /** その段の位置。持てない段は 0。 */
    public double at(int gear) {
        return switch (gear) {
            case 2 -> p2;
            case 3 -> p3;
            case 4 -> p4;
            case 5 -> p5;
            case 6 -> p6;
            case 7 -> p7;
            default -> 0.0;
        };
    }

    public GearSpacing with(int gear, double position) {
        double[] p = {p2, p3, p4, p5, p6, p7};
        if (gear >= FIRST_GEAR && gear <= LAST_GEAR) {
            p[gear - FIRST_GEAR] = position;
        }
        return new GearSpacing(p[0], p[1], p[2], p[3], p[4], p[5]);
    }

    /**
     * この割り付けが、その段数の変速機のものか。
     *
     * <p>あいだの段（2 速から 最高段の 1 つ手前まで）がすべて 0 と 1 のあいだで順に増えていて、
     * それより上の段が 0 のままであること。段数を変えたあとの食い違いと、壊れた値をここで弾く。</p>
     */
    public boolean matches(int gears) {
        if (gears < 3) {
            return false;
        }
        double previous = 0.0;
        for (int gear = FIRST_GEAR; gear <= LAST_GEAR; gear++) {
            double position = at(gear);
            if (gear < gears) {
                if (!(position > previous) || !(position < 1.0)) {
                    return false;
                }
                previous = position;
            } else if (position != 0.0) {
                return false;
            }
        }
        return true;
    }

    /**
     * 段ごとの比（1 速から最高段まで）から割り付けを作る。
     *
     * @param ratios 3 段から 8 段。正の値で、順に小さくなっていること
     * @throws IllegalArgumentException 段数か並びが合わないとき
     */
    public static GearSpacing of(double[] ratios) {
        int gears = ratios.length;
        if (gears < 3 || gears > LAST_GEAR + 1) {
            throw new IllegalArgumentException("段数は 3 から " + (LAST_GEAR + 1) + " まで: " + gears);
        }
        for (int i = 0; i < gears; i++) {
            if (!(ratios[i] > 0.0) || !Double.isFinite(ratios[i]) || (i > 0 && !(ratios[i] < ratios[i - 1]))) {
                throw new IllegalArgumentException("比は正の値で、1 速から順に小さくなること");
            }
        }
        double span = Math.log(ratios[gears - 1] / ratios[0]);
        GearSpacing spacing = NONE;
        for (int gear = FIRST_GEAR; gear < gears; gear++) {
            spacing = spacing.with(gear, Math.log(ratios[gear - 1] / ratios[0]) / span);
        }
        return spacing;
    }
}
