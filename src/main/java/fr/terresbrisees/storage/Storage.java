package fr.terresbrisees.storage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import fr.terresbrisees.data.StorageDefinition;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

/** Shared, sorted storage. Capacity is counted in stacks. */
public final class Storage {
    public record Entry(String category, ItemStack template, int count) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("category").forGetter(Entry::category),
                ItemStack.CODEC.fieldOf("item").forGetter(Entry::template),
                Codec.INT.fieldOf("count").forGetter(Entry::count)
        ).apply(i, Entry::new));

        int stacks() {
            int max = Math.max(1, template.getMaxStackSize());
            return (count + max - 1) / max;
        }
    }

    public static final Codec<Storage> CODEC = Entry.CODEC.listOf().xmap(Storage::new, s -> List.copyOf(s.entries));

    public final List<Entry> entries = new ArrayList<>();

    public Storage() {}

    private Storage(List<Entry> list) {
        entries.addAll(list);
    }

    public int used() {
        int n = 0;
        for (Entry e : entries) {
            n += e.stacks();
        }
        return n;
    }

    private int find(ItemStack stack) {
        for (int i = 0; i < entries.size(); i++) {
            if (ItemStack.isSameItemSameComponents(entries.get(i).template(), stack)) {
                return i;
            }
        }
        return -1;
    }

    /** Stores as much of the given amount as fits and returns how much was stored. */
    public int insert(StorageDefinition def, int capacity, ItemStack stack, int amount) {
        if (stack.isEmpty() || amount <= 0) {
            return 0;
        }
        int i = find(stack);
        int max = Math.max(1, stack.getMaxStackSize());
        int current = i < 0 ? 0 : entries.get(i).count();
        int freeStacks = Math.max(0, capacity - used());
        int partial = current % max == 0 ? 0 : max - current % max;
        int accepted = (int) Math.min(amount, partial + (long) freeStacks * max);
        if (accepted <= 0) {
            return 0;
        }
        String category = def.categoryOf(stack).id();
        Entry entry = new Entry(category, stack.copyWithCount(1), current + accepted);
        if (i < 0) {
            entries.add(entry);
        } else {
            entries.set(i, entry);
        }
        sort(def);
        return accepted;
    }

    public ItemStack extract(int index, int amount) {
        if (index < 0 || index >= entries.size() || amount <= 0) {
            return ItemStack.EMPTY;
        }
        Entry e = entries.get(index);
        int taken = Math.min(amount, Math.min(e.count(), e.template().getMaxStackSize()));
        if (taken == e.count()) {
            entries.remove(index);
        } else {
            entries.set(index, new Entry(e.category(), e.template(), e.count() - taken));
        }
        return e.template().copyWithCount(taken);
    }

    public void sort(StorageDefinition def) {
        Map<String, Integer> order = new LinkedHashMap<>();
        for (int i = 0; i < def.categories().size(); i++) {
            order.put(def.categories().get(i).id(), i);
        }
        entries.replaceAll(e -> new Entry(def.categoryOf(e.template()).id(), e.template(), e.count()));
        entries.sort((a, b) -> {
            int c = Integer.compare(order.get(a.category()), order.get(b.category()));
            return c != 0 ? c : BuiltInRegistries.ITEM.getKey(a.template().getItem())
                    .compareTo(BuiltInRegistries.ITEM.getKey(b.template().getItem()));
        });
    }
}
