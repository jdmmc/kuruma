package com.jdmmc.kurumamod.mixin;

import com.jdmmc.kurumamod.render.RainShelter;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * バニラの雨を車の屋根で止める（検証用）。雨の柱が「どの高さから上に降るか」を訊くところで、
 * 車体に掛かる柱だけ屋根の高さを答える（{@link RainShelter}）。1.20.1・1.21.1 の {@code LevelRendererRainMixin} と同じ役目。
 *
 * <p>26.3 では雨の柱は {@code WeatherEffectRenderer#extractRenderState} が集める（描くのは後の段）。その中の
 * {@code ClientLevel#getHeight} の呼び出しを包む（素の Minecraft＝Fabric の jar のバイトコードで確認）。
 * <b>{@code @Redirect} にしないこと</b>——1 つの呼び出しを 1 つの MOD しか取れず、こちらが取ると、同じ呼び出しを
 * 取りにきたほかの MOD が起動で落ちる。{@code @WrapOperation} は重ねて効く。</p>
 *
 * <p>ローダーがこのメソッドを書き換えていて当たらなくても、読み込みで落とさない（{@code require = 0}）。
 * そのときは雨が車内を通り抜けるだけ。</p>
 */
@Mixin(WeatherEffectRenderer.class)
public abstract class WeatherRainMixin {

    @Inject(method = "extractRenderState", at = @At("HEAD"), require = 0)
    private void kurumamod$collectCars(ClientLevel level, float ticks, Vec3 cameraPos, WeatherRenderState state,
                                       CallbackInfo ci) {
        RainShelter.collect(cameraPos.x, cameraPos.y, cameraPos.z);
    }

    @WrapOperation(method = "extractRenderState", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;getHeight(Lnet/minecraft/world/level/levelgen/Heightmap$Types;II)I"))
    private int kurumamod$stopRainAtRoof(ClientLevel level, Heightmap.Types type, int x, int z,
                                         Operation<Integer> original) {
        return RainShelter.floor(original.call(level, type, x, z), x, z);
    }
}
