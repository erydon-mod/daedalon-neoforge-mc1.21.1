package com.oliver.daedalon.item;

import com.oliver.daedalon.block.LouterionBasinBlock;
import com.oliver.daedalon.block.TwoSizeDecorBlock;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;

/** The two basin sizes share a single registered item for each material. */
public final class LouterionBasinItem extends DecorBlockItem {
    public LouterionBasinItem(LouterionBasinBlock block, Properties settings) {
        super(block, settings);
    }

    public ItemStack largeStack() {
        ItemStack stack = getDefaultInstance();
        stack.set(DataComponents.BLOCK_STATE,
                BlockItemStateProperties.EMPTY.with(LouterionBasinBlock.SIZE, TwoSizeDecorBlock.Size.LARGE));
        return stack;
    }

    public static boolean isLarge(ItemStack stack) {
        if (!(stack.getItem() instanceof LouterionBasinItem)) return false;
        var properties = stack.get(DataComponents.BLOCK_STATE);
        return properties != null && properties.get(LouterionBasinBlock.SIZE) == TwoSizeDecorBlock.Size.LARGE;
    }

    @Override
    public Component getName(ItemStack stack) {
        Component name = super.getName(stack);
        return isLarge(stack) ? name.copy().append(" (")
                .append(Component.translatable("option.daedalon.capital.size.double")).append(")") : name;
    }
}
