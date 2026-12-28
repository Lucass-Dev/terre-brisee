package fr.terresbrisees.client.ui;

import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.client.ClientState;
import fr.terresbrisees.client.HudPreferences;
import fr.terresbrisees.client.Placement;
import fr.terresbrisees.data.BookPage;
import fr.terresbrisees.data.BuildingDefinition;
import fr.terresbrisees.data.Schematic;
import fr.terresbrisees.data.StorageDefinition;
import fr.terresbrisees.network.Payloads;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

public class BookScreen extends BaseScreen {
    private enum Tab { STORY, BUILDINGS, STORAGE }

    private static Tab lastTab = Tab.STORY;
    private static int lastPage;

    private Tab tab = lastTab;
    private int page = lastPage;
    private Identifier selected;
    private int scroll;
    private int maxScroll;

    public BookScreen() {
        super(Component.translatable("item.terres_brisees.livre_aventure"));
        if (!ClientState.refunds.isEmpty()) {
            tab = Tab.STORAGE;
        } else if (ClientState.SITES.values().stream().anyMatch(s -> s.vote() != null)) {
            tab = Tab.BUILDINGS;
            selected = ClientState.SITES.values().stream().filter(s -> s.vote() != null).findFirst().get().building();
        }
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
        int tw = (w - 2) / 3;
        tab(g, x + 1, y + 21, tw, 18, t("tab.story"), tab == Tab.STORY, () -> select(Tab.STORY));
        tab(g, x + 1 + tw, y + 21, tw, 18, t("tab.buildings"), tab == Tab.BUILDINGS, () -> select(Tab.BUILDINGS));
        Component storageLabel = ClientState.refunds.isEmpty() ? t("tab.storage") : t("tab.storage_pending", ClientState.refunds.size());
        tab(g, x + 1 + 2 * tw, y + 21, w - 2 - 2 * tw, 18, storageLabel, tab == Tab.STORAGE, () -> select(Tab.STORAGE));
        int cx = x + 10, cy = y + 48, cw = w - 20, ch = h - 56;
        switch (tab) {
            case STORY -> drawStory(g, cx, cy, cw, ch);
            case BUILDINGS -> drawBuildings(g, cx, cy, cw, ch);
            case STORAGE -> drawStorage(g, cx, cy, cw, ch);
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
                if (s == null || s.effectiveLevel() < p.requiredLevel()) {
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
                .filter(d -> ClientState.available(d) || ClientState.SITES.containsKey(d.id()))
                .sorted(Comparator.comparing((BuildingDefinition d) -> !d.first().unlockedAtStart())).toList();
        if (list.isEmpty()) {
            g.text(font, t("no_buildings"), x, y, Theme.MUTED, false);
            return;
        }
        BuildingDefinition def = list.stream().filter(d -> d.id().equals(selected)).findFirst().orElse(list.getFirst());
        selected = def.id();

        int lw = 108;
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
        Identifier id = def.id();
        g.text(font, t("building_level", Component.translatable(def.name()), lv.level()), dx, y, Theme.ACCENT, false);
        if (site != null && !site.completed()) {
            boolean follow = HudPreferences.follows(id);
            button(g, dx + dw - 78, y - 3, 78, 13, t(follow ? "following" : "not_following"), true, () -> HudPreferences.toggle(id));
        }
        int cy = y + 13;
        if (site == null) {
            cy = Theme.paragraph(g, font, Component.translatable(def.description()), dx, cy, dw, Theme.MUTED) + 4;
        } else {
            g.text(font, Theme.fit(font, t("placed_by", site.placerName(), site.origin().toShortString()).getString(), dw), dx, cy, Theme.TEXT, false);
            cy += 12;
        }

        int actionY = y + h - 18;
        if (site != null && site.completed()) {
            drawCompleted(g, def, site, lv, dx, cy, dw, actionY);
            return;
        }

        if (site != null) {
            Theme.progress(g, dx, cy, dw - 60, 6, site.done(), site.total());
            g.text(font, site.done() + "/" + site.total(), dx + dw - 54, cy - 1, Theme.TEXT, false);
            cy += 11;
            if (site.previousLevel() > 0) {
                g.text(font, t("upgrading_from", site.previousLevel()), dx, cy, Theme.MUTED, false);
                cy += 11;
            }
            String who = site.contributors().isEmpty() ? t("nobody").getString()
                    : site.contributors().stream().map(c -> c.name() + " (" + c.blocks() + ")").collect(Collectors.joining(", "));
            g.text(font, Theme.fit(font, t("contributors", who).getString(), dw), dx, cy, Theme.MUTED, false);
            cy += 11;
            if (site.removals() > 0) {
                g.text(font, Component.translatable("hud.terres_brisees.removals", site.removals()), dx, cy, Theme.BAD, false);
                cy += 11;
            }
        } else {
            cy = drawRequirements(g, lv, dx, cy, dw);
        }

        int bottom = actionY;
        if (site != null && site.vote() != null) {
            bottom -= 34;
            drawVote(g, site, dx, bottom, dw);
        }
        List<Payloads.Material> materials = site == null ? sorted(lv.schematic().materials()) : site.remaining();
        drawPlan(g, t(site == null ? "materials" : "remaining"), materials, lv, dx, cy, dw, bottom);

        if (site == null) {
            boolean ok = lv.requires().stream().allMatch(ClientState::met);
            button(g, dx, actionY, dw, 18, t("place"), ok, () -> startPlacement(id, false));
            return;
        }
        boolean movable = !site.started() && site.previousLevel() == 0 && site.placer().equals(minecraft.player.getUUID());
        int n = movable ? 3 : 2;
        int bw = (dw - 4 * (n - 1)) / n;
        int bx = dx;
        if (movable) {
            button(g, bx, actionY, bw, 18, t("move"), true, () -> startPlacement(id, false));
            bx += bw + 4;
        }
        button(g, bx, actionY, bw, 18, t("cancel_site"), site.vote() == null, () -> confirmCancel(def, site));
        BuildingDefinition.Level level = lv;
        button(g, bx + bw + 4, actionY, dx + dw - (bx + bw + 4), 18, t("validate"), site.ready(), () -> confirm(def, level));
    }

    private void drawCompleted(GuiGraphicsExtractor g, BuildingDefinition def, Payloads.SiteView site,
            BuildingDefinition.Level lv, int dx, int cy, int dw, int actionY) {
        Identifier id = def.id();
        cy = Theme.paragraph(g, font, t(site.unlocked() ? "unlocked_info" : "locked_info"), dx, cy, dw, Theme.TEXT) + 3;
        BuildingDefinition.Level next = def.next(site.level());
        int bw = (dw - 4) / 2;
        button(g, dx, actionY, bw, 18, t("move"), true, () -> startPlacement(id, true));
        if (next == null) {
            g.text(font, t("max_level"), dx, cy, Theme.MUTED, false);
            button(g, dx + bw + 4, actionY, dw - bw - 4, 18, t("upgrade"), false, () -> {});
            return;
        }
        g.text(font, t("next_level", next.level()), dx, cy, Theme.ACCENT, false);
        cy += 11;
        cy = drawRequirements(g, next, dx, cy, dw);
        drawPlan(g, t("upgrade_materials"), sorted(upgradeMaterials(lv, next)), next, dx, cy, dw, actionY);
        boolean ok = next.requires().stream().allMatch(ClientState::met);
        button(g, dx + bw + 4, actionY, dw - bw - 4, 18, t("upgrade_to", next.level()), ok, () -> minecraft.setScreen(
                new ConfirmScreen(this, t("confirm_upgrade_title"),
                        t("confirm_upgrade", Component.translatable(def.name()), next.level()), t("confirm"),
                        () -> act(Payloads.ActionKind.UPGRADE, id))));
    }

    private static Map<Item, Integer> upgradeMaterials(BuildingDefinition.Level from, BuildingDefinition.Level to) {
        Map<BlockPos, BlockState> old = new HashMap<>();
        for (Schematic.Entry e : from.schematic().blocks()) {
            old.put(e.pos(), e.state());
        }
        List<Schematic.Entry> added = to.schematic().blocks().stream()
                .filter(e -> !old.containsKey(e.pos()) || !Schematic.matches(e.state(), old.get(e.pos()))).toList();
        return new Schematic(to.schematic().size(), added).materials();
    }

    private static List<Payloads.Material> sorted(Map<Item, Integer> m) {
        return m.entrySet().stream().map(e -> new Payloads.Material(e.getKey(), e.getValue()))
                .sorted(Comparator.comparingInt(Payloads.Material::count).reversed()).toList();
    }

    private int drawRequirements(GuiGraphicsExtractor g, BuildingDefinition.Level lv, int x, int y, int w) {
        for (var r : lv.requires()) {
            boolean ok = ClientState.met(r);
            g.text(font, Theme.fit(font, t("requires", ClientState.name(r.building()), r.level()).getString(), w),
                    x, y, ok ? Theme.GOOD : Theme.BAD, false);
            y += 11;
        }
        return y;
    }

    private void drawPlan(GuiGraphicsExtractor g, Component label, List<Payloads.Material> materials,
            BuildingDefinition.Level lv, int dx, int cy, int dw, int bottom) {
        int costH = lv.cost().isEmpty() ? 0 : 18;
        int listBottom = bottom - 4 - costH;
        g.text(font, label, dx, cy, Theme.ACCENT, false);
        cy += 11;
        if (materials.isEmpty()) {
            maxScroll = 0;
            g.text(font, t("all_placed"), dx, cy, Theme.GOOD, false);
        } else if (listBottom - cy >= 18) {
            drawMaterials(g, materials, dx, cy, dw, listBottom - cy);
        }
        if (!lv.cost().isEmpty()) {
            int ky = listBottom + 1;
            Component head = t("validation_cost");
            g.text(font, head, dx, ky + 4, Theme.ACCENT, false);
            int kx = dx + font.width(head) + 6;
            for (BuildingDefinition.Cost c : lv.cost()) {
                ItemStack stack = new ItemStack(c.item());
                g.item(stack, kx, ky);
                int have = BuildingManager.count(minecraft.player.getInventory(), c.item());
                boolean ok = have >= c.count() || minecraft.player.hasInfiniteMaterials();
                String text = Theme.fit(font, c.count() + " × " + stack.getHoverName().getString(), dx + dw - kx - 18);
                g.text(font, text, kx + 18, ky + 4, ok ? Theme.GOOD : Theme.BAD, false);
                kx += 24 + font.width(text);
            }
        }
    }

    private void drawVote(GuiGraphicsExtractor g, Payloads.SiteView site, int x, int y, int w) {
        Payloads.VoteView v = site.vote();
        Theme.panel(g, x, y, w, 31, Theme.PANEL);
        g.text(font, Theme.fit(font, t("vote_info", v.initiator(), v.yes(), v.no(), v.needed(), v.secondsLeft()).getString(), w - 8),
                x + 4, y + 4, Theme.BAD, false);
        Boolean mine = v.ballots().get(minecraft.player.getUUID());
        int bw = (w - 12) / 2;
        Identifier id = site.building();
        button(g, x + 4, y + 15, bw, 13, t(Boolean.TRUE.equals(mine) ? "voted_yes" : "vote_yes"), !Boolean.TRUE.equals(mine),
                () -> act(Payloads.ActionKind.VOTE_YES, id));
        button(g, x + 8 + bw, y + 15, bw, 13, t(Boolean.FALSE.equals(mine) ? "voted_no" : "vote_no"), !Boolean.FALSE.equals(mine),
                () -> act(Payloads.ActionKind.VOTE_NO, id));
    }

    private void confirmCancel(BuildingDefinition def, Payloads.SiteView site) {
        var me = minecraft.player.getUUID();
        boolean alone = site.placer().equals(me) && site.contributors().stream().allMatch(c -> c.player().equals(me));
        MutableComponent msg = Component.translatable(site.previousLevel() > 0
                ? "gui.terres_brisees.confirm_cancel_upgrade" : "gui.terres_brisees.confirm_cancel",
                Component.translatable(def.name()), site.previousLevel());
        msg.append("\n\n").append(t(ClientState.storage.capacity() > 0 ? "cancel_refund" : "cancel_lost"));
        if (!alone) {
            msg.append("\n\n").append(t("cancel_needs_vote"));
        }
        minecraft.setScreen(new ConfirmScreen(this, t("confirm_cancel_title"), msg, t(alone ? "confirm" : "start_vote"),
                () -> act(Payloads.ActionKind.CANCEL, def.id())));
    }

    private static void act(Payloads.ActionKind kind, Identifier id) {
        ClientPacketDistributor.sendToServer(new Payloads.Action(kind, id));
    }

    private String category;

    private void drawStorage(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        StorageDefinition def = ClientState.content.storage();
        Payloads.StorageView view = ClientState.storage;
        boolean open = def != null && view.capacity() > 0;
        int cy = y;
        if (!ClientState.refunds.isEmpty()) {
            Payloads.RefundView r = ClientState.refunds.getFirst();
            int total = r.lines().stream().mapToInt(Payloads.Stack::count).sum();
            Theme.panel(g, x, cy, w, 54, Theme.PANEL);
            g.text(font, Theme.fit(font, t(r.surplus() ? "refund_surplus" : "refund_title", total, ClientState.name(r.building())).getString(), w - 10),
                    x + 5, cy + 4, Theme.ACCENT, false);
            int ix = x + 5;
            for (Payloads.Stack s : r.lines()) {
                if (ix > x + w - 22) {
                    break;
                }
                g.item(s.template(), ix, cy + 15);
                g.itemDecorations(font, s.template(), ix, cy + 15, String.valueOf(s.count()));
                if (hovered(ix, cy + 15, 18, 16)) {
                    g.setTooltipForNextFrame(font, Component.literal(s.count() + " × ").append(s.template().getHoverName()), mouseX, mouseY);
                }
                ix += 20;
            }
            int bw = (w - 14) / 2;
            button(g, x + 5, cy + 35, bw, 15, t("refund_inventory"), true,
                    () -> ClientPacketDistributor.sendToServer(new Payloads.ClaimRefund(r.id(), false)));
            button(g, x + 9 + bw, cy + 35, bw, 15, t("refund_storage"), open,
                    () -> ClientPacketDistributor.sendToServer(new Payloads.ClaimRefund(r.id(), true)));
            cy += 58;
        }
        if (!open) {
            maxScroll = 0;
            Theme.paragraph(g, font, t("storage_locked"), x, cy, w, Theme.MUTED);
            return;
        }

        int lw = 108;
        boolean showInv = ClientState.refunds.isEmpty();
        int invH = showInv ? 4 * 18 + 2 : -14;
        int invY = y + h - invH;
        g.text(font, t("storage_capacity", view.used(), view.capacity()), x, cy, Theme.TEXT, false);
        cy += 11;

        int ly = cy;
        int rowH = Math.min(16, Math.max(11, (y + h - cy) / (def.categories().size() + 1)));
        categoryRow(g, x, ly, lw, rowH, null, t("storage_all"), view.entries().stream().mapToInt(e -> e.stack().count()).sum());
        ly += rowH;
        for (StorageDefinition.Category c : def.categories()) {
            int n = view.entries().stream().filter(e -> e.category().equals(c.id())).mapToInt(e -> e.stack().count()).sum();
            categoryRow(g, x, ly, lw, rowH, c.id(), Component.translatable(c.name()), n);
            ly += rowH;
        }

        int dx = x + lw + 8, dw = w - lw - 8;
        List<Integer> shown = new ArrayList<>();
        for (int i = 0; i < view.entries().size(); i++) {
            if (category == null || view.entries().get(i).category().equals(category)) {
                shown.add(i);
            }
        }
        int cols = Math.max(1, (dw - 4) / 20);
        int rows = Math.max(1, (invY - 14 - cy) / 20);
        int totalRows = (shown.size() + cols - 1) / cols;
        maxScroll = Math.max(0, totalRows - rows);
        scroll = Math.clamp(scroll, 0, maxScroll);
        if (shown.isEmpty()) {
            g.text(font, t("storage_empty"), dx, cy + 2, Theme.MUTED, false);
        }
        for (int k = 0; k < rows * cols; k++) {
            int idx = scroll * cols + k;
            if (idx >= shown.size()) {
                break;
            }
            int index = shown.get(idx);
            Payloads.Stored e = view.entries().get(index);
            ItemStack stack = e.stack().template();
            int sx = dx + (k % cols) * 20, sy = cy + (k / cols) * 20;
            boolean hover = hovered(sx, sy, 19, 19);
            g.fill(sx, sy, sx + 19, sy + 19, hover ? Theme.PANEL_LIGHT : Theme.PANEL);
            g.item(stack, sx + 1, sy + 1);
            g.itemDecorations(font, stack, sx + 1, sy + 1, String.valueOf(e.stack().count()));
            if (hover) {
                g.setTooltipForNextFrame(font, Component.literal(e.stack().count() + " × ").append(stack.getHoverName())
                        .append(" (").append(Component.translatable(def.category(e.category()).name())).append(")"), mouseX, mouseY);
            }
            clickable(sx, sy, 19, 19, () -> ClientPacketDistributor.sendToServer(
                    new Payloads.Withdraw(index, stack.copyWithCount(1), stack.getMaxStackSize())));
        }

        if (!showInv) {
            return;
        }
        g.text(font, t("storage_inventory"), dx, invY - 10, Theme.MUTED, false);
        Inventory inv = minecraft.player.getInventory();
        for (int r = 0; r < 4; r++) {
            for (int c = 0; c < 9; c++) {
                int slot = r == 3 ? c : 9 + r * 9 + c;
                int sx = dx + c * 18, sy = invY + r * 18 + (r == 3 ? 2 : 0);
                ItemStack stack = inv.getItem(slot);
                boolean hover = hovered(sx, sy, 17, 17);
                g.fill(sx, sy, sx + 17, sy + 17, hover && !stack.isEmpty() ? Theme.PANEL_LIGHT : Theme.PANEL);
                if (!stack.isEmpty()) {
                    g.item(stack, sx, sy);
                    g.itemDecorations(font, stack, sx, sy);
                    if (hover) {
                        g.setTooltipForNextFrame(font, stack.getHoverName().copy().append(" → ")
                                .append(Component.translatable(def.categoryOf(stack).name())), mouseX, mouseY);
                    }
                    clickable(sx, sy, 17, 17, () -> ClientPacketDistributor.sendToServer(new Payloads.Deposit(slot)));
                }
            }
        }
        int bx = dx + 9 * 18 + 6;
        int bw = dx + dw - bx;
        button(g, bx, invY, bw, 18, t("deposit_all"), true, () -> ClientPacketDistributor.sendToServer(new Payloads.Deposit(-1)));
        Theme.paragraph(g, font, t("storage_help"), bx, invY + 22, bw, Theme.MUTED);
    }

    private void categoryRow(GuiGraphicsExtractor g, int x, int y, int w, int h, String id, Component label, int count) {
        boolean sel = java.util.Objects.equals(category, id);
        g.fill(x, y, x + w, y + h - 1, sel ? Theme.PANEL_LIGHT : Theme.PANEL);
        if (sel) {
            g.fill(x, y, x + 2, y + h - 1, Theme.ACCENT);
        }
        String n = String.valueOf(count);
        int ty = y + (h - 9) / 2;
        g.text(font, Theme.fit(font, label.getString(), w - font.width(n) - 12), x + 5, ty, sel ? Theme.ACCENT : Theme.TEXT, false);
        g.text(font, n, x + w - 4 - font.width(n), ty, Theme.MUTED, false);
        clickable(x, y, w, h - 1, () -> {
            category = id;
            scroll = 0;
        });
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

    private void startPlacement(Identifier id, boolean move) {
        minecraft.setScreen(null);
        Placement.start(id, move);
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
                () -> act(Payloads.ActionKind.VALIDATE, def.id())));
    }

    private static Component status(Payloads.SiteView s) {
        if (s == null) {
            return t("status.available");
        }
        if (s.completed()) {
            return t(s.unlocked() ? "status.unlocked" : "status.completed");
        }
        if (s.vote() != null) {
            return t("status.vote");
        }
        return t(s.ready() ? "status.ready" : s.previousLevel() > 0 ? "status.upgrading" : "status.in_progress");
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
