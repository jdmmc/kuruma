package com.jdmmc.kurumamod.client.model;

import com.jdmmc.kurumamod.car.CarCore;
import com.jdmmc.kurumamod.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * 車ごとのアニメーションの位置（{@link CarAnimation}）を進めて、そのフレームの姿勢（{@link GltfRig#pose}）を出す。
 * クライアントだけ。<b>通信はしない</b>——どの入力も既に同期している車の状態（{@link CarCore}）から読む。
 *
 * <h2>時刻はゲームの時刻</h2>
 *
 * <p>呼ぶ側が {@code (ゲームの時刻 + ティックの端数) / 20} を秒で渡す。{@code loop} の位置をこの時刻から決めるので、
 * 回転灯はどのクライアントでも同じ向きに見え、ポーズ中は止まる。</p>
 *
 * <h2>現れた瞬間は行き先から</h2>
 *
 * <p>初めて見た車（チャンクの読み込み・遠くから見えた・乗り込んだ）は、位置を行き先そのものから始める。
 * リトラが 0 から開き始めないように。動かすのは、見えている間に行き先が変わったときだけ。</p>
 *
 * <p>同じフレームの中で何度呼ばれても（車体・影の段・灯を集める段）、計算は 1 回だけ。</p>
 */
public final class CarAnimator {

    private static final Logger LOGGER = org.slf4j.LoggerFactory.getLogger(CarAnimator.class);

    /** この秒数より長く空いたら、間に見えていなかったものとして行き先へ飛ばす。 */
    private static final double MAX_STEP = 1.0;

    private static final Map<CarCore, State> STATES = new WeakHashMap<>();
    /** ログに出した「クリップが無い」（モデルとクリップの組）。同じことを毎フレーム出さない。 */
    private static final Set<String> WARNED = new HashSet<>();

    private CarAnimator() {
    }

    /** 1 台ぶんの状態。 */
    private static final class State {
        List<CarAnimation> bindings;
        GltfRig rig;
        double[] positions;
        double time = Double.NaN;
        double[][] deltas;
        boolean lightsAllowed = true;
    }

    /**
     * その車のそのフレームの姿勢。動くものが無ければ null（動かす前の姿勢）。
     *
     * @param body    車体のメッシュ（{@link ObjMesh#rig} を持つもの）
     * @param seconds ゲームの時刻 [秒]（ティックの端数込み）
     */
    @Nullable
    public static double[][] pose(CarCore car, CarModel model, ObjMesh body, double seconds) {
        State state = update(car, model, body, seconds);
        return state == null ? null : state.deltas;
    }

    /**
     * ヘッドライトを光らせてよいか。{@code lights_from} を書いたリトラが、まだそこまで開いていなければ偽。
     * 消すほうは待たない（スイッチを切った瞬間に消える）ので、点いていない車は呼ぶ側がもともと光らせない。
     */
    public static boolean headlightsAllowed(CarCore car, CarModel model, ObjMesh body, double seconds) {
        State state = update(car, model, body, seconds);
        return state == null || state.lightsAllowed;
    }

    /** モデルを読み直したとき（F3+T）に呼ぶ。位置は保ち、クリップと結び付けだけ取り直す。 */
    public static void onReload() {
        WARNED.clear();
        for (State state : STATES.values()) {
            state.rig = null;
            state.time = Double.NaN;
        }
    }

    @Nullable
    private static State update(CarCore car, CarModel model, ObjMesh body, double seconds) {
        GltfRig rig = body.rig();
        List<CarAnimation> bindings = model.animations();
        if (rig == null || bindings.isEmpty()) {
            if (rig == null && !bindings.isEmpty() && WARNED.add(model.bodyModel() + "#no-rig")) {
                LOGGER.warn("animations は glTF の車体でクリップがあるときだけ動きます（{} は動くノードがありません）",
                        model.bodyModel());
            }
            STATES.remove(car);
            return null;
        }
        State state = STATES.get(car);
        boolean fresh = false;
        if (state == null) {
            state = new State();
            STATES.put(car, state);
            fresh = true;
        }
        if (state.rig != rig || state.bindings != bindings) {
            // 初めて見た、またはモデルを読み直した。並びが変わっていれば行き先へ飛ばす（F3+T でも位置は保つ）
            if (state.bindings == null || state.positions == null || state.bindings.size() != bindings.size()) {
                state.positions = null;
                fresh = true;
            }
            state.rig = rig;
            state.bindings = bindings;
            warnMissingClips(body, model, rig, bindings);
        }
        if (seconds == state.time) {
            return state;
        }
        double step = Double.isNaN(state.time) ? 0.0 : seconds - state.time;
        if (step < 0.0 && step > -MAX_STEP && !fresh) {
            // 同じフレームの中で、呼ぶ場所によってティックの端数がわずかに違うことがある。戻した時刻では進めない
            return state;
        }
        if (step < 0.0 || step > MAX_STEP) {
            // 時刻が大きく戻った（ワールドを出入りした）か、長く見えていなかった
            fresh = true;
        }
        state.time = seconds;
        if (state.positions == null) {
            state.positions = new double[bindings.size()];
            fresh = true;
        }

        List<GltfRig.ClipTime> clips = new ArrayList<>(bindings.size());
        boolean lights = true;
        for (int i = 0; i < bindings.size(); i++) {
            CarAnimation binding = bindings.get(i);
            double duration = rig.clipDuration(binding.clip());
            double position = state.positions[i];
            switch (binding.mode()) {
                case TARGET -> {
                    double target = (active(car, binding.input()) ? binding.on() : binding.off()).value();
                    if (fresh || duration <= 0.0) {
                        position = target;
                    } else {
                        // クリップの速さで向かう（0 から 1 までちょうどクリップの長さ ÷ speed 秒）
                        double move = step * binding.speed() / duration;
                        position = position < target ? Math.min(target, position + move) : Math.max(target, position - move);
                    }
                    if (binding.input() == CarAnimation.Input.HEADLIGHT && binding.lightsFrom() > 0.0
                            && position < binding.lightsFrom()) {
                        lights = false;
                    }
                }
                case MAP -> position = Mth.clamp((value(car, binding.input()) - binding.from())
                        / (binding.to() - binding.from()), 0.0, 1.0);
                case LOOP -> {
                    // 入っている間だけゲームの時刻で回る。切れたらその位置で止める
                    if (active(car, binding.input()) && duration > 0.0) {
                        double turns = seconds * binding.speed() / duration;
                        position = turns - Math.floor(turns);
                    }
                }
            }
            state.positions[i] = position;
            clips.add(new GltfRig.ClipTime(binding.clip(), position * duration));
        }
        state.lightsAllowed = lights;
        state.deltas = rig.pose(clips);
        return state;
    }

    private static boolean active(CarCore car, CarAnimation.Input input) {
        return switch (input) {
            case ALWAYS -> true;
            case HEADLIGHT -> car.isHeadlightOn();
            case BRAKE -> car.isBrakeLightOn();
            case REVERSE -> car.isReverseLightOn();
            default -> false;
        };
    }

    private static double value(CarCore car, CarAnimation.Input input) {
        return switch (input) {
            case SPEED -> Math.abs(car.getRenderSpeed()) * 3.6;
            case RPM -> car.getRenderRpm();
            case THROTTLE -> car.getRenderThrottle();
            case BRAKE_PEDAL -> car.getRenderBrake();
            // ペダルを使っていなければ NO_CLUTCH（負）が返る。踏んでいない扱いにする
            case CLUTCH -> Math.max(0.0, car.getRenderClutchPedal());
            case BOOST -> car.getRenderBoost();
            case STEER -> car.getVisualSteerAngle() * Mth.RAD_TO_DEG;
            case GEAR -> car.getRenderGear();
            default -> 0.0;
        };
    }

    private static void warnMissingClips(ObjMesh body, CarModel model, GltfRig rig, List<CarAnimation> bindings) {
        for (CarAnimation binding : bindings) {
            if (!rig.hasClip(binding.clip()) && WARNED.add(model.bodyModel() + "#" + binding.clip())) {
                LOGGER.warn("animations のクリップ「{}」が {} にありません（動きません）。ある名前: {}",
                        binding.clip(), model.bodyModel(), rig.clipNames());
            }
        }
    }
}
