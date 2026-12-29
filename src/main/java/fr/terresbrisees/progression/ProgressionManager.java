package fr.terresbrisees.progression;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.building.Site;
import fr.terresbrisees.building.WorldState;
import fr.terresbrisees.data.BuildingDefinition;
import fr.terresbrisees.data.ComfortDefinition;
import fr.terresbrisees.data.ContentLoader;
import fr.terresbrisees.data.QuestDefinition;
import fr.terresbrisees.data.Schematic;
import fr.terresbrisees.network.Payloads;
import fr.terresbrisees.progression.ProgressState.Quest;
import fr.terresbrisees.progression.ProgressState.Status;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Server-side authority for quests, schematic unlocks and comfort abilities. */
public final class ProgressionManager {
    private static int ticks;

    private ProgressionManager() {}

    public static void register(IEventBus bus) {
        bus.addListener(ProgressionManager::onTick);
        bus.addListener(EventPriority.LOWEST, ProgressionManager::onDeath);
        bus.addListener(ProgressionManager::onCraft);
    }

    private static ProgressState state() {
        WorldState w = BuildingManager.state();
        return w == null ? null : w.progress;
    }

    private static MinecraftServer server() {
        return BuildingManager.server();
    }

    // ------------------------------------------------------------------ unlocks

    public static boolean unlocked(BuildingDefinition def, BuildingDefinition.Level lv) {
        BuildingDefinition.Unlock u = lv.unlock();
        return switch (u.kind()) {
            case START -> true;
            case NONE -> lv != def.first();
            case BUILDING -> BuildingManager.levelOf(u.building().building()) >= u.building().level();
            case QUEST, ACTION -> state().schematics.contains(ProgressState.key(def.id(), lv.level()));
        };
    }

    public static void unlockSchematic(Identifier building, int level) {
        if (state().schematics.add(ProgressState.key(building, level))) {
            TerresBrisees.LOGGER.info("Schéma débloqué : {} niveau {}", building, level);
            broadcast(msg("schematic_unlocked", BuildingManager.name(building), level).withStyle(ChatFormatting.GOLD));
            changed();
        }
    }

    /** Called after a building level is validated, and on load to catch up. */
    public static void refresh() {
        ProgressState s = state();
        if (s == null) {
            return;
        }
        ContentLoader.Content c = ContentLoader.get();
        boolean dirty = false;
        for (Site site : BuildingManager.state().sites.values()) {
            BuildingDefinition def = c.buildings().get(site.building);
            if (def == null) {
                continue;
            }
            for (BuildingDefinition.Level lv : def.levels()) {
                if (lv.level() <= site.effectiveLevel()) {
                    for (Identifier q : lv.opensQuests()) {
                        dirty |= open(q);
                    }
                }
            }
        }
        for (QuestDefinition q : c.quests().values()) {
            if ((!q.requires().isEmpty() || !q.after().isEmpty()) && ready(q)) {
                dirty |= open(q.id());
            }
        }
        for (ComfortDefinition cd : c.comforts()) {
            if (cd.tierAt(BuildingManager.levelOf(cd.building())) != null && s.comforts.add(cd.id())) {
                TerresBrisees.LOGGER.info("Confort débloqué : {}", cd.id());
                broadcast(msg("comfort_unlocked", Component.translatable(cd.name())).withStyle(ChatFormatting.GOLD));
                dirty = true;
            }
        }
        if (dirty) {
            changed();
        }
        checkBuilds(null);
    }

    private static boolean ready(QuestDefinition q) {
        if (!fr.terresbrisees.expansion.ExpansionManager.questAllowed(q.id())) {
            return false;
        }
        for (var r : q.requires()) {
            if (BuildingManager.levelOf(r.building()) < r.level()) {
                return false;
            }
        }
        for (Identifier a : q.after()) {
            Quest other = state().quests.get(a);
            if (other == null || other.status != Status.DONE) {
                return false;
            }
        }
        return true;
    }

    private static boolean open(Identifier id) {
        QuestDefinition def = ContentLoader.get().quests().get(id);
        if (def == null || state().quests.containsKey(id) || !ready(def)) {
            return false;
        }
        state().quests.put(id, new Quest(id, def.autoStart() ? Status.ACTIVE : Status.OPEN, List.of()));
        TerresBrisees.LOGGER.info("Quête ouverte : {}", id);
        broadcast(msg("quest_opened", text(def.title())).withStyle(ChatFormatting.AQUA));
        return true;
    }

    // ------------------------------------------------------------------ quest actions

    public static void accept(ServerPlayer player, Identifier id) {
        Quest q = state() == null ? null : state().quests.get(id);
        QuestDefinition def = ContentLoader.get().quests().get(id);
        if (q == null || def == null || q.status != Status.OPEN) {
            return;
        }
        q.status = Status.ACTIVE;
        TerresBrisees.LOGGER.info("Quête acceptée par {} : {}", player.getScoreboardName(), id);
        broadcast(msg("quest_accepted", player.getScoreboardName(), text(def.title())).withStyle(ChatFormatting.AQUA));
        changed();
        checkBuilds(player);
    }

    public static void deliver(ServerPlayer player, Identifier id) {
        Quest q = state() == null ? null : state().quests.get(id);
        QuestDefinition def = ContentLoader.get().quests().get(id);
        if (q == null || def == null || q.status != Status.ACTIVE) {
            return;
        }
        boolean any = false;
        for (int i = 0; i < def.objectives().size(); i++) {
            QuestDefinition.Objective o = def.objectives().get(i);
            if (o.kind() != QuestDefinition.ObjectiveKind.COLLECT) {
                continue;
            }
            Item item = BuiltInRegistries.ITEM.getValue(o.id());
            int missing = o.count() - q.get(i);
            int given = Math.min(missing, BuildingManager.count(player.getInventory(), item));
            if (given > 0) {
                BuildingManager.consume(player.getInventory(), item, given);
                q.set(i, q.get(i) + given);
                TerresBrisees.LOGGER.info("Quête {} : {} remet {} x{} ({}/{})", id, player.getScoreboardName(),
                        o.id().getPath(), given, q.get(i), o.count());
                any = true;
            }
        }
        if (!any) {
            player.sendSystemMessage(msg("nothing_to_deliver").withStyle(ChatFormatting.RED));
            return;
        }
        changed();
        tryComplete(q, def, player);
    }

    private static void advance(Quest q, QuestDefinition def, int i, int amount, ServerPlayer by) {
        QuestDefinition.Objective o = def.objectives().get(i);
        int now = q.get(i);
        if (now >= o.goal()) {
            return;
        }
        q.set(i, Math.min(o.goal(), now + amount));
        TerresBrisees.LOGGER.info("Quête {} : objectif {} {}/{}", q.id, o.target(), q.get(i), o.goal());
        changed();
        tryComplete(q, def, by);
    }

    private static void tryComplete(Quest q, QuestDefinition def, ServerPlayer by) {
        if (q.status != Status.ACTIVE) {
            return;
        }
        for (int i = 0; i < def.objectives().size(); i++) {
            if (q.get(i) < def.objectives().get(i).goal()) {
                return;
            }
        }
        complete(q, def, by);
    }

    private static void complete(Quest q, QuestDefinition def, ServerPlayer by) {
        q.status = Status.DONE;
        TerresBrisees.LOGGER.info("Quête terminée : {}", q.id);
        broadcast(msg("quest_done", text(def.title())).withStyle(ChatFormatting.GREEN));
        for (QuestDefinition.Reward r : def.rewards()) {
            switch (r.kind()) {
                case UNLOCK_SCHEMATIC -> unlockSchematic(r.target(), r.count());
                case UNLOCK_PAGE -> state().pages.add(r.target());
                case GIVE_ITEM -> {
                    Item item = BuiltInRegistries.ITEM.getValue(r.target());
                    List<ServerPlayer> to = by != null ? List.of(by) : List.copyOf(server().getPlayerList().getPlayers());
                    for (ServerPlayer p : to) {
                        int left = r.count();
                        while (left > 0) {
                            ItemStack stack = new ItemStack(item);
                            int n = Math.min(left, stack.getMaxStackSize());
                            stack.setCount(n);
                            p.getInventory().placeItemBackInInventory(stack);
                            left -= n;
                        }
                    }
                }
            }
        }
        changed();
        refresh();
    }

    public static boolean forceComplete(Identifier id) {
        QuestDefinition def = ContentLoader.get().quests().get(id);
        if (def == null) {
            return false;
        }
        Quest q = state().quests.computeIfAbsent(id, k -> new Quest(k, Status.ACTIVE, List.of()));
        if (q.status == Status.DONE) {
            return false;
        }
        for (int i = 0; i < def.objectives().size(); i++) {
            q.set(i, def.objectives().get(i).goal());
        }
        complete(q, def, null);
        return true;
    }

    private static void checkBuilds(ServerPlayer by) {
        for (Quest q : List.copyOf(state().quests.values())) {
            QuestDefinition def = ContentLoader.get().quests().get(q.id);
            if (def == null || q.status != Status.ACTIVE) {
                continue;
            }
            for (int i = 0; i < def.objectives().size(); i++) {
                QuestDefinition.Objective o = def.objectives().get(i);
                if (o.kind() == QuestDefinition.ObjectiveKind.BUILD && BuildingManager.levelOf(o.id()) >= o.count()) {
                    advance(q, def, i, 1, by);
                }
            }
        }
    }

    // ------------------------------------------------------------------ events

    private static void onTick(ServerTickEvent.Post event) {
        if (state() == null || ++ticks % 20 != 0) {
            return;
        }
        for (ServerPlayer p : server().getPlayerList().getPlayers()) {
            if (p.isSpectator()) {
                continue;
            }
            for (Quest q : List.copyOf(state().quests.values())) {
                QuestDefinition def = ContentLoader.get().quests().get(q.id);
                if (def == null || q.status != Status.ACTIVE) {
                    continue;
                }
                for (int i = 0; i < def.objectives().size(); i++) {
                    QuestDefinition.Objective o = def.objectives().get(i);
                    if (q.get(i) >= o.goal()) {
                        continue;
                    }
                    BlockPos pos = p.blockPosition();
                    if (o.kind() == QuestDefinition.ObjectiveKind.VISIT_BIOME && matches(p.level().getBiome(pos), o, Registries.BIOME)) {
                        advance(q, def, i, o.goal(), p);
                    } else if (o.kind() == QuestDefinition.ObjectiveKind.FIND_STRUCTURE
                            && p.level().structureManager().getStructureWithPieceAt(pos, h -> matches(h, o, Registries.STRUCTURE)).isValid()) {
                        advance(q, def, i, o.goal(), p);
                    }
                }
            }
            forEachAction((def, lv, a) -> {
                if (a.kind() == BuildingDefinition.ActionKind.OBTAIN
                        && BuildingManager.count(p.getInventory(), BuiltInRegistries.ITEM.getValue(a.target())) >= a.count()) {
                    unlockSchematic(def.id(), lv.level());
                }
            });
        }
    }

    private static <T> boolean matches(Holder<T> h, QuestDefinition.Objective o, net.minecraft.resources.ResourceKey<? extends net.minecraft.core.Registry<T>> reg) {
        return o.tag() ? h.is(TagKey.create(reg, o.id())) : h.is(o.id());
    }

    private interface ActionVisitor {
        void visit(BuildingDefinition def, BuildingDefinition.Level lv, BuildingDefinition.Action a);
    }

    private static void forEachAction(ActionVisitor v) {
        for (BuildingDefinition def : ContentLoader.get().buildings().values()) {
            for (BuildingDefinition.Level lv : def.levels()) {
                BuildingDefinition.Action a = lv.unlock().action();
                if (a == null || state().schematics.contains(ProgressState.key(def.id(), lv.level()))) {
                    continue;
                }
                if (a.requires().stream().allMatch(r -> BuildingManager.levelOf(r.building()) >= r.level())) {
                    v.visit(def, lv, a);
                }
            }
        }
    }

    private static void countAction(BuildingDefinition.ActionKind kind, Identifier target, int n) {
        forEachAction((def, lv, a) -> {
            if (a.kind() != kind || !a.target().equals(target)) {
                return;
            }
            String key = ProgressState.key(def.id(), lv.level());
            int total = state().actions.merge(key, n, Integer::sum);
            BuildingManager.state().setDirty();
            if (total >= a.count()) {
                state().actions.remove(key);
                unlockSchematic(def.id(), lv.level());
            }
        });
    }

    private static void onCraft(PlayerEvent.ItemCraftedEvent event) {
        if (state() != null && event.getEntity() instanceof ServerPlayer) {
            ItemStack s = event.getCrafting();
            countAction(BuildingDefinition.ActionKind.CRAFT, BuiltInRegistries.ITEM.getKey(s.getItem()), s.getCount());
        }
    }

    private static void onDeath(LivingDeathEvent event) {
        if (state() == null || event.isCanceled() || event.getEntity().level().isClientSide()) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer dead) {
            onPlayerDeath(dead);
            return;
        }
        Entity killer = event.getSource().getEntity();
        if (!(killer instanceof ServerPlayer)) {
            killer = event.getEntity().getKillCredit();
        }
        if (!(killer instanceof ServerPlayer player)) {
            return;
        }
        Identifier type = BuiltInRegistries.ENTITY_TYPE.getKey(event.getEntity().getType());
        for (Quest q : List.copyOf(state().quests.values())) {
            QuestDefinition def = ContentLoader.get().quests().get(q.id);
            if (def == null || q.status != Status.ACTIVE) {
                continue;
            }
            for (int i = 0; i < def.objectives().size(); i++) {
                QuestDefinition.Objective o = def.objectives().get(i);
                if ((o.kind() == QuestDefinition.ObjectiveKind.KILL || o.kind() == QuestDefinition.ObjectiveKind.DEFEAT_BOSS)
                        && o.id().equals(type)) {
                    advance(q, def, i, 1, player);
                }
            }
        }
        countAction(BuildingDefinition.ActionKind.KILL, type, 1);
    }

    public static void onBossDefeated(Identifier shard, ServerPlayer by) {
        for (Quest q : List.copyOf(state().quests.values())) {
            QuestDefinition def = ContentLoader.get().quests().get(q.id);
            if (def == null || q.status != Status.ACTIVE) {
                continue;
            }
            for (int i = 0; i < def.objectives().size(); i++) {
                QuestDefinition.Objective o = def.objectives().get(i);
                if (o.kind() == QuestDefinition.ObjectiveKind.DEFEAT_BOSS && o.id().equals(shard)) {
                    advance(q, def, i, 1, by);
                }
            }
        }
    }

    public static void syncAll() {
        changed();
    }

    // ------------------------------------------------------------------ comfort

    private static ComfortDefinition.Tier tier(ComfortDefinition cd) {
        return state().comforts.contains(cd.id()) ? cd.tierAt(BuildingManager.levelOf(cd.building())) : null;
    }

    private static String cooldownKey(ComfortDefinition cd, ServerPlayer p) {
        return cd.id() + "|" + p.getUUID();
    }

    private static long now() {
        return System.currentTimeMillis() / 1000;
    }

    private static long cooldownLeft(ComfortDefinition cd, ServerPlayer p) {
        return Math.max(0, state().cooldowns.getOrDefault(cooldownKey(cd, p), 0L) - now());
    }

    private static boolean use(ComfortDefinition cd, ComfortDefinition.Tier t, ServerPlayer p, boolean report) {
        long left = cooldownLeft(cd, p);
        if (left > 0) {
            if (report) {
                p.sendSystemMessage(msg("comfort_cooldown", left).withStyle(ChatFormatting.RED));
            }
            return false;
        }
        if (t.requiresItem() != null && BuildingManager.count(p.getInventory(), t.requiresItem()) == 0) {
            if (report) {
                p.sendSystemMessage(msg("comfort_item", new ItemStack(t.requiresItem()).getHoverName()).withStyle(ChatFormatting.RED));
            }
            return false;
        }
        if (!report && !p.hasInfiniteMaterials()
                && t.cost().stream().anyMatch(c -> BuildingManager.count(p.getInventory(), c.item()) < c.count())) {
            return false;
        }
        if (!BuildingManager.pay(p, t.cost())) {
            return false;
        }
        if (t.cooldownSeconds() > 0) {
            int wait = fr.terresbrisees.expansion.ExpansionManager.relic(cd.building()) ? Math.max(1, t.cooldownSeconds() / 2) : t.cooldownSeconds();
            state().cooldowns.put(cooldownKey(cd, p), now() + wait);
            BuildingManager.state().setDirty();
        }
        return true;
    }

    public static void teleport(ServerPlayer player, Identifier id) {
        if (state() == null) {
            return;
        }
        for (ComfortDefinition cd : ContentLoader.get().comforts()) {
            if (!cd.id().equals(id) || cd.kind() != ComfortDefinition.Kind.TELEPORT_VILLAGE) {
                continue;
            }
            ComfortDefinition.Tier t = tier(cd);
            Site site = BuildingManager.state().sites.get(cd.destination());
            if (t == null || site == null || !site.bound() || site.effectiveLevel() <= 0) {
                player.sendSystemMessage(msg("comfort_locked").withStyle(ChatFormatting.RED));
                return;
            }
            ServerLevel level = server().getLevel(site.dimension);
            if (level == null || !use(cd, t, player, true)) {
                return;
            }
            var fp = site.definition.footprint();
            BlockPos front = site.origin.offset(Schematic.rotate(new BlockPos(fp.getX() / 2, site.definition.sink(), fp.getZ() - 1), fp, site.rotation));
            BlockPos inner = site.origin.offset(Schematic.rotate(new BlockPos(fp.getX() / 2, site.definition.sink(), fp.getZ() - 2), fp, site.rotation));
            BlockPos out = site.monument() ? site.entrance(0) : front.offset(front.subtract(inner).multiply(2));
            level.getChunkAt(out);
            BlockPos spot = landing(level, out);
            player.teleportTo(level, spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, java.util.Set.of(), player.getYRot(), player.getXRot(), true);
            player.resetFallDistance();
            fr.terresbrisees.completion.AchievementProgress.count("s_retour");
            TerresBrisees.LOGGER.info("Confort {} utilisé par {}", cd.id(), player.getScoreboardName());
            sync(player);
            return;
        }
    }

    /** The nearest place around {@code at} where a player can stand. */
    public static BlockPos landing(ServerLevel level, BlockPos at) {
        for (int d = 0; d <= 8; d++) {
            for (int dy : d == 0 ? new int[] {0} : new int[] {d, -d}) {
                BlockPos p = at.above(dy);
                if (free(level, p) && free(level, p.above()) && !free(level, p.below())) {
                    return p;
                }
            }
        }
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
        return top > level.getMinY() ? new BlockPos(at.getX(), top, at.getZ()) : at;
    }

    private static boolean free(ServerLevel level, BlockPos p) {
        return level.getBlockState(p).getCollisionShape(level, p).isEmpty();
    }

    private static final java.util.Set<java.util.UUID> KEEPING = new java.util.HashSet<>();

    private static void onPlayerDeath(ServerPlayer player) {
        KEEPING.remove(player.getUUID());
        for (ComfortDefinition cd : ContentLoader.get().comforts()) {
            if (cd.kind() != ComfortDefinition.Kind.KEEP_INVENTORY) {
                continue;
            }
            ComfortDefinition.Tier t = tier(cd);
            if (t != null && use(cd, t, player, false)) {
                KEEPING.add(player.getUUID());
                TerresBrisees.LOGGER.info("Confort {} utilisé par {}", cd.id(), player.getScoreboardName());
                player.sendSystemMessage(msg("inventory_kept").withStyle(ChatFormatting.GREEN));
                return;
            }
        }
    }

    public static boolean keepsInventory(net.minecraft.world.entity.player.Player player) {
        return KEEPING.contains(player.getUUID());
    }

    public static boolean takeKeptInventory(net.minecraft.world.entity.player.Player player) {
        return KEEPING.remove(player.getUUID());
    }

    // ------------------------------------------------------------------ sync

    private static void changed() {
        BuildingManager.state().setDirty();
        for (ServerPlayer p : server().getPlayerList().getPlayers()) {
            sync(p);
        }
    }

    public static void sync(ServerPlayer player) {
        ProgressState s = state();
        List<Payloads.QuestView> quests = new ArrayList<>();
        for (Quest q : s.quests.values()) {
            quests.add(new Payloads.QuestView(q.id, q.status, List.copyOf(q.progress)));
        }
        Map<Identifier, Integer> cooldowns = new HashMap<>();
        for (ComfortDefinition cd : ContentLoader.get().comforts()) {
            long left = cooldownLeft(cd, player);
            if (left > 0) {
                cooldowns.put(cd.id(), (int) left);
            }
        }
        Map<Identifier, Integer> shards = new HashMap<>();
        var ss = BuildingManager.state().shards;
        for (Identifier id : ss.obtained) {
            shards.put(id, ss.victories.getOrDefault(id, 1));
        }
        PacketDistributor.sendToPlayer(player, new Payloads.Progress(quests, List.copyOf(s.schematics), List.copyOf(s.pages),
                List.copyOf(s.comforts), cooldowns, shards));
    }

    public static MutableComponent text(QuestDefinition.Text t) {
        Object[] args = t.args().stream().map(a -> a.startsWith("@") ? Component.translatable(a.substring(1)) : Component.literal(a)).toArray();
        return Component.translatable(t.key(), args);
    }

    public static String describe() {
        StringBuilder sb = new StringBuilder();
        for (Quest q : state().quests.values()) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            String st = switch (q.status) {
                case OPEN -> "ouverte";
                case ACTIVE -> "en cours";
                case DONE -> "terminée";
            };
            sb.append(q.id.getPath()).append(" (").append(st).append(')');
        }
        return sb.length() == 0 ? "aucune" : sb.toString();
    }

    public static String comfortsText() {
        String t = state().comforts.stream().map(Identifier::getPath).collect(java.util.stream.Collectors.joining(", "));
        return t.isEmpty() ? "aucun" : t;
    }

    public static String schematicsText() {
        String t = String.join(", ", state().schematics);
        return t.isEmpty() ? "aucun" : t;
    }

    private static MutableComponent msg(String key, Object... args) {
        return Component.translatable("message.terres_brisees." + key, args);
    }

    private static void broadcast(Component message) {
        server().getPlayerList().broadcastSystemMessage(message, false);
    }
}
