package com.oliver.daedalon.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.oliver.daedalon.client.search.DaedalonSearchVocabulary;
import com.oliver.daedalon.item.DecorBlockItem;
import net.minecraft.client.multiplayer.SessionSearchTrees;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.stream.Stream;

/** Registry-backed tooltip contexts are shared by Creative search and ordinary player tooltips in 1.21. */
@Mixin(SessionSearchTrees.class)
abstract class ItemSearchMixin {
    @ModifyReturnValue(method = "lambda$getTooltipLines$0", at = @At("RETURN"))
    private static Stream<Component> daedalon$creativeSearch(Stream<Component> original, Item.TooltipContext context,
                                                       TooltipFlag type, ItemStack stack) {
        if (!type.isCreative()) return original;
        if (stack.getItem() instanceof DecorBlockItem decoration) {
            original = original.filter(line -> !decoration.isPlacementHint(line));
        }
        var terms = DaedalonSearchVocabulary.terms(stack);
        return terms.isEmpty() ? original : Stream.concat(original, terms.stream().map(Component::literal));
    }
}
