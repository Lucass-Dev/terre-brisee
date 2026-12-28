package fr.terresbrisees.client.ui;

import static fr.terresbrisees.client.ExpansionClient.array;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import fr.terresbrisees.client.ClientState;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** A drawn map of the visited structures and the chests still closed. */
public class MapScreen extends BaseScreen {
    private record Mark(Component name, int x, int z, int color, int size) {}

    private final List<Mark> marks = new ArrayList<>();
    private final int structures, chests;
    private int range = 512;

    public MapScreen(JsonObject v, boolean star) {
        super(t(star ? "map_star" : "map"));
        JsonArray s = array(v, "structures"), c = array(v, "chests");
        structures = s.size();
        chests = c.size();
        add(array(v, "dungeons"), 0xFF9A3CC0, 3);
        add(s, 0xFF7A4A20, 3);
        add(c, 0xFFE0A020, 2);
        add(array(v, "village"), 0xFF3C8A40, 4);
    }

    private static Component t(String key, Object... args) {
        return Component.translatable("gui.terres_brisees.expansion." + key, args);
    }

    private void add(JsonArray list, int color, int size) {
        for (JsonElement e : list) {
            JsonArray a = e.getAsJsonArray();
            String k = a.get(0).getAsString();
            Component name;
            int col = color;
            if (k.startsWith("donjon:")) {
                var sd = ClientState.content.shards().get(Identifier.parse(k.substring(7)));
                name = sd == null ? t("map_dungeon") : Component.translatable(sd.dungeon().name());
                col = 0xFF9A3CC0;
            } else if (k.equals("chest")) {
                name = t("map_chest");
            } else if (k.equals("village")) {
                name = t("map_village");
            } else {
                name = Component.translatable("expansion.terres_brisees.structure." + k);
            }
            marks.add(new Mark(name, a.get(1).getAsInt(), a.get(2).getAsInt(), col, size));
        }
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        zoom(sy > 0 ? -1 : 1);
        return true;
    }

    private void zoom(int dir) {
        range = Math.clamp(dir > 0 ? range * 2 : range / 2, 64, 8192);
    }

    @Override
    protected void draw(GuiGraphicsExtractor g) {
        int w = Math.min(480, width - 16), h = Math.min(290, height - 16);
        int x = (width - w) / 2, y = (height - h) / 2;
        window(g, x, y, w, h);
        button(g, x + w - 64, y + 3, 60, 14, Component.translatable("gui.terres_brisees.completion.back"), true, this::onClose);
        int size = h - 36;
        int mx = x + 8, my = y + 28;
        g.fill(mx, my, mx + size, my + size, 0xFFE6D3A8);
        g.outline(mx, my, size, size, 0xFF6A4A2A);
        for (int i = 1; i < 8; i++) {
            int o = size * i / 8;
            g.fill(mx + o, my + 1, mx + o + 1, my + size - 1, 0x20000000);
            g.fill(mx + 1, my + o, mx + size - 1, my + o + 1, 0x20000000);
        }
        g.text(font, "N", mx + size / 2 - 2, my + 3, 0xFF6A4A2A, false);
        double px = minecraft.player.getX(), pz = minecraft.player.getZ();
        Mark hover = null;
        for (Mark m : marks) {
            int sx = mx + size / 2 + (int) ((m.x() - px) * size / 2 / range);
            int sy = my + size / 2 + (int) ((m.z() - pz) * size / 2 / range);
            if (sx < mx + 3 || sy < my + 3 || sx > mx + size - 3 || sy > my + size - 3) {
                continue;
            }
            int r = m.size();
            g.fill(sx - r, sy - r, sx + r, sy + r, m.color());
            g.outline(sx - r, sy - r, r * 2, r * 2, 0xFF2A1A10);
            if (hovered(sx - 4, sy - 4, 8, 8)) {
                hover = m;
            }
        }
        int cx = mx + size / 2, cy = my + size / 2;
        g.outline(cx - 5, cy - 5, 10, 10, 0xFFC03030);
        if (hover != null) {
            g.setTooltipForNextFrame(font, hover.name().copy().append(" (X " + hover.x() + ", Z " + hover.z() + ")"), mouseX, mouseY);
        }
        int lx = mx + size + 10, lw = x + w - 8 - lx, ly = my;
        ly = Theme.paragraph(g, font, t("map_structures", structures), lx, ly, lw, Theme.TEXT) + 2;
        ly = Theme.paragraph(g, font, t("map_chests", chests), lx, ly, lw, Theme.TEXT) + 6;
        if (structures == 0) {
            ly = Theme.paragraph(g, font, t("map_empty"), lx, ly, lw, Theme.MUTED) + 6;
        }
        ly = legend(g, lx, ly, 0xFFC03030, t("map_you"));
        ly = legend(g, lx, ly, 0xFF7A4A20, t("map_structure"));
        ly = legend(g, lx, ly, 0xFFE0A020, t("map_chest"));
        ly = legend(g, lx, ly, 0xFF9A3CC0, t("map_dungeon"));
        ly = legend(g, lx, ly, 0xFF3C8A40, t("map_village"));
        button(g, lx, ly + 6, 20, 16, t("map_zoom_in"), range > 64, () -> zoom(-1));
        button(g, lx + 24, ly + 6, 20, 16, t("map_zoom_out"), range < 8192, () -> zoom(1));
        g.text(font, range + " m", lx + 50, ly + 10, Theme.MUTED, false);
    }

    private int legend(GuiGraphicsExtractor g, int x, int y, int color, Component label) {
        g.fill(x, y + 1, x + 6, y + 7, color);
        g.text(font, label, x + 10, y, Theme.TEXT, false);
        return y + 12;
    }
}
