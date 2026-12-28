package fr.terresbrisees.client.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class ConfirmScreen extends BaseScreen {
    private final Screen parent;
    private final Component message;
    private final Component confirmLabel;
    private final Runnable onConfirm;

    public ConfirmScreen(Screen parent, Component title, Component message, Component confirmLabel, Runnable onConfirm) {
        super(title);
        this.parent = parent;
        this.message = message;
        this.confirmLabel = confirmLabel;
        this.onConfirm = onConfirm;
    }

    @Override
    protected void draw(GuiGraphicsExtractor g) {
        int w = Math.min(260, width - 20);
        int lines = font.split(message, w - 20).size();
        int h = 30 + lines * (font.lineHeight + 2) + 36;
        int x = (width - w) / 2;
        int y = (height - h) / 2;
        window(g, x, y, w, h);
        Theme.paragraph(g, font, message, x + 10, y + 30, w - 20, Theme.TEXT);
        int bw = (w - 30) / 2;
        button(g, x + 10, y + h - 28, bw, 18, Component.translatable("gui.terres_brisees.cancel"), true, this::onClose);
        button(g, x + 20 + bw, y + h - 28, bw, 18, confirmLabel, true, () -> {
            onConfirm.run();
            minecraft.setScreen(null);
        });
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
