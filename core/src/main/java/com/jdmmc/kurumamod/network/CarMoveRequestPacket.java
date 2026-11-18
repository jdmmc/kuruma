package com.jdmmc.kurumamod.network;

import com.jdmmc.kurumamod.part.PartFitment;
import org.jetbrains.annotations.Nullable;

/**
 * クライアント → サーバー。動きの位置（リトラの半目など）の<b>要求</b>。
 *
 * <p>塗装（{@link CarPaintRequestPacket}）と同じく、受け付けるのは<b>運転している本人</b>から届いたものだけで、
 * 通ったら {@code setFitment} が {@link CarPartsPacket} で周りへ配る。</p>
 *
 * <p><b>名前は一覧と突き合わせない。</b>動きの一覧は {@code vehicles/<car>.json}（クライアントだけが読む {@code assets/}）に
 * あり、サーバーは知らない。形の合わない名前は捨て、位置は 0〜1 へ丸めて覚える（{@link PartFitment#withMove}）。
 * 作者が決めた範囲へは、描く側が丸める。</p>
 *
 * @param entityId 対象の車のエンティティ ID
 * @param name     動きの名前（{@code animations} の {@code "player"}。名前空間付き）
 * @param value    クリップの中の位置（0〜1）。null で作者の既定値へ戻す
 */
public record CarMoveRequestPacket(int entityId, String name, @Nullable Double value) implements RacePayload {

    public CarMoveRequestPacket(RaceBuf buf) {
        this(buf.readVarInt(), buf.readUtf(PartFitment.MOVE_NAME_MAX_LENGTH), buf.readBoolean() ? buf.readDouble() : null);
    }

    public void encode(RaceBuf buf) {
        buf.writeVarInt(entityId);
        buf.writeUtf(name, PartFitment.MOVE_NAME_MAX_LENGTH);
        buf.writeBoolean(value != null);
        if (value != null) {
            buf.writeDouble(value);
        }
    }

}
