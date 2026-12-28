package fr.terresbrisees.biome;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Blocks harvested in the custom biomes, and the building blocks crafted from them. */
public final class BiomeBlocks {
    public record Spec(String raw, String built, MapColor color, SoundType rawSound, SoundType builtSound, float rawStrength) {}

    public static final List<Spec> SPECS = List.of(
            spec("terre_primordiale", "brique_primordiale", MapColor.COLOR_GREEN, SoundType.ROOTED_DIRT, SoundType.STONE, 0.6f),
            spec("motte_vive", "brique_vive", MapColor.COLOR_LIGHT_GREEN, SoundType.GRASS, SoundType.STONE, 0.6f),
            spec("pierre_arcanique", "brique_arcanique", MapColor.COLOR_MAGENTA, SoundType.STONE, SoundType.STONE, 1.5f),
            spec("pierre_givre", "brique_givre", MapColor.ICE, SoundType.STONE, SoundType.STONE, 1.5f),
            spec("gres_dore", "brique_doree", MapColor.SAND, SoundType.STONE, SoundType.STONE, 1.2f),
            spec("terre_petales", "brique_petales", MapColor.COLOR_PINK, SoundType.ROOTED_DIRT, SoundType.STONE, 0.6f),
            spec("granit_lande", "brique_granit", MapColor.STONE, SoundType.STONE, SoundType.STONE, 1.5f),
            spec("pierre_blafarde", "brique_blafarde", MapColor.COLOR_LIGHT_GRAY, SoundType.STONE, SoundType.STONE, 1.5f),
            spec("vase_turquoise", "brique_turquoise", MapColor.COLOR_CYAN, SoundType.GRAVEL, SoundType.STONE, 0.6f),
            spec("pierre_vide", "brique_vide", MapColor.COLOR_PURPLE, SoundType.STONE, SoundType.STONE, 1.5f),
            spec("pierre_azur", "brique_azur", MapColor.COLOR_BLUE, SoundType.STONE, SoundType.STONE, 1.5f),
            spec("ecorce_automne", "planche_automne", MapColor.COLOR_BROWN, SoundType.WOOD, SoundType.WOOD, 1.2f),
            spec("pierre_ecarlate", "brique_ecarlate", MapColor.COLOR_RED, SoundType.STONE, SoundType.STONE, 1.5f),
            spec("pierre_abime", "brique_abime", MapColor.COLOR_BLACK, SoundType.DEEPSLATE, SoundType.DEEPSLATE, 1.8f),
            spec("scorie_ardente", "brique_ardente", MapColor.NETHER, SoundType.STONE, SoundType.STONE, 1.5f),
            spec("cendre_tassee", "brique_cendre", MapColor.COLOR_GRAY, SoundType.GRAVEL, SoundType.STONE, 0.8f),
            spec("marbre_celeste", "brique_celeste", MapColor.QUARTZ, SoundType.STONE, SoundType.STONE, 1.5f),
            spec("pierre_prairie", "brique_prairie", MapColor.COLOR_LIGHT_GREEN, SoundType.STONE, SoundType.STONE, 1.5f),
            spec("terre_verger", "brique_verger", MapColor.COLOR_YELLOW, SoundType.ROOTED_DIRT, SoundType.STONE, 0.6f),
            spec("pierre_braise", "brique_braise", MapColor.COLOR_ORANGE, SoundType.STONE, SoundType.STONE, 1.5f),
            spec("bois_lanterne", "planche_lanterne", MapColor.COLOR_YELLOW, SoundType.WOOD, SoundType.WOOD, 1.2f),
            spec("soufre_marais", "brique_soufre", MapColor.COLOR_YELLOW, SoundType.STONE, SoundType.STONE, 1.2f),
            spec("pierre_echo", "brique_echo", MapColor.COLOR_PURPLE, SoundType.STONE, SoundType.STONE, 1.5f),
            spec("marbre_nuee", "brique_nuee", MapColor.SNOW, SoundType.STONE, SoundType.STONE, 1.5f),
            spec("encre_puits", "brique_encre", MapColor.COLOR_BLACK, SoundType.DEEPSLATE, SoundType.DEEPSLATE, 1.8f),
            spec("pierre_fracture", "brique_fracture", MapColor.COLOR_PURPLE, SoundType.STONE, SoundType.STONE, 1.5f));

    public static final Map<String, DeferredBlock<Block>> BLOCKS = new LinkedHashMap<>();
    public static final List<DeferredItem<BlockItem>> ITEMS = new ArrayList<>();

    private BiomeBlocks() {}

    private static Spec spec(String raw, String built, MapColor color, SoundType rawSound, SoundType builtSound, float rawStrength) {
        return new Spec(raw, built, color, rawSound, builtSound, rawStrength);
    }

    public static void register(DeferredRegister.Items items, DeferredRegister.Blocks blocks) {
        for (Spec spec : SPECS) {
            put(items, blocks, spec.raw(), spec.color(), spec.rawSound(), spec.rawStrength());
            put(items, blocks, spec.built(), spec.color(), spec.builtSound(), 1.8f);
        }
    }

    private static void put(DeferredRegister.Items items, DeferredRegister.Blocks blocks, String id, MapColor color,
            SoundType sound, float strength) {
        DeferredBlock<Block> block = blocks.registerSimpleBlock(id, p -> p.mapColor(color).strength(strength, 6.0f).sound(sound));
        BLOCKS.put(id, block);
        ITEMS.add(items.registerSimpleBlockItem(block));
    }

    public static List<String> ids() {
        List<String> ids = new ArrayList<>();
        for (Spec spec : SPECS) {
            ids.add(spec.raw());
            ids.add(spec.built());
        }
        return ids;
    }
}
