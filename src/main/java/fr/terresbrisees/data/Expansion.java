package fr.terresbrisees.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import fr.terresbrisees.data.BuildingDefinition.Cost;
import fr.terresbrisees.data.BuildingDefinition.Requirement;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.resources.Identifier;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.Item;

/** Seasons, tides, caravans, familiars, farming, relics, alliances, challenges and the epilogue. */
public record Expansion(int seasonDays, List<Season> seasons, List<Identifier> biomes, int tideEvery, int tideDays, Item fragment,
        Requirement tideRequires, Identifier market, List<Item> goods, int escortRadius, Identifier relay, Identifier menagerie,
        Item treat, int maxLevel, Item bait, Item fodder, Item fertilizer, List<Fish> fish, List<Familiar> familiars,
        List<Relic> relics, List<Alliance> alliances, List<Challenge> challenges, Requirement challengeRequires, Item echo,
        List<Identifier> epilogue, List<Milestone> milestones) {
    public static final Expansion EMPTY = new Expansion(3, List.of(), List.of(), 6, 3, null, null, null, List.of(), 16, null, null,
            null, 10, null, null, null, List.of(), List.of(), List.of(), List.of(), List.of(), null, null, List.of(), List.of());

    public static final List<String> PARTS = List.of("familiers", "terroir", "monde", "epilogue");

    public record Season(String id, String name, int color, Item harvest, Item livestock) {}

    public record Fish(String id, Item fry, Item product, List<Identifier> biomes, Identifier dimension, int color) {}

    /**
     * An appearance is unlocked by paying {@code cost} ({@code unlock} = cost), or earned through the quest or the
     * achievement named by {@code target} ({@code unlock} = quest or achievement).
     */
    public record Skin(String id, String name, String hint, String unlock, List<Cost> cost, Identifier target,
            int color, int accent, int glow) {
        public boolean forSale() {
            return unlock.equals("cost") && !cost.isEmpty();
        }
    }

    public record Familiar(String id, String name, String role, String description, String kind, Requirement requires,
            List<Cost> cost, List<Skin> skins) {
        /** The appearance with this id, or null when the familiar wears none. */
        public Skin skin(String sid) {
            for (Skin s : skins) {
                if (s.id().equals(sid)) {
                    return s;
                }
            }
            return null;
        }

        /** The texture of an appearance, or the plain look of a familiar wearing none. */
        public String texture(Skin s) {
            return "familier_" + id + "_" + (s == null ? "neutre" : s.id());
        }
    }

    public record Relic(String id, Identifier room, Item item, Identifier building, String effect) {}

    public record Alliance(Identifier faction, Identifier building, String ally, int trust) {}

    public record Challenge(String id, String kind, String name, String description, int goal, Item item, Item icon, List<Cost> reward) {}

    public record Milestone(String id, String part, String name, String hint, Item icon) {}

    public boolean present() {
        return !seasons.isEmpty();
    }

    public Familiar familiar(String id) {
        for (Familiar f : familiars) {
            if (f.id().equals(id)) {
                return f;
            }
        }
        return null;
    }

    public Fish fish(String id) {
        for (Fish f : fish) {
            if (f.id().equals(id)) {
                return f;
            }
        }
        return null;
    }

    public Milestone milestone(String id) {
        for (Milestone m : milestones) {
            if (m.id().equals(id)) {
                return m;
            }
        }
        return null;
    }

    public Challenge challenge(String id) {
        for (Challenge c : challenges) {
            if (c.id().equals(id)) {
                return c;
            }
        }
        return null;
    }

    /** The season of a biome on a given day. Each biome runs on its own offset. */
    public Season season(long day, Identifier biome) {
        int offset = biome == null ? 0 : Math.max(0, biomes.indexOf(biome)) % seasons.size();
        return seasons.get((int) Math.floorMod(day / seasonDays + offset, seasons.size()));
    }

    public Season season(String id) {
        for (Season s : seasons) {
            if (s.id().equals(id)) {
                return s;
            }
        }
        return null;
    }

    public int seasonLeft(long day) {
        return seasonDays - (int) Math.floorMod(day, seasonDays);
    }

    public static int xpFor(int level) {
        return 40 * level;
    }

    private static <T> List<T> list(JsonObject o, String key, Function<JsonObject, T> f) {
        List<T> out = new ArrayList<>();
        for (JsonElement el : ContentLoader.array(o, key)) {
            out.add(f.apply(el.getAsJsonObject()));
        }
        return List.copyOf(out);
    }

    private static List<Identifier> ids(JsonObject o, String key) {
        List<Identifier> out = new ArrayList<>();
        ContentLoader.array(o, key).forEach(e -> out.add(Identifier.parse(e.getAsString())));
        return List.copyOf(out);
    }

    private static String str(JsonObject o, String key) {
        return GsonHelper.getAsString(o, key);
    }

    private static Identifier id(JsonObject o, String key) {
        return Identifier.parse(str(o, key));
    }

    private static Item item(JsonObject o, String key) {
        return ContentLoader.item(str(o, key));
    }

    private static Requirement req(JsonObject o, String key) {
        return ContentLoader.requirement(GsonHelper.getAsJsonObject(o, key));
    }

    private static List<Cost> costs(JsonObject o, String key) {
        return ContentLoader.parseItems(ContentLoader.array(o, key));
    }

    public static Expansion parse(JsonObject o) {
        JsonObject tide = GsonHelper.getAsJsonObject(o, "tide");
        JsonObject caravan = GsonHelper.getAsJsonObject(o, "caravan");
        JsonObject relay = GsonHelper.getAsJsonObject(o, "relay");
        JsonObject menagerie = GsonHelper.getAsJsonObject(o, "menagerie");
        JsonObject farm = GsonHelper.getAsJsonObject(o, "farm");
        JsonObject epilogue = GsonHelper.getAsJsonObject(o, "epilogue");
        List<Item> goods = new ArrayList<>();
        ContentLoader.array(caravan, "goods").forEach(e -> goods.add(ContentLoader.item(e.getAsString())));
        return new Expansion(Math.max(1, GsonHelper.getAsInt(o, "season_days", 3)),
                list(o, "seasons", s -> new Season(str(s, "id"), str(s, "name"), GsonHelper.getAsInt(s, "color"), item(s, "harvest"),
                        item(s, "livestock"))),
                ids(o, "biomes"), Math.max(2, GsonHelper.getAsInt(tide, "every_days", 6)), Math.max(1, GsonHelper.getAsInt(tide, "days", 3)),
                item(tide, "fragment"), req(tide, "requires"), id(caravan, "building"), List.copyOf(goods),
                GsonHelper.getAsInt(caravan, "escort_radius", 16), id(relay, "building"), id(menagerie, "building"), item(menagerie, "treat"),
                GsonHelper.getAsInt(menagerie, "max_level", 10), item(farm, "bait"), item(farm, "fodder"), item(farm, "fertilizer"),
                list(farm, "fish", f -> new Fish(str(f, "id"), item(f, "fry"), item(f, "product"), ids(f, "biomes"), id(f, "dimension"),
                        GsonHelper.getAsInt(f, "color"))),
                list(o, "familiars", f -> new Familiar(str(f, "id"), str(f, "name"), str(f, "role"), str(f, "description"), str(f, "kind"),
                        req(f, "requires"), costs(f, "cost"), list(f, "skins", s -> new Skin(str(s, "id"), str(s, "name"), str(s, "hint"),
                                str(s, "unlock"), costs(s, "cost"), s.has("target") ? id(s, "target") : null, GsonHelper.getAsInt(s, "color"), GsonHelper.getAsInt(s, "accent"),
                                GsonHelper.getAsInt(s, "glow"))))),
                list(o, "relics", r -> new Relic(str(r, "id"), id(r, "room"), item(r, "item"), id(r, "building"), str(r, "effect"))),
                list(o, "alliances", a -> new Alliance(id(a, "faction"), id(a, "building"), str(a, "ally"), GsonHelper.getAsInt(a, "trust", 30))),
                list(o, "challenges", c -> new Challenge(str(c, "id"), str(c, "kind"), str(c, "name"), str(c, "description"),
                        GsonHelper.getAsInt(c, "goal"), c.has("item") ? item(c, "item") : null, item(c, "icon"), costs(c, "reward"))),
                req(o, "challenge_requires"), item(epilogue, "echo"), ids(epilogue, "quests"),
                list(o, "milestones", m -> new Milestone(str(m, "id"), str(m, "part"), str(m, "name"), str(m, "hint"), item(m, "icon"))));
    }
}
