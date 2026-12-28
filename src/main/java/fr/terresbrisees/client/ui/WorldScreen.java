package fr.terresbrisees.client.ui;

import static fr.terresbrisees.client.ExpansionClient.*;

import com.google.gson.JsonObject;
import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.client.ClientState;
import fr.terresbrisees.data.BuildingDefinition.Cost;
import fr.terresbrisees.data.Expansion;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Seasons, tides, caravans, alliances, village challenges, relics and the epilogue. */
public class WorldScreen extends BaseScreen {
    private enum Tab { WORLD, CARAVAN, ALLIANCES, CHALLENGE, RELICS, EPILOGUE }

    private static Tab last = Tab.WORLD;
    private final Screen parent;
    private int scroll, maxScroll;

    public WorldScreen(Screen parent) {
        super(t("title"));
        this.parent = parent;
        send("", "");
    }

    private static Component t(String key, Object... args) {
        return Component.translatable("gui.terres_brisees.expansion." + key, args);
    }

    private static Component name(Item i) {
        return new ItemStack(i).getHoverName();
    }

    private int count(Item i) {
        return BuildingManager.count(minecraft.player.getInventory(), i);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        scroll = Math.clamp(scroll - (int) Math.signum(sy), 0, maxScroll);
        return true;
    }

    @Override
    protected void draw(GuiGraphicsExtractor g) {
        int w = Math.min(480, width - 16), h = Math.min(290, height - 16);
        int x = (width - w) / 2, y = (height - h) / 2;
        window(g, x, y, w, h);
        button(g, x + w - 64, y + 3, 60, 14, Component.translatable("gui.terres_brisees.completion.back"), true, this::onClose);
        Tab[] tabs = Tab.values();
        int tw = (w - 2) / tabs.length;
        for (int i = 0; i < tabs.length; i++) {
            Tab tb = tabs[i];
            int tx = x + 1 + i * tw;
            tab(g, tx, y + 21, i == tabs.length - 1 ? x + w - 1 - tx : tw, 18, t("tab." + tb.name().toLowerCase(Locale.ROOT)), last == tb, () -> {
                last = tb;
                scroll = 0;
            });
        }
        maxScroll = 0;
        if (!ready()) {
            return;
        }
        int cx = x + 10, cy = y + 48, cw = w - 20, ch = h - 56;
        Expansion d = defs();
        switch (last) {
            case WORLD -> world(g, d, cx, cy, cw, ch);
            case CARAVAN -> caravan(g, cx, cy, cw);
            case ALLIANCES -> alliances(g, d, cx, cy, cw);
            case CHALLENGE -> challenge(g, d, cx, cy, cw);
            case RELICS -> relics(g, d, cx, cy, cw, ch);
            case EPILOGUE -> epilogue(g, d, cx, cy, cw, ch);
        }
    }

    private void world(GuiGraphicsExtractor g, Expansion d, int x, int y, int w, int h) {
        long day = day();
        Expansion.Season s = d.season(day, null);
        Theme.panel(g, x, y, w, 40, Theme.PANEL);
        g.item(new ItemStack(s.harvest()), x + 6, y + 12);
        g.text(font, t("season", Component.translatable(s.name())), x + 28, y + 5, 0xFF000000 | s.color(), false);
        g.text(font, Theme.fit(font, t("harvest", name(s.harvest())).getString() + " · " + t("livestock", name(s.livestock())).getString(), w - 34),
                x + 28, y + 16, Theme.TEXT, false);
        g.text(font, t("season_left", d.seasonLeft(day)), x + 28, y + 27, Theme.MUTED, false);
        int cy = y + 44;
        Theme.panel(g, x, cy, w, 40, Theme.PANEL);
        g.item(new ItemStack(d.fragment()), x + 6, cy + 12);
        String tide = str(view, "tide");
        if (!tide.isEmpty()) {
            g.text(font, t("tide", biome(tide)), x + 28, cy + 5, 0xFFE080FF, false);
            Theme.paragraph(g, font, t("tide_left", num(view, "tide_left")), x + 28, cy + 16, w - 34, Theme.MUTED);
        } else {
            g.text(font, t("tide_none"), x + 28, cy + 8, Theme.TEXT, false);
            g.text(font, bool(view, "tide_open") ? t("tide_next", num(view, "tide_left")) : t("tide_locked"), x + 28, cy + 20, Theme.MUTED, false);
        }
        cy += 46;
        g.text(font, t("biomes"), x, cy, Theme.ACCENT, false);
        cy += 12;
        List<Identifier> biomes = d.biomes();
        int rows = Math.max(1, (y + h - cy) / 12), total = (biomes.size() + 1) / 2;
        maxScroll = Math.max(0, total - rows);
        scroll = Math.clamp(scroll, 0, maxScroll);
        int colW = w / 2;
        String here = str(view, "here");
        for (int r = 0; r < rows; r++) {
            for (int k = 0; k < 2; k++) {
                int i = (scroll + r) * 2 + k;
                if (i >= biomes.size()) {
                    break;
                }
                Identifier b = biomes.get(i);
                Expansion.Season bs = d.season(day, b);
                int bx = x + k * colW, by = cy + r * 12;
                String sn = Component.translatable(bs.name()).getString();
                g.text(font, sn, bx + colW - 8 - font.width(sn), by, 0xFF000000 | bs.color(), false);
                int color = b.toString().equals(tide) ? 0xFFE080FF : b.toString().equals(here) ? Theme.ACCENT : Theme.TEXT;
                g.text(font, Theme.fit(font, biome(b.toString()).getString(), colW - 16 - font.width(sn)), bx, by, color, false);
            }
        }
    }

    private void caravan(GuiGraphicsExtractor g, int x, int y, int w) {
        if (!view.has("caravan")) {
            Theme.paragraph(g, font, t("caravan_none"), x, y, w, Theme.MUTED);
            return;
        }
        JsonObject c = obj(view, "caravan");
        g.text(font, bool(c, "back") ? t("caravan_back") : t("caravan_go", biome(str(c, "biome"))), x, y, Theme.ACCENT, false);
        g.text(font, t("caravan_pos", num(c, "x"), num(c, "z")), x, y + 14, Theme.TEXT, false);
        g.text(font, t("caravan_dest", num(c, "gx"), num(c, "gz")), x, y + 26, Theme.TEXT, false);
        boolean moving = bool(c, "moving");
        g.text(font, t(moving ? "caravan_moving" : "caravan_wait"), x, y + 40, moving ? Theme.GOOD : Theme.BAD, false);
        int cy = Theme.paragraph(g, font, t("caravan_hint"), x, y + 54, w, Theme.MUTED) + 6;
        button(g, x, cy, 160, 16, t("caravan_abandon"), true, () -> send("abandon", ""));
    }

    private void alliances(GuiGraphicsExtractor g, Expansion d, int x, int y, int w) {
        int cy = Theme.paragraph(g, font, t("alliance_hint"), x, y, w, Theme.MUTED) + 4;
        JsonObject trust = obj(view, "trust");
        for (Expansion.Alliance a : d.alliances()) {
            var f = ClientState.activities.factions().get(a.faction());
            int v = num(trust, a.faction().getPath());
            boolean allied = v >= a.trust();
            Theme.panel(g, x, cy, w, 42, Theme.PANEL);
            g.text(font, f == null ? Component.literal(a.faction().getPath()) : Component.translatable(f.name()), x + 6, cy + 5, Theme.ACCENT, false);
            Component st = allied ? t("allied") : t("trust", v, a.trust());
            g.text(font, st, x + w - 6 - font.width(st), cy + 5, allied ? Theme.GOOD : Theme.TEXT, false);
            Theme.progress(g, x + 6, cy + 17, w - 12, 4, Math.min(v, a.trust()), a.trust());
            int lv = ClientState.levelOf(a.building());
            String info = ClientState.name(a.building()).getString() + " : "
                    + (lv > 0 ? Component.translatable("gui.terres_brisees.level_n", lv) : Component.translatable("gui.terres_brisees.workshop.unbuilt")).getString()
                    + " · " + Component.translatable(a.ally()).getString();
            g.text(font, Theme.fit(font, info, w - 12), x + 6, cy + 27, lv > 0 ? Theme.TEXT : Theme.MUTED, false);
            cy += 46;
        }
    }

    private void challenge(GuiGraphicsExtractor g, Expansion d, int x, int y, int w) {
        JsonObject c = obj(view, "challenge");
        if (!bool(c, "open")) {
            g.text(font, t("challenge_locked"), x, y, Theme.MUTED, false);
            return;
        }
        Expansion.Challenge ch = d.challenge(str(c, "id"));
        if (ch == null) {
            g.text(font, t("challenge_none"), x, y, Theme.MUTED, false);
            return;
        }
        g.item(new ItemStack(ch.icon()), x, y);
        g.text(font, Component.translatable(ch.name()), x + 22, y + 4, Theme.ACCENT, false);
        int cy = Theme.paragraph(g, font, Component.translatable(ch.description()), x, y + 22, w, Theme.TEXT) + 4;
        String status = str(c, "status");
        int progress = num(c, "progress");
        Theme.progress(g, x, cy, w, 6, progress, ch.goal());
        cy += 12;
        switch (status) {
            case "ready" -> {
                g.text(font, t("challenge_ready"), x, cy, Theme.MUTED, false);
                cy += 14;
                button(g, x, cy, 140, 16, t("challenge_start"), true, () -> send("challenge", ""));
                cy += 22;
            }
            case "running" -> {
                g.text(font, t("challenge_running", progress, ch.goal()), x, cy, Theme.TEXT, false);
                int left = num(c, "left");
                g.text(font, t("challenge_left", (left / 60) + " min " + (left % 60) + " s"), x, cy + 12, Theme.MUTED, false);
                cy += 26;
                if (ch.item() != null) {
                    g.item(new ItemStack(ch.item()), x, cy);
                    button(g, x + 22, cy, 120, 16, t("challenge_deliver"), count(ch.item()) > 0, () -> send("deliver", ""));
                    cy += 22;
                }
            }
            case "done" -> {
                g.text(font, t("challenge_done"), x, cy, Theme.GOOD, false);
                cy += 14;
            }
            default -> {
                g.text(font, t("challenge_failed"), x, cy, Theme.BAD, false);
                cy += 14;
            }
        }
        StringBuilder r = new StringBuilder();
        for (Cost k : ch.reward()) {
            if (!r.isEmpty()) {
                r.append(", ");
            }
            r.append(k.count()).append(" × ").append(name(k.item()).getString());
        }
        cy = Theme.paragraph(g, font, t("reward", r.toString()), x, cy, w, Theme.MUTED) + 4;
        g.text(font, t("challenge_next", num(c, "next")), x, cy, Theme.MUTED, false);
    }

    private void relics(GuiGraphicsExtractor g, Expansion d, int x, int y, int w, int h) {
        g.text(font, t("relics_count", relics.size(), d.relics().size()), x, y, Theme.ACCENT, false);
        int cy = y + 12, rh = 24;
        int rows = Math.max(1, (h - 12) / rh);
        maxScroll = Math.max(0, d.relics().size() - rows);
        scroll = Math.clamp(scroll, 0, maxScroll);
        for (int i = 0; i < rows && scroll + i < d.relics().size(); i++) {
            Expansion.Relic r = d.relics().get(scroll + i);
            int ry = cy + i * rh;
            boolean in = relics.contains(r.id());
            boolean held = count(r.item()) > 0 || minecraft.player.hasInfiniteMaterials();
            g.fill(x, ry, x + w, ry + rh - 2, Theme.PANEL);
            g.item(new ItemStack(r.item()), x + 3, ry + 3);
            int tw = w - 110;
            g.text(font, Theme.fit(font, name(r.item()).getString() + " · " + ClientState.name(r.building()).getString(), tw), x + 23, ry + 2,
                    in ? Theme.GOOD : Theme.TEXT, false);
            g.text(font, Theme.fit(font, Component.translatable(r.effect()).getString(), tw), x + 23, ry + 12, Theme.MUTED, false);
            if (hovered(x, ry, w - 80, rh - 2)) {
                g.setTooltipForNextFrame(font, font.split(Component.translatable(r.effect()), 220), mouseX, mouseY);
            }
            if (in) {
                button(g, x + w - 76, ry + 3, 72, 16, t("relic_installed"), false, () -> {});
            } else if (held) {
                button(g, x + w - 76, ry + 3, 72, 16, t("relic_install"), true, () -> send("relic", r.id()));
            } else {
                button(g, x + w - 76, ry + 3, 72, 16, t("relic_missing"), false, () -> {});
            }
        }
    }

    private void epilogue(GuiGraphicsExtractor g, Expansion d, int x, int y, int w, int h) {
        if (!bool(view, "epilogue")) {
            Theme.paragraph(g, font, t("epilogue_locked"), x, y, w, Theme.MUTED);
            return;
        }
        List<Expansion.Milestone> list = d.milestones().stream().filter(m -> m.part().equals("epilogue")).toList();
        long done = list.stream().filter(m -> milestones.contains(m.id())).count();
        int cy = Theme.paragraph(g, font, t("epilogue_open"), x, y, w, Theme.TEXT) + 2;
        g.text(font, t("epilogue_count", done, list.size()), x, cy, Theme.ACCENT, false);
        cy += 12;
        int rows = Math.max(1, (y + h - cy) / 11), total = (list.size() + 1) / 2;
        maxScroll = Math.max(0, total - rows);
        scroll = Math.clamp(scroll, 0, maxScroll);
        for (int r = 0; r < rows; r++) {
            for (int k = 0; k < 2; k++) {
                int i = (scroll + r) * 2 + k;
                if (i >= list.size()) {
                    break;
                }
                Expansion.Milestone m = list.get(i);
                boolean ok = milestones.contains(m.id());
                g.text(font, Theme.fit(font, (ok ? "✔ " : "• ") + Component.translatable(m.name()).getString(), w / 2 - 6), x + k * (w / 2),
                        cy + r * 11, ok ? Theme.GOOD : Theme.MUTED, false);
            }
        }
    }
}
