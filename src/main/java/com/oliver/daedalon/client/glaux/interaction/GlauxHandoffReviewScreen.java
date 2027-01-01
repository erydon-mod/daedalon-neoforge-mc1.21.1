package com.oliver.daedalon.client.glaux.interaction;

import com.oliver.daedalon.client.glaux.dialogue.GlauxDialogueService;
import com.oliver.daedalon.client.glaux.dialogue.HandoffCodec;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Deliberate handoff review only; the ordinary conversation never opens a Screen. */
final class GlauxHandoffReviewScreen extends Screen {
    private final GlauxDialogueService service;
    private final GlauxInteraction.View view;
    private final GlauxDialogueService.Context context;
    private EditBox question;
    private Button open;
    private String status = "";
    private int panelX, panelY, panelWidth;

    GlauxHandoffReviewScreen(GlauxDialogueService service, GlauxInteraction.View view, GlauxDialogueService.Context context) {
        super(Component.translatable("gui.daedalon.glaux.review_title"));
        this.service = service;
        this.view = view;
        this.context = context;
    }

    private Component label(String key) { return Component.translatable("gui.daedalon.glaux." + key); }

    @Override protected void init() {
        panelWidth = Math.min(470, width - 24);
        panelX = (width - panelWidth) / 2;
        panelY = Math.max(10, (height - 184) / 2);
        question = new EditBox(font, panelX + 14, panelY + 61, panelWidth - 28, 20, label("composer"));
        question.setMaxLength(2000);
        question.setTooltip(Tooltip.create(label("review_question_help")));
        question.setValue(view.handoffDraft == null ? service.enquiryText(view.session) : view.handoffDraft);
        question.setResponder(value -> { view.handoffDraft = value; if (open != null) open.active = !value.isBlank(); });
        addRenderableWidget(question);
        int buttonWidth = (panelWidth - 40) / 3;
        open = addRenderableWidget(Button.builder(label("review_open"), ignored -> open())
                .tooltip(Tooltip.create(label("review_open_help")))
                .bounds(panelX + 12, panelY + 144, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(label("review_copy"), ignored -> copy())
                .tooltip(Tooltip.create(label("review_copy_help")))
                .bounds(panelX + 20 + buttonWidth, panelY + 144, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(label("review_back"), ignored -> onClose())
                .tooltip(Tooltip.create(label("review_back_help")))
                .bounds(panelX + 28 + buttonWidth * 2, panelY + 144, buttonWidth, 20).build());
        open.active = !question.getValue().isBlank();
        setInitialFocus(question);
    }

    private HandoffCodec.Export export() {
        String text = question.getValue();
        if (text.isBlank() || text.length() > 2000) throw new IllegalArgumentException("question");
        view.handoffDraft = text;
        if (view.exported == null || !text.equals(view.exportedQuestion)) {
            view.exported = service.createHandoff(view.session, context, text);
            view.exportedQuestion = text;
        }
        return view.exported;
    }

    private void open() {
        try {
            HandoffCodec.Export exported = export();
            if (exported.uri() == null) { status = label("review_too_long").getString(); return; }
            // Standard Minecraft confirmation; no browser/network activity on arrival.
            ConfirmLinkScreen.confirmLinkNow(this, exported.uri(), false);
        } catch (RuntimeException error) { status = label("review_invalid").getString(); }
    }

    private void copy() {
        if (minecraft == null) return;
        try { minecraft.keyboardHandler.setClipboard(export().fallbackText()); status = label("copied").getString(); }
        catch (RuntimeException error) { status = label("copy_failed").getString(); }
    }

    boolean codePoint(int codePoint) {
        if (question == null || !question.isFocused() || !Character.isValidCodePoint(codePoint)) return false;
        String text = new String(Character.toChars(codePoint));
        int capacity = 2000 - question.getValue().length() + question.getHighlighted().length();
        if (text.length() <= capacity) question.insertText(text);
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_V && Screen.hasControlDown() && question.isFocused() && minecraft != null) {
            int capacity = 2000 - question.getValue().length() + question.getHighlighted().length();
            question.insertText(GlauxTextLimits.prefix(minecraft.keyboardHandler.getClipboard(), capacity));
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override public void render(GuiGraphics draw, int mouseX, int mouseY, float delta) {
        // Keep the actual world behind a compact review panel; no fabricated scene.
        draw.fill(panelX, panelY, panelX + panelWidth, panelY + 180, 0xf9f8f3e9);
        draw.renderOutline(panelX, panelY, panelWidth, 180, 0xffaa8855);
        draw.drawString(font, title, panelX + 14, panelY + 13, 0xff795226, false);
        draw.drawWordWrap(font, label("review_intro"), panelX + 14, panelY + 33, panelWidth - 28, 0xff302a22);
        draw.drawWordWrap(font, label("review_context"), panelX + 14, panelY + 91, panelWidth - 28, 0xff756a59);
        if (!status.isBlank()) draw.drawWordWrap(font, Component.literal(status), panelX + 14, panelY + 121, panelWidth - 28, 0xff795226);
        super.render(draw, mouseX, mouseY, delta);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { if (minecraft != null) minecraft.setScreen(null); }
}
