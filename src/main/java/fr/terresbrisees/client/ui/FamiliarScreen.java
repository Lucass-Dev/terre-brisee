package fr.terresbrisees.client.ui;

import static fr.terresbrisees.client.ExpansionClient.*;

import com.google.gson.JsonObject;
import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.client.ClientState;
import fr.terresbrisees.data.BuildingDefinition.Cost;
import fr.terresbrisees.data.Expansion;
import fr.terresbrisees.expansion.Companion;
import fr.terresbrisees.expansion.ExpansionRegistry;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemStack;

/** Adopt familiars, call one of them and choose its appearance. */
public class FamiliarScreen extends BaseScreen {
    private static String last;
    private final Screen parent;
    private final Map<String, Companion> previews = new HashMap<>();

    public FamiliarScreen(Screen parent) {
        super(t("familiars"));
        this.parent = parent;
        send("", "");
    }

    private static Component t(String key, Object... args) {
        return Component.translatable("gui.terres_brisees.expansion." + key, args);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    private boolean has(List<Cost> costs) {
        var p = minecraft.player;
        return p.hasInfiniteMaterials() || costs.stream().allMatch(c -> BuildingManager.count(p.getInventory(), c.item()) >= c.count());
    }

    private void preview(GuiGraphicsExtractor g, Expansion.Familiar f, Expansion.Skin s, int x, int y, int w, int h, int size) {
        Companion c = previews.computeIfAbsent(f.texture(s), k -> {
            Companion e = ExpansionRegistry.FAMILIAR.get().create(minecraft.level, EntitySpawnReason.LOAD);
            e.look("familier_" + f.id(), f.texture(s));
            e.setId(-1000 - previews.size());
            return e;
        });
        c.tickCount = minecraft.player.tickCount;
        if (f.id().equals("ondin") || f.id().equals("passeur")) {
            size = size * 3 / 2;
        }
        float angle = (float) Math.sin(System.currentTimeMillis() / 1500.0) * 1.2f;
        InventoryScreen.renderEntityInInventoryFollowsAngle(g, x, y, x + w, y + h, size, 0.0625f, angle, 0.2f, c);
    }

    @Override
    protected void draw(GuiGraphicsExtractor g) {
        int w = Math.min(480, width - 16), h = Math.min(290, height - 16);
        int x = (width - w) / 2, y = (height - h) / 2;
        window(g, x, y, w, h);
        button(g, x + w - 64, y + 3, 60, 14, Component.translatable("gui.terres_brisees.completion.back"), true, this::onClose);
        Expansion d = defs();
        if (d.familiars().isEmpty()) {
            return;
        }
        JsonObject owned = obj(view, "familiars");
        String active = str(view, "active");
        Expansion.Familiar sel = d.familiar(last == null ? active : last);
        if (sel == null) {
            sel = d.familiars().getFirst();
        }
        last = sel.id();
        int cx = x + 8, cy = y + 28, ch = h - 36, lw = 130;
        int rh = Math.min(40, (ch - 14) / d.familiars().size());
        for (int i = 0; i < d.familiars().size(); i++) {
            Expansion.Familiar f = d.familiars().get(i);
            int ly = cy + i * rh;
            boolean on = f == sel, mine = owned.has(f.id());
            g.fill(cx, ly, cx + lw, ly + rh - 2, on ? Theme.PANEL_LIGHT : Theme.PANEL);
            if (on) {
                g.fill(cx, ly, cx + 2, ly + rh - 2, Theme.ACCENT);
            }
            Expansion.Skin sk = f.skin(mine ? str(obj(owned, f.id()), "skin") : "");
            g.fill(cx + 5, ly + 4, cx + 15, ly + rh - 6, 0xFF000000 | (sk == null ? 0x8C847A : sk.color()));
            g.fill(cx + 5, ly + rh - 10, cx + 15, ly + rh - 6, 0xFF000000 | (sk == null ? 0x5E5852 : sk.accent()));
            g.text(font, Theme.fit(font, Component.translatable(f.name()).getString(), lw - 24), cx + 20, ly + 3, mine ? Theme.TEXT : Theme.MUTED, false);
            g.text(font, Theme.fit(font, Component.translatable(f.role()).getString(), lw - 24), cx + 20, ly + 13, Theme.ACCENT, false);
            Component st = f.id().equals(active) ? t("active") : mine ? t("level", num(obj(owned, f.id()), "level")) : t("not_owned");
            if (rh >= 34) {
                g.text(font, Theme.fit(font, st.getString(), lw - 24), cx + 20, ly + 23, f.id().equals(active) ? Theme.GOOD : Theme.MUTED, false);
            }
            clickable(cx, ly, lw, rh - 2, () -> last = f.id());
        }
        long total = d.milestones().stream().filter(m -> m.part().equals("familiers")).count();
        long done = d.milestones().stream().filter(m -> m.part().equals("familiers") && milestones.contains(m.id())).count();
        g.text(font, Theme.fit(font, t("collection", done, total).getString(), lw), cx, cy + ch - 9, Theme.ACCENT, false);
        detail(g, d, sel, owned.has(sel.id()) ? obj(owned, sel.id()) : null, sel.id().equals(active), cx + lw + 10, cy, w - lw - 26, ch);
    }

    private void detail(GuiGraphicsExtractor g, Expansion d, Expansion.Familiar f, JsonObject mine, boolean active, int x, int y, int w, int h) {
        Expansion.Skin skin = f.skin(mine == null ? "" : str(mine, "skin"));
        Theme.panel(g, x, y, 84, 84, Theme.PANEL);
        preview(g, f, skin, x + 1, y + 1, 82, 82, 60);
        int tx = x + 92, tw = w - 92;
        g.text(font, Component.translatable(f.name()).append(" · ").append(Component.translatable(f.role())), tx, y, Theme.ACCENT, false);
        int cy = Theme.paragraph(g, font, Component.translatable(f.description()), tx, y + 12, tw, Theme.MUTED) + 2;
        if (mine == null) {
            boolean open = ClientState.met(f.requires());
            if (!open) {
                g.text(font, Theme.fit(font, Component.translatable("gui.terres_brisees.requires", ClientState.name(f.requires().building()),
                        f.requires().level()).getString(), tw), tx, cy, Theme.BAD, false);
                cy += 11;
            }
            int ix = tx;
            for (Cost c : f.cost()) {
                g.item(new ItemStack(c.item()), ix, cy);
                String n = String.valueOf(c.count());
                g.text(font, n, ix + 17, cy + 4, has(List.of(c)) ? Theme.GOOD : Theme.BAD, false);
                if (hovered(ix, cy, 16, 16)) {
                    g.setTooltipForNextFrame(font, new ItemStack(c.item()).getHoverName(), mouseX, mouseY);
                }
                ix += 22 + font.width(n);
            }
            button(g, tx, Math.max(cy + 20, y + 68), 90, 16, t("adopt"), open && has(f.cost()), () -> send("adopt", f.id()));
        } else {
            int lv = num(mine, "level");
            g.text(font, t("level", lv), tx, cy, Theme.TEXT, false);
            if (lv < d.maxLevel()) {
                Component xp = t("xp", num(mine, "xp"), Expansion.xpFor(lv));
                g.text(font, xp, tx + tw - font.width(xp), cy, Theme.MUTED, false);
                Theme.progress(g, tx, cy + 11, tw, 4, num(mine, "xp"), Expansion.xpFor(lv));
            } else {
                g.text(font, t("max"), tx + tw - font.width(t("max")), cy, Theme.GOOD, false);
            }
            int by = Math.max(cy + 20, y + 68);
            int bw = Math.min(90, (tw - 4) / 2);
            button(g, tx, by, bw, 16, t(active ? "dismiss" : "summon"), true, () -> send("summon", active ? "" : f.id()));
            boolean canFeed = lv < d.maxLevel() && has(List.of(new Cost(d.treat(), 1)));
            button(g, tx + bw + 4, by, bw, 16, t("feed"), canFeed, () -> send("feed", f.id()));
            if (hovered(tx + bw + 4, by, bw, 16)) {
                g.setTooltipForNextFrame(font, t("feed_hint"), mouseX, mouseY);
            }
        }
        int sy = y + 94;
        g.text(font, t("skins"), x, sy, Theme.ACCENT, false);
        if (mine != null && skin == null) {
            int hx = x + font.width(t("skins")) + 6;
            g.text(font, Theme.fit(font, t("no_skin").getString(), w - (hx - x)), hx, sy, Theme.MUTED, false);
        }
        sy += 12;
        Set<String> unlocked = mine == null ? Set.of() : strings(mine, "skins");
        int n = f.skins().size();
        int cw = (w - (n - 1) * 4) / n;
        int chh = y + h - sy;
        for (int i = 0; i < n; i++) {
            Expansion.Skin s = f.skins().get(i);
            int sx = x + i * (cw + 4);
            boolean ok = unlocked.contains(s.id());
            boolean chosen = mine != null && skin != null && s.id().equals(skin.id());
            boolean sale = !ok && s.forSale();
            g.fill(sx, sy, sx + cw, sy + chh, chosen ? Theme.PANEL_LIGHT : Theme.PANEL);
            g.outline(sx, sy, cw, chh, chosen ? Theme.ACCENT : ok ? Theme.BORDER : Theme.DISABLED);
            int ph = Math.max(20, chh - 36);
            preview(g, f, s, sx + 1, sy + 1, cw - 2, ph, Math.max(16, ph * 2 / 3));
            if (!ok) {
                g.fill(sx + 1, sy + 1, sx + cw - 1, sy + ph, 0xA01C1714);
            }
            if (sale && ph >= 18 * s.cost().size()) {
                int py = sy + ph - 18 * s.cost().size();
                for (Cost c : s.cost()) {
                    g.item(new ItemStack(c.item()), sx + 3, py);
                    g.text(font, String.valueOf(c.count()), sx + 21, py + 4, has(List.of(c)) ? Theme.GOOD : Theme.BAD, true);
                    py += 18;
                }
            }
            String name = Theme.fit(font, Component.translatable(s.name()).getString(), cw - 4);
            g.text(font, name, sx + (cw - font.width(name)) / 2, sy + ph + 3, ok ? Theme.TEXT : Theme.MUTED, false);
            if (sale && mine != null) {
                button(g, sx + 3, sy + chh - 19, cw - 6, 16, t("buy"), has(s.cost()), () -> send("buy_skin", f.id() + "/" + s.id()));
            } else {
                button(g, sx + 3, sy + chh - 19, cw - 6, 16, t(chosen ? "chosen" : ok ? "choose" : "locked"), ok && !chosen,
                        () -> send("skin", f.id() + "/" + s.id()));
            }
            if (hovered(sx, sy, cw, chh)) {
                var tip = Component.translatable(s.hint()).copy();
                if (sale) {
                    for (Cost c : s.cost()) {
                        tip.append("\n").append(Component.literal(c.count() + " × ").append(new ItemStack(c.item()).getHoverName())
                                .withStyle(has(List.of(c)) ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.RED));
                    }
                }
                g.setTooltipForNextFrame(font, font.split(tip, 200), mouseX, mouseY);
            }
        }
    }
}
