package fr.terresbrisees.building;

import fr.terresbrisees.TerresBrisees;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.Npc;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Moves the village characters out of a construction site, so that they never stand where a block
 * has to go. The characters themselves are kept as they are. Players are never moved.
 */
public final class SiteClearance {
    /** Rings searched around the site, nearest first. */
    private static final int REACH = 8;
    private static final int CLIMB = 8;
    private static final double CLEARANCE = 6;
    /** Characters for whom no way out was found, and the game time before which the sweep leaves them alone. */
    private static final Map<UUID, Long> RETRY = new HashMap<>();

    private SiteClearance() {}

    static void reset() {
        RETRY.clear();
    }

    /** Villagers, wandering traders, iron golems, faction representatives and village guards. */
    public static boolean villageNpc(Entity e) {
        return e instanceof Mob && e.isAlive() && (e instanceof Npc || e instanceof IronGolem || Protection.villageCharacter(e));
    }

    /** Box around the blocks this site works on. The reserved footprint may be far larger. */
    static BoundingBox volume(Site site) {
        if (site.volume == null) {
            int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE;
            int x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
            List<BlockPos> all = new ArrayList<>();
            for (int i = 0; i < site.positions.length; i++) {
                if (!site.monument() || !site.kept[i]) {
                    all.add(site.positions[i]);
                }
            }
            for (long key : site.removals.keySet()) {
                all.add(BlockPos.of(key));
            }
            for (BlockPos p : all) {
                x0 = Math.min(x0, p.getX()); y0 = Math.min(y0, p.getY()); z0 = Math.min(z0, p.getZ());
                x1 = Math.max(x1, p.getX()); y1 = Math.max(y1, p.getY()); z1 = Math.max(z1, p.getZ());
            }
            site.volume = all.isEmpty() ? site.bounds : new BoundingBox(x0, y0, z0, x1, y1, z1);
        }
        return site.volume;
    }

    private static boolean working(Site site) {
        return site.bound() && !site.completed && !site.ready();
    }

    /** The unfinished site whose volume this box touches, or null. */
    private static Site siteTouching(ServerLevel level, AABB box) {
        WorldState state = BuildingManager.state();
        if (state == null) {
            return null;
        }
        for (Site site : state.sites.values()) {
            if (working(site) && site.dimension == level.dimension() && AABB.of(volume(site)).intersects(box)
                    && (!site.monument() || pending(site, box.inflate(1, 0, 1)))) {
                return site;
            }
        }
        return null;
    }

    /** Where a character kept at a fixed post should stand: the post itself, or the nearest safe spot outside an unfinished site. */
    public static BlockPos post(ServerLevel level, BlockPos spot, Entity self) {
        AABB body = new AABB(spot.getX() + 0.2, spot.getY(), spot.getZ() + 0.2, spot.getX() + 0.8, spot.getY() + 1.95, spot.getZ() + 0.8);
        Site site = siteTouching(level, body);
        if (site == null) {
            return spot;
        }
        Vec3 from = Vec3.atBottomCenterOf(spot);
        if (site.monument()) {
            Vec3 near = aside(level, site, spot, self, body.move(-from.x, -from.y, -from.z), new AABB(spot).inflate(-0.4));
            return near == null ? spot : BlockPos.containing(near.x, near.y + 0.01, near.z);
        }
        Vec3 out = outside(level, volume(site), from, body.move(-from.x, -from.y, -from.z), self, false);
        return out == null ? spot : BlockPos.containing(out.x, out.y + 0.01, out.z);
    }

    /** Whether a character stands inside the blocks of this building rather than near its post. */
    public static boolean intruding(Site site, Entity e) {
        return site.bound() && AABB.of(volume(site)).intersects(e.getBoundingBox())
                && (!site.monument() || pending(site, e.getBoundingBox()));
    }

    /** Periodic sweep of a site that still needs work. */
    static void sweep(ServerLevel level, Site site) {
        if (working(site)) {
            clear(level, site, true);
        }
    }

    /** Moves every village character out of the site's volume. */
    static void clear(ServerLevel level, Site site) {
        clear(level, site, false);
    }

    private static void clear(ServerLevel level, Site site, boolean periodic) {
        if (!site.bound()) {
            return;
        }
        BoundingBox box = volume(site);
        long now = level.getGameTime();
        for (Entity root : groups(level, AABB.of(box))) {
            Long retry = RETRY.get(root.getUUID());
            if (periodic && retry != null && now < retry) {
                continue;
            }
            Vec3 out;
            if (site.monument()) {
                // The work of one level may span a whole monument: only those in its way step aside.
                AABB shape = shape(root);
                if (!pending(site, shape.move(root.position()).inflate(1, 0, 1))) {
                    continue;
                }
                out = aside(level, site, root, shape, root.getBoundingBox().deflate(0.25));
            } else {
                out = outside(level, box, root.position(), shape(root), root);
            }
            if (out == null) {
                RETRY.put(root.getUUID(), now + 200);
                continue;
            }
            RETRY.remove(root.getUUID());
            move(site, root, out);
        }
    }

    /** After blocks were written in bulk: frees the characters caught inside them. */
    static void rescue(ServerLevel level, Site site) {
        if (!site.bound()) {
            return;
        }
        BoundingBox box = volume(site);
        for (Entity root : groups(level, AABB.of(site.bounds))) {
            if (level.noBlockCollision(root, shape(root).move(root.position()).deflate(0.05))) {
                continue;
            }
            Vec3 out = site.monument() ? aside(level, site, root, shape(root), root.getBoundingBox().deflate(0.25))
                    : outside(level, box, root.position(), shape(root), root);
            if (out != null) {
                move(site, root, out);
            }
        }
    }

    /** Called before a player places a block: steps aside any character standing in its way on a site. */
    public static void beforePlacing(ServerLevel level, BlockPos pos, BlockState placed) {
        WorldState state = BuildingManager.state();
        if (state == null || state.sites.isEmpty()) {
            return;
        }
        for (Site site : state.sites.values()) {
            if (!site.bound() || site.completed || site.dimension != level.dimension() || !volume(site).isInside(pos)) {
                continue;
            }
            // Two blocks high for doors, and wider for beds.
            AABB way = new AABB(pos).expandTowards(0, 1, 0);
            if (placed.getBlock() instanceof net.minecraft.world.level.block.BedBlock) {
                way = way.inflate(1, 0, 1);
            }
            for (Entity root : groups(level, way)) {
                AABB shape = shape(root);
                Vec3 out = site.monument() ? null : outside(level, volume(site), root.position(), shape, root);
                if (out == null) {
                    out = aside(level, site, root, shape, way);
                }
                if (out != null) {
                    move(site, root, out);
                }
            }
            return;
        }
    }

    /** Root entities carrying a village character. A group that includes a player is left where it is. */
    private static Set<Entity> groups(ServerLevel level, AABB box) {
        Set<Entity> roots = new LinkedHashSet<>();
        for (Mob m : level.getEntitiesOfClass(Mob.class, box, SiteClearance::villageNpc)) {
            Entity root = m.getRootVehicle();
            if (root.getSelfAndPassengers().noneMatch(e -> e instanceof Player)) {
                roots.add(root);
            }
        }
        return roots;
    }

    /** Space taken by an entity and its passengers, relative to its position. */
    private static AABB shape(Entity root) {
        AABB box = root.getBoundingBox();
        for (Entity e : root.getIndirectPassengers()) {
            box = box.minmax(e.getBoundingBox());
        }
        Vec3 p = root.position();
        double half = Math.max(Math.max(-box.minX + p.x, box.maxX - p.x), Math.max(-box.minZ + p.z, box.maxZ - p.z));
        return new AABB(-half, 0, -half, half, box.maxY - p.y, half);
    }

    private static void move(Site site, Entity root, Vec3 to) {
        BlockPos from = root.blockPosition();
        root.getSelfAndPassengers().forEach(e -> {
            if (e instanceof LivingEntity living && living.isSleeping()) {
                living.stopSleeping();
            }
            if (e instanceof AbstractVillager v && v.getTradingPlayer() instanceof ServerPlayer trader) {
                trader.closeContainer();
            }
            if (e instanceof Mob m) {
                m.getNavigation().stop();
                m.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
                m.getBrain().eraseMemory(MemoryModuleType.PATH);
            }
        });
        root.teleportTo(to.x, to.y, to.z);
        root.setDeltaMovement(Vec3.ZERO);
        root.resetFallDistance();
        TerresBrisees.LOGGER.info("PNJ {} écarté du chantier {} : {} vers {}", root.getName().getString(),
                site.building.getPath(), from.toShortString(), root.blockPosition().toShortString());
    }

    /** Nearest safe standing spot outside the box. */
    private static Vec3 outside(ServerLevel level, BoundingBox box, Vec3 from, AABB shape, Entity self) {
        return outside(level, box, from, shape, self, true);
    }

    private static Vec3 outside(ServerLevel level, BoundingBox box, Vec3 from, AABB shape, Entity self, boolean shunPlayers) {
        AABB area = AABB.of(box);
        int gap = 1 + (int) Math.ceil(shape.maxX - 0.5);
        int baseY = (int) Math.floor(from.y);
        // One block of margin keeps the character from stepping straight back in.
        // Spots clear of nearby players come first, so that the character does not land in a builder's way.
        List<Vec3> builders = new ArrayList<>();
        for (ServerPlayer p : level.players()) {
            if (shunPlayers && !p.isSpectator() && area.inflate(REACH + 8).contains(p.position())) {
                builders.add(p.position());
            }
        }
        if (!builders.isEmpty()) {
            for (int ring = gap + 1; ring <= gap + 3; ring++) {
                List<BlockPos> quiet = ring(box, ring, baseY, from);
                quiet.removeIf(c -> builders.stream().anyMatch(b -> Math.hypot(c.getX() + 0.5 - b.x, c.getZ() + 0.5 - b.z) < CLEARANCE));
                Vec3 found = inColumns(level, quiet, shape, self, area);
                if (found != null) {
                    return found;
                }
            }
        }
        for (int ring = gap + 1; ring <= gap + REACH; ring++) {
            Vec3 found = inColumns(level, ring(box, ring, baseY, from), shape, self, area);
            if (found != null) {
                return found;
            }
        }
        List<BlockPos> edge = ring(box, gap, baseY, from);
        Vec3 found = inColumns(level, edge, shape, self, area);
        if (found != null) {
            return found;
        }
        // High up or deep down: try the ground around the site.
        for (BlockPos c : ring(box, gap + 1, baseY, from)) {
            if (level.isLoaded(c)) {
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.getX(), c.getZ());
                Vec3 at = stand(level, new BlockPos(c.getX(), y, c.getZ()), shape, self, area, true);
                if (at != null) {
                    return at;
                }
            }
        }
        return null;
    }

    private static List<BlockPos> ring(BoundingBox box, int d, int y, Vec3 from) {
        int x0 = box.minX() - d, x1 = box.maxX() + d, z0 = box.minZ() - d, z1 = box.maxZ() + d;
        List<BlockPos> columns = new ArrayList<>();
        for (int x = x0; x <= x1; x++) {
            columns.add(new BlockPos(x, y, z0));
            columns.add(new BlockPos(x, y, z1));
        }
        for (int z = z0 + 1; z < z1; z++) {
            columns.add(new BlockPos(x0, y, z));
            columns.add(new BlockPos(x1, y, z));
        }
        columns.sort(Comparator.comparingDouble(c -> Math.hypot(c.getX() + 0.5 - from.x, c.getZ() + 0.5 - from.z)));
        return columns;
    }

    private static Vec3 inColumns(ServerLevel level, List<BlockPos> columns, AABB shape, Entity self, AABB avoid) {
        for (BlockPos c : columns) {
            if (!level.isLoaded(c)) {
                continue;
            }
            for (int d = 0; d <= CLIMB; d++) {
                Vec3 at = stand(level, c.below(d), shape, self, avoid, true);
                if (at == null && d > 0) {
                    at = stand(level, c.above(d), shape, self, avoid, true);
                }
                if (at != null) {
                    return at;
                }
            }
        }
        return null;
    }

    /** When the site has no way out, a spot inside it clear of the work still to do. */
    private static Vec3 aside(ServerLevel level, Site site, Entity root, AABB shape, AABB way) {
        return aside(level, site, root.blockPosition(), root, shape, way);
    }

    private static Vec3 aside(ServerLevel level, Site site, BlockPos base, Entity root, AABB shape, AABB way) {
        double margin = site.monument() ? 1 : 0;
        for (int r = 1; r <= 8; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
                        continue;
                    }
                    for (int dy = -2; dy <= 2; dy++) {
                        Vec3 at = stand(level, base.offset(dx, dy, dz), shape, root, way, false);
                        if (at != null && !pending(site, shape.move(at).inflate(margin, 0, margin))) {
                            return at;
                        }
                    }
                }
            }
        }
        return null;
    }

    private static boolean pending(Site site, AABB box) {
        for (BlockPos p : BlockPos.betweenClosed(box.deflate(0.01))) {
            int i = site.index.get(p.asLong());
            if ((i >= 0 && !site.done[i]) || site.pendingRemovals.contains(p.asLong())) {
                return true;
            }
        }
        return false;
    }

    /** Standing position in this cell, or null when it is unsafe, cramped or taken. */
    private static Vec3 stand(ServerLevel level, BlockPos cell, AABB shape, Entity self, AABB avoid, boolean leaveSites) {
        if (level.isOutsideBuildHeight(cell) || !level.isLoaded(cell)) {
            return null;
        }
        BlockState here = level.getBlockState(cell);
        VoxelShape own = here.getCollisionShape(level, cell);
        double y;
        BlockState floor;
        if (!own.isEmpty()) {
            // Slabs, paths and carpets.
            double top = own.max(Direction.Axis.Y);
            if (top >= 1 || own.bounds().getXsize() < 0.9 || own.bounds().getZsize() < 0.9) {
                return null;
            }
            y = cell.getY() + top;
            floor = here;
        } else {
            BlockPos below = cell.below();
            floor = level.getBlockState(below);
            if (!floor.isFaceSturdy(level, below, Direction.UP)) {
                return null;
            }
            y = cell.getY();
        }
        if (harmful(floor)) {
            return null;
        }
        Vec3 at = new Vec3(cell.getX() + 0.5, y, cell.getZ() + 0.5);
        AABB body = shape.move(at);
        if (body.intersects(avoid) || body.maxY > level.getMaxY() || (leaveSites && siteTouching(level, body) != null)) {
            return null;
        }
        if (!level.getWorldBorder().isWithinBounds(body) || !level.noBlockCollision(self, body) || level.containsAnyLiquid(body)) {
            return null;
        }
        for (BlockPos p : BlockPos.betweenClosed(body.deflate(0.01))) {
            if (harmful(level.getBlockState(p))) {
                return null;
            }
        }
        for (Entity other : level.getEntities(self, body)) {
            if (other.blocksBuilding && (self == null || other.getRootVehicle() != self)) {
                return null;
            }
        }
        return at;
    }

    private static boolean harmful(BlockState s) {
        return NodeEvaluator.isBurningBlock(s) || s.is(Blocks.CACTUS)
                || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.WITHER_ROSE) || s.is(Blocks.POWDER_SNOW)
                || s.is(Blocks.COBWEB) || s.is(Blocks.POINTED_DRIPSTONE);
    }
}
