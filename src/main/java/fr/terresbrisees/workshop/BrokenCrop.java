package fr.terresbrisees.workshop;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;

/** A crop from the broken biomes. It grows slowly in the open and thrives inside the greenhouse. */
public class BrokenCrop extends CropBlock {
    private final String crop;

    public BrokenCrop(String crop, Properties properties) {
        super(properties);
        this.crop = crop;
    }

    @Override
    protected ItemLike getBaseSeedId() {
        return ExtensionItems.get("graines_" + crop);
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int greenhouse = WorkshopManager.greenhouseLevel(level, pos);
        if (greenhouse <= 0) {
            if (random.nextInt(3) == 0) {
                super.randomTick(state, level, pos, random);
            }
            return;
        }
        for (int i = 0; i < 1 + Math.min(4, greenhouse / 4); i++) {
            BlockState now = level.getBlockState(pos);
            if (!now.is(this) || isMaxAge(now)) {
                return;
            }
            super.randomTick(now, level, pos, random);
        }
    }
}
