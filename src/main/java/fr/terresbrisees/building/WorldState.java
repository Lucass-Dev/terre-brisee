package fr.terresbrisees.building;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.activity.ActivityState;
import fr.terresbrisees.completion.CompletionState;
import fr.terresbrisees.progression.ProgressState;
import fr.terresbrisees.shard.ShardState;
import fr.terresbrisees.storage.Refund;
import fr.terresbrisees.storage.Storage;
import fr.terresbrisees.workshop.WorkshopState;
import java.util.ArrayList;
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
    public static final int VERSION = 9;

    public static final Codec<WorldState> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("version", VERSION).forGetter(s -> VERSION),
            Site.CODEC.listOf().optionalFieldOf("sites", List.of()).forGetter(s -> List.copyOf(s.sites.values())),
            UUIDUtil.CODEC.listOf().optionalFieldOf("book_recipients", List.of()).forGetter(s -> List.copyOf(s.bookRecipients)),
            Storage.CODEC.optionalFieldOf("storage").forGetter(s -> java.util.Optional.of(s.storage)),
            Refund.CODEC.listOf().optionalFieldOf("refunds", List.of()).forGetter(s -> List.copyOf(s.refunds)),
            Codec.INT.optionalFieldOf("next_refund", 1).forGetter(s -> s.nextRefund),
            ProgressState.CODEC.optionalFieldOf("progress").forGetter(s -> java.util.Optional.of(s.progress)),
            ShardState.CODEC.optionalFieldOf("shards").forGetter(s -> java.util.Optional.of(s.shards)),
            ActivityState.CODEC.optionalFieldOf("activities").forGetter(s -> java.util.Optional.of(s.activities)),
            CompletionState.CODEC.optionalFieldOf("completion").forGetter(s -> java.util.Optional.of(s.completion)),
            WorkshopState.CODEC.optionalFieldOf("workshops").forGetter(s -> java.util.Optional.of(s.workshops)),
            fr.terresbrisees.expansion.ExpansionState.CODEC.optionalFieldOf("expansion").forGetter(s -> java.util.Optional.of(s.expansion))
    ).apply(i, WorldState::new));

    public static final SavedDataType<WorldState> TYPE =
            new SavedDataType<>(TerresBrisees.id("state"), WorldState::new, CODEC);

    public final Map<Identifier, Site> sites = new LinkedHashMap<>();
    public final Set<UUID> bookRecipients = new HashSet<>();
    public final Storage storage;
    public final List<Refund> refunds = new ArrayList<>();
    public int nextRefund = 1;
    public final ProgressState progress;
    public final ShardState shards;
    public final ActivityState activities;
    public final CompletionState completion;
    public final WorkshopState workshops;
    public final fr.terresbrisees.expansion.ExpansionState expansion;

    public WorldState() {
        storage = new Storage();
        progress = new ProgressState();
        shards = new ShardState();
        activities = new ActivityState();
        completion = new CompletionState();
        workshops = new WorkshopState();
        expansion = new fr.terresbrisees.expansion.ExpansionState();
    }

    private WorldState(int version, List<Site> sites, List<UUID> recipients, java.util.Optional<Storage> storage,
            List<Refund> refunds, int nextRefund, java.util.Optional<ProgressState> progress, java.util.Optional<ShardState> shards, java.util.Optional<ActivityState> activities, java.util.Optional<CompletionState> completion, java.util.Optional<WorkshopState> workshops, java.util.Optional<fr.terresbrisees.expansion.ExpansionState> expansion) {
        if (version > VERSION) {
            TerresBrisees.LOGGER.warn("Sauvegarde au format {} plus récent que {}", version, VERSION);
        }
        for (Site s : sites) {
            this.sites.put(s.building, s);
        }
        bookRecipients.addAll(recipients);
        this.storage = storage.orElseGet(Storage::new);
        this.refunds.addAll(refunds);
        this.nextRefund = nextRefund;
        this.progress = progress.orElseGet(ProgressState::new);
        this.shards = shards.orElseGet(ShardState::new);
        this.activities = activities.orElseGet(ActivityState::new);
        this.completion = completion.orElseGet(CompletionState::new);
        this.workshops = workshops.orElseGet(WorkshopState::new);
        this.expansion = expansion.orElseGet(fr.terresbrisees.expansion.ExpansionState::new);
    }

    public static WorldState get(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(TYPE);
    }
}
