package com.oliver.daedalon.registry;

import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;

public final class ModItemGroups {
    private static CreativeModeTab daedalon;

    private ModItemGroups() {
    }

    public static void register() {
        if (daedalon != null) {
            return;
        }

        daedalon = Registry.register(
                BuiltInRegistries.CREATIVE_MODE_TAB,
                ModBlocks.id("daedalon"),
                FabricItemGroup.builder()
                        .icon(() -> new ItemStack(ModItems.EMBLEM))
                        .title(Component.translatable("itemGroup.daedalon"))
                        .displayItems((context, entries) ->
                                ModItems.catalogueItems().forEach(item ->
                                        ModItems.catalogueStacks(item).forEach(entries::accept)))
                        .build()
        );
    }

    public static CreativeModeTab daedalon() {
        if (daedalon == null) {
            throw new IllegalStateException(
                    "ModItemGroups.register() has not run"
            );
        }
        return daedalon;
    }
}
