package fr.terresbrisees.building;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;

/** A vote to cancel a construction site. */
public final class Vote {
    public static final int DURATION_TICKS = 20 * 120;

    private record Ballot(UUID player, boolean yes) {
        static final Codec<Ballot> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("player").forGetter(Ballot::player),
                Codec.BOOL.fieldOf("yes").forGetter(Ballot::yes)
        ).apply(i, Ballot::new));
    }

    public static final Codec<Vote> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("initiator").forGetter(v -> v.initiator),
            Ballot.CODEC.listOf().fieldOf("ballots").forGetter(v -> v.ballots.entrySet().stream()
                    .map(e -> new Ballot(e.getKey(), e.getValue())).toList()),
            Codec.INT.fieldOf("remaining").forGetter(v -> v.remaining)
    ).apply(i, Vote::new));

    public final String initiator;
    public final Map<UUID, Boolean> ballots = new HashMap<>();
    public int remaining;

    public Vote(String initiator) {
        this(initiator, List.of(), DURATION_TICKS);
    }

    private Vote(String initiator, List<Ballot> ballots, int remaining) {
        this.initiator = initiator;
        for (Ballot b : ballots) {
            this.ballots.put(b.player(), b.yes());
        }
        this.remaining = remaining;
    }
}
