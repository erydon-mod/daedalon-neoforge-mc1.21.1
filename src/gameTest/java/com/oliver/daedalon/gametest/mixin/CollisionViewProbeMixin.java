package com.oliver.daedalon.gametest.mixin;

import com.oliver.daedalon.gametest.DecorOverhangGameTests;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class CollisionViewProbeMixin {
    @Inject(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;", at = @At("HEAD"))
    private void daedalonTest$readOwner(BlockGetter view, BlockPos pos, CollisionContext shapeContext,
                                        CallbackInfoReturnable<VoxelShape> result) {
        DecorOverhangGameTests.onCollisionShape(view, pos);
    }
}
