package fr.terresbrisees.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import fr.terresbrisees.shard.ShardColor;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.GsonHelper;

final class ShardParser {
    private static final FileToIdConverter STRUCTURES = new FileToIdConverter("structure", ".nbt");
    private static final FileToIdConverter BIOMES = FileToIdConverter.json("worldgen/biome");
    private static final FileToIdConverter LOOT = FileToIdConverter.json("loot_table");
    private static final FileToIdConverter ADVANCEMENTS = FileToIdConverter.json("advancement");

    private ShardParser() {}

    static ShardDefinition parse(Identifier id, JsonObject o, ResourceManager rm, Map<Identifier, QuestDefinition> quests) {
        ShardColor color = ShardColor.byId(GsonHelper.getAsString(o, "color", id.getPath()));
        var dimension = ResourceKey.create(Registries.DIMENSION, Identifier.parse(GsonHelper.getAsString(o, "dimension", "minecraft:overworld")));
        Identifier biome = ref(rm, BIOMES, o, "biome", "biome");
        Identifier advancement = ref(rm, ADVANCEMENTS, o, "advancement", "succès");
        JsonObject c = GsonHelper.getAsJsonObject(o, "compass", new JsonObject());
        BuildingDefinition.Requirement req = null;
        if (c.has("requires")) {
            JsonObject r = GsonHelper.getAsJsonObject(c, "requires");
            req = new BuildingDefinition.Requirement(Identifier.parse(GsonHelper.getAsString(r, "building")), GsonHelper.getAsInt(r, "level", 1));
        }
        ShardDefinition.Compass compass = new ShardDefinition.Compass(GsonHelper.getAsBoolean(c, "dimension_only", false), req);

        JsonObject d = GsonHelper.getAsJsonObject(o, "dungeon");
        List<ShardDefinition.Spawn> guards = new ArrayList<>();
        for (JsonElement e : arr(d, "guards")) {
            JsonObject g = e.getAsJsonObject();
            guards.add(new ShardDefinition.Spawn(entity(GsonHelper.getAsString(g, "entity")), pos(g, "pos"),
                    Math.max(1, GsonHelper.getAsInt(g, "count", 1))));
        }
        List<ShardDefinition.Chest> chests = new ArrayList<>();
        for (JsonElement e : arr(d, "chests")) {
            JsonObject ch = e.getAsJsonObject();
            chests.add(new ShardDefinition.Chest(pos(ch, "pos"), ref(rm, LOOT, ch, "loot_table", "table de butin")));
        }
        List<ShardDefinition.Gate> gates = new ArrayList<>();
        for (JsonElement e : arr(d, "gates")) {
            JsonObject g = e.getAsJsonObject();
            Identifier q = Identifier.parse(GsonHelper.getAsString(g, "quest"));
            if (!quests.containsKey(q)) {
                throw new IllegalArgumentException("quête inconnue " + q);
            }
            gates.add(new ShardDefinition.Gate(pos(g, "min"), pos(g, "max"), q));
        }
        ShardDefinition.Dungeon dungeon = new ShardDefinition.Dungeon(ref(rm, STRUCTURES, d, "template", "schéma"),
                GsonHelper.getAsString(d, "name"), GsonHelper.getAsInt(d, "ground", 0),
                GsonHelper.getAsInt(d, "min_distance", 300), GsonHelper.getAsInt(d, "max_distance", 6000),
                pos(d, "boss_spawn"), pos(d, "entrance"), List.copyOf(guards), List.copyOf(chests), List.copyOf(gates),
                Math.max(0, GsonHelper.getAsInt(d, "reset_delay_seconds", 5)), placement(d));

        JsonObject b = GsonHelper.getAsJsonObject(o, "boss");
        return new ShardDefinition(id, color, dimension, biome, advancement, compass, dungeon, boss(b, rm));
    }

    /** Parses a boss. {@code rm} is null on the client, which cannot check the loot table. */
    static ShardDefinition.Boss boss(JsonObject b, ResourceManager rm) {
        JsonObject s = GsonHelper.getAsJsonObject(b, "scaling", new JsonObject());
        JsonObject slam = GsonHelper.getAsJsonObject(b, "slam", new JsonObject());
        Identifier model = Identifier.parse(GsonHelper.getAsString(b, "model"));
        Identifier effect = null;
        if (b.has("on_hit_effect")) {
            effect = Identifier.parse(GsonHelper.getAsString(b, "on_hit_effect"));
            if (!BuiltInRegistries.MOB_EFFECT.containsKey(effect)) {
                throw new IllegalArgumentException("effet inconnu " + effect);
            }
        }
        ShardDefinition.Boss boss = new ShardDefinition.Boss(GsonHelper.getAsString(b, "name"), model,
                b.has("texture") ? Identifier.parse(GsonHelper.getAsString(b, "texture")) : model,
                GsonHelper.getAsDouble(b, "scale", 1), GsonHelper.getAsDouble(b, "health", 100),
                GsonHelper.getAsDouble(b, "damage", 6), GsonHelper.getAsDouble(b, "speed", 0.28),
                GsonHelper.getAsDouble(b, "armor", 4),
                new ShardDefinition.Scaling(GsonHelper.getAsDouble(s, "health", 0.1), GsonHelper.getAsDouble(s, "damage", 0.05),
                        GsonHelper.getAsDouble(s, "loot_rolls", 0.25)),
                GsonHelper.getAsDouble(b, "enrage_at", 0.5), GsonHelper.getAsInt(slam, "interval", 120),
                GsonHelper.getAsDouble(slam, "radius", 4), GsonHelper.getAsDouble(slam, "damage", 6),
                b.has("minion") ? entity(GsonHelper.getAsString(b, "minion")) : null, GsonHelper.getAsInt(b, "minions", 0),
                effect, Math.max(1, GsonHelper.getAsInt(b, "shards", 1)),
                !b.has("loot_table") ? null : rm == null ? Identifier.parse(GsonHelper.getAsString(b, "loot_table"))
                        : ref(rm, LOOT, b, "loot_table", "table de butin"), ability(b));
        return boss;
    }

    private static ShardDefinition.Ability ability(JsonObject b) {
        if (!b.has("ability")) {
            return null;
        }
        JsonObject a = GsonHelper.getAsJsonObject(b, "ability");
        return new ShardDefinition.Ability(ShardDefinition.AbilityKind.valueOf(GsonHelper.getAsString(a, "type").toUpperCase(java.util.Locale.ROOT)),
                Math.max(20, GsonHelper.getAsInt(a, "interval", 160)), GsonHelper.getAsDouble(a, "power", 6), GsonHelper.getAsDouble(a, "radius", 6));
    }

    static PortalDefinition portal(Identifier id, JsonObject o) {
        return new PortalDefinition(id, BuiltInRegistries.BLOCK.getValue(block(GsonHelper.getAsString(o, "block"))),
                ResourceKey.create(Registries.DIMENSION, Identifier.parse(GsonHelper.getAsString(o, "dimension"))),
                ShardDefinition.Terrain.valueOf(GsonHelper.getAsString(o, "terrain", "surface").toUpperCase(java.util.Locale.ROOT)),
                GsonHelper.getAsInt(o, "min_y", 32), GsonHelper.getAsInt(o, "max_y", 200),
                BuiltInRegistries.BLOCK.getValue(block(GsonHelper.getAsString(o, "platform", "minecraft:stone_bricks"))),
                GsonHelper.getAsInt(o, "max_source_y", Integer.MAX_VALUE));
    }

    private static ShardDefinition.Placement placement(JsonObject d) {
        if (!d.has("placement")) {
            return ShardDefinition.Placement.DEFAULT;
        }
        JsonObject p = GsonHelper.getAsJsonObject(d, "placement");
        var terrain = ShardDefinition.Terrain.valueOf(GsonHelper.getAsString(p, "terrain", "surface").toUpperCase(java.util.Locale.ROOT));
        BlockPos center = null;
        if (p.has("center")) {
            JsonArray c = GsonHelper.getAsJsonArray(p, "center");
            center = new BlockPos(c.get(0).getAsInt(), 0, c.get(1).getAsInt());
        }
        return new ShardDefinition.Placement(terrain, GsonHelper.getAsInt(p, "min_y", 32), GsonHelper.getAsInt(p, "max_y", 100), center,
                block(GsonHelper.getAsString(p, "foundation", "minecraft:dirt")), block(GsonHelper.getAsString(p, "path", "minecraft:grass_block")));
    }

    static Identifier block(String s) {
        Identifier id = Identifier.parse(s);
        if (!BuiltInRegistries.BLOCK.containsKey(id)) {
            throw new IllegalArgumentException("bloc inconnu " + id);
        }
        return id;
    }

    private static Identifier ref(ResourceManager rm, FileToIdConverter conv, JsonObject o, String key, String what) {
        Identifier id = Identifier.parse(GsonHelper.getAsString(o, key));
        if (rm.getResource(conv.idToFile(id)).isEmpty()) {
            throw new IllegalArgumentException(what + " introuvable " + id);
        }
        return id;
    }

    private static Identifier entity(String s) {
        Identifier id = Identifier.parse(s);
        if (!BuiltInRegistries.ENTITY_TYPE.containsKey(id)) {
            throw new IllegalArgumentException("créature inconnue " + id);
        }
        return id;
    }

    private static BlockPos pos(JsonObject o, String key) {
        JsonArray a = GsonHelper.getAsJsonArray(o, key);
        return new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
    }

    private static JsonArray arr(JsonObject o, String key) {
        return GsonHelper.getAsJsonArray(o, key, new JsonArray());
    }
}
