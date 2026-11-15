package com.jdmmc.kurumamod.client.input.sdl;

import com.jdmmc.kurumamod.client.input.sdl.NativeFunction.Type;
import org.lwjgl.system.APIUtil;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.SharedLibrary;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/**
 * MOD が jar に入れて持ち込んだ SDL3（1.20.1・1.21.1 のコントローラの入力とフォースフィードバック）。
 *
 * <p><b>入力も力も SDL3 で扱う</b>（レースシムが DirectInput 1 つで読んで力を出すのと同じ形。読む機器と力を出す機器が
 * 同じなので、結ぶ処理が要らない）。26.3 は Minecraft 自身が SDL3 を持っているので、これは使わない
 * （{@code ControllerDevice}・{@code ForceFeedbackDevice} が LWJGL のバインディングで呼ぶ）。</p>
 *
 * <p><b>1 度だけ読み込み、入力（{@link SdlControllerDevice}）と力（{@link SdlForceFeedback}）で共有する</b>（{@link #get}）。
 * SDL のイベントは誰も汲まないので切ってあり、状態は {@link SdlControllerDevice#poll} が {@code SDL_UpdateJoysticks}
 * で更新する。</p>
 *
 * <p>native は jar の {@code kurumamod/natives/<os>-<arch>/} にある（ビルドが LWJGL の lwjgl-sdl の natives から
 * 取り出して入れる。{@code gradle/sdl-natives.gradle}）。読み込む前に一時フォルダへ書き出す。フォルダの名前は
 * 中身のハッシュなので、同じ版のゲームを 2 つ同時に起動しても同じファイルを読むだけで、書き換えでぶつからない。</p>
 *
 * <p><b>メインスレッド（描画のスレッド）からだけ呼ぶこと</b>（SDL の決まり）。</p>
 */
final class Sdl3 {

    private static final Logger LOGGER = org.slf4j.LoggerFactory.getLogger(Sdl3.class);

    static final int SDL_INIT_JOYSTICK = 0x200;
    static final int SDL_INIT_HAPTIC = 0x1000;
    static final int SDL_INIT_GAMEPAD = 0x2000;

    static final int SDL_JOYSTICK_TYPE_WHEEL = 2;
    static final int SDL_GAMEPAD_AXIS_COUNT = 6;

    static final int SDL_HAPTIC_CONSTANT = 1;
    static final int SDL_HAPTIC_GAIN = 1 << 16;
    static final int SDL_HAPTIC_AUTOCENTER = 1 << 17;
    static final int SDL_HAPTIC_STEERING_AXIS = 3;

    /**
     * {@code SDL_HapticEffect} の大きさ。SDL3 の共用体は 68 バイト（LWJGL 3.4.3 の {@code SDL_HapticEffect.SIZEOF}）。
     * 8 の倍数へ切り上げて確保する。
     */
    static final int EFFECT_SIZE = 72;
    // SDL_HapticConstant の中の位置（LWJGL 3.4.3 のバインディングで確かめた値）
    static final int CONSTANT_TYPE = 0;
    static final int CONSTANT_DIRECTION_TYPE = 4;
    static final int CONSTANT_DIRECTION_DIR0 = 8;
    static final int CONSTANT_LENGTH = 20;
    static final int CONSTANT_LEVEL = 30;

    final NativeFunction setHint;
    final NativeFunction initSubSystem;
    final NativeFunction getError;
    final NativeFunction free;
    final NativeFunction getJoysticks;
    final NativeFunction updateJoysticks;
    final NativeFunction setJoystickEventsEnabled;
    final NativeFunction getJoystickVendorForId;
    final NativeFunction getJoystickProductForId;
    final NativeFunction getJoystickNameForId;
    final NativeFunction openJoystick;
    final NativeFunction closeJoystick;
    final NativeFunction isJoystickHaptic;
    final NativeFunction openHapticFromJoystick;
    final NativeFunction closeHaptic;
    final NativeFunction getHapticName;
    final NativeFunction getHapticFeatures;
    final NativeFunction setHapticAutocenter;
    final NativeFunction setHapticGain;
    final NativeFunction createHapticEffect;
    final NativeFunction updateHapticEffect;
    final NativeFunction runHapticEffect;
    final NativeFunction stopHapticEffect;
    final NativeFunction destroyHapticEffect;
    // 入力
    final NativeFunction setGamepadEventsEnabled;
    final NativeFunction getJoystickTypeForId;
    final NativeFunction isGamepad;
    final NativeFunction openGamepad;
    final NativeFunction closeGamepad;
    final NativeFunction gamepadConnected;
    final NativeFunction getGamepadAxis;
    final NativeFunction getGamepadButton;
    final NativeFunction getGamepadName;
    final NativeFunction getGamepadJoystick;
    final NativeFunction joystickConnected;
    final NativeFunction getNumJoystickAxes;
    final NativeFunction getJoystickAxis;
    final NativeFunction getNumJoystickButtons;
    final NativeFunction getJoystickButton;
    final NativeFunction getNumJoystickHats;
    final NativeFunction getJoystickHat;
    final NativeFunction getJoystickName;
    final NativeFunction pumpEvents;

    /** 読み込んだ native。<b>参照を持ち続けること</b>（手放しても解放はされないが、念のため）。 */
    @SuppressWarnings({"unused", "FieldCanBeLocal"})
    private final SharedLibrary library;

    private Sdl3(SharedLibrary library) {
        this.library = library;
        setHint = fn(library, "SDL_SetHint", Type.BOOL, Type.PTR, Type.PTR);
        initSubSystem = fn(library, "SDL_InitSubSystem", Type.BOOL, Type.U32);
        getError = fn(library, "SDL_GetError", Type.PTR);
        free = fn(library, "SDL_free", Type.VOID, Type.PTR);
        getJoysticks = fn(library, "SDL_GetJoysticks", Type.PTR, Type.PTR);
        updateJoysticks = fn(library, "SDL_UpdateJoysticks", Type.VOID);
        setJoystickEventsEnabled = fn(library, "SDL_SetJoystickEventsEnabled", Type.VOID, Type.BOOL);
        getJoystickVendorForId = fn(library, "SDL_GetJoystickVendorForID", Type.U16, Type.U32);
        getJoystickProductForId = fn(library, "SDL_GetJoystickProductForID", Type.U16, Type.U32);
        getJoystickNameForId = fn(library, "SDL_GetJoystickNameForID", Type.PTR, Type.U32);
        openJoystick = fn(library, "SDL_OpenJoystick", Type.PTR, Type.U32);
        closeJoystick = fn(library, "SDL_CloseJoystick", Type.VOID, Type.PTR);
        isJoystickHaptic = fn(library, "SDL_IsJoystickHaptic", Type.BOOL, Type.PTR);
        openHapticFromJoystick = fn(library, "SDL_OpenHapticFromJoystick", Type.PTR, Type.PTR);
        closeHaptic = fn(library, "SDL_CloseHaptic", Type.VOID, Type.PTR);
        getHapticName = fn(library, "SDL_GetHapticName", Type.PTR, Type.PTR);
        getHapticFeatures = fn(library, "SDL_GetHapticFeatures", Type.U32, Type.PTR);
        setHapticAutocenter = fn(library, "SDL_SetHapticAutocenter", Type.BOOL, Type.PTR, Type.S32);
        setHapticGain = fn(library, "SDL_SetHapticGain", Type.BOOL, Type.PTR, Type.S32);
        createHapticEffect = fn(library, "SDL_CreateHapticEffect", Type.S32, Type.PTR, Type.PTR);
        updateHapticEffect = fn(library, "SDL_UpdateHapticEffect", Type.BOOL, Type.PTR, Type.S32, Type.PTR);
        runHapticEffect = fn(library, "SDL_RunHapticEffect", Type.BOOL, Type.PTR, Type.S32, Type.U32);
        stopHapticEffect = fn(library, "SDL_StopHapticEffect", Type.BOOL, Type.PTR, Type.S32);
        destroyHapticEffect = fn(library, "SDL_DestroyHapticEffect", Type.VOID, Type.PTR, Type.S32);
        setGamepadEventsEnabled = fn(library, "SDL_SetGamepadEventsEnabled", Type.VOID, Type.BOOL);
        getJoystickTypeForId = fn(library, "SDL_GetJoystickTypeForID", Type.S32, Type.U32);
        isGamepad = fn(library, "SDL_IsGamepad", Type.BOOL, Type.U32);
        openGamepad = fn(library, "SDL_OpenGamepad", Type.PTR, Type.U32);
        closeGamepad = fn(library, "SDL_CloseGamepad", Type.VOID, Type.PTR);
        gamepadConnected = fn(library, "SDL_GamepadConnected", Type.BOOL, Type.PTR);
        getGamepadAxis = fn(library, "SDL_GetGamepadAxis", Type.S16, Type.PTR, Type.S32);
        getGamepadButton = fn(library, "SDL_GetGamepadButton", Type.BOOL, Type.PTR, Type.S32);
        getGamepadName = fn(library, "SDL_GetGamepadName", Type.PTR, Type.PTR);
        getGamepadJoystick = fn(library, "SDL_GetGamepadJoystick", Type.PTR, Type.PTR);
        joystickConnected = fn(library, "SDL_JoystickConnected", Type.BOOL, Type.PTR);
        getNumJoystickAxes = fn(library, "SDL_GetNumJoystickAxes", Type.S32, Type.PTR);
        getJoystickAxis = fn(library, "SDL_GetJoystickAxis", Type.S16, Type.PTR, Type.S32);
        getNumJoystickButtons = fn(library, "SDL_GetNumJoystickButtons", Type.S32, Type.PTR);
        getJoystickButton = fn(library, "SDL_GetJoystickButton", Type.BOOL, Type.PTR, Type.S32);
        getNumJoystickHats = fn(library, "SDL_GetNumJoystickHats", Type.S32, Type.PTR);
        getJoystickHat = fn(library, "SDL_GetJoystickHat", Type.U8, Type.PTR, Type.S32);
        getJoystickName = fn(library, "SDL_GetJoystickName", Type.PTR, Type.PTR);
        pumpEvents = fn(library, "SDL_PumpEvents", Type.VOID);
    }

    private static NativeFunction fn(SharedLibrary library, String name, Type result, Type... args) {
        long address = library.getFunctionAddress(name);
        if (address == 0L) {
            throw new IllegalStateException("SDL3 に " + name + " がありません");
        }
        return new NativeFunction(name, address, result, args);
    }

    // ------------------------------------------------------------------
    // 読み込み
    // ------------------------------------------------------------------

    /** 読み込みの状態。0 = まだ、1 = 使える、-1 = 失敗した（二度と試さない）。 */
    private static int state;
    private static Sdl3 instance;

    /**
     * 読み込んだ SDL3。初めて呼んだときに読み込んで立ち上げる（0.5〜0.9 秒かかる）。使えなければ null。
     * <b>メインスレッドから呼ぶこと。</b>
     */
    static Sdl3 get() {
        if (state == 0) {
            instance = load();
            state = instance != null ? 1 : -1;
        }
        return instance;
    }

    /** この OS・CPU 向けの native が jar に入っているか。入っていなければ GLFW で読み、フォースフィードバックを出さない。 */
    static boolean bundled() {
        String resource = resourcePath();
        return resource != null && Sdl3.class.getResource(resource) != null;
    }

    /**
     * 読み込んで、ゲームパッド・joystick・haptic を立ち上げる。失敗したら null（理由はログへ）。
     */
    private static Sdl3 load() {
        String resource = resourcePath();
        if (resource == null) {
            LOGGER.info("この OS・CPU 向けの SDL3 は入っていません（コントローラは GLFW で読みます）");
            return null;
        }
        Sdl3 sdl;
        try {
            Path file = extract(resource);
            sdl = new Sdl3(APIUtil.apiCreateLibrary(file.toString()));
        } catch (IOException | RuntimeException | LinkageError e) {
            LOGGER.warn("SDL3 を読み込めませんでした（コントローラは GLFW で読みます）", e);
            return null;
        }
        // 入力の経路は 26.3（Minecraft の SDL3）と同じ既定のまま。SDL のウィンドウが無いので、
        // ウィンドウが手前にあるかで入力を捨てないようにだけしておく（手前にあるかはゲームの側で見る）
        sdl.hint("SDL_JOYSTICK_ALLOW_BACKGROUND_EVENTS", "1");
        // Windows で「機器がつながった」の知らせを SDL 自身のスレッドで受ける。SDL のウィンドウもメッセージの汲み出しも
        // 無いアプリ向けの設定。これを入れた状態で、あとからつないだパッドに 0.4〜1.3 秒で気づき、抜くとすぐ消えた
        // （2026-11-16。入れないとどうなるかは試していない）
        sdl.hint("SDL_JOYSTICK_THREAD", "1");
        if (sdl.initSubSystem.call(SDL_INIT_GAMEPAD | SDL_INIT_JOYSTICK) == 0L) {
            LOGGER.warn("SDL3 のゲームパッドを立ち上げられませんでした（コントローラは GLFW で読みます）: {}",
                    sdl.error());
            return null;
        }
        if (sdl.initSubSystem.call(SDL_INIT_HAPTIC) == 0L) {
            // 入力は使える。力を出すときに機器を開けないだけ
            LOGGER.warn("SDL3 の haptic を立ち上げられませんでした（フォースフィードバック無しで続けます）: {}",
                    sdl.error());
        }
        // SDL のイベントは誰も取りに来ないので、軸やボタンのイベントを溜めないようにする。
        // 状態は SdlControllerDevice#poll が SDL_UpdateJoysticks で更新する
        sdl.setJoystickEventsEnabled.call(0L);
        sdl.setGamepadEventsEnabled.call(0L);
        LOGGER.info("SDL3 を読み込みました（コントローラの入力とフォースフィードバック）");
        return sdl;
    }

    /** jar の中の native の場所。対応していない OS・CPU なら null。 */
    private static String resourcePath() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        String cpu;
        if (arch.equals("amd64") || arch.equals("x86_64")) {
            cpu = "x64";
        } else if (arch.equals("aarch64") || arch.equals("arm64")) {
            cpu = "arm64";
        } else {
            return null;
        }
        String folder;
        String file;
        if (os.startsWith("windows")) {
            folder = "windows";
            file = "SDL3.dll";
        } else if (os.startsWith("mac") || os.startsWith("darwin")) {
            folder = "macos";
            file = "libSDL3.dylib";
        } else if (os.startsWith("linux")) {
            folder = "linux";
            file = "libSDL3.so";
        } else {
            return null;
        }
        // フォルダ名に「-」を入れておく。パッケージ名として読めない名前なら、モジュールの決まりで隠されない
        return "/kurumamod/natives/" + folder + "-" + cpu + "/" + file;
    }

    /** native を一時フォルダへ書き出す。すでに同じ中身があればそれを使う（読み込み中のファイルは上書きできない）。 */
    private static Path extract(String resource) throws IOException {
        byte[] bytes;
        try (InputStream in = Sdl3.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IOException(resource + " が jar にありません");
            }
            bytes = in.readAllBytes();
        }
        String name = resource.substring(resource.lastIndexOf('/') + 1);
        Path dir = Path.of(System.getProperty("java.io.tmpdir"), "kurumamod-natives", hash(bytes));
        Path file = dir.resolve(name);
        if (Files.isRegularFile(file) && Files.size(file) == bytes.length) {
            return file;
        }
        Files.createDirectories(dir);
        Path temp = Files.createTempFile(dir, name, ".tmp");
        try {
            Files.write(temp, bytes);
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException e) {
                // 同時に起動したもう一方が先に置いた
                if (!Files.isRegularFile(file) || Files.size(file) != bytes.length) {
                    throw e;
                }
            }
        } finally {
            Files.deleteIfExists(temp);
        }
        return file;
    }

    private static String hash(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-1").digest(bytes);
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                text.append(String.format(Locale.ROOT, "%02x", digest[i]));
            }
            return text.toString();
        } catch (NoSuchAlgorithmException e) {
            return "sdl3-" + bytes.length;
        }
    }

    // ------------------------------------------------------------------
    // 呼びやすくしたもの
    // ------------------------------------------------------------------

    private void hint(String name, String value) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            setHint.call(MemoryUtil.memAddress(stack.UTF8(name)), MemoryUtil.memAddress(stack.UTF8(value)));
        }
    }

    /** 最後の失敗の理由。 */
    String error() {
        return string(getError.call());
    }

    static String string(long address) {
        return address == 0L ? "" : MemoryUtil.memUTF8(address);
    }

    /** つながっている joystick の ID（OS が見つけた順）。 */
    int[] joysticks() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer count = stack.calloc(4);
            long list = getJoysticks.call(MemoryUtil.memAddress(count));
            if (list == 0L) {
                return new int[0];
            }
            try {
                int[] ids = new int[Math.max(0, count.getInt(0))];
                for (int i = 0; i < ids.length; i++) {
                    ids[i] = MemoryUtil.memGetInt(list + 4L * i);
                }
                return ids;
            } finally {
                free.call(list);
            }
        }
    }
}
