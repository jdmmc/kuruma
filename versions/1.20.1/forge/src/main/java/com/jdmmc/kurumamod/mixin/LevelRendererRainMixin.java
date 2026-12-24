package com.jdmmc.kurumamod.mixin;

import com.jdmmc.kurumamod.render.RainShelter;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * バニラの雨を車の屋根で止める（検証用）。雨の柱が「どの高さから上に降るか」を訊くところで、
 * 車体に掛かる柱だけ屋根の高さを答える（{@link RainShelter}）。
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererRainMixin {

    @Inject(method = "renderSnowAndRain", at = @At("HEAD"))
    private void kurumamod$collectCars(LightTexture lightTexture, float partialTick, double cameraX, double cameraY,
                                       double cameraZ, CallbackInfo ci) {
        RainShelter.collect(cameraX, cameraY, cameraZ);
    }

    @Redirect(method = "renderSnowAndRain", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getHeight(Lnet/minecraft/world/level/levelgen/Heightmap$Types;II)I"))
    private int kurumamod$stopRainAtRoof(Level level, Heightmap.Types type, int x, int z) {
        return RainShelter.floor(level.getHeight(type, x, z), x, z);
    }
}
