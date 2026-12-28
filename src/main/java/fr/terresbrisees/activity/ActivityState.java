package fr.terresbrisees.activity;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;

/** Each player's progress in the side activities, and the optional bosses of the world. */
public final class ActivityState {
    private static final Codec<Map<Identifier, Integer>> INTS = Codec.unboundedMap(Identifier.CODEC, Codec.INT);
    private static final Codec<Map<Identifier, Long>> LONGS = Codec.unboundedMap(Identifier.CODEC, Codec.LONG);

    public static final class Player {
        static final Codec<Player> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("player").forGetter(p -> p.id),
                INTS.optionalFieldOf("reputation", Map.of()).forGetter(p -> Map.copyOf(p.reputation)),
                INTS.optionalFieldOf("requests", Map.of()).forGetter(p -> Map.copyOf(p.requests)),
                Identifier.CODEC.optionalFieldOf("profession").forGetter(p -> Optional.ofNullable(p.profession)),
                INTS.optionalFieldOf("xp", Map.of()).forGetter(p -> Map.copyOf(p.xp)),
                Identifier.CODEC.optionalFieldOf("contract").forGetter(p -> Optional.ofNullable(p.contract)),
                Codec.INT.optionalFieldOf("kills", 0).forGetter(p -> p.kills),
                INTS.optionalFieldOf("contracts_done", Map.of()).forGetter(p -> Map.copyOf(p.contractsDone)),
                LONGS.optionalFieldOf("contract_cooldowns", Map.of()).forGetter(p -> Map.copyOf(p.contractCooldowns))
        ).apply(i, Player::new));

        public final UUID id;
        public final Map<Identifier, Integer> reputation = new HashMap<>();
        public final Map<Identifier, Integer> requests = new HashMap<>();
        public Identifier profession;
        public final Map<Identifier, Integer> xp = new HashMap<>();
        public Identifier contract;
        public int kills;
        public final Map<Identifier, Integer> contractsDone = new HashMap<>();
        public final Map<Identifier, Long> contractCooldowns = new HashMap<>();

        public Player(UUID id) {
            this.id = id;
        }

        private Player(UUID id, Map<Identifier, Integer> reputation, Map<Identifier, Integer> requests, Optional<Identifier> profession,
                Map<Identifier, Integer> xp, Optional<Identifier> contract, int kills, Map<Identifier, Integer> done,
                Map<Identifier, Long> cooldowns) {
            this.id = id;
            this.reputation.putAll(reputation);
            this.requests.putAll(requests);
            this.profession = profession.orElse(null);
            this.xp.putAll(xp);
            this.contract = contract.orElse(null);
            this.kills = kills;
            this.contractsDone.putAll(done);
            this.contractCooldowns.putAll(cooldowns);
        }

        public int reputation(Identifier faction) {
            return reputation.getOrDefault(faction, 0);
        }

        public int requests(Identifier faction) {
            return requests.getOrDefault(faction, 0);
        }

        public int xp(Identifier profession) {
            return xp.getOrDefault(profession, 0);
        }
    }

    /** An optional boss that has been summoned and is still alive. */
    public record Active(Identifier boss, UUID entity, UUID summoner, long since) {
        static final Codec<Active> CODEC = RecordCodecBuilder.create(i -> i.group(
                Identifier.CODEC.fieldOf("boss").forGetter(Active::boss),
                UUIDUtil.CODEC.fieldOf("entity").forGetter(Active::entity),
                UUIDUtil.CODEC.fieldOf("summoner").forGetter(Active::summoner),
                Codec.LONG.fieldOf("since").forGetter(Active::since)
        ).apply(i, Active::new));
    }

    public static final Codec<ActivityState> CODEC = RecordCodecBuilder.create(i -> i.group(
            Player.CODEC.listOf().optionalFieldOf("players", List.of()).forGetter(s -> List.copyOf(s.players.values())),
            Active.CODEC.listOf().optionalFieldOf("active_bosses", List.of()).forGetter(s -> List.copyOf(s.active.values())),
            INTS.optionalFieldOf("boss_victories", Map.of()).forGetter(s -> Map.copyOf(s.victories)),
            LONGS.optionalFieldOf("boss_cooldowns", Map.of()).forGetter(s -> Map.copyOf(s.bossCooldowns))
    ).apply(i, ActivityState::new));

    public final Map<UUID, Player> players = new LinkedHashMap<>();
    public final Map<Identifier, Active> active = new HashMap<>();
    public final Map<Identifier, Integer> victories = new HashMap<>();
    public final Map<Identifier, Long> bossCooldowns = new HashMap<>();

    public ActivityState() {}

    private ActivityState(List<Player> players, List<Active> active, Map<Identifier, Integer> victories,
            Map<Identifier, Long> cooldowns) {
        players.forEach(p -> this.players.put(p.id, p));
        active.forEach(a -> this.active.put(a.boss(), a));
        this.victories.putAll(victories);
        this.bossCooldowns.putAll(cooldowns);
    }

    public Player player(UUID id) {
        return players.computeIfAbsent(id, Player::new);
    }
}
