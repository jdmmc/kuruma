package com.jdmmc.kurumamod.client.model;

import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * glTF のノードの木とクリップ。<b>「どのクリップを何秒の位置で止めるか」から、ノードごとの動き</b>を出す。
 * Minecraft に依存しない。
 *
 * <h2>動きは「今の姿勢 × 動かす前の姿勢の逆」</h2>
 *
 * <p>頂点は動かす前の姿勢での位置で持っている（{@link GltfMeshes}）。そこで描くときに、ノードごとに
 * {@code D = 今の世界の行列 × 動かす前の世界の行列の逆} を掛ければ今の姿勢になる。動かないノードの D は単位行列。
 * D は glTF の座標で出してから、頂点と同じく X と Z を反転した座標へ直す（{@code F·D·F}、F = diag(-1, 1, -1)）。</p>
 *
 * <h2>動くノード</h2>
 *
 * <p>どれかのクリップが動かすノードと、その子孫。子孫は自分が動かなくても親と一緒に動く
 * （ふたの子のレンズ）。それ以外のノードは D を持たない（null）。</p>
 */
public final class GltfRig {

    private final GltfScene scene;
    /** 動かす前の世界の行列の逆（glTF の座標）。届かないノードは null。 */
    private final double[][] restInverse;
    /** 動かす前の世界の行列（glTF の座標）。 */
    private final double[][] restWorld;
    /** 動くノードか（クリップが動かすノードとその子孫）。 */
    private final boolean[] animated;
    private final Map<String, Integer> clipsByName = new HashMap<>();

    GltfRig(GltfScene scene) {
        this.scene = scene;
        int count = scene.nodes().size();
        this.restWorld = GltfMeshes.restWorldMatrices(scene);
        this.restInverse = new double[count][];
        for (int i = 0; i < count; i++) {
            if (restWorld[i] != null) {
                restInverse[i] = GltfMath.invertAffine(restWorld[i]);
            }
        }
        boolean[] targeted = new boolean[count];
        for (GltfScene.Animation animation : scene.animations()) {
            for (GltfScene.Channel channel : animation.channels()) {
                targeted[channel.node()] = true;
            }
        }
        this.animated = new boolean[count];
        for (int i = 0; i < count; i++) {
            // 自分か先祖のどれかが動かされていれば動く
            for (int n = i, guard = 0; n >= 0 && guard <= count; n = scene.nodes().get(n).parent(), guard++) {
                if (targeted[n]) {
                    animated[i] = true;
                    break;
                }
            }
        }
        List<GltfScene.Animation> animations = scene.animations();
        for (int i = 0; i < animations.size(); i++) {
            clipsByName.putIfAbsent(animations.get(i).name(), i);
        }
    }

    public GltfScene scene() {
        return scene;
    }

    /** 動くノードが 1 つでもあるか。 */
    public boolean hasAnimatedNodes() {
        for (boolean value : animated) {
            if (value) {
                return true;
            }
        }
        return false;
    }

    public boolean isAnimated(int node) {
        return node >= 0 && node < animated.length && animated[node];
    }

    /** そのクリップがあるか。 */
    public boolean hasClip(String name) {
        return clipsByName.containsKey(name);
    }

    /** そのクリップの長さ [秒]。無ければ 0。 */
    public double clipDuration(String name) {
        Integer index = clipsByName.get(name);
        return index == null ? 0.0 : scene.animations().get(index).duration();
    }

    /**
     * そのクリップが動かすノード（動かされるノードとその子孫）か。クリップが無ければ偽。
     * 換装画面の札を、そのクリップで動く部分に立てるのに使う。
     */
    public boolean movedBy(String clip, int node) {
        Integer index = clipsByName.get(clip);
        if (index == null || node < 0 || node >= animated.length) {
            return false;
        }
        int count = scene.nodes().size();
        for (int n = node, guard = 0; n >= 0 && guard <= count; n = scene.nodes().get(n).parent(), guard++) {
            for (GltfScene.Channel channel : scene.animations().get(index).channels()) {
                if (channel.node() == n) {
                    return true;
                }
            }
        }
        return false;
    }

    /** クリップの名前（ファイルの順）。 */
    public List<String> clipNames() {
        return scene.animations().stream().map(GltfScene.Animation::name).toList();
    }

    /**
     * そのノードの、動かす前の姿勢での位置と、ローカルの +Y（Empty の矢印の向き）。中の座標（X と Z を反転したもの）で
     * {x, y, z, dx, dy, dz}。届かないノードなら null。
     */
    @Nullable
    public double[] restPointAndArrow(int node) {
        if (node < 0 || node >= restWorld.length || restWorld[node] == null) {
            return null;
        }
        double[] m = restWorld[node];
        double[] arrow = GltfMath.transformDirection(m, 0, 1, 0);
        double length = Math.sqrt(arrow[0] * arrow[0] + arrow[1] * arrow[1] + arrow[2] * arrow[2]);
        if (length < 1.0e-9) {
            arrow = new double[]{0, 0, 1};
            length = 1.0;
        }
        return new double[]{-m[12], m[13], -m[14], -arrow[0] / length, arrow[1] / length, -arrow[2] / length};
    }

    /**
     * そのクリップを、その時刻で止めたときのノードごとの動き D（中の座標・列優先の 16 個）。
     *
     * <p><b>後に渡したクリップほど優先</b>（同じノードの同じ量を 2 つのクリップが動かすと、後のほうの値になる）。
     * 動くノード以外は null。どのクリップも見つからなければ null を返す（＝動かす前の姿勢）。</p>
     *
     * @param clips 名前と時刻 [秒] の組
     */
    @Nullable
    public double[][] pose(List<ClipTime> clips) {
        int count = scene.nodes().size();
        // ノードごとの今の位置・回転・拡大。null なら動かす前のまま
        double[][] translation = new double[count][];
        double[][] rotation = new double[count][];
        double[][] scale = new double[count][];
        boolean any = false;
        for (ClipTime clip : clips) {
            Integer index = clipsByName.get(clip.name());
            if (index == null) {
                continue;
            }
            any = true;
            for (GltfScene.Channel channel : scene.animations().get(index).channels()) {
                double[] value = sample(channel, clip.seconds());
                switch (channel.path()) {
                    case TRANSLATION -> translation[channel.node()] = value;
                    case ROTATION -> rotation[channel.node()] = GltfMath.normalize(value);
                    case SCALE -> scale[channel.node()] = value;
                }
            }
        }
        if (!any) {
            return null;
        }
        double[][] world = new double[count][];
        double[][] deltas = new double[count][];
        for (int root : scene.roots()) {
            walk(root, GltfMath.identity(), translation, rotation, scale, world, deltas);
        }
        return deltas;
    }

    private void walk(int index, double[] parent, double[][] translation, double[][] rotation, double[][] scale,
                      double[][] world, double[][] deltas) {
        if (index < 0 || index >= world.length || world[index] != null) {
            return;
        }
        GltfScene.Node node = scene.nodes().get(index);
        double[] local;
        if (translation[index] == null && rotation[index] == null && scale[index] == null) {
            local = node.localMatrix();
        } else {
            // 行列で書かれたノードは動かせない（glTF の決まり）ので、ここに来るのは TRS のノードだけ
            local = GltfMath.compose(
                    translation[index] != null ? translation[index] : node.translation(),
                    rotation[index] != null ? rotation[index] : node.rotation(),
                    scale[index] != null ? scale[index] : node.scale());
        }
        world[index] = GltfMath.multiply(parent, local);
        if (animated[index] && restInverse[index] != null) {
            deltas[index] = toInternal(GltfMath.multiply(world[index], restInverse[index]));
        }
        for (int child : node.children()) {
            walk(child, world[index], translation, rotation, scale, world, deltas);
        }
    }

    /** glTF の座標の行列を、X と Z を反転した中の座標の行列へ（F·M·F。F = diag(-1, 1, -1, 1)）。 */
    static double[] toInternal(double[] m) {
        double[] sign = {-1, 1, -1, 1};
        double[] out = new double[16];
        for (int column = 0; column < 4; column++) {
            for (int row = 0; row < 4; row++) {
                out[column * 4 + row] = m[column * 4 + row] * sign[row] * sign[column];
            }
        }
        return out;
    }

    /** 1 つの動きを、その時刻で読む。範囲の外は端の値。 */
    static double[] sample(GltfScene.Channel channel, double seconds) {
        float[] times = channel.times();
        float[] values = channel.values();
        int n = channel.path().components;
        boolean cubic = channel.interpolation() == GltfScene.Interpolation.CUBICSPLINE;
        int last = times.length - 1;
        if (seconds <= times[0] || last == 0) {
            return key(values, 0, n, cubic);
        }
        if (seconds >= times[last]) {
            return key(values, last, n, cubic);
        }
        // 時刻を挟む 2 つのキーを二分探索で探す
        int low = 0;
        int high = last;
        while (high - low > 1) {
            int middle = (low + high) >>> 1;
            if (times[middle] <= seconds) {
                low = middle;
            } else {
                high = middle;
            }
        }
        double span = times[high] - times[low];
        double t = span <= 0.0 ? 0.0 : (seconds - times[low]) / span;
        switch (channel.interpolation()) {
            case STEP:
                return key(values, low, n, false);
            case CUBICSPLINE: {
                // エルミート補間。接線は秒あたりの値なので、キーの間の長さを掛ける
                double t2 = t * t;
                double t3 = t2 * t;
                double h00 = 2 * t3 - 3 * t2 + 1;
                double h10 = t3 - 2 * t2 + t;
                double h01 = -2 * t3 + 3 * t2;
                double h11 = t3 - t2;
                double[] out = new double[n];
                for (int c = 0; c < n; c++) {
                    double p0 = values[(low * 3 + 1) * n + c];
                    double m0 = values[(low * 3 + 2) * n + c] * span;
                    double p1 = values[(high * 3 + 1) * n + c];
                    double m1 = values[(high * 3) * n + c] * span;
                    out[c] = h00 * p0 + h10 * m0 + h01 * p1 + h11 * m1;
                }
                return out;
            }
            default: {
                double[] a = key(values, low, n, false);
                double[] b = key(values, high, n, false);
                if (channel.path() == GltfScene.Path.ROTATION) {
                    return GltfMath.slerp(a, b, t);
                }
                double[] out = new double[n];
                for (int c = 0; c < n; c++) {
                    out[c] = a[c] + (b[c] - a[c]) * t;
                }
                return out;
            }
        }
    }

    /** {@code index} 番目のキーの値。{@code CUBICSPLINE} は（入りの接線・値・出の接線）の真ん中。 */
    private static double[] key(float[] values, int index, int n, boolean cubic) {
        int base = (cubic ? index * 3 + 1 : index) * n;
        double[] out = new double[n];
        for (int c = 0; c < n; c++) {
            out[c] = values[base + c];
        }
        return out;
    }

    /** クリップの名前と、止める時刻 [秒]。 */
    public record ClipTime(String name, double seconds) {
    }
}
