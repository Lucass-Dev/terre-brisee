package fr.terresbrisees.client.ui;

import fr.terresbrisees.client.ClientState;
import fr.terresbrisees.data.Activities;
import fr.terresbrisees.data.Activities.Family;
import fr.terresbrisees.data.Activities.Vocation;
import fr.terresbrisees.network.Payloads;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/** The starting choice: one class and one profession. The others are unlocked later by their quests. */
public class VocationStartScreen extends BaseScreen {
    private final Screen parent;
    private final Map<Family, Identifier> picked = new EnumMap<>(Family.class);

    public VocationStartScreen(Screen parent) {
        super(t("title"));
        this.parent = parent;
    }

    private static Component t(String key, Object... args) {
        return Component.translatable("gui.terres_brisees.start." + key, args);
    }

    private static List<Vocation> of(Family family) {
        return ClientState.activities.vocations().values().stream().filter(v -> v.family() == family).toList();
    }

    private static boolean held(Family family) {
        return of(family).stream().anyMatch(v -> ClientState.activity.vocations().contains(v.id()));
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    protected void draw(GuiGraphicsExtractor g) {
        int w = Math.min(440, width - 12), h = Math.min(250, height - 8);
        int x = (width - w) / 2, y = (height - h) / 2;
        window(g, x, y, w, h);
        int top = y + 22;
        String intro = held(Family.METIER) ? "intro_class" : held(Family.CLASSE) ? "intro_job" : "intro";
        for (var line : font.split(t(intro), w - 16)) {
            g.text(font, line, x + 8, top, Theme.MUTED, false);
            top += 9;
        }
        top += 3;
        int colW = (w - 22) / 2;
        int step = Math.clamp((h - 105) / 6, 17, 24);
        column(g, Family.CLASSE, x + 8, top, colW, step);
        column(g, Family.METIER, x + 14 + colW, top, colW, step);
        boolean ready = true;
        for (Family f : Family.values()) {
            ready &= held(f) || picked.containsKey(f);
        }
        button(g, x + (w - 180) / 2, y + h - 22, 180, 18, t("confirm"), ready, () -> {
            ClientPacketDistributor.sendToServer(new Payloads.VocationChoice(picked.get(Family.CLASSE), picked.get(Family.METIER)));
            onClose();
        });
    }

    private void column(GuiGraphicsExtractor g, Family family, int x, int y, int w, int step) {
        boolean owned = held(family);
        String key = family.name().toLowerCase(Locale.ROOT);
        g.text(font, t(owned ? key + "_held" : key), x, y, Theme.ACCENT, false);
        int ly = y + 11;
        Vocation shown = null;
        for (Vocation v : of(family)) {
            boolean has = ClientState.activity.vocations().contains(v.id());
            boolean on = has || v.id().equals(picked.get(family));
            boolean hover = hovered(x, ly, w, step - 1);
            g.fill(x, ly, x + w, ly + step - 1, on ? Theme.PANEL_LIGHT : hover ? 0xFF332A22 : Theme.PANEL);
            if (on) {
                g.outline(x, ly, w, step - 1, has ? Theme.GOOD : Theme.ACCENT);
                shown = v;
            }
            g.item(new ItemStack(v.icon()), x + 3, ly + (step - 17) / 2);
            g.text(font, Theme.fit(font, Component.translatable(v.name()).getString(), w - 26), x + 23, ly + (step - 9) / 2,
                    owned && !has ? Theme.DISABLED : Theme.TEXT, false);
            if (hover) {
                g.setTooltipForNextFrame(font, font.split(tooltip(v), 200), mouseX, mouseY);
            }
            if (!owned) {
                clickable(x, ly, w, step - 1, () -> picked.put(family, v.id()));
            }
            ly += step;
        }
        int bottom = (height + Math.min(250, height - 8)) / 2 - 24;
        if (shown != null) {
            var lines = font.split(Component.translatable(shown.description()), w);
            for (int i = 0; i < lines.size() && ly + 2 + i * 9 + 8 <= bottom; i++) {
                g.text(font, lines.get(i), x, ly + 2 + i * 9, Theme.MUTED, false);
            }
        }
    }

    private static Component tooltip(Activities.Vocation v) {
        return Component.translatable(v.name()).copy().withStyle(net.minecraft.ChatFormatting.GOLD).append("\n")
                .append(Component.translatable(v.description()).copy().withStyle(net.minecraft.ChatFormatting.GRAY)).append("\n")
                .append(t("building", ClientState.name(v.building())).copy().withStyle(net.minecraft.ChatFormatting.WHITE));
    }
}
