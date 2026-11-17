package com.jdmmc.kurumamod.client.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 車の見た目の JSON（{@code vehicles/<car>.json}）の {@code animations} の 1 つ。
 * <b>glTF のクリップを、車のどの状態で動かすか</b>を結び付ける。動かすのは {@link CarAnimator}。
 *
 * <pre>
 * "animations": [
 *   { "clip": "PopUp",  "mode": "target", "input": "headlight",
 *     "targets": { "off": 0.0, "on": 1.0 }, "lights_from": 0.9 },
 *   { "clip": "Beacon", "mode": "loop", "speed": 1.0 },
 *   { "clip": "Wing",   "mode": "map",  "input": "speed", "range": [80, 200] }
 * ]
 * </pre>
 *
 * <p>位置はクリップの時刻を 0〜1 にならしたもの（0 が最初のキー、1 が最後のキー）。</p>
 *
 * @param clip       glTF のクリップの名前（Blender のアクションの名前）
 * @param mode       動かし方
 * @param input      何で動かすか
 * @param off        {@code target} の、入力が切れているときの行き先
 * @param on         {@code target} の、入力が入っているときの行き先
 * @param from       {@code map} の、位置 0 になる入力の値
 * @param to         {@code map} の、位置 1 になる入力の値
 * @param speed      再生の速さの倍率（{@code target} の向かう速さ、{@code loop} の回る速さ）
 * @param lightsFrom {@code target} でヘッドライトを動かすとき、ここまで開いたら点く（0〜1）。書かなければ 0（すぐ点く）
 */
public record CarAnimation(String clip, Mode mode, Input input, Target off, Target on, double from, double to,
                           double speed, double lightsFrom) {

    private static final Logger LOGGER = org.slf4j.LoggerFactory.getLogger(CarAnimation.class);

    /** 動かし方。 */
    public enum Mode {
        /** 時間で繰り返す。入力が入っている間だけ回り、切れたらその位置で止まる。 */
        LOOP,
        /** 状態ごとの行き先へ、クリップの速さで向かう。途中で行き先が変わればその場から折り返す。 */
        TARGET,
        /** 入力の値の範囲を位置へ写す。 */
        MAP
    }

    /** 何で動かすか。名前は JSON に書く名前。 */
    public enum Input {
        /** 常に入っている（{@code input} を書かなかったとき）。 */
        ALWAYS("always", false),
        HEADLIGHT("headlight", false),
        BRAKE("brake", false),
        REVERSE("reverse", false),
        /** 車速 [km/h]。前後を問わない。 */
        SPEED("speed", true),
        /** エンジンの回転数 [rpm]。 */
        RPM("rpm", true),
        /** アクセルの踏み込み 0〜1。 */
        THROTTLE("throttle", true),
        /** ブレーキの踏み込み 0〜1（{@code map} のとき。{@code target} の {@code brake} はブレーキランプ）。 */
        BRAKE_PEDAL("brake_pedal", true),
        /**
         * クラッチペダルの踏み込み 0〜1（1 で切れきる）。<b>動いて見えるのは、マニュアルの車でクラッチペダルを
         * 割り当てている運転者の手元だけ</b>（{@code CarCore#getRenderClutchPedal}。同期していないので、周りの人と
         * ゴーストでは 0 のまま）。自動で切れたぶん（サイド・変速）は入らない。
         */
        CLUTCH("clutch", true),
        /** ターボのブースト 0〜1（1 でその過給器のいっぱい。{@code CarCore#getRenderBoost}）。ターボが無ければ 0 のまま。同期している。 */
        BOOST("boost", true),
        /** 前輪の切れ角 [度]。右が正。 */
        STEER("steer", true),
        /** 段。1 以上で前進、-1 で後退、0 でニュートラル。 */
        GEAR("gear", true);

        public final String jsonName;
        /** 値を持つ（{@code map} で使う）か。偽なら入っているか切れているか（{@code target}・{@code loop}）。 */
        public final boolean numeric;

        Input(String jsonName, boolean numeric) {
            this.jsonName = jsonName;
            this.numeric = numeric;
        }

        @Nullable
        static Input byName(String name) {
            for (Input input : values()) {
                if (input.jsonName.equals(name)) {
                    return input;
                }
            }
            return null;
        }
    }

    /**
     * 行き先。決まった位置か、プレイヤーが換装画面で決める位置（{@code player}）。
     *
     * @param value  決まった位置。{@code player} のときは、プレイヤーがまだ決めていないときの位置
     * @param player プレイヤーが決める値の名前（名前空間付き）。決まった位置なら null
     * @param min    プレイヤーが動かせる下限
     * @param max    プレイヤーが動かせる上限
     */
    public record Target(double value, @Nullable String player, double min, double max) {

        static Target fixed(double value) {
            return new Target(value, null, value, value);
        }
    }

    /** {@code animations} を読む。<b>読めないものはその 1 つだけ捨ててログに出す</b>（作者が気づけるように）。 */
    static List<CarAnimation> parseAll(JsonObject root, Object location) {
        if (!root.has("animations")) {
            return List.of();
        }
        if (!root.get("animations").isJsonArray()) {
            LOGGER.warn("animations は配列で書いてください（読みません）: {}", location);
            return List.of();
        }
        List<CarAnimation> out = new ArrayList<>();
        JsonArray array = root.getAsJsonArray("animations");
        for (int i = 0; i < array.size(); i++) {
            JsonElement element = array.get(i);
            if (!element.isJsonObject()) {
                LOGGER.warn("animations の {} 番目がオブジェクトではありません（読みません）: {}", i, location);
                continue;
            }
            CarAnimation animation = parse(element.getAsJsonObject(), location, i);
            if (animation != null) {
                out.add(animation);
            }
        }
        return List.copyOf(out);
    }

    @Nullable
    private static CarAnimation parse(JsonObject json, Object location, int index) {
        String where = location + " の animations の " + index + " 番目";
        if (!json.has("clip")) {
            LOGGER.warn("{} に clip がありません（読みません）", where);
            return null;
        }
        String clip = json.get("clip").getAsString();
        String modeName = json.has("mode") ? json.get("mode").getAsString().toLowerCase(Locale.ROOT) : "target";
        Mode mode = switch (modeName) {
            case "loop" -> Mode.LOOP;
            case "target" -> Mode.TARGET;
            case "map" -> Mode.MAP;
            default -> null;
        };
        if (mode == null) {
            LOGGER.warn("{}（{}）の mode「{}」は知りません。loop・target・map のどれかです（読みません）", where, clip, modeName);
            return null;
        }
        String inputName = json.has("input") ? json.get("input").getAsString().toLowerCase(Locale.ROOT) : "always";
        // map のブレーキは踏み込みの量
        if (mode == Mode.MAP && inputName.equals("brake")) {
            inputName = "brake_pedal";
        }
        Input input = Input.byName(inputName);
        if (input == null) {
            LOGGER.warn("{}（{}）の input「{}」は知りません（読みません）", where, clip, inputName);
            return null;
        }
        if (mode == Mode.MAP && !input.numeric) {
            LOGGER.warn("{}（{}）: map には値を持つ input（speed・rpm・throttle・brake・clutch・boost・steer・gear）を書いてください。「{}」は入るか切れるかだけです（読みません）",
                    where, clip, inputName);
            return null;
        }
        if (mode != Mode.MAP && input.numeric) {
            LOGGER.warn("{}（{}）: {} の input は headlight・brake・reverse のどれかです。「{}」は値なので map で使ってください（読みません）",
                    where, clip, modeName, inputName);
            return null;
        }
        double speed = json.has("speed") ? json.get("speed").getAsDouble() : 1.0;
        if (!(speed > 0.0)) {
            LOGGER.warn("{}（{}）の speed は 0 より大きくしてください（1 にします）", where, clip);
            speed = 1.0;
        }
        Target off = Target.fixed(0.0);
        Target on = Target.fixed(1.0);
        if (json.has("targets") && json.get("targets").isJsonObject()) {
            JsonObject targets = json.getAsJsonObject("targets");
            off = target(targets, "off", off, where, clip);
            on = target(targets, "on", on, where, clip);
        }
        double from = 0.0;
        double to = 1.0;
        if (mode == Mode.MAP) {
            if (!json.has("range") || !json.get("range").isJsonArray() || json.getAsJsonArray("range").size() != 2) {
                LOGGER.warn("{}（{}）: map には range（[位置 0 の値, 位置 1 の値]）を書いてください（読みません）", where, clip);
                return null;
            }
            JsonArray range = json.getAsJsonArray("range");
            from = range.get(0).getAsDouble();
            to = range.get(1).getAsDouble();
            if (from == to) {
                LOGGER.warn("{}（{}）: range の 2 つの値が同じです（読みません）", where, clip);
                return null;
            }
        }
        double lightsFrom = json.has("lights_from") ? clamp(json.get("lights_from").getAsDouble(), where, clip, "lights_from") : 0.0;
        if (json.has("lights_from") && !(mode == Mode.TARGET && input == Input.HEADLIGHT)) {
            LOGGER.warn("{}（{}）: lights_from は mode が target で input が headlight のときだけ効きます", where, clip);
        }
        return new CarAnimation(clip, mode, input, off, on, from, to, speed, lightsFrom);
    }

    private static Target target(JsonObject targets, String key, Target fallback, String where, String clip) {
        if (!targets.has(key)) {
            return fallback;
        }
        JsonElement element = targets.get(key);
        if (element.isJsonPrimitive()) {
            return Target.fixed(clamp(element.getAsDouble(), where, clip, "targets." + key));
        }
        if (!element.isJsonObject()) {
            LOGGER.warn("{}（{}）の targets.{} は数か {{ \"player\": ..., \"range\": [...] }} で書いてください", where, clip, key);
            return fallback;
        }
        JsonObject json = element.getAsJsonObject();
        if (!json.has("player")) {
            LOGGER.warn("{}（{}）の targets.{} に player がありません", where, clip, key);
            return fallback;
        }
        String player = json.get("player").getAsString();
        if (!player.contains(":")) {
            LOGGER.warn("{}（{}）の targets.{}.player「{}」は名前空間付きで書いてください（mypack:popup_rest）", where, clip, key, player);
        }
        double min = 0.0;
        double max = 1.0;
        if (json.has("range") && json.get("range").isJsonArray() && json.getAsJsonArray("range").size() == 2) {
            JsonArray range = json.getAsJsonArray("range");
            min = clamp(range.get(0).getAsDouble(), where, clip, "targets." + key + ".range");
            max = clamp(range.get(1).getAsDouble(), where, clip, "targets." + key + ".range");
            if (min > max) {
                double swap = min;
                min = max;
                max = swap;
            }
        }
        double value = json.has("default") ? json.get("default").getAsDouble() : min;
        return new Target(Math.max(min, Math.min(max, value)), player, min, max);
    }

    private static double clamp(double value, String where, String clip, String key) {
        if (value < 0.0 || value > 1.0) {
            LOGGER.warn("{}（{}）の {} は 0〜1 で書いてください（{} を丸めます）", where, clip, key, value);
            return Math.max(0.0, Math.min(1.0, value));
        }
        return value;
    }
}
