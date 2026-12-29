package fr.terresbrisees.completion;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.activity.ActivityState;
import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.building.WorldState;
import fr.terresbrisees.data.Activities;
import fr.terresbrisees.data.ActivityLoader;
import fr.terresbrisees.data.BuildingDefinition;
import fr.terresbrisees.data.Completion.Achievement;
import fr.terresbrisees.data.Completion.Collection;
import fr.terresbrisees.data.Completion.Entry;
import fr.terresbrisees.data.Completion.Kind;
import fr.terresbrisees.data.CompletionLoader;
import fr.terresbrisees.data.ContentLoader;
import fr.terresbrisees.data.Expansion;
import fr.terresbrisees.data.ShardDefinition;
import fr.terresbrisees.data.WorkshopLoader;
import fr.terresbrisees.data.Workshops;
import fr.terresbrisees.expansion.ExpansionManager;
import fr.terresbrisees.expansion.ExpansionState;
import fr.terresbrisees.progression.ProgressState;
import fr.terresbrisees.shard.ShardCompassItem;
import fr.terresbrisees.wildlife.WildMob;
import fr.terresbrisees.workshop.WorkshopManager;
import fr.terresbrisees.workshop.WorkshopState;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Measures behind the {@code progress} achievements and the discoveries they rely on. */
public final class AchievementProgress {
    private static final Set<String> MEASURES = Set.of("buildings", "storage", "discoveries", "discovered", "services", "trades",
            "known", "workshops", "structures", "shard_wins", "boss_wins", "milestones", "familiar_level", "fed",
            "fish", "class_rank", "rank", "vocations", "ranked", "mastery", "mastery_all", "factions", "contracts", "gallery",
            "trophies", "donations", "quests");
    /** The two buildings that are not secondary. */
    private static final Set<Identifier> MAIN = Set.of(TerresBrisees.id("mairie"), TerresBrisees.id("coeur"));

    private static Object indexed;
    private static Map<Item, String> watched = Map.of();

    private AchievementProgress() {}

    public static boolean known(String measure) {
        return MEASURES.contains(measure);
    }

    // ------------------------------------------------------------------ recording

    public static void discover(String group, Object member) {
        WorldState w = BuildingManager.state();
        if (w != null && w.completion.discoveries.add(group + "|" + member)) {
            w.setDirty();
        }
    }

    public static boolean discovered(String group, Object member) {
        WorldState w = BuildingManager.state();
        return w != null && w.completion.discoveries.contains(group + "|" + member);
    }

    public static int discoveredCount(String group) {
        WorldState w = BuildingManager.state();
        return w == null ? 0 : (int) w.completion.discoveries.stream().filter(k -> k.startsWith(group + "|")).count();
    }

    public static void count(String counter) {
        WorldState w = BuildingManager.state();
        if (w != null) {
            w.workshops.counters.merge(counter, 1, Integer::sum);
            w.setDirty();
        }
    }

    /** Keeps the best value reached. */
    public static void best(String counter, int value) {
        WorldState w = BuildingManager.state();
        if (w != null && value > w.workshops.counters.getOrDefault(counter, 0)) {
            w.workshops.counters.put(counter, value);
            w.setDirty();
        }
    }

    /** Vanilla monsters and the hostile creatures of the mod. */
    public static boolean hostile(LivingEntity e) {
        return e instanceof Enemy || e instanceof WildMob m && m.species() != null && m.species().hostile();
    }

    static void killed(LivingEntity e, Identifier type) {
        if (e instanceof WildMob m && m.species() != null && m.species().hostile()) {
            discover("vaincu", type);
            count("s_creatures");
        }
    }

    /** A shard guardian or an optional boss fell: credit players fighting beside a familiar. */
    public static void bossDefeated(ServerLevel level, LivingEntity boss) {
        for (ServerPlayer p : level.players()) {
            if (!p.isSpectator() && p.isAlive() && (p == boss.getKillCredit() || p.distanceTo(boss) <= 48)
                    && ExpansionManager.familiarOut(p)) {
                count("s_compagnon");
                return;
            }
        }
    }

    private static Map<Item, String> watched() {
        var defs = CompletionLoader.get();
        if (indexed != defs) {
            Map<Item, String> map = new HashMap<>();
            for (Achievement a : defs.achievements().values()) {
                if (a.kind() != Kind.PROGRESS || !a.target().equals("discoveries")) {
                    continue;
                }
                for (String t : a.targets()) {
                    if (t.startsWith("objet|")) {
                        Identifier id = Identifier.tryParse(t.substring(6));
                        if (id != null) {
                            BuiltInRegistries.ITEM.getOptional(id).ifPresent(i -> map.put(i, t));
                        }
                    }
                }
            }
            watched = map;
            indexed = defs;
        }
        return watched;
    }

    static void observe(ServerPlayer p) {
        WorldState w = BuildingManager.state();
        ServerLevel level = p.level();
        Identifier dim = level.dimension().identifier();
        discover("monde", dim);
        level.getBiome(p.blockPosition()).unwrapKey().map(k -> k.identifier())
                .filter(b -> b.getNamespace().equals(TerresBrisees.MOD_ID)).ifPresent(b -> discover("biome", b));
        for (WildMob m : level.getEntitiesOfClass(WildMob.class, p.getBoundingBox().inflate(8),
                m -> m.isAlive() && m.species() != null && !m.species().hostile() && m.distanceTo(p) <= 8)) {
            discover("approche", BuiltInRegistries.ENTITY_TYPE.getKey(m.getType()));
        }
        ExpansionState.Player fam = w.expansion.players.get(p.getUUID());
        if (fam != null && !fam.active.isEmpty() && level.dimension() != Level.OVERWORLD && ExpansionManager.familiarOut(p)) {
            discover("guide_" + fam.active, dim);
        }
        Map<Item, String> items = watched();
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (st.isEmpty()) {
                continue;
            }
            String key = items.get(st.getItem());
            if (key != null && w.completion.discoveries.add(key)) {
                w.setDirty();
            }
            if (st.getItem() instanceof ShardCompassItem) {
                best("s_boussole", WorkshopManager.compassTier(st));
            }
        }
    }

    // ------------------------------------------------------------------ measures

    private static <T> int howMany(java.util.Collection<T> all, Predicate<T> test) {
        int n = 0;
        for (T t : all) {
            if (test.test(t)) {
                n++;
            }
        }
        return n;
    }

    private static int highest(WorldState w, ToIntFunction<ActivityState.Player> f) {
        int best = 0;
        for (ActivityState.Player p : w.activities.players.values()) {
            best = Math.max(best, f.applyAsInt(p));
        }
        return best;
    }

    private static int rank(ActivityState.Player p, Activities.Vocation v) {
        return p.vocations.contains(v.id()) || p.xp.containsKey(v.id()) ? v.level(p.xp(v.id())) : 0;
    }

    private static int rank(WorldState w, Activities.Vocation v) {
        return highest(w, p -> rank(p, v));
    }

    private static boolean mastered(WorldState w, Activities.Vocation v) {
        return rank(w, v) >= v.levels().size();
    }

    private static int maxLevel(BuildingDefinition b) {
        return b.levels().getLast().level();
    }

    private static boolean questDone(WorldState w, String id) {
        Identifier q = Identifier.tryParse(id);
        ProgressState.Quest st = q == null ? null : w.progress.quests.get(q);
        return st != null && st.status == ProgressState.Status.DONE;
    }

    private static boolean serviceDone(WorldState w, String key) {
        for (WorkshopState.Player p : w.workshops.players.values()) {
            if (p.done.getOrDefault(key, 0) > 0) {
                return true;
            }
        }
        return false;
    }

    /** Worlds played before discoveries were recorded get credit for what their shards and milestones prove. */
    private static boolean seen(WorldState w, String key) {
        if (w.completion.discoveries.contains(key)) {
            return true;
        }
        int bar = key.indexOf('|');
        if (bar < 0) {
            return false;
        }
        String group = key.substring(0, bar), member = key.substring(bar + 1);
        if (group.equals("monde")) {
            if (member.startsWith(TerresBrisees.MOD_ID + ":")
                    && w.expansion.milestones.contains("relais_" + member.substring(TerresBrisees.MOD_ID.length() + 1))) {
                return true;
            }
            var f = CompletionLoader.get().finale();
            if (f != null && f.dimension().identifier().toString().equals(member) && w.completion.finale == CompletionState.Finale.DONE) {
                return true;
            }
        } else if (!group.equals("biome")) {
            return false;
        }
        for (Identifier id : w.shards.obtained) {
            ShardDefinition d = ContentLoader.get().shards().get(id);
            if (d != null && member.equals((group.equals("monde") ? d.dimension().identifier() : d.biome()).toString())) {
                return true;
            }
        }
        return false;
    }

    private static int familiarLevel(WorldState w) {
        int best = 0;
        for (ExpansionState.Player p : w.expansion.players.values()) {
            for (ExpansionState.Familiar f : p.familiars.values()) {
                best = Math.max(best, f.level);
            }
        }
        return best;
    }

    private static boolean complete(WorldState w, Collection c) {
        return c.entries().stream().allMatch(e -> w.completion.donations.contains(e.key(c.id())));
    }

    static int value(WorldState w, Achievement a) {
        List<String> list = a.targets();
        int min = a.threshold();
        Activities acts = ActivityLoader.get();
        Expansion x = WorkshopLoader.get().expansion();
        var content = ContentLoader.get();
        return switch (a.target()) {
            case "buildings" -> howMany(content.buildings().keySet(), b -> !MAIN.contains(b) && BuildingManager.levelOf(b) >= min);
            case "storage" -> w.storage.used();
            case "discoveries" -> howMany(list, k -> seen(w, k));
            case "discovered" -> list.stream().mapToInt(AchievementProgress::discoveredCount).sum();
            case "services" -> howMany(list, k -> serviceDone(w, k));
            case "trades" -> w.workshops.counters.getOrDefault("buy", 0) + w.workshops.counters.getOrDefault("sell", 0);
            case "known" -> {
                Set<String> all = new HashSet<>();
                w.workshops.players.values().forEach(p -> all.addAll(p.known));
                int n = 0;
                for (Workshops.Workshop ws : WorkshopLoader.get().workshops().values()) {
                    n += howMany(ws.services(), s -> s.kind() == Workshops.Kind.LEARN && all.contains(s.key(ws.id())));
                }
                yield n;
            }
            case "workshops" -> howMany(WorkshopLoader.get().workshops().keySet(),
                    id -> w.workshops.counters.getOrDefault("atelier_" + id.getPath(), 0) > 0);
            case "structures" -> w.expansion.structures.size();
            case "shard_wins" -> w.shards.victories.values().stream().max(Integer::compare).orElse(0);
            case "boss_wins" -> howMany(acts.bosses().keySet(), id -> w.activities.victories.getOrDefault(id, 0) >= min);
            case "milestones" -> howMany(list, w.expansion.milestones::contains);
            case "familiar_level" -> familiarLevel(w);
            // A familiar at its last level takes no more treats, so reaching that level also counts.
            case "fed" -> familiarLevel(w) >= x.maxLevel() ? a.count() : w.workshops.counters.getOrDefault("x_friandise", 0);
            case "fish" -> (int) w.expansion.plots.stream().map(p -> p.stock).filter(s -> x.fish(s) != null).distinct().count();
            case "class_rank" -> acts.vocations().values().stream().filter(v -> v.family() == Activities.Family.CLASSE)
                    .mapToInt(v -> rank(w, v)).max().orElse(0);
            case "rank" -> acts.vocations().values().stream().mapToInt(v -> rank(w, v)).max().orElse(0);
            case "vocations" -> highest(w, p -> howMany(acts.vocations().keySet(), p.vocations::contains));
            case "ranked" -> highest(w, p -> howMany(acts.vocations().values(), v -> rank(p, v) >= min));
            case "mastery" -> {
                Activities.Vocation v = list.isEmpty() ? null : acts.vocations().get(Identifier.tryParse(list.getFirst()));
                yield v == null ? 0 : mastered(w, v) ? a.count() : Math.min(rank(w, v), a.count() - 1);
            }
            case "mastery_all" -> {
                int total = content.buildings().size() + acts.vocations().size();
                int n = howMany(content.buildings().values(), b -> BuildingManager.levelOf(b.id()) >= maxLevel(b))
                        + howMany(acts.vocations().values(), v -> mastered(w, v));
                yield total == 0 ? 0 : n == total ? a.count() : Math.min(n, a.count() - 1);
            }
            case "factions" -> highest(w, p -> howMany(acts.factions().keySet(), f -> p.reputation(f) >= min));
            case "contracts" -> highest(w, p -> howMany(acts.contracts().keySet(), c -> p.contractsDone.getOrDefault(c, 0) > 0));
            case "gallery" -> howMany(CompletionLoader.get().collections().values(), c -> c.wing() == 0 && complete(w, c));
            case "trophies" -> {
                Set<Item> given = new HashSet<>();
                for (Collection c : CompletionLoader.get().collections().values()) {
                    if (c.wing() == 0) {
                        continue;
                    }
                    for (Entry e : c.entries()) {
                        Identifier id = BuiltInRegistries.ITEM.getKey(e.item());
                        if (id.getNamespace().equals(TerresBrisees.MOD_ID) && id.getPath().startsWith("trophee_")
                                && w.completion.donations.contains(e.key(c.id()))) {
                            given.add(e.item());
                        }
                    }
                }
                yield given.size();
            }
            case "donations" -> {
                int n = 0;
                for (Collection c : CompletionLoader.get().collections().values()) {
                    n += howMany(c.entries(), e -> w.completion.donations.contains(e.key(c.id())));
                }
                yield n;
            }
            case "quests" -> howMany(list, q -> questDone(w, q));
            default -> 0;
        };
    }
}
