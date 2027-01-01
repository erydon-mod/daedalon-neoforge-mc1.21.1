package com.oliver.daedalon.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.oliver.daedalon.Daedalon;
import com.oliver.daedalon.block.DecorOutlineShapes;
import com.oliver.daedalon.block.DecorOverhangs;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelRenderer.class)
abstract class DecorOutlineMixin {
    @WrapOperation(method="renderHitOutline",at=@At(value="INVOKE",
            target="Lnet/minecraft/world/level/block/state/BlockState;getShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;"))
    private VoxelShape daedalon$actualPiece(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context,
                                           Operation<VoxelShape> original) {
        if (Minecraft.getInstance().hitResult instanceof DecorOverhangs.PartHit part && part.getBlockPos().equals(pos))
            return part.outline(world, DecorOutlineShapes::compact);
        VoxelShape shape = original.call(state,world,pos,context);
        return Daedalon.MOD_ID.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace())
                ? DecorOutlineShapes.compact(shape) : shape;
    }
}
