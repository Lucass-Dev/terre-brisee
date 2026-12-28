package fr.terresbrisees.data;

import fr.terresbrisees.data.BuildingDefinition.Cost;
import fr.terresbrisees.data.BuildingDefinition.Requirement;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;

/** The services of the secondary buildings, the uses of their items and the finds of the broken biomes. */
public record Workshops(Map<Identifier, Workshop> workshops, Map<Item, Use> uses, List<Find> finds, List<Activities.Source> sources, Expansion expansion) {
    public static final Workshops EMPTY = new Workshops(Map.of(), Map.of(), List.of(), List.of(), Expansion.EMPTY);

    public enum Kind {
        CRAFT, IDENTIFY, RESEARCH, EXPERIMENT, LEARN,
        BUY, SELL,
        CONTRACT, RUMOR, REST, ROUND,
        HUNT, ALARM, GUARD,
        SKY, SHARDS, CLUE,
        EXHIBIT, RETRIEVE, ATTUNE, COMPASS,
        LORE,
        GROW, FERTILIZE,
        EXPANSION
    }

    public record Effect(Identifier effect, int seconds, int amplifier) {}

    public record Loot(Item item, int count, int weight) {}

    /**
     * One action offered by a building. {@code shards} asks for that many shards of any color.
     * {@code unlock} names a research or a knowledge the service needs.
     */
    public record Service(String id, Kind kind, String name, String description, Item icon, int level, List<Requirement> requires,
            String unlock, List<Cost> cost, int shards, List<Cost> output, List<Loot> loot, List<Cost> failure, double chance,
            int cooldown, Identifier faction, int reputation, int minReputation, List<Effect> effects, Identifier target,
            int price, int seconds, String group, String season) {
        public String key(Identifier workshop) {
            return workshop.getPath() + "/" + id;
        }
    }

    /**
     * {@code station} is the block of the schematic that opens the workshop. {@code settings} holds per-building numbers.
     */
    public record Workshop(Identifier id, Identifier building, String description, Item icon, int order, BlockPos station,
            Item currency, Map<String, Double> settings, Map<String, List<Integer>> tables, Map<String, Effect> attunements,
            List<Service> services) {
        public Service service(String sid) {
            for (Service s : services) {
                if (s.id().equals(sid)) {
                    return s;
                }
            }
            return null;
        }

        public double setting(String key, double fallback) {
            return settings.getOrDefault(key, fallback);
        }

        /** The entry of a per-level table for {@code level}, clamped to the table. */
        public int table(String key, int level, int fallback) {
            List<Integer> t = tables.get(key);
            if (t == null || t.isEmpty()) {
                return fallback;
            }
            return t.get(Math.clamp(level - 1, 0, t.size() - 1));
        }
    }

    public enum Power { NONE, HEAL, CURE, LIGHT, RECALL, BLINK, WARD, STORM, SKY, SHARDS, READ }

    /** What using an item does. */
    public record Use(Item item, Power power, List<Effect> effects, double amount, int radius, int cooldown, String text, Identifier page, Identifier destination) {}

    public enum Trigger { BREAK, KILL }

    /** An item found by chance. Empty {@code biomes} means anywhere. */
    public record Find(Identifier id, Trigger trigger, List<String> targets, List<Identifier> biomes, double chance, Item item,
            int count, Requirement requires) {}
}
