package fr.terresbrisees.client;

import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.client.ui.Theme;
import fr.terresbrisees.data.BuildingDefinition;
import fr.terresbrisees.data.MoveCost;
import fr.terresbrisees.network.Payloads;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

public final class MaterialHud {
    private static final int WIDTH = 160;
    private static final int MAX_ROWS = 8;

    private MaterialHud() {}

    private static Component t(String key, Object... args) {
        return Component.translatable("hud.terres_brisees." + key, args);
    }

    public static List<Identifier> activeSites() {
        List<Identifier> out = new ArrayList<>();
        for (Payloads.SiteView s : ClientState.SITES.values()) {
            if (!s.completed() && ClientState.building(s.building()) != null) {
                out.add(s.building());
            }
        }
        return out;
    }

    public static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.screen != null) {
            return;
        }
        Font font = mc.font;
        if (Placement.active()) {
            drawPlacement(g, mc, font);
            return;
        }
        if (!HudPreferences.visible()) {
            return;
        }
        // Right side, clear of the minimap and the chat.
        int x = g.guiWidth() - WIDTH - 4;
        int y = g.guiHeight() / 6;
        List<Identifier> active = activeSites();
        List<Payloads.SiteView> shown = new ArrayList<>();
        for (Identifier id : active) {
            Payloads.SiteView s = ClientState.SITES.get(id);
            if (HudPreferences.follows(id) || s.vote() != null) {
                shown.add(s);
            }
        }
        if (!ClientState.refunds.isEmpty()) {
            y = notice(g, font, t("refunds"), x, y, Theme.ACCENT) + 4;
        }
        if (active.size() > 1) {
            y = notice(g, font, t("follow", TerresBriseesClient.NEXT_SITE.getTranslatedKeyMessage(), shown.size(), active.size()),
                    x, y, Theme.MUTED) + 4;
        }
        if (shown.isEmpty()) {
            return;
        }
        int available = g.guiHeight() - y - 44;
        int perSite = available / shown.size();
        int maxRows = Math.clamp((perSite - 48) / 18, 1, MAX_ROWS);
        for (Payloads.SiteView s : shown) {
            y = drawSite(g, mc, font, ClientState.building(s.building()), s, x, y, maxRows) + 4;
        }
    }

    private static int notice(GuiGraphicsExtractor g, Font font, Component text, int x, int y, int color) {
        int lines = font.split(text, WIDTH - 10).size();
        int h = lines * (font.lineHeight + 2) + 6;
        Theme.panel(g, x, y, WIDTH, h, 0xC01C1714);
        Theme.paragraph(g, font, text, x + 5, y + 4, WIDTH - 10, color);
        return y + h;
    }

    private static int drawSite(GuiGraphicsExtractor g, Minecraft mc, Font font, BuildingDefinition def,
            Payloads.SiteView s, int x, int y, int maxRows) {
        int rows = Math.min(maxRows, s.remaining().size());
        boolean more = s.remaining().size() > maxRows;
        int body = s.ready() ? 24 : rows * 18 + (more ? 11 : 0) + (s.removals() > 0 ? 11 : 0);
        int voteH = s.vote() == null ? 0 : 24;
        int h = 30 + body + voteH + 3;
        Theme.panel(g, x, y, WIDTH, h, 0xC01C1714);
        String title = Component.translatable("gui.terres_brisees.building_level", Component.translatable(def.name()), s.level()).getString();
        String count = s.done() + "/" + s.total();
        g.text(font, Theme.fit(font, title, WIDTH - font.width(count) - 16), x + 5, y + 5, Theme.ACCENT, false);
        g.text(font, count, x + WIDTH - 5 - font.width(count), y + 5, Theme.TEXT, false);
        Theme.progress(g, x + 5, y + 17, WIDTH - 10, 4, s.done(), s.total());
        int cy = y + 26;
        if (s.vote() != null) {
            Payloads.VoteView v = s.vote();
            Theme.paragraph(g, font, t("vote", v.yes(), v.needed(), v.secondsLeft()), x + 5, cy, WIDTH - 10, Theme.BAD);
            cy += voteH;
        }
        if (s.ready()) {
            Theme.paragraph(g, font, t("ready"), x + 5, cy, WIDTH - 10, Theme.GOOD);
            return y + h;
        }
        if (s.removals() > 0) {
            g.text(font, t("removals", s.removals()), x + 5, cy + 1, Theme.BAD, false);
            cy += 11;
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
            g.text(font, t("more", s.remaining().size() - maxRows), x + 5, cy + 1, Theme.MUTED, false);
        }
        return y + h;
    }

    private static void drawPlacement(GuiGraphicsExtractor g, Minecraft mc, Font font) {
        BuildingDefinition def = Placement.definition();
        if (def == null) {
            return;
        }
        Component title;
        int color = Theme.ACCENT;
        if (Placement.moving()) {
            MoveCost cost = ClientState.content.moveCost();
            int price = Placement.movePrice();
            title = t("moving", Component.translatable(def.name()), price, new ItemStack(cost.item()).getHoverName());
            if (price > 0 && !mc.player.hasInfiniteMaterials() && BuildingManager.count(mc.player.getInventory(), cost.item()) < price) {
                color = Theme.BAD;
            }
        } else {
            title = def.monument() != null
                    ? t("placing_monument", Component.translatable(def.name()), def.footprint().getX(), def.footprint().getZ())
                    : t("placing", Component.translatable(def.name()));
        }
        Component help = t("placing_help", TerresBriseesClient.ROTATE.getTranslatedKeyMessage());
        int w = Math.max(font.width(title), font.width(help)) + 16;
        int x = (g.guiWidth() - w) / 2;
        int y = g.guiHeight() - 84;
        Theme.panel(g, x, y, w, 28, 0xC01C1714);
        g.text(font, title, x + (w - font.width(title)) / 2, y + 5, color, false);
        g.text(font, help, x + (w - font.width(help)) / 2, y + 16, Theme.TEXT, false);
    }
}
