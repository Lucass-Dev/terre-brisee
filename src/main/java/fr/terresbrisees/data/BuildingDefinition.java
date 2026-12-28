package fr.terresbrisees.data;

import java.util.List;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;

public record BuildingDefinition(Identifier id, String name, String description, Vec3i footprint, List<Level> levels) {
    public record Cost(Item item, int count) {}

    /** A level whose schematic blocks are already offset into the footprint. */
    public record Level(int level, Identifier schematicId, Schematic schematic, boolean unlockedAtStart, List<Cost> cost) {}

    public Level level(int level) {
        for (Level l : levels) {
            if (l.level() == level) {
                return l;
            }
        }
        return null;
    }

    public Level first() {
        return levels.getFirst();
    }
}
