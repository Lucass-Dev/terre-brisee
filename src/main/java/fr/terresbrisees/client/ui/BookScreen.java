package fr.terresbrisees.client.ui;

import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.client.ClientState;
import fr.terresbrisees.client.HudPreferences;
import fr.terresbrisees.client.Placement;
import fr.terresbrisees.data.BookPage;
import fr.terresbrisees.data.BuildingDefinition;
import fr.terresbrisees.data.ComfortDefinition;
import fr.terresbrisees.data.ProgressionDefinition;
import fr.terresbrisees.data.QuestDefinition;
import fr.terresbrisees.data.Schematic;
import fr.terresbrisees.progression.ProgressState;
import fr.terresbrisees.progression.ProgressionManager;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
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
    private enum Tab { STORY, BUILDINGS, QUESTS, PROGRESS, ACTIVITIES, STORAGE }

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

    private final ActivitiesPanel activities = new ActivitiesPanel(this);

    public static BookScreen faction(Identifier id) {
        BookScreen screen = new BookScreen();
        screen.select(Tab.ACTIVITIES);
        screen.activities.showFaction(id);
        return screen;
    }

    net.minecraft.client.gui.Font font() {
        return font;
    }

    net.minecraft.world.entity.player.Player player() {
        return minecraft.player;
    }

    void close() {
        minecraft.setScreen(null);
    }

    void ask(Component title, Component message, Component yes, Runnable action) {
        minecraft.setScreen(new ConfirmScreen(this, title, message, yes, action));
    }

    private static Component t(String key, Object... args) {
        return Component.translatable("gui.terres_brisees." + key, args);
    }

    @Override
    protected void draw(GuiGraphicsExtractor g) {
        int w = Math.min(480, width - 16);
        int h = Math.min(290, height - 16);
        int x = (width - w) / 2;
        int y = (height - h) / 2;
        window(g, x, y, w, h);
        int right = x + w - 4;
        if (ClientState.completion.finale() != null) {
            Component label = t("completion_button", fr.terresbrisees.completion.CompletionManager.percent(ClientState.completed.parts()));
            int bw = font.width(label) + 12;
            right -= bw;
            button(g, right, y + 3, bw, 14, label, true, () -> minecraft.setScreen(new CompletionScreen(this)));
            right -= 4;
        }
        if (!ClientState.workshops.workshops().isEmpty()) {
            Component label = t("workshop.button");
            int bw = font.width(label) + 12;
            button(g, right - bw, y + 3, bw, 14, label, true, () -> minecraft.setScreen(new WorkshopScreen(this, null)));
            right -= bw + 4;
        }
        if (fr.terresbrisees.client.ExpansionClient.defs().present()) {
            Component world = t("expansion.button"), fam = t("expansion.familiars_button");
            int ww = font.width(world) + 12, fw = font.width(fam) + 12;
            int bx = right - ww - fw - 4, by = y + 3;
            if (bx < x + 12 + font.width(title)) {
                bx = x + w - ww - fw - 4;
                by = y + h + 2 <= height - 16 ? y + h + 2 : y - 16;
            }
            button(g, bx, by, ww, 14, world, true, () -> minecraft.setScreen(new WorldScreen(this)));
            button(g, bx + ww + 4, by, fw, 14, fam, true, () -> minecraft.setScreen(new FamiliarScreen(this)));
        }
        boolean progressOpen = ClientState.progressionOpen();
        if (tab == Tab.PROGRESS && !progressOpen) {
            tab = Tab.BUILDINGS;
        }
        List<Tab> tabs = new ArrayList<>(List.of(Tab.STORY, Tab.BUILDINGS, Tab.QUESTS));
        if (progressOpen) {
            tabs.add(Tab.PROGRESS);
        }
        if (!ClientState.activities.isEmpty()) {
            tabs.add(Tab.ACTIVITIES);
        } else if (tab == Tab.ACTIVITIES) {
            tab = Tab.STORY;
        }
        tabs.add(Tab.STORAGE);
        int tw = (w - 2) / tabs.size();
        for (int i = 0; i < tabs.size(); i++) {
            Tab t = tabs.get(i);
            int tx = x + 1 + i * tw;
            int ww = i == tabs.size() - 1 ? x + w - 1 - tx : tw;
            tab(g, tx, y + 21, ww, 18, tabLabel(t), tab == t, () -> select(t));
        }
        int cx = x + 10, cy = y + 48, cw = w - 20, ch = h - 56;
        switch (tab) {
            case STORY -> drawStory(g, cx, cy, cw, ch);
            case BUILDINGS -> drawBuildings(g, cx, cy, cw, ch);
            case QUESTS -> drawQuests(g, cx, cy, cw, ch);
            case PROGRESS -> drawProgress(g, cx, cy, cw, ch);
            case ACTIVITIES -> activities.draw(g, cx, cy, cw, ch);
            case STORAGE -> drawStorage(g, cx, cy, cw, ch);
        }
    }

    private static Component tabLabel(Tab t) {
        return switch (t) {
            case STORY -> t("tab.story");
            case BUILDINGS -> t("tab.buildings");
            case QUESTS -> {
                long n = ClientState.progress.quests().stream().filter(q -> q.status() != ProgressState.Status.DONE).count();
                yield n == 0 ? t("tab.quests") : t("tab.quests_count", n);
            }
            case PROGRESS -> t("tab.progress");
            case ACTIVITIES -> t("tab.activities");
            case STORAGE -> ClientState.refunds.isEmpty() ? t("tab.storage") : t("tab.storage_pending", ClientState.refunds.size());
        };
    }

    private void select(Tab next) {
        if (next == Tab.QUESTS && tab != Tab.QUESTS) {
            questGroup = null;
            selectedQuest = null;
            listScroll = 0;
        }
        tab = next;
        lastTab = next;
        scroll = 0;
    }

    private List<BookPage> pages() {
        return ClientState.content.pages();
    }

    /** A section opens when its building is finished, and when a still-hidden page has been revealed. */
    private static boolean pageOpen(BookPage p) {
        if (p.requiredBuilding() != null) {
            Payloads.SiteView s = ClientState.SITES.get(p.requiredBuilding());
            if (s == null || s.effectiveLevel() < p.requiredLevel()) {
                return false;
            }
        }
        return !p.locked() || ClientState.progress.pages().contains(p.id());
    }

    private static Component pageLock(BookPage p) {
        if (p.requiredBuilding() != null) {
            Payloads.SiteView s = ClientState.SITES.get(p.requiredBuilding());
            if (s == null || s.effectiveLevel() < p.requiredLevel()) {
                return t("page_locked_building", ClientState.name(p.requiredBuilding()), p.requiredLevel());
            }
        }
        return t("page_locked");
    }

    private void drawStory(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        List<BookPage> pages = pages();
        if (pages.isEmpty()) {
            g.text(font, t("empty_book"), x, y, Theme.MUTED, false);
            return;
        }
        page = Math.clamp(page, 0, pages.size() - 1);
        BookPage p = pages.get(page);
        boolean open = pageOpen(p);
        g.text(font, Component.translatable(p.title()), x, y, open ? Theme.ACCENT : Theme.MUTED, false);
        Theme.paragraph(g, font, open ? Component.translatable(p.text()) : pageLock(p), x, y + 16, w, open ? Theme.TEXT : Theme.ACCENT);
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

    private static int buildingScroll;
    private int listRight;

    private void drawBuildings(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        List<BuildingDefinition> list = ClientState.content.buildings().values().stream()
                .filter(d -> ClientState.available(d) || ClientState.SITES.containsKey(d.id()) || hinted(d)).toList();
        if (list.isEmpty()) {
            g.text(font, t("no_buildings"), x, y, Theme.MUTED, false);
            return;
        }
        BuildingDefinition def = list.stream().filter(d -> d.id().equals(selected)).findFirst().orElse(list.getFirst());
        selected = def.id();

        int lw = 108;
        int rows = Math.max(1, (h + 2) / 28);
        buildingScroll = Math.clamp(buildingScroll, 0, Math.max(0, list.size() - rows));
        listRight = x + lw + 5;
        if (list.size() > rows) {
            int track = rows * 28 - 2, bar = Math.max(12, track * rows / list.size());
            int top = y + (track - bar) * buildingScroll / (list.size() - rows);
            g.fill(x + lw + 2, y, x + lw + 5, y + track, Theme.PANEL);
            g.fill(x + lw + 2, top, x + lw + 5, top + bar, Theme.ACCENT);
        }
        for (int i = 0; i < rows && buildingScroll + i < list.size(); i++) {
            BuildingDefinition d = list.get(buildingScroll + i);
            int ly = y + i * 28;
            boolean sel = d.id().equals(selected);
            g.fill(x, ly, x + lw, ly + 26, sel ? Theme.PANEL_LIGHT : Theme.PANEL);
            if (sel) {
                g.fill(x, ly, x + 2, ly + 26, Theme.ACCENT);
            }
            g.text(font, Theme.fit(font, Component.translatable(d.name()).getString(), lw - 10), x + 6, ly + 4, Theme.TEXT, false);
            Payloads.SiteView s = ClientState.SITES.get(d.id());
            Component st = s == null && !ClientState.available(d) ? t("status.locked") : status(s);
            g.text(font, Theme.fit(font, st.getString(), lw - 10), x + 6, ly + 15, statusColor(s), false);
            clickable(x, ly, lw, 26, () -> {
                selected = d.id();
                scroll = 0;
            });
        }

        int dx = x + lw + 10, dw = w - lw - 10;
        Payloads.SiteView site = ClientState.SITES.get(def.id());
        BuildingDefinition.Level lv = site == null ? def.first() : def.level(site.level());
        if (lv == null) {
            lv = def.first();
        }
        Identifier id = def.id();
        var workshop = ClientState.workshopOf(id);
        boolean opens = workshop != null && site != null && site.completed();
        g.text(font, Theme.fit(font, t("building_level", Component.translatable(def.name()), lv.level()).getString(), opens ? dw - 96 : dw),
                dx, y, Theme.ACCENT, false);
        if (opens) {
            Identifier wid = workshop.id();
            button(g, dx + dw - 90, y - 3, 90, 13, t("workshop.open"), true, () -> minecraft.setScreen(new WorkshopScreen(this, wid)));
        }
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
        if (site == null && !ClientState.available(def)) {
            maxScroll = 0;
            Theme.paragraph(g, font, lockReason(def, lv), dx, cy, dw, Theme.ACCENT);
            return;
        }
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
        List<Payloads.Material> materials;
        if (site == null) {
            Schematic sc = ClientState.schematic(def, lv);
            materials = sc == null ? List.of() : plan(null, sc);
        } else {
            materials = site.remaining();
        }
        cy = drawTreasures(g, lv, dx, cy, dw);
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

    /** Locked buildings whose way to unlock is already known are listed too. */
    private static boolean hinted(BuildingDefinition d) {
        var u = d.first().unlock();
        var a = u.action();
        if (a != null) {
            return a.requires().stream().allMatch(ClientState::met);
        }
        if (u.kind() != BuildingDefinition.UnlockKind.QUEST) {
            return false;
        }
        for (Payloads.QuestView v : ClientState.progress.quests()) {
            QuestDefinition q = ClientState.content.quests().get(v.id());
            if (q == null || v.status() == ProgressState.Status.DONE) {
                continue;
            }
            for (QuestDefinition.Reward r : q.rewards()) {
                if (r.kind() == QuestDefinition.RewardKind.UNLOCK_SCHEMATIC && r.target().equals(d.id()) && r.count() == d.first().level()) {
                    return true;
                }
            }
        }
        return false;
    }

    private void drawCompleted(GuiGraphicsExtractor g, BuildingDefinition def, Payloads.SiteView site,
            BuildingDefinition.Level lv, int dx, int cy, int dw, int actionY) {
        Identifier id = def.id();
        cy = Theme.paragraph(g, font, t(site.unlocked() ? "unlocked_info" : "locked_info"), dx, cy, dw, Theme.TEXT) + 3;
        BuildingDefinition.Level next = def.next(site.level());
        int bw = (dw - 4) / 2;
        button(g, dx, actionY, bw, 18, t("move"), true, () -> startPlacement(id, true));
        if (next == null) {
            g.text(font, t(site.level() < def.maxLevel() ? "next_slice" : "max_level"), dx, cy, Theme.MUTED, false);
            button(g, dx + bw + 4, actionY, dw - bw - 4, 18, t("upgrade"), false, () -> {});
            return;
        }
        g.text(font, t("next_level", next.level()), dx, cy, Theme.ACCENT, false);
        cy += 11;
        boolean unlocked = ClientState.unlocked(def, next);
        if (!unlocked) {
            g.text(font, Theme.fit(font, lockReason(def, next).getString(), dw), dx, cy, Theme.BAD, false);
            cy += 11;
        }
        cy = drawRequirements(g, next, dx, cy, dw);
        cy = drawTreasures(g, next, dx, cy, dw);
        boolean renew = def.renews() && site.legacy();
        if (renew) {
            cy = Theme.paragraph(g, font, t("design_renewal"), dx, cy, dw, Theme.GOOD) + 2;
        }
        // A legacy monument keeps its former plan; a monument's levels only carry what they add.
        BuildingDefinition plan = site.legacy() && !renew ? def.plan(false) : def;
        BuildingDefinition.Level target = plan.level(next.level());
        boolean whole = renew || plan.monument() != null;
        Schematic from = whole ? null : ClientState.schematic(plan, plan.level(lv.level()));
        Schematic to = target == null ? null : ClientState.schematic(plan, target);
        drawPlan(g, t("upgrade_materials"), (!whole && from == null) || to == null ? List.of() : plan(from, to),
                next, dx, cy, dw, actionY);
        boolean ok = unlocked && next.requires().stream().allMatch(ClientState::met);
        button(g, dx + bw + 4, actionY, dw - bw - 4, 18, t("upgrade_to", next.level()), ok, () -> minecraft.setScreen(
                new ConfirmScreen(this, t("confirm_upgrade_title"),
                        t(renew ? "confirm_renewal" : "confirm_upgrade", Component.translatable(def.name()), next.level()), t("confirm"),
                        () -> act(Payloads.ActionKind.UPGRADE, id))));
    }

    private int drawTreasures(GuiGraphicsExtractor g, BuildingDefinition.Level lv, int dx, int cy, int dw) {
        for (BuildingDefinition.Cost c : lv.cost()) {
            if (fr.terresbrisees.workshop.ExtensionItems.treasure(c.item())) {
                boolean ok = BuildingManager.count(minecraft.player.getInventory(), c.item()) >= c.count();
                Component line = t("treasure", c.count(), new ItemStack(c.item()).getHoverName());
                g.text(font, Theme.fit(font, line.getString(), dw), dx, cy, ok ? Theme.GOOD : Theme.BAD, false);
                if (hovered(dx, cy, dw, 10)) {
                    g.setTooltipForNextFrame(font, font.split(source(c.item()), 220), mouseX, mouseY);
                }
                cy += 11;
            }
        }
        return cy;
    }

    private static Component source(Item item) {
        return Component.translatable(item.getDescriptionId().replace("item.", "tooltip."));
    }

    private Schematic planFrom, planTo;
    private List<Payloads.Material> planMaterials = List.of();

    private List<Payloads.Material> plan(Schematic from, Schematic to) {
        if (from != planFrom || to != planTo) {
            planFrom = from;
            planTo = to;
            planMaterials = sorted(from == null ? to.materials() : upgradeMaterials(from, to));
        }
        return planMaterials;
    }

    private static Map<Item, Integer> upgradeMaterials(Schematic from, Schematic to) {
        Map<BlockPos, BlockState> old = new HashMap<>();
        for (Schematic.Entry e : from.blocks()) {
            old.put(e.pos(), e.state());
        }
        List<Schematic.Entry> added = to.blocks().stream()
                .filter(e -> !old.containsKey(e.pos()) || !Schematic.matches(e.state(), old.get(e.pos()))).toList();
        return new Schematic(to.size(), added).materials();
    }

    private static Component lockReason(BuildingDefinition def, BuildingDefinition.Level lv) {
        var u = lv.unlock();
        if (u.action() != null) {
            return u.action().hint().isEmpty() ? t("locked_action") : Component.translatable(u.action().hint());
        }
        if (u.building() != null) {
            return t("requires", ClientState.name(u.building().building()), u.building().level());
        }
        for (QuestDefinition q : ClientState.content.quests().values()) {
            for (QuestDefinition.Reward r : q.rewards()) {
                if (r.kind() == QuestDefinition.RewardKind.UNLOCK_SCHEMATIC && r.target().equals(def.id()) && r.count() == lv.level()) {
                    return t("locked_quest", ProgressionManager.text(q.title()));
                }
            }
        }
        return t("locked_level");
    }

    private static List<Payloads.Material> sorted(Map<Item, Integer> m) {
        return m.entrySet().stream().map(e -> new Payloads.Material(e.getKey(), e.getValue()))
                .sorted(Comparator.comparingInt(Payloads.Material::count).reversed()).toList();
    }

    private int drawRequirements(GuiGraphicsExtractor g, BuildingDefinition.Level lv, int x, int y, int w) {
        if (lv.requires().size() > 3) {
            // Many prerequisites: list the missing ones and sum up the rest.
            List<BuildingDefinition.Requirement> missing = lv.requires().stream().filter(q -> !ClientState.met(q)).toList();
            for (int i = 0; i < Math.min(2, missing.size()); i++) {
                var q = missing.get(i);
                g.text(font, Theme.fit(font, t("requires", ClientState.name(q.building()), q.level()).getString(), w), x, y, Theme.BAD, false);
                y += 11;
            }
            int met = lv.requires().size() - missing.size();
            g.text(font, Theme.fit(font, t("requires_summary", met, lv.requires().size()).getString(), w), x, y,
                    missing.isEmpty() ? Theme.GOOD : Theme.MUTED, false);
            if (hovered(x, y, w, 10)) {
                MutableComponent tip = Component.empty();
                for (int i = 0; i < lv.requires().size(); i++) {
                    var q = lv.requires().get(i);
                    if (i > 0) {
                        tip.append("\n");
                    }
                    tip.append(t("requires", ClientState.name(q.building()), q.level()).copy()
                            .withStyle(ClientState.met(q) ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.RED));
                }
                g.setTooltipForNextFrame(font, font.split(tip, 220), mouseX, mouseY);
            }
            return y + 11;
        }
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
        Component head = t("validation_cost");
        int startX = dx + font.width(head) + 6;
        int rows = 1, probe = startX;
        if (lv.cost().size() > 1) {
            for (BuildingDefinition.Cost c : lv.cost()) {
                int cw = 22 + font.width(String.valueOf(c.count()));
                if (probe + cw > dx + dw && probe > dx) {
                    rows++;
                    probe = dx;
                }
                probe += cw;
            }
        }
        int costH = lv.cost().isEmpty() ? 0 : 18 * rows;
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
            g.text(font, head, dx, ky + 4, Theme.ACCENT, false);
            int kx = startX;
            for (BuildingDefinition.Cost c : lv.cost()) {
                ItemStack stack = new ItemStack(c.item());
                int cw = 22 + font.width(String.valueOf(c.count()));
                if (lv.cost().size() > 1 && kx + cw > dx + dw && kx > dx) {
                    kx = dx;
                    ky += 18;
                }
                g.item(stack, kx, ky);
                int have = BuildingManager.count(minecraft.player.getInventory(), c.item());
                boolean ok = have >= c.count() || minecraft.player.hasInfiniteMaterials();
                String amount = lv.cost().size() > 1 ? String.valueOf(c.count()) : c.count() + " × " + stack.getHoverName().getString();
                String text = Theme.fit(font, amount, dx + dw - kx - 18);
                g.text(font, text, kx + 18, ky + 4, ok ? Theme.GOOD : Theme.BAD, false);
                if (hovered(kx, ky, 18 + font.width(text), 16)) {
                    MutableComponent tip = Component.literal(c.count() + " × ").append(stack.getHoverName());
                    if (fr.terresbrisees.workshop.ExtensionItems.treasure(c.item())) {
                        tip.append("\n").append(source(c.item()).copy().withStyle(net.minecraft.ChatFormatting.GRAY));
                    }
                    g.setTooltipForNextFrame(font, font.split(tip, 220), mouseX, mouseY);
                }
                kx += 22 + font.width(text);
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

    /** Groups of the quest list, in display order. Each quest status belongs to exactly one group. */
    private enum QuestGroup {
        ACTIVE("active"),
        DONE("done"),
        OPEN("open");

        final String key;

        QuestGroup(String key) {
            this.key = key;
        }

        static QuestGroup of(ProgressState.Status status) {
            return switch (status) {
                case ACTIVE -> ACTIVE;
                case DONE -> DONE;
                case OPEN -> OPEN;
            };
        }
    }

    /** Null until the quest list is shown: the default group is then chosen for this opening. */
    private QuestGroup questGroup;
    private Identifier selectedQuest;
    private int listScroll;
    private int questDetailLeft;

    private void selectQuestGroup(QuestGroup next) {
        if (next != questGroup) {
            questGroup = next;
            selectedQuest = null;
            listScroll = 0;
            scroll = 0;
        }
    }

    private void drawQuests(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        maxScroll = 0;
        Map<QuestGroup, List<Payloads.QuestView>> groups = new java.util.EnumMap<>(QuestGroup.class);
        for (QuestGroup group : QuestGroup.values()) {
            groups.put(group, new ArrayList<>());
        }
        boolean none = true;
        for (Payloads.QuestView q : ClientState.progress.quests()) {
            if (ClientState.content.quests().containsKey(q.id())) {
                groups.get(QuestGroup.of(q.status())).add(q);
                none = false;
            }
        }
        if (none) {
            Theme.paragraph(g, font, t("no_quests"), x, y, w, Theme.MUTED);
            return;
        }
        if (questGroup == null) {
            questGroup = groups.get(QuestGroup.ACTIVE).isEmpty() ? QuestGroup.OPEN : QuestGroup.ACTIVE;
        }
        QuestGroup[] all = QuestGroup.values();
        int room = w - 4 * (all.length - 1);
        Component[] labels = new Component[all.length];
        int needed = 0;
        boolean tight = false;
        for (int i = 0; i < all.length; i++) {
            labels[i] = t("quest_group." + all[i].key, groups.get(all[i]).size());
            needed += font.width(labels[i]) + 8;
            tight |= font.width(labels[i]) + 8 > room / all.length;
        }
        int gx = x;
        for (int i = 0; i < all.length; i++) {
            QuestGroup group = all[i];
            // On a narrow screen each tab gets the width its label needs.
            int gw = tight ? room * (font.width(labels[i]) + 8) / needed : room / all.length;
            if (i == all.length - 1) {
                gw = x + w - gx;
            }
            tab(g, gx, y - 4, gw, 16, labels[i], group == questGroup, () -> selectQuestGroup(group));
            gx += gw + 4;
        }
        y += 18;
        h -= 18;
        List<Payloads.QuestView> quests = groups.get(questGroup);
        if (quests.isEmpty()) {
            Theme.paragraph(g, font, t("quest_group_empty." + questGroup.key), x, y + 2, w, Theme.MUTED);
            return;
        }
        quests.sort(Comparator.comparingInt(q -> ClientState.content.quests().get(q.id()).order()));
        Payloads.QuestView view = quests.stream().filter(q -> q.id().equals(selectedQuest)).findFirst().orElse(quests.getFirst());
        if (!view.id().equals(selectedQuest)) {
            selectedQuest = view.id();
            scroll = 0;
        }
        int lw = 140;
        int rows = Math.max(1, (h + 2) / 26);
        listScroll = Math.clamp(listScroll, 0, Math.max(0, quests.size() - rows));
        for (int i = 0; i < rows && listScroll + i < quests.size(); i++) {
            Payloads.QuestView q = quests.get(listScroll + i);
            QuestDefinition d = ClientState.content.quests().get(q.id());
            int ly = y + i * 26;
            boolean sel = q.id().equals(selectedQuest);
            g.fill(x, ly, x + lw, ly + 24, sel ? Theme.PANEL_LIGHT : Theme.PANEL);
            if (sel) {
                g.fill(x, ly, x + 2, ly + 24, Theme.ACCENT);
            }
            g.text(font, Theme.fit(font, ProgressionManager.text(d.title()).getString(), lw - 10), x + 6, ly + 3, Theme.TEXT, false);
            g.text(font, questStatus(q.status()), x + 6, ly + 13, q.status() == ProgressState.Status.DONE ? Theme.GOOD : Theme.ACCENT, false);
            clickable(x, ly, lw, 24, () -> selectedQuest = q.id());
        }

        if (quests.size() > rows) {
            int track = rows * 26 - 2, bar = Math.max(12, track * rows / quests.size());
            int top = y + (track - bar) * listScroll / (quests.size() - rows);
            g.fill(x + lw + 2, y, x + lw + 5, y + track, Theme.PANEL);
            g.fill(x + lw + 2, top, x + lw + 5, top + bar, Theme.ACCENT);
        }
        QuestDefinition def = ClientState.content.quests().get(view.id());
        int dx = x + lw + 10, dw = w - lw - 10;
        questDetailLeft = dx;
        boolean accept = view.status() == ProgressState.Status.OPEN;
        boolean deliver = view.status() == ProgressState.Status.ACTIVE
                && def.objectives().stream().anyMatch(o -> o.kind() == QuestDefinition.ObjectiveKind.COLLECT);
        // A long description scrolls above the action button instead of running under it.
        int detailH = Math.max(1, accept || deliver ? h - 22 : h);
        g.enableScissor(dx, y, dx + dw, y + detailH);
        int top = y - scroll;
        int cy = Theme.paragraph(g, font, ProgressionManager.text(def.title()), dx, top, dw, Theme.ACCENT);
        g.text(font, t("quest_category." + def.category()), dx, cy, Theme.MUTED, false);
        cy += 13;
        if (!def.description().key().isEmpty()) {
            cy = Theme.paragraph(g, font, ProgressionManager.text(def.description()), dx, cy, dw, Theme.TEXT) + 4;
        }
        g.text(font, t("objectives"), dx, cy, Theme.ACCENT, false);
        cy += 12;
        boolean canDeliver = false;
        for (int i = 0; i < def.objectives().size(); i++) {
            QuestDefinition.Objective o = def.objectives().get(i);
            int done = view.status() == ProgressState.Status.DONE ? o.goal() : view.get(i);
            boolean ok = done >= o.goal();
            String count = done + "/" + o.goal();
            g.text(font, Theme.fit(font, objective(o).getString(), dw - font.width(count) - 8), dx, cy, ok ? Theme.GOOD : Theme.TEXT, false);
            g.text(font, count, dx + dw - font.width(count), cy, ok ? Theme.GOOD : Theme.ACCENT, false);
            cy += 11;
            if (!ok && o.kind() == QuestDefinition.ObjectiveKind.COLLECT
                    && BuildingManager.count(minecraft.player.getInventory(), BuiltInRegistries.ITEM.getValue(o.id())) > 0) {
                canDeliver = true;
            }
        }
        cy += 4;
        g.text(font, t("rewards"), dx, cy, Theme.ACCENT, false);
        cy += 12;
        for (QuestDefinition.Reward r : def.rewards()) {
            g.text(font, Theme.fit(font, reward(r).getString(), dw), dx, cy, Theme.TEXT, false);
            cy += 11;
        }
        g.disableScissor();
        maxScroll = Math.max(0, cy - top - detailH);
        scroll = Math.min(scroll, maxScroll);
        if (maxScroll > 0) {
            int bar = Math.max(12, detailH * detailH / (detailH + maxScroll));
            int barY = y + (detailH - bar) * scroll / maxScroll;
            g.fill(dx + dw + 2, y, dx + dw + 5, y + detailH, Theme.PANEL);
            g.fill(dx + dw + 2, barY, dx + dw + 5, barY + bar, Theme.ACCENT);
        }
        int by = y + h - 18;
        Identifier id = def.id();
        if (accept) {
            button(g, dx, by, dw, 18, t("accept_quest"), true, () -> progressAction(Payloads.ProgressKind.ACCEPT, id));
        } else if (deliver) {
            button(g, dx, by, dw, 18, t("deliver"), canDeliver, () -> progressAction(Payloads.ProgressKind.DELIVER, id));
        }
    }

    private static void progressAction(Payloads.ProgressKind kind, Identifier id) {
        ClientPacketDistributor.sendToServer(new Payloads.ProgressAction(kind, id));
    }

    private static Component questStatus(ProgressState.Status s) {
        return t("quest_status." + s.name().toLowerCase(java.util.Locale.ROOT));
    }

    private static Component objective(QuestDefinition.Objective o) {
        return switch (o.kind()) {
            case COLLECT -> t("objective.collect", o.count(), new ItemStack(BuiltInRegistries.ITEM.getValue(o.id())).getHoverName());
            case KILL -> t("objective.kill", o.count(), BuiltInRegistries.ENTITY_TYPE.getValue(o.id()).getDescription());
            case DEFEAT_BOSS -> {
                var shard = ClientState.content.shards().get(o.id());
                yield t("objective.defeat_boss", shard != null ? Component.translatable(shard.boss().name())
                        : BuiltInRegistries.ENTITY_TYPE.getValue(o.id()).getDescription());
            }
            case VISIT_BIOME -> t("objective.visit_biome", place("biome", o));
            case FIND_STRUCTURE -> t("objective.find_structure", place("structure", o));
            case BUILD -> t("objective.build", ClientState.name(o.id()), o.count());
        };
    }

    private static Component place(String kind, QuestDefinition.Objective o) {
        Identifier id = o.id();
        String key = o.tag() ? "tag." + kind + "." + id.getNamespace() + "." + id.getPath() : kind + "." + id.getNamespace() + "." + id.getPath();
        if (kind.equals("structure")) {
            key = "structure.terres_brisees." + id.getPath();
        }
        return Component.translatableWithFallback(key, id.getPath().replace('_', ' '));
    }

    private static Component reward(QuestDefinition.Reward r) {
        return switch (r.kind()) {
            case UNLOCK_SCHEMATIC -> t("reward.schematic", ClientState.name(r.target()), r.count());
            case GIVE_ITEM -> t("reward.item", r.count(), new ItemStack(BuiltInRegistries.ITEM.getValue(r.target())).getHoverName());
            case UNLOCK_PAGE -> t("reward.page");
        };
    }

    private Identifier track;
    private final Set<Integer> expanded = new HashSet<>();

    private void drawProgress(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        ProgressionDefinition pr = ClientState.content.progression();
        List<BuildingDefinition> tracks = pr.tracks().stream().map(ClientState::building).filter(java.util.Objects::nonNull).toList();
        if (tracks.isEmpty()) {
            return;
        }
        BuildingDefinition def = tracks.stream().filter(d -> d.id().equals(track)).findFirst().orElse(tracks.getFirst());
        if (def.monument() != null) {
            def = ClientState.plan(def.id());
        }
        if (!def.id().equals(track)) {
            selectTrack(def, pr);
        }
        int done = 0, total = 0;
        for (BuildingDefinition d : tracks) {
            done += ClientState.levelOf(d.id());
            total += d.maxLevel();
        }
        long questsDone = ClientState.progress.quests().stream().filter(q -> q.status() == ProgressState.Status.DONE).count();
        int percent = total == 0 ? 0 : done * 100 / total;
        g.text(font, t("progress_total", percent, questsDone), x, y, Theme.TEXT, false);
        Theme.progress(g, x, y + 11, w, 4, done, total);
        drawShards(g, x + w, y);

        int top = y + 22;
        int tw = (w - 4 * (tracks.size() - 1)) / tracks.size();
        for (int i = 0; i < tracks.size(); i++) {
            BuildingDefinition d = tracks.get(i);
            tab(g, x + i * (tw + 4), top, tw, 16, t("progress_track", Component.translatable(d.name()), ClientState.levelOf(d.id()), d.maxLevel()),
                    d == def, () -> selectTrack(d, pr));
        }
        top += 22;
        int lw = 150;
        int bottom = y + h;
        // Collapsible slices.
        List<int[]> rows = new ArrayList<>();
        int slices = (def.maxLevel() + pr.sliceSize() - 1) / pr.sliceSize();
        for (int s = 0; s < slices; s++) {
            rows.add(new int[] {s, -1});
            if (expanded.contains(s)) {
                for (int l = s * pr.sliceSize() + 1; l <= Math.min(def.maxLevel(), (s + 1) * pr.sliceSize()); l++) {
                    rows.add(new int[] {s, l});
                }
            }
        }
        int visible = (bottom - top) / 12;
        maxScroll = Math.max(0, rows.size() - visible);
        scroll = Math.clamp(scroll, 0, maxScroll);
        int current = ClientState.levelOf(def.id());
        for (int i = 0; i < visible && scroll + i < rows.size(); i++) {
            int[] r = rows.get(scroll + i);
            int ry = top + i * 12;
            int from = r[0] * pr.sliceSize() + 1, to = Math.min(def.maxLevel(), from + pr.sliceSize() - 1);
            if (r[1] < 0) {
                boolean open = expanded.contains(r[0]);
                g.fill(x, ry, x + lw, ry + 11, hovered(x, ry, lw, 11) ? Theme.PANEL_LIGHT : Theme.PANEL);
                int color = current >= to ? Theme.GOOD : current >= from - 1 ? Theme.ACCENT : Theme.MUTED;
                BuildingDefinition.Stage st = def.stageAt(from);
                String label = (open ? "- " : "+ ") + from + "–" + to + (st != null && !st.name().isEmpty() ? " " + Component.translatable(st.name()).getString() : "");
                g.text(font, Theme.fit(font, label, lw - 6), x + 3, ry + 2, color, false);
                int s = r[0];
                clickable(x, ry, lw, 11, () -> {
                    if (!expanded.remove(s)) {
                        expanded.add(s);
                    }
                });
            } else {
                int l = r[1];
                BuildingDefinition.Level lv = def.level(l);
                int color = l <= current ? Theme.GOOD : lv == null ? Theme.DISABLED : l == current + 1 ? Theme.ACCENT : Theme.TEXT;
                String mark = l <= current ? "• " : l == current + 1 ? "> " : "· ";
                g.text(font, mark + t("level_n", l).getString(), x + 10, ry + 2, color, false);
                if (lv != null && hovered(x, ry, lw, 11)) {
                    MutableComponent tip = Component.empty().append(t("level_n", l));
                    for (var c : lv.cost()) {
                        tip.append("\n").append(c.count() + " × ").append(new ItemStack(c.item()).getHoverName());
                    }
                    for (var q : lv.requires()) {
                        tip.append("\n").append(t("requires", ClientState.name(q.building()), q.level()));
                    }
                    g.setTooltipForNextFrame(font, font.split(tip, 200), mouseX, mouseY);
                }
            }
        }

        int dx = x + lw + 10, dw = w - lw - 10;
        int cy = top;
        g.text(font, t("progress_current", current, def.maxLevel()), dx, cy, Theme.ACCENT, false);
        cy += 12;
        int nextStage = (current / pr.sliceSize() + 1) * pr.sliceSize();
        if (current < def.maxLevel()) {
            BuildingDefinition.Stage st = def.stageAt(Math.min(def.maxLevel(), nextStage));
            Component stageName = st == null || st.name().isEmpty() ? Component.empty() : Component.literal(" — ").append(Component.translatable(st.name()));
            g.text(font, Theme.fit(font, t("progress_next_stage", Math.min(def.maxLevel(), nextStage)).copy().append(stageName).getString(), dw), dx, cy, Theme.TEXT, false);
            cy += 12;
        }
        Payloads.SiteView site = ClientState.SITES.get(def.id());
        BuildingDefinition.Level next = def.next(current);
        if (next == null) {
            cy = Theme.paragraph(g, font, t(current < def.maxLevel() ? "next_slice" : "max_level"), dx, cy, dw, Theme.MUTED);
        } else if (site != null && !site.completed()) {
            g.text(font, t("progress_in_progress", site.level(), site.done(), site.total()), dx, cy, Theme.ACCENT, false);
            cy += 12;
        } else {
            g.text(font, t("progress_missing", next.level()), dx, cy, Theme.ACCENT, false);
            cy += 12;
            boolean any = false;
            if (!ClientState.unlocked(def, next)) {
                cy = Theme.paragraph(g, font, lockReason(def, next), dx, cy, dw, Theme.BAD);
                any = true;
            }
            for (var r : next.requires()) {
                if (!ClientState.met(r)) {
                    g.text(font, Theme.fit(font, t("requires", ClientState.name(r.building()), r.level()).getString(), dw), dx, cy, Theme.BAD, false);
                    cy += 11;
                    any = true;
                }
            }
            List<String> lacking = new ArrayList<>();
            for (var c : next.cost()) {
                if (!minecraft.player.hasInfiniteMaterials() && BuildingManager.count(minecraft.player.getInventory(), c.item()) < c.count()) {
                    lacking.add(c.count() + " × " + new ItemStack(c.item()).getHoverName().getString());
                }
            }
            if (!lacking.isEmpty()) {
                g.text(font, Theme.fit(font, t("confirm_cost", String.join(", ", lacking)).getString(), dw), dx, cy, Theme.BAD, false);
                cy += 11;
                any = true;
            }
            if (!any) {
                g.text(font, t("progress_ready"), dx, cy, Theme.GOOD, false);
                cy += 11;
            }
        }
        List<ComfortDefinition> comforts = ClientState.content.comforts();
        if (comforts.isEmpty()) {
            return;
        }
        cy = Math.max(cy + 2, bottom - 11 - comforts.size() * 32 + 2);
        g.text(font, t("comforts"), dx, cy, Theme.ACCENT, false);
        cy += 11;
        for (ComfortDefinition cd : comforts) {
            if (cy + 30 > bottom) {
                break;
            }
            cy = drawComfort(g, cd, dx, cy, dw) + 2;
        }
    }

    /** The 16 shard colors, filled once their achievement is obtained. */
    private void drawShards(GuiGraphicsExtractor g, int right, int y) {
        var colors = fr.terresbrisees.shard.ShardColor.values();
        int sx = right - colors.length * 9;
        Component label = t("shards_count", ClientState.progress.shards().size(), colors.length);
        g.text(font, label, sx - font.width(label) - 4, y, Theme.MUTED, false);
        for (int i = 0; i < colors.length; i++) {
            var color = colors[i];
            int cx = sx + i * 9;
            var def = ClientState.content.shards().values().stream().filter(s -> s.color() == color).findFirst().orElse(null);
            Integer wins = def == null ? null : ClientState.progress.shards().get(def.id());
            g.fill(cx, y, cx + 8, y + 8, wins != null ? 0xFF000000 | color.rgb : Theme.PANEL);
            g.outline(cx, y, 8, 8, 0xFF000000 | color.rgb);
            if (hovered(cx, y, 8, 8)) {
                MutableComponent tip = new ItemStack(fr.terresbrisees.TerresBrisees.shard(color)).getHoverName().copy().append("\n");
                if (def == null) {
                    tip.append(t("shard_unknown"));
                } else {
                    Identifier b = def.biome();
                    tip.append(Component.translatable("biome." + b.getNamespace() + "." + b.getPath())).append("\n")
                            .append(Component.translatable(def.dungeon().name())).append("\n")
                            .append(wins != null ? t("shard_obtained", wins) : t("shard_missing"));
                }
                g.setTooltipForNextFrame(font, font.split(tip, 200), mouseX, mouseY);
            }
        }
    }

    private void selectTrack(BuildingDefinition d, ProgressionDefinition pr) {
        track = d.id();
        expanded.clear();
        int current = Math.min(ClientState.levelOf(d.id()), d.maxLevel() - 1) / pr.sliceSize();
        expanded.add(current);
        scroll = current;
    }

    private int drawComfort(GuiGraphicsExtractor g, ComfortDefinition cd, int x, int y, int w) {
        ComfortDefinition.Tier tier = ClientState.progress.comforts().contains(cd.id()) ? cd.tierAt(ClientState.levelOf(cd.building())) : null;
        Theme.panel(g, x, y, w, 30, Theme.PANEL);
        g.text(font, Theme.fit(font, Component.translatable(cd.name()).getString(), w - 90), x + 5, y + 4, tier != null ? Theme.GOOD : Theme.MUTED, false);
        if (hovered(x, y, w - 90, 14)) {
            g.setTooltipForNextFrame(font, font.split(Component.translatable(cd.description()), 200), mouseX, mouseY);
        }
        if (tier == null) {
            g.text(font, Theme.fit(font, t("requires", ClientState.name(cd.building()), cd.unlockLevel()).getString(), w - 10), x + 5, y + 18, Theme.MUTED, false);
            return y + 30;
        }
        MutableComponent terms = Component.empty();
        for (var c : tier.cost()) {
            terms.append(c.count() + " × ").append(new ItemStack(c.item()).getHoverName()).append("  ");
        }
        if (tier.requiresItem() != null) {
            terms.append(t("comfort_needs", new ItemStack(tier.requiresItem()).getHoverName())).append("  ");
        }
        if (tier.cooldownSeconds() > 0) {
            terms.append(t("comfort_cooldown", tier.cooldownSeconds()));
        }
        g.text(font, Theme.fit(font, terms.getString(), w - 10), x + 5, y + 18, Theme.TEXT, false);
        if (cd.kind() == ComfortDefinition.Kind.TELEPORT_VILLAGE) {
            int left = ClientState.progress.cooldowns().getOrDefault(cd.id(), 0)
                    - (int) ((System.currentTimeMillis() - ClientState.progressTime) / 1000);
            Identifier id = cd.id();
            button(g, x + w - 84, y + 2, 80, 13, left > 0 ? t("seconds", left) : t("teleport"), left <= 0, () -> {
                progressAction(Payloads.ProgressKind.TELEPORT, id);
                minecraft.setScreen(null);
            });
        }
        return y + 30;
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
        if (lv.cost().size() > 6) {
            int total = lv.cost().stream().mapToInt(BuildingDefinition.Cost::count).sum();
            msg.append("\n\n").append(t("confirm_cost", t("cost_summary", total, lv.cost().size())));
        } else if (!lv.cost().isEmpty()) {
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
        if (tab == Tab.ACTIVITIES) {
            activities.scroll(-(int) Math.signum(sy), mx);
            return true;
        }
        if (tab == Tab.BUILDINGS && mx < listRight) {
            buildingScroll = Math.max(0, buildingScroll - (int) Math.signum(sy));
            return true;
        }
        if (tab == Tab.QUESTS) {
            if (maxScroll > 0 && mx >= questDetailLeft) {
                scroll = Math.clamp(scroll - (int) Math.signum(sy) * 11, 0, maxScroll);
                return true;
            }
            listScroll = Math.max(0, listScroll - (int) Math.signum(sy));
            return true;
        }
        scroll = Math.clamp(scroll - (int) Math.signum(sy), 0, maxScroll);
        return true;
    }
}
