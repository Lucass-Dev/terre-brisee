package fr.terresbrisees.client;

import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.client.ui.Theme;
import fr.terresbrisees.data.BuildingDefinition;
import fr.terresbrisees.network.Payloads;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public final class MaterialHud {
    private static final int WIDTH = 150;
    private static final int MAX_ROWS = 8;
    public static boolean visible = true;

    private MaterialHud() {}

    private static Component t(String key, Object... args) {
        return Component.translatable("hud.terres_brisees." + key, args);
    }

    public static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.screen != null) {
            return;
        }
        Font font = mc.font;
        if (Placement.active()) {
            drawPlacement(g, font);
            return;
        }
        if (!visible) {
            return;
        }
        // Right side, clear of the minimap and the chat.
        int x = g.guiWidth() - WIDTH - 4;
        int y = g.guiHeight() / 6;
        for (Payloads.SiteView s : ClientState.SITES.values()) {
            BuildingDefinition def = ClientState.building(s.building());
            if (s.completed() || def == null) {
                continue;
            }
            y = drawSite(g, mc, font, def, s, x, y) + 4;
        }
    }

    private static int drawSite(GuiGraphicsExtractor g, Minecraft mc, Font font, BuildingDefinition def,
            Payloads.SiteView s, int x, int y) {
        int rows = Math.min(MAX_ROWS, s.remaining().size());
        boolean more = s.remaining().size() > MAX_ROWS;
        int body = s.ready() ? 24 : rows * 18 + (more ? 11 : 0);
        int h = 30 + body + 3;
        Theme.panel(g, x, y, WIDTH, h, 0xC01C1714);
        String title = Component.translatable("gui.terres_brisees.building_level", Component.translatable(def.name()), s.level()).getString();
        String count = s.done() + "/" + s.total();
        g.text(font, Theme.fit(font, title, WIDTH - font.width(count) - 16), x + 5, y + 5, Theme.ACCENT, false);
        g.text(font, count, x + WIDTH - 5 - font.width(count), y + 5, Theme.TEXT, false);
        Theme.progress(g, x + 5, y + 17, WIDTH - 10, 4, s.done(), s.total());
        int cy = y + 26;
        if (s.ready()) {
            Theme.paragraph(g, font, t("ready"), x + 5, cy, WIDTH - 10, Theme.GOOD);
            return y + h;
        }
        for (int i = 0; i < rows; i++) {
            Payloads.Material m = s.remaining().get(i);
            ItemStack stack = new ItemStack(m.item());
            g.item(stack, x + 4, cy);
            String n = String.valueOf(m.count());
            int nw = font.width(n);
            int have = BuildingManager.count(mc.player.getInventory(), m.item());
            g.text(font, Theme.fit(font, stack.getHoverName().getString(), WIDTH - nw - 34), x + 23, cy + 4, Theme.TEXT, false);
            g.text(font, n, x + WIDTH - 5 - nw, cy + 4, have >= m.count() ? Theme.GOOD : Theme.ACCENT, false);
            cy += 18;
        }
        if (more) {
            g.text(font, t("more", s.remaining().size() - MAX_ROWS), x + 5, cy + 1, Theme.MUTED, false);
        }
        return y + h;
    }

    private static void drawPlacement(GuiGraphicsExtractor g, Font font) {
        BuildingDefinition def = Placement.definition();
        if (def == null) {
            return;
        }
        Component title = t("placing", Component.translatable(def.name()));
        Component help = t("placing_help", TerresBriseesClient.ROTATE.getTranslatedKeyMessage());
        int w = Math.max(font.width(title), font.width(help)) + 16;
        int x = (g.guiWidth() - w) / 2;
        int y = g.guiHeight() - 84;
        Theme.panel(g, x, y, w, 28, 0xC01C1714);
        g.text(font, title, x + (w - font.width(title)) / 2, y + 5, Theme.ACCENT, false);
        g.text(font, help, x + (w - font.width(help)) / 2, y + 16, Theme.TEXT, false);
    }
}
