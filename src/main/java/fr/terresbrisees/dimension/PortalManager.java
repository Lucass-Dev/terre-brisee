package fr.terresbrisees.dimension;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.data.ContentLoader;
import fr.terresbrisees.data.PortalDefinition;
import fr.terresbrisees.data.ShardDefinition;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

public final class PortalManager {
    private PortalManager() {}

    public static void travel(ServerLevel from, BlockPos pos, ServerPlayer player, Block block) {
        PortalDefinition def = ContentLoader.get().portals().stream().filter(p -> p.block() == block).findFirst().orElse(null);
        if (def == null) {
            return;
        }
        boolean back = from.dimension() == def.dimension();
        if (!back && from.dimension() != Level.OVERWORLD) {
            player.sendSystemMessage(Component.translatable("message.terres_brisees.portal_wrong_place").withStyle(ChatFormatting.RED));
            return;
        }
        if (!back && pos.getY() > def.maxSourceY()) {
            player.sendSystemMessage(Component.translatable("message.terres_brisees.portal_too_high", def.maxSourceY()).withStyle(ChatFormatting.RED));
            return;
        }
        ServerLevel to = from.getServer().getLevel(back ? Level.OVERWORLD : def.dimension());
        if (to == null) {
            return;
        }
        BlockPos portal = find(to, pos, block);
        if (portal == null) {
            BlockPos spot = back ? surface(to, pos) : arrival(to, pos, def);
            portal = pad(to, spot, def, block);
        }
        BlockPos stand = beside(to, portal);
        player.teleportTo(to, stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, Set.of(), player.getYRot(), player.getXRot(), true);
        player.resetFallDistance();
        to.playSound(null, stand, SoundEvents.PORTAL_TRAVEL, SoundSource.BLOCKS, 0.25f, 1.2f);
        TerresBrisees.LOGGER.info("Portail {} : {} passe de {} à {} en {}", def.id(), player.getScoreboardName(),
                from.dimension().identifier(), to.dimension().identifier(), stand.toShortString());
    }

    /** Places a stable gate of the relay in the dimension of a portal and returns its position. */
    public static BlockPos gate(ServerLevel to, BlockPos near, Block gate) {
        PortalDefinition def = ContentLoader.get().portals().stream().filter(p -> p.dimension() == to.dimension()).findFirst().orElse(null);
        return def == null ? null : pad(to, arrival(to, near, def), def, gate);
    }

    public static void carry(ServerPlayer player, ServerLevel to, BlockPos gate) {
        to.getChunkAt(gate);
        BlockPos stand = beside(to, gate);
        player.teleportTo(to, stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, Set.of(), player.getYRot(), player.getXRot(), true);
        player.resetFallDistance();
        to.playSound(null, stand, SoundEvents.PORTAL_TRAVEL, SoundSource.BLOCKS, 0.25f, 1.2f);
    }

    private static BlockPos find(ServerLevel level, BlockPos near, Block block) {
        for (int cx = (near.getX() - 16) >> 4; cx <= (near.getX() + 16) >> 4; cx++) {
            for (int cz = (near.getZ() - 16) >> 4; cz <= (near.getZ() + 16) >> 4; cz++) {
                var chunk = level.getChunk(cx, cz);
                var sections = chunk.getSections();
                for (int i = 0; i < sections.length; i++) {
                    var s = sections[i];
                    if (s.hasOnlyAir() || !s.maybeHas(st -> st.is(block))) {
                        continue;
                    }
                    int y0 = chunk.getSectionYFromSectionIndex(i) << 4;
                    for (int x = 0; x < 16; x++) {
                        for (int y = 0; y < 16; y++) {
                            for (int z = 0; z < 16; z++) {
                                if (s.getBlockState(x, y, z).is(block)) {
                                    return new BlockPos((cx << 4) + x, y0 + y, (cz << 4) + z);
                                }
                            }
                        }
                    }
                }
            }
        }
        return null;
    }

    private static BlockPos surface(ServerLevel level, BlockPos at) {
        level.getChunkAt(at);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
        return new BlockPos(at.getX(), Math.max(y, level.getMinY() + 1), at.getZ());
    }

    private static BlockPos arrival(ServerLevel level, BlockPos at, PortalDefinition def) {
        level.getChunkAt(at);
        int x = at.getX(), z = at.getZ();
        if (def.terrain() == ShardDefinition.Terrain.CAVE) {
            for (int y = def.maxY(); y >= def.minY(); y--) {
                BlockPos p = new BlockPos(x, y, z);
                if (free(level, p) && free(level, p.above()) && level.getBlockState(p.below()).isSolid()) {
                    return p;
                }
            }
            return new BlockPos(x, (def.minY() + def.maxY()) / 2, z);
        }
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (y < def.minY() || y > def.maxY()) {
            y = (def.minY() + def.maxY()) / 2;
        }
        return new BlockPos(x, y, z);
    }

    private static BlockPos pad(ServerLevel level, BlockPos spot, PortalDefinition def, Block block) {
        BoundingBox box = new BoundingBox(spot.getX() - 2, spot.getY() - 1, spot.getZ() - 2, spot.getX() + 2, spot.getY() + 3, spot.getZ() + 2);
        var dungeon = fr.terresbrisees.shard.DungeonManager.intersecting(level.dimension(), box);
        if (dungeon != null) {
            var d = fr.terresbrisees.shard.DungeonManager.state().dungeons.get(dungeon.id());
            var b = fr.terresbrisees.shard.DungeonManager.bounds(dungeon, d);
            spot = new BlockPos(spot.getX(), spot.getY(), b.maxZ() + 12);
            level.getChunkAt(spot);
        }
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                level.setBlock(spot.offset(dx, -1, dz), def.platform().defaultBlockState(), Block.UPDATE_ALL);
                for (int dy = 0; dy < 4; dy++) {
                    level.setBlock(spot.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                }
            }
        }
        BlockPos portal = spot.offset(0, 0, -2);
        level.setBlock(portal, block.defaultBlockState(), Block.UPDATE_ALL);
        return portal;
    }

    private static BlockPos beside(ServerLevel level, BlockPos portal) {
        for (BlockPos p : new BlockPos[] {portal.south(2), portal.north(2), portal.east(2), portal.west(2), portal.above()}) {
            if (free(level, p) && free(level, p.above()) && !free(level, p.below())) {
                return p;
            }
        }
        return portal.above();
    }

    private static boolean free(ServerLevel level, BlockPos p) {
        var s = level.getBlockState(p);
        return s.getCollisionShape(level, p).isEmpty() && s.getFluidState().isEmpty();
    }
}
