package com.jdmmc.kurumamod.client.model;

import java.util.ArrayList;
import java.util.List;

/**
 * {@link GltfScene} を、OBJ から読んだときと同じ形（4 頂点で 1 面の配列 ＋ 名前の区切り）へ直す。
 *
 * <p><b>同じ形にするので、役目の決まり（{@code light_}・{@code part_}・ガラス・ミラー・ハンドル・LOD）は
 * OBJ とまったく同じに効く。</b>区切りの名前はノードの名前（Blender のオブジェクト名）、マテリアルは
 * プリミティブのマテリアルの名前。OBJ の {@code o} と {@code usemtl} と同じ役目になる。</p>
 *
 * <h2>頂点は動かす前の姿勢で置く</h2>
 *
 * <p>ノードの姿勢（親子をたどった行列）を頂点に掛けてしまい、<b>動かす前の姿勢での位置</b>で持つ。
 * 外形の箱・ミラーの面・ライトの位置・札の位置は、OBJ と同じくこの位置で測ればよい。
 * 動くノードには、描くときに「今の姿勢 × 動かす前の姿勢の逆」を掛ける。</p>
 *
 * <h2>座標</h2>
 *
 * <p>glTF は OBJ の標準の書き出しと同じ向き（Blender の (x, y, z) が (x, z, -y)。2026-11-17 に Blender 5.2 で確かめた）
 * なので、OBJ と同じく <b>X と Z を反転</b>して +X 右・+Y 上・-Z 前にする。180 度の回転なので面の表裏は変わらない。
 * ノードの行列に裏返し（負の拡大）が入っていれば、三角形の巡る向きを逆にして表を保つ。</p>
 *
 * <h2>三角形を四角形に戻す</h2>
 *
 * <p>glTF は三角形しか持てず、Blender は四角形を 2 枚の三角形に割って<b>続けて</b>書き出す。描く側は
 * 三角形も縮退した四角形（4 頂点）で流すので、そのままだと四角形の面は頂点が 2 倍になる。そこで、
 * <b>続いた 2 枚が 1 辺を逆向きに共有していれば 1 枚の四角形</b>にする。共有する辺を四角形の対角線 0-2 に
 * 置くので、GPU が割る 2 枚は元の 2 枚とまったく同じ（平らでなくても凹んでいても形は変わらない）。</p>
 */
public final class GltfMeshes {

    private GltfMeshes() {
    }

    /** 組み立てた結果。{@code groups} は OBJ と同じ区切り、{@code groupNodes} はそれぞれの区切りのノードの添字。 */
    record Built(float[] vertices, List<ObjMesh.Group> groups, int[] groupNodes, int quads, int triangles) {
    }

    static Built build(GltfScene scene) {
        Builder builder = new Builder(scene);
        for (int root : scene.roots()) {
            builder.visit(root, GltfMath.identity());
        }
        float[] vertices = new float[builder.out.size()];
        for (int i = 0; i < vertices.length; i++) {
            vertices[i] = builder.out.get(i);
        }
        int[] groupNodes = builder.groupNodes.stream().mapToInt(Integer::intValue).toArray();
        return new Built(vertices, builder.groups, groupNodes, builder.quads, builder.triangles);
    }

    /** 動かす前の姿勢の、各ノードの世界の行列（glTF の座標のまま）。届かないノードは null。 */
    static double[][] restWorldMatrices(GltfScene scene) {
        double[][] world = new double[scene.nodes().size()][];
        for (int root : scene.roots()) {
            fillWorld(scene, root, GltfMath.identity(), world);
        }
        return world;
    }

    private static void fillWorld(GltfScene scene, int index, double[] parent, double[][] world) {
        if (index < 0 || index >= world.length || world[index] != null) {
            return;
        }
        GltfScene.Node node = scene.nodes().get(index);
        world[index] = GltfMath.multiply(parent, node.localMatrix());
        for (int child : node.children()) {
            fillWorld(scene, child, world[index], world);
        }
    }

    private static final class Builder {
        final GltfScene scene;
        final List<Float> out = new ArrayList<>();
        final List<ObjMesh.Group> groups = new ArrayList<>();
        final List<Integer> groupNodes = new ArrayList<>();
        /** 同じノードを 2 回たどらない（親子が輪になった壊れたファイルで止まらないように）。 */
        final boolean[] visited;
        int quads;
        int triangles;

        Builder(GltfScene scene) {
            this.scene = scene;
            this.visited = new boolean[scene.nodes().size()];
        }

        void visit(int index, double[] parent) {
            if (index < 0 || index >= visited.length || visited[index]) {
                return;
            }
            visited[index] = true;
            GltfScene.Node node = scene.nodes().get(index);
            // tools/blender_gauge.py が置く基準の枠は描かない（OBJ と同じ）。子も一緒に捨てる
            if (node.name().startsWith(ObjMesh.GAUGE_PREFIX)) {
                return;
            }
            double[] world = GltfMath.multiply(parent, node.localMatrix());
            if (node.mesh() >= 0 && node.mesh() < scene.meshes().size()) {
                emitMesh(index, node, world);
            }
            for (int child : node.children()) {
                visit(child, world);
            }
        }

        void emitMesh(int nodeIndex, GltfScene.Node node, double[] world) {
            double[] normalMatrix = GltfMath.normalMatrix(world);
            boolean mirrored = GltfMath.determinant3(world) < 0.0;
            for (GltfScene.Primitive primitive : scene.meshes().get(node.mesh()).primitives()) {
                GltfScene.Material material = primitive.material() >= 0 && primitive.material() < scene.materials().size()
                        ? scene.materials().get(primitive.material()) : null;
                String materialName = material == null ? null : material.name();
                float[] color = material == null ? new float[]{1, 1, 1, 1} : material.color();
                // α は半透明のマテリアルだけ。不透明のマテリアルの係数の α は使わない（glTF の決まり）
                float alpha = ObjMesh.faceAlpha(material != null && material.blend() ? color[3] : 1.0F,
                        node.name(), materialName);

                int vertexCount = primitive.positions().length / 3;
                float[][] position = new float[vertexCount][];
                float[][] normal = new float[vertexCount][];
                for (int v = 0; v < vertexCount; v++) {
                    float[] p = primitive.positions();
                    double[] moved = GltfMath.transformPoint(world, p[v * 3], p[v * 3 + 1], p[v * 3 + 2]);
                    // Blender 標準の向きから、エンティティ空間へ。X と Z を反転する（OBJ と同じ）
                    position[v] = new float[]{(float) -moved[0], (float) moved[1], (float) -moved[2]};
                    if (primitive.normals() != null) {
                        float[] n = primitive.normals();
                        double[] turned = GltfMath.transform3(normalMatrix, n[v * 3], n[v * 3 + 1], n[v * 3 + 2]);
                        double length = Math.sqrt(turned[0] * turned[0] + turned[1] * turned[1] + turned[2] * turned[2]);
                        if (length > 1.0e-9) {
                            normal[v] = new float[]{(float) (-turned[0] / length), (float) (turned[1] / length),
                                    (float) (-turned[2] / length)};
                        }
                    }
                }

                int start = out.size();
                int[] indices = primitive.indices();
                int triangleCount = indices.length / 3;
                int t = 0;
                while (t < triangleCount) {
                    int[] first = triangle(indices, t, mirrored);
                    if (!valid(first, vertexCount)) {
                        t++;
                        continue;
                    }
                    if (t + 1 < triangleCount) {
                        int[] second = triangle(indices, t + 1, mirrored);
                        int[] quad = valid(second, vertexCount) ? quad(first, second) : null;
                        if (quad != null) {
                            float[] flat = flatNormal(position, first);
                            for (int corner : quad) {
                                append(position, normal, primitive.uvs(), corner, flat, color, alpha);
                            }
                            quads++;
                            t += 2;
                            continue;
                        }
                    }
                    float[] flat = flatNormal(position, first);
                    append(position, normal, primitive.uvs(), first[0], flat, color, alpha);
                    append(position, normal, primitive.uvs(), first[1], flat, color, alpha);
                    append(position, normal, primitive.uvs(), first[2], flat, color, alpha);
                    // 3 番目の頂点を 2 回。四角形の 1 辺が潰れた形になる（OBJ と同じ）
                    append(position, normal, primitive.uvs(), first[2], flat, color, alpha);
                    triangles++;
                    t++;
                }
                if (out.size() > start) {
                    groups.add(new ObjMesh.Group(node.name(), materialName, start / ObjMesh.FACE_FLOATS,
                            out.size() / ObjMesh.FACE_FLOATS, nodeIndex));
                    groupNodes.add(nodeIndex);
                }
            }
        }

        void append(float[][] position, float[][] normal, float[] uvs, int vertex, float[] flat,
                    float[] color, float alpha) {
            float[] p = position[vertex];
            out.add(p[0]);
            out.add(p[1]);
            out.add(p[2]);
            // 法線が無ければ面の向き。OBJ の「上向き」より見た目が正しい
            float[] n = normal[vertex] != null ? normal[vertex] : flat;
            out.add(n[0]);
            out.add(n[1]);
            out.add(n[2]);
            out.add(uvs == null ? 0.0F : uvs[vertex * 2]);
            out.add(uvs == null ? 0.0F : uvs[vertex * 2 + 1]);
            out.add(color[0]);
            out.add(color[1]);
            out.add(color[2]);
            out.add(alpha);
        }
    }

    private static int[] triangle(int[] indices, int t, boolean mirrored) {
        int a = indices[t * 3];
        int b = indices[t * 3 + 1];
        int c = indices[t * 3 + 2];
        // 裏返しの行列を掛けた頂点は巡る向きが逆になるので、表を保つよう入れ替える
        return mirrored ? new int[]{a, c, b} : new int[]{a, b, c};
    }

    private static boolean valid(int[] triangle, int vertexCount) {
        for (int v : triangle) {
            if (v < 0 || v >= vertexCount) {
                return false;
            }
        }
        return triangle[0] != triangle[1] && triangle[1] != triangle[2] && triangle[2] != triangle[0];
    }

    /**
     * 2 枚の三角形が 1 辺を逆向きに共有していれば、その辺を対角線 0-2 にした四角形の頂点の並び。そうでなければ null。
     *
     * <p>1 枚目を (a, b, c) と回して共有する辺を c→a にすると、2 枚目はその辺を a→c と逆に通り、残りの頂点を d として
     * 四角形 (a, b, c, d) になる。GPU はこれを (a, b, c) と (c, d, a) に割る——元の 2 枚そのもの。</p>
     */
    static int[] quad(int[] first, int[] second) {
        for (int r = 0; r < 3; r++) {
            int a = first[r];
            int b = first[(r + 1) % 3];
            int c = first[(r + 2) % 3];
            // 2 枚目の中で a→c と続く辺を探す
            for (int s = 0; s < 3; s++) {
                if (second[s] == a && second[(s + 1) % 3] == c) {
                    int d = second[(s + 2) % 3];
                    if (d == a || d == b || d == c) {
                        return null;
                    }
                    return new int[]{a, b, c, d};
                }
            }
        }
        return null;
    }

    private static float[] flatNormal(float[][] position, int[] triangle) {
        float[] a = position[triangle[0]];
        float[] b = position[triangle[1]];
        float[] c = position[triangle[2]];
        double ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2];
        double vx = c[0] - a[0], vy = c[1] - a[1], vz = c[2] - a[2];
        double nx = uy * vz - uz * vy;
        double ny = uz * vx - ux * vz;
        double nz = ux * vy - uy * vx;
        double length = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (length < 1.0e-12) {
            return new float[]{0.0F, 1.0F, 0.0F};
        }
        return new float[]{(float) (nx / length), (float) (ny / length), (float) (nz / length)};
    }
}
