package fr.terresbrisees.client.ui;

import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.client.ClientState;
import fr.terresbrisees.client.Placement;
import fr.terresbrisees.data.BookPage;
import fr.terresbrisees.data.BuildingDefinition;
import fr.terresbrisees.network.Payloads;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

public class BookScreen extends BaseScreen {
    private enum Tab { STORY, BUILDINGS }

    private static Tab lastTab = Tab.STORY;
    private static int lastPage;

    private Tab tab = lastTab;
    private int page = lastPage;
    private Identifier selected;
    private int scroll;
    private int maxScroll;

    public BookScreen() {
        super(Component.translatable("item.terres_brisees.livre_aventure"));
    }

    private static Component t(String key, Object... args) {
        return Component.translatable("gui.terres_brisees." + key, args);
    }

    @Override
    protected void draw(GuiGraphicsExtractor g) {
        int w = Math.min(420, width - 16);
        int h = Math.min(250, height - 16);
        int x = (width - w) / 2;
        int y = (height - h) / 2;
        window(g, x, y, w, h);
        int tw = (w - 2) / 2;
        tab(g, x + 1, y + 21, tw, 18, t("tab.story"), tab == Tab.STORY, () -> select(Tab.STORY));
        tab(g, x + 1 + tw, y + 21, w - 2 - tw, 18, t("tab.buildings"), tab == Tab.BUILDINGS, () -> select(Tab.BUILDINGS));
        int cx = x + 10, cy = y + 48, cw = w - 20, ch = h - 56;
        if (tab == Tab.STORY) {
            drawStory(g, cx, cy, cw, ch);
        } else {
            drawBuildings(g, cx, cy, cw, ch);
        }
    }

    private void select(Tab next) {
        tab = next;
        lastTab = next;
        scroll = 0;
    }

    private List<BookPage> pages() {
        List<BookPage> out = new ArrayList<>();
        for (BookPage p : ClientState.content.pages()) {
            if (p.requiredBuilding() != null) {
                Payloads.SiteView s = ClientState.SITES.get(p.requiredBuilding());
                if (s == null || !s.completed() || s.level() < p.requiredLevel()) {
                    continue;
                }
            }
            out.add(p);
        }
        return out;
    }

    private void drawStory(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        List<BookPage> pages = pages();
        if (pages.isEmpty()) {
            g.text(font, t("empty_book"), x, y, Theme.MUTED, false);
            return;
        }
        page = Math.clamp(page, 0, pages.size() - 1);
        BookPage p = pages.get(page);
        g.text(font, Component.translatable(p.title()), x, y, Theme.ACCENT, false);
        Theme.paragraph(g, font, Component.translatable(p.text()), x, y + 16, w, Theme.TEXT);
        int by = y + h - 18;
        button(g, x, by, 70, 18, t("previous"), page > 0, () -> turn(-1));
        String counter = (page + 1) + " / " + pages.size();
        g.text(font, counter, x + (w - font.width(counter)) / 2, by + 5, Theme.MUTED, false);
        if (page < pages.size() - 1) {
            button(g, x + w - 70, by, 70, 18, t("next"), true, () -> turn(1));
        } else {
            button(g, x + w - 110, by, 110, 18, t("see_buildings"), true, () -> select(Tab.BUILDINGS));
        }
    }

    private void turn(int d) {
        page += d;
        lastPage = page;
    }

    private void drawBuildings(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        List<BuildingDefinition> list = ClientState.content.buildings().values().stream()
                .filter(d -> d.first().unlockedAtStart() || ClientState.SITES.containsKey(d.id())).toList();
        if (list.isEmpty()) {
            g.text(font, t("no_buildings"), x, y, Theme.MUTED, false);
            return;
        }
        BuildingDefinition def = list.stream().filter(d -> d.id().equals(selected)).findFirst().orElse(list.getFirst());
        selected = def.id();

        int lw = 96;
        int ly = y;
        for (BuildingDefinition d : list) {
            boolean sel = d.id().equals(selected);
            g.fill(x, ly, x + lw, ly + 26, sel ? Theme.PANEL_LIGHT : Theme.PANEL);
            if (sel) {
                g.fill(x, ly, x + 2, ly + 26, Theme.ACCENT);
            }
            g.text(font, Theme.fit(font, Component.translatable(d.name()).getString(), lw - 10), x + 6, ly + 4, Theme.TEXT, false);
            Payloads.SiteView s = ClientState.SITES.get(d.id());
            g.text(font, Theme.fit(font, status(s).getString(), lw - 10), x + 6, ly + 15, statusColor(s), false);
            clickable(x, ly, lw, 26, () -> {
                selected = d.id();
                scroll = 0;
            });
            ly += 28;
        }

        int dx = x + lw + 10, dw = w - lw - 10;
        Payloads.SiteView site = ClientState.SITES.get(def.id());
        BuildingDefinition.Level lv = site == null ? def.first() : def.level(site.level());
        if (lv == null) {
            lv = def.first();
        }
        g.text(font, t("building_level", Component.translatable(def.name()), lv.level()), dx, y, Theme.ACCENT, false);
        int cy = Theme.paragraph(g, font, Component.translatable(def.description()), dx, y + 13, dw, Theme.MUTED) + 4;

        if (site != null) {
            g.text(font, t("placed_by", site.placerName(), site.origin().toShortString()), dx, cy, Theme.TEXT, false);
            cy += 12;
            if (!site.completed()) {
                Theme.progress(g, dx, cy, dw - 60, 6, site.done(), site.total());
                g.text(font, site.done() + "/" + site.total(), dx + dw - 54, cy - 1, Theme.TEXT, false);
                cy += 12;
            }
        }

        int actionY = y + h - 18;
        if (site == null || !site.completed()) {
            List<Payloads.Material> materials = site == null
                    ? lv.schematic().materials().entrySet().stream()
                            .map(e -> new Payloads.Material(e.getKey(), e.getValue()))
                            .sorted(Comparator.comparingInt(Payloads.Material::count).reversed()).toList()
                    : site.remaining();
            int costH = lv.cost().isEmpty() ? 0 : 12 + lv.cost().size() * 18;
            int listBottom = actionY - 6 - costH;
            g.text(font, t(site == null ? "materials" : "remaining"), dx, cy, Theme.ACCENT, false);
            cy += 12;
            if (materials.isEmpty()) {
                g.text(font, t("all_placed"), dx, cy, Theme.GOOD, false);
            } else {
                drawMaterials(g, materials, dx, cy, dw, listBottom - cy);
            }
            if (!lv.cost().isEmpty()) {
                int ky = listBottom + 2;
                g.text(font, t("validation_cost"), dx, ky, Theme.ACCENT, false);
                ky += 11;
                for (BuildingDefinition.Cost c : lv.cost()) {
                    ItemStack stack = new ItemStack(c.item());
                    g.item(stack, dx, ky);
                    int have = BuildingManager.count(minecraft.player.getInventory(), c.item());
                    boolean ok = have >= c.count() || minecraft.player.hasInfiniteMaterials();
                    g.text(font, Theme.fit(font, c.count() + " × " + stack.getHoverName().getString(), dw - 20),
                            dx + 20, ky + 4, ok ? Theme.GOOD : Theme.BAD, false);
                    ky += 18;
                }
            }
        } else {
            Theme.paragraph(g, font, t(site.unlocked() ? "unlocked_info" : "locked_info"), dx, cy, dw, Theme.TEXT);
        }

        Identifier id = def.id();
        if (site == null) {
            button(g, dx, actionY, dw, 18, t("place"), true, () -> startPlacement(id));
        } else if (!site.completed()) {
            boolean movable = !site.started() && site.placer().equals(minecraft.player.getUUID());
            int vw = movable ? (dw - 6) / 2 : dw;
            if (movable) {
                button(g, dx, actionY, vw, 18, t("move"), true, () -> startPlacement(id));
            }
            BuildingDefinition.Level level = lv;
            button(g, dx + dw - vw, actionY, vw, 18, t("validate"), site.ready(), () -> confirm(def, level));
        }
    }

    private void drawMaterials(GuiGraphicsExtractor g, List<Payloads.Material> materials, int x, int y, int w, int h) {
        int rows = Math.max(1, h / 18);
        int perRow = 2;
        int totalRows = (materials.size() + perRow - 1) / perRow;
        maxScroll = Math.max(0, totalRows - rows);
        scroll = Math.clamp(scroll, 0, maxScroll);
        int colW = (w - 4) / perRow;
        if (maxScroll > 0) {
            int track = rows * 18;
            int thumb = Math.max(8, track * rows / totalRows);
            int ty = y + (track - thumb) * scroll / maxScroll;
            g.fill(x + w - 2, y, x + w, y + track, Theme.PANEL);
            g.fill(x + w - 2, ty, x + w, ty + thumb, Theme.BORDER);
        }
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < perRow; c++) {
                int i = (scroll + r) * perRow + c;
                if (i >= materials.size()) {
                    return;
                }
                Payloads.Material m = materials.get(i);
                ItemStack stack = new ItemStack(m.item());
                int mx = x + c * colW, my = y + r * 18;
                g.item(stack, mx, my);
                g.text(font, Theme.fit(font, m.count() + " × " + stack.getHoverName().getString(), colW - 22), mx + 18, my + 4, Theme.TEXT, false);
                if (hovered(mx, my, colW, 18)) {
                    g.setTooltipForNextFrame(font, stack.getHoverName(), mouseX, mouseY);
                }
            }
        }
    }

    private void startPlacement(Identifier id) {
        minecraft.setScreen(null);
        Placement.start(id);
    }

    private void confirm(BuildingDefinition def, BuildingDefinition.Level lv) {
        MutableComponent msg = Component.translatable("gui.terres_brisees.confirm_validate", Component.translatable(def.name()));
        if (!lv.cost().isEmpty()) {
            MutableComponent costs = Component.empty();
            for (int i = 0; i < lv.cost().size(); i++) {
                BuildingDefinition.Cost c = lv.cost().get(i);
                if (i > 0) {
                    costs.append(", ");
                }
                costs.append(c.count() + " × ").append(new ItemStack(c.item()).getHoverName());
            }
            msg.append("\n\n").append(t("confirm_cost", costs));
        }
        minecraft.setScreen(new ConfirmScreen(this, t("confirm_title"), msg, t("confirm"),
                () -> ClientPacketDistributor.sendToServer(new Payloads.Validate(def.id()))));
    }

    private static Component status(Payloads.SiteView s) {
        if (s == null) {
            return t("status.available");
        }
        if (s.completed()) {
            return t(s.unlocked() ? "status.unlocked" : "status.completed");
        }
        return t(s.ready() ? "status.ready" : "status.in_progress");
    }

    private static int statusColor(Payloads.SiteView s) {
        if (s == null) {
            return Theme.MUTED;
        }
        return s.completed() || s.ready() ? Theme.GOOD : Theme.ACCENT;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        scroll = Math.clamp(scroll - (int) Math.signum(sy), 0, maxScroll);
        return true;
    }
}
