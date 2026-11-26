package com.jdmmc.kurumamod.client.screen;

import com.jdmmc.kurumamod.client.input.ControllerAction;
import com.jdmmc.kurumamod.client.input.ControllerBinding;
import com.jdmmc.kurumamod.client.input.ControllerInput;
import com.jdmmc.kurumamod.client.input.ForceFeedback;
import com.jdmmc.kurumamod.client.input.Rumble;
import com.jdmmc.kurumamod.client.ui.ScreenStyle;
import com.jdmmc.kurumamod.client.ui.UiButton;
import com.jdmmc.kurumamod.client.ui.UiGraphics;
import com.jdmmc.kurumamod.client.ui.UiKey;
import com.jdmmc.kurumamod.client.ui.UiScreen;
import com.jdmmc.kurumamod.client.ui.UiSlider;
import com.jdmmc.kurumamod.client.ui.UiTooltip;
import com.jdmmc.kurumamod.race.RaceText;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * コントローラの設定画面（J）。版の {@code McUiScreen} に包んで開く。
 *
 * <p><b>ゲームパッドとハンコンの割り当ては別々の組で、どちらも同時に生きている</b>（{@link ControllerInput.Setup}）。
 * いちばん上のタブは「どちらの組の設定を見るか」で、運転に使う方を選ぶものではない（触った方が効く）。</p>
 *
 * <p><b>いちばん上で「ゲームパッド」か「ハンコン」かを選び、左の区切りはそれに合わせて出し分ける</b>（2026-11-19。
 * 以前は区切りが「何を設定するか」で並んでいて、パッドの人にも FFB、ハンコンの人にも振動のページが出た。パッドか
 * ハンコンかを決めるのは「運転」のページのハンドルの行の下の小さな釦で、見つけにくかった）。</p>
 * <ul>
 *   <li>ゲームパッド: 運転（ハンドル・ペダル・サイド・シフトアップ／ダウン）・振動・機器</li>
 *   <li>ハンコン: 運転（ハンドルと回転角・ペダル・クラッチ・サイド）・変速（パドルと H シフター）・FFB・機器</li>
 * </ul>
 * <p>右にその中身（H のメニューと同じページ式）。幅は {@link UiFrame}。<b>つながっている機器の一覧は、どちらにも
 * 共通なので左の区切りに入れず、右上の「機器」のタイルで開く</b>（モードの区切りの中にあると違和感がある、とユーザー）。</p>
 *
 * <h2>決めごと</h2>
 * <ul>
 *   <li><b>状態は目で見せる。</b>軸は棒（ハンドルは中央から左右、ペダルは 0〜100%）、ボタンはランプ。
 *       反転はオンのとき黄色い枠。数字だけでは、ペダルが端まで届いているか・中央が合っているか分からない</li>
 *   <li><b>割り当ては「変更」を押して、割り当てたい軸かボタンを動かす</b>（番号を選ばせると、どれがどれか
 *       分からない）。つながっている機器を全部見ているので、動かした機器ごと割り当たる</li>
 *   <li><b>待ち受けは Esc で取り消し、10 秒で自動的に取り消す。</b>Esc で画面ごと閉じると、閉じたくない人まで閉じる</li>
 *   <li><b>外すのは行ごとの「×」。</b>以前の「待ち受け中にもう一度押すと外す」は、知らなければ見つけられなかった</li>
 *   <li><b>既定に戻すのは 2 段階</b>（1 回目で確認の表示に変わる）。完了の隣で、確認なしに全部消えていた</li>
 *   <li>H シフターは段をゲートの図で見せ、入っている段を光らせる。「順に割り当て」で 1 速から順に入れていけば
 *       まとめて割り当たる</li>
 *   <li>機器のページは、触った機器のランプが光る。名前だけでは、どれがどの機器か分からないことがある</li>
 * </ul>
 *
 * <p>ゲームは止める（{@link #isPauseScreen}）。割り当て中に車が動かないように。</p>
 */
public class ControllerScreen extends UiScreen {

    private static final int MARGIN = 12;
    private static final int MAX_CONTENT = 620;
    private static final int TITLE_Y = 8;
    /** いちばん上の「ゲームパッド／ハンコン」の切り替えの位置と大きさ。 */
    private static final int MODE_Y = 24;
    private static final int MODE_HEIGHT = 20;
    private static final int MODE_WIDTH = 110;
    /** 右上の「機器」のタイルの幅。 */
    private static final int DEVICES_WIDTH = 96;
    /** 区切りと中身の上端（切り替えの下）。 */
    private static final int TOP = MODE_Y + MODE_HEIGHT + 10;
    private static final int SIDEBAR_WIDTH = 84;
    private static final int SIDEBAR_GAP = 10;
    private static final int TAB_HEIGHT = 20;
    private static final int ROW_HEIGHT = 24;
    private static final int LABEL_WIDTH = 74;
    private static final int CHANGE_WIDTH = 48;
    private static final int SMALL = 20;
    private static final int VALUE_WIDTH = 46;
    private static final int GEAR_TILE_HEIGHT = 30;

    /** 待ち受け中に「動いた」と見なす軸の変化量。触っていない軸の揺れを拾わないだけの幅が要る。 */
    private static final double DETECT_THRESHOLD = 0.5;
    /** 待ち受けを自動的に取り消すまでの時間 [ms]。 */
    private static final long LISTEN_TIMEOUT_MS = 10_000L;
    /** 「既定に戻す」の確認を出しておく時間 [ms]。 */
    private static final long RESET_CONFIRM_MS = 4_000L;
    /** 機器のランプが光り続ける時間 [ms]。 */
    private static final long LAMP_MS = 300L;
    /** 機器のランプを点ける軸の変化量。 */
    private static final double LAMP_THRESHOLD = 0.03;

    private static final int COLOR_LISTEN_ROW = 0x40FFC83C;
    private static final int COLOR_BAR_BG = 0x80000000;
    /**
     * 入力のバー・値（%）・機器の数。<b>左の一覧で選んでいるタブと同じ黄色</b>（{@link ScreenStyle#ACCENT}）にして、
     * 画面の色を黒と黄色の 2 つに揃える（以前の水色は、黄色と並んで目に付きすぎた）。
     */
    private static final int COLOR_BAR = ScreenStyle.ACCENT;
    /**
     * 警告（FFB・振動が使えない理由、ハンドルの回転角が足りない）。<b>オレンジだと、使えるときの黄色と
     * 見分けられない</b>ので、割り当てが無いときと同じ赤みの色にする。
     */
    private static final int COLOR_WARN = 0xFFE08080;
    private static final int COLOR_MISSING = 0xFFE08080;
    private static final int COLOR_VALUE = ScreenStyle.ACCENT;

    /** H シフターの段の並び（ゲートの図の左から）。 */
    private static final ControllerAction[] GEARS = {
            ControllerAction.GEAR_REVERSE, ControllerAction.GEAR_1, ControllerAction.GEAR_2, ControllerAction.GEAR_3,
            ControllerAction.GEAR_4, ControllerAction.GEAR_5, ControllerAction.GEAR_6, ControllerAction.GEAR_7,
    };
    /** 「順に割り当て」で聞く順。1 速から上がっていき、最後にバック（入れる場所が機種で違うので最後）。 */
    private static final ControllerAction[] SEQUENCE = {
            ControllerAction.GEAR_1, ControllerAction.GEAR_2, ControllerAction.GEAR_3, ControllerAction.GEAR_4,
            ControllerAction.GEAR_5, ControllerAction.GEAR_6, ControllerAction.GEAR_7, ControllerAction.GEAR_REVERSE,
    };

    private enum Page {
        DRIVING("driving"),
        /** ハンコンのときだけ（パッドのシフトアップ／ダウンは「運転」に置く） */
        SHIFT("shift"),
        /** ハンコンのときだけ。力を出せる版でだけ出す */
        FEEDBACK("feedback"),
        /** ゲームパッドのときだけ。振動させられる版でだけ出す */
        RUMBLE("rumble"),
        /** 左の区切りには出さない（右上の「機器」のタイルで開く） */
        DEVICES("devices");

        private final String id;

        Page(String id) {
            this.id = id;
        }

        RaceText title() {
            return RaceText.translatable("screen.kurumamod.controller.page." + id);
        }
    }

    /** ページは開き直しても覚えておく（H シフターを割り当てている途中で画面を閉じることがある）。 */
    private static Page page = Page.DRIVING;
    /** 見ている組（いちばん上のタブ）。null なら、開いたときに効いている組から始める。 */
    private static ControllerInput.Setup setup;

    private static boolean wheelTab() {
        return setup == ControllerInput.Setup.WHEEL;
    }

    // 並べ方（init で決める）
    private int contentLeft;
    private int contentRight;
    private int bodyLeft;
    private int bodyRight;
    private int footerY;
    private final List<Page> pages = new ArrayList<>();
    private final List<Row> rows = new ArrayList<>();
    private final List<int[]> gearTiles = new ArrayList<>();
    /** 振動のページの種類ごとの行の上端。 */
    private final Map<Rumble.Kind, Integer> rumbleRows = new java.util.EnumMap<>(Rumble.Kind.class);
    /** 行の下に出す説明（折り返して描く）の上端。 */
    private int noteTop;

    // 待ち受け
    private ControllerAction listening;
    private long listenStarted;
    /** 「順に割り当て」で残っている段。空なら 1 つだけの待ち受け。 */
    private final Deque<ControllerAction> sequence = new ArrayDeque<>();
    private int sequenceTotal;
    /** 待ち受けを始めた瞬間の機器ごとの軸とボタン。ここからの変化で判定する。 */
    private final Map<String, float[]> baselineAxes = new HashMap<>();
    private final Map<String, boolean[]> baselineButtons = new HashMap<>();

    // 既定に戻す（2 段階）
    private long resetArmedAt;

    // 機器のランプ
    private final Map<String, float[]> lastAxes = new HashMap<>();
    private final Map<String, Long> lampUntil = new HashMap<>();

    public ControllerScreen() {
        super(RaceText.translatable("screen.kurumamod.controller.title"));
    }

    // ------------------------------------------------------------------
    // 並べる
    // ------------------------------------------------------------------

    @Override
    protected void init() {
        if (setup == null) {
            setup = ControllerInput.activeSetup();
        }
        rows.clear();
        gearTiles.clear();
        rumbleRows.clear();
        pages.clear();
        boolean wheel = wheelTab();
        for (Page each : Page.values()) {
            boolean shown = switch (each) {
                case SHIFT -> wheel;
                case FEEDBACK -> wheel && ForceFeedback.available();
                case RUMBLE -> !wheel && Rumble.available();
                case DEVICES -> false;
                default -> true;
            };
            if (shown) {
                pages.add(each);
            }
        }
        if (!pages.contains(page) && page != Page.DEVICES) {
            page = Page.DRIVING;
        }

        int frameLeft = UiFrame.left(width) + MARGIN;
        int frameRight = UiFrame.right(width) - MARGIN;
        int total = Math.min(frameRight - frameLeft, MAX_CONTENT);
        contentLeft = (frameLeft + frameRight - total) / 2;
        contentRight = contentLeft + total;
        // 機器の一覧は左の区切りを出さず、全幅で見せる（どのモードのページでもないので）
        bodyLeft = page == Page.DEVICES ? contentLeft : contentLeft + SIDEBAR_WIDTH + SIDEBAR_GAP;
        bodyRight = contentRight;
        footerY = height - 28;

        switch (page) {
            case DRIVING -> initDriving();
            case SHIFT -> initShift();
            case FEEDBACK -> initFeedback();
            case RUMBLE -> initRumble();
            case DEVICES -> noteTop = TOP + Math.max(1, ControllerInput.pads().size()) * ROW_HEIGHT + 6;
        }
        initFooter();
    }

    private void initDriving() {
        int y = TOP;
        y = actionRow(ControllerAction.STEER, y);
        if (wheelTab()) {
            // 回転角はハンドルの行のすぐ下に置く（離れていると何の設定か分からない）
            int x = bodyLeft + LABEL_WIDTH;
            if (x + 2 * SMALL + 50 <= bodyRight) {
                addRenderableWidget(UiButton.builder(RaceText.literal("-"), button -> stepRotation(-1))
                        .bounds(x, y + 2, SMALL, 20).build());
                addRenderableWidget(UiButton.builder(RaceText.literal("+"), button -> stepRotation(1))
                        .bounds(x + SMALL + 50, y + 2, SMALL, 20).build());
            }
            y += ROW_HEIGHT;
            y = actionRow(ControllerAction.THROTTLE, y);
            y = actionRow(ControllerAction.BRAKE, y);
            y = actionRow(ControllerAction.CLUTCH, y);
            if (ControllerInput.binding(setup, ControllerAction.CLUTCH).isBound()) {
                y = clutchBiteRow(y);
            }
            y = actionRow(ControllerAction.HANDBRAKE, y);
        } else {
            y = actionRow(ControllerAction.THROTTLE, y);
            y = actionRow(ControllerAction.BRAKE, y);
            // パッドでクラッチを使う人はまずいないので出さない。ただ割り当てが残っていると効く（自動で切れなくなる）ので、
            // 付いているときだけ出して外せるようにする
            if (ControllerInput.binding(setup, ControllerAction.CLUTCH).isBound()) {
                y = actionRow(ControllerAction.CLUTCH, y);
            }
            y = actionRow(ControllerAction.HANDBRAKE, y);
            // パッドには変速のページが無いので、シフトアップ／ダウンはここ
            y = actionRow(ControllerAction.SHIFT_UP, y);
            y = actionRow(ControllerAction.SHIFT_DOWN, y);
        }
        noteTop = y + 6;
    }

    /**
     * クラッチのミートポイント（繋がる幅の中心と幅）。クラッチの行のすぐ下に、2 列で並べる。
     * ペダルの踏みしろは機種で違うので、自分のペダルに合わせてもらう。
     */
    private int clutchBiteRow(int y) {
        int w = bodyRight - bodyLeft;
        int half = (w - 6) / 2;
        addRenderableWidget(new StrengthSlider(bodyLeft, y + 2, half, "screen.kurumamod.controller.clutch_bite",
                ControllerInput.clutchBite(), ControllerInput::setClutchBite)).setTooltip(tip("clutch_bite"));
        addRenderableWidget(new StrengthSlider(bodyLeft + half + 6, y + 2, w - half - 6,
                "screen.kurumamod.controller.clutch_bite_width", ControllerInput.clutchBiteWidth(),
                ControllerInput::setClutchBiteWidth)).setTooltip(tip("clutch_bite_width"));
        return y + ROW_HEIGHT;
    }

    private void stepRotation(int direction) {
        ControllerInput.setWheelRotation(ControllerInput.wheelRotation() + direction * ControllerInput.WHEEL_ROTATION_STEP);
    }

    private void initShift() {
        int y = TOP;
        y = actionRow(ControllerAction.SHIFT_UP, y);
        y = actionRow(ControllerAction.SHIFT_DOWN, y);
        // H シフターのゲート
        y += 16;
        int gap = 4;
        int tile = Math.max(22, Math.min(40, (bodyRight - bodyLeft - gap * (GEARS.length - 1)) / GEARS.length));
        for (int i = 0; i < GEARS.length; i++) {
            gearTiles.add(new int[]{bodyLeft + i * (tile + gap), y, tile, GEAR_TILE_HEIGHT});
        }
        y += GEAR_TILE_HEIGHT + 6;
        int half = Math.min(150, (bodyRight - bodyLeft - 6) / 2);
        if (!sequence.isEmpty()) {
            addRenderableWidget(UiButton.builder(RaceText.translatable("screen.kurumamod.controller.sequence_stop"),
                            button -> stopListening())
                    .bounds(bodyLeft, y, half * 2 + 6, 20).build());
        } else {
            addRenderableWidget(UiButton.builder(RaceText.translatable("screen.kurumamod.controller.sequence"),
                            button -> startSequence())
                    .bounds(bodyLeft, y, half, 20).build());
            addRenderableWidget(UiButton.builder(RaceText.translatable("screen.kurumamod.controller.clear_gears"),
                            button -> {
                                for (ControllerAction gear : GEARS) {
                                    ControllerInput.bind(setup, gear, ControllerBinding.UNBOUND);
                                }
                                rebuildWidgets();
                            })
                    .bounds(bodyLeft + half + 6, y, half, 20).build());
        }
        noteTop = y + 28;
    }

    private void initFeedback() {
        int y = TOP;
        int w = bodyRight - bodyLeft;
        addRenderableWidget(UiButton.builder(
                        RaceText.translatable(ControllerInput.feedbackEnabled()
                                ? "screen.kurumamod.controller.feedback.on"
                                : "screen.kurumamod.controller.feedback.off"),
                        button -> {
                            ControllerInput.setFeedbackEnabled(!ControllerInput.feedbackEnabled());
                            rebuildWidgets();
                        })
                .bounds(bodyLeft, y + 2, w, 20).tooltip(tip("ffb_enabled")).build());
        y += ROW_HEIGHT;
        addRenderableWidget(new StrengthSlider(bodyLeft, y + 2, w, "screen.kurumamod.controller.feedback.strength",
                ControllerInput.feedbackStrength(), ControllerInput::setFeedbackStrength)).setTooltip(tip("strength"));
        y += ROW_HEIGHT;
        // ここから下は 2 列に並べる（1 列ずつだと下の説明が画面の下の釦に掛かる）
        int half = (w - 6) / 2;
        int right = bodyLeft + half + 6;
        // 戻す力。車のキャスター角（諸元）で決まるメカニカルトレールに掛ける好みの倍率。0〜200%、10% 刻み
        addRenderableWidget(new StrengthSlider(bodyLeft, y + 2, half, "screen.kurumamod.controller.feedback.caster",
                ControllerInput.feedbackCaster(), ControllerInput.FEEDBACK_CASTER_MAX, ControllerInput::setFeedbackCaster))
                .setTooltip(tip("caster"));
        // ダンパー。戻す力で回ったハンドルが行き過ぎて往復するのを抑える（戻す力と対になるので隣に置く）
        addRenderableWidget(new StrengthSlider(right, y + 2, w - half - 6, "screen.kurumamod.controller.feedback.damper",
                ControllerInput.feedbackDamper(), ControllerInput::setFeedbackDamper)).setTooltip(tip("damper"));
        y += ROW_HEIGHT;
        // 最小加重。0〜20%、0.5% 刻み（DD では 1〜2% を細かく選ぶので、5% 刻みでは粗い）
        addRenderableWidget(new StrengthSlider(bodyLeft, y + 2, half, "screen.kurumamod.controller.feedback.minimum_force",
                ControllerInput.feedbackMinimumForce(), ControllerInput.FEEDBACK_MINIMUM_FORCE_MAX, 40, 1,
                ControllerInput::setFeedbackMinimumForce)).setTooltip(tip("minimum_force"));
        addRenderableWidget(new StrengthSlider(right, y + 2, w - half - 6, "screen.kurumamod.controller.feedback.kerb",
                ControllerInput.feedbackKerb(), ControllerInput::setFeedbackKerb)).setTooltip(tip("kerb"));
        y += ROW_HEIGHT;
        addRenderableWidget(new StrengthSlider(bodyLeft, y + 2, half, "screen.kurumamod.controller.feedback.slip",
                ControllerInput.feedbackSlip(), ControllerInput::setFeedbackSlip)).setTooltip(tip("slip"));
        addRenderableWidget(new StrengthSlider(right, y + 2, w - half - 6, "screen.kurumamod.controller.feedback.impact",
                ControllerInput.feedbackImpact(), ControllerInput::setFeedbackImpact)).setTooltip(tip("impact"));
        y += ROW_HEIGHT;
        // ロードエフェクトと、その閾値（上り・着地。振動の段差と共通）。閾値は右の列を半分ずつ
        addRenderableWidget(new StrengthSlider(bodyLeft, y + 2, half, "screen.kurumamod.controller.feedback.road",
                ControllerInput.feedbackRoad(), ControllerInput::setFeedbackRoad)).setTooltip(tip("road"));
        addThresholdSliders(right, y + 2, w - half - 6);
        y += ROW_HEIGHT;
        // 限界の重さ。グリップの上限に近づくほど重くする（素の手応えは限界の手前から軽くなる）。向きの反転は右の列へ
        addRenderableWidget(new StrengthSlider(bodyLeft, y + 2, half, "screen.kurumamod.controller.feedback.limit_build",
                ControllerInput.feedbackLimitBuild(), ControllerInput::setFeedbackLimitBuild)).setTooltip(tip("limit_build"));
        addRenderableWidget(UiButton.builder(
                        RaceText.translatable(ControllerInput.feedbackInvert()
                                ? "screen.kurumamod.controller.feedback.inverted"
                                : "screen.kurumamod.controller.feedback.normal"),
                        button -> {
                            ControllerInput.setFeedbackInvert(!ControllerInput.feedbackInvert());
                            rebuildWidgets();
                        })
                .bounds(right, y + 2, w - half - 6, 20).tooltip(tip("invert")).build());
        y += ROW_HEIGHT;
        noteTop = y + 6;
    }

    /**
     * 振動のページ。いちばん上で全体を切り替え、その下に種類ごとの行（左に名前、有効・無効、強さ）。
     * 振動させるのはパッドで運転しているときだけ（ハンコンの直結には FFB があるので振動させない）。
     */
    private void initRumble() {
        int y = TOP;
        int w = bodyRight - bodyLeft;
        boolean on = ControllerInput.rumbleEnabled();
        addRenderableWidget(UiButton.builder(
                        RaceText.translatable(on
                                ? "screen.kurumamod.controller.rumble.on"
                                : "screen.kurumamod.controller.rumble.off"),
                        button -> {
                            ControllerInput.setRumbleEnabled(!ControllerInput.rumbleEnabled());
                            rebuildWidgets();
                        })
                .bounds(bodyLeft, y + 2, w, 20).tooltip(tip("rumble_enabled")).build());
        y += ROW_HEIGHT;
        int x = bodyLeft + LABEL_WIDTH;
        int toggle = Math.min(80, Math.max(40, (bodyRight - x) / 3));
        for (Rumble.Kind kind : Rumble.Kind.values()) {
            rumbleRows.put(kind, y);
            boolean kindOn = ControllerInput.rumbleEnabled(kind);
            UiButton button = addRenderableWidget(UiButton.builder(
                            RaceText.translatable(kindOn
                                    ? "screen.kurumamod.controller.rumble.kind_on"
                                    : "screen.kurumamod.controller.rumble.kind_off"),
                            b -> {
                                ControllerInput.setRumbleEnabled(kind, !ControllerInput.rumbleEnabled(kind));
                                rebuildWidgets();
                            })
                    .bounds(x, y + 2, toggle, 20).tooltip(tip("rumble_" + kind.key())).build());
            button.active = on;
            StrengthSlider slider = addRenderableWidget(new StrengthSlider(x + toggle + 6, y + 2, bodyRight - x - toggle - 6,
                    "screen.kurumamod.controller.feedback.strength",
                    ControllerInput.rumbleStrength(kind), value -> ControllerInput.setRumbleStrength(kind, value)));
            slider.setTooltip(tip("rumble_" + kind.key()));
            slider.active = on && kindOn;
            y += ROW_HEIGHT;
        }
        // 段差の閾値（上り・着地。FFB のロードエフェクトと共通）。段差の行の強さの下にそろえる
        boolean roadOn = on && ControllerInput.rumbleEnabled(Rumble.Kind.ROAD);
        for (RoadThresholdSlider threshold : addThresholdSliders(x + toggle + 6, y + 2, bodyRight - x - toggle - 6)) {
            threshold.active = roadOn;
        }
        y += ROW_HEIGHT;
        noteTop = y + 6;
    }

    private void initFooter() {
        int third = (contentRight - contentLeft - 12) / 3;
        addRenderableWidget(UiButton.builder(
                        RaceText.translatable(ControllerInput.isEnabled()
                                ? "screen.kurumamod.controller.on"
                                : "screen.kurumamod.controller.off"),
                        button -> {
                            ControllerInput.setEnabled(!ControllerInput.isEnabled());
                            rebuildWidgets();
                        })
                .bounds(contentLeft, footerY, third, 20).build());
        boolean armed = resetArmed();
        addRenderableWidget(UiButton.builder(
                        RaceText.translatable(armed
                                ? "screen.kurumamod.controller.reset_confirm"
                                : "screen.kurumamod.controller.reset"),
                        button -> {
                            if (resetArmed()) {
                                // 見ているページの中身を戻す（FFB・振動のページで割り当てを戻しても、画面の値は何も変わらない）
                                switch (page) {
                                    case FEEDBACK -> ControllerInput.resetFeedback();
                                    case RUMBLE -> ControllerInput.resetRumble();
                                    // 割り当てのページは、見ている組（ゲームパッドかハンコン）の割り当てを全部外す。
                                    // 釦の名前は「すべてリセット」（既定＝未割り当てなので「既定に戻す」と言わない。ユーザーの判断）
                                    case DRIVING, SHIFT -> ControllerInput.resetBindings(setup,
                                            java.util.List.of(ControllerAction.values()));
                                    default -> {
                                    }
                                }
                                resetArmedAt = 0L;
                                stopListening();
                            } else {
                                resetArmedAt = System.currentTimeMillis();
                            }
                            rebuildWidgets();
                        })
                .bounds(contentLeft + third + 6, footerY, third, 20).build())
                // 機器の一覧は見るだけで、戻すものが無い
                .active = page != Page.DEVICES;
        addRenderableWidget(UiButton.builder(RaceText.translatable("gui.done"), button -> onClose())
                .bounds(contentRight - third, footerY, third, 20).build());
    }

    /** 操作 1 行（名前・機器と番号・棒かランプ・値・変更・反転・外す）。次の行の y を返す。 */
    private int actionRow(ControllerAction action, int y) {
        ControllerBinding binding = ControllerInput.binding(setup, action);
        int clearX = bodyRight - SMALL;
        int invertX = clearX - SMALL - 2;
        int changeX = invertX - CHANGE_WIDTH - 2;
        boolean waiting = listening == action;
        addRenderableWidget(UiButton.builder(
                        RaceText.translatable(waiting
                                ? "screen.kurumamod.controller.cancel"
                                : "screen.kurumamod.controller.change"),
                        button -> {
                            if (listening == action) {
                                stopListening();
                            } else {
                                listenOne(action);
                            }
                        })
                .bounds(changeX, y + 2, CHANGE_WIDTH, 20).build());
        UiButton invert = addRenderableWidget(UiButton.builder(RaceText.literal("⇅"), button -> {
                    ControllerBinding current = ControllerInput.binding(setup, action);
                    if (current.type() == ControllerBinding.Type.AXIS) {
                        ControllerInput.bind(setup, action, current.inverted());
                    }
                })
                .bounds(invertX, y + 2, SMALL, 20).build());
        // ボタン割り当てには向きが無い
        invert.active = binding.type() == ControllerBinding.Type.AXIS;
        UiButton clear = addRenderableWidget(UiButton.builder(RaceText.literal("×"), button -> {
                    ControllerInput.bind(setup, action, ControllerBinding.UNBOUND);
                    if (listening == action) {
                        stopListening();
                    }
                    rebuildWidgets();
                })
                .bounds(clearX, y + 2, SMALL, 20).build());
        clear.active = binding.isBound();
        rows.add(new Row(action, y, changeX, invert));
        return y + ROW_HEIGHT;
    }

    // ------------------------------------------------------------------
    // 待ち受け
    // ------------------------------------------------------------------

    private void startListening(ControllerAction action) {
        listening = action;
        listenStarted = System.currentTimeMillis();
        // 押しっぱなしのトリガーや、段に入ったままの H シフターを拾わないよう、今の状態を基準にする
        baselineAxes.clear();
        baselineButtons.clear();
        for (ControllerInput.Pad pad : ControllerInput.pads()) {
            baselineAxes.put(pad.id(), pad.axes().clone());
            baselineButtons.put(pad.id(), pad.buttons().clone());
        }
        rebuildWidgets();
    }

    /** 1 つだけ待ち受ける（行の「変更」・ゲートの段）。 */
    private void listenOne(ControllerAction action) {
        sequence.clear();
        sequenceTotal = 0;
        startListening(action);
    }

    private void startSequence() {
        sequence.clear();
        for (ControllerAction gear : SEQUENCE) {
            sequence.add(gear);
        }
        sequenceTotal = sequence.size();
        startListening(sequence.poll());
    }

    private void stopListening() {
        listening = null;
        sequence.clear();
        sequenceTotal = 0;
        rebuildWidgets();
    }

    /** 待ち受け中に、どれかの機器で動いた軸か押されたボタンを拾う。 */
    private void detect() {
        if (listening == null) {
            return;
        }
        if (System.currentTimeMillis() - listenStarted > LISTEN_TIMEOUT_MS) {
            stopListening();
            return;
        }
        for (ControllerInput.Pad pad : ControllerInput.pads()) {
            float[] baseAxes = baselineAxes.get(pad.id());
            boolean[] baseButtons = baselineButtons.get(pad.id());
            if (baseAxes == null || baseButtons == null) {
                // 待ち受けの途中でつないだ機器。今の状態を基準にして次から見る
                baselineAxes.put(pad.id(), pad.axes().clone());
                baselineButtons.put(pad.id(), pad.buttons().clone());
                continue;
            }
            boolean[] buttons = pad.buttons();
            for (int i = 0; i < buttons.length; i++) {
                boolean wasDown = i < baseButtons.length && baseButtons[i];
                if (buttons[i] && !wasDown) {
                    finish(ControllerBinding.button(pad, i));
                    return;
                }
                if (!buttons[i] && wasDown) {
                    // 押したまま始めたボタンは、離したら次に押したときに拾えるようにする
                    baseButtons[i] = false;
                }
            }
            float[] axes = pad.axes();
            for (int i = 0; i < axes.length && i < baseAxes.length; i++) {
                double moved = axes[i] - baseAxes[i];
                if (Math.abs(moved) < DETECT_THRESHOLD) {
                    continue;
                }
                // スティック・ハンドルは静止位置が 0、トリガー・ペダルは端（-1 か 1）。基準値から見分ける
                boolean fullAxis = Math.abs(baseAxes[i]) < 0.5;
                // ハンドルを割り当て直したら、ハンコンかパッドかは機器から推し直す（画面で直せる）
                finish(ControllerBinding.axis(pad, i, moved < 0, fullAxis));
                return;
            }
        }
    }

    private void finish(ControllerBinding binding) {
        ControllerAction action = listening;
        // 同じ軸・ボタンがほかの段に付いていたら外す（H シフターを順に割り当て直したとき、古い割り当てが残らないように）
        if (action.isGear() && binding.type() == ControllerBinding.Type.BUTTON) {
            for (ControllerAction gear : GEARS) {
                ControllerBinding other = ControllerInput.binding(setup, gear);
                if (gear != action && other.type() == binding.type() && other.index() == binding.index()
                        && java.util.Objects.equals(other.device(), binding.device())) {
                    ControllerInput.bind(setup, gear, ControllerBinding.UNBOUND);
                }
            }
        }
        if (action == ControllerAction.STEER && binding.type() == ControllerBinding.Type.AXIS) {
            // 機器の種類から推した印ではなく、見ている組に揃える
            binding = binding.withWheel(wheelTab());
        }
        ControllerInput.bind(setup, action, binding);
        if (!sequence.isEmpty()) {
            // 次の段へ。今入れた段のボタンは押されたままなので、基準に取り込まれて拾われない
            startListening(sequence.poll());
            return;
        }
        listening = null;
        sequenceTotal = 0;
        rebuildWidgets();
    }

    private boolean resetArmed() {
        return resetArmedAt != 0L && System.currentTimeMillis() - resetArmedAt < RESET_CONFIRM_MS;
    }

    // ------------------------------------------------------------------
    // 入力
    // ------------------------------------------------------------------

    @Override
    public boolean keyPressed(UiKey key) {
        // 待ち受け中の Esc は取り消し（画面は閉じない）
        if (key.escape() && listening != null) {
            stopListening();
            return true;
        }
        return super.keyPressed(key);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // いちばん上の段はタブ（ゲームパッド・ハンコン・機器）。どれか 1 つだけが選ばれている
        for (int i = 0; i < 2; i++) {
            if (inside(mouseX, mouseY, modeLeft(i), MODE_Y, MODE_WIDTH, MODE_HEIGHT)) {
                boolean wheel = i == 1;
                boolean changed = wheel != wheelTab();
                if (changed) {
                    setup = wheel ? ControllerInput.Setup.WHEEL : ControllerInput.Setup.PAD;
                }
                // 機器の一覧から押したときも、そのモードの「運転」へ戻る（以前は機器を開いたまま切り替わらなかった）
                if (changed || page == Page.DEVICES) {
                    if (page == Page.DEVICES) {
                        page = Page.DRIVING;
                    }
                    listening = null;
                    sequence.clear();
                    rebuildWidgets();
                }
                return true;
            }
        }
        // 右上の「機器」。開くだけ（トグルにしない。戻るのはゲームパッドかハンコンを押す）
        if (inside(mouseX, mouseY, devicesLeft(), MODE_Y, DEVICES_WIDTH, MODE_HEIGHT)) {
            if (page != Page.DEVICES) {
                page = Page.DEVICES;
                listening = null;
                sequence.clear();
                rebuildWidgets();
            }
            return true;
        }
        // 左の区切り（機器の一覧では出していない）
        for (int i = 0; i < pages.size() && page != Page.DEVICES; i++) {
            int top = TOP + i * (TAB_HEIGHT + 4);
            if (inside(mouseX, mouseY, contentLeft, top, SIDEBAR_WIDTH, TAB_HEIGHT)) {
                if (pages.get(i) != page) {
                    page = pages.get(i);
                    listening = null;
                    sequence.clear();
                    rebuildWidgets();
                }
                return true;
            }
        }
        // H シフターのゲート: 左クリックでその段を割り当て、右クリックで外す
        for (int i = 0; i < gearTiles.size(); i++) {
            int[] t = gearTiles.get(i);
            if (inside(mouseX, mouseY, t[0], t[1], t[2], t[3])) {
                sequence.clear();
                if (button == 1) {
                    ControllerInput.bind(setup, GEARS[i], ControllerBinding.UNBOUND);
                    if (listening == GEARS[i]) {
                        listening = null;
                    }
                    rebuildWidgets();
                } else {
                    listenOne(GEARS[i]);
                }
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /** 右上の「機器」のタイルの左端。 */
    private int devicesLeft() {
        return contentRight - DEVICES_WIDTH;
    }

    /** いちばん上の切り替えの左端（0 がゲームパッド、1 がハンコン）。 */
    private int modeLeft(int index) {
        return contentLeft + index * (MODE_WIDTH + 4);
    }

    private static boolean inside(double x, double y, int left, int top, int w, int h) {
        return x >= left && x < left + w && y >= top && y < top + h;
    }

    // ------------------------------------------------------------------
    // 描く
    // ------------------------------------------------------------------

    @Override
    public void renderBackground(UiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (inWorld()) {
            renderTransparentBackground(graphics);
        } else {
            super.renderBackground(graphics, mouseX, mouseY, partialTick);
        }
        graphics.drawCenteredString(font, title, (contentLeft + contentRight) / 2, TITLE_Y, ScreenStyle.LABEL);

        renderMode(graphics, mouseX, mouseY);

        // 左の区切り。選んでいるものは黄色（押せない灰色にすると、使えないように見える）。機器の一覧では出さない
        for (int i = 0; i < pages.size() && page != Page.DEVICES; i++) {
            int top = TOP + i * (TAB_HEIGHT + 4);
            boolean selected = pages.get(i) == page;
            boolean hovered = inside(mouseX, mouseY, contentLeft, top, SIDEBAR_WIDTH, TAB_HEIGHT);
            ScreenStyle.tileBox(graphics, contentLeft, top, SIDEBAR_WIDTH, TAB_HEIGHT, selected, hovered, TAB_HEIGHT);
            // 言語によっては名前が長いので、枠の幅で詰める
            String name = fit(pages.get(i).title().getString(), SIDEBAR_WIDTH - 10);
            graphics.drawString(font, name, contentLeft + 6, top + 6,
                    selected ? ScreenStyle.LABEL_ON_ACCENT : ScreenStyle.LABEL, false);
        }

        // 行の下敷き
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            int color = listening == row.action ? COLOR_LISTEN_ROW : (i % 2 == 0 ? ScreenStyle.ROW : ScreenStyle.ROW_ALT);
            graphics.fill(bodyLeft, row.y, bodyRight, row.y + ROW_HEIGHT, color);
            if (row.action == ControllerAction.STEER && page == Page.DRIVING && wheelTab()) {
                // 回転角の行も同じ下敷きにして、ハンドルの一部だと分かるように
                graphics.fill(bodyLeft, row.y + ROW_HEIGHT, bodyRight, row.y + 2 * ROW_HEIGHT, color);
            }
        }
    }

    /**
     * いちばん上の「ゲームパッド／ハンコン」と、ハンコンのときだけその横の一言（ハンドルを割り当てて、など）。
     * 選んでいる側は黄色の地に黒い文字（左の区切りと同じ）。
     */
    private void renderMode(UiGraphics graphics, int mouseX, int mouseY) {
        boolean wheel = wheelTab();
        for (int i = 0; i < 2; i++) {
            // 機器の一覧を開いている間は、機器のタブだけを選んでいる見た目にする（2 つ黄色だとどこにいるか分からない）
            boolean selected = page != Page.DEVICES && (i == 1) == wheel;
            int left = modeLeft(i);
            boolean hovered = inside(mouseX, mouseY, left, MODE_Y, MODE_WIDTH, MODE_HEIGHT);
            ScreenStyle.tileBox(graphics, left, MODE_Y, MODE_WIDTH, MODE_HEIGHT, selected, hovered, MODE_HEIGHT);
            String name = fit(RaceText.translatable(i == 1
                    ? "screen.kurumamod.controller.mode.wheel"
                    : "screen.kurumamod.controller.mode.pad").getString(), MODE_WIDTH - 8);
            // 影を付けない（drawCenteredString は影付きで、黄色の地の黒い文字が影と重なって読めなかった）
            graphics.drawString(font, name, left + (MODE_WIDTH - font.width(name)) / 2, MODE_Y + 6,
                    selected ? ScreenStyle.LABEL_ON_ACCENT : ScreenStyle.LABEL, false);
        }
        RaceText text = null;
        int color = ScreenStyle.SUB;
        ControllerBinding steer = ControllerInput.binding(setup, ControllerAction.STEER);
        // パッドのときは何も言わない（「ハンコンが見つかりました」を出していたが、出続けて分かりにくいので消した。ユーザーの判断）
        if (!wheel) {
            text = null;
        } else if (!steer.isBound()) {
            text = RaceText.translatable("screen.kurumamod.controller.mode.bind_steer");
            color = ScreenStyle.ACCENT;
        } else if (steer.type() != ControllerBinding.Type.AXIS) {
            text = RaceText.translatable("screen.kurumamod.controller.mode.steer_button");
            color = COLOR_WARN;
        }
        if (text != null) {
            int x = modeLeft(1) + MODE_WIDTH + 10;
            graphics.drawString(font, fit(text.getString(), devicesLeft() - 8 - x), x, MODE_Y + 6, color, false);
        }

        // 右上の「機器（台数）」。開いているときは黄色。台数が 0 なら灰色の文字
        int count = ControllerInput.pads().size();
        boolean open = page == Page.DEVICES;
        int left = devicesLeft();
        ScreenStyle.tileBox(graphics, left, MODE_Y, DEVICES_WIDTH, MODE_HEIGHT, open,
                inside(mouseX, mouseY, left, MODE_Y, DEVICES_WIDTH, MODE_HEIGHT), MODE_HEIGHT);
        String label = fit(RaceText.translatable("screen.kurumamod.controller.devices_tile", count).getString(),
                DEVICES_WIDTH - 8);
        graphics.drawString(font, label, left + (DEVICES_WIDTH - font.width(label)) / 2, MODE_Y + 6,
                open ? ScreenStyle.LABEL_ON_ACCENT : count == 0 ? ScreenStyle.SUB : ScreenStyle.LABEL, false);
    }

    @Override
    public void render(UiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        detect();
        if (resetArmedAt != 0L && !resetArmed()) {
            resetArmedAt = 0L;
            rebuildWidgets();
        }
        super.render(graphics, mouseX, mouseY, partialTick);

        for (Row row : rows) {
            renderRow(graphics, row);
        }
        switch (page) {
            case DRIVING -> renderDrivingExtras(graphics);
            case SHIFT -> renderGate(graphics, mouseX, mouseY);
            case FEEDBACK -> renderFeedback(graphics);
            case RUMBLE -> renderRumble(graphics);
            case DEVICES -> renderDevices(graphics);
        }
    }

    private void renderRow(UiGraphics graphics, Row row) {
        ControllerBinding binding = ControllerInput.binding(setup, row.action);
        ControllerInput.Pad pad = ControllerInput.padOf(binding);
        int textY = row.y + 8;
        graphics.drawString(font, fit(RaceText.translatable(row.action.translationKey()).getString(), LABEL_WIDTH - 8),
                bodyLeft + 4, textY, ScreenStyle.LABEL, false);

        int valueRight = row.changeX - 6;
        int valueLeft = valueRight - VALUE_WIDTH;
        int barRight = valueLeft - 4;
        int chipLeft = bodyLeft + LABEL_WIDTH;
        int barWidth = Math.max(36, Math.min(120, (barRight - chipLeft) / 2));
        int barLeft = barRight - barWidth;

        // どの機器の、どの軸・ボタンか
        String chip;
        int chipColor = ScreenStyle.SUB;
        if (listening == row.action) {
            long left = Math.max(0L, LISTEN_TIMEOUT_MS - (System.currentTimeMillis() - listenStarted));
            chip = RaceText.translatable("screen.kurumamod.controller.listening", (left + 999L) / 1000L).getString();
            chipColor = ScreenStyle.ACCENT;
        } else if (!binding.isBound()) {
            chip = RaceText.translatable("screen.kurumamod.controller.unbound").getString();
        } else {
            String where = binding.type() == ControllerBinding.Type.AXIS
                    ? RaceText.translatable("screen.kurumamod.controller.axis", binding.index()).getString()
                    : RaceText.translatable("screen.kurumamod.controller.button", binding.index()).getString();
            String device = pad != null ? pad.name() : binding.deviceName();
            chip = device == null ? where : device + " · " + where;
            if (pad == null) {
                chip = RaceText.translatable("screen.kurumamod.controller.missing").getString() + "  " + chip;
                chipColor = COLOR_MISSING;
            } else {
                chipColor = ScreenStyle.LABEL;
            }
        }
        // 待ち受け中は棒の場所まで使って、案内を切らさずに出す
        int chipRight = listening == row.action ? valueRight : barLeft - 6;
        graphics.drawString(font, fit(chip, chipRight - chipLeft), chipLeft, textY, chipColor, false);
        if (listening == row.action) {
            return;
        }

        // 棒かランプと、値
        if (binding.isBound() && pad != null) {
            double value = ControllerInput.value(setup, row.action);
            String text;
            int barTop = row.y + 8;
            int barBottom = row.y + 16;
            if (binding.type() == ControllerBinding.Type.AXIS) {
                graphics.fill(barLeft, barTop, barRight, barBottom, COLOR_BAR_BG);
                if (binding.fullAxis()) {
                    // 中央から左右へ（ハンドル・スティック）
                    int center = (barLeft + barRight) / 2;
                    int end = center + (int) Math.round(value * barWidth / 2.0);
                    graphics.fill(Math.min(center, end), barTop, Math.max(center, end) + 1, barBottom, COLOR_BAR);
                    graphics.fill(center, barTop - 2, center + 1, barBottom + 2, ScreenStyle.SUB);
                } else {
                    int end = barLeft + (int) Math.round(Math.abs(value) * barWidth);
                    graphics.fill(barLeft, barTop, end, barBottom, COLOR_BAR);
                }
                graphics.renderOutline(barLeft - 1, barTop - 1, barWidth + 2, barBottom - barTop + 2, ScreenStyle.BORDER);
                if (row.action == ControllerAction.STEER && wheelTab()) {
                    text = String.format("%+.0f°", ControllerInput.handwheelDegrees());
                } else if (binding.fullAxis() && row.action == ControllerAction.STEER) {
                    text = String.format("%+.0f%%", value * 100.0);
                } else {
                    text = String.format("%.0f%%", Math.abs(value) * 100.0);
                }
            } else {
                // ボタン: ランプ
                boolean on = value > 0.5;
                int lamp = barTop - 1;
                graphics.fill(barLeft, lamp, barLeft + 10, lamp + 10, on ? ScreenStyle.ACCENT : COLOR_BAR_BG);
                graphics.renderOutline(barLeft, lamp, 10, 10, ScreenStyle.BORDER);
                text = on ? "ON" : "—";
            }
            graphics.drawString(font, text, valueRight - font.width(text), textY, COLOR_VALUE, false);
        }
        // 反転がオンなら黄色い枠
        if (binding.type() == ControllerBinding.Type.AXIS && binding.invert()) {
            UiButton invert = row.invert;
            graphics.renderOutline(invert.getX(), invert.getY(), invert.getWidth(), invert.getHeight(), ScreenStyle.ACCENT);
        }
    }

    private void renderDrivingExtras(UiGraphics graphics) {
        Row steerRow = rows.isEmpty() ? null : rows.get(0);
        if (steerRow != null && wheelTab()) {
            int y = steerRow.y + ROW_HEIGHT + 8;
            int rx = bodyLeft + LABEL_WIDTH;
            String rotation = ControllerInput.wheelRotation() + "°";
            if (rx + 2 * SMALL + 50 <= bodyRight) {
                int mid = rx + SMALL + 25;
                graphics.drawCenteredString(font, rotation, mid, y, ScreenStyle.LABEL);
                String lock = RaceText.translatable("screen.kurumamod.controller.lock",
                        (int) ControllerInput.CAR_LOCK_DEGREES * 2).getString();
                int lx = rx + 2 * SMALL + 56;
                graphics.drawString(font, fit(lock, bodyRight - lx), lx, y, ScreenStyle.SUB, false);
            }
        }
        // 説明。回転角がロックに届かないときは、そちらを先に知らせる
        double reach = ControllerInput.wheelRotation() / 2.0 / ControllerInput.CAR_LOCK_DEGREES;
        if (wheelTab() && reach < 1.0) {
            note(graphics, RaceText.translatable("screen.kurumamod.controller.rotation_short",
                    ControllerInput.wheelRotation() / 2, Math.round(reach * 100.0),
                    (int) ControllerInput.CAR_LOCK_DEGREES * 2), COLOR_WARN);
        } else {
            note(graphics, RaceText.translatable(wheelTab()
                    ? "screen.kurumamod.controller.hint_wheel"
                    : "screen.kurumamod.controller.hint"), ScreenStyle.HINT);
        }
    }

    private void renderGate(UiGraphics graphics, int mouseX, int mouseY) {
        if (gearTiles.isEmpty()) {
            return;
        }
        int[] first = gearTiles.get(0);
        graphics.drawString(font, RaceText.translatable("screen.kurumamod.controller.shifter"),
                bodyLeft, first[1] - 12, ScreenStyle.LABEL, false);
        int selected = ControllerInput.selectedGear();
        for (int i = 0; i < GEARS.length; i++) {
            int[] t = gearTiles.get(i);
            ControllerAction gear = GEARS[i];
            boolean bound = ControllerInput.binding(setup, gear).isBound();
            boolean engaged = bound && selected == gear.gear();
            boolean hovered = inside(mouseX, mouseY, t[0], t[1], t[2], t[3]);
            ScreenStyle.tileBox(graphics, t[0], t[1], t[2], t[3], engaged, hovered, t[3]);
            if (listening == gear) {
                graphics.renderOutline(t[0] - 1, t[1] - 1, t[2] + 2, t[3] + 2, ScreenStyle.ACCENT);
            }
            String label = gear.gear() < 0 ? "R" : Integer.toString(gear.gear());
            int color = engaged ? ScreenStyle.LABEL_ON_ACCENT : bound ? ScreenStyle.LABEL : ScreenStyle.SUB;
            graphics.drawString(font, label, t[0] + (t[2] - font.width(label)) / 2, t[1] + 6, color, false);
            String sub = bound ? "" : RaceText.translatable("screen.kurumamod.controller.gear_unbound").getString();
            if (!sub.isEmpty()) {
                graphics.drawCenteredString(font, fit(sub, t[2] - 2), t[0] + t[2] / 2, t[1] + 18, ScreenStyle.SUB);
            }
        }
        // 今の段
        RaceText now;
        if (listening != null && listening.isGear()) {
            String gearName = RaceText.translatable(listening.translationKey()).getString();
            now = sequenceTotal == 0
                    ? RaceText.translatable("screen.kurumamod.controller.put_gear", gearName)
                    : RaceText.translatable("screen.kurumamod.controller.put_gear_seq", gearName,
                    sequenceTotal - sequence.size(), sequenceTotal);
        } else if (selected == com.jdmmc.kurumamod.physics.CarInput.NO_GEAR_SELECT) {
            now = RaceText.translatable("screen.kurumamod.controller.shifter_none");
        } else if (selected == 0) {
            now = RaceText.translatable("screen.kurumamod.controller.shifter_neutral");
        } else {
            String gearName = RaceText.translatable(selected < 0 ? ControllerAction.GEAR_REVERSE.translationKey()
                    : ControllerAction.values()[ControllerAction.GEAR_1.ordinal() + selected - 1].translationKey())
                    .getString();
            now = RaceText.translatable("screen.kurumamod.controller.shifter_now", gearName);
        }
        int nowColor = listening != null && listening.isGear() ? ScreenStyle.ACCENT : COLOR_VALUE;
        RaceText heading = RaceText.translatable("screen.kurumamod.controller.shifter");
        int nowX = bodyLeft + font.width(heading) + 10;
        graphics.drawString(font, fit(now.getString(), bodyRight - nowX), nowX, first[1] - 12, nowColor, false);
        note(graphics, RaceText.translatable("screen.kurumamod.controller.hint_shifter"), ScreenStyle.HINT);
    }

    private void renderDevices(UiGraphics graphics) {
        List<ControllerInput.Pad> pads = ControllerInput.pads();
        long now = System.currentTimeMillis();
        if (pads.isEmpty()) {
            graphics.drawString(font, RaceText.translatable("screen.kurumamod.controller.none"),
                    bodyLeft + 4, TOP + 8, ScreenStyle.SUB, false);
        }
        for (int i = 0; i < pads.size(); i++) {
            ControllerInput.Pad pad = pads.get(i);
            int y = TOP + i * ROW_HEIGHT;
            graphics.fill(bodyLeft, y, bodyRight, y + ROW_HEIGHT, i % 2 == 0 ? ScreenStyle.ROW : ScreenStyle.ROW_ALT);
            // 触ったらランプを点ける
            if (moved(pad)) {
                lampUntil.put(pad.id(), now + LAMP_MS);
            }
            boolean lit = lampUntil.getOrDefault(pad.id(), 0L) > now;
            graphics.fill(bodyLeft + 6, y + 7, bodyLeft + 16, y + 17, lit ? ScreenStyle.ACCENT : COLOR_BAR_BG);
            graphics.renderOutline(bodyLeft + 6, y + 7, 10, 10, ScreenStyle.BORDER);
            String kind = RaceText.translatable(pad.gamepad()
                    ? "screen.kurumamod.controller.kind_gamepad"
                    : pad.wheel() ? "screen.kurumamod.controller.kind_wheel"
                    : "screen.kurumamod.controller.kind_raw").getString();
            String counts = RaceText.translatable("screen.kurumamod.controller.counts",
                    pad.axes().length, pad.buttons().length).getString();
            String right = kind + "  " + counts;
            int rightX = bodyRight - 6 - font.width(right);
            graphics.drawString(font, right, rightX, y + 8, ScreenStyle.SUB, false);
            graphics.drawString(font, fit(pad.name(), rightX - bodyLeft - 30), bodyLeft + 22, y + 8, ScreenStyle.LABEL, false);
        }
        note(graphics, RaceText.translatable("screen.kurumamod.controller.hint_devices"), ScreenStyle.HINT);
    }

    /** 前のフレームから軸が動いたか、ボタンが押されているか。 */
    private boolean moved(ControllerInput.Pad pad) {
        float[] axes = pad.axes();
        float[] last = lastAxes.put(pad.id(), axes.clone());
        for (boolean button : pad.buttons()) {
            if (button) {
                return true;
            }
        }
        if (last == null || last.length != axes.length) {
            return false;
        }
        for (int i = 0; i < axes.length; i++) {
            if (Math.abs(axes[i] - last[i]) > LAMP_THRESHOLD) {
                return true;
            }
        }
        return false;
    }

    /** 行の下の説明。幅に合わせて折り返す。 */
    private void note(UiGraphics graphics, RaceText text, int color) {
        note(graphics, text, color, noteTop);
    }

    /** {@code top} から折り返して書く。書き終わった次の行の高さを返す。 */
    private int note(UiGraphics graphics, RaceText text, int color, int top) {
        int y = top;
        for (RaceText line : font.split(text, bodyRight - bodyLeft)) {
            if (y > footerY - 12) {
                break;
            }
            graphics.drawString(font, line, bodyLeft, y, color, false);
            y += 11;
        }
        return y;
    }

    /**
     * FFB のページの下。<b>いま力を出せるか、出せないならなぜか</b>を 1 行（折り返して数行）出し、その下に説明。
     * 効かないときに、ログを見なくても理由が分かるように（設定・割り当て・機器・SDL3 のどこで止まっているか）。
     */
    private void renderFeedback(UiGraphics graphics) {
        ForceFeedback.State state = ForceFeedback.state();
        String name = state.pad() != null ? state.pad().name() : "";
        String key;
        int color = COLOR_WARN;
        switch (state.status()) {
            case READY -> {
                key = "ready";
                color = COLOR_VALUE;
            }
            case DISABLED -> {
                key = "disabled";
                color = ScreenStyle.SUB;
            }
            case NOT_WHEEL -> {
                key = "not_wheel";
                color = ScreenStyle.SUB;
            }
            case NO_DEVICE -> key = "no_device";
            case NO_SDL -> key = "no_sdl";
            // ゲームパッドとして開けた機器は、SDL が力を出す相手にしない（Xbox モードのハンコンなど）
            case NOT_HAPTIC -> key = state.pad() != null && state.pad().gamepad() ? "not_haptic_gamepad" : "not_haptic";
            case NO_CONSTANT -> key = "no_constant";
            case BUSY -> key = "busy";
            default -> key = "ready";
        }
        int y = note(graphics, RaceText.translatable("screen.kurumamod.controller.feedback.status." + key, name),
                color, noteTop);
        if (state.status() != ForceFeedback.Status.NOT_WHEEL && state.status() != ForceFeedback.Status.DISABLED) {
            note(graphics, RaceText.translatable("screen.kurumamod.controller.hint_feedback"), ScreenStyle.HINT, y + 6);
        }
    }

    /** 振動のページ。種類ごとの名前と、いま振動させられるか（だめならなぜか）、その下に説明。 */
    private void renderRumble(UiGraphics graphics) {
        for (Map.Entry<Rumble.Kind, Integer> entry : rumbleRows.entrySet()) {
            String label = RaceText.translatable("screen.kurumamod.controller.rumble.kind." + entry.getKey().key()).getString();
            graphics.drawString(font, fit(label, LABEL_WIDTH - 8), bodyLeft, entry.getValue() + 8, ScreenStyle.LABEL, false);
        }
        Rumble.State state = Rumble.state();
        String key;
        int color = COLOR_WARN;
        switch (state.status()) {
            case READY -> {
                key = "ready";
                color = COLOR_VALUE;
            }
            case DISABLED -> {
                key = "disabled";
                color = ScreenStyle.SUB;
            }
            case DIRECT_STEER -> {
                key = "direct";
                color = ScreenStyle.SUB;
            }
            default -> key = "no_device";
        }
        String name = state.pad() != null ? state.pad().name() : "";
        int y = note(graphics, RaceText.translatable("screen.kurumamod.controller.rumble.status." + key, name), color, noteTop);
        note(graphics, RaceText.translatable("screen.kurumamod.controller.hint_rumble"), ScreenStyle.HINT, y + 6);
    }

    private String fit(String text, int maxWidth) {
        if (maxWidth <= 0) {
            return "";
        }
        if (font.width(text) <= maxWidth) {
            return text;
        }
        return font.plainSubstrByWidth(text, Math.max(0, maxWidth - font.width("…"))) + "…";
    }

    /** 割り当て画面では車が動かないよう、ゲームを止める。 */
    @Override
    public boolean isPauseScreen() {
        return true;
    }

    private record Row(ControllerAction action, int y, int changeX, UiButton invert) {
    }

    /** ロードエフェクトの閾値の 2 本（左が上り、右が着地）を、幅を半分ずつで並べる。 */
    private RoadThresholdSlider[] addThresholdSliders(int x, int y, int width) {
        int each = (width - 6) / 2;
        RoadThresholdSlider step = addRenderableWidget(new RoadThresholdSlider(x, y, each,
                "screen.kurumamod.controller.step_threshold",
                ControllerInput.stepThreshold(), ControllerInput::setStepThreshold));
        step.setTooltip(tip("step_threshold"));
        RoadThresholdSlider landing = addRenderableWidget(new RoadThresholdSlider(x + each + 6, y, width - each - 6,
                "screen.kurumamod.controller.landing_threshold",
                ControllerInput.landingThreshold(), ControllerInput::setLandingThreshold));
        landing.setTooltip(tip("landing_threshold"));
        return new RoadThresholdSlider[]{step, landing};
    }

    /** カーソルを当てたときの説明（{@code screen.kurumamod.controller.tip.<名前>}）。FFB と振動のページの項目に付ける。 */
    private static UiTooltip tip(String name) {
        return UiTooltip.create(RaceText.translatable("screen.kurumamod.controller.tip." + name));
    }

    /** ロードエフェクトの閾値（1/16 ブロック単位、1〜16）。上り・着地それぞれ。FFB と振動で共通の値。 */
    private static final class RoadThresholdSlider extends UiSlider {

        private static final int MIN = 1;
        private static final int MAX = ControllerInput.ROAD_THRESHOLD_MAX;

        private final String key;
        private final java.util.function.IntConsumer setter;

        RoadThresholdSlider(int x, int y, int width, String key, int value, java.util.function.IntConsumer setter) {
            super(x, y, width, 20, RaceText.empty(), (value - MIN) / (double) (MAX - MIN));
            this.key = key;
            this.setter = setter;
            updateMessage();
        }

        private int stepped() {
            return MIN + (int) Math.round(value * (MAX - MIN));
        }

        @Override
        protected void updateMessage() {
            setMessage(RaceText.translatable(key, stepped()));
        }

        @Override
        protected void applyValue() {
            setter.accept(stepped());
        }
    }

    /** 強さ（0〜100%、5% 刻み）。フォースフィードバックと振動で使う。 */
    private static final class StrengthSlider extends UiSlider {

        private final String key;
        /** 右端の値（1 なら 100%）。 */
        private final double max;
        /** つまみの刻みの数（右端までを何等分するか）と、% の小数の桁数。 */
        private final int steps;
        private final int decimals;
        private final java.util.function.DoubleConsumer setter;

        StrengthSlider(int x, int y, int width, String key, double value, java.util.function.DoubleConsumer setter) {
            this(x, y, width, key, value, 1.0, setter);
        }

        StrengthSlider(int x, int y, int width, String key, double value, double max,
                       java.util.function.DoubleConsumer setter) {
            this(x, y, width, key, value, max, 20, 0, setter);
        }

        StrengthSlider(int x, int y, int width, String key, double value, double max, int steps, int decimals,
                       java.util.function.DoubleConsumer setter) {
            super(x, y, width, 20, RaceText.empty(), value / max);
            this.key = key;
            this.max = max;
            this.steps = steps;
            this.decimals = decimals;
            this.setter = setter;
            updateMessage();
        }

        private double stepped() {
            return Math.round(value * steps) / (double) steps * max;
        }

        @Override
        protected void updateMessage() {
            double percent = stepped() * 100.0;
            Object shown = decimals <= 0 ? (Object) Math.round(percent)
                    : String.format(java.util.Locale.ROOT, "%." + decimals + "f", percent);
            setMessage(RaceText.translatable(key, shown));
        }

        @Override
        protected void applyValue() {
            setter.accept(stepped());
        }
    }
}
