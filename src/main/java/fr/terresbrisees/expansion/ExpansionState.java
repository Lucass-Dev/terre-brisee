package fr.terresbrisees.expansion;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;

/** Shared and per-player state of the 1.2.0 content. */
public final class ExpansionState {
    private static final Codec<Map<String, Integer>> INTS = Codec.unboundedMap(Codec.STRING, Codec.INT);
    private static final Codec<Map<String, Long>> LONGS = Codec.unboundedMap(Codec.STRING, Codec.LONG);
    private static final Codec<Map<String, String>> STRS = Codec.unboundedMap(Codec.STRING, Codec.STRING);

    public static final class Familiar {
        static final Codec<Familiar> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("id").forGetter(f -> f.id),
                Codec.INT.optionalFieldOf("level", 1).forGetter(f -> f.level),
                Codec.INT.optionalFieldOf("xp", 0).forGetter(f -> f.xp),
                Codec.STRING.optionalFieldOf("skin", "").forGetter(f -> f.skin),
                Codec.STRING.listOf().optionalFieldOf("skins", List.of()).forGetter(f -> List.copyOf(f.skins))
        ).apply(i, Familiar::new));

        public final String id;
        public int level = 1;
        public int xp;
        public String skin = "";
        public final Set<String> skins = new LinkedHashSet<>();

        public Familiar(String id) {
            this.id = id;
        }

        private Familiar(String id, int level, int xp, String skin, List<String> skins) {
            this.id = id;
            this.level = level;
            this.xp = xp;
            this.skin = skin;
            this.skins.addAll(skins);
        }
    }

    public static final class Player {
        static final Codec<Player> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("player").forGetter(p -> p.id),
                Familiar.CODEC.listOf().optionalFieldOf("familiars", List.of()).forGetter(p -> List.copyOf(p.familiars.values())),
                Codec.STRING.optionalFieldOf("active", "").forGetter(p -> p.active),
                Codec.STRING.listOf().optionalFieldOf("relics", List.of()).forGetter(p -> List.copyOf(p.relics))
        ).apply(i, Player::new));

        public final UUID id;
        public final Map<String, Familiar> familiars = new LinkedHashMap<>();
        public String active = "";
        /** Relics this player has already picked up. */
        public final Set<String> relics = new LinkedHashSet<>();

        public Player(UUID id) {
            this.id = id;
        }

        private Player(UUID id, List<Familiar> familiars, String active, List<String> relics) {
            this.id = id;
            familiars.forEach(f -> this.familiars.put(f.id, f));
            this.active = active;
            this.relics.addAll(relics);
        }
    }

    /** A basin or a trough. {@code ready} is 0 while it waits for food. */
    public static final class Plot {
        static final Codec<Plot> CODEC = RecordCodecBuilder.create(i -> i.group(
                Identifier.CODEC.fieldOf("dimension").forGetter(p -> p.dimension),
                BlockPos.CODEC.fieldOf("pos").forGetter(p -> p.pos),
                Codec.STRING.optionalFieldOf("stock", "").forGetter(p -> p.stock),
                Codec.LONG.optionalFieldOf("ready", 0L).forGetter(p -> p.ready)
        ).apply(i, Plot::new));

        public final Identifier dimension;
        public final BlockPos pos;
        public String stock;
        public long ready;

        public Plot(Identifier dimension, BlockPos pos, String stock, long ready) {
            this.dimension = dimension;
            this.pos = pos.immutable();
            this.stock = stock;
            this.ready = ready;
        }
    }

    public static final class Caravan {
        static final Codec<Caravan> CODEC = RecordCodecBuilder.create(i -> i.group(
                Identifier.CODEC.fieldOf("biome").forGetter(c -> c.biome),
                BlockPos.CODEC.fieldOf("home").forGetter(c -> c.home),
                BlockPos.CODEC.fieldOf("destination").forGetter(c -> c.destination),
                Codec.DOUBLE.fieldOf("x").forGetter(c -> c.x),
                Codec.DOUBLE.fieldOf("y").forGetter(c -> c.y),
                Codec.DOUBLE.fieldOf("z").forGetter(c -> c.z),
                Codec.BOOL.optionalFieldOf("returning", false).forGetter(c -> c.returning),
                UUIDUtil.CODEC.listOf().optionalFieldOf("escort", List.of()).forGetter(c -> List.copyOf(c.escort)),
                Codec.DOUBLE.optionalFieldOf("travelled", 0.0).forGetter(c -> c.travelled)
        ).apply(i, Caravan::new));

        public final Identifier biome;
        public final BlockPos home;
        public final BlockPos destination;
        public double x, y, z;
        public boolean returning;
        public final Set<UUID> escort = new LinkedHashSet<>();
        public double travelled;

        public Caravan(Identifier biome, BlockPos home, BlockPos destination, double x, double y, double z, boolean returning,
                List<UUID> escort, double travelled) {
            this.biome = biome;
            this.home = home;
            this.destination = destination;
            this.x = x;
            this.y = y;
            this.z = z;
            this.returning = returning;
            this.escort.addAll(escort);
            this.travelled = travelled;
        }

        public BlockPos pos() {
            return BlockPos.containing(x, y, z);
        }
    }

    public record Mark(Identifier dimension, String kind, BlockPos pos) {
        static final Codec<Mark> CODEC = RecordCodecBuilder.create(i -> i.group(
                Identifier.CODEC.fieldOf("dimension").forGetter(Mark::dimension),
                Codec.STRING.fieldOf("kind").forGetter(Mark::kind),
                BlockPos.CODEC.fieldOf("pos").forGetter(Mark::pos)
        ).apply(i, Mark::new));
    }

    public static final Codec<ExpansionState> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.listOf().optionalFieldOf("milestones", List.of()).forGetter(s -> List.copyOf(s.milestones)),
            Codec.STRING.listOf().optionalFieldOf("relics", List.of()).forGetter(s -> List.copyOf(s.relics)),
            INTS.optionalFieldOf("trust", Map.of()).forGetter(s -> Map.copyOf(s.trust)),
            LONGS.optionalFieldOf("numbers", Map.of()).forGetter(s -> Map.copyOf(s.numbers)),
            STRS.optionalFieldOf("texts", Map.of()).forGetter(s -> Map.copyOf(s.texts)),
            Caravan.CODEC.optionalFieldOf("caravan").forGetter(s -> Optional.ofNullable(s.caravan)),
            Plot.CODEC.listOf().optionalFieldOf("plots", List.of()).forGetter(s -> List.copyOf(s.plots)),
            Mark.CODEC.listOf().optionalFieldOf("structures", List.of()).forGetter(s -> List.copyOf(s.structures)),
            Mark.CODEC.listOf().optionalFieldOf("chests", List.of()).forGetter(s -> List.copyOf(s.chests)),
            Mark.CODEC.listOf().optionalFieldOf("gates", List.of()).forGetter(s -> List.copyOf(s.gates.values())),
            UUIDUtil.CODEC.listOf().optionalFieldOf("helpers", List.of()).forGetter(s -> List.copyOf(s.helpers)),
            Player.CODEC.listOf().optionalFieldOf("players", List.of()).forGetter(s -> List.copyOf(s.players.values()))
    ).apply(i, ExpansionState::new));

    public final Set<String> milestones = new LinkedHashSet<>();
    public final Set<String> relics = new LinkedHashSet<>();
    public final Map<String, Integer> trust = new HashMap<>();
    /** Tide, challenge and season bookkeeping. */
    public final Map<String, Long> numbers = new HashMap<>();
    public final Map<String, String> texts = new HashMap<>();
    public Caravan caravan;
    public final List<Plot> plots = new ArrayList<>();
    public final List<Mark> structures = new ArrayList<>();
    public final List<Mark> chests = new ArrayList<>();
    public final Map<Identifier, Mark> gates = new LinkedHashMap<>();
    /** Players who took part in the running challenge. */
    public final Set<UUID> helpers = new LinkedHashSet<>();
    public final Map<UUID, Player> players = new LinkedHashMap<>();

    public ExpansionState() {}

    private ExpansionState(List<String> milestones, List<String> relics, Map<String, Integer> trust, Map<String, Long> numbers,
            Map<String, String> texts, Optional<Caravan> caravan, List<Plot> plots, List<Mark> structures, List<Mark> chests,
            List<Mark> gates, List<UUID> helpers, List<Player> players) {
        this.milestones.addAll(milestones);
        this.relics.addAll(relics);
        this.trust.putAll(trust);
        this.numbers.putAll(numbers);
        this.texts.putAll(texts);
        this.caravan = caravan.orElse(null);
        this.plots.addAll(plots);
        this.structures.addAll(structures);
        this.chests.addAll(chests);
        gates.forEach(g -> this.gates.put(g.dimension(), g));
        this.helpers.addAll(helpers);
        players.forEach(p -> this.players.put(p.id, p));
    }

    public Player player(UUID id) {
        return players.computeIfAbsent(id, Player::new);
    }

    public long num(String key, long fallback) {
        return numbers.getOrDefault(key, fallback);
    }

    public String text(String key) {
        return texts.getOrDefault(key, "");
    }

    public Plot plot(Identifier dimension, BlockPos pos) {
        for (Plot p : plots) {
            if (p.pos.equals(pos) && p.dimension.equals(dimension)) {
                return p;
            }
        }
        return null;
    }
}
