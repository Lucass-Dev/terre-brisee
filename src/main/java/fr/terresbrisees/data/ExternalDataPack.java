package fr.terresbrisees.data;

import fr.terresbrisees.TerresBrisees;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackCompatibility;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.world.flag.FeatureFlagSet;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.event.AddPackFindersEvent;

/**
 * Exposes config/terres_brisees/datapack as a high-priority datapack, so that
 * buildings, costs and schematics can be overridden without rebuilding the mod.
 */
public final class ExternalDataPack {
    private ExternalDataPack() {}

    public static void register(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.SERVER_DATA) {
            return;
        }
        Path root = FMLPaths.CONFIGDIR.get().resolve(TerresBrisees.MOD_ID).resolve("datapack");
        try {
            Files.createDirectories(root.resolve("data").resolve(TerresBrisees.MOD_ID));
        } catch (IOException e) {
            TerresBrisees.LOGGER.error("Impossible de créer {}", root, e);
            return;
        }
        Component title = Component.translatable("pack.terres_brisees.external");
        event.addRepositorySource(consumer -> consumer.accept(new Pack(
                new PackLocationInfo("mod/terres_brisees_config", title, PackSource.BUILT_IN, Optional.empty()),
                new PathPackResources.PathResourcesSupplier(root),
                new Pack.Metadata(title, PackCompatibility.COMPATIBLE, FeatureFlagSet.of(), List.of(), true),
                new PackSelectionConfig(true, Pack.Position.TOP, true))));
    }
}
