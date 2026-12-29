package fr.terresbrisees.data;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;

/** A building type. {@code maxLevel} is the planned final level, which may exceed the levels defined so far. */
public record BuildingDefinition(Identifier id, String name, String description, Vec3i footprint, int order,
        int maxLevel, List<Stage> stages, List<Level> levels, Design design) {
    public BuildingDefinition(Identifier id, String name, String description, Vec3i footprint, int order,
            int maxLevel, List<Stage> stages, List<Level> levels) {
        this(id, name, description, footprint, order, maxLevel, stages, levels, null);
    }

    /**
     * What a detailed design adds to a building. {@code sink} layers of the plan go into the ground, {@code station}
     * replaces the workshop's station, and {@code legacy} is the former plan that buildings started earlier still follow.
     */
    public record Design(int sink, BlockPos station, BuildingDefinition legacy, Monument monument) {}

    /**
     * Marks a very large design. {@code entrance} is the fixed spot in front of it where characters stand and
     * travellers arrive. Clients only receive what each of its levels adds, and buildings started on the former plan keep it.
     */
    public record Monument(BlockPos entrance, List<Lift> lifts) {}

    /** A crystal that carries whoever uses it to {@code to}, once the building has reached {@code level}. */
    public record Lift(int level, BlockPos from, BlockPos to, String message) {}

    public Monument monument() {
        return design == null ? null : design.monument();
    }

    /** Whether an upgrade moves a building from its former plan to this one. */
    public boolean renews() {
        return design != null && design.monument() == null;
    }

    public boolean designed() {
        return design != null;
    }

    public int sink() {
        return design == null ? 0 : design.sink();
    }

    /** The plan a site follows. */
    public BuildingDefinition plan(boolean designed) {
        return !designed && design != null && design.legacy() != null ? design.legacy() : this;
    }

    public BlockPos station(BlockPos fallback) {
        return design != null && design.station() != null ? design.station() : fallback;
    }

    public record Cost(Item item, int count) {}

    public record Requirement(Identifier building, int level) {}

    /** A major visual stage spanning several levels. */
    public record Stage(String name, int from, int to) {}

    public enum UnlockKind { NONE, START, BUILDING, QUEST, ACTION }

    /**
     * How a level's schematic is obtained. NONE on a later level means it follows the previous level.
     * QUEST levels wait for an unlock_schematic reward. ACTION levels unlock after a specific player action.
     */
    public record Unlock(UnlockKind kind, Requirement building, Action action) {
        public static final Unlock NONE = new Unlock(UnlockKind.NONE, null, null);
        public static final Unlock START = new Unlock(UnlockKind.START, null, null);
        public static final Unlock QUEST = new Unlock(UnlockKind.QUEST, null, null);

        public boolean granted() {
            return kind == UnlockKind.QUEST || kind == UnlockKind.ACTION;
        }
    }

    public enum ActionKind { OBTAIN, CRAFT, KILL }

    public record Action(ActionKind kind, Identifier target, int count, List<Requirement> requires, String hint) {}

    public record Level(int level, Identifier schematicId, SchematicRef ref, Unlock unlock,
            List<Requirement> requires, List<Cost> cost, List<Identifier> opensQuests) {
        /** The schematic, or null on a client that has not received it yet. */
        public Schematic schematic() {
            return ref.get();
        }

        public boolean unlockedAtStart() {
            return unlock.kind() == UnlockKind.START;
        }
    }

    public Level level(int level) {
        for (Level l : levels) {
            if (l.level() == level) {
                return l;
            }
        }
        return null;
    }

    public Level next(int level) {
        for (Level l : levels) {
            if (l.level() > level) {
                return l;
            }
        }
        return null;
    }

    public Level first() {
        return levels.getFirst();
    }

    public Stage stageAt(int level) {
        for (Stage s : stages) {
            if (level >= s.from() && level <= s.to()) {
                return s;
            }
        }
        return null;
    }
}
