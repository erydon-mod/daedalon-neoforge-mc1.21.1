package com.oliver.daedalon.gametest;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.component.DebugStickState;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;

/** Test fixtures for stack state, custom data and vanilla per-block debug selections. */
final class TestComponents {
    private TestComponents() {}

    static Map<String, String> state(ItemStack stack) {
        return stack.getOrDefault(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY).properties();
    }

    static void state(ItemStack stack, String key, String value) {
        var properties = new HashMap<>(state(stack));
        properties.put(key, value);
        stack.set(DataComponents.BLOCK_STATE, new BlockItemStateProperties(properties));
    }

    static CompoundTag data(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }

    static void put(ItemStack stack, String key, String value) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putString(key, value));
    }

    static void put(ItemStack stack, String key, int value) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt(key, value));
    }

    static void debug(ItemStack stack, String id, String property) {
        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
        var selection = block.getStateDefinition().getProperty(property);
        if (selection == null) throw new AssertionError("Unknown debug property " + id + " / " + property);
        stack.update(DataComponents.DEBUG_STICK_STATE, DebugStickState.EMPTY,
                entry -> entry.withProperty(block.builtInRegistryHolder(), selection));
    }

    static String selected(ItemStack stack, String id) {
        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
        return stack.getOrDefault(DataComponents.DEBUG_STICK_STATE, DebugStickState.EMPTY)
                .properties().get(block.builtInRegistryHolder()).getName();
    }
}
