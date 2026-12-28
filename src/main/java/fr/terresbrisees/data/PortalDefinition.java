package fr.terresbrisees.data;

import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

/** A portal block linking the overworld to another dimension. */
public record PortalDefinition(Identifier id, Block block, ResourceKey<Level> dimension, ShardDefinition.Terrain terrain,
        int minY, int maxY, Block platform, int maxSourceY) {}
