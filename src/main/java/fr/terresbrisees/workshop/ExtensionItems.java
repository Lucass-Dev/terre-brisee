package fr.terresbrisees.workshop;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The items and blocks of the 1.1.0 buildings. Their effects are defined in data/item_use. */
public final class ExtensionItems {
    public static final Map<String, DeferredItem<Item>> ITEMS = new LinkedHashMap<>();
    public static final Map<String, DeferredBlock<BrokenCrop>> CROPS = new LinkedHashMap<>();
    public static final List<DeferredItem<? extends Item>> ALL = new ArrayList<>();

    /** Items made from a shard, which no quest may ask for. */
    public static final Set<String> SHARD_DERIVED = Set.of("poussiere_eclat", "noyau_instable", "verre_eclat", "prisme",
            "infusion_feu", "infusion_eau", "infusion_terre", "infusion_air", "poussiere_accord", "grimoire_tempete");

    public static final List<String> CROP_IDS = List.of("ble_cendres", "baie_braise", "fleur_petales", "racine_givre");
    public static final List<String> CHRONICLES = List.of("chronique_avant", "chronique_fracture", "chronique_factions",
            "chronique_gardiens", "chronique_arcanes", "chronique_coeur");

    /** Items found in dungeon and structure chests that some upgrades ask for. */
    public static final List<String> TREASURES = List.of("plan_ancien", "sceau_donjon", "cle_architecte");

    public static boolean treasure(Item item) {
        for (String id : TREASURES) {
            if (ITEMS.get(id).get() == item) {
                return true;
            }
        }
        return false;
    }

    public static DeferredBlock<TransparentBlock> SHARD_GLASS;
    public static DeferredItem<BlockItem> SHARD_GLASS_ITEM;

    private ExtensionItems() {}

    public static void register(DeferredRegister.Items items, DeferredRegister.Blocks blocks) {
        for (String id : List.of("denier", "objet_inconnu", "poussiere_eclat", "noyau_instable", "lentille_analyse",
                "etoffe_arpenteurs", "sceau_gardiens", "epices_moissonneurs", "rouage_artisans", "essence_arcanique",
                "carte_celeste", "poussiere_accord", "prisme", "page_dechiree", "banniere_garde", "insigne")) {
            put(items, id, p -> p.rarity(SHARD_DERIVED.contains(id) ? Rarity.UNCOMMON : Rarity.COMMON));
        }
        for (String id : TREASURES) {
            put(items, id, p -> p.rarity(Rarity.RARE));
        }
        food(items, "ragout_cendres", 8, 0.8f, false);
        food(items, "biere_braise", 3, 0.4f, true);
        food(items, "tarte_petales", 7, 0.7f, false);
        food(items, "chope_givre", 3, 0.4f, true);
        food(items, "ration_soldat", 6, 0.9f, false);
        for (String id : List.of("remede", "grand_remede", "antidote", "antidote_majeur", "infusion_feu", "infusion_eau",
                "infusion_terre", "infusion_air")) {
            put(items, id, p -> p.stacksTo(16).rarity(SHARD_DERIVED.contains(id) ? Rarity.RARE : Rarity.UNCOMMON)
                    .component(DataComponents.CONSUMABLE, Consumables.DEFAULT_DRINK).usingConvertsTo(Items.GLASS_BOTTLE));
        }
        for (String id : fr.terresbrisees.completion.Trophies.itemIds()) {
            put(items, id, p -> p.rarity(Rarity.UNCOMMON));
        }
        tool(items, "baguette_lumiere", 64);
        tool(items, "orbe_rappel", 16);
        tool(items, "sceptre_bond", 48);
        tool(items, "talisman_garde", 24);
        tool(items, "grimoire_tempete", 16);
        tool(items, "astrolabe", 0);
        for (String id : CHRONICLES) {
            put(items, id, p -> p.stacksTo(1).rarity(Rarity.UNCOMMON));
        }
        for (String c : CROP_IDS) {
            DeferredBlock<BrokenCrop> crop = blocks.registerBlock("culture_" + c, p -> new BrokenCrop(c, p),
                    p -> p.mapColor(MapColor.PLANT).noCollision().randomTicks().instabreak().sound(SoundType.CROP).pushReaction(PushReaction.DESTROY));
            CROPS.put(c, crop);
            DeferredItem<Item> seed = items.registerItem("graines_" + c, p -> new BlockItem(crop.get(), p), Item.Properties::useItemDescriptionPrefix);
            ITEMS.put("graines_" + c, seed);
            ALL.add(seed);
            if (c.equals("baie_braise")) {
                food(items, c, 3, 0.3f, false);
            } else {
                put(items, c, p -> p);
            }
        }
        SHARD_GLASS = blocks.registerBlock("verre_eclat", TransparentBlock::new, p -> p.mapColor(MapColor.COLOR_PURPLE).strength(0.5f, 6f)
                .sound(SoundType.GLASS).noOcclusion().isValidSpawn((s, l, pos, e) -> false).isRedstoneConductor((s, l, pos) -> false)
                .isSuffocating((s, l, pos) -> false).isViewBlocking((s, l, pos) -> false).lightLevel(s -> 10));
        SHARD_GLASS_ITEM = items.registerSimpleBlockItem(SHARD_GLASS, p -> p.rarity(Rarity.UNCOMMON));
    }

    private static void put(DeferredRegister.Items items, String id, java.util.function.UnaryOperator<Item.Properties> props) {
        DeferredItem<Item> i = items.registerItem(id, WorkshopItem::new, props);
        ITEMS.put(id, i);
        ALL.add(i);
    }

    private static void food(DeferredRegister.Items items, String id, int nutrition, float saturation, boolean drink) {
        put(items, id, p -> {
            FoodProperties f = new FoodProperties.Builder().nutrition(nutrition).saturationModifier(saturation).alwaysEdible().build();
            return drink ? p.stacksTo(16).food(f, Consumables.DEFAULT_DRINK) : p.food(f);
        });
    }

    private static void tool(DeferredRegister.Items items, String id, int durability) {
        put(items, id, p -> durability > 0 ? p.durability(durability).rarity(Rarity.RARE) : p.stacksTo(1).rarity(Rarity.UNCOMMON));
    }

    public static Item get(String id) {
        return ITEMS.get(id).get();
    }

    public static Block crop(String id) {
        return CROPS.get(id).get();
    }
}
