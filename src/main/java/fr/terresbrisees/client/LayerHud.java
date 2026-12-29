package fr.terresbrisees.client;

import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.client.ui.Theme;
import fr.terresbrisees.data.BuildingDefinition;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Homemade panel shown while the player walks a placed schematic layer by layer. */
public final class LayerHud {
    private static final int WIDTH = 188;
    private static final int MAX_ROWS = 6;

    private LayerHud() {}

    private static Component t(String key, Object... args) {
        return Component.translatable("hud.terres_brisees." + key, args);
    }

    public static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (!LayerBrowse.active() || mc.player == null || mc.options.hideGui || mc.screen != null || Placement.active()) {
            return;
        }
        LayerBrowse.View view = LayerBrowse.view();
        if (view == null) {
            return;
        }
        Font font = mc.font;
        BuildingDefinition def = ClientState.building(view.building());
        if (def == null) {
            return;
        }
        int x = 4;
        int y = g.guiHeight() / 6;
        if (!view.loaded()) {
            int h = 36;
            Theme.panel(g, x, y, WIDTH, h, 0xC01C1714);
            g.text(font, t("layer_title"), x + 5, y + 5, Theme.ACCENT, false);
            Theme.paragraph(g, font, t("layer_loading"), x + 5, y + 18, WIDTH - 10, Theme.MUTED);
            return;
        }
        List<LayerBrowse.Material> remaining = view.remaining();
        int rows = Math.min(MAX_ROWS, remaining.size());
        boolean more = remaining.size() > MAX_ROWS;
        Component help = t("layer_help", TerresBriseesClient.LAYER_MODE.getTranslatedKeyMessage(),
                TerresBriseesClient.LAYER_UP.getTranslatedKeyMessage(),
                TerresBriseesClient.LAYER_DOWN.getTranslatedKeyMessage());
        int helpH = font.split(help, WIDTH - 10).size() * (font.lineHeight + 2);
        int body = 52 + (view.wrong() > 0 ? 11 : 0) + (view.missing() == 0 ? 12 : rows * 18 + (more ? 11 : 0)) + helpH;
        int h = 28 + body;
        Theme.panel(g, x, y, WIDTH, h, 0xC01C1714);
        g.text(font, t("layer_title"), x + 5, y + 5, Theme.ACCENT, false);
        String title = Component.translatable("gui.terres_brisees.building_level", Component.translatable(def.name()), view.level()).getString();
        g.text(font, Theme.fit(font, title, WIDTH - 10), x + 5, y + 16, Theme.TEXT, false);
        int cy = y + 30;
        g.text(font, t("layer_index", view.index(), view.layers(), view.worldY()), x + 5, cy, Theme.ACCENT, false);
        cy += 12;
        Component here = view.onLayer() ? t("layer_here") : t("layer_elsewhere", view.playerY());
        g.text(font, here, x + 5, cy, view.onLayer() ? Theme.GOOD : Theme.MUTED, false);
        cy += 12;
        String count = view.done() + "/" + view.total();
        g.text(font, t("layer_progress", view.done(), view.total()), x + 5, cy, Theme.TEXT, false);
        g.text(font, count, x + WIDTH - 5 - font.width(count), cy, Theme.TEXT, false);
        cy += 11;
        Theme.progress(g, x + 5, cy, WIDTH - 10, 4, view.done(), view.total());
        cy += 8;
        if (view.wrong() > 0) {
            g.text(font, t("layer_wrong", view.wrong()), x + 5, cy, Theme.BAD, false);
            cy += 11;
        }
        if (view.missing() == 0) {
            Theme.paragraph(g, font, t("layer_complete"), x + 5, cy, WIDTH - 10, Theme.GOOD);
            cy += 12;
        } else {
            g.text(font, t("layer_missing", view.missing()), x + 5, cy, Theme.ACCENT, false);
            cy += 12;
            for (int i = 0; i < rows; i++) {
                LayerBrowse.Material m = remaining.get(i);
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
                g.text(font, t("more", remaining.size() - MAX_ROWS), x + 5, cy + 1, Theme.MUTED, false);
                cy += 11;
            }
        }
        Theme.paragraph(g, font, help, x + 5, cy, WIDTH - 10, Theme.MUTED);
    }
}
