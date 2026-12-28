package fr.terresbrisees;

import com.mojang.logging.LogUtils;
import fr.terresbrisees.book.AdventureBookItem;
import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.building.Protection;
import fr.terresbrisees.command.ModCommands;
import fr.terresbrisees.data.ContentLoader;
import fr.terresbrisees.data.ExternalDataPack;
import fr.terresbrisees.network.ModNetwork;
import net.minecraft.resources.Identifier;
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

    public TerresBrisees(IEventBus modBus) {
        ITEMS.register(modBus);
        modBus.addListener(ModNetwork::register);
        modBus.addListener(ExternalDataPack::register);
        modBus.addListener(TerresBrisees::creativeTab);

        IEventBus bus = NeoForge.EVENT_BUS;
        bus.addListener(ContentLoader::register);
        bus.addListener(ModCommands::register);
        BuildingManager.register(bus);
        Protection.register(bus);
        fr.terresbrisees.progression.ProgressionManager.register(bus);
    }

    private static void creativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(ADVENTURE_BOOK.get());
        }
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }
}
