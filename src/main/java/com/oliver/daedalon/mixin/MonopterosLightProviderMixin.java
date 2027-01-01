package com.oliver.daedalon.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.oliver.daedalon.block.MonopterosLightOcclusion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.lighting.LightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LightEngine.class)
abstract class MonopterosLightProviderMixin {
    @ModifyReturnValue(method = "isEmptyShape", at = @At("RETURN"))
    private static boolean daedalon$keepDirectionalState(boolean trivial, BlockState state) {
        return trivial && !MonopterosLightOcclusion.canOcclude(state);
    }

    @Inject(method = "getOcclusionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/Direction;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("HEAD"), cancellable = true)
    private static void daedalon$directionalShape(BlockGetter world, BlockPos pos, BlockState state,
                                                   Direction face, CallbackInfoReturnable<VoxelShape> result) {
        if (MonopterosLightOcclusion.blocksFace(state, face)) result.setReturnValue(Shapes.block());
    }

    @Inject(method = "getLightBlockInto", at = @At("HEAD"), cancellable = true)
    private static void daedalon$directionalOpacity(BlockGetter world, BlockState fromState, BlockPos fromPos,
                                                     BlockState toState, BlockPos toPos, Direction direction,
                                                     int opacity, CallbackInfoReturnable<Integer> result) {
        if (MonopterosLightOcclusion.blocksFace(fromState, direction)
                || MonopterosLightOcclusion.blocksFace(toState, direction.getOpposite())) {
            result.setReturnValue(16);
        }
    }
}
