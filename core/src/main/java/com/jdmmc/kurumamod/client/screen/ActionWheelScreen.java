package com.jdmmc.kurumamod.client.screen;

import com.jdmmc.kurumamod.client.CarClient;
import com.jdmmc.kurumamod.client.action.CarAction;
import com.jdmmc.kurumamod.client.action.CarActions;
import com.jdmmc.kurumamod.client.input.CarDriver;
import com.jdmmc.kurumamod.client.race.RaceClient;
import com.jdmmc.kurumamod.client.ui.GaugeShapes;
import com.jdmmc.kurumamod.client.ui.ScreenStyle;
import com.jdmmc.kurumamod.client.ui.UiGraphics;
import com.jdmmc.kurumamod.client.ui.UiKey;
import com.jdmmc.kurumamod.client.ui.UiScreen;
import com.jdmmc.kurumamod.race.RaceText;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * アクションの輪。乗っている間、スニークのキー（既定は Shift）を<b>押している間だけ</b>出て、マウスを倒した向きの
 * アクションを、キーを離した瞬間に実行する。並ぶものは {@link CarActions}。
 *
 * <ul>
 *   <li><b>走りながら使う。</b>ゲームを止めず、背景も暗くせず、開いたまま運転できる（{@code CarDriver#isDrivableScreen}）</li>
 *   <li><b>向きだけで選ぶ。</b>輪の外まで倒しても、その向きの枠が選ばれる（狙って止める必要が無い）</li>
 *   <li><b>ちょんと押してすぐ離したら出したままにする。</b>押しっぱなしにできない人・したくない人は、
 *       そのままクリックで選べる。もう一度キーを押すか Esc で閉じる</li>
 *   <li>1 周に入りきらないぶんはページに分け、ホイールで送る</li>
 * </ul>
 */
public final class ActionWheelScreen extends UiScreen {

    /** 1 周に並べる数。これより多いとページに分ける。 */
    private static final int PER_PAGE = 8;
    /** これ以内に何も選ばず離したら「ちょんと押した」とみなして出したままにする [ティック]。 */
    private static final int TAP_TICKS = 5;

    private static final float MAX_OUTER_RADIUS = 118.0F;
    /** 内側の半径（外側に対する割合）。 */
    private static final float INNER_SHARE = 0.40F;
    /** これより内側は「どれも選んでいない」。真ん中に戻せば取り消せる。 */
    private static final float DEAD_SHARE = 0.26F;
    /** 枠どうしのすき間 [度]（片側ぶん）。 */
    private static final float GAP_DEGREES = 1.2F;

    /** アイコンの大きさ [画面の px]。 */
    private static final int ICON_SIZE = 16;

    private static final int BLOCKED_FILL = 0xE0303030;
    private static final int LAMP_OFF = 0x80000000;
    /** 実行できない理由の色（docs/ui-style.md の警告）。 */
    private static final int WARNING = 0xFFE08080;

    private final List<CarAction> actions = CarActions.all();
    /** アクションと同じことをするキーの名前（操作ヘルプから引く）。 */
    private final Map<String, String> keyNames = new HashMap<>();

    private int page;
    private int ticks;
    /** 出したままにしているか（キーを離しても閉じない。クリックで選ぶ）。 */
    private boolean sticky;
    private boolean wasHeld = true;
    private double mouseX = Double.NaN;
    private double mouseY;

    public ActionWheelScreen() {
        super(RaceText.translatable("screen.kurumamod.actions.title"));
    }

    @Override
    protected void init() {
        keyNames.clear();
        for (CarClient.HelpLine line : CarClient.get().helpLines()) {
            keyNames.put(line.descriptionKey(), line.key());
        }
    }

    private int pages() {
        return Math.max(1, (actions.size() + PER_PAGE - 1) / PER_PAGE);
    }

    /** いまのページに並ぶ数。 */
    private int slots() {
        return Math.max(1, Math.min(PER_PAGE, actions.size() - page * PER_PAGE));
    }

    private float outerRadius() {
        return Math.min(MAX_OUTER_RADIUS, Math.min(width, height) / 2.0F - 14.0F);
    }

    /** マウスが向いている枠（ページの中の番号）。真ん中にあれば -1。 */
    private int hoveredSlot() {
        if (Double.isNaN(mouseX) || actions.isEmpty()) {
            return -1;
        }
        double dx = mouseX - width / 2.0;
        double dy = mouseY - height / 2.0;
        if (Math.hypot(dx, dy) < outerRadius() * DEAD_SHARE) {
            return -1;
        }
        int slots = slots();
        double step = 360.0 / slots;
        // 真上が 0 番、そこから時計回り（画面は下が +y なので atan2 がそのまま時計回りになる）
        double fromTop = Math.toDegrees(Math.atan2(dy, dx)) + 90.0 + step / 2.0;
        fromTop = ((fromTop % 360.0) + 360.0) % 360.0;
        return Math.min(slots - 1, (int) (fromTop / step));
    }

    private CarAction hoveredAction() {
        int slot = hoveredSlot();
        return slot < 0 ? null : actions.get(page * PER_PAGE + slot);
    }

    @Override
    public void tick() {
        ticks++;
        boolean held = CarDriver.actionsHeld();
        if (sticky) {
            // 出したままのときは、もう一度押したら閉じる
            if (held && !wasHeld) {
                onClose();
            }
        } else if (!held) {
            CarAction action = hoveredAction();
            if (action != null) {
                run(action);
            } else if (ticks <= TAP_TICKS) {
                sticky = true;
            } else {
                onClose();
            }
        }
        wasHeld = held;
    }

    /** 閉じてから実行する（画面を開くアクションは、輪が開いたままだと開けない）。 */
    private void run(CarAction action) {
        RaceText blocked = action.blocked();
        onClose();
        if (blocked != null) {
            // 黙って閉じると壊れているように見えるので理由を出す
            RaceClient.get().overlayMessage(blocked);
            return;
        }
        action.run();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        CarAction action = hoveredAction();
        if (action != null && button == 0) {
            run(action);
        } else {
            // 真ん中か、左以外のボタンは取り消し
            onClose();
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int pages = pages();
        if (pages > 1 && scrollY != 0.0) {
            page = Math.floorMod(page + (scrollY < 0.0 ? 1 : -1), pages);
        }
        return true;
    }

    /** Esc で閉じる。ほかのキーは画面で使わない（運転のキーは {@code CarDriver} が物理的な状態を直接読む）。 */
    @Override
    public boolean keyPressed(UiKey key) {
        if (key.escape()) {
            onClose();
        }
        return true;
    }

    /** 走りながら出すので暗くしない。 */
    @Override
    public void renderBackground(UiGraphics graphics, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void render(UiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        if (actions.isEmpty()) {
            return;
        }
        float cx = width / 2.0F;
        float cy = height / 2.0F;
        float outer = outerRadius();
        float inner = outer * INNER_SHARE;
        int slots = slots();
        float step = 360.0F / slots;
        // 1 つしか無いページは輪を切らない（すき間を空けると欠けて見える）
        float gap = slots == 1 ? 0.0F : GAP_DEGREES;
        int hovered = hoveredSlot();

        // 図形を先に全部描く（文字は flush のあと。26.3 は描いた順で重なる）
        for (int i = 0; i < slots; i++) {
            CarAction action = actions.get(page * PER_PAGE + i);
            float mid = -90.0F + step * i;
            float from = mid - step / 2.0F + gap;
            float to = mid + step / 2.0F - gap;
            boolean hot = i == hovered;
            boolean blocked = action.blocked() != null;
            int fill = !hot ? ScreenStyle.TILE : blocked ? BLOCKED_FILL : ScreenStyle.ACCENT;
            GaugeShapes.arc(graphics, cx, cy, inner, outer, from, to, fill);
            // 入り切りのあるものは外周にランプ（点いていれば黄色）
            Boolean lit = action.lit();
            if (lit != null) {
                GaugeShapes.arc(graphics, cx, cy, outer + 2.0F, outer + 5.0F, from, to,
                        lit && !blocked ? ScreenStyle.ACCENT : LAMP_OFF);
            }
        }
        GaugeShapes.arc(graphics, cx, cy, 0.0F, inner - 3.0F, 0.0F, 360.0F, ScreenStyle.ROW_ALT);
        GaugeShapes.flush(graphics);

        float labelRadius = (inner + outer) / 2.0F;
        // 枠の真ん中あたりの弦の長さに収める（上下の枠がいちばん狭い）
        float labelWidth = slots <= 2 ? outer
                : Math.max(36.0F, 2.0F * labelRadius * (float) Math.sin(Math.toRadians(step / 2.0F)) - 6.0F);
        for (int i = 0; i < slots; i++) {
            CarAction action = actions.get(page * PER_PAGE + i);
            double mid = Math.toRadians(-90.0 + step * i);
            float x = cx + (float) Math.cos(mid) * labelRadius;
            float y = cy + (float) Math.sin(mid) * labelRadius;
            boolean blocked = action.blocked() != null;
            boolean onAccent = i == hovered && !blocked;
            int color = blocked ? ScreenStyle.SUB : onAccent ? ScreenStyle.LABEL_ON_ACCENT : ScreenStyle.LABEL;
            // アイコンは文字と同じ色で、名前の上に置く（白い絵に色を掛ける）
            CarAction.Icon icon = action.icon();
            if (icon != null) {
                graphics.blit(icon.texture(), Math.round(x - ICON_SIZE / 2.0F), Math.round(y - ICON_SIZE / 2.0F - 6.0F),
                        ICON_SIZE, ICON_SIZE, icon.u(), icon.v(), icon.size(), icon.size(),
                        icon.textureWidth(), icon.textureHeight(), color);
                y += 9.0F;
            }
            // 黄色の上は影を付けない（黒い字に黒い影でにじむ）
            centered(graphics, action.label(), x, y, labelWidth, color, !onAccent);
        }

        drawCenter(graphics, cx, cy, inner * 2.0F - 14.0F, hovered < 0 ? null : actions.get(page * PER_PAGE + hovered));

        int pages = pages();
        if (pages > 1) {
            graphics.drawCenteredString(font,
                    RaceText.translatable("screen.kurumamod.actions.page", page + 1, pages),
                    (int) cx, (int) (cy + outer + 10.0F), ScreenStyle.HINT);
        }
    }

    /** 輪の真ん中。選んでいるものの名前・キー・状態（選んでいなければ使い方）。 */
    private void drawCenter(UiGraphics graphics, float cx, float cy, float maxWidth, CarAction action) {
        int line = font.lineHeight + 2;
        if (action == null) {
            centered(graphics, title, cx, cy - line / 2.0F, maxWidth, ScreenStyle.LABEL, true);
            centered(graphics, RaceText.translatable(sticky ? "screen.kurumamod.actions.hint_click"
                    : "screen.kurumamod.actions.hint_hold"), cx, cy + line / 2.0F, maxWidth, ScreenStyle.HINT, true);
            return;
        }
        RaceText blocked = action.blocked();
        String key = action.helpKey() == null ? null : keyNames.get(action.helpKey());
        Boolean lit = action.lit();
        // 2 行目に出すもの: 実行できない理由 > 入り切り > キーの名前
        RaceText second;
        int secondColor;
        if (blocked != null) {
            second = blocked;
            secondColor = WARNING;
        } else if (lit != null) {
            second = RaceText.literal(lit ? "ON" : "OFF");
            secondColor = lit ? ScreenStyle.ACCENT : ScreenStyle.SUB;
        } else if (key != null) {
            second = RaceText.literal(key);
            secondColor = ScreenStyle.ACCENT;
        } else {
            second = null;
            secondColor = 0;
        }
        if (second == null) {
            centered(graphics, action.label(), cx, cy, maxWidth, ScreenStyle.LABEL, true);
            return;
        }
        centered(graphics, action.label(), cx, cy - line / 2.0F, maxWidth,
                blocked != null ? ScreenStyle.SUB : ScreenStyle.LABEL, true);
        centered(graphics, second, cx, cy + line / 2.0F, maxWidth, secondColor, true);
    }

    /** {@code (x, y)} を中心に 1 行。{@code maxWidth} に収まらなければ縮める。 */
    private void centered(UiGraphics graphics, RaceText text, float x, float y, float maxWidth, int color,
                          boolean shadow) {
        int textWidth = font.width(text);
        if (textWidth <= 0) {
            return;
        }
        float scale = Math.min(1.0F, maxWidth / textWidth);
        graphics.pushPose();
        graphics.translate(x, y);
        graphics.scale(scale, scale);
        graphics.drawString(font, text, -textWidth / 2, -font.lineHeight / 2, color, shadow);
        graphics.popPose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
