package fr.terresbrisees.storage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Resources owed to one player after a cancellation. */
public final class Refund {
    public record Line(ItemStack template, int count) {
        static final Codec<Line> CODEC = RecordCodecBuilder.create(i -> i.group(
                ItemStack.CODEC.fieldOf("item").forGetter(Line::template),
                Codec.INT.fieldOf("count").forGetter(Line::count)
        ).apply(i, Line::new));
    }

    public static final Codec<Refund> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("id").forGetter(r -> r.id),
            UUIDUtil.CODEC.fieldOf("player").forGetter(r -> r.player),
            Identifier.CODEC.fieldOf("building").forGetter(r -> r.building),
            Codec.BOOL.fieldOf("surplus").forGetter(r -> r.surplus),
            Line.CODEC.listOf().fieldOf("lines").forGetter(r -> List.copyOf(r.lines))
    ).apply(i, Refund::new));

    public final int id;
    public final UUID player;
    public final Identifier building;
    /** True once part of it could not be delivered. */
    public boolean surplus;
    public final List<Line> lines = new ArrayList<>();

    public Refund(int id, UUID player, Identifier building, boolean surplus, List<Line> lines) {
        this.id = id;
        this.player = player;
        this.building = building;
        this.surplus = surplus;
        this.lines.addAll(lines);
    }

    public int total() {
        return lines.stream().mapToInt(Line::count).sum();
    }
}
