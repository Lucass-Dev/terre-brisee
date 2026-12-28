package fr.terresbrisees.expansion;

import fr.terresbrisees.workshop.WorkshopManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Irrigated, greenhouse, dimension and aquatic crops. */
public class AdvancedCrop extends CropBlock {
    public final String crop;
    public final String kind;
    private final String soil;

    public AdvancedCrop(String crop, String kind, String soil, Properties properties) {
        super(properties);
        this.crop = crop;
        this.kind = kind;
        this.soil = soil;
    }

    @Override
    protected ItemLike getBaseSeedId() {
        return ExpansionRegistry.item("graines_" + crop);
    }

    @Override
    protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
        return soil.isEmpty() ? super.mayPlaceOn(state, level, pos) : state.is(ExpansionRegistry.block(soil));
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        if (soil.isEmpty()) {
            return super.canSurvive(state, level, pos);
        }
        BlockPos below = pos.below();
        return mayPlaceOn(level.getBlockState(below), level, below);
    }

    /** Whether the crop has what it needs to grow. */
    public boolean thriving(ServerLevel level, BlockPos pos) {
        return switch (kind) {
            case "irrigated" -> Farming.irrigated(level, pos);
            case "greenhouse" -> Farming.sheltered(level, pos) || WorkshopManager.greenhouseLevel(level, pos) > 0;
            default -> true;
        };
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!level.isAreaLoaded(pos, 1) || isMaxAge(state) || !thriving(level, pos)) {
            return;
        }
        int odds = 8;
        if (Farming.irrigated(level, pos)) {
            odds -= 2;
        }
        if (Farming.sheltered(level, pos) || WorkshopManager.greenhouseLevel(level, pos) > 0) {
            odds -= 2;
        }
        if (kind.equals("aquatic") && Farming.nearWater(level, pos.below())) {
            odds -= 3;
        }
        if (random.nextInt(Math.max(2, odds)) == 0) {
            level.setBlock(pos, getStateForAge(getAge(state) + 1), 2);
        }
    }

    @Override
    public boolean isValidBonemealTarget(LevelReader level, BlockPos pos, BlockState state) {
        return super.isValidBonemealTarget(level, pos, state) && (!(level instanceof ServerLevel sl) || thriving(sl, pos));
    }
}
