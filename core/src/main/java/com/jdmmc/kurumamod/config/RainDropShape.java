package com.jdmmc.kurumamod.config;

/**
 * 車に付く雨粒の形（H メニュー）。
 *
 * <p><b>{@code client} パッケージには置けない。</b>{@code ClientConfig} が参照するため（{@code SmokeStyle} と同じ事情）。
 * 設定ファイルには名前で書かれるので、並べ替えても保存済みの設定は壊れない。</p>
 */
public enum RainDropShape {

    /** 角の丸い四角。ブロックの世界に合わせた形。既定。 */
    SQUARE("square"),
    /** 丸い水玉。 */
    ROUND("round");

    private final String id;

    RainDropShape(String id) {
        this.id = id;
    }

    public String translationKey() {
        return "config.kurumamod.rain_drop_shape." + id;
    }
}
