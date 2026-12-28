package fr.terresbrisees.shard;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** Obtained shard colors, boss victories and the state of each dungeon. */
public final class ShardState {
    public enum Status { READY, CLEARED }

    public static final class Dungeon {
        static final Codec<Dungeon> CODEC = RecordCodecBuilder.create(i -> i.group(
                Identifier.CODEC.fieldOf("shard").forGetter(d -> d.shard),
                ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(d -> d.dimension),
                BlockPos.CODEC.fieldOf("origin").forGetter(d -> d.origin),
                Codec.STRING.xmap(Status::valueOf, Status::name).fieldOf("status").forGetter(d -> d.status),
                Codec.BOOL.optionalFieldOf("populated", false).forGetter(d -> d.populated),
                Codec.INT.optionalFieldOf("runs", 0).forGetter(d -> d.runs),
                Codec.BOOL.optionalFieldOf("built", true).forGetter(d -> d.built),
                Codec.BOOL.optionalFieldOf("sealed", false).forGetter(d -> d.sealed)
        ).apply(i, Dungeon::new));

        public final Identifier shard;
        public final ResourceKey<Level> dimension;
        public final BlockPos origin;
        public Status status;
        /** Whether the guards and the boss of the current run have been spawned. */
        public boolean populated;
        public int runs;
        /** Whether the template has been placed in the world yet. */
        public boolean built;
        public int emptySeconds;
        /** New dungeons start sealed. Older saves leave this false so their entrance stays open. */
        public boolean sealed;

        public Dungeon(Identifier shard, ResourceKey<Level> dimension, BlockPos origin, Status status, boolean populated, int runs, boolean built) {
            this(shard, dimension, origin, status, populated, runs, built, false);
        }

        public Dungeon(Identifier shard, ResourceKey<Level> dimension, BlockPos origin, Status status, boolean populated, int runs, boolean built,
                boolean sealed) {
            this.shard = shard;
            this.dimension = dimension;
            this.origin = origin;
            this.status = status;
            this.populated = populated;
            this.runs = runs;
            this.built = built;
            this.sealed = sealed;
        }
    }

    public static final Codec<ShardState> CODEC = RecordCodecBuilder.create(i -> i.group(
            Identifier.CODEC.listOf().optionalFieldOf("obtained", List.of()).forGetter(s -> List.copyOf(s.obtained)),
            Codec.unboundedMap(Identifier.CODEC, Codec.INT).optionalFieldOf("victories", Map.of()).forGetter(s -> Map.copyOf(s.victories)),
            Dungeon.CODEC.listOf().optionalFieldOf("dungeons", List.of()).forGetter(s -> List.copyOf(s.dungeons.values()))
    ).apply(i, ShardState::new));

    public final Set<Identifier> obtained = new LinkedHashSet<>();
    public final Map<Identifier, Integer> victories = new HashMap<>();
    public final Map<Identifier, Dungeon> dungeons = new LinkedHashMap<>();

    public ShardState() {}

    private ShardState(List<Identifier> obtained, Map<Identifier, Integer> victories, List<Dungeon> dungeons) {
        this.obtained.addAll(obtained);
        this.victories.putAll(victories);
        dungeons.forEach(d -> this.dungeons.put(d.shard, d));
    }
}
