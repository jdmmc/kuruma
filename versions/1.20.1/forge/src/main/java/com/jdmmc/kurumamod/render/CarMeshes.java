package com.jdmmc.kurumamod.render;

import com.jdmmc.kurumamod.config.ClientConfig;
import com.jdmmc.kurumamod.Kurumamod;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.slf4j.Logger;

import java.io.IOException;

/**
 * 車体・ホイール・タイヤの不透明な面を<b>GPU に置いたまま</b>描く。
 *
 * <h2>なぜ</h2>
 *
 * <p>以前は毎フレーム、すべての頂点を Java で 1 つずつ変換して書き込んでいた（{@link ObjModel#render}）。
 * 車 1 台で約 7,700 面・3 万頂点あり、台数が増えると CPU がこれに食われる。GPU から見れば
 * 大した量ではないので、<b>頂点は最初に 1 度だけ GPU のバッファへ送り</b>、毎フレームは
 * 変換の行列と明るさだけを渡して描く。</p>
 *
 * <h2>明るさは外から渡す</h2>
 *
 * <p>バニラの車体用シェーダーは明るさ（ライトマップの座標）を<b>頂点ごとに</b>読むが、置いたままの
 * 頂点には焼き込めない（車が動けば変わる）。そこで自前のシェーダー（{@code kurumamod:car_mesh}。
 * 中身は {@code rendertype_entity_cutout_no_cull} の写し）で、1 台ぶんの明るさを {@code MeshLight} で渡す。
 * PoseStack も同じく {@code MeshMat} / {@code MeshNormalMat} で渡す。</p>
 *
 * <h2>使わない場面</h2>
 *
 * <ul>
 *   <li>OptiFine のパック、シェーダーパック使用中の鏡（Oculus / Iris のパック使用中は {@code drawForPack} で
 *       パックのプログラムのまま描く。影の段も同じ）</li>
 *   <li>設定 {@code gpuCarMeshes} を切ったとき（見比べるため・何かあったときに戻すため）</li>
 *   <li>シェーダーを読めなかったとき</li>
 * </ul>
 *
 * <p>ガラス・灯火のレンズ・ミラーの面は数が少なく、描き方も別なので以前のまま。</p>
 */
public final class CarMeshes {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final ResourceLocation SHADER = new ResourceLocation(Kurumamod.MODID, "car_mesh");

    private static final int SHADOW_LIGHT = 0xF000F0;

    private static ShaderInstance shader;
    private static boolean loadAttempted;

    private CarMeshes() {
    }

    static ShaderInstance shader() {
        return shader;
    }

    /** GPU に置いた描き方を使えるか。使えなければ呼ぶ側が以前の描き方で描く。 */
    static boolean enabled() {
        if (!ClientConfig.gpuCarMeshes) {
            return false;
        }
        if (HeadlightVolume.ShaderPacks.inUse()) {
            // 鏡はパックの gbuffer の外へ描くので頂点を積む
            return HeadlightVolume.ShaderPacks.irisInUse() && !MirrorRenderer.isRendering();
        }
        ensureShader();
        return shader != null;
    }

    /**
     * 不透明な面を 1 つ描く。
     *
     * @param withoutTire ホイールの付属のタイヤを除くか（タイヤを別に描くとき）
     * @param mirrorX     左右を反転するか（右側のタイヤ）。反転した頂点を別に置いてある
     */
    static void draw(ObjModel model, boolean withoutTire, boolean mirrorX, ResourceLocation texture,
                     PoseStack.Pose pose, int packedLight) {
        if (HeadlightVolume.ShaderPacks.inUse()) {
            drawForPack(model, withoutTire, false, mirrorX, texture, pose, packedLight);
            return;
        }
        drawMesh(model.gpuMesh(withoutTire, mirrorX), texture, pose.pose(), pose.normal(), packedLight);
        // glTF の動くノード。頂点は動かす前の姿勢で GPU に置いたまま、行列に D を掛けて描く（車体だけ。ホイールは動かさない）
        if (!withoutTire && !mirrorX) {
            for (int node : model.animatedNodes()) {
                Matrix4f d = model.nodeMatrix(node);
                drawMesh(model.gpuNodeMesh(node), texture, new Matrix4f(pose.pose()).mul(d),
                        new org.joml.Matrix3f(pose.normal()).mul(d.normal(new org.joml.Matrix3f())), packedLight);
            }
        }
    }

    /** GPU に置いた面を 1 つ、その行列で描く。 */
    private static void drawMesh(VertexBuffer mesh, ResourceLocation texture, Matrix4f matrix,
                                 org.joml.Matrix3f normal, int packedLight) {
        if (mesh == null) {
            return;
        }
        HeadlightCasters.record(mesh, matrix);
        RenderType type = KurumaRenderTypes.carMesh(texture);
        type.setupRenderState();
        shader.safeGetUniform("MeshMat").set(matrix);
        shader.safeGetUniform("MeshNormalMat").set(normal);
        // ライトマップの座標（ブロックの明るさ, 空の明るさ）。どちらも 0〜240
        shader.safeGetUniform("MeshLight").set((float) (packedLight & 0xFFFF), (float) (packedLight >>> 16 & 0xFFFF));
        mesh.bind();
        mesh.drawWithShader(RenderSystem.getModelViewMatrix(), RenderSystem.getProjectionMatrix(), shader);
        VertexBuffer.unbind();
        type.clearRenderState();
    }

    /**
     * シェーダーパック使用中。自前のシェーダーを使わず、バニラの {@code entityCutoutNoCull} の状態で描くので、
     * パックのプログラムがそのまま使われる（Iris がシェーダーを置き換えている）。パックの頂点シェーダーへは
     * 自前の行列を渡せないので、<b>姿勢はモデルビューに畳み込む</b>。法線の行列は Iris のシェーダーが
     * {@code apply} のたびにモデルビューから作るので、描くたびに正しくなる。
     */
    private static void drawForPack(ObjModel model, boolean withoutTire, boolean shadowCaster, boolean mirrorX,
                                    ResourceLocation texture, PoseStack.Pose pose, int packedLight) {
        // 影の面に明るさは関係ない。1 通りにしておけば明るさごとの複製が増えない
        boolean shadow = HeadlightVolume.ShaderPacks.renderingShadowPass();
        int light = shadow ? SHADOW_LIGHT : packedLight;
        drawPackMesh(model.packMesh(withoutTire, shadowCaster, mirrorX, light), texture, pose.pose());
        // glTF の動くノード（パックのプログラムのまま、モデルビューに D まで畳み込む）
        if (!withoutTire && !mirrorX) {
            for (int node : model.animatedNodes()) {
                drawPackMesh(model.packNodeMesh(node, shadowCaster, light), texture,
                        new Matrix4f(pose.pose()).mul(model.nodeMatrix(node)));
            }
        }
    }

    /** シェーダーパック用に GPU に置いた面を 1 つ、その行列で描く。 */
    private static void drawPackMesh(VertexBuffer mesh, ResourceLocation texture, Matrix4f matrix) {
        if (mesh == null) {
            return;
        }
        HeadlightCasters.record(mesh, matrix);
        RenderType type = RenderType.entityCutoutNoCull(texture);
        type.setupRenderState();
        ShaderInstance packShader = RenderSystem.getShader();
        if (packShader != null) {
            Matrix4f modelView = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(matrix);
            mesh.bind();
            mesh.drawWithShader(modelView, RenderSystem.getProjectionMatrix(), packShader);
            VertexBuffer.unbind();
        }
        type.clearRenderState();
    }

    /** シェーダーパックの影の段で、サスペンションを除いた車体を描く。 */
    static void drawShadowCaster(ObjModel model, ResourceLocation texture, PoseStack.Pose pose) {
        drawForPack(model, false, true, false, texture, pose, SHADOW_LIGHT);
    }

    /**
     * シェーダーが無ければ自分で読む。シェーダーパックを有効にしたまま起動すると
     * {@code RegisterShadersEvent} が飛ばないため（{@link HeadlightVolume#ensureShaders} と同じ理由）。
     */
    private static void ensureShader() {
        if (shader != null || loadAttempted) {
            return;
        }
        loadAttempted = true;
        try {
            shader = new ShaderInstance(Minecraft.getInstance().getResourceManager(), SHADER,
                    DefaultVertexFormat.NEW_ENTITY);
        } catch (IOException | RuntimeException e) {
            LOGGER.error("車のメッシュのシェーダーを読めなかった。以前の描き方で描く", e);
        }
    }

    @Mod.EventBusSubscriber(modid = Kurumamod.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        private Registration() {
        }

        @SubscribeEvent
        public static void onRegisterShaders(RegisterShadersEvent event) {
            loadAttempted = false;
            try {
                event.registerShader(new ShaderInstance(event.getResourceProvider(), SHADER,
                        DefaultVertexFormat.NEW_ENTITY), loaded -> shader = loaded);
            } catch (IOException e) {
                LOGGER.error("車のメッシュのシェーダーを読めなかった。以前の描き方で描く", e);
                shader = null;
            }
        }
    }
}
