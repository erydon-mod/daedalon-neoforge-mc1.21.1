package com.oliver.daedalon.client.config;

import com.oliver.daedalon.Daedalon;
import com.oliver.daedalon.client.FountainParticleOption;
import java.util.function.Function;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import java.io.IOException;

/** Client drafts survive resize and navigation; only Save changes stored or live preferences. */
public final class DaedalonConfigScreen extends DaedalonSettingsPage {
    private final Function<Screen, Screen> erydon = ErydonSettingsBridge.find();
    private boolean notice = true;
    private boolean high = FountainParticleOption.isHigh();
    private boolean sound = FountainParticleOption.isSoundEnabled();
    private Component error;

    public DaedalonConfigScreen(Screen parent) {
        super(parent, Component.translatable("screen.daedalon.config.title"));
        try {
            notice = FamilyClientOptions.readNotice();
        } catch (IOException failure) {
            Daedalon.LOGGER.warn("Could not open ERYDON family client preferences", failure);
            error = Component.translatable("screen.erydon_family.config.load_failed");
        }
    }

    @Override protected void buildContent() {
        paragraph(assetInfo());
        paragraph(ownership());
        if (error != null) paragraph(error, DaedalonConfigUi.ERROR_COLOR);
        var shared = button(Component.translatable("screen.erydon_family.config.open_erydon"), button -> openErydon());
        shared.active = erydon != null;
        shared.help(Component.translatable(erydon == null ? "screen.erydon_family.config.standalone"
                : "screen.erydon_family.config.shared_help"));
        button(particleLabel(), button -> {
            high = !high;
            button.setMessage(particleLabel());
        }).help(Component.translatable("screen.daedalon.config.particles_help"));
        button(soundLabel(), button -> {
            sound = !sound;
            button.setMessage(soundLabel());
        }).help(Component.translatable("screen.daedalon.config.sound_help"));
        button(noticeLabel(), button -> {
            notice = !notice;
            button.setMessage(noticeLabel());
        }).help(Component.translatable("screen.erydon_family.config.notice_help"));
        buttonPair(Component.translatable("screen.erydon_family.pack.button"),
                Component.translatable("screen.erydon_family.pack.help"),
                button -> { if (minecraft != null) minecraft.setScreen(new CollectionPackStatusScreen(this)); },
                Component.translatable("screen.erydon_family.help.title"),
                Component.translatable("screen.daedalon.config.links_help"),
                button -> { if (minecraft != null) minecraft.setScreen(new FamilyHelpScreen(this)); });
    }

    @Override protected void buildFooter() {
        int half = (panel.contentWidth() - 8) / 2;
        footerButton(panel.contentLeft(), half, Component.translatable("screen.erydon_family.config.save"),
                button -> save(), DaedalonConfigUi.Button.Style.PRIMARY)
                .help(Component.translatable("screen.daedalon.config.save_help"));
        footerButton(panel.contentLeft() + half + 8, half, CommonComponents.GUI_CANCEL,
                button -> onClose(), DaedalonConfigUi.Button.Style.QUIET)
                .help(Component.translatable("screen.daedalon.config.cancel_help"));
    }

    private Component assetInfo() {
        String generation = FabricLoader.getInstance().getModContainer("daedalon")
                .map(mod -> mod.getMetadata().getCustomValue("erydon:family_compatibility_generation"))
                .map(value -> Integer.toString(value.getAsNumber().intValue())).orElse("?");
        return Component.translatable("screen.erydon_family.config.assets", generation);
    }

    private Component ownership() {
        return Component.translatable(erydon == null ? "screen.erydon_family.config.standalone"
                : "screen.erydon_family.config.shared");
    }

    private Component noticeLabel() {
        return Component.translatable("screen.erydon_family.config.notice", notice ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF);
    }

    private Component particleLabel() {
        return Component.translatable("screen.daedalon.config.particles", Component.translatable(
                high ? "screen.daedalon.config.high" : "screen.daedalon.config.normal"));
    }

    private Component soundLabel() {
        return Component.translatable("screen.daedalon.config.sound", sound ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF);
    }

    private void openErydon() {
        if (minecraft == null || erydon == null) return;
        try {
            Screen screen = erydon.apply(this);
            if (screen == null) throw new IllegalStateException("ERYDON returned no settings screen");
            minecraft.setScreen(screen);
        } catch (RuntimeException | LinkageError failure) {
            Daedalon.LOGGER.warn("Could not open ERYDON settings", failure);
            showError(Component.translatable("screen.erydon_family.config.open_failed"));
        }
    }

    private void save() {
        boolean fountainSaved = false;
        try {
            if (high != FountainParticleOption.isHigh() || sound != FountainParticleOption.isSoundEnabled()) {
                FountainParticleOption.save(high, sound);
                fountainSaved = true;
            }
            FamilyClientOptions.saveNotice(notice);
            onClose();
        } catch (IOException failure) {
            Daedalon.LOGGER.warn("Could not save Daedalon client preferences", failure);
            showError(Component.translatable(fountainSaved ? "screen.daedalon.config.partial_save"
                    : "screen.erydon_family.config.save_failed"));
        }
    }

    private void showError(Component message) {
        if (minecraft != null) minecraft.setScreen(new FamilyMessageScreen(this, message));
        else error = message;
    }
}
