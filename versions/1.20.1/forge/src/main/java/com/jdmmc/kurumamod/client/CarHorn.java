package com.jdmmc.kurumamod.client;

import com.jdmmc.kurumamod.Kurumamod;
import com.jdmmc.kurumamod.client.sound.CarSoundSet;
import com.jdmmc.kurumamod.entity.CarEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * クラクションの音。<b>鳴らすかどうかは車が配る旗</b>（{@code CarCore#LIGHT_HORN}。運転者が立て、灯火と一緒に配られる）で、
 * ここはどのクライアントでも同じように、旗が立った瞬間に手元で 1 回鳴らすだけ。運転者の自分にも同じ道で鳴る。
 */
@Mod.EventBusSubscriber(modid = Kurumamod.MODID, value = Dist.CLIENT)
public final class CarHorn {

    /** いま旗が立っている車。立った瞬間だけを拾うために覚えておく。 */
    private static final Set<CarEntity> SOUNDING = Collections.newSetFromMap(new WeakHashMap<>());

    private CarHorn() {
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.isPaused()) {
            return;
        }
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof CarEntity car) || car.isRemoved() || car.isGhost()) {
                continue;
            }
            if (!car.isHornOn()) {
                SOUNDING.remove(car);
            } else if (SOUNDING.add(car)) {
                honk(car);
            }
        }
    }

    private static void honk(CarEntity car) {
        CarSoundSet sounds = CarSoundSet.of(car.getCarId());
        car.level().playLocalSound(car.getX(), car.getY(), car.getZ(),
                CarSoundEvents.horn(sounds), SoundSource.NEUTRAL,
                CarSound.volume(1.0F, 1.0),
                (float) sounds.tuningOf(CarSoundSet.HORN).pitch(), false);
    }
}
