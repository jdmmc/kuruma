package com.jdmmc.kurumamod.render;

import com.jdmmc.kurumamod.config.ClientConfig;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * ヘッドライトの影を落とす<b>エンティティの形</b>。ランプの視点から距離の地図（{@link HeadlightShadows}）へ描く。
 *
 * <h2>なぜ</h2>
 *
 * <p>影はもともとブロックの格子だけを見ていて、車や人に当たった光は突き抜けていた。囲む箱
 * （core の {@code LightOccluders}）で遮ると止まりはするが、<b>影が四角くなる</b>。ここでは描かれた頂点そのものを
 * もう一度描くので、影は見た目どおりの形になる。</p>
 *
 * <h2>頂点の出どころは 2 つ</h2>
 *
 * <ul>
 *   <li><b>車の GPU のメッシュ</b>（{@link #record}）… 車体・ホイール・タイヤ・部品の不透明な面は {@link CarMeshes} が
 *       GPU に置いたまま描いている。その描画のたびに「どのバッファを・どの行列で・どの車が」描いたかを覚え、
 *       同じバッファをもう一度描く。頂点は積み直さない。<b>そのランプを持つ車は描かない</b>
 *       （ランプは自分の車体の中にある）</li>
 *   <li><b>それ以外のエンティティ</b>（{@link #capture}）… プレイヤー・動物・ブロックエンティティ・車のうち頂点を積んで
 *       描く部分。本編のエンティティの段で GPU へ送られる頂点（{@code BufferUploader#drawWithShader}。
 *       {@code mixin/BufferUploaderMixin}）から位置だけを写しておく。エンティティの形式（重ねる色 UV1 と法線を持つ）で、
 *       混色を切って描かれたもの＝不透明な面だけ。半透明（ガラス・ゴースト・足元の丸い影）は光を通す。
 *       こちらはどの車のものか分からないので、<b>ランプから {@link #CAPTURED_NEAR} 以内の面は描かない</b>
 *       （自分のレンズやバンパーで自分の光を遮らないため）</li>
 * </ul>
 *
 * <h2>描かないもの</h2>
 *
 * <ul>
 *   <li>ナンバー灯の段（届く距離が短い）</li>
 *   <li>鏡・シェーダーパックの影の段で描かれたもの（視点が違う）</li>
 * </ul>
 */
public final class HeadlightCasters {

    /** 覚える車のメッシュの数の上限（1 フレームぶん）。描画の段が来ないまま積み続けないため。 */
    private static final int MAX = 4096;
    /** 写す頂点の数の上限（三角形にしたあと）。 */
    private static final int MAX_VERTICES = 1_500_000;
    /** 光の範囲の見積もりに足す余裕 [m]。行列の原点（車・車輪の中心）からメッシュの端までより大きく取る。 */
    private static final float CULL_MARGIN = 8.0F;
    /** 地図の横の範囲（正接）。シェーダーの TX_MAX と同じ値。 */
    private static final float TX_MAX = 1.3F;
    /** 車のメッシュの、ランプからこれより近い面は描かない [m]（持ち主の車は丸ごと外してある）。 */
    private static final float MESH_NEAR = 0.3F;
    /** 写した頂点の、ランプからこれより近い面は描かない [m]。 */
    private static final float CAPTURED_NEAR = 1.0F;

    private record Caster(VertexBuffer mesh, Matrix4f matrix, int car) {
    }

    /** 写した頂点のひとかたまり（1 回の描画ぶん）。{@code modelView} はそのときのモデルビュー。 */
    private record Segment(int first, int count, Matrix4f modelView) {
    }

    private static final List<Caster> CASTERS = new ArrayList<>();
    private static final List<Segment> SEGMENTS = new ArrayList<>();
    private static final Matrix4f IDENTITY = new Matrix4f();
    private static int currentCar = -1;
    /** {@code kurumamod:headlight_caster}。読むのは {@link HeadlightVolume}。 */
    static ShaderInstance shader;

    /** 写した頂点の位置（xyz。三角形の並び）。 */
    private static FloatBuffer positions;
    private static int vertices;
    private static boolean capturing;
    private static boolean uploaded;
    private static int vao = -1;
    private static int vbo = -1;
    private static final ByteBuffer COLOR_MASK = MemoryUtil.memAlloc(4);

    private HeadlightCasters() {
    }

    /** 影を落とす形を描けるか（描けなければ、呼ぶ側は箱で遮る）。 */
    static boolean ready() {
        return shader != null;
    }

    /**
     * フレームの始まり（世界を描き始める前）。
     *
     * @param capture このフレームのエンティティの頂点を写すか（光を描く見込みがあるときだけ。写すぶんだけ重い）
     */
    static void beginFrame(boolean capture) {
        CASTERS.clear();
        SEGMENTS.clear();
        currentCar = -1;
        vertices = 0;
        uploaded = false;
        if (positions != null) {
            positions.clear();
        }
        capturing = capture && shader != null && ClientConfig.headlightEntityShadows;
    }

    /** エンティティの段が終わった。これより後に送られる頂点（手・画面）は写さない。 */
    static void endCapture() {
        capturing = false;
    }

    /** ここから {@link #record} されるメッシュは、この車（エンティティの番号）のもの。 */
    static void beginCar(int car) {
        currentCar = car;
    }

    /** {@link CarMeshes} が GPU のメッシュを描くたびに呼ぶ。行列は描画に使ったもの（写しを取る）。 */
    static void record(VertexBuffer mesh, Matrix4f matrix) {
        if (mesh == null || currentCar < 0 || CASTERS.size() >= MAX || shader == null
                // 鏡とパックの影の段は視点が違う。本編で描いたぶんだけ覚える
                || MirrorRenderer.isRendering() || HeadlightVolume.ShaderPacks.renderingShadowPass()) {
            return;
        }
        CASTERS.add(new Caster(mesh, new Matrix4f(matrix), currentCar));
    }

    /**
     * GPU へ送られる頂点の束を見て、エンティティの不透明な面なら位置を写す（{@code mixin/BufferUploaderMixin}）。
     *
     * <p>四角形は三角形 2 つに開いて持つ（あとで自前の頂点配列でそのまま描くため）。</p>
     */
    public static void capture(ByteBuffer data, int vertexCount, VertexFormat format, VertexFormat.Mode mode) {
        if (!capturing || vertexCount <= 0 || data == null
                || (mode != VertexFormat.Mode.QUADS && mode != VertexFormat.Mode.TRIANGLES)
                || MirrorRenderer.isRendering() || HeadlightVolume.ShaderPacks.renderingShadowPass()) {
            return;
        }
        // エンティティの形式か（位置が先頭で、重ねる色と法線を持つ）。ブロック・粒・線は持たない
        List<String> names = format.getElementAttributeNames();
        if (names.isEmpty() || !"Position".equals(names.get(0)) || !names.contains("UV1") || !names.contains("Normal")) {
            return;
        }
        // 半透明（混色あり）と、色を書かない段（ゴーストの深度だけの回）は光を遮らない
        if (GL11.glIsEnabled(GL11.GL_BLEND)) {
            return;
        }
        GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, COLOR_MASK);
        if (COLOR_MASK.get(0) == 0) {
            return;
        }
        int stride = format.getVertexSize();
        int base = data.position();
        if (data.remaining() < vertexCount * stride) {
            return;
        }
        boolean quads = mode == VertexFormat.Mode.QUADS;
        int out = quads ? vertexCount / 4 * 6 : vertexCount;
        if (out <= 0 || vertices + out > MAX_VERTICES) {
            return;
        }
        reserve((vertices + out) * 3);
        if (quads) {
            for (int q = 0; q + 3 < vertexCount; q += 4) {
                for (int corner : QUAD_CORNERS) {
                    put(data, base + (q + corner) * stride);
                }
            }
        } else {
            for (int v = 0; v < vertexCount; v++) {
                put(data, base + v * stride);
            }
        }
        SEGMENTS.add(new Segment(vertices, out, new Matrix4f(RenderSystem.getModelViewMatrix())));
        vertices += out;
    }

    private static final int[] QUAD_CORNERS = {0, 1, 2, 2, 3, 0};

    private static void put(ByteBuffer data, int at) {
        positions.put(data.getFloat(at)).put(data.getFloat(at + 4)).put(data.getFloat(at + 8));
    }

    private static void reserve(int floats) {
        if (positions != null && positions.capacity() >= floats) {
            return;
        }
        int capacity = Math.max(floats, positions == null ? 1 << 16 : positions.capacity() * 2);
        FloatBuffer grown = MemoryUtil.memAllocFloat(capacity);
        if (positions != null) {
            positions.flip();
            grown.put(positions);
            MemoryUtil.memFree(positions);
        }
        positions = grown;
    }

    /**
     * 覚えた形を、いま書き込み先になっている距離の地図へ描く。ブロックまでの距離が色と深度に書いてあること
     * （{@code headlight_shadow.fsh}）。深度で比べるので、ブロックより手前の面だけが残る。
     *
     * @param lampCars    ランプごとの、持ち主の車の番号
     * @param toWorld     車のメッシュの行列を「カメラを原点にした世界の向きの座標」へ直す行列
     *                    （1.20.1 は描画の行列にカメラの回転が入っているので、その逆。1.21.1 は単位行列）
     * @param viewInverse カメラの回転の逆。写した頂点は「そのときのモデルビュー → この逆」で世界の向きへ戻す
     * @param maxDistance 地図に書ける最大の距離 [m]
     * @param ground      下向きの地図へ描くか
     * @param cols        0 ならブロックと共用の地図（1 灯 = 1 段）。正なら升を横にこの数だけ並べた地図
     * @param tileWidth   升の横 [画素]
     * @param tileHeight  升の縦 [画素]
     */
    static void render(Matrix4f[] lamps, int[] lampCars, int count, Matrix4f toWorld, Matrix4f viewInverse,
                       float maxDistance, boolean ground, int cols, int tileWidth, int tileHeight) {
        if (shader == null || (CASTERS.isEmpty() && SEGMENTS.isEmpty())) {
            return;
        }
        Matrix4f[] world = new Matrix4f[CASTERS.size()];
        for (int k = 0; k < world.length; k++) {
            world[k] = new Matrix4f(toWorld).mul(CASTERS.get(k).matrix());
        }
        Matrix4f[] captured = new Matrix4f[SEGMENTS.size()];
        for (int k = 0; k < captured.length; k++) {
            captured[k] = new Matrix4f(viewInverse).mul(SEGMENTS.get(k).modelView());
        }
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LESS);
        RenderSystem.depthMask(true);
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        shader.safeGetUniform("MaxDistance").set(maxDistance);
        shader.safeGetUniform("Ground").set(ground ? 1.0F : 0.0F);
        if (!SEGMENTS.isEmpty() && !uploaded) {
            // 地図は 2 枚あるが、送るのは 1 フレームに 1 度
            uploadCaptured();
            uploaded = true;
        }
        for (int i = 0; i < count; i++) {
            Matrix4f lamp = lamps[i];
            if (lamp.m33() > 0.5F) {
                continue; // ナンバー灯
            }
            if (cols > 0) {
                GlStateManager._viewport(i % cols * tileWidth, i / cols * tileHeight, tileWidth, tileHeight);
            } else {
                // 1 灯 = 地図の 1 段
                GlStateManager._viewport(0, i * HeadlightShadows.MAP_TILE_HEIGHT,
                        HeadlightShadows.MAP_WIDTH, HeadlightShadows.MAP_TILE_HEIGHT);
            }
            shader.safeGetUniform("LampPos").set(lamp.m00(), lamp.m01(), lamp.m02());
            shader.safeGetUniform("LampAxis").set(lamp.m10(), lamp.m11(), lamp.m12());
            shader.safeGetUniform("LampRight").set(lamp.m20(), lamp.m21(), lamp.m22());
            shader.safeGetUniform("LampUp").set(lamp.m30(), lamp.m31(), lamp.m32());
            shader.safeGetUniform("MinDistance").set(MESH_NEAR);
            for (int k = 0; k < world.length; k++) {
                Caster caster = CASTERS.get(k);
                if (caster.car() == lampCars[i] || outOfBeam(lamp, world[k], maxDistance)) {
                    continue;
                }
                shader.safeGetUniform("CasterMat").set(world[k]);
                caster.mesh().bind();
                caster.mesh().drawWithShader(IDENTITY, IDENTITY, shader);
            }
            if (!SEGMENTS.isEmpty()) {
                GlStateManager._glBindVertexArray(vao);
                shader.safeGetUniform("MinDistance").set(CAPTURED_NEAR);
                for (int k = 0; k < captured.length; k++) {
                    Segment segment = SEGMENTS.get(k);
                    shader.safeGetUniform("CasterMat").set(captured[k]);
                    shader.apply();
                    GL11.glDrawArrays(GL11.GL_TRIANGLES, segment.first(), segment.count());
                }
                shader.clear();
            }
        }
        // Minecraft が覚えている「いま結んである頂点配列」を捨てさせる（自前のものを結んだため）
        VertexBuffer.unbind();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.enableCull();
    }

    /** 写した位置を自前の頂点配列へ送る（1 フレームに 1 度）。 */
    private static void uploadCaptured() {
        if (vao < 0) {
            vao = GlStateManager._glGenVertexArrays();
            vbo = GlStateManager._glGenBuffers();
        }
        GlStateManager._glBindVertexArray(vao);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
        positions.flip();
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, positions, GL15.GL_STREAM_DRAW);
        positions.limit(positions.capacity());
        GL20.glEnableVertexAttribArray(0);
        GL20.glVertexAttribPointer(0, 3, GL11.GL_FLOAT, false, 12, 0L);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
    }

    /** メッシュの原点が、ランプの地図の範囲から余裕を見ても外れているか。 */
    private static boolean outOfBeam(Matrix4f lamp, Matrix4f world, float maxDistance) {
        float x = world.m30() - lamp.m00();
        float y = world.m31() - lamp.m01();
        float z = world.m32() - lamp.m02();
        float along = x * lamp.m10() + y * lamp.m11() + z * lamp.m12();
        if (along < -CULL_MARGIN || x * x + y * y + z * z > (maxDistance + CULL_MARGIN) * (maxDistance + CULL_MARGIN)) {
            return true;
        }
        float side = x * lamp.m20() + y * lamp.m21() + z * lamp.m22();
        return Math.abs(side) > TX_MAX * Math.max(along, 0.0F) + CULL_MARGIN;
    }
}
