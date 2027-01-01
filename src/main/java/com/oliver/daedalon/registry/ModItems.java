package com.oliver.daedalon.registry;

import com.oliver.daedalon.block.LouterionBasinBlock;
import com.oliver.daedalon.item.DecorBlockItem;
import com.oliver.daedalon.item.LouterionBasinItem;
import com.oliver.daedalon.item.OlympianGodItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class ModItems {
    private static final List<Item> BLOCK_ITEMS = new ArrayList<>();
    private static final List<Item> CATALOGUE_ITEMS = new ArrayList<>();
    private static final List<Item> OLYMPIAN_GOD_ITEMS = new ArrayList<>();
    private static boolean selectorsRegistered;

    public static final Item EMBLEM = Registry.register(
            BuiltInRegistries.ITEM,
            ResourceLocation.fromNamespaceAndPath(ModBlocks.MOD_ID, "emblem"),
            new Item(new Item.Properties()) {
                @Override
                public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag type) {
                    tooltip.add(Component.translatable("tooltip.daedalon.emblem").withStyle(ChatFormatting.GRAY));
                }
            }
    );

    private ModItems() {
    }

    static Item registerBlockItem(ResourceLocation id, Block block) {
        Item.Properties settings = new Item.Properties();
        return registerBlockItem(id, block instanceof LouterionBasinBlock basin
                ? new LouterionBasinItem(basin, settings) : new DecorBlockItem(block, settings));
    }

    /** Shared registration for block items with their own interaction or tooltip. */
    public static BlockItem registerBlockItem(ResourceLocation id, BlockItem item) {
        Registry.register(BuiltInRegistries.ITEM, id, item);
        BLOCK_ITEMS.add(item);
        CATALOGUE_ITEMS.add(item);
        return item;
    }

    public static List<Item> blockItems() {
        return Collections.unmodifiableList(BLOCK_ITEMS);
    }

    /** Block items plus placement selectors, in their registration order. */
    public static List<Item> catalogueItems() {
        return Collections.unmodifiableList(CATALOGUE_ITEMS);
    }

    public static List<ItemStack> catalogueStacks(Item item) {
        ItemStack normal = item.getDefaultInstance();
        return item instanceof LouterionBasinItem basin ? List.of(normal, basin.largeStack()) : List.of(normal);
    }

    public static List<Item> olympianGodItems() {
        return Collections.unmodifiableList(OLYMPIAN_GOD_ITEMS);
    }

    public static void register() {
        if (selectorsRegistered) return;
        // All statue block items exist now; each selector caches its twelve
        // actual targets once instead of looking them up during placement.
        for (DecorMaterial material : DecorMaterial.values()) {
            registerOlympianGod(material.id());
            registerOlympianGod(material.id() + "_aged");
        }
        for (DecorMetal metal : DecorMetal.values()) registerOlympianGod(metal.id());
        selectorsRegistered = true;
    }

    private static void registerOlympianGod(String materialPrefix) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(ModBlocks.MOD_ID, materialPrefix + "_" + OlympianGodItem.ID_SUFFIX);
        Item item = Registry.register(BuiltInRegistries.ITEM, id, new OlympianGodItem(new Item.Properties(), materialPrefix));
        OLYMPIAN_GOD_ITEMS.add(item);
        CATALOGUE_ITEMS.add(item);
    }
}
