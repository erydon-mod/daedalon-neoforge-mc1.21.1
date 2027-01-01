package com.oliver.daedalon;

import com.oliver.daedalon.compat.FamilyReleaseCompatibility;
import com.oliver.daedalon.block.EntasisSectionUpdates;
import com.oliver.daedalon.block.FinialRaycast;
import com.oliver.daedalon.block.LouterionChunkRepair;
import com.oliver.daedalon.block.MonopterosLightUpgrade;
import com.oliver.daedalon.registry.ModBlockEntities;
import com.oliver.daedalon.registry.ModBlocks;
import com.oliver.daedalon.registry.ModItemGroups;
import com.oliver.daedalon.registry.ModItems;
import com.oliver.daedalon.registry.ModParticles;
import com.oliver.daedalon.glaux.GlauxMod;
import com.oliver.daedalon.options.Options;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

@Mod(Daedalon.MOD_ID)
public final class Daedalon {
    public static final String MOD_ID = "daedalon";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    private static final String STARTUP_TEXT_LOGO = loadStartupTextLogo();

    public Daedalon(IEventBus bus) {
        bus.addListener(this::register);
    }

    private void register(RegisterEvent event) {
        if (!event.getRegistryKey().equals(Registries.BLOCK)) return;
        new Options().onInitialize();
        FamilyReleaseCompatibility.enforce(MOD_ID);
        logStartupTextLogo();
        LOGGER.info("[{}] Initialising", MOD_ID);
        ModBlocks.register();
        ModBlockEntities.register();
        ModItems.register();
        ModItemGroups.register();
        ModParticles.register();
        com.oliver.daedalon.options.OptionPolicy.registerPrimary();
        FinialRaycast.registerServer();
        EntasisSectionUpdates.register();
        LouterionChunkRepair.register();
        MonopterosLightUpgrade.register();
        new GlauxMod().onInitialize();
    }

    private static void logStartupTextLogo() {
        if (STARTUP_TEXT_LOGO.isBlank()) {
            return;
        }
        for (String line : STARTUP_TEXT_LOGO.split("\\R", -1)) {
            LOGGER.info(line);
        }
    }

    private static String loadStartupTextLogo() {
        try (InputStream input = Daedalon.class.getResourceAsStream("/daedalon_text_logo.txt")) {
            if (input == null) {
                LOGGER.warn("[{}] Startup text logo resource missing.", MOD_ID);
                return "";
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            LOGGER.warn("[{}] Failed to load startup text logo.", MOD_ID, exception);
            return "";
        }
    }
}
