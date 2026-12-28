package fr.terresbrisees.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import fr.terresbrisees.TerresBrisees;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.Identifier;
import net.neoforged.fml.loading.FMLPaths;

/** Each player's own HUD choices, stored on their machine. */
public final class HudPreferences {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("terres_brisees").resolve("hud.json");

    private static final class Data {
        boolean visible = true;
        List<String> ignored = new ArrayList<>();
    }

    private static boolean visible = true;
    private static final Set<Identifier> IGNORED = new HashSet<>();

    static {
        try {
            if (Files.exists(FILE)) {
                Data d = GSON.fromJson(Files.readString(FILE), Data.class);
                if (d != null) {
                    visible = d.visible;
                    if (d.ignored != null) {
                        for (String s : d.ignored) {
                            Identifier id = Identifier.tryParse(s);
                            if (id != null) {
                                IGNORED.add(id);
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            TerresBrisees.LOGGER.warn("Préférences du HUD illisibles", e);
        }
    }

    private HudPreferences() {}

    public static boolean visible() {
        return visible;
    }

    public static void toggleVisible() {
        visible = !visible;
        save();
    }

    public static boolean follows(Identifier id) {
        return !IGNORED.contains(id);
    }

    public static void toggle(Identifier id) {
        if (!IGNORED.remove(id)) {
            IGNORED.add(id);
        }
        save();
    }

    /** Cycles through following every site, then each site alone. Returns the lone site or null for all. */
    public static Identifier cycle(List<Identifier> sites) {
        if (sites.isEmpty()) {
            return null;
        }
        List<Identifier> followed = sites.stream().filter(HudPreferences::follows).toList();
        int next = followed.size() == 1 && sites.size() > 1 ? sites.indexOf(followed.getFirst()) + 1 : 0;
        IGNORED.removeAll(sites);
        Identifier lone = null;
        if (next < sites.size() && sites.size() > 1) {
            lone = sites.get(next);
            IGNORED.addAll(sites);
            IGNORED.remove(lone);
        }
        visible = true;
        save();
        return lone;
    }

    private static void save() {
        Data d = new Data();
        d.visible = visible;
        IGNORED.forEach(id -> d.ignored.add(id.toString()));
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, GSON.toJson(d));
        } catch (IOException e) {
            TerresBrisees.LOGGER.warn("Impossible d'enregistrer les préférences du HUD", e);
        }
    }
}
