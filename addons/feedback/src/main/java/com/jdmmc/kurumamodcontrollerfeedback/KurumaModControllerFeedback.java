package com.jdmmc.kurumamodcontrollerfeedback;

import com.jdmmc.kurumamod.client.input.ControllerAddon;
import com.jdmmc.kurumamod.client.input.ControllerInput;
import com.jdmmc.kurumamod.client.input.ForceFeedback;
import com.jdmmc.kurumamod.client.input.Rumble;

/**
 * KurumaMod Controller Feedback Add-on の入口。<b>KurumaMod がこのクラスを名前で探して使う</b>
 * （{@link ControllerAddon#CLASS_NAME}。名前を変えたら両方を直すこと）。
 *
 * <p>このアドオンは Minecraft にもローダーにも触らない（LWJGL core と KurumaMod の口だけ）。ローダーに呼ばれる入口も
 * 持たず、KurumaMod がクライアントの起動時にここを作る。1 つの jar が Forge 1.20.1・NeoForge 1.21.1・Fabric 1.21.1 で
 * そのまま動く。</p>
 *
 * <p>やっていること: jar に入れた SDL3 で、コントローラを読み（{@link SdlControllerDevice}）、ハンコンへ力を出し
 * （{@link SdlForceFeedback}）、パッドを振動させる（{@link SdlRumble}）。</p>
 */
public final class KurumaModControllerFeedback implements ControllerAddon {

    /** KurumaMod が引数無しで作る。 */
    public KurumaModControllerFeedback() {
    }

    @Override
    public int api() {
        // このアドオンを作ったときの KurumaMod の口の版（コンパイルのときに数字として埋まる）
        return ControllerAddon.API;
    }

    @Override
    public ControllerInput.Device device(ControllerInput.Device fallback) {
        return new SdlControllerDevice(fallback);
    }

    @Override
    public ForceFeedback.Output forceFeedback(ControllerInput.Device device) {
        return device instanceof SdlControllerDevice sdl ? SdlForceFeedback.createIfBundled(sdl) : null;
    }

    @Override
    public Rumble.Output rumble(ControllerInput.Device device) {
        return device instanceof SdlControllerDevice sdl && Sdl3.bundled() ? new SdlRumble(sdl) : null;
    }
}
