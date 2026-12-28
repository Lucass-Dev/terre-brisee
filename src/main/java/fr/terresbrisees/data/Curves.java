package fr.terresbrisees.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;

/** Costs and prerequisites derived from a level number. */
public final class Curves {
    private Curves() {}

    /** count = round((base + perLevel * (level - from)) * growth^(level - from)), capped at max. */
    public record CostSegment(Item item, int from, int to, double base, double perLevel, double growth, int max) {
        int at(int level) {
            int n = level - from;
            double v = (base + perLevel * n) * Math.pow(growth, n);
            return (int) Math.max(0, Math.min(max, Math.round(v)));
        }
    }

    public static List<BuildingDefinition.Cost> cost(List<CostSegment> curve, int level) {
        Map<Item, Integer> merged = new LinkedHashMap<>();
        for (CostSegment s : curve) {
            if (level >= s.from() && level <= s.to()) {
                int c = s.at(level);
                if (c > 0) {
                    merged.merge(s.item(), c, Integer::sum);
                }
            }
        }
        return merged.entrySet().stream().map(e -> new BuildingDefinition.Cost(e.getKey(), e.getValue())).toList();
    }

    /**
     * Required level = start + step * ((level - from) / every), capped at max.
     * With every = 1, step = 1 and start = from - 1, it follows the previous level of another building.
     */
    public record RequireSegment(Identifier building, int from, int to, int start, int every, int step, int max) {
        int at(int level) {
            return Math.min(max, start + step * ((level - from) / every));
        }
    }

    public static List<BuildingDefinition.Requirement> requires(List<RequireSegment> curve, int level) {
        List<BuildingDefinition.Requirement> out = new ArrayList<>();
        for (RequireSegment s : curve) {
            if (level >= s.from() && level <= s.to()) {
                int r = s.at(level);
                if (r > 0) {
                    out.add(new BuildingDefinition.Requirement(s.building(), r));
                }
            }
        }
        return out;
    }
}
