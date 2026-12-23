package com.jdmmc.kurumamod.client;

import com.jdmmc.kurumamod.Kurumamod;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import com.jdmmc.kurumamod.client.input.CarDriver;
import com.jdmmc.kurumamod.entity.CarEntity;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * 運転の入力（core の {@link CarDriver}）に、Minecraft 1.20.1 のキーとプレイヤーを渡す。
 *
 * <p>判断は {@link CarDriver} にだけある。ここはキーの読み方と、車のエンティティを渡すだけ。</p>
 */
@Mod.EventBusSubscriber(modid = Kurumamod.MODID, value = Dist.CLIENT)
public final class CarClientDriver {

    private CarClientDriver() {
    }

    /** クライアントの起動時に 1 回。 */
    public static void install() {
        CarDriver.install(new Host());
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) {
            return;
        }
        keepFlight();
        CarDriver.tick();
    }

    private static boolean wasRiding;
    private static boolean flyingOnBoard;

    /**
     * 車に乗っている間、飛行の切り替えを元へ戻す。
     *
     * <p>クリエイティブではジャンプの 2 度押しで飛行が切り替わり、視野が 1.1 倍になる。車ではジャンプのキーが
     * サイドブレーキなので、続けて引くたびに画面が伸び縮みした。バニラの判定（{@code LocalPlayer#aiStep}）は
     * 乗り物に乗っていても働く。切り替わるのはエンティティのティックの中、視野が決まるのは次のティックの頭より後
     * なので、ティックの頭で戻せば画面には出ない。</p>
     */
    private static void keepFlight() {
        LocalPlayer player = Minecraft.getInstance().player;
        boolean riding = player != null && player.getVehicle() instanceof CarEntity;
        if (riding) {
            var abilities = player.getAbilities();
            if (!wasRiding || !abilities.mayfly) {
                // 乗った時点の状態を覚える。飛べなくなった（ゲームモードが変わった）ならそれに従う
                flyingOnBoard = abilities.flying;
            } else if (abilities.flying != flyingOnBoard) {
                abilities.flying = flyingOnBoard;
                player.onUpdateAbilities();
            }
        }
        wasRiding = riding;
    }

    /** いま運転している車。運転していなければ null。 */
    @Nullable
    public static CarEntity driving() {
        return (CarEntity) CarDriver.driving();
    }

    /** 乗っている車（運転席でも助手席でも）。乗っていなければ null。 */
    public static CarEntity ridingCar(Minecraft minecraft) {
        return minecraft.player != null && minecraft.player.getVehicle() instanceof CarEntity car ? car : null;
    }

    /** 画面を開いたまま運転するときに車へ渡すキーか。画面側がこれらを握りつぶすのに使う。 */
    public static boolean isDrivingKey(int keyCode, int scanCode) {
        for (CarDriver.Held key : CarDriver.Held.values()) {
            if (mapping(key).matches(keyCode, scanCode)) {
                return true;
            }
        }
        return false;
    }

    /** 割り当てられたキー（またはマウスボタン）がいま物理的に押されているか。 */
    private static boolean isKeyDown(Minecraft minecraft, KeyMapping mapping) {
        InputConstants.Key key = mapping.getKey();
        if (key.equals(InputConstants.UNKNOWN)) {
            return false;
        }
        long window = minecraft.getWindow().getWindow();
        if (key.getType() == InputConstants.Type.MOUSE) {
            return GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
        }
        return key.getType() == InputConstants.Type.KEYSYM && InputConstants.isKeyDown(window, key.getValue());
    }

    private static KeyMapping mapping(CarDriver.Press key) {
        return switch (key) {
            case OPEN_MENU -> KurumaKeys.OPEN_MENU;
            case OPEN_RACE -> KurumaKeys.OPEN_RACE;
            case OPEN_HEADLIGHT_SETTINGS -> KurumaKeys.OPEN_HEADLIGHT_SETTINGS;
            case OPEN_SEAT_DEBUG -> KurumaKeys.OPEN_SEAT_DEBUG;
            case OPEN_SOUND_DEBUG -> KurumaKeys.OPEN_SOUND_DEBUG;
            case OPEN_TUNING -> KurumaKeys.OPEN_TUNING;
            case OPEN_CONTROLLER -> KurumaKeys.OPEN_CONTROLLER;
            case TOGGLE_CAMERA -> KurumaKeys.TOGGLE_CAMERA;
            case TOGGLE_HEADLIGHTS -> KurumaKeys.TOGGLE_HEADLIGHTS;
            case CAMERA_CLOSER -> KurumaKeys.CAMERA_CLOSER;
            case CAMERA_FARTHER -> KurumaKeys.CAMERA_FARTHER;
            case SHIFT_UP -> KurumaKeys.SHIFT_UP;
            case SHIFT_DOWN -> KurumaKeys.SHIFT_DOWN;
            case OPEN_ACTIONS -> Minecraft.getInstance().options.keyShift;
        };
    }

    private static KeyMapping mapping(CarDriver.Held key) {
        var options = Minecraft.getInstance().options;
        return switch (key) {
            case UP -> options.keyUp;
            case DOWN -> options.keyDown;
            case LEFT -> options.keyLeft;
            case RIGHT -> options.keyRight;
            case JUMP -> options.keyJump;
            case SHIFT_UP -> KurumaKeys.SHIFT_UP;
            case SHIFT_DOWN -> KurumaKeys.SHIFT_DOWN;
            case CLUTCH -> KurumaKeys.CLUTCH;
        };
    }

    private static final class Host implements CarDriver.Host {
        @Override
        public int clicks(CarDriver.Press key) {
            KeyMapping mapping = mapping(key);
            int count = 0;
            while (mapping.consumeClick()) {
                count++;
            }
            return count;
        }

        @Override
        public boolean held(CarDriver.Held key) {
            return isKeyDown(Minecraft.getInstance(), mapping(key));
        }

        @Override
        public CarDriver.Movement movement() {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player == null) {
                return null;
            }
            var in = player.input;
            return new CarDriver.Movement(in.up, in.down, in.left, in.right, in.jumping);
        }

        @Override
        public CarDriver.Car riding() {
            return ridingCar(Minecraft.getInstance());
        }

        @Override
        public boolean drives(CarDriver.Car car) {
            Minecraft minecraft = Minecraft.getInstance();
            return minecraft.player != null && car instanceof CarEntity entity
                    && entity.getControllingPassenger() == minecraft.player;
        }

        @Override
        public void cycleCamera() {
            CarCamera.cycleMode();
        }

        @Override
        public void stepCameraDistance(int steps) {
            CarChaseCamera.stepDistance(steps);
        }

        @Override
        public boolean actionsHeld() {
            Minecraft minecraft = Minecraft.getInstance();
            return isKeyDown(minecraft, minecraft.options.keyShift);
        }

        @Override
        public void sneak(boolean down) {
            KeyMapping key = Minecraft.getInstance().options.keyShift;
            if (key.isDown() == down) {
                return;
            }
            key.setDown(down);
            // 「スニーク: 切り替え」にしていると、離す指示は無視され、押す指示のたびに入れ替わる
            if (key.isDown() != down) {
                key.setDown(true);
            }
        }
    }
}
