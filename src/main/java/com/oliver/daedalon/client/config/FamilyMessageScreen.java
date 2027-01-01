package com.oliver.daedalon.client.config;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** A readable, scrollable error page that preserves the parent's unsaved draft. */
final class FamilyMessageScreen extends DaedalonSettingsPage {
    private final Component message;

    FamilyMessageScreen(Screen parent, Component message) {
        super(parent, parent.getTitle());
        this.message = message;
    }

    @Override protected void buildContent() {
        paragraph(message, DaedalonConfigUi.ERROR_COLOR);
    }
}
