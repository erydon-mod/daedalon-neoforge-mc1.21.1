package com.oliver.daedalon.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.oliver.daedalon.item.DaedalonBlockPick;
import com.oliver.daedalon.client.DaedalonPropertyPickGesture;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Minecraft.class)
abstract class CreativePickMixin {
    @WrapOperation(method = "pickBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;getCloneItemStack(Lnet/minecraft/world/phys/HitResult;Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack daedalon$pickItem(BlockState state, HitResult hit, LevelReader world, BlockPos pos,
                                       Player player,
                                       Operation<ItemStack> original) {
        return DaedalonBlockPick.owns(state) ? DaedalonBlockPick.pick(world, pos, state, DaedalonPropertyPickGesture.isCopying())
                : original.call(state, hit, world, pos, player);
    }
}
