package fr.terresbrisees.building;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.data.BuildingDefinition;
import fr.terresbrisees.data.ContentLoader;
import fr.terresbrisees.data.Schematic;
import fr.terresbrisees.network.Payloads;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Server-side authority for construction sites and completed buildings. */
public final class BuildingManager {
    public static final int MAX_PLACE_DISTANCE = 64;

    private static MinecraftServer server;
    private static WorldState state;
    private static int ticks;

    private BuildingManager() {}

    public static void register(IEventBus bus) {
        bus.addListener(BuildingManager::onStarted);
        bus.addListener(BuildingManager::onStopped);
        bus.addListener(BuildingManager::onTick);
        bus.addListener(BuildingManager::onLogin);
        bus.addListener(EventPriority.LOWEST, BuildingManager::onPlayerPlace);
    }

    public static WorldState state() {
        return state;
    }

    private static void onStarted(ServerStartedEvent event) {
        server = event.getServer();
        state = WorldState.get(server);
        rebindAll();
        for (Site site : state.sites.values()) {
            TerresBrisees.LOGGER.info("Bâtiment restauré : {}", describe(site));
        }
    }

    private static void onStopped(ServerStoppedEvent event) {
        server = null;
        state = null;
    }

    public static void onContentReloaded() {
        if (state == null) {
            return;
        }
        rebindAll();
        PacketDistributor.sendToAllPlayers(new Payloads.Content(ContentLoader.get()));
        PacketDistributor.sendToAllPlayers(fullSites());
    }

    private static void rebindAll() {
        for (Site site : state.sites.values()) {
            if (!site.bind(ContentLoader.get().buildings().get(site.building))) {
                TerresBrisees.LOGGER.warn("Définition absente pour le bâtiment {} niveau {}", site.building, site.level);
                continue;
            }
            recount(site, true);
            site.dirty = false;
        }
    }

    private static void recount(Site site, boolean loadChunks) {
        ServerLevel level = server.getLevel(site.dimension);
        if (level == null) {
            return;
        }
        for (int i = 0; i < site.positions.length; i++) {
            BlockPos pos = site.positions[i];
            if (loadChunks || level.isLoaded(pos)) {
                site.update(i, level.getBlockState(pos));
            }
        }
    }

    private static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || state == null) {
            return;
        }
        PacketDistributor.sendToPlayer(player, new Payloads.Content(ContentLoader.get()));
        PacketDistributor.sendToPlayer(player, fullSites());
        if (state.bookRecipients.add(player.getUUID())) {
            state.setDirty();
            giveBook(player);
            player.sendSystemMessage(Component.translatable("message.terres_brisees.book_received").withStyle(ChatFormatting.GOLD));
        }
    }

    public static boolean giveBook(ServerPlayer player) {
        Item book = TerresBrisees.ADVENTURE_BOOK.get();
        if (player.getInventory().contains(s -> s.is(book))) {
            return false;
        }
        player.getInventory().placeItemBackInInventory(new ItemStack(book));
        return true;
    }

    private static void onTick(ServerTickEvent.Post event) {
        if (state == null) {
            return;
        }
        ticks++;
        if (ticks % 100 == 0) {
            for (Site site : state.sites.values()) {
                if (site.bound() && !site.completed) {
                    recount(site, false);
                }
            }
        }
        if (ticks % 5 == 0) {
            List<Payloads.SiteView> changed = new ArrayList<>();
            for (Site site : state.sites.values()) {
                if (site.dirty && site.bound()) {
                    site.dirty = false;
                    changed.add(view(site));
                }
            }
            if (!changed.isEmpty()) {
                PacketDistributor.sendToAllPlayers(new Payloads.Sites(false, changed, List.of()));
            }
        }
    }

    /** Called from the Level mixin after any block change on the server. */
    public static void onBlockChanged(ServerLevel level, BlockPos pos, BlockState now) {
        if (state == null || state.sites.isEmpty()) {
            return;
        }
        for (Site site : state.sites.values()) {
            if (site.completed || site.dimension != level.dimension() || !site.bounds.isInside(pos)) {
                continue;
            }
            int i = site.index.get(pos.asLong());
            if (i >= 0) {
                site.update(i, now);
            }
        }
    }

    private static void onPlayerPlace(BlockEvent.EntityPlaceEvent event) {
        if (state == null || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        for (Site site : state.sites.values()) {
            if (site.completed || site.started || site.dimension != player.level().dimension()) {
                continue;
            }
            int i = site.index.get(event.getPos().asLong());
            if (i >= 0 && Schematic.matches(site.expected[i], event.getPlacedBlock())) {
                site.started = true;
                site.dirty = true;
                state.setDirty();
            }
        }
    }

    public static void place(ServerPlayer player, Identifier id, BlockPos origin, Rotation rotation) {
        if (state == null) {
            return;
        }
        BuildingDefinition def = ContentLoader.get().buildings().get(id);
        if (def == null || !def.first().unlockedAtStart()) {
            error(player, "unknown_building");
            return;
        }
        Site existing = state.sites.get(id);
        if (existing != null && !canRelocate(existing, player)) {
            error(player, "already_placed", Component.translatable(def.name()));
            return;
        }
        ServerLevel level = player.level();
        BoundingBox box = Site.boundsOf(origin, def.footprint(), rotation);
        if (box.getCenter().distSqr(player.blockPosition()) > MAX_PLACE_DISTANCE * MAX_PLACE_DISTANCE) {
            error(player, "too_far");
            return;
        }
        if (box.minY() < level.getMinY() || box.maxY() > level.getMaxY()
                || !level.getWorldBorder().isWithinBounds(origin)
                || !level.getWorldBorder().isWithinBounds(new BlockPos(box.maxX(), box.maxY(), box.maxZ()))) {
            error(player, "out_of_world");
            return;
        }
        for (Site other : state.sites.values()) {
            if (other != existing && other.bound() && other.dimension == level.dimension() && other.bounds.intersects(box)) {
                error(player, "overlap", Component.translatable(other.definition.name()));
                return;
            }
        }
        Site site;
        if (existing != null) {
            site = existing;
            site.dimension = level.dimension();
            site.origin = origin.immutable();
            site.rotation = rotation;
        } else {
            site = new Site(id, def.first().level(), level.dimension(), origin.immutable(), rotation,
                    player.getUUID(), player.getScoreboardName(), false, false, false);
            state.sites.put(id, site);
        }
        site.bind(def);
        recount(site, true);
        state.setDirty();
        sync(site);
        TerresBrisees.LOGGER.info("Chantier {} : {}", existing != null ? "déplacé" : "ouvert", describe(site));
        TerresBrisees.LOGGER.info("Matériaux restants pour {} : {}", id, materialsText(site));
        broadcast(Component.translatable(existing != null ? "message.terres_brisees.moved" : "message.terres_brisees.placed",
                player.getScoreboardName(), Component.translatable(def.name())).withStyle(ChatFormatting.AQUA));
    }

    private static boolean canRelocate(Site site, ServerPlayer player) {
        return !site.completed && !site.started && site.placer.equals(player.getUUID());
    }

    public static void validate(ServerPlayer player, Identifier id) {
        if (state == null) {
            return;
        }
        Site site = state.sites.get(id);
        if (site == null || !site.bound() || site.completed) {
            error(player, "no_site");
            return;
        }
        recount(site, true);
        if (!site.ready()) {
            error(player, "not_ready", site.positions.length - site.doneCount);
            return;
        }
        if (!player.hasInfiniteMaterials()) {
            Inventory inv = player.getInventory();
            for (BuildingDefinition.Cost cost : site.levelDefinition.cost()) {
                if (count(inv, cost.item()) < cost.count()) {
                    error(player, "missing_cost", cost.count(), new ItemStack(cost.item()).getHoverName());
                    return;
                }
            }
            for (BuildingDefinition.Cost cost : site.levelDefinition.cost()) {
                consume(inv, cost.item(), cost.count());
            }
        }
        site.completed = true;
        site.unlocked = false;
        state.setDirty();
        sync(site);
        TerresBrisees.LOGGER.info("Bâtiment validé par {} : {}", player.getScoreboardName(), describe(site));
        broadcast(Component.translatable("message.terres_brisees.validated",
                player.getScoreboardName(), Component.translatable(site.definition.name()), site.level)
                .withStyle(ChatFormatting.GREEN));
    }

    public static int count(Inventory inv, Item item) {
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(item)) {
                n += s.getCount();
            }
        }
        return n;
    }

    private static void consume(Inventory inv, Item item, int amount) {
        for (int i = 0; i < inv.getContainerSize() && amount > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(item)) {
                int take = Math.min(amount, s.getCount());
                s.shrink(take);
                amount -= take;
            }
        }
        inv.setChanged();
    }

    public static void setUnlocked(Site site, boolean unlocked) {
        site.unlocked = unlocked;
        state.setDirty();
        sync(site);
        TerresBrisees.LOGGER.info("Protection modifiée : {}", describe(site));
    }

    public static void remove(Site site) {
        state.sites.remove(site.building);
        state.setDirty();
        PacketDistributor.sendToAllPlayers(new Payloads.Sites(false, List.of(), List.of(site.building)));
        TerresBrisees.LOGGER.info("Bâtiment retiré : {}", site.building);
    }

    public static int fill(Site site) {
        ServerLevel level = server.getLevel(site.dimension);
        if (level == null || site.completed) {
            return 0;
        }
        int n = 0;
        for (int i = 0; i < site.positions.length; i++) {
            if (!Schematic.matches(site.expected[i], level.getBlockState(site.positions[i]))) {
                level.setBlock(site.positions[i], site.expected[i], Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                n++;
            }
        }
        site.started = true;
        state.setDirty();
        recount(site, true);
        sync(site);
        return n;
    }

    private static void sync(Site site) {
        site.dirty = false;
        PacketDistributor.sendToAllPlayers(new Payloads.Sites(false, List.of(view(site)), List.of()));
    }

    private static Payloads.Sites fullSites() {
        return new Payloads.Sites(true, state.sites.values().stream().filter(Site::bound).map(BuildingManager::view).toList(), List.of());
    }

    private static Payloads.SiteView view(Site s) {
        List<Payloads.Material> remaining = s.completed ? List.of() : s.remaining().entrySet().stream()
                .map(e -> new Payloads.Material(e.getKey(), e.getValue()))
                .sorted(Comparator.comparingInt(Payloads.Material::count).reversed())
                .toList();
        return new Payloads.SiteView(s.building, s.level, s.dimension, s.origin, s.rotation, s.placer, s.placerName,
                s.completed, s.unlocked, s.started, s.doneCount, s.positions.length, remaining);
    }

    public static String describe(Site s) {
        String status = !s.completed ? "chantier en cours" : s.unlocked ? "terminé, déverrouillé" : "terminé, verrouillé";
        return s.building + " niveau " + s.level + " [" + status + "] en " + s.origin.toShortString()
                + " (" + s.rotation.getSerializedName() + "), posé par " + s.placerName
                + ", " + s.doneCount + "/" + s.positions.length + " blocs";
    }

    public static String materialsText(Site s) {
        String text = s.remaining().entrySet().stream()
                .sorted((a, b) -> b.getValue() - a.getValue())
                .map(e -> BuiltInRegistries.ITEM.getKey(e.getKey()).getPath() + " x" + e.getValue())
                .collect(Collectors.joining(", "));
        return text.isEmpty() ? "aucun" : text;
    }

    private static void broadcast(Component message) {
        server.getPlayerList().broadcastSystemMessage(message, false);
    }

    private static void error(ServerPlayer player, String key, Object... args) {
        player.sendSystemMessage(Component.translatable("message.terres_brisees." + key, args).withStyle(ChatFormatting.RED));
    }
}
