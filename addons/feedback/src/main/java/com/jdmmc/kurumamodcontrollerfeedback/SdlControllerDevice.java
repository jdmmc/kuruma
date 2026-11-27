package com.jdmmc.kurumamodcontrollerfeedback;

import com.jdmmc.kurumamod.client.input.ControllerInput;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * 1.20.1・1.21.1 でコントローラを SDL3 で読む（KurumaMod の {@link ControllerInput.Device}）。<b>中身は 26.3 の
 * {@code ControllerDevice} と同じ</b>（LWJGL のバインディングの代わりに {@link Sdl3} の libffi で呼ぶ）。
 *
 * <p>対応表のある機器はゲームパッドとして Xbox 系の並びへ正規化し、無い機器は生の軸とボタン（ハットは 4 つの
 * ボタンとして後ろへ）で読む。番号と値の範囲は GLFW のゲームパッドに揃える（トリガーは離して −1・引ききって 1）。
 * つながっている機器を全部開く。</p>
 *
 * <p><b>SDL3 が使えなければ {@code fallback}（KurumaMod の GLFW の読み方）に任せる。</b>この OS・CPU 向けの native が無い、
 * 読み込みに失敗した、のどちらでも。そのときはフォースフィードバックを出さない（{@link #usingSdl}）。</p>
 *
 * <p>SDL のイベントは汲まないので、毎回 {@code SDL_UpdateJoysticks} で状態を更新する。</p>
 */
public final class SdlControllerDevice implements ControllerInput.Device {

    private static final Logger LOGGER = org.slf4j.LoggerFactory.getLogger(SdlControllerDevice.class);

    /**
     * GLFW の番号 → SDL の番号（{@code SDL_GamepadButton}）。15 番より後ろは GLFW に無かったボタン（背面パドル・
     * タッチパッドなど）で、SDL のものを後ろへ足してある。26.3 の {@code ControllerDevice} と同じ並び。
     */
    private static final int[] SDL_BUTTON_OF = {
            0 /* SOUTH */, 1 /* EAST */, 2 /* WEST */, 3 /* NORTH */,
            9 /* LEFT_SHOULDER */, 10 /* RIGHT_SHOULDER */,
            4 /* BACK */, 6 /* START */, 5 /* GUIDE */, 7 /* LEFT_STICK */, 8 /* RIGHT_STICK */,
            11 /* DPAD_UP */, 14 /* DPAD_RIGHT */, 12 /* DPAD_DOWN */, 13 /* DPAD_LEFT */,
            15 /* MISC1 */, 16 /* RIGHT_PADDLE1 */, 17 /* LEFT_PADDLE1 */, 18 /* RIGHT_PADDLE2 */,
            19 /* LEFT_PADDLE2 */, 20 /* TOUCHPAD */, 21, 22, 23, 24, 25 /* MISC2〜6 */,
    };

    /** 何回おきに新しくつながった機器を探すか（毎ティック一覧を取るほどのことではない）。 */
    private static final int RESCAN_TICKS = 20;

    private final ControllerInput.Device fallback;
    /** 開いている機器。SDL の ID（つなぐたびに増える）の順＝つないだ順。 */
    private final Map<Integer, Opened> opened = new TreeMap<>();
    private Sdl3 sdl;
    /** 0 = まだ、1 = SDL で読む、-1 = GLFW に任せる。 */
    private int mode;
    private int rescanCooldown;
    private List<ControllerInput.Reading> readings = List.of();

    private static final class Opened {
        long gamepad;
        long rawJoystick;
        String guid;
        int id;
        boolean wheel;
    }

    /**
     * @param fallback SDL3 が使えないときの読み方（版の GLFW の {@code ControllerDevice}）
     */
    public SdlControllerDevice(ControllerInput.Device fallback) {
        this.fallback = fallback;
    }

    /** SDL3 で読んでいるか。false なら GLFW に任せていて、{@link #joystickHandle} は常に 0。 */
    public boolean usingSdl() {
        return mode > 0;
    }

    /** SDL3（読み込んであれば）。フォースフィードバックが同じものを使う。 */
    Sdl3 sdl() {
        return sdl;
    }

    @Override
    public void poll() {
        if (mode == 0) {
            sdl = Sdl3.bundled() ? Sdl3.get() : null;
            mode = sdl != null ? 1 : -1;
            if (mode < 0) {
                LOGGER.info("コントローラは GLFW で読みます（フォースフィードバック無し）");
            }
        }
        if (mode < 0) {
            fallback.poll();
            readings = fallback.readings();
            return;
        }
        try {
            pollSdl();
        } catch (RuntimeException | LinkageError e) {
            // ここで何が起きても運転は続けられるべきなので、GLFW に切り替える
            LOGGER.warn("SDL3 でコントローラを読めませんでした（GLFW に切り替えます）", e);
            opened.clear();
            mode = -1;
            readings = List.of();
        }
    }

    private void pollSdl() {
        sdl.updateJoysticks.call();
        Iterator<Opened> it = opened.values().iterator();
        while (it.hasNext()) {
            Opened device = it.next();
            if (!stillConnected(device)) {
                close(device);
                it.remove();
            }
        }
        if (rescanCooldown-- <= 0) {
            rescanCooldown = RESCAN_TICKS;
            openNew();
        }
        List<ControllerInput.Reading> result = new ArrayList<>(opened.size());
        for (Opened device : opened.values()) {
            result.add(device.gamepad != 0L ? readGamepad(device) : readRaw(device));
        }
        readings = result;
    }

    @Override
    public float[] axesNow(int nativeId) {
        if (mode <= 0) {
            return null;
        }
        Opened device = opened.get(nativeId);
        if (device == null) {
            return null;
        }
        try {
            // SDL のイベントは汲んでいないので、状態はここで更新する（poll と同じ）
            sdl.updateJoysticks.call();
            return device.gamepad != 0L ? gamepadAxes(device.gamepad) : rawAxes(device.rawJoystick);
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }

    private float[] gamepadAxes(long gamepad) {
        float[] axes = new float[Sdl3.SDL_GAMEPAD_AXIS_COUNT];
        for (int i = 0; i < axes.length; i++) {
            float value = sdl.getGamepadAxis.call(gamepad, i) / 32767.0F;
            // SDL のトリガーは 0〜1、GLFW は離して −1・引ききって 1。GLFW に揃える
            if (i == ControllerInput.AXIS_LEFT_TRIGGER || i == ControllerInput.AXIS_RIGHT_TRIGGER) {
                value = value * 2.0F - 1.0F;
            }
            axes[i] = Math.max(-1.0F, Math.min(1.0F, value));
        }
        return axes;
    }

    private float[] rawAxes(long joystick) {
        int axisCount = (int) Math.max(0L, sdl.getNumJoystickAxes.call(joystick));
        float[] axes = new float[axisCount];
        for (int i = 0; i < axisCount; i++) {
            axes[i] = Math.max(-1.0F, Math.min(1.0F, sdl.getJoystickAxis.call(joystick, i) / 32767.0F));
        }
        return axes;
    }

    private ControllerInput.Reading readGamepad(Opened device) {
        long gamepad = device.gamepad;
        float[] axes = gamepadAxes(gamepad);
        boolean[] buttons = new boolean[SDL_BUTTON_OF.length];
        for (int i = 0; i < buttons.length; i++) {
            buttons[i] = sdl.getGamepadButton.call(gamepad, SDL_BUTTON_OF[i]) != 0L;
        }
        return new ControllerInput.Reading(device.guid, Sdl3.string(sdl.getGamepadName.call(gamepad)), true,
                device.wheel, device.id, axes, buttons);
    }

    private ControllerInput.Reading readRaw(Opened device) {
        long joystick = device.rawJoystick;
        float[] axes = rawAxes(joystick);
        int buttonCount = (int) Math.max(0L, sdl.getNumJoystickButtons.call(joystick));
        int hatCount = (int) Math.max(0L, sdl.getNumJoystickHats.call(joystick));
        boolean[] buttons = new boolean[buttonCount + hatCount * 4];
        for (int i = 0; i < buttonCount; i++) {
            buttons[i] = sdl.getJoystickButton.call(joystick, i) != 0L;
        }
        for (int hat = 0; hat < hatCount; hat++) {
            long bits = sdl.getJoystickHat.call(joystick, hat);
            int base = buttonCount + hat * 4;
            buttons[base] = (bits & 0x01) != 0;     // 上
            buttons[base + 1] = (bits & 0x02) != 0; // 右
            buttons[base + 2] = (bits & 0x04) != 0; // 下
            buttons[base + 3] = (bits & 0x08) != 0; // 左
        }
        return new ControllerInput.Reading(device.guid, Sdl3.string(sdl.getJoystickName.call(joystick)), false, true,
                device.id, axes, buttons);
    }

    private boolean stillConnected(Opened device) {
        return device.gamepad != 0L ? sdl.gamepadConnected.call(device.gamepad) != 0L
                : device.rawJoystick != 0L && sdl.joystickConnected.call(device.rawJoystick) != 0L;
    }

    private void openNew() {
        for (int id : sdl.joysticks()) {
            if (opened.containsKey(id)) {
                continue;
            }
            long unsigned = id & 0xFFFFFFFFL;
            Opened device = new Opened();
            if (sdl.isGamepad.call(unsigned) != 0L) {
                device.gamepad = sdl.openGamepad.call(unsigned);
            }
            if (device.gamepad == 0L) {
                device.rawJoystick = sdl.openJoystick.call(unsigned);
            }
            if (device.gamepad == 0L && device.rawJoystick == 0L) {
                continue;
            }
            device.id = id;
            device.guid = guidOf(unsigned);
            device.wheel = sdl.getJoystickTypeForId.call(unsigned) == Sdl3.SDL_JOYSTICK_TYPE_WHEEL;
            opened.put(id, device);
        }
    }

    /**
     * 機器の id の元にする GUID（16 進 32 文字）。<b>core が読むのは USB の vendor と product の位置だけ</b>
     * （{@code ControllerInput#deviceKey}）なので、SDL から取った vendor・product をその位置に置いて作る。
     * SDL の GUID は構造体を値で返すので libffi では取りにくい。vendor が取れない機器は null（名前で見分ける）。
     */
    private String guidOf(long id) {
        int vendor = (int) sdl.getJoystickVendorForId.call(id);
        int product = (int) sdl.getJoystickProductForId.call(id);
        if (vendor == 0) {
            return null;
        }
        return String.format(Locale.ROOT, "03000000%02x%02x0000%02x%02x000000000000",
                vendor & 0xFF, vendor >> 8, product & 0xFF, product >> 8);
    }

    private void close(Opened device) {
        if (device.gamepad != 0L) {
            sdl.closeGamepad.call(device.gamepad);
        }
        if (device.rawJoystick != 0L) {
            sdl.closeJoystick.call(device.rawJoystick);
        }
    }

    @Override
    public List<ControllerInput.Reading> readings() {
        return readings;
    }

    /**
     * 開いている機器の {@code SDL_Joystick*}。フォースフィードバックが {@code SDL_OpenHapticFromJoystick} に渡す。
     * 開いていない・GLFW に任せているなら 0。
     *
     * @param id {@link ControllerInput.Pad#nativeId}
     */
    long joystickHandle(int id) {
        if (mode <= 0) {
            return 0L;
        }
        Opened device = opened.get(id);
        if (device == null) {
            return 0L;
        }
        return device.gamepad != 0L ? sdl.getGamepadJoystick.call(device.gamepad) : device.rawJoystick;
    }
}
