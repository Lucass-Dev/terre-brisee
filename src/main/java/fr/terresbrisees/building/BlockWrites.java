package fr.terresbrisees.building;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;

/** Silent block writes used by upgrades, cancellations and moves. */
final class BlockWrites {
    static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS
            | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS | Block.UPDATE_SKIP_ON_PLACE;

    private BlockWrites() {}

    static CompoundTag capture(ServerLevel level, BlockPos pos) {
        BlockEntity be = level.getBlockEntity(pos);
        return be == null ? null : be.saveWithFullMetadata(level.registryAccess());
    }

    static List<ItemStack> contents(BlockEntity be) {
        List<ItemStack> out = new ArrayList<>();
        if (be instanceof Container c) {
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack s = c.getItem(i);
                if (!s.isEmpty()) {
                    out.add(s.copy());
                }
            }
        }
        return out;
    }

    static List<ItemStack> contents(ServerLevel level, BlockPos pos, BlockState state, CompoundTag entity) {
        return entity == null ? List.of() : contents(BlockEntity.loadStatic(pos, state, entity, level.registryAccess()));
    }

    /** Removes a block without dropping it, but drops whatever it contained. */
    static void clear(ServerLevel level, BlockPos pos) {
        for (ItemStack s : contents(level.getBlockEntity(pos))) {
            net.minecraft.world.Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), s);
        }
        write(level, pos, Blocks.AIR.defaultBlockState(), null);
    }

    static void write(ServerLevel level, BlockPos pos, BlockState state, CompoundTag entity) {
        Protection.bypass(() -> {
            if (level.getBlockEntity(pos) != null || entity != null) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
            }
            level.setBlock(pos, state, FLAGS);
            if (entity != null) {
                BlockEntity be = level.getBlockEntity(pos);
                if (be != null) {
                    be.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), entity));
                    be.setChanged();
                    level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
                }
            }
        });
    }
}
