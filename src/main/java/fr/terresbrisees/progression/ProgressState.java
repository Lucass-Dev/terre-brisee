package fr.terresbrisees.progression;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.Identifier;

/** Shared quests, unlocks and comfort state. */
public final class ProgressState {
    public enum Status { OPEN, ACTIVE, DONE }

    public static final class Quest {
        static final Codec<Quest> CODEC = RecordCodecBuilder.create(i -> i.group(
                Identifier.CODEC.fieldOf("id").forGetter(q -> q.id),
                Codec.STRING.xmap(Status::valueOf, Status::name).fieldOf("status").forGetter(q -> q.status),
                Codec.INT.listOf().optionalFieldOf("progress", List.of()).forGetter(q -> q.progress)
        ).apply(i, Quest::new));

        public final Identifier id;
        public Status status;
        public final List<Integer> progress = new ArrayList<>();

        public Quest(Identifier id, Status status, List<Integer> progress) {
            this.id = id;
            this.status = status;
            this.progress.addAll(progress);
        }

        public int get(int i) {
            return i < progress.size() ? progress.get(i) : 0;
        }

        public void set(int i, int v) {
            while (progress.size() <= i) {
                progress.add(0);
            }
            progress.set(i, v);
        }
    }

    public static final Codec<ProgressState> CODEC = RecordCodecBuilder.create(i -> i.group(
            Quest.CODEC.listOf().optionalFieldOf("quests", List.of()).forGetter(s -> List.copyOf(s.quests.values())),
            Codec.STRING.listOf().optionalFieldOf("schematics", List.of()).forGetter(s -> List.copyOf(s.schematics)),
            Identifier.CODEC.listOf().optionalFieldOf("pages", List.of()).forGetter(s -> List.copyOf(s.pages)),
            Identifier.CODEC.listOf().optionalFieldOf("comforts", List.of()).forGetter(s -> List.copyOf(s.comforts)),
            Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("cooldowns", Map.of()).forGetter(s -> Map.copyOf(s.cooldowns)),
            Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("actions", Map.of()).forGetter(s -> Map.copyOf(s.actions))
    ).apply(i, ProgressState::new));

    public final Map<Identifier, Quest> quests = new LinkedHashMap<>();
    /** Unlocked schematics as "building#level". */
    public final Set<String> schematics = new LinkedHashSet<>();
    public final Set<Identifier> pages = new HashSet<>();
    public final Set<Identifier> comforts = new LinkedHashSet<>();
    /** "comfort|player" to the epoch second when it is ready again. */
    public final Map<String, Long> cooldowns = new HashMap<>();
    public final Map<String, Integer> actions = new HashMap<>();

    public ProgressState() {}

    private ProgressState(List<Quest> quests, List<String> schematics, List<Identifier> pages, List<Identifier> comforts,
            Map<String, Long> cooldowns, Map<String, Integer> actions) {
        quests.forEach(q -> this.quests.put(q.id, q));
        this.schematics.addAll(schematics);
        this.pages.addAll(pages);
        this.comforts.addAll(comforts);
        this.cooldowns.putAll(cooldowns);
        this.actions.putAll(actions);
    }

    public static String key(Identifier building, int level) {
        return building + "#" + level;
    }
}
