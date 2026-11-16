package com.jdmmc.kurumamod.client;

import com.jdmmc.kurumamod.Kurumamod;
import com.jdmmc.kurumamod.client.input.ForceFeedback;
import com.jdmmc.kurumamod.client.input.Rumble;
import com.jdmmc.kurumamod.client.input.sdl.SdlControllerDevice;
import com.jdmmc.kurumamod.client.input.sdl.SdlForceFeedback;
import com.jdmmc.kurumamod.client.input.sdl.SdlRumble;
import com.jdmmc.kurumamod.entity.CarEntity;
import com.jdmmc.kurumamod.physics.CarSpec;
import com.jdmmc.kurumamod.physics.CarState;
import com.jdmmc.kurumamod.physics.SteeringTorque;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * ハンコンへ力を出し、パッドを振動させる（26.3 の同じ名前のクラスと同じ役目）。<b>力を出すのは core の {@link SdlForceFeedback}</b>
 * （MOD が持ち込んだ SDL3。入力を読んでいる {@link SdlControllerDevice} と同じ機器へ出す）。ここは Minecraft から
 * 力の元を拾って core へ渡すだけ。
 */
@Mod.EventBusSubscriber(modid = Kurumamod.MODID, value = Dist.CLIENT)
public final class ForceFeedbackDevice {

    private ForceFeedbackDevice() {
    }

    /** クライアントの起動時に 1 回。この OS・CPU 向けの SDL3 が jar に入っていれば出す口（力と振動）を置く。 */
    public static void install(SdlControllerDevice controllers) {
        SdlForceFeedback feedback = SdlForceFeedback.createIfBundled(controllers);
        ForceFeedback.setOutput(feedback);
        Rumble.setOutput(feedback != null ? new SdlRumble(controllers) : null);
    }

    /** 毎ティックの終わり（車の物理が進んだあと）。運転している車の力を core へ渡す。 */
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || (!ForceFeedback.available() && !Rumble.available())) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        CarEntity car = CarClientDriver.ridingCar(minecraft);
        if (car == null || car.getControllingPassenger() != minecraft.player) {
            ForceFeedback.tick(Double.NaN, 0.0);
            Rumble.tick(null);
            return;
        }
        CarState state = car.carCore().state();
        CarSpec spec = car.carCore().spec();
        ForceFeedback.tick(SteeringTorque.of(spec, state), Math.hypot(state.forwardSpeed, state.lateralSpeed));
        Rumble.tick(car.carCore());
    }

    /** 毎フレームの頭。画面を開いている・ウィンドウが手前にないときは止める。 */
    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        boolean active = minecraft.screen == null && minecraft.isWindowActive() && !minecraft.isPaused();
        ForceFeedback.frame(active);
        Rumble.frame(active);
    }
}
