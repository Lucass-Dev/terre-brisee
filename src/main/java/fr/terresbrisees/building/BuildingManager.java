package fr.terresbrisees.building;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.data.BuildingDefinition;
import fr.terresbrisees.data.ContentLoader;
import fr.terresbrisees.data.MoveCost;
import fr.terresbrisees.data.Schematic;
import fr.terresbrisees.data.StorageDefinition;
import fr.terresbrisees.network.Payloads;
import fr.terresbrisees.progression.ProgressionManager;
import fr.terresbrisees.storage.Refund;
import fr.terresbrisees.storage.Storage;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Server-side authority for construction sites, completed buildings and the storage room. */
public final class BuildingManager {
    public static final int MAX_PLACE_DISTANCE = 64;

    private static MinecraftServer server;
    private static WorldState state;
    private static int ticks;
    private static boolean tracking = true;
    private static final java.util.Set<Identifier> POURED = new java.util.HashSet<>();

    private BuildingManager() {}

    public static void register(IEventBus bus) {
        bus.addListener(BuildingManager::onStarted);
        bus.addListener(BuildingManager::onStopped);
        bus.addListener(BuildingManager::onTick);
        bus.addListener(BuildingManager::onLogin);
        bus.addListener(BuildingManager::onLogout);
        bus.addListener(EventPriority.LOWEST, BuildingManager::onPlayerPlace);
    }

    public static MinecraftServer server() {
        return server;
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
        ProgressionManager.refresh();
        fr.terresbrisees.shard.DungeonManager.start();
    }

    private static void onStopped(ServerStoppedEvent event) {
        server = null;
        state = null;
        SiteClearance.reset();
    }

    public static void onContentReloaded() {
        if (state == null) {
            return;
        }
        rebindAll();
        PacketDistributor.sendToAllPlayers(new Payloads.Content(ContentLoader.get()));
        PacketDistributor.sendToAllPlayers(fullSites());
        syncStorage();
        ProgressionManager.refresh();
        fr.terresbrisees.shard.DungeonManager.start();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            ProgressionManager.sync(p);
        }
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
        StorageDefinition def = ContentLoader.get().storage();
        if (def != null) {
            state.storage.sort(def);
        }
    }

    private static void recount(Site site, boolean loadChunks) {
        recount(site, loadChunks, false);
    }

    private static void recount(Site site, boolean loadChunks, boolean workOnly) {
        ServerLevel level = server.getLevel(site.dimension);
        if (level == null) {
            return;
        }
        for (int i = 0; i < site.positions.length; i++) {
            if (workOnly && site.kept[i] && site.done[i]) {
                continue;
            }
            BlockPos pos = site.positions[i];
            if (loadChunks || level.isLoaded(pos)) {
                track(site, i, level.getBlockState(pos));
            }
        }
        for (long key : site.removals.keySet().toLongArray()) {
            BlockPos pos = BlockPos.of(key);
            if (loadChunks || level.isLoaded(pos)) {
                site.updateRemoval(key, level.getBlockState(pos));
            }
        }
        if (!site.contributions.isEmpty()) {
            var it = site.contributions.long2ObjectEntrySet().iterator();
            while (it.hasNext()) {
                int i = site.index.get(it.next().getLongKey());
                if (i < 0 || site.kept[i]) {
                    it.remove();
                    state.setDirty();
                }
            }
        }
    }

    private static void track(Site site, int i, BlockState actual) {
        site.update(i, actual);
        if (!site.done[i] && site.contributions.remove(site.positions[i].asLong()) != null) {
            site.dirty = true;
            state.setDirty();
        }
    }

    private static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || state == null) {
            return;
        }
        PacketDistributor.sendToPlayer(player, new Payloads.Content(ContentLoader.get()));
        PacketDistributor.sendToPlayer(player, fullSites());
        PacketDistributor.sendToPlayer(player, storageView());
        syncRefunds(player);
        ProgressionManager.sync(player);
        fr.terresbrisees.shard.DungeonManager.onLogin(player);
        fr.terresbrisees.activity.ActivityManager.onLogin(player);
        fr.terresbrisees.completion.CompletionManager.onLogin(player);
        fr.terresbrisees.workshop.WorkshopManager.onLogin(player);
        if (state.bookRecipients.add(player.getUUID())) {
            state.setDirty();
            giveBook(player);
            player.sendSystemMessage(msg("book_received").withStyle(ChatFormatting.GOLD));
        }
        markVotes();
    }

    private static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (state != null) {
            markVotes();
        }
    }

    private static void markVotes() {
        for (Site site : state.sites.values()) {
            if (site.vote != null) {
                site.dirty = true;
            }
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
        if (!POURED.isEmpty()) {
            for (Identifier id : List.copyOf(POURED)) {
                Site site = state.sites.get(id);
                ServerLevel level = site == null ? null : server.getLevel(site.dimension);
                if (level != null) {
                    DesignWork.fillPools(level, site);
                    recount(site, false);
                }
            }
            POURED.clear();
        }
        if (ticks % 100 == 0) {
            for (Site site : state.sites.values()) {
                if (site.bound() && !site.completed) {
                    // Blocks carried over in a monument are protected and tracked; they are only rechecked now and then.
                    recount(site, false, site.monument() && ticks % 1200 != 0);
                }
            }
        }
        if (ticks % 20 == 0) {
            for (Site site : List.copyOf(state.sites.values())) {
                if (site.vote != null && site.bound()) {
                    site.vote.remaining -= 20;
                    if (site.vote.remaining <= 0) {
                        endVote(site);
                    } else {
                        evaluateVote(site);
                        site.dirty = true;
                    }
                }
            }
        }
        if (ticks % 5 == 0) {
            for (Site site : state.sites.values()) {
                if (site.bound() && !site.completed) {
                    ServerLevel level = server.getLevel(site.dimension);
                    if (level != null) {
                        SiteClearance.sweep(level, site);
                    }
                }
            }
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
        if (!tracking || state == null || state.sites.isEmpty()) {
            return;
        }
        for (Site site : state.sites.values()) {
            if (site.completed || site.dimension != level.dimension() || !site.bounds.isInside(pos)) {
                continue;
            }
            long key = pos.asLong();
            int i = site.index.get(key);
            if (i >= 0) {
                track(site, i, now);
                if (now.is(Blocks.WATER) && site.expected[i].is(Blocks.WATER) && site.definition.designed()) {
                    POURED.add(site.building);
                }
            } else if (site.removals.containsKey(key)) {
                site.updateRemoval(key, now);
            }
        }
    }

    private static void onPlayerPlace(BlockEvent.EntityPlaceEvent event) {
        if (state == null || event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            for (BlockSnapshot snap : multi.getReplacedBlockSnapshots()) {
                record(player, snap.getPos(), player.level().getBlockState(snap.getPos()));
            }
        } else {
            record(player, event.getPos(), event.getPlacedBlock());
        }
    }

    private static void record(ServerPlayer player, BlockPos pos, BlockState placed) {
        for (Site site : state.sites.values()) {
            if (site.completed || site.dimension != player.level().dimension()) {
                continue;
            }
            int i = site.index.get(pos.asLong());
            if (i >= 0 && !site.kept[i] && Schematic.matches(site.expected[i], placed)) {
                site.started = true;
                site.update(i, placed);
                site.contributions.put(pos.asLong(), player.getUUID());
                site.names.put(player.getUUID(), player.getScoreboardName());
                site.dirty = true;
                state.setDirty();
            }
        }
    }

    // ---------------------------------------------------------------- requirements

    public static int levelOf(Identifier building) {
        Site s = state.sites.get(building);
        return s == null ? 0 : s.effectiveLevel();
    }

    private static boolean met(BuildingDefinition.Requirement r) {
        return levelOf(r.building()) >= r.level();
    }

    private static boolean available(BuildingDefinition def) {
        return ProgressionManager.unlocked(def, def.first());
    }

    public static void sendSchematic(ServerPlayer player, Identifier id, int level, boolean legacy) {
        BuildingDefinition def = ContentLoader.get().buildings().get(id);
        def = def == null ? null : def.plan(!legacy);
        BuildingDefinition.Level lv = def == null ? null : def.level(level);
        if (lv != null) {
            PacketDistributor.sendToPlayer(player, new Payloads.SchematicData(id, level, lv.ref().forClient(), legacy));
        }
    }

    private static boolean checkRequirements(ServerPlayer player, BuildingDefinition.Level lv) {
        for (var r : lv.requires()) {
            if (!met(r)) {
                error(player, "missing_requirement", name(r.building()), r.level());
                return false;
            }
        }
        return true;
    }

    // ---------------------------------------------------------------- placement

    private static boolean checkLocation(ServerPlayer player, BuildingDefinition def, BlockPos origin, Rotation rotation, Site self) {
        BoundingBox box = Site.boundsOf(origin, def.footprint(), rotation);
        int reach = MAX_PLACE_DISTANCE + (def.designed() ? Math.max(box.getXSpan(), box.getZSpan()) / 2 : 0);
        BlockPos from = player.blockPosition();
        // A monument is measured from its nearest edge at ground level: its center can be far and high.
        double away = def.monument() != null
                ? new BlockPos(Math.clamp(from.getX(), box.minX(), box.maxX()), box.minY(), Math.clamp(from.getZ(), box.minZ(), box.maxZ())).distSqr(from)
                : box.getCenter().distSqr(from);
        if (away > reach * reach) {
            error(player, "too_far");
            return false;
        }
        var problem = locationProblem(player.level(), def, origin, rotation, self);
        if (problem != null) {
            player.sendSystemMessage(problem.withStyle(ChatFormatting.RED));
            return false;
        }
        return true;
    }

    /** Why a building cannot stand here, or null when the spot is free. */
    public static net.minecraft.network.chat.MutableComponent locationProblem(ServerLevel level, BuildingDefinition def,
            BlockPos origin, Rotation rotation, Site self) {
        BoundingBox box = Site.boundsOf(origin, def.footprint(), rotation);
        if (box.minY() < level.getMinY() || box.maxY() > level.getMaxY()
                || !level.getWorldBorder().isWithinBounds(origin)
                || !level.getWorldBorder().isWithinBounds(new BlockPos(box.maxX(), box.maxY(), box.maxZ()))) {
            if (def.monument() != null && box.maxY() > level.getMaxY()) {
                return msg("too_high", Component.translatable(def.name()), level.getMaxY() - def.footprint().getY() + 1 + def.sink());
            }
            return msg("out_of_world");
        }
        for (Site other : state.sites.values()) {
            if (other != self && other.bound() && other.dimension == level.dimension() && other.bounds.intersects(box)) {
                return msg("overlap", Component.translatable(other.definition.name()));
            }
        }
        var dungeon = fr.terresbrisees.shard.DungeonManager.intersecting(level.dimension(), box);
        if (dungeon != null) {
            return msg("overlap", Component.translatable(dungeon.dungeon().name()));
        }
        return null;
    }

    public static void place(ServerPlayer player, Identifier id, BlockPos origin, Rotation rotation) {
        if (state == null) {
            return;
        }
        BuildingDefinition def = ContentLoader.get().buildings().get(id);
        if (def == null || !available(def)) {
            error(player, "unknown_building");
            return;
        }
        Site existing = state.sites.get(id);
        if (existing != null && !canRelocate(existing, player)) {
            error(player, "already_placed", Component.translatable(def.name()));
            return;
        }
        if (existing == null && !checkRequirements(player, def.first())) {
            return;
        }
        if (!checkLocation(player, def, origin, rotation, existing)) {
            return;
        }
        ServerLevel level = player.level();
        Site site;
        if (existing != null) {
            site = existing;
            ServerLevel old = server.getLevel(site.dimension);
            if (old != null) {
                DesignWork.restoreGround(old, site);
            }
            site.dimension = level.dimension();
            site.origin = origin.immutable();
            site.rotation = rotation;
        } else {
            site = new Site(id, def.first().level(), level.dimension(), origin.immutable(), rotation,
                    player.getUUID(), player.getScoreboardName(), false, false, false);
            state.sites.put(id, site);
        }
        site.designed = def.designed();
        site.bind(def);
        DesignWork.prepare(level, site);
        DesignWork.fillPools(level, site);
        recount(site, true);
        SiteClearance.sweep(level, site);
        state.setDirty();
        sync(site);
        TerresBrisees.LOGGER.info("Chantier {} : {}", existing != null ? "déplacé" : "ouvert", describe(site));
        TerresBrisees.LOGGER.info("Matériaux restants pour {} : {}", id, materialsText(site));
        broadcast(msg(existing != null ? "moved" : "placed", player.getScoreboardName(), name(id)).withStyle(ChatFormatting.AQUA));
    }

    private static boolean canRelocate(Site site, ServerPlayer player) {
        return !site.completed && !site.started && !site.upgrading() && site.placer.equals(player.getUUID());
    }

    public static void handle(ServerPlayer player, Payloads.Action action) {
        if (state == null) {
            return;
        }
        Site site = state.sites.get(action.building());
        if (site == null || !site.bound()) {
            error(player, "no_site");
            return;
        }
        switch (action.kind()) {
            case VALIDATE -> validate(player, site);
            case UPGRADE -> upgrade(player, site);
            case CANCEL -> requestCancel(player, site);
            case VOTE_YES -> vote(player, site, true);
            case VOTE_NO -> vote(player, site, false);
        }
    }

    // ---------------------------------------------------------------- upgrades

    private static void upgrade(ServerPlayer player, Site site) {
        if (!site.completed) {
            error(player, "no_site");
            return;
        }
        BuildingDefinition.Level next = site.definition.next(site.level);
        if (next == null) {
            error(player, "max_level");
            return;
        }
        if (!ProgressionManager.unlocked(site.definition, next)) {
            error(player, "level_locked", next.level());
            TerresBrisees.LOGGER.info("Amélioration refusée pour {} niveau {} : schéma verrouillé", site.building, next.level());
            return;
        }
        if (!checkRequirements(player, next)) {
            return;
        }
        ServerLevel level = server.getLevel(site.dimension);
        if (level == null) {
            return;
        }
        BuildingDefinition current = ContentLoader.get().buildings().getOrDefault(site.building, site.definition);
        BlockPos moved = null;
        if (!site.definition.designed() && current.renews()) {
            moved = DesignWork.findOrigin(level, site, current);
            if (moved == null) {
                error(player, "no_room_for_design", name(site.building));
                return;
            }
        }
        closeMenus(level, site.bounds);
        int previous = site.level;
        LongOpenHashSet before = new LongOpenHashSet(site.index.keySet());
        site.clearWork();
        site.previousLevel = previous;
        site.level = next.level();
        site.completed = false;
        site.unlocked = false;
        site.started = true;
        site.placer = player.getUUID();
        site.placerName = player.getScoreboardName();
        if (moved != null) {
            site.legacyOrigin = site.origin;
            site.origin = moved;
            site.designed = true;
        }
        site.bind(current);
        // Replaced blocks of the previous level are held aside so that cancelling can restore them.
        tracking = false;
        try {
            for (long key : before) {
                int i = site.index.get(key);
                if (i >= 0 && site.kept[i]) {
                    continue;
                }
                BlockPos pos = BlockPos.of(key);
                BlockState old = level.getBlockState(pos);
                if (old.isAir()) {
                    continue;
                }
                site.snapshots.add(new Site.Snapshot(pos, old, Optional.ofNullable(BlockWrites.capture(level, pos))));
                BlockWrites.write(level, pos, Blocks.AIR.defaultBlockState(), null);
            }
            DesignWork.prepare(level, site);
            if (moved != null) {
                DesignWork.reuse(level, site);
            }
            DesignWork.fillPools(level, site);
        } finally {
            tracking = true;
        }
        recount(site, true);
        SiteClearance.sweep(level, site);
        state.setDirty();
        sync(site);
        TerresBrisees.LOGGER.info("Amélioration lancée : {} ({} ancien(s) bloc(s) mis de côté)", describe(site), site.snapshots.size());
        TerresBrisees.LOGGER.info("Matériaux restants pour {} : {}", site.building, materialsText(site));
        broadcast(msg("upgrade_started", player.getScoreboardName(), name(site.building), site.level).withStyle(ChatFormatting.AQUA));
        if (moved != null) {
            TerresBrisees.LOGGER.info("Passage au nouveau plan pour {} : {} bloc(s) de l'ancien bâtiment réutilisé(s)",
                    site.building, site.reused.size());
            broadcast(msg("design_migration", name(site.building), site.bounds.getCenter().atY(moved.getY()).toShortString(),
                    site.reused.size()).withStyle(ChatFormatting.AQUA));
        }
    }

    private static void validate(ServerPlayer player, Site site) {
        if (site.completed) {
            error(player, "no_site");
            return;
        }
        recount(site, true);
        if (!site.ready()) {
            error(player, "not_ready", site.total() - site.progress());
            return;
        }
        if (!pay(player, site.levelDefinition.cost())) {
            String missing = site.levelDefinition.cost().stream()
                    .filter(c -> count(player.getInventory(), c.item()) < c.count())
                    .map(c -> BuiltInRegistries.ITEM.getKey(c.item()).getPath() + " x" + c.count())
                    .collect(Collectors.joining(", "));
            TerresBrisees.LOGGER.info("Validation refusée pour {} niveau {} : il manque {}", site.building, site.level, missing);
            return;
        }
        if (!site.levelDefinition.cost().isEmpty()) {
            TerresBrisees.LOGGER.info("Coût payé pour {} niveau {} : {}", site.building, site.level,
                    site.levelDefinition.cost().stream()
                            .map(c -> BuiltInRegistries.ITEM.getKey(c.item()).getPath() + " x" + c.count())
                            .collect(Collectors.joining(", ")));
        }
        List<Refund.Line> salvage = new ArrayList<>();
        ServerLevel level = server.getLevel(site.dimension);
        if (site.upgrading() && level != null) {
            Map<Item, Integer> used = DesignWork.reusedItems(site);
            for (Site.Snapshot s : site.snapshots) {
                int n = Schematic.itemCount(s.state());
                Item item = Schematic.item(s.state());
                int spent = Math.min(n, used.getOrDefault(item, 0));
                if (spent > 0) {
                    used.merge(item, -spent, Integer::sum);
                    n -= spent;
                }
                if (n > 0) {
                    addLine(salvage, new ItemStack(item), n);
                }
                for (ItemStack c : BlockWrites.contents(level, s.pos(), s.state(), s.entity().orElse(null))) {
                    addLine(salvage, c, c.getCount());
                }
            }
        }
        if (level != null) {
            DesignWork.backfill(level, site);
            DesignWork.finish(level, site);
        }
        site.completed = true;
        site.unlocked = false;
        site.clearWork();
        site.bind(site.definition);
        recount(site, true);
        state.setDirty();
        sync(site);
        syncStorage();
        TerresBrisees.LOGGER.info("Bâtiment validé par {} : {}", player.getScoreboardName(), describe(site));
        broadcast(msg("validated", player.getScoreboardName(), name(site.building), site.level).withStyle(ChatFormatting.GREEN));
        if (site.monument()) {
            for (BuildingDefinition.Lift lift : site.definition.monument().lifts()) {
                if (lift.level() == site.level) {
                    broadcast(msg("lift_open", name(site.building), site.world(lift.from()).toShortString()).withStyle(ChatFormatting.LIGHT_PURPLE));
                    break;
                }
            }
        }
        ProgressionManager.refresh();
        fr.terresbrisees.completion.CompletionManager.refresh();
        if (!salvage.isEmpty()) {
            Refund refund = new Refund(state.nextRefund++, player.getUUID(), site.building, false, salvage);
            state.refunds.add(refund);
            syncRefunds(player);
            player.sendSystemMessage(msg("salvage_ready", refund.total()).withStyle(ChatFormatting.GOLD));
        }
    }

    private static void addLine(List<Refund.Line> lines, ItemStack stack, int count) {
        for (int i = 0; i < lines.size(); i++) {
            Refund.Line l = lines.get(i);
            if (ItemStack.isSameItemSameComponents(l.template(), stack)) {
                lines.set(i, new Refund.Line(l.template(), l.count() + count));
                return;
            }
        }
        lines.add(new Refund.Line(stack.copyWithCount(1), count));
    }

    public static boolean pay(ServerPlayer player, List<BuildingDefinition.Cost> costs) {
        if (player.hasInfiniteMaterials()) {
            return true;
        }
        Inventory inv = player.getInventory();
        for (BuildingDefinition.Cost cost : costs) {
            if (count(inv, cost.item()) < cost.count()) {
                error(player, "missing_cost", cost.count(), new ItemStack(cost.item()).getHoverName());
                return false;
            }
        }
        for (BuildingDefinition.Cost cost : costs) {
            consume(inv, cost.item(), cost.count());
        }
        return true;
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

    public static void consume(Inventory inv, Item item, int amount) {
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

    /** Like {@link #count}, ignoring worn equipment and anything enchanted or renamed, which a player would not want to give away. */
    public static int countPlain(Inventory inv, Item item) {
        int n = 0;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(item) && plain(s)) {
                n += s.getCount();
            }
        }
        return n;
    }

    public static void consumePlain(Inventory inv, Item item, int amount) {
        for (int i = 0; i < Inventory.INVENTORY_SIZE && amount > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(item) && plain(s)) {
                int take = Math.min(amount, s.getCount());
                s.shrink(take);
                amount -= take;
            }
        }
        inv.setChanged();
    }

    public static boolean plain(ItemStack s) {
        return !s.isEnchanted() && !s.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME);
    }

    // ---------------------------------------------------------------- cancellation

    private static boolean soleContributor(Site site, UUID player) {
        for (UUID c : site.contributions.values()) {
            if (!c.equals(player)) {
                return false;
            }
        }
        return true;
    }

    private static void requestCancel(ServerPlayer player, Site site) {
        if (site.completed) {
            error(player, "no_site");
            return;
        }
        recount(site, true);
        if (site.placer.equals(player.getUUID()) && soleContributor(site, player.getUUID())) {
            cancel(site);
            return;
        }
        if (site.vote != null) {
            vote(player, site, true);
            return;
        }
        site.vote = new Vote(player.getScoreboardName());
        site.vote.ballots.put(player.getUUID(), true);
        state.setDirty();
        TerresBrisees.LOGGER.info("Vote d'annulation ouvert par {} pour {}", player.getScoreboardName(), site.building);
        broadcast(msg("vote_started", player.getScoreboardName(), name(site.building)).withStyle(ChatFormatting.YELLOW));
        if (!evaluateVote(site)) {
            sync(site);
        }
    }

    private static void vote(ServerPlayer player, Site site, boolean yes) {
        if (site.vote == null) {
            error(player, "no_vote");
            return;
        }
        site.vote.ballots.put(player.getUUID(), yes);
        state.setDirty();
        TerresBrisees.LOGGER.info("{} vote {} pour l'annulation de {}", player.getScoreboardName(), yes ? "oui" : "non", site.building);
        if (!evaluateVote(site)) {
            sync(site);
        }
    }

    private record Tally(int yes, int no, int voters) {
        int needed() {
            return voters / 2 + 1;
        }
    }

    private static Tally tally(Vote vote) {
        int yes = 0, no = 0;
        List<ServerPlayer> online = server.getPlayerList().getPlayers();
        for (ServerPlayer p : online) {
            Boolean b = vote.ballots.get(p.getUUID());
            if (b != null) {
                if (b) {
                    yes++;
                } else {
                    no++;
                }
            }
        }
        return new Tally(yes, no, online.size());
    }

    /** Returns true when the vote ended. */
    private static boolean evaluateVote(Site site) {
        Tally t = tally(site.vote);
        if (t.voters() == 0) {
            return false;
        }
        if (t.yes() >= t.needed()) {
            TerresBrisees.LOGGER.info("Vote d'annulation accepté pour {} ({}/{})", site.building, t.yes(), t.voters());
            cancel(site);
            return true;
        }
        if (t.voters() - t.no() < t.needed()) {
            endVote(site);
            return true;
        }
        return false;
    }

    private static void endVote(Site site) {
        site.vote = null;
        state.setDirty();
        sync(site);
        TerresBrisees.LOGGER.info("Vote d'annulation rejeté pour {}", site.building);
        broadcast(msg("vote_failed", name(site.building)).withStyle(ChatFormatting.YELLOW));
    }

    private static void cancel(Site site) {
        ServerLevel level = server.getLevel(site.dimension);
        if (level == null) {
            return;
        }
        closeMenus(level, site.bounds);
        recount(site, true);
        boolean refundable = storageCapacity() > 0;
        Map<UUID, Map<Item, Integer>> owed = new LinkedHashMap<>();
        for (var e : site.contributions.long2ObjectEntrySet()) {
            int i = site.index.get(e.getLongKey());
            if (i < 0 || !site.done[i]) {
                continue;
            }
            int n = Schematic.itemCount(site.expected[i]);
            if (n > 0) {
                owed.computeIfAbsent(e.getValue(), k -> new LinkedHashMap<>())
                        .merge(Schematic.item(site.expected[i]), n, Integer::sum);
            }
        }
        Map<UUID, String> names = new HashMap<>(site.names);
        Identifier id = site.building;
        boolean upgrade = site.upgrading();

        tracking = false;
        try {
            for (int i = 0; i < site.positions.length; i++) {
                if (site.done[i] && !site.kept[i]) {
                    // Ground that was already there before the work began stays.
                    long key = site.positions[i].asLong();
                    if (site.sunk(site.positions[i]) && !site.contributions.containsKey(key) && !site.reused.contains(key)) {
                        continue;
                    }
                    BlockWrites.clear(level, site.positions[i]);
                }
            }
            DesignWork.restoreGround(level, site);
            if (upgrade) {
                for (Site.Snapshot s : site.snapshots) {
                    BlockState now = level.getBlockState(s.pos());
                    if (!now.isAir()) {
                        Protection.bypass(() -> level.destroyBlock(s.pos(), true));
                    }
                    BlockWrites.write(level, s.pos(), s.state(), s.entity().orElse(null));
                }
            }
        } finally {
            tracking = true;
        }

        if (upgrade) {
            boolean migrated = site.migrating();
            site.level = site.previousLevel;
            site.completed = true;
            if (migrated) {
                site.origin = site.legacyOrigin;
                site.designed = false;
            }
            site.clearWork();
            site.bind(site.definition);
            recount(site, true);
            SiteClearance.rescue(level, site);
            sync(site);
            TerresBrisees.LOGGER.info("Amélioration annulée, niveau précédent restauré : {}", describe(site));
        } else {
            remove(site);
            TerresBrisees.LOGGER.info("Chantier annulé : {}", id);
        }
        state.setDirty();
        broadcast(msg(upgrade ? "upgrade_cancelled" : "cancelled", name(id)).withStyle(ChatFormatting.YELLOW));

        for (var e : owed.entrySet()) {
            String who = names.getOrDefault(e.getKey(), e.getKey().toString());
            String text = e.getValue().entrySet().stream()
                    .map(m -> BuiltInRegistries.ITEM.getKey(m.getKey()).getPath() + " x" + m.getValue())
                    .collect(Collectors.joining(", "));
            if (!refundable) {
                TerresBrisees.LOGGER.info("Ressources perdues pour {} : {}", who, text);
                continue;
            }
            List<Refund.Line> lines = e.getValue().entrySet().stream()
                    .map(m -> new Refund.Line(new ItemStack(m.getKey()), m.getValue())).toList();
            Refund refund = new Refund(state.nextRefund++, e.getKey(), id, false, lines);
            state.refunds.add(refund);
            TerresBrisees.LOGGER.info("Ressources à rendre à {} : {}", who, text);
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p != null) {
                syncRefunds(p);
                p.sendSystemMessage(msg("refund_ready", refund.total()).withStyle(ChatFormatting.GOLD));
            }
        }
        if (!refundable && !owed.isEmpty()) {
            broadcast(msg("resources_lost").withStyle(ChatFormatting.RED));
        }
    }

    // ---------------------------------------------------------------- refunds

    public static void claim(ServerPlayer player, int id, boolean toStorage) {
        if (state == null) {
            return;
        }
        Refund refund = state.refunds.stream().filter(r -> r.id == id && r.player.equals(player.getUUID())).findFirst().orElse(null);
        if (refund == null) {
            return;
        }
        StorageDefinition def = ContentLoader.get().storage();
        int capacity = storageCapacity();
        if (toStorage && (def == null || capacity <= 0)) {
            error(player, "no_storage");
            return;
        }
        List<Refund.Line> left = new ArrayList<>();
        int delivered = 0;
        for (Refund.Line line : refund.lines) {
            int given = toStorage
                    ? state.storage.insert(def, capacity, line.template(), line.count())
                    : giveToInventory(player.getInventory(), line.template(), line.count());
            delivered += given;
            if (given > 0) {
                String item = BuiltInRegistries.ITEM.getKey(line.template().getItem()).getPath();
                if (toStorage) {
                    TerresBrisees.LOGGER.info("Salle des coffres : {} x{} de {} rangé(s) dans {}", item, given,
                            player.getScoreboardName(), def.categoryOf(line.template()).id());
                } else {
                    TerresBrisees.LOGGER.info("Remboursement : {} x{} rendu(s) à {}", item, given, player.getScoreboardName());
                }
            }
            if (given < line.count()) {
                left.add(new Refund.Line(line.template(), line.count() - given));
            }
        }
        refund.lines.clear();
        refund.lines.addAll(left);
        if (left.isEmpty()) {
            state.refunds.remove(refund);
        } else {
            refund.surplus = true;
            player.sendSystemMessage(msg("refund_surplus", refund.total()).withStyle(ChatFormatting.YELLOW));
        }
        if (delivered > 0) {
            player.sendSystemMessage(msg(toStorage ? "refund_stored" : "refund_given", delivered).withStyle(ChatFormatting.GREEN));
        }
        state.setDirty();
        syncRefunds(player);
        if (toStorage) {
            syncStorage();
        }
    }

    /** Adds items to the main inventory only and returns how many fit. */
    private static int giveToInventory(Inventory inv, ItemStack template, int amount) {
        int max = template.getMaxStackSize();
        int given = 0;
        for (int i = 0; i < Inventory.INVENTORY_SIZE && given < amount; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && ItemStack.isSameItemSameComponents(s, template) && s.getCount() < max) {
                int n = Math.min(amount - given, max - s.getCount());
                s.grow(n);
                given += n;
            }
        }
        for (int i = 0; i < Inventory.INVENTORY_SIZE && given < amount; i++) {
            if (inv.getItem(i).isEmpty()) {
                int n = Math.min(amount - given, max);
                inv.setItem(i, template.copyWithCount(n));
                given += n;
            }
        }
        inv.setChanged();
        return given;
    }

    private static void syncRefunds(ServerPlayer player) {
        List<Payloads.RefundView> list = state.refunds.stream().filter(r -> r.player.equals(player.getUUID()))
                .map(r -> new Payloads.RefundView(r.id, r.building, r.surplus,
                        r.lines.stream().map(l -> new Payloads.Stack(l.template(), l.count())).toList()))
                .toList();
        PacketDistributor.sendToPlayer(player, new Payloads.Refunds(list));
    }

    // ---------------------------------------------------------------- storage

    public static int storageCapacity() {
        StorageDefinition def = ContentLoader.get().storage();
        if (def == null || state == null) {
            return 0;
        }
        int lvl = levelOf(def.building());
        return lvl <= 0 ? 0 : def.capacityAt(lvl) + (fr.terresbrisees.expansion.ExpansionManager.relic(def.building()) ? 108 : 0);
    }

    private static Payloads.StorageView storageView() {
        List<Payloads.Stored> entries = state.storage.entries.stream()
                .map(e -> new Payloads.Stored(e.category(), new Payloads.Stack(e.template(), e.count()))).toList();
        return new Payloads.StorageView(state.storage.used(), storageCapacity(), entries);
    }

    public static void syncStorage() {
        PacketDistributor.sendToAllPlayers(storageView());
    }

    public static void deposit(ServerPlayer player, int slot) {
        if (state == null) {
            return;
        }
        StorageDefinition def = ContentLoader.get().storage();
        int capacity = storageCapacity();
        if (def == null || capacity <= 0) {
            error(player, "no_storage");
            return;
        }
        Inventory inv = player.getInventory();
        int from = slot < 0 ? Inventory.SELECTION_SIZE : slot;
        int to = slot < 0 ? Inventory.INVENTORY_SIZE : slot + 1;
        if (from < 0 || to > Inventory.INVENTORY_SIZE) {
            return;
        }
        boolean full = false;
        for (int i = from; i < to; i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty() || s.is(TerresBrisees.ADVENTURE_BOOK.get())) {
                continue;
            }
            int stored = state.storage.insert(def, capacity, s, s.getCount());
            if (stored > 0) {
                TerresBrisees.LOGGER.info("Salle des coffres : {} x{} déposé(s) par {} dans {}",
                        BuiltInRegistries.ITEM.getKey(s.getItem()).getPath(), stored, player.getScoreboardName(),
                        def.categoryOf(s).id());
            }
            if (stored < s.getCount()) {
                full = true;
            }
            s.shrink(stored);
        }
        inv.setChanged();
        if (full) {
            error(player, "storage_full");
        }
        state.setDirty();
        syncStorage();
    }

    public static void withdraw(ServerPlayer player, int index, ItemStack expected, int amount) {
        if (state == null) {
            return;
        }
        if (storageCapacity() <= 0) {
            error(player, "no_storage");
            return;
        }
        List<Storage.Entry> entries = state.storage.entries;
        if (index < 0 || index >= entries.size() || !ItemStack.isSameItemSameComponents(entries.get(index).template(), expected)) {
            PacketDistributor.sendToPlayer(player, storageView());
            return;
        }
        ItemStack taken = state.storage.extract(index, amount);
        if (taken.isEmpty()) {
            return;
        }
        int given = giveToInventory(player.getInventory(), taken, taken.getCount());
        if (given < taken.getCount()) {
            state.storage.insert(ContentLoader.get().storage(), Integer.MAX_VALUE, taken, taken.getCount() - given);
            error(player, "inventory_full");
        }
        state.setDirty();
        syncStorage();
    }

    // ---------------------------------------------------------------- moving

    private record Captured(BlockPos local, BlockState state, CompoundTag entity) {}

    public static double distance(BlockPos from, BlockPos to) {
        return Math.sqrt(from.distSqr(to));
    }

    public static void move(ServerPlayer player, Identifier id, BlockPos origin, Rotation rotation) {
        if (state == null) {
            return;
        }
        Site site = state.sites.get(id);
        if (site == null || !site.bound() || !site.completed) {
            error(player, "move_incomplete");
            return;
        }
        ServerLevel level = player.level();
        if (site.dimension != level.dimension()) {
            error(player, "move_dimension");
            return;
        }
        if (origin.equals(site.origin) && rotation == site.rotation) {
            return;
        }
        BuildingDefinition def = site.definition;
        if (!checkLocation(player, def, origin, rotation, site)) {
            return;
        }
        BoundingBox from = site.bounds;
        BoundingBox to = Site.boundsOf(origin, def.footprint(), rotation);
        BoundingBox target = to;
        BoundingBox source = from;
        if (site.monument()) {
            // Only the part of a monument built so far travels; the rest of its footprint is untouched land.
            source = site.area();
            target = occupied(def, site.level, rotation).moved(origin.getX(), origin.getY(), origin.getZ());
        }
        for (BlockPos p : BlockPos.betweenClosed(target.minX(), Math.max(target.minY(), to.minY() + def.sink()), target.minZ(),
                target.maxX(), Math.max(target.maxY(), to.minY() + def.sink()), target.maxZ())) {
            if (source.isInside(p)) {
                continue;
            }
            BlockState s = level.getBlockState(p);
            if (!s.isAir() && !s.canBeReplaced()) {
                error(player, "move_blocked", p.toShortString());
                return;
            }
        }
        for (Schematic.Entry e : site.levelDefinition.schematic().blocks()) {
            if (e.pos().getY() >= def.sink()) {
                continue;
            }
            BlockPos p = origin.offset(Schematic.rotate(e.pos(), def.footprint(), rotation));
            BlockState s = level.getBlockState(p);
            if (!from.isInside(p) && !s.canBeReplaced() && !DesignWork.natural(s) && !Schematic.matches(e.state(), s)) {
                error(player, "move_blocked", p.toShortString());
                return;
            }
        }
        MoveCost cost = ContentLoader.get().moveCost();
        int price = cost.amount(site.level, distance(site.origin, origin));
        if (price > 0 && !pay(player, List.of(new BuildingDefinition.Cost(cost.item(), price)))) {
            return;
        }

        closeMenus(level, from);
        Vec3i fp = def.footprint();
        Rotation inverse = inverse(site.rotation);
        Rotation delta = rotation.getRotated(inverse);
        List<Captured> captured = new ArrayList<>();
        for (int y = 0; y < fp.getY(); y++) {
            for (int x = 0; x < fp.getX(); x++) {
                for (int z = 0; z < fp.getZ(); z++) {
                    BlockPos local = new BlockPos(x, y, z);
                    BlockPos world = site.origin.offset(Schematic.rotate(local, fp, site.rotation));
                    if (!source.isInside(world)) {
                        continue;
                    }
                    BlockState s = level.getBlockState(world);
                    if (y < def.sink() && site.index.get(world.asLong()) < 0) {
                        continue;
                    }
                    if (!s.isAir()) {
                        captured.add(new Captured(local, s, BlockWrites.capture(level, world)));
                    }
                }
            }
        }
        List<Entity> entities = level.getEntities((Entity) null, AABB.of(source), e -> !e.isPassenger());
        BlockPos oldOrigin = site.origin;
        Rotation oldRotation = site.rotation;

        tracking = false;
        try {
            for (Captured c : captured) {
                BlockWrites.write(level, oldOrigin.offset(Schematic.rotate(c.local(), fp, oldRotation)),
                        (c.local().getY() < def.sink() ? Blocks.GRASS_BLOCK : Blocks.AIR).defaultBlockState(), null);
            }
            for (BlockPos p : BlockPos.betweenClosed(target.minX(), Math.max(target.minY(), to.minY() + def.sink()), target.minZ(),
                    target.maxX(), Math.max(target.maxY(), to.minY() + def.sink()), target.maxZ())) {
                if (!level.getBlockState(p).isAir()) {
                    BlockWrites.write(level, p.immutable(), Blocks.AIR.defaultBlockState(), null);
                }
            }
            for (Captured c : captured) {
                BlockPos world = origin.offset(Schematic.rotate(c.local(), fp, rotation));
                BlockWrites.write(level, world, c.state().rotate(delta), c.entity());
            }
        } finally {
            tracking = true;
        }
        for (Entity e : entities) {
            if (e instanceof net.minecraft.world.entity.decoration.BlockAttachedEntity attached) {
                Vec3 rel = Vec3.atCenterOf(attached.getPos()).subtract(oldOrigin.getX(), oldOrigin.getY(), oldOrigin.getZ());
                Vec3 moved = rotateVec(unrotate(rel, fp, oldRotation), fp, rotation).add(origin.getX(), origin.getY(), origin.getZ());
                attached.setPos(moved.x, moved.y, moved.z);
                attached.rotate(delta);
                continue;
            }
            Vec3 rel = e.position().subtract(oldOrigin.getX(), oldOrigin.getY(), oldOrigin.getZ());
            Vec3 local = unrotate(rel, fp, oldRotation);
            Vec3 moved = rotateVec(local, fp, rotation).add(origin.getX(), origin.getY(), origin.getZ());
            e.teleportTo(level, moved.x, moved.y, moved.z, java.util.Set.of(), e.rotate(delta), e.getXRot(), false);
        }

        site.origin = origin.immutable();
        site.rotation = rotation;
        site.bind(def);
        recount(site, true);
        SiteClearance.rescue(level, site);
        state.setDirty();
        sync(site);
        TerresBrisees.LOGGER.info("Bâtiment déplacé par {} depuis {} pour {} x{} : {}", player.getScoreboardName(),
                oldOrigin.toShortString(), BuiltInRegistries.ITEM.getKey(cost.item()).getPath(), price, describe(site));
        fr.terresbrisees.completion.AchievementProgress.count("s_deplacement");
        broadcast(msg("building_moved", player.getScoreboardName(), name(id)).withStyle(ChatFormatting.AQUA));
    }

    private static void closeMenus(ServerLevel level, BoundingBox box) {
        BoundingBox near = box.inflatedBy(8);
        for (ServerPlayer p : level.players()) {
            if (p.containerMenu != p.inventoryMenu && near.isInside(p.blockPosition())) {
                p.closeContainer();
            }
        }
    }

    private static Rotation inverse(Rotation r) {
        return switch (r) {
            case CLOCKWISE_90 -> Rotation.COUNTERCLOCKWISE_90;
            case COUNTERCLOCKWISE_90 -> Rotation.CLOCKWISE_90;
            default -> r;
        };
    }

    private static Vec3 rotateVec(Vec3 p, Vec3i size, Rotation r) {
        return switch (r) {
            case NONE -> p;
            case CLOCKWISE_90 -> new Vec3(size.getZ() - p.z, p.y, p.x);
            case CLOCKWISE_180 -> new Vec3(size.getX() - p.x, p.y, size.getZ() - p.z);
            case COUNTERCLOCKWISE_90 -> new Vec3(p.z, p.y, size.getX() - p.x);
        };
    }

    private static Vec3 unrotate(Vec3 p, Vec3i size, Rotation r) {
        return rotateVec(p, Schematic.rotatedSize(size, r), inverse(r));
    }

    // ---------------------------------------------------------------- admin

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
        syncStorage();
        TerresBrisees.LOGGER.info("Bâtiment retiré : {}", site.building);
    }

    /** Administration: rebuilds a finished building directly at another level. */
    public static boolean setLevel(Site site, int target) {
        ServerLevel level = server.getLevel(site.dimension);
        if (level == null || !site.completed || !site.bound() || site.definition.level(target) == null) {
            return false;
        }
        closeMenus(level, site.bounds);
        tracking = false;
        try {
            for (BlockPos pos : site.positions) {
                BlockWrites.write(level, pos, (site.sunk(pos) ? Blocks.GRASS_BLOCK : Blocks.AIR).defaultBlockState(), null);
            }
            site.clearWork();
            site.level = target;
            site.unlocked = false;
            site.bind(site.definition);
            for (int i = 0; i < site.positions.length; i++) {
                BlockWrites.write(level, site.positions[i], site.expected[i], null);
            }
            DesignWork.connect(level, site);
        } finally {
            tracking = true;
        }
        recount(site, true);
        SiteClearance.rescue(level, site);
        state.setDirty();
        sync(site);
        syncStorage();
        TerresBrisees.LOGGER.info("Niveau fixé : {}", describe(site));
        ProgressionManager.refresh();
        fr.terresbrisees.completion.CompletionManager.refresh();
        return true;
    }

    /**
     * Testing: puts a building straight into its completed state at the given level, ignoring unlocks,
     * requirements and costs. An existing site of the same building is rebuilt where it stands.
     */
    public static Site spawnCompleted(BuildingDefinition def, int target, ServerLevel level, BlockPos origin,
            Rotation rotation, UUID placer, String placerName) {
        Site site = state.sites.get(def.id());
        boolean fresh = site == null;
        if (fresh) {
            site = new Site(def.id(), target, level.dimension(), origin.immutable(), rotation, placer, placerName, true, false, true);
            site.designed = def.designed();
        } else {
            level = server.getLevel(site.dimension);
            if (site.bound()) {
                def = site.definition;
            }
        }
        closeMenus(level, Site.boundsOf(site.origin, def.footprint(), site.rotation));
        tracking = false;
        try {
            BlockPos[] before = site.positions;
            long[] removals = site.removals.keySet().toLongArray();
            if (site.upgrading()) {
                for (Site.Snapshot s : site.snapshots) {
                    for (ItemStack c : BlockWrites.contents(level, s.pos(), s.state(), s.entity().orElse(null))) {
                        net.minecraft.world.Containers.dropItemStack(level, s.pos().getX(), s.pos().getY(), s.pos().getZ(), c);
                    }
                }
            }
            site.clearWork();
            site.level = target;
            site.completed = true;
            site.unlocked = false;
            site.started = true;
            site.bind(def);
            for (BlockPos pos : before) {
                if (site.index.get(pos.asLong()) < 0) {
                    BlockWrites.clear(level, pos);
                }
            }
            for (long key : removals) {
                if (site.index.get(key) < 0) {
                    BlockWrites.clear(level, BlockPos.of(key));
                }
            }
            if (fresh && site.positions.length > 0) {
                // Clear terrain and vegetation from the volume this level occupies.
                BoundingBox used = occupied(def, target, site.rotation).moved(origin.getX(), origin.getY(), origin.getZ());
                for (BlockPos p : BlockPos.betweenClosed(used.minX(), Math.max(used.minY(), origin.getY() + def.sink()), used.minZ(),
                        used.maxX(), Math.max(used.maxY(), origin.getY() + def.sink()), used.maxZ())) {
                    if (site.index.get(p.asLong()) < 0 && !level.getBlockState(p).isAir()) {
                        BlockWrites.clear(level, p.immutable());
                    }
                }
            }
            for (int i = 0; i < site.positions.length; i++) {
                BlockPos pos = site.positions[i];
                if (!DesignWork.inPlace(site, i, level.getBlockState(pos))) {
                    if (level.getBlockEntity(pos) != null) {
                        BlockWrites.clear(level, pos);
                    }
                    BlockWrites.write(level, pos, site.expected[i], null);
                }
            }
            DesignWork.connect(level, site);
        } finally {
            tracking = true;
        }
        state.sites.put(def.id(), site);
        recount(site, true);
        SiteClearance.rescue(level, site);
        state.setDirty();
        sync(site);
        syncStorage();
        TerresBrisees.LOGGER.info("Bâtiment posé par commande ({}) : {}", placerName, describe(site));
        broadcast(msg("validated", placerName, name(site.building), site.level).withStyle(ChatFormatting.GREEN));
        ProgressionManager.refresh();
        fr.terresbrisees.completion.CompletionManager.refresh();
        return site;
    }

    /** Box around the blocks of one level, relative to the origin after rotation. */
    public static BoundingBox occupied(BuildingDefinition def, int target, Rotation rotation) {
        Vec3i fp = def.footprint();
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE;
        int x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (Schematic.Entry e : def.level(target).schematic().blocks()) {
            BlockPos p = Schematic.rotate(e.pos(), fp, rotation);
            x0 = Math.min(x0, p.getX()); y0 = Math.min(y0, p.getY()); z0 = Math.min(z0, p.getZ());
            x1 = Math.max(x1, p.getX()); y1 = Math.max(y1, p.getY()); z1 = Math.max(z1, p.getZ());
        }
        return x0 > x1 ? Site.boundsOf(BlockPos.ZERO, fp, rotation) : new BoundingBox(x0, y0, z0, x1, y1, z1);
    }

    public static int fill(Site site) {
        ServerLevel level = server.getLevel(site.dimension);
        if (level == null || site.completed) {
            return 0;
        }
        SiteClearance.clear(level, site);
        int n = 0;
        for (long key : site.removals.keySet().toLongArray()) {
            BlockPos pos = BlockPos.of(key);
            if (level.getBlockState(pos).getBlock() == site.removals.get(key).getBlock()) {
                BlockWrites.write(level, pos, Blocks.AIR.defaultBlockState(), null);
                n++;
            }
        }
        for (int i = 0; i < site.positions.length; i++) {
            if (!DesignWork.inPlace(site, i, level.getBlockState(site.positions[i]))) {
                BlockWrites.write(level, site.positions[i], site.expected[i], null);
                n++;
            }
        }
        DesignWork.connect(level, site);
        site.started = true;
        state.setDirty();
        recount(site, true);
        SiteClearance.rescue(level, site);
        sync(site);
        return n;
    }

    /** Administration: lists the blocks of a finished design that could not be placed in survival. */
    public static List<String> unsupported(Site site) {
        ServerLevel level = server.getLevel(site.dimension);
        return level == null ? List.of() : DesignWork.unsupported(level, site);
    }

    // ---------------------------------------------------------------- sync and text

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
        Map<UUID, Integer> counts = new LinkedHashMap<>();
        for (UUID u : s.contributions.values()) {
            counts.merge(u, 1, Integer::sum);
        }
        List<Payloads.Contributor> contributors = counts.entrySet().stream()
                .map(e -> new Payloads.Contributor(e.getKey(), s.names.getOrDefault(e.getKey(), "?"), e.getValue()))
                .sorted(Comparator.comparingInt(Payloads.Contributor::blocks).reversed()).toList();
        Payloads.VoteView vote = null;
        if (s.vote != null) {
            Tally t = tally(s.vote);
            vote = new Payloads.VoteView(s.vote.initiator, t.yes(), t.no(), t.needed(), s.vote.remaining / 20, Map.copyOf(s.vote.ballots));
        }
        return new Payloads.SiteView(s.building, s.level, s.previousLevel, s.dimension, s.origin, s.rotation, s.placer,
                s.placerName, s.completed, s.unlocked, s.started, s.progress(), s.total(), s.pendingRemovals.size(),
                remaining, contributors, vote, !s.definition.designed());
    }

    public static String describe(Site s) {
        String status = s.upgrading() ? "amélioration en cours depuis le niveau " + s.previousLevel
                : !s.completed ? "chantier en cours" : s.unlocked ? "terminé, déverrouillé" : "terminé, verrouillé";
        return s.building + " niveau " + s.level + " [" + status + "] en " + s.origin.toShortString()
                + " (" + s.rotation.getSerializedName() + "), posé par " + s.placerName
                + ", " + s.progress() + "/" + s.total() + " blocs" + planText(s);
    }

    private static String planText(Site s) {
        BuildingDefinition current = ContentLoader.get().buildings().get(s.building);
        if (current == null || !current.designed() || !s.bound()) {
            return "";
        }
        return s.definition.designed() ? ", nouveau plan" : ", ancien plan";
    }

    public static String materialsText(Site s) {
        String text = s.remaining().entrySet().stream()
                .sorted((a, b) -> b.getValue() - a.getValue())
                .map(e -> BuiltInRegistries.ITEM.getKey(e.getKey()).getPath() + " x" + e.getValue())
                .collect(Collectors.joining(", "));
        return text.isEmpty() ? "aucun" : text;
    }

    public static String contributionsText(Site s) {
        Map<UUID, Integer> counts = new LinkedHashMap<>();
        for (UUID u : s.contributions.values()) {
            counts.merge(u, 1, Integer::sum);
        }
        String text = counts.entrySet().stream().map(e -> s.names.getOrDefault(e.getKey(), "?") + " x" + e.getValue())
                .collect(Collectors.joining(", "));
        return text.isEmpty() ? "aucune" : text;
    }

    public static String storageText() {
        String text = state.storage.entries.stream()
                .map(e -> e.category() + "/" + BuiltInRegistries.ITEM.getKey(e.template().getItem()).getPath() + " x" + e.count())
                .collect(Collectors.joining(", "));
        return text.isEmpty() ? "vide" : text;
    }

    public static Component name(Identifier id) {
        BuildingDefinition d = ContentLoader.get().buildings().get(id);
        return d == null ? Component.literal(id.toString()) : Component.translatable(d.name());
    }

    private static net.minecraft.network.chat.MutableComponent msg(String key, Object... args) {
        return Component.translatable("message.terres_brisees." + key, args);
    }

    private static void broadcast(Component message) {
        server.getPlayerList().broadcastSystemMessage(message, false);
    }

    private static void error(ServerPlayer player, String key, Object... args) {
        player.sendSystemMessage(msg(key, args).withStyle(ChatFormatting.RED));
    }
}
