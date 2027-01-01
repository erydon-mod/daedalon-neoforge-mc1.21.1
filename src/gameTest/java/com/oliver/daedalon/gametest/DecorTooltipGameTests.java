package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.FriezeBlock;
import com.oliver.daedalon.block.PlinthBlock;
import com.oliver.daedalon.registry.ModItems;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;

import java.util.HashSet;

public final class DecorTooltipGameTests {
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void registeredItemsExplainTheirActualControls(GameTestHelper context) {
        int checked = 0;
        for (Item item : BuiltInRegistries.ITEM) {
            var id = BuiltInRegistries.ITEM.getKey(item);
            if (!id.getNamespace().equals("daedalon")) continue;
            for (var stack : ModItems.catalogueStacks(item)) {
                var keys = new HashSet<String>();
                for (var line : stack.getTooltipLines(Item.TooltipContext.EMPTY, null, TooltipFlag.NORMAL)) {
                    if (line.getContents() instanceof TranslatableContents text
                            && text.getKey().startsWith("tooltip.daedalon.")) {
                        context.assertTrue(keys.add(text.getKey()), "Duplicate hint on " + id);
                    }
                }
                context.assertTrue(!keys.isEmpty(), "Missing hints on " + id);
                if (item instanceof BlockItem blockItem) {
                    var block = blockItem.getBlock();
                    context.assertTrue(keys.contains("tooltip.daedalon.frieze.pattern")
                            == (block instanceof FriezeBlock frieze && frieze.style().sections() > 1),
                            "Incorrect pattern hint on " + id);
                    context.assertTrue(keys.contains("tooltip.daedalon.plinth.fountain_use")
                            == (block instanceof PlinthBlock plinth && plinth.supportsFountains()),
                            "Incorrect fountain hint on " + id);
                }
                checked++;
            }
        }
        context.assertTrue(checked > ModItems.catalogueItems().size(), "Missing variant stacks");
        context.succeed();
    }
}
