package com.jdmmc.kurumamod.client.model;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * glTF 2.0 のファイル 1 つの中身。<b>読んだままの形</b>で持ち、Minecraft にも描画にも触らない
 * （{@link GltfReader} が作り、{@link GltfMeshes} が描く形へ直す）。
 *
 * <p>座標は glTF のまま（+Y が上、Blender の前方 -Y は +Z）。X と Z の反転は {@link GltfMeshes} が掛ける。</p>
 *
 * <p>読むのは固い物を動かすのに要るものだけ（ノードの親子と姿勢、三角形のメッシュ、基本色、
 * 回転・移動・拡大のアニメーション）。スキン・モーフ・PBR の金属と粗さは読まない。</p>
 *
 * @param nodes      すべてのノード（添字は glTF のまま）
 * @param roots      描く場面の根のノードの添字
 * @param meshes     すべてのメッシュ
 * @param materials  すべてのマテリアル
 * @param animations すべてのアニメーション（クリップ）
 */
public record GltfScene(List<Node> nodes, int[] roots, List<Mesh> meshes, List<Material> materials,
                        List<Animation> animations) {

    /**
     * ノード 1 つ。
     *
     * @param name        Blender のオブジェクト名。OBJ の {@code o} の名前と同じ役目（{@code light_head} など）
     * @param parent      親の添字。根なら -1
     * @param children    子の添字
     * @param translation 動かす前の位置 {x, y, z}
     * @param rotation    動かす前の回転（四元数 {x, y, z, w}）
     * @param scale       動かす前の拡大 {x, y, z}
     * @param matrix      行列で書かれていればそれ（列優先の 16 個）。書かれていなければ null（TRS を使う）
     * @param mesh        メッシュの添字。持たなければ -1（Empty など）
     */
    public record Node(String name, int parent, int[] children, double[] translation, double[] rotation,
                       double[] scale, @Nullable double[] matrix, int mesh) {

        /** 動かす前の、親から見た行列。 */
        public double[] localMatrix() {
            return matrix != null ? matrix.clone() : GltfMath.compose(translation, rotation, scale);
        }
    }

    /** メッシュ 1 つ。マテリアルごとにプリミティブへ分かれる（Blender の書き出しがそうする）。 */
    public record Mesh(String name, List<Primitive> primitives) {
    }

    /**
     * 三角形の集まり 1 つ。
     *
     * @param positions 頂点の位置（3 個ずつ）
     * @param normals   法線（3 個ずつ）。無ければ null（面の向きから作る）
     * @param uvs       UV（2 個ずつ。glTF は上が 0 なので Minecraft と同じ向き）。無ければ null
     * @param indices   三角形の頂点の添字（3 個で 1 枚）
     * @param material  マテリアルの添字。無ければ -1
     */
    public record Primitive(float[] positions, @Nullable float[] normals, @Nullable float[] uvs, int[] indices,
                            int material) {
    }

    /**
     * マテリアル 1 つ。
     *
     * @param name  名前。OBJ の {@code usemtl} と同じく、役目の名前（{@code light_tail} など）なら面の役目になる
     * @param color 基本色 {r, g, b, a}（{@code baseColorFactor}）
     * @param blend 半透明か（{@code alphaMode} が {@code BLEND}）。そうでなければ α は使わない
     */
    public record Material(@Nullable String name, float[] color, boolean blend) {
    }

    /** アニメーション（クリップ）1 つ。Blender のアクションの名前がそのまま {@code name} になる。 */
    public record Animation(String name, List<Channel> channels) {

        /** いちばん遅いキーの時刻 [秒]。 */
        public double duration() {
            double end = 0.0;
            for (Channel channel : channels) {
                float[] times = channel.times();
                if (times.length > 0) {
                    end = Math.max(end, times[times.length - 1]);
                }
            }
            return end;
        }
    }

    /** 何を動かすか。 */
    public enum Path {
        TRANSLATION(3), ROTATION(4), SCALE(3);

        /** 1 つのキーの値の数。 */
        public final int components;

        Path(int components) {
            this.components = components;
        }
    }

    /** キーの間の埋め方。 */
    public enum Interpolation {
        LINEAR, STEP, CUBICSPLINE
    }

    /**
     * 1 つのノードの 1 つの量の動き。
     *
     * @param node          動かすノードの添字
     * @param path          何を動かすか
     * @param interpolation キーの間の埋め方
     * @param times         キーの時刻 [秒]
     * @param values        キーの値。{@code CUBICSPLINE} は 1 キーに（入りの接線・値・出の接線）の 3 組
     */
    public record Channel(int node, Path path, Interpolation interpolation, float[] times, float[] values) {
    }
}
