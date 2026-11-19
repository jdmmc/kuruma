package com.jdmmc.kurumamod.client.ui;

/**
 * 車まわりの画面（換装・セッティング・座席・H）の色と、タイルの箱。版の {@code ScreenStyle} と同じ値
 * （版のほうには、いま開いているのが車をいじる画面か、を見る口が残っている）。
 */
public final class ScreenStyle {

    /** 選んでいるものの色。<b>90 年代の計器と同じ琥珀寄りの黄色</b>（{@code GaugeTheme} と揃えてある）。 */
    public static final int ACCENT = 0xFFFFC83C;

    public static final int TILE = 0xD0141414;
    public static final int TILE_HOVER = 0xE0202020;
    public static final int BORDER = 0x50FFFFFF;
    public static final int BORDER_HOVER = 0xA0FFFFFF;

    public static final int LABEL = 0xFFE8E8E8;
    /** 黄色の上に載せる文字。<b>白のままだと読めない。</b> */
    public static final int LABEL_ON_ACCENT = 0xFF141414;
    public static final int SUB = 0xFF8A8A8A;
    public static final int HINT = 0xFFB0B0B0;

    /**
     * 一覧の 1 行の下敷き。
     *
     * <p><b>画面を暗くしない代わりに、文字の後ろにだけ敷く。</b>後ろが空でも木でも
     * 同じように読めて、なおかつ車は透けて見える濃さにしてある。</p>
     */
    public static final int ROW = 0x66000000;
    public static final int ROW_ALT = 0x8C000000;

    private ScreenStyle() {
    }

    /**
     * いま開いているのが<b>車をいじる画面</b>（換装・セッティング・座席の調整）か。
     *
     * <p>これらは同じ扱いをする（座席の調整画面は、三人称で車の大きさを見ながら合わせるため）:
     * 車の HUD を引っ込める（どれも下端を使うので重なる）、カメラをショールームの構えにする（版の
     * {@code CarChaseCamera}）。</p>
     */
    public static boolean isCarScreen() {
        UiScreen screen = com.jdmmc.kurumamod.client.race.RaceClient.get().raceScreen();
        return screen instanceof com.jdmmc.kurumamod.client.screen.CarPartScreen
                || screen instanceof com.jdmmc.kurumamod.client.screen.CarTuningScreen
                || screen instanceof com.jdmmc.kurumamod.client.screen.SeatScreen
                || screen instanceof com.jdmmc.kurumamod.client.screen.CarPresetScreen;
    }

    /** スクロールのつまみの幅。 */
    public static final int SCROLL_BAR_WIDTH = 3;

    /**
     * 一覧の右に出すスクロールバー。<b>つまみは黄色（{@link #ACCENT}）、溝は行の下敷きと同じ黒</b>
     * （docs/ui-style.md）。全部が収まっているときは何も描かない。
     *
     * @param top       一覧の上端
     * @param height    一覧の高さ（見えている行のぶん）
     * @param total     行の数
     * @param visible   見えている行の数
     * @param scroll    いちばん上に見えている行の番号
     */
    public static void scrollBar(UiGraphics graphics, int left, int top, int height, int total, int visible, int scroll) {
        if (total <= visible) {
            return;
        }
        graphics.fill(left, top, left + SCROLL_BAR_WIDTH, top + height, ROW_ALT);
        int thumb = Math.max(12, height * visible / total);
        int thumbTop = top + (height - thumb) * scroll / (total - visible);
        graphics.fill(left, thumbTop, left + SCROLL_BAR_WIDTH, thumbTop + thumb, ACCENT);
    }

    /**
     * タイルの箱。<b>選んでいるものは黄色い帯と黄色い枠になる。</b>
     *
     * @param labelHeight 下端の黄色い帯の高さ。<b>高さと同じ値を渡せばタイル全体が黄色くなる</b>
     */
    public static void tileBox(UiGraphics graphics, int left, int top, int width, int height,
                               boolean selected, boolean hovered, int labelHeight) {
        int right = left + width;
        int bottom = top + height;
        graphics.fill(left, top, right, bottom, hovered ? TILE_HOVER : TILE);
        if (selected) {
            graphics.fill(left, bottom - Math.min(labelHeight, height), right, bottom, ACCENT);
        }
        graphics.renderOutline(left, top, width, height, selected ? ACCENT : hovered ? BORDER_HOVER : BORDER);
    }
}
