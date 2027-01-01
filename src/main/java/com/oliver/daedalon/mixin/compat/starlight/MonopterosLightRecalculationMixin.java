package com.oliver.daedalon.mixin.compat.starlight;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.oliver.daedalon.block.MonopterosLightOcclusion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = {"ca.spottedleaf.starlight.common.light.BlockStarLightEngine",
        "ca.spottedleaf.starlight.common.light.SkyStarLightEngine"}, remap = false)
abstract class MonopterosLightRecalculationMixin {
    @WrapOperation(method = "calculateLightValue", require = 2,
            at = @At(value = "INVOKE", remap = true,
                    target = "Lnet/minecraft/world/level/block/state/BlockState;getFaceOcclusionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Lnet/minecraft/world/phys/shapes/VoxelShape;"))
    private VoxelShape daedalon$directionalShape(BlockState state, BlockGetter world, BlockPos pos,
                                                Direction face, Operation<VoxelShape> original) {
        return MonopterosLightOcclusion.blocksFace(state, face) ? Shapes.block()
                : original.call(state, world, pos, face);
    }

    // During recalculation a transparent neighbour can still meet a blocked face of the centre cell.
    @ModifyExpressionValue(method = "calculateLightValue", remap = false,
            at = @At(value = "INVOKE", ordinal = 1,
                    target = "Lca/spottedleaf/starlight/common/blockstate/ExtendedAbstractBlockState;isConditionallyFullOpaque()Z"))
    private boolean daedalon$checkCentreFace(boolean original, @Local(index = 9) BlockState centre) {
        return original || (centre != null && MonopterosLightOcclusion.canOcclude(centre));
    }
}
