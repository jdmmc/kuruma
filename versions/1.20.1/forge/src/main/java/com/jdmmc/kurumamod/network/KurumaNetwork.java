package com.jdmmc.kurumamod.network;

import com.jdmmc.kurumamod.Kurumamod;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;
import com.jdmmc.kurumamod.platform.FriendlyRaceBuf;

/**
 * この MOD 用のパケットチャンネル。
 *
 * <p>車の位置・向きはバニラの {@code ServerboundMoveVehiclePacket}（運転クライアントが自動で送る）
 * に相乗りするので、ここで送るのは切れ角と車速だけ。周囲のクライアントでタイヤを描画するために使う。</p>
 */
public final class KurumaNetwork {

    /**
     * パケットの中身の形を変えたら上げる。揃っていない同士は接続の時点で弾かれるので、
     * 読み違えたまま遊べてしまうことがない。
     */
    private static final String PROTOCOL_VERSION = "7";

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(Kurumamod.MODID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals);

    private KurumaNetwork() {
    }

    /** パケットの登録。MOD の共通セットアップから 1 度だけ呼ぶ。 */
    public static void register() {
        int id = 0;
        CHANNEL.messageBuilder(CarStatePacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((packet, buf) -> packet.encode(new FriendlyRaceBuf(buf)))
                .decoder(buf -> new CarStatePacket(new FriendlyRaceBuf(buf)))
                .consumerMainThread(CarPacketHandlers::handleCarState)
                .add();
        CHANNEL.messageBuilder(CarTuningPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((packet, buf) -> packet.encode(new FriendlyRaceBuf(buf)))
                .decoder(buf -> new CarTuningPacket(new FriendlyRaceBuf(buf)))
                .consumerMainThread(CarPacketHandlers::handleCarTuning)
                .add();
        CHANNEL.messageBuilder(CarSpecPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((packet, buf) -> packet.encode(new FriendlyRaceBuf(buf)))
                .decoder(buf -> new CarSpecPacket(new FriendlyRaceBuf(buf)))
                .consumerMainThread(CarPacketHandlers::handleCarSpec)
                .add();
        CHANNEL.messageBuilder(RaceEventPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((packet, buf) -> packet.encode(new FriendlyRaceBuf(buf)))
                .decoder(buf -> new RaceEventPacket(new FriendlyRaceBuf(buf)))
                .consumerMainThread(CorePackets::handleRaceEvent)
                .add();
        CHANNEL.messageBuilder(CourseLinesPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((packet, buf) -> packet.encode(new FriendlyRaceBuf(buf)))
                .decoder(buf -> new CourseLinesPacket(new FriendlyRaceBuf(buf)))
                .consumerMainThread(CorePackets::handleCourseLines)
                .add();
        // 衝突だけは行きも帰りもある（運転者 → サーバー → 周りのクライアント）ので方向を決めない
        CHANNEL.messageBuilder(CarImpactPacket.class, id++)
                .encoder((packet, buf) -> packet.encode(new FriendlyRaceBuf(buf)))
                .decoder(buf -> new CarImpactPacket(new FriendlyRaceBuf(buf)))
                .consumerMainThread(CarPacketHandlers::handleCarImpact)
                .add();
        CHANNEL.messageBuilder(RaceStandingsPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((packet, buf) -> packet.encode(new FriendlyRaceBuf(buf)))
                .decoder(buf -> new RaceStandingsPacket(new FriendlyRaceBuf(buf)))
                .consumerMainThread(CorePackets::handleStandings)
                .add();
        // カーパックが足した車種。ログイン時と /reload 時に丸ごと配る
        CHANNEL.messageBuilder(CarTypesPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((packet, buf) -> packet.encode(new FriendlyRaceBuf(buf)))
                .decoder(buf -> new CarTypesPacket(new FriendlyRaceBuf(buf)))
                .consumerMainThread(CarPacketHandlers::handleCarTypes)
                .add();
        // サーバーが決めた走行のルール（車同士が当たるか）。車種と同じ場面で配る
        CHANNEL.messageBuilder(CarRulesPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((packet, buf) -> packet.encode(new FriendlyRaceBuf(buf)))
                .decoder(buf -> new CarRulesPacket(new FriendlyRaceBuf(buf)))
                .consumerMainThread(CarPacketHandlers::handleCarRules)
                .add();
        // ぶつけられた車を弾く。運転者 → サーバー → 相手の運転者（無人ならサーバーが足す）
        CHANNEL.messageBuilder(CarPushPacket.class, id++)
                .encoder((packet, buf) -> packet.encode(new FriendlyRaceBuf(buf)))
                .decoder(buf -> new CarPushPacket(new FriendlyRaceBuf(buf)))
                .consumerMainThread(CarPacketHandlers::handleCarPush)
                .add();
        // カーパックが足した部品。車種と同じ場面で配る
        CHANNEL.messageBuilder(CarPartTypesPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((packet, buf) -> packet.encode(new FriendlyRaceBuf(buf)))
                .decoder(buf -> new CarPartTypesPacket(new FriendlyRaceBuf(buf)))
                .consumerMainThread(CarPacketHandlers::handleCarPartTypes)
                .add();
        // 車 1 台の装着状態。走行中に換装したときだけ飛ぶ（現れるときはスポーンデータが運ぶ）
        CHANNEL.messageBuilder(CarPartsPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((packet, buf) -> packet.encode(new FriendlyRaceBuf(buf)))
                .decoder(buf -> new CarPartsPacket(new FriendlyRaceBuf(buf)))
                .consumerMainThread(CarPacketHandlers::handleCarParts)
                .add();
        // 換装の要求。何を履けるかを決めるのはサーバーなので、結果ではなく要求を送る
        CHANNEL.messageBuilder(CarPartRequestPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((packet, buf) -> packet.encode(new FriendlyRaceBuf(buf)))
                .decoder(buf -> new CarPartRequestPacket(new FriendlyRaceBuf(buf)))
                .consumerMainThread(CarPacketHandlers::handleCarPartRequest)
                .add();
        // 運転者の画面で走っているゴーストを、同じ車の助手席の人へ。運転者 → サーバー → ほかの乗員。
        // 番号は登録の順で決まるので、新しいパケットは必ず末尾に足すこと（途中に挟むと後ろが全部ずれる）
        CHANNEL.messageBuilder(GhostRidePacket.class, id++)
                .encoder(GhostRidePacket::encode)
                .decoder(GhostRidePacket::new)
                .consumerMainThread(GhostRidePacket::handle)
                .add();
        // 車体が壁と擦れている合図（火花）。衝突と同じく運転者 → サーバー → 周りのクライアント
        CHANNEL.messageBuilder(CarScrapePacket.class, id++)
                .encoder((packet, buf) -> packet.encode(new FriendlyRaceBuf(buf)))
                .decoder(buf -> new CarScrapePacket(new FriendlyRaceBuf(buf)))
                .consumerMainThread(CarPacketHandlers::handleCarScrape)
                .add();
        // 塗装の要求。一覧はクライアントだけが知っているので、サーバーは形だけ見て覚えて配る
        CHANNEL.messageBuilder(CarPaintRequestPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((packet, buf) -> packet.encode(new FriendlyRaceBuf(buf)))
                .decoder(buf -> new CarPaintRequestPacket(new FriendlyRaceBuf(buf)))
                .consumerMainThread(CarPacketHandlers::handleCarPaintRequest)
                .add();
        // 動きの位置（リトラの半目など）の要求。塗装と同じく、サーバーは形だけ見て覚えて配る
        CHANNEL.messageBuilder(CarMoveRequestPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((packet, buf) -> packet.encode(new FriendlyRaceBuf(buf)))
                .decoder(buf -> new CarMoveRequestPacket(new FriendlyRaceBuf(buf)))
                .consumerMainThread(CarPacketHandlers::handleCarMoveRequest)
                .add();
        // ナンバーの中身（打った字と付ける位置）の要求。様式の決まりと看板と同じフィルタを通してから配る
        CHANNEL.messageBuilder(CarPlateRequestPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((packet, buf) -> packet.encode(new FriendlyRaceBuf(buf)))
                .decoder(buf -> new CarPlateRequestPacket(new FriendlyRaceBuf(buf)))
                .consumerMainThread(CarPacketHandlers::handleCarPlateRequest)
                .add();
        // レースの様子（受付中か・決まり・参加者と判定）。受け取る人ごとに組んで配る
        CHANNEL.messageBuilder(RaceLobbyPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((packet, buf) -> packet.encode(new FriendlyRaceBuf(buf)))
                .decoder(buf -> new RaceLobbyPacket(new FriendlyRaceBuf(buf)))
                .consumerMainThread(CorePackets::handleRaceLobby)
                .add();
        // レースの画面とキー（K）からの操作。コマンドと同じ処理を呼ぶ
        CHANNEL.messageBuilder(RaceActionPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((packet, buf) -> packet.encode(new FriendlyRaceBuf(buf)))
                .decoder(buf -> new RaceActionPacket(new FriendlyRaceBuf(buf)))
                .consumerMainThread(CorePackets::handleRaceAction)
                .add();
        // タイムアタックの記録（K の画面がコースを選んだとき）
        CHANNEL.messageBuilder(TimeAttackRecordsPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((packet, buf) -> packet.encode(new FriendlyRaceBuf(buf)))
                .decoder(buf -> new TimeAttackRecordsPacket(new FriendlyRaceBuf(buf)))
                .consumerMainThread(CorePackets::handleTimeAttackRecords)
                .add();
        // クラスの一覧（変わったときだけ）
        CHANNEL.messageBuilder(RaceClassesPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((packet, buf) -> packet.encode(new FriendlyRaceBuf(buf)))
                .decoder(buf -> new RaceClassesPacket(new FriendlyRaceBuf(buf)))
                .consumerMainThread(CorePackets::handleRaceClasses)
                .add();
    }
}
