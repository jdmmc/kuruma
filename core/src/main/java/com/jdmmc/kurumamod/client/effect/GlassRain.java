package com.jdmmc.kurumamod.client.effect;

/**
 * ガラスに付く雨粒の状態（車 1 台ぶん）。<b>検証用の実装</b>（ブランチ experiment/glass-rain-drops）。
 *
 * <p>粒そのものはシェーダー（{@code glass_rain.fsh}）が面の上の座標から手続き的に作る。ここが持つのは
 * 「どれだけ濡れているか」と「粒がどれだけ流れたか」だけで、Minecraft には触らない。</p>
 *
 * <p><b>流れた量は速度を時間で積んだもの（距離）で渡す。</b>シェーダーの中で {@code 時刻 × 速さ} にすると、
 * 速さが変わった瞬間に粒の位置が飛ぶ。</p>
 *
 * <p>粒は 3 種類:</p>
 * <ul>
 *   <li>止まっている粒 … 濡れているほど増え、速度が上がると減る（吹き飛ぶ）</li>
 *   <li>重力で垂れる粒 … 低速のときだけ流れる。速度が上がると風と釣り合って止まる</li>
 *   <li>風で流れる粒 … 剥がれにくさの違う 3 層（{@link #WIND_LAYERS}）。速度が {@link #STICK} を超えた層から
 *       流れ始め、速いほど尾を引く</li>
 * </ul>
 */
public final class GlassRain {

    /** 風で流れる粒の層の数。 */
    public static final int WIND_LAYERS = 3;

    /** 層ごとの、粒が風で流れ始める車速 [m/s]（約 29・58・94 km/h）。 */
    private static final double[] STICK = {8.0, 16.0, 26.0};

    /** 車速のうち、ガラスの上の粒の速さになる割合。100 km/h でいちばん剥がれやすい層が約 0.7 m/s。 */
    private static final double WIND_GAIN = 0.035;

    /** 尾がいちばん長くなる粒の速さ [m/s]。 */
    private static final double FULL_STRETCH_SPEED = 0.8;

    /** 重力で垂れる粒の速さ [m/s]。 */
    private static final double GRAVITY_SPEED = 0.10;

    /** 重力で垂れる粒が止まり始める・止まりきる車速 [m/s]。 */
    private static final double GRAVITY_STALL_FROM = 5.0;
    private static final double GRAVITY_STALL_TO = 12.0;

    /** 止まっている粒が減り始める・いちばん減る車速 [m/s]（36〜144 km/h）。 */
    private static final double BLOW_FROM = 10.0;
    private static final double BLOW_TO = 40.0;

    /** いちばん減ったときに残る、止まっている粒の割合。 */
    private static final double BLOW_REMAIN = 0.2;

    /** 雨の中で濡れきるまでの時間 [s] と、止まったまま乾ききるまでの時間 [s]。 */
    private static final double WET_SECONDS = 4.0;
    private static final double DRY_SECONDS = 25.0;

    /** 走ると乾くのが早まる。この車速 [m/s] で乾く速さが 2 倍。 */
    private static final double DRY_SPEED = 20.0;

    private double wetness;
    private double time;
    private final double[] windSpeed = new double[WIND_LAYERS];
    private double gravityFade = 1.0;
    private double staticDensity;

    // --- 粒を流す向き（車体の座標。+X 右・+Y 上・+Z 後ろ）
    /** 空気の流れの向き（単位ベクトルの X・Z）。まっすぐ走っていれば (0, 1)＝後ろ向き。 */
    private double airX;
    private double airZ = 1.0;
    /** 粒に掛かる見かけの力 [G]。旋回で外へ（X）、加速で後ろ・制動で前へ（Z）。 */
    private double pushX;
    private double pushZ;
    private double yawRate;
    private double lastYaw = Double.NaN;
    private double lastForward = Double.NaN;
    private double acceleration;
    /** 流れた量 [m]。0 が重力で垂れる粒、1〜3 が風の粒。<b>向きが変わるので、距離ではなく 3 次元の変位で積む。</b> */
    private final double[][] travel = new double[1 + WIND_LAYERS][3];

    private static final double AIR_TURN_SECONDS = 0.2;
    private static final double PUSH_SECONDS = 0.3;
    private static final double MAX_PUSH = 1.2;
    /** 風の粒が見かけの力に流される割合（風の向きに足す）。 */
    private static final double WIND_PUSH = 0.5;

    /**
     * 時間を進める。
     *
     * @param seconds      進める時間 [s]
     * @param raining      いまガラスに雨が当たっているか
     * @param forwardSpeed 前後方向の車速 [m/s]。バックで負
     * @param slipDegrees  車体スリップ角 [度]。正なら右へ滑っている
     * @param yawDegrees   車の向き [度]。増えるほうが右回り（Minecraft のヨー）
     */
    public void advance(double seconds, boolean raining, double forwardSpeed, double slipDegrees, double yawDegrees) {
        // 横へ滑っていれば、空気は斜めから当たる。車体から見た空気の流れは、車の速度の逆向き
        double slip = Math.toRadians(Math.max(-80.0, Math.min(80.0, slipDegrees)));
        double lateral = forwardSpeed * Math.tan(slip);
        double speed = Math.hypot(forwardSpeed, lateral);
        if (seconds > 0.0) {
            if (speed > 2.0) {
                double k = 1.0 - Math.exp(-seconds / AIR_TURN_SECONDS);
                airX += (-lateral / speed - airX) * k;
                airZ += (forwardSpeed / speed - airZ) * k;
                double length = Math.hypot(airX, airZ);
                if (length > 1.0e-3) {
                    airX /= length;
                    airZ /= length;
                }
            }
            // 旋回の横 G と加減速の G。同期された値は 20Hz の階段なので、なまして使う
            double k = 1.0 - Math.exp(-seconds / PUSH_SECONDS);
            if (!Double.isNaN(lastYaw)) {
                double turned = yawDegrees - lastYaw;
                turned -= 360.0 * Math.rint(turned / 360.0);
                double rate = Math.max(-3.5, Math.min(3.5, Math.toRadians(turned) / seconds));
                yawRate += (rate - yawRate) * k;
                double gained = Math.max(-15.0, Math.min(15.0, (forwardSpeed - lastForward) / seconds));
                acceleration += (gained - acceleration) * k;
            }
            lastYaw = yawDegrees;
            lastForward = forwardSpeed;
            // 右へ曲がると（ヨーが増える）車は右へ加速するので、粒は左（-X）へ。加速すると後ろ（+Z）へ
            pushX = clamp(-forwardSpeed * yawRate / 9.81, MAX_PUSH);
            pushZ = clamp(acceleration / 9.81, MAX_PUSH);
        }
        if (raining) {
            wetness = Math.min(1.0, wetness + seconds / WET_SECONDS);
        } else {
            wetness = Math.max(0.0, wetness - seconds / DRY_SECONDS * (1.0 + speed / DRY_SPEED));
        }
        if (wetness <= 0.0) {
            // 乾いたら流れた量を捨てる（溜め続けると float の桁が足りなくなる）
            time = 0.0;
            for (double[] each : travel) {
                java.util.Arrays.fill(each, 0.0);
            }
        }
        time += seconds;
        gravityFade = 1.0 - smoothstep(GRAVITY_STALL_FROM, GRAVITY_STALL_TO, speed);
        double fall = GRAVITY_SPEED * gravityFade * seconds;
        travel[0][0] += pushX * fall;
        travel[0][1] -= fall;
        travel[0][2] += pushZ * fall;
        for (int i = 0; i < WIND_LAYERS; i++) {
            windSpeed[i] = Math.max(0.0, speed - STICK[i]) * WIND_GAIN;
            double moved = windSpeed[i] * seconds;
            travel[1 + i][0] += (airX + WIND_PUSH * pushX) * moved;
            travel[1 + i][2] += (airZ + WIND_PUSH * pushZ) * moved;
        }
        staticDensity = wetness * (1.0 - (1.0 - BLOW_REMAIN) * smoothstep(BLOW_FROM, BLOW_TO, speed));
    }

    private static double clamp(double value, double limit) {
        return Math.max(-limit, Math.min(limit, value));
    }

    /** 粒が流れた量 [m]（車体の座標の X・Y・Z）。0 が重力で垂れる粒、1〜{@link #WIND_LAYERS} が風の粒。 */
    public double travel(int layer, int axis) {
        return travel[layer][axis];
    }

    /** いま粒が流れている向き（車体の座標）。layer 0 が重力で垂れる粒、1 が風の粒。 */
    public double flow(int layer, int axis) {
        if (layer == 0) {
            return axis == 0 ? pushX : axis == 1 ? -1.0 : pushZ;
        }
        return axis == 0 ? airX + WIND_PUSH * pushX : axis == 1 ? 0.0 : airZ + WIND_PUSH * pushZ;
    }

    /** 濡れ具合 0..1。0 なら描かなくてよい。 */
    public double wetness() {
        return wetness;
    }

    /** 濡れ始めてからの時間 [s]。止まっている粒の入れ替わりに使う。 */
    public double time() {
        return time;
    }

    /** 止まっている粒の濃さ 0..1。 */
    public double staticDensity() {
        return staticDensity;
    }

    /** 重力で垂れる粒の濃さ 0..1（速度が上がると風の粒に入れ替わる）。 */
    public double gravityFade() {
        return gravityFade;
    }

    /** 風で流れる粒の尾の伸び 0..1。0 なら止まっていて丸い。 */
    public double windStretch(int layer) {
        return Math.min(1.0, windSpeed[layer] / FULL_STRETCH_SPEED);
    }

    /**
     * 面の上の座標軸を、法線から作る（車体の座標。+Y が上、+Z が後ろ）。
     *
     * <p>V は面に沿って上る向き、U はそれと直交する横向き。<b>頂点の法線から作る</b>ので、なめらかに
     * つながった曲面では隣の面と座標がつながる（面ごとの法線だと継ぎ目で粒が切れる）。</p>
     *
     * @param out {Ux, Uy, Uz, Vx, Vy, Vz, 水平な面として軸を作ったか（1 か 0）, 未使用, 傾き（0 = 水平、1 = 垂直）, 雨の当たり具合 0..1}
     */
    public static void plane(float nx, float ny, float nz, float[] out) {
        // 上向き (0,1,0) を面へ落としたものが V。屋根のように水平な面では前向き (0,0,-1) を使う
        float vx = -nx * ny;
        float vy = 1.0F - ny * ny;
        float vz = -nz * ny;
        float slope = (float) Math.sqrt(Math.max(0.0F, vy));
        if (slope < 0.05F) {
            vx = nx * nz;
            vy = ny * nz;
            vz = -1.0F + nz * nz;
        }
        float length = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (length < 1.0e-4F) {
            vx = 1.0F;
            vy = 0.0F;
            vz = 0.0F;
            length = 1.0F;
        }
        vx /= length;
        vy /= length;
        vz /= length;
        // U = V × N
        float ux = vy * nz - vz * ny;
        float uy = vz * nx - vx * nz;
        float uz = vx * ny - vy * nx;
        out[0] = ux;
        out[1] = uy;
        out[2] = uz;
        out[3] = vx;
        out[4] = vy;
        out[5] = vz;
        // 水平な面として軸を作ったか（シェーダーが同じ軸を作り直すのに使う）
        out[6] = slope < 0.05F ? 1.0F : 0.0F;
        out[7] = 0.0F;
        out[8] = slope;
        // 下を向いた面には雨が当たらない
        out[9] = (float) smoothstep(-0.3, 0.1, ny);
    }

    private static double smoothstep(double from, double to, double value) {
        double t = Math.max(0.0, Math.min(1.0, (value - from) / (to - from)));
        return t * t * (3.0 - 2.0 * t);
    }
}
