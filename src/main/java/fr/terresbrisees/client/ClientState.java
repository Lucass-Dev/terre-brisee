package fr.terresbrisees.client;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.data.BuildingDefinition;
import fr.terresbrisees.data.ContentLoader;
import fr.terresbrisees.network.Payloads;
import fr.terresbrisees.data.Schematic;
import fr.terresbrisees.progression.ProgressState;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Set;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** What the server last told this client. */
public final class ClientState {
    public static ContentLoader.Content content = ContentLoader.Content.EMPTY;
    public static final Map<Identifier, Payloads.SiteView> SITES = new LinkedHashMap<>();
    public static Payloads.StorageView storage = new Payloads.StorageView(0, 0, List.of());
    public static List<Payloads.RefundView> refunds = List.of();
    public static int revision;

    private ClientState() {}

    public static Payloads.Progress progress = new Payloads.Progress(List.of(), List.of(), List.of(), List.of(), Map.of(), Map.of());
    public static long progressTime;
    private static final Set<String> REQUESTED = new HashSet<>();
    private static final ArrayDeque<BuildingDefinition.Level> LOADED = new ArrayDeque<>();

    public static void setContent(ContentLoader.Content c) {
        content = c;
        REQUESTED.clear();
        LOADED.clear();
        revision++;
    }

    public static void apply(Payloads.Sites payload) {
        if (payload.full()) {
            SITES.clear();
        }
        for (Identifier id : payload.removed()) {
            SITES.remove(id);
        }
        for (Payloads.SiteView s : payload.sites()) {
            Payloads.SiteView old = SITES.put(s.building(), s);
            if (old == null || old.completed() != s.completed() || old.unlocked() != s.unlocked()
                    || old.level() != s.level() || !old.origin().equals(s.origin())) {
                TerresBrisees.LOGGER.info("Client : {} niveau {} {} ({}/{} blocs, {} matériau(x) restant(s))", s.building(),
                        s.level(),
                        s.completed() ? (s.unlocked() ? "terminé et déverrouillé" : "terminé et verrouillé") : "en chantier",
                        s.done(), s.total(), s.remaining().size());
            }
        }
        revision++;
    }

    public static void setStorage(Payloads.StorageView view) {
        storage = view;
        String text = view.entries().stream()
                .map(e -> e.category() + "/" + BuiltInRegistries.ITEM.getKey(e.stack().template().getItem()).getPath() + " x" + e.stack().count())
                .collect(java.util.stream.Collectors.joining(", "));
        TerresBrisees.LOGGER.info("Client : salle des coffres {}/{} piles [{}]", view.used(), view.capacity(), text);
    }

    public static void setRefunds(List<Payloads.RefundView> list) {
        refunds = list;
        TerresBrisees.LOGGER.info("Client : {} lot(s) de ressources à récupérer", list.size());
    }

    public static BuildingDefinition building(Identifier id) {
        return content.buildings().get(id);
    }

    /** The plan a placed building follows. */
    public static BuildingDefinition plan(Identifier id) {
        BuildingDefinition d = building(id);
        Payloads.SiteView s = SITES.get(id);
        return d == null || s == null ? d : d.plan(!s.legacy());
    }

    private static boolean legacy(BuildingDefinition d) {
        BuildingDefinition current = building(d.id());
        return current != null && current.designed() && !d.designed();
    }

    private static String requestKey(Identifier id, int level, boolean legacy) {
        return ProgressState.key(id, level) + (legacy ? "/ancien" : "");
    }

    public static Component name(Identifier id) {
        BuildingDefinition d = building(id);
        return d == null ? Component.literal(id.toString()) : Component.translatable(d.name());
    }

    public static int levelOf(Identifier id) {
        Payloads.SiteView s = SITES.get(id);
        return s == null ? 0 : s.effectiveLevel();
    }

    public static boolean met(BuildingDefinition.Requirement r) {
        return levelOf(r.building()) >= r.level();
    }

    public static boolean available(BuildingDefinition d) {
        return unlocked(d, d.first());
    }

    public static boolean unlocked(BuildingDefinition d, BuildingDefinition.Level lv) {
        return switch (lv.unlock().kind()) {
            case START -> true;
            case NONE -> lv != d.first();
            case BUILDING -> met(lv.unlock().building());
            case QUEST, ACTION -> progress.schematics().contains(ProgressState.key(d.id(), lv.level()));
        };
    }

    /** The level's schematic, requesting it from the server when it is not here yet. */
    public static Schematic schematic(BuildingDefinition d, BuildingDefinition.Level lv) {
        Schematic s = lv.schematic();
        if (s == null && REQUESTED.add(requestKey(d.id(), lv.level(), legacy(d)))) {
            ClientPacketDistributor.sendToServer(new Payloads.RequestSchematic(d.id(), lv.level(), legacy(d)));
        }
        return s;
    }

    public static void setSchematic(Payloads.SchematicData data) {
        BuildingDefinition d = building(data.building());
        d = d == null ? null : d.plan(!data.legacy());
        BuildingDefinition.Level lv = d == null ? null : d.level(data.level());
        if (lv == null) {
            return;
        }
        lv.ref().set(data.schematic());
        LOADED.addLast(lv);
        while (LOADED.size() > 12) {
            BuildingDefinition.Level old = LOADED.removeFirst();
            old.ref().drop();
            for (BuildingDefinition b : content.buildings().values()) {
                if (b.level(old.level()) == old) {
                    REQUESTED.remove(requestKey(b.id(), old.level(), false));
                } else if (b.plan(false).level(old.level()) == old) {
                    REQUESTED.remove(requestKey(b.id(), old.level(), true));
                }
            }
        }
        revision++;
    }

    public static void setProgress(Payloads.Progress p) {
        progress = p;
        progressTime = System.currentTimeMillis();
        revision++;
    }

    public static Payloads.QuestView quest(Identifier id) {
        for (Payloads.QuestView q : progress.quests()) {
            if (q.id().equals(id)) {
                return q;
            }
        }
        return null;
    }

    public static boolean progressionOpen() {
        var pr = content.progression();
        return pr != null && met(pr.unlock());
    }

    public static fr.terresbrisees.data.Activities activities = fr.terresbrisees.data.Activities.EMPTY;
    public static Payloads.ActivityView activity = Payloads.ActivityView.EMPTY;
    public static long activityTime;

    public static void setActivities(Payloads.ActivityContent c) {
        activities = fr.terresbrisees.data.ActivityLoader.parse(c.sources(), null);
        revision++;
    }

    public static void setActivity(Payloads.ActivityView v) {
        activity = v;
        activityTime = System.currentTimeMillis();
        revision++;
    }

    public static int cooldown(Map<Identifier, Integer> cooldowns, Identifier id) {
        int left = cooldowns.getOrDefault(id, 0);
        return left <= 0 ? 0 : (int) Math.max(0, left - (System.currentTimeMillis() - activityTime) / 1000);
    }

    public static fr.terresbrisees.data.Completion completion = fr.terresbrisees.data.Completion.EMPTY;
    public static Payloads.CompletionView completed = Payloads.CompletionView.EMPTY;

    public static void setCompletion(Payloads.CompletionContent c) {
        completion = fr.terresbrisees.data.CompletionLoader.parse(c.sources(), null);
        revision++;
    }

    public static void setCompleted(Payloads.CompletionView v) {
        completed = v;
        revision++;
    }

    public static fr.terresbrisees.data.Workshops workshops = fr.terresbrisees.data.Workshops.EMPTY;
    public static Payloads.WorkshopView workshop = Payloads.WorkshopView.EMPTY;
    public static long workshopTime;
    public static final Map<Identifier, Component> RESULTS = new HashMap<>();

    public static void setWorkshops(Payloads.WorkshopContent c) {
        workshops = fr.terresbrisees.data.WorkshopLoader.parse(c.sources());
        revision++;
    }

    public static void setWorkshop(Payloads.WorkshopView v) {
        workshop = v;
        workshopTime = System.currentTimeMillis();
        revision++;
    }

    public static int workshopLeft(int seconds) {
        return seconds <= 0 ? 0 : (int) Math.max(0, seconds - (System.currentTimeMillis() - workshopTime) / 1000);
    }

    public static fr.terresbrisees.data.Workshops.Workshop workshopOf(Identifier building) {
        for (var w : workshops.workshops().values()) {
            if (w.building().equals(building)) {
                return w;
            }
        }
        return null;
    }

    public static void clear() {
        workshops = fr.terresbrisees.data.Workshops.EMPTY;
        workshop = Payloads.WorkshopView.EMPTY;
        RESULTS.clear();
        completion = fr.terresbrisees.data.Completion.EMPTY;
        completed = Payloads.CompletionView.EMPTY;
        activities = fr.terresbrisees.data.Activities.EMPTY;
        activity = Payloads.ActivityView.EMPTY;
        content = ContentLoader.Content.EMPTY;
        SITES.clear();
        storage = new Payloads.StorageView(0, 0, List.of());
        refunds = List.of();
        progress = new Payloads.Progress(List.of(), List.of(), List.of(), List.of(), Map.of(), Map.of());
        REQUESTED.clear();
        LOADED.clear();
        revision++;
    }
}
