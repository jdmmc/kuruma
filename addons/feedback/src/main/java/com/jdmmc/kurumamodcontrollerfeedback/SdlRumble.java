package com.jdmmc.kurumamodcontrollerfeedback;

import com.jdmmc.kurumamod.client.input.ControllerInput;
import com.jdmmc.kurumamod.client.input.Rumble;

/**
 * 1.20.1・1.21.1 でパッドを振動させる（KurumaMod の {@link Rumble.Output}）。入力を読んでいる {@link SdlControllerDevice} が
 * 開いている同じ機器へ {@code SDL_RumbleJoystick} で出す。SDL3 が使えず GLFW で読んでいるときは何もしない。
 *
 * <p><b>振動は {@link #RUMBLE_MILLIS} で切れる長さで出し、出し直し続ける。</b>ゲームが固まって出し直しが止まれば、
 * SDL が長さの切れたところで止める（{@code SDL_UpdateJoysticks} が動いている限り）。</p>
 */
public final class SdlRumble implements Rumble.Output {

    /** 出した振動が切れるまでの時間 [ms]。 */
    private static final int RUMBLE_MILLIS = 250;
    /** 値が変わらなくても出し直す間隔 [ns]。{@link #RUMBLE_MILLIS} より十分短くすること。 */
    private static final long REFRESH_NANOS = 100_000_000L;
    /** これより小さい変化は送らない（モーターの強さの 1%）。 */
    private static final int MIN_CHANGE = 655;

    private final SdlControllerDevice devices;
    /** いま振動させている機器（{@link ControllerInput.Pad#nativeId}）。無ければ {@link Integer#MIN_VALUE}。 */
    private int rumbleFor = Integer.MIN_VALUE;
    private int lastLow;
    private int lastHigh;
    private long lastSendNanos;

    public SdlRumble(SdlControllerDevice devices) {
        this.devices = devices;
    }

    @Override
    public void rumble(ControllerInput.Pad pad, double low, double high) {
        if (!devices.usingSdl()) {
            return;
        }
        if (pad.nativeId() != rumbleFor) {
            stopRumble();
            rumbleFor = pad.nativeId();
        }
        long joystick = devices.joystickHandle(pad.nativeId());
        if (joystick == 0L) {
            return;
        }
        int l = (int) Math.round(Math.max(0.0, Math.min(1.0, low)) * 65535.0);
        int h = (int) Math.round(Math.max(0.0, Math.min(1.0, high)) * 65535.0);
        long now = System.nanoTime();
        boolean changed = Math.abs(l - lastLow) >= MIN_CHANGE || Math.abs(h - lastHigh) >= MIN_CHANGE;
        boolean silent = l == 0 && h == 0 && lastLow == 0 && lastHigh == 0;
        if (silent || (!changed && now - lastSendNanos < REFRESH_NANOS)) {
            return;
        }
        devices.sdl().rumbleJoystick.call(joystick, l, h, RUMBLE_MILLIS);
        lastLow = l;
        lastHigh = h;
        lastSendNanos = now;
    }

    @Override
    public void stopRumble() {
        if (rumbleFor != Integer.MIN_VALUE && devices.usingSdl()) {
            long joystick = devices.joystickHandle(rumbleFor);
            if (joystick != 0L && (lastLow != 0 || lastHigh != 0)) {
                devices.sdl().rumbleJoystick.call(joystick, 0L, 0L, 0L);
            }
        }
        lastLow = 0;
        lastHigh = 0;
        lastSendNanos = 0L;
    }
}
