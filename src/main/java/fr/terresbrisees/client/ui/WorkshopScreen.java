package fr.terresbrisees.client.ui;

import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.client.ClientState;
import fr.terresbrisees.data.Activities;
import fr.terresbrisees.data.BuildingDefinition.Cost;
import fr.terresbrisees.data.BuildingDefinition.Requirement;
import fr.terresbrisees.data.Workshops.Effect;
import fr.terresbrisees.data.Workshops.Kind;
import fr.terresbrisees.data.Workshops.Service;
import fr.terresbrisees.data.Workshops.Workshop;
import fr.terresbrisees.network.Payloads;
import fr.terresbrisees.shard.ShardColor;
import fr.terresbrisees.workshop.WorkshopRules;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/** The services of the secondary buildings. */
public class WorkshopScreen extends BaseScreen {
    private static Identifier last;
    private static final int LIST_W = 124;
    private static final int ROW = 24;
    private static final int SERVICE = 34;

    private final Screen parent;
    private int listScroll;
    private int scroll;
    private int maxScroll;
    private int listRight;
    private Identifier shard;

    public WorkshopScreen(Screen parent, Identifier workshop) {
        super(t("title"));
        this.parent = parent;
        if (workshop != null) {
            last = workshop;
        }
        if (!ClientState.workshops.workshops().isEmpty()) {
            Identifier id = last != null ? last : ClientState.workshops.workshops().keySet().iterator().next();
            ClientPacketDistributor.sendToServer(new Payloads.WorkshopAction(id, ""));
        }
        int i = last == null ? 0 : List.copyOf(ClientState.workshops.workshops().keySet()).indexOf(last);
        listScroll = Math.max(0, i - 4);
    }

    private static Component t(String key, Object... args) {
        return Component.translatable("gui.terres_brisees.workshop." + key, args);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        int d = -(int) Math.signum(sy);
        if (mx < listRight) {
            listScroll = Math.max(0, listScroll + d);
        } else {
            scroll = Math.clamp(scroll + d, 0, maxScroll);
        }
        return true;
    }

    @Override
    protected void draw(GuiGraphicsExtractor g) {
        int w = Math.min(480, width - 16), h = Math.min(290, height - 16);
        int x = (width - w) / 2, y = (height - h) / 2;
        window(g, x, y, w, h);
        button(g, x + w - 64, y + 3, 60, 14, Component.translatable("gui.terres_brisees.completion.back"), true, this::onClose);
        var all = ClientState.workshops.workshops();
        if (all.isEmpty()) {
            return;
        }
        List<Workshop> list = List.copyOf(all.values());
        Workshop sel = last == null ? null : all.get(last);
        if (sel == null) {
            sel = list.stream().filter(k -> ClientState.levelOf(k.building()) > 0).findFirst().orElse(list.getFirst());
            last = sel.id();
        }
        int cx = x + 8, cy = y + 28, ch = h - 36;
        int rows = Math.max(1, ch / ROW);
        listScroll = Math.clamp(listScroll, 0, Math.max(0, list.size() - rows));
        listRight = cx + LIST_W + 5;
        for (int i = 0; i < rows && listScroll + i < list.size(); i++) {
            Workshop k = list.get(listScroll + i);
            int ly = cy + i * ROW;
            boolean on = k == sel;
            int lv = ClientState.levelOf(k.building());
            g.fill(cx, ly, cx + LIST_W, ly + ROW - 2, on ? Theme.PANEL_LIGHT : Theme.PANEL);
            if (on) {
                g.fill(cx, ly, cx + 2, ly + ROW - 2, Theme.ACCENT);
            }
            g.item(new ItemStack(k.icon()), cx + 4, ly + 3);
            g.text(font, Theme.fit(font, ClientState.name(k.building()).getString(), LIST_W - 26), cx + 23, ly + 2, lv > 0 ? Theme.TEXT : Theme.MUTED, false);
            g.text(font, lv > 0 ? Component.translatable("gui.terres_brisees.level_n", lv) : t("unbuilt"), cx + 23, ly + 12,
                    lv > 0 ? Theme.GOOD : Theme.DISABLED, false);
            clickable(cx, ly, LIST_W, ROW - 2, () -> {
                last = k.id();
                scroll = 0;
                shard = null;
            });
        }
        if (list.size() > rows) {
            int track = rows * ROW - 2, bar = Math.max(12, track * rows / list.size());
            int top = cy + (track - bar) * listScroll / (list.size() - rows);
            g.fill(cx + LIST_W + 2, cy, cx + LIST_W + 5, cy + track, Theme.PANEL);
            g.fill(cx + LIST_W + 2, top, cx + LIST_W + 5, top + bar, Theme.ACCENT);
        }
        detail(g, sel, cx + LIST_W + 10, cy, w - LIST_W - 26, ch);
    }

    private void detail(GuiGraphicsExtractor g, Workshop w, int x, int y, int dw, int h) {
        Payloads.WorkshopView v = ClientState.workshop;
        int lv = ClientState.levelOf(w.building());
        g.text(font, Theme.fit(font, ClientState.name(w.building()).getString(), dw), x, y, Theme.ACCENT, false);
        int cy = y + 12;
        Component status = status(w, v, lv);
        if (status != null) {
            g.text(font, Theme.fit(font, status.getString(), dw), x, cy, Theme.TEXT, false);
            cy += 11;
        } else if (!w.description().isEmpty()) {
            var lines = font.split(Component.translatable(w.description()), dw);
            for (int i = 0; i < Math.min(2, lines.size()); i++) {
                g.text(font, lines.get(i), x, cy, Theme.MUTED, false);
                cy += 10;
            }
            cy += 1;
        }
        if (lv <= 0) {
            g.text(font, Theme.fit(font, Component.translatable("gui.terres_brisees.requires", ClientState.name(w.building()), 1).getString(), dw),
                    x, cy, Theme.BAD, false);
            cy += 11;
        }
        int bottom = y + h;
        Component result = ClientState.RESULTS.get(w.id());
        if (result != null) {
            var lines = font.split(result, dw - 8);
            int n = Math.min(5, lines.size());
            int rh = n * 10 + 6;
            bottom -= rh;
            Theme.panel(g, x, bottom, dw, rh, Theme.PANEL_LIGHT);
            for (int i = 0; i < n; i++) {
                g.text(font, lines.get(i), x + 4, bottom + 4 + i * 10, Theme.ACCENT, false);
            }
            if (lines.size() > n && hovered(x, bottom, dw, rh)) {
                g.setTooltipForNextFrame(font, font.split(result, 260), mouseX, mouseY);
            }
            bottom -= 4;
        }
        List<Service> shown = new ArrayList<>();
        List<Service> exhibits = new ArrayList<>();
        for (Service s : w.services()) {
            switch (s.kind()) {
                case EXHIBIT -> exhibits.add(s);
                case RETRIEVE, ATTUNE -> {}
                default -> {
                    if (WorkshopRules.offered(w, s, lv, v.done()) && (fr.terresbrisees.client.ExpansionClient.inSeason(s.season()) || v.growing().containsKey(s.key(w.id())))) {
                        shown.add(s);
                    }
                }
            }
        }
        if (!exhibits.isEmpty()) {
            cy = sanctuary(g, w, v, lv, exhibits, x, cy, dw);
        }
        int rows = Math.max(1, (bottom - cy) / SERVICE);
        maxScroll = Math.max(0, shown.size() - rows);
        scroll = Math.clamp(scroll, 0, maxScroll);
        int sw = maxScroll > 0 ? dw - 6 : dw;
        for (int i = 0; i < rows && scroll + i < shown.size(); i++) {
            service(g, w, shown.get(scroll + i), v, lv, x, cy + i * SERVICE, sw);
        }
        if (maxScroll > 0) {
            int track = rows * SERVICE - 2, bar = Math.max(12, track * rows / shown.size());
            int top = cy + (track - bar) * scroll / maxScroll;
            g.fill(x + dw - 3, cy, x + dw, cy + track, Theme.PANEL);
            g.fill(x + dw - 3, top, x + dw, top + bar, Theme.ACCENT);
        }
    }

    private Component status(Workshop w, Payloads.WorkshopView v, int lv) {
        if (lv <= 0) {
            return null;
        }
        for (Service s : w.services()) {
            switch (s.kind()) {
                case BUY, SELL -> {
                    return t("status.market", v.day() + 1, BuildingManager.count(minecraft.player.getInventory(), w.currency()));
                }
                case GUARD -> {
                    int alarm = ClientState.workshopLeft(v.alarm());
                    Component base = t("status.guards", v.guards(), w.table("guards", lv, lv) + (fr.terresbrisees.client.ExpansionClient.relic(w.building()) ? 2 : 0), w.table("defense_radius", lv, 16 + 8 * lv));
                    return alarm > 0 ? base.copy().append(" · ").append(t("status.alarm", alarm)) : base;
                }
                case EXHIBIT -> {
                    Component base = t("status.exhibits", v.exhibited().size(), w.table("slots", lv, lv * 3) + (fr.terresbrisees.client.ExpansionClient.relic(w.building()) ? 3 : 0));
                    if (!v.attuned().isEmpty()) {
                        return base.copy().append(" · ").append(t("status.attuned",
                                new ItemStack(fr.terresbrisees.TerresBrisees.shard(ShardColor.byId(v.attuned()))).getHoverName()));
                    }
                    return base;
                }
                case GROW -> {
                    return t("status.plots", v.growing().size(), w.table("plots", lv, lv));
                }
                case RESEARCH -> {
                    long n = w.services().stream().filter(k -> k.kind() == Kind.RESEARCH && v.research().contains(k.key(w.id()))).count();
                    long total = w.services().stream().filter(k -> k.kind() == Kind.RESEARCH).count();
                    return t("status.research", n, total);
                }
                case LEARN -> {
                    long n = w.services().stream().filter(k -> k.kind() == Kind.LEARN && v.known().contains(k.key(w.id()))).count();
                    long total = w.services().stream().filter(k -> k.kind() == Kind.LEARN).count();
                    return t("status.known", n, total);
                }
                default -> {}
            }
        }
        return null;
    }

    private int sanctuary(GuiGraphicsExtractor g, Workshop w, Payloads.WorkshopView v, int lv, List<Service> exhibits, int x, int y, int dw) {
        int per = Math.max(1, dw / 20);
        for (int i = 0; i < exhibits.size(); i++) {
            Service s = exhibits.get(i);
            int ex = x + (i % per) * 20, ey = y + (i / per) * 20;
            boolean on = v.exhibited().contains(s.target());
            boolean have = BuildingManager.count(minecraft.player.getInventory(), s.icon()) > 0;
            g.fill(ex, ey, ex + 18, ey + 18, on ? 0xFF2E4A2C : Theme.PANEL);
            g.outline(ex, ey, 18, 18, s.target().equals(shard) ? Theme.ACCENT : on ? Theme.GOOD : have ? Theme.TEXT : Theme.DISABLED);
            g.item(new ItemStack(s.icon()), ex + 1, ey + 1);
            if (!on && !have) {
                g.fill(ex + 1, ey + 1, ex + 17, ey + 17, 0xA01C1714);
            }
            if (hovered(ex, ey, 18, 18)) {
                MutableComponent tip = new ItemStack(s.icon()).getHoverName().copy();
                Effect e = w.attunements().get(s.target().getPath());
                if (e != null) {
                    tip.append("\n").append(t("attune_effect", BuiltInRegistries.MOB_EFFECT.getValue(e.effect()).getDisplayName()));
                }
                g.setTooltipForNextFrame(font, font.split(tip, 200), mouseX, mouseY);
            }
            clickable(ex, ey, 18, 18, () -> shard = s.target());
        }
        y += ((exhibits.size() + per - 1) / per) * 20 + 2;
        Service ex = exhibits.stream().filter(s -> s.target().equals(shard)).findFirst().orElse(null);
        if (ex == null) {
            g.text(font, Theme.fit(font, t("pick_shard").getString(), dw), x, y + 4, Theme.MUTED, false);
            return y + 20;
        }
        boolean open = lv >= ex.level();
        int bw = (dw - 4) / 2;
        if (!v.exhibited().contains(ex.target())) {
            button(g, x, y, dw, 16, t("kind.exhibit"), open && has(List.of(new Cost(ex.icon(), 1))), () -> send(w, ex));
        } else {
            for (Service s : w.services()) {
                if (!ex.target().equals(s.target())) {
                    continue;
                }
                if (s.kind() == Kind.ATTUNE) {
                    boolean mine = v.attuned().equals(s.target().getPath());
                    button(g, x, y, bw, 16, t(mine ? "attuned" : "kind.attune"), open && !mine && has(s.cost()), () -> send(w, s));
                    if (hovered(x, y, bw, 16) && !s.cost().isEmpty()) {
                        g.setTooltipForNextFrame(font, font.split(tip(w, s, lv), 220), mouseX, mouseY);
                    }
                } else if (s.kind() == Kind.RETRIEVE) {
                    button(g, x + bw + 4, y, dw - bw - 4, 16, t("kind.retrieve"), open, () -> send(w, s));
                }
            }
        }
        return y + 20;
    }

    private static void send(Workshop w, Service s) {
        ClientPacketDistributor.sendToServer(new Payloads.WorkshopAction(w.id(), s.id()));
    }

    private boolean has(List<Cost> costs) {
        var p = minecraft.player;
        return p.hasInfiniteMaterials() || costs.stream().allMatch(c -> BuildingManager.count(p.getInventory(), c.item()) >= c.count());
    }

    private boolean hasShards(int n) {
        return n <= 0 || minecraft.player.hasInfiniteMaterials() || WorkshopRules.shards(minecraft.player.getInventory()) >= n;
    }

    private static String time(int seconds) {
        return seconds >= 60 ? (seconds / 60) + " min " + (seconds % 60) + " s" : seconds + " s";
    }

    private Component blocker(Workshop w, Service s, Payloads.WorkshopView v, int lv) {
        if (lv < s.level()) {
            return Component.translatable("gui.terres_brisees.level_n", s.level());
        }
        for (Requirement r : s.requires()) {
            if (!ClientState.met(r)) {
                return t("needs", ClientState.name(r.building()), r.level());
            }
        }
        if (!s.unlock().isEmpty() && !v.research().contains(s.unlock()) && !v.known().contains(s.unlock())) {
            return t("hidden");
        }
        if (s.faction() != null && s.minReputation() > 0 && ClientState.activity.reputation().getOrDefault(s.faction(), 0) < s.minReputation()) {
            return Component.translatable("gui.terres_brisees.activity.needs_reputation", s.minReputation());
        }
        return null;
    }

    private void service(GuiGraphicsExtractor g, Workshop w, Service s, Payloads.WorkshopView v, int lv, int x, int y, int sw) {
        String key = s.key(w.id());
        g.fill(x, y, x + sw, y + SERVICE - 2, Theme.PANEL);
        boolean hidden = !s.unlock().isEmpty() && !v.research().contains(s.unlock()) && !v.known().contains(s.unlock());
        int bw = 70;
        int bx = x + sw - bw - 3;
        if (hidden) {
            g.text(font, "?", x + 8, y + 12, Theme.DISABLED, false);
            g.text(font, t("hidden_name"), x + 22, y + 4, Theme.DISABLED, false);
            Service from = source(s.unlock());
            if (from != null) {
                g.text(font, Theme.fit(font, t("hidden_from", Component.translatable(from.name())).getString(), sw - 26), x + 22, y + 17,
                        Theme.MUTED, false);
            }
            return;
        }
        g.item(new ItemStack(s.icon()), x + 3, y + 8);
        int tx = x + 22, tw = bx - tx - 4;
        Component block = blocker(w, s, v, lv);
        String title = Component.translatable(s.name()).getString();
        if (WorkshopRules.market(s.kind())) {
            int trend = v.trends().getOrDefault(key, 0);
            String tr = (trend > 0 ? "+" : "") + trend + " %";
            int trw = font.width(tr);
            g.text(font, tr, tx + tw - trw, y + 3, trend > 0 ? Theme.BAD : trend < 0 ? Theme.GOOD : Theme.MUTED, false);
            g.text(font, Theme.fit(font, title, tw - trw - 4), tx, y + 3, block == null ? Theme.TEXT : Theme.MUTED, false);
        } else {
            g.text(font, Theme.fit(font, title, tw), tx, y + 3, block == null ? Theme.TEXT : Theme.MUTED, false);
        }
        List<Cost> cost = s.cost(), out = s.output();
        if (WorkshopRules.market(s.kind())) {
            List<Cost> money = List.of(new Cost(w.currency(), v.prices().getOrDefault(key, s.price())));
            if (s.kind() == Kind.BUY) {
                cost = money;
            } else {
                out = money;
            }
        }
        if (s.kind() == Kind.HUNT) {
            Activities.Contract c = ClientState.activities.contracts().get(s.target());
            if (c != null) {
                out = c.reward();
            }
        }
        int ix = tx, iy = y + 13;
        if (s.shards() > 0) {
            ItemStack st = new ItemStack(fr.terresbrisees.TerresBrisees.shard(ShardColor.VIOLET));
            g.item(st, ix, iy);
            String n = String.valueOf(s.shards());
            g.text(font, n, ix + 17, iy + 4, hasShards(s.shards()) ? Theme.GOOD : Theme.BAD, false);
            ix += 17 + font.width(n) + 4;
        }
        ix = items(g, cost, ix, iy, bx - 4, true);
        if (!out.isEmpty()) {
            if (!cost.isEmpty() || s.shards() > 0) {
                g.text(font, "→", ix, iy + 4, Theme.MUTED, false);
                ix += 10;
            }
            items(g, out, ix, iy, bx - 4, false);
        } else if (cost.isEmpty() && s.shards() == 0) {
            g.text(font, Theme.fit(font, Component.translatable(s.description()).getString(), tw), ix, iy + 4, Theme.MUTED, false);
        }
        if (hovered(x, y, bx - x - 2, SERVICE - 2)) {
            g.setTooltipForNextFrame(font, font.split(tip(w, s, lv), 230), mouseX, mouseY);
        }
        int by = y + 8;
        boolean known = (s.kind() == Kind.RESEARCH && v.research().contains(key)) || (s.kind() == Kind.LEARN && v.known().contains(key));
        int left = ClientState.workshopLeft(v.cooldowns().getOrDefault(key, 0));
        if (known) {
            button(g, bx, by, bw, 16, t("known"), false, () -> {});
        } else if (block != null) {
            g.text(font, Theme.fit(font, block.getString(), bw), bx, by + 4, Theme.BAD, false);
            if (hovered(bx, by, bw, 16)) {
                g.setTooltipForNextFrame(font, block, mouseX, mouseY);
            }
        } else if (s.kind() == Kind.GROW && v.growing().containsKey(key)) {
            int gl = ClientState.workshopLeft(v.growing().get(key));
            button(g, bx, by, bw, 16, gl > 0 ? Component.literal(time(gl)) : t("harvest"), gl <= 0, () -> send(w, s));
        } else if (s.kind() == Kind.HUNT && s.target().equals(ClientState.activity.contract())) {
            Activities.Contract c = ClientState.activities.contracts().get(s.target());
            button(g, bx, by, bw, 16, Component.literal(ClientState.activity.kills() + "/" + (c == null ? 0 : c.count())), false, () -> {});
        } else if (left > 0) {
            button(g, bx, by, bw, 16, Component.literal(time(left)), false, () -> {});
        } else {
            button(g, bx, by, bw, 16, t("kind." + s.kind().name().toLowerCase(Locale.ROOT)), has(cost) && hasShards(s.shards()), () -> send(w, s));
        }
    }

    private static Service source(String unlock) {
        for (Workshop o : ClientState.workshops.workshops().values()) {
            for (Service s : o.services()) {
                if (s.key(o.id()).equals(unlock)) {
                    return s;
                }
            }
        }
        return null;
    }

    private int items(GuiGraphicsExtractor g, List<Cost> list, int x, int y, int right, boolean check) {
        for (Cost c : list) {
            String n = String.valueOf(c.count());
            int cw = 17 + font.width(n) + 4;
            if (x + cw > right) {
                g.text(font, "…", x, y + 4, Theme.MUTED, false);
                return x + 8;
            }
            g.item(new ItemStack(c.item()), x, y);
            g.text(font, n, x + 17, y + 4, check ? (has(List.of(c)) ? Theme.GOOD : Theme.BAD) : Theme.TEXT, false);
            x += cw;
        }
        return x;
    }

    private Component tip(Workshop w, Service s, int lv) {
        MutableComponent tip = Component.translatable(s.name()).withStyle(ChatFormatting.GOLD);
        if (!s.description().isEmpty()) {
            tip.append("\n").append(Component.translatable(s.description()).withStyle(ChatFormatting.GRAY));
        }
        if (s.shards() > 0) {
            tip.append("\n").append(t("tip.shards", s.shards()).copy().withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        for (Cost c : s.cost()) {
            tip.append("\n").append(Component.literal("− " + c.count() + " × ").append(new ItemStack(c.item()).getHoverName())
                    .withStyle(has(List.of(c)) ? ChatFormatting.GREEN : ChatFormatting.RED));
        }
        for (Cost c : s.output()) {
            tip.append("\n").append(Component.literal("+ " + c.count() + " × ").append(new ItemStack(c.item()).getHoverName())
                    .withStyle(ChatFormatting.WHITE));
        }
        if (s.kind() == Kind.EXPERIMENT) {
            tip.append("\n").append(t("tip.chance", Math.round(Math.min(1, WorkshopRules.chance(w, s, Math.max(lv, s.level())) + (fr.terresbrisees.client.ExpansionClient.relic(w.building()) ? 0.15 : 0)) * 100)).copy()
                    .withStyle(ChatFormatting.AQUA));
        }
        if (s.kind() == Kind.HUNT) {
            Activities.Contract c = ClientState.activities.contracts().get(s.target());
            if (c != null) {
                tip.append("\n").append(Component.translatable("gui.terres_brisees.objective.kill", c.count(),
                        BuiltInRegistries.ENTITY_TYPE.getValue(c.target()).getDescription()).withStyle(ChatFormatting.WHITE));
            }
        }
        if (!s.season().isEmpty() && fr.terresbrisees.client.ExpansionClient.defs().season(s.season()) != null) {
            tip.append("\n").append(Component.translatable("gui.terres_brisees.expansion.season_only",
                    Component.translatable(fr.terresbrisees.client.ExpansionClient.defs().season(s.season()).name())).withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        if (s.kind() == Kind.GROW) {
            tip.append("\n").append(t("tip.grow", time(s.seconds())).copy().withStyle(ChatFormatting.AQUA));
        }
        Activities.Faction f = s.faction() == null ? null : ClientState.activities.factions().get(s.faction());
        if (f != null) {
            tip.append("\n").append(Component.translatable(f.name()).withStyle(ChatFormatting.YELLOW));
            if (s.reputation() > 0) {
                tip.append(" ").append(Component.literal("+" + s.reputation()).withStyle(ChatFormatting.GREEN));
            }
        }
        for (Requirement r : s.requires()) {
            tip.append("\n").append(Component.translatable("gui.terres_brisees.requires", ClientState.name(r.building()), r.level())
                    .withStyle(ClientState.met(r) ? ChatFormatting.GREEN : ChatFormatting.RED));
        }
        if (s.cooldown() > 0) {
            tip.append("\n").append(Component.translatable("gui.terres_brisees.comfort_cooldown", s.cooldown()).withStyle(ChatFormatting.DARK_GRAY));
        }
        return tip;
    }
}
