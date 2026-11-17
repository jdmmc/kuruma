package com.jdmmc.kurumamod.client.model;

/**
 * glTF の姿勢を扱う小さな計算。<b>行列は列優先の 16 個</b>（glTF の {@code matrix} と同じ並び）、
 * 四元数は {x, y, z, w}。
 *
 * <p>core は JOML を使えない（Minecraft の版ごとに持っているが、core は Minecraft 抜きでコンパイルする）ので自前で持つ。</p>
 */
public final class GltfMath {

    private GltfMath() {
    }

    public static double[] identity() {
        return new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    }

    /** 位置・回転・拡大から行列を作る（T × R × S。glTF の決まり）。 */
    public static double[] compose(double[] t, double[] q, double[] s) {
        double x = q[0], y = q[1], z = q[2], w = q[3];
        double xx = x * x, yy = y * y, zz = z * z;
        double xy = x * y, xz = x * z, yz = y * z, wx = w * x, wy = w * y, wz = w * z;
        double[] m = new double[16];
        m[0] = (1 - 2 * (yy + zz)) * s[0];
        m[1] = 2 * (xy + wz) * s[0];
        m[2] = 2 * (xz - wy) * s[0];
        m[4] = 2 * (xy - wz) * s[1];
        m[5] = (1 - 2 * (xx + zz)) * s[1];
        m[6] = 2 * (yz + wx) * s[1];
        m[8] = 2 * (xz + wy) * s[2];
        m[9] = 2 * (yz - wx) * s[2];
        m[10] = (1 - 2 * (xx + yy)) * s[2];
        m[12] = t[0];
        m[13] = t[1];
        m[14] = t[2];
        m[15] = 1;
        return m;
    }

    /** a × b。 */
    public static double[] multiply(double[] a, double[] b) {
        double[] m = new double[16];
        for (int column = 0; column < 4; column++) {
            for (int row = 0; row < 4; row++) {
                double sum = 0;
                for (int k = 0; k < 4; k++) {
                    sum += a[k * 4 + row] * b[column * 4 + k];
                }
                m[column * 4 + row] = sum;
            }
        }
        return m;
    }

    /** 点を移す（w = 1）。 */
    public static double[] transformPoint(double[] m, double x, double y, double z) {
        return new double[]{
                m[0] * x + m[4] * y + m[8] * z + m[12],
                m[1] * x + m[5] * y + m[9] * z + m[13],
                m[2] * x + m[6] * y + m[10] * z + m[14]};
    }

    /** 向きを移す（w = 0。位置は効かない）。 */
    public static double[] transformDirection(double[] m, double x, double y, double z) {
        return new double[]{
                m[0] * x + m[4] * y + m[8] * z,
                m[1] * x + m[5] * y + m[9] * z,
                m[2] * x + m[6] * y + m[10] * z};
    }

    /** 左上 3×3 の行列式。負なら裏返し（鏡像）を含む。 */
    public static double determinant3(double[] m) {
        return m[0] * (m[5] * m[10] - m[9] * m[6])
                - m[4] * (m[1] * m[10] - m[9] * m[2])
                + m[8] * (m[1] * m[6] - m[5] * m[2]);
    }

    /**
     * 法線を移すための行列（左上 3×3 の逆の転置。列優先の 9 個）。拡大が均等でなくても法線が面に垂直なまま残る。
     * 潰れた行列（行列式 0）なら左上 3×3 をそのまま返す。
     */
    public static double[] normalMatrix(double[] m) {
        double a = m[0], b = m[4], c = m[8];
        double d = m[1], e = m[5], f = m[9];
        double g = m[2], h = m[6], i = m[10];
        double det = a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g);
        if (Math.abs(det) < 1.0e-12) {
            return new double[]{a, d, g, b, e, h, c, f, i};
        }
        double inv = 1.0 / det;
        // 逆行列の転置を列優先で（＝余因子行列 ÷ 行列式を列優先で並べたもの）
        return new double[]{
                (e * i - f * h) * inv, (c * h - b * i) * inv, (b * f - c * e) * inv,
                (f * g - d * i) * inv, (a * i - c * g) * inv, (c * d - a * f) * inv,
                (d * h - e * g) * inv, (b * g - a * h) * inv, (a * e - b * d) * inv};
    }

    /** 3×3（列優先）で向きを移す。 */
    public static double[] transform3(double[] n, double x, double y, double z) {
        return new double[]{
                n[0] * x + n[3] * y + n[6] * z,
                n[1] * x + n[4] * y + n[7] * z,
                n[2] * x + n[5] * y + n[8] * z};
    }

    /**
     * 逆行列。<b>固い姿勢（回転・移動・拡大）だけを想定</b>し、左上 3×3 の逆と移動の打ち消しで作る。
     * 潰れていれば単位行列。
     */
    public static double[] invertAffine(double[] m) {
        double a = m[0], b = m[4], c = m[8];
        double d = m[1], e = m[5], f = m[9];
        double g = m[2], h = m[6], i = m[10];
        double det = a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g);
        if (Math.abs(det) < 1.0e-12) {
            return identity();
        }
        double inv = 1.0 / det;
        double[] r = new double[16];
        r[0] = (e * i - f * h) * inv;
        r[4] = (c * h - b * i) * inv;
        r[8] = (b * f - c * e) * inv;
        r[1] = (f * g - d * i) * inv;
        r[5] = (a * i - c * g) * inv;
        r[9] = (c * d - a * f) * inv;
        r[2] = (d * h - e * g) * inv;
        r[6] = (b * g - a * h) * inv;
        r[10] = (a * e - b * d) * inv;
        double tx = m[12], ty = m[13], tz = m[14];
        r[12] = -(r[0] * tx + r[4] * ty + r[8] * tz);
        r[13] = -(r[1] * tx + r[5] * ty + r[9] * tz);
        r[14] = -(r[2] * tx + r[6] * ty + r[10] * tz);
        r[15] = 1;
        return r;
    }

    /** 四元数の球面線形補間。短い側を回る。結果は正規化する。 */
    public static double[] slerp(double[] a, double[] b, double t) {
        double dot = a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3];
        double sign = 1.0;
        if (dot < 0.0) {
            dot = -dot;
            sign = -1.0;
        }
        double wa;
        double wb;
        if (dot > 0.9995) {
            // ほぼ同じ向き。割り算が不安定になるので線形で寄せる
            wa = 1.0 - t;
            wb = t * sign;
        } else {
            double theta = Math.acos(dot);
            double sin = Math.sin(theta);
            wa = Math.sin((1.0 - t) * theta) / sin;
            wb = Math.sin(t * theta) / sin * sign;
        }
        return normalize(new double[]{
                a[0] * wa + b[0] * wb, a[1] * wa + b[1] * wb, a[2] * wa + b[2] * wb, a[3] * wa + b[3] * wb});
    }

    /** 四元数を長さ 1 に。長さ 0 なら回転なし。 */
    public static double[] normalize(double[] q) {
        double length = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
        if (length < 1.0e-12) {
            return new double[]{0, 0, 0, 1};
        }
        return new double[]{q[0] / length, q[1] / length, q[2] / length, q[3] / length};
    }
}
