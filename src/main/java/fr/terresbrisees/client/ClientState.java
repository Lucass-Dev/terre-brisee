package fr.terresbrisees.client;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.data.BuildingDefinition;
import fr.terresbrisees.data.ContentLoader;
import fr.terresbrisees.network.Payloads;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.resources.Identifier;

/** What the server last told this client. */
public final class ClientState {
    public static ContentLoader.Content content = ContentLoader.Content.EMPTY;
    public static final Map<Identifier, Payloads.SiteView> SITES = new LinkedHashMap<>();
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
                    || !old.origin().equals(s.origin())) {
                TerresBrisees.LOGGER.info("Client : {} {} ({}/{} blocs, {} matériau(x) restant(s))", s.building(),
                        s.completed() ? (s.unlocked() ? "terminé et déverrouillé" : "terminé et verrouillé") : "en chantier",
                        s.done(), s.total(), s.remaining().size());
            }
        }
        revision++;
    }

    public static BuildingDefinition building(Identifier id) {
        return content.buildings().get(id);
    }

    public static void clear() {
        content = ContentLoader.Content.EMPTY;
        SITES.clear();
        revision++;
    }
}
