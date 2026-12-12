package com.ts.assembly.mixin;

import com.ts.assembly.client.util.FaceCullHelper;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 統一攔截 Vanilla Block.shouldRenderFace 與 Sodium 0.8.13 AbstractBlockRenderContext 的基礎剔除入口，
 * 零 BakedModel 包裝即可對全方塊生效。
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockOcclusionMixin {

    @Inject(method = "skipRendering", at = @At("HEAD"), cancellable = true)
    private void tsassembly$onSkipRendering(BlockState adjacentState, Direction side, CallbackInfoReturnable<Boolean> cir) {
        if (adjacentState == null || adjacentState.isAir() || side == null) {
            return;
        }
        BlockState selfState = (BlockState) (Object) this;
        if (selfState.isAir()) {
            return;
        }
        if (FaceCullHelper.shouldSkipRendering(selfState, adjacentState, side)) {
            cir.setReturnValue(true);
        }
    }
}