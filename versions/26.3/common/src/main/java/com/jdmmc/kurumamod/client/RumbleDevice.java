package com.jdmmc.kurumamod.client;

import com.jdmmc.kurumamod.client.input.ControllerInput;
import com.jdmmc.kurumamod.client.input.Rumble;
import org.lwjgl.sdl.SDLJoystick;

/**
 * 26.3 でパッドを振動させる（core の {@link Rumble.Output}）。入力を読んでいる {@link ControllerDevice} が開いている
 * 同じ機器へ、Minecraft の SDL3 の {@code SDL_RumbleJoystick} で出す（1.20.1・1.21.1 の {@code SdlRumble} と同じ中身）。
 *
 * <p>振動は {@link #RUMBLE_MILLIS} で切れる長さで出し、出し直し続ける。</p>
 */
public final class RumbleDevice implements Rumble.Output {

    /** 出した振動が切れるまでの時間 [ms]。 */
    private static final int RUMBLE_MILLIS = 250;
    /** 値が変わらなくても出し直す間隔 [ns]。 */
    private static final long REFRESH_NANOS = 100_000_000L;
    /** これより小さい変化は送らない（モーターの強さの 1%）。 */
    private static final int MIN_CHANGE = 655;

    private final ControllerDevice devices;
    private int rumbleFor = Integer.MIN_VALUE;
    private int lastLow;
    private int lastHigh;
    private long lastSendNanos;

    public RumbleDevice(ControllerDevice devices) {
        this.devices = devices;
    }

    @Override
    public void rumble(ControllerInput.Pad pad, double low, double high) {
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
        SDLJoystick.SDL_RumbleJoystick(joystick, (short) l, (short) h, RUMBLE_MILLIS);
        lastLow = l;
        lastHigh = h;
        lastSendNanos = now;
    }

    @Override
    public void stopRumble() {
        if (rumbleFor != Integer.MIN_VALUE && (lastLow != 0 || lastHigh != 0)) {
            long joystick = devices.joystickHandle(rumbleFor);
            if (joystick != 0L) {
                SDLJoystick.SDL_RumbleJoystick(joystick, (short) 0, (short) 0, 0);
            }
        }
        lastLow = 0;
        lastHigh = 0;
        lastSendNanos = 0L;
    }
}
