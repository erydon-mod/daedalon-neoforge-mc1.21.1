package com.oliver.daedalon.client.config;

import java.util.function.Function;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/** Open the registered ERYDON screen when present without duplicating its settings. */
final class ErydonSettingsBridge {
    private ErydonSettingsBridge() { }

    static Function<Screen, Screen> find() {
        return ModList.get().getModContainerById("erydon")
                .flatMap(mod -> mod.getCustomExtension(IConfigScreenFactory.class)
                        .<Function<Screen, Screen>>map(factory -> parent -> factory.createScreen(mod, parent)))
                .orElse(null);
    }
}
