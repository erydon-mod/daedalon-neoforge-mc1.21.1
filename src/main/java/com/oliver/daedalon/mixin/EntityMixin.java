package com.oliver.daedalon.mixin;

import com.oliver.daedalon.block.FountainBasinBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Gives contained fountain water normal entity-water behaviour without a fluid block. */
@Mixin(Entity.class)
abstract class EntityMixin {
    @Unique
    private float daedalon$containedFluidHeight;
    @Unique
    private boolean daedalon$containedFluidCell;

    /**
     * NeoForge walks all fluid types together in the no-argument overload.
     * Only otherwise empty cells already visited by the entity can supply
     * contained water, so other fluids keep their own height and flow.
     */
    @Redirect(
            method = "updateFluidHeightAndDoFluidPushing()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;getFluidState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;"
            )
    )
    private FluidState daedalon$includeContainedFountainWater(Level world,
                                                              BlockPos pos) {
        daedalon$containedFluidHeight = 0.0F;
        daedalon$containedFluidCell = false;
        BlockState blockState = world.getBlockState(pos);
        FluidState fluidState = blockState.getFluidState();
        if (!fluidState.isEmpty()) {
            return fluidState;
        }

        Entity entity = (Entity) (Object) this;
        double containedHeight = FountainBasinBlock.containedWaterSurfaceHeight(
                world,
                pos,
                blockState,
                entity.getBoundingBox()
        );
        if (containedHeight <= 0.0D) {
            return fluidState;
        }

        daedalon$containedFluidHeight = (float) containedHeight;
        daedalon$containedFluidCell = true;
        return Fluids.WATER.getSource(false);
    }

    @Redirect(
            method = "updateFluidHeightAndDoFluidPushing()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/material/FluidState;getHeight(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)F"
            )
    )
    private float daedalon$useContainedFountainWaterHeight(FluidState state,
                                                           BlockGetter world,
                                                           BlockPos pos) {
        if (daedalon$containedFluidCell) {
            return daedalon$containedFluidHeight;
        }
        return state.getHeight(world, pos);
    }

    @Redirect(
            method = "updateFluidHeightAndDoFluidPushing()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/material/FluidState;getFlow(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/Vec3;"
            )
    )
    private Vec3 daedalon$keepContainedFountainWaterStill(FluidState state,
                                                           BlockGetter world,
                                                           BlockPos pos) {
        return daedalon$containedFluidCell ? Vec3.ZERO : state.getFlow(world, pos);
    }
}
