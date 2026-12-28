package fr.terresbrisees.data;

import fr.terresbrisees.shard.ShardColor;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** Everything about one shard color: where it lives, its dungeon, its boss and its compass. */
public record ShardDefinition(Identifier id, ShardColor color, ResourceKey<Level> dimension, Identifier biome,
        Identifier advancement, Compass compass, Dungeon dungeon, Boss boss) {

    /** The subset of a definition the client needs for the book. */
    public static ShardDefinition clientView(Identifier id, ShardColor color, Identifier biome, String dungeon, String boss) {
        return new ShardDefinition(id, color, Level.OVERWORLD, biome, id, new Compass(false, null),
                new Dungeon(id, dungeon, 0, 0, 0, BlockPos.ZERO, BlockPos.ZERO, List.of(), List.of(), List.of(), 0, Placement.DEFAULT),
                new Boss(boss, id, id, 1, 0, 0, 0, 0, new Scaling(0, 0, 0), 0, 0, 0, 0, null, 0, null, 1, null, null));
    }

    /** {@code requires} is the building that must stand for the compass to work, or null. */
    public record Compass(boolean dimensionOnly, BuildingDefinition.Requirement requires) {}

    public record Spawn(Identifier entity, BlockPos pos, int count) {}

    public record Chest(BlockPos pos, Identifier lootTable) {}

    /** A region cleared once a quest is done. */
    public record Gate(BlockPos min, BlockPos max, Identifier quest) {}

    /**
     * Positions are relative to the template origin. {@code ground} is the template layer that sits at the surface.
     */
    public record Dungeon(Identifier template, String name, int ground, int minDistance, int maxDistance,
            BlockPos bossSpawn, BlockPos entrance, List<Spawn> guards, List<Chest> chests, List<Gate> gates,
            int resetDelaySeconds, Placement placement) {}

    public enum Terrain { SURFACE, CAVE, ISLAND }

    /**
     * How the dungeon sits in its dimension. {@code center} is where the search starts, or null for the world spawn.
     */
    public record Placement(Terrain terrain, int minY, int maxY, BlockPos center, Identifier foundation, Identifier path) {
        public static final Placement DEFAULT = new Placement(Terrain.SURFACE, 0, 0, null,
                Identifier.withDefaultNamespace("dirt"), Identifier.withDefaultNamespace("grass_block"));
    }

    public record Scaling(double health, double damage, double lootRolls) {}

    public record Boss(String name, Identifier model, Identifier texture, double scale, double health, double damage,
            double speed, double armor, Scaling scaling, double enrageAt, int slamInterval, double slamRadius,
            double slamDamage, Identifier minion, int minions, Identifier onHitEffect, int shards, Identifier lootTable, Ability ability) {}

    public enum AbilityKind { LEAP, BLINK, PULL, NOVA, STRIKE, HEAL, SUMMON, VOLLEY }

    /** A periodic special move. {@code power} is damage, or a share of health for HEAL, or a count for SUMMON. */
    public record Ability(AbilityKind kind, int interval, double power, double radius) {}
}
