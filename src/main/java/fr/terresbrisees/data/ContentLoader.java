package fr.terresbrisees.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.data.BuildingDefinition.Action;
import fr.terresbrisees.data.BuildingDefinition.Cost;
import fr.terresbrisees.data.BuildingDefinition.Requirement;
import fr.terresbrisees.data.BuildingDefinition.Unlock;
import fr.terresbrisees.data.BuildingDefinition.UnlockKind;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.tags.TagKey;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.StrictJsonParser;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.event.AddServerReloadListenersEvent;

public final class ContentLoader extends SimplePreparableReloadListener<ContentLoader.Content> {
    public record Content(Map<Identifier, BuildingDefinition> buildings, List<BookPage> pages, MoveCost moveCost,
            StorageDefinition storage, Map<Identifier, QuestDefinition> quests, List<ComfortDefinition> comforts,
            ProgressionDefinition progression, Map<Identifier, ShardDefinition> shards, List<PortalDefinition> portals) {
        public static final Content EMPTY = new Content(Map.of(), List.of(), MoveCost.FREE, null, Map.of(), List.of(), null, Map.of(), List.of());
    }

    public static final Identifier MOVE_COST = TerresBrisees.id("deplacement");
    /** Items no quest may ask for. */
    public static final TagKey<Item> SHARDS = TagKey.create(Registries.ITEM, TerresBrisees.id("eclats"));

    private static final FileToIdConverter BUILDINGS = FileToIdConverter.json("building");
    private static final FileToIdConverter DESIGNS = FileToIdConverter.json("design");
    private static final FileToIdConverter COSTS = FileToIdConverter.json("cost");
    private static final FileToIdConverter CURVES = FileToIdConverter.json("cost_curve");
    private static final FileToIdConverter BOOK = FileToIdConverter.json("book");
    private static final FileToIdConverter STORAGE = FileToIdConverter.json("storage");
    private static final FileToIdConverter QUESTS = FileToIdConverter.json("quest");
    private static final FileToIdConverter TEMPLATES = FileToIdConverter.json("quest_template");
    private static final FileToIdConverter COMFORTS = FileToIdConverter.json("comfort");
    private static final FileToIdConverter PROGRESSION = FileToIdConverter.json("progression");
    private static final FileToIdConverter PORTALS = FileToIdConverter.json("portal");
    private static final FileToIdConverter SHARD_DEFS = FileToIdConverter.json("shard");
    private static final FileToIdConverter SCHEMATICS = new FileToIdConverter("structure", ".nbt");

    private static volatile Content content = Content.EMPTY;

    public static Content get() {
        return content;
    }

    public static void register(AddServerReloadListenersEvent event) {
        event.addListener(TerresBrisees.id("content"), new ContentLoader());
        event.addListener(TerresBrisees.id("activities"), new ActivityLoader());
        event.addListener(TerresBrisees.id("completion"), new CompletionLoader());
        event.addListener(TerresBrisees.id("workshops"), new WorkshopLoader());
    }

    interface Parser<T> {
        T parse(Identifier id, JsonObject o) throws IOException;
    }

    static <T> Map<Identifier, T> load(FileToIdConverter converter, ResourceManager manager, String what, Parser<T> parser) {
        Map<Identifier, T> out = new LinkedHashMap<>();
        readAll(converter, manager).entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> {
            try {
                out.put(e.getKey(), parser.parse(e.getKey(), e.getValue()));
            } catch (RuntimeException | IOException ex) {
                TerresBrisees.LOGGER.error("{} invalide {} : {}", what, e.getKey(), ex.getMessage());
            }
        });
        return out;
    }

    @Override
    protected Content prepare(ResourceManager manager, ProfilerFiller profiler) {
        MoveCost[] moveCost = {MoveCost.FREE};
        Map<Identifier, List<Cost>> costs = load(COSTS, manager, "Coût", (id, o) -> {
            if (id.equals(MOVE_COST)) {
                moveCost[0] = new MoveCost(item(GsonHelper.getAsString(o, "item")), GsonHelper.getAsInt(o, "base", 0),
                        GsonHelper.getAsInt(o, "per_level", 0), GsonHelper.getAsInt(o, "per_16_blocks", 0),
                        GsonHelper.getAsInt(o, "max", Integer.MAX_VALUE));
                return List.of();
            }
            return parseItems(GsonHelper.getAsJsonArray(o, "items"));
        });
        Map<Identifier, List<Curves.CostSegment>> curves = load(CURVES, manager, "Courbe de coûts", (id, o) -> parseCurve(o));

        Map<Identifier, BuildingDefinition> loaded = load(BUILDINGS, manager, "Bâtiment",
                (id, o) -> parseBuilding(id, o, costs, curves, manager));
        loaded.putAll(load(DESIGNS, manager, "Plan détaillé", (id, o) -> {
            BuildingDefinition base = loaded.get(id);
            if (base == null) {
                throw new IllegalArgumentException("bâtiment inconnu " + id);
            }
            return parseDesign(base, o, manager);
        }));
        Map<Identifier, BuildingDefinition> buildings = new LinkedHashMap<>();
        loaded.values().stream().sorted(Comparator.comparingInt(BuildingDefinition::order).thenComparing(BuildingDefinition::id))
                .forEach(d -> buildings.put(d.id(), d));

        List<BookPage> pages = new ArrayList<>(load(BOOK, manager, "Page du livre", (id, o) -> {
            Identifier required = null;
            int level = 0;
            if (o.has("requires")) {
                Requirement r = requirement(GsonHelper.getAsJsonObject(o, "requires"));
                required = r.building();
                level = r.level();
                if (!buildings.containsKey(required)) {
                    throw new IllegalArgumentException("bâtiment inconnu " + required);
                }
            }
            return new BookPage(id, GsonHelper.getAsInt(o, "order", 0),
                    GsonHelper.getAsString(o, "title"), GsonHelper.getAsString(o, "text"), required, level,
                    GsonHelper.getAsBoolean(o, "locked", false));
        }).values());
        pages.sort(Comparator.comparingInt(BookPage::order).thenComparing(BookPage::id));

        StorageDefinition storage = null;
        for (StorageDefinition s : load(STORAGE, manager, "Stockage", (id, o) -> parseStorage(o, buildings)).values()) {
            storage = s;
        }

        Set<Identifier> shards = new HashSet<>();
        for (Resource r : manager.getResourceStack(Identifier.fromNamespaceAndPath(TerresBrisees.MOD_ID, "tags/item/eclats.json"))) {
            try (Reader reader = r.openAsReader()) {
                JsonObject tag = StrictJsonParser.parse(reader).getAsJsonObject();
                if (GsonHelper.getAsBoolean(tag, "replace", false)) {
                    shards.clear();
                }
                for (JsonElement v : array(tag, "values")) {
                    String e = v.isJsonObject() ? GsonHelper.getAsString(v.getAsJsonObject(), "id") : v.getAsString();
                    if (!e.startsWith("#")) {
                        shards.add(Identifier.parse(e));
                    }
                }
            } catch (IOException | RuntimeException ex) {
                TerresBrisees.LOGGER.error("Étiquette des éclats illisible : {}", ex.getMessage());
            }
        }
        shardItems = shards;
        Map<Identifier, JsonObject> rawQuests = new HashMap<>();
        for (var e : load(TEMPLATES, manager, "Gabarit de quête", (id, o) -> QuestTemplate.expand(o)).entrySet()) {
            rawQuests.putAll(e.getValue());
        }
        // Quest files take precedence over templated ones.
        rawQuests.putAll(readAll(QUESTS, manager));
        Set<Identifier> pageIds = new HashSet<>();
        pages.forEach(p -> pageIds.add(p.id()));
        List<QuestDefinition> questList = new ArrayList<>();
        for (var e : rawQuests.entrySet()) {
            try {
                questList.add(parseQuest(e.getKey(), e.getValue(), buildings, pageIds));
            } catch (RuntimeException ex) {
                TerresBrisees.LOGGER.error("Quête invalide {} : {}", e.getKey(), ex.getMessage());
            }
        }
        questList.sort(Comparator.comparingInt(QuestDefinition::order).thenComparing(QuestDefinition::id));
        Map<Identifier, QuestDefinition> quests = new LinkedHashMap<>();
        questList.forEach(q -> quests.put(q.id(), q));

        List<ComfortDefinition> comforts = List.copyOf(load(COMFORTS, manager, "Confort",
                (id, o) -> parseComfort(id, o, buildings)).values());

        ProgressionDefinition progression = null;
        for (ProgressionDefinition p : load(PROGRESSION, manager, "Progression", (id, o) -> parseProgression(o, buildings)).values()) {
            progression = p;
        }

        Map<Identifier, ShardDefinition> shardDefs = new LinkedHashMap<>();
        Set<fr.terresbrisees.shard.ShardColor> colors = new HashSet<>();
        for (ShardDefinition sd : load(SHARD_DEFS, manager, "Éclat", (id, o) -> ShardParser.parse(id, o, manager, quests)).values()) {
            if (!colors.add(sd.color())) {
                TerresBrisees.LOGGER.error("Éclat {} : couleur {} déjà utilisée", sd.id(), sd.color().id());
                continue;
            }
            var req = sd.compass().requires();
            if (req != null && (buildings.get(req.building()) == null || buildings.get(req.building()).level(req.level()) == null)) {
                TerresBrisees.LOGGER.error("Éclat {} : bâtiment requis par la boussole inconnu {}", sd.id(), req.building());
            }
            shardDefs.put(sd.id(), sd);
        }
        for (QuestDefinition q : quests.values()) {
            for (QuestDefinition.Objective o : q.objectives()) {
                if (o.kind() == QuestDefinition.ObjectiveKind.DEFEAT_BOSS && !BuiltInRegistries.ENTITY_TYPE.containsKey(o.id())
                        && !shardDefs.containsKey(o.id())) {
                    TerresBrisees.LOGGER.error("Quête {} : boss inconnu {}", q.id(), o.id());
                }
            }
        }

        List<PortalDefinition> portals = List.copyOf(load(PORTALS, manager, "Portail", ShardParser::portal).values());
        validate(buildings, quests);
        return new Content(Collections.unmodifiableMap(buildings), List.copyOf(pages), moveCost[0], storage,
                Collections.unmodifiableMap(quests), comforts, progression, Collections.unmodifiableMap(shardDefs), portals);
    }

    private static void validate(Map<Identifier, BuildingDefinition> buildings, Map<Identifier, QuestDefinition> quests) {
        Set<String> rewarded = new HashSet<>();
        for (QuestDefinition q : quests.values()) {
            for (Identifier a : q.after()) {
                if (!quests.containsKey(a)) {
                    TerresBrisees.LOGGER.error("Quête {} : quête préalable inconnue {}", q.id(), a);
                }
            }
            for (QuestDefinition.Reward r : q.rewards()) {
                if (r.kind() == QuestDefinition.RewardKind.UNLOCK_SCHEMATIC) {
                    rewarded.add(r.target() + "#" + r.count());
                }
            }
        }
        for (BuildingDefinition d : buildings.values()) {
            for (BuildingDefinition.Level l : d.levels()) {
                List<Requirement> refs = new ArrayList<>(l.requires());
                if (l.unlock().building() != null) {
                    refs.add(l.unlock().building());
                }
                if (l.unlock().action() != null) {
                    refs.addAll(l.unlock().action().requires());
                }
                for (Requirement r : refs) {
                    BuildingDefinition other = buildings.get(r.building());
                    if (other == null || other.level(r.level()) == null) {
                        TerresBrisees.LOGGER.error("{} niveau {} : prérequis inconnu {} niveau {}", d.id(), l.level(), r.building(), r.level());
                    }
                }
                for (Identifier q : l.opensQuests()) {
                    if (!quests.containsKey(q)) {
                        TerresBrisees.LOGGER.error("{} niveau {} : quête inconnue {}", d.id(), l.level(), q);
                    }
                }
                if (l.unlock().kind() == UnlockKind.QUEST && !rewarded.contains(d.id() + "#" + l.level())) {
                    TerresBrisees.LOGGER.error("{} niveau {} : aucune quête ne débloque ce schéma", d.id(), l.level());
                }
            }
        }
    }

    @Override
    protected void apply(Content prepared, ResourceManager manager, ProfilerFiller profiler) {
        SchematicRef.clearCache();
        content = prepared;
        int levels = prepared.buildings().values().stream().mapToInt(b -> b.levels().size()).sum();
        TerresBrisees.LOGGER.info("Données chargées : {} bâtiment(s), {} niveau(x), {} quête(s), {} confort(s), {} éclat(s), {} page(s) du livre",
                prepared.buildings().size(), levels, prepared.quests().size(), prepared.comforts().size(), prepared.shards().size(),
                prepared.pages().size());
        BuildingManager.onContentReloaded();
    }

    private static Map<Identifier, JsonObject> readAll(FileToIdConverter converter, ResourceManager manager) {
        Map<Identifier, JsonObject> out = new HashMap<>();
        for (var e : converter.listMatchingResources(manager).entrySet()) {
            Identifier id = converter.fileToId(e.getKey());
            try (Reader reader = e.getValue().openAsReader()) {
                out.put(id, StrictJsonParser.parse(reader).getAsJsonObject());
            } catch (IOException | RuntimeException ex) {
                TerresBrisees.LOGGER.error("Fichier illisible {} : {}", e.getKey(), ex.getMessage());
            }
        }
        return out;
    }

    static Item item(String id) {
        Identifier itemId = Identifier.parse(id);
        return BuiltInRegistries.ITEM.getOptional(itemId)
                .orElseThrow(() -> new IllegalArgumentException("objet inconnu " + itemId));
    }

    static Identifier entity(String id) {
        Identifier e = Identifier.parse(id);
        if (!BuiltInRegistries.ENTITY_TYPE.containsKey(e)) {
            throw new IllegalArgumentException("créature inconnue " + e);
        }
        return e;
    }

    static <E extends Enum<E>> E kind(Class<E> type, String value) {
        try {
            return Enum.valueOf(type, value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("type inconnu " + value);
        }
    }

    static JsonArray array(JsonObject o, String key) {
        return GsonHelper.getAsJsonArray(o, key, new JsonArray());
    }

    static List<Cost> parseItems(JsonArray items) {
        Map<Item, Integer> merged = new LinkedHashMap<>();
        for (JsonElement el : items) {
            JsonObject c = el.getAsJsonObject();
            Item item = item(GsonHelper.getAsString(c, "item"));
            int count = GsonHelper.getAsInt(c, "count");
            if (count <= 0) {
                throw new IllegalArgumentException("quantité invalide pour " + item);
            }
            merged.merge(item, count, Integer::sum);
        }
        return merged.entrySet().stream().map(e -> new Cost(e.getKey(), e.getValue())).toList();
    }

    private static List<Curves.CostSegment> parseCurve(JsonObject o) {
        List<Curves.CostSegment> out = new ArrayList<>();
        for (JsonElement el : GsonHelper.getAsJsonArray(o, "segments")) {
            JsonObject s = el.getAsJsonObject();
            out.add(new Curves.CostSegment(item(GsonHelper.getAsString(s, "item")), GsonHelper.getAsInt(s, "from", 1),
                    GsonHelper.getAsInt(s, "to", Integer.MAX_VALUE), GsonHelper.getAsDouble(s, "base", 0),
                    GsonHelper.getAsDouble(s, "per_level", 0), GsonHelper.getAsDouble(s, "growth", 1),
                    GsonHelper.getAsInt(s, "max", Integer.MAX_VALUE)));
        }
        return List.copyOf(out);
    }

    private static Vec3i vec(JsonArray a) {
        if (a.size() != 3) {
            throw new IllegalArgumentException("trois coordonnées attendues");
        }
        return new Vec3i(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
    }

    static Requirement requirement(JsonObject r) {
        return new Requirement(Identifier.parse(GsonHelper.getAsString(r, "building")), GsonHelper.getAsInt(r, "level", 1));
    }

    static List<Requirement> requirements(JsonObject o, String key) {
        List<Requirement> out = new ArrayList<>();
        for (JsonElement r : array(o, key)) {
            out.add(requirement(r.getAsJsonObject()));
        }
        return List.copyOf(out);
    }

    static void check(Map<Identifier, BuildingDefinition> buildings, Requirement r) {
        BuildingDefinition d = buildings.get(r.building());
        if (d == null || d.level(r.level()) == null) {
            throw new IllegalArgumentException("bâtiment inconnu " + r.building() + " niveau " + r.level());
        }
    }

    // ------------------------------------------------------------------ buildings

    private static Schematic readSchematic(byte[] data, Identifier id, Vec3i footprint, Vec3i offset) throws IOException {
        Schematic raw = Schematic.fromNbt(NbtIo.readCompressed(new ByteArrayInputStream(data), NbtAccounter.unlimitedHeap()));
        if (offset.getX() < 0 || offset.getY() < 0 || offset.getZ() < 0
                || offset.getX() + raw.size().getX() > footprint.getX()
                || offset.getY() + raw.size().getY() > footprint.getY()
                || offset.getZ() + raw.size().getZ() > footprint.getZ()) {
            throw new IllegalArgumentException("le schéma " + id + " dépasse l'emprise");
        }
        if (raw.blocks().isEmpty()) {
            throw new IllegalArgumentException("schéma vide " + id);
        }
        BlockPos shift = new BlockPos(offset);
        return new Schematic(footprint, raw.blocks().stream()
                .map(b -> new Schematic.Entry(b.pos().offset(shift), b.state())).toList());
    }

    /**
     * Checks a schematic once and returns a loader that decodes it again on demand. The loader keeps the file's bytes and not
     * the resource: the game may close the pack it came from while the data stays in use, as it does after a new world is
     * created in solo.
     */
    private static Supplier<Schematic> schematicSource(ResourceManager manager, Identifier id, Vec3i footprint, Vec3i offset)
            throws IOException {
        Resource resource = manager.getResource(SCHEMATICS.idToFile(id))
                .orElseThrow(() -> new IllegalArgumentException("schéma introuvable " + id));
        byte[] data;
        try (InputStream in = resource.open()) {
            data = in.readAllBytes();
        }
        readSchematic(data, id, footprint, offset);
        return () -> {
            try {
                return readSchematic(data, id, footprint, offset);
            } catch (IOException e) {
                throw new IllegalStateException("schéma illisible " + id, e);
            }
        };
    }

    private record Source(Identifier id, Supplier<Schematic> loader) {}

    /**
     * Lays a detailed design over a building. Each level's file holds only what changes from the level before,
     * air marking a removal. Costs, unlocks and requirements stay those of the building.
     */
    private static BuildingDefinition parseDesign(BuildingDefinition base, JsonObject o, ResourceManager manager) throws IOException {
        Vec3i footprint = vec(GsonHelper.getAsJsonArray(o, "footprint"));
        if (footprint.getX() <= 0 || footprint.getY() <= 0 || footprint.getZ() <= 0) {
            throw new IllegalArgumentException("emprise invalide");
        }
        TreeMap<Integer, Identifier> files = new TreeMap<>();
        for (JsonElement el : GsonHelper.getAsJsonArray(o, "levels")) {
            JsonObject l = el.getAsJsonObject();
            files.put(GsonHelper.getAsInt(l, "level"), Identifier.parse(GsonHelper.getAsString(l, "schematic")));
        }
        List<byte[]> chain = new ArrayList<>();
        List<BuildingDefinition.Level> levels = new ArrayList<>();
        Map<BlockPos, Schematic.Entry> current = new LinkedHashMap<>();
        boolean monument = GsonHelper.getAsBoolean(o, "monument", false);
        List<List<Schematic.Entry>> decoded = new ArrayList<>();
        for (BuildingDefinition.Level l : base.levels()) {
            Identifier sid = files.get(l.level());
            if (sid == null) {
                throw new IllegalArgumentException("niveau " + l.level() + " sans plan");
            }
            Resource resource = manager.getResource(SCHEMATICS.idToFile(sid))
                    .orElseThrow(() -> new IllegalArgumentException("schéma introuvable " + sid));
            byte[] data;
            try (InputStream in = resource.open()) {
                data = in.readAllBytes();
            }
            if (monument) {
                List<Schematic.Entry> delta = readDelta(data, sid, footprint);
                List<Schematic.Entry> added = new ArrayList<>();
                for (Schematic.Entry e : delta) {
                    Schematic.Entry old = current.get(e.pos());
                    if (!e.state().isAir() && (old == null || !Schematic.matches(e.state(), old.state()))) {
                        added.add(e);
                    }
                    apply(current, e);
                }
                if (current.isEmpty()) {
                    throw new IllegalArgumentException("schéma vide " + sid);
                }
                decoded.add(delta);
                List<List<Schematic.Entry>> upTo = List.copyOf(decoded);
                // Decoded once and shared by every level: rebuilding a level only merges lists.
                Supplier<Schematic> loader = () -> {
                    Map<BlockPos, Schematic.Entry> blocks = new LinkedHashMap<>();
                    for (List<Schematic.Entry> d : upTo) {
                        for (Schematic.Entry e : d) {
                            apply(blocks, e);
                        }
                    }
                    return sorted(footprint, blocks);
                };
                levels.add(new BuildingDefinition.Level(l.level(), sid,
                        SchematicRef.large(loader, new Schematic(footprint, List.copyOf(added))), l.unlock(), l.requires(),
                        l.cost(), l.opensQuests()));
                continue;
            }
            applyDelta(current, data, sid, footprint);
            if (current.isEmpty()) {
                throw new IllegalArgumentException("schéma vide " + sid);
            }
            chain.add(data);
            List<byte[]> upTo = List.copyOf(chain);
            Supplier<Schematic> loader = () -> {
                Map<BlockPos, Schematic.Entry> blocks = new LinkedHashMap<>();
                try {
                    for (byte[] d : upTo) {
                        applyDelta(blocks, d, sid, footprint);
                    }
                } catch (IOException e) {
                    throw new IllegalStateException("schéma illisible " + sid, e);
                }
                return sorted(footprint, blocks);
            };
            levels.add(new BuildingDefinition.Level(l.level(), sid, SchematicRef.lazy(loader), l.unlock(), l.requires(),
                    l.cost(), l.opensQuests()));
        }
        BlockPos station = o.has("station") ? new BlockPos(vec(GsonHelper.getAsJsonArray(o, "station"))) : null;
        List<BuildingDefinition.Stage> stages = new ArrayList<>();
        JsonObject names = GsonHelper.getAsJsonObject(o, "stages", new JsonObject());
        for (BuildingDefinition.Stage s : base.stages()) {
            stages.add(new BuildingDefinition.Stage(GsonHelper.getAsString(names, Integer.toString(s.from()), s.name()), s.from(), s.to()));
        }
        BuildingDefinition.Monument big = null;
        if (monument) {
            List<BuildingDefinition.Lift> lifts = new ArrayList<>();
            for (JsonElement el : array(o, "lifts")) {
                JsonObject l = el.getAsJsonObject();
                lifts.add(new BuildingDefinition.Lift(GsonHelper.getAsInt(l, "level"), new BlockPos(vec(GsonHelper.getAsJsonArray(l, "from"))),
                        new BlockPos(vec(GsonHelper.getAsJsonArray(l, "to"))), GsonHelper.getAsString(l, "name")));
            }
            big = new BuildingDefinition.Monument(new BlockPos(vec(GsonHelper.getAsJsonArray(o, "entrance"))), List.copyOf(lifts));
        }
        return new BuildingDefinition(base.id(), base.name(), base.description(), footprint, base.order(), base.maxLevel(),
                List.copyOf(stages), List.copyOf(levels),
                new BuildingDefinition.Design(Math.max(0, GsonHelper.getAsInt(o, "sink", 0)), station, base, big));
    }

    private static Schematic sorted(Vec3i footprint, Map<BlockPos, Schematic.Entry> blocks) {
        List<Schematic.Entry> sorted = new ArrayList<>(blocks.values());
        sorted.sort(Comparator.comparingInt((Schematic.Entry e) -> e.pos().getY()));
        return new Schematic(footprint, List.copyOf(sorted));
    }

    private static void apply(Map<BlockPos, Schematic.Entry> blocks, Schematic.Entry e) {
        if (e.state().isAir()) {
            blocks.remove(e.pos());
        } else {
            blocks.put(e.pos(), e);
        }
    }

    private static void applyDelta(Map<BlockPos, Schematic.Entry> blocks, byte[] data, Identifier id, Vec3i footprint) throws IOException {
        for (Schematic.Entry e : readDelta(data, id, footprint)) {
            apply(blocks, e);
        }
    }

    private static List<Schematic.Entry> readDelta(byte[] data, Identifier id, Vec3i footprint) throws IOException {
        Schematic delta = Schematic.fromNbt(NbtIo.readCompressed(new ByteArrayInputStream(data), NbtAccounter.unlimitedHeap()), true);
        for (Schematic.Entry e : delta.blocks()) {
            BlockPos p = e.pos();
            if (p.getX() < 0 || p.getY() < 0 || p.getZ() < 0 || p.getX() >= footprint.getX() || p.getY() >= footprint.getY()
                    || p.getZ() >= footprint.getZ()) {
                throw new IllegalArgumentException("le schéma " + id + " dépasse l'emprise");
            }
        }
        return delta.blocks();
    }

    private static BuildingDefinition parseBuilding(Identifier id, JsonObject o, Map<Identifier, List<Cost>> costs,
            Map<Identifier, List<Curves.CostSegment>> curves, ResourceManager manager) throws IOException {
        Vec3i footprint = vec(GsonHelper.getAsJsonArray(o, "footprint"));
        if (footprint.getX() <= 0 || footprint.getY() <= 0 || footprint.getZ() <= 0) {
            throw new IllegalArgumentException("emprise invalide");
        }
        List<Curves.CostSegment> costCurve = List.of();
        if (o.has("cost_curve")) {
            Identifier c = Identifier.parse(GsonHelper.getAsString(o, "cost_curve"));
            costCurve = curves.get(c);
            if (costCurve == null) {
                throw new IllegalArgumentException("courbe de coûts introuvable " + c);
            }
        }
        List<Curves.RequireSegment> requireCurve = new ArrayList<>();
        for (JsonElement el : array(o, "require_curve")) {
            JsonObject r = el.getAsJsonObject();
            int every = GsonHelper.getAsInt(r, "every", 1);
            if (every <= 0) {
                throw new IllegalArgumentException("every doit être positif");
            }
            requireCurve.add(new Curves.RequireSegment(Identifier.parse(GsonHelper.getAsString(r, "building")),
                    GsonHelper.getAsInt(r, "from", 1), GsonHelper.getAsInt(r, "to", Integer.MAX_VALUE),
                    GsonHelper.getAsInt(r, "start", 1), every, GsonHelper.getAsInt(r, "step", 1),
                    GsonHelper.getAsInt(r, "max", Integer.MAX_VALUE)));
        }
        Unlock defaultUnlock = o.has("level_unlock") ? parseUnlock(GsonHelper.getAsJsonObject(o, "level_unlock")) : Unlock.NONE;
        String questPattern = GsonHelper.getAsString(o, "opens_quest_pattern", "");

        TreeMap<Integer, Source> sources = new TreeMap<>();
        List<BuildingDefinition.Stage> stages = new ArrayList<>();
        List<JsonObject> stageObjects = new ArrayList<>();
        for (JsonElement el : array(o, "stages")) {
            stageObjects.add(el.getAsJsonObject());
        }
        stageObjects.sort(Comparator.comparingInt(s -> GsonHelper.getAsInt(s, "from")));
        Supplier<Schematic> previous = null;
        for (JsonObject s : stageObjects) {
            int from = GsonHelper.getAsInt(s, "from");
            int to = GsonHelper.getAsInt(s, "to");
            if (to < from) {
                throw new IllegalArgumentException("étape invalide " + from + "-" + to);
            }
            stages.add(new BuildingDefinition.Stage(GsonHelper.getAsString(s, "name", ""), from, to));
            if (!s.has("schematic")) {
                continue;
            }
            Identifier sid = Identifier.parse(GsonHelper.getAsString(s, "schematic"));
            Vec3i offset = s.has("offset") ? vec(GsonHelper.getAsJsonArray(s, "offset")) : Vec3i.ZERO;
            Supplier<Schematic> full = schematicSource(manager, sid, footprint, offset);
            int count = to - from + 1;
            List<List<StageSlicer.Region>> slices = new ArrayList<>();
            for (JsonElement sl : array(s, "slices")) {
                List<StageSlicer.Region> regions = new ArrayList<>();
                for (JsonElement rg : sl.getAsJsonArray()) {
                    JsonArray a = rg.getAsJsonArray();
                    BlockPos shift = new BlockPos(offset);
                    regions.add(new StageSlicer.Region(
                            new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()).offset(shift),
                            new BlockPos(a.get(3).getAsInt(), a.get(4).getAsInt(), a.get(5).getAsInt()).offset(shift)));
                }
                slices.add(List.copyOf(regions));
            }
            if (slices.size() > count) {
                throw new IllegalArgumentException("trop de tranches pour l'étape " + from + "-" + to);
            }
            Supplier<Schematic> base = previous;
            List<List<StageSlicer.Region>> frozen = List.copyOf(slices);
            for (int i = 0; i < count; i++) {
                int index = i;
                Supplier<Schematic> loader = index == count - 1 ? full
                        : () -> StageSlicer.slice(base == null ? null : base.get(), full.get(), frozen, count, index);
                sources.put(from + i, new Source(sid, loader));
            }
            previous = full;
        }

        Map<Integer, JsonObject> overrides = new HashMap<>();
        for (JsonElement el : array(o, "levels")) {
            JsonObject l = el.getAsJsonObject();
            int number = GsonHelper.getAsInt(l, "level");
            overrides.put(number, l);
            if (l.has("schematic")) {
                Identifier sid = Identifier.parse(GsonHelper.getAsString(l, "schematic"));
                Vec3i offset = l.has("offset") ? vec(GsonHelper.getAsJsonArray(l, "offset")) : Vec3i.ZERO;
                sources.put(number, new Source(sid, schematicSource(manager, sid, footprint, offset)));
            } else if (!sources.containsKey(number)) {
                throw new IllegalArgumentException("niveau " + number + " sans schéma");
            }
        }
        if (sources.isEmpty()) {
            throw new IllegalArgumentException("aucun niveau");
        }

        List<BuildingDefinition.Level> levels = new ArrayList<>();
        for (var e : sources.entrySet()) {
            int number = e.getKey();
            JsonObject l = overrides.getOrDefault(number, new JsonObject());
            Unlock unlock = l.has("unlock") ? parseUnlock(GsonHelper.getAsJsonObject(l, "unlock")) : defaultUnlock;
            List<Requirement> requires = new ArrayList<>(Curves.requires(requireCurve, number));
            for (Requirement r : requirements(l, "requires")) {
                requires.removeIf(x -> x.building().equals(r.building()));
                requires.add(r);
            }
            List<Cost> cost = Curves.cost(costCurve, number);
            if (l.has("cost")) {
                JsonElement c = l.get("cost");
                if (c.isJsonArray()) {
                    cost = parseItems(c.getAsJsonArray());
                } else {
                    Identifier costId = Identifier.parse(c.getAsString());
                    cost = costs.get(costId);
                    if (cost == null) {
                        throw new IllegalArgumentException("coût introuvable " + costId);
                    }
                }
            }
            if (l.has("all_shards")) {
                int n = Math.max(1, GsonHelper.getAsInt(l, "all_shards"));
                List<Cost> all = new ArrayList<>(cost);
                for (fr.terresbrisees.shard.ShardColor c : fr.terresbrisees.shard.ShardColor.values()) {
                    all.add(new Cost(TerresBrisees.shard(c), n));
                }
                cost = List.copyOf(all);
            }
            List<Identifier> opens = new ArrayList<>();
            if (!questPattern.isEmpty()) {
                opens.add(Identifier.parse(questPattern.replace("{level}", String.valueOf(number))));
            }
            if (l.has("opens_quest")) {
                JsonElement q = l.get("opens_quest");
                if (q.isJsonArray()) {
                    q.getAsJsonArray().forEach(x -> opens.add(Identifier.parse(x.getAsString())));
                } else {
                    opens.add(Identifier.parse(q.getAsString()));
                }
            }
            levels.add(new BuildingDefinition.Level(number, e.getValue().id(), SchematicRef.lazy(e.getValue().loader()),
                    unlock, List.copyOf(requires), cost, List.copyOf(opens)));
        }
        int maxLevel = Math.max(GsonHelper.getAsInt(o, "max_level", 0), levels.getLast().level());
        return new BuildingDefinition(id, GsonHelper.getAsString(o, "name"), GsonHelper.getAsString(o, "description", ""),
                footprint, GsonHelper.getAsInt(o, "order", 100), maxLevel, List.copyOf(stages), List.copyOf(levels));
    }

    private static Unlock parseUnlock(JsonObject u) {
        UnlockKind kind = kind(UnlockKind.class, GsonHelper.getAsString(u, "type"));
        return switch (kind) {
            case BUILDING -> new Unlock(kind, requirement(u), null);
            case ACTION -> {
                BuildingDefinition.ActionKind ak = kind(BuildingDefinition.ActionKind.class, GsonHelper.getAsString(u, "action"));
                Identifier target = ak == BuildingDefinition.ActionKind.KILL
                        ? entity(GsonHelper.getAsString(u, "entity"))
                        : BuiltInRegistries.ITEM.getKey(item(GsonHelper.getAsString(u, "item")));
                yield new Unlock(kind, null, new Action(ak, target, Math.max(1, GsonHelper.getAsInt(u, "count", 1)),
                        requirements(u, "requires"), GsonHelper.getAsString(u, "hint", "")));
            }
            default -> new Unlock(kind, null, null);
        };
    }

    // ------------------------------------------------------------------ quests

    private static QuestDefinition.Text text(JsonElement el) {
        if (el == null) {
            return new QuestDefinition.Text("", List.of());
        }
        if (el.isJsonPrimitive()) {
            return new QuestDefinition.Text(el.getAsString(), List.of());
        }
        JsonObject o = el.getAsJsonObject();
        List<String> args = new ArrayList<>();
        array(o, "args").forEach(a -> args.add(a.getAsString()));
        return new QuestDefinition.Text(GsonHelper.getAsString(o, "key"), List.copyOf(args));
    }

    private static volatile Set<Identifier> shardItems = Set.of();

    private static boolean isShard(Identifier id) {
        if (shardItems.contains(id) || id.getNamespace().equals(TerresBrisees.MOD_ID)
                && (id.getPath().startsWith("eclat") || id.getPath().equals("cristal_du_coeur")
                || fr.terresbrisees.workshop.ExtensionItems.SHARD_DERIVED.contains(id.getPath()))) {
            return true;
        }
        try {
            return BuiltInRegistries.ITEM.getOptional(id).map(i -> i.builtInRegistryHolder().is(SHARDS)).orElse(false);
        } catch (IllegalStateException e) {
            return false;
        }
    }

    private static QuestDefinition parseQuest(Identifier id, JsonObject o, Map<Identifier, BuildingDefinition> buildings,
            Set<Identifier> pages) {
        List<Requirement> requires = requirements(o, "requires");
        requires.forEach(r -> check(buildings, r));
        List<Identifier> after = new ArrayList<>();
        array(o, "after").forEach(a -> after.add(Identifier.parse(a.getAsString())));
        List<QuestDefinition.Objective> objectives = new ArrayList<>();
        for (JsonElement el : GsonHelper.getAsJsonArray(o, "objectives")) {
            JsonObject j = el.getAsJsonObject();
            var kind = kind(QuestDefinition.ObjectiveKind.class, GsonHelper.getAsString(j, "type"));
            int count = GsonHelper.getAsInt(j, "count", 1);
            String target = switch (kind) {
                case COLLECT -> {
                    Identifier i = Identifier.parse(GsonHelper.getAsString(j, "item"));
                    if (isShard(i)) {
                        throw new IllegalArgumentException("une quête ne peut pas exiger d'éclat (" + i + ")");
                    }
                    item(i.toString());
                    yield i.toString();
                }
                case KILL -> entity(GsonHelper.getAsString(j, "entity")).toString();
                case DEFEAT_BOSS -> j.has("shard") ? Identifier.parse(GsonHelper.getAsString(j, "shard")).toString()
                        : entity(GsonHelper.getAsString(j, "entity")).toString();
                case VISIT_BIOME -> target(GsonHelper.getAsString(j, "biome"));
                case FIND_STRUCTURE -> target(GsonHelper.getAsString(j, "structure"));
                case BUILD -> {
                    Requirement r = requirement(j);
                    check(buildings, r);
                    count = r.level();
                    yield r.building().toString();
                }
            };
            if (count <= 0) {
                throw new IllegalArgumentException("quantité d'objectif invalide");
            }
            objectives.add(new QuestDefinition.Objective(kind, target, count));
        }
        if (objectives.isEmpty()) {
            throw new IllegalArgumentException("aucun objectif");
        }
        List<QuestDefinition.Reward> rewards = new ArrayList<>();
        for (JsonElement el : array(o, "rewards")) {
            JsonObject j = el.getAsJsonObject();
            var kind = kind(QuestDefinition.RewardKind.class, GsonHelper.getAsString(j, "type"));
            rewards.add(switch (kind) {
                case UNLOCK_SCHEMATIC -> {
                    Requirement r = requirement(j);
                    check(buildings, r);
                    yield new QuestDefinition.Reward(kind, r.building(), r.level());
                }
                case GIVE_ITEM -> new QuestDefinition.Reward(kind,
                        BuiltInRegistries.ITEM.getKey(item(GsonHelper.getAsString(j, "item"))), Math.max(1, GsonHelper.getAsInt(j, "count", 1)));
                case UNLOCK_PAGE -> {
                    Identifier p = Identifier.parse(GsonHelper.getAsString(j, "page"));
                    if (!pages.contains(p)) {
                        throw new IllegalArgumentException("page inconnue " + p);
                    }
                    yield new QuestDefinition.Reward(kind, p, 1);
                }
            });
        }
        return new QuestDefinition(id, text(o.get("title")), text(o.get("description")),
                GsonHelper.getAsString(o, "category", "side"), GsonHelper.getAsInt(o, "order", 1000),
                GsonHelper.getAsBoolean(o, "auto_start", false), requires, List.copyOf(after),
                List.copyOf(objectives), List.copyOf(rewards));
    }

    private static String target(String s) {
        Identifier.parse(s.startsWith("#") ? s.substring(1) : s);
        return s;
    }

    // ------------------------------------------------------------------ comfort and progression

    private static ComfortDefinition parseComfort(Identifier id, JsonObject o, Map<Identifier, BuildingDefinition> buildings) {
        Identifier building = Identifier.parse(GsonHelper.getAsString(o, "building"));
        List<ComfortDefinition.Tier> tiers = new ArrayList<>();
        for (JsonElement el : GsonHelper.getAsJsonArray(o, "tiers")) {
            JsonObject t = el.getAsJsonObject();
            int level = GsonHelper.getAsInt(t, "level");
            check(buildings, new Requirement(building, level));
            tiers.add(new ComfortDefinition.Tier(level, parseItems(array(t, "cost")),
                    t.has("requires_item") ? item(GsonHelper.getAsString(t, "requires_item")) : null,
                    GsonHelper.getAsInt(t, "cooldown_seconds", 0)));
        }
        if (tiers.isEmpty()) {
            throw new IllegalArgumentException("aucun palier");
        }
        tiers.sort(Comparator.comparingInt(ComfortDefinition.Tier::level));
        ComfortDefinition.Kind kind = kind(ComfortDefinition.Kind.class, GsonHelper.getAsString(o, "type"));
        Identifier destination = o.has("destination") ? Identifier.parse(GsonHelper.getAsString(o, "destination")) : building;
        if (!buildings.containsKey(destination)) {
            throw new IllegalArgumentException("destination inconnue " + destination);
        }
        return new ComfortDefinition(id, kind, GsonHelper.getAsString(o, "name"), GsonHelper.getAsString(o, "description", ""),
                building, destination, List.copyOf(tiers));
    }

    private static ProgressionDefinition parseProgression(JsonObject o, Map<Identifier, BuildingDefinition> buildings) {
        Requirement unlock = requirement(GsonHelper.getAsJsonObject(o, "unlock"));
        check(buildings, unlock);
        List<Identifier> tracks = new ArrayList<>();
        for (JsonElement el : GsonHelper.getAsJsonArray(o, "tracks")) {
            Identifier t = Identifier.parse(el.getAsString());
            if (!buildings.containsKey(t)) {
                throw new IllegalArgumentException("bâtiment inconnu " + t);
            }
            tracks.add(t);
        }
        return new ProgressionDefinition(unlock, List.copyOf(tracks), Math.max(1, GsonHelper.getAsInt(o, "slice_size", 10)));
    }

    private static StorageDefinition parseStorage(JsonObject o, Map<Identifier, BuildingDefinition> buildings) {
        Identifier building = Identifier.parse(GsonHelper.getAsString(o, "building"));
        if (!buildings.containsKey(building)) {
            throw new IllegalArgumentException("bâtiment inconnu " + building);
        }
        Map<Integer, Integer> capacity = new HashMap<>();
        for (var e : GsonHelper.getAsJsonObject(o, "capacity").entrySet()) {
            capacity.put(Integer.parseInt(e.getKey()), e.getValue().getAsInt());
        }
        List<StorageDefinition.Category> categories = new ArrayList<>();
        for (JsonElement el : GsonHelper.getAsJsonArray(o, "categories")) {
            JsonObject c = el.getAsJsonObject();
            List<TagKey<Item>> tags = new ArrayList<>();
            for (JsonElement t : array(c, "tags")) {
                tags.add(TagKey.create(Registries.ITEM, Identifier.parse(t.getAsString())));
            }
            Set<Item> items = new HashSet<>();
            for (JsonElement i : array(c, "items")) {
                items.add(item(i.getAsString()));
            }
            categories.add(new StorageDefinition.Category(GsonHelper.getAsString(c, "id"), GsonHelper.getAsString(c, "name"),
                    item(GsonHelper.getAsString(c, "icon")), List.copyOf(tags), Set.copyOf(items)));
        }
        if (categories.isEmpty()) {
            throw new IllegalArgumentException("aucune catégorie");
        }
        return new StorageDefinition(building, Map.copyOf(capacity), List.copyOf(categories));
    }
}
