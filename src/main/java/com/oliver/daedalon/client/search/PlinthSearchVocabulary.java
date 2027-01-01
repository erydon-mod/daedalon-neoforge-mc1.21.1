package com.oliver.daedalon.client.search;

import com.oliver.daedalon.block.PlinthBlock;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

/** Shared fountain aliases for every plinth style and material, including aged variants. */
public final class PlinthSearchVocabulary {
    private PlinthSearchVocabulary() { }

    public static List<String> terms(ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem item) || !(item.getBlock() instanceof PlinthBlock plinth)
                || !plinth.supportsFountains()) {
            return List.of();
        }
        return List.of("fountain", "fountains", "fountain plinth", "tiered fountain", "water feature",
                Component.translatable("search.daedalon.plinth.fountain").getString(),
                DaedalonCatalogue.formName("fountains").getString());
    }

    public static String appendTerms(String existing, ItemStack stack) {
        List<String> terms = terms(stack);
        if (terms.isEmpty()) return existing;
        return (existing == null ? "" : existing) + '\u0000'
                + String.join("\u0000", terms).toLowerCase(Locale.ROOT);
    }
}
