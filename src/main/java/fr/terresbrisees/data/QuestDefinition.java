package fr.terresbrisees.data;

import java.util.List;
import net.minecraft.resources.Identifier;

public record QuestDefinition(Identifier id, Text title, Text description, String category, int order,
        boolean autoStart, List<BuildingDefinition.Requirement> requires, List<Identifier> after,
        List<Objective> objectives, List<Reward> rewards) {

    public enum ObjectiveKind { COLLECT, KILL, VISIT_BIOME, FIND_STRUCTURE, BUILD, DEFEAT_BOSS }

    /** {@code target} is an item, entity, biome, structure or building id; a leading # marks a tag. */
    public record Objective(ObjectiveKind kind, String target, int count) {
        public boolean tag() {
            return target.startsWith("#");
        }

        public Identifier id() {
            return Identifier.parse(tag() ? target.substring(1) : target);
        }

        public int goal() {
            return kind == ObjectiveKind.BUILD ? 1 : count;
        }
    }

    public enum RewardKind { UNLOCK_SCHEMATIC, GIVE_ITEM, UNLOCK_PAGE }

    public record Reward(RewardKind kind, Identifier target, int count) {}

    /** A translation key with arguments, so that templated quests can share one text. */
    public record Text(String key, List<String> args) {}
}
