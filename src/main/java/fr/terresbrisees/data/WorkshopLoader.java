package fr.terresbrisees.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.data.Activities.Source;
import fr.terresbrisees.data.Workshops.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.StrictJsonParser;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.Item;

/** Loads the workshops, item uses and finds from data files. */
public final class WorkshopLoader extends SimplePreparableReloadListener<Workshops> {
    private static final List<String> KINDS = List.of("workshop", "item_use", "find", "expansion");
    private static volatile Workshops current = Workshops.EMPTY;

    public static Workshops get() {
        return current;
    }

    @Override
    protected Workshops prepare(ResourceManager manager, ProfilerFiller profiler) {
        List<Source> sources = new ArrayList<>();
        for (String kind : KINDS) {
            ContentLoader.load(FileToIdConverter.json(kind), manager, kind, (id, o) -> {
                sources.add(new Source(kind, id, o.toString()));
                return o;
            });
        }
        return parse(sources);
    }

    @Override
    protected void apply(Workshops prepared, ResourceManager manager, ProfilerFiller profiler) {
        current = prepared;
        var buildings = ContentLoader.get().buildings();
        int services = 0;
        for (Workshop w : prepared.workshops().values()) {
            BuildingDefinition d = buildings.get(w.building());
            if (d == null) {
                TerresBrisees.LOGGER.error("Atelier {} : bâtiment inconnu {}", w.id(), w.building());
                continue;
            }
            services += w.services().size();
            for (Service s : w.services()) {
                if (d.level(s.level()) == null) {
                    TerresBrisees.LOGGER.error("Atelier {} : service {} au niveau inconnu {}", w.id(), s.id(), s.level());
                }
                for (var r : s.requires()) {
                    BuildingDefinition o = buildings.get(r.building());
                    if (o == null || o.level(r.level()) == null) {
                        TerresBrisees.LOGGER.error("Atelier {} : prérequis inconnu {} niveau {}", w.id(), r.building(), r.level());
                    }
                }
            }
        }
        TerresBrisees.LOGGER.info("Ateliers chargés : {} atelier(s), {} service(s), {} objet(s) utilisable(s), {} trouvaille(s)",
                prepared.workshops().size(), services, prepared.uses().size(), prepared.finds().size());
        fr.terresbrisees.workshop.WorkshopManager.onReloaded();
    }

    public static Workshops parse(List<Source> sources) {
        List<Workshop> list = new ArrayList<>();
        Map<Item, Use> uses = new HashMap<>();
        List<Find> finds = new ArrayList<>();
        List<Source> valid = new ArrayList<>();
        Expansion expansion = Expansion.EMPTY;
        for (Source s : sources) {
            try {
                JsonObject o = StrictJsonParser.parse(s.json()).getAsJsonObject();
                switch (s.kind()) {
                    case "workshop" -> list.add(workshop(s.id(), o));
                    case "item_use" -> {
                        Use u = use(o);
                        uses.put(u.item(), u);
                    }
                    case "find" -> finds.add(find(s.id(), o));
                    case "expansion" -> expansion = Expansion.parse(o);
                    default -> throw new IllegalArgumentException("type inconnu " + s.kind());
                }
                valid.add(s);
            } catch (RuntimeException ex) {
                TerresBrisees.LOGGER.error("Atelier invalide {} {} : {}", s.kind(), s.id(), ex.getMessage());
            }
        }
        Map<Identifier, Workshop> out = new LinkedHashMap<>();
        list.stream().sorted(Comparator.comparingInt(Workshop::order).thenComparing(Workshop::id)).forEach(w -> out.put(w.id(), w));
        return new Workshops(Collections.unmodifiableMap(out), Map.copyOf(uses), List.copyOf(finds), List.copyOf(valid), expansion);
    }

    private static Identifier opt(JsonObject o, String key) {
        return o.has(key) ? Identifier.parse(GsonHelper.getAsString(o, key)) : null;
    }

    private static Workshop workshop(Identifier id, JsonObject o) {
        Map<String, Double> settings = new HashMap<>();
        if (o.has("settings")) {
            GsonHelper.getAsJsonObject(o, "settings").entrySet().forEach(e -> settings.put(e.getKey(), e.getValue().getAsDouble()));
        }
        Map<String, List<Integer>> tables = new HashMap<>();
        if (o.has("tables")) {
            GsonHelper.getAsJsonObject(o, "tables").entrySet().forEach(e -> {
                List<Integer> t = new ArrayList<>();
                e.getValue().getAsJsonArray().forEach(v -> t.add(v.getAsInt()));
                tables.put(e.getKey(), List.copyOf(t));
            });
        }
        Map<String, Effect> attunements = new HashMap<>();
        if (o.has("attunements")) {
            GsonHelper.getAsJsonObject(o, "attunements").entrySet().forEach(e -> attunements.put(e.getKey(), effect(e.getValue().getAsJsonObject())));
        }
        List<Service> services = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonElement el : GsonHelper.getAsJsonArray(o, "services")) {
            Service s = service(el.getAsJsonObject());
            if (!seen.add(s.id())) {
                throw new IllegalArgumentException("service en double " + s.id());
            }
            services.add(s);
        }
        BlockPos station = null;
        if (o.has("station")) {
            JsonArray a = GsonHelper.getAsJsonArray(o, "station");
            station = new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
        }
        return new Workshop(id, Identifier.parse(GsonHelper.getAsString(o, "building", id.toString())),
                GsonHelper.getAsString(o, "description", ""), ContentLoader.item(GsonHelper.getAsString(o, "icon", "minecraft:crafting_table")),
                GsonHelper.getAsInt(o, "order", 0), station,
                ContentLoader.item(GsonHelper.getAsString(o, "currency", "minecraft:emerald")),
                Map.copyOf(settings), Map.copyOf(tables), Map.copyOf(attunements), List.copyOf(services));
    }

    private static Service service(JsonObject o) {
        Kind kind = ContentLoader.kind(Kind.class, GsonHelper.getAsString(o, "type"));
        List<Loot> loot = new ArrayList<>();
        for (JsonElement el : ContentLoader.array(o, "loot")) {
            JsonObject l = el.getAsJsonObject();
            loot.add(new Loot(ContentLoader.item(GsonHelper.getAsString(l, "item")), Math.max(1, GsonHelper.getAsInt(l, "count", 1)),
                    Math.max(1, GsonHelper.getAsInt(l, "weight", 1))));
        }
        if (kind == Kind.IDENTIFY && loot.isEmpty()) {
            throw new IllegalArgumentException("identification sans résultat");
        }
        var cost = ContentLoader.parseItems(ContentLoader.array(o, "cost"));
        var output = ContentLoader.parseItems(ContentLoader.array(o, "output"));
        if ((kind == Kind.BUY && output.isEmpty()) || (kind == Kind.SELL && cost.isEmpty())) {
            throw new IllegalArgumentException("offre de marché vide");
        }
        if ((kind == Kind.HUNT || kind == Kind.LORE || kind == Kind.EXPANSION) && !o.has("target")) {
            throw new IllegalArgumentException("cible manquante");
        }
        if ((kind == Kind.EXHIBIT || kind == Kind.RETRIEVE || kind == Kind.ATTUNE) && !o.has("target")) {
            throw new IllegalArgumentException("éclat manquant");
        }
        Item icon = o.has("icon") ? ContentLoader.item(GsonHelper.getAsString(o, "icon"))
                : !output.isEmpty() ? output.getFirst().item() : !cost.isEmpty() ? cost.getFirst().item() : net.minecraft.world.item.Items.PAPER;
        return new Service(GsonHelper.getAsString(o, "id"), kind, GsonHelper.getAsString(o, "name"), GsonHelper.getAsString(o, "description", ""),
                icon, Math.max(1, GsonHelper.getAsInt(o, "level", 1)), ContentLoader.requirements(o, "requires"),
                GsonHelper.getAsString(o, "unlock", ""), cost, Math.max(0, GsonHelper.getAsInt(o, "shards", 0)), output, List.copyOf(loot),
                ContentLoader.parseItems(ContentLoader.array(o, "failure")), GsonHelper.getAsDouble(o, "chance", 1),
                Math.max(0, GsonHelper.getAsInt(o, "cooldown_seconds", 0)), opt(o, "faction"), GsonHelper.getAsInt(o, "reputation", 0),
                GsonHelper.getAsInt(o, "min_reputation", 0), effects(o), opt(o, "target"), Math.max(1, GsonHelper.getAsInt(o, "price", 1)),
                Math.max(0, GsonHelper.getAsInt(o, "seconds", 0)), GsonHelper.getAsString(o, "group", ""), GsonHelper.getAsString(o, "season", ""));
    }

    private static List<Effect> effects(JsonObject o) {
        List<Effect> out = new ArrayList<>();
        for (JsonElement el : ContentLoader.array(o, "effects")) {
            out.add(effect(el.getAsJsonObject()));
        }
        return List.copyOf(out);
    }

    private static Effect effect(JsonObject o) {
        Identifier e = Identifier.parse(GsonHelper.getAsString(o, "effect"));
        if (!BuiltInRegistries.MOB_EFFECT.containsKey(e)) {
            throw new IllegalArgumentException("effet inconnu " + e);
        }
        return new Effect(e, Math.max(1, GsonHelper.getAsInt(o, "seconds", 30)), Math.max(0, GsonHelper.getAsInt(o, "amplifier", 0)));
    }

    private static Use use(JsonObject o) {
        return new Use(ContentLoader.item(GsonHelper.getAsString(o, "item")),
                ContentLoader.kind(Power.class, GsonHelper.getAsString(o, "power", "none")), effects(o),
                GsonHelper.getAsDouble(o, "amount", 0), GsonHelper.getAsInt(o, "radius", 8), GsonHelper.getAsInt(o, "cooldown_seconds", 0),
                GsonHelper.getAsString(o, "text", ""), opt(o, "page"), opt(o, "destination"));
    }

    private static Find find(Identifier id, JsonObject o) {
        List<String> targets = new ArrayList<>();
        ContentLoader.array(o, "targets").forEach(t -> targets.add(t.getAsString()));
        List<Identifier> biomes = new ArrayList<>();
        ContentLoader.array(o, "biomes").forEach(t -> biomes.add(Identifier.parse(t.getAsString())));
        return new Find(id, ContentLoader.kind(Trigger.class, GsonHelper.getAsString(o, "type")), List.copyOf(targets), List.copyOf(biomes),
                GsonHelper.getAsDouble(o, "chance", 0.05), ContentLoader.item(GsonHelper.getAsString(o, "item")),
                Math.max(1, GsonHelper.getAsInt(o, "count", 1)),
                o.has("requires") ? ContentLoader.requirement(GsonHelper.getAsJsonObject(o, "requires")) : null);
    }
}
