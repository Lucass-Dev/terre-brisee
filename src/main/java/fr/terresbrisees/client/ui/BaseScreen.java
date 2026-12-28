package fr.terresbrisees.client.ui;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Immediate-mode screen base: subclasses draw their content and register
 * clickable areas during each frame.
 */
public abstract class BaseScreen extends Screen {
    private record Area(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && my >= y && mx < x + w && my < y + h;
        }
    }

    private final List<Area> areas = new ArrayList<>();
    protected int mouseX;
    protected int mouseY;

    protected BaseScreen(Component title) {
        super(title);
    }

    protected abstract void draw(GuiGraphicsExtractor g);

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partial) {
        mouseX = mx;
        mouseY = my;
        areas.clear();
        draw(g);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float partial) {
        g.fill(0, 0, width, height, 0x90000000);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0) {
            for (int i = areas.size() - 1; i >= 0; i--) {
                Area a = areas.get(i);
                if (a.contains(event.x(), event.y())) {
                    a.action().run();
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    protected boolean hovered(int x, int y, int w, int h) {
        return mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + h;
    }

    protected void clickable(int x, int y, int w, int h, Runnable action) {
        areas.add(new Area(x, y, w, h, action));
    }

    protected void button(GuiGraphicsExtractor g, int x, int y, int w, int h, Component label, boolean enabled, Runnable action) {
        boolean hover = enabled && hovered(x, y, w, h);
        g.fill(x, y, x + w, y + h, hover ? 0xFF5A4630 : enabled ? Theme.PANEL_LIGHT : Theme.PANEL);
        g.outline(x, y, w, h, hover ? Theme.ACCENT : enabled ? Theme.BORDER : Theme.DISABLED);
        String text = Theme.fit(font, label.getString(), w - 6);
        g.text(font, text, x + (w - font.width(text)) / 2, y + (h - 8) / 2, enabled ? Theme.TEXT : Theme.DISABLED, false);
        if (enabled) {
            clickable(x, y, w, h, action);
        }
    }

    protected void tab(GuiGraphicsExtractor g, int x, int y, int w, int h, Component label, boolean selected, Runnable action) {
        boolean hover = hovered(x, y, w, h);
        g.fill(x, y, x + w, y + h, selected ? Theme.PANEL_LIGHT : hover ? 0xFF332A22 : Theme.PANEL);
        if (selected) {
            g.fill(x, y + h - 2, x + w, y + h, Theme.ACCENT);
        }
        String text = Theme.fit(font, label.getString(), w - 6);
        g.text(font, text, x + (w - font.width(text)) / 2, y + (h - 8) / 2, selected ? Theme.ACCENT : Theme.MUTED, false);
        clickable(x, y, w, h, action);
    }

    /** Draws the outer window and its title bar. */
    protected void window(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        Theme.panel(g, x, y, w, h, Theme.BACKGROUND);
        g.fill(x + 1, y + 1, x + w - 1, y + 20, Theme.PANEL);
        g.fill(x + 1, y + 20, x + w - 1, y + 21, Theme.BORDER);
        g.text(font, title, x + 8, y + 7, Theme.ACCENT, false);
    }
}
