package fr.terresbrisees.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.building.BuildingManager;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.StrictJsonParser;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.event.AddServerReloadListenersEvent;

public final class ContentLoader extends SimplePreparableReloadListener<ContentLoader.Content> {
    public record Content(Map<Identifier, BuildingDefinition> buildings, List<BookPage> pages) {
        public static final Content EMPTY = new Content(Map.of(), List.of());
    }

    private static final FileToIdConverter BUILDINGS = FileToIdConverter.json("building");
    private static final FileToIdConverter COSTS = FileToIdConverter.json("cost");
    private static final FileToIdConverter BOOK = FileToIdConverter.json("book");
    private static final FileToIdConverter SCHEMATICS = new FileToIdConverter("structure", ".nbt");

    private static volatile Content content = Content.EMPTY;

    public static Content get() {
        return content;
    }

    public static void register(AddServerReloadListenersEvent event) {
        event.addListener(TerresBrisees.id("content"), new ContentLoader());
    }

    @Override
    protected Content prepare(ResourceManager manager, ProfilerFiller profiler) {
        Map<Identifier, List<BuildingDefinition.Cost>> costs = new HashMap<>();
        for (var e : readAll(COSTS, manager).entrySet()) {
            try {
                costs.put(e.getKey(), parseCost(e.getValue()));
            } catch (RuntimeException ex) {
                TerresBrisees.LOGGER.error("Coût invalide {} : {}", e.getKey(), ex.getMessage());
            }
        }

        Map<Identifier, BuildingDefinition> buildings = new LinkedHashMap<>();
        readAll(BUILDINGS, manager).entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(e -> {
                    try {
                        buildings.put(e.getKey(), parseBuilding(e.getKey(), e.getValue(), costs, manager));
                    } catch (RuntimeException | IOException ex) {
                        TerresBrisees.LOGGER.error("Bâtiment invalide {} : {}", e.getKey(), ex.getMessage());
                    }
                });

        List<BookPage> pages = new ArrayList<>();
        for (var e : readAll(BOOK, manager).entrySet()) {
            try {
                JsonObject o = e.getValue();
                Identifier required = null;
                int level = 0;
                if (o.has("requires")) {
                    JsonObject r = GsonHelper.getAsJsonObject(o, "requires");
                    required = Identifier.parse(GsonHelper.getAsString(r, "building"));
                    level = GsonHelper.getAsInt(r, "level", 1);
                    if (!buildings.containsKey(required)) {
                        throw new IllegalArgumentException("bâtiment inconnu " + required);
                    }
                }
                pages.add(new BookPage(e.getKey(), GsonHelper.getAsInt(o, "order", 0),
                        GsonHelper.getAsString(o, "title"), GsonHelper.getAsString(o, "text"), required, level));
            } catch (RuntimeException ex) {
                TerresBrisees.LOGGER.error("Page du livre invalide {} : {}", e.getKey(), ex.getMessage());
            }
        }
        pages.sort(Comparator.comparingInt(BookPage::order).thenComparing(BookPage::id));
        return new Content(java.util.Collections.unmodifiableMap(buildings), List.copyOf(pages));
    }

    @Override
    protected void apply(Content prepared, ResourceManager manager, ProfilerFiller profiler) {
        content = prepared;
        TerresBrisees.LOGGER.info("Données chargées : {} bâtiment(s), {} page(s) du livre",
                prepared.buildings().size(), prepared.pages().size());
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

    private static List<BuildingDefinition.Cost> parseCost(JsonObject o) {
        Map<Item, Integer> merged = new LinkedHashMap<>();
        for (JsonElement el : GsonHelper.getAsJsonArray(o, "items")) {
            JsonObject c = el.getAsJsonObject();
            Identifier itemId = Identifier.parse(GsonHelper.getAsString(c, "item"));
            Item item = BuiltInRegistries.ITEM.getOptional(itemId)
                    .orElseThrow(() -> new IllegalArgumentException("objet inconnu " + itemId));
            int count = GsonHelper.getAsInt(c, "count");
            if (count <= 0) {
                throw new IllegalArgumentException("quantité invalide pour " + itemId);
            }
            merged.merge(item, count, Integer::sum);
        }
        return merged.entrySet().stream().map(e -> new BuildingDefinition.Cost(e.getKey(), e.getValue())).toList();
    }

    private static Vec3i vec(JsonArray a) {
        if (a.size() != 3) {
            throw new IllegalArgumentException("trois coordonnées attendues");
        }
        return new Vec3i(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
    }

    private static BuildingDefinition parseBuilding(Identifier id, JsonObject o,
            Map<Identifier, List<BuildingDefinition.Cost>> costs, ResourceManager manager) throws IOException {
        Vec3i footprint = vec(GsonHelper.getAsJsonArray(o, "footprint"));
        if (footprint.getX() <= 0 || footprint.getY() <= 0 || footprint.getZ() <= 0) {
            throw new IllegalArgumentException("emprise invalide");
        }
        List<BuildingDefinition.Level> levels = new ArrayList<>();
        for (JsonElement el : GsonHelper.getAsJsonArray(o, "levels")) {
            JsonObject l = el.getAsJsonObject();
            int number = GsonHelper.getAsInt(l, "level");
            Identifier schematicId = Identifier.parse(GsonHelper.getAsString(l, "schematic"));
            Resource resource = manager.getResource(SCHEMATICS.idToFile(schematicId))
                    .orElseThrow(() -> new IllegalArgumentException("schéma introuvable " + schematicId));
            Schematic raw;
            try (InputStream in = resource.open()) {
                raw = Schematic.fromNbt(NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap()));
            }
            Vec3i offset = l.has("offset") ? vec(GsonHelper.getAsJsonArray(l, "offset")) : Vec3i.ZERO;
            if (offset.getX() < 0 || offset.getY() < 0 || offset.getZ() < 0
                    || offset.getX() + raw.size().getX() > footprint.getX()
                    || offset.getY() + raw.size().getY() > footprint.getY()
                    || offset.getZ() + raw.size().getZ() > footprint.getZ()) {
                throw new IllegalArgumentException("le schéma " + schematicId + " dépasse l'emprise");
            }
            if (raw.blocks().isEmpty()) {
                throw new IllegalArgumentException("schéma vide " + schematicId);
            }
            BlockPos shift = new BlockPos(offset);
            Schematic placed = new Schematic(footprint, raw.blocks().stream()
                    .map(b -> new Schematic.Entry(b.pos().offset(shift), b.state())).toList());

            boolean start = false;
            if (l.has("unlock")) {
                String type = GsonHelper.getAsString(GsonHelper.getAsJsonObject(l, "unlock"), "type");
                if (!type.equals("start")) {
                    throw new IllegalArgumentException("type de déblocage inconnu " + type);
                }
                start = true;
            }
            List<BuildingDefinition.Cost> cost = List.of();
            if (l.has("cost")) {
                Identifier costId = Identifier.parse(GsonHelper.getAsString(l, "cost"));
                cost = costs.get(costId);
                if (cost == null) {
                    throw new IllegalArgumentException("coût introuvable " + costId);
                }
            }
            levels.add(new BuildingDefinition.Level(number, schematicId, placed, start, cost));
        }
        if (levels.isEmpty()) {
            throw new IllegalArgumentException("aucun niveau");
        }
        levels.sort(Comparator.comparingInt(BuildingDefinition.Level::level));
        return new BuildingDefinition(id, GsonHelper.getAsString(o, "name"),
                GsonHelper.getAsString(o, "description", ""), footprint, List.copyOf(levels));
    }
}
