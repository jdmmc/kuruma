package com.jdmmc.kurumamod.client.effect;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 車体の面のうち、雨が当たる面（真上が空いている面）を選ぶ（検証用）。
 *
 * <p>車体のメッシュは外板も内装も 1 つで、材質では見分けられない。そこで面ごとに、面の少し外側から
 * 真上へ線を伸ばし、屋根・ガラス・ボンネットなど同じメッシュの面に当たれば「雨は当たらない」とする。
 * 内装・エンジンルーム・フェンダーの内側・下を向いた面がこれで外れる。</p>
 *
 * <p>動く部品（開いたドアなど）は動かす前の姿勢で見る。車種ごとに 1 回だけ計算する。</p>
 */
public final class RainExposure {

    /** 升目の大きさ [m]。面を真上から見た升目に配っておき、線が通る升目の面だけ調べる。 */
    private static final double CELL = 0.1;
    /** 面から外側へ離して線を出す距離 [m]。 */
    private static final float LIFT = 0.04F;
    /** これより下を向いた面には雨は当たらない（法線の Y 成分）。 */
    private static final float MIN_UP = -0.05F;

    private RainExposure() {
    }

    /**
     * @param vertices   頂点の並び（面は 4 頂点。位置が先頭 3 つ、法線がその次の 3 つ）
     * @param stride     頂点 1 つの長さ
     * @param candidates 選ぶ元の面の番号
     * @param blockers   雨を遮る面の番号（複数の組）
     * @return candidates のうち、雨が当たる面
     */
    public static int[] exposedFaces(float[] vertices, int stride, int[] candidates, int[]... blockers) {
        int faceFloats = stride * 4;
        float minX = Float.MAX_VALUE;
        float minZ = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float maxZ = -Float.MAX_VALUE;
        for (int[] set : blockers) {
            for (int face : set) {
                for (int k = 0; k < 4; k++) {
                    int o = face * faceFloats + k * stride;
                    minX = Math.min(minX, vertices[o]);
                    maxX = Math.max(maxX, vertices[o]);
                    minZ = Math.min(minZ, vertices[o + 2]);
                    maxZ = Math.max(maxZ, vertices[o + 2]);
                }
            }
        }
        if (minX > maxX) {
            return candidates.clone();
        }
        int columns = Math.min(512, (int) ((maxX - minX) / CELL) + 1);
        int rows = Math.min(512, (int) ((maxZ - minZ) / CELL) + 1);
        double cellX = Math.max(CELL, (maxX - minX) / columns + 1.0e-6);
        double cellZ = Math.max(CELL, (maxZ - minZ) / rows + 1.0e-6);
        List<List<Integer>> grid = new ArrayList<>(columns * rows);
        for (int i = 0; i < columns * rows; i++) {
            grid.add(null);
        }
        for (int[] set : blockers) {
            for (int face : set) {
                float x0 = Float.MAX_VALUE;
                float z0 = Float.MAX_VALUE;
                float x1 = -Float.MAX_VALUE;
                float z1 = -Float.MAX_VALUE;
                for (int k = 0; k < 4; k++) {
                    int o = face * faceFloats + k * stride;
                    x0 = Math.min(x0, vertices[o]);
                    x1 = Math.max(x1, vertices[o]);
                    z0 = Math.min(z0, vertices[o + 2]);
                    z1 = Math.max(z1, vertices[o + 2]);
                }
                int c0 = clamp((int) ((x0 - minX) / cellX), columns);
                int c1 = clamp((int) ((x1 - minX) / cellX), columns);
                int r0 = clamp((int) ((z0 - minZ) / cellZ), rows);
                int r1 = clamp((int) ((z1 - minZ) / cellZ), rows);
                for (int r = r0; r <= r1; r++) {
                    for (int c = c0; c <= c1; c++) {
                        List<Integer> cell = grid.get(r * columns + c);
                        if (cell == null) {
                            cell = new ArrayList<>();
                            grid.set(r * columns + c, cell);
                        }
                        cell.add(face);
                    }
                }
            }
        }

        int[] out = new int[candidates.length];
        int count = 0;
        for (int face : candidates) {
            int base = face * faceFloats;
            float x = 0.0F;
            float y = 0.0F;
            float z = 0.0F;
            float nx = 0.0F;
            float ny = 0.0F;
            float nz = 0.0F;
            for (int k = 0; k < 4; k++) {
                int o = base + k * stride;
                x += vertices[o] * 0.25F;
                y += vertices[o + 1] * 0.25F;
                z += vertices[o + 2] * 0.25F;
                nx += vertices[o + 3] * 0.25F;
                ny += vertices[o + 4] * 0.25F;
                nz += vertices[o + 5] * 0.25F;
            }
            if (ny < MIN_UP) {
                continue;
            }
            x += nx * LIFT;
            y += ny * LIFT;
            z += nz * LIFT;
            int c = (int) Math.floor((x - minX) / cellX);
            int r = (int) Math.floor((z - minZ) / cellZ);
            boolean blocked = false;
            if (c >= 0 && c < columns && r >= 0 && r < rows) {
                List<Integer> cell = grid.get(r * columns + c);
                if (cell != null) {
                    for (int other : cell) {
                        if (other != face && above(vertices, stride, other * faceFloats, x, y, z)) {
                            blocked = true;
                            break;
                        }
                    }
                }
            }
            if (!blocked) {
                out[count++] = face;
            }
        }
        return Arrays.copyOf(out, count);
    }

    private static int clamp(int value, int size) {
        return Math.max(0, Math.min(size - 1, value));
    }

    /** 点（x, y, z）の真上に、この面があるか。面は三角形 2 つとして見る。 */
    private static boolean above(float[] v, int stride, int base, float x, float y, float z) {
        return aboveTriangle(v, base, base + stride, base + 2 * stride, x, y, z)
                || aboveTriangle(v, base, base + 2 * stride, base + 3 * stride, x, y, z);
    }

    private static boolean aboveTriangle(float[] v, int a, int b, int c, float x, float y, float z) {
        double abx = v[b] - v[a];
        double abz = v[b + 2] - v[a + 2];
        double acx = v[c] - v[a];
        double acz = v[c + 2] - v[a + 2];
        double det = abx * acz - abz * acx;
        // 真上から見て面積が無い面（垂直な面・潰れた三角形）は雨を遮らない
        if (Math.abs(det) < 1.0e-8) {
            return false;
        }
        double px = x - v[a];
        double pz = z - v[a + 2];
        double s = (px * acz - pz * acx) / det;
        double t = (abx * pz - abz * px) / det;
        if (s < 0.0 || t < 0.0 || s + t > 1.0) {
            return false;
        }
        double hit = v[a + 1] + s * (v[b + 1] - v[a + 1]) + t * (v[c + 1] - v[a + 1]);
        return hit > y + 0.01;
    }
}
