package com.jdmmc.kurumamod.mixin;

import com.jdmmc.kurumamod.render.RainShelter;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * バニラの雨を車の屋根で止める。雨の柱が「どの高さから上に降るか」を訊くところで、
 * 車体に掛かる柱だけ屋根の高さを答える（{@link RainShelter}）。
 *
 * <p><b>呼び出しを {@code @Redirect} で差し替えないこと。</b>{@code @Redirect} は 1 つの呼び出しを 1 つの MOD しか
 * 取れず、負けた側は起動で落ちる（Forge 1.20.1 の 2.4.0 は Immersive Vehicles と一緒に入れると起動しなかった）。
 * {@code @WrapOperation} は、ほかの MOD の差し替えとも重ねて効く。当たらなくても読み込みで落とさない
 * （{@code require = 0}）。そのときは雨が車内を通り抜けるだけ。</p>
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererRainMixin {

    @Inject(method = "renderSnowAndRain", at = @At("HEAD"))
    private void kurumamod$collectCars(LightTexture lightTexture, float partialTick, double cameraX, double cameraY,
                                       double cameraZ, CallbackInfo ci) {
        RainShelter.collect(cameraX, cameraY, cameraZ);
    }

    @WrapOperation(method = "renderSnowAndRain", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getHeight(Lnet/minecraft/world/level/levelgen/Heightmap$Types;II)I"))
    private int kurumamod$stopRainAtRoof(Level level, Heightmap.Types type, int x, int z,
                                         Operation<Integer> original) {
        return RainShelter.floor(original.call(level, type, x, z), x, z);
    }
}
