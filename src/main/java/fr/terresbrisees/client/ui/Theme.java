package fr.terresbrisees.client.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** Shared look of every Terres brisées screen and HUD panel. */
public final class Theme {
    public static final int BACKGROUND = 0xF01C1714;
    public static final int PANEL = 0xFF2A221C;
    public static final int PANEL_LIGHT = 0xFF3A2F26;
    public static final int BORDER = 0xFF8A6A3E;
    public static final int ACCENT = 0xFFE8C060;
    public static final int TEXT = 0xFFEDE3D0;
    public static final int MUTED = 0xFFA89A86;
    public static final int GOOD = 0xFF8FD18A;
    public static final int BAD = 0xFFE07A6A;
    public static final int DISABLED = 0xFF5E544A;

    private Theme() {}

    public static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h, int fill) {
        g.fill(x, y, x + w, y + h, fill);
        g.outline(x, y, w, h, BORDER);
    }

    public static void progress(GuiGraphicsExtractor g, int x, int y, int w, int h, int done, int total) {
        g.fill(x, y, x + w, y + h, 0xFF120E0C);
        int filled = total <= 0 ? 0 : (int) ((long) w * done / total);
        g.fill(x, y, x + filled, y + h, done >= total ? GOOD : ACCENT);
    }

    /** Draws wrapped text and returns the y coordinate below it. */
    public static int paragraph(GuiGraphicsExtractor g, Font font, Component text, int x, int y, int w, int color) {
        for (FormattedCharSequence line : font.split(text, w)) {
            g.text(font, line, x, y, color, false);
            y += font.lineHeight + 2;
        }
        return y;
    }

    public static String fit(Font font, String s, int w) {
        if (font.width(s) <= w) {
            return s;
        }
        return font.plainSubstrByWidth(s, Math.max(0, w - font.width("…"))) + "…";
    }
}
