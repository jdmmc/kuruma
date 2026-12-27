package com.jdmmc.kurumamod.mixin;

import com.jdmmc.kurumamod.render.HeadlightCasters;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * GPU へ送られる頂点の束を {@link HeadlightCasters#capture} に見せる。ヘッドライトの影を、エンティティの
 * 見た目どおりの形で落とすため（プレイヤー・動物など。車の GPU のメッシュは {@code CarMeshes} が別に覚える）。
 *
 * <p>{@code RenderType#end} ではなくここに割り込むのは、Oculus / Iris がエンティティをまとめて描くとき
 * {@code RenderType#end} を通らないため。写すかどうか（エンティティの段か・不透明か）は受け取る側が決める。</p>
 */
@Mixin(BufferUploader.class)
public abstract class BufferUploaderMixin {

    @Inject(method = "drawWithShader", at = @At("HEAD"))
    private static void kurumamod$captureCasters(BufferBuilder.RenderedBuffer buffer, CallbackInfo ci) {
        BufferBuilder.DrawState state = buffer.drawState();
        HeadlightCasters.capture(buffer.vertexBuffer(), state.vertexCount(), state.format(), state.mode());
    }
}
