package com.jdmmc.kurumamod.client.input.sdl;

import com.jdmmc.kurumamod.client.input.ControllerInput;
import com.jdmmc.kurumamod.client.input.ForceFeedback;
import org.lwjgl.BufferUtils;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;

import java.nio.ByteBuffer;

/**
 * 1.20.1・1.21.1 でハンコンへ力を出す（core の {@link ForceFeedback.Output}）。<b>入力を読んでいる
 * {@link SdlControllerDevice} が開いている同じ機器へ出す</b>（レースシムと同じく、読む機器と力を出す機器が同じ）。
 * SDL3 が使えず GLFW で読んでいるときは何もしない。
 *
 * <p>やっていることは 26.3 の {@code ForceFeedbackDevice} と同じ: SDL の haptic の一定の力（constant）を
 * ハンドルの軸（{@code SDL_HAPTIC_STEERING_AXIS}）へ、{@link #EFFECT_MILLIS} で切れる長さで出し、毎フレーム
 * 出し直す。力を出しているあいだはオートセンターを切る。</p>
 *
 * <p><b>符号は反転して渡す。</b>core の値は「正で右へ回す」だが、SDL（と DirectInput・Linux の FF）の向きは
 * 「力が来る方」で、{@code SDL_HAPTIC_STEERING_AXIS} の正の力は 90°（右）から来る＝<b>左へ押す</b>。vJoy で
 * 受け取った命令で確かめた（正の値が polar 90° の正の大きさで届く。2026-11-16）。実機では未確認なので、
 * 外れていれば「向き: 反転」で戻せる。</p>
 *
 * <p>開けなかった・出せなかったときは 1 秒おきに開き直す。FFB に対応しない機器は、機器を替えるまで試さない。</p>
 */
public final class SdlForceFeedback implements ForceFeedback.Output {

    private static final Logger LOGGER = org.slf4j.LoggerFactory.getLogger(SdlForceFeedback.class);

    /** 出した力が切れるまでの時間 [ms]。出し直しが止まったら、長くてもこれだけで力が抜ける。 */
    private static final int EFFECT_MILLIS = 150;
    /** 出し直しの間隔の下限 [ns]（約 125 回/秒）。ドライバーに毎フレーム送らないため。 */
    private static final long MIN_INTERVAL_NANOS = 8_000_000L;
    /** 値が変わらなくても出し直す間隔 [ns]。{@link #EFFECT_MILLIS} より十分短くすること。 */
    private static final long REFRESH_NANOS = 50_000_000L;
    /** 機器が見つからない・開けなかったときに探し直す間隔 [ns]。 */
    private static final long RETRY_NANOS = 1_000_000_000L;
    /**
     * 出すのに続けて何回失敗したら、機器を閉じて開き直すか。1 回の失敗（vJoy で「Haptic error Running the effect」が
     * 30 秒に 1 回ほど出た）で閉じると、開き直すまでの 1 秒、力が抜ける。次のフレームでは出せていることが多い
     */
    private static final int FAILURES_BEFORE_REOPEN = 3;

    private final SdlControllerDevice devices;
    private Sdl3 sdl;

    /** 開いている（開こうとした）機器の {@link ControllerInput.Pad#nativeId}。無ければ {@link Integer#MIN_VALUE}。 */
    private int openedFor = Integer.MIN_VALUE;
    private long haptic;
    private int effect = -1;
    /** 開けなかったときに次に試す時刻。 */
    private long retryAt;
    /** 効果の中身。<b>1 度だけ作って使い回す</b>（GC 管理のバッファ）。 */
    private ByteBuffer effectStruct;
    private short lastLevel;
    private long lastSendNanos;
    private int failures;
    /**
     * 開こうとしてだめだった理由と、その機器（{@link ControllerInput.Pad#nativeId}）。J の画面の状態の行に出す。
     * 機器を手放しても（{@link #release}）覚えておく。開けたら消す。
     */
    private ForceFeedback.Status problem;
    private int problemFor = Integer.MIN_VALUE;

    /**
     * この OS・CPU 向けの SDL3 が jar に入っていれば作る。入っていなければ null（J の画面に FFB のページを出さない）。
     *
     * @param devices 入力を読んでいるもの（{@link ControllerInput#setDevice} に渡したのと同じ）
     */
    public static SdlForceFeedback createIfBundled(SdlControllerDevice devices) {
        try {
            if (Sdl3.bundled()) {
                return new SdlForceFeedback(devices);
            }
            LOGGER.info("この OS・CPU 向けの SDL3 が jar にありません（フォースフィードバック無し）");
        } catch (RuntimeException | LinkageError e) {
            LOGGER.warn("フォースフィードバック用の SDL3 を調べられませんでした", e);
        }
        return null;
    }

    private SdlForceFeedback(SdlControllerDevice devices) {
        this.devices = devices;
    }

    // ------------------------------------------------------------------
    // ForceFeedback.Output
    // ------------------------------------------------------------------

    @Override
    public void send(ControllerInput.Pad pad, double level) {
        if (!devices.usingSdl()) {
            return;
        }
        sdl = devices.sdl();
        long now = System.nanoTime();
        if (pad.nativeId() != openedFor) {
            close();
            openedFor = pad.nativeId();
            retryAt = now;
        }
        if (effect < 0) {
            if (now - retryAt < 0L) {
                return;
            }
            retryAt = now + RETRY_NANOS;
            open(pad);
            if (effect < 0) {
                return;
            }
        }
        short value = (short) Math.round(-Math.max(-1.0, Math.min(1.0, level)) * 32767.0);
        long since = now - lastSendNanos;
        if (value == lastLevel ? since < REFRESH_NANOS : since < MIN_INTERVAL_NANOS) {
            return;
        }
        effectStruct.putShort(Sdl3.CONSTANT_LEVEL, value);
        long struct = MemoryUtil.memAddress(effectStruct);
        if (sdl.updateHapticEffect.call(haptic, effect, struct) == 0L
                || sdl.runHapticEffect.call(haptic, effect, 1L) == 0L) {
            if (++failures < FAILURES_BEFORE_REOPEN) {
                // 一度きりのことが多い。次のフレームでもう一度出す（間隔の制限で待たないよう、送った時刻は進めない）
                return;
            }
            // 続けて出せない。抜かれた・ドライバーが止まったなど。1 秒後に開き直す
            LOGGER.warn("フォースフィードバックを出せませんでした（開き直します）: {}", sdl.error());
            closeDevice();
            retryAt = now + RETRY_NANOS;
            return;
        }
        failures = 0;
        lastLevel = value;
        lastSendNanos = now;
    }

    @Override
    public void release() {
        // 閉じればドライバーのオートセンターが戻る。次に send が来たら開き直す
        close();
    }

    @Override
    public void stop() {
        if (sdl != null && haptic != 0L && effect >= 0) {
            sdl.stopHapticEffect.call(haptic, effect);
        }
        lastLevel = 0;
        lastSendNanos = 0L;
    }

    // ------------------------------------------------------------------
    // SDL
    // ------------------------------------------------------------------

    /** 入力の側が開いている機器から haptic を開き、一定の力の効果を作る。だめなら何も開いていない状態で戻る。 */
    private void open(ControllerInput.Pad pad) {
        // SDL の読み込み（0.5〜0.9 秒）は入力の側がタイトル画面で済ませている
        long joystick = devices.joystickHandle(pad.nativeId());
        if (joystick == 0L) {
            // まだ開いていない（つないだ直後）。1 秒後にもう一度
            return;
        }
        if (sdl.isJoystickHaptic.call(joystick) == 0L) {
            LOGGER.info("この機器はフォースフィードバックに対応していません: {}", pad.name());
            remember(pad, ForceFeedback.Status.NOT_HAPTIC);
            closeDevice();
            retryAt = Long.MAX_VALUE / 2 + System.nanoTime(); // 機器を替えるまで試さない
            return;
        }
        haptic = sdl.openHapticFromJoystick.call(joystick);
        if (haptic == 0L) {
            // ほかのアプリ（や別の SDL）が力を出すために機器を占有していると、ここで断られる
            LOGGER.warn("フォースフィードバックの機器を開けませんでした: {}", sdl.error());
            remember(pad, ForceFeedback.Status.BUSY);
            closeDevice();
            return;
        }
        long features = sdl.getHapticFeatures.call(haptic);
        if ((features & Sdl3.SDL_HAPTIC_CONSTANT) == 0L) {
            LOGGER.info("この機器は一定の力（constant）を出せません: {}", pad.name());
            remember(pad, ForceFeedback.Status.NO_CONSTANT);
            closeDevice();
            retryAt = Long.MAX_VALUE / 2 + System.nanoTime();
            return;
        }
        if ((features & Sdl3.SDL_HAPTIC_AUTOCENTER) != 0L) {
            sdl.setHapticAutocenter.call(haptic, 0L);
        }
        if ((features & Sdl3.SDL_HAPTIC_GAIN) != 0L) {
            // 強さは core の側で掛けるので、機器の倍率は素通しにしておく
            sdl.setHapticGain.call(haptic, 100L);
        }
        if (effectStruct == null) {
            effectStruct = BufferUtils.createByteBuffer(Sdl3.EFFECT_SIZE);
        }
        for (int i = 0; i < Sdl3.EFFECT_SIZE; i++) {
            effectStruct.put(i, (byte) 0);
        }
        effectStruct.putShort(Sdl3.CONSTANT_TYPE, (short) Sdl3.SDL_HAPTIC_CONSTANT);
        effectStruct.put(Sdl3.CONSTANT_DIRECTION_TYPE, (byte) Sdl3.SDL_HAPTIC_STEERING_AXIS);
        effectStruct.putInt(Sdl3.CONSTANT_DIRECTION_DIR0, 1);
        effectStruct.putInt(Sdl3.CONSTANT_LENGTH, EFFECT_MILLIS);
        effect = (int) sdl.createHapticEffect.call(haptic, MemoryUtil.memAddress(effectStruct));
        if (effect < 0) {
            LOGGER.warn("フォースフィードバックの効果を作れませんでした: {}", sdl.error());
            remember(pad, ForceFeedback.Status.BUSY);
            closeDevice();
            return;
        }
        problem = null;
        problemFor = Integer.MIN_VALUE;
        lastLevel = 0;
        lastSendNanos = 0L;
        LOGGER.info("フォースフィードバックを使います: {}", Sdl3.string(sdl.getHapticName.call(haptic)));
    }

    private void remember(ControllerInput.Pad pad, ForceFeedback.Status status) {
        problem = status;
        problemFor = pad.nativeId();
    }

    @Override
    public ForceFeedback.Status check(ControllerInput.Pad pad) {
        if (!devices.usingSdl()) {
            return ForceFeedback.Status.NO_SDL;
        }
        if (problem != null && problemFor == pad.nativeId()) {
            return problem;
        }
        long joystick = devices.joystickHandle(pad.nativeId());
        if (joystick == 0L) {
            // GLFW で読んでいた頃の割り当てなど、SDL の側でまだ開いていない
            return ForceFeedback.Status.NO_DEVICE;
        }
        // 開かずに分かるのはここまで（haptic を開くとオートセンターが切れる）
        return devices.sdl().isJoystickHaptic.call(joystick) != 0L
                ? ForceFeedback.Status.READY : ForceFeedback.Status.NOT_HAPTIC;
    }

    /** 機器を閉じる（どの機器へ出すかの覚えは残す）。 */
    private void closeDevice() {
        if (haptic != 0L) {
            if (effect >= 0) {
                sdl.stopHapticEffect.call(haptic, effect);
                sdl.destroyHapticEffect.call(haptic, effect);
            }
            sdl.closeHaptic.call(haptic);
        }
        // joystick は入力の側のもの。ここでは閉じない
        haptic = 0L;
        effect = -1;
        failures = 0;
        lastLevel = 0;
        lastSendNanos = 0L;
    }

    private void close() {
        if (sdl != null) {
            closeDevice();
        }
        openedFor = Integer.MIN_VALUE;
    }
}
