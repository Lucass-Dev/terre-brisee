package fr.terresbrisees;

import com.mojang.logging.LogUtils;
import fr.terresbrisees.book.AdventureBookItem;
import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.building.Protection;
import fr.terresbrisees.command.ModCommands;
import fr.terresbrisees.data.ContentLoader;
import fr.terresbrisees.data.ExternalDataPack;
import fr.terresbrisees.network.ModNetwork;
import fr.terresbrisees.shard.DungeonManager;
import fr.terresbrisees.shard.ShardBoss;
import fr.terresbrisees.shard.ShardColor;
import fr.terresbrisees.shard.ShardCompassItem;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

@Mod(TerresBrisees.MOD_ID)
public final class TerresBrisees {
    public static final String MOD_ID = "terres_brisees";
    public static final Logger LOGGER = LogUtils.getLogger();

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);
    public static final DeferredItem<Item> ADVENTURE_BOOK =
            ITEMS.registerItem("livre_aventure", AdventureBookItem::new, p -> p.stacksTo(1));

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MOD_ID);
    private static final DeferredRegister.Entities ENTITIES = DeferredRegister.createEntities(MOD_ID);

    public static final Map<ShardColor, DeferredItem<Item>> SHARDS = new EnumMap<>(ShardColor.class);
    public static final Map<ShardColor, DeferredItem<Item>> COMPASSES = new EnumMap<>(ShardColor.class);
    public static final Map<ShardColor, DeferredItem<Item>> RELICS = new EnumMap<>(ShardColor.class);
    public static final Map<ShardColor, DeferredItem<Item>> JOURNAL_PAGES = new EnumMap<>(ShardColor.class);

    static {
        for (ShardColor c : ShardColor.values()) {
            SHARDS.put(c, ITEMS.registerSimpleItem("eclat_" + c.id(), p -> p.rarity(Rarity.EPIC).fireResistant()));
            COMPASSES.put(c, ITEMS.registerItem("boussole_" + c.id(), p -> new ShardCompassItem(c, p),
                    p -> p.stacksTo(1).rarity(Rarity.RARE)));
            RELICS.put(c, ITEMS.registerSimpleItem("relique_" + c.id(), p -> p.rarity(Rarity.UNCOMMON).fireResistant()));
            JOURNAL_PAGES.put(c, ITEMS.registerSimpleItem("page_journal_" + c.id(), p -> p.rarity(Rarity.UNCOMMON).fireResistant()));
        }
    }

    public static final DeferredBlock<Block> HEART_CRYSTAL = BLOCKS.registerSimpleBlock("cristal_du_coeur",
            p -> p.mapColor(MapColor.COLOR_PURPLE).strength(2.0f, 6.0f).sound(SoundType.AMETHYST).lightLevel(s -> 12));
    public static final DeferredItem<BlockItem> HEART_CRYSTAL_ITEM = ITEMS.registerSimpleBlockItem(HEART_CRYSTAL, p -> p.rarity(Rarity.RARE));

    public static final DeferredBlock<fr.terresbrisees.dimension.PortalBlock> PARADISE_PORTAL = BLOCKS.registerBlock("portail_paradis",
            fr.terresbrisees.dimension.PortalBlock::new, p -> p.mapColor(MapColor.QUARTZ).strength(3.0f, 1200f).sound(SoundType.AMETHYST).lightLevel(s -> 15));
    public static final DeferredItem<BlockItem> PARADISE_PORTAL_ITEM = ITEMS.registerSimpleBlockItem(PARADISE_PORTAL, p -> p.rarity(Rarity.UNCOMMON));
    public static final DeferredBlock<fr.terresbrisees.dimension.PortalBlock> HELLS_PORTAL = BLOCKS.registerBlock("portail_enfers",
            fr.terresbrisees.dimension.PortalBlock::new, p -> p.mapColor(MapColor.COLOR_BLACK).strength(3.0f, 1200f).sound(SoundType.DEEPSLATE).lightLevel(s -> 10));
    public static final DeferredItem<BlockItem> HELLS_PORTAL_ITEM = ITEMS.registerSimpleBlockItem(HELLS_PORTAL, p -> p.rarity(Rarity.UNCOMMON));

    public static final DeferredHolder<EntityType<?>, EntityType<ShardBoss>> SHARD_BOSS = ENTITIES.registerEntityType("boss_eclat",
            ShardBoss::new, MobCategory.MONSTER, b -> b.sized(1.2f, 2.6f).fireImmune().noLootTable().clientTrackingRange(10));

    public static final DeferredHolder<EntityType<?>, EntityType<ShardBoss>> OPTIONAL_BOSS = ENTITIES.registerEntityType("boss_optionnel",
            ShardBoss::new, MobCategory.MONSTER, b -> b.sized(1.2f, 2.6f).fireImmune().noLootTable().clientTrackingRange(10));

    public static final DeferredHolder<EntityType<?>, EntityType<ShardBoss>> FINAL_BOSS = ENTITIES.registerEntityType("boss_final",
            ShardBoss::new, MobCategory.MONSTER, b -> b.sized(1.2f, 2.6f).fireImmune().noLootTable().clientTrackingRange(10));

    public static Item shard(ShardColor c) {
        return SHARDS.get(c).get();
    }

    static {
        fr.terresbrisees.workshop.ExtensionItems.register(ITEMS, BLOCKS);
        fr.terresbrisees.expansion.ExpansionRegistry.register(ITEMS, BLOCKS, ENTITIES);
        fr.terresbrisees.biome.BiomeBlocks.register(ITEMS, BLOCKS);
        fr.terresbrisees.wildlife.Wildlife.register(ITEMS, ENTITIES);
    }

    public TerresBrisees(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        ENTITIES.register(modBus);
        modBus.addListener((EntityAttributeCreationEvent e) -> {
            e.put(SHARD_BOSS.get(), ShardBoss.attributes().build());
            e.put(OPTIONAL_BOSS.get(), ShardBoss.attributes().build());
            e.put(FINAL_BOSS.get(), ShardBoss.attributes().build());
            for (var t : java.util.List.of(fr.terresbrisees.expansion.ExpansionRegistry.FAMILIAR, fr.terresbrisees.expansion.ExpansionRegistry.CARAVAN,
                    fr.terresbrisees.expansion.ExpansionRegistry.ALLY)) {
                e.put(t.get(), fr.terresbrisees.expansion.Companion.attributes().build());
            }
            fr.terresbrisees.wildlife.Wildlife.attributes(e);
        });
        modBus.addListener(fr.terresbrisees.wildlife.Wildlife::placements);
        modBus.addListener(ModNetwork::register);
        modBus.addListener(ExternalDataPack::register);
        modBus.addListener(TerresBrisees::creativeTab);

        IEventBus bus = NeoForge.EVENT_BUS;
        bus.addListener(ContentLoader::register);
        bus.addListener(ModCommands::register);
        fr.terresbrisees.command.SpawnCommands.register(bus);
        BuildingManager.register(bus);
        fr.terresbrisees.building.Monuments.register(bus);
        Protection.register(bus);
        fr.terresbrisees.progression.ProgressionManager.register(bus);
        DungeonManager.register(bus);
        fr.terresbrisees.activity.ActivityManager.register(bus);
        fr.terresbrisees.completion.CompletionManager.register(bus);
        fr.terresbrisees.workshop.WorkshopManager.register(bus);
        fr.terresbrisees.expansion.ExpansionManager.register(bus);
        fr.terresbrisees.wildlife.Wildlife.listen(bus);
        fr.terresbrisees.wildlife.Landmarks.register(bus);
    }

    private static void creativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(ADVENTURE_BOOK.get());
            COMPASSES.values().forEach(i -> event.accept(i.get()));
        } else if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) {
            SHARDS.values().forEach(i -> event.accept(i.get()));
            RELICS.values().forEach(i -> event.accept(i.get()));
            JOURNAL_PAGES.values().forEach(i -> event.accept(i.get()));
            fr.terresbrisees.workshop.ExtensionItems.ALL.forEach(i -> event.accept(i.get()));
            fr.terresbrisees.expansion.ExpansionRegistry.ALL.forEach(i -> event.accept(i.get()));
            event.accept(fr.terresbrisees.wildlife.Wildlife.MARK.get());
            fr.terresbrisees.wildlife.Wildlife.DROPS.forEach(i -> event.accept(i.get()));
        } else if (event.getTabKey() == CreativeModeTabs.BUILDING_BLOCKS) {
            event.accept(HEART_CRYSTAL_ITEM.get());
            event.accept(PARADISE_PORTAL_ITEM.get());
            event.accept(HELLS_PORTAL_ITEM.get());
            event.accept(fr.terresbrisees.workshop.ExtensionItems.SHARD_GLASS_ITEM.get());
            fr.terresbrisees.expansion.ExpansionRegistry.BLOCK_ITEMS.forEach(i -> event.accept(i.get()));
            fr.terresbrisees.biome.BiomeBlocks.ITEMS.forEach(i -> event.accept(i.get()));
        }
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }
}
