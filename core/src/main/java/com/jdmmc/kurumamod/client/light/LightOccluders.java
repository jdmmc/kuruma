package com.jdmmc.kurumamod.client.light;

/**
 * ヘッドライトの光を遮る<b>車体の箱</b>。このフレームに描く車のぶんを集めて、ランプのテクスチャの
 * 右側（5〜9 画素目）に載せてシェーダーへ渡す。
 *
 * <p>影はもともとブロックの格子だけを見ていた（版の {@code HeadlightShadows}）。車は格子に無いので、
 * 車に当たった光は車体を照らしたうえで<b>そのまま突き抜け、奥の路面や壁まで照らしていた</b>。
 * ここで集めた箱を、路面の影（{@code headlight_volume.fsh} の {@code pathToLamp} の前）と
 * 距離の地図（{@code headlight_shadow.fsh}。霧の光線と煙が読む）の両方が見る。</p>
 *
 * <h2>箱</h2>
 *
 * <p>車体のメッシュを囲む箱（{@code ObjMesh#bounds}）に、描画と同じ行列（姿勢・位置合わせ・拡大）を
 * 掛けたもの。見た目の車体にそのまま合い、ピッチ・ロールにもついてくる。タイヤは入らない
 * （車体の下は光が抜ける）。</p>
 *
 * <p><b>箱で遮るのは代用。</b>ふだんは車のメッシュそのものをランプの視点から距離の地図へ描き
 * （版の {@code HeadlightCasters}）、影は車の輪郭どおりになる。箱が遮るのは、メッシュを GPU に置いていない車
 * （設定で切った・OptiFine）だけ。メッシュが影を落とす車の箱も載せておき、シェーダーは「照らされている点が
 * 車の面か」を見分けるのに使う（車の面は自分の影で縞にならないよう、余裕を大きく取る）。</p>
 *
 * <h2>テクスチャの並び（1 行 = 1 台。ランプの行とは無関係）</h2>
 *
 * <pre>
 * 画素 4: 中心（カメラ基準）xyz、w = 箱を包む球の半径（<b>負なら箱では遮らない</b>。メッシュが影を落とす車）
 * 画素 5〜7: 箱の軸（単位ベクトル）xyz、w = その軸の半分の長さ
 * 画素 8: r = <b>その行のランプ</b>を持つ車の番号（無ければ -1）、g = 箱の数（0 行目だけ読む）、
 *         b = 1 ならブロックの影を落とさない設定、a = 1 ならエンティティの影を落とさない設定（どちらも 0 行目だけ読む）
 * </pre>
 *
 * <p>箱の数を uniform ではなくテクスチャで渡すのは、26.3 の uniform がブロック 1 つにまとめてあり、
 * 並びを変えると 3 つのシェーダーと Java を揃えて直すことになるため。</p>
 *
 * <p><b>車以外のエンティティ</b>（プレイヤー・動物など）も、当たり判定の箱を載せる（{@link #addAligned}）。
 * 影は描かれた頂点そのものが落とすので、箱は車と同じく見分けと代用のため。</p>
 *
 * <p>Minecraft に依存しない。描画のスレッドからだけ呼ぶ。</p>
 */
public final class LightOccluders {

    /** 箱の数の天井（ランプのテクスチャの行数の天井と同じ）。 */
    public static final int MAX = 128;
    /** ランプのテクスチャの横幅 [画素]。ランプの行列 4 ＋ 箱 4 ＋ 持ち主と数 1。 */
    public static final int TEXTURE_WIDTH = 9;
    /** 1 行のうち、ランプの行列の後ろに続く float の数（箱 4 画素 ＋ 持ち主と数 1 画素）。 */
    public static final int TAIL_FLOATS = 20;

    private static final int BOX_FLOATS = 16;
    /** これより薄い箱は作らない [m]（メッシュが空・読めていない）。 */
    private static final double MIN_HALF = 0.01;

    private static final float[] BOXES = new float[MAX * BOX_FLOATS];
    private static final int[] OWNERS = new int[MAX];
    private static int count;
    private static int limit = MAX;
    /** 影を落とさない設定か（{@code ClientConfig#headlightBlockShadows}・{@code headlightEntityShadows} の逆）。{@link #begin} で読む。 */
    private static boolean blockShadowsOff;
    private static boolean entityShadowsOff;

    /**
     * このフレームはブロックの影を落とさないか。版の側は格子の読み直しを飛ばす。シェーダーへは 0 行目の
     * 画素 8 の b で伝わり、格子を辿らない（路面も距離の地図も）。
     */
    public static boolean blockShadowsOff() {
        return blockShadowsOff;
    }

    /**
     * このフレームはエンティティ（車）の影を落とさないか。箱は載せず（{@link #add} が断る）、版の側は
     * メッシュを距離の地図へ描かない。シェーダーへは 0 行目の画素 8 の a で伝わる。
     */
    public static boolean entityShadowsOff() {
        return entityShadowsOff;
    }

    private LightOccluders() {
    }

    /** このフレームの箱を集め直す。{@code rows} はテクスチャの行数（それより多くは載らない）。 */
    public static void begin(int rows) {
        blockShadowsOff = !com.jdmmc.kurumamod.config.ClientConfig.headlightBlockShadows;
        entityShadowsOff = !com.jdmmc.kurumamod.config.ClientConfig.headlightEntityShadows;
        count = 0;
        limit = Math.max(0, Math.min(MAX, rows));
        java.util.Arrays.fill(OWNERS, -1);
    }

    /** 集めた箱の数。 */
    public static int count() {
        return count;
    }

    /**
     * 車 1 台の箱を足す。
     *
     * @param matrix 車体のメッシュに掛ける行列（列優先の 16 個。JOML の {@code Matrix4f#get(float[])}）
     * @param bounds メッシュを囲む箱 {minX, minY, minZ, maxX, maxY, maxZ}（メッシュの座標）
     * @param ox     行列の原点（車の位置）のカメラ基準の座標
     * @param meshed この車はメッシュそのものを距離の地図へ描く（版の {@code HeadlightCasters}）。箱は遮らず、
     *               「この点は車の面か」を見分けるのにだけ使う。シェーダーへは<b>半径を負にして</b>伝える
     * @return 足した箱の番号。足せなければ（満杯・箱が潰れている）-1
     */
    public static int add(float[] matrix, double[] bounds, double ox, double oy, double oz, boolean meshed) {
        if (count >= limit || entityShadowsOff) {
            return -1;
        }
        int base = count * BOX_FLOATS;
        double radius2 = 0.0;
        double cx = matrix[12] + ox;
        double cy = matrix[13] + oy;
        double cz = matrix[14] + oz;
        for (int k = 0; k < 3; k++) {
            double ax = matrix[k * 4];
            double ay = matrix[k * 4 + 1];
            double az = matrix[k * 4 + 2];
            double scale = Math.sqrt(ax * ax + ay * ay + az * az);
            double half = (bounds[3 + k] - bounds[k]) / 2.0 * scale;
            if (scale < 1.0e-6 || half < MIN_HALF) {
                return -1;
            }
            double middle = (bounds[3 + k] + bounds[k]) / 2.0;
            cx += ax * middle;
            cy += ay * middle;
            cz += az * middle;
            int at = base + 4 + k * 4;
            BOXES[at] = (float) (ax / scale);
            BOXES[at + 1] = (float) (ay / scale);
            BOXES[at + 2] = (float) (az / scale);
            BOXES[at + 3] = (float) half;
            radius2 += half * half;
        }
        BOXES[base] = (float) cx;
        BOXES[base + 1] = (float) cy;
        BOXES[base + 2] = (float) cz;
        BOXES[base + 3] = (float) (meshed ? -Math.sqrt(radius2) : Math.sqrt(radius2));
        return count++;
    }

    /**
     * 向きの無い箱（エンティティの当たり判定の箱）を足す。車以外のエンティティ——プレイヤー・動物など。
     * 影そのものは描かれた形が落とすので（版の {@code HeadlightCasters}。{@code meshed}）、箱は「照らされている点が
     * エンティティの面か」を見分けるのに使う。形を描けない版・場面でだけ箱が遮る。
     *
     * @param cx 箱の中心のカメラ基準の座標
     * @param hx 半分の大きさ
     * @return 足した箱の番号。足せなければ -1
     */
    public static int addAligned(double cx, double cy, double cz, double hx, double hy, double hz, boolean meshed) {
        return add(IDENTITY, new double[]{-hx, -hy, -hz, hx, hy, hz}, cx, cy, cz, meshed);
    }

    private static final float[] IDENTITY = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};

    /** ランプ {@code from}（含む）〜 {@code to}（含まない）の持ち主を、箱の番号 {@code box} にする。 */
    public static void own(int from, int to, int box) {
        for (int i = Math.max(0, from); i < to && i < MAX; i++) {
            OWNERS[i] = box;
        }
    }

    /** テクスチャへ書く行数。ランプの数と箱の数の多い方。 */
    public static int rows(int lamps) {
        return Math.max(lamps, count);
    }

    /** {@code row} 行目の、ランプの行列の後ろに続く {@link #TAIL_FLOATS} 個を {@code out} へ書く。 */
    public static void tail(int row, float[] out) {
        if (row < count) {
            System.arraycopy(BOXES, row * BOX_FLOATS, out, 0, BOX_FLOATS);
        } else {
            java.util.Arrays.fill(out, 0, BOX_FLOATS, 0.0F);
        }
        out[BOX_FLOATS] = row < MAX ? OWNERS[row] : -1.0F;
        out[BOX_FLOATS + 1] = count;
        out[BOX_FLOATS + 2] = blockShadowsOff ? 1.0F : 0.0F;
        out[BOX_FLOATS + 3] = entityShadowsOff ? 1.0F : 0.0F;
    }
}
