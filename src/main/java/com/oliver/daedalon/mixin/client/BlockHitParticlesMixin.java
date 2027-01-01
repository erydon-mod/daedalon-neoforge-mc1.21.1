package com.oliver.daedalon.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Cancellable;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ParticleEngine.class)
abstract class BlockHitParticlesMixin {
    @ModifyExpressionValue(method = "crack", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;getShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;"))
    private VoxelShape daedalon$skipHitsWithoutBounds(VoxelShape shape, @Cancellable CallbackInfo callback) {
        // An assembly can redirect a hit to a hollow anchor whose own cell has no bounds.
        if (shape.isEmpty()) callback.cancel();
        return shape;
    }
}
