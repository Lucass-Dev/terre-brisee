package fr.terresbrisees.building;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import fr.terresbrisees.TerresBrisees;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Shared server state, saved with the world. */
public final class WorldState extends SavedData {
    public static final int VERSION = 1;

    public static final Codec<WorldState> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("version", VERSION).forGetter(s -> VERSION),
            Site.CODEC.listOf().optionalFieldOf("sites", List.of()).forGetter(s -> List.copyOf(s.sites.values())),
            UUIDUtil.CODEC.listOf().optionalFieldOf("book_recipients", List.of()).forGetter(s -> List.copyOf(s.bookRecipients))
    ).apply(i, WorldState::new));

    public static final SavedDataType<WorldState> TYPE =
            new SavedDataType<>(TerresBrisees.id("state"), WorldState::new, CODEC);

    public final Map<Identifier, Site> sites = new LinkedHashMap<>();
    public final Set<UUID> bookRecipients = new HashSet<>();

    public WorldState() {}

    private WorldState(int version, List<Site> sites, List<UUID> recipients) {
        if (version > VERSION) {
            TerresBrisees.LOGGER.warn("Sauvegarde au format {} plus récent que {}", version, VERSION);
        }
        for (Site s : sites) {
            this.sites.put(s.building, s);
        }
        bookRecipients.addAll(recipients);
    }

    public static WorldState get(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(TYPE);
    }
}
