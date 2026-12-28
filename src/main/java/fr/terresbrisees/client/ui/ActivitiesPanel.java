package fr.terresbrisees.client.ui;

import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.client.ClientState;
import fr.terresbrisees.data.Activities;
import fr.terresbrisees.data.BuildingDefinition.Cost;
import fr.terresbrisees.data.BuildingDefinition.Requirement;
import fr.terresbrisees.network.Payloads;
import fr.terresbrisees.network.Payloads.ActivityKind;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/** The activities tab of the book: factions, classes, professions, hunting contracts and optional bosses. */
final class ActivitiesPanel {
    private enum Section { FACTIONS, CLASSES, METIERS, CONTRACTS, BOSSES }

    private static Section last = Section.FACTIONS;
    private static final Map<Section, Identifier> SELECTED = new EnumMap<>(Section.class);
    private static final int LIST_W = 150;
    private static final int ROW = 26;

    private final BookScreen s;
    private Section section = last;
    private int scroll;
    private int bottom;
    private int detailLeft;
    private int detailScroll;
    private int detailMax;
    private Identifier detailShown;
    private Font font;

    ActivitiesPanel(BookScreen screen) {
        s = screen;
    }

    void showFaction(Identifier id) {
        section = last = Section.FACTIONS;
        SELECTED.put(Section.FACTIONS, id);
    }

    void scroll(int d, double mouseX) {
        if (section != Section.CLASSES && section != Section.METIERS || mouseX < detailLeft) {
            scroll = Math.max(0, scroll + d);
        } else {
            detailScroll = Math.clamp(detailScroll + d * 11, 0, detailMax);
        }
    }

    private static Component t(String key, Object... args) {
        return Component.translatable("gui.terres_brisees.activity." + key, args);
    }

    private static void send(ActivityKind kind, Identifier id) {
        send(kind, id, 0);
    }

    private static void send(ActivityKind kind, Identifier id, int index) {
        ClientPacketDistributor.sendToServer(new Payloads.ActivityAction(kind, id, index));
    }

    private static boolean met(List<Requirement> reqs) {
        return reqs.stream().allMatch(ClientState::met);
    }

    private boolean has(List<Cost> costs) {
        var p = s.player();
        return p.hasInfiniteMaterials() || costs.stream().allMatch(c -> BuildingManager.count(p.getInventory(), c.item()) >= c.count());
    }

    void draw(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        font = s.font();
        bottom = y + h;
        detailLeft = x + LIST_W + 10;
        Section[] all = Section.values();
        int tw = w / all.length;
        for (int i = 0; i < all.length; i++) {
            Section sec = all[i];
            s.tab(g, x + i * tw, y - 4, i == all.length - 1 ? w - i * tw : tw, 16, t("section." + sec.name().toLowerCase(Locale.ROOT)),
                    section == sec, () -> {
                        section = last = sec;
                        scroll = 0;
                    });
        }
        int top = y + 18, hh = h - 18;
        Activities a = ClientState.activities;
        Payloads.ActivityView v = ClientState.activity;
        switch (section) {
            case FACTIONS -> {
                var f = list(g, a.factions(), x, top, hh, Activities.Faction::name, Activities.Faction::icon,
                        k -> met(k.requires()) ? Component.translatable(k.rank(v.reputation().getOrDefault(k.id(), 0)).name()) : t("locked"),
                        k -> met(k.requires()) ? Theme.ACCENT : Theme.DISABLED);
                if (f != null) {
                    faction(g, f, v, x + LIST_W + 10, top, w - LIST_W - 10, hh);
                }
            }
            case CLASSES -> vocations(g, Activities.Family.CLASSE, x, top, w, hh);
            case METIERS -> vocations(g, Activities.Family.METIER, x, top, w, hh);
            case CONTRACTS -> {
                var c = list(g, a.contracts(), x, top, hh, Activities.Contract::name, k -> egg(k.target()),
                        k -> !met(k.requires()) ? t("locked") : k.id().equals(v.contract()) ? t("contract_progress", v.kills(), k.count())
                                : ClientState.cooldown(v.contractCooldowns(), k.id()) > 0 ? t("cooldown", time(ClientState.cooldown(v.contractCooldowns(), k.id())))
                                : t("available"),
                        k -> !met(k.requires()) ? Theme.DISABLED : k.id().equals(v.contract()) ? Theme.GOOD : Theme.MUTED);
                if (c != null) {
                    contract(g, c, v, x + LIST_W + 10, top, w - LIST_W - 10, hh);
                }
            }
            case BOSSES -> {
                var b = list(g, a.bosses(), x, top, hh, Activities.OptionalBoss::name, Activities.OptionalBoss::icon,
                        k -> !met(k.requires()) ? t("locked") : v.activeBosses().contains(k.id()) ? t("boss_active")
                                : ClientState.cooldown(v.bossCooldowns(), k.id()) > 0 ? t("cooldown", time(ClientState.cooldown(v.bossCooldowns(), k.id())))
                                : t("victories", v.victories().getOrDefault(k.id(), 0)),
                        k -> !met(k.requires()) ? Theme.DISABLED : v.activeBosses().contains(k.id()) ? Theme.BAD : Theme.MUTED);
                if (b != null) {
                    boss(g, b, v, x + LIST_W + 10, top, w - LIST_W - 10, hh);
                }
            }
        }
    }

    private static Item egg(Identifier entity) {
        return BuiltInRegistries.ITEM.getOptional(entity.withSuffix("_spawn_egg")).orElse(Items.IRON_SWORD);
    }

    private static String time(int seconds) {
        return seconds >= 60 ? (seconds / 60) + " min " + (seconds % 60) + " s" : seconds + " s";
    }

    private <T> T list(GuiGraphicsExtractor g, Map<Identifier, T> map, int x, int y, int h, Function<T, String> name,
            Function<T, Item> icon, Function<T, Component> status, Function<T, Integer> color) {
        if (map.isEmpty()) {
            g.text(font, t("empty"), x, y, Theme.MUTED, false);
            return null;
        }
        List<Identifier> ids = List.copyOf(map.keySet());
        Identifier sel = SELECTED.get(section);
        if (sel == null || !map.containsKey(sel)) {
            sel = ids.getFirst();
            SELECTED.put(section, sel);
        }
        int rows = Math.max(1, h / ROW);
        scroll = Math.clamp(scroll, 0, Math.max(0, ids.size() - rows));
        for (int i = 0; i < rows && scroll + i < ids.size(); i++) {
            Identifier id = ids.get(scroll + i);
            T e = map.get(id);
            int ly = y + i * ROW;
            boolean on = id.equals(sel);
            g.fill(x, ly, x + LIST_W, ly + ROW - 2, on ? Theme.PANEL_LIGHT : Theme.PANEL);
            if (on) {
                g.fill(x, ly, x + 2, ly + ROW - 2, Theme.ACCENT);
            }
            g.item(new ItemStack(icon.apply(e)), x + 4, ly + 4);
            g.text(font, Theme.fit(font, Component.translatable(name.apply(e)).getString(), LIST_W - 28), x + 24, ly + 3, Theme.TEXT, false);
            g.text(font, Theme.fit(font, status.apply(e).getString(), LIST_W - 28), x + 24, ly + 13, color.apply(e), false);
            s.clickable(x, ly, LIST_W, ROW - 2, () -> SELECTED.put(section, id));
        }
        if (ids.size() > rows) {
            int track = rows * ROW - 2, bar = Math.max(12, track * rows / ids.size());
            int top = y + (track - bar) * scroll / (ids.size() - rows);
            g.fill(x + LIST_W + 2, y, x + LIST_W + 5, y + track, Theme.PANEL);
            g.fill(x + LIST_W + 2, top, x + LIST_W + 5, top + bar, Theme.ACCENT);
        }
        return map.get(sel);
    }

    // ------------------------------------------------------------------ shared pieces

    private int header(GuiGraphicsExtractor g, String name, String description, int x, int y, int w) {
        g.text(font, Theme.fit(font, Component.translatable(name).getString(), w), x, y, Theme.ACCENT, false);
        y += 12;
        if (!description.isEmpty()) {
            var lines = font.split(Component.translatable(description), w);
            for (int i = 0; i < Math.min(2, lines.size()); i++) {
                g.text(font, lines.get(i), x, y, Theme.MUTED, false);
                y += 10;
            }
            y += 2;
        }
        return y;
    }

    private int requires(GuiGraphicsExtractor g, List<Requirement> reqs, int x, int y, int w) {
        for (Requirement r : reqs) {
            if (!ClientState.met(r)) {
                g.text(font, Theme.fit(font, Component.translatable("gui.terres_brisees.requires", ClientState.name(r.building()), r.level())
                        .getString(), w), x, y, Theme.BAD, false);
                y += 11;
            }
        }
        return y;
    }

    /** Draws items on one line and returns the x after them. */
    private int items(GuiGraphicsExtractor g, List<Cost> list, int x, int y, int right, boolean check) {
        for (Cost c : list) {
            ItemStack st = new ItemStack(c.item());
            String n = String.valueOf(c.count());
            int cw = 18 + font.width(n) + 6;
            if (x + cw > right + 6) {
                g.text(font, "…", x, y + 4, Theme.MUTED, false);
                break;
            }
            g.item(st, x, y);
            int color = Theme.TEXT;
            if (check) {
                color = has(List.of(c)) ? Theme.GOOD : Theme.BAD;
            }
            g.text(font, n, x + 18, y + 4, color, false);
            if (s.hovered(x, y, cw, 16)) {
                g.setTooltipForNextFrame(font, Component.literal(c.count() + " × ").append(st.getHoverName()), s.mouseX, s.mouseY);
            }
            x += cw;
        }
        return x;
    }

    private int labeled(GuiGraphicsExtractor g, Component label, List<Cost> list, int x, int y, int w, boolean check) {
        g.text(font, label, x, y + 4, Theme.ACCENT, false);
        items(g, list, x + font.width(label) + 6, y, x + w, check);
        return y + 18;
    }

    private int reputationLine(GuiGraphicsExtractor g, Identifier faction, int gain, int x, int y, int w) {
        Activities.Faction f = faction == null ? null : ClientState.activities.factions().get(faction);
        if (f == null || gain <= 0) {
            return y;
        }
        g.text(font, Theme.fit(font, t("gain_faction", gain, Component.translatable(f.name())).getString(), w), x, y, Theme.TEXT, false);
        return y + 11;
    }

    // ------------------------------------------------------------------ sections

    private void faction(GuiGraphicsExtractor g, Activities.Faction f, Payloads.ActivityView v, int x, int y, int w, int h) {
        int rep = v.reputation().getOrDefault(f.id(), 0);
        int cy = header(g, f.name(), f.description(), x, y, w);
        cy = requires(g, f.requires(), x, cy, w);
        Activities.Rank rank = f.rank(rep), next = f.next(rep);
        g.text(font, t("reputation", rep, Component.translatable(rank.name())), x, cy, Theme.TEXT, false);
        cy += 11;
        Theme.progress(g, x, cy, w, 4, next == null ? 1 : rep - rank.reputation(), next == null ? 1 : next.reputation() - rank.reputation());
        cy += 8;
        boolean open = met(f.requires());
        Activities.Request r = f.request(v.requests().getOrDefault(f.id(), 0), rep);
        g.text(font, Theme.fit(font, t("request", Component.translatable(r.name()), r.gain()).getString(), w), x, cy, Theme.ACCENT, false);
        cy += 11;
        items(g, r.items(), x, cy, x + w - 76, true);
        s.button(g, x + w - 72, cy, 72, 16, t("fulfill"), open && has(r.items()), () -> send(ActivityKind.FULFILL, f.id()));
        cy += 18;
        if (!r.reward().isEmpty()) {
            cy = labeled(g, t("reward"), r.reward(), x, cy, w, false);
        }
        cy += 2;
        g.text(font, t("trades"), x, cy, Theme.ACCENT, false);
        cy += 11;
        for (int i = 0; i < f.trades().size() && cy + 18 <= y + h; i++) {
            Activities.Trade tr = f.trades().get(i);
            int idx = i;
            g.fill(x, cy - 1, x + w, cy + 17, Theme.PANEL);
            int ex = items(g, tr.cost(), x + 2, cy, x + w - 140, true);
            g.text(font, "→", ex, cy + 4, Theme.MUTED, false);
            items(g, tr.reward(), ex + 12, cy, x + w - 76, false);
            if (rep < tr.reputation()) {
                String need = t("needs_reputation", tr.reputation()).getString();
                g.text(font, need, x + w - font.width(need) - 4, cy + 4, Theme.DISABLED, false);
            } else {
                s.button(g, x + w - 72, cy, 72, 16, t("trade"), open && has(tr.cost()), () -> send(ActivityKind.TRADE, f.id(), idx));
            }
            cy += 19;
        }
    }

    private void vocations(GuiGraphicsExtractor g, Activities.Family family, int x, int y, int w, int h) {
        Payloads.ActivityView v = ClientState.activity;
        Map<Identifier, Activities.Vocation> map = new LinkedHashMap<>();
        ClientState.activities.vocations().values().stream().filter(k -> k.family() == family).forEach(k -> map.put(k.id(), k));
        var sel = list(g, map, x, y, h, Activities.Vocation::name, Activities.Vocation::icon,
                k -> v.vocations().contains(k.id()) ? t("level", k.level(v.xp().getOrDefault(k.id(), 0)))
                        : v.quests().containsKey(k.id()) ? t("quest_running") : t("to_unlock"),
                k -> v.vocations().contains(k.id()) ? Theme.GOOD : v.quests().containsKey(k.id()) ? Theme.ACCENT : Theme.MUTED);
        if (sel != null) {
            vocation(g, sel, v, x + LIST_W + 10, y, w - LIST_W - 10, h);
        }
    }

    /** The sheet of a class or profession scrolls, so a long rank description never leaves the window. */
    private void vocation(GuiGraphicsExtractor g, Activities.Vocation p, Payloads.ActivityView v, int x, int y, int w, int h) {
        if (!p.id().equals(detailShown)) {
            detailShown = p.id();
            detailScroll = 0;
        }
        boolean held = v.vocations().contains(p.id());
        int view = held && v.chosen() ? h : h - 22;
        int building = ClientState.levelOf(p.building());
        g.enableScissor(x, y, x + w, y + view);
        int cy = header(g, p.name(), p.description(), x, y - detailScroll, w);
        g.text(font, Theme.fit(font, t("linked_building", ClientState.name(p.building()), building).getString(), w), x, cy,
                building > 0 ? Theme.TEXT : Theme.MUTED, false);
        cy += 12;
        cy = held ? held(g, p, v, building, x, cy, w) : quest(g, p, v, x, cy, w);
        g.disableScissor();
        detailMax = Math.max(0, cy + detailScroll - y - view);
        detailScroll = Math.min(detailScroll, detailMax);
        if (detailMax > 0) {
            int bar = Math.max(12, view * view / (view + detailMax));
            int by = y + (view - bar) * detailScroll / detailMax;
            g.fill(x + w + 2, y, x + w + 5, y + view, Theme.PANEL);
            g.fill(x + w + 2, by, x + w + 5, by + bar, Theme.ACCENT);
        }
        if (!v.chosen()) {
            s.button(g, x, y + h - 18, w, 18, t("start_choice"), true,
                    () -> Minecraft.getInstance().setScreen(new VocationStartScreen(s)));
        } else if (!held) {
            questButton(g, p, v, building, x, w);
        }
    }

    private int held(GuiGraphicsExtractor g, Activities.Vocation p, Payloads.ActivityView v, int building, int x, int cy, int w) {
        int xp = v.xp().getOrDefault(p.id(), 0);
        int level = p.level(xp);
        Activities.VocationLevel lv = p.at(level);
        boolean max = level >= p.levels().size();
        boolean capped = !max && level >= p.cap(building);
        g.text(font, t("level_of", level, p.levels().size()), x, cy, Theme.TEXT, false);
        String count = max ? t("max_level").getString() : xp + " / " + p.at(level + 1).xp() + " XP";
        g.text(font, count, x + w - font.width(count), cy, Theme.MUTED, false);
        cy += 11;
        Theme.progress(g, x, cy, w, 4, max ? 1 : xp - lv.xp(), max ? 1 : p.at(level + 1).xp() - lv.xp());
        cy += 9;
        if (capped) {
            for (var line : font.split(t("capped", level + 1, ClientState.name(p.building()), p.at(level + 1).building()), w)) {
                g.text(font, line, x, cy, Theme.BAD, false);
                cy += 10;
            }
            cy += 2;
        }
        g.text(font, t("bonus_current"), x, cy, Theme.ACCENT, false);
        cy += 11;
        cy = bonus(g, p, lv, x, cy, w);
        if (!max) {
            cy += 3;
            Activities.VocationLevel n = p.at(level + 1);
            g.text(font, Theme.fit(font, (n.building() > 0 ? t("bonus_next_building", level + 1, n.building()) : t("bonus_next", level + 1))
                    .getString(), w), x, cy, Theme.ACCENT, false);
            cy += 11;
            cy = bonus(g, p, n, x, cy, w);
            if (!n.reward().isEmpty()) {
                cy = labeled(g, t("reward"), n.reward(), x, cy, w, false);
            }
        }
        return cy;
    }

    private int quest(GuiGraphicsExtractor g, Activities.Vocation p, Payloads.ActivityView v, int x, int cy, int w) {
        List<Integer> progress = v.quests().get(p.id());
        g.text(font, t("unlock_quest"), x, cy, Theme.ACCENT, false);
        cy += 11;
        for (int i = 0; i < p.quest().goals().size(); i++) {
            Activities.Goal goal = p.quest().goals().get(i);
            int done = progress == null || i >= progress.size() ? 0 : progress.get(i);
            boolean kill = goal.kind() == Activities.GoalKind.KILL;
            Identifier target = Identifier.parse(goal.target());
            Item icon = kill ? egg(target) : BuiltInRegistries.ITEM.getValue(target);
            Component name = kill ? BuiltInRegistries.ENTITY_TYPE.getValue(target).getDescription() : new ItemStack(icon).getHoverName();
            g.item(new ItemStack(icon), x, cy - 1);
            String count = done + " / " + goal.count();
            g.text(font, Theme.fit(font, t(kill ? "goal_kill" : "goal_collect", name).getString(), w - 26 - font.width(count)),
                    x + 20, cy + 3, done >= goal.count() ? Theme.GOOD : Theme.TEXT, false);
            g.text(font, count, x + w - font.width(count), cy + 3, done >= goal.count() ? Theme.GOOD : Theme.MUTED, false);
            cy += 17;
        }
        if (!p.quest().reward().isEmpty()) {
            cy = labeled(g, t("reward"), p.quest().reward(), x, cy, w, false);
        }
        return cy;
    }

    private void questButton(GuiGraphicsExtractor g, Activities.Vocation p, Payloads.ActivityView v, int building, int x, int w) {
        List<Integer> progress = v.quests().get(p.id());
        boolean deliverable = false;
        for (int i = 0; i < p.quest().goals().size(); i++) {
            Activities.Goal goal = p.quest().goals().get(i);
            int done = progress == null || i >= progress.size() ? 0 : progress.get(i);
            deliverable |= goal.kind() == Activities.GoalKind.COLLECT && done < goal.count()
                    && (s.player().hasInfiniteMaterials() || BuildingManager.countPlain(s.player().getInventory(),
                            BuiltInRegistries.ITEM.getValue(Identifier.parse(goal.target()))) > 0);
        }
        int by = bottom - 18;
        if (progress == null) {
            s.button(g, x, by, w, 18, building > 0 ? t("start_quest") : t("build_first", ClientState.name(p.building())), building > 0,
                    () -> send(ActivityKind.START_VOCATION_QUEST, p.id()));
        } else if (p.quest().goals().stream().anyMatch(goal -> goal.kind() == Activities.GoalKind.COLLECT)) {
            s.button(g, x, by, w, 18, t("deliver"), deliverable, () -> send(ActivityKind.DELIVER_VOCATION, p.id()));
        } else {
            g.text(font, t("quest_running"), x, by + 5, Theme.ACCENT, false);
        }
    }

    private int bonus(GuiGraphicsExtractor g, Activities.Vocation p, Activities.VocationLevel lv, int x, int y, int w) {
        if (lv.bonus() <= 0 && lv.effect() == null) {
            g.text(font, t("no_bonus"), x, y, Theme.MUTED, false);
            return y + 11;
        }
        if (lv.bonus() > 0) {
            g.text(font, Theme.fit(font, t("bonus." + p.bonus().name().toLowerCase(Locale.ROOT), Math.round(lv.bonus() * 100)).getString(), w),
                    x, y, Theme.GOOD, false);
            y += 11;
        }
        if (lv.effect() != null) {
            var e = BuiltInRegistries.MOB_EFFECT.getValue(lv.effect());
            g.text(font, Theme.fit(font, t("bonus_effect", e.getDisplayName(), lv.amplifier() + 1).getString(), w), x, y, Theme.GOOD, false);
            y += 11;
        }
        return y;
    }

    private void contract(GuiGraphicsExtractor g, Activities.Contract c, Payloads.ActivityView v, int x, int y, int w, int h) {
        int cy = header(g, c.name(), c.description(), x, y, w);
        cy = requires(g, c.requires(), x, cy, w);
        boolean active = c.id().equals(v.contract());
        Component target = BuiltInRegistries.ENTITY_TYPE.getValue(c.target()).getDescription();
        g.text(font, Theme.fit(font, Component.translatable("gui.terres_brisees.objective.kill", c.count(), target).getString(), w - 40),
                x, cy, Theme.TEXT, false);
        String count = (active ? v.kills() : 0) + "/" + c.count();
        g.text(font, count, x + w - font.width(count), cy, Theme.ACCENT, false);
        cy += 11;
        Theme.progress(g, x, cy, w, 4, active ? v.kills() : 0, c.count());
        cy += 10;
        cy = labeled(g, t("reward"), c.reward(), x, cy, w, false);
        cy = reputationLine(g, c.faction(), c.reputation(), x, cy, w);
        cy += 3;
        g.text(font, t("contracts_done", v.contractsDone().getOrDefault(c.id(), 0)), x, cy, Theme.MUTED, false);
        int by = y + h - 18;
        int left = ClientState.cooldown(v.contractCooldowns(), c.id());
        if (active) {
            s.button(g, x, by, w, 18, t("abandon"), true, () -> send(ActivityKind.ABANDON_CONTRACT, c.id()));
        } else if (v.contract() != null && ClientState.activities.contracts().containsKey(v.contract())) {
            s.button(g, x, by, w, 18, t("contract_busy"), false, () -> {});
        } else if (left > 0) {
            s.button(g, x, by, w, 18, t("cooldown", time(left)), false, () -> {});
        } else {
            s.button(g, x, by, w, 18, t("accept_contract"), met(c.requires()), () -> send(ActivityKind.ACCEPT_CONTRACT, c.id()));
        }
    }

    private void boss(GuiGraphicsExtractor g, Activities.OptionalBoss b, Payloads.ActivityView v, int x, int y, int w, int h) {
        int cy = header(g, b.name(), b.description(), x, y, w);
        cy = requires(g, b.requires(), x, cy, w);
        var def = b.def().boss();
        g.text(font, t("boss_stats", (int) def.health(), (int) def.damage()), x, cy, Theme.TEXT, false);
        cy += 11;
        boolean here = s.player().level().dimension() == b.dimension();
        g.text(font, Theme.fit(font, t("boss_where", Component.translatableWithFallback("dimension_name.terres_brisees." + b.dimension().identifier().getNamespace() + "." + b.dimension().identifier().getPath(),
                b.dimension().identifier().getPath()), b.villageDistance()).getString(), w), x, cy, here ? Theme.TEXT : Theme.BAD, false);
        cy += 13;
        cy = labeled(g, t("offering"), b.offering(), x, cy, w, true);
        if (!b.lootPreview().isEmpty()) {
            cy = labeled(g, t("loot"), b.lootPreview(), x, cy, w, false);
        }
        cy = reputationLine(g, b.faction(), b.reputation(), x, cy, w);
        cy += 3;
        g.text(font, t("victories", v.victories().getOrDefault(b.id(), 0)), x, cy, Theme.MUTED, false);
        int by = y + h - 18;
        int left = ClientState.cooldown(v.bossCooldowns(), b.id());
        if (v.activeBosses().contains(b.id())) {
            s.button(g, x, by, w, 18, t("boss_active"), false, () -> {});
        } else if (left > 0) {
            s.button(g, x, by, w, 18, t("cooldown", time(left)), false, () -> {});
        } else {
            s.button(g, x, by, w, 18, t("summon"), met(b.requires()) && here && has(b.offering()),
                    () -> s.ask(t("summon_title"), t("summon_confirm", Component.translatable(b.name())), t("summon"),
                            () -> send(ActivityKind.SUMMON_BOSS, b.id())));
        }
    }
}
