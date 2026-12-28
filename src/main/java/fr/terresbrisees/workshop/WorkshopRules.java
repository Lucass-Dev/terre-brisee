package fr.terresbrisees.workshop;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.data.Workshops.Kind;
import fr.terresbrisees.data.Workshops.Service;
import fr.terresbrisees.data.Workshops.Workshop;
import fr.terresbrisees.shard.ShardColor;
import java.util.List;
import java.util.Map;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Rules shared by the server and the workshop screen. */
public final class WorkshopRules {
    private WorkshopRules() {}

    /** Services of one group take turns: only the one whose turn it is is offered. */
    public static boolean offered(Workshop w, Service s, int level, Map<String, Integer> done) {
        if (s.group().isEmpty()) {
            return true;
        }
        List<Service> group = w.services().stream().filter(o -> o.group().equals(s.group()) && o.level() <= Math.max(1, level)).toList();
        if (group.isEmpty()) {
            return w.services().stream().filter(o -> o.group().equals(s.group())).findFirst().orElse(null) == s;
        }
        int turn = done.getOrDefault(groupKey(w, s), 0);
        return group.get(Math.floorMod(turn, group.size())) == s;
    }

    public static String groupKey(Workshop w, Service s) {
        return w.id().getPath() + "/groupe/" + s.group();
    }

    public static boolean isShard(ItemStack st) {
        for (ShardColor c : ShardColor.values()) {
            if (st.is(TerresBrisees.shard(c))) {
                return true;
            }
        }
        return false;
    }

    public static int shards(Inventory inv) {
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (!st.isEmpty() && isShard(st)) {
                n += st.getCount();
            }
        }
        return n;
    }

    public static boolean market(Kind k) {
        return k == Kind.BUY || k == Kind.SELL;
    }

    public static double chance(Workshop w, Service s, int level) {
        return Math.min(1, s.chance() + w.setting("chance_per_level", 0.08) * Math.max(0, level - s.level()));
    }
}
