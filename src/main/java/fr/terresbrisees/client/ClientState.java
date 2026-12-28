package fr.terresbrisees.client;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.data.BuildingDefinition;
import fr.terresbrisees.data.ContentLoader;
import fr.terresbrisees.network.Payloads;
import java.util.LinkedHashMap;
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

    public static void setContent(ContentLoader.Content c) {
        content = c;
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
        BuildingDefinition.Level first = d.first();
        return first.unlockedAtStart() || (first.unlock() != null && met(first.unlock()));
    }

    public static void clear() {
        content = ContentLoader.Content.EMPTY;
        SITES.clear();
        storage = new Payloads.StorageView(0, 0, List.of());
        refunds = List.of();
        revision++;
    }
}
