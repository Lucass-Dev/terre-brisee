package fr.terresbrisees.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.data.Activities.Source;
import fr.terresbrisees.data.Completion.*;
import fr.terresbrisees.shard.ShardColor;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.StrictJsonParser;
import net.minecraft.util.profiling.ProfilerFiller;

/** Loads the finale, the museum collections, the secret rooms and the server achievements. */
public final class CompletionLoader extends SimplePreparableReloadListener<Completion> {
    private static final List<String> KINDS = List.of("finale", "collection", "secret_room", "achievement");
    private static volatile Completion current = Completion.EMPTY;

    public static Completion get() {
        return current;
    }

    @Override
    protected Completion prepare(ResourceManager manager, ProfilerFiller profiler) {
        List<Source> sources = new ArrayList<>();
        for (String kind : KINDS) {
            ContentLoader.load(FileToIdConverter.json(kind), manager, kind, (id, o) -> {
                sources.add(new Source(kind, id, o.toString()));
                return o;
            });
        }
        return parse(sources, manager);
    }

    @Override
    protected void apply(Completion prepared, ResourceManager manager, ProfilerFiller profiler) {
        current = prepared;
        var c = ContentLoader.get();
        Finale f = prepared.finale();
        if (f != null) {
            checkBuilding(f.id(), f.requires());
            if (!c.quests().containsKey(f.quest())) {
                TerresBrisees.LOGGER.error("Finale {} : quête inconnue {}", f.id(), f.quest());
            }
            if (manager.getResource(new FileToIdConverter("structure", ".nbt").idToFile(f.arena())).isEmpty()) {
                TerresBrisees.LOGGER.error("Finale {} : arène introuvable {}", f.id(), f.arena());
            }
            for (Ending e : List.of(f.ending(), f.secret())) {
                if (e.page() != null && c.pages().stream().noneMatch(p -> p.id().equals(e.page()))) {
                    TerresBrisees.LOGGER.error("Finale {} : page inconnue {}", f.id(), e.page());
                }
            }
        }
        prepared.collections().values().forEach(col -> checkBuilding(col.id(), col.requires()));
        for (SecretRoom r : prepared.rooms().values()) {
            if (!c.shards().containsKey(r.shard())) {
                TerresBrisees.LOGGER.error("Salle secrète {} : éclat inconnu {}", r.id(), r.shard());
            }
        }
        for (Achievement a : prepared.achievements().values()) {
            switch (a.kind()) {
                case BUILDING -> checkBuilding(a.id(), new BuildingDefinition.Requirement(Identifier.parse(a.target()), a.count()));
                case COLLECTION -> {
                    if (!prepared.collections().containsKey(Identifier.parse(a.target()))) {
                        TerresBrisees.LOGGER.error("Succès {} : collection inconnue {}", a.id(), a.target());
                    }
                }
                default -> {}
            }
        }
        int entries = prepared.collections().values().stream().mapToInt(col -> col.entries().size()).sum();
        TerresBrisees.LOGGER.info("Complétion chargée : {} finale, {} collection(s) ({} pièce(s)), {} salle(s) secrète(s), {} succès serveur",
                f == null ? 0 : 1, prepared.collections().size(), entries, prepared.rooms().size(), prepared.achievements().size());
        fr.terresbrisees.completion.CompletionManager.onReloaded();
    }

    private static void checkBuilding(Identifier id, BuildingDefinition.Requirement r) {
        BuildingDefinition d = ContentLoader.get().buildings().get(r.building());
        if (d == null || d.level(r.level()) == null) {
            TerresBrisees.LOGGER.error("{} : bâtiment inconnu {} niveau {}", id, r.building(), r.level());
        }
    }

    public static Completion parse(List<Source> sources, ResourceManager rm) {
        Finale finale = null;
        List<Collection> cols = new ArrayList<>();
        List<SecretRoom> rooms = new ArrayList<>();
        List<Achievement> achs = new ArrayList<>();
        List<Source> valid = new ArrayList<>();
        for (Source s : sources) {
            try {
                JsonObject o = StrictJsonParser.parse(s.json()).getAsJsonObject();
                switch (s.kind()) {
                    case "finale" -> finale = finale(s.id(), o, rm);
                    case "collection" -> cols.add(collection(s.id(), o));
                    case "secret_room" -> rooms.add(room(s.id(), o));
                    case "achievement" -> achs.add(achievement(s.id(), o, rm));
                    default -> throw new IllegalArgumentException("type inconnu " + s.kind());
                }
                valid.add(s);
            } catch (RuntimeException ex) {
                TerresBrisees.LOGGER.error("Complétion invalide {} {} : {}", s.kind(), s.id(), ex.getMessage());
            }
        }
        return new Completion(finale, index(cols, Collection::id, Collection::order), index(rooms, SecretRoom::id, SecretRoom::order),
                index(achs, Achievement::id, Achievement::order), List.copyOf(valid));
    }

    private static <T> Map<Identifier, T> index(List<T> list, Function<T, Identifier> id, ToIntFunction<T> order) {
        Map<Identifier, T> out = new LinkedHashMap<>();
        list.stream().sorted(Comparator.comparingInt(order).thenComparing(id)).forEach(t -> out.put(id.apply(t), t));
        return Collections.unmodifiableMap(out);
    }

    private static BlockPos pos(JsonObject o, String key) {
        JsonArray a = GsonHelper.getAsJsonArray(o, key);
        return new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
    }

    private static Identifier opt(JsonObject o, String key) {
        return o.has(key) ? Identifier.parse(GsonHelper.getAsString(o, key)) : null;
    }

    private static Identifier advancement(JsonObject o, ResourceManager rm) {
        Identifier id = opt(o, "advancement");
        if (id != null && rm != null && rm.getResource(FileToIdConverter.json("advancement").idToFile(id)).isEmpty()) {
            throw new IllegalArgumentException("succès introuvable " + id);
        }
        return id;
    }

    private static Finale finale(Identifier id, JsonObject o, ResourceManager rm) {
        var dimension = ResourceKey.create(Registries.DIMENSION, Identifier.parse(GsonHelper.getAsString(o, "dimension")));
        JsonObject a = GsonHelper.getAsJsonObject(o, "arena");
        Identifier template = Identifier.parse(GsonHelper.getAsString(a, "template"));
        ShardDefinition.Boss b = ShardParser.boss(GsonHelper.getAsJsonObject(o, "boss"), rm);
        ShardDefinition def = new ShardDefinition(id, ShardColor.byId(GsonHelper.getAsString(o, "color", "violet")), dimension, id, id,
                new ShardDefinition.Compass(false, null),
                new ShardDefinition.Dungeon(template, "", 0, 0, 0, BlockPos.ZERO, BlockPos.ZERO, List.of(), List.of(), List.of(), 0,
                        ShardDefinition.Placement.DEFAULT), b);
        return new Finale(id, ContentLoader.requirement(GsonHelper.getAsJsonObject(o, "requires")),
                Identifier.parse(GsonHelper.getAsString(o, "quest")), dimension, template, pos(a, "origin"), pos(a, "entrance"),
                pos(a, "boss_spawn"), def, ending(GsonHelper.getAsJsonObject(o, "ending"), rm),
                ending(GsonHelper.getAsJsonObject(o, "secret_ending"), rm));
    }

    private static Ending ending(JsonObject o, ResourceManager rm) {
        return new Ending(GsonHelper.getAsString(o, "title"), GsonHelper.getAsString(o, "text"), opt(o, "page"), advancement(o, rm),
                ContentLoader.parseItems(ContentLoader.array(o, "reward")));
    }

    private static Collection collection(Identifier id, JsonObject o) {
        List<Entry> entries = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonElement el : GsonHelper.getAsJsonArray(o, "entries")) {
            JsonObject e = el.getAsJsonObject();
            String item = GsonHelper.getAsString(e, "item");
            String eid = GsonHelper.getAsString(e, "id", Identifier.parse(item).getPath());
            if (!seen.add(eid)) {
                throw new IllegalArgumentException("pièce en double " + eid);
            }
            int count = GsonHelper.getAsInt(e, "count", 1);
            if (count <= 0) {
                throw new IllegalArgumentException("quantité invalide pour " + eid);
            }
            entries.add(new Entry(eid, ContentLoader.item(item), count, GsonHelper.getAsString(e, "name", ""),
                    GsonHelper.getAsString(e, "hint", ""), GsonHelper.getAsString(e, "text", "")));
        }
        if (entries.isEmpty()) {
            throw new IllegalArgumentException("collection vide");
        }
        return new Collection(id, GsonHelper.getAsString(o, "name"), GsonHelper.getAsString(o, "description", ""),
                ContentLoader.item(GsonHelper.getAsString(o, "icon", "minecraft:item_frame")), GsonHelper.getAsInt(o, "order", 0),
                ContentLoader.requirement(GsonHelper.getAsJsonObject(o, "requires")), List.copyOf(entries),
                ContentLoader.parseItems(ContentLoader.array(o, "reward")), Math.max(0, GsonHelper.getAsInt(o, "wing", 0)));
    }

    private static SecretRoom room(Identifier id, JsonObject o) {
        BlockPos a = pos(o, "min"), b = pos(o, "max");
        return new SecretRoom(id, GsonHelper.getAsString(o, "name"), GsonHelper.getAsString(o, "hint", ""), GsonHelper.getAsInt(o, "order", 0),
                Identifier.parse(GsonHelper.getAsString(o, "shard")),
                new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ())),
                new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ())));
    }

    private static Achievement achievement(Identifier id, JsonObject o, ResourceManager rm) {
        Kind kind = ContentLoader.kind(Kind.class, GsonHelper.getAsString(o, "type"));
        String target = GsonHelper.getAsString(o, "target", "");
        switch (kind) {
            case STRUCTURE -> Identifier.parse(target.startsWith("#") ? target.substring(1) : target);
            case KILL -> ContentLoader.entity(target);
            case BUILDING, COLLECTION -> Identifier.parse(target);
            case PROGRESS -> {
                if (!fr.terresbrisees.completion.AchievementProgress.known(target)) {
                    throw new IllegalArgumentException("mesure inconnue " + target);
                }
            }
            default -> {}
        }
        List<String> targets = new ArrayList<>();
        for (JsonElement el : ContentLoader.array(o, "targets")) {
            String t = el.getAsString();
            targets.add(kind == Kind.KILL ? ContentLoader.entity(t).toString() : t);
        }
        int count = GsonHelper.getAsInt(o, "count", targets.isEmpty() || kind == Kind.KILL ? 1 : targets.size());
        if (count <= 0) {
            throw new IllegalArgumentException("quantité invalide");
        }
        return new Achievement(id, GsonHelper.getAsString(o, "name"), GsonHelper.getAsString(o, "description", ""),
                GsonHelper.getAsString(o, "category", "challenge"), ContentLoader.item(GsonHelper.getAsString(o, "icon", "minecraft:gold_ingot")),
                GsonHelper.getAsInt(o, "order", 0), kind, target, count, advancement(o, rm), List.copyOf(targets),
                GsonHelper.getAsInt(o, "threshold", 1));
    }
}
