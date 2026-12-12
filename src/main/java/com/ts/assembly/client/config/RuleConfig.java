package com.ts.assembly.client.config;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;

import java.util.Collections;
import java.util.List;

public class RuleConfig {
    public enum TileMode {
        MAIN,
        ORIGINAL_TEXTURE,
        FALLBACK_VANILLA,
        EMPTY
    }

    public String type = "AUTO"; // COMPOSITE, FULL 或 PANE_EDGE
    public List<String> faces = List.of("all");
    public String texture = "";
    public String original_texture = "";
    public String match_sprite = "";
    public List<String> target_blocks = Collections.emptyList();

    public transient TileMode[][] tileModes = new TileMode[6][6];
    public transient boolean isComposite = false;
    public transient boolean isPaneEdge = false;
    public transient boolean hasOriginalTexture = false;
    public transient boolean hasMainTexture = false;

    // 執行期 Sprite 快取，避免每個 Quad 重複查詢 TextureAtlas
    public transient volatile boolean spritesResolved = false;
    public transient TextureAtlasSprite cachedMainSprite = null;
    public transient TextureAtlasSprite cachedOrigSprite = null;

    public void resetSpriteCache() {
        this.spritesResolved = false;
        this.cachedMainSprite = null;
        this.cachedOrigSprite = null;
    }
}