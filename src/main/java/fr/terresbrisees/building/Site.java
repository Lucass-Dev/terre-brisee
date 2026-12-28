package fr.terresbrisees.building;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import fr.terresbrisees.data.BuildingDefinition;
import fr.terresbrisees.data.Schematic;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** One placed building: either a construction site or a completed building. */
public final class Site {
    public static final Codec<Site> CODEC = RecordCodecBuilder.create(i -> i.group(
            Identifier.CODEC.fieldOf("building").forGetter(s -> s.building),
            Codec.INT.fieldOf("level").forGetter(s -> s.level),
            ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(s -> s.dimension),
            BlockPos.CODEC.fieldOf("origin").forGetter(s -> s.origin),
            Rotation.CODEC.fieldOf("rotation").forGetter(s -> s.rotation),
            UUIDUtil.CODEC.fieldOf("placer").forGetter(s -> s.placer),
            Codec.STRING.fieldOf("placer_name").forGetter(s -> s.placerName),
            Codec.BOOL.fieldOf("completed").forGetter(s -> s.completed),
            Codec.BOOL.optionalFieldOf("unlocked", false).forGetter(s -> s.unlocked),
            Codec.BOOL.optionalFieldOf("started", false).forGetter(s -> s.started)
    ).apply(i, Site::new));

    public final Identifier building;
    public final int level;
    public ResourceKey<Level> dimension;
    public BlockPos origin;
    public Rotation rotation;
    public final UUID placer;
    public final String placerName;
    public boolean completed;
    /** True when an administrator lifted the protection. */
    public boolean unlocked;
    /** True once a player has placed a structural block. */
    public boolean started;

    // Runtime state, rebuilt from the data files and the world.
    public BuildingDefinition definition;
    public BuildingDefinition.Level levelDefinition;
    public BlockPos[] positions = new BlockPos[0];
    public BlockState[] expected = new BlockState[0];
    public boolean[] done = new boolean[0];
    public final Long2IntOpenHashMap index = new Long2IntOpenHashMap();
    public BoundingBox bounds = new BoundingBox(BlockPos.ZERO);
    public int doneCount;
    public boolean dirty;

    public Site(Identifier building, int level, ResourceKey<Level> dimension, BlockPos origin, Rotation rotation,
            UUID placer, String placerName, boolean completed, boolean unlocked, boolean started) {
        this.building = building;
        this.level = level;
        this.dimension = dimension;
        this.origin = origin;
        this.rotation = rotation;
        this.placer = placer;
        this.placerName = placerName;
        this.completed = completed;
        this.unlocked = unlocked;
        this.started = started;
        index.defaultReturnValue(-1);
    }

    public boolean bind(BuildingDefinition def) {
        definition = def;
        levelDefinition = def == null ? null : def.level(level);
        index.clear();
        if (levelDefinition == null) {
            positions = new BlockPos[0];
            expected = new BlockState[0];
            done = new boolean[0];
            doneCount = 0;
            return false;
        }
        Vec3i fp = def.footprint();
        bounds = boundsOf(origin, fp, rotation);
        var blocks = levelDefinition.schematic().blocks();
        positions = new BlockPos[blocks.size()];
        expected = new BlockState[blocks.size()];
        done = new boolean[blocks.size()];
        doneCount = 0;
        for (int i = 0; i < blocks.size(); i++) {
            Schematic.Entry e = blocks.get(i);
            positions[i] = origin.offset(Schematic.rotate(e.pos(), fp, rotation));
            expected[i] = e.state().rotate(rotation);
            index.put(positions[i].asLong(), i);
        }
        return true;
    }

    public static BoundingBox boundsOf(BlockPos origin, Vec3i footprint, Rotation rotation) {
        Vec3i size = Schematic.rotatedSize(footprint, rotation);
        return new BoundingBox(origin.getX(), origin.getY(), origin.getZ(),
                origin.getX() + size.getX() - 1, origin.getY() + size.getY() - 1, origin.getZ() + size.getZ() - 1);
    }

    public boolean bound() {
        return levelDefinition != null;
    }

    public boolean isProtected() {
        return completed && !unlocked && bound();
    }

    public boolean ready() {
        return bound() && !completed && doneCount == positions.length;
    }

    public void update(int i, BlockState actual) {
        boolean now = Schematic.matches(expected[i], actual);
        if (now != done[i]) {
            done[i] = now;
            doneCount += now ? 1 : -1;
            dirty = true;
        }
    }

    public Map<Item, Integer> remaining() {
        Map<Item, Integer> result = new LinkedHashMap<>();
        for (int i = 0; i < positions.length; i++) {
            if (!done[i]) {
                int n = Schematic.itemCount(expected[i]);
                if (n > 0) {
                    result.merge(expected[i].getBlock().asItem(), n, Integer::sum);
                }
            }
        }
        return result;
    }
}
