package com.jdmmc.kurumamod.render;

import com.jdmmc.kurumamod.Kurumamod;
import com.jdmmc.kurumamod.client.effect.GlassRain;
import com.jdmmc.kurumamod.config.ClientConfig;
import com.jdmmc.kurumamod.config.RainDropShape;
import com.jdmmc.kurumamod.entity.CarEntity;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.slf4j.Logger;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.WeakHashMap;

/**
 * ガラスと車体の雨粒（<b>検証用</b>）。26.3 版。
 *
 * <p>粒は面の上の座標から手続き的に作り、粒の向こうの景色をレンズのように曲げて写す
 * （{@code shaders/core/glass_rain.fsh}）。濡れ具合と粒の流れは core の {@link GlassRain} が車ごとに持つ。</p>
 *
 * <h2>どの段で何をするか</h2>
 * <ul>
 *   <li><b>車を預けるとき</b>（{@code CarObjRenderer#submit} → {@link #record}）… 粒の時間を進め、ガラスと外板の
 *       頂点を覚えるだけ。位置はカメラを原点にした世界の向き（{@link DeferredGlows} と同じ）</li>
 *   <li><b>ワールドを描き終えたところ</b>（{@code LevelStageHooks#levelEnd} → {@link #draw}）… 主画面の色を
 *       写し、それを読む自前のパイプラインで主画面へ重ねる。深度は主画面のものを見るだけ（書かない）</li>
 *   <li><b>シェーダーパック使用中</b>は、パックが仕上げを流す直前（{@code LevelStageHooks#beforePackComposite}）に
 *       パックの仕上げ前の絵へ描く。入れられなかったら {@code levelEnd} で仕上がった絵へ</li>
 * </ul>
 *
 * <h2>1.20.1 との違い（割り切り）</h2>
 * <ul>
 *   <li><b>半透明の段ではなく、ワールドを描き終えた後に重ねる。</b>車より手前にある半透明のもの（水・色付きガラス・
 *       粒・煙）は深度を書かないので、粒はその上に出る</li>
 *   <li><b>画面の写しは 1 フレームに 1 回</b>（1.20.1 は車ごと）。ほかの車の粒は、粒越しには写らない</li>
 *   <li>車ごとの値は UBO を増やさず、{@code DynamicTransforms} の空き枠（{@code TextureMat}・{@code ColorModulator}・
 *       {@code ModelOffset}）で渡す（{@link CarMeshes} と同じ借り方。並びは {@code glass_rain.vsh}）</li>
 *   <li>車体の面が視点を向いているかは、頂点を覚えるときに CPU で求める（頂点の形式に法線の枠を増やさないため）</li>
 * </ul>
 *
 * <p>ミラーの描画中・アイコン・ゴースト・パックが影を描いている最中は覚えない。パイプラインのコンパイルや描画に
 * 失敗したら、ログを 1 回出して以後は描かない（再起動まで）。</p>
 */
public final class GlassRainRenderer {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** 粒を描く、カメラからの距離の上限 [m]。これより遠いと粒は 1 画素に満たない。 */
    private static final double MAX_DISTANCE = 24.0;

    /** 1 フレームで進める時間の上限 [s]。止まっていた後に粒が飛ばないように。 */
    private static final double MAX_STEP = 0.1;

    /** 覚える頂点 1 つの長さ。x, y, z, u, v, 法線 3 つ, 軸の作り方, 車体の印, 視点への向き。 */
    private static final int RECORD = 11;

    /** 視点への向き（-1..1）を頂点の短い整数へ詰める倍率。 */
    private static final float FACING_SCALE = 8192.0F;

    /** 車ごとの状態。車が消えれば一緒に消える。 */
    private static final Map<CarEntity, Entry> ENTRIES = new WeakHashMap<>();

    private static final class Entry {
        final GlassRain rain = new GlassRain();
        long lastNanos;
        float[] recorded = new float[RECORD * 256];
        int recordedCount;
    }

    /** このフレームに粒を描く車。 */
    private static final List<Entry> PENDING = new ArrayList<>();

    /**
     * パイプライン。描き先の色の形式（主画面の RGBA8 と、パックの仕上げ前の RGBA16F）と、粒の形（四角・丸）ごと。
     * 粒の形は車ごとの値の枠が埋まっているので、シェーダーの定義（{@code SQUARE_DROPS}）で渡す。
     */
    private static final Map<String, RenderPipeline> PIPELINES = new java.util.HashMap<>();
    /** 描き先の色の写し。形式ごとに 1 枚（{@link HeadlightVolume} と同じ理由）。 */
    private static final Map<GpuFormat, GpuTexture> COPIES = new EnumMap<>(GpuFormat.class);
    private static final Map<GpuFormat, GpuTextureView> COPY_VIEWS = new EnumMap<>(GpuFormat.class);
    /** 描いたフレームの頂点バッファ。GPU が読み終えるまで次のフレームの頭まで閉じずに持つ。 */
    private static final List<GpuBuffer> IN_FLIGHT = new ArrayList<>();
    private static final List<GpuBuffer> RETIRING = new ArrayList<>();
    /**
     * 頂点の並び。位置（float 3）・色（符号なし 1 バイト 4）・UV（float 2）・UV2（short 2）の 28 バイト。
     *
     * <p><b>{@code BufferBuilder} で積まず、バイト列を自分で詰める。</b>この並びは地形（{@code BLOCK}）と同じなので、
     * Iris はパック使用中に {@code BufferBuilder} を自分の長い形式へ差し替え、こちらが入れない要素が足りず
     * 「Missing elements in vertex」で止まる（Fabric + Sodium + Iris で実際に出た）。</p>
     */
    private static final VertexFormat FORMAT = DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP;
    private static final int VERTEX_BYTES = 28;
    private static ByteBuffer vertexBytes;
    private static boolean failed;
    private static boolean announced;

    private static final Recorder RECORDER = new Recorder();

    private GlassRainRenderer() {
    }

    /** 頂点を受け取る口（{@link ObjModel#renderRain}）。位置は行列を掛け終えたもの。 */
    interface Sink {
        void add(float x, float y, float z, float u, float v, float nx, float ny, float nz,
                 boolean flatAxes, boolean body, float facing);
    }

    private static final class Recorder implements Sink {
        Entry target;

        @Override
        public void add(float x, float y, float z, float u, float v, float nx, float ny, float nz,
                        boolean flatAxes, boolean body, float facing) {
            Entry entry = target;
            if ((entry.recordedCount + 1) * RECORD > entry.recorded.length) {
                entry.recorded = Arrays.copyOf(entry.recorded, entry.recorded.length * 2);
            }
            int o = entry.recordedCount * RECORD;
            float[] data = entry.recorded;
            data[o] = x;
            data[o + 1] = y;
            data[o + 2] = z;
            data[o + 3] = u;
            data[o + 4] = v;
            data[o + 5] = nx;
            data[o + 6] = ny;
            data[o + 7] = nz;
            data[o + 8] = flatAxes ? 1.0F : 0.0F;
            data[o + 9] = body ? 1.0F : 0.0F;
            data[o + 10] = facing;
            entry.recordedCount++;
        }
    }

    /**
     * ワールドを描き始めるところ（{@code LevelStageHooks#levelStart}）。前のフレームの描き残しを捨て、
     * 2 フレーム前に描いた頂点バッファを閉じる。ミラーの描画中は呼ばれない。
     */
    public static void beginFrame() {
        PENDING.clear();
        RETIRING.forEach(GpuBuffer::close);
        RETIRING.clear();
        RETIRING.addAll(IN_FLIGHT);
        IN_FLIGHT.clear();
    }

    /**
     * 車を預けるときに呼ぶ（ガラスを預けた直後。姿勢 {@code pose} は車体のメッシュと同じもの）。
     * 粒の時間を進めて、頂点を覚える。
     */
    static void record(CarEntity car, ObjModel body, PoseStack.Pose pose, float partialTick) {
        if (failed || !ClientConfig.glassRain || MirrorRenderer.isRendering()
                || HeadlightVolume.ShaderPacks.renderingShadowPass()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        Entry entry = ENTRIES.computeIfAbsent(car, key -> new Entry());
        if (PENDING.contains(entry)) {
            // 同じフレームに 2 回預けられた（想定外）。2 重に進めない
            return;
        }
        long now = System.nanoTime();
        double seconds = entry.lastNanos == 0L ? 0.0 : Math.min(MAX_STEP, (now - entry.lastNanos) * 1.0e-9);
        entry.lastNanos = now;
        if (!minecraft.isPaused()) {
            entry.rain.advance(seconds, car.rainingHere(), car.getRenderSpeed(),
                    car.getRenderSlipAngleDegrees(), car.getRenderYaw(partialTick));
        }
        if (entry.rain.wetness() <= 0.002) {
            return;
        }
        if (minecraft.gameRenderer.mainCamera().position().distanceToSqr(car.position())
                > MAX_DISTANCE * MAX_DISTANCE) {
            return;
        }
        entry.recordedCount = 0;
        RECORDER.target = entry;
        body.renderRain(pose, RECORDER, ClientConfig.bodyRain);
        if (entry.recordedCount >= 4) {
            PENDING.add(entry);
        }
    }

    /** このフレームに描く粒が残っているか。 */
    public static boolean hasPending() {
        return !PENDING.isEmpty();
    }

    /**
     * 覚えておいた粒を描く。描いたら空にするので、同じフレームに 2 回呼んでも 2 重には描かない。
     * <b>例外は外へ出さない。</b>
     *
     * @param target        描き先（色）のテクスチャ。写しを取ってから書く
     * @param targetView    同じものの見え方
     * @param depth         世界の深度（見るだけ。逆向き）
     * @param viewRotation  視点の回転（{@code CameraRenderState#viewRotationMatrix}）
     */
    public static void draw(GpuTexture target, GpuTextureView targetView, GpuTextureView depth, Matrix4f viewRotation) {
        if (PENDING.isEmpty()) {
            return;
        }
        if (failed || target == null || targetView == null || depth == null) {
            PENDING.clear();
            return;
        }
        try {
            GpuFormat format = target.getFormat();
            CompiledRenderPipeline pipeline = RenderSystem.getCompiledPipelineNullable(
                    pipeline(format, ClientConfig.rainDropShape == RainDropShape.SQUARE));
            if (pipeline == null) {
                fail("雨粒のパイプラインを作れなかった（直前のログの Couldn't compile pipeline を参照）", null);
                return;
            }
            GpuDevice device = RenderSystem.getDevice();
            CommandEncoder encoder = device.createCommandEncoder();
            GpuTextureView scene = snapshot(encoder, target);
            if (FORMAT.getVertexSize() != VERTEX_BYTES) {
                fail("雨粒の頂点の形式が想定と違う（" + FORMAT + "）", null);
                return;
            }
            // 頂点と車ごとの値は、パスを開く前に全部用意する（リングバッファへはパスの中で書かない）
            List<GpuBuffer> buffers = new ArrayList<>();
            List<Integer> indexCounts = new ArrayList<>();
            List<GpuBufferSlice> transforms = new ArrayList<>();
            int most = 0;
            for (Entry entry : PENDING) {
                int vertices = entry.recordedCount - entry.recordedCount % 4;
                if (vertices < 4) {
                    continue;
                }
                ByteBuffer data = vertexBytes(vertices * VERTEX_BYTES);
                float[] d = entry.recorded;
                for (int i = 0; i < vertices; i++) {
                    int o = i * RECORD;
                    data.putFloat(d[o]).putFloat(d[o + 1]).putFloat(d[o + 2]);
                    data.put(unorm(d[o + 5] * 0.5F + 0.5F)).put(unorm(d[o + 6] * 0.5F + 0.5F))
                            .put(unorm(d[o + 7] * 0.5F + 0.5F)).put(unorm(d[o + 8]));
                    data.putFloat(d[o + 3]).putFloat(d[o + 4]);
                    data.putShort((short) d[o + 9]).putShort((short) Math.round(d[o + 10] * FACING_SCALE));
                }
                data.flip();
                // 四角 1 枚は三角 2 枚（番号 6 つ）
                int indexCount = vertices / 4 * 6;
                GpuBuffer vertexBuffer = device.createBuffer(() -> "kurumamod glass rain", GpuBuffer.USAGE_VERTEX, data);
                IN_FLIGHT.add(vertexBuffer);
                buffers.add(vertexBuffer);
                indexCounts.add(indexCount);
                most = Math.max(most, indexCount);
                transforms.add(writeTransform(viewRotation, entry.rain));
            }
            if (buffers.isEmpty()) {
                return;
            }
            RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
            GpuBuffer indexBuffer = indices.getBuffer(most);
            try (RenderPass pass = encoder.createRenderPass(() -> "kurumamod glass rain", targetView,
                    Optional.empty(), depth, OptionalDouble.empty())) {
                pass.setPipeline(pipeline);
                RenderSystem.bindDefaultUniforms(pass);
                pass.setUniform("SceneSampler", scene, HeadlightShadows.nearest());
                pass.setIndexBuffer(indexBuffer, indices.type());
                for (int i = 0; i < buffers.size(); i++) {
                    pass.setUniform("DynamicTransforms", transforms.get(i));
                    pass.setVertexBuffer(0, buffers.get(i).slice());
                    pass.drawIndexed(indexCounts.get(i), 1, 0, 0, 0);
                }
            }
            if (!announced) {
                announced = true;
                LOGGER.info("雨粒を描き始めた（{} 台、{}、{}）", buffers.size(), format,
                        RenderSystem.getDevice().getDeviceInfo().backendName());
            }
        } catch (RuntimeException e) {
            fail("雨粒を描けなかった", e);
        } finally {
            PENDING.clear();
        }
    }

    /**
     * 車ごとの値を {@code DynamicTransforms} へ詰める。<b>並びは {@code glass_rain.vsh} と同じ</b>:
     * <ul>
     *   <li>{@code ModelViewMat} … 視点の回転</li>
     *   <li>{@code ColorModulator} … 濡れ具合, 止まっている粒の濃さ, 垂れる粒の濃さ, 時刻</li>
     *   <li>{@code TextureMat} の列 0〜3 の xyz … 粒が流れた量（0 が垂れる粒、1〜3 が風の粒）</li>
     *   <li>{@code TextureMat} の列 1〜3 の w … 風の粒の尾の伸び</li>
     *   <li>{@code ModelOffset} … 垂れる粒の向きの X・Z、風の粒の向きの X。{@code TextureMat} の列 0 の w … 風の粒の向きの Z
     *       （向きの Y は垂れる粒が -1、風の粒が 0 で決まっている）</li>
     * </ul>
     */
    private static GpuBufferSlice writeTransform(Matrix4f viewRotation, GlassRain rain) {
        Matrix4f packed = new Matrix4f();
        for (int layer = 0; layer <= GlassRain.WIND_LAYERS; layer++) {
            packed.setColumn(layer, new Vector4f((float) rain.travel(layer, 0), (float) rain.travel(layer, 1),
                    (float) rain.travel(layer, 2),
                    layer == 0 ? (float) rain.flow(1, 2) : (float) rain.windStretch(layer - 1)));
        }
        return RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f(viewRotation),
                new Vector4f((float) rain.wetness(), (float) rain.staticDensity(), (float) rain.gravityFade(),
                        (float) rain.time()),
                new Vector3f((float) rain.flow(0, 0), (float) rain.flow(0, 2), (float) rain.flow(1, 0)),
                packed);
    }

    /** 頂点を詰める入れ物（使い回す。足りなければ作り直す）。 */
    private static ByteBuffer vertexBytes(int size) {
        if (vertexBytes == null || vertexBytes.capacity() < size) {
            vertexBytes = ByteBuffer.allocateDirect(Math.max(size, VERTEX_BYTES * 1024)).order(ByteOrder.nativeOrder());
        }
        vertexBytes.clear();
        return vertexBytes;
    }

    private static byte unorm(float value) {
        return (byte) Math.round(Math.max(0.0F, Math.min(1.0F, value)) * 255.0F);
    }

    /** 描き先の色を写しへ写す（大きさか形式が違えば作り直す）。粒はこれを曲げて読む。 */
    private static GpuTextureView snapshot(CommandEncoder encoder, GpuTexture source) {
        int width = source.getWidth(0);
        int height = source.getHeight(0);
        GpuFormat format = source.getFormat();
        GpuTexture copy = COPIES.get(format);
        if (copy == null || copy.getWidth(0) != width || copy.getHeight(0) != height) {
            if (copy != null) {
                COPY_VIEWS.get(format).close();
                copy.close();
            }
            GpuDevice device = RenderSystem.getDevice();
            copy = device.createTexture("kurumamod glass rain scene copy",
                    GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, format, width, height, 1, 1);
            COPIES.put(format, copy);
            COPY_VIEWS.put(format, device.createTextureView(copy));
        }
        encoder.copyTextureToTexture(source, copy, 0, 0, 0, 0, 0, width, height);
        return COPY_VIEWS.get(format);
    }

    private static void fail(String message, Exception e) {
        failed = true;
        LOGGER.error("{}。以後は雨粒を描かない", message, e);
    }

    private static RenderPipeline pipeline(GpuFormat format, boolean square) {
        String key = format.name().toLowerCase(java.util.Locale.ROOT) + (square ? "_square" : "_round");
        return PIPELINES.computeIfAbsent(key, k -> build(k, format, square));
    }

    private static RenderPipeline build(String key, GpuFormat f, boolean square) {
        RenderPipeline.Builder builder = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET);
        if (square) {
            builder.withShaderDefine("SQUARE_DROPS");
        }
        return builder
                .withLocation(Identifier.fromNamespaceAndPath(Kurumamod.MODID, "pipeline/glass_rain_" + key))
                .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                .withBindGroupLayout(BindGroupLayout.builder()
                        .withUniform("SceneSampler", UniformType.COMBINED_IMAGE_SAMPLER)
                        .build())
                .withVertexShader(Identifier.fromNamespaceAndPath(Kurumamod.MODID, "core/glass_rain"))
                .withFragmentShader(Identifier.fromNamespaceAndPath(Kurumamod.MODID, "core/glass_rain"))
                .withVertexBinding(0, FORMAT)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                // 深度は見るが書かない（ガラスと同じ）。粒は車体と同じ面にあるので、手前へ寄せる。
                // 深度は逆向き（手前ほど大きい）なので、寄せるのは正の向き
                .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false, 2.0F, 4.0F))
                .withColorTargetState(new ColorTargetState(Optional.of(new BlendFunction(
                        BlendFactor.SRC_ALPHA, BlendFactor.ONE_MINUS_SRC_ALPHA, BlendFactor.ZERO, BlendFactor.ONE)),
                        f, ColorTargetState.WRITE_ALL))
                .withCull(false)
                .build();
    }
}
