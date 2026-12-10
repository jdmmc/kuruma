package com.jdmmc.kurumamod.car;

import java.util.ArrayList;
import java.util.List;

/**
 * サーバーが決める走行のルール。両側が同じものを持つ。
 *
 * <p><b>設定そのものではなく「いま効いている値」を持つ。</b>版の {@code Config} は COMMON なので
 * クライアントにも同名のファイルがあるが、マルチプレイで決めるのは<b>接続先のサーバー</b>で
 * あって手元のファイルではない。そこでサーバーが {@code CarRulesPacket} で配り、
 * クライアントは配られたものだけを見る（車種の扱いと同じ）。</p>
 *
 * <p>クライアントとサーバーの両方が読むので、<b>{@code net.minecraft.client.*} に触れないこと。</b>
 * シングルプレイでは同じ JVM なのでこの静的フィールドは共用になるが、統合サーバーが
 * 権威なのでそれで正しい。</p>
 */
public final class CarRules {

    /**
     * 車同士が当たるか。
     *
     * <p><b>両側で一致していないと運転者が引き戻される。</b>クライアントが「当たらない」と
     * 思って重なる位置まで走ると、サーバーの {@code handleMoveVehicle} が
     * 「移動前は重なっていなかったのに移動後は重なっている」と判定して位置を巻き戻し、
     * {@code ClientboundMoveVehiclePacket} で運転者を引き戻す。</p>
     */
    private static boolean carCollision = true;

    /** ミニマップの道路の既定。この MOD のタグ（中身は Roads のアスファルト。データパックが足せる）。 */
    public static final List<String> DEFAULT_MINIMAP_ROADS = List.of("#kurumamod:minimap_road");

    /** 配る一覧の上限。パケットが際限なく大きくならないようにするだけの値。 */
    public static final int MAX_MINIMAP_ROADS = 256;

    /**
     * ミニマップに道路として描くブロック。ブロックの id（{@code roads:asphalt}）か、頭に {@code #} を付けた
     * タグ（{@code #kurumamod:minimap_road}）の並び。<b>どの MOD のブロックでも書ける。</b>
     *
     * <p>地図を描くのはクライアントだが、何を道路とするかはサーバーが決めて配る（同じサーバーの全員が同じ地図を見る）。
     * そのクライアントに無いブロックとタグは、版の {@code SurfaceLookup} が黙って読み飛ばす。</p>
     */
    private static List<String> minimapRoads = DEFAULT_MINIMAP_ROADS;

    /** {@link #minimapRoads} が変わるたびに増える。読む側（{@code SurfaceLookup}・{@code Minimap}）が作り直しの合図にする。 */
    private static int minimapRoadsVersion;

    private CarRules() {
    }

    public static List<String> minimapRoads() {
        return minimapRoads;
    }

    public static int minimapRoadsVersion() {
        return minimapRoadsVersion;
    }

    /** サーバー側は設定から、クライアント側は受け取ったパケットから呼ぶ。書き方のおかしい項目は捨てる。 */
    public static void setMinimapRoads(List<? extends String> entries) {
        List<String> kept = new ArrayList<>();
        if (entries != null) {
            for (String entry : entries) {
                if (kept.size() < MAX_MINIMAP_ROADS && isMinimapRoadEntry(entry) && !kept.contains(entry)) {
                    kept.add(entry);
                }
            }
        }
        if (!kept.equals(minimapRoads)) {
            minimapRoads = List.copyOf(kept);
            minimapRoadsVersion++;
        }
    }

    /**
     * 設定の 1 項目として読める形か（id か {@code #} 付きのタグ）。<b>そのブロックが実際にあるかは見ない</b>
     * ——サーバーに入っていない MOD のブロックを書いても設定が既定へ戻されないようにするため。
     */
    public static boolean isMinimapRoadEntry(Object entry) {
        if (!(entry instanceof String text) || text.isEmpty()) {
            return false;
        }
        return CarId.parse(text.startsWith("#") ? text.substring(1) : text) != null;
    }

    public static boolean carCollision() {
        return carCollision;
    }

    /** サーバー側は設定とコマンドから、クライアント側は受け取ったパケットから呼ぶ。 */
    public static void setCarCollision(boolean value) {
        carCollision = value;
    }
}
