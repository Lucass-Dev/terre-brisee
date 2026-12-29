package fr.terresbrisees.data;

import fr.terresbrisees.data.BuildingDefinition.Cost;
import fr.terresbrisees.data.BuildingDefinition.Requirement;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** The end of the story and everything that makes up the completion percentage. */
public record Completion(Finale finale, Map<Identifier, Collection> collections, Map<Identifier, SecretRoom> rooms,
        Map<Identifier, Achievement> achievements, List<Activities.Source> sources) {
    public static final Completion EMPTY = new Completion(null, Map.of(), Map.of(), Map.of(), List.of());

    /**
     * {@code requires} opens the final fight. The arena is placed at {@code arenaOrigin} in {@code dimension}.
     */
    public record Finale(Identifier id, Requirement requires, Identifier quest, ResourceKey<Level> dimension, Identifier arena,
            BlockPos arenaOrigin, BlockPos entrance, BlockPos bossSpawn, ShardDefinition boss, Ending ending, Ending secret) {}

    public record Ending(String title, String text, Identifier page, Identifier advancement, List<Cost> reward) {}

    public record Entry(String id, Item item, int count, String name, String hint, String text) {
        public String key(Identifier collection) {
            return collection + "/" + id;
        }
    }

    /** {@code wing} is the museum wing number opened by an upgrade, or 0 for the permanent gallery. */
    public record Collection(Identifier id, String name, String description, Item icon, int order, Requirement requires,
            List<Entry> entries, List<Cost> reward, int wing) {
        public Entry entry(String id) {
            for (Entry e : entries) {
                if (e.id().equals(id)) {
                    return e;
                }
            }
            return null;
        }
    }

    /** A region of a shard's dungeon, relative to its template origin. */
    public record SecretRoom(Identifier id, String name, String hint, int order, Identifier shard, BlockPos min, BlockPos max) {}

    public enum Kind { STRUCTURE, BUILDING, KILL, COLLECTION, SECRET_ROOMS, SHARDS, OPTIONAL_BOSSES, REPUTATION, PROFESSION, CONTRACTS, QUESTS, FINAL_BOSS, WORKSHOP, WINGS, PROGRESS }

    /**
     * For {@code progress}, {@code target} names a measure of {@code AchievementProgress}, {@code targets} lists its members
     * and {@code threshold} qualifies them. For {@code kill}, {@code targets} adds species to {@code target}.
     */
    public record Achievement(Identifier id, String name, String description, String category, Item icon, int order, Kind kind,
            String target, int count, Identifier advancement, List<String> targets, int threshold) {}
}
