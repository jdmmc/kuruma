package com.jdmmc.kurumamod.tuning;

import com.jdmmc.kurumamod.physics.CarSpec;
import org.jetbrains.annotations.Nullable;

/**
 * 調整画面でいじれる諸元 1 項目の定義。
 *
 * <p>「どう読むか・どう書くか・どの範囲か・どう表示するか」を 1 か所にまとめてあるので、
 * 項目を増やすときは {@link Tunables} に 1 行足すだけで、画面もパケットも自動で追従する。
 * 画面（クライアント）とパケット（サーバー）の両方から使うため共通コードに置く。</p>
 *
 * <p>範囲と表示は<b>表示単位</b>（度、km/h、cm など）で持ち、{@code unitScale} を掛けて
 * 内部単位（ラジアン、m/s、m）に直す。</p>
 */
public record TunableParameter(
        String name,
        double min,
        double max,
        Scale scale,
        double unitScale,
        String format,
        Getter getter,
        Setter setter,
        @Nullable Detail detail,
        boolean wheelIgnored) {

    /** 諸元から値を読む。 */
    public interface Getter {
        double get(CarSpec spec);
    }

    /** 諸元へ値を書く。値は内部単位。 */
    public interface Setter {
        void set(CarSpec.Builder builder, double internalValue);
    }

    /**
     * 数値だけでは硬さの体感が分からない項目に添える補足（沈み込み量など）。
     *
     * <p>返すのは {@link String} か {@link Text}。<b>言葉を含むなら必ず {@link Text} で返すこと。</b>
     * 文字列はそのまま画面に出るので、日本語を書くと英語の画面にも日本語が出る。
     * {@link String} で返してよいのは数字・記号・言語に依らない略号（FR、LSD、ON/OFF）だけ。</p>
     */
    public interface Detail {
        Object of(CarSpec spec);
    }

    /**
     * 翻訳して出す補足。画面側で {@code Component.translatable(key, args)} に直す。
     *
     * <p>{@code Component} を直接返さないのは、このパッケージを Minecraft 抜きで
     * {@code javac} に通して検算できるようにしておくため。{@code args} に {@link Text} を
     * 入れ子にしてもよい。</p>
     */
    public record Text(String key, Object... args) {
    }

    /** スライダーの目盛りの割り当て方。 */
    public enum Scale {
        /** 等間隔。 */
        LINEAR,
        /**
         * 対数。バネ定数のように「2 倍」が意味を持つ量に使う。
         * 線形にすると変化の分かりやすい側が目盛りの端に潰れてしまう。
         */
        LOG
    }

    public static TunableParameter linear(String name, double min, double max, String format,
                                          Getter getter, Setter setter) {
        return new TunableParameter(name, min, max, Scale.LINEAR, 1.0, format, getter, setter, null, false);
    }

    public static TunableParameter log(String name, double min, double max, String format,
                                       Getter getter, Setter setter) {
        return new TunableParameter(name, min, max, Scale.LOG, 1.0, format, getter, setter, null, false);
    }

    /** 表示単位から内部単位への係数を設定する（度→ラジアンなら PI/180）。 */
    public TunableParameter unit(double unitScale) {
        return new TunableParameter(name, min, max, scale, unitScale, format, getter, setter, detail, wheelIgnored);
    }

    public TunableParameter detail(Detail detail) {
        return new TunableParameter(name, min, max, scale, unitScale, format, getter, setter, detail, wheelIgnored);
    }

    /**
     * ハンコンの直結（{@code CarInput#directSteer}）では物理が読まない項目にする。
     * キーボードの 0/100 やパッドの舵を整えるための補助で、手元のハンドル・ペダルの位置を
     * そのまま使う直結では通らない。調整画面はハンコンで運転している人に、この項目を効かない見た目で出す。
     */
    public TunableParameter ignoredByWheel() {
        return new TunableParameter(name, min, max, scale, unitScale, format, getter, setter, detail, true);
    }

    /** 項目名の翻訳キー。 */
    public String translationKey() {
        return "tuning.kurumamod." + name;
    }

    /** 項目名にマウスを乗せたときに出す解説の翻訳キー。 */
    public String tooltipKey() {
        return translationKey() + ".tooltip";
    }

    /** 値の書式の翻訳キー。名前と値を別に置くことで、画面側で列を分けて並べられる。 */
    public String valueKey() {
        return "tuning.kurumamod." + name + ".value";
    }

    // ------------------------------------------------------------------
    // 値の読み書き
    // ------------------------------------------------------------------

    /** 内部単位の値。パケットで送るのはこちら。 */
    public double internalValue(CarSpec spec) {
        return getter.get(spec);
    }

    /** 範囲の下限（内部単位）。スライダーの左端。 */
    public double minInternal() {
        return min * unitScale;
    }

    /** 範囲の上限（内部単位）。スライダーの右端。 */
    public double maxInternal() {
        return max * unitScale;
    }

    /**
     * 内部単位の値を範囲へ丸める。上に外れたら上限、下に外れたら下限。
     *
     * <p>カーパックの諸元に使う（{@code CarTypeLoader}）。手で書かれる値なので、
     * 度で書いた角度（32 度のつもりの 32 ラジアン）のような桁違いが混ざる。</p>
     */
    public double clampInternal(double internalValue) {
        return Math.max(minInternal(), Math.min(maxInternal(), internalValue));
    }

    public void applyInternal(CarSpec.Builder builder, double internalValue) {
        setter.set(builder, internalValue);
    }

    /** 表示単位の値。 */
    public double displayValue(CarSpec spec) {
        return getter.get(spec) / unitScale;
    }

    public void applyDisplay(CarSpec.Builder builder, double displayValue) {
        setter.set(builder, clampDisplay(displayValue) * unitScale);
    }

    /**
     * その項目が素の値のままか。
     *
     * <p><b>比べる相手は「いま乗っている車種の諸元」であって {@link CarSpec#DEFAULT} ではない。</b>
     * カーパックの車に乗ったとき、その車がもともと持っている値まで「変更済み」の色で
     * 出てしまうと、自分がいじった項目が分からなくなる。</p>
     */
    public boolean isDefault(CarSpec spec, CarSpec base) {
        return getter.get(spec) == getter.get(base);
    }

    // ------------------------------------------------------------------
    // スライダーの位置（0〜1）との相互変換
    // ------------------------------------------------------------------

    public double displayFromSlider(double fraction) {
        return switch (scale) {
            case LINEAR -> min + (max - min) * fraction;
            case LOG -> min * Math.pow(max / min, fraction);
        };
    }

    public double sliderFromDisplay(double displayValue) {
        double v = clampDisplay(displayValue);
        return switch (scale) {
            case LINEAR -> (v - min) / (max - min);
            case LOG -> Math.log(v / min) / Math.log(max / min);
        };
    }

    public double sliderPosition(CarSpec spec) {
        return sliderFromDisplay(displayValue(spec));
    }

    private double clampDisplay(double value) {
        return Math.max(min, Math.min(max, value));
    }

    /** ラベルに差し込む値。補足がある項目は 2 つ返す。 */
    public Object[] labelArguments(CarSpec spec) {
        String value = String.format(format, displayValue(spec));
        return detail == null ? new Object[]{value} : new Object[]{value, detail.of(spec)};
    }
}
