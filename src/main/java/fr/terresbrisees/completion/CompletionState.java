package fr.terresbrisees.completion;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;

/** Shared museum donations, secret rooms, server achievements and the endings. */
public final class CompletionState {
    public enum Finale { LOCKED, OPEN, DONE }

    public static final Codec<CompletionState> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.listOf().optionalFieldOf("donations", List.of()).forGetter(s -> List.copyOf(s.donations)),
            Identifier.CODEC.listOf().optionalFieldOf("secret_rooms", List.of()).forGetter(s -> List.copyOf(s.rooms)),
            Identifier.CODEC.listOf().optionalFieldOf("achievements", List.of()).forGetter(s -> List.copyOf(s.achievements)),
            Codec.unboundedMap(Identifier.CODEC, Codec.INT).optionalFieldOf("kills", Map.of()).forGetter(s -> Map.copyOf(s.kills)),
            Codec.STRING.xmap(Finale::valueOf, Finale::name).optionalFieldOf("finale", Finale.LOCKED).forGetter(s -> s.finale),
            Codec.BOOL.optionalFieldOf("arena_built", false).forGetter(s -> s.arenaBuilt),
            Codec.BOOL.optionalFieldOf("secret_ending", false).forGetter(s -> s.secretEnding),
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, GlobalPos.CODEC).optionalFieldOf("returns", Map.of()).forGetter(s -> Map.copyOf(s.returns)),
            Codec.STRING.listOf().optionalFieldOf("discoveries", List.of()).forGetter(s -> List.copyOf(s.discoveries))
    ).apply(i, CompletionState::new));

    public final Set<String> donations = new LinkedHashSet<>();
    public final Set<Identifier> rooms = new LinkedHashSet<>();
    public final Set<Identifier> achievements = new LinkedHashSet<>();
    public final Map<Identifier, Integer> kills = new HashMap<>();
    public Finale finale = Finale.LOCKED;
    public boolean arenaBuilt;
    public boolean secretEnding;
    /** Where each player stood before entering the arena. */
    public final Map<java.util.UUID, GlobalPos> returns = new HashMap<>();

    /** Things seen, held, harvested or used at least once, as {@code group|member}. */
    public final Set<String> discoveries = new LinkedHashSet<>();

    public CompletionState() {}

    private CompletionState(List<String> donations, List<Identifier> rooms, List<Identifier> achievements, Map<Identifier, Integer> kills,
            Finale finale, boolean arenaBuilt, boolean secretEnding, Map<java.util.UUID, GlobalPos> returns, List<String> discoveries) {
        this.discoveries.addAll(discoveries);
        this.donations.addAll(donations);
        this.rooms.addAll(rooms);
        this.achievements.addAll(achievements);
        this.kills.putAll(kills);
        this.finale = finale;
        this.arenaBuilt = arenaBuilt;
        this.secretEnding = secretEnding;
        this.returns.putAll(returns);
    }
}
