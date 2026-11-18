package com.jdmmc.kurumamod.client.light;

import com.jdmmc.kurumamod.car.CarCore;
import com.jdmmc.kurumamod.client.Vec3d;
import com.jdmmc.kurumamod.physics.Wheel;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * ヘッドライト 2 灯ぶんの位置と光軸、それに面が受ける照度。Minecraft に依存しない
 * （描くのは版の {@code CarLights}。あちらの {@code Beam} がこれを包んで、描画用に {@code Vec3} で持つ）。
 *
 * <p>光軸は<b>車体の前方を {@link HeadlightBeam#AIM_DOWN} だけ下げたもの</b>。レンズの平均法線から
 * 取ろうとしたことがあるが、箱で作ると法線が打ち消し合って向きが定まらない。</p>
 *
 * <p><b>glTF の車体が {@code beam_head} の Empty を持っていれば、霧の中の光線（と光芒）は 1 灯ずつその矢印の向き</b>
 * （{@link Ray}。{@code ObjMesh#beams}）。リトラのふたの子にしてあれば、開いている途中は光線が振り上がり、半目なら下を向く。
 * <b>路面を照らす向きは変えない</b>（{@link #axis}・{@link #right}・{@link #up}。車体の前方）——路面は点いたライトが
 * いつも正面を照らし、角度で変わって見えるのは霧の中の光線だけ（2026-11-18、ユーザーの指示）。
 * 取り付けの下向きとレベリングは、どちらにも足す。</p>
 *
 * <p>計算はバニラの {@code Vec3} と同じ式（{@link Vec3d} はバニラと同じ動きに写してある）。</p>
 */
public final class HeadlightAim {

    /**
     * 1 灯ぶんの位置と、霧の中の光線の向き。
     *
     * @param lamp  位置
     * @param axis  光線の向き（矢印の向きに、下向きとレベリングを足したあと）
     * @param right 光線の向きに直交する右
     * @param up    光線の向きに直交する上
     * @param tilt  路面を照らす光軸（{@link HeadlightAim#axis}）から、光線の向きが下へ傾いている角度 [rad]。
     *              画素ごとの光（シェーダー）へはこの角度だけを渡す。左右の振れは渡さない
     */
    public record Ray(Vec3d lamp, Vec3d axis, Vec3d right, Vec3d up, double tilt) {
    }

    public final List<Vec3d> lamps;
    /** 1 灯ずつの光線の向き（{@link #lamps} と同じ並び）。 */
    public final List<Ray> rays;
    public final Vec3d mid;
    /** 路面を照らす光軸・右・上（車体の前方を下げたもの。全灯で同じ）。 */
    public final Vec3d axis;
    public final Vec3d right;
    public final Vec3d up;

    private HeadlightAim(List<Vec3d> lamps, List<Ray> rays, Vec3d axis, Vec3d right, Vec3d up) {
        this.lamps = lamps;
        this.rays = rays;
        Vec3d sum = Vec3d.ZERO;
        for (Vec3d lamp : lamps) {
            sum = sum.add(lamp);
        }
        this.mid = lamps.isEmpty() ? Vec3d.ZERO : sum.scale(1.0 / lamps.size());
        this.axis = axis;
        this.right = right;
        this.up = up;
    }

    /**
     * @param suspensionPitch サスの沈み込みで生じた前後の傾き [rad]。正で鼻上げ。
     *                        {@link HeadlightBeam#LEVELING} の割合だけ打ち消す（{@link #suspensionPitch}）
     */
    public static HeadlightAim of(List<Vec3d> lamps, Vec3d forward, Vec3d bodyUp, double suspensionPitch) {
        return of(lamps, null, forward, bodyUp, suspensionPitch);
    }

    /**
     * @param directions 1 灯ずつの光線の向き（{@code beam_head} の矢印。{@code lamps} と同じ並び）。null なら全灯が車体の前方
     */
    public static HeadlightAim of(List<Vec3d> lamps, @Nullable List<Vec3d> directions, Vec3d forward, Vec3d bodyUp,
                                  double suspensionPitch) {
        // 下げる角度 = 取り付けの下向き + 沈み込みの戻し（鼻下げなら上へ戻す）
        // 調整画面（Ctrl+L、HeadlightScreen）で動かせる。既定は AIM_DOWN と LEVELING と同じ値
        double aim = HeadlightBeam.aimDown(suspensionPitch);
        Ray ground = ray(Vec3d.ZERO, forward, forward, bodyUp, aim, null);
        boolean arrows = directions != null && directions.size() == lamps.size();
        List<Ray> rays = new ArrayList<>(lamps.size());
        for (int i = 0; i < lamps.size(); i++) {
            rays.add(arrows ? ray(lamps.get(i), directions.get(i), forward, bodyUp, aim, ground)
                    : new Ray(lamps.get(i), ground.axis(), ground.right(), ground.up(), 0.0));
        }
        return new HeadlightAim(lamps, rays, ground.axis(), ground.right(), ground.up());
    }

    /**
     * その向きを {@code aim} だけ下げた向きと、それに直交する右・上。
     *
     * @param ground 路面を照らす光軸。傾き（{@link Ray#tilt}）をこれから測る。null なら 0
     */
    private static Ray ray(Vec3d lamp, Vec3d direction, Vec3d forward, Vec3d bodyUp, double aim, @Nullable Ray ground) {
        Vec3d along = direction.lengthSqr() < 1.0e-9 ? forward : direction.normalize();
        Vec3d right = along.cross(bodyUp);
        // 真上・真下を向いた矢印は、車体の上とで右が決まらない。車体の右を使う
        right = right.lengthSqr() < 1.0e-9 ? forward.cross(bodyUp).normalize() : right.normalize();
        Vec3d up = right.cross(along).normalize();
        double cos = Math.cos(aim);
        double sin = Math.sin(aim);
        Vec3d axis = along.scale(cos).subtract(up.scale(sin)).normalize();
        Vec3d beamUp = up.scale(cos).add(along.scale(sin)).normalize();
        double tilt = ground == null ? 0.0 : Math.atan2(-dot(axis, ground.up()), dot(axis, ground.axis()));
        return new Ray(lamp, axis, right, beamUp, tilt);
    }

    private static double dot(Vec3d a, Vec3d b) {
        return a.x() * b.x() + a.y() * b.y() + a.z() * b.z();
    }

    /**
     * 点 (x, y, z) の面（法線 n）が受ける照度。2 灯の合計。
     *
     * <p>配光 × 入射角の余弦 ÷ 距離²。<b>カットオフより上は照らさない</b>ので、
     * 壁には光の上端の線が出て、遠くの路面は光軸が当たる手前で自然に途切れる。</p>
     */
    public double illuminance(double x, double y, double z, double nx, double ny, double nz) {
        double total = 0.0;
        // 路面を照らす向きは全灯で同じ（車体の前方）。beam_head の矢印は霧の中の光線だけに効く
        for (Vec3d lamp : lamps) {
            double vx = x - lamp.x();
            double vy = y - lamp.y();
            double vz = z - lamp.z();
            double dist2 = vx * vx + vy * vy + vz * vz;
            if (dist2 < 0.01) {
                continue;
            }
            double along = vx * axis.x() + vy * axis.y() + vz * axis.z();
            if (along <= 0.05) {
                continue;
            }
            double cosIncidence = -(vx * nx + vy * ny + vz * nz) / Math.sqrt(dist2);
            if (cosIncidence <= 0.0) {
                continue;
            }
            double tx = (vx * right.x() + vy * right.y() + vz * right.z()) / along;
            double ty = (vx * up.x() + vy * up.y() + vz * up.z()) / along;
            total += HeadlightBeam.pattern(tx, ty) * cosIncidence / dist2;
        }
        return total;
    }

    /**
     * サスペンションの沈み込みで生じた前後の傾き [rad]。正で鼻上げ。
     *
     * <p>車体の姿勢（ピッチ）をそのまま使ってはいけない。あちらは坂の傾きも含むので、
     * 打ち消すと坂道で光が路面に沿わなくなる。前後のサスの長さの差なら、路面に対する
     * 車体の傾きだけが取れる——実車のオートレベライザーが車高センサーで測っているのと同じ量。</p>
     */
    public static double suspensionPitch(CarCore car, float partialTick) {
        double front = 0.0;
        double rear = 0.0;
        for (Wheel wheel : Wheel.VALUES) {
            double length = car.getRenderSuspensionLength(wheel, partialTick);
            if (wheel.isFront()) {
                front += length * 0.5;
            } else {
                rear += length * 0.5;
            }
        }
        return Math.atan2(front - rear, car.spec().wheelBase());
    }
}
