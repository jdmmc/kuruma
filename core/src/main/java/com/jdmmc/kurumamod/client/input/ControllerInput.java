package com.jdmmc.kurumamod.client.input;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.jdmmc.kurumamod.physics.CarInput;
import com.jdmmc.kurumamod.physics.CarPhysics;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * コントローラの読み取りと、割り当ての保存。
 *
 * <p><b>機器を読むのは版の {@code ControllerDevice}</b>（1.20.1・1.21.1 は GLFW、26.3 は SDL3）。
 * どちらも、対応表のある機器は Xbox 系の並びへ正規化し、無い機器は生の軸とボタンへ落とす。
 * <b>軸とボタンの番号は GLFW のゲームパッドの並び</b>（{@link #AXIS_LEFT_X}・{@link #BUTTON_A} など）で、
 * 値の範囲も GLFW と同じ（スティック −1〜1、トリガーは離して −1・引ききって 1）。保存してある割り当て
 * （{@code index}）をどの版でもそのまま使えるように、26.3 の側が SDL の番号から並べ替える。</p>
 *
 * <p><b>つながっている機器を全部読み、割り当てごとに機器を持つ</b>（{@link ControllerBinding#device}）。
 * ハンコン・ペダル・H シフター・サイドブレーキが別々の機器でも、それぞれの操作をそれぞれの機器から読む
 * （BeamNG や Assetto Corsa と同じ考え方）。</p>
 *
 * <p><b>アナログ入力は「0/100 しかない」という前提を崩す。</b>アクセルを微妙に開ける、
 * 舵を少しだけ当てる、といった操作ができるようになるので、トラクションコントロールや
 * 切れ角の上限といった補助の要否は変わってくる。</p>
 *
 * <p><b>割り当ては「ゲームパッド」と「ハンコン」の 2 組を別々に持ち、どちらも同時に生きている</b>（{@link Setup}。
 * 2026-11-19、ユーザーの判断）。両方つないであれば、ハンコンを触ればハンコンで、パッドを触ればパッドで運転できる。
 * いま効いている組（{@link #activeSetup}）は触った方へ切り替わる（{@link #updateActive}）。既定は
 * どちらも未割り当て。H シフターの段とクラッチペダルは、どちらの組が効いていても読む。</p>
 *
 * <p>割り当ては {@code config/kurumamod-controller.json} に保存する（いちばん上の階層がゲームパッド、
 * {@code "wheel"} の中がハンコン）。</p>
 */
public final class ControllerInput {

    private static final String FILE = "kurumamod-controller.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    // GLFW のゲームパッドの並び。割り当ての保存形式（index）がこの番号なので変えないこと
    public static final int AXIS_LEFT_X = 0;
    public static final int AXIS_LEFT_Y = 1;
    public static final int AXIS_RIGHT_X = 2;
    public static final int AXIS_RIGHT_Y = 3;
    public static final int AXIS_LEFT_TRIGGER = 4;
    public static final int AXIS_RIGHT_TRIGGER = 5;
    public static final int BUTTON_A = 0;
    public static final int BUTTON_B = 1;
    public static final int BUTTON_X = 2;
    public static final int BUTTON_Y = 3;
    public static final int BUTTON_LEFT_BUMPER = 4;
    public static final int BUTTON_RIGHT_BUMPER = 5;
    public static final int BUTTON_BACK = 6;
    public static final int BUTTON_START = 7;
    public static final int BUTTON_GUIDE = 8;
    public static final int BUTTON_LEFT_THUMB = 9;
    public static final int BUTTON_RIGHT_THUMB = 10;
    public static final int BUTTON_DPAD_UP = 11;
    public static final int BUTTON_DPAD_RIGHT = 12;
    public static final int BUTTON_DPAD_DOWN = 13;
    public static final int BUTTON_DPAD_LEFT = 14;

    /**
     * 機器を読むもの。版が {@link #setDevice} で置く。<b>つながっている機器を全部読む。</b>
     *
     * <p>{@link #poll()} は<b>例外を投げないこと</b>（ネイティブが読めない環境でも運転は続けられるべきなので、
     * 機器の側で「つながっていない」に倒す）。</p>
     */
    public interface Device {
        /** 毎ティック呼ぶ。接続を探し、全部の機器の軸とボタンを読み込む。 */
        void poll();

        /** 読み取った機器。並びは OS が振った番号の順。つながっていなければ空。 */
        List<Reading> readings();

        /**
         * その機器の軸を<b>いま</b>読み直す（{@link Reading#axes} と同じ並び・同じ範囲）。フォースフィードバックが
         * 毎フレーム、手元のハンドルの位置を知るのに使う（{@link #poll()} は 1 秒に 20 回なので、その間の動きが見えない）。
         * 接続は探さない。読めない（GLFW で読んでいる・抜かれた）なら null。例外は投げないこと。
         *
         * @param nativeId {@link Reading#nativeId}
         */
        default float[] axesNow(int nativeId) {
            return null;
        }
    }

    /**
     * 機器 1 台を読んだもの（版が作る）。
     *
     * @param guid    SDL 形式の GUID（16 進 32 文字。GLFW の {@code glfwGetJoystickGUID} も同じ形式）。読めなければ null
     * @param name    機器の名前
     * @param gamepad 対応表で Xbox 系の並びへ正規化したか（false なら生の軸とボタン）
     * @param wheel   ハンコンらしいか。<b>推測</b>で、割り当てたときの最初の値にしか使わない（画面で直せる）。
     *                SDL3 は機器の種類（{@code SDL_JOYSTICK_TYPE_WHEEL}）、GLFW は種類を返さないので対応表に無いか
     * @param nativeId 版が機器を引き直すための番号（SDL の ID・GLFW の joystick 番号）。フォースフィードバックで使う
     * @param axes    軸（正規化したなら GLFW のゲームパッドの並び）
     * @param buttons ボタン
     */
    public record Reading(String guid, String name, boolean gamepad, boolean wheel, int nativeId,
                          float[] axes, boolean[] buttons) {
    }

    /**
     * つながっている機器 1 台。
     *
     * @param id 割り当てに保存する名前（{@link #deviceKey} ＋ {@code #} ＋ 同じ機種の何台目か）
     */
    public record Pad(String id, String name, boolean gamepad, boolean wheel, int nativeId,
                      float[] axes, boolean[] buttons) {
    }

    private static Device device;
    private static Path configDir;

    /** 機器の読み方と、割り当てを置く {@code config/} を決める。クライアントの起動時に 1 回。 */
    public static void setDevice(Device reader, Path dir) {
        device = reader;
        configDir = dir;
    }

    /** 割り当ての組。J の画面のいちばん上のタブ。 */
    public enum Setup {
        /** ゲームパッド。既定は未割り当て。 */
        PAD,
        /** ハンコン。既定は未割り当て。ハンドルは手元の角度のまま使い（直結）、回転角・FFB が効く。 */
        WHEEL
    }

    private static final Map<Setup, Map<ControllerAction, ControllerBinding>> PROFILES = new EnumMap<>(Setup.class);

    static {
        for (Setup setup : Setup.values()) {
            PROFILES.put(setup, new EnumMap<>(ControllerAction.class));
        }
    }

    private static boolean loaded;
    /** いま運転に効いている組。触った方へ切り替わる（{@link #updateActive}）。 */
    private static Setup active = Setup.PAD;
    /** 組ごとの、前のティックのハンドルの値（動いたかを見る）。 */
    private static final double[] LAST_STEER = new double[Setup.values().length];
    /** ハンドルが 1 ティックでこれだけ動いたら「触った」と見る。置いたままのハンコンが切れた位置にあっても触ったとしない。 */
    private static final double STEER_MOVED = 0.005;

    private static boolean enabled = true;

    // フォースフィードバックの設定（ForceFeedback が読む）。強さの既定は控えめにしておく
    private static boolean feedbackEnabled = true;
    private static double feedbackStrength = 0.3;
    private static boolean feedbackInvert;
    /** キャスター（戻す力）の倍率。0〜{@link #FEEDBACK_CASTER_MAX}、1 で既定。 */
    private static double feedbackCaster = 1.0;
    /** ダンパー（ハンドルが回る速さに逆らう力）の強さ（0〜1）。 */
    private static double feedbackDamper = ControllerInput.FEEDBACK_DAMPER_DEFAULT;
    /** 限界の重さ（0〜1）。前輪がグリップの上限に近づくほど足す力。 */
    private static double feedbackLimitBuild;
    /** 最小加重（機器の最大に対する割合）。0〜{@link #FEEDBACK_MINIMUM_FORCE_MAX}。 */
    private static double feedbackMinimumForce;
    /** 縁石エフェクトの強さ（0〜1）。 */
    private static double feedbackKerb = ControllerInput.FEEDBACK_KERB_DEFAULT;
    /** スリップエフェクトの強さ（0〜1）。既定 0。 */
    private static double feedbackSlip;
    /** 衝突エフェクトの強さ（0〜1）。 */
    private static double feedbackImpact = ControllerInput.FEEDBACK_IMPACT_DEFAULT;
    /** ロードエフェクトの強さ（0〜1）。 */
    private static double feedbackRoad = ControllerInput.FEEDBACK_ROAD_DEFAULT;
    /** ロードエフェクト（FFB・振動の両方）の上りの段の閾値 [1/16 ブロック]。これより低い段は無視する。 */
    private static int stepThreshold = ControllerInput.ROAD_THRESHOLD_DEFAULT;
    /** 同じく着地の閾値 [1/16 ブロック]。この高さから落ちたより遅い着地は無視する。 */
    private static int landingThreshold = ControllerInput.ROAD_THRESHOLD_DEFAULT;
    // パッドの振動の設定（Rumble が読む）
    private static boolean rumbleEnabled = true;
    /** 振動の種類ごとの有効・強さ（0〜1。モーターの最大に対する割合）。 */
    private static final Map<Rumble.Kind, Boolean> RUMBLE_KIND_ENABLED = new EnumMap<>(Rumble.Kind.class);
    private static final Map<Rumble.Kind, Double> RUMBLE_KIND_STRENGTH = new EnumMap<>(Rumble.Kind.class);

    /** 読み取った機器。割り当て画面でも使う */
    private static List<Pad> pads = List.of();

    // 押した瞬間を取るための前回の状態
    private static final Map<ControllerAction, Boolean> PRESSED =
            new EnumMap<>(ControllerAction.class);

    private ControllerInput() {
    }

    // ------------------------------------------------------------------
    // 割り当て
    // ------------------------------------------------------------------

    /**
     * その組の既定の割り当て。<b>どちらの組も未割り当て</b>（2026-11-19、ユーザーの判断。以前はゲームパッドだけ
     * Xbox 系の配置＝{@link ControllerAction#defaultBinding} が入っていた）。保存済みのファイルに残っている
     * 機器を持たない割り当て（以前の既定）は、今までどおりゲームパッドとして認識された最初の機器に当たる。
     */
    private static ControllerBinding defaultOf(Setup setup, ControllerAction action) {
        return ControllerBinding.UNBOUND;
    }

    /** その組の割り当て。 */
    public static ControllerBinding binding(Setup setup, ControllerAction action) {
        load();
        return PROFILES.get(setup).getOrDefault(action, defaultOf(setup, action));
    }

    /** いま効いている組（{@link #activeSetup}）の割り当て。 */
    public static ControllerBinding binding(ControllerAction action) {
        return binding(active, action);
    }

    public static void bind(Setup setup, ControllerAction action, ControllerBinding binding) {
        load();
        PROFILES.get(setup).put(action, binding);
        save();
    }

    /**
     * その組の割り当てを既定（未割り当て）に戻す。
     * <b>もう一方の組には触らない。</b>
     *
     * @param actions 戻す操作（J の画面で見ているページのもの）
     */
    public static void resetBindings(Setup setup, java.util.Collection<ControllerAction> actions) {
        load();
        for (ControllerAction action : actions) {
            PROFILES.get(setup).put(action, defaultOf(setup, action));
        }
        save();
    }

    /** このティックに読んだ入力で、割り当てた操作を触っていたか（{@link #touchedThisTick()}）。 */
    private static boolean touchedThisTick;

    /**
     * このティックに、割り当てた操作（ペダル・ボタン・ハンドルの動き）を触っていたか。
     *
     * <p>版がこれを見て、Minecraft に「操作があった」と知らせる。26.3 の本体はキーボードとマウスしか操作と
     * 数えず、パッドやハンコンだけで 1 分走ると放置中と見て 30fps に落とす（「非アクティブ時の FPS 制限」が AFK のとき）。
     * つないでいるだけで触っていない機器は数えない——置いてあるパッドのせいで放置の制限が効かなくなるので。</p>
     */
    public static boolean touchedThisTick() {
        return touchedThisTick;
    }

    /** いま運転に効いている組。 */
    public static Setup activeSetup() {
        return active;
    }

    /**
     * 効いている組を、触った方へ切り替える。毎ティック、機器を読んだあと。
     *
     * <ul>
     *   <li>効いている組のハンドルの機器がつながっておらず、もう一方はつながっている → もう一方へ</li>
     *   <li>もう一方を触っていて、効いている組は触っていない → もう一方へ</li>
     * </ul>
     * <p>「触っている」は、ペダル・ボタンが効いているか、ハンドルが動いたか（{@link #STEER_MOVED}）。ハンドルの位置では
     * 見ない——切れた位置で置いてあるハンコンが、パッドで運転している間ずっと「触っている」ことになるため。
     * どちらも触っていなければそのまま。</p>
     */
    private static void updateActive() {
        Setup other = active == Setup.PAD ? Setup.WHEEL : Setup.PAD;
        boolean activeTouched = touched(active);
        boolean otherTouched = touched(other);
        touchedThisTick = activeTouched || otherTouched;
        boolean activeUsable = padOf(binding(active, ControllerAction.STEER)) != null;
        boolean otherUsable = padOf(binding(other, ControllerAction.STEER)) != null;
        // ハンドルを割り当てていない・つながっていない組へは切り替えない（外した直後の値の変化を「触った」と見ないように）
        if (otherUsable && (!activeUsable || (otherTouched && !activeTouched))) {
            active = other;
            // 押した瞬間を取る状態は組ごとではないので、切り替わりで変速が 1 回入らないように今の状態で埋める
            for (ControllerAction action : ControllerAction.values()) {
                PRESSED.put(action, value(action) > CarInput.AXIS_THRESHOLD);
            }
        }
    }

    /** その組を触っているか。H シフターの段は見ない（入れている間ずっと押されている）。前のハンドルの値を更新する。 */
    private static boolean touched(Setup setup) {
        boolean result = false;
        for (ControllerAction action : ControllerAction.values()) {
            if (action.isGear()) {
                continue;
            }
            double value = value(setup, action);
            if (action == ControllerAction.STEER) {
                result |= Math.abs(value - LAST_STEER[setup.ordinal()]) > STEER_MOVED;
                LAST_STEER[setup.ordinal()] = value;
            } else {
                result |= Math.abs(value) > CarInput.AXIS_THRESHOLD;
            }
        }
        return result;
    }

    /** ハンコンの組のハンドルが軸に割り当ててあるか（ボタンに割り当てたハンドルは位置を持たないので直結にできない）。 */
    public static boolean wheelSteerBound() {
        return binding(Setup.WHEEL, ControllerAction.STEER).type() == ControllerBinding.Type.AXIS;
    }

    /**
     * H シフターの段・クラッチのように、効いている組に関係なく読む操作の割り当て。
     * ハンコンの組のものが機器につながっていればそれ、なければゲームパッドの組のもの。
     */
    private static ControllerBinding sharedBinding(ControllerAction action) {
        ControllerBinding wheel = binding(Setup.WHEEL, action);
        return padOf(wheel) != null ? wheel : binding(Setup.PAD, action);
    }

    public static boolean isEnabled() {
        load();
        return enabled;
    }

    public static void setEnabled(boolean value) {
        load();
        enabled = value;
        save();
    }

    /** フォースフィードバックを出すか。 */
    public static boolean feedbackEnabled() {
        load();
        return feedbackEnabled;
    }

    public static void setFeedbackEnabled(boolean value) {
        load();
        feedbackEnabled = value;
        save();
    }

    /** フォースフィードバックの強さ（0〜1。機器が出せる最大に対する割合の上限）。 */
    public static double feedbackStrength() {
        load();
        return feedbackStrength;
    }

    public static void setFeedbackStrength(double value) {
        load();
        feedbackStrength = clampStrength(value);
        save();
    }

    /** フォースフィードバックの向きを裏返すか（機器やドライバーで向きが逆に出るとき）。 */
    public static boolean feedbackInvert() {
        load();
        return feedbackInvert;
    }

    public static void setFeedbackInvert(boolean value) {
        load();
        feedbackInvert = value;
        save();
    }

    /** キャスター（戻す力）の倍率の上限。これより上は滑ったときの力が上限に張り付く（3 倍で張り付いた）。 */
    public static final double FEEDBACK_CASTER_MAX = 2.0;

    /**
     * フォースフィードバックの「戻す力」（キャスター。{@code SteeringTorque} のメカニカルトレールの倍率）。1 で既定。
     * 上げると、滑ってもカウンター側へ回る力が残り、限界の手前で軽くなる差は小さくなる。全体の重さは「強さ」で決める。
     */
    public static double feedbackCaster() {
        load();
        return feedbackCaster;
    }

    public static void setFeedbackCaster(double value) {
        load();
        feedbackCaster = clampCaster(value);
        save();
    }

    /** ダンパーの既定。手を離したハンドルが、どの種類のハンコンでも往復せずに落ち着く強さ（{@code docs/input.md}）。 */
    public static final double FEEDBACK_DAMPER_DEFAULT = 0.3;

    /**
     * ダンパーの強さ（0〜1）。ハンドルが回る速さに逆らう力で、実車のステアリングの摩擦・パワステの抵抗・タイヤの
     * ジャイロにあたる。0 だと、戻す力で回ったハンドルが行き過ぎて往復する（内部の摩擦が少ない DD で目立つ）。
     */
    public static double feedbackDamper() {
        load();
        return feedbackDamper;
    }

    public static void setFeedbackDamper(double value) {
        load();
        feedbackDamper = clamp01(value, FEEDBACK_DAMPER_DEFAULT);
        save();
    }

    /**
     * 限界の重さ（0〜1）。グリップで曲がっているとき、前輪がグリップの上限に近づくほどハンドルを重くする
     * （{@code SteeringTorque}）。素の手応えは限界の手前で最大になってから軽くなるので、限界がどこかを「軽くなり始め」で
     * 読むことになる。これを上げると限界まで重くなり続け、越えたところで抜ける。0 で素のまま。
     */
    public static double feedbackLimitBuild() {
        load();
        return feedbackLimitBuild;
    }

    public static void setFeedbackLimitBuild(double value) {
        load();
        feedbackLimitBuild = clamp01(value, 0.0);
        save();
    }

    /** 最小加重の上限。これより上は直進中のカタつきが強すぎる。 */
    public static final double FEEDBACK_MINIMUM_FORCE_MAX = 0.2;
    /** 縁石エフェクトの既定（パッドの振動の縁石と同じ）。 */
    public static final double FEEDBACK_KERB_DEFAULT = 0.3;

    /**
     * 最小加重（AC の Minimum force）。0 でない力に履かせる下駄で、機器の最大に対する割合。
     * 弱い力が内部の摩擦に負けて手に届かないハンコン（ベルト・ギア式）向け。
     */
    public static double feedbackMinimumForce() {
        load();
        return feedbackMinimumForce;
    }

    public static void setFeedbackMinimumForce(double value) {
        load();
        feedbackMinimumForce = clampMinimumForce(value);
        save();
    }

    private static double clampMinimumForce(double value) {
        return Double.isFinite(value) ? Math.max(0.0, Math.min(FEEDBACK_MINIMUM_FORCE_MAX, value)) : 0.0;
    }

    /** 縁石エフェクト（AC の Kerb effect）の強さ（0〜1）。 */
    public static double feedbackKerb() {
        load();
        return feedbackKerb;
    }

    public static void setFeedbackKerb(double value) {
        load();
        feedbackKerb = Double.isFinite(value) ? Math.max(0.0, Math.min(1.0, value)) : FEEDBACK_KERB_DEFAULT;
        save();
    }

    /** 衝突エフェクトの既定（パッドの振動の衝突と同じ）。 */
    public static final double FEEDBACK_IMPACT_DEFAULT = 0.6;

    /** 衝突エフェクトの強さ（0〜1）。 */
    public static double feedbackImpact() {
        load();
        return feedbackImpact;
    }

    public static void setFeedbackImpact(double value) {
        load();
        feedbackImpact = clamp01(value, FEEDBACK_IMPACT_DEFAULT);
        save();
    }

    /** ロードエフェクトの既定（パッドの振動の段差と同じ）。 */
    public static final double FEEDBACK_ROAD_DEFAULT = 0.4;

    /** ロードエフェクト（段差を越えた一打ち）の強さ（0〜1）。 */
    public static double feedbackRoad() {
        load();
        return feedbackRoad;
    }

    public static void setFeedbackRoad(double value) {
        load();
        feedbackRoad = clamp01(value, FEEDBACK_ROAD_DEFAULT);
        save();
    }

    /**
     * ロードエフェクトの閾値の既定・上限 [1/16 ブロック]（上り・着地とも）。既定は 3/16——1/16 の層のブロックの坂や、
     * 土の道（15/16）の境目の 1/16 では震えず、2/16 でも震えない。着地は段を 1 つ降りただけ（落ちる速さ 1.9 m/s 未満）では震えない。
     */
    public static final int ROAD_THRESHOLD_DEFAULT = 3;
    public static final int ROAD_THRESHOLD_MAX = 16;

    /** ロードエフェクトの上りの段の閾値 [1/16 ブロック]（1〜{@link #ROAD_THRESHOLD_MAX}）。FFB と振動で共通。 */
    public static int stepThreshold() {
        load();
        return stepThreshold;
    }

    public static void setStepThreshold(int sixteenths) {
        load();
        stepThreshold = clampRoadThreshold(sixteenths);
        save();
    }

    /**
     * ロードエフェクトの着地の閾値 [1/16 ブロック]（1〜{@link #ROAD_THRESHOLD_MAX}）。この高さから落ちたのと同じ速さより
     * 遅い着地は無視する。FFB と振動で共通。
     */
    public static int landingThreshold() {
        load();
        return landingThreshold;
    }

    public static void setLandingThreshold(int sixteenths) {
        load();
        landingThreshold = clampRoadThreshold(sixteenths);
        save();
    }

    private static int clampRoadThreshold(int sixteenths) {
        return Math.max(1, Math.min(ROAD_THRESHOLD_MAX, sixteenths));
    }

    /** フォースフィードバックの設定をすべて既定に戻す（J の FFB のページの「既定に戻す」）。 */
    public static void resetFeedback() {
        load();
        feedbackEnabled = true;
        feedbackStrength = 0.3;
        feedbackInvert = false;
        feedbackCaster = 1.0;
        feedbackDamper = FEEDBACK_DAMPER_DEFAULT;
        feedbackLimitBuild = 0.0;
        feedbackMinimumForce = 0.0;
        feedbackKerb = FEEDBACK_KERB_DEFAULT;
        feedbackSlip = 0.0;
        feedbackImpact = FEEDBACK_IMPACT_DEFAULT;
        feedbackRoad = FEEDBACK_ROAD_DEFAULT;
        stepThreshold = ROAD_THRESHOLD_DEFAULT;
        landingThreshold = ROAD_THRESHOLD_DEFAULT;
        save();
    }

    /** 振動の設定をすべて既定に戻す（J の振動のページの「既定に戻す」）。 */
    public static void resetRumble() {
        load();
        rumbleEnabled = true;
        RUMBLE_KIND_ENABLED.clear();
        RUMBLE_KIND_STRENGTH.clear();
        stepThreshold = ROAD_THRESHOLD_DEFAULT;
        landingThreshold = ROAD_THRESHOLD_DEFAULT;
        save();
    }

    /** スリップエフェクト（AC の Slip effect）の強さ（0〜1）。 */
    public static double feedbackSlip() {
        load();
        return feedbackSlip;
    }

    public static void setFeedbackSlip(double value) {
        load();
        feedbackSlip = clamp01(value, 0.0);
        save();
    }

    private static double clamp01(double value, double fallback) {
        return Double.isFinite(value) ? Math.max(0.0, Math.min(1.0, value)) : fallback;
    }

    private static double clampCaster(double value) {
        return Double.isFinite(value) ? Math.max(0.0, Math.min(FEEDBACK_CASTER_MAX, value)) : 1.0;
    }

    /** パッドを振動させるか。 */
    public static boolean rumbleEnabled() {
        load();
        return rumbleEnabled;
    }

    public static void setRumbleEnabled(boolean value) {
        load();
        rumbleEnabled = value;
        save();
    }

    /** その種類の振動を出すか。 */
    public static boolean rumbleEnabled(Rumble.Kind kind) {
        load();
        return RUMBLE_KIND_ENABLED.getOrDefault(kind, true);
    }

    public static void setRumbleEnabled(Rumble.Kind kind, boolean value) {
        load();
        RUMBLE_KIND_ENABLED.put(kind, value);
        save();
    }

    /** その種類の振動の強さ（0〜1。モーターの最大に対する割合）。 */
    public static double rumbleStrength(Rumble.Kind kind) {
        load();
        return RUMBLE_KIND_STRENGTH.getOrDefault(kind, kind.defaultStrength());
    }

    public static void setRumbleStrength(Rumble.Kind kind, double value) {
        load();
        RUMBLE_KIND_STRENGTH.put(kind, Double.isFinite(value) ? Math.max(0.0, Math.min(1.0, value)) : kind.defaultStrength());
        save();
    }

    private static double clampStrength(double value) {
        return Double.isFinite(value) ? Math.max(0.0, Math.min(1.0, value)) : 0.3;
    }

    private static Path file() {
        return configDir.resolve(FILE);
    }

    private static void load() {
        if (loaded || configDir == null) {
            return;
        }
        loaded = true;
        for (Setup setup : Setup.values()) {
            for (ControllerAction action : ControllerAction.values()) {
                PROFILES.get(setup).put(action, defaultOf(setup, action));
            }
        }
        Path path = file();
        if (!Files.isRegularFile(path)) {
            return;
        }
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            JsonObject root = GSON.fromJson(reader, JsonObject.class);
            if (root == null) {
                return;
            }
            if (root.has("enabled")) {
                enabled = root.get("enabled").getAsBoolean();
            }
            if (root.has("force_feedback")) {
                JsonObject ffb = root.getAsJsonObject("force_feedback");
                if (ffb.has("enabled")) {
                    feedbackEnabled = ffb.get("enabled").getAsBoolean();
                }
                if (ffb.has("strength")) {
                    feedbackStrength = clampStrength(ffb.get("strength").getAsDouble());
                }
                if (ffb.has("invert")) {
                    feedbackInvert = ffb.get("invert").getAsBoolean();
                }
                if (ffb.has("caster")) {
                    feedbackCaster = clampCaster(ffb.get("caster").getAsDouble());
                }
                if (ffb.has("damper")) {
                    feedbackDamper = clamp01(ffb.get("damper").getAsDouble(), FEEDBACK_DAMPER_DEFAULT);
                }
                if (ffb.has("limit_build")) {
                    feedbackLimitBuild = clamp01(ffb.get("limit_build").getAsDouble(), 0.0);
                }
                if (ffb.has("minimum_force")) {
                    feedbackMinimumForce = clampMinimumForce(ffb.get("minimum_force").getAsDouble());
                }
                if (ffb.has("kerb")) {
                    double kerb = ffb.get("kerb").getAsDouble();
                    feedbackKerb = Double.isFinite(kerb) ? Math.max(0.0, Math.min(1.0, kerb)) : FEEDBACK_KERB_DEFAULT;
                }
                if (ffb.has("slip")) {
                    feedbackSlip = clamp01(ffb.get("slip").getAsDouble(), 0.0);
                }
                if (ffb.has("impact")) {
                    feedbackImpact = clamp01(ffb.get("impact").getAsDouble(), FEEDBACK_IMPACT_DEFAULT);
                }
                if (ffb.has("road")) {
                    feedbackRoad = clamp01(ffb.get("road").getAsDouble(), FEEDBACK_ROAD_DEFAULT);
                }
            }
            if (root.has("rumble")) {
                JsonObject rumble = root.getAsJsonObject("rumble");
                if (rumble.has("enabled")) {
                    rumbleEnabled = rumble.get("enabled").getAsBoolean();
                }
                for (Rumble.Kind kind : Rumble.Kind.values()) {
                    if (!rumble.has(kind.key()) || !rumble.get(kind.key()).isJsonObject()) {
                        continue;
                    }
                    JsonObject each = rumble.getAsJsonObject(kind.key());
                    if (each.has("enabled")) {
                        RUMBLE_KIND_ENABLED.put(kind, each.get("enabled").getAsBoolean());
                    }
                    if (each.has("strength")) {
                        double value = each.get("strength").getAsDouble();
                        RUMBLE_KIND_STRENGTH.put(kind, Double.isFinite(value)
                                ? Math.max(0.0, Math.min(1.0, value)) : kind.defaultStrength());
                    }
                }
            }
            if (root.has("step_threshold")) {
                stepThreshold = clampRoadThreshold(root.get("step_threshold").getAsInt());
            }
            if (root.has("landing_threshold")) {
                landingThreshold = clampRoadThreshold(root.get("landing_threshold").getAsInt());
            }
            if (root.has("wheel_rotation")) {
                wheelRotation = clampRotation(root.get("wheel_rotation").getAsInt());
            }
            if (root.has("clutch_bite")) {
                clutchBite = clamp01(root.get("clutch_bite").getAsDouble(), CarPhysics.DEFAULT_CLUTCH_BITE);
            }
            if (root.has("clutch_bite_width")) {
                clutchBiteWidth = clampBiteWidth(root.get("clutch_bite_width").getAsDouble());
            }
            CarPhysics.setClutchBite(clutchBite, clutchBiteWidth);
            readBindings(root, PROFILES.get(Setup.PAD));
            if (root.has("wheel") && root.get("wheel").isJsonObject()) {
                readBindings(root.getAsJsonObject("wheel"), PROFILES.get(Setup.WHEEL));
            } else {
                migrateSingleSet(root);
            }
        } catch (IOException | RuntimeException e) {
            // 壊れていても運転はできるべきなので、既定の割り当てのまま進む
        }
    }

    /** 操作ごとの割り当てを読む（ある分だけ上書きする）。 */
    private static void readBindings(JsonObject from, Map<ControllerAction, ControllerBinding> into) {
        for (ControllerAction action : ControllerAction.values()) {
            if (!from.has(action.key()) || !from.get(action.key()).isJsonObject()) {
                continue;
            }
            JsonObject entry = from.getAsJsonObject(action.key());
            // device が無いのは機器を覚える前の割り当て。最初の機器から読み、遊びもその頃の一律の値
            into.put(action, new ControllerBinding(
                    ControllerBinding.Type.valueOf(entry.get("type").getAsString()),
                    entry.get("index").getAsInt(),
                    entry.has("invert") && entry.get("invert").getAsBoolean(),
                    entry.has("full") && entry.get("full").getAsBoolean(),
                    string(entry, "device"),
                    string(entry, "device_name"),
                    entry.has("deadzone") ? entry.get("deadzone").getAsDouble()
                            : ControllerBinding.GAMEPAD_DEADZONE,
                    entry.has("wheel") && entry.get("wheel").getAsBoolean()));
        }
    }

    /**
     * 割り当てが 1 組だった頃のファイル（{@code "wheel"} の組が無い）。ハンドルが「ハンコン（直結）」だったなら、
     * 機器を覚えている割り当てはハンコンの組へ移し、ゲームパッドの組のその操作は既定に戻す。
     * パッドだったならそのまま（ハンコンの組は未割り当て）。
     */
    private static void migrateSingleSet(JsonObject root) {
        Map<ControllerAction, ControllerBinding> pad = PROFILES.get(Setup.PAD);
        ControllerBinding steer = pad.get(ControllerAction.STEER);
        boolean wheel = root.has("setup") ? "wheel".equals(root.get("setup").getAsString())
                : steer.type() == ControllerBinding.Type.AXIS && steer.wheel();
        if (!wheel) {
            return;
        }
        for (ControllerAction action : ControllerAction.values()) {
            ControllerBinding binding = pad.get(action);
            if (binding.isBound() && binding.device() != null) {
                PROFILES.get(Setup.WHEEL).put(action, binding);
                pad.put(action, defaultOf(Setup.PAD, action));
            }
        }
    }

    private static String string(JsonObject entry, String key) {
        return entry.has(key) && !entry.get(key).isJsonNull() ? entry.get(key).getAsString() : null;
    }

    private static void save() {
        if (configDir == null) {
            return;
        }
        JsonObject root = new JsonObject();
        root.addProperty("enabled", enabled);
        JsonObject ffb = new JsonObject();
        ffb.addProperty("enabled", feedbackEnabled);
        ffb.addProperty("strength", feedbackStrength);
        ffb.addProperty("invert", feedbackInvert);
        ffb.addProperty("caster", feedbackCaster);
        ffb.addProperty("damper", feedbackDamper);
        ffb.addProperty("limit_build", feedbackLimitBuild);
        ffb.addProperty("minimum_force", feedbackMinimumForce);
        ffb.addProperty("kerb", feedbackKerb);
        ffb.addProperty("slip", feedbackSlip);
        ffb.addProperty("impact", feedbackImpact);
        ffb.addProperty("road", feedbackRoad);
        root.add("force_feedback", ffb);
        JsonObject rumble = new JsonObject();
        rumble.addProperty("enabled", rumbleEnabled);
        for (Rumble.Kind kind : Rumble.Kind.values()) {
            JsonObject each = new JsonObject();
            each.addProperty("enabled", RUMBLE_KIND_ENABLED.getOrDefault(kind, true));
            each.addProperty("strength", RUMBLE_KIND_STRENGTH.getOrDefault(kind, kind.defaultStrength()));
            rumble.add(kind.key(), each);
        }
        root.add("rumble", rumble);
        // ロードエフェクトの閾値（上り・着地）は FFB と振動で共通なので、いちばん上に置く（1/16 ブロック単位）
        root.addProperty("step_threshold", stepThreshold);
        root.addProperty("landing_threshold", landingThreshold);
        root.addProperty("wheel_rotation", wheelRotation);
        root.addProperty("clutch_bite", clutchBite);
        root.addProperty("clutch_bite_width", clutchBiteWidth);
        // いちばん上の階層がゲームパッド（割り当てが 1 組だった頃と同じ場所）、"wheel" の中がハンコン
        writeBindings(root, PROFILES.get(Setup.PAD));
        JsonObject wheel = new JsonObject();
        writeBindings(wheel, PROFILES.get(Setup.WHEEL));
        root.add("wheel", wheel);
        try {
            Files.createDirectories(file().getParent());
            try (Writer writer = Files.newBufferedWriter(file(), StandardCharsets.UTF_8)) {
                GSON.toJson(root, writer);
            }
        } catch (IOException e) {
            // 保存できなくても走れる方を優先する
        }
    }

    private static void writeBindings(JsonObject into, Map<ControllerAction, ControllerBinding> from) {
        for (Map.Entry<ControllerAction, ControllerBinding> entry : from.entrySet()) {
            ControllerBinding binding = entry.getValue();
            JsonObject object = new JsonObject();
            object.addProperty("type", binding.type().name());
            object.addProperty("index", binding.index());
            object.addProperty("invert", binding.invert());
            object.addProperty("full", binding.fullAxis());
            if (binding.device() != null) {
                object.addProperty("device", binding.device());
                object.addProperty("device_name", binding.deviceName());
            }
            object.addProperty("deadzone", binding.deadzone());
            object.addProperty("wheel", binding.wheel());
            into.add(entry.getKey().key(), object);
        }
    }

    // ------------------------------------------------------------------
    // 読み取り
    // ------------------------------------------------------------------

    /**
     * 毎ティック呼ぶ。接続を探し、全部の機器の軸とボタンを読み込む（{@link Device#poll}）。
     *
     * <p>ここで何が起きても運転は続けられるべきなので、例外は握りつぶして
     * 「コントローラ無し」に倒す。</p>
     */
    public static void poll() {
        load();
        try {
            if (device != null) {
                device.poll();
                pads = identify(device.readings());
                updateActive();
                return;
            }
        } catch (RuntimeException | LinkageError e) {
            // 機器の側で倒しきれなかったとき
        }
        pads = List.of();
        touchedThisTick = false;
    }

    /** 読み取ったものに id を振る。同じ機種が 2 台あれば、OS の番号の順に {@code #0}・{@code #1}。 */
    private static List<Pad> identify(List<Reading> readings) {
        if (readings == null || readings.isEmpty()) {
            return List.of();
        }
        List<Pad> result = new ArrayList<>(readings.size());
        Map<String, Integer> seen = new HashMap<>();
        for (Reading reading : readings) {
            String key = deviceKey(reading.guid(), reading.name());
            int nth = seen.merge(key, 1, Integer::sum) - 1;
            result.add(new Pad(key + "#" + nth, reading.name() == null ? key : reading.name(),
                    reading.gamepad(), reading.wheel(), reading.nativeId(), reading.axes(), reading.buttons()));
        }
        return List.copyOf(result);
    }

    /**
     * 機器の id の頭。<b>GUID から USB の vendor と product を取り出して {@code vvvv:pppp} にする。</b>
     *
     * <p>GUID をそのまま使わないのは、SDL3（26.3）は GUID の 3〜4 バイト目に名前の CRC を入れ、
     * GLFW（1.20.1・1.21.1）は 0 にしているため。同じ機器でも版で GUID が変わり、保存した割り当てが
     * 版をまたいで合わなくなる。vendor（5〜6 バイト目）と product（9〜10 バイト目）はどちらも同じ位置に
     * リトルエンディアンで入っている。vendor が 0 の機器（USB の ID を持たない）だけ GUID のまま使う。</p>
     */
    static String deviceKey(String guid, String name) {
        if (guid != null && guid.length() >= 20) {
            String g = guid.toLowerCase(Locale.ROOT);
            String vendor = g.substring(10, 12) + g.substring(8, 10);
            String product = g.substring(18, 20) + g.substring(16, 18);
            if (!vendor.equals("0000")) {
                return vendor + ":" + product;
            }
            return g;
        }
        return name == null ? "unknown" : name;
    }

    public static boolean isConnected() {
        return !pads.isEmpty();
    }

    /** つながっている機器。 */
    public static List<Pad> pads() {
        return pads;
    }

    /**
     * 割り当ての機器。つながっていなければ null。
     *
     * <p>id で探し、見つからなければ<b>割り当てたときの名前</b>で探す（GUID の取れ方が環境で変わったときの
     * 手がかり）。機器を覚えていない割り当て（既定・古い保存）は、ゲームパッドとして認識された最初の機器（無ければ null）。</p>
     */
    public static Pad padOf(ControllerBinding binding) {
        if (pads.isEmpty() || !binding.isBound()) {
            return null;
        }
        if (binding.device() == null) {
            // 機器を覚えていない割り当て（既定）は、ゲームパッドとして認識された最初の機器だけに当てる。
            // 既定の番号はゲームパッドの配置なので、ハンコンや vJoy のような生のジョイスティックに当てると
            // 別の軸を読む。トリガーの番号（4・5）は生の機器では中央（0）で止まっていることが多く、
            // 0..1 へ均すと 0.5 になって、アクセルとブレーキが踏まれっぱなしになった
            for (Pad pad : pads) {
                if (pad.gamepad()) {
                    return pad;
                }
            }
            return null;
        }
        for (Pad pad : pads) {
            if (pad.id().equals(binding.device())) {
                return pad;
            }
        }
        if (binding.deviceName() != null) {
            for (Pad pad : pads) {
                if (pad.name().equals(binding.deviceName())) {
                    return pad;
                }
            }
        }
        return null;
    }

    /** いま効いている組の割り当てを 1 つ読む。遊びを抜いた値。機器がつながっていなければ 0。 */
    public static double value(ControllerAction action) {
        return value(active, action);
    }

    /** その組の割り当てを 1 つ読む。 */
    public static double value(Setup setup, ControllerAction action) {
        return read(binding(setup, action));
    }

    private static double read(ControllerBinding binding) {
        Pad pad = padOf(binding);
        if (pad == null) {
            return 0.0;
        }
        return applyDeadzone(binding.read(pad.axes(), pad.buttons()), binding.deadzone());
    }

    /**
     * 中立付近の遊びを抜く。
     *
     * <p>単に切り捨てると、遊びの外へ出た瞬間に値が飛ぶ。残りの範囲へ伸ばし直して
     * <b>連続にする</b>こと。</p>
     */
    private static double applyDeadzone(double value, double deadzone) {
        if (deadzone <= 0.0) {
            return Math.max(-1.0, Math.min(1.0, value));
        }
        double magnitude = Math.abs(value);
        if (magnitude < deadzone) {
            return 0.0;
        }
        double scaled = (magnitude - deadzone) / (1.0 - deadzone);
        return Math.copySign(Math.min(1.0, scaled), value);
    }

    /**
     * H シフターで選んでいる段。
     *
     * <p>段のボタンのどれかが押されていればその段（バックは -1）、<b>どれも押されていなければニュートラル（0）</b>。
     * 段を 1 つも割り当てていないか、割り当てた機器がつながっていなければ {@link CarInput#NO_GEAR_SELECT}
     * （シフトアップ・ダウンで変速する）。</p>
     */
    public static int selectedGear() {
        if (!isEnabled() || pads.isEmpty()) {
            return CarInput.NO_GEAR_SELECT;
        }
        boolean shifter = false;
        for (ControllerAction action : ControllerAction.values()) {
            if (!action.isGear() || padOf(sharedBinding(action)) == null) {
                continue;
            }
            shifter = true;
            if (read(sharedBinding(action)) > 0.5) {
                return action.gear();
            }
        }
        return shifter ? 0 : CarInput.NO_GEAR_SELECT;
    }

    /**
     * クラッチペダルの踏み込み量 0..1（1 で切れきる）。
     *
     * <p>割り当てていないか、割り当てた機器がつながっていなければ {@link CarInput#NO_CLUTCH}（クラッチは自動）。
     * <b>ゲームパッドの組に割り当てたクラッチは、押している間だけ返す</b>（離していれば {@code NO_CLUTCH}）。
     * ハンコンのペダルは踏んでいなくても 0 を返し、自動の切り（サイド・止まりかけ）を止めるが、パッドの人は
     * 自動のまま、切りたいときだけボタンで切る。
     * H シフターの段と同じく、{@code DriverInput} がキーボードの入力にも載せる——ペダルから足を離しただけで
     * キーボードの入力へ切り替わり、クラッチが自動へ戻ってしまわないように。</p>
     */
    public static double clutchPedal() {
        if (!isEnabled()) {
            return CarInput.NO_CLUTCH;
        }
        ControllerBinding wheel = binding(Setup.WHEEL, ControllerAction.CLUTCH);
        if (padOf(wheel) != null) {
            return Math.min(1.0, Math.abs(read(wheel)));
        }
        ControllerBinding pad = binding(Setup.PAD, ControllerAction.CLUTCH);
        if (padOf(pad) == null) {
            return CarInput.NO_CLUTCH;
        }
        double pressed = Math.min(1.0, Math.abs(read(pad)));
        return pressed > CarInput.AXIS_THRESHOLD ? pressed : CarInput.NO_CLUTCH;
    }

    /** 押した瞬間だけ true。変速に使う。 */
    public static boolean consumePress(ControllerAction action) {
        boolean down = value(action) > CarInput.AXIS_THRESHOLD;
        boolean was = Boolean.TRUE.equals(PRESSED.get(action));
        PRESSED.put(action, down);
        return down && !was;
    }

    /**
     * 運転入力を組み立てる。使える状態でなければ null。H シフターの段は載せない（{@code DriverInput} が載せる）。
     *
     * <p>ステアは正で右。アクセルとブレーキは 0..1。</p>
     */
    public static CarInput toCarInput() {
        if (!isEnabled() || !isConnected()) {
            return null;
        }
        double throttle = Math.abs(value(ControllerAction.THROTTLE));
        double brake = Math.abs(value(ControllerAction.BRAKE));
        boolean direct = isDirectSteer();
        // 直結は手元のハンドルの角度を 1:1 で車のハンドルの角度にする（軸の値のままだと回転角の設定で比がずれる）
        double steer = direct ? handwheelDegrees() / CAR_LOCK_DEGREES : value(ControllerAction.STEER);
        // 軸（ハンコンのサイドレバー）に割り当てれば引き量がそのまま効きになる。ボタンなら 0 か 1
        double handbrake = Math.abs(value(ControllerAction.HANDBRAKE));
        return CarInput.analog(throttle, brake, steer,
                consumePress(ControllerAction.SHIFT_UP),
                consumePress(ControllerAction.SHIFT_DOWN),
                handbrake).withDirectSteer(direct);
    }

    /**
     * いまハンコンの直結で運転しているか（使える・つながっている・ハンドルが直結）。
     * 調整画面が、直結では効かない項目（{@code TunableParameter#wheelIgnored}）を見分けるのに使う。
     */
    public static boolean isWheelDriving() {
        return isEnabled() && isConnected() && isDirectSteer();
    }

    /**
     * いまハンドルをハンコンの直結で扱っているか。<b>効いている組がハンコン</b>で、そのハンドルが軸に割り当ててあるとき。
     * ボタンに割り当てたハンドルは位置を持たないので直結にしない。
     */
    public static boolean isDirectSteer() {
        return active == Setup.WHEEL && wheelSteerBound();
    }

    // ------------------------------------------------------------------
    // ハンコンの回転角
    // ------------------------------------------------------------------

    /**
     * 車のハンドルが目いっぱい切れたときの角度 [度]（片側）。車内のハンドルの見た目
     * （{@code CarRig#HANDWHEEL_LOCK}）と同じ値にしてある——手元・画面・物理の 3 つが同じ角度になるように。
     */
    public static final double CAR_LOCK_DEGREES = Math.toDegrees(com.jdmmc.kurumamod.client.model.CarRig.HANDWHEEL_LOCK);
    public static final int MIN_WHEEL_ROTATION = 180;
    public static final int MAX_WHEEL_ROTATION = 2520;
    public static final int WHEEL_ROTATION_STEP = 90;
    private static final int DEFAULT_WHEEL_ROTATION = 900;

    private static int wheelRotation = DEFAULT_WHEEL_ROTATION;

    /**
     * ハンコンの回転角 [度]（ロック・トゥ・ロック）。<b>ドライバー（G HUB・Fanatec の設定など）と同じ値を入れてもらう。</b>
     * 軸の端がここで言う角度の半分にあたる。SDL からも GLFW からも読めないので、ユーザーが決める。
     */
    public static int wheelRotation() {
        load();
        return wheelRotation;
    }

    public static void setWheelRotation(int degrees) {
        load();
        wheelRotation = clampRotation(degrees);
        save();
    }

    private static int clampRotation(int degrees) {
        return Math.max(MIN_WHEEL_ROTATION, Math.min(MAX_WHEEL_ROTATION, degrees));
    }

    /**
     * ミートポイントの幅の下限と上限（踏み込み量）。0 は一点で繋がる（物理の側で 1% の幅は残す）、
     * 1 は踏み込み全体で少しずつ繋がる（以前の作り）。
     */
    public static final double MIN_CLUTCH_BITE_WIDTH = 0.0;
    public static final double MAX_CLUTCH_BITE_WIDTH = 1.0;

    private static double clutchBite = CarPhysics.DEFAULT_CLUTCH_BITE;
    private static double clutchBiteWidth = CarPhysics.DEFAULT_CLUTCH_BITE_WIDTH;

    /**
     * クラッチペダルのミートポイント（繋がる幅の中心）。遊びの 5% を除いた踏み込み量 0..1。
     * ペダルの踏みしろは機種で違うので、ユーザーが決める（Assetto Corsa ならペダルの較正でずらすところ）。
     */
    public static double clutchBite() {
        load();
        return clutchBite;
    }

    public static void setClutchBite(double value) {
        load();
        clutchBite = clamp01(value, CarPhysics.DEFAULT_CLUTCH_BITE);
        CarPhysics.setClutchBite(clutchBite, clutchBiteWidth);
        save();
    }

    /** ミートポイントの幅（踏み込み量）。この幅の中だけで繋がる。狭いほど繋がりが急になる。 */
    public static double clutchBiteWidth() {
        load();
        return clutchBiteWidth;
    }

    public static void setClutchBiteWidth(double value) {
        load();
        clutchBiteWidth = clampBiteWidth(value);
        CarPhysics.setClutchBite(clutchBite, clutchBiteWidth);
        save();
    }

    private static double clampBiteWidth(double value) {
        return Double.isFinite(value)
                ? Math.max(MIN_CLUTCH_BITE_WIDTH, Math.min(MAX_CLUTCH_BITE_WIDTH, value))
                : CarPhysics.DEFAULT_CLUTCH_BITE_WIDTH;
    }

    /** 手元のハンコンの角度 [度]。正で右。ハンコンの組のハンドルの軸の値 × 回転角の半分。 */
    public static double handwheelDegrees() {
        return value(Setup.WHEEL, ControllerAction.STEER) * wheelRotation() / 2.0;
    }

    /**
     * 車のロックより先へ回している量 [度]（正で右へ越えている）。越えていなければ 0。
     * フォースフィードバックのソフトロック（壁）に使う。直結でなければ 0。
     */
    public static double beyondLockDegrees() {
        if (!isDirectSteer()) {
            return 0.0;
        }
        return beyondLockDegrees(handwheelDegrees());
    }

    /** 手元のハンコンが {@code degrees} のとき、車のロックより先へ回している量 [度]。越えていなければ 0。 */
    public static double beyondLockDegrees(double degrees) {
        double over = Math.abs(degrees) - CAR_LOCK_DEGREES;
        return over > 0.0 ? Math.copySign(over, degrees) : 0.0;
    }

    /**
     * ハンコンの組のハンドルの軸を<b>いま</b>読み直した値（-1〜1、遊びを抜いたあと。{@link #value} と同じ尺度）。
     * フォースフィードバックが毎フレーム呼ぶ——{@link #poll()} は 1 秒に 20 回なので、その値だけで力を出すと、
     * 手の動きに最大 50ms 遅れる。<b>運転の入力はティックで読んだ値のまま</b>（ここで読んだ値は力にしか使わない）。
     *
     * @return 読み直せなければ、ティックで読んだ値。機器がつながっていなければ NaN
     */
    public static double steerNow() {
        ControllerBinding binding = binding(Setup.WHEEL, ControllerAction.STEER);
        Pad pad = padOf(binding);
        if (pad == null) {
            return Double.NaN;
        }
        float[] axes = null;
        try {
            if (device != null) {
                axes = device.axesNow(pad.nativeId());
            }
        } catch (RuntimeException | LinkageError e) {
            // 読めなければティックの値で続ける
        }
        if (axes == null || axes.length != pad.axes().length) {
            axes = pad.axes();
        }
        return applyDeadzone(binding.read(axes, pad.buttons()), binding.deadzone());
    }

    /**
     * 何も触っていないか。キーボードと併用するときの切り分けに使う。
     *
     * <p><b>H シフターの段は見ない。</b>段に入っている間はボタンが押しっぱなしなので、見るとキーボードへ
     * 戻れなくなる。段は {@link #selectedGear} を {@code DriverInput} がキーボードの入力にも載せる。</p>
     */
    public static boolean isIdle() {
        for (ControllerAction action : ControllerAction.values()) {
            if (action.isGear()) {
                continue;
            }
            if (Math.abs(value(action)) > CarInput.AXIS_THRESHOLD) {
                return false;
            }
        }
        return true;
    }
}
