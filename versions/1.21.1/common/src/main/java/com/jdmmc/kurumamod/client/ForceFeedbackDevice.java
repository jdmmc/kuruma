package com.jdmmc.kurumamod.client;

import com.jdmmc.kurumamod.client.input.ForceFeedback;
import com.jdmmc.kurumamod.client.input.Rumble;
import com.jdmmc.kurumamod.entity.CarEntity;
import net.minecraft.client.Minecraft;

/**
 * ハンコンへ力を出し、パッドを振動させる（26.3 の同じ名前のクラスと同じ役目）。<b>力を出すのは別 MOD の
 * KurumaMod Controller Feedback Add-on</b>（core の {@code ControllerAddon} が起動時に置く。入っていなければ何も出さない）。
 * ここは Minecraft から力の元を拾って core へ渡すだけ。
 */
public final class ForceFeedbackDevice {

    private ForceFeedbackDevice() {
    }

    /** 毎ティックの終わり（車の物理が進んだあと）。運転している車の力を core へ渡す。 */
    public static void onClientTick() {
        if (!ForceFeedback.available() && !Rumble.available()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        CarEntity car = CarClientDriver.ridingCar(minecraft);
        if (car == null || car.getControllingPassenger() != minecraft.player) {
            ForceFeedback.tick(null);
            Rumble.tick(null);
            return;
        }
        ForceFeedback.tick(car.carCore());
        Rumble.tick(car.carCore());
    }

    /** 毎フレームの頭。画面を開いている・ウィンドウが手前にないときは止める。 */
    public static void onFrame() {
        Minecraft minecraft = Minecraft.getInstance();
        boolean active = minecraft.screen == null && minecraft.isWindowActive() && !minecraft.isPaused();
        ForceFeedback.frame(active);
        Rumble.frame(active);
    }
}
