package com.jdmmc.kurumamod.client.hud;

import com.jdmmc.kurumamod.car.CarRules;
import com.jdmmc.kurumamod.client.CarClient;
import com.jdmmc.kurumamod.client.race.RaceClient;
import com.jdmmc.kurumamod.client.screen.MinimapEditScreen;
import com.jdmmc.kurumamod.client.ui.GaugeShapes;
import com.jdmmc.kurumamod.client.ui.ScreenStyle;
import com.jdmmc.kurumamod.client.ui.UiFont;
import com.jdmmc.kurumamod.client.ui.UiGraphics;
import com.jdmmc.kurumamod.config.ClientConfig;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * ミニマップ。<b>道路（サーバーの設定 {@code minimapRoadBlocks} に並べたブロックとタグ。既定はタグ
 * {@code kurumamod:minimap_road}＝Roads のアスファルト）だけを白い線で描く。</b>
 * ほかのブロックは出さない。乗っている車を中心に置き、進む向きを上にする（設定で北を上にもできる）。
 *
 * <p>世界は {@link World} の口だけで読む（チャンク 1 つぶんの「道路のある列」を 256 ビットでもらう）。
 * もらった列はチャンクごとに覚えておき、近くのチャンクから少しずつ読み足す。読み込みから外れたチャンクも
 * 範囲の中にある間は覚えたままなので、走ってきた道は残る。</p>
 *
 * <p><b>テクスチャは作らず、四角形（{@link UiGraphics#fillQuad}）を積んで描く</b>（26.3 は GL を直接呼べず、
 * 版ごとにテクスチャの作り方が違うため）。道路の列を行ごとの帯にまとめておき、毎フレームは帯を回して置くだけ。
 * 丸い地図なので、回しても枠からはみ出さない（帯を弦の長さで切る）。</p>
 */
public final class Minimap {

    /** 版が実装する、世界を読む口（{@code McMinimapWorld}）。 */
    public interface World {

        /** ワールドの中にいるか。 */
        boolean present();

        /** 地図の中心に置くもの（乗っている車。乗っていなければプレイヤー）の描画用の位置と向き（バニラのヨー [度]）。 */
        double viewX();

        double viewZ();

        float viewYaw();

        /**
         * そのチャンクで道路のブロックがある列。{@code z * 16 + x} 番目のビット（{@code long[4]}）。
         * チャンクが読み込まれていなければ null。高さは問わない（トンネルも橋も拾う）。
         */
        long[] roadColumns(int chunkX, int chunkZ);
    }

    private static final long[] EMPTY = new long[4];

    /** 1 回の読み足しで調べるチャンクの数（まだ読んでいないもの）と、読み直すチャンクの数。 */
    private static final int NEW_SCANS = 6;
    private static final int REFRESH_SCANS = 1;
    /** 読み足しの間隔 [ナノ秒]。1 ティックと同じ。 */
    private static final long WORK_INTERVAL = 50_000_000L;
    /** 帯を作り直すまでに動ける距離 [ブロック]。このぶん広く作っておく。 */
    private static final int REBUILD_MARGIN = 8;
    /** 1 画素より細い道が途切れないよう、帯を太らせる量 [画面の画素]。 */
    private static final float MIN_LINE_PIXELS = 0.6F;

    private static final int COLOR_BACKGROUND = 0x99000000;
    private static final int COLOR_ROAD = 0xFFFFFFFF;

    private static World world;

    private static final Map<Long, long[]> chunks = new HashMap<>();
    private static String worldId = "";
    /** 覚えている列を読んだときの、道路の一覧の版（{@link CarRules#minimapRoadsVersion()}）。 */
    private static int roadsVersion = -1;
    private static long lastWork;
    private static int refreshCursor;

    /** 行ごとの帯（{x0, x1, z0, z1} の並び。ワールドの座標）。 */
    private static int[] spans = new int[0];
    private static int spanCount;
    private static boolean dirty = true;
    private static int builtX = Integer.MIN_VALUE;
    private static int builtZ;
    private static int builtRange;
    private static int builtStep;

    private Minimap() {
    }

    public static void setWorld(World world) {
        Minimap.world = world;
    }

    /** 画面の上の置き場所 {左, 上, 直径}。位置は「動かせる幅」に対する割合で持つので、画面の大きさが変わっても外へ出ない。 */
    public static float[] bounds(int screenWidth, int screenHeight) {
        float size = (float) Math.min(ClientConfig.minimapSize, Math.min(screenWidth, screenHeight));
        float left = (float) (ClientConfig.minimapX * (screenWidth - size));
        float top = (float) (ClientConfig.minimapY * (screenHeight - size));
        return new float[]{left, top, size};
    }

    /** HUD をすべて描き終えた後に呼ぶ（版の {@code ClientHooks#renderGuiPost}）。 */
    public static void onRenderGui(UiGraphics graphics) {
        RaceClient client = RaceClient.get();
        // 置き場所を動かす画面は自分で描く（車に乗っていなくても出すため）
        if (!ClientConfig.showMinimap || client.raceScreen() instanceof MinimapEditScreen) {
            return;
        }
        if (RaceHud.isShowingResults() || ScreenStyle.isCarScreen()) {
            return;
        }
        // ほかの HUD と同じく、乗っている間だけ（同乗者にも出す）
        if (client.hideGui() || CarClient.get().ridingHud() == null) {
            return;
        }
        render(graphics, client, false);
    }

    /** 置き場所を動かす画面から呼ぶ。道路が無くても、乗っていなくても地図の円を出す。 */
    public static void renderPreview(UiGraphics graphics) {
        render(graphics, RaceClient.get(), true);
    }

    private static void render(UiGraphics graphics, RaceClient client, boolean always) {
        boolean inWorld = world != null && world.present();
        double viewX = inWorld ? world.viewX() : 0.0;
        double viewZ = inWorld ? world.viewZ() : 0.0;
        float yaw = inWorld && ClientConfig.minimapRotate ? world.viewYaw() : 180.0F;

        float[] bounds = bounds(client.guiWidth(), client.guiHeight());
        float radius = bounds[2] * 0.5F;
        float centerX = bounds[0] + radius;
        float centerY = bounds[1] + radius;
        int range = (int) Math.round(ClientConfig.minimapRange);
        // 画面の 1 画素が何ブロックか。細かすぎる列はまとめ、細すぎる道は太らせる
        float blocksPerPixel = (float) (range / (radius * Math.max(1.0, client.guiScale())));

        if (inWorld) {
            String id = client.worldKey() + "|" + client.currentDimension();
            // 道路とするブロックの一覧（サーバーの設定）が変わったら、覚えた列は全部読み直す
            int version = CarRules.minimapRoadsVersion();
            if (!id.equals(worldId) || version != roadsVersion) {
                worldId = id;
                roadsVersion = version;
                chunks.clear();
                dirty = true;
            }
            int blockX = (int) Math.floor(viewX);
            int blockZ = (int) Math.floor(viewZ);
            scan(blockX, blockZ, range);
            int step = Math.max(1, Math.min(8, (int) blocksPerPixel));
            if (dirty || range != builtRange || step != builtStep
                    || Math.abs(blockX - builtX) >= REBUILD_MARGIN || Math.abs(blockZ - builtZ) >= REBUILD_MARGIN) {
                rebuild(blockX, blockZ, range, step);
            }
        } else {
            spanCount = 0;
        }
        // 道路が 1 つも無い所（Roads を入れていないワールドなど）では、空の円を出さない
        if (spanCount == 0 && !always) {
            return;
        }

        GaugeShapes.arc(graphics, centerX, centerY, 0.0F, radius, 0.0F, 360.0F, COLOR_BACKGROUND);

        // ワールド（東が +X、南が +Z）から画面へ。前（f）を上、右（r）を右に置く
        double radians = Math.toRadians(yaw);
        float forwardX = (float) -Math.sin(radians);
        float forwardZ = (float) Math.cos(radians);
        float rightX = -forwardZ;
        float rightZ = forwardX;
        float scale = radius / range;
        float pad = MIN_LINE_PIXELS * blocksPerPixel;
        for (int i = 0; i < spanCount; i++) {
            int at = i * 4;
            float z0 = Math.max(-range, (float) (spans[at + 2] - viewZ) - pad);
            float z1 = Math.min(range, (float) (spans[at + 3] - viewZ) + pad);
            if (z0 >= z1) {
                continue;
            }
            // 円の外へ出ないよう、行の遠いほうの縁での弦の長さで切る
            float far = Math.max(Math.abs(z0), Math.abs(z1));
            float chord = (float) Math.sqrt(Math.max(0.0F, (float) range * range - far * far));
            float x0 = Math.max(-chord, (float) (spans[at] - viewX) - pad);
            float x1 = Math.min(chord, (float) (spans[at + 1] - viewX) + pad);
            if (x0 >= x1) {
                continue;
            }
            graphics.fillQuad(COLOR_ROAD,
                    centerX + scale * (x0 * rightX + z1 * rightZ), centerY - scale * (x0 * forwardX + z1 * forwardZ),
                    centerX + scale * (x1 * rightX + z1 * rightZ), centerY - scale * (x1 * forwardX + z1 * forwardZ),
                    centerX + scale * (x1 * rightX + z0 * rightZ), centerY - scale * (x1 * forwardX + z0 * forwardZ),
                    centerX + scale * (x0 * rightX + z0 * rightZ), centerY - scale * (x0 * forwardX + z0 * forwardZ));
        }

        // 縁と、自分の位置（進む向きの矢じり。北を上にしているときは車の向きへ回す）
        GaugeShapes.arc(graphics, centerX, centerY, radius - 0.75F, radius, 0.0F, 360.0F, ScreenStyle.BORDER);
        float heading = inWorld && !ClientConfig.minimapRotate ? world.viewYaw() - 180.0F : 0.0F;
        arrow(graphics, centerX, centerY, Math.max(3.0F, radius * 0.11F), heading);
        graphics.flush();

        // 北の印。地図が回るので、縁の内側を回る
        UiFont font = client.font();
        float northX = centerX - (radius - 6.0F) * rightZ;
        float northY = centerY + (radius - 6.0F) * forwardZ;
        graphics.drawString(font, "N", Math.round(northX - font.width("N") * 0.5F), Math.round(northY - 4.0F),
                ScreenStyle.SUB, false);
    }

    /** 自分の位置の矢じり（黄色）。{@code degrees} は時計回り、0 で上向き。 */
    private static void arrow(UiGraphics graphics, float centerX, float centerY, float size, float degrees) {
        double radians = Math.toRadians(degrees);
        float cos = (float) Math.cos(radians);
        float sin = (float) Math.sin(radians);
        // 上向きの形: 先端・右の翼・くぼみ・左の翼
        float[] shape = {0.0F, -1.2F, 0.8F, 0.9F, 0.0F, 0.4F, -0.8F, 0.9F};
        float[] out = new float[8];
        for (int i = 0; i < 4; i++) {
            float x = shape[i * 2] * size;
            float y = shape[i * 2 + 1] * size;
            out[i * 2] = centerX + x * cos - y * sin;
            out[i * 2 + 1] = centerY + x * sin + y * cos;
        }
        graphics.fillQuad(ScreenStyle.ACCENT, out[0], out[1], out[2], out[3], out[4], out[5], out[6], out[7]);
    }

    // ------------------------------------------------------------------
    // 世界を読む
    // ------------------------------------------------------------------

    private static long key(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL);
    }

    /**
     * 範囲に入るチャンクを少しずつ読む。<b>まだ読んでいないものを近い順に</b>、そのあと読んだものを 1 つずつ順繰りに
     * 読み直す（道を作っている最中でも、数秒で地図に出る）。
     */
    private static void scan(int blockX, int blockZ, int range) {
        long now = System.nanoTime();
        if (now - lastWork < WORK_INTERVAL) {
            return;
        }
        lastWork = now;
        int centerX = blockX >> 4;
        int centerZ = blockZ >> 4;
        int reach = (range + REBUILD_MARGIN + 15) / 16 + 1;

        int budget = NEW_SCANS;
        // 近い輪から外へ。読み込まれていないチャンク（null）は数えない
        for (int ring = 0; ring <= reach && budget > 0; ring++) {
            for (int dz = -ring; dz <= ring && budget > 0; dz++) {
                boolean edge = Math.abs(dz) == ring;
                for (int dx = -ring; dx <= ring && budget > 0; dx += edge ? 1 : Math.max(1, ring * 2)) {
                    long key = key(centerX + dx, centerZ + dz);
                    if (chunks.containsKey(key)) {
                        continue;
                    }
                    long[] columns = world.roadColumns(centerX + dx, centerZ + dz);
                    if (columns != null) {
                        store(key, columns);
                        budget--;
                    }
                }
            }
        }

        // 読み直し。範囲の四角を順繰りに回る
        int side = reach * 2 + 1;
        for (int n = 0, done = 0; n < side && done < REFRESH_SCANS; n++) {
            refreshCursor = (refreshCursor + 1) % (side * side);
            int chunkX = centerX - reach + refreshCursor % side;
            int chunkZ = centerZ - reach + refreshCursor / side;
            long key = key(chunkX, chunkZ);
            if (!chunks.containsKey(key)) {
                continue;
            }
            long[] columns = world.roadColumns(chunkX, chunkZ);
            if (columns != null) {
                store(key, columns);
                done++;
            }
        }

        // 範囲から大きく外れたチャンクは忘れる
        int keep = reach + 4;
        if (chunks.size() > (keep * 2 + 1) * (keep * 2 + 1)) {
            for (Iterator<Long> each = chunks.keySet().iterator(); each.hasNext(); ) {
                long key = each.next();
                if (Math.abs((int) (key >> 32) - centerX) > keep || Math.abs((int) key - centerZ) > keep) {
                    each.remove();
                }
            }
        }
    }

    private static void store(long key, long[] columns) {
        boolean any = (columns[0] | columns[1] | columns[2] | columns[3]) != 0L;
        long[] next = any ? columns : EMPTY;
        long[] before = chunks.put(key, next);
        if (before == null ? any : !java.util.Arrays.equals(before, next)) {
            dirty = true;
        }
    }

    /**
     * 道路の列を、行ごとの帯（横につながった区間）にまとめる。{@code step} ブロックを 1 マスにまとめるので、
     * 遠くまで出す設定でも帯の数は増えすぎない。マスの原点は {@code step} の倍数に揃える（作り直しても模様が動かない）。
     */
    private static void rebuild(int blockX, int blockZ, int range, int step) {
        dirty = false;
        builtX = blockX;
        builtZ = blockZ;
        builtRange = range;
        builtStep = step;

        int half = range + REBUILD_MARGIN;
        int originX = Math.floorDiv(blockX - half, step) * step;
        int originZ = Math.floorDiv(blockZ - half, step) * step;
        int cells = (blockX + half - originX) / step + 1;
        int rows = (blockZ + half - originZ) / step + 1;
        boolean[] grid = new boolean[cells * rows];

        for (int chunkZ = originZ >> 4; chunkZ <= (blockZ + half) >> 4; chunkZ++) {
            for (int chunkX = originX >> 4; chunkX <= (blockX + half) >> 4; chunkX++) {
                long[] columns = chunks.get(key(chunkX, chunkZ));
                if (columns == null || columns == EMPTY) {
                    continue;
                }
                for (int word = 0; word < 4; word++) {
                    long bits = columns[word];
                    while (bits != 0L) {
                        int bit = Long.numberOfTrailingZeros(bits);
                        bits &= bits - 1;
                        int index = word * 64 + bit;
                        int cellX = Math.floorDiv((chunkX << 4) + (index & 15) - originX, step);
                        int cellZ = Math.floorDiv((chunkZ << 4) + (index >> 4) - originZ, step);
                        if (cellX >= 0 && cellX < cells && cellZ >= 0 && cellZ < rows) {
                            grid[cellZ * cells + cellX] = true;
                        }
                    }
                }
            }
        }

        spanCount = 0;
        for (int row = 0; row < rows; row++) {
            int start = -1;
            for (int cell = 0; cell <= cells; cell++) {
                boolean road = cell < cells && grid[row * cells + cell];
                if (road && start < 0) {
                    start = cell;
                } else if (!road && start >= 0) {
                    if ((spanCount + 1) * 4 > spans.length) {
                        spans = java.util.Arrays.copyOf(spans, Math.max(256, spans.length * 2));
                    }
                    int at = spanCount++ * 4;
                    spans[at] = originX + start * step;
                    spans[at + 1] = originX + cell * step;
                    spans[at + 2] = originZ + row * step;
                    spans[at + 3] = originZ + (row + 1) * step;
                    start = -1;
                }
            }
        }
    }
}
