package fr.terresbrisees.data;

import java.util.List;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;

/** A shared comfort ability unlocked by a building level. Later tiers replace earlier ones. */
public record ComfortDefinition(Identifier id, Kind kind, String name, String description, Identifier building,
        Identifier destination, List<Tier> tiers) {
    public enum Kind { TELEPORT_VILLAGE, KEEP_INVENTORY }

    /** {@code requiresItem} only has to be carried; {@code cost} is consumed. */
    public record Tier(int level, List<BuildingDefinition.Cost> cost, Item requiresItem, int cooldownSeconds) {}

    public Tier tierAt(int level) {
        Tier found = null;
        for (Tier t : tiers) {
            if (t.level() <= level) {
                found = t;
            }
        }
        return found;
    }

    public int unlockLevel() {
        return tiers.getFirst().level();
    }
}
