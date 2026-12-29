package com.jdmmc.kurumamod.mixin;

import com.jdmmc.kurumamod.render.RainShelter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * バニラの雨を車の屋根で止める。雨の柱が「どの高さから上に降るか」を訊いた答えを、
 * 車体に掛かる柱だけ屋根の高さへ引き上げる（{@link RainShelter}）。
 *
 * <p><b>{@code Level#getHeight} の呼び出しを {@code @Redirect} で差し替えないこと。</b>{@code @Redirect} は
 * 1 つの呼び出しを 1 つの MOD しか取れず、負けた側は {@code require = 1} だと起動で落ちる。Immersive Vehicles が
 * 同じ呼び出しを取るので、2.4.0 は一緒に入れると起動しなかった（どちらが負けるかは mixin の並び順で変わる）。
 * Forge 1.20.1 には MixinExtras が無く {@code @WrapOperation} が使えないので、呼び出しには触らず、
 * 答えを受けた変数のほうを書き換える（{@code @ModifyVariable}）。こうしておけば、ほかの MOD の差し替えとも重ねて効く。</p>
 *
 * <p>どれかが当たらなくても読み込みで落とさない（{@code require = 0}）。そのときは雨が車内を通り抜けるだけ。</p>
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererRainMixin {

    /** いま見ている雨の柱の位置（ブロック座標）。高さを訊く直前に置かれる。描画スレッドでしか触らない。 */
    @Unique
    private static int kurumamod$columnX;
    @Unique
    private static int kurumamod$columnZ;

    @Inject(method = "renderSnowAndRain", at = @At("HEAD"))
    private void kurumamod$collectCars(LightTexture lightTexture, float partialTick, double cameraX, double cameraY,
                                       double cameraZ, CallbackInfo ci) {
        RainShelter.collect(cameraX, cameraY, cameraZ);
    }

    /**
     * 柱の位置を覚える。柱ごとに、高さを訊く直前でバイオームを訊くので、そこへ渡る位置を読む。値は変えない。
     *
     * <p><b>long・double を引数に持つ呼び出しへ {@code @ModifyArg}・{@code @Redirect} を掛けないこと。</b>
     * 最初は {@code MutableBlockPos#set(double, double, double)} に掛けていたが、Embeddium＋Oculus＋
     * Immersive Vehicles と一緒に入れると {@code VerifyError: Bad local variable type} で起動しなかった。
     * Mixin 0.8.5 は引数を退避する変数をほかの MOD の割り込みと使い回すが、2 スロット使う型のときに隣の
     * スロットが空いているかを見ないので、ほかの割り込みが置いた {@code CallbackInfo} を上書きする。
     * 引数が 1 つの呼び出しなら退避そのものが要らない。</p>
     */
    @ModifyArg(method = "renderSnowAndRain", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getBiome(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/Holder;"))
    private BlockPos kurumamod$rememberColumn(BlockPos pos) {
        kurumamod$columnX = pos.getX();
        kurumamod$columnZ = pos.getZ();
        return pos;
    }

    /**
     * 高さの答えを受けた変数を書き換える。{@code ordinal = 8} は、その時点で 9 個目の int の変数
     * （カメラの x・y・z、範囲、向きの番号、柱の z・x、乱数の添字、の次。製品版のバイトコードで確認）。
     *
     * <p>変数を番号で選んでいるので、このメソッドを丸ごと差し替える MOD（OptiFine など）が入ると、別の変数を
     * 指すことがある（番号がある限り当たってしまい、{@code require = 0} では防げない）。そこで、書き換える前に
     * 受け取った値がその柱の高さと同じかを確かめ、違えば触らない。確かめるのは車に掛かる柱だけ。
     * ほかの MOD が高さを変えた柱も触らないことになるが、そこはその MOD に任せる。</p>
     */
    @ModifyVariable(method = "renderSnowAndRain", require = 0, ordinal = 8, at = @At(value = "INVOKE_ASSIGN",
            target = "Lnet/minecraft/world/level/Level;getHeight(Lnet/minecraft/world/level/levelgen/Heightmap$Types;II)I"))
    private int kurumamod$stopRainAtRoof(int height) {
        int roofed = RainShelter.floor(height, kurumamod$columnX, kurumamod$columnZ);
        if (roofed == height) {
            return height;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null
                || level.getHeight(Heightmap.Types.MOTION_BLOCKING, kurumamod$columnX, kurumamod$columnZ) != height) {
            return height;
        }
        return roofed;
    }
}
