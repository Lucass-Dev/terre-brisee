package fr.terresbrisees.client.ui;

import fr.terresbrisees.client.ClientState;
import fr.terresbrisees.data.Completion;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Shows the end of the main story or the secret ending. */
public class EndingScreen extends BaseScreen {
    private final boolean secret;
    private final Screen parent;

    public EndingScreen(boolean secret, Screen parent) {
        super(Component.translatable(secret ? "gui.terres_brisees.completion.secret_ending" : "gui.terres_brisees.completion.ending"));
        this.secret = secret;
        this.parent = parent;
    }

    @Override
    protected void draw(GuiGraphicsExtractor g) {
        Completion.Finale f = ClientState.completion.finale();
        if (f == null) {
            return;
        }
        Completion.Ending e = secret ? f.secret() : f.ending();
        int w = Math.min(360, width - 20);
        Component text = Component.translatable(e.text());
        int lines = font.split(text, w - 24).size();
        int h = Math.min(height - 16, 50 + lines * (font.lineHeight + 2) + 34);
        int x = (width - w) / 2, y = (height - h) / 2;
        window(g, x, y, w, h);
        Component title = Component.translatable(e.title());
        g.text(font, title, x + (w - font.width(title)) / 2, y + 30, secret ? Theme.GOOD : Theme.ACCENT, false);
        Theme.paragraph(g, font, text, x + 12, y + 46, w - 24, Theme.TEXT);
        button(g, x + (w - 100) / 2, y + h - 26, 100, 18, Component.translatable("gui.terres_brisees.completion.close"), true, this::onClose);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
