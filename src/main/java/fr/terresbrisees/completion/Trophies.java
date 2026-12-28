package fr.terresbrisees.completion;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.activity.Vocations;
import fr.terresbrisees.shard.ShardBoss;
import fr.terresbrisees.workshop.ExtensionItems;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

/** Hunting trophies, shown in the museum wings. A creature killed by a player may leave its trophy. */
public final class Trophies {
    /** Extra chance per rank of the hunter profession. */
    private static final double PER_HUNTER_RANK = 0.02;
    private static final Identifier HUNTER = TerresBrisees.id("chasseur");

    /** Vanilla creature to base drop chance. */
    private static final Map<String, Double> CHANCES = new LinkedHashMap<>();
    static {
        for (String m : List.of("zombie", "skeleton", "spider", "creeper", "enderman", "slime", "drowned", "squid", "glow_squid", "pillager",
                "blaze", "magma_cube", "hoglin")) {
            CHANCES.put(m, 0.08);
        }
        for (String m : List.of("witch", "phantom", "guardian", "vindicator", "ghast", "wither_skeleton", "breeze", "shulker")) {
            CHANCES.put(m, 0.15);
        }
        CHANCES.put("piglin_brute", 0.25);
        CHANCES.put("ravager", 0.5);
        CHANCES.put("evoker", 0.5);
        CHANCES.put("elder_guardian", 1.0);
        CHANCES.put("warden", 1.0);
    }

    /** Optional bosses always leave theirs. */
    public static final List<String> BOSSES = List.of("loup_des_brumes", "colosse_des_moissons", "forgeron_dechu", "spectre_des_cartes");

    private Trophies() {}

    public static List<String> itemIds() {
        return java.util.stream.Stream.concat(CHANCES.keySet().stream(), BOSSES.stream()).map(m -> "trophee_" + m).toList();
    }

    static void onDrops(LivingDropsEvent event) {
        LivingEntity victim = event.getEntity();
        if (event.isCanceled() || victim.level().isClientSide() || victim instanceof ShardBoss) {
            return;
        }
        Identifier type = BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType());
        Double base = type.getNamespace().equals("minecraft") ? CHANCES.get(type.getPath()) : null;
        if (base == null) {
            return;
        }
        var killer = event.getSource().getEntity() instanceof ServerPlayer p ? p : victim.getKillCredit() instanceof ServerPlayer p2 ? p2 : null;
        if (killer == null) {
            return;
        }
        double chance = base + PER_HUNTER_RANK * Vocations.level(killer, HUNTER);
        if (victim.getRandom().nextDouble() >= chance) {
            return;
        }
        ItemStack trophy = new ItemStack(ExtensionItems.get("trophee_" + type.getPath()));
        ItemEntity drop = new ItemEntity(victim.level(), victim.getX(), victim.getY() + 0.3, victim.getZ(), trophy);
        drop.setDefaultPickUpDelay();
        event.getDrops().add(drop);
        TerresBrisees.LOGGER.info("Trophée obtenu par {} : {}", killer.getScoreboardName(), type.getPath());
    }
}
