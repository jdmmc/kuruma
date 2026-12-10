package com.jdmmc.kurumamod.network;

import com.jdmmc.kurumamod.car.CarRules;

import java.util.ArrayList;
import java.util.List;

/**
 * サーバーが決めた走行のルールをクライアントへ配る。
 *
 * <p>送るのはログイン時と {@code /reload} 時（{@code OnDatapackSyncEvent}）、それに
 * {@code /kuruma-admin collide} で書き換えたとき。ミニマップに道路として描くブロックの一覧
 * （設定の {@code minimapRoadBlocks}）も一緒に運ぶ。</p>
 *
 * <p><b>設定ファイルを両側で読ませてはいけない。</b>{@code Config} は
 * COMMON なのでクライアントにも同名のファイルがあるが、中身が違えば
 * <b>片方だけ当たる</b>ことになり、運転者がサーバーに引き戻され続ける。</p>
 */
public record CarRulesPacket(boolean carCollision, List<String> minimapRoads) implements RacePayload {

    public CarRulesPacket(RaceBuf buf) {
        this(buf.readBoolean(), readRoads(buf));
    }

    public void encode(RaceBuf buf) {
        buf.writeBoolean(carCollision);
        buf.writeCollection(minimapRoads, (out, entry) -> out.writeUtf(entry, MAX_ENTRY_LENGTH));
    }

    /** ミニマップの道路の 1 項目の長さの上限。 */
    private static final int MAX_ENTRY_LENGTH = 256;

    private static List<String> readRoads(RaceBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > CarRules.MAX_MINIMAP_ROADS) {
            throw buf.invalid("ミニマップの道路の数がおかしい: " + count);
        }
        List<String> roads = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            roads.add(buf.readUtf(MAX_ENTRY_LENGTH));
        }
        return roads;
    }

    /** いまサーバーで効いている値。 */
    public static CarRulesPacket current() {
        return new CarRulesPacket(CarRules.carCollision(), CarRules.minimapRoads());
    }

    /** 受け取った側（クライアント）が、効いている値として置く。 */
    public void apply() {
        CarRules.setCarCollision(carCollision);
        CarRules.setMinimapRoads(minimapRoads);
    }

}
