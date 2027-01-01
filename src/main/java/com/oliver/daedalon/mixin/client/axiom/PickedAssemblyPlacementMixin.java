package com.oliver.daedalon.mixin.client.axiom;

import com.llamalad7.mixinextras.sugar.Local;
import com.oliver.daedalon.item.DaedalonBlockPick;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Pseudo
@Mixin(targets = "com.moulberry.axiom.capabilities.SpecialPlace", remap = false)
abstract class PickedAssemblyPlacementMixin {
    // Axiom's single-cell shortcut skips BlockItem placement and the second half of tall objects.
    @ModifyVariable(method = {
            "performUseItemOn(Lnet/minecraft/client/player/LocalPlayer;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;Lcom/moulberry/axiom/capabilities/SpecialPlace$NormalUseItemOn;ZLnet/minecraft/world/item/ItemStack;Lnet/minecraft/core/BlockPos;Lnet/minecraft/client/multiplayer/ClientLevel;)Lnet/minecraft/world/InteractionResult;",
            "performUseItemOn(Lnet/minecraft/class_746;Lnet/minecraft/class_1268;Lnet/minecraft/class_3965;Lcom/moulberry/axiom/capabilities/SpecialPlace$NormalUseItemOn;ZLnet/minecraft/class_1799;Lnet/minecraft/class_2338;Lnet/minecraft/class_638;)Lnet/minecraft/class_1269;"
    }, remap = false, at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private static boolean daedalon$placeAssemblyNormally(boolean forcePlace, @Local(argsOnly = true) ItemStack stack) {
        return forcePlace && !DaedalonBlockPick.requiresFootprintPlacement(stack);
    }
}
