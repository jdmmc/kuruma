package com.jdmmc.kurumamod.client.model;

import org.jetbrains.annotations.Nullable;

/**
 * 見た目の調整画面（Ctrl+G、{@code SeatScreen}）が車に重ねる<b>ギズモ</b>（動かしている物の位置と 3 本の軸）の、
 * 車の上の点と画面の上の点の受け渡し。
 *
 * <p>画面（GUI）を描く頃には世界の行列が残っていないので、札（{@code PartAnchors}）と同じく
 * <b>世界を描き始めたところで版が画面へ写しておく</b>。画面は毎フレーム「次に写してほしい点」を {@link #aim} で頼み、
 * 版の {@code PartAnchors} が {@link #measure} で写し、次に画面を描くときに {@link #take} で受け取る。
 * 世界 → 画面の順に描くので、同じフレームの中で揃う（頼んだ点が変わった最初の 1 フレームだけ前の点）。</p>
 */
public final class SeatGizmo {

    private static PartAnchorLayout.Frame frame;
    /** 中心（{@link #frame} の座標）。null なら頼んでいない */
    @Nullable
    private static double[] origin;
    /** 軸ごとの長さ（{@link #frame} の単位）。X・Y・Z の順 */
    private static double[] lengths;
    /** 写した結果 {中心, X の先, Y の先, Z の先}。それぞれ {x, y}（GUI 座標）。写せなかった点は null */
    @Nullable
    private static float[][] points;

    private SeatGizmo() {
    }

    /**
     * 次のフレームで写す点を頼む。
     *
     * @param frame   座標系
     * @param origin  中心 {x, y, z}
     * @param lengths 軸の長さ {x, y, z}（その座標系の単位。先は中心から +X・+Y・+Z へこの長さ）
     */
    public static void aim(PartAnchorLayout.Frame frame, double[] origin, double[] lengths) {
        SeatGizmo.frame = frame;
        SeatGizmo.origin = origin;
        SeatGizmo.lengths = lengths;
    }

    /** 頼むのをやめる（ギズモの無い項目・画面を閉じたとき）。 */
    public static void clear() {
        origin = null;
        points = null;
    }

    /** 版が写すものがあるか。 */
    public static boolean wanted() {
        return origin != null;
    }

    /** 版が、世界を描き始めたところで呼ぶ。 */
    public static void measure(PartAnchorLayout.Projector projector) {
        double[] o = origin;
        if (o == null) {
            points = null;
            return;
        }
        points = new float[][]{
                projector.project(frame, o[0], o[1], o[2]),
                projector.project(frame, o[0] + lengths[0], o[1], o[2]),
                projector.project(frame, o[0], o[1] + lengths[1], o[2]),
                projector.project(frame, o[0], o[1], o[2] + lengths[2])};
    }

    /** 写した結果を受け取る（受け取ったら消える。次のフレームで写されなければ出さないため）。まだ無ければ null。 */
    @Nullable
    public static float[][] take() {
        float[][] taken = points;
        points = null;
        return taken;
    }
}
