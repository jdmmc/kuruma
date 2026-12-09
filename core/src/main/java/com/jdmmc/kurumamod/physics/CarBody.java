package com.jdmmc.kurumamod.physics;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 車体。<b>ブロックと交わらない、硬い箱</b>。前後の下の角は斜めに落としてある。
 *
 * <p><b>ブロックとの衝突は車体が受ける。</b>タイヤ（サスペンション）は車体を支えて押すだけで、
 * 段差に当たったり、腹が乗ったり（亀になる）、転がって屋根の角が当たったりするのは車体の仕事。
 * 当たった点に力積を掛けるので、前後・左右・上下の速度とヨー・ピッチ・ロールの回転がまとめて
 * 変わる——当たったところを支点に車が回る。</p>
 *
 * <p><b>前後の下の角を斜めに落とす</b>（オフロード車の進入角）。段差の縁がこの斜面に当たると、
 * 押し返しが後ろ上向きになって鼻先が持ち上がり、低い段なら乗り越えられる。地上高そのものは
 * 実車どおり低い（{@link #CLEARANCE}）ので、腹を擦るのは見た目どおりのところ。</p>
 *
 * <p><b>低い段（{@link #STEP_LIFT} 以内）には、車体を真上へ持ち上げるだけ</b>（摩擦も衝撃も無し）。
 * 25cm を超える段では、タイヤより先に前の斜面が縁に当たる（斜面の下端がタイヤの前端の位置から
 * 始まるため）。硬い箱のままだと後ろ上向きに押し返されてブレーキになり、15m/s でハーフの段に
 * 当たると 5.9m/s まで落ちてピッチが 43 度まで跳ねた。実車ではまず登れない高さ（50cm）だが、
 * Minecraft ではありふれた段差なので、そりのように滑って乗り上げることにした（15m/s のまま・
 * ピッチ 9 度）。1 ブロックの段や壁は今どおり硬く当たる。</p>
 *
 * <p><b>サスペンションが縮みきった先も、ここで硬く止める</b>（{@link #addBottomOutContacts}）。
 * バンプストップはバネなので、1 刻み（1/80 秒）で 13cm 落ちてくる着地（10m/s）では、効く幅
 * （1.5cm）を力が出る前に通り過ぎ、タイヤも車体も地面に埋まっていた。</p>
 *
 * <p>当たりは 2 通りで拾う:</p>
 * <ul>
 *   <li><b>車体の表面の点がブロックの中にある</b>（表面に {@link #SAMPLE} 間隔で点を置く）。
 *       押し出す向きは、そのブロックの面のうち<b>外に出ている面</b>（隣が空いている面）だけから選ぶ。
 *       ブロックの継ぎ目の面で押すと横へ跳ぶ（平らな地面や壁はブロックを並べたものなので）</li>
 *   <li><b>ブロックの角や辺の点が車体の中にある</b>（腹が段の縁に乗った、細い柱に当たった）。
 *       押し出す向きは、車体の面のうちいちばん浅いもの</li>
 * </ul>
 *
 * <p>解き方は逐次の力積（接点ごとに、その点で近づく速度を止める力積を何周か繰り返して足す）。
 * 重なったぶんは、離れる向きの速度を少し上乗せして数ステップかけて押し戻す（位置を直接
 * ずらすと、回らずに平行に動くだけなので、それ自体が跳びになる）。Minecraft に依存しない。</p>
 */
public final class CarBody {

    /** タイヤの外周から車体の端までの張り出し [m]。 */
    public static final double OVERHANG = 0.60;
    /** 既定の地上高 [m]。諸元の {@link CarSpec#bodyClearance()} の既定と同じ。屋根の高さはここから決める。 */
    public static final double CLEARANCE = 0.25;
    /** 地上高が既定のときの車体の高さ（下端から屋根まで） [m]。地上高を上げても屋根は動かない。 */
    public static final double HEIGHT = 1.20;
    /** 地上高を上げたときに残す車体の厚みの下限 [m]。 */
    private static final double MIN_THICKNESS = 0.20;
    /** 前後の下の角を落とす高さ [m]。 */
    public static final double CHAMFER_RISE = 0.50;
    /** 前後の下の角を落とす長さ [m]。 */
    public static final double CHAMFER_RUN = 0.60;
    /** 車幅のトレッドに対する比。 */
    public static final double WIDTH_RATIO = 0.90;
    /** 表面に置く点の間隔 [m]。 */
    public static final double SAMPLE = 0.30;

    /** 車体と地形の摩擦係数。 */
    private static final double FRICTION = 0.25;
    /**
     * 壁に当たったときに、壁に沿った速さを押された力積の何倍削るか（{@link #applyWallPenalty}）。
     * 20m/s で当てて 1.5 秒後の速さは、10 度で 15.5m/s（摩擦だけなら 18.1）、20 度で 12.1m/s（16.3）。
     * ハンドルで壁へ押し付けるほど効くので、押し付けたまま走るとここがいちばん削る。
     * 0.75 では全開・フルロックで擦ったとき 15m/s から 3 秒で止まりかけた（6.7m/s）
     */
    private static final double WALL_HIT_PENALTY = 0.5;
    /**
     * 壁に触れているあいだ、壁に沿った速さを削り続ける減速度 [m/s²]。約 0.2G。
     * 押す力に比例する分（{@link #WALL_HIT_PENALTY}）だけだと、軽く触れたまま走れば
     * ほとんど減らず、壁に擦りつけて走るのがタダになる。<b>全開の加速より小さくしておくこと</b>——
     * 6.0 では全開で壁に沿わせると 3 秒で止まり、壁から離れない限り走り出せなくなった。
     * 全開・フルロックで擦ったとき、25m/s から 3 秒で 20.6m/s（摩擦だけなら 32.5）
     */
    private static final double WALL_SCRAPE_DECEL = 2.0;
    /** 壁に沿った速さがこれ以下なら削らない [m/s]。壁際に止まっている車が震えないよう。 */
    private static final double WALL_PENALTY_MIN_SPEED = 0.5;
    /** 力積を何周繰り返して足すか。 */
    private static final int ITERATIONS = 8;
    /** 重なりを押し戻す強さ（1 ステップで重なりの何割を戻す速度を上乗せするか）。 */
    private static final double BAUMGARTE = 0.25;
    /** これだけの重なりは許す [m]（ぴったり接したまま震えないため）。 */
    private static final double SLOP = 0.01;
    /** 押し戻しの速度の上限 [m/s]。埋まった車が飛び出さないよう。 */
    private static final double MAX_BIAS = 3.0;
    /**
     * 車輪の地面からこの高さまでのブロックは「低い段」として、車体を真上へ持ち上げるだけにする [m]。
     * ハーフブロック（0.5m）を含み、1 ブロックは含まない。
     */
    public static final double STEP_LIFT = 0.55;
    /**
     * 斜めの向きで受けた当たりが、横の速さから作ってよい上向きの速さ [m/s]（{@link #flattenSlope}）。
     * 前の斜面で言うと 15km/h までは今までどおり乗り上げ、それより速いぶんは水平へ寝かせる。
     */
    private static final double SLOPE_LIFT_MAX = 2.0;
    /** 車輪の地面とほぼ同じ高さのブロックは低い段に含めない [m]（平らな地面は今どおり硬く受ける）。 */
    private static final double STEP_MIN = 0.02;
    /**
     * 低い段に乗り上げさせるのは、これより立っている車だけ（{@code cos ピッチ × cos ロール}。約 25 度）。
     * 大きく傾いた車は車輪が地面を見失っていて、見つけ直した直後の地面は実際より低い（上がる向きを
     * 制限しているため）。そこから測ると平らな地面まで低い段になり、転がった車の床が摩擦を失った。
     */
    private static final double STEP_UPRIGHT_MIN = 0.9;
    /**
     * ストロークを使いきってから、さらにこれだけ縮んだところで硬く止める [m]。
     * そこまではバンプストップ（バネ）が受ける——段差や旋回で底付きするたびにガツンと止まらないよう。
     */
    private static final double BOTTOM_OUT_TRAVEL = 0.03;
    /** 縮みきるまでの残りがこれより少ない輪は、先読みの当たりとして拾う [m]。1 刻みで落ちる距離より十分長く。 */
    private static final double BOTTOM_OUT_LOOKAHEAD = 1.0;
    /** タイヤの当たりを取るのは、これより立っている車だけ（接地と同じ。約 70 度）。 */
    private static final double TIRE_UPRIGHT_MIN = 0.34;
    /** これより深い重なりは押し出さない [m]（埋まっている）。 */
    private static final double MAX_DEPTH = 0.8;
    /**
     * 階段状の壁で、手前の段を何マスまで数えるか（{@link #staircaseStep}）。これより長い段は
     * この長さとして傾きを決める（8 マスで約 7 度。ほぼ横の面と同じ）。
     */
    private static final int STAIR_MAX_RUN = 8;
    /**
     * 見えない壁を作るのは、面の前の地面（車の側）から<b>これだけ以上</b>立ち上がった壁だけ [m]（2 ブロック）。
     * 測る精度（1/1024）のぶん下へ逃がしてある（{@link #wallFace}）。
     */
    private static final double WALL_MIN_HEIGHT = 1.99;
    /** 面の前の地面を、壁のブロックの天面からどこまで下へ探すか [m]。 */
    private static final double WALL_FLOOR_SCAN = 4.0;
    /** 見えない壁を地面からどこまでの高さで作るか [m]。車の屋根より十分高く。それより高い壁も、ここで切る。 */
    private static final double WALL_TOP_REACH = 4.0;
    /** 面の前の地面を探す刻み [m]。roads の路面の薄い層も拾えるよう細かく。 */
    private static final double FLOOR_SCAN_STEP = 0.0625;
    /** 壁から飛び出した柱を、手前の柱と結ぶのは何マス離れているまでか（{@link #staircaseStep}）。 */
    private static final int PILLAR_MAX_GAP = 16;

    // 車体基準（前・上・右）の範囲。上下の原点は重心のシャシー基準面
    private final double front;
    private final double rear;
    private final double bottom;
    private final double top;
    private final double side;
    /** 前後の下の角を落とす高さと長さ [m]。 */
    private final double rise;
    private final double run;
    /** 面（外向きの法線 {前, 上, 右} と、法線方向の位置）。点 p は n·p ≤ d なら内側。 */
    private final double[][] planes;
    /** 表面の点（車体基準 {前, 上, 右}）。 */
    private final double[][] samples;

    private CarBody(CarSpec spec, CarSpec shape) {
        // 大きさは車種の元の諸元（shape）で決める。調整画面でタイヤ半径やホイールベース・トレッドを
        // 動かしても、見た目の車体は伸び縮みしないので、当たり判定も変えない。前後の位置だけは
        // いまの諸元の前後輪の中点に合わせる（車体のメッシュの原点がそこにあるため）
        double middle = spec.axleMidpointOffset();
        double half = shape.wheelBase() / 2.0 + shape.wheelRadius() + OVERHANG;
        front = middle + half;
        rear = middle - half;
        // 地上高（調整画面）は元の諸元の車高での値。車高を上げれば（サスとタイヤ）シャシー基準面と
        // 一緒に上がる。屋根は既定の地上高から決めるので、地上高を上げると下端だけが上がる
        top = topOf(shape);
        bottom = bottomOf(spec, shape);
        side = shape.trackWidth() * WIDTH_RATIO / 2.0;
        // 斜めは車体の厚みの 4 割まで（地上高を上げて薄くなった車体で、斜めが屋根を越えないよう）
        double scale = Math.min(1.0, (top - bottom) * 0.4 / CHAMFER_RISE);
        rise = CHAMFER_RISE * scale;
        run = CHAMFER_RUN * scale;
        double slope = Math.hypot(rise, run);
        planes = new double[][]{
                {0, 1, 0, top},
                {0, -1, 0, -bottom},
                {0, 0, 1, side},
                {0, 0, -1, side},
                {1, 0, 0, front},
                {-1, 0, 0, -rear},
                // 前の斜面: (front - run, bottom) と (front, bottom + rise) を通る。外向きは前下
                {rise / slope, -run / slope, 0, ((front - run) * rise - bottom * run) / slope},
                // 後ろの斜面: (rear + run, bottom) と (rear, bottom + rise) を通る。外向きは後ろ下
                {-rise / slope, -run / slope, 0, (-(rear + run) * rise - bottom * run) / slope},
        };
        samples = buildSamples();
    }

    /** 車体の上端（屋根）の、シャシー基準面からの高さ [m]。地上高を上げても屋根は動かない。 */
    static double topOf(CarSpec shape) {
        return CLEARANCE + HEIGHT - shape.staticRideHeight();
    }

    /**
     * 車体の下端の、シャシー基準面からの高さ [m]。地上高（調整画面）で上がる。
     * 車同士の箱（{@link CarHull#body}）も同じ値を使う——バニラの箱はその内側に作るので、
     * ここがずれるとサーバーの位置チェックが車体の通した段を塞がっていると見なす。
     */
    static double bottomOf(CarSpec spec, CarSpec shape) {
        return Math.min(spec.bodyClearance() - shape.staticRideHeight(), topOf(shape) - MIN_THICKNESS);
    }

    /**
     * @param spec  いまの諸元（調整画面の値を含む）。前後の位置にだけ使う
     * @param shape 車種の元の諸元。大きさを決める
     */
    public static CarBody of(CarSpec spec, CarSpec shape) {
        return new CarBody(spec, shape);
    }

    /** 元の諸元といまの諸元が同じとき（実験用）。 */
    public static CarBody of(CarSpec spec) {
        return new CarBody(spec, spec);
    }

    /**
     * タイヤの内側の端と外側の端 [m]。物理上のタイヤの位置（トレッドの半分）から外向きに測る。
     * 負なら内側。NaN なら {@link #defaultTireSpan}。
     */
    private double tireInner = Double.NaN;
    private double tireOuter = Double.NaN;

    /**
     * タイヤの幅を描画の寸法に合わせる。<b>幅は見た目の部品（ホイール・タイヤのメッシュ、幅の倍率、
     * ずらし量）でしか決まらない</b>ので、描いている側が測って渡す。渡さなければ既定の幅。
     */
    public CarBody tireSpan(double inner, double outer) {
        tireInner = inner;
        tireOuter = outer;
        return this;
    }

    /** 見えない壁（{@link VirtualWall}）を使うか。H メニューで切れる。 */
    private boolean virtualWallsEnabled = true;

    /** 見えない壁を使うか。切ると、階段状の壁も柱もブロックの形のまま当たる。 */
    public CarBody virtualWalls(boolean enabled) {
        virtualWallsEnabled = enabled;
        return this;
    }

    /** 見た目の寸法が分からないとき（サーバーが動かす無人の車・実験）のタイヤの幅。半径の半分を、中心に振り分ける。 */
    public static double[] defaultTireSpan(CarSpec spec) {
        double half = spec.wheelRadius() * 0.25;
        return new double[]{-half, half};
    }

    public double front() {
        return front;
    }

    public double rear() {
        return rear;
    }

    public double bottom() {
        return bottom;
    }

    public double top() {
        return top;
    }

    public double side() {
        return side;
    }

    /** 角（車体基準 {前, 上, 右}）。描画用。0〜5 が左、6〜11 が右で、同じ順に一周する。 */
    public double[][] corners() {
        double[][] outline = outline();
        double[][] out = new double[outline.length * 2][];
        for (int i = 0; i < outline.length; i++) {
            out[i] = new double[]{outline[i][0], outline[i][1], -side};
            out[i + outline.length] = new double[]{outline[i][0], outline[i][1], side};
        }
        return out;
    }

    /** 横から見た輪郭（{前, 上}）。下の後ろから前へ、前の面、屋根、後ろの面と一周する。 */
    private double[][] outline() {
        return new double[][]{
                {rear + run, bottom}, {front - run, bottom}, {front, bottom + rise},
                {front, top}, {rear, top}, {rear, bottom + rise}};
    }

    private double[][] buildSamples() {
        List<double[]> out = new ArrayList<>();
        double[][] outline = outline();
        // 両側面: 輪郭の内側を格子で、輪郭の辺を細かく
        for (double r : new double[]{-side, side}) {
            for (double f = rear; f <= front + 1.0e-9; f += SAMPLE) {
                for (double u = bottom; u <= top + 1.0e-9; u += SAMPLE) {
                    if (insideOutline(f, u)) {
                        out.add(new double[]{f, u, r});
                    }
                }
            }
            for (int i = 0; i < outline.length; i++) {
                double[] a = outline[i];
                double[] b = outline[(i + 1) % outline.length];
                addLine(out, a[0], a[1], r, b[0], b[1], r);
            }
        }
        // 輪郭の各辺を左右に渡した面（底・斜面・前・屋根・後ろ）
        for (int i = 0; i < outline.length; i++) {
            double[] a = outline[i];
            double[] b = outline[(i + 1) % outline.length];
            double length = Math.hypot(b[0] - a[0], b[1] - a[1]);
            int steps = Math.max(1, (int) Math.ceil(length / SAMPLE));
            for (int k = 0; k <= steps; k++) {
                double t = (double) k / steps;
                double f = a[0] + (b[0] - a[0]) * t;
                double u = a[1] + (b[1] - a[1]) * t;
                addLine(out, f, u, -side, f, u, side);
            }
        }
        return out.toArray(new double[0][]);
    }

    private boolean insideOutline(double f, double u) {
        for (double[] p : planes) {
            if (p[2] != 0) {
                continue;
            }
            if (p[0] * f + p[1] * u > p[3] + 1.0e-9) {
                return false;
            }
        }
        return true;
    }

    private static void addLine(List<double[]> out, double f0, double u0, double r0, double f1, double u1, double r1) {
        double length = Math.sqrt((f1 - f0) * (f1 - f0) + (u1 - u0) * (u1 - u0) + (r1 - r0) * (r1 - r0));
        int steps = Math.max(1, (int) Math.ceil(length / SAMPLE));
        for (int k = 0; k <= steps; k++) {
            double t = (double) k / steps;
            out.add(new double[]{f0 + (f1 - f0) * t, u0 + (u1 - u0) * t, r0 + (r1 - r0) * t});
        }
    }

    // ------------------------------------------------------------------
    // 姿勢
    // ------------------------------------------------------------------

    /** 車体の向き。前・上・右の単位ベクトル（ワールド）。CarHull と同じ回し方（ヨー → ピッチ → ロール）。 */
    public static double[][] axes(double yaw, double pitch, double roll) {
        double[] f0 = {-Math.sin(yaw), 0.0, Math.cos(yaw)};
        double[] r0 = {-Math.cos(yaw), 0.0, -Math.sin(yaw)};
        double cp = Math.cos(pitch);
        double sp = Math.sin(pitch);
        double cr = Math.cos(roll);
        double sr = Math.sin(roll);
        double[] f = {f0[0] * cp, sp, f0[2] * cp};
        double[] u1 = {-f0[0] * sp, cp, -f0[2] * sp};
        double[] r = {r0[0] * cr - u1[0] * sr, -u1[1] * sr, r0[2] * cr - u1[2] * sr};
        double[] u = {u1[0] * cr + r0[0] * sr, u1[1] * cr, u1[2] * cr + r0[2] * sr};
        return new double[][]{f, u, r};
    }

    /** 車体を包むワールド軸の箱 {minX, minY, minZ, maxX, maxY, maxZ}。 */
    public double[] bounds(double x, double y, double z, double[][] ax) {
        double[] box = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE,
                -Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (double[] c : corners()) {
            for (int k = 0; k < 3; k++) {
                double v = (k == 0 ? x : k == 1 ? y : z) + ax[0][k] * c[0] + ax[1][k] * c[1] + ax[2][k] * c[2];
                box[k] = Math.min(box[k], v);
                box[k + 3] = Math.max(box[k + 3], v);
            }
        }
        return box;
    }

    // ------------------------------------------------------------------
    // 当たり
    // ------------------------------------------------------------------

    /** 当たりの種類。 */
    private enum Kind {
        /** 車体とブロック。摩擦あり。 */
        BODY,
        /** 低い段。真上へ持ち上げるだけ（摩擦・衝撃なし）。 */
        STEP,
        /** 縮みきったサスペンション。摩擦はタイヤの仕事なのでここでは掛けない。 */
        WHEEL,
        /**
         * 登れない壁に入ったタイヤの縁。<b>壁へ向かう速さを止めるだけで、押し戻さない</b>（弾かない）。
         * 摩擦も掛けない。
         */
        TIRE
    }

    /**
     * 当たり 1 つ。点（ワールド）、車体を押す向き（単位）、重なりの深さ。
     * 深さが負なのは、まだ離れている先読みの当たり（縮みきったサスペンションだけ）。
     */
    private record Contact(double px, double py, double pz, double nx, double ny, double nz, double depth,
                           Kind kind) {
        Contact(double px, double py, double pz, double nx, double ny, double nz, double depth) {
            this(px, py, pz, nx, ny, nz, depth, Kind.BODY);
        }
    }

    /** {@link #solve} の結果。 */
    public static final class Result {
        /** 当たったか。 */
        public boolean touching;
        /** 当たった点で近づいていた速さの最大 [m/s]。衝撃の大きさ。 */
        public double impact;
        /** 当たりの数。 */
        public int contacts;
        /** 押されたうち、横向きの成分があったか（壁）。 */
        public boolean horizontal;
        /** 押されたうち、上下の成分があったか（床・天井）。 */
        public boolean vertical;
        /**
         * 車体が地形と擦れている速さ [m/s]。接点が当たった面に沿って動いている速さの最大。
         * 擦っていなければ 0。火花に使う。壁だけでなく<b>底面</b>（腹を擦る・着地で底を打つ・縮みきった
         * サスペンション）と、横転して屋根や側面で滑っているときも含む。<b>タイヤの縁も含める</b>——当たりの車体はトレッドの 9 割の幅しか
         * 無いので、壁に沿わせると先に当たるのはタイヤで、車体だけ見ていると壁を擦っても火花が出なかった
         * （見た目の車体はタイヤより外にある）。
         */
        public double scrapeSpeed;
        /** いちばん速く擦れている接点（ワールド）。 */
        public double scrapeX;
        public double scrapeY;
        public double scrapeZ;
        /** その接点で壁が押し返す向き（水平・単位ベクトル）。床や天井なら 0。 */
        public double scrapeNormalX;
        public double scrapeNormalZ;
        /** その接点が当たった面に沿って動いている速度（ワールド） [m/s]。 */
        public double scrapeVelocityX;
        public double scrapeVelocityY;
        public double scrapeVelocityZ;
    }

    /**
     * 地形との当たりを解き、{@code state} の速度と回転を書き換える。位置は動かさない
     * （次のステップの積分で動く）。物理の 1 ステップごとに呼ぶ。
     *
     * @param x      重心のシャシー基準面の位置（ワールド）。高さは {@code state.height}
     * @param ground 各輪の地面。低い段かどうかを、いちばん高い輪の地面から測る
     */
    public Result solve(CarSpec spec, CarState state, GroundContact ground, double x, double z,
                        BlockField field, double dt) {
        Result result = new Result();
        double y = state.height;
        double[][] ax = axes(state.yaw, state.pitch, state.roll);
        double stepBase = Math.cos(state.pitch) * Math.cos(state.roll) >= STEP_UPRIGHT_MIN
                ? stepBase(ground) : Double.NEGATIVE_INFINITY;
        VirtualWalls virtual = virtualWallsEnabled ? virtualWalls(field, x, z, carFloor(ground)) : VirtualWalls.NONE;
        // 低い段の下限は、いちばん低い輪の地面から測る（上限はいちばん高い輪から）。両方をいちばん高い輪から
        // 測ると、ハーフの段へ斜めに入って前輪が 1 本先に乗った時点でハーフが「平らな地面」になり、まだ下にいる
        // 側の斜面が縁に硬く当たって車が飛んだ（20 度の斜めで 72km/h なら 2.6m 跳ねてロール 66 度）
        double stepFloor = stepBase > Double.NEGATIVE_INFINITY ? carFloor(ground) : stepBase;
        List<Contact> contacts = findContacts(x, y, z, ax, field, stepFloor, stepBase, virtual);
        addBottomOutContacts(contacts, spec, state, ground, x, z);
        double[] span = Double.isNaN(tireInner) ? defaultTireSpan(spec) : new double[]{tireInner, tireOuter};
        addTireContacts(contacts, spec, state, x, z, field, virtual, span[0], span[1]);
        if (contacts.isEmpty()) {
            return result;
        }

        // 速度（ワールド）と回転（鉛直・車体の右・車体の前の 3 軸まわり）
        double[] fh = {-Math.sin(state.yaw), 0.0, Math.cos(state.yaw)};
        double[] rh = {-Math.cos(state.yaw), 0.0, -Math.sin(state.yaw)};
        double[] v = {
                fh[0] * state.forwardSpeed + rh[0] * state.lateralSpeed,
                state.verticalSpeed,
                fh[2] * state.forwardSpeed + rh[2] * state.lateralSpeed};
        // 回転の軸は、物理が角度を積む順（ヨー → ピッチ → ロール）に合わせる。ヨーは鉛直軸まわり
        // （「前が右へ倒れる」が正なので符号が逆）、ピッチは<b>ロールする前の水平な右向き</b>の軸まわり、
        // ロールは車体の前向きの軸まわり。ピッチを傾いた車体の右向きで取ると、裏返し（ロール 180 度）で
        // 向きが逆になり、当たった反動が逆に回して車が鼻で逆立ちした
        double[] w = {-state.yawRate, state.pitchRate, state.rollRate};
        double[][] rotAxes = {{0, 1, 0}, rh, ax[0]};
        double[] inertia = {spec.yawInertia(), spec.pitchInertia(), spec.rollInertia()};
        double mass = spec.mass();

        int n = contacts.size();
        double[] normalImpulse = new double[n];
        double[] frictionImpulse = new double[n];
        double[][] arms = new double[n][];
        double[] normalMass = new double[n];
        double[] bias = new double[n];
        for (int i = 0; i < n; i++) {
            Contact c = contacts.get(i);
            arms[i] = new double[]{c.px - x, c.py - y, c.pz - z};
            c = flattenSlope(c, pointVelocity(v, w, rotAxes, arms[i]));
            contacts.set(i, c);
            double[] dir = {c.nx, c.ny, c.nz};
            normalMass[i] = effectiveMass(arms[i], dir, rotAxes, inertia, mass);
            double approach = -dot(pointVelocity(v, w, rotAxes, arms[i]), dir);
            if (c.depth < 0.0) {
                // 先読み: 離れているぶん（この 1 刻みで縮みきるところまで）は近づいてよい。
                // それより速く近づくぶんが、縮みきった先へ突っ込む衝撃
                bias[i] = c.depth / dt;
                result.impact = Math.max(result.impact, approach + bias[i]);
                continue;
            }
            // タイヤの縁は押し戻さない（入り込んだぶんを速度で戻すと、壁に当たったタイヤが弾かれる）
            bias[i] = c.kind() == Kind.TIRE ? 0.0 : Math.min(MAX_BIAS, BAUMGARTE * Math.max(0.0, c.depth - SLOP) / dt);
            result.touching = true;
            result.contacts++;
            // 低い段に乗り上げるのは衝突ではない（音も揺れも出さない）
            if (c.kind() != Kind.STEP) {
                result.impact = Math.max(result.impact, approach);
            }
            if (Math.abs(c.ny) > 0.5) {
                result.vertical = true;
            } else {
                result.horizontal = true;
            }
        }

        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            for (int i = 0; i < n; i++) {
                Contact c = contacts.get(i);
                double[] dir = {c.nx, c.ny, c.nz};
                double[] pv = pointVelocity(v, w, rotAxes, arms[i]);
                double vn = dot(pv, dir);
                double delta = (bias[i] - vn) / normalMass[i];
                double next = Math.max(0.0, normalImpulse[i] + delta);
                delta = next - normalImpulse[i];
                normalImpulse[i] = next;
                applyImpulse(v, w, rotAxes, inertia, mass, arms[i], scale(dir, delta));

                if (c.kind() != Kind.BODY) {
                    // 低い段は滑って乗り上げる（摩擦を掛けるとブレーキになる）。
                    // 縮みきったサスペンションの横の力は、タイヤの摩擦が物理のほうで出している
                    continue;
                }
                // 摩擦。接点の滑る向きと逆に、押す力 × 係数まで
                pv = pointVelocity(v, w, rotAxes, arms[i]);
                vn = dot(pv, dir);
                double[] vt = {pv[0] - dir[0] * vn, pv[1] - dir[1] * vn, pv[2] - dir[2] * vn};
                double speed = Math.sqrt(dot(vt, vt));
                if (speed < 1.0e-6) {
                    continue;
                }
                double[] t = scale(vt, 1.0 / speed);
                double tangentMass = effectiveMass(arms[i], t, rotAxes, inertia, mass);
                double limit = FRICTION * normalImpulse[i];
                double want = Math.min(speed / tangentMass, Math.max(0.0, limit - frictionImpulse[i]));
                if (want <= 0.0) {
                    continue;
                }
                frictionImpulse[i] += want;
                applyImpulse(v, w, rotAxes, inertia, mass, arms[i], scale(t, -want));
            }
        }

        applyWallPenalty(contacts, normalImpulse, v, mass, dt);
        findScrape(result, contacts, normalImpulse, arms, v, w, rotAxes);

        state.forwardSpeed = dot(v, fh);
        state.lateralSpeed = dot(v, rh);
        state.verticalSpeed = v[1];
        state.yawRate = -w[0];
        state.pitchRate = w[1];
        state.rollRate = w[2];
        return result;
    }

    /**
     * 斜めの向きで受けた車体の当たりを、速いときだけ水平へ寝かせる。
     *
     * <p>車体は緩衝のない硬い箱なので、前後の下の斜面が段の縁に当たると、近づく速さがまるごと斜面の向き
     * （後ろ上）に打ち消され、<b>前向きの速さの約半分が 1 刻みで上向きの速さに変わる</b>。0.75 ブロックの段へ
     * 108km/h で入ると 1 ティックで上向き 6.4m/s、5.7m 飛んで縦に 1 回転した（162km/h で 15m）。実車は
     * バンパーが潰れてそこまで持ち上がらない。</p>
     *
     * <p>横の速さから生まれる上向きの速さが {@link #SLOPE_LIFT_MAX} を超えるぶんは、向きの上成分を削って
     * 水平へ寄せる。遅ければ今までどおり斜面で乗り上げ、速ければ壁と同じ正面衝突になる。真上・真横の向き
     * （床・壁・低い段）と、落ちてきて当たるぶん（縦の速さ）には触れない。</p>
     *
     * @param pointVelocity 当たった点の速度（ワールド）
     */
    private static Contact flattenSlope(Contact c, double[] pointVelocity) {
        if (c.kind() != Kind.BODY || c.depth() < 0.0 || c.ny() <= 1.0e-3 || c.ny() >= 0.999) {
            return c;
        }
        double closing = -(pointVelocity[0] * c.nx() + pointVelocity[2] * c.nz());
        double lift = closing * c.ny();
        if (lift <= SLOPE_LIFT_MAX) {
            return c;
        }
        double ny = c.ny() * SLOPE_LIFT_MAX / lift;
        double length = Math.sqrt(c.nx() * c.nx() + ny * ny + c.nz() * c.nz());
        return new Contact(c.px(), c.py(), c.pz(), c.nx() / length, ny / length, c.nz() / length, c.depth(), c.kind());
    }

    /**
     * 車体のどこが、どれだけの速さで地形と擦れているかを {@code result} に書く（火花の出どころ）。
     * 当たりを解いた<b>後の</b>速度で測る——解く前の速度には面へ向かう成分が残っている。
     *
     * <p>拾うのは車体（向きを問わない。壁・腹・横転した屋根や側面）、壁に当たったタイヤの縁、
     * <b>実際に押し返した</b>縮みきったサスペンション（着地で底を打った）。最後のものは先読みの当たりで、
     * 深さが負のまま入っているので、力積が出たかで見分ける。低い段への乗り上げは擦れではないので拾わない。</p>
     */
    private static void findScrape(Result result, List<Contact> contacts, double[] normalImpulse, double[][] arms,
                                   double[] v, double[] w, double[][] rotAxes) {
        for (int i = 0; i < contacts.size(); i++) {
            Contact c = contacts.get(i);
            boolean scraping = switch (c.kind()) {
                case BODY -> c.depth() >= 0.0;
                case TIRE -> c.depth() >= 0.0 && Math.abs(c.ny()) <= 0.5;
                case WHEEL -> normalImpulse[i] > 0.0;
                case STEP -> false;
            };
            if (!scraping) {
                continue;
            }
            double horizontal = Math.hypot(c.nx(), c.nz());
            double[] dir = {c.nx(), c.ny(), c.nz()};
            double[] pv = pointVelocity(v, w, rotAxes, arms[i]);
            double vn = dot(pv, dir);
            double tx = pv[0] - dir[0] * vn;
            double ty = pv[1] - dir[1] * vn;
            double tz = pv[2] - dir[2] * vn;
            double speed = Math.sqrt(tx * tx + ty * ty + tz * tz);
            if (speed <= result.scrapeSpeed) {
                continue;
            }
            result.scrapeSpeed = speed;
            result.scrapeX = c.px();
            result.scrapeY = c.py();
            result.scrapeZ = c.pz();
            // 火花を外へ散らす向き。床や天井（ほぼ上下の面）では水平に散らさない
            boolean wall = Math.abs(c.ny()) <= 0.5 && horizontal > 1.0e-9;
            result.scrapeNormalX = wall ? c.nx() / horizontal : 0.0;
            result.scrapeNormalZ = wall ? c.nz() / horizontal : 0.0;
            result.scrapeVelocityX = tx;
            result.scrapeVelocityY = ty;
            result.scrapeVelocityZ = tz;
        }
    }

    /**
     * 壁に当たった・擦った車から、<b>壁に沿った速さ</b>を削る。
     *
     * <p>摩擦だけ（係数 {@link #FRICTION}）だと、20m/s で 10 度から当たっても 0.9m/s しか落ちず、
     * 壁に擦りつけて走るのがほぼタダだった。削る量は 2 つの足し算:</p>
     * <ul>
     *   <li><b>押された力積に比例する分</b>（{@link #WALL_HIT_PENALTY}）。深い角度で当たるほど、
     *       ハンドルで壁へ押し付けるほど大きい。浅く触れれば少しで、境目の段差は無い</li>
     *   <li><b>触れている間の一定の減速</b>（{@link #WALL_SCRAPE_DECEL}）。軽く触れたまま
     *       並走しても減っていく</li>
     * </ul>
     *
     * <p><b>重心にだけ掛けて、車は回さない。</b>摩擦係数そのものを上げると、角が当たった瞬間に
     * 車が壁側へ振られる。罰としては理不尽なので、速さだけを削る。壁へ向かう速さはすでに当たりが
     * 止めているので触らない。壁に沿った速さを逆向きにすることはない（止まるところで頭打ち）。</p>
     *
     * <p>対象は車体とタイヤの<b>横向きの</b>当たりだけ。床・低い段・縮みきったサスペンションは
     * 含めない。車同士は {@code CarCollision} が運動量で解くので、ここ（ブロックとの当たり）には来ない。</p>
     */
    private static void applyWallPenalty(List<Contact> contacts, double[] normalImpulse, double[] v,
                                         double mass, double dt) {
        double nx = 0.0;
        double nz = 0.0;
        double impulse = 0.0;
        boolean touching = false;
        for (int i = 0; i < contacts.size(); i++) {
            Contact c = contacts.get(i);
            if (c.depth() < 0.0 || (c.kind() != Kind.BODY && c.kind() != Kind.TIRE) || Math.abs(c.ny()) > 0.5) {
                continue;
            }
            double horizontal = Math.hypot(c.nx(), c.nz());
            if (horizontal < 1.0e-9) {
                continue;
            }
            touching = true;
            nx += c.nx() / horizontal;
            nz += c.nz() / horizontal;
            impulse += normalImpulse[i] * horizontal;
        }
        double length = Math.hypot(nx, nz);
        // 両側の壁に挟まれて向きが打ち消し合ったときは、沿う向きが決まらないので削らない
        if (!touching || length < 1.0e-6) {
            return;
        }
        nx /= length;
        nz /= length;
        double toward = v[0] * nx + v[2] * nz;
        double tx = v[0] - toward * nx;
        double tz = v[2] - toward * nz;
        double speed = Math.hypot(tx, tz);
        if (speed < WALL_PENALTY_MIN_SPEED) {
            return;
        }
        double loss = Math.min(speed, WALL_HIT_PENALTY * impulse / mass + WALL_SCRAPE_DECEL * dt);
        v[0] -= tx / speed * loss;
        v[2] -= tz / speed * loss;
    }

    /**
     * ブロックごとに、車体を押し出す向きを 1 つ決めてから当たりの点を集める。
     *
     * <p><b>向きを点ごとに決めてはいけない。</b>段の縁が車体の斜面に当たっているとき、車体の点は
     * 段の側面にも入っているので、点ごとに一番近い面を選ぶと水平に押し返されて斜面が意味を
     * 失い、乗り上げられなかった。45 度に並べたブロックの壁でも、歯の面で押されて引っかかった。</p>
     *
     * <p>候補は<b>車体の各面の向きと、ブロックの外に出ている面の向き</b>。それぞれの向きで
     * 離すのに要る量を測り、いちばん少ない向きを選ぶ（分離軸の考え方）。段の縁が斜面に
     * 当たれば斜面の向き（後ろ上）、歯が側面に当たれば側面の向きになる。ブロックの継ぎ目の面
     * （隣もブロック）は候補にしない——平らな地面や壁はブロックを並べたものなので、
     * 継ぎ目で押すと横へ跳ぶ。</p>
     */
    /**
     * 縮みきったサスペンションを、車体と同じ硬い当たりとして足す。押す点はその輪の接地点、向きは真上。
     *
     * <p><b>縮みきる前から先読みで拾う。</b>まだ余裕のある輪も「この 1 刻みで縮みきるところまでは
     * 近づいてよい」当たりとして解くので、ちょうど端で止まる。縮みきってから止めると 1 刻みぶん
     * （10m/s で 13cm）行き過ぎて、そのぶん埋まった。</p>
     *
     * <p>サスペンションのバネとダンパー（物理の側）はそのまま効いている。ここで止めるのはバネが
     * 受け止めきれなかったぶんだけ。伸びる側には要らない——伸びきったらタイヤが浮くだけで、
     * 車体を地面へ引き下ろす力は現実にも無い。</p>
     */
    private static void addBottomOutContacts(List<Contact> out, CarSpec spec, CarState state,
                                             GroundContact ground, double x, double z) {
        for (Wheel wheel : Wheel.VALUES) {
            double groundHeight = ground.get(wheel);
            if (groundHeight == Double.NEGATIVE_INFINITY) {
                continue;
            }
            double forwardOffset = spec.wheelForwardOffset(wheel);
            double rightOffset = spec.wheelRightOffset(wheel);
            // 負ならストロークを使いきってバンプストップに乗っている（CarPhysics#updateSuspension と同じ）
            double gap = state.hardpointHeight(forwardOffset, rightOffset) - groundHeight - spec.wheelRadius();
            double depth = -BOTTOM_OUT_TRAVEL - gap;
            if (depth <= -BOTTOM_OUT_LOOKAHEAD) {
                continue;
            }
            double forward = state.horizontalForwardOffset(forwardOffset);
            double right = state.horizontalRightOffset(rightOffset);
            double px = x + state.forwardX() * forward + state.rightX() * right;
            double pz = z + state.forwardZ() * forward + state.rightZ() * right;
            out.add(new Contact(px, groundHeight, pz, 0.0, 1.0, 0.0, depth, Kind.WHEEL));
        }
    }

    /**
     * タイヤの縁を、登れない高さのブロックに当てる。
     *
     * <p>タイヤが地面を探すのは真下だけで、横の当たりは車体の箱が受け持っている。ところが
     * <b>車体より低いところにあるタイヤだけが壁に入る</b>場面がある——前輪を幅 1 マスの溝に
     * 落としたとき、車体は溝の向こうの台の上を通るので何にも当たらず、溝の底のタイヤが
     * 台の中を進んでいった（タイヤは「探し始める位置が埋まっている＝壁」として溝の底の
     * 高さを使い続けるので、埋まったことにも気づかない）。</p>
     *
     * <p>当てるのは、そのタイヤが登れない高さ（タイヤ下端 + {@link CarSpec#maxClimbStep}）を
     * 超えるブロックだけ。登れる段は今までどおり接地の側で乗り越える（ここで当てると、
     * 縁石に触れるたびにブレーキが掛かる）。点はタイヤの前後と斜め下前・斜め下後ろの 4 つを、
     * 内側の面・真ん中・外側の面の 3 か所に置く（{@link #tireRims}）。止める向きはそのブロックの
     * 外に出ている<b>横の</b>面のうち、いちばん浅いもの。上へは止めない（支えるのはサスペンション）。
     * <b>壁へ向かう速さを止めるだけで、押し戻さない</b>（{@link Kind#TIRE}。押し戻すと弾かれる）。</p>
     *
     * <p><b>幅を持たせること。</b>真ん中の 1 枚だけでは、太いタイヤの外側が壁に入っても気づかない。</p>
     */
    private static void addTireContacts(List<Contact> out, CarSpec spec, CarState state, double x, double z,
                                        BlockField field, VirtualWalls virtual, double inner, double outer) {
        if (Math.cos(state.pitch) * Math.cos(state.roll) <= TIRE_UPRIGHT_MIN) {
            return;
        }
        double[][][] rims = tireRims(spec, state, x, z, inner, outer);
        // 押すのは横だけ。上へ支えるのはサスペンションの仕事で、ここで上へ押すと二重になる
        double[][] faces = {{-1, 0, 0}, {1, 0, 0}, {0, 0, -1}, {0, 0, 1}};
        for (Wheel wheel : Wheel.VALUES) {
            double[][] rim = rims[wheel.ordinal()];
            // 真ん中の面の「前」と「後ろ」の中点がタイヤの中心。中心 − 半径 = タイヤ下端。
            // そこから登坂限界まで上は登れる
            double centerY = (rim[4][1] + rim[7][1]) / 2.0;
            double climbable = centerY - spec.wheelRadius() + spec.maxClimbStep();
            for (double[] p : rim) {
                double px = p[0];
                double py = p[1];
                double pz = p[2];
                double[] box = field.boxAt(px, py, pz);
                if (box == null || columnTop(field, px, box[4], pz) <= climbable) {
                    continue;
                }
                double best = Double.MAX_VALUE;
                double[] normal = null;
                for (double[] n : faces) {
                    double depth = n[0] < 0 ? px - box[0] : n[0] > 0 ? box[3] - px
                            : n[2] < 0 ? pz - box[2] : box[5] - pz;
                    if (depth < best && faceIsOpen(box, n, field)) {
                        best = depth;
                        normal = n;
                    }
                }
                // 階段状の壁の段の面では受けない。その手前は見えない壁（下）が受け持つ
                if (normal != null && !isStepFace(normal, virtual.stepFaces().get(box))) {
                    // 摩擦は掛けない（タイヤの横の力は物理のほうで出している。ここで掛けると、
                    // 壁に擦れたタイヤが車を回すモーメントが余計に出る）
                    out.add(new Contact(px, py, pz, normal[0], normal[1], normal[2], best, Kind.TIRE));
                }
            }
            // 見えない壁（階段状の壁をならしたもの）。登れない高さのものだけ
            for (VirtualWall wall : virtual.walls()) {
                if (wall.maxY() <= climbable) {
                    continue;
                }
                for (double[] p : rim) {
                    double depth = wall.depth(p);
                    if (depth > 0.0) {
                        out.add(new Contact(p[0], p[1], p[2], wall.nx(), 0.0, wall.nz(), depth, Kind.TIRE));
                    }
                }
            }
        }
    }

    /**
     * タイヤの当たりを見る点（ワールド）。{@code [輪][点][x, y, z]}。
     *
     * <p>1 枚の輪郭（前・斜め下前・斜め下後ろ・後ろ）を、内側の面・真ん中・外側の面の 3 か所に置く。
     * 並びは {@code 面 × 4 + 輪郭の番号}（内側が 0〜3、真ん中が 4〜7、外側が 8〜11）。
     * F3+B の描画もこれを使うので、当たり判定と見た目がずれない。</p>
     *
     * <p><b>車体と一緒に傾ける。</b>描画はタイヤを車体の向き（ピッチ・ロール）のまま、サスペンションの
     * 長さだけ車体の下向きへ下ろして描いている。当たりを垂直のまま置くと、段に乗り上げて傾いた車で
     * 見えているタイヤと当たりがずれ、見た目では離れている壁にタイヤが止められた。中心も同じ式
     * （{@code CarObjRenderer#renderWheels}）で置く。地面を探すサスペンションは今までどおり真下。</p>
     *
     * <p><b>切れ角のぶん回す。</b>回さないと、ハンドルを切ったタイヤの当たりが真っすぐ前を向いたままになり、
     * 見えているタイヤの角が壁に入っても止まらず、逆に見た目では離れた壁に止められた。角度は描画と同じく
     * アッカーマンとトーで決まるぶん（{@link CarSpec#staticSteer}）。ロールや横力でずれるぶんは描画も
     * 描かないので入れない。</p>
     *
     * <p><b>リジッドアクスルは、さらに軸の傾きぶん回す</b>（{@link CarSpec#solidAxleTilt}）。描画は両輪を
     * 軸と一緒に傾けているので、当たりも各タイヤの中心まわりに同じ角度だけ回す。</p>
     *
     * @param x     重心のシャシー基準面の位置（ワールド）。高さは {@code state.height}
     * @param inner タイヤの内側の端 [m]。物理上のタイヤの位置から外向きに測る
     * @param outer タイヤの外側の端 [m]。同上
     */
    public static double[][][] tireRims(CarSpec spec, CarState state, double x, double z,
                                        double inner, double outer) {
        double radius = spec.wheelRadius();
        double[][] ax = axes(state.yaw, state.pitch, state.roll);
        double[] forward = ax[0];
        double[] up = ax[1];
        double[] right = ax[2];
        double diagonal = radius * Math.sqrt(0.5);
        double[][] outline = {{radius, 0.0}, {diagonal, -diagonal}, {-diagonal, -diagonal}, {-radius, 0.0}};
        double[] faces = {inner, (inner + outer) / 2.0, outer};
        double[][][] out = new double[Wheel.COUNT][faces.length * outline.length][];
        for (Wheel wheel : Wheel.VALUES) {
            double forwardOffset = spec.wheelForwardOffset(wheel);
            double rightOffset = spec.wheelRightOffset(wheel);
            double drop = -state.suspensionLength[wheel.ordinal()];
            // 外向き。左の輪は車体の左、右の輪は右
            double outwardSign = wheel.isLeft() ? -1.0 : 1.0;
            // リジッドの軸の傾き。タイヤの横の軸は (cos, -sin)、縦の軸は (sin, cos)（車体の右・上で）
            double tilt = 0.0;
            if (spec.isSolidAxle(wheel)) {
                Wheel leftWheel = wheel.isFront() ? Wheel.FRONT_LEFT : Wheel.REAR_LEFT;
                Wheel rightWheel = wheel.isFront() ? Wheel.FRONT_RIGHT : Wheel.REAR_RIGHT;
                tilt = spec.solidAxleTilt(leftWheel, state.suspensionLength[leftWheel.ordinal()], state.suspensionLength[rightWheel.ordinal()]);
            }
            double cos = Math.cos(tilt);
            double sin = Math.sin(tilt);
            // 切れ角。描画（CarObjRenderer#renderWheels）と同じ、幾何で決まるぶんだけ
            double steer = spec.staticSteer(wheel, wheel.isFront() ? state.steerAngle : 0.0);
            double steerCos = Math.cos(steer);
            double steerSin = Math.sin(steer);
            for (int f = 0; f < faces.length; f++) {
                double lateral = outwardSign * faces[f];
                for (int i = 0; i < outline.length; i++) {
                    // タイヤの中心まわりに、タイヤの上下の軸で回す（正で右へ向く）
                    double ahead = outline[i][0] * steerCos - lateral * steerSin;
                    double across = outline[i][0] * steerSin + lateral * steerCos;
                    double along = forwardOffset + ahead;
                    double side = rightOffset + across * cos + outline[i][1] * sin;
                    double height = drop - across * sin + outline[i][1] * cos;
                    out[wheel.ordinal()][f * outline.length + i] = new double[]{
                            x + forward[0] * along + up[0] * height + right[0] * side,
                            state.height + forward[1] * along + up[1] * height + right[1] * side,
                            z + forward[2] * along + up[2] * height + right[2] * side};
                }
            }
        }
        return out;
    }

    /**
     * 積み重なったブロックの柱の天面。{@code top} から上へ、すき間なく続くブロックをたどる。
     * 1 ブロックとハーフを積んだ台は 2 つの箱なので、下の箱の天面だけを見ると
     * 「登れる高さ」に見えてしまう。
     */
    private static double columnTop(BlockField field, double x, double top, double z) {
        for (int i = 0; i < 8; i++) {
            double[] above = field.boxAt(x, top + 0.01, z);
            if (above == null) {
                break;
            }
            top = above[4];
        }
        return top;
    }

    /**
     * 低い段を測る基準の高さ。接地している輪のうち、いちばん高い地面。
     *
     * <p><b>いちばん低い輪ではいけない。</b>前輪がハーフの段に乗った状態で次のハーフの段（地面から
     * 1m）が来ると、後輪の地面から測れば壁になり、ハーフを並べた階段を登れない。どの輪も地面を
     * 見ていない（宙にいる）ときは低い段を作らない——跳んだ車が 1 ブロックの壁を低い段と取り違えて
     * 乗り上げないよう。</p>
     */
    private static double stepBase(GroundContact ground) {
        double base = Double.NEGATIVE_INFINITY;
        for (double h : ground.groundHeight) {
            base = Math.max(base, h);
        }
        return base;
    }

    /** 車のいる高さ。地面が見えている輪のうち、いちばん低い輪の地面。どの輪も見えなければ負の無限大。 */
    private static double carFloor(GroundContact ground) {
        double floor = Double.POSITIVE_INFINITY;
        for (double h : ground.groundHeight) {
            if (h > Double.NEGATIVE_INFINITY) {
                floor = Math.min(floor, h);
            }
        }
        return floor == Double.POSITIVE_INFINITY ? Double.NEGATIVE_INFINITY : floor;
    }

    private List<Contact> findContacts(double x, double y, double z, double[][] ax, BlockField field,
                                       double stepFloor, double stepBase, VirtualWalls virtual) {
        List<Contact> out = new ArrayList<>();
        double[] reach = bounds(x, y, z, ax);
        double[][] corners = corners();
        double[][] bodyPoints = new double[corners.length][];
        for (int i = 0; i < corners.length; i++) {
            bodyPoints[i] = toWorld(x, y, z, ax, corners[i]);
        }
        double[][] samplePoints = new double[samples.length][];
        for (int i = 0; i < samples.length; i++) {
            samplePoints[i] = toWorld(x, y, z, ax, samples[i]);
        }
        // 車体の面の外向き（ワールド）
        double[][] faceNormals = new double[planes.length][];
        for (int i = 0; i < planes.length; i++) {
            double[] pl = planes[i];
            faceNormals[i] = new double[]{
                    ax[0][0] * pl[0] + ax[1][0] * pl[1] + ax[2][0] * pl[2],
                    ax[0][1] * pl[0] + ax[1][1] * pl[1] + ax[2][1] * pl[2],
                    ax[0][2] * pl[0] + ax[1][2] * pl[1] + ax[2][2] * pl[2]};
        }
        double[][] boxNormals = {{-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}};
        for (double[] box : field.boxes()) {
            if (box[3] < reach[0] || box[0] > reach[3] || box[4] < reach[1] || box[1] > reach[4]
                    || box[5] < reach[2] || box[2] > reach[5]) {
                continue;
            }
            double[][] boxPoints = boxCorners(box);
            // 押し出す向きを選ぶ。重なっていない向きが 1 つでもあれば当たっていない
            double bestDepth = Double.MAX_VALUE;
            double[] bestNormal = null;
            boolean separated = false;
            // 階段状の壁の段のブロックでは、段の面でも車体の面の向きでも押さない（離れているかの判定には
            // 使う）。段の手前は見えない壁が受け持つ。車体の面の向きで押すと、車の鼻先が段の面と平行に
            // なった瞬間（壁へ 7 度向いただけで起きる）に、車体の前の面の向き＝正面から止められた
            List<double[]> stepFaces = virtual.stepFaces().get(box);
            boolean staircase = stepFaces != null;
            for (double[] m : faceNormals) {
                // 車体はこの面の外向きと逆へ押される
                double[] n = {-m[0], -m[1], -m[2]};
                double depth = maxProjection(boxPoints, n) - minProjection(bodyPoints, n);
                if (depth <= 0.0) {
                    separated = true;
                    break;
                }
                if (depth < bestDepth && !staircase) {
                    bestDepth = depth;
                    bestNormal = n;
                }
            }
            if (separated) {
                continue;
            }
            for (double[] n : boxNormals) {
                double depth = maxProjection(boxPoints, n) - minProjection(bodyPoints, n);
                if (depth <= 0.0) {
                    separated = true;
                    break;
                }
                if (depth < bestDepth && !isStepFace(n, stepFaces) && faceIsOpen(box, n, field)) {
                    bestDepth = depth;
                    bestNormal = n;
                }
            }
            if (separated || bestNormal == null || bestDepth > MAX_DEPTH) {
                continue;
            }
            if (box[4] > stepFloor + STEP_MIN && box[4] <= stepBase + STEP_LIFT) {
                addLiftContacts(out, box, samplePoints, x, y, z, ax);
                continue;
            }
            double[] n = bestNormal;
            double boxMax = maxProjection(boxPoints, n);
            double bodyMin = minProjection(bodyPoints, n);
            int before = out.size();
            // 車体の表面の点がこのブロックの中にある
            for (double[] p : samplePoints) {
                if (p[0] > box[0] && p[0] < box[3] && p[1] > box[1] && p[1] < box[4] && p[2] > box[2] && p[2] < box[5]) {
                    double depth = Math.min(bestDepth, boxMax - dot(n, p));
                    if (depth > 0.0) {
                        out.add(new Contact(p[0], p[1], p[2], n[0], n[1], n[2], depth));
                    }
                }
            }
            // ブロックの角や辺の点が車体の中にある
            for (double[] b : edgePoints(box)) {
                if (insideBody(b, x, y, z, ax)) {
                    double depth = Math.min(bestDepth, dot(n, b) - bodyMin);
                    if (depth > 0.0) {
                        out.add(new Contact(b[0], b[1], b[2], n[0], n[1], n[2], depth));
                    }
                }
            }
            if (out.size() == before) {
                // 点の間をすり抜けるほど薄い重なり。いちばん深い車体の角で受ける
                double[] deepest = bodyPoints[0];
                double lowest = Double.MAX_VALUE;
                for (double[] q : bodyPoints) {
                    double d = dot(n, q);
                    if (d < lowest) {
                        lowest = d;
                        deepest = q;
                    }
                }
                out.add(new Contact(deepest[0], deepest[1], deepest[2], n[0], n[1], n[2], bestDepth));
            }
        }
        // 見えない壁（階段状の壁をならしたもの）。ならした線と本物の壁の間に入った車体の点を、線の外へ押す
        for (VirtualWall wall : virtual.walls()) {
            if (wall.maxY() < reach[1] || wall.minY() > reach[4]) {
                continue;
            }
            for (double[][] points : new double[][][]{samplePoints, bodyPoints}) {
                for (double[] p : points) {
                    double depth = wall.depth(p);
                    if (depth > 0.0) {
                        out.add(new Contact(p[0], p[1], p[2], wall.nx(), 0.0, wall.nz(), depth));
                    }
                }
            }
        }
        return out;
    }

    /**
     * 低い段の当たりを集める。押す向きは真上、深さはブロックの天面まで車体を持ち上げる量。
     * 斜面に縁が当たっても後ろへは押さないので、ブレーキにならない。
     */
    private void addLiftContacts(List<Contact> out, double[] box, double[][] samplePoints,
                                 double x, double y, double z, double[][] ax) {
        int before = out.size();
        for (double[] p : samplePoints) {
            if (p[0] > box[0] && p[0] < box[3] && p[1] > box[1] && p[1] < box[4] && p[2] > box[2] && p[2] < box[5]) {
                out.add(new Contact(p[0], p[1], p[2], 0.0, 1.0, 0.0, box[4] - p[1], Kind.STEP));
            }
        }
        for (double[] b : edgePoints(box)) {
            if (insideBody(b, x, y, z, ax)) {
                double depth = depthBelow(b, x, y, z, ax);
                if (depth > 0.0) {
                    out.add(new Contact(b[0], b[1], b[2], 0.0, 1.0, 0.0, depth, Kind.STEP));
                }
            }
        }
        if (out.size() == before) {
            // 点の間をすり抜けるほど薄い重なり。ブロックの中にあるいちばん低い車体の角で受ける
            for (double[] q : corners()) {
                double[] p = toWorld(x, y, z, ax, q);
                if (p[0] > box[0] && p[0] < box[3] && p[1] > box[1] && p[1] < box[4] && p[2] > box[2] && p[2] < box[5]) {
                    out.add(new Contact(p[0], p[1], p[2], 0.0, 1.0, 0.0, box[4] - p[1], Kind.STEP));
                }
            }
        }
    }

    /** 車体の中の点 p から真下へ、車体の下側の面（底か斜面）を抜けるまでの距離 [m]。 */
    private double depthBelow(double[] p, double x, double y, double z, double[][] ax) {
        double dx = p[0] - x;
        double dy = p[1] - y;
        double dz = p[2] - z;
        // 点と真上の向きを車体基準（前・上・右）で
        double[] local = {
                dx * ax[0][0] + dy * ax[0][1] + dz * ax[0][2],
                dx * ax[1][0] + dy * ax[1][1] + dz * ax[1][2],
                dx * ax[2][0] + dy * ax[2][1] + dz * ax[2][2]};
        double[] up = {ax[0][1], ax[1][1], ax[2][1]};
        double best = Double.MAX_VALUE;
        for (double[] plane : planes) {
            double toward = plane[0] * up[0] + plane[1] * up[1] + plane[2] * up[2];
            if (toward >= -1.0e-9) {
                continue;
            }
            // 点を下げていくと、外向きが下を向く面から出る
            double inside = plane[3] - (plane[0] * local[0] + plane[1] * local[1] + plane[2] * local[2]);
            best = Math.min(best, inside / -toward);
        }
        return best == Double.MAX_VALUE ? 0.0 : best;
    }

    /** ブロックの面（外向き n）の外が空いているか。面の中心のすぐ外で見る。 */
    private static boolean faceIsOpen(double[] box, double[] n, BlockField field) {
        double cx = (box[0] + box[3]) / 2.0;
        double cy = (box[1] + box[4]) / 2.0;
        double cz = (box[2] + box[5]) / 2.0;
        double hx = (box[3] - box[0]) / 2.0;
        double hy = (box[4] - box[1]) / 2.0;
        double hz = (box[5] - box[2]) / 2.0;
        return !field.solidAt(cx + n[0] * (hx + 0.02), cy + n[1] * (hy + 0.02), cz + n[2] * (hz + 0.02));
    }

    /**
     * 段の形を見るときに、周りのマスを「壁」と数えるための 2 つ目の高さ（{@link #wallAt}）。{@code box} の列が
     * 天面の 0.5m 上まで続いていればその高さ、続いていなければ NaN（2 つ目は見ない）。
     *
     * <p>段の形は、ブロックの真ん中の高さで周りのマスが埋まっているかで見ていた。壁の前に<b>低い層ブロック
     * （roads の路肩や路面。坂では 1/16 ずつ高さが変わる）</b>が並ぶと、半ブロックより高いものが「手前の段」
     * 「壁から飛び出した柱」「面を塞ぐ隣のブロック」に数えられ、壁から路肩へ張り出した見えない壁ができる一方、
     * 本物の段の線は消えた（段 4 マスの壁に坂の路肩を並べると、正しい線 44 本が 1 本になり、路肩の上に
     * 壁と平行な線が 7 本）。壁は 2 ブロック以上立ち上がったもの（{@link #wallFace}）なので、見えない壁を
     * 作る段（列のいちばん下）の天面の 0.5m 上は必ず埋まっている。そこも埋まっているマスだけを壁と数える。</p>
     */
    private static double wallProbe(double[] box, BlockField field) {
        double high = box[4] + 0.5;
        return field.solidAt((box[0] + box[3]) / 2.0, high, (box[2] + box[5]) / 2.0) ? high : Double.NaN;
    }

    /** 点のマスが壁か。高さ {@code y} と、{@code high}（{@link #wallProbe}。NaN なら見ない）の両方で埋まっていること。 */
    private static boolean wallAt(BlockField field, double x, double y, double z, double high) {
        return field.solidAt(x, y, z) && (Double.isNaN(high) || field.solidAt(x, high, z));
    }

    /** 段の面として見るとき、ブロックの水平な面（外向き n）の外が空いているか。低いブロックは塞ぐものに数えない。 */
    private static boolean stepFaceIsOpen(double[] box, double[] n, BlockField field, double high) {
        double cx = (box[0] + box[3]) / 2.0;
        double cy = (box[1] + box[4]) / 2.0;
        double cz = (box[2] + box[5]) / 2.0;
        double hx = (box[3] - box[0]) / 2.0;
        double hz = (box[5] - box[2]) / 2.0;
        return !wallAt(field, cx + n[0] * (hx + 0.02), cy, cz + n[2] * (hz + 0.02), high);
    }

    /**
     * 見えない壁 1 枚。階段状の壁（斜めの道の壁）や壁から飛び出した柱の、<b>張り出しの角どうしを結んだ線</b>
     * （{@code (cx, cz)} から {@code (ex, ez)}）と、本物の壁との間を埋める。
     *
     * <p>Minecraft で斜めの道に沿わせた壁は、数マスごとに 1 マスずつずれる階段になる。壁に沿って
     * 走ると、ずれるたびに出てくる段の面（進む向きに立ちはだかる幅 1 マスの面）にタイヤの縁が
     * 正面から当たり、20m/s から 0〜4m/s まで止められた（壁の平均の線へ 2 度向けただけで。
     * まっすぐな壁なら 16.4m/s 残る）。そこで段の面を、<b>角を結んだなめらかな壁</b>として扱う。
     * 段を積んだ坂で、段の角を結んだ線を地面にしているのと同じ考え方を横に倒したもの。</p>
     *
     * <p><b>段のブロックとは別の、独立した壁として当てる。</b>以前は段のブロックの面の向きを線の向きに
     * 差し替えていたので、当たりが出るのは車体がそのブロックに重なってから——壁際（へこんだ所）を
     * 走ってくると、線の内側へ深く入ったところで急に壁が現れ、押し出す向きにブロックの天面が選ばれて
     * 車が上へはじけ飛んだ。いまは線と本物の壁の間（{@code poly}、水平の凸多角形）に入った点を、
     * 線の外向き（{@code nx, nz}）へ押す。</p>
     *
     * @param poly 線と本物の壁の間を囲む凸多角形 {@code {x0, z0, x1, z1, ...}}
     */
    private record VirtualWall(double cx, double cz, double ex, double ez, double minY, double maxY,
                               double nx, double nz, double[] poly) {

        /** 点がこの壁の中なら、線の外まで押し出す距離 [m]。外なら 0 以下。 */
        double depth(double[] p) {
            if (p[1] <= minY || p[1] >= maxY || !insideConvex(poly, p[0], p[2])) {
                return 0.0;
            }
            return (cx - p[0]) * nx + (cz - p[2]) * nz;
        }
    }

    /**
     * 見えない壁の一覧と、段の面（ブロック → その面の外向き）。{@link BlockField} ごとに 1 回組み立てる。
     * <b>1 つのブロックに段の面が 2 つあることがある</b>（壁から飛び出した柱は、前にも後ろにも柱が並ぶ）。
     */
    private record VirtualWalls(List<VirtualWall> walls, Map<double[], List<double[]>> stepFaces) {

        /** 見えない壁を切っているとき。 */
        static final VirtualWalls NONE = new VirtualWalls(List.of(), Map.of());
    }

    /** 点 (x, z) が凸多角形の中（縁を含む）か。回る向きはどちらでもよい。 */
    private static boolean insideConvex(double[] poly, double x, double z) {
        int count = poly.length / 2;
        int sign = 0;
        for (int i = 0; i < count; i++) {
            double ax = poly[i * 2];
            double az = poly[i * 2 + 1];
            double bx = poly[(i + 1) % count * 2];
            double bz = poly[(i + 1) % count * 2 + 1];
            double cross = (bx - ax) * (z - az) - (bz - az) * (x - ax);
            if (Math.abs(cross) < 1.0e-9) {
                continue;
            }
            int side = cross > 0 ? 1 : -1;
            if (sign == 0) {
                sign = side;
            } else if (side != sign) {
                return false;
            }
        }
        return true;
    }

    /** {@code n} が段の面（{@code stepFaces}）のどれかか。 */
    private static boolean isStepFace(double[] n, List<double[]> stepFaces) {
        if (stepFaces == null) {
            return false;
        }
        for (double[] f : stepFaces) {
            if (n[0] == f[0] && n[1] == f[1] && n[2] == f[2]) {
                return true;
            }
        }
        return false;
    }

    /**
     * {@code field} の見えない壁。1 ティックの間は同じ箱なので、組み立てたものを箱の側に覚えておく。
     * 積み重なった壁は、同じ線のものを上下につないで 1 枚にする。
     *
     * <p><b>見るのは車の側を向いた面だけ</b>（{@code carX, carZ} は車の位置）。壁の裏や、通り過ぎた後ろを
     * 向いた面に車が当たることは無い。</p>
     *
     * <p>「一度たどった壁はもうたどらない」は<b>してはいけない</b>。遠いブロックからのたどりが上限
     * （{@link #VIRTUAL_WALL_REACH}）で打ち切られたあと、角に近いブロックからのたどりがそこで止まって
     * 角を見つけられず、階段状の壁でまた止まった。</p>
     */
    private static VirtualWalls virtualWalls(BlockField field, double carX, double carZ, double carFloor) {
        if (field.derived() instanceof VirtualWalls cached) {
            return cached;
        }
        List<VirtualWall> walls = new ArrayList<>();
        Map<double[], List<double[]>> stepFaces = new IdentityHashMap<>();
        Set<Long> tried = new HashSet<>();
        for (double[] box : field.boxes()) {
            double high = wallProbe(box, field);
            for (int f = 0; f < HORIZONTAL_FACES.length; f++) {
                double[] n = HORIZONTAL_FACES[f];
                if (!facesCar(box, n, carX, carZ) || !stepFaceIsOpen(box, n, field, high)) {
                    continue;
                }
                addStep(walls, stepFaces, tried, box, f, field, carX, carZ, carFloor);
                // この面に沿って壁をたどり、先の段の角を探す。物理が集めるのは車の周りだけなので、
                // 線の端の角は範囲の外にあることが多い（範囲の外は solidAt がワールドに聞く）
                double cx = (box[0] + box[3]) / 2.0;
                double cy = (box[1] + box[4]) / 2.0;
                double cz = (box[2] + box[5]) / 2.0;
                for (double sign : new double[]{1.0, -1.0}) {
                    double dx = -n[2] * sign;
                    double dz = n[0] * sign;
                    for (int k = 1; k <= VIRTUAL_WALL_REACH; k++) {
                        double wx = cx + dx * k;
                        double wz = cz + dz * k;
                        // 道の側に壁が出てきたら、それが段の角（その面は来た向きを向く）。低いブロックは角ではない
                        if (wallAt(field, wx + n[0], cy, wz + n[2], high)) {
                            int back = faceIndex(-dx, -dz);
                            double[] corner = field.boxAt(wx + n[0], cy, wz + n[2]);
                            if (corner == null) {
                                corner = probeBox(field, wx + n[0], cy, wz + n[2]);
                            }
                            if (facesCar(corner, HORIZONTAL_FACES[back], carX, carZ)) {
                                addStep(walls, stepFaces, tried, corner, back, field, carX, carZ, carFloor);
                            }
                            break;
                        }
                        // 壁が途切れたら、その先は別の壁
                        if (!field.solidAt(wx, cy, wz)) {
                            break;
                        }
                    }
                }
            }
        }
        VirtualWalls result = new VirtualWalls(walls, stepFaces);
        field.setDerived(result);
        return result;
    }

    /**
     * 集めた範囲の外にある、点 {@code (x, y, z)} を含むブロックの箱。横はマスいっぱい、<b>上端と下端は
     * {@code solidAt} に聞いて測る</b>（1/1024 ブロックまで二分で詰める）。
     *
     * <p>1 マスの立方体として扱っていた頃は、層ブロックやハーフのように 1 ブロックに満たない壁でも、
     * 範囲の外の角から作った見えない壁が 1 ブロックの高さまで引き上げられた。</p>
     */
    private static double[] probeBox(BlockField field, double x, double y, double z) {
        double bx = Math.floor(x);
        double by = Math.floor(y);
        double bz = Math.floor(z);
        double top = by + 1.0;
        if (!field.solidAt(x, top - 1.0e-4, z)) {
            double lo = y;
            double hi = top;
            for (int i = 0; i < 10; i++) {
                double mid = (lo + hi) / 2.0;
                if (field.solidAt(x, mid, z)) {
                    lo = mid;
                } else {
                    hi = mid;
                }
            }
            top = hi;
        }
        double bottom = by;
        if (!field.solidAt(x, bottom + 1.0e-4, z)) {
            double lo = by;
            double hi = y;
            for (int i = 0; i < 10; i++) {
                double mid = (lo + hi) / 2.0;
                if (field.solidAt(x, mid, z)) {
                    hi = mid;
                } else {
                    lo = mid;
                }
            }
            bottom = lo;
        }
        return new double[]{bx, bottom, bz, bx + 1.0, top, bz + 1.0};
    }

    /** 水平な面の外向き。並びは {@link #faceIndex} と同じ。 */
    private static final double[][] HORIZONTAL_FACES = {{-1, 0, 0}, {1, 0, 0}, {0, 0, -1}, {0, 0, 1}};

    private static int faceIndex(double x, double z) {
        return x < -0.5 ? 0 : x > 0.5 ? 1 : z < -0.5 ? 2 : 3;
    }

    /**
     * ブロックの面（外向き {@code n}）が車の側を向いているか。車の中心ではなく<b>車の大きさぶん
     * （{@link #FACING_MARGIN}）手前</b>まで含める——車の中心が段の面を通り過ぎても、後ろ半分はまだその段の
     * 見えない壁の上にいる。中心で切ったら、そこで壁が消えて後輪が段の面に後ろから引っかかった。
     */
    private static boolean facesCar(double[] box, double[] n, double carX, double carZ) {
        double fx = n[0] < 0 ? box[0] : n[0] > 0 ? box[3] : (box[0] + box[3]) / 2.0;
        double fz = n[2] < 0 ? box[2] : n[2] > 0 ? box[5] : (box[2] + box[5]) / 2.0;
        return (carX - fx) * n[0] + (carZ - fz) * n[2] > -FACING_MARGIN;
    }

    /** マスと面の番号を 1 つの数にまとめる。 */
    private static long cellKey(double x, double y, double z, int tag) {
        return ((long) Math.floor(x) & 0xFFFFFL) << 42 | ((long) Math.floor(y) & 0x3FFFL) << 28
                | ((long) Math.floor(z) & 0xFFFFFL) << 8 | tag;
    }

    /**
     * ブロック {@code box} の面（{@link #HORIZONTAL_FACES} の {@code f} 番）が段の面なら、見えない壁を足す。
     * 同じマスの同じ面は 1 度しか調べない。
     */
    private static void addStep(List<VirtualWall> walls, Map<double[], List<double[]>> stepFaces, Set<Long> tried,
                                double[] box, int f, BlockField field, double carX, double carZ, double carFloor) {
        if (!tried.add(cellKey(box[0], box[1], box[2], f))) {
            return;
        }
        double[] n = HORIZONTAL_FACES[f];
        double high = wallProbe(box, field);
        if (!stepFaceIsOpen(box, n, field, high)) {
            return;
        }
        double[] step = staircaseStep(box, n, field, high);
        if (step == null) {
            return;
        }
        // 形だと分かってから高さを見る（面の前の地面を細かく探すので重い）
        double[] range = wallFace(box, n, field, carFloor);
        if (range == null) {
            return;
        }
        double tx = step[0];
        double tz = step[1];
        double run = step[2];
        double gap = step[3];
        double hn = Math.abs(n[0]) * (box[3] - box[0]) / 2.0 + Math.abs(n[2]) * (box[5] - box[2]) / 2.0;
        double ht = Math.abs(n[2]) * (box[3] - box[0]) / 2.0 + Math.abs(n[0]) * (box[5] - box[2]) / 2.0;
        // 張り出しの角: 段の面の側で、道の側（-t）の縁
        double cx = (box[0] + box[3]) / 2.0 + n[0] * hn - tx * ht;
        double cz = (box[2] + box[5]) / 2.0 + n[2] * hn - tz * ht;
        double ex;
        double ez;
        double nx;
        double nz;
        double[] poly;
        if (gap > 0) {
            // 壁から飛び出した柱: 手前の柱の先端まで。線は壁と平行で、間は 1 マスのへこみ
            ex = cx + n[0] * gap;
            ez = cz + n[2] * gap;
            nx = -tx;
            nz = -tz;
            poly = new double[]{cx, cz, cx + tx, cz + tz, ex + tx, ez + tz, ex, ez};
        } else {
            // 階段: 手前の段の張り出しの角まで。間は段の面と手前の段の横の面に挟まれた三角
            ex = cx + n[0] * run + tx;
            ez = cz + n[2] * run + tz;
            double ox = -tx * run + n[0];
            double oz = -tz * run + n[2];
            double length = Math.hypot(ox, oz);
            nx = ox / length;
            nz = oz / length;
            poly = new double[]{cx, cz, cx + tx, cz + tz, ex, ez};
        }
        // 車がならした線の手前（道の側）にいるものだけ。壁の裏にも同じ形の段があるので、
        // 車の大きさぶんの余裕（facesCar）だけでは、厚さ 1 マスの壁の裏にも見えない壁ができた
        if ((carX - cx) * nx + (carZ - cz) * nz <= -BEHIND_LINE_MARGIN) {
            return;
        }
        // 列のブロック全部を段の面として覚える。上の段の面で正面から止めないように
        double bx = (box[0] + box[3]) / 2.0;
        double bz = (box[2] + box[5]) / 2.0;
        for (double y = range[0] + 0.005; y < range[1]; ) {
            double[] b = field.boxAt(bx, y, bz);
            if (b == null) {
                y += FLOOR_SCAN_STEP;
                continue;
            }
            List<double[]> faces = stepFaces.computeIfAbsent(b, k -> new ArrayList<>(2));
            if (!isStepFace(n, faces)) {
                faces.add(n);
            }
            y = b[4] + 0.005;
        }
        addVirtualWall(walls, new VirtualWall(cx, cz, ex, ez, range[0], range[1], nx, nz, poly));
    }

    /** 同じ線で上下に接している壁があれば、つないで 1 枚にする。 */
    private static void addVirtualWall(List<VirtualWall> walls, VirtualWall wall) {
        for (int i = 0; i < walls.size(); i++) {
            VirtualWall w = walls.get(i);
            if (Math.abs(w.cx() - wall.cx()) > 1.0e-6 || Math.abs(w.cz() - wall.cz()) > 1.0e-6
                    || Math.abs(w.ex() - wall.ex()) > 1.0e-6 || Math.abs(w.ez() - wall.ez()) > 1.0e-6) {
                continue;
            }
            if (Math.abs(w.maxY() - wall.minY()) < 1.0e-6 || Math.abs(w.minY() - wall.maxY()) < 1.0e-6) {
                walls.set(i, new VirtualWall(w.cx(), w.cz(), w.ex(), w.ez(), Math.min(w.minY(), wall.minY()),
                        Math.max(w.maxY(), wall.maxY()), w.nx(), w.nz(), w.poly()));
                return;
            }
        }
        walls.add(wall);
    }

    /**
     * F3+B 用。{@code field} の見えない壁の線分 {@code {x1, z1, x2, z2, 下端, 上端}}。張り出しの角から、
     * 手前の段の張り出しの角（壁から飛び出した柱なら、手前の柱の先端）まで。
     * 当たりと同じもの（{@link #virtualWalls}）を描くので、描いた線がそのまま当たる場所。
     *
     * @param ground 各輪の地面。車のいる高さより上へ立ち上がっていない壁は作らない
     */
    public static List<double[]> staircaseLines(BlockField field, GroundContact ground, double carX, double carZ) {
        List<double[]> out = new ArrayList<>();
        for (VirtualWall w : virtualWalls(field, carX, carZ, carFloor(ground)).walls()) {
            out.add(new double[]{w.cx(), w.cz(), w.ex(), w.ez(), w.minY(), w.maxY()});
        }
        return out;
    }

    /**
     * 見えない壁の端の角を、壁に沿って何マス先まで探すか。車がその線のどこにいても角が見つかるように、
     * 線の長さ（{@link #STAIR_MAX_RUN}・{@link #PILLAR_MAX_GAP}）より 1 マス長く。
     * <b>物理が集める範囲そのものを広げてはいけない</b>——17m 広げたら箱が 20 倍になり、街中で
     * 1 ティックの物理が 0.8ms から 7ms に増えて重くなった。
     */
    private static final int VIRTUAL_WALL_REACH = Math.max(STAIR_MAX_RUN, PILLAR_MAX_GAP) + 1;
    /** 車の側を向いた面とみなす余裕 [m]。車の中心から車体の端まで（全長の半分と車幅）より長く。 */
    private static final double FACING_MARGIN = 4.0;
    /**
     * 車の中心が、ならした線からこれ以上向こう（壁の側）にあれば、その見えない壁は作らない [m]。
     * 車の中心が線を越えるのは、車が壁の向こう側にいるときだけ。
     */
    private static final double BEHIND_LINE_MARGIN = 0.5;

    /**
     * 壁の面なら、見えない壁を立てる高さの範囲 {@code {下端, 上端}}。そうでなければ null。
     *
     * <p><b>壁とは、車の側から 2 ブロック以上立ち上がったもの</b>（{@link #WALL_MIN_HEIGHT}。2026-10-30 に決めた）。
     * 測るのは面の前の地面（車の側）から、積み重なった列のてっぺんまで。roads の道の縁は草地に
     * アスファルト 16 層＋薄い層を載せた 1.06〜1.25 ブロックで、1 ブロックを境目にしていた頃は壁になった。
     * 坂の路面の段・低い塀・道の縁は、どれも 2 ブロックに届かない。</p>
     *
     * <p><b>車より上へ立ち上がっていなければ壁ではない。</b>面の前の地面だけで測ると、車が地表にいても
     * 足元の深さ 2 の穴の側面が「2 ブロックの壁」になり、地中に見えない壁ができた。{@code carFloor} が
     * 面の前の地面より高いときは、そこから測る（車が穴の底にいれば今までどおり壁）。</p>
     *
     * <p><b>列ごとに 1 枚。</b>見えない壁は、列のいちばん下の段（面の前の地面の高さを含むブロック）だけが
     * 作り、範囲は列の下から上まで。ブロック 1 個ずつ作っていた頃は、本物の壁の上に載った薄い層
     * （1/16）が、その厚さだけの細い見えない壁になった（角の位置が下と違うので、つながりもしない）。</p>
     */
    private static double[] wallFace(double[] box, double[] n, BlockField field, double carFloor) {
        double cx = (box[0] + box[3]) / 2.0;
        double cz = (box[2] + box[5]) / 2.0;
        double hn = Math.abs(n[0]) * (box[3] - box[0]) / 2.0 + Math.abs(n[2]) * (box[5] - box[2]) / 2.0;
        double fx = cx + n[0] * (hn + 0.5);
        double fz = cz + n[2] * (hn + 0.5);
        // 面の前の地面を、<b>このブロックの天面から</b>下へ探す。列のてっぺんから探していた頃は、
        // 4 ブロックより高い壁（建物・擁壁）で地面まで届かず、見えない壁がてっぺんから 4 ブロック下より
        // 上にしかできなかった——地面にいる車の高さには壁が無かった
        double floor = Double.NaN;
        for (double y = box[4] - 0.01; y > box[4] - WALL_FLOOR_SCAN; y -= FLOOR_SCAN_STEP) {
            if (field.solidAt(fx, y, fz)) {
                floor = solidTop(field, fx, y, fz);
                break;
            }
        }
        // 前に地面が無い（深い穴の縁）なら車は来ない。地面の高さを含むブロック（列のいちばん下の段）だけが作る
        double base = floor + 0.01;
        if (Double.isNaN(floor) || box[1] >= base || box[4] <= base) {
            return null;
        }
        // 積み重なった壁の天面。集めた範囲の外の段（probeBox）もあるので、上も solidAt に聞いてたどる。
        // 車の高さを覆えば足りるので、地面から WALL_TOP_REACH までで止める
        double top = box[4];
        for (int i = 0; i < 8 && top < floor + WALL_TOP_REACH && field.solidAt(cx, top + 0.01, cz); i++) {
            top = solidTop(field, cx, top + 0.01, cz);
        }
        if (top - Math.max(floor, carFloor) < WALL_MIN_HEIGHT) {
            return null;
        }
        return new double[]{floor, Math.min(top, floor + WALL_TOP_REACH)};
    }

    /**
     * 点 {@code (x, y, z)}（ブロックの中）を含むブロックの天面。集めた範囲の中なら箱の天面そのもの、
     * 外なら {@code solidAt} に聞いて、そのマスの中で二分で詰める（1/1024 ブロックまで）。
     */
    private static double solidTop(BlockField field, double x, double y, double z) {
        double[] box = field.boxAt(x, y, z);
        if (box != null) {
            return box[4];
        }
        double cellTop = Math.floor(y) + 1.0;
        if (field.solidAt(x, cellTop - 1.0e-4, z)) {
            return cellTop;
        }
        double lo = y;
        double hi = cellTop;
        for (int i = 0; i < 10; i++) {
            double mid = (lo + hi) / 2.0;
            if (field.solidAt(x, mid, z)) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        return hi;
    }

    /**
     * 階段状の壁の段の面なら {@code {tx, tz, L, 柱の間}}（手前の段がずれている横の向き、手前の段の長さ、
     * 壁から飛び出した柱なら手前の柱までのマス数。柱でなければ 0）。そうでなければ null。
     * 周りのマスが壁かどうかは {@link #wallAt} で見る（{@code high} は {@link #wallProbe}）。
     *
     * <p><b>壁から飛び出した柱は、手前の柱の先端と結ぶ。</b>柱の手前も壁が続いているので、柱だけを見ると
     * 「段の長さ 8 マスの階段」になり、柱の 8 マス手前から 1 マスせり出す坂の壁ができて、壁に沿って走る車が
     * 道の真ん中へはじき出された（20m/s で 5〜9m、向きが 14〜23 度）。手前の柱の先端と結んだ線は壁と
     * 平行なので、車は柱の面に沿って滑る。間は壁なので、結んでも通れる場所は無くならない。
     * <b>ひとりで立っている柱どうしは結ばない</b>（後ろに壁が続いていないので、ここには来ない）——
     * 柱と柱の間を通れなくなる。</p>
     */
    private static double[] staircaseStep(double[] box, double[] n, BlockField field, double high) {
        if (n[1] != 0) {
            return null;
        }
        double cx = (box[0] + box[3]) / 2.0;
        double cy = (box[1] + box[4]) / 2.0;
        double cz = (box[2] + box[5]) / 2.0;
        // 面までの距離（箱の半分の大きさ）
        double hn = Math.abs(n[0]) * (box[3] - box[0]) / 2.0 + Math.abs(n[2]) * (box[5] - box[2]) / 2.0;
        double ht = Math.abs(n[2]) * (box[3] - box[0]) / 2.0 + Math.abs(n[0]) * (box[5] - box[2]) / 2.0;
        for (double sign : new double[]{1.0, -1.0}) {
            // 面に沿った横の向き。手前の段がこちらへ 1 マスずれていれば階段
            double tx = -n[2] * sign;
            double tz = n[0] * sign;
            // 張り出しの角: 反対側（-t）の横の面が空いていること
            if (wallAt(field, cx - tx * (ht + 0.5), cy, cz - tz * (ht + 0.5), high)) {
                continue;
            }
            // 手前に柱があるか。後ろの壁（t 側）が続いている間に、柱の列（-t 側）にブロックが出てきたら柱
            for (int k = 1; k <= PILLAR_MAX_GAP; k++) {
                double qx = cx + n[0] * (hn + k - 0.5) + tx * (ht + 0.5);
                double qz = cz + n[2] * (hn + k - 0.5) + tz * (ht + 0.5);
                if (!wallAt(field, qx, cy, qz, high)) {
                    break;
                }
                if (wallAt(field, qx - tx, cy, qz - tz, high)) {
                    if (k > 1) {
                        return new double[]{tx, tz, 0, k - 1};
                    }
                    break;
                }
            }
            int run = 0;
            for (int k = 1; k <= STAIR_MAX_RUN; k++) {
                double qx = cx + n[0] * (hn + k - 0.5) + tx * (ht + 0.5);
                double qz = cz + n[2] * (hn + k - 0.5) + tz * (ht + 0.5);
                // 手前の段のマスが壁で、その -t 側（道の側）が空いている
                if (!wallAt(field, qx, cy, qz, high) || wallAt(field, qx - tx, cy, qz - tz, high)) {
                    break;
                }
                run++;
            }
            if (run == 0) {
                continue;
            }
            return new double[]{tx, tz, run, 0};
        }
        return null;
    }

    private boolean insideBody(double[] p, double x, double y, double z, double[][] ax) {
        double dx = p[0] - x;
        double dy = p[1] - y;
        double dz = p[2] - z;
        double f = dx * ax[0][0] + dy * ax[0][1] + dz * ax[0][2];
        double u = dx * ax[1][0] + dy * ax[1][1] + dz * ax[1][2];
        double r = dx * ax[2][0] + dy * ax[2][1] + dz * ax[2][2];
        for (double[] plane : planes) {
            if (plane[0] * f + plane[1] * u + plane[2] * r >= plane[3]) {
                return false;
            }
        }
        return true;
    }

    private static double[] toWorld(double x, double y, double z, double[][] ax, double[] p) {
        return new double[]{
                x + ax[0][0] * p[0] + ax[1][0] * p[1] + ax[2][0] * p[2],
                y + ax[0][1] * p[0] + ax[1][1] * p[1] + ax[2][1] * p[2],
                z + ax[0][2] * p[0] + ax[1][2] * p[1] + ax[2][2] * p[2]};
    }

    private static double[][] boxCorners(double[] b) {
        double[][] out = new double[8][];
        int i = 0;
        for (double xx : new double[]{b[0], b[3]}) {
            for (double yy : new double[]{b[1], b[4]}) {
                for (double zz : new double[]{b[2], b[5]}) {
                    out[i++] = new double[]{xx, yy, zz};
                }
            }
        }
        return out;
    }

    private static double maxProjection(double[][] points, double[] n) {
        double best = -Double.MAX_VALUE;
        for (double[] p : points) {
            best = Math.max(best, dot(n, p));
        }
        return best;
    }

    private static double minProjection(double[][] points, double[] n) {
        double best = Double.MAX_VALUE;
        for (double[] p : points) {
            best = Math.min(best, dot(n, p));
        }
        return best;
    }

    /** ブロックの辺の上の点（角を含む、{@link #SAMPLE} 間隔）。 */
    private static List<double[]> edgePoints(double[] b) {
        List<double[]> out = new ArrayList<>();
        double[] xs = {b[0], b[3]};
        double[] ys = {b[1], b[4]};
        double[] zs = {b[2], b[5]};
        for (double yy : ys) {
            for (double zz : zs) {
                addEdge(out, b[0], yy, zz, b[3], yy, zz);
            }
        }
        for (double xx : xs) {
            for (double zz : zs) {
                addEdge(out, xx, b[1], zz, xx, b[4], zz);
            }
        }
        for (double xx : xs) {
            for (double yy : ys) {
                addEdge(out, xx, yy, b[2], xx, yy, b[5]);
            }
        }
        return out;
    }

    private static void addEdge(List<double[]> out, double x0, double y0, double z0, double x1, double y1, double z1) {
        double length = Math.sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0) + (z1 - z0) * (z1 - z0));
        int steps = Math.max(1, (int) Math.ceil(length / SAMPLE));
        for (int k = 0; k <= steps; k++) {
            double t = (double) k / steps;
            out.add(new double[]{x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, z0 + (z1 - z0) * t});
        }
    }

    // ------------------------------------------------------------------
    // 剛体の計算
    // ------------------------------------------------------------------

    private static double[] pointVelocity(double[] v, double[] w, double[][] rotAxes, double[] arm) {
        double[] out = v.clone();
        for (int a = 0; a < 3; a++) {
            double[] c = cross(rotAxes[a], arm);
            out[0] += w[a] * c[0];
            out[1] += w[a] * c[1];
            out[2] += w[a] * c[2];
        }
        return out;
    }

    private static double effectiveMass(double[] arm, double[] dir, double[][] rotAxes, double[] inertia, double mass) {
        double[] rn = cross(arm, dir);
        double k = 1.0 / mass;
        for (int a = 0; a < 3; a++) {
            double t = dot(rn, rotAxes[a]);
            k += t * t / inertia[a];
        }
        return k;
    }

    private static void applyImpulse(double[] v, double[] w, double[][] rotAxes, double[] inertia, double mass,
                                     double[] arm, double[] impulse) {
        v[0] += impulse[0] / mass;
        v[1] += impulse[1] / mass;
        v[2] += impulse[2] / mass;
        double[] torque = cross(arm, impulse);
        for (int a = 0; a < 3; a++) {
            w[a] += dot(torque, rotAxes[a]) / inertia[a];
        }
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double[] scale(double[] a, double s) {
        return new double[]{a[0] * s, a[1] * s, a[2] * s};
    }
}
