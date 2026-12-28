package fr.terresbrisees.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.data.Activities.*;
import fr.terresbrisees.data.BuildingDefinition.Requirement;
import fr.terresbrisees.shard.ShardColor;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.StrictJsonParser;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.Item;

/** Loads the side activities from data files. */
public final class ActivityLoader extends SimplePreparableReloadListener<Activities> {
    private static final List<String> KINDS = List.of("faction", "profession", "classe", "contract", "optional_boss");
    private static volatile Activities current = Activities.EMPTY;

    public static Activities get() {
        return current;
    }

    @Override
    protected Activities prepare(ResourceManager manager, ProfilerFiller profiler) {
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
    protected void apply(Activities prepared, ResourceManager manager, ProfilerFiller profiler) {
        current = prepared;
        var buildings = ContentLoader.get().buildings();
        prepared.factions().values().forEach(f -> {
            check(f.id(), f.requires(), buildings);
            if (!buildings.containsKey(f.npc().building())) {
                TerresBrisees.LOGGER.error("Faction {} : bâtiment du PNJ inconnu {}", f.id(), f.npc().building());
            }
        });
        prepared.vocations().values().forEach(v -> check(v.id(),
                List.of(new Requirement(v.building(), v.levels().getLast().building())), buildings));
        prepared.contracts().values().forEach(c -> check(c.id(), c.requires(), buildings));
        prepared.bosses().values().forEach(b -> check(b.id(), b.requires(), buildings));
        long classes = prepared.vocations().values().stream().filter(v -> v.family() == Family.CLASSE).count();
        TerresBrisees.LOGGER.info("Activités chargées : {} faction(s), {} métier(s), {} classe(s), {} contrat(s) de chasse, {} boss optionnel(s)",
                prepared.factions().size(), prepared.vocations().size() - classes, classes, prepared.contracts().size(), prepared.bosses().size());
        fr.terresbrisees.activity.ActivityManager.onReloaded();
    }

    private static void check(Identifier id, List<Requirement> reqs, Map<Identifier, BuildingDefinition> buildings) {
        for (Requirement r : reqs) {
            BuildingDefinition d = buildings.get(r.building());
            if (d == null || d.level(r.level()) == null) {
                TerresBrisees.LOGGER.error("Activité {} : prérequis inconnu {} niveau {}", id, r.building(), r.level());
            }
        }
    }

    /** Rebuilds the definitions on the client from the JSON the server sent. */
    public static Activities parse(List<Source> sources, ResourceManager rm) {
        List<Faction> factions = new ArrayList<>();
        List<Vocation> vocations = new ArrayList<>();
        List<Contract> contracts = new ArrayList<>();
        List<OptionalBoss> bosses = new ArrayList<>();
        List<Source> valid = new ArrayList<>();
        for (Source s : sources) {
            try {
                JsonObject o = StrictJsonParser.parse(s.json()).getAsJsonObject();
                switch (s.kind()) {
                    case "faction" -> factions.add(faction(s.id(), o));
                    case "profession" -> vocations.add(vocation(s.id(), Family.METIER, o));
                    case "classe" -> vocations.add(vocation(s.id(), Family.CLASSE, o));
                    case "contract" -> contracts.add(contract(s.id(), o));
                    case "optional_boss" -> bosses.add(boss(s.id(), o, rm));
                    default -> throw new IllegalArgumentException("type inconnu " + s.kind());
                }
                valid.add(s);
            } catch (RuntimeException ex) {
                TerresBrisees.LOGGER.error("Activité invalide {} {} : {}", s.kind(), s.id(), ex.getMessage());
            }
        }
        Map<Identifier, Faction> f = index(factions, Faction::id, Faction::order);
        for (Contract c : contracts) {
            if (c.faction() != null && !f.containsKey(c.faction())) {
                TerresBrisees.LOGGER.error("Contrat {} : faction inconnue {}", c.id(), c.faction());
            }
        }
        for (OptionalBoss b : bosses) {
            if (b.faction() != null && !f.containsKey(b.faction())) {
                TerresBrisees.LOGGER.error("Boss optionnel {} : faction inconnue {}", b.id(), b.faction());
            }
        }
        return new Activities(f, index(vocations, Vocation::id, Vocation::order), index(contracts, Contract::id, Contract::order),
                index(bosses, OptionalBoss::id, OptionalBoss::order), List.copyOf(valid));
    }

    private static <T> Map<Identifier, T> index(List<T> list, java.util.function.Function<T, Identifier> id, ToIntFunction<T> order) {
        Map<Identifier, T> out = new LinkedHashMap<>();
        list.stream().sorted(Comparator.comparingInt(order).thenComparing(id)).forEach(t -> out.put(id.apply(t), t));
        return Collections.unmodifiableMap(out);
    }

    private static Item icon(JsonObject o) {
        return ContentLoader.item(GsonHelper.getAsString(o, "icon", "minecraft:paper"));
    }

    private static int order(JsonObject o) {
        return GsonHelper.getAsInt(o, "order", 0);
    }

    private static List<Requirement> requires(JsonObject o) {
        return ContentLoader.requirements(o, "requires");
    }

    private static List<BuildingDefinition.Cost> items(JsonObject o, String key) {
        return ContentLoader.parseItems(ContentLoader.array(o, key));
    }

    private static Identifier factionRef(JsonObject o) {
        return o.has("faction") ? Identifier.parse(GsonHelper.getAsString(o, "faction")) : null;
    }

    private static Faction faction(Identifier id, JsonObject o) {
        JsonObject n = GsonHelper.getAsJsonObject(o, "npc");
        Npc npc = new Npc(GsonHelper.getAsString(n, "name"), Identifier.parse(GsonHelper.getAsString(n, "building")),
                Identifier.parse(GsonHelper.getAsString(n, "profession", "minecraft:none")), GsonHelper.getAsInt(n, "offset", 0));
        List<Rank> ranks = new ArrayList<>();
        for (JsonElement e : GsonHelper.getAsJsonArray(o, "ranks")) {
            JsonObject r = e.getAsJsonObject();
            ranks.add(new Rank(GsonHelper.getAsInt(r, "reputation"), GsonHelper.getAsString(r, "name")));
        }
        ranks.sort(Comparator.comparingInt(Rank::reputation));
        if (ranks.isEmpty() || ranks.getFirst().reputation() > 0) {
            throw new IllegalArgumentException("le premier rang doit commencer à 0");
        }
        List<Request> requests = new ArrayList<>();
        for (JsonElement e : GsonHelper.getAsJsonArray(o, "requests")) {
            JsonObject r = e.getAsJsonObject();
            Request q = new Request(GsonHelper.getAsString(r, "name"), GsonHelper.getAsInt(r, "reputation", 0), items(r, "items"),
                    GsonHelper.getAsInt(r, "gain"), items(r, "reward"));
            if (q.items().isEmpty() || q.gain() <= 0) {
                throw new IllegalArgumentException("requête sans objet ou sans gain");
            }
            requests.add(q);
        }
        if (requests.stream().noneMatch(q -> q.reputation() <= 0)) {
            throw new IllegalArgumentException("aucune requête accessible dès le départ");
        }
        List<Trade> trades = new ArrayList<>();
        for (JsonElement e : ContentLoader.array(o, "trades")) {
            JsonObject t = e.getAsJsonObject();
            Trade tr = new Trade(GsonHelper.getAsInt(t, "reputation", 0), items(t, "cost"), items(t, "reward"));
            if (tr.reward().isEmpty()) {
                throw new IllegalArgumentException("échange sans récompense");
            }
            trades.add(tr);
        }
        return new Faction(id, GsonHelper.getAsString(o, "name"), GsonHelper.getAsString(o, "description", ""), icon(o), order(o),
                requires(o), npc, List.copyOf(ranks), List.copyOf(requests), List.copyOf(trades));
    }

    private static Vocation vocation(Identifier id, Family family, JsonObject o) {
        List<XpSource> sources = new ArrayList<>();
        for (JsonElement e : GsonHelper.getAsJsonArray(o, "sources")) {
            JsonObject s = e.getAsJsonObject();
            SourceKind kind = ContentLoader.kind(SourceKind.class, GsonHelper.getAsString(s, "type"));
            List<String> targets = new ArrayList<>();
            for (JsonElement t : ContentLoader.array(s, "targets")) {
                String v = t.getAsString();
                if (v.startsWith("#")) {
                    Identifier.parse(v.substring(1));
                } else {
                    switch (kind) {
                        case BREAK -> ShardParser.block(v);
                        case KILL, MELEE_KILL, RANGED_KILL, SHIELD_KILL, ARCANE_KILL, FAMILIAR_KILL, SHIELD, BREED, TAME -> ContentLoader.entity(v);
                        default -> ContentLoader.item(v);
                    }
                }
                targets.add(v);
            }
            int xp = GsonHelper.getAsInt(s, "xp");
            if (xp <= 0) {
                throw new IllegalArgumentException("expérience invalide");
            }
            sources.add(new XpSource(kind, List.copyOf(targets), xp, GsonHelper.getAsBoolean(s, "mature", false),
                    GsonHelper.getAsBoolean(s, "ignore_same_drop", false)));
        }
        List<VocationLevel> levels = new ArrayList<>();
        for (JsonElement e : GsonHelper.getAsJsonArray(o, "levels")) {
            JsonObject l = e.getAsJsonObject();
            Identifier effect = null;
            if (l.has("effect")) {
                effect = Identifier.parse(GsonHelper.getAsString(l, "effect"));
                if (!BuiltInRegistries.MOB_EFFECT.containsKey(effect)) {
                    throw new IllegalArgumentException("effet inconnu " + effect);
                }
            }
            levels.add(new VocationLevel(GsonHelper.getAsInt(l, "xp"), Math.clamp(GsonHelper.getAsDouble(l, "bonus", 0), 0, 1), effect,
                    Math.max(0, GsonHelper.getAsInt(l, "amplifier", 0)), items(l, "reward"), Math.max(0, GsonHelper.getAsInt(l, "building", 0))));
        }
        levels.sort(Comparator.comparingInt(VocationLevel::xp));
        if (sources.isEmpty() || levels.size() < 2 || levels.getFirst().xp() != 0 || levels.getFirst().building() != 0) {
            throw new IllegalArgumentException("il faut une source et au moins deux rangs, le premier à 0 et sans bâtiment");
        }
        return new Vocation(id, family, GsonHelper.getAsString(o, "name"), GsonHelper.getAsString(o, "description", ""), icon(o), order(o),
                Identifier.parse(GsonHelper.getAsString(o, "building")),
                ContentLoader.kind(Bonus.class, GsonHelper.getAsString(o, "bonus", "drops")), List.copyOf(sources), List.copyOf(levels),
                vocationQuest(GsonHelper.getAsJsonObject(o, "quest")));
    }

    private static VocationQuest vocationQuest(JsonObject o) {
        List<Goal> goals = new ArrayList<>();
        for (JsonElement e : GsonHelper.getAsJsonArray(o, "objectives")) {
            JsonObject g = e.getAsJsonObject();
            GoalKind kind = ContentLoader.kind(GoalKind.class, GsonHelper.getAsString(g, "type"));
            String target = GsonHelper.getAsString(g, kind == GoalKind.KILL ? "entity" : "item");
            if (kind == GoalKind.KILL) {
                ContentLoader.entity(target);
            } else {
                ContentLoader.item(target);
            }
            int count = GsonHelper.getAsInt(g, "count");
            if (count <= 0) {
                throw new IllegalArgumentException("quantité invalide");
            }
            goals.add(new Goal(kind, target, count));
        }
        if (goals.isEmpty()) {
            throw new IllegalArgumentException("quête de vocation sans objectif");
        }
        return new VocationQuest(List.copyOf(goals), items(o, "reward"));
    }

    private static Contract contract(Identifier id, JsonObject o) {
        int count = GsonHelper.getAsInt(o, "count");
        var reward = items(o, "reward");
        if (count <= 0 || reward.isEmpty()) {
            throw new IllegalArgumentException("contrat sans cible ou sans récompense");
        }
        return new Contract(id, GsonHelper.getAsString(o, "name"), GsonHelper.getAsString(o, "description", ""), order(o), requires(o),
                ContentLoader.entity(GsonHelper.getAsString(o, "target")), count, reward,
                Math.max(0, GsonHelper.getAsInt(o, "cooldown_seconds", 0)), factionRef(o), GsonHelper.getAsInt(o, "reputation", 0));
    }

    private static OptionalBoss boss(Identifier id, JsonObject o, ResourceManager rm) {
        ShardDefinition.Boss b = ShardParser.boss(GsonHelper.getAsJsonObject(o, "boss"), rm);
        if (b.lootTable() == null) {
            throw new IllegalArgumentException("boss sans table de butin");
        }
        var dimension = ResourceKey.create(Registries.DIMENSION,
                Identifier.parse(GsonHelper.getAsString(o, "dimension", "minecraft:overworld")));
        ShardColor color = ShardColor.byId(GsonHelper.getAsString(o, "color", "rouge"));
        ShardDefinition def = new ShardDefinition(id, color, dimension, id, id, new ShardDefinition.Compass(false, null),
                new ShardDefinition.Dungeon(id, "", 0, 0, 0, BlockPos.ZERO, BlockPos.ZERO, List.of(), List.of(), List.of(), 0,
                        ShardDefinition.Placement.DEFAULT), b);
        return new OptionalBoss(id, GsonHelper.getAsString(o, "description", ""), icon(o), order(o), requires(o), dimension,
                items(o, "offering"), Math.max(0, GsonHelper.getAsInt(o, "cooldown_seconds", 0)),
                Math.max(0, GsonHelper.getAsInt(o, "village_distance", 48)), factionRef(o), GsonHelper.getAsInt(o, "reputation", 0),
                items(o, "loot_preview"), def);
    }
}
