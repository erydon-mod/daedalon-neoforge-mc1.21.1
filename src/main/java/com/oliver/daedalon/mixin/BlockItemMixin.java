package com.oliver.daedalon.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.oliver.daedalon.block.CapitalSupportPlacement;
import com.oliver.daedalon.block.FinialSupportPlacement;
import com.oliver.daedalon.block.FountainAssemblyPlacement;
import com.oliver.daedalon.block.FountainBasinBlock;
import com.oliver.daedalon.block.TallDecorPlacement;
import com.oliver.daedalon.item.DaedalonBlockPick;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockItem.class)
abstract class BlockItemMixin {
    @Inject(method = "updateCustomBlockEntityTag(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/item/ItemStack;)Z", at = @At("RETURN"))
    private static void daedalon$syncCopiedBowls(Level world, Player player, BlockPos pos,
                                                 ItemStack stack, CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValueZ() && DaedalonBlockPick.copied(stack)) {
            FountainBasinBlock.refreshAssembly(world, pos, world.getBlockState(pos));
        }
    }

    @WrapOperation(method = "getPlacementState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/Block;getStateForPlacement(Lnet/minecraft/world/item/context/BlockPlaceContext;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState daedalon$checkPickedFootprint(Block block, BlockPlaceContext context, Operation<BlockState> original) {
        BlockState ordinary = original.call(block, context);
        return DaedalonBlockPick.copied(context.getItemInHand()) && DaedalonBlockPick.owns(block.defaultBlockState())
                ? DaedalonBlockPick.placement(block, context, ordinary) : ordinary;
    }

    @Inject(method = "useOn", at = @At("HEAD"), cancellable = true)
    private void daedalon$attachFountainComponent(
            UseOnContext context,
            CallbackInfoReturnable<InteractionResult> callback
    ) {
        InteractionResult result = FountainAssemblyPlacement.tryAttach(
                context,
                ((BlockItem) (Object) this).getBlock()
        );
        if (result != null) {
            callback.setReturnValue(result);
        }
    }

    @ModifyVariable(
            method = "place(Lnet/minecraft/world/item/context/BlockPlaceContext;)Lnet/minecraft/world/InteractionResult;",
            at = @At("HEAD"),
            argsOnly = true
    )
    private BlockPlaceContext daedalon$placeAboveTallDecor(BlockPlaceContext context) {
        var block=((BlockItem) (Object) this).getBlock();
        return FinialSupportPlacement.redirect(CapitalSupportPlacement.redirect(TallDecorPlacement.redirect(context),block),block);
    }
}
