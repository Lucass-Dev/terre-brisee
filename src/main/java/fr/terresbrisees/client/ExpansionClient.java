package fr.terresbrisees.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import fr.terresbrisees.data.Expansion;
import fr.terresbrisees.network.Payloads;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.StrictJsonParser;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/** What the client knows of the 1.2.0 content. */
public final class ExpansionClient {
    public static JsonObject view = new JsonObject();
    public static Set<String> milestones = Set.of();
    public static Set<String> relics = Set.of();

    private ExpansionClient() {}

    public static Expansion defs() {
        return ClientState.workshops.expansion();
    }

    public static boolean ready() {
        return defs().present() && view.has("day");
    }

    public static void clear() {
        view = new JsonObject();
        milestones = Set.of();
        relics = Set.of();
    }

    public static Set<String> strings(JsonObject o, String key) {
        Set<String> out = new HashSet<>();
        for (JsonElement e : array(o, key)) {
            out.add(e.getAsString());
        }
        return out;
    }

    public static JsonArray array(JsonObject o, String key) {
        return o.has(key) ? o.getAsJsonArray(key) : new JsonArray();
    }

    public static JsonObject obj(JsonObject o, String key) {
        return o.has(key) ? o.getAsJsonObject(key) : new JsonObject();
    }

    public static String str(JsonObject o, String key) {
        return GsonHelper.getAsString(o, key, "");
    }

    public static int num(JsonObject o, String key) {
        return GsonHelper.getAsInt(o, key, 0);
    }

    public static boolean bool(JsonObject o, String key) {
        return GsonHelper.getAsBoolean(o, key, false);
    }

    public static long day() {
        return GsonHelper.getAsLong(view, "day", 0);
    }

    public static boolean inSeason(String season) {
        return season.isEmpty() || !ready() || defs().season(day(), null).id().equals(season);
    }

    public static boolean relic(Identifier building) {
        for (Expansion.Relic r : defs().relics()) {
            if (r.building().equals(building) && relics.contains(r.id())) {
                return true;
            }
        }
        return false;
    }

    public static Component biome(String id) {
        Identifier b = Identifier.tryParse(id);
        return b == null ? Component.literal(id) : Component.translatable("biome." + b.getNamespace() + "." + b.getPath());
    }

    public static void send(String action, String arg) {
        ClientPacketDistributor.sendToServer(new Payloads.ExpansionAction(action, arg));
    }

    public static void receive(Payloads.ExpansionView p) {
        view = StrictJsonParser.parse(p.json()).getAsJsonObject();
        milestones = strings(view, "milestones");
        relics = strings(view, "relics");
        Minecraft mc = Minecraft.getInstance();
        switch (p.open()) {
            case "familiers" -> mc.setScreen(new fr.terresbrisees.client.ui.FamiliarScreen(mc.screen));
            case "map", "map_star" -> mc.setScreen(new fr.terresbrisees.client.ui.MapScreen(view, p.open().equals("map_star")));
            default -> {}
        }
    }

    public static void hud(GuiGraphicsExtractor g, net.minecraft.client.DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !ready() || mc.options.hideGui || mc.screen != null) {
            return;
        }
        int w = g.guiWidth(), h = g.guiHeight();
        String here = str(view, "here");
        String tide = str(view, "tide");
        int y = h - 84;
        if (!here.isEmpty()) {
            Expansion.Season s = defs().season(day(), Identifier.parse(here));
            g.fill(0, 0, w, h, 0x14000000 | s.color());
            y = line(g, Component.translatable("gui.terres_brisees.expansion.hud_season", Component.translatable(s.name())), y, 0xFF000000 | s.color());
            if (here.equals(tide)) {
                g.fill(0, 0, w, h, 0x18A040E0);
                y = line(g, Component.translatable("gui.terres_brisees.expansion.hud_tide"), y, 0xFFE080FF);
            }
        }
        if (view.has("caravan")) {
            JsonObject c = obj(view, "caravan");
            int dist = (int) Math.hypot(num(c, "x") - mc.player.getX(), num(c, "z") - mc.player.getZ());
            y = line(g, Component.translatable("gui.terres_brisees.expansion.hud_caravan", dist + " m"), y,
                    bool(c, "moving") ? 0xFF8FD18A : 0xFFE8C060);
        }
        JsonObject ch = obj(view, "challenge");
        Expansion.Challenge def = defs().challenge(str(ch, "id"));
        if (def != null && str(ch, "status").equals("running")) {
            line(g, Component.translatable("gui.terres_brisees.expansion.hud_challenge", num(ch, "progress"), def.goal()), y, 0xFFE8C060);
        }
    }

    private static int line(GuiGraphicsExtractor g, Component c, int y, int color) {
        var font = Minecraft.getInstance().font;
        int tw = font.width(c);
        int x = (g.guiWidth() - tw) / 2;
        g.fill(x - 3, y - 2, x + tw + 3, y + 9, 0x901C1714);
        g.text(font, c, x, y, color, false);
        return y - 12;
    }
}
