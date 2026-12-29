package fr.terresbrisees.shard;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.building.Site;
import fr.terresbrisees.data.ContentLoader;
import fr.terresbrisees.data.ShardDefinition;
import fr.terresbrisees.progression.ProgressState;
import fr.terresbrisees.progression.ProgressionManager;
import fr.terresbrisees.shard.ShardState.Dungeon;
import fr.terresbrisees.shard.ShardState.Status;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Places the guaranteed dungeon of each shard, runs it and resets it after each victory. */
public final class DungeonManager {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS
            | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS | Block.UPDATE_SKIP_ON_PLACE;
    private static int ticks;

    private DungeonManager() {}

    public static void register(IEventBus bus) {
        bus.addListener(DungeonManager::onTick);
        bus.addListener(DungeonManager::onUseSeal);
    }

    private static MinecraftServer server() {
        return BuildingManager.server();
    }

    public static ShardState state() {
        var w = BuildingManager.state();
        return w == null ? null : w.shards;
    }

    private static void dirty() {
        BuildingManager.state().setDirty();
    }

    public static ShardDefinition definition(Identifier id) {
        return ContentLoader.get().shards().get(id);
    }

    public static ShardDefinition byColor(ShardColor color) {
        for (ShardDefinition d : ContentLoader.get().shards().values()) {
            if (d.color() == color) {
                return d;
            }
        }
        return null;
    }

    public static String tag(Identifier shard) {
        return "terres_brisees.dungeon." + shard.getPath();
    }

    // ------------------------------------------------------------------ placement

    /** Records the position of every new dungeon. The template itself is placed when a player comes near. */
    public static void start() {
        long t0 = System.nanoTime();
        int located = 0;
        for (ShardDefinition def : ContentLoader.get().shards().values()) {
            Dungeon existing = state().dungeons.get(def.id());
            if (existing != null) {
                TerresBrisees.LOGGER.info("Donjon restauré : {}", describe(existing));
                continue;
            }
            ServerLevel level = server().getLevel(def.dimension());
            StructureTemplate template = server().getStructureManager().get(def.dungeon().template()).orElse(null);
            if (level == null || template == null) {
                TerresBrisees.LOGGER.error("Donjon {} : dimension ou schéma introuvable", def.id());
                continue;
            }
            BlockPos origin = locate(level, def, template.getSize(), true);
            if (origin == null) {
                origin = locate(level, def, template.getSize(), false);
            }
            if (origin == null) {
                TerresBrisees.LOGGER.warn("Donjon {} : aucun emplacement trouvé dans le biome {}", def.id(), def.biome());
                continue;
            }
            Dungeon d = new Dungeon(def.id(), def.dimension(), origin, Status.READY, false, 0, false, true);
            state().dungeons.put(def.id(), d);
            dirty();
            located++;
            TerresBrisees.LOGGER.info("Donjon situé : {}", describe(d));
        }
        if (located > 0) {
            TerresBrisees.LOGGER.info("{} donjon(s) situé(s) en {} ms", located, (System.nanoTime() - t0) / 1_000_000);
        }
        census();
    }

    /**
     * Counts custom biome patches around spawn and how many of them hold a dungeon.
     * A patch is a 384-block cell, the same grid the biome injector uses.
     */
    public static void census() {
        ServerLevel level = server().overworld();
        if (level == null) {
            return;
        }
        ChunkGenerator gen = level.getChunkSource().getGenerator();
        RandomState rs = level.getChunkSource().randomState();
        java.util.Set<String> patches = new java.util.LinkedHashSet<>();
        java.util.Set<Identifier> biomes = new java.util.LinkedHashSet<>();
        for (ShardDefinition def : ContentLoader.get().shards().values()) {
            if (def.dimension() == Level.OVERWORLD) {
                biomes.add(def.biome());
            }
        }
        int radius = 2048;
        for (int x = -radius; x <= radius; x += 64) {
            for (int z = -radius; z <= radius; z += 64) {
                Holder<Biome> here = biomeAt(gen, rs, x, 80, z);
                for (Identifier biome : biomes) {
                    if (here.is(biome)) {
                        patches.add(biome + "@" + Math.floorDiv(x, 384) + "," + Math.floorDiv(z, 384));
                    }
                }
            }
        }
        int occupied = 0;
        for (Dungeon d : state().dungeons.values()) {
            if (d.dimension != Level.OVERWORLD) {
                continue;
            }
            ShardDefinition def = definition(d.shard);
            if (def == null) {
                continue;
            }
            String key = def.biome() + "@" + Math.floorDiv(d.origin.getX(), 384) + "," + Math.floorDiv(d.origin.getZ(), 384);
            if (patches.contains(key)) {
                occupied++;
            }
        }
        TerresBrisees.LOGGER.info(
                "Recensement des donjons : {} parcelle(s) de biome d'éclat dans un rayon de {}, {} donjon(s) de surface, {} parcelle(s) sans donjon",
                patches.size(), radius, occupied, Math.max(0, patches.size() - occupied));
    }

    private static void ensureBuilt(ServerLevel level, ShardDefinition def, Dungeon d) {
        if (d.built) {
            return;
        }
        StructureTemplate template = server().getStructureManager().get(def.dungeon().template()).orElse(null);
        if (template == null) {
            return;
        }
        loadChunks(level, d.origin, template.getSize());
        foundation(level, def, d.origin, template.getSize());
        build(level, def, d, template);
        if (d.sealed) {
            seal(level, def, d);
        }
        d.built = true;
        dirty();
        TerresBrisees.LOGGER.info("Donjon placé : {}", describe(d));
    }

    private static Holder<Biome> biomeAt(ChunkGenerator gen, RandomState rs, int x, int y, int z) {
        return gen.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z), rs.sampler());
    }

    /** Finds a spot inside the shard's biome, preferring flat dry ground well inside it. */
    private static BlockPos locate(ServerLevel level, ShardDefinition def, Vec3i size, boolean sparse) {
        ChunkGenerator gen = level.getChunkSource().getGenerator();
        RandomState rs = level.getChunkSource().randomState();
        if (gen.getBiomeSource().possibleBiomes().stream().noneMatch(h -> h.is(def.biome()))) {
            return null;
        }
        ShardDefinition.Dungeon dd = def.dungeon();
        ShardDefinition.Placement pl = dd.placement();
        BlockPos spawn = pl.center() != null ? pl.center()
                : def.dimension() == Level.OVERWORLD ? level.getRespawnData().pos() : BlockPos.ZERO;
        int step = 128;
        int probe = pl.terrain() == ShardDefinition.Terrain.SURFACE ? gen.getSeaLevel() + 16 : (pl.minY() + pl.maxY()) / 2;
        BlockPos fallback = null;
        int tried = 0;
        for (int r = dd.minDistance(); r <= dd.maxDistance(); r += step) {
            int samples = Math.max(8, (int) (2 * Math.PI * r / step));
            for (int i = 0; i < samples; i++) {
                double a = 2 * Math.PI * i / samples;
                int x = spawn.getX() + (int) (Math.cos(a) * r);
                int z = spawn.getZ() + (int) (Math.sin(a) * r);
                if (!biomeAt(gen, rs, x, probe, z).is(def.biome())) {
                    continue;
                }
                if (sparse && !patchMayHold(level, def, x, z)) {
                    continue;
                }
                int ox = x - size.getX() / 2, oz = z - size.getZ() / 2;
                int[][] corners = {{ox, oz}, {ox + size.getX() - 1, oz}, {ox, oz + size.getZ() - 1}, {ox + size.getX() - 1, oz + size.getZ() - 1}};
                boolean inside = true;
                for (int[] c : corners) {
                    inside &= biomeAt(gen, rs, c[0], probe, c[1]).is(def.biome());
                }
                if (!inside && fallback != null) {
                    continue;
                }
                int y = pl.terrain() == ShardDefinition.Terrain.CAVE
                        ? groundAt(level, gen, rs, pl, ox + dd.entrance().getX(), oz + size.getZ() + 4)
                        : groundAt(level, gen, rs, pl, x, z);
                if (y == Integer.MIN_VALUE || !biomeAt(gen, rs, x, y, z).is(def.biome())) {
                    continue;
                }
                BlockPos origin = new BlockPos(ox, y - 1 - dd.ground(), oz);
                if (overlaps(level, origin, size)) {
                    continue;
                }
                if (fallback == null) {
                    fallback = origin;
                }
                if (inside && suitable(level, gen, rs, def, x, z, y, corners)) {
                    return origin;
                }
                if (++tried >= 12) {
                    return fallback;
                }
            }
        }
        return fallback;
    }

    /** Only one biome patch in three may receive the dungeon. The shard still keeps exactly one dungeon. */
    private static boolean patchMayHold(ServerLevel level, ShardDefinition def, int x, int z) {
        int cx = Math.floorDiv(x, 384);
        int cz = Math.floorDiv(z, 384);
        long h = level.getSeed() ^ (cx * 341873128712L) ^ (cz * 132897987541L) ^ def.id().hashCode();
        return Math.floorMod(h, 3) == 0;
    }

    /** The height of the first free block above the ground at this column. */
    private static int groundAt(ServerLevel level, ChunkGenerator gen, RandomState rs, ShardDefinition.Placement pl, int x, int z) {
        return switch (pl.terrain()) {
            case SURFACE -> gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, rs);
            case ISLAND -> {
                int y = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, rs);
                yield y >= pl.minY() && y <= pl.maxY() ? y : Integer.MIN_VALUE;
            }
            case CAVE -> {
                var col = gen.getBaseColumn(x, z, level, rs);
                int best = Integer.MIN_VALUE;
                for (int y = pl.maxY(); y >= pl.minY(); y--) {
                    if (col.getBlock(y).isAir() && col.getBlock(y + 1).isAir() && col.getBlock(y - 1).isSolid()) {
                        best = y;
                        break;
                    }
                }
                yield best != Integer.MIN_VALUE ? best : (pl.minY() + pl.maxY()) / 2;
            }
        };
    }

    private static boolean suitable(ServerLevel level, ChunkGenerator gen, RandomState rs, ShardDefinition def, int x, int z, int y, int[][] corners) {
        ShardDefinition.Placement pl = def.dungeon().placement();
        if (pl.terrain() == ShardDefinition.Terrain.CAVE) {
            for (int[] c : corners) {
                if (!biomeAt(gen, rs, c[0], y, c[1]).is(def.biome())) {
                    return false;
                }
            }
            return true;
        }
        if (pl.terrain() == ShardDefinition.Terrain.SURFACE
                && (y <= gen.getSeaLevel() || gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, rs) < y)) {
            return false;
        }
        int tolerance = pl.terrain() == ShardDefinition.Terrain.ISLAND ? 16 : 10;
        for (int[] c : corners) {
            int h = gen.getBaseHeight(c[0], c[1], Heightmap.Types.OCEAN_FLOOR_WG, level, rs);
            if (Math.abs(h - y) > tolerance || !biomeAt(gen, rs, c[0], h, c[1]).is(def.biome())) {
                return false;
            }
        }
        return true;
    }

    private static boolean overlaps(ServerLevel level, BlockPos o, Vec3i s) {
        BoundingBox box = new BoundingBox(o.getX(), o.getY(), o.getZ(), o.getX() + s.getX() - 1, o.getY() + s.getY() - 1, o.getZ() + s.getZ() - 1)
                .inflatedBy(64);
        for (Site site : BuildingManager.state().sites.values()) {
            if (site.dimension == level.dimension() && site.bounds.intersects(box)) {
                return true;
            }
        }
        for (Dungeon d : state().dungeons.values()) {
            if (d.dimension == level.dimension() && box.isInside(d.origin)) {
                return true;
            }
        }
        return false;
    }

    private static void loadChunks(ServerLevel level, BlockPos o, Vec3i s) {
        for (int cx = o.getX() >> 4; cx <= (o.getX() + s.getX()) >> 4; cx++) {
            for (int cz = o.getZ() >> 4; cz <= (o.getZ() + s.getZ()) >> 4; cz++) {
                level.getChunk(cx, cz);
            }
        }
    }

    /** Fills the space under the dungeon and clears the terrain in front of its entrance. */
    private static void foundation(ServerLevel level, ShardDefinition def, BlockPos o, Vec3i s) {
        ShardDefinition.Placement pl = def.dungeon().placement();
        BlockState fill = BuiltInRegistries.BLOCK.getValue(pl.foundation()).defaultBlockState();
        BlockState path = BuiltInRegistries.BLOCK.getValue(pl.path()).defaultBlockState();
        boolean island = pl.terrain() == ShardDefinition.Terrain.ISLAND;
        for (int x = 0; x < s.getX(); x++) {
            for (int z = 0; z < s.getZ(); z++) {
                int edge = Math.min(Math.min(x, s.getX() - 1 - x), Math.min(z, s.getZ() - 1 - z));
                int depth = island ? Math.min(12, 2 + edge) : 24;
                BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(o.getX() + x, o.getY() - 1, o.getZ() + z);
                for (int i = 0; i < depth && p.getY() > level.getMinY() && level.getBlockState(p).canBeReplaced(); i++) {
                    level.setBlock(p, fill, FLAGS);
                    p.move(0, -1, 0);
                }
            }
        }
        BlockPos e = o.offset(def.dungeon().entrance());
        boolean cave = pl.terrain() == ShardDefinition.Terrain.CAVE;
        int open = 0;
        // A narrow, uncleared approach: the old five-block trench is gone.
        for (int dz = 1; dz <= (cave ? 18 : 3); dz++) {
            if (cave && dz > 6) {
                BlockPos ahead = new BlockPos(e.getX(), e.getY(), o.getZ() + s.getZ() - 1 + dz);
                open = level.getBlockState(ahead).isAir() && level.getBlockState(ahead.above(2)).isAir() ? open + 1 : 0;
                if (open > 2) {
                    break;
                }
            }
            for (int dx = -1; dx <= 1; dx++) {
                BlockPos base = new BlockPos(e.getX() + dx, e.getY() - 1, o.getZ() + s.getZ() - 1 + dz);
                if (dz == 1 && level.getBlockState(base).canBeReplaced()) {
                    level.setBlock(base, path, FLAGS);
                }
                if (cave) {
                    for (int dy = 1; dy <= 4; dy++) {
                        if (!level.getBlockState(base.above(dy)).isAir()) {
                            level.setBlock(base.above(dy), Blocks.AIR.defaultBlockState(), FLAGS);
                        }
                    }
                }
                if (cave) {
                    if (level.getBlockState(base.above(6)).canBeReplaced()) {
                        level.setBlock(base.above(6), fill, FLAGS);
                    }
                    if (Math.abs(dx) == 2) {
                        for (int dy = 0; dy <= 6; dy++) {
                            BlockPos side = base.offset(Integer.signum(dx), dy, 0);
                            if (level.getBlockState(side).canBeReplaced()) {
                                level.setBlock(side, fill, FLAGS);
                            }
                        }
                    }
                }
            }
        }
    }

    private static void build(ServerLevel level, ShardDefinition def, Dungeon d, StructureTemplate template) {
        Vec3i s = template.getSize();
        BlockPos o = d.origin;
        // Empty containers first so that restoring the template drops nothing.
        for (BlockPos p : BlockPos.betweenClosed(o, o.offset(s.getX() - 1, s.getY() - 1, s.getZ() - 1))) {
            if (level.getBlockEntity(p) != null) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), FLAGS);
            }
        }
        StructurePlaceSettings settings = new StructurePlaceSettings().setIgnoreEntities(true).setKnownShape(true)
                .setLiquidSettings(net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings.IGNORE_WATERLOGGING);
        template.placeInWorld(level, o, o, settings, level.getRandom(), FLAGS);
        for (ShardDefinition.Chest c : def.dungeon().chests()) {
            if (level.getBlockEntity(o.offset(c.pos())) instanceof RandomizableContainer rc) {
                rc.setLootTable(ResourceKey.create(Registries.LOOT_TABLE, c.lootTable()), level.getRandom().nextLong());
            }
        }
        openGates(level, def, d);
    }

    private static void openGates(ServerLevel level, ShardDefinition def, Dungeon d) {
        for (ShardDefinition.Gate g : def.dungeon().gates()) {
            ProgressState.Quest q = BuildingManager.state().progress.quests.get(g.quest());
            if (q == null || q.status != ProgressState.Status.DONE) {
                continue;
            }
            for (BlockPos p : BlockPos.betweenClosed(d.origin.offset(g.min()), d.origin.offset(g.max()))) {
                if (!level.getBlockState(p).isAir()) {
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                }
            }
        }
    }

    public static BoundingBox bounds(ShardDefinition def, Dungeon d) {
        Vec3i s = server().getStructureManager().get(def.dungeon().template()).map(StructureTemplate::getSize).orElse(new Vec3i(1, 1, 1));
        return new BoundingBox(d.origin.getX(), d.origin.getY(), d.origin.getZ(),
                d.origin.getX() + s.getX() - 1, d.origin.getY() + s.getY() - 1, d.origin.getZ() + s.getZ() - 1);
    }

    public static GlobalPos target(ShardDefinition def) {
        Dungeon d = state() == null ? null : state().dungeons.get(def.id());
        return d == null ? null : GlobalPos.of(d.dimension, d.origin.offset(def.dungeon().entrance()));
    }

    // ------------------------------------------------------------------ lifecycle

    private static void onTick(ServerTickEvent.Post event) {
        if (state() == null) {
            return;
        }
        ++ticks;
        if (ticks % 5 == 0) {
            for (Dungeon d : state().dungeons.values()) {
                if (!d.built) {
                    buildIfNear(d);
                }
            }
        }
        if (ticks % 20 != 0) {
            return;
        }
        for (Dungeon d : state().dungeons.values()) {
            ShardDefinition def = definition(d.shard);
            ServerLevel level = server().getLevel(d.dimension);
            if (def == null || level == null) {
                continue;
            }
            BoundingBox box = bounds(def, d);
            BoundingBox near = box.inflatedBy(8);
            boolean inside = false, nearby = false;
            for (ServerPlayer p : level.players()) {
                if (p.isSpectator()) {
                    continue;
                }
                if (near.isInside(p.blockPosition())) {
                    inside = true;
                }
                if (p.blockPosition().distSqr(box.getCenter()) < 64 * 64) {
                    nearby = true;
                }
            }
            if (!d.built) {
                continue;
            }
            BlockPos bossPos = d.origin.offset(def.dungeon().bossSpawn());
            boolean loaded = level.areEntitiesLoaded(ChunkPos.pack(bossPos)) && level.isPositionEntityTicking(bossPos);
            if (loaded) {
                openGates(level, def, d);
            }
            if (d.status == Status.CLEARED) {
                d.emptySeconds = inside ? 0 : d.emptySeconds + 1;
                if (d.emptySeconds >= def.dungeon().resetDelaySeconds()) {
                    reset(def, d);
                }
                continue;
            }
            if (!loaded) {
                continue;
            }
            if (!d.populated && nearby) {
                populate(level, def, d);
            } else if (d.populated && nearby) {
                ShardBoss b = boss(level, def, d);
                if (b == null) {
                    spawnBoss(level, def, d);
                } else {
                    b.rescale(def, otherColors(def));
                }
            }
        }
    }

    private static void buildIfNear(Dungeon d) {
        ShardDefinition def = definition(d.shard);
        ServerLevel level = server().getLevel(d.dimension);
        if (def == null || level == null || level.players().isEmpty()) {
            return;
        }
        for (ServerPlayer p : level.players()) {
            double dx = p.getX() - d.origin.getX(), dz = p.getZ() - d.origin.getZ();
            if (dx * dx + dz * dz < 192 * 192) {
                if (chunksReady(level, def, d)) {
                    ensureBuilt(level, def, d);
                }
                return;
            }
        }
    }

    /** Waits until the player's surroundings have loaded the dungeon's chunks, so that placing it does not stall the server. */
    private static boolean chunksReady(ServerLevel level, ShardDefinition def, Dungeon d) {
        BoundingBox b = bounds(def, d);
        int extra = def.dungeon().placement().terrain() == ShardDefinition.Terrain.CAVE ? 40 : 8;
        for (int cx = b.minX() >> 4; cx <= b.maxX() >> 4; cx++) {
            for (int cz = b.minZ() >> 4; cz <= (b.maxZ() + extra) >> 4; cz++) {
                if (level.getChunkSource().getChunkNow(cx, cz) == null) {
                    return false;
                }
            }
        }
        return true;
    }

    private static ShardBoss boss(ServerLevel level, ShardDefinition def, Dungeon d) {
        AABB area = AABB.of(bounds(def, d)).inflate(32);
        List<ShardBoss> found = level.getEntitiesOfClass(ShardBoss.class, area, b -> b.isAlive() && def.id().equals(b.shard()));
        return found.isEmpty() ? null : found.getFirst();
    }

    private static void populate(ServerLevel level, ShardDefinition def, Dungeon d) {
        clearMobs(level, def, d);
        for (ShardDefinition.Spawn g : def.dungeon().guards()) {
            int n = g.count() + (fr.terresbrisees.expansion.ExpansionManager.epilogue() ? Math.max(1, g.count() / 2) : 0);
            for (int i = 0; i < n; i++) {
                Mob m = spawnMob(level, def, g.entity(), d.origin.offset(g.pos()));
                if (m != null && fr.terresbrisees.expansion.ExpansionManager.epilogue()) {
                    m.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.STRENGTH, 20 * 3600, 0, true, false));
                    m.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.RESISTANCE, 20 * 3600, 0, true, false));
                }
            }
        }
        spawnBoss(level, def, d);
        d.populated = true;
        dirty();
    }

    public static Mob spawnMob(ServerLevel level, ShardDefinition def, Identifier type, BlockPos pos) {
        Entity e = BuiltInRegistries.ENTITY_TYPE.getValue(type).create(level, EntitySpawnReason.STRUCTURE);
        if (!(e instanceof Mob mob)) {
            return null;
        }
        mob.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
        net.neoforged.neoforge.event.EventHooks.finalizeMobSpawn(mob, level, level.getCurrentDifficultyAt(pos), EntitySpawnReason.STRUCTURE, null);
        mob.setPersistenceRequired();
        mob.addTag(tag(def.id()));
        level.addFreshEntity(mob);
        return mob;
    }

    private static void spawnBoss(ServerLevel level, ShardDefinition def, Dungeon d) {
        ShardBoss boss = TerresBrisees.SHARD_BOSS.get().create(level, EntitySpawnReason.STRUCTURE);
        if (boss == null) {
            return;
        }
        BlockPos pos = d.origin.offset(def.dungeon().bossSpawn());
        boss.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        int others = otherColors(def);
        boss.setup(def, others);
        boss.addTag(tag(def.id()));
        level.addFreshEntity(boss);
        TerresBrisees.LOGGER.info("Boss apparu : {} ({} PV, {} dégâts, {} autre(s) couleur(s) obtenue(s))", def.id(), (int) boss.getMaxHealth(),
                String.format(java.util.Locale.ROOT, "%.1f", boss.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE)), others);
    }

    /** Colors obtained besides this one, so that replaying a dungeon never raises its own difficulty. */
    private static int otherColors(ShardDefinition def) {
        var o = state().obtained;
        return o.size() - (o.contains(def.id()) ? 1 : 0);
    }

    private static void clearMobs(ServerLevel level, ShardDefinition def, Dungeon d) {
        String tag = tag(def.id());
        for (Mob m : level.getEntitiesOfClass(Mob.class, AABB.of(bounds(def, d)).inflate(48), m -> m.entityTags().contains(tag))) {
            m.discard();
        }
    }

    public static void reset(ShardDefinition def, Dungeon d) {
        ServerLevel level = server().getLevel(d.dimension);
        StructureTemplate template = server().getStructureManager().get(def.dungeon().template()).orElse(null);
        if (level == null || template == null) {
            return;
        }
        if (!d.built) {
            ensureBuilt(level, def, d);
            return;
        }
        loadChunks(level, d.origin, template.getSize());
        clearMobs(level, def, d);
        build(level, def, d, template);
        d.sealed = true;
        seal(level, def, d);
        d.status = Status.READY;
        d.populated = false;
        d.emptySeconds = 0;
        dirty();
        TerresBrisees.LOGGER.info("Donjon réinitialisé : {}", describe(d));
    }

    // ------------------------------------------------------------------ victory

    public static void onBossDefeated(ServerLevel level, ShardBoss boss, ShardDefinition def) {
        ShardState s = state();
        if (s == null) {
            return;
        }
        int colors = boss.colors();
        int rolls = 0;
        ItemEntity drop = boss.spawnAtLocation(level, new ItemStack(TerresBrisees.shard(def.color()), def.boss().shards()));
        if (drop != null) {
            drop.setUnlimitedLifetime();
            drop.setGlowingTag(true);
        }
        if (def.boss().lootTable() != null) {
            LootTable table = server().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, def.boss().lootTable()));
            LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, boss.position())
                    .create(LootContextParamSets.CHEST);
            double extra = colors * def.boss().scaling().lootRolls();
            rolls = 1 + (int) Math.floor(extra) + (level.getRandom().nextDouble() < extra - Math.floor(extra) ? 1 : 0);
            for (int i = 0; i < rolls; i++) {
                boolean extraRoll = i > 0;
                table.getRandomItems(params, stack -> {
                    if (extraRoll && TerresBrisees.JOURNAL_PAGES.values().stream().anyMatch(p -> stack.is(p.get()))) {
                        return;
                    }
                    ItemEntity e = boss.spawnAtLocation(level, stack);
                    if (e != null && TerresBrisees.JOURNAL_PAGES.values().stream().anyMatch(p -> stack.is(p.get()))) {
                        e.setUnlimitedLifetime();
                    }
                });
            }
        }
        fr.terresbrisees.completion.AchievementProgress.bossDefeated(level, boss);
        fr.terresbrisees.expansion.ExpansionManager.bossDefeated(level, boss, def);
        int wins = s.victories.merge(def.id(), 1, Integer::sum);
        Dungeon d = s.dungeons.get(def.id());
        if (d != null) {
            d.status = Status.CLEARED;
            d.runs++;
            d.emptySeconds = 0;
        }
        TerresBrisees.LOGGER.info("Boss vaincu : {} (victoire n°{}), éclat lâché x{}, {} tirage(s) de butin", def.id(), wins, def.boss().shards(), rolls);
        server().getPlayerList().broadcastSystemMessage(Component.translatable("message.terres_brisees.boss_defeated",
                Component.translatable(def.boss().name())).withStyle(ChatFormatting.GOLD), false);
        if (s.obtained.add(def.id())) {
            TerresBrisees.LOGGER.info("Succès d'éclat obtenu : {}", def.advancement());
            for (ServerPlayer p : server().getPlayerList().getPlayers()) {
                grant(p, def);
            }
        }
        dirty();
        ProgressionManager.onBossDefeated(def.id(), boss.getKillCredit() instanceof ServerPlayer p ? p : null);
        ProgressionManager.syncAll();
    }

    public static void onLogin(ServerPlayer player) {
        for (Identifier id : state().obtained) {
            ShardDefinition def = definition(id);
            if (def != null) {
                grant(player, def);
            }
        }
    }

    private static void grant(ServerPlayer player, ShardDefinition def) {
        AdvancementHolder adv = server().getAdvancements().get(def.advancement());
        if (adv == null) {
            return;
        }
        var progress = player.getAdvancements().getOrStartProgress(adv);
        List<String> remaining = new ArrayList<>();
        progress.getRemainingCriteria().forEach(remaining::add);
        for (String c : remaining) {
            player.getAdvancements().award(adv, c);
        }
    }

    private static void seal(ServerLevel level, ShardDefinition def, Dungeon d) {
        BlockPos e = d.origin.offset(def.dungeon().entrance());
        BlockState bars = Blocks.IRON_BARS.defaultBlockState();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = 0; dy <= 2; dy++) {
                level.setBlock(e.offset(dx, dy, 0), bars, FLAGS);
            }
        }
        level.setBlock(e.offset(0, 3, 0), Blocks.CHISELED_STONE_BRICKS.defaultBlockState(), FLAGS);
        TerresBrisees.LOGGER.info("Entrée scellée : {}", describe(d));
    }

    private static void onUseSeal(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel level) || state() == null) {
            return;
        }
        if (!event.getItemStack().is(fr.terresbrisees.wildlife.Wildlife.MARK.get())) {
            return;
        }
        BlockPos clicked = event.getPos();
        for (Dungeon d : state().dungeons.values()) {
            if (!d.sealed || d.dimension != level.dimension()) {
                continue;
            }
            ShardDefinition def = definition(d.shard);
            if (def == null) {
                continue;
            }
            BlockPos e = d.origin.offset(def.dungeon().entrance());
            if (clicked.distSqr(e) > 16) {
                continue;
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = 0; dy <= 3; dy++) {
                    BlockPos p = e.offset(dx, dy, 0);
                    if (level.getBlockState(p).is(Blocks.IRON_BARS) || level.getBlockState(p).is(Blocks.CHISELED_STONE_BRICKS)) {
                        level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    }
                }
            }
            d.sealed = false;
            dirty();
            event.getItemStack().shrink(1);
            event.setCanceled(true);
            event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
            if (event.getEntity() instanceof ServerPlayer player) {
                player.sendSystemMessage(Component.translatable("message.terres_brisees.donjon_ouvert",
                        Component.translatable(def.dungeon().name())));
            }
            TerresBrisees.LOGGER.info("Entrée ouverte : {}", describe(d));
            return;
        }
    }

    public static String describe(Dungeon d) {
        ShardDefinition def = definition(d.shard);
        BlockPos entrance = def == null ? d.origin : d.origin.offset(def.dungeon().entrance());
        return d.shard + " [" + (d.status == Status.READY ? "prêt" : "terminé, en attente de réinitialisation") + "] en "
                + entrance.toShortString() + " (" + d.dimension.identifier() + "), " + d.runs + " victoire(s)";
    }

    public static ShardDefinition intersecting(ResourceKey<Level> dimension, BoundingBox box) {
        for (Dungeon d : state().dungeons.values()) {
            ShardDefinition def = definition(d.shard);
            if (def != null && d.dimension == dimension && bounds(def, d).intersects(box)) {
                return def;
            }
        }
        return null;
    }
}
