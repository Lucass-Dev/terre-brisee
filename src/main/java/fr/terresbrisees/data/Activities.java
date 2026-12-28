package fr.terresbrisees.data;

import fr.terresbrisees.data.BuildingDefinition.Cost;
import fr.terresbrisees.data.BuildingDefinition.Requirement;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** The side activities: factions, vocations, hunting contracts and optional bosses. */
public record Activities(Map<Identifier, Faction> factions, Map<Identifier, Vocation> vocations,
        Map<Identifier, Contract> contracts, Map<Identifier, OptionalBoss> bosses, List<Source> sources) {
    public static final Activities EMPTY = new Activities(Map.of(), Map.of(), Map.of(), Map.of(), List.of());

    /** The raw JSON of one definition, sent to clients so they can rebuild the same definitions. */
    public record Source(String kind, Identifier id, String json) {}

    public boolean isEmpty() {
        return factions.isEmpty() && vocations.isEmpty() && contracts.isEmpty() && bosses.isEmpty();
    }

    // ------------------------------------------------------------------ factions

    public record Faction(Identifier id, String name, String description, Item icon, int order, List<Requirement> requires,
            Npc npc, List<Rank> ranks, List<Request> requests, List<Trade> trades) {
        public Rank rank(int reputation) {
            Rank r = ranks.getFirst();
            for (Rank k : ranks) {
                if (reputation >= k.reputation()) {
                    r = k;
                }
            }
            return r;
        }

        public Rank next(int reputation) {
            for (Rank k : ranks) {
                if (reputation < k.reputation()) {
                    return k;
                }
            }
            return null;
        }

        /** The request offered after {@code done} completed requests. */
        public Request request(int done, int reputation) {
            List<Request> open = requests.stream().filter(r -> reputation >= r.reputation()).toList();
            return open.get(Math.floorMod(done, open.size()));
        }
    }

    /** The representative standing in front of {@code building}. */
    public record Npc(String name, Identifier building, Identifier profession, int offset) {}

    public record Rank(int reputation, String name) {}

    public record Request(String name, int reputation, List<Cost> items, int gain, List<Cost> reward) {}

    public record Trade(int reputation, List<Cost> cost, List<Cost> reward) {}

    // ------------------------------------------------------------------ vocations

    /** A player may hold every profession and every class at the same time. */
    public enum Family { METIER, CLASSE }

    /** What the bonus of a vocation rank improves. */
    public enum Bonus { DROPS, MELEE, RANGED, GUARD, ARCANE, HEALING, FAMILIAR }

    public enum SourceKind {
        BREAK, KILL, FISH, CRAFT, SMELT,
        MELEE_KILL, RANGED_KILL, SHIELD_KILL, ARCANE_KILL, FAMILIAR_KILL,
        SHIELD, ENCHANT, USE_ITEM, BREW, DRINK, BREED, TAME
    }

    /** An action that earns experience. An empty target list matches everything of that kind. */
    public record XpSource(SourceKind kind, List<String> targets, int xp, boolean mature, boolean ignoreSameDrop) {
        public <T> boolean matches(Holder<T> h, ResourceKey<? extends Registry<T>> reg) {
            return targets.isEmpty() || Activities.matches(targets, h, reg);
        }
    }

    public static <T> boolean matches(List<String> targets, Holder<T> h, ResourceKey<? extends Registry<T>> reg) {
        for (String t : targets) {
            if (t.startsWith("#") ? h.is(TagKey.create(reg, Identifier.parse(t.substring(1)))) : h.is(Identifier.parse(t))) {
                return true;
            }
        }
        return false;
    }

    /**
     * {@code xp} is the total experience needed for this rank, {@code building} the level of the linked building it asks for.
     * {@code effect} is a passive effect, or null.
     */
    public record VocationLevel(int xp, double bonus, Identifier effect, int amplifier, List<Cost> reward, int building) {}

    public enum GoalKind { COLLECT, KILL }

    public record Goal(GoalKind kind, String target, int count) {}

    /** The quest that unlocks a vocation for one player, once the linked building stands. */
    public record VocationQuest(List<Goal> goals, List<Cost> reward) {}

    public record Vocation(Identifier id, Family family, String name, String description, Item icon, int order, Identifier building,
            Bonus bonus, List<XpSource> sources, List<VocationLevel> levels, VocationQuest quest) {
        /** The 1-based rank reached with {@code xp}. */
        public int level(int xp) {
            int l = 1;
            for (int i = 0; i < levels.size(); i++) {
                if (xp >= levels.get(i).xp()) {
                    l = i + 1;
                }
            }
            return l;
        }

        public VocationLevel at(int level) {
            return levels.get(level - 1);
        }

        /** The highest rank that {@code buildingLevel} allows. */
        public int cap(int buildingLevel) {
            int l = 1;
            while (l < levels.size() && levels.get(l).building() <= buildingLevel) {
                l++;
            }
            return l;
        }

        /** Experience stops one point short of the first rank the building does not allow yet. */
        public int maxXp(int buildingLevel) {
            int cap = cap(buildingLevel);
            return cap == levels.size() ? levels.getLast().xp() : levels.get(cap).xp() - 1;
        }
    }

    // ------------------------------------------------------------------ contracts

    public record Contract(Identifier id, String name, String description, int order, List<Requirement> requires,
            Identifier target, int count, List<Cost> reward, int cooldownSeconds, Identifier faction, int reputation) {}

    // ------------------------------------------------------------------ optional bosses

    public record OptionalBoss(Identifier id, String description, Item icon, int order, List<Requirement> requires,
            ResourceKey<Level> dimension, List<Cost> offering, int cooldownSeconds, int villageDistance,
            Identifier faction, int reputation, List<Cost> lootPreview, ShardDefinition def) {
        public String name() {
            return def.boss().name();
        }
    }
}
