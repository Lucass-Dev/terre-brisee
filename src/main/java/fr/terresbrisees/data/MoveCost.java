package fr.terresbrisees.data;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** Price of moving a completed building: base + per level + per 16 blocks of distance, capped. */
public record MoveCost(Item item, int base, int perLevel, int per16Blocks, int max) {
    public static final MoveCost FREE = new MoveCost(Items.AIR, 0, 0, 0, 0);

    public int amount(int level, double distance) {
        if (item == Items.AIR) {
            return 0;
        }
        long steps = (long) Math.ceil(distance / 16.0);
        long total = base + (long) perLevel * level + per16Blocks * steps;
        return (int) Math.max(0, Math.min(max, total));
    }
}
