package com.jdmmc.kurumamod.render;

import com.jdmmc.kurumamod.Kurumamod;
import com.jdmmc.kurumamod.client.effect.GlassRain;
import com.jdmmc.kurumamod.config.ClientConfig;
import com.jdmmc.kurumamod.config.RainDropShape;
import com.jdmmc.kurumamod.entity.CarEntity;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.slf4j.Logger;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * ガラスの雨粒（<b>検証用</b>。ブランチ experiment/glass-rain-drops。1.20.1 だけ）。
 *
 * <p>ガラスを描いた直後に、同じ面をもう 1 回、粒のシェーダー（{@code glass_rain}）で重ねる。粒は面の上の
 * 座標から手続き的に作り、粒の向こうの景色をレンズのように曲げて写す。濡れ具合と粒の流れは
 * {@link GlassRain} が車ごとに持つ。</p>
 *
 * <p>割り切り:</p>
 * <ul>
 *   <li><b>ミラーの描画中・アイコン・ゴーストでは描かない。</b></li>
 *   <li><b>シェーダーパック使用中は、車を描くときには頂点を覚えるだけ</b>にして、パックが仕上げを流す直前に
 *       パックの絵（colortex0）へ描き込む（{@link #renderBeforePackComposite}。タイヤ痕と同じやり方）。
 *       車を描く段で重ねると、パックが粒のシェーダーを自分のものに差し替えてしまう。パックの絵が
 *       読めないとき（OptiFine など）は描かない</li>
 *   <li>描くのはカメラから {@link #MAX_DISTANCE} m までの車。<b>1 台ごとに画面を 1 回写す</b>ので、
 *       近くに何台も居ると重い（まだ測っていない）</li>
 *   <li>ワイパーは無い。降っているかは車の位置で見る（{@code Level#isRainingAt}。屋根の下では乾いていく）</li>
 * </ul>
 */
public final class GlassRainRenderer {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** 粒を描く、カメラからの距離の上限 [m]。これより遠いと粒は 1 画素に満たない。 */
    private static final double MAX_DISTANCE = 24.0;

    /** 1 フレームで進める時間の上限 [s]。止まっていた後に粒が飛ばないように。 */
    private static final double MAX_STEP = 0.1;

    /** 車ごとの状態と RenderType。車が消えれば一緒に消える。 */
    private static final Map<CarEntity, Entry> ENTRIES = new WeakHashMap<>();

    private static ShaderInstance shader;
    private static boolean loadAttempted;
    private static TextureTarget sceneCopy;

    private GlassRainRenderer() {
    }

    /** 覚える頂点 1 つの長さ。 */
    private static final int RECORD = 13;

    private static final class Entry {
        final GlassRain rain = new GlassRain();
        RenderType type;
        long lastNanos;
        /** パック使用中に覚えた頂点。x, y, z, u, v, r, g, b, a, 法線 3 つ, 車体の印 の 13 個ずつ（カメラ基準・向き込み）。 */
        float[] recorded = new float[RECORD * 256];
        int recordedCount;
    }

    /** パック使用中の、このフレームに粒を描く車。 */
    private static final List<Entry> PENDING = new ArrayList<>();
    private static final Matrix4f PENDING_PROJECTION = new Matrix4f();
    private static final Recorder RECORDER = new Recorder();
    /** パック使用中の深度の写し（粒がボンネットや壁の向こうに隠れるかを見る）。 */
    private static TextureTarget depthCopy;

    /** ガラスを積み終えた直後に呼ぶ。姿勢（{@code pose}）は車体のメッシュと同じもの。 */
    static void render(CarEntity car, ObjModel body, PoseStack.Pose pose, MultiBufferSource buffer, int packedLight) {
        Minecraft minecraft = Minecraft.getInstance();
        boolean pack = HeadlightVolume.ShaderPacks.inUse();
        if (!ClientConfig.glassRain || MirrorRenderer.isRendering() || rainShader() == null
                || (pack && HeadlightVolume.ShaderPacks.renderingShadowPass())) {
            return;
        }
        Entry entry = ENTRIES.computeIfAbsent(car, key -> new Entry());
        long now = System.nanoTime();
        double seconds = entry.lastNanos == 0L ? 0.0 : Math.min(MAX_STEP, (now - entry.lastNanos) * 1.0e-9);
        entry.lastNanos = now;
        if (!minecraft.isPaused()) {
            entry.rain.advance(seconds, car.rainingHere(), car.getRenderSpeed(),
                    car.getRenderSlipAngleDegrees(), car.getRenderYaw(minecraft.getFrameTime()));
        }
        if (entry.rain.wetness() <= 0.002) {
            return;
        }
        if (minecraft.gameRenderer.getMainCamera().getPosition().distanceToSqr(car.position())
                > MAX_DISTANCE * MAX_DISTANCE) {
            return;
        }
        if (entry.type == null) {
            GlassRain rain = entry.rain;
            entry.type = KurumaRenderTypes.glassRain(Integer.toString(car.getId()),
                    GlassRainRenderer::rainShader, () -> prepare(rain));
        }
        if (pack) {
            // パックに差し替えられないよう、ここでは覚えるだけ（renderBeforePackComposite が描く）
            if (!PENDING.contains(entry)) {
                entry.recordedCount = 0;
                PENDING.add(entry);
            }
            RECORDER.target = entry;
            body.renderRain(pose, RECORDER, packedLight, ClientConfig.bodyRain);
            return;
        }
        body.renderRain(pose, buffer.getBuffer(entry.type), packedLight, ClientConfig.bodyRain);
    }

    /**
     * シェーダーパックが仕上げを流す直前に、覚えておいた粒をパックの絵（colortex0）へ描き込む
     * （{@code IrisPipelineMixin}）。粒の向こうの景色は、パックの絵の写しから読む。
     */
    public static void renderBeforePackComposite() {
        if (PENDING.isEmpty()) {
            return;
        }
        ShaderInstance program = shader;
        int packScene = MirrorRenderer.isRendering() || program == null ? -1 : IrisScene.colorTexture();
        // 深度は主画面の写しなので、大きさが違えば（パックの描画倍率）重ねられない
        if (packScene < 0 || depthCopy == null
                || IrisScene.width() != depthCopy.width || IrisScene.height() != depthCopy.height) {
            PENDING.clear();
            return;
        }
        int drawFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int readFramebuffer = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int[] viewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        boolean offsetWas = GL11.glIsEnabled(GL11.GL_POLYGON_OFFSET_FILL);
        float offsetFactor = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_FACTOR);
        float offsetUnits = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_UNITS);
        try {
            int sceneCopyTexture = IrisScene.copy(packScene);
            IrisScene.bindForWriteWithDepth(packScene, depthCopy.getDepthTextureId());
            // 粒はガラスと同じ面にある。深度が同じで負けないよう、少し手前へ寄せる
            GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
            GL11.glPolygonOffset(-2.0F, -4.0F);
            program.setSampler("SceneSampler", sceneCopyTexture);
            for (Entry entry : PENDING) {
                setUniforms(program, entry.rain);
                drawRecorded(entry, program);
            }
        } finally {
            GL11.glPolygonOffset(offsetFactor, offsetUnits);
            if (!offsetWas) {
                GL11.glDisable(GL11.GL_POLYGON_OFFSET_FILL);
            }
            IrisScene.detachDepth();
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFramebuffer);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFramebuffer);
            GlStateManager._viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            PENDING.clear();
        }
    }

    /** 覚えた頂点を自前のシェーダーで描く（{@link DeferredGlows#draw} と同じ手順。頂点の並びだけ違う）。 */
    private static void drawRecorded(Entry entry, ShaderInstance program) {
        if (entry.recordedCount == 0) {
            return;
        }
        Matrix4f oldProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting oldSorting = RenderSystem.getVertexSorting();
        PoseStack modelView = RenderSystem.getModelViewStack();
        modelView.pushPose();
        modelView.setIdentity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(PENDING_PROJECTION, VertexSorting.DISTANCE_TO_ORIGIN);

        // ブレンドは OpenGL を直接呼ぶ（Oculus は RenderSystem のブレンドを横取りして固定する。DeferredGlows と同じ）
        boolean blendWas = GL11.glIsEnabled(GL11.GL_BLEND);
        int oldSrcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        int oldDstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        int dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        int equation = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB);
        GL11.glEnable(GL11.GL_BLEND);
        GL14.glBlendEquation(GL14.GL_FUNC_ADD);
        GL14.glBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(515); // GL_LEQUAL
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(() -> program);

        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
        float[] data = entry.recorded;
        for (int i = 0; i < entry.recordedCount; i++) {
            int o = i * RECORD;
            builder.vertex(data[o], data[o + 1], data[o + 2])
                    .color(data[o + 5], data[o + 6], data[o + 7], data[o + 8])
                    .uv(data[o + 3], data[o + 4])
                    .overlayCoords((int) data[o + 12], 10)
                    .uv2(0xF000F0)
                    .normal(data[o + 9], data[o + 10], data[o + 11])
                    .endVertex();
        }
        BufferUploader.drawWithShader(builder.end());

        GL14.glBlendEquation(equation);
        GL14.glBlendFuncSeparate(oldSrcRgb, oldDstRgb, srcAlpha, dstAlpha);
        if (!blendWas) {
            GL11.glDisable(GL11.GL_BLEND);
        }
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        modelView.popPose();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(oldProjection, oldSorting);
    }

    /** 頂点を覚えるだけの書き込み先（パック使用中）。位置は呼ぶ側が行列を掛け終えたもの。 */
    private static final class Recorder implements VertexConsumer {
        Entry target;
        private float x;
        private float y;
        private float z;
        private float u;
        private float v;
        private float r;
        private float g;
        private float b;
        private float a;
        private float nx;
        private float ny;
        private float nz;
        private int body;

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            this.x = (float) x;
            this.y = (float) y;
            this.z = (float) z;
            return this;
        }

        @Override
        public VertexConsumer color(int red, int green, int blue, int alpha) {
            r = red / 255.0F;
            g = green / 255.0F;
            b = blue / 255.0F;
            a = alpha / 255.0F;
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            this.u = u;
            this.v = v;
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            body = u;
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            nx = x;
            ny = y;
            nz = z;
            return this;
        }

        @Override
        public void endVertex() {
            Entry entry = target;
            if ((entry.recordedCount + 1) * RECORD > entry.recorded.length) {
                entry.recorded = java.util.Arrays.copyOf(entry.recorded, entry.recorded.length * 2);
            }
            int o = entry.recordedCount * RECORD;
            float[] data = entry.recorded;
            data[o] = x;
            data[o + 1] = y;
            data[o + 2] = z;
            data[o + 3] = u;
            data[o + 4] = v;
            data[o + 5] = r;
            data[o + 6] = g;
            data[o + 7] = b;
            data[o + 8] = a;
            data[o + 9] = nx;
            data[o + 10] = ny;
            data[o + 11] = nz;
            data[o + 12] = body;
            entry.recordedCount++;
        }

        @Override
        public void defaultColor(int red, int green, int blue, int alpha) {
        }

        @Override
        public void unsetDefaultColor() {
        }
    }

    /** パック使用中の段取り。空の後で前のフレームの残りを捨て、粒の直前で深度と射影を覚える。 */
    @Mod.EventBusSubscriber(modid = Kurumamod.MODID, value = Dist.CLIENT)
    public static final class Stages {
        private Stages() {
        }

        @SubscribeEvent
        public static void onRenderLevel(RenderLevelStageEvent event) {
            if (MirrorRenderer.isRendering()) {
                return;
            }
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
                // 仕上げの前に描けなかったぶん（パックを切り替えた直後など）を持ち越さない
                PENDING.clear();
            } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRIPWIRE_BLOCKS && !PENDING.isEmpty()) {
                PENDING_PROJECTION.set(event.getProjectionMatrix());
                captureDepth(Minecraft.getInstance().getMainRenderTarget());
            }
        }
    }

    /** 主画面の深度を写す（{@link CarSkidMarks} と同じ。パックが結んでいる先は元へ戻す）。 */
    private static void captureDepth(RenderTarget main) {
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int[] viewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        if (depthCopy == null) {
            depthCopy = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
        } else if (depthCopy.width != main.width || depthCopy.height != main.height) {
            depthCopy.resize(main.width, main.height, Minecraft.ON_OSX);
        }
        if (main.isStencilEnabled() && !depthCopy.isStencilEnabled()) {
            depthCopy.enableStencil();
        }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, depthCopy.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, main.width, main.height,
                GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
        GlStateManager._viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
    }

    /** 描く直前（シェーダーを結んだ後）。画面を写して、この車の値を入れる。 */
    private static void prepare(GlassRain rain) {
        ShaderInstance s = shader;
        if (s == null) {
            return;
        }
        captureScene();
        s.setSampler("SceneSampler", sceneCopy.getColorTextureId());
        setUniforms(s, rain);
    }

    private static void setUniforms(ShaderInstance s, GlassRain rain) {
        set(s, "Rain", (float) rain.wetness(), (float) rain.staticDensity(), (float) rain.gravityFade(),
                (float) rain.time());
        for (int layer = 0; layer <= GlassRain.WIND_LAYERS; layer++) {
            s.safeGetUniform("Travel" + layer).set((float) rain.travel(layer, 0), (float) rain.travel(layer, 1),
                    (float) rain.travel(layer, 2));
        }
        s.safeGetUniform("Flow0").set((float) rain.flow(0, 0), (float) rain.flow(0, 1), (float) rain.flow(0, 2));
        s.safeGetUniform("Flow1").set((float) rain.flow(1, 0), (float) rain.flow(1, 1), (float) rain.flow(1, 2));
        // x は粒の形（0 丸, 1 四角）
        set(s, "Stretch", ClientConfig.rainDropShape == RainDropShape.SQUARE ? 1.0F : 0.0F,
                (float) rain.windStretch(0), (float) rain.windStretch(1),
                (float) rain.windStretch(2));
    }

    private static void set(ShaderInstance s, String name, float a, float b, float c, float d) {
        var uniform = s.getUniform(name);
        if (uniform != null) {
            uniform.set(a, b, c, d);
        }
    }

    /**
     * いま描いている先の色を写す。粒はこれを曲げて読む（描いている先そのものは同時に読めない）。
     *
     * <p><b>結び先は先に覚えてから。</b>{@code TextureTarget} は作る・大きさを変えるときに結び先を外す。</p>
     */
    private static void captureScene() {
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int[] viewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        if (sceneCopy == null) {
            sceneCopy = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
        } else if (sceneCopy.width != main.width || sceneCopy.height != main.height) {
            sceneCopy.resize(main.width, main.height, Minecraft.ON_OSX);
        }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, draw);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, sceneCopy.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, main.width, main.height,
                GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
        GlStateManager._viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
    }

    /**
     * 粒のシェーダー。シェーダーパックを有効にしたまま起動すると {@code RegisterShadersEvent} が飛ばないので、
     * 無ければここで読む（{@link HeadlightVolume#ensureShaders} と同じ理由）。
     */
    private static ShaderInstance rainShader() {
        if (shader == null && !loadAttempted) {
            loadAttempted = true;
            try {
                shader = new ShaderInstance(Minecraft.getInstance().getResourceManager(),
                        new ResourceLocation(Kurumamod.MODID, "glass_rain"), DefaultVertexFormat.NEW_ENTITY);
            } catch (IOException | RuntimeException e) {
                LOGGER.error("ガラスの雨粒のシェーダーを読めなかった。雨粒は描かない", e);
            }
        }
        return shader;
    }

    @Mod.EventBusSubscriber(modid = Kurumamod.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        private Registration() {
        }

        @SubscribeEvent
        public static void onRegisterShaders(RegisterShadersEvent event) {
            loadAttempted = false;
            try {
                event.registerShader(new ShaderInstance(event.getResourceProvider(),
                        new ResourceLocation(Kurumamod.MODID, "glass_rain"), DefaultVertexFormat.NEW_ENTITY),
                        loaded -> shader = loaded);
            } catch (IOException e) {
                LOGGER.error("ガラスの雨粒のシェーダーを読めなかった。雨粒は描かない", e);
                shader = null;
            }
        }
    }
}
