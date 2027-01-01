package com.oliver.daedalon.mixin;

import com.oliver.daedalon.block.LanternPlacement;
import com.oliver.daedalon.block.LanternBlock;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.InteractionResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockItem.class)
abstract class LanternBlockItemMixin {
    @Inject(method="useOn",at=@At("HEAD"),cancellable=true)
    private void daedalon$extendHangingLantern(UseOnContext context,CallbackInfoReturnable<InteractionResult> callback) {
        BlockItem item=(BlockItem)(Object)this;
        if(item.getBlock() instanceof LanternBlock) callback.setReturnValue(LanternPlacement.use(context,item));
    }
    @ModifyVariable(method="place(Lnet/minecraft/world/item/context/BlockPlaceContext;)Lnet/minecraft/world/InteractionResult;",at=@At("HEAD"),argsOnly=true)
    private BlockPlaceContext daedalon$placeSeparateLantern(BlockPlaceContext context) {
        return LanternPlacement.redirect(context,((BlockItem)(Object)this).getBlock());
    }
}
