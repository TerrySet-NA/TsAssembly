package com.ts.assembly.client.model;

import com.ts.assembly.TsAssemblyMod;
import com.ts.assembly.client.config.TsAssemblyClientConfig;
import com.ts.assembly.client.registry.RuleTileRegistry;
import com.ts.assembly.client.util.EarlyTagResolver;
import com.ts.assembly.client.util.FallbackModelHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.data.ModelData;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

@SuppressWarnings({ "null", "removal" })
@EventBusSubscriber(modid = TsAssemblyMod.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public class ModelBakeHandler {

    @SuppressWarnings("unused")
    @SubscribeEvent
    public static void onModelBake(ModelEvent.ModifyBakingResult event) {
        FallbackModelHelper.resetDebugFlag();

        try {
            EarlyTagResolver.init();
        } catch (Exception e) {
            TsAssemblyMod.LOGGER.error("[TsAssembly] Failed to early resolve tags:", e);
        }

        ResourceManager rm = null;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            rm = mc.getResourceManager();
            if (rm != null) {
                TsAssemblyClientConfig.bakeCache(rm);
            }
        }

        // 1. 早期預掃描 rule_tiles/*.json，取得真正有連紋規則的方塊集合
        Set<Block> ruleTargetBlocks = (rm != null)
                ? RuleTileRegistry.preScanRuleTargetBlocks(rm)
                : Collections.emptySet();

        // 2. 從方塊註冊表（僅數千種 Block）篩出：
        //    - wrapIds: 需要 RuleTileBakedModel（有 CTM 規則 或 需朝內面剔除）
        //    - fallbackIds: 有命中 3D 資源包回退規則
        Set<ResourceLocation> wrapIds = new HashSet<>();
        Set<ResourceLocation> fallbackIds = new HashSet<>();

        for (Block block : BuiltInRegistries.BLOCK) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
            if (id == null) continue;

            BlockState defaultState = block.defaultBlockState();
            boolean needWrap = ruleTargetBlocks.contains(block)
                    || TsAssemblyClientConfig.isCullInwardFaceBlock(defaultState);
            boolean needFallback = TsAssemblyClientConfig.getMatchedRule(defaultState) != null;

            if (needWrap) {
                wrapIds.add(id);
            }
            if (needFallback) {
                fallbackIds.add(id);
            }
        }

        if (wrapIds.isEmpty() && fallbackIds.isEmpty()) {
            return;
        }

        Map<ModelResourceLocation, BakedModel> models = event.getModels();

        // 3. 只有在真的有 3D 資源包回退需求時，才去重收集 spriteMap
        Map<ResourceLocation, TextureAtlasSprite> spriteMap = fallbackIds.isEmpty()
                ? Collections.emptyMap()
                : collectSpritesDeduplicated(models);

        // 4. 原地替換 + IdentityHashMap 去重，完整保留 FerriteCore 的模型實例共享
        IdentityHashMap<BakedModel, BakedModel> wrappedCache = new IdentityHashMap<>();
        int wrappedEntries = 0;
        int fallbackOnlyEntries = 0;

        for (Map.Entry<ModelResourceLocation, BakedModel> entry : models.entrySet()) {
            ModelResourceLocation key = entry.getKey();
            String variant = key.variant();

            if ("inventory".equals(variant) || "standalone".equals(variant)) {
                continue;
            }
            if (key.id().getPath().startsWith("item/")) {
                continue;
            }

            ResourceLocation blockId = key.id();
            boolean needWrap = wrapIds.contains(blockId);
            boolean needFallback = fallbackIds.contains(blockId);

            if (!needWrap && !needFallback) {
                continue;
            }

            BakedModel originalModel = entry.getValue();
            if (originalModel == null || originalModel instanceof RuleTileBakedModel) {
                continue;
            }

            BakedModel modelToUse = originalModel;
            if (needFallback) {
                BakedModel fallbackModel = FallbackModelHelper.getFallbackBakedModel(key, spriteMap);
                if (fallbackModel != null) {
                    modelToUse = fallbackModel;
                }
            }

            if (needWrap) {
                BakedModel wrapped = wrappedCache.computeIfAbsent(modelToUse, RuleTileBakedModel::new);
                entry.setValue(wrapped);
                wrappedEntries++;
            } else if (modelToUse != originalModel) {
                // 純 3D 回退但不需要 CTM / 朝內面剔除：直接替換底層模型，不套殼
                entry.setValue(modelToUse);
                fallbackOnlyEntries++;
            }
        }

        TsAssemblyMod.LOGGER.info(
                "[TsAssembly] Model bake complete: wrapped {} blockstates ({} unique wrappers), {} fallback-only, out of {} total models.",
                wrappedEntries, wrappedCache.size(), fallbackOnlyEntries, models.size()
        );
    }

    private static Map<ResourceLocation, TextureAtlasSprite> collectSpritesDeduplicated(
            Map<ModelResourceLocation, BakedModel> models
    ) {
        Map<ResourceLocation, TextureAtlasSprite> spriteMap = new HashMap<>();
        Set<BakedModel> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        RandomSource rand = RandomSource.create(42L);

        for (BakedModel bm : models.values()) {
            if (bm == null || !visited.add(bm)) {
                continue;
            }
            try {
                TextureAtlasSprite particle = bm.getParticleIcon(ModelData.EMPTY);
                if (particle != null) {
                    spriteMap.putIfAbsent(particle.contents().name(), particle);
                }
                for (Direction d : Direction.values()) {
                    for (BakedQuad q : bm.getQuads(null, d, rand, ModelData.EMPTY, null)) {
                        if (q.getSprite() != null) {
                            spriteMap.putIfAbsent(q.getSprite().contents().name(), q.getSprite());
                        }
                    }
                }
                for (BakedQuad q : bm.getQuads(null, null, rand, ModelData.EMPTY, null)) {
                    if (q.getSprite() != null) {
                        spriteMap.putIfAbsent(q.getSprite().contents().name(), q.getSprite());
                    }
                }
            } catch (Exception ignored) {}
        }
        return spriteMap;
    }
}