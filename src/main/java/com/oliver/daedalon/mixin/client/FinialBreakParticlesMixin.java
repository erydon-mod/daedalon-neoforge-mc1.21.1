package com.oliver.daedalon.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.oliver.daedalon.block.FinialBlock;
import com.oliver.daedalon.block.FinialSupport;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Preserve vanilla debris while bounding only automatically fitted finial bases. */
@Mixin(ParticleEngine.class)
abstract class FinialBreakParticlesMixin {
    @WrapOperation(method="destroy",at=@At(value="INVOKE",
            target="Lnet/minecraft/world/level/block/state/BlockState;getShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;"))
    private VoxelShape daedalon$boundedFinialDebris(BlockState state,BlockGetter world,BlockPos pos,
                                                   Operation<VoxelShape> original) {
        return state.getBlock() instanceof FinialBlock finial && state.getValue(FinialBlock.SUPPORT)!=FinialSupport.Profile.NONE
                ? finial.getBreakParticleShape(state) : original.call(state,world,pos);
    }
}
