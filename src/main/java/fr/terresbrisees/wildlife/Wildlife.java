package fr.terresbrisees.wildlife;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.completion.CompletionManager;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Hostile and peaceful creatures of each dimension, spawned near players. */
public final class Wildlife {
    public record Species(String id, String dimension, boolean hostile, String drop, double health, double damage, double speed,
            float width, float height) {}

    public static final List<Species> SPECIES = List.of(
            new Species("cerf_des_brumes", "minecraft:overworld", false, "bois_de_cerf", 14, 0, 0.30, 0.9f, 1.4f),
            new Species("rodeur_des_racines", "minecraft:overworld", true, "griffe_de_rodeur", 22, 5, 0.28, 0.8f, 1.8f),
            new Species("esprit_de_cendre", "minecraft:the_nether", false, "flocon_de_cendre", 12, 0, 0.26, 0.7f, 1.2f),
            new Species("salamandre_de_braise", "minecraft:the_nether", true, "ecaille_de_braise", 24, 6, 0.27, 1.1f, 0.8f),
            new Species("luciole_du_vide", "minecraft:the_end", false, "aile_de_luciole", 10, 0, 0.32, 0.5f, 0.5f),
            new Species("voile_du_vide", "minecraft:the_end", true, "lambeau_de_voile", 26, 6, 0.29, 0.9f, 2.0f),
            new Species("bergeronnette_celeste", "terres_brisees:paradis", false, "plume_celeste", 10, 0, 0.34, 0.5f, 0.6f),
            new Species("sentinelle_egaree", "terres_brisees:paradis", true, "eclat_de_marbre", 28, 6, 0.26, 0.8f, 2.1f),
            new Species("chauve_souris_des_cendres", "terres_brisees:enfers", false, "membrane_cendreuse", 10, 0, 0.33, 0.6f, 0.5f),
            new Species("larve_abyssale", "terres_brisees:enfers", true, "croc_abyssal", 20, 5, 0.24, 0.9f, 0.7f),
            new Species("etincelle_du_coeur", "terres_brisees:arene_finale", false, "etincelle_douce", 8, 0, 0.30, 0.4f, 0.4f),
            new Species("echo_de_fracture", "terres_brisees:arene_finale", true, "fragment_d_echo", 30, 7, 0.30, 0.9f, 2.2f));

    public static final Map<String, DeferredHolder<EntityType<?>, EntityType<WildMob>>> TYPES = new LinkedHashMap<>();
    public static final List<DeferredItem<Item>> DROPS = new ArrayList<>();
    public static DeferredItem<Item> MARK;

    private static final String ARENA = "terres_brisees:arene_finale";
    private static int ticks;

    private Wildlife() {}

    public static Species byId(String id) {
        for (Species s : SPECIES) {
            if (s.id().equals(id)) {
                return s;
            }
        }
        return SPECIES.getFirst();
    }

    public static void register(DeferredRegister.Items items, DeferredRegister.Entities entities) {
        MARK = items.registerSimpleItem("marque_gardien", p -> p.stacksTo(16).rarity(Rarity.UNCOMMON));
        for (Species s : SPECIES) {
            DROPS.add(items.registerSimpleItem(s.drop(), p -> p.rarity(Rarity.UNCOMMON)));
            TYPES.put(s.id(), entities.registerEntityType(s.id(), WildMob::new,
                    s.hostile() ? MobCategory.MONSTER : MobCategory.CREATURE,
                    b -> b.sized(s.width(), s.height()).clientTrackingRange(8).fireImmune()));
        }
    }

    public static void attributes(EntityAttributeCreationEvent event) {
        for (var type : TYPES.values()) {
            event.put(type.get(), WildMob.attributes().build());
        }
    }

    public static void placements(RegisterSpawnPlacementsEvent event) {
        for (Species s : SPECIES) {
            event.register(TYPES.get(s.id()).get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    (entityType, level, reason, pos, random) -> {
                        if (!level.getBlockState(pos.below()).blocksMotion()
                                || !level.getBlockState(pos).isAir() || !level.getBlockState(pos.above()).isAir()) {
                            return false;
                        }
                        if (reason != EntitySpawnReason.NATURAL) {
                            return true;
                        }
                        if (s.dimension().equals(ARENA)) {
                            BoundingBox floor = CompletionManager.arenaFloor();
                            if (floor == null || !floor.isInside(pos)) {
                                return false;
                            }
                        }
                        // Several biomes list only this hostile creature: keep it to the same local limit as trySpawn.
                        return !s.hostile() || level.getEntitiesOfClass(WildMob.class, new AABB(pos).inflate(48),
                                m -> m.isAlive() && m.getType() == entityType).size() < cap(s);
                    },
                    RegisterSpawnPlacementsEvent.Operation.REPLACE);
        }
    }

    private static int cap(Species s) {
        return s.hostile() ? 3 : 4;
    }

    public static void listen(IEventBus bus) {
        bus.addListener(Wildlife::onTick);
    }

    private static void onTick(ServerTickEvent.Post event) {
        if (++ticks % 40 != 0) {
            return;
        }
        var server = fr.terresbrisees.building.BuildingManager.server();
        if (server == null) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.isSpectator()) {
                continue;
            }
            ServerLevel level = player.level();
            String dim = level.dimension().identifier().toString();
            for (Species s : SPECIES) {
                if (!s.dimension().equals(dim)) {
                    continue;
                }
                AABB area = player.getBoundingBox().inflate(48);
                int near = level.getEntitiesOfClass(WildMob.class, area, m -> m.isAlive() && s.id().equals(m.kind())).size();
                if (near >= cap(s)) {
                    continue;
                }
                if (level.getRandom().nextInt(s.hostile() ? 3 : 2) != 0) {
                    continue;
                }
                trySpawn(level, player.blockPosition(), s);
            }
        }
    }

    private static void trySpawn(ServerLevel level, BlockPos around, Species s) {
        var random = level.getRandom();
        EntityType<WildMob> type = TYPES.get(s.id()).get();
        boolean arena = s.dimension().equals(ARENA);
        BoundingBox floor = arena ? CompletionManager.arenaFloor() : null;
        if (arena && floor == null) {
            return;
        }
        for (int i = 0; i < (arena ? 16 : 8); i++) {
            BlockPos pos;
            if (arena) {
                // Look near the player first, then anywhere on the platform.
                int x = i < 8 ? around.getX() + random.nextInt(25) - 12 : floor.minX() + random.nextInt(floor.getXSpan());
                int z = i < 8 ? around.getZ() + random.nextInt(25) - 12 : floor.minZ() + random.nextInt(floor.getZSpan());
                pos = arenaSpot(level, floor, type, x, z);
                if (pos == null) {
                    continue;
                }
            } else {
                int x = around.getX() + random.nextInt(33) - 16;
                int z = around.getZ() + random.nextInt(33) - 16;
                boolean surface = level.dimension() == Level.OVERWORLD || level.dimension().identifier().getPath().equals("paradis");
                int y = surface ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) : around.getY() + random.nextInt(9) - 4;
                pos = new BlockPos(x, y, z);
                if (!level.getBlockState(pos).isAir() || !level.getBlockState(pos.above()).isAir()) {
                    continue;
                }
                if (!surface && level.getBlockState(pos.below()).isAir()) {
                    continue;
                }
            }
            WildMob mob = type.create(level, EntitySpawnReason.NATURAL);
            if (mob == null) {
                return;
            }
            mob.apply(s);
            mob.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, random.nextFloat() * 360, 0);
            level.addFreshEntity(mob);
            TerresBrisees.LOGGER.debug("Créature apparue : {} en {}", s.id(), pos.toShortString());
            return;
        }
    }

    /** Lowest standing spot of one column of the arena, on solid ground and with room for the whole creature. */
    private static BlockPos arenaSpot(ServerLevel level, BoundingBox floor, EntityType<WildMob> type, int x, int z) {
        for (int y = floor.minY(); y <= floor.maxY(); y++) {
            BlockPos pos = new BlockPos(x, y, z);
            if (!floor.isInside(pos)) {
                return null;
            }
            BlockPos below = pos.below();
            BlockState ground = level.getBlockState(below);
            if (ground.isFaceSturdy(level, below, Direction.UP) && level.getFluidState(pos).isEmpty()
                    && level.noCollision(type.getSpawnAABB(x + 0.5, y, z + 0.5))) {
                return pos;
            }
        }
        return null;
    }

    public static Identifier id(String path) {
        return TerresBrisees.id(path);
    }

    public static ResourceKey<Level> dimension(String id) {
        return ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, Identifier.parse(id));
    }
}
