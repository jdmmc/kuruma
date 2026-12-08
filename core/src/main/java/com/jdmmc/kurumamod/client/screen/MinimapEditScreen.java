package com.jdmmc.kurumamod.client.screen;

import com.jdmmc.kurumamod.client.ClientOptions;
import com.jdmmc.kurumamod.client.hud.Minimap;
import com.jdmmc.kurumamod.client.race.RaceClient;
import com.jdmmc.kurumamod.client.ui.ScreenStyle;
import com.jdmmc.kurumamod.client.ui.UiButton;
import com.jdmmc.kurumamod.client.ui.UiGraphics;
import com.jdmmc.kurumamod.client.ui.UiKey;
import com.jdmmc.kurumamod.client.ui.UiScreen;
import com.jdmmc.kurumamod.race.RaceText;

/**
 * ミニマップの置き場所と大きさを、マウスで動かす画面。H の「ミニマップ」から開く。
 *
 * <p>地図をつかんで動かす。大きさは右下の角をつかむか、地図の上でホイールを回す。
 * <b>走っている画面の上で決めるもの</b>なので、H と同じく背景を描かず、ゲームも止めない。
 * 値は動かすたびに効かせ、ファイルへ書くのは閉じるとき（{@link KurumaMenuScreen} と同じ）。</p>
 */
public class MinimapEditScreen extends UiScreen {

    /** 右下の角のつまみの大きさ。 */
    private static final int HANDLE = 8;
    private static final int BUTTON_WIDTH = 100;
    private static final int BUTTON_GAP = 10;

    private enum Drag {
        NONE, MOVE, RESIZE
    }

    /** H を開く前の画面。閉じたら H へ戻り、H がそこへ戻る。 */
    private final Object parent;
    private Drag drag = Drag.NONE;
    /** つかんだ点と、地図の左上（動かすとき）・中心からの距離（大きさ）とのずれ。 */
    private double grabX;
    private double grabY;

    public MinimapEditScreen(Object parent) {
        super(RaceText.translatable("screen.kurumamod.minimap_edit.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int left = (width - BUTTON_WIDTH * 2 - BUTTON_GAP) / 2;
        int y = height / 2 + 14;
        addRenderableWidget(UiButton.builder(RaceText.translatable("gui.done"), button -> onClose())
                .bounds(left, y, BUTTON_WIDTH, 20)
                .build());
        addRenderableWidget(UiButton.builder(RaceText.translatable("screen.kurumamod.menu.reset"), button -> reset())
                .bounds(left + BUTTON_WIDTH + BUTTON_GAP, y, BUTTON_WIDTH, 20)
                .build());
    }

    private static ClientOptions.Number option(String name) {
        return ClientOptions.get().number(name);
    }

    private void reset() {
        for (String name : new String[]{"MINIMAP_X", "MINIMAP_Y", "MINIMAP_SIZE"}) {
            ClientOptions.Number value = option(name);
            value.set(value.getDefault());
        }
        ClientOptions.get().refresh();
    }

    private float[] bounds() {
        return Minimap.bounds(width, height);
    }

    private void moveTo(double left, double top) {
        float size = bounds()[2];
        // 位置は「動かせる幅」に対する割合で持つ（画面の大きさを変えても外へ出ない）
        option("MINIMAP_X").set(width - size <= 0.0F ? 0.0 : clamp(left / (width - size), 0.0, 1.0));
        option("MINIMAP_Y").set(height - size <= 0.0F ? 0.0 : clamp(top / (height - size), 0.0, 1.0));
        ClientOptions.get().refresh();
    }

    /** 左上を動かさずに大きさを変える（右下の角をつかんだまま引っ張る感覚に合わせる）。 */
    private void resizeTo(double size) {
        float[] before = bounds();
        ClientOptions.Number value = option("MINIMAP_SIZE");
        value.set(clamp(size, value.min(), value.max()));
        ClientOptions.get().refresh();
        moveTo(before[0], before[1]);
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private boolean onHandle(double mouseX, double mouseY) {
        float[] b = bounds();
        return mouseX >= b[0] + b[2] - HANDLE && mouseX < b[0] + b[2] + 2
                && mouseY >= b[1] + b[2] - HANDLE && mouseY < b[1] + b[2] + 2;
    }

    private boolean onMap(double mouseX, double mouseY) {
        float[] b = bounds();
        return mouseX >= b[0] && mouseX < b[0] + b[2] && mouseY >= b[1] && mouseY < b[1] + b[2];
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        drag = Drag.NONE;
        // ボタンが先（地図をボタンの上へ重ねても、完了は押せるように）
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button != 0) {
            return false;
        }
        float[] b = bounds();
        if (onHandle(mouseX, mouseY)) {
            drag = Drag.RESIZE;
            grabX = b[0] + b[2] - mouseX;
            grabY = b[1] + b[2] - mouseY;
            return true;
        }
        if (onMap(mouseX, mouseY)) {
            drag = Drag.MOVE;
            grabX = mouseX - b[0];
            grabY = mouseY - b[1];
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == 0 && drag == Drag.MOVE) {
            moveTo(mouseX - grabX, mouseY - grabY);
            return true;
        }
        if (button == 0 && drag == Drag.RESIZE) {
            float[] b = bounds();
            // 丸い地図なので縦横は同じ。大きく引いたほうに合わせる
            resizeTo(Math.max(mouseX + grabX - b[0], mouseY + grabY - b[1]));
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (onMap(mouseX, mouseY)) {
            resizeTo(bounds()[2] + Math.signum(scrollY) * 4.0);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /** 背景は描かない（走っている画面の上で決める）。ワールドの外では後ろに何も無いので、ふつうの背景。 */
    @Override
    public void renderBackground(UiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (!inWorld()) {
            super.renderBackground(graphics, mouseX, mouseY, partialTick);
        }
    }

    @Override
    public void render(UiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Minimap.renderPreview(graphics);

        // 枠と右下のつまみ。つかめる所は黄色
        float[] b = bounds();
        int left = Math.round(b[0]);
        int top = Math.round(b[1]);
        int size = Math.round(b[2]);
        boolean handle = drag == Drag.RESIZE || onHandle(mouseX, mouseY);
        graphics.renderOutline(left, top, size, size,
                drag == Drag.MOVE || onMap(mouseX, mouseY) ? ScreenStyle.ACCENT : ScreenStyle.BORDER_HOVER);
        graphics.fill(left + size - HANDLE, top + size - HANDLE, left + size, top + size,
                handle ? ScreenStyle.ACCENT : ScreenStyle.LABEL);

        // 案内は文字の後ろにだけ下敷きを敷く（画面全体は暗くしない）
        int centerX = width / 2;
        int textTop = height / 2 - 26;
        RaceText hint = RaceText.translatable("screen.kurumamod.minimap_edit.hint");
        int half = Math.max(font.width(hint), font.width(title)) / 2 + 8;
        graphics.fill(centerX - half, textTop - 4, centerX + half, textTop + 26, ScreenStyle.ROW_ALT);
        graphics.drawCenteredString(font, title, centerX, textTop, ScreenStyle.LABEL);
        graphics.drawCenteredString(font, hint, centerX, textTop + 13, ScreenStyle.HINT);

        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void removed() {
        ClientOptions.get().save();
    }

    @Override
    public void onClose() {
        RaceClient.get().setScreen(new KurumaMenuScreen(parent));
    }

    /** 運転のキーは画面へ渡さない（開いたまま走れる。{@link KurumaMenuScreen} と同じ）。 */
    @Override
    public boolean keyPressed(UiKey key) {
        if (key.driving()) {
            return true;
        }
        return super.keyPressed(key);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
