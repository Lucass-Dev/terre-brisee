package fr.terresbrisees.client;

import fr.terresbrisees.data.BuildingDefinition;
import fr.terresbrisees.data.Schematic;
import fr.terresbrisees.network.Payloads;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Local view of a placed schematic, one Y layer at a time.
 * Outside this mode the full ghost of every unfinished site stays as before.
 */
public final class LayerBrowse {
    public record Material(Item item, int count) {}

    public record View(Identifier building, int level, int index, int layers, int worldY, int playerY,
            boolean onLayer, int done, int total, int missing, int wrong, List<Material> remaining, boolean loaded) {}

    private static boolean active;
    private static Identifier site;
    private static int layerY = Integer.MIN_VALUE;
    private static int revision;
    private static View cached;
    private static long cachedAt;
    private static int cachedRevision = -1;
    private static Schematic layersOf;
    private static int layersBase;
    private static List<Integer> layersCache = List.of();

    private LayerBrowse() {}

    public static boolean active() {
        return active;
    }

    public static Identifier site() {
        return site;
    }

    public static int revision() {
        return revision;
    }

    /** World Y shown for this building, or null when the full schematic should stay visible. */
    public static Integer filterY(Identifier building) {
        return active && site != null && site.equals(building) ? layerY : null;
    }

    public static void clear() {
        if (active || site != null) {
            active = false;
            site = null;
            layerY = Integer.MIN_VALUE;
            revision++;
        }
    }

    public static void toggle() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return;
        }
        if (active) {
            clear();
            mc.player.sendOverlayMessage(Component.translatable("hud.terres_brisees.layer_off"));
            return;
        }
        Identifier chosen = choose(mc);
        if (chosen == null) {
            mc.player.sendOverlayMessage(Component.translatable("hud.terres_brisees.layer_none"));
            return;
        }
        active = true;
        site = chosen;
        pickStart(mc);
        revision++;
        mc.player.sendOverlayMessage(Component.translatable("hud.terres_brisees.layer_on", ClientState.name(chosen),
                TerresBriseesClient.LAYER_UP.getTranslatedKeyMessage(),
                TerresBriseesClient.LAYER_DOWN.getTranslatedKeyMessage()));
    }

    public static void shift(int delta) {
        if (!active) {
            return;
        }
        List<Integer> ys = layers(Minecraft.getInstance());
        if (ys.isEmpty()) {
            return;
        }
        int i = ys.indexOf(layerY);
        if (i < 0) {
            i = 0;
        }
        int next = Math.clamp(i + delta, 0, ys.size() - 1);
        if (ys.get(next) != layerY) {
            layerY = ys.get(next);
            revision++;
        }
    }

    public static void tick() {
        if (!active) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            clear();
            return;
        }
        Payloads.SiteView s = site == null ? null : ClientState.SITES.get(site);
        if (s == null || s.completed() || s.dimension() != mc.level.dimension()) {
            Identifier next = choose(mc);
            if (next == null) {
                clear();
                mc.player.sendOverlayMessage(Component.translatable("hud.terres_brisees.layer_off"));
                return;
            }
            site = next;
            pickStart(mc);
            revision++;
            return;
        }
        List<Integer> ys = layers(mc);
        if (!ys.isEmpty() && !ys.contains(layerY)) {
            layerY = nearest(ys, layerY == Integer.MIN_VALUE ? mc.player.blockPosition().getY() : layerY);
            revision++;
        }
    }

    public static View view() {
        Minecraft mc = Minecraft.getInstance();
        if (!active || site == null || mc.player == null || mc.level == null) {
            return null;
        }
        Payloads.SiteView s = ClientState.SITES.get(site);
        BuildingDefinition def = s == null ? null : ClientState.plan(site);
        if (s == null || def == null || def.level(s.level()) == null) {
            return null;
        }
        Schematic schematic = ClientState.schematic(def, def.level(s.level()));
        int playerY = mc.player.blockPosition().getY();
        if (schematic == null) {
            return new View(site, s.level(), 0, 0, layerY, playerY, false, 0, 0, 0, 0, List.of(), false);
        }
        long now = mc.level.getGameTime();
        if (cached != null && cachedRevision == revision && now >= cachedAt && now - cachedAt < 5
                && cached.playerY() == playerY && cached.level() == s.level() && cached.building().equals(site)) {
            return cached;
        }
        List<Integer> ys = worldLayers(def, s, schematic);
        int index = Math.max(0, ys.indexOf(layerY));
        int done = 0, total = 0, wrong = 0;
        Map<Item, Integer> remaining = new LinkedHashMap<>();
        for (Schematic.Entry e : schematic.blocks()) {
            if (s.origin().getY() + e.pos().getY() != layerY) {
                continue;
            }
            BlockPos pos = s.origin().offset(Schematic.rotate(e.pos(), def.footprint(), s.rotation()));
            total++;
            BlockState expected = e.state().rotate(s.rotation());
            BlockState actual = mc.level.getBlockState(pos);
            if (Schematic.matches(expected, actual)) {
                done++;
                continue;
            }
            if (!actual.canBeReplaced()) {
                wrong++;
            }
            Schematic.addMaterial(remaining, expected);
        }
        List<Material> list = new ArrayList<>();
        remaining.forEach((item, count) -> list.add(new Material(item, count)));
        cachedAt = now;
        cachedRevision = revision;
        cached = new View(site, s.level(), index + 1, ys.size(), layerY, playerY, playerY == layerY,
                done, total, total - done, wrong, List.copyOf(list), true);
        return cached;
    }

    private static Identifier choose(Minecraft mc) {
        List<Identifier> activeSites = MaterialHud.activeSites();
        Identifier lone = null;
        int followed = 0;
        for (Identifier id : activeSites) {
            Payloads.SiteView s = ClientState.SITES.get(id);
            if (s != null && s.dimension() == mc.level.dimension() && HudPreferences.follows(id)) {
                followed++;
                lone = id;
            }
        }
        if (followed == 1) {
            return lone;
        }
        Identifier best = null;
        double bestDist = Double.MAX_VALUE;
        BlockPos here = mc.player.blockPosition();
        for (Identifier id : activeSites) {
            Payloads.SiteView s = ClientState.SITES.get(id);
            if (s == null || s.dimension() != mc.level.dimension()) {
                continue;
            }
            double d = s.origin().distSqr(here);
            BuildingDefinition def = ClientState.plan(id);
            if (def != null && def.monument() != null) {
                // The corner of a monument says little: measure to its nearest block.
                Schematic work = ClientState.schematic(def, def.level(s.level()));
                if (work != null) {
                    for (Schematic.Entry e : work.blocks()) {
                        d = Math.min(d, s.origin().offset(Schematic.rotate(e.pos(), def.footprint(), s.rotation())).distSqr(here));
                    }
                }
            }
            if (d < bestDist) {
                bestDist = d;
                best = id;
            }
        }
        return best;
    }

    private static void pickStart(Minecraft mc) {
        List<Integer> ys = layers(mc);
        if (ys.isEmpty()) {
            layerY = mc.player.blockPosition().getY();
            return;
        }
        int playerY = mc.player.blockPosition().getY();
        if (ys.contains(playerY) && missingOn(mc, playerY) > 0) {
            layerY = playerY;
            return;
        }
        for (int y : ys) {
            if (missingOn(mc, y) > 0) {
                layerY = y;
                return;
            }
        }
        layerY = nearest(ys, playerY);
    }

    private static int missingOn(Minecraft mc, int y) {
        Payloads.SiteView s = ClientState.SITES.get(site);
        BuildingDefinition def = s == null ? null : ClientState.plan(site);
        Schematic schematic = def == null || s == null ? null : ClientState.schematic(def, def.level(s.level()));
        if (schematic == null || mc.level == null) {
            return 1;
        }
        int missing = 0;
        for (Schematic.Entry e : schematic.blocks()) {
            if (s.origin().getY() + e.pos().getY() == y && !Schematic.matches(e.state().rotate(s.rotation()),
                    mc.level.getBlockState(s.origin().offset(Schematic.rotate(e.pos(), def.footprint(), s.rotation()))))) {
                missing++;
            }
        }
        return missing;
    }

    private static List<Integer> layers(Minecraft mc) {
        if (site == null || mc.level == null) {
            return List.of();
        }
        Payloads.SiteView s = ClientState.SITES.get(site);
        BuildingDefinition def = s == null ? null : ClientState.plan(site);
        Schematic schematic = def == null || s == null || def.level(s.level()) == null
                ? null : ClientState.schematic(def, def.level(s.level()));
        return schematic == null ? List.of() : worldLayers(def, s, schematic);
    }

    static List<Integer> worldLayers(BuildingDefinition def, Payloads.SiteView s, Schematic schematic) {
        if (layersOf == schematic && layersBase == s.origin().getY()) {
            return layersCache;
        }
        TreeSet<Integer> ys = new TreeSet<>();
        for (Schematic.Entry e : schematic.blocks()) {
            ys.add(s.origin().getY() + e.pos().getY());
        }
        layersOf = schematic;
        layersBase = s.origin().getY();
        layersCache = List.copyOf(ys);
        return layersCache;
    }

    private static int nearest(List<Integer> ys, int y) {
        int best = ys.getFirst();
        int dist = Math.abs(best - y);
        for (int v : ys) {
            int d = Math.abs(v - y);
            if (d < dist) {
                best = v;
                dist = d;
            }
        }
        return best;
    }
}
