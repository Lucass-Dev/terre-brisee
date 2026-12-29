package fr.terresbrisees.completion;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.activity.ActivityState;
import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.building.WorldState;
import fr.terresbrisees.data.Activities;
import fr.terresbrisees.data.ActivityLoader;
import fr.terresbrisees.data.BuildingDefinition;
import fr.terresbrisees.data.Completion;
import fr.terresbrisees.data.Completion.Achievement;
import fr.terresbrisees.data.Completion.Collection;
import fr.terresbrisees.data.Completion.Ending;
import fr.terresbrisees.data.Completion.Entry;
import fr.terresbrisees.data.Completion.Finale;
import fr.terresbrisees.data.Completion.Kind;
import fr.terresbrisees.data.Completion.SecretRoom;
import fr.terresbrisees.data.CompletionLoader;
import fr.terresbrisees.data.ContentLoader;
import fr.terresbrisees.data.ShardDefinition;
import fr.terresbrisees.network.Payloads;
import fr.terresbrisees.progression.ProgressState;
import fr.terresbrisees.progression.ProgressionManager;
import fr.terresbrisees.shard.DungeonManager;
import fr.terresbrisees.shard.ShardBoss;
import fr.terresbrisees.shard.ShardState;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** The final fight, the museum, secret rooms, server achievements and the completion percentage. */
public final class CompletionManager {
    public record Part(String id, int done, int total) {}

    private static int ticks;
    private static Payloads.CompletionView lastSent;

    private CompletionManager() {}

    public static void register(IEventBus bus) {
        bus.addListener(Trophies::onDrops);
        bus.addListener(CompletionManager::onTick);
        bus.addListener(EventPriority.LOWEST, CompletionManager::onDeath);
    }

    private static WorldState world() {
        return BuildingManager.state();
    }

    private static CompletionState state() {
        WorldState w = world();
        return w == null ? null : w.completion;
    }

    private static MinecraftServer server() {
        return BuildingManager.server();
    }

    private static Completion defs() {
        return CompletionLoader.get();
    }

    private static boolean met(BuildingDefinition.Requirement r) {
        return BuildingManager.levelOf(r.building()) >= r.level();
    }

    // ------------------------------------------------------------------ sync

    public static void onLogin(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new Payloads.CompletionContent(defs().sources()));
        refresh();
        PacketDistributor.sendToPlayer(player, view());
        grantAll(player);
    }

    public static void onReloaded() {
        if (state() == null) {
            return;
        }
        lastSent = null;
        for (ServerPlayer p : server().getPlayerList().getPlayers()) {
            onLogin(p);
        }
    }

    private static void grantAll(ServerPlayer p) {
        CompletionState s = state();
        for (Identifier id : s.achievements) {
            Achievement a = defs().achievements().get(id);
            if (a != null) {
                grant(p, a.advancement());
            }
        }
        Finale f = defs().finale();
        if (f != null) {
            if (s.finale == CompletionState.Finale.DONE) {
                grant(p, f.ending().advancement());
            }
            if (s.secretEnding) {
                grant(p, f.secret().advancement());
            }
        }
    }

    private static void grant(ServerPlayer player, Identifier id) {
        if (id == null) {
            return;
        }
        AdvancementHolder adv = server().getAdvancements().get(id);
        if (adv == null) {
            return;
        }
        var progress = player.getAdvancements().getOrStartProgress(adv);
        List<String> remaining = new ArrayList<>();
        progress.getRemainingCriteria().forEach(remaining::add);
        for (String c : remaining) {
            player.getAdvancements().award(adv, c);
        }
    }

    private static Payloads.CompletionView view() {
        CompletionState s = state();
        Map<Identifier, Integer> progress = new HashMap<>();
        for (Achievement a : defs().achievements().values()) {
            if (!s.achievements.contains(a.id()) && a.kind() != Kind.STRUCTURE) {
                int v = value(a);
                if (v > 0) {
                    progress.put(a.id(), Math.min(v, goal(a)));
                }
            }
        }
        return new Payloads.CompletionView(List.copyOf(s.donations), List.copyOf(s.rooms), List.copyOf(s.achievements), progress,
                bosses().stream().filter(CompletionManager::bossDone).toList(), s.finale, s.secretEnding, parts());
    }

    private static void sync() {
        Payloads.CompletionView v = view();
        if (!v.equals(lastSent)) {
            lastSent = v;
            PacketDistributor.sendToAllPlayers(v);
        }
    }

    // ------------------------------------------------------------------ percentage

    private static List<Identifier> bosses() {
        List<Identifier> out = new ArrayList<>(ContentLoader.get().shards().keySet());
        out.addAll(ActivityLoader.get().bosses().keySet());
        if (defs().finale() != null) {
            out.add(defs().finale().id());
        }
        return out;
    }

    private static boolean bossDone(Identifier id) {
        WorldState w = world();
        Finale f = defs().finale();
        if (f != null && f.id().equals(id)) {
            return w.completion.finale == CompletionState.Finale.DONE;
        }
        return w.shards.obtained.contains(id) || w.activities.victories.getOrDefault(id, 0) > 0;
    }

    private static int questsDone() {
        int n = 0;
        for (Identifier q : ContentLoader.get().quests().keySet()) {
            ProgressState.Quest st = world().progress.quests.get(q);
            if (st != null && st.status == ProgressState.Status.DONE) {
                n++;
            }
        }
        return n;
    }

    private static int donated(Collection c) {
        int n = 0;
        for (Entry e : c.entries()) {
            if (state().donations.contains(e.key(c.id()))) {
                n++;
            }
        }
        return n;
    }

    /** The secret ending is deliberately absent from these parts. */
    public static List<Part> parts() {
        Completion d = defs();
        CompletionState s = state();
        List<Identifier> bosses = bosses();
        int entries = 0, given = 0;
        for (Collection c : d.collections().values()) {
            entries += c.entries().size();
            given += donated(c);
        }
        List<Part> out = new ArrayList<>(List.of(
                new Part("quests", questsDone(), ContentLoader.get().quests().size()),
                new Part("bosses", (int) bosses.stream().filter(CompletionManager::bossDone).count(), bosses.size()),
                new Part("rooms", (int) d.rooms().keySet().stream().filter(s.rooms::contains).count(), d.rooms().size()),
                new Part("museum", given, entries),
                new Part("achievements", (int) d.achievements().keySet().stream().filter(s.achievements::contains).count(), d.achievements().size()),
                new Part("vocations", fr.terresbrisees.activity.Vocations.unlockedByAnyone(), ActivityLoader.get().vocations().size())));
        out.addAll(fr.terresbrisees.expansion.ExpansionManager.parts());
        return out;
    }

    public static int done(List<Part> parts) {
        return parts.stream().mapToInt(Part::done).sum();
    }

    public static int total(List<Part> parts) {
        return parts.stream().mapToInt(Part::total).sum();
    }

    /** Rounded down to one decimal, so that 100 is shown only when everything is done. */
    public static String percent(List<Part> parts) {
        int total = total(parts);
        int tenths = total == 0 ? 0 : (int) ((long) done(parts) * 1000 / total);
        return String.format(Locale.FRANCE, "%d,%d", tenths / 10, tenths % 10);
    }

    private static void logPercent() {
        List<Part> p = parts();
        TerresBrisees.LOGGER.info("Complétion : {} % ({}/{})", percent(p), done(p), total(p));
    }

    // ------------------------------------------------------------------ refresh

    public static void refresh() {
        CompletionState s = state();
        if (s == null) {
            return;
        }
        Finale f = defs().finale();
        if (f != null && s.finale == CompletionState.Finale.LOCKED && met(f.requires())) {
            s.finale = CompletionState.Finale.OPEN;
            world().setDirty();
            TerresBrisees.LOGGER.info("Combat final ouvert : {}", f.id());
            broadcast(msg("finale_open", Component.translatable(f.boss().boss().name())).withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        for (Achievement a : defs().achievements().values()) {
            if (a.kind() != Kind.STRUCTURE && !s.achievements.contains(a.id()) && value(a) >= goal(a)) {
                unlock(a);
            }
        }
        if (f != null && !s.secretEnding) {
            List<Part> p = parts();
            if (total(p) > 0 && done(p) == total(p)) {
                s.secretEnding = true;
                world().setDirty();
                TerresBrisees.LOGGER.info("Fin secrète débloquée : complétion {} %", percent(p));
                broadcast(msg("secret_ending", Component.translatable(f.secret().title())).withStyle(ChatFormatting.GOLD));
                finish(f.secret(), true);
            }
        }
        sync();
    }

    private static void finish(Ending e, boolean secret) {
        if (e.page() != null && world().progress.pages.add(e.page())) {
            ProgressionManager.syncAll();
        }
        sync();
        for (ServerPlayer p : server().getPlayerList().getPlayers()) {
            grant(p, e.advancement());
            give(p, e.reward());
            PacketDistributor.sendToPlayer(p, new Payloads.ShowEnding(secret));
        }
    }

    // ------------------------------------------------------------------ achievements

    public static int goal(Achievement a) {
        return switch (a.kind()) {
            case COLLECTION -> {
                Collection c = defs().collections().get(Identifier.parse(a.target()));
                yield c == null ? 1 : c.entries().size();
            }
            case STRUCTURE, FINAL_BOSS -> 1;
            default -> a.count();
        };
    }

    private static int value(Achievement a) {
        WorldState w = world();
        Activities acts = ActivityLoader.get();
        return switch (a.kind()) {
            case STRUCTURE -> 0;
            case BUILDING -> BuildingManager.levelOf(Identifier.parse(a.target()));
            case KILL -> {
                int n = w.completion.kills.getOrDefault(Identifier.parse(a.target()), 0);
                for (String t : a.targets()) {
                    n += w.completion.kills.getOrDefault(Identifier.parse(t), 0);
                }
                yield n;
            }
            case COLLECTION -> {
                Collection c = defs().collections().get(Identifier.parse(a.target()));
                yield c == null ? 0 : donated(c);
            }
            case SECRET_ROOMS -> (int) defs().rooms().keySet().stream().filter(w.completion.rooms::contains).count();
            case SHARDS -> w.shards.obtained.size();
            case OPTIONAL_BOSSES -> (int) acts.bosses().keySet().stream().filter(id -> w.activities.victories.getOrDefault(id, 0) > 0).count();
            case REPUTATION -> w.activities.players.values().stream().flatMap(p -> p.reputation.values().stream()).max(Integer::compare).orElse(0);
            case PROFESSION -> {
                int best = 0;
                for (ActivityState.Player p : w.activities.players.values()) {
                    for (var e : p.xp.entrySet()) {
                        Activities.Vocation pr = acts.vocations().get(e.getKey());
                        if (pr != null && pr.family() == Activities.Family.METIER) {
                            best = Math.max(best, pr.level(e.getValue()));
                        }
                    }
                }
                yield best;
            }
            case CONTRACTS -> w.activities.players.values().stream().flatMap(p -> p.contractsDone.values().stream()).mapToInt(Integer::intValue).sum();
            case QUESTS -> questsDone();
            case FINAL_BOSS -> w.completion.finale == CompletionState.Finale.DONE ? 1 : 0;
            case WORKSHOP -> w.workshops.counters.getOrDefault(a.target(), 0);
            case PROGRESS -> AchievementProgress.value(w, a);
            case WINGS -> (int) defs().collections().values().stream().filter(c -> c.wing() > 0 && donated(c) == c.entries().size()).count();
        };
    }

    private static void unlock(Achievement a) {
        if (!state().achievements.add(a.id())) {
            return;
        }
        world().setDirty();
        TerresBrisees.LOGGER.info("Succès serveur obtenu : {}", a.id());
        broadcast(msg("achievement", Component.translatable(a.name())).withStyle(ChatFormatting.GOLD));
        for (ServerPlayer p : server().getPlayerList().getPlayers()) {
            grant(p, a.advancement());
        }
        logPercent();
    }

    private static void onDeath(LivingDeathEvent event) {
        CompletionState s = state();
        if (s == null || event.isCanceled() || event.getEntity().level().isClientSide()) {
            return;
        }
        Entity k = event.getSource().getEntity();
        if (!(k instanceof ServerPlayer)) {
            k = event.getEntity().getKillCredit();
        }
        if (!(k instanceof ServerPlayer)) {
            return;
        }
        Identifier type = BuiltInRegistries.ENTITY_TYPE.getKey(event.getEntity().getType());
        AchievementProgress.killed(event.getEntity(), type);
        for (Achievement a : defs().achievements().values()) {
            if (a.kind() == Kind.KILL && !s.achievements.contains(a.id())
                    && (Identifier.parse(a.target()).equals(type) || a.targets().contains(type.toString()))) {
                s.kills.merge(type, 1, Integer::sum);
                world().setDirty();
                return;
            }
        }
    }

    // ------------------------------------------------------------------ tick

    private static void onTick(ServerTickEvent.Post event) {
        CompletionState s = state();
        if (s == null || ++ticks % 20 != 0) {
            return;
        }
        for (ServerPlayer p : server().getPlayerList().getPlayers()) {
            if (p.isSpectator()) {
                continue;
            }
            BlockPos pos = p.blockPosition();
            AchievementProgress.observe(p);
            for (SecretRoom r : defs().rooms().values()) {
                if (s.rooms.contains(r.id())) {
                    continue;
                }
                ShardState.Dungeon d = world().shards.dungeons.get(r.shard());
                if (d != null && d.built && d.dimension == p.level().dimension()
                        && BoundingBox.fromCorners(d.origin.offset(r.min()), d.origin.offset(r.max())).isInside(pos)) {
                    s.rooms.add(r.id());
                    world().setDirty();
                    TerresBrisees.LOGGER.info("Salle secrète découverte par {} : {}", p.getScoreboardName(), r.id());
                    broadcast(msg("room_found", p.getDisplayName(), Component.translatable(r.name())).withStyle(ChatFormatting.AQUA));
                    logPercent();
                }
            }
            for (Achievement a : defs().achievements().values()) {
                if (a.kind() != Kind.STRUCTURE || s.achievements.contains(a.id())) {
                    continue;
                }
                boolean tag = a.target().startsWith("#");
                Identifier id = Identifier.parse(tag ? a.target().substring(1) : a.target());
                if (p.level().structureManager().getStructureWithPieceAt(pos,
                        h -> tag ? h.is(TagKey.create(Registries.STRUCTURE, id)) : h.is(id)).isValid()) {
                    unlock(a);
                }
            }
        }
        keepArena();
        refresh();
    }

    // ------------------------------------------------------------------ actions

    public static void handle(ServerPlayer player, Payloads.CompletionAction a) {
        if (state() == null || player.isSpectator()) {
            return;
        }
        switch (a.kind()) {
            case DONATE -> donate(player, a.id(), a.entry());
            case DONATE_ALL -> donate(player, a.id(), null);
            case ENTER_ARENA -> enterArena(player);
            case LEAVE_ARENA -> leaveArena(player);
        }
        refresh();
    }

    private static void donate(ServerPlayer player, Identifier id, String only) {
        Collection c = defs().collections().get(id);
        if (c == null) {
            return;
        }
        if (!met(c.requires())) {
            error(player, "museum_locked", BuildingManager.name(c.requires().building()), c.requires().level());
            return;
        }
        CompletionState s = state();
        int n = 0;
        for (Entry e : c.entries()) {
            if ((only != null && !only.equals(e.id())) || s.donations.contains(e.key(id))) {
                continue;
            }
            if (!player.hasInfiniteMaterials() && BuildingManager.countPlain(player.getInventory(), e.item()) < e.count()) {
                continue;
            }
            if (!player.hasInfiniteMaterials()) {
                BuildingManager.consumePlain(player.getInventory(), e.item(), e.count());
            }
            s.donations.add(e.key(id));
            n++;
            TerresBrisees.LOGGER.info("Don au musée par {} : {}/{} ({} x {})", player.getScoreboardName(), id, e.id(), e.count(),
                    BuiltInRegistries.ITEM.getKey(e.item()));
        }
        if (n == 0) {
            error(player, "nothing_to_donate");
            return;
        }
        world().setDirty();
        broadcast(msg("donated", player.getDisplayName(), n, Component.translatable(c.name())).withStyle(ChatFormatting.GREEN));
        if (donated(c) == c.entries().size()) {
            TerresBrisees.LOGGER.info("Collection complète : {}", id);
            broadcast(msg("collection_done", Component.translatable(c.name())).withStyle(ChatFormatting.GOLD));
            give(player, c.reward());
        }
        logPercent();
    }

    // ------------------------------------------------------------------ final fight

    public static ShardDefinition bossDefinition(Identifier id) {
        Finale f = defs().finale();
        return f != null && f.id().equals(id) ? f.boss() : null;
    }

    private static BoundingBox arena(Finale f) {
        var size = server().getStructureManager().get(f.arena()).map(StructureTemplate::getSize).orElse(new net.minecraft.core.Vec3i(1, 1, 1));
        BlockPos o = f.arenaOrigin();
        return new BoundingBox(o.getX(), o.getY(), o.getZ(), o.getX() + size.getX() - 1, o.getY() + size.getY() - 1, o.getZ() + size.getZ() - 1);
    }

    private static ShardBoss finalBoss(ServerLevel level, Finale f) {
        List<ShardBoss> found = level.getEntitiesOfClass(ShardBoss.class, AABB.of(arena(f)).inflate(48), b -> b.finalBoss() && b.isAlive());
        return found.isEmpty() ? null : found.getFirst();
    }

    /** Where creatures may stand in the arena: above its foundation, below its roof, inside its footprint. */
    public static BoundingBox arenaFloor() {
        Finale f = defs().finale();
        CompletionState s = state();
        if (f == null || s == null || !s.arenaBuilt) {
            return null;
        }
        BoundingBox box = arena(f);
        int walk = f.arenaOrigin().getY() + f.entrance().getY();
        return new BoundingBox(box.minX(), Math.max(box.minY() + 1, walk - 1), box.minZ(), box.maxX(), walk + 2, box.maxZ());
    }

    private static void enterArena(ServerPlayer player) {
        Finale f = defs().finale();
        CompletionState s = state();
        // After the victory the arena stays open, without its boss, so that its creatures can still be found.
        if (f == null || s.finale == CompletionState.Finale.LOCKED) {
            error(player, "finale_locked");
            return;
        }
        ServerLevel level = server().getLevel(f.dimension());
        StructureTemplate template = server().getStructureManager().get(f.arena()).orElse(null);
        if (level == null || template == null) {
            return;
        }
        boolean won = s.finale == CompletionState.Finale.DONE;
        if (!won && level.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL) {
            error(player, "finale_peaceful");
            return;
        }
        BoundingBox box = arena(f);
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
                level.getChunk(cx, cz);
            }
        }
        if (!s.arenaBuilt) {
            template.placeInWorld(level, f.arenaOrigin(), f.arenaOrigin(), new StructurePlaceSettings().setIgnoreEntities(true).setKnownShape(true),
                    level.getRandom(), Block.UPDATE_CLIENTS);
            s.arenaBuilt = true;
            TerresBrisees.LOGGER.info("Arène finale placée en {}", f.arenaOrigin().toShortString());
        }
        if (player.level().dimension() != f.dimension()) {
            s.returns.put(player.getUUID(), GlobalPos.of(player.level().dimension(), player.blockPosition()));
        }
        world().setDirty();
        BlockPos at = f.arenaOrigin().offset(f.entrance());
        if (won) {
            at = safeEntrance(level, at);
        }
        BlockPos bp = f.arenaOrigin().offset(f.bossSpawn());
        float yaw = (float) Math.toDegrees(Math.atan2(at.getX() - bp.getX(), bp.getZ() - at.getZ()));
        player.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.of(), yaw, 0, true);
        player.resetFallDistance();
        TerresBrisees.LOGGER.info(won ? "{} revient dans l'arène finale" : "{} entre dans l'arène finale", player.getScoreboardName());
    }

    /** The arena is not protected: give a returning player ground to land on if the entrance was dug out. */
    private static BlockPos safeEntrance(ServerLevel level, BlockPos at) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos below = at.offset(dx, -1, dz);
                if (level.getBlockState(below).getCollisionShape(level, below).isEmpty()) {
                    level.setBlock(below, net.minecraft.world.level.block.Blocks.POLISHED_BLACKSTONE.defaultBlockState(), Block.UPDATE_ALL);
                }
            }
        }
        return ProgressionManager.landing(level, at);
    }

    private static void keepArena() {
        Finale f = defs().finale();
        CompletionState s = state();
        if (f == null || !s.arenaBuilt) {
            return;
        }
        ServerLevel level = server().getLevel(f.dimension());
        if (level == null) {
            return;
        }
        BlockPos bp = f.arenaOrigin().offset(f.bossSpawn());
        if (s.finale != CompletionState.Finale.OPEN || level.players().isEmpty() || !level.isPositionEntityTicking(bp)) {
            return;
        }
        if (finalBoss(level, f) == null) {
            ShardBoss boss = TerresBrisees.FINAL_BOSS.get().create(level, EntitySpawnReason.EVENT);
            if (boss == null) {
                return;
            }
            boss.snapTo(bp.getX() + 0.5, bp.getY(), bp.getZ() + 0.5, 0, 0);
            boss.setup(f.boss(), 0);
            boss.addTag(DungeonManager.tag(f.id()));
            level.addFreshEntity(boss);
            TerresBrisees.LOGGER.info("Boss final apparu : {} ({} PV)", f.id(), (int) boss.getMaxHealth());
        }
    }

    private static void leaveArena(ServerPlayer player) {
        Finale f = defs().finale();
        if (f == null || player.level().dimension() != f.dimension()) {
            return;
        }
        GlobalPos back = state().returns.remove(player.getUUID());
        world().setDirty();
        ServerLevel to = back == null ? null : server().getLevel(back.dimension());
        BlockPos at;
        if (to == null) {
            to = server().overworld();
            at = to.getRespawnData().pos();
        } else {
            at = back.pos();
        }
        to.getChunkAt(at);
        BlockPos spot = ProgressionManager.landing(to, at);
        player.teleportTo(to, spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, Set.of(), player.getYRot(), player.getXRot(), true);
        player.resetFallDistance();
        TerresBrisees.LOGGER.info("{} quitte l'arène finale", player.getScoreboardName());
    }

    public static void onBossDefeated(ServerLevel level, ShardBoss boss, ShardDefinition def) {
        CompletionState s = state();
        Finale f = defs().finale();
        if (s == null || f == null || s.finale == CompletionState.Finale.DONE) {
            return;
        }
        if (def.boss().lootTable() != null) {
            LootTable table = server().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, def.boss().lootTable()));
            LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, boss.position())
                    .create(LootContextParamSets.CHEST);
            table.getRandomItems(params, st -> {
                ItemEntity drop = boss.spawnAtLocation(level, st);
                if (drop != null) {
                    drop.setUnlimitedLifetime();
                }
            });
        }
        String tag = DungeonManager.tag(f.id());
        for (Mob m : level.getEntitiesOfClass(Mob.class, AABB.of(arena(f)).inflate(48), m -> !(m instanceof ShardBoss) && m.entityTags().contains(tag))) {
            m.discard();
        }
        s.finale = CompletionState.Finale.DONE;
        world().setDirty();
        TerresBrisees.LOGGER.info("Boss final vaincu : {}", f.id());
        ProgressionManager.forceComplete(f.quest());
        TerresBrisees.LOGGER.info("Histoire principale terminée");
        broadcast(msg("story_done", Component.translatable(def.boss().name())).withStyle(ChatFormatting.GOLD));
        logPercent();
        finish(f.ending(), false);
        refresh();
    }

    // ------------------------------------------------------------------ administration

    /** Marks every counted element of one part as done, for testing. */
    public static boolean forcePart(String part) {
        return forcePart(part, "");
    }

    /** Same as {@link #forcePart(String)}, leaving one element undone. */
    public static boolean forcePart(String part, String except) {
        WorldState w = world();
        CompletionState s = w.completion;
        switch (part) {
            case "quetes" -> {
                for (Identifier q : List.copyOf(ContentLoader.get().quests().keySet())) {
                    Finale f = defs().finale();
                    if ((f == null || !f.quest().equals(q)) && !q.getPath().equals(except)) {
                        ProgressionManager.forceComplete(q);
                    }
                }
            }
            case "boss" -> {
                for (Identifier id : ContentLoader.get().shards().keySet()) {
                    if (id.getPath().equals(except)) {
                        continue;
                    }
                    w.shards.obtained.add(id);
                    w.shards.victories.putIfAbsent(id, 1);
                }
                for (Identifier id : ActivityLoader.get().bosses().keySet()) {
                    if (id.getPath().equals(except)) {
                        continue;
                    }
                    w.activities.victories.putIfAbsent(id, 1);
                }
            }
            case "salles" -> defs().rooms().keySet().stream().filter(id -> !id.getPath().equals(except)).forEach(s.rooms::add);
            case "succes" -> defs().achievements().keySet().stream().filter(id -> !id.getPath().equals(except)).forEach(s.achievements::add);
            case "musee" -> {
                for (Collection c : defs().collections().values()) {
                    for (Entry e : c.entries()) {
                        if (!(c.id().getPath() + "/" + e.id()).equals(except)) {
                            s.donations.add(e.key(c.id()));
                        }
                    }
                }
            }
            case "vocations" -> {
                for (ServerPlayer p : server().getPlayerList().getPlayers()) {
                    ActivityState.Player a = w.activities.player(p.getUUID());
                    ActivityLoader.get().vocations().keySet().stream().filter(id -> !id.getPath().equals(except)).forEach(a.vocations::add);
                    a.chosen = true;
                    fr.terresbrisees.activity.ActivityManager.sync(p);
                }
            }
            default -> {
                if (!fr.terresbrisees.expansion.ExpansionManager.forcePart(part, except)) {
                    return false;
                }
            }
        }
        w.setDirty();
        ProgressionManager.syncAll();
        TerresBrisees.LOGGER.info("Partie de complétion forcée : {}", part);
        refresh();
        logPercent();
        return true;
    }

    /** Whether this achievement has been earned in the world. */
    public static boolean earned(Identifier id) {
        CompletionState s = state();
        return s != null && s.achievements.contains(id);
    }

    /** The list of achievements with their state, or only those whose id contains {@code filter}. */
    public static String describeAchievements(String filter) {
        CompletionState s = state();
        StringBuilder out = new StringBuilder();
        int shown = 0;
        for (Achievement a : defs().achievements().values()) {
            if (!a.id().getPath().contains(filter)) {
                continue;
            }
            shown++;
            out.append("\n  ").append(a.id().getPath()).append(" (").append(Component.translatable(a.name()).getString()).append(") : ");
            if (s.achievements.contains(a.id())) {
                out.append("obtenu");
            } else {
                int g = goal(a);
                out.append("à obtenir ").append(Math.min(value(a), g)).append('/').append(g);
            }
            if (!filter.isEmpty()) {
                out.append(" — ").append(Component.translatable(a.description()).getString());
            }
        }
        return "Succès du serveur : " + shown + " affiché(s) sur " + defs().achievements().size() + out;
    }

    public static String describe() {
        List<Part> p = parts();
        StringBuilder out = new StringBuilder("Complétion : " + percent(p) + " % (" + done(p) + "/" + total(p) + ")");
        for (Part x : p) {
            out.append("\n  ").append(x.id()).append(' ').append(x.done()).append('/').append(x.total());
        }
        CompletionState s = state();
        out.append("\n  combat final : ").append(switch (s.finale) {
            case LOCKED -> "fermé";
            case OPEN -> "ouvert";
            case DONE -> "gagné, histoire principale terminée";
        });
        out.append("\n  fin secrète : ").append(s.secretEnding ? "débloquée" : "verrouillée");
        return out.toString();
    }

    // ------------------------------------------------------------------ helpers

    private static void give(ServerPlayer player, List<BuildingDefinition.Cost> items) {
        for (BuildingDefinition.Cost c : items) {
            int left = c.count();
            while (left > 0) {
                ItemStack st = new ItemStack(c.item());
                int n = Math.min(left, st.getMaxStackSize());
                st.setCount(n);
                player.getInventory().placeItemBackInInventory(st);
                left -= n;
            }
        }
    }

    private static MutableComponent msg(String key, Object... args) {
        return Component.translatable("message.terres_brisees.completion." + key, args);
    }

    private static void broadcast(Component m) {
        server().getPlayerList().broadcastSystemMessage(m, false);
    }

    private static void error(ServerPlayer player, String key, Object... args) {
        player.sendSystemMessage(msg(key, args).withStyle(ChatFormatting.RED));
    }
}
