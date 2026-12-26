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
 * アクションのラジアルメニュー。乗っている間、スニークのキー（既定は Shift）を<b>押している間だけ</b>出て、マウスを倒した向きの
 * アクションを、キーを離した瞬間に実行する。並ぶものは {@link CarActions}。
 *
 * <ul>
 *   <li><b>走りながら使う。</b>ゲームを止めず、背景も暗くせず、開いたまま運転できる（{@code CarDriver#isDrivableScreen}）</li>
 *   <li><b>向きだけで選ぶ。</b>輪の外まで倒しても、その向きの枠が選ばれる（狙って止める必要が無い）</li>
 *   <li><b>ちょんと押してすぐ離したら出したままにする。</b>押しっぱなしにできない人・したくない人は、
 *       そのままクリックで選べる。もう一度キーを押すか Esc で閉じる</li>
 *   <li>1 周に入りきらないぶんはページに分ける。<b>隣のページは同じ大きさの輪を左右に薄く並べる</b>（あるのが見えれば、
 *       行き方を探してもらえる）。ホイールで送るか、覗いている輪へマウスを持っていく（離す・クリックで移る）</li>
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

    /**
     * 隣のページの輪の大きさ（いまの輪に対する割合）と、いまの輪とのすき間 [px]。<b>同じ大きさで並べる</b>
     * （最初は半分に縮めていたが、ユーザーの指摘で揃えた。入りきらないぶんは画面の端で切れる）。
     */
    private static final float PEEK_SCALE = 1.0F;
    private static final float PEEK_GAP = 22.0F;
    /** 隣のページの輪が画面の端からはみ出してよい割合（半径に対して）。狭い画面でも半分は見せる。 */
    private static final float PEEK_OFF_SCREEN = 1.0F;

    private static final int BLOCKED_FILL = 0xE0303030;
    private static final int LAMP_OFF = 0x80000000;
    /** 実行できない理由の色（docs/ui-style.md の警告）。 */
    private static final int WARNING = 0xFFE08080;

    /** ページごとの並び。1 ページ目は最初から入っているものだけで、カーパックが足したものは 2 ページ目から（{@link CarActions#pages}）。 */
    private final List<List<CarAction>> pageList = CarActions.pages(PER_PAGE);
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
        return pageList.size();
    }

    /** いまのページに並ぶ数。 */
    private int slots() {
        return slots(page);
    }

    private int slots(int ofPage) {
        return Math.max(1, pageList.get(ofPage).size());
    }

    /** 隣のページの輪の中心の X。{@code side} は右が +1、左が -1。 */
    private float peekX(int side) {
        float outer = outerRadius();
        float radius = outer * PEEK_SCALE;
        float x = width / 2.0F + side * (outer + PEEK_GAP + radius);
        float limit = width / 2.0F - radius * (1.0F - PEEK_OFF_SCREEN);
        return width / 2.0F + side * Math.min(Math.abs(x - width / 2.0F), limit);
    }

    /** マウスが隣のページの輪に乗っていれば、その向き（右 +1・左 -1）。乗っていなければ 0。 */
    private int hoveredPeek() {
        if (Double.isNaN(mouseX)) {
            return 0;
        }
        float radius = outerRadius() * PEEK_SCALE;
        // 狭い画面で重なったら、いまの輪を優先する
        if (Math.hypot(mouseX - width / 2.0, mouseY - height / 2.0) <= outerRadius()) {
            return 0;
        }
        for (int side = -1; side <= 1; side += 2) {
            int target = page + side;
            if (target >= 0 && target < pages()
                    && Math.hypot(mouseX - peekX(side), mouseY - height / 2.0) < radius) {
                return side;
            }
        }
        return 0;
    }

    private float outerRadius() {
        return Math.min(MAX_OUTER_RADIUS, Math.min(width, height) / 2.0F - 14.0F);
    }

    /** マウスが向いている枠（ページの中の番号）。真ん中にあれば -1。 */
    private int hoveredSlot() {
        if (Double.isNaN(mouseX) || pageList.isEmpty() || hoveredPeek() != 0) {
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
        return slot < 0 ? null : pageList.get(page).get(slot);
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
            int peek = hoveredPeek();
            if (peek != 0) {
                // 隣のページの上で離したら、そのページへ移って出したままにする（マウスが輪の外にあるので、すぐには選ばせない）
                page += peek;
                sticky = true;
            } else if (action != null) {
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
        int peek = hoveredPeek();
        if (peek != 0 && button == 0) {
            page += peek;
        } else if (action != null && button == 0) {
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
        if (pageList.isEmpty()) {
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
            CarAction action = pageList.get(page).get(i);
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
        int peek = hoveredPeek();
        for (int side = -1; side <= 1; side += 2) {
            if (page + side >= 0 && page + side < pages()) {
                peekShapes(graphics, page + side, peekX(side), cy, outer * PEEK_SCALE, peek == side);
            }
        }
        GaugeShapes.flush(graphics);
        for (int side = -1; side <= 1; side += 2) {
            if (page + side >= 0 && page + side < pages()) {
                peekIcons(graphics, page + side, peekX(side), cy, outer * PEEK_SCALE, peek == side);
            }
        }

        float labelRadius = (inner + outer) / 2.0F;
        // 枠の真ん中あたりの弦の長さに収める（上下の枠がいちばん狭い）
        float labelWidth = slots <= 2 ? outer
                : Math.max(36.0F, 2.0F * labelRadius * (float) Math.sin(Math.toRadians(step / 2.0F)) - 6.0F);
        for (int i = 0; i < slots; i++) {
            CarAction action = pageList.get(page).get(i);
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

        drawCenter(graphics, cx, cy, inner * 2.0F - 14.0F, hovered < 0 ? null : pageList.get(page).get(hovered));

        int pages = pages();
        if (pages > 1) {
            graphics.drawCenteredString(font,
                    RaceText.translatable("screen.kurumamod.actions.page", page + 1, pages),
                    (int) cx, (int) (cy + outer + 10.0F), ScreenStyle.HINT);
        }
    }

    /** 隣のページの輪の図形。薄く。マウスが乗っていれば縁を黄色にする。 */
    private void peekShapes(UiGraphics graphics, int ofPage, float cx, float cy, float outer, boolean hot) {
        int slots = slots(ofPage);
        float step = 360.0F / slots;
        float gap = slots == 1 ? 0.0F : GAP_DEGREES;
        float inner = outer * INNER_SHARE;
        for (int i = 0; i < slots; i++) {
            float mid = -90.0F + step * i;
            GaugeShapes.arc(graphics, cx, cy, inner, outer, mid - step / 2.0F + gap, mid + step / 2.0F - gap,
                    hot ? ScreenStyle.TILE : faded(ScreenStyle.TILE));
        }
        if (hot) {
            GaugeShapes.arc(graphics, cx, cy, outer + 2.0F, outer + 4.0F, 0.0F, 360.0F, ScreenStyle.ACCENT);
        }
    }

    /** 隣のページの輪の中身。いまの輪と同じ並べ方で、薄く。真ん中に行き先の矢印。 */
    private void peekIcons(UiGraphics graphics, int ofPage, float cx, float cy, float outer, boolean hot) {
        int slots = slots(ofPage);
        float step = 360.0F / slots;
        float radius = outer * (1.0F + INNER_SHARE) / 2.0F;
        int size = ICON_SIZE;
        float labelWidth = slots <= 2 ? outer
                : Math.max(36.0F, 2.0F * radius * (float) Math.sin(Math.toRadians(step / 2.0F)) - 6.0F);
        int color = hot ? ScreenStyle.LABEL : faded(ScreenStyle.LABEL);
        for (int i = 0; i < slots; i++) {
            CarAction action = pageList.get(ofPage).get(i);
            double mid = Math.toRadians(-90.0 + step * i);
            float x = cx + (float) Math.cos(mid) * radius;
            float y = cy + (float) Math.sin(mid) * radius;
            CarAction.Icon icon = action.icon();
            if (icon != null) {
                graphics.blit(icon.texture(), Math.round(x - size / 2.0F), Math.round(y - size / 2.0F - 6.0F), size, size,
                        icon.u(), icon.v(), icon.size(), icon.size(), icon.textureWidth(), icon.textureHeight(), color);
                y += 9.0F;
            }
            centered(graphics, action.label(), x, y, labelWidth, color, false);
        }
        // 行き方を矢印で添える（左右どちらにあるか）
        centered(graphics, RaceText.literal(cx > width / 2.0F ? "\u25B6" : "\u25C0"), cx, cy, outer, 
                hot ? ScreenStyle.ACCENT : ScreenStyle.HINT, true);
    }

    /** 色を薄くしたもの（不透明度を半分ほどに）。 */
    private static int faded(int argb) {
        return ((argb >>> 24) * 45 / 100) << 24 | (argb & 0x00FFFFFF);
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

    /** 閉じた瞬間に Shift が押された扱いへ戻るので、降車として読まれる前に離したことにする。 */
    @Override
    public void onClose() {
        super.onClose();
        CarDriver.releaseSneak();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
