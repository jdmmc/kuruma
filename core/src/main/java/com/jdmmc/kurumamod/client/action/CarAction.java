package com.jdmmc.kurumamod.client.action;

import com.jdmmc.kurumamod.car.CarId;
import com.jdmmc.kurumamod.race.RaceText;
import org.jetbrains.annotations.Nullable;

/**
 * 車に対して実行できること 1 つ（降りる・ライト・クラクションなど）。アクションのラジアルメニュー
 * （{@code ActionWheelScreen}）に並ぶ単位で、一覧は {@link CarActions} が持つ。
 *
 * <p><b>キーに縛られない。</b>キーを持つアクションはキーからも同じ処理を呼ぶが（{@code CarDriver}）、
 * キーを持たないアクション（クラクション、これからカーパックが足すもの）も同じ形で並べられる。</p>
 */
public interface CarAction {

    /** 見分けるための名前（{@code "kurumamod:horn"} の形。カーパックのものはパックの名前空間）。 */
    String id();

    /** 輪の枠に出す短い名前。 */
    RaceText label();

    /**
     * いま実行できない理由。実行できるなら null。
     *
     * <p>実行できないものも輪には並べたまま灰色にする（出したり消したりすると、位置で覚えた向きがずれる）。</p>
     */
    @Nullable
    default RaceText blocked() {
        return null;
    }

    /** 入り切りのあるアクションのいまの状態（輪にランプを出す）。入り切りが無ければ null。 */
    @Nullable
    default Boolean lit() {
        return null;
    }

    /**
     * 同じことをするキーがあれば、その操作ヘルプの翻訳キー（{@code help.kurumamod.headlights} など）。
     * 輪の真ん中にキーの名前を出すのに使う（割り当てを変えていれば追従する）。無ければ null。
     */
    @Nullable
    default String helpKey() {
        return null;
    }

    /**
     * 輪に出すアイコン。<b>白い絵</b>（透明の地に白。色は輪が掛ける——ふつうは文字の色、選んでいるときは黒、
     * 実行できないときは灰色）。無ければ名前だけを出す。
     */
    @Nullable
    default Icon icon() {
        return null;
    }

    /**
     * テクスチャの中の四角 1 つ。
     *
     * @param texture       テクスチャ（{@code kurumamod:textures/gui/action_icons.png} の形）
     * @param u             左上 [px]
     * @param size          1 辺 [px]（正方形）
     * @param textureWidth  テクスチャ全体の大きさ [px]
     */
    record Icon(CarId texture, int u, int v, int size, int textureWidth, int textureHeight) {

        /** 1 枚まるごとがアイコンの正方形のテクスチャ。 */
        public static Icon whole(CarId texture, int size) {
            return new Icon(texture, 0, 0, size, size, size);
        }
    }

    void run();
}
