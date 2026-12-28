package fr.terresbrisees.workshop;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;

/** Research, market pressure, exhibited shards, guard posts and each player's workshop progress. */
public final class WorkshopState {
    private static final Codec<Map<String, Integer>> INTS = Codec.unboundedMap(Codec.STRING, Codec.INT);
    private static final Codec<Map<String, Long>> LONGS = Codec.unboundedMap(Codec.STRING, Codec.LONG);

    public static final class Player {
        static final Codec<Player> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("player").forGetter(p -> p.id),
                Codec.STRING.listOf().optionalFieldOf("known", List.of()).forGetter(p -> List.copyOf(p.known)),
                LONGS.optionalFieldOf("cooldowns", Map.of()).forGetter(p -> Map.copyOf(p.cooldowns)),
                INTS.optionalFieldOf("done", Map.of()).forGetter(p -> Map.copyOf(p.done)),
                Codec.STRING.optionalFieldOf("attuned", "").forGetter(p -> p.attuned),
                LONGS.optionalFieldOf("growing", Map.of()).forGetter(p -> Map.copyOf(p.growing))
        ).apply(i, Player::new));

        public final UUID id;
        public final Set<String> known = new LinkedHashSet<>();
        public final Map<String, Long> cooldowns = new HashMap<>();
        public final Map<String, Integer> done = new HashMap<>();
        public String attuned = "";
        /** Service key to the time its harvest is ready. */
        public final Map<String, Long> growing = new HashMap<>();

        public Player(UUID id) {
            this.id = id;
        }

        private Player(UUID id, List<String> known, Map<String, Long> cooldowns, Map<String, Integer> done, String attuned,
                Map<String, Long> growing) {
            this.id = id;
            this.known.addAll(known);
            this.cooldowns.putAll(cooldowns);
            this.done.putAll(done);
            this.attuned = attuned;
            this.growing.putAll(growing);
        }
    }

    public static final Codec<WorkshopState> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.listOf().optionalFieldOf("research", List.of()).forGetter(s -> List.copyOf(s.research)),
            Identifier.CODEC.listOf().optionalFieldOf("exhibited", List.of()).forGetter(s -> List.copyOf(s.exhibited)),
            INTS.optionalFieldOf("pressure", Map.of()).forGetter(s -> Map.copyOf(s.pressure)),
            Codec.LONG.optionalFieldOf("pressure_time", 0L).forGetter(s -> s.pressureTime),
            Codec.INT.optionalFieldOf("guards", 0).forGetter(s -> s.guards),
            Codec.LONG.optionalFieldOf("alarm_until", 0L).forGetter(s -> s.alarmUntil),
            INTS.optionalFieldOf("counters", Map.of()).forGetter(s -> Map.copyOf(s.counters)),
            Player.CODEC.listOf().optionalFieldOf("players", List.of()).forGetter(s -> List.copyOf(s.players.values()))
    ).apply(i, WorkshopState::new));

    public final Set<String> research = new LinkedHashSet<>();
    public final Set<Identifier> exhibited = new LinkedHashSet<>();
    /** Market pressure per goods item, in percent. */
    public final Map<String, Integer> pressure = new HashMap<>();
    public long pressureTime;
    public int guards;
    public long alarmUntil;
    /** Shared totals used by server achievements. */
    public final Map<String, Integer> counters = new HashMap<>();
    public final Map<UUID, Player> players = new LinkedHashMap<>();

    public WorkshopState() {}

    private WorkshopState(List<String> research, List<Identifier> exhibited, Map<String, Integer> pressure, long pressureTime,
            int guards, long alarmUntil, Map<String, Integer> counters, List<Player> players) {
        this.research.addAll(research);
        this.exhibited.addAll(exhibited);
        this.pressure.putAll(pressure);
        this.pressureTime = pressureTime;
        this.guards = guards;
        this.alarmUntil = alarmUntil;
        this.counters.putAll(counters);
        players.forEach(p -> this.players.put(p.id, p));
    }

    public Player player(UUID id) {
        return players.computeIfAbsent(id, Player::new);
    }
}
