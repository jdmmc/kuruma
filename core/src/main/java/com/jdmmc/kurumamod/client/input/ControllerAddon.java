package com.jdmmc.kurumamod.client.input;

import org.slf4j.Logger;

import java.nio.file.Path;

/**
 * コントローラのアドオン（別 MOD の KurumaMod Controller Feedback Add-on）との境目。<b>1.20.1・1.21.1 で使う</b>
 * （26.3 は Minecraft 自身が SDL3 を持っているので、版の {@code ControllerDevice}・{@code ForceFeedbackDevice} が直接扱う）。
 *
 * <p><b>この MOD はネイティブライブラリを持たず、呼びもしない。</b>1.20.1・1.21.1 の Minecraft には、ハンコンへ力を
 * 出せる口が無い（GLFW は読むだけ）。力と振動を出すには SDL3 が要り、それはアドオンが持ち込む。アドオンが入って
 * いなければ、コントローラは版の GLFW の読み方で読み、フォースフィードバックと振動は出さない。</p>
 *
 * <p><b>依存の向きはアドオン → この MOD。</b>アドオンのクラス {@link #CLASS_NAME} がこのインターフェースを実装し、
 * こちらは名前で探すだけ（{@link #install}）。この MOD のビルドはアドオンを知らない。</p>
 *
 * <h2>口を変えるとき</h2>
 * <p>ここと {@link ControllerInput.Device}・{@link ForceFeedback.Output}・{@link Rumble.Output} が、2 つの MOD の
 * あいだの約束になる。<b>メソッドを足すなら {@code default} を付けること</b>（古いアドオンがそのまま動く）。
 * それで済まない変更をしたら {@link #API} を上げる。番号が合わないアドオンは使わず、GLFW で読む。</p>
 */
public interface ControllerAddon {

    /** アドオンが持つ実装のクラス名。引数の無い public なコンストラクタを持つこと。 */
    String CLASS_NAME = "com.jdmmc.kurumamodcontrollerfeedback.KurumaModControllerFeedback";

    /** この MOD が話せる口の版。 */
    int API = 1;

    /** アドオンが作られたときの口の版。{@link #API} と違えば使わない。 */
    int api();

    /**
     * 機器を読むもの。
     *
     * @param fallback アドオンが機器を読めないとき（この OS・CPU 向けのライブラリが無い・読み込めない）に任せる読み方
     */
    ControllerInput.Device device(ControllerInput.Device fallback);

    /**
     * ハンコンへ力を出す口。出せない環境なら null。
     *
     * @param device {@link #device} が返したもの（読む機器と力を出す機器を同じにするため）
     */
    ForceFeedback.Output forceFeedback(ControllerInput.Device device);

    /**
     * パッドを振動させる口。出せない環境なら null。
     *
     * @param device {@link #device} が返したもの
     */
    Rumble.Output rumble(ControllerInput.Device device);

    /**
     * クライアントの起動時に 1 回。アドオンがあればそれで読んで力と振動を出し、無ければ {@code glfw} で読むだけにする。
     *
     * @param glfw      版の GLFW の読み方
     * @param configDir 割り当てを置く {@code config/}
     */
    static void install(ControllerInput.Device glfw, Path configDir) {
        Logger logger = org.slf4j.LoggerFactory.getLogger(ControllerAddon.class);
        ControllerInput.Device device = glfw;
        ForceFeedback.Output feedback = null;
        Rumble.Output rumble = null;
        ControllerAddon addon = find(logger);
        if (addon != null) {
            try {
                ControllerInput.Device read = addon.device(glfw);
                if (read != null) {
                    feedback = addon.forceFeedback(read);
                    rumble = addon.rumble(read);
                    device = read;
                }
            } catch (RuntimeException | LinkageError e) {
                // アドオンで何が起きても運転は続けられるべきなので、GLFW で読む
                logger.warn("コントローラのアドオンを使えませんでした（GLFW で読みます）", e);
                device = glfw;
                feedback = null;
                rumble = null;
            }
        }
        ControllerInput.setDevice(device, configDir);
        ForceFeedback.setOutput(feedback);
        Rumble.setOutput(rumble);
    }

    /** アドオンの実装。入っていない・口の版が合わないなら null。 */
    private static ControllerAddon find(Logger logger) {
        Class<?> type;
        try {
            type = Class.forName(CLASS_NAME, true, ControllerAddon.class.getClassLoader());
        } catch (ClassNotFoundException e) {
            logger.info("コントローラのアドオンは入っていません（GLFW で読みます。フォースフィードバックと振動は無し）");
            return null;
        } catch (LinkageError e) {
            logger.warn("コントローラのアドオンを読み込めませんでした（GLFW で読みます）", e);
            return null;
        }
        try {
            ControllerAddon addon = (ControllerAddon) type.getDeclaredConstructor().newInstance();
            if (addon.api() != API) {
                logger.warn("コントローラのアドオンの版が合いません（アドオン {}、この MOD {}）。GLFW で読みます。"
                        + "両方を新しい版にしてください", addon.api(), API);
                return null;
            }
            logger.info("コントローラのアドオンを使います");
            return addon;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            logger.warn("コントローラのアドオンを使えませんでした（GLFW で読みます）", e);
            return null;
        }
    }
}
