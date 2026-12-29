package fr.terresbrisees.building;

import fr.terresbrisees.data.BuildingDefinition;
import fr.terresbrisees.data.Schematic;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.shapes.CollisionContext;

/** What detailed designs need in the world: prepared ground, assisted placement, pools and room for former buildings. */
public final class DesignWork {
    private static final int SEARCH = 96;
    private static final int STEP = 4;

    private DesignWork() {}

    // ---------------------------------------------------------------- assisted placement

    /** The state a design expects where the player places this item, or null to place it the usual way. */
    public static BlockState assisted(BlockItem item, BlockPlaceContext context) {
        WorldState state = BuildingManager.state();
        Player player = context.getPlayer();
        if (state == null || player == null || !(context.getLevel() instanceof ServerLevel level)) {
            return null;
        }
        BlockPos pos = context.getClickedPos();
        for (Site site : state.sites.values()) {
            if (site.completed || !site.bound() || !site.definition.designed() || site.dimension != level.dimension()
                    || !site.bounds.isInside(pos)) {
                continue;
            }
            int i = site.index.get(pos.asLong());
            if (i < 0 || site.kept[i] || site.reused.contains(pos.asLong())) {
                return null;
            }
            BlockState want = site.expected[i];
            if (Schematic.item(want) != item || Schematic.itemCount(want) == 0 || want.getBlock() instanceof ScaffoldingBlock) {
                return null;
            }
            if (want.getValueOrElse(BlockStateProperties.SLAB_TYPE, SlabType.BOTTOM) == SlabType.DOUBLE) {
                return null;
            }
            BlockPos other = null;
            if (want.getValueOrElse(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER) == DoubleBlockHalf.LOWER) {
                other = pos.above();
            } else if (want.getBlock() instanceof BedBlock) {
                other = pos.relative(want.getValue(BedBlock.FACING));
            }
            if (other != null && !level.getBlockState(other).canBeReplaced()) {
                return null;
            }
            SiteClearance.beforePlacing(level, pos, want);
            if (want.getBlock() instanceof VegetationBlock) {
                till(level, site, pos.below());
            }
            if (!want.canSurvive(level, pos) && !(want.getBlock() instanceof CropBlock && level.getBlockState(pos.below()).is(Blocks.FARMLAND))) {
                return null;
            }
            if (!level.isUnobstructed(want, pos, CollisionContext.placementContext(player))) {
                return null;
            }
            if (want.getBlock() instanceof LeavesBlock) {
                want = want.trySetValue(BlockStateProperties.PERSISTENT, true);
            }
            BlockState shaped = Block.updateFromNeighbourShapes(want, level, pos);
            return Schematic.matches(site.expected[i], shaped) ? shaped : want;
        }
        return null;
    }

    // ---------------------------------------------------------------- ground

    static boolean natural(BlockState s) {
        return s.is(BlockTags.SUBSTRATE_OVERWORLD) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.SAND)
                || s.is(Blocks.GRAVEL) || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE) || s.is(Blocks.CLAY)
                || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.CALCITE) || s.is(BlockTags.BADLANDS_TERRACOTTA);
    }

    private static boolean wild(BlockState s) {
        return s.getBlock() instanceof VegetationBlock && !(s.getBlock() instanceof CropBlock) || s.getBlock() instanceof VineBlock
                || s.getBlock() instanceof LeavesBlock && !s.getValueOrElse(BlockStateProperties.PERSISTENT, true);
    }

    /** Clears natural ground from the sunk slots and wild plants from the others. */
    static void prepare(ServerLevel level, Site site) {
        if (!site.bound() || !site.definition.designed()) {
            return;
        }
        for (int i = 0; i < site.positions.length; i++) {
            BlockPos pos = site.positions[i];
            if (site.kept[i]) {
                continue;
            }
            BlockState now = level.getBlockState(pos);
            if (site.sunk(pos) && site.expected[i].getBlock() instanceof FallingBlock
                    && FallingBlock.isFree(level.getBlockState(pos.below())) && level.getBlockState(pos.below()).isAir()) {
                // Sand and gravel laid in the ground need something under them.
                site.ground.add(new Site.Snapshot(pos.below(), Blocks.AIR.defaultBlockState(), Optional.empty()));
                BlockWrites.write(level, pos.below(), Blocks.DIRT.defaultBlockState(), null);
            }
            if (now.isAir() || Schematic.matches(site.expected[i], now)) {
                continue;
            }
            if (site.sunk(pos) ? natural(now) : wild(now) && !now.canBeReplaced()) {
                site.ground.add(new Site.Snapshot(pos, now, Optional.empty()));
                BlockWrites.write(level, pos, Blocks.AIR.defaultBlockState(), null);
                BlockPos up = pos.above();
                BlockState above = level.getBlockState(up);
                if (site.sunk(pos) && !above.isAir() && (above.canBeReplaced() || wild(above)) && above.getFluidState().isEmpty()) {
                    BlockWrites.write(level, up, Blocks.AIR.defaultBlockState(), null);
                    if (above.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && level.getBlockState(up.above()).is(above.getBlock())) {
                        BlockWrites.write(level, up.above(), Blocks.AIR.defaultBlockState(), null);
                    }
                }
            }
        }
    }

    static void restoreGround(ServerLevel level, Site site) {
        for (Site.Snapshot s : site.ground) {
            BlockState now = level.getBlockState(s.pos());
            if (now.isAir() || now.canBeReplaced() || s.state().isAir() && now.is(Blocks.DIRT)) {
                BlockWrites.write(level, s.pos(), s.state(), null);
            }
        }
        site.ground.clear();
    }

    /** Fills the holes left where removed blocks lay in the ground. */
    static void backfill(ServerLevel level, Site site) {
        if (!site.bound() || !site.definition.designed()) {
            return;
        }
        for (long key : site.removals.keySet()) {
            BlockPos pos = BlockPos.of(key);
            if (site.sunk(pos) && level.getBlockState(pos).isAir()) {
                BlockWrites.write(level, pos, Blocks.GRASS_BLOCK.defaultBlockState(), null);
            }
        }
    }

    // ---------------------------------------------------------------- bulk writes and water

    /** Whether a bulk write may leave this slot as it is. */
    static boolean inPlace(Site site, int i, BlockState now) {
        BlockState want = site.expected[i];
        return Schematic.matches(want, now) && (!site.definition.designed() || now.is(want.getBlock()));
    }

    /** Gives the ground under a plant the soil the plan intends, so that the plant can grow on it. */
    private static void till(ServerLevel level, Site site, BlockPos pos) {
        int j = site.index.get(pos.asLong());
        if (j < 0) {
            return;
        }
        BlockState now = level.getBlockState(pos);
        if (!now.is(site.expected[j].getBlock()) && Schematic.matches(site.expected[j], now)) {
            BlockWrites.write(level, pos, site.expected[j], null);
        }
    }

    /** Reconnects fences, panes, walls and stairs after silent writes. */
    static void connect(ServerLevel level, Site site) {
        if (!site.bound() || !site.definition.designed()) {
            return;
        }
        for (int i = 0; i < site.positions.length; i++) {
            BlockPos pos = site.positions[i];
            BlockState now = level.getBlockState(pos);
            if (now.isAir() || now.is(Blocks.WATER) || now.getProperties().isEmpty()) {
                continue;
            }
            BlockState shaped = Block.updateFromNeighbourShapes(now, level, pos);
            if (shaped != now && shaped.is(now.getBlock()) && Schematic.matches(site.expected[i], shaped)) {
                BlockWrites.write(level, pos, shaped, null);
            }
        }
    }

    /** Gives slots their intended look once the level is validated: crops ripen, pots get their flowers. */
    static void finish(ServerLevel level, Site site) {
        if (!site.bound() || !site.definition.designed()) {
            return;
        }
        for (int i = 0; i < site.positions.length; i++) {
            BlockState now = level.getBlockState(site.positions[i]);
            BlockState want = site.expected[i];
            if (now != want && Schematic.matches(want, now) && (!now.is(want.getBlock()) || want.getBlock() instanceof CropBlock)) {
                BlockWrites.write(level, site.positions[i], want, null);
            }
        }
        connect(level, site);
    }

    /** One source of water fills the whole pool it belongs to. */
    static void fillPools(ServerLevel level, Site site) {
        if (!site.bound() || site.completed || !site.definition.designed()) {
            return;
        }
        LongOpenHashSet seen = new LongOpenHashSet();
        for (int i = 0; i < site.positions.length; i++) {
            if (!site.expected[i].is(Blocks.WATER) || !seen.add(site.positions[i].asLong())) {
                continue;
            }
            List<BlockPos> pool = new ArrayList<>();
            ArrayDeque<BlockPos> todo = new ArrayDeque<>();
            todo.add(site.positions[i]);
            boolean source = false;
            while (!todo.isEmpty()) {
                BlockPos p = todo.poll();
                pool.add(p);
                BlockState now = level.getBlockState(p);
                source |= now.is(Blocks.WATER) && now.getFluidState().isSource();
                for (Direction d : Direction.values()) {
                    BlockPos q = p.relative(d);
                    int j = site.index.get(q.asLong());
                    if (j >= 0 && site.expected[j].is(Blocks.WATER) && seen.add(q.asLong())) {
                        todo.add(q);
                    }
                }
            }
            if (!source) {
                continue;
            }
            for (BlockPos p : pool) {
                BlockState now = level.getBlockState(p);
                if (now.isAir() || now.canBeReplaced() && !(now.is(Blocks.WATER) && now.getFluidState().isSource())) {
                    BlockWrites.write(level, p, Blocks.WATER.defaultBlockState(), null);
                }
            }
        }
    }

    // ---------------------------------------------------------------- former buildings

    /** Nearest origin where the detailed design fits, starting centered on the former building. */
    static BlockPos findOrigin(ServerLevel level, Site site, BuildingDefinition def) {
        int cx = site.bounds.minX() + site.bounds.getXSpan() / 2, cz = site.bounds.minZ() + site.bounds.getZSpan() / 2;
        Vec3i size = Schematic.rotatedSize(def.footprint(), site.rotation);
        BlockPos center = new BlockPos(cx - size.getX() / 2, site.origin.getY() - def.sink(), cz - size.getZ() / 2);
        List<BlockPos> options = new ArrayList<>();
        for (int dx = -SEARCH; dx <= SEARCH; dx += STEP) {
            for (int dz = -SEARCH; dz <= SEARCH; dz += STEP) {
                options.add(center.offset(dx, 0, dz));
            }
        }
        options.sort(Comparator.comparingDouble(p -> p.distSqr(center)));
        for (BlockPos p : options) {
            if (BuildingManager.locationProblem(level, def, p, site.rotation, site) == null) {
                return p;
            }
        }
        return null;
    }

    /** Puts the former building's blocks straight into the new plan wherever it asks for the same item. */
    static void reuse(ServerLevel level, Site site) {
        Map<Item, Integer> stock = new HashMap<>();
        for (Site.Snapshot s : site.snapshots) {
            int n = Schematic.itemCount(s.state());
            if (n > 0) {
                stock.merge(Schematic.item(s.state()), n, Integer::sum);
            }
        }
        if (stock.isEmpty()) {
            return;
        }
        for (int i = 0; i < site.positions.length; i++) {
            BlockPos pos = site.positions[i];
            BlockState want = site.expected[i];
            int n = Schematic.itemCount(want);
            Item item = Schematic.item(want);
            if (n == 0 || stock.getOrDefault(item, 0) < n || !level.getBlockState(pos).canBeReplaced()
                    || Schematic.matches(want, level.getBlockState(pos))) {
                continue;
            }
            if (want.getBlock() instanceof FallingBlock && FallingBlock.isFree(level.getBlockState(pos.below()))) {
                continue;
            }
            if (want.getBlock() instanceof VegetationBlock) {
                till(level, site, pos.below());
            }
            if (!(want.getBlock() instanceof CropBlock) && !want.canSurvive(level, pos)) {
                continue;
            }
            BlockPos other = null;
            if (want.getValueOrElse(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER) == DoubleBlockHalf.LOWER) {
                other = pos.above();
            } else if (want.getBlock() instanceof BedBlock) {
                other = pos.relative(want.getValue(BedBlock.FACING));
            }
            int j = other == null ? -1 : site.index.get(other.asLong());
            if (other != null && (j < 0 || !level.getBlockState(other).canBeReplaced())) {
                continue;
            }
            stock.merge(item, -n, Integer::sum);
            BlockWrites.write(level, pos, want, null);
            site.reused.add(pos.asLong());
            if (j >= 0) {
                BlockWrites.write(level, other, site.expected[j], null);
                site.reused.add(other.asLong());
            }
        }
        connect(level, site);
    }

    /** Items of the former building that the new plan took. */
    static Map<Item, Integer> reusedItems(Site site) {
        Map<Item, Integer> used = new HashMap<>();
        for (long key : site.reused) {
            int i = site.index.get(key);
            if (i >= 0 && Schematic.itemCount(site.expected[i]) > 0) {
                used.merge(Schematic.item(site.expected[i]), Schematic.itemCount(site.expected[i]), Integer::sum);
            }
        }
        return used;
    }

    /** Blocks of the level that cannot stand where the plan puts them, for checking designs. */
    static List<String> unsupported(ServerLevel level, Site site) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < site.positions.length; i++) {
            BlockPos pos = site.positions[i];
            BlockState want = site.expected[i];
            String why = null;
            if (!want.is(Blocks.WATER) && Schematic.item(want) == Items.AIR) {
                why = "sans objet";
            } else if (want.getBlock() instanceof CropBlock) {
                if (!level.getBlockState(pos.below()).is(Blocks.FARMLAND)) {
                    why = "sans terre labourée";
                }
            } else if (!want.canSurvive(level, pos)) {
                why = "sans appui";
            } else if (want.getBlock() instanceof FallingBlock && FallingBlock.isFree(level.getBlockState(pos.below()))) {
                why = "tombe";
            }
            if (why != null) {
                out.add(BuiltInRegistries.BLOCK.getKey(want.getBlock()).getPath() + " " + why
                        + " en " + pos.subtract(site.origin).toShortString());
            }
        }
        return out;
    }
}
