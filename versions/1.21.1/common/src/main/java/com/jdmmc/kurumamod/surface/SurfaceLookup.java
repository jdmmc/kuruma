package com.jdmmc.kurumamod.surface;

import net.minecraft.core.registries.Registries;

import com.jdmmc.kurumamod.Kurumamod;
import com.jdmmc.kurumamod.car.CarRules;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * ブロックから路面の種類を引く。
 *
 * <p><b>タグ 1 段だけで、見つからなければ舗装路。</b>音や `getFriction()` から推測する
 * フォールバックは置いていない。知らないブロックはアスファルト扱いでよいと決めたので、
 * <b>他 MOD の道路ブロックはタグを足さなくてもそのまま走れる</b>。</p>
 *
 * <p>タグの中身はバニラや Forge のタグを取り込む形にしてある（`#minecraft:sand` など）ので、
 * きちんとタグ付けされた他 MOD の砂や砂利は自動で拾える。拾えなくても舗装路に落ちるだけ。</p>
 */
public final class SurfaceLookup {

    private static final Map<RoadSurface, TagKey<Block>> TAGS = new EnumMap<>(RoadSurface.class);

    static {
        for (RoadSurface surface : RoadSurface.values()) {
            if (surface != RoadSurface.PAVED) {
                TAGS.put(surface, TagKey.create(Registries.BLOCK, 
                        ResourceLocation.fromNamespaceAndPath(Kurumamod.MODID, "surface/" + surface.surfaceName())));
            }
        }
    }

    /** 縁石。路面の種類とは別に見る（舗装路のまま、パッドの振動だけに使う）。 */
    private static final TagKey<Block> CURB = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(Kurumamod.MODID, "curb"));

    /**
     * 車には背の高い壁として当てるブロック（既定は Roads のガードレール。カーパックやデータパックが足せる）。
     * 当たりの形は {@code BlockField#addBarrier}。
     */
    private static final TagKey<Block> TALL_BARRIER = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(Kurumamod.MODID, "tall_barrier"));

    private SurfaceLookup() {
    }

    /** そのブロックを、車には背の高い壁として当てるか（タグ {@code kurumamod:tall_barrier}）。 */
    public static boolean isTallBarrier(BlockState state) {
        return state.is(TALL_BARRIER);
    }

    /** {@link #minimapBlocks}・{@link #minimapTags} を作ったときの一覧の版（{@link CarRules#minimapRoadsVersion()}）。 */
    private static int minimapVersion = -1;
    private static Set<Block> minimapBlocks = Set.of();
    private static List<TagKey<Block>> minimapTags = List.of();

    /**
     * そのブロックをミニマップに道路として描くか。一覧はサーバーの設定 {@code minimapRoadBlocks} で、
     * {@link CarRules#minimapRoads()} に配られたもの（ブロックの id と {@code #} 付きのタグ。どの MOD のブロックでもよい）。
     * クライアントの描画スレッドからだけ呼ぶ。
     */
    public static boolean isMinimapRoad(BlockState state) {
        if (minimapVersion != CarRules.minimapRoadsVersion()) {
            resolveMinimapRoads();
        }
        if (minimapBlocks.contains(state.getBlock())) {
            return true;
        }
        for (TagKey<Block> tag : minimapTags) {
            if (state.is(tag)) {
                return true;
            }
        }
        return false;
    }

    /** 一覧の文字列をブロックとタグへ直す。このクライアントに無いブロック（入れていない MOD のもの）は読み飛ばす。 */
    private static void resolveMinimapRoads() {
        minimapVersion = CarRules.minimapRoadsVersion();
        Set<Block> blocks = new HashSet<>();
        List<TagKey<Block>> tags = new ArrayList<>();
        for (String entry : CarRules.minimapRoads()) {
            boolean tag = entry.startsWith("#");
            ResourceLocation id = ResourceLocation.tryParse(tag ? entry.substring(1) : entry);
            if (id == null) {
                continue;
            }
            if (tag) {
                tags.add(TagKey.create(Registries.BLOCK, id));
            } else {
                BuiltInRegistries.BLOCK.getOptional(id).ifPresent(blocks::add);
            }
        }
        minimapBlocks = blocks;
        minimapTags = tags;
    }

    /**
     * そのブロックがどの路面か。
     *
     * <p>{@link RoadSurface} の宣言順に見て、最初に当たったものを返す。細かいものから
     * 並べてあるので、氷が雪より先に当たる。</p>
     */
    public static RoadSurface of(BlockState state) {
        for (Map.Entry<RoadSurface, TagKey<Block>> entry : TAGS.entrySet()) {
            if (state.is(entry.getValue())) {
                return entry.getKey();
            }
        }
        return RoadSurface.PAVED;
    }

    /** そのブロックが縁石か（タグ {@code kurumamod:curb}。既定はカーペット）。 */
    public static boolean isCurb(BlockState state) {
        return state.is(CURB);
    }
}
