package fr.terresbrisees.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SlabType;

/** The structural blocks of one building level, relative to the footprint origin. */
public record Schematic(Vec3i size, List<Entry> blocks) {
    public record Entry(BlockPos pos, BlockState state) {}

    /** Properties the builder chooses when placing. Everything else may change on its own. */
    private static final Set<String> ENFORCED = Set.of(
            "facing", "axis", "half", "type", "rotation", "attachment", "face", "hanging", "orientation", "part");

    public static Schematic fromNbt(CompoundTag tag) {
        ListTag sizeTag = tag.getListOrEmpty("size");
        Vec3i size = new Vec3i(sizeTag.getIntOr(0, 0), sizeTag.getIntOr(1, 0), sizeTag.getIntOr(2, 0));
        ListTag paletteTag = tag.contains("palette")
                ? tag.getListOrEmpty("palette")
                : tag.getListOrEmpty("palettes").getListOrEmpty(0);
        List<BlockState> palette = new ArrayList<>();
        for (int i = 0; i < paletteTag.size(); i++) {
            palette.add(NbtUtils.readBlockState(BuiltInRegistries.BLOCK, paletteTag.getCompoundOrEmpty(i)));
        }
        ListTag blocksTag = tag.getListOrEmpty("blocks");
        List<Entry> blocks = new ArrayList<>();
        for (int i = 0; i < blocksTag.size(); i++) {
            CompoundTag b = blocksTag.getCompoundOrEmpty(i);
            int index = b.getIntOr("state", -1);
            if (index < 0 || index >= palette.size()) {
                continue;
            }
            BlockState state = palette.get(index);
            if (state.isAir() || state.is(Blocks.STRUCTURE_VOID) || state.is(Blocks.STRUCTURE_BLOCK)
                    || state.is(Blocks.JIGSAW)) {
                continue;
            }
            ListTag p = b.getListOrEmpty("pos");
            blocks.add(new Entry(new BlockPos(p.getIntOr(0, 0), p.getIntOr(1, 0), p.getIntOr(2, 0)), state));
        }
        return new Schematic(size, List.copyOf(blocks));
    }

    public static boolean matches(BlockState expected, BlockState actual) {
        if (expected == actual) {
            return true;
        }
        if (expected.getBlock() != actual.getBlock()) {
            return false;
        }
        for (Property<?> property : expected.getProperties()) {
            if (property == BlockStateProperties.CHEST_TYPE) {
                continue;
            }
            if (ENFORCED.contains(property.getName()) && !expected.getValue(property).equals(actual.getValue(property))) {
                return false;
            }
        }
        return true;
    }

    /** Number of items consumed to place this block. */
    public static int itemCount(BlockState state) {
        if (state.getBlock().asItem() == Items.AIR) {
            return 0;
        }
        if (state.getValueOrElse(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER) == DoubleBlockHalf.UPPER) {
            return 0;
        }
        if (state.getValueOrElse(BlockStateProperties.BED_PART, BedPart.FOOT) == BedPart.HEAD) {
            return 0;
        }
        if (state.getValueOrElse(BlockStateProperties.SLAB_TYPE, SlabType.BOTTOM) == SlabType.DOUBLE) {
            return 2;
        }
        return 1;
    }

    public Map<Item, Integer> materials() {
        Map<Item, Integer> result = new LinkedHashMap<>();
        for (Entry e : blocks) {
            int n = itemCount(e.state());
            if (n > 0) {
                result.merge(e.state().getBlock().asItem(), n, Integer::sum);
            }
        }
        return result;
    }

    public static Vec3i rotatedSize(Vec3i size, Rotation rotation) {
        return switch (rotation) {
            case CLOCKWISE_90, COUNTERCLOCKWISE_90 -> new Vec3i(size.getZ(), size.getY(), size.getX());
            default -> size;
        };
    }

    /** Rotates a position inside a box while keeping the box's minimum corner at the origin. */
    public static BlockPos rotate(BlockPos p, Vec3i size, Rotation rotation) {
        int x = p.getX(), y = p.getY(), z = p.getZ();
        return switch (rotation) {
            case NONE -> p;
            case CLOCKWISE_90 -> new BlockPos(size.getZ() - 1 - z, y, x);
            case CLOCKWISE_180 -> new BlockPos(size.getX() - 1 - x, y, size.getZ() - 1 - z);
            case COUNTERCLOCKWISE_90 -> new BlockPos(z, y, size.getX() - 1 - x);
        };
    }
}
