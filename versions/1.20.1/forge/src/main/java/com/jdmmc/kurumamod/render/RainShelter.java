package com.jdmmc.kurumamod.render;

import com.jdmmc.kurumamod.entity.CarEntity;
import com.jdmmc.kurumamod.physics.CarHull;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;

/**
 * バニラの雨を車の屋根で止める（検証用。{@code mixin/LevelRendererRainMixin}）。
 *
 * <p>バニラの雨は 1 ブロックの柱ごとに「雨を遮るいちばん上のブロック」から上へ描く。車はブロックではないので、
 * 雨は車体を突き抜けて車内に降る。そこで車体に掛かる柱だけ、その高さを屋根まで上げて答える。</p>
 *
 * <p>割り切り: 柱は 1 ブロック単位、高さも 1 ブロック単位なので、雨は屋根の少し上（最大 1 ブロック弱）で止まり、
 * 車体の周り 0.6m ほども降らない。雨の跳ねの粒と音（{@code tickRain}）はそのまま。</p>
 */
public final class RainShelter {

    /** カメラからこの距離までの車を見る [m]。バニラが雨を描くのは半径 10 ブロックまで。 */
    private static final double RANGE = 18.0;
    /** 車体の外へ広げる量 [m]。雨の板は柱の中心から左右 0.5 ブロックあるので、それより少し広く。 */
    private static final double MARGIN = 0.6;

    private static final List<CarHull> HULLS = new ArrayList<>();
    private static final List<Integer> TOPS = new ArrayList<>();

    private RainShelter() {
    }

    /** 雨を描く前に、近くの車の箱を集める。 */
    public static void collect(double cameraX, double cameraY, double cameraZ) {
        HULLS.clear();
        TOPS.clear();
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof CarEntity car
                    && car.distanceToSqr(cameraX, cameraY, cameraZ) < RANGE * RANGE) {
                CarHull hull = car.currentBody();
                if (!hull.tumbled()) {
                    HULLS.add(hull);
                    TOPS.add((int) Math.ceil(hull.bounds()[4]));
                }
            }
        }
    }

    /** 柱（x, z）で雨が止まる高さ。車が掛かっていれば、屋根と地形の高いほう。 */
    public static int floor(int terrain, int x, int z) {
        int height = terrain;
        for (int i = 0; i < HULLS.size(); i++) {
            if (TOPS.get(i) > height && HULLS.get(i).coversColumn(x + 0.5, z + 0.5, MARGIN)) {
                height = TOPS.get(i);
            }
        }
        return height;
    }
}
