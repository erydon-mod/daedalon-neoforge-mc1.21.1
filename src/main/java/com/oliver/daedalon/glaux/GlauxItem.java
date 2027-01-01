package com.oliver.daedalon.glaux;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;

import java.util.List;

public final class GlauxItem extends BlockItem {
    public GlauxItem(GlauxBlock block,Properties settings){super(block,settings);}
    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag type){
        super.appendHoverText(stack, context, tooltip, type);
        tooltip.add(Component.translatable("tooltip.daedalon.glaux.description").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.daedalon.glaux.speak").withStyle(ChatFormatting.DARK_GRAY));
    }
}
