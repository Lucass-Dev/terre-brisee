package fr.terresbrisees.client.ui;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.client.ClientState;
import fr.terresbrisees.completion.CompletionManager;
import fr.terresbrisees.completion.CompletionState;
import fr.terresbrisees.data.Completion;
import fr.terresbrisees.network.Payloads;
import fr.terresbrisees.network.Payloads.CompletionKind;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/** The completion percentage, the museum, secret rooms, bosses, achievements and the endings. */
public class CompletionScreen extends BaseScreen {
    private enum Tab { OVERVIEW, MUSEUM, ROOMS, BOSSES, ACHIEVEMENTS, EXPANSION }

    private record Row(Item icon, Component name, Component status, boolean done, Component tip) {}

    private static Tab last = Tab.OVERVIEW;
    private static Identifier lastCollection;
    private static boolean wings;
    private int listScroll;
    private int listMax;
    private int listWidth;

    private final Screen parent;
    private Tab tab = last;
    private int scroll;
    private int maxScroll;
    private String entry;

    public CompletionScreen(Screen parent) {
        super(t("title"));
        this.parent = parent;
    }

    private static Component t(String key, Object... args) {
        return Component.translatable("gui.terres_brisees.completion." + key, args);
    }

    private static void send(CompletionKind kind, Identifier id, String entry) {
        ClientPacketDistributor.sendToServer(new Payloads.CompletionAction(kind, id, entry));
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (tab == Tab.MUSEUM && mx < listWidth) {
            listScroll = Math.clamp(listScroll - (int) Math.signum(sy), 0, listMax);
        } else {
            scroll = Math.clamp(scroll - (int) Math.signum(sy), 0, maxScroll);
        }
        return true;
    }

    @Override
    protected void draw(GuiGraphicsExtractor g) {
        int w = Math.min(480, width - 16), h = Math.min(290, height - 16);
        int x = (width - w) / 2, y = (height - h) / 2;
        window(g, x, y, w, h);
        button(g, x + w - 64, y + 3, 60, 14, t("back"), true, this::onClose);
        Tab[] tabs = Tab.values();
        int tw = (w - 2) / tabs.length;
        for (int i = 0; i < tabs.length; i++) {
            Tab tb = tabs[i];
            int tx = x + 1 + i * tw;
            tab(g, tx, y + 21, i == tabs.length - 1 ? x + w - 1 - tx : tw, 18, t("tab." + tb.name().toLowerCase(Locale.ROOT)), tab == tb, () -> {
                tab = last = tb;
                scroll = 0;
            });
        }
        int cx = x + 10, cy = y + 48, cw = w - 20, ch = h - 56;
        maxScroll = 0;
        Completion c = ClientState.completion;
        if (c.finale() == null) {
            return;
        }
        switch (tab) {
            case OVERVIEW -> overview(g, c.finale(), cx, cy, cw, ch);
            case MUSEUM -> museum(g, c, cx, cy, cw, ch);
            case ROOMS -> rows(g, roomRows(c), cx, cy, cw, ch);
            case BOSSES -> rows(g, bossRows(c), cx, cy, cw, ch);
            case ACHIEVEMENTS -> rows(g, achievementRows(c), cx, cy, cw, ch);
            case EXPANSION -> rows(g, expansionRows(), cx, cy, cw, ch);
        }
    }

    private void overview(GuiGraphicsExtractor g, Completion.Finale f, int x, int y, int w, int h) {
        Payloads.CompletionView v = ClientState.completed;
        g.text(font, t("percent", CompletionManager.percent(v.parts()), CompletionManager.done(v.parts()), CompletionManager.total(v.parts())),
                x, y, Theme.ACCENT, false);
        Theme.progress(g, x, y + 12, w, 6, CompletionManager.done(v.parts()), CompletionManager.total(v.parts()));
        int cy = y + 26;
        boolean two = v.parts().size() > 5;
        int cols = two ? 2 : 1, colW = two ? (w - 12) / 2 : w;
        int perCol = (v.parts().size() + cols - 1) / cols;
        for (int i = 0; i < v.parts().size(); i++) {
            CompletionManager.Part p = v.parts().get(i);
            int px = x + (i / perCol) * (colW + 12), py = cy + (i % perCol) * 14;
            String n = p.done() + " / " + p.total();
            int label = two ? labelWidth(v.parts(), i / perCol * perCol, perCol) : 130;
            g.text(font, Theme.fit(font, t("part." + p.id()).getString(), label - 4), px, py, Theme.TEXT, false);
            g.text(font, n, px + colW - font.width(n), py, p.done() >= p.total() ? Theme.GOOD : Theme.MUTED, false);
            Theme.progress(g, px + label, py + 2, Math.max(10, colW - label - (two ? 56 : 70)), 4, p.done(), p.total());
        }
        cy += perCol * 14;
        cy += 8;
        Theme.panel(g, x, cy, w, 56, Theme.PANEL);
        Component boss = Component.translatable(f.boss().boss().name());
        g.text(font, t("finale", boss), x + 8, cy + 7, Theme.ACCENT, false);
        boolean inArena = minecraft.player.level().dimension() == f.dimension();
        Component status = switch (v.finale()) {
            case LOCKED -> t("finale_locked", ClientState.name(f.requires().building()), f.requires().level());
            case OPEN -> t("finale_open");
            case DONE -> t("finale_done");
        };
        g.text(font, Theme.fit(font, status.getString(), w - 16), x + 8, cy + 19, v.finale() == CompletionState.Finale.DONE ? Theme.GOOD : Theme.TEXT, false);
        int by = cy + 33;
        if (inArena) {
            button(g, x + 8, by, 140, 16, t("leave_arena"), true, () -> {
                send(CompletionKind.LEAVE_ARENA, f.id(), "");
                minecraft.setScreen(null);
            });
        } else if (v.finale() != CompletionState.Finale.LOCKED) {
            button(g, x + 8, by, 140, 16, t(v.finale() == CompletionState.Finale.DONE ? "revisit_arena" : "enter_arena"), true, () -> {
                send(CompletionKind.ENTER_ARENA, f.id(), "");
                minecraft.setScreen(null);
            });
        }
        if (v.finale() == CompletionState.Finale.DONE) {
            button(g, x + w - 148, by, 140, 16, t("read_ending"), true, () -> minecraft.setScreen(new EndingScreen(false, this)));
        }
        cy += 62;
        Theme.panel(g, x, cy, w, Math.min(44, y + h - cy), Theme.PANEL);
        g.text(font, t("secret_ending"), x + 8, cy + 7, v.secretEnding() ? Theme.GOOD : Theme.MUTED, false);
        if (v.secretEnding()) {
            button(g, x + w - 148, cy + 14, 140, 16, t("read_ending"), true, () -> minecraft.setScreen(new EndingScreen(true, this)));
            g.text(font, Theme.fit(font, Component.translatable(f.secret().title()).getString(), w - 170), x + 8, cy + 20, Theme.TEXT, false);
        } else {
            g.text(font, Theme.fit(font, t("secret_locked").getString(), w - 16), x + 8, cy + 20, Theme.MUTED, false);
        }
    }

    private boolean has(Completion.Entry e) {
        return minecraft.player.hasInfiniteMaterials() || BuildingManager.countPlain(minecraft.player.getInventory(), e.item()) >= e.count();
    }

    private static Component entryName(Completion.Entry e) {
        return e.name().isEmpty() ? new ItemStack(e.item()).getHoverName() : Component.translatable(e.name());
    }

    private void museum(GuiGraphicsExtractor g, Completion c, int x, int y, int w, int h) {
        List<Completion.Collection> cols = c.collections().values().stream().filter(k -> (k.wing() > 0) == wings)
                .sorted(java.util.Comparator.comparingInt(Completion.Collection::wing)).toList();
        int lw = 130;
        listWidth = x + lw;
        for (int i = 0; i < 2; i++) {
            boolean on = wings == (i == 1);
            tab(g, x + i * (lw / 2), y, lw / 2, 14, t(i == 0 ? "gallery" : "wings"), on, () -> {
                if (wings != !on) {
                    wings = !wings;
                    lastCollection = null;
                    entry = null;
                    listScroll = 0;
                }
            });
        }
        if (cols.isEmpty()) {
            return;
        }
        Completion.Collection col = cols.stream().filter(k -> k.id().equals(lastCollection)).findFirst().orElse(cols.getFirst());
        lastCollection = col.id();
        var given = ClientState.completed.donations();
        int top = y + 18, rh = 20, step = 22;
        int visible = Math.max(1, (h - 18 - 12) / step);
        listMax = Math.max(0, cols.size() - visible);
        listScroll = Math.clamp(listScroll, 0, listMax);
        for (int r = 0; r < visible && listScroll + r < cols.size(); r++) {
            Completion.Collection k = cols.get(listScroll + r);
            int ly = top + r * step, rw = listMax > 0 ? lw - 5 : lw;
            boolean on = k == col, locked = !ClientState.met(k.requires());
            g.fill(x, ly, x + rw, ly + rh, on ? Theme.PANEL_LIGHT : Theme.PANEL);
            if (on) {
                g.fill(x, ly, x + 2, ly + rh, Theme.ACCENT);
            }
            g.item(new ItemStack(k.icon()), x + 4, ly + 2);
            long n = k.entries().stream().filter(e -> given.contains(e.key(k.id()))).count();
            String cnt = locked ? t("wing_locked", ClientState.name(k.requires().building()), k.requires().level()).getString()
                    : n + " / " + k.entries().size();
            int color = locked ? Theme.DISABLED : n == k.entries().size() ? Theme.GOOD : Theme.MUTED;
            g.text(font, Theme.fit(font, Component.translatable(k.name()).getString(), rw - 27), x + 23, ly + 1, locked ? Theme.MUTED : Theme.TEXT, false);
            g.text(font, Theme.fit(font, cnt, rw - 27), x + 23, ly + 11, color, false);
            clickable(x, ly, rw, rh, () -> {
                lastCollection = k.id();
                entry = null;
            });
        }
        if (listMax > 0) {
            int track = visible * step - 2, bar = Math.max(10, track * visible / cols.size());
            int by = top + (track - bar) * listScroll / listMax;
            g.fill(x + lw - 3, top, x + lw, top + track, Theme.PANEL);
            g.fill(x + lw - 3, by, x + lw, by + bar, Theme.ACCENT);
        }
        g.text(font, t("percent_short", CompletionManager.percent(ClientState.completed.parts())), x, y + h - 9, Theme.ACCENT, false);

        int dx = x + lw + 10, dw = w - lw - 10;
        int cy = y;
        g.text(font, Component.translatable(col.name()), dx, cy, Theme.ACCENT, false);
        cy += 12;
        boolean open = ClientState.met(col.requires());
        if (!open) {
            g.text(font, Component.translatable("gui.terres_brisees.requires", ClientState.name(col.requires().building()), col.requires().level()),
                    dx, cy, Theme.BAD, false);
            cy += 12;
        }
        int per = Math.max(1, dw / 22);
        boolean any = false;
        for (int i = 0; i < col.entries().size(); i++) {
            Completion.Entry e = col.entries().get(i);
            int ex = dx + (i % per) * 22, ey = cy + (i / per) * 22;
            boolean done = given.contains(e.key(col.id()));
            boolean ready = !done && has(e);
            any |= ready;
            g.fill(ex, ey, ex + 20, ey + 20, done ? 0xFF2E4A2C : Theme.PANEL);
            g.outline(ex, ey, 20, 20, e.id().equals(entry) ? Theme.ACCENT : done ? Theme.GOOD : ready ? Theme.TEXT : Theme.DISABLED);
            g.item(new ItemStack(e.item()), ex + 2, ey + 2);
            if (!done && !ready) {
                g.fill(ex + 1, ey + 1, ex + 19, ey + 19, 0xA01C1714);
            }
            if (hovered(ex, ey, 20, 20)) {
                g.setTooltipForNextFrame(font, entryName(e), mouseX, mouseY);
            }
            clickable(ex, ey, 20, 20, () -> entry = e.id());
        }
        cy += ((col.entries().size() + per - 1) / per) * 22 + 4;
        Completion.Entry sel = entry == null ? null : col.entry(entry);
        if (sel == null) {
            Theme.paragraph(g, font, Component.translatable(col.description()), dx, cy, dw, Theme.MUTED);
        } else {
            boolean done = given.contains(sel.key(col.id()));
            g.text(font, Theme.fit(font, entryName(sel).getString(), dw), dx, cy, done ? Theme.GOOD : Theme.TEXT, false);
            cy += 11;
            if (done) {
                if (!sel.text().isEmpty()) {
                    var lines = font.split(Component.translatable(sel.text()), dw);
                    for (int i = 0; i < lines.size() && cy < y + h - 30; i++) {
                        g.text(font, lines.get(i), dx, cy, Theme.MUTED, false);
                        cy += 10;
                    }
                } else {
                    g.text(font, t("donated"), dx, cy, Theme.GOOD, false);
                }
            } else {
                g.text(font, Theme.fit(font, t("needs", sel.count(), new ItemStack(sel.item()).getHoverName()).getString(), dw - 80), dx, cy,
                        has(sel) ? Theme.GOOD : Theme.BAD, false);
                button(g, dx + dw - 74, cy - 3, 74, 14, t("donate"), open && has(sel), () -> send(CompletionKind.DONATE, col.id(), sel.id()));
                cy += 14;
                if (!sel.hint().isEmpty()) {
                    Theme.paragraph(g, font, Component.translatable(sel.hint()), dx, cy, dw, Theme.MUTED);
                }
            }
        }
        button(g, dx, y + h - 18, dw, 18, t("donate_all"), open && any, () -> send(CompletionKind.DONATE_ALL, col.id(), ""));
    }

    /** Width of the widest part name of a column, so the count of each part keeps its room. */
    private int labelWidth(java.util.List<CompletionManager.Part> parts, int from, int count) {
        int w = 0;
        for (int i = from; i < Math.min(parts.size(), from + count); i++) {
            w = Math.max(w, font.width(t("part." + parts.get(i).id()).getString()) + 4);
        }
        return Math.max(92, w);
    }

    private List<Row> expansionRows() {
        List<Row> out = new ArrayList<>();
        for (var m : fr.terresbrisees.client.ExpansionClient.defs().milestones()) {
            boolean done = fr.terresbrisees.client.ExpansionClient.milestones.contains(m.id());
            MutableComponent tip = Component.translatable(m.name()).copy().append("\n")
                    .append(t("part." + m.part()).copy().withStyle(net.minecraft.ChatFormatting.GOLD)).append("\n")
                    .append(Component.translatable(m.hint()));
            out.add(new Row(m.icon(), Component.translatable(m.name()), t(done ? "obtained" : "pending"), done, tip));
        }
        return out;
    }

    private List<Row> roomRows(Completion c) {
        List<Row> out = new ArrayList<>();
        for (Completion.SecretRoom r : c.rooms().values()) {
            boolean done = ClientState.completed.rooms().contains(r.id());
            out.add(new Row(done ? Items.CHEST : Items.ENDER_CHEST, Component.translatable(r.name()), t(done ? "found" : "hidden"), done,
                    r.hint().isEmpty() ? null : Component.translatable(r.hint())));
        }
        return out;
    }

    private List<Row> bossRows(Completion c) {
        List<Row> out = new ArrayList<>();
        var done = ClientState.completed.bosses();
        for (var s : ClientState.content.shards().values()) {
            boolean d = done.contains(s.id());
            out.add(new Row(TerresBrisees.shard(s.color()), Component.translatable(s.boss().name()), t(d ? "defeated" : "undefeated"), d,
                    Component.translatable(s.dungeon().name())));
        }
        for (var b : ClientState.activities.bosses().values()) {
            boolean d = done.contains(b.id());
            out.add(new Row(b.icon(), Component.translatable(b.name()), t(d ? "defeated" : "undefeated"), d, t("optional_boss")));
        }
        Completion.Finale f = c.finale();
        boolean d = done.contains(f.id());
        out.add(new Row(Items.NETHER_STAR, Component.translatable(f.boss().boss().name()), t(d ? "defeated" : "undefeated"), d, t("final_boss")));
        return out;
    }

    private List<Row> achievementRows(Completion c) {
        List<Row> out = new ArrayList<>();
        var v = ClientState.completed;
        for (Completion.Achievement a : c.achievements().values()) {
            boolean d = v.achievements().contains(a.id());
            int goal = a.kind() == Completion.Kind.COLLECTION
                    ? (c.collections().containsKey(Identifier.parse(a.target())) ? c.collections().get(Identifier.parse(a.target())).entries().size() : 1)
                    : a.kind() == Completion.Kind.STRUCTURE || a.kind() == Completion.Kind.FINAL_BOSS ? 1 : a.count();
            Component st = d ? t("obtained") : goal > 1 ? Component.literal(v.progress().getOrDefault(a.id(), 0) + "/" + goal) : t("pending");
            MutableComponent tip = Component.translatable(a.name()).copy().append("\n")
                    .append(t("category." + a.category()).copy().withStyle(net.minecraft.ChatFormatting.GOLD)).append("\n")
                    .append(Component.translatable(a.description()));
            out.add(new Row(a.icon(), Component.translatable(a.name()), st, d, tip));
        }
        return out;
    }

    private void rows(GuiGraphicsExtractor g, List<Row> rows, int x, int y, int w, int h) {
        int rh = 22, per = Math.max(1, h / rh), total = (rows.size() + 1) / 2;
        maxScroll = Math.max(0, total - per);
        scroll = Math.clamp(scroll, 0, maxScroll);
        int cw = (w - 10) / 2;
        for (int r = 0; r < per; r++) {
            for (int k = 0; k < 2; k++) {
                int i = (scroll + r) * 2 + k;
                if (i >= rows.size()) {
                    break;
                }
                Row row = rows.get(i);
                int rx = x + k * (cw + 4), ry = y + r * rh;
                g.fill(rx, ry, rx + cw, ry + rh - 2, Theme.PANEL);
                g.item(new ItemStack(row.icon()), rx + 2, ry + 2);
                if (!row.done()) {
                    g.fill(rx + 2, ry + 2, rx + 18, ry + 18, 0x901C1714);
                }
                String st = row.status().getString();
                g.text(font, Theme.fit(font, row.name().getString(), cw - 30 - font.width(st)), rx + 22, ry + 6, row.done() ? Theme.TEXT : Theme.MUTED, false);
                g.text(font, st, rx + cw - font.width(st) - 4, ry + 6, row.done() ? Theme.GOOD : Theme.MUTED, false);
                if (row.tip() != null && hovered(rx, ry, cw, rh - 2)) {
                    g.setTooltipForNextFrame(font, font.split(row.tip(), 220), mouseX, mouseY);
                }
            }
        }
        if (maxScroll > 0) {
            int track = per * rh - 2, bar = Math.max(12, track * per / total);
            int top = y + (track - bar) * scroll / maxScroll;
            g.fill(x + w - 3, y, x + w, y + track, Theme.PANEL);
            g.fill(x + w - 3, top, x + w, top + bar, Theme.ACCENT);
        }
    }
}
