package com.jdmmc.kurumamod.client.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.jdmmc.kurumamod.car.CarId;
import com.jdmmc.kurumamod.part.PartFitment;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 車の見た目の JSON（{@code vehicles/<car>.json}）の {@code actions} の 1 つ。<b>カーパックがアクションのラジアルメニューに足す項目。</b>
 * その車を運転している間だけ、最初から入っているアクションの後ろに並ぶ（{@code CarActions}）。
 *
 * <pre>
 * "actions": [
 *   { "id": "half_eye", "icon": "mypack:textures/gui/half_eye.png",
 *     "move": "mypack:popup", "values": [1.0, 0.45] }
 * ]
 * </pre>
 *
 * <p>できることは<b>動きの位置（{@code animations} の {@code player}）を、決めた値の間で切り替える</b>こと。実行するたびに
 * {@code values} の次の値へ進む。換装画面のスライダーと同じ値を書き換えるので、同期も保存も今の仕組みのまま
 * （通信は増えない）。値が 2 つなら入り切りとして扱い、2 つ目にあるときランプが点く。</p>
 *
 * @param id       見分けるための名前（{@code mypack:half_eye}。名前空間は車の JSON のもの）
 * @param labelKey 輪に出す名前の翻訳キー。書かなければ {@code action.<名前空間>.<id>}
 * @param icon     アイコンのテクスチャ（白い絵の正方形。拡張子込み）。無ければ名前だけ
 * @param move     書き換える動きの名前（{@code animations} の {@code player}）
 * @param values   切り替える位置（0〜1）。先頭から順に回る
 */
public record CarPackAction(String id, String labelKey, @Nullable CarId icon, String move, List<Double> values) {

    private static final Logger LOGGER = org.slf4j.LoggerFactory.getLogger(CarPackAction.class);

    /** 1 台が足せる数。1 台が覚える動きの数（{@code PartFitment.MOVES_MAX}）と同じ。輪は 8 つごとにページに分かれる。 */
    public static final int MAX = PartFitment.MOVES_MAX;
    private static final int ID_MAX_LENGTH = 32;

    /** {@code actions} を読む。<b>読めないものはその 1 つだけ捨ててログに出す</b>。 */
    static List<CarPackAction> parseAll(JsonObject root, CarId location, List<CarAnimation> animations) {
        if (!root.has("actions")) {
            return List.of();
        }
        if (!root.get("actions").isJsonArray()) {
            LOGGER.warn("actions は配列で書いてください（読みません）: {}", location);
            return List.of();
        }
        List<CarPackAction> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        JsonArray array = root.getAsJsonArray("actions");
        for (int i = 0; i < array.size(); i++) {
            String where = location + " の actions の " + i + " 番目";
            if (out.size() >= MAX) {
                LOGGER.warn("{}: actions は 1 台につき {} 個までです（残りは読みません）", location, MAX);
                break;
            }
            JsonElement element = array.get(i);
            if (!element.isJsonObject()) {
                LOGGER.warn("{} がオブジェクトではありません（読みません）", where);
                continue;
            }
            CarPackAction action;
            try {
                action = parse(element.getAsJsonObject(), location, where, animations);
            } catch (RuntimeException e) {
                LOGGER.warn("{} を読めません（読みません）: {}", where, e.toString());
                continue;
            }
            if (action == null) {
                continue;
            }
            if (!seen.add(action.id())) {
                LOGGER.warn("{}: id「{}」が 2 つあります（後のほうを読みません）", where, action.id());
                continue;
            }
            out.add(action);
        }
        return List.copyOf(out);
    }

    @Nullable
    private static CarPackAction parse(JsonObject json, CarId location, String where, List<CarAnimation> animations) {
        String name = json.has("id") ? json.get("id").getAsString() : "";
        if (name.isEmpty() || name.length() > ID_MAX_LENGTH || !name.matches("[a-z0-9_.-]+")) {
            LOGGER.warn("{} の id は小文字・数字・_ - . の {} 字以内で書いてください（読みません）: {}", where, ID_MAX_LENGTH, name);
            return null;
        }
        String namespace = location.getNamespace();
        String move = json.has("move") ? json.get("move").getAsString() : null;
        if (!PartFitment.isValidMove(move)) {
            LOGGER.warn("{}（{}）の move は animations の player の名前を名前空間付きで書いてください（mypack:popup。読みません）: {}",
                    where, name, move);
            return null;
        }
        if (!json.has("values") || !json.get("values").isJsonArray() || json.getAsJsonArray("values").size() < 2) {
            LOGGER.warn("{}（{}）: values には切り替える位置を 2 つ以上書いてください（[1.0, 0.45]。読みません）", where, name);
            return null;
        }
        List<Double> values = new ArrayList<>();
        for (JsonElement element : json.getAsJsonArray("values")) {
            double value = element.getAsDouble();
            if (!(value >= PartFitment.MOVE_MIN && value <= PartFitment.MOVE_MAX)) {
                LOGGER.warn("{}（{}）の values は 0〜1 で書いてください（{} を丸めます）", where, name, value);
                value = Double.isNaN(value) ? 0.0 : Math.max(PartFitment.MOVE_MIN, Math.min(PartFitment.MOVE_MAX, value));
            }
            values.add(value);
        }
        // 動かす相手がいなければ、押しても何も起きない。作者が気づけるように言う（読みはする）
        boolean used = animations.stream().anyMatch(animation -> move.equals(animation.off().player())
                || move.equals(animation.on().player()));
        if (!used) {
            LOGGER.warn("{}（{}）: move「{}」を player に持つ animations がありません（実行しても何も動きません）", where, name, move);
        }
        String labelKey = json.has("label") ? json.get("label").getAsString() : "action." + namespace + "." + name;
        CarId icon = null;
        if (json.has("icon")) {
            icon = CarId.parse(json.get("icon").getAsString());
            if (icon == null) {
                LOGGER.warn("{}（{}）の icon を読めません（名前だけを出します）: {}", where, name, json.get("icon"));
            }
        }
        return new CarPackAction(namespace + ":" + name, labelKey, icon, move, List.copyOf(values));
    }

    /** いまの位置にいちばん近い {@link #values} の番号。 */
    public int indexOf(double position) {
        int best = 0;
        for (int i = 1; i < values.size(); i++) {
            if (Math.abs(values.get(i) - position) < Math.abs(values.get(best) - position)) {
                best = i;
            }
        }
        return best;
    }
}
