package fr.terresbrisees.data;

import java.util.List;
import net.minecraft.resources.Identifier;

/** What the progression screen shows and when it becomes available. */
public record ProgressionDefinition(BuildingDefinition.Requirement unlock, List<Identifier> tracks, int sliceSize) {}
