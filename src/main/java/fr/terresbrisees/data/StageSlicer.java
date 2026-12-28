package fr.terresbrisees.data;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * Cuts one stage schematic into consecutive levels. Each level is the previous stage's
 * result with every slice up to that level applied.
 */
public final class StageSlicer {
    public record Region(BlockPos min, BlockPos max) {
        boolean contains(BlockPos p) {
            return p.getX() >= min.getX() && p.getY() >= min.getY() && p.getZ() >= min.getZ()
                    && p.getX() <= max.getX() && p.getY() <= max.getY() && p.getZ() <= max.getZ();
        }
    }

    private StageSlicer() {}

    /**
     * @param base the building before this stage, or null
     * @param stage the full building at the end of this stage
     * @param slices regions of each slice, or an empty list to slice from the bottom up
     * @param index zero-based slice to produce
     */
    public static Schematic slice(Schematic base, Schematic stage, List<List<Region>> slices, int count, int index) {
        Map<BlockPos, BlockState> before = new HashMap<>();
        if (base != null) {
            for (Schematic.Entry e : base.blocks()) {
                before.put(e.pos(), e.state());
            }
        }
        Map<BlockPos, BlockState> after = new LinkedHashMap<>();
        for (Schematic.Entry e : stage.blocks()) {
            after.put(e.pos(), e.state());
        }
        List<BlockPos> changed = new ArrayList<>();
        for (var e : after.entrySet()) {
            BlockState old = before.get(e.getKey());
            if (old == null || !Schematic.matches(e.getValue(), old)) {
                changed.add(e.getKey());
            }
        }
        for (BlockPos p : before.keySet()) {
            if (!after.containsKey(p)) {
                changed.add(p);
            }
        }
        Map<BlockPos, Integer> owner = new HashMap<>();
        if (slices.isEmpty()) {
            changed.sort(Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparingInt(BlockPos::getX).thenComparingInt(BlockPos::getZ));
            for (int i = 0; i < changed.size(); i++) {
                BlockPos p = changed.get(i);
                BlockState s = after.getOrDefault(p, before.get(p));
                Integer below = owner.get(p.below());
                if (below != null && s.getValueOrElse(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER) == DoubleBlockHalf.UPPER) {
                    owner.put(p, below);
                } else {
                    owner.put(p, (int) ((long) i * count / changed.size()));
                }
            }
        } else {
            for (BlockPos p : changed) {
                int found = count - 1;
                outer:
                for (int s = 0; s < slices.size(); s++) {
                    for (Region r : slices.get(s)) {
                        if (r.contains(p)) {
                            found = s;
                            break outer;
                        }
                    }
                }
                owner.put(p, found);
            }
        }
        Map<BlockPos, BlockState> result = new LinkedHashMap<>();
        for (var e : after.entrySet()) {
            Integer o = owner.get(e.getKey());
            if (o == null || o <= index) {
                result.put(e.getKey(), e.getValue());
            } else if (before.containsKey(e.getKey())) {
                result.put(e.getKey(), before.get(e.getKey()));
            }
        }
        for (var e : before.entrySet()) {
            if (!after.containsKey(e.getKey()) && owner.get(e.getKey()) > index) {
                result.put(e.getKey(), e.getValue());
            }
        }
        List<Schematic.Entry> blocks = new ArrayList<>(result.size());
        result.forEach((p, s) -> blocks.add(new Schematic.Entry(p, s)));
        blocks.sort(Comparator.<Schematic.Entry>comparingInt(e -> e.pos().getY())
                .thenComparingInt(e -> e.pos().getX()).thenComparingInt(e -> e.pos().getZ()));
        return new Schematic(stage.size(), List.copyOf(blocks));
    }
}
