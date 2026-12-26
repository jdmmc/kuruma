package com.jdmmc.kurumamod.car;

import com.jdmmc.kurumamod.car.CarId;
import com.jdmmc.kurumamod.util.GsonHelper;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.jdmmc.kurumamod.physics.CarSpec;
import com.jdmmc.kurumamod.physics.GearSpacing;
import com.jdmmc.kurumamod.tuning.CarSpecCodec;
import com.jdmmc.kurumamod.tuning.TunableParameter;
import com.jdmmc.kurumamod.tuning.Tunables;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * データパックから車種の諸元を読む。<b>サーバー側だけで動く。</b>
 *
 * <p>読むのは {@code data/<ns>/cars/<path>.json}。ファイルの位置がそのまま
 * {@code <ns>:<path>} という車種の id になる。</p>
 *
 * <h2>中身はセッティングのプリセットと同じ形</h2>
 *
 * <p>{@code 項目名 → 内部単位の値}。{@code CarPresets} や
 * {@code config/kurumamod-setups.json} とまったく同じなので、<b>ゲーム内で作り込んで
 * 書き出したものをそのまま持ってこられる</b>。手で数字を書くより確実で、
 * カーパックを作る人に「まず乗って詰める」という正しい順序を強制できる。</p>
 *
 * <pre>
 * {
 *   "order": 10,
 *   "values": {
 *     "wheel_base": 2.4,
 *     "mass": 950.0
 *   }
 * }
 * </pre>
 *
 * <p><b>書かれていない項目は既定値になる</b>（{@code CarSpecCodec#fromMap}）。全部書く必要はなく、
 * 既定の車から変えたいところだけ書けばよい。項目が増えても古いカーパックは読める。</p>
 *
 * <p>1 つ壊れていても他の車種は使えるべきなので、<b>失敗したファイルだけを捨てて続ける</b>。</p>
 *
 * <h2>範囲を外れた値は範囲の端へ丸める</h2>
 *
 * <p>範囲は調整画面のスライダーと同じ（{@link TunableParameter#clampInternal}）。上に外れたら上限、
 * 下に外れたら下限にして、ログに残す。<b>手で書かれる値なので桁違いが混ざる</b>——角度を度で
 * 書くと 32 ラジアンのような値がそのまま通り、スライダーでは作れない車ができていた。
 * 丸めておけば、カーパックの車に乗って調整画面を開いたときにスライダーが端に張り付いたまま
 * 動かない、ということも起きない。数として読めない値（NaN・無限大）は既定値のままにする。</p>
 */
public final class CarTypeJson {

    private static final Logger LOGGER = org.slf4j.LoggerFactory.getLogger(CarTypeJson.class);

    /** {@code data/<ns>/cars/} 以下を読む。 */
    public static final String DIRECTORY = "cars";

    /** 段ごとのギア比を書くキー。 */
    private static final String GEAR_RATIOS = "gear_ratios";
    /** 終減速比そのものを書くキー（実車の数字）。持つのは倍率（{@code final_drive_scale}）なので、読むときに直す。 */
    private static final String FINAL_DRIVE = "final_drive";

    private CarTypeJson() {
    }

    /** データパックから見つかったものを読んで一覧を入れ替える（版の {@code CarTypeJson} が呼ぶ）。 */
    public static void apply(Map<CarId, JsonElement> found) {
        List<CarType> loaded = new ArrayList<>();
        for (Map.Entry<CarId, JsonElement> entry : found.entrySet()) {
            CarId id = entry.getKey();
            try {
                loaded.add(parse(id, GsonHelper.convertToJsonObject(entry.getValue(), "car")));
            } catch (RuntimeException e) {
                LOGGER.error("車種の読み込みに失敗しました（この車種だけ捨てます）: {}", id, e);
            }
        }
        CarTypes.replaceAll(loaded);
        LOGGER.info("車種を {} 件読み込みました: {}", CarTypes.all().size(),
                CarTypes.all().stream().map(type -> type.id().toString()).toList());
    }

    /**
     * {@code values} が無ければ根をそのまま値の並びとして読む（プリセットと同じ扱い）。
     *
     * <p><b>{@code _} で始まるキーは読み飛ばす。</b>JSON にコメントは書けないが、
     * カーパックの諸元は<b>手で書かれるもの</b>なので「なぜこの値なのか」を残せる道が要る。
     * 用意しておかないと {@code "_comment": "..."} を書いた人のファイルが
     * 「数値として読めない」で丸ごと捨てられる。</p>
     */
    private static CarType parse(CarId id, JsonObject root) {
        int order = root.has("order") ? root.get("order").getAsInt() : CarType.DEFAULT_ORDER;
        JsonObject values = root.has("values") ? root.getAsJsonObject("values") : root;

        Map<String, Double> parsed = new TreeMap<>();
        for (String key : values.keySet()) {
            if (key.startsWith("_")) {
                continue;
            }
            // 段ごとのギア比は数の並びなので、下でまとめて読む
            if (key.equals(GEAR_RATIOS) || key.equals(FINAL_DRIVE)) {
                continue;
            }
            // order と default_parts を values と同じ階層に書ける形にしてあるので、値として拾わないよう避ける
            if (values == root && (key.equals("order") || key.equals("default_parts"))) {
                continue;
            }
            Double value = inRange(id, key, values.get(key).getAsDouble());
            if (value != null) {
                parsed.put(key, value);
            }
        }
        JsonElement ratios = values.has(GEAR_RATIOS) ? values.get(GEAR_RATIOS) : root.get(GEAR_RATIOS);
        if (ratios != null) {
            putGearRatios(id, ratios, parsed);
        }
        JsonElement finalDrive = values.has(FINAL_DRIVE) ? values.get(FINAL_DRIVE) : root.get(FINAL_DRIVE);
        if (finalDrive != null) {
            putFinalDrive(id, finalDrive, parsed);
        }
        CarSpec spec = CarSpecCodec.fromMap(parsed);
        return new CarType(id, spec, order, parseDefaultParts(id, root));
    }

    /**
     * 段ごとのギア比（{@code "gear_ratios": [3.626, 2.200, ...]}。1 速から最高段まで）。
     *
     * <p><b>書かなければ、あいだの段は 1 速と最高段のあいだを等比で割り付ける</b>（{@code gear_count}・
     * {@code first_gear}・{@code top_gear}）。実車の比を写したい車だけが書く。書いたら段数・1 速・最高段は
     * ここから決まり、あいだの段は位置（{@link GearSpacing}）にして持つので、調整画面で 1 速か最高段を
     * 動かすと形を保ったまま伸び縮みする。段数を変えた車は等比へ戻る。</p>
     *
     * <p>読めなければ無視して、ほかの書き方（等比）で読む。</p>
     */
    private static void putGearRatios(CarId id, JsonElement element, Map<String, Double> parsed) {
        double[] ratios;
        GearSpacing spacing;
        try {
            ratios = new double[element.getAsJsonArray().size()];
            for (int i = 0; i < ratios.length; i++) {
                ratios[i] = element.getAsJsonArray().get(i).getAsDouble();
            }
            spacing = GearSpacing.of(ratios);
        } catch (RuntimeException e) {
            LOGGER.warn("車種 {} の {} を読めません（無視して等比で割り付けます）。1 速から最高段まで、3〜8 個の比を大きい順に書いてください: {}",
                    id, GEAR_RATIOS, e.getMessage());
            return;
        }
        if (parsed.containsKey("gear_count") || parsed.containsKey("first_gear") || parsed.containsKey("top_gear")) {
            LOGGER.warn("車種 {} は {} を書いているので、gear_count・first_gear・top_gear は使いません", id, GEAR_RATIOS);
        }
        Double first = inRange(id, "first_gear", ratios[0]);
        Double top = inRange(id, "top_gear", ratios[ratios.length - 1]);
        parsed.put("gear_count", (double) ratios.length);
        parsed.put("first_gear", first);
        parsed.put("top_gear", top);
        for (int gear = GearSpacing.FIRST_GEAR; gear <= GearSpacing.LAST_GEAR; gear++) {
            parsed.put(Tunables.gearSpacingName(gear), spacing.at(gear));
        }
    }

    /**
     * 終減速比（{@code "final_drive": 3.692}）。<b>その車のタイヤ半径から決まる値に対する倍率に直して持つ</b>
     * （{@code final_drive_scale}）。実車の段のギア比とタイヤ半径と一緒に書けば、段ごとの速度が実車と合う。
     *
     * <p>倍率で持つので、調整画面でタイヤ半径を変えてもギアリングは変わらない。読めなければ無視する。</p>
     */
    private static void putFinalDrive(CarId id, JsonElement element, Map<String, Double> parsed) {
        double ratio;
        try {
            ratio = element.getAsDouble();
        } catch (RuntimeException e) {
            LOGGER.warn("車種 {} の {} を読めません（無視します）: {}", id, FINAL_DRIVE, e.getMessage());
            return;
        }
        if (parsed.containsKey("final_drive_scale")) {
            LOGGER.warn("車種 {} は {} を書いているので、final_drive_scale は使いません", id, FINAL_DRIVE);
        }
        // タイヤ半径は、ほかの値を読み終えた諸元から引く（書いていなければ既定の半径）
        double base = CarSpecCodec.fromMap(parsed).baseFinalDriveRatio();
        Double scale = inRange(id, "final_drive_scale", ratio / base);
        if (scale != null) {
            parsed.put("final_drive_scale", scale);
        }
    }

    /**
     * 初期装備。場所 → 部品 id。外せないものは {@code {"part": ..., "removable": false}} で書く。
     *
     * <pre>
     * "default_parts": {
     *   "rear_wing": "mypack:s15_spoiler",
     *   "front_bumper": { "part": "mypack:s15_bumper", "removable": false }
     * }
     * </pre>
     *
     * <p>部品があるかはここでは見ない（部品の読み込みとどちらが先か決まっていない）。
     * 知らない部品なら、その場所は何も付いていないのと同じに描かれる。</p>
     */
    private static java.util.Map<com.jdmmc.kurumamod.part.PartSlot, CarType.DefaultPart> parseDefaultParts(
            CarId id, JsonObject root) {
        java.util.Map<com.jdmmc.kurumamod.part.PartSlot, CarType.DefaultPart> result =
                new java.util.EnumMap<>(com.jdmmc.kurumamod.part.PartSlot.class);
        if (!root.has("default_parts") || !root.get("default_parts").isJsonObject()) {
            return result;
        }
        JsonObject json = root.getAsJsonObject("default_parts");
        for (String key : json.keySet()) {
            var slot = com.jdmmc.kurumamod.part.PartSlot.byName(key);
            if (slot == null) {
                LOGGER.warn("default_parts に知らない場所があります（無視します）: {} の \"{}\"", id, key);
                continue;
            }
            var element = json.get(key);
            String part;
            boolean removable = true;
            if (element.isJsonPrimitive()) {
                part = element.getAsString();
            } else if (element.isJsonObject() && element.getAsJsonObject().has("part")) {
                part = element.getAsJsonObject().get("part").getAsString();
                removable = GsonHelper.getAsBoolean(element.getAsJsonObject(), "removable", true);
            } else {
                LOGGER.warn("default_parts.{} は部品の id か {{\"part\": ..., \"removable\": ...}} で書いてください（無視します）: {}",
                        key, id);
                continue;
            }
            CarId partId = CarId.parse(part);
            if (partId == null) {
                LOGGER.warn("default_parts.{} の部品の id を読めません（無視します）: {} の \"{}\"", key, id, part);
                continue;
            }
            result.put(slot, new CarType.DefaultPart(partId, removable));
        }
        return result;
    }

    /**
     * 範囲の端へ丸める。<b>知らない名前はそのまま返す</b>（{@code torque_falloff} のような
     * 昔の項目は {@code Tunables#migrateLegacy} が読むので、ここで捨ててはいけない）。
     *
     * @return 丸めた値。数として読めなければ null（＝書かなかったのと同じ）
     */
    private static Double inRange(CarId id, String key, double value) {
        if (!Double.isFinite(value)) {
            LOGGER.warn("車種 {} の {} は数として読めないので既定値を使います: {}", id, key, value);
            return null;
        }
        TunableParameter parameter = Tunables.byName(key);
        if (parameter == null) {
            return value;
        }
        double clamped = parameter.clampInternal(value);
        if (clamped != value) {
            LOGGER.warn("車種 {} の {} = {} は範囲（{} 〜 {}）の外なので {} に丸めました",
                    id, key, value, parameter.minInternal(), parameter.maxInternal(), clamped);
        }
        return clamped;
    }
}
