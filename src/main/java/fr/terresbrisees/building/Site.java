package fr.terresbrisees.building;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import fr.terresbrisees.data.BuildingDefinition;
import fr.terresbrisees.data.Schematic;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** One placed building: a construction site, an upgrade in progress or a completed building. */
public final class Site {
    public record Contribution(BlockPos pos, UUID player) {
        static final Codec<Contribution> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Contribution::pos),
                UUIDUtil.CODEC.fieldOf("player").forGetter(Contribution::player)
        ).apply(i, Contribution::new));
    }

    /** State of an upgrade slot before the upgrade began. */
    public record Snapshot(BlockPos pos, BlockState state, Optional<CompoundTag> entity) {
        static final Codec<Snapshot> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Snapshot::pos),
                BlockState.CODEC.fieldOf("state").forGetter(Snapshot::state),
                CompoundTag.CODEC.optionalFieldOf("entity").forGetter(Snapshot::entity)
        ).apply(i, Snapshot::new));
    }

    /** Which plan the site follows, and what moving to the detailed design set aside. */
    private record Plan(boolean designed, Optional<BlockPos> legacyOrigin, List<Snapshot> ground, List<BlockPos> reused) {
        static final Plan NONE = new Plan(false, Optional.empty(), List.of(), List.of());
        static final Codec<Plan> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.BOOL.optionalFieldOf("designed", false).forGetter(Plan::designed),
                BlockPos.CODEC.optionalFieldOf("legacy_origin").forGetter(Plan::legacyOrigin),
                Snapshot.CODEC.listOf().optionalFieldOf("ground", List.of()).forGetter(Plan::ground),
                BlockPos.CODEC.listOf().optionalFieldOf("reused", List.of()).forGetter(Plan::reused)
        ).apply(i, Plan::new));
    }

    private record Work(int previousLevel, List<Contribution> contributions, List<Snapshot> snapshots,
            Map<String, String> names, Optional<Vote> vote) {
        static final Codec<Work> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.optionalFieldOf("previous_level", 0).forGetter(Work::previousLevel),
                Contribution.CODEC.listOf().optionalFieldOf("contributions", List.of()).forGetter(Work::contributions),
                Snapshot.CODEC.listOf().optionalFieldOf("snapshots", List.of()).forGetter(Work::snapshots),
                Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("names", Map.of()).forGetter(Work::names),
                Vote.CODEC.optionalFieldOf("vote").forGetter(Work::vote)
        ).apply(i, Work::new));
    }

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
            Codec.BOOL.optionalFieldOf("started", false).forGetter(s -> s.started),
            Work.CODEC.optionalFieldOf("work", new Work(0, List.of(), List.of(), Map.of(), Optional.empty())).forGetter(Site::work),
            Plan.CODEC.optionalFieldOf("plan", Plan.NONE).forGetter(Site::plan)
    ).apply(i, Site::new));

    public final Identifier building;
    public int level;
    public ResourceKey<Level> dimension;
    public BlockPos origin;
    public Rotation rotation;
    /** The player who placed the site or started the upgrade. */
    public UUID placer;
    public String placerName;
    public boolean completed;
    /** True when an administrator lifted the protection. */
    public boolean unlocked;
    /** True once a player has placed a structural block. */
    public boolean started;

    /** Completed level an upgrade builds on, or 0 for a new building. */
    public int previousLevel;
    public final Long2ObjectOpenHashMap<UUID> contributions = new Long2ObjectOpenHashMap<>();
    public final Map<UUID, String> names = new HashMap<>();
    public final List<Snapshot> snapshots = new ArrayList<>();
    public Vote vote;
    /** True when the site follows the detailed design. Sites saved before 1.12.0 follow the former plan. */
    public boolean designed;
    /** Origin of the former building while an upgrade moves it to the detailed design. */
    public BlockPos legacyOrigin;
    /** Natural ground cleared for this work, put back if it is cancelled. */
    public final List<Snapshot> ground = new ArrayList<>();
    /** Slots filled with blocks taken from the former building. */
    public final LongOpenHashSet reused = new LongOpenHashSet();

    // Runtime state, rebuilt from the data files and the world.
    public BuildingDefinition definition;
    public BuildingDefinition.Level levelDefinition;
    public BlockPos[] positions = new BlockPos[0];
    public BlockState[] expected = new BlockState[0];
    public boolean[] done = new boolean[0];
    /** Slots carried over unchanged from the previous level. */
    public boolean[] kept = new boolean[0];
    public final Long2IntOpenHashMap index = new Long2IntOpenHashMap();
    /** Previous-level blocks that the upgrade removes. */
    public final Long2ObjectOpenHashMap<BlockState> removals = new Long2ObjectOpenHashMap<>();
    public final LongOpenHashSet pendingRemovals = new LongOpenHashSet();
    public BoundingBox bounds = new BoundingBox(BlockPos.ZERO);
    /** Box around the blocks of this level, computed on demand. */
    BoundingBox volume;
    /** Box around every block of this level, computed on demand. */
    private BoundingBox built;
    public int doneCount;
    public boolean dirty;

    public Site(Identifier building, int level, ResourceKey<Level> dimension, BlockPos origin, Rotation rotation,
            UUID placer, String placerName, boolean completed, boolean unlocked, boolean started) {
        this(building, level, dimension, origin, rotation, placer, placerName, completed, unlocked, started,
                new Work(0, List.of(), List.of(), Map.of(), Optional.empty()), Plan.NONE);
    }

    private Site(Identifier building, int level, ResourceKey<Level> dimension, BlockPos origin, Rotation rotation,
            UUID placer, String placerName, boolean completed, boolean unlocked, boolean started, Work work, Plan plan) {
        this.designed = plan.designed();
        this.legacyOrigin = plan.legacyOrigin().orElse(null);
        ground.addAll(plan.ground());
        for (BlockPos p : plan.reused()) {
            reused.add(p.asLong());
        }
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
        this.previousLevel = work.previousLevel();
        for (Contribution c : work.contributions()) {
            contributions.put(c.pos().asLong(), c.player());
        }
        work.names().forEach((k, v) -> names.put(UUID.fromString(k), v));
        snapshots.addAll(work.snapshots());
        vote = work.vote().orElse(null);
        index.defaultReturnValue(-1);
    }

    private Work work() {
        List<Contribution> list = new ArrayList<>();
        for (var e : contributions.long2ObjectEntrySet()) {
            list.add(new Contribution(BlockPos.of(e.getLongKey()), e.getValue()));
        }
        Map<String, String> n = new HashMap<>();
        names.forEach((k, v) -> n.put(k.toString(), v));
        return new Work(previousLevel, list, List.copyOf(snapshots), n, Optional.ofNullable(vote));
    }

    private Plan plan() {
        List<BlockPos> list = new ArrayList<>();
        for (long k : reused) {
            list.add(BlockPos.of(k));
        }
        return new Plan(designed, Optional.ofNullable(legacyOrigin), List.copyOf(ground), list);
    }

    /** Whether this upgrade moves the building from its former plan to the detailed design. */
    public boolean migrating() {
        return upgrading() && legacyOrigin != null && definition != null && definition.designed()
                && definition.design().legacy() != null;
    }

    /** Whether a slot lies in the layers sunk into the ground. */
    public boolean sunk(BlockPos pos) {
        return definition != null && pos.getY() < origin.getY() + definition.sink();
    }

    public boolean bind(BuildingDefinition def) {
        if (def != null) {
            def = def.plan(designed);
        }
        definition = def;
        levelDefinition = def == null ? null : def.level(level);
        index.clear();
        removals.clear();
        pendingRemovals.clear();
        doneCount = 0;
        volume = null;
        built = null;
        if (levelDefinition == null) {
            positions = new BlockPos[0];
            expected = new BlockState[0];
            done = new boolean[0];
            kept = new boolean[0];
            return false;
        }
        Vec3i fp = def.footprint();
        bounds = boundsOf(origin, fp, rotation);
        var blocks = levelDefinition.schematic().blocks();
        positions = new BlockPos[blocks.size()];
        expected = new BlockState[blocks.size()];
        done = new boolean[blocks.size()];
        kept = new boolean[blocks.size()];
        for (int i = 0; i < blocks.size(); i++) {
            Schematic.Entry e = blocks.get(i);
            positions[i] = origin.offset(Schematic.rotate(e.pos(), fp, rotation));
            expected[i] = e.state().rotate(rotation);
            index.put(positions[i].asLong(), i);
        }
        BuildingDefinition.Level prev = upgrading() && !migrating() ? def.level(previousLevel) : null;
        if (prev != null) {
            for (Schematic.Entry e : prev.schematic().blocks()) {
                long key = origin.offset(Schematic.rotate(e.pos(), fp, rotation)).asLong();
                BlockState old = e.state().rotate(rotation);
                int i = index.get(key);
                if (i < 0) {
                    removals.put(key, old);
                } else if (Schematic.matches(expected[i], old)) {
                    kept[i] = true;
                }
            }
        }
        return true;
    }

    public static BoundingBox boundsOf(BlockPos origin, Vec3i footprint, Rotation rotation) {
        Vec3i size = Schematic.rotatedSize(footprint, rotation);
        return new BoundingBox(origin.getX(), origin.getY(), origin.getZ(),
                origin.getX() + size.getX() - 1, origin.getY() + size.getY() - 1, origin.getZ() + size.getZ() - 1);
    }

    /** World position of a cell of the plan. */
    public BlockPos world(BlockPos local) {
        return origin.offset(Schematic.rotate(local, definition.footprint(), rotation));
    }

    public boolean monument() {
        return bound() && definition.monument() != null;
    }

    /** The entrance of a monument, moved {@code offset} blocks sideways. */
    public BlockPos entrance(int offset) {
        BlockPos e = definition.monument().entrance();
        return world(new BlockPos(Math.clamp(e.getX() + offset, 0, definition.footprint().getX() - 1), e.getY(), e.getZ()));
    }

    /** Area the village treats as this building: what is built of a monument, the whole footprint otherwise. */
    public BoundingBox area() {
        if (!monument() || positions.length == 0) {
            return bounds;
        }
        if (built == null) {
            int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE;
            int x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
            for (BlockPos p : positions) {
                x0 = Math.min(x0, p.getX()); y0 = Math.min(y0, p.getY()); z0 = Math.min(z0, p.getZ());
                x1 = Math.max(x1, p.getX()); y1 = Math.max(y1, p.getY()); z1 = Math.max(z1, p.getZ());
            }
            built = new BoundingBox(x0, y0, z0, x1, y1, z1);
        }
        return built;
    }

    public boolean bound() {
        return levelDefinition != null;
    }

    public boolean upgrading() {
        return !completed && previousLevel > 0;
    }

    /** Level the building currently counts as for requirements. */
    public int effectiveLevel() {
        return completed ? level : previousLevel;
    }

    public boolean hasProtection() {
        return bound() && !unlocked && (completed || upgrading());
    }

    /** The state a protected slot must keep, or null when the slot is free. */
    public BlockState lockedAt(BlockPos pos) {
        if (!hasProtection() || !bounds.isInside(pos)) {
            return null;
        }
        int i = index.get(pos.asLong());
        if (i < 0 || (!completed && !kept[i] && !reused.contains(pos.asLong()))) {
            return null;
        }
        return expected[i];
    }

    public boolean ready() {
        return bound() && !completed && doneCount == positions.length && pendingRemovals.isEmpty();
    }

    public int total() {
        return positions.length + removals.size();
    }

    public int progress() {
        return doneCount + removals.size() - pendingRemovals.size();
    }

    public void update(int i, BlockState actual) {
        boolean now = Schematic.matches(expected[i], actual);
        if (now != done[i]) {
            done[i] = now;
            doneCount += now ? 1 : -1;
            dirty = true;
        }
    }

    public void updateRemoval(long key, BlockState actual) {
        BlockState old = removals.get(key);
        boolean pending = actual.getBlock() == old.getBlock();
        if (pending ? pendingRemovals.add(key) : pendingRemovals.remove(key)) {
            dirty = true;
        }
    }

    public Map<Item, Integer> remaining() {
        Map<Item, Integer> result = new LinkedHashMap<>();
        for (int i = 0; i < positions.length; i++) {
            if (!done[i]) {
                Schematic.addMaterial(result, expected[i]);
            }
        }
        return result;
    }

    public void clearWork() {
        previousLevel = 0;
        contributions.clear();
        names.clear();
        snapshots.clear();
        vote = null;
        legacyOrigin = null;
        ground.clear();
        reused.clear();
    }
}
