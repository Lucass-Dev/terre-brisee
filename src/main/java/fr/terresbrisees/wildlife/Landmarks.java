package fr.terresbrisees.wildlife;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.data.ContentLoader;
import fr.terresbrisees.data.ShardDefinition;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Places a small landmark in custom biome patches that do not hold the shard dungeon. */
public final class Landmarks {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final Set<Long> DONE = new HashSet<>();
    private static int ticks;

    private Landmarks() {}

    public static void register(IEventBus bus) {
        bus.addListener(Landmarks::onTick);
    }

    private static void onTick(ServerTickEvent.Post event) {
        if (++ticks % 80 != 0 || BuildingManager.server() == null) {
            return;
        }
        for (ServerPlayer player : BuildingManager.server().getPlayerList().getPlayers()) {
            ServerLevel level = player.level();
            BlockPos at = player.blockPosition();
            var biome = level.getBiome(at);
            ShardDefinition match = null;
            for (ShardDefinition def : ContentLoader.get().shards().values()) {
                if (def.dimension().equals(level.dimension()) && biome.is(def.biome())) {
                    match = def;
                    break;
                }
            }
            if (match == null) {
                continue;
            }
            int cx = Math.floorDiv(at.getX(), 384);
            int cz = Math.floorDiv(at.getZ(), 384);
            long key = (((long) cx) << 32) ^ (cz & 0xffffffffL) ^ match.id().hashCode();
            if (!DONE.add(key)) {
                continue;
            }
            var dungeon = BuildingManager.state().shards.dungeons.get(match.id());
            if (dungeon != null && Math.floorDiv(dungeon.origin.getX(), 384) == cx && Math.floorDiv(dungeon.origin.getZ(), 384) == cz) {
                continue;
            }
            place(level, match, at);
        }
    }

    private static void place(ServerLevel level, ShardDefinition def, BlockPos near) {
        int x = near.getX() + 12;
        int z = near.getZ() + 12;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (y <= level.getMinY() + 2) {
            return;
        }
        BlockState base = level.getBlockState(new BlockPos(x, y - 1, z));
        if (base.isAir() || !base.getFluidState().isEmpty()) {
            return;
        }
        BlockPos o = new BlockPos(x, y, z);
        for (var site : BuildingManager.state().sites.values()) {
            if (site.monument() && site.dimension == level.dimension() && site.bounds.inflatedBy(4).isInside(o)) {
                return;
            }
        }
        Block stone = Blocks.STONE_BRICKS;
        Block light = Blocks.LANTERN;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (Math.abs(dx) == 2 || Math.abs(dz) == 2) {
                    level.setBlock(o.offset(dx, 0, dz), stone.defaultBlockState(), FLAGS);
                }
            }
        }
        level.setBlock(o, Blocks.CHISELED_STONE_BRICKS.defaultBlockState(), FLAGS);
        level.setBlock(o.above(), light.defaultBlockState(), FLAGS);
        level.setBlock(o.offset(2, 1, 0), Blocks.STONE_BRICK_WALL.defaultBlockState(), FLAGS);
        level.setBlock(o.offset(-2, 1, 0), Blocks.STONE_BRICK_WALL.defaultBlockState(), FLAGS);
        TerresBrisees.LOGGER.info("Repère de biome posé pour {} en {}", def.biome(), o.toShortString());
    }
}
