package com.jdmmc.kurumamod.platform;

import com.jdmmc.kurumamod.client.hud.Minimap;
import com.jdmmc.kurumamod.entity.CarEntity;
import com.jdmmc.kurumamod.surface.SurfaceLookup;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * core の {@link Minimap.World} を Minecraft で実装する。地図の中心（乗っている車）の位置と向き、
 * チャンクの中の道路の列（サーバーの設定 {@code minimapRoadBlocks} のブロックとタグ）を渡す。
 */
public final class McMinimapWorld implements Minimap.World {

    /** 地図の中心に置くもの。乗り物に乗っていればそれ、いなければプレイヤー。 */
    private static Entity subject() {
        Entity player = Minecraft.getInstance().player;
        if (player == null) {
            return null;
        }
        Entity vehicle = player.getVehicle();
        return vehicle != null ? vehicle : player;
    }

    private static float partialTick() {
        return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
    }

    @Override
    public boolean present() {
        return Minecraft.getInstance().level != null && Minecraft.getInstance().player != null;
    }

    @Override
    public double viewX() {
        Entity subject = subject();
        return subject == null ? 0.0 : subject.getPosition(partialTick()).x;
    }

    @Override
    public double viewZ() {
        Entity subject = subject();
        return subject == null ? 0.0 : subject.getPosition(partialTick()).z;
    }

    @Override
    public float viewYaw() {
        Entity subject = subject();
        if (subject == null) {
            return 180.0F;
        }
        // 車は描画と同じヨー（量子化されていない値を、折り返しを考えて補間したもの）
        if (subject instanceof CarEntity car) {
            return car.getRenderYaw(partialTick());
        }
        // バニラの getViewYRot は折り返しを考えずに補間するので、0 度をまたぐ瞬間に 1 周回る
        return Mth.rotLerp(partialTick(), subject.yRotO, subject.getYRot());
    }

    /**
     * 道路のある列。<b>高さは問わず、チャンクの上から下まで見る</b>（地表だけを見ると、トンネルの中と
     * 木の葉の下の道が抜ける）。パレットに道路のブロックが無い区画（ほとんどの区画）は中を見ない。
     */
    @Override
    public long[] roadColumns(int chunkX, int chunkZ) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return null;
        }
        LevelChunk chunk = level.getChunkSource().getChunk(chunkX, chunkZ, false);
        if (chunk == null) {
            return null;
        }
        long[] columns = new long[4];
        for (LevelChunkSection section : chunk.getSections()) {
            if (section == null || section.hasOnlyAir() || !section.maybeHas(SurfaceLookup::isMinimapRoad)) {
                continue;
            }
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    int index = z * 16 + x;
                    if ((columns[index >> 6] & (1L << (index & 63))) != 0L) {
                        continue;
                    }
                    for (int y = 0; y < 16; y++) {
                        if (SurfaceLookup.isMinimapRoad(section.getBlockState(x, y, z))) {
                            columns[index >> 6] |= 1L << (index & 63);
                            break;
                        }
                    }
                }
            }
        }
        return columns;
    }
}
