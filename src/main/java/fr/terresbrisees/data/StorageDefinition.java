package fr.terresbrisees.data;

import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** The shared storage room and its sorting categories. The last category catches everything else. */
public record StorageDefinition(Identifier building, Map<Integer, Integer> capacity, List<Category> categories) {
    public record Category(String id, String name, Item icon, List<TagKey<Item>> tags, Set<Item> items) {
        boolean accepts(ItemStack stack) {
            if (items.contains(stack.getItem())) {
                return true;
            }
            for (TagKey<Item> tag : tags) {
                if (stack.is(tag)) {
                    return true;
                }
            }
            return false;
        }
    }

    public int capacityAt(int level) {
        int best = 0, bestLevel = 0;
        for (var e : capacity.entrySet()) {
            if (e.getKey() <= level && e.getKey() >= bestLevel) {
                bestLevel = e.getKey();
                best = e.getValue();
            }
        }
        return best;
    }

    public Category categoryOf(ItemStack stack) {
        for (Category c : categories) {
            if (c.accepts(stack)) {
                return c;
            }
        }
        return categories.getLast();
    }

    public Category category(String id) {
        for (Category c : categories) {
            if (c.id().equals(id)) {
                return c;
            }
        }
        return categories.getLast();
    }
}
