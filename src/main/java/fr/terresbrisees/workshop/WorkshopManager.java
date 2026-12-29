package fr.terresbrisees.workshop;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.activity.ActivityManager;
import fr.terresbrisees.activity.ActivityState;
import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.building.Site;
import fr.terresbrisees.building.WorldState;
import fr.terresbrisees.completion.CompletionManager;
import fr.terresbrisees.data.Activities;
import fr.terresbrisees.data.ActivityLoader;
import fr.terresbrisees.data.BuildingDefinition.Cost;
import fr.terresbrisees.data.Completion;
import fr.terresbrisees.data.CompletionLoader;
import fr.terresbrisees.data.ContentLoader;
import fr.terresbrisees.data.Schematic;
import fr.terresbrisees.data.ShardDefinition;
import fr.terresbrisees.data.WorkshopLoader;
import fr.terresbrisees.data.Workshops;
import fr.terresbrisees.data.Workshops.Effect;
import fr.terresbrisees.data.Workshops.Find;
import fr.terresbrisees.data.Workshops.Kind;
import fr.terresbrisees.data.Workshops.Service;
import fr.terresbrisees.data.Workshops.Use;
import fr.terresbrisees.data.Workshops.Workshop;
import fr.terresbrisees.network.Payloads;
import fr.terresbrisees.progression.ProgressionManager;
import fr.terresbrisees.shard.DungeonManager;
import fr.terresbrisees.shard.ShardBoss;
import fr.terresbrisees.shard.ShardColor;
import fr.terresbrisees.shard.ShardCompassItem;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Runs the services of the secondary buildings on the server. */
public final class WorkshopManager {
    public static final String GUARD_TAG = "terres_brisees.garde.";
    public static final String COMPASS_TIER = "terres_brisees_accord";

    private static int ticks;
    private static final Set<GlobalPos> PLACED = new LinkedHashSet<>();

    private WorkshopManager() {}

    public static void register(IEventBus bus) {
        bus.addListener(WorkshopManager::onTick);
        bus.addListener(WorkshopManager::onStation);
        bus.addListener(EventPriority.LOWEST, WorkshopManager::onPlace);
        bus.addListener(EventPriority.LOW, WorkshopManager::onBlockDrops);
        bus.addListener(EventPriority.LOW, WorkshopManager::onLivingDrops);
    }

    private static WorldState world() {
        return BuildingManager.state();
    }

    private static WorkshopState state() {
        WorldState w = world();
        return w == null ? null : w.workshops;
    }

    private static MinecraftServer server() {
        return BuildingManager.server();
    }

    private static Workshops defs() {
        return WorkshopLoader.get();
    }

    private static long now() {
        return System.currentTimeMillis() / 1000;
    }

    private static void dirty() {
        world().setDirty();
    }

    private static int level(Workshop w) {
        return BuildingManager.levelOf(w.building());
    }

    /** The workshop that offers a given kind of service. */
    private static Workshop offering(Kind kind) {
        for (Workshop w : defs().workshops().values()) {
            for (Service s : w.services()) {
                if (s.kind() == kind) {
                    return w;
                }
            }
        }
        return null;
    }

    private static void count(String counter, int n) {
        state().counters.merge(counter, n, Integer::sum);
        dirty();
    }

    // ------------------------------------------------------------------ sync

    public static void onLogin(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new Payloads.WorkshopContent(defs().sources()));
        sync(player);
        fr.terresbrisees.expansion.ExpansionManager.login(player);
    }

    public static void onReloaded() {
        if (state() == null) {
            return;
        }
        for (ServerPlayer p : server().getPlayerList().getPlayers()) {
            onLogin(p);
        }
    }

    private static void syncAll() {
        for (ServerPlayer p : server().getPlayerList().getPlayers()) {
            sync(p);
        }
    }

    public static void sync(ServerPlayer player) {
        WorkshopState s = state();
        if (s == null) {
            return;
        }
        WorkshopState.Player p = s.player(player.getUUID());
        long now = now();
        Map<String, Integer> cooldowns = new HashMap<>();
        p.cooldowns.forEach((k, v) -> {
            if (v > now) {
                cooldowns.put(k, (int) (v - now));
            }
        });
        Map<String, Integer> growing = new HashMap<>();
        p.growing.forEach((k, v) -> growing.put(k, (int) Math.max(0, v - now)));
        Map<String, Integer> prices = new HashMap<>(), trends = new HashMap<>();
        long day = day();
        for (Workshop w : defs().workshops().values()) {
            int lv = Math.max(1, level(w));
            for (Service sv : w.services()) {
                if (WorkshopRules.market(sv.kind())) {
                    String k = sv.key(w.id());
                    prices.put(k, price(w, sv, player, lv, day));
                    trends.put(k, trend(w, sv, day));
                }
            }
        }
        PacketDistributor.sendToPlayer(player, new Payloads.WorkshopView(List.copyOf(s.research), List.copyOf(s.exhibited), s.guards,
                (int) Math.max(0, s.alarmUntil - now), List.copyOf(p.known), cooldowns, Map.copyOf(p.done), p.attuned, growing,
                prices, trends, day));
    }

    public static void result(ServerPlayer player, Workshop w, Component text) {
        player.sendSystemMessage(text.copy().withStyle(ChatFormatting.GOLD));
        PacketDistributor.sendToPlayer(player, new Payloads.WorkshopResult(w.id(), text));
    }

    // ------------------------------------------------------------------ actions

    public static void handle(ServerPlayer player, Payloads.WorkshopAction a) {
        if (state() == null || player.isSpectator()) {
            return;
        }
        if (!a.service().isEmpty()) {
            Workshop w = defs().workshops().get(a.workshop());
            Service s = w == null ? null : w.service(a.service());
            if (s != null) {
                run(player, w, s);
            }
        }
        sync(player);
    }

    private static void run(ServerPlayer player, Workshop w, Service s) {
        WorkshopState st = state();
        WorkshopState.Player p = st.player(player.getUUID());
        int lv = level(w);
        String key = s.key(w.id());
        if (lv < s.level()) {
            error(player, "locked", BuildingManager.name(w.building()), s.level());
            return;
        }
        for (var r : s.requires()) {
            if (BuildingManager.levelOf(r.building()) < r.level()) {
                error(player, "locked", BuildingManager.name(r.building()), r.level());
                return;
            }
        }
        if (!s.unlock().isEmpty() && !st.research.contains(s.unlock()) && !p.known.contains(s.unlock())) {
            error(player, "unknown");
            return;
        }
        if (!WorkshopRules.offered(w, s, lv, p.done) || (!fr.terresbrisees.expansion.ExpansionManager.inSeason(s) && !p.growing.containsKey(key))) {
            error(player, "not_offered");
            return;
        }
        if (s.kind() == Kind.GROW && p.growing.containsKey(key)) {
            harvest(player, w, s, p, key);
            return;
        }
        long left = p.cooldowns.getOrDefault(key, 0L) - now();
        if (left > 0) {
            error(player, "cooldown", left);
            return;
        }
        if (s.faction() != null && s.minReputation() > 0 && reputation(player, s.faction()) < s.minReputation()) {
            error(player, "reputation_low", s.minReputation());
            return;
        }
        boolean done = switch (s.kind()) {
            case CRAFT -> craft(player, w, s, lv);
            case IDENTIFY -> identify(player, w, s);
            case RESEARCH -> research(player, w, s, key);
            case EXPERIMENT -> experiment(player, w, s, lv);
            case LEARN -> learn(player, w, s, p, key);
            case BUY, SELL -> trade(player, w, s, lv);
            case CONTRACT -> contract(player, w, s);
            case RUMOR -> rumor(player, w, s, lv);
            case REST -> rest(player, w, s, lv);
            case ROUND -> round(player, w, s);
            case HUNT -> hunt(player, w, s);
            case ALARM -> alarm(player, w, s);
            case GUARD -> guard(player, w, s, lv);
            case SKY -> reading(player, w, s, () -> sky(player.level()));
            case SHARDS -> reading(player, w, s, () -> shardReading(player));
            case CLUE -> clue(player, w, s, lv);
            case EXHIBIT -> exhibit(player, w, s, lv);
            case RETRIEVE -> retrieve(player, w, s);
            case ATTUNE -> attune(player, w, s, p);
            case COMPASS -> compass(player, w, s, lv);
            case LORE -> lore(player, w, s);
            case GROW -> grow(player, w, s, p, key, lv);
            case FERTILIZE -> fertilize(player, w, s, lv);
            case EXPANSION -> fr.terresbrisees.expansion.ExpansionManager.service(player, w, s);
        };
        if (!done) {
            return;
        }
        p.done.merge(key, 1, Integer::sum);
        if (!s.group().isEmpty()) {
            p.done.merge(WorkshopRules.groupKey(w, s), 1, Integer::sum);
        }
        if (s.cooldown() > 0) {
            double factor = w.setting("cooldown_per_level", 1);
            int cd = (int) Math.max(1, Math.round(s.cooldown() * Math.max(0.4, Math.pow(factor, lv - 1))));
            if (fr.terresbrisees.expansion.ExpansionManager.relic(w.building())) {
                cd = Math.max(1, w.building().getPath().equals("cartographe") ? cd / 2 : cd * 3 / 4);
            }
            p.cooldowns.put(key, now() + cd);
        }
        if (s.faction() != null && s.reputation() > 0) {
            ActivityManager.addReputation(player, s.faction(), s.reputation());
            ActivityManager.sync(player);
        }
        fr.terresbrisees.expansion.ExpansionManager.afterService(player, w, s);
        fr.terresbrisees.activity.Vocations.onService(player, w.building());
        count(s.kind().name().toLowerCase(Locale.ROOT), 1);
        count("atelier_" + w.id().getPath(), 1);
        TerresBrisees.LOGGER.info("Atelier {} : {} utilise {} ({})", w.id().getPath(), player.getScoreboardName(), s.id(),
                s.kind().name().toLowerCase(Locale.ROOT));
        dirty();
        if (s.kind() == Kind.RESEARCH || s.kind() == Kind.EXHIBIT || s.kind() == Kind.RETRIEVE || s.kind() == Kind.GUARD
                || s.kind() == Kind.ALARM || WorkshopRules.market(s.kind())) {
            syncAll();
        }
        CompletionManager.refresh();
    }

    private static int reputation(ServerPlayer player, Identifier faction) {
        return world().activities.player(player.getUUID()).reputation(faction);
    }

    private static boolean pay(ServerPlayer player, Service s) {
        if (s.shards() > 0 && !player.hasInfiniteMaterials() && WorkshopRules.shards(player.getInventory()) < s.shards()) {
            error(player, "missing_shards", s.shards());
            return false;
        }
        if (!BuildingManager.pay(player, s.cost())) {
            return false;
        }
        if (s.shards() > 0 && !player.hasInfiniteMaterials()) {
            Inventory inv = player.getInventory();
            int left = s.shards();
            for (int i = 0; i < inv.getContainerSize() && left > 0; i++) {
                ItemStack st = inv.getItem(i);
                if (!st.isEmpty() && WorkshopRules.isShard(st)) {
                    int n = Math.min(left, st.getCount());
                    st.shrink(n);
                    left -= n;
                }
            }
            inv.setChanged();
        }
        return true;
    }

    private static void give(ServerPlayer player, List<Cost> items) {
        ActivityManager.give(player, items);
    }

    private static Component items(List<Cost> list) {
        MutableComponent out = Component.empty();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) {
                out.append(", ");
            }
            out.append(list.get(i).count() + " × ").append(new ItemStack(list.get(i).item()).getHoverName());
        }
        return out;
    }

    private static Component name(Service s) {
        return Component.translatable(s.name());
    }

    // ------------------------------------------------------------------ crafting and research

    private static boolean craft(ServerPlayer player, Workshop w, Service s, int lv) {
        if (!pay(player, s)) {
            return false;
        }
        List<Cost> out = new ArrayList<>(s.output());
        // A supporting building may add to the yield.
        double bonus = w.setting("yield_bonus", 0);
        if (bonus > 0 && !out.isEmpty()) {
            int support = 0;
            for (var r : s.requires()) {
                support = Math.max(support, BuildingManager.levelOf(r.building()));
            }
            int extra = (int) Math.min(w.setting("yield_bonus_max", 5), Math.floor(support * bonus));
            if (extra > 0) {
                Cost first = out.getFirst();
                out.set(0, new Cost(first.item(), first.count() + extra));
            }
        }
        out = relicYield(w, out);
        give(player, out);
        TerresBrisees.LOGGER.info("Atelier {} : {} produit {} contre {}{}", w.id().getPath(), player.getScoreboardName(),
                ActivityManager.text(out), ActivityManager.text(s.cost()), s.shards() > 0 ? " et " + s.shards() + " éclat(s)" : "");
        result(player, w, msg("crafted", items(out)));
        return true;
    }

    /** A builder relic adds a quarter to what its building produces. */
    private static List<Cost> relicYield(Workshop w, List<Cost> out) {
        String b = w.building().getPath();
        if (out.isEmpty() || !fr.terresbrisees.expansion.ExpansionManager.relic(w.building())
                || List.of("marche", "cartographe", "laboratoire", "caserne", "sanctuaire_des_fragments").contains(b)) {
            return out;
        }
        List<Cost> more = new ArrayList<>(out);
        Cost first = more.getFirst();
        if (first.item().getDefaultMaxStackSize() > 1) {
            more.set(0, new Cost(first.item(), first.count() + Math.max(1, first.count() / 4)));
        }
        return more;
    }

    private static boolean identify(ServerPlayer player, Workshop w, Service s) {
        if (!pay(player, s)) {
            return false;
        }
        int total = s.loot().stream().mapToInt(Workshops.Loot::weight).sum();
        int roll = player.getRandom().nextInt(total);
        Workshops.Loot found = s.loot().getLast();
        for (Workshops.Loot l : s.loot()) {
            roll -= l.weight();
            if (roll < 0) {
                found = l;
                break;
            }
        }
        List<Cost> out = List.of(new Cost(found.item(), found.count()));
        give(player, out);
        TerresBrisees.LOGGER.info("Identification par {} : {}", player.getScoreboardName(), ActivityManager.text(out));
        result(player, w, msg("identified", items(out)));
        return true;
    }

    private static boolean research(ServerPlayer player, Workshop w, Service s, String key) {
        if (state().research.contains(key)) {
            error(player, "already_known");
            return false;
        }
        if (!pay(player, s)) {
            return false;
        }
        state().research.add(key);
        give(player, s.output());
        MutableComponent revealed = Component.empty();
        int n = 0;
        for (Workshop o : defs().workshops().values()) {
            for (Service x : o.services()) {
                if (x.unlock().equals(key)) {
                    if (n++ > 0) {
                        revealed.append(", ");
                    }
                    revealed.append(name(x));
                }
            }
        }
        TerresBrisees.LOGGER.info("Recherche terminée par {} : {} ({} recette(s) révélée(s))", player.getScoreboardName(), key, n);
        result(player, w, n > 0 ? msg("researched", name(s), revealed) : msg("researched_alone", name(s)));
        return true;
    }

    private static boolean experiment(ServerPlayer player, Workshop w, Service s, int lv) {
        if (!pay(player, s)) {
            return false;
        }
        double chance = WorkshopRules.chance(w, s, lv) + (fr.terresbrisees.expansion.ExpansionManager.relic(w.building()) ? 0.15 : 0);
        boolean ok = player.getRandom().nextDouble() < chance;
        List<Cost> out = ok ? s.output() : s.failure();
        give(player, out);
        if (!ok) {
            apply(player, s.effects(), 1);
            player.level().sendParticles(ParticleTypes.LARGE_SMOKE, player.getX(), player.getY() + 1, player.getZ(), 30, 0.5, 0.5, 0.5, 0.02);
        } else {
            count("experiment_ok", 1);
            player.level().sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 1, player.getZ(), 30, 0.5, 0.5, 0.5, 0.05);
        }
        TerresBrisees.LOGGER.info("Expérience {} de {} : {} (chance {} %), résultat {}", s.id(), player.getScoreboardName(),
                ok ? "réussie" : "ratée", Math.round(chance * 100), ActivityManager.text(out));
        result(player, w, msg(ok ? "experiment_ok" : "experiment_failed", name(s), items(out)));
        return true;
    }

    private static boolean learn(ServerPlayer player, Workshop w, Service s, WorkshopState.Player p, String key) {
        if (p.known.contains(key)) {
            error(player, "already_known");
            return false;
        }
        if (!pay(player, s)) {
            return false;
        }
        p.known.add(key);
        give(player, s.output());
        apply(player, s.effects(), 1);
        TerresBrisees.LOGGER.info("Savoir appris par {} : {}", player.getScoreboardName(), key);
        result(player, w, msg("learned", name(s)));
        return true;
    }

    // ------------------------------------------------------------------ market

    private static long day() {
        return server().overworld().getOverworldClockTime() / 24000L;
    }

    private static String goods(Service s) {
        Item i = s.kind() == Kind.BUY ? s.output().getFirst().item() : s.cost().getFirst().item();
        return BuiltInRegistries.ITEM.getKey(i).toString();
    }

    /** The daily swing of one good, between -1 and 1. */
    private static double swing(String goods, long day) {
        long h = goods.hashCode() * 0x9E3779B97F4A7C15L ^ (day * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return ((h & 0xFFFF) / 65535.0) * 2 - 1;
    }

    private static double value(Workshop w, Service s, long day) {
        String g = goods(s);
        double daily = 1 + swing(g, day) * w.setting("daily_swing", 0.25);
        double pressure = 1 + state().pressure.getOrDefault(g, 0) / 100.0;
        return s.price() * daily * pressure;
    }

    private static int price(Workshop w, Service s, ServerPlayer player, int lv, long day) {
        double v = value(w, s, day);
        double spread = w.setting("spread", 0.2);
        double edge = w.setting("edge_per_level", 0.03) * (lv - 1);
        if (s.faction() != null) {
            edge += Math.min(0.1, reputation(player, s.faction()) / 3000.0);
        }
        edge = Math.min(edge, spread * 0.75);
        if (fr.terresbrisees.expansion.ExpansionManager.relic(w.building())) {
            edge = Math.min(spread * 0.95, edge + 0.1);
        }
        return s.kind() == Kind.BUY ? (int) Math.max(1, Math.ceil(v * (1 + spread - edge)))
                : (int) Math.max(1, Math.floor(v * (1 - spread + edge)));
    }

    /** The change since yesterday, in percent. */
    private static int trend(Workshop w, Service s, long day) {
        String g = goods(s);
        double sw = w.setting("daily_swing", 0.25);
        double before = 1 + swing(g, day - 1) * sw, today = 1 + swing(g, day) * sw;
        return (int) Math.round((today / before - 1) * 100) + state().pressure.getOrDefault(g, 0);
    }

    private static boolean trade(ServerPlayer player, Workshop w, Service s, int lv) {
        int price = price(w, s, player, lv, day());
        List<Cost> money = List.of(new Cost(w.currency(), price));
        String g = goods(s);
        int step = (int) w.setting("pressure_step", 5), max = (int) w.setting("pressure_max", 50);
        if (s.kind() == Kind.BUY) {
            if (!BuildingManager.pay(player, money)) {
                return false;
            }
            give(player, s.output());
            state().pressure.merge(g, step, (a, b) -> Math.min(max, a + b));
            result(player, w, msg("bought", items(s.output()), price));
        } else {
            if (!BuildingManager.pay(player, s.cost())) {
                return false;
            }
            give(player, money);
            state().pressure.merge(g, -step, (a, b) -> Math.max(-max, a + b));
            result(player, w, msg("sold", items(s.cost()), price));
        }
        if (state().pressureTime == 0) {
            state().pressureTime = now();
        }
        TerresBrisees.LOGGER.info("Marché : {} {} {} pour {} denier(s) (jour {}, pression {} %)", player.getScoreboardName(),
                s.kind() == Kind.BUY ? "achète" : "vend", ActivityManager.text(s.kind() == Kind.BUY ? s.output() : s.cost()), price, day(),
                state().pressure.get(g));
        return true;
    }

    private static void relaxMarket() {
        WorkshopState s = state();
        if (s.pressure.isEmpty()) {
            return;
        }
        Workshop w = offering(Kind.SELL);
        int every = w == null ? 120 : (int) w.setting("pressure_decay_seconds", 120);
        long steps = (now() - s.pressureTime) / Math.max(1, every);
        if (steps <= 0) {
            return;
        }
        s.pressureTime += steps * every;
        for (String k : List.copyOf(s.pressure.keySet())) {
            int v = s.pressure.get(k);
            int next = v > 0 ? (int) Math.max(0, v - steps) : (int) Math.min(0, v + steps);
            if (next == 0) {
                s.pressure.remove(k);
            } else {
                s.pressure.put(k, next);
            }
        }
        dirty();
    }

    // ------------------------------------------------------------------ tavern

    private static boolean contract(ServerPlayer player, Workshop w, Service s) {
        if (!pay(player, s)) {
            return false;
        }
        give(player, relicYield(w, s.output()));
        TerresBrisees.LOGGER.info("Contrat de taverne rempli par {} : {}, récompense {}", player.getScoreboardName(), s.id(),
                ActivityManager.text(s.output()));
        result(player, w, msg("contract_done", name(s), items(s.output())));
        return true;
    }

    private static ShardDefinition pickDungeon(ServerPlayer player) {
        List<ShardDefinition> all = new ArrayList<>(), missing = new ArrayList<>();
        for (ShardDefinition d : ContentLoader.get().shards().values()) {
            if (DungeonManager.target(d) == null) {
                continue;
            }
            all.add(d);
            if (!world().shards.obtained.contains(d.id())) {
                missing.add(d);
            }
        }
        List<ShardDefinition> from = missing.isEmpty() ? all : missing;
        return from.isEmpty() ? null : from.get(player.getRandom().nextInt(from.size()));
    }

    private static Component biome(ShardDefinition d) {
        return Component.translatable("biome." + d.biome().getNamespace() + "." + d.biome().getPath());
    }

    private static Component dimension(GlobalPos t) {
        Identifier id = t.dimension().identifier();
        return Component.translatableWithFallback("dimension_name.terres_brisees." + id.getNamespace() + "." + id.getPath(), id.getPath());
    }

    private static Component direction(ServerPlayer player, BlockPos to) {
        double dx = to.getX() - player.getX(), dz = to.getZ() - player.getZ();
        int i = Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(dx, -dz)) / 45), 8);
        return msg("dir." + i);
    }

    private static boolean rumor(ServerPlayer player, Workshop w, Service s, int lv) {
        ShardDefinition d = pickDungeon(player);
        if (d == null) {
            error(player, "no_dungeon");
            return false;
        }
        if (!pay(player, s)) {
            return false;
        }
        GlobalPos t = DungeonManager.target(d);
        MutableComponent text = msg("rumor", Component.translatable(d.dungeon().name()), biome(d), Component.translatable(d.boss().name()));
        if (t.dimension() == player.level().dimension()) {
            int dist = (int) (Math.round(Math.hypot(t.pos().getX() - player.getX(), t.pos().getZ() - player.getZ()) / 100.0) * 100);
            text.append(" ").append(msg("rumor_where", direction(player, t.pos()), Math.max(100, dist)));
        } else {
            text.append(" ").append(msg("rumor_dimension", dimension(t)));
        }
        if (lv >= 2 && d.boss().ability() != null) {
            text.append(" ").append(msg("rumor_ability", msg("ability." + d.boss().ability().kind().name().toLowerCase(Locale.ROOT))));
        }
        if (lv >= 3 && d.boss().onHitEffect() != null) {
            MobEffect e = BuiltInRegistries.MOB_EFFECT.getValue(d.boss().onHitEffect());
            if (e != null) {
                text.append(" ").append(msg("rumor_effect", e.getDisplayName()));
            }
        }
        TerresBrisees.LOGGER.info("Rumeur entendue par {} : {}", player.getScoreboardName(), d.id());
        result(player, w, text);
        return true;
    }

    private static boolean rest(ServerPlayer player, Workshop w, Service s, int lv) {
        if (!pay(player, s)) {
            return false;
        }
        player.setHealth(player.getMaxHealth());
        player.getFoodData().setFoodLevel(20);
        player.getFoodData().setSaturation(10);
        cure(player);
        apply(player, s.effects(), Math.min(4, 1 + 0.25 * (lv - 1)));
        give(player, s.output());
        TerresBrisees.LOGGER.info("Repos de {} à la taverne", player.getScoreboardName());
        result(player, w, msg("rested"));
        return true;
    }

    private static boolean round(ServerPlayer player, Workshop w, Service s) {
        Activities.Faction f = s.faction() == null ? null : ActivityLoader.get().factions().get(s.faction());
        if (f == null || !pay(player, s)) {
            return false;
        }
        give(player, s.output());
        result(player, w, msg("round", Component.translatable(f.name()), s.reputation()));
        return true;
    }

    // ------------------------------------------------------------------ barracks

    private static boolean hunt(ServerPlayer player, Workshop w, Service s) {
        Activities.Contract c = ActivityLoader.get().contracts().get(s.target());
        if (c == null) {
            return false;
        }
        ActivityState.Player a = world().activities.player(player.getUUID());
        if (c.id().equals(a.contract)) {
            error(player, "hunt_running", a.kills, c.count());
            return false;
        }
        ActivityManager.handle(player, new Payloads.ActivityAction(Payloads.ActivityKind.ACCEPT_CONTRACT, c.id(), 0));
        if (!c.id().equals(a.contract)) {
            return false;
        }
        result(player, w, msg("hunt", Component.translatable(c.name()), c.count(), BuiltInRegistries.ENTITY_TYPE.getValue(c.target()).getDescription()));
        return true;
    }

    private static boolean alarm(ServerPlayer player, Workshop w, Service s) {
        if (!pay(player, s)) {
            return false;
        }
        state().alarmUntil = now() + Math.max(10, s.seconds());
        TerresBrisees.LOGGER.info("Alarme de la caserne sonnée par {}", player.getScoreboardName());
        defend(w);
        result(player, w, msg("alarm", s.seconds()));
        return true;
    }

    private static boolean guard(ServerPlayer player, Workshop w, Service s, int lv) {
        int max = w.table("guards", lv, lv) + (fr.terresbrisees.expansion.ExpansionManager.relic(w.building()) ? 2 : 0);
        if (state().guards >= max) {
            error(player, "guards_full", max);
            return false;
        }
        if (!pay(player, s)) {
            return false;
        }
        state().guards++;
        TerresBrisees.LOGGER.info("Poste de garde installé par {} : {}/{}", player.getScoreboardName(), state().guards, max);
        keepGuards(w);
        result(player, w, msg("guard", state().guards, max));
        return true;
    }

    private static final Map<fr.terresbrisees.data.BuildingDefinition.Level, int[]> EDGES = new java.util.IdentityHashMap<>();

    public static BlockPos front(Site site, int offset) {
        if (site.monument()) {
            // Keep to the free ground beside the entrance.
            return site.entrance(Math.clamp(offset, -2, 2));
        }
        var fp = site.definition.footprint();
        int y = site.definition.sink();
        int cx = fp.getX() / 2, z = fp.getZ() - 1;
        if (site.definition.designed()) {
            // Stand in front of what is built so far.
            int[] edge = EDGES.computeIfAbsent(site.levelDefinition, lv -> {
                int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = 0;
                for (Schematic.Entry e : lv.schematic().blocks()) {
                    minX = Math.min(minX, e.pos().getX());
                    maxX = Math.max(maxX, e.pos().getX());
                    maxZ = Math.max(maxZ, e.pos().getZ());
                }
                return new int[] {(minX + maxX) / 2, Math.max(1, maxZ)};
            });
            cx = edge[0];
            z = edge[1];
        }
        int x = Math.clamp(cx + offset, 0, fp.getX() - 1);
        BlockPos f = site.origin.offset(Schematic.rotate(new BlockPos(x, y, z), fp, site.rotation));
        BlockPos in = site.origin.offset(Schematic.rotate(new BlockPos(x, y, z - 1), fp, site.rotation));
        return f.offset(f.subtract(in).multiply(3));
    }

    private static void keepGuards(Workshop w) {
        Site home = world().sites.get(w.building());
        if (home == null || !home.bound() || home.effectiveLevel() <= 0) {
            return;
        }
        ServerLevel level = server().getLevel(home.dimension);
        if (level == null) {
            return;
        }
        int n = Math.min(state().guards, w.table("guards", home.effectiveLevel(), home.effectiveLevel()) + (fr.terresbrisees.expansion.ExpansionManager.relic(w.building()) ? 2 : 0));
        List<Site> posts = new ArrayList<>();
        posts.add(home);
        for (Site s : world().sites.values()) {
            if (s != home && s.bound() && s.effectiveLevel() > 0 && s.dimension == home.dimension) {
                posts.add(s);
            }
        }
        for (int i = 0; i < n; i++) {
            Site post = posts.get(i % posts.size());
            BlockPos at = front(post, (i / posts.size()) * 3 - 4);
            if (!level.isLoaded(at) || !level.isPositionEntityTicking(at)) {
                continue;
            }
            String tag = GUARD_TAG + i;
            List<IronGolem> found = level.getEntitiesOfClass(IronGolem.class, post.monument() ? AABB.of(post.bounds).inflate(128) : new AABB(at).inflate(128), g -> g.entityTags().contains(tag));
            if (!found.isEmpty()) {
                for (int k = 1; k < found.size(); k++) {
                    found.get(k).discard();
                }
                continue;
            }
            IronGolem g = EntityType.IRON_GOLEM.create(level, EntitySpawnReason.EVENT);
            if (g == null) {
                continue;
            }
            BlockPos spot = ProgressionManager.landing(level, at);
            g.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0, 0);
            g.setPlayerCreated(true);
            g.setPersistenceRequired();
            g.setCustomName(msg("guard_name", i + 1));
            g.setHomeTo(spot, 16);
            g.addTag(tag);
            level.addFreshEntity(g);
            TerresBrisees.LOGGER.info("Garde {} posté devant {} en {}", i + 1, post.building.getPath(), spot.toShortString());
        }
    }

    private static void defend(Workshop w) {
        int lv = level(w);
        Site home = world().sites.get(w.building());
        if (lv <= 0 || home == null || !home.bound()) {
            return;
        }
        ServerLevel level = server().getLevel(home.dimension);
        if (level == null || level.players().isEmpty()) {
            return;
        }
        int radius = w.table("defense_radius", lv, 16 + 8 * lv);
        boolean alarm = state().alarmUntil > now();
        Service alarmService = w.services().stream().filter(s -> s.kind() == Kind.ALARM).findFirst().orElse(null);
        Set<Mob> seen = new java.util.HashSet<>();
        for (Site s : world().sites.values()) {
            if (!s.bound() || s.effectiveLevel() <= 0 || s.dimension != home.dimension) {
                continue;
            }
            AABB box = AABB.of(s.area()).inflate(radius);
            for (Mob m : level.getEntitiesOfClass(Mob.class, box, m -> m instanceof Enemy && !(m instanceof ShardBoss) && m.isAlive())) {
                if (!seen.add(m)) {
                    continue;
                }
                m.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 80, lv >= 15 ? 2 : lv >= 4 ? 1 : 0));
                m.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 80, lv >= 15 ? 2 : lv >= 3 ? 1 : 0));
                if (lv >= 2 || alarm) {
                    m.addEffect(new MobEffectInstance(MobEffects.GLOWING, 80, 0));
                }
                if (alarm) {
                    m.hurtServer(level, level.damageSources().magic(), (float) w.setting("alarm_damage", 3));
                }
            }
            if (alarm && alarmService != null) {
                for (ServerPlayer p : level.players()) {
                    if (box.contains(p.position())) {
                        for (Effect e : alarmService.effects()) {
                            passive(p, e);
                        }
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ observatory

    private static boolean reading(ServerPlayer player, Workshop w, Service s, java.util.function.Supplier<Component> text) {
        if (!pay(player, s)) {
            return false;
        }
        Component c = text.get();
        give(player, s.output());
        TerresBrisees.LOGGER.info("Lecture {} par {} : {}", s.id(), player.getScoreboardName(), c.getString());
        result(player, w, c);
        return true;
    }

    private static Component sky(ServerLevel any) {
        ServerLevel level = server().overworld();
        long t = level.getOverworldClockTime();
        long day = t / 24000L, tick = t % 24000L;
        String part = tick < 1000 ? "dawn" : tick < 11000 ? "day" : tick < 13000 ? "dusk" : "night";
        var wd = level.getWeatherData();
        int minutes = Math.max(1, (wd.getClearWeatherTime() > 0 ? wd.getClearWeatherTime() : wd.getRainTime()) / 1200);
        String weather = wd.isRaining() ? (wd.isThundering() ? "storm" : "rain") : "clear";
        return msg("sky", day + 1, msg("sky." + part), msg("moon." + (day % 8)), msg("weather." + weather, minutes));
    }

    private static Component shardReading(ServerPlayer player) {
        var shards = ContentLoader.get().shards();
        int got = (int) shards.keySet().stream().filter(world().shards.obtained::contains).count();
        MutableComponent out = msg("shards", got, shards.size());
        ShardDefinition best = null;
        double bestDist = Double.MAX_VALUE;
        for (ShardDefinition d : shards.values()) {
            GlobalPos t = DungeonManager.target(d);
            if (t == null || world().shards.obtained.contains(d.id()) || t.dimension() != player.level().dimension()) {
                continue;
            }
            double dist = Math.hypot(t.pos().getX() - player.getX(), t.pos().getZ() - player.getZ());
            if (dist < bestDist) {
                bestDist = dist;
                best = d;
            }
        }
        if (best != null) {
            GlobalPos t = DungeonManager.target(best);
            out.append(" ").append(msg("shards_nearest", new ItemStack(TerresBrisees.shard(best.color())).getHoverName(),
                    direction(player, t.pos()), (int) bestDist));
        }
        return out;
    }

    private static boolean clue(ServerPlayer player, Workshop w, Service s, int lv) {
        ShardDefinition d = pickDungeon(player);
        if (d == null) {
            error(player, "no_dungeon");
            return false;
        }
        if (!pay(player, s)) {
            return false;
        }
        GlobalPos t = DungeonManager.target(d);
        int guards = d.dungeon().guards().stream().mapToInt(ShardDefinition.Spawn::count).sum();
        MutableComponent text = msg("clue", Component.translatable(d.dungeon().name()), dimension(t), t.pos().getX(), t.pos().getZ(),
                Component.translatable(d.boss().name()), (int) d.boss().health(), guards);
        if (lv >= 3) {
            for (Completion.SecretRoom r : CompletionLoader.get().rooms().values()) {
                if (r.shard().equals(d.id()) && !r.hint().isEmpty()) {
                    text.append(" ").append(msg("clue_room", Component.translatable(r.hint())));
                }
            }
        }
        give(player, s.output());
        TerresBrisees.LOGGER.info("Indice de donjon obtenu par {} : {} en {}", player.getScoreboardName(), d.id(), t.pos().toShortString());
        result(player, w, text);
        return true;
    }

    // ------------------------------------------------------------------ sanctuary

    private static ShardColor color(Service s) {
        try {
            return ShardColor.byId(s.target().getPath());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static boolean exhibit(ServerPlayer player, Workshop w, Service s, int lv) {
        ShardColor c = color(s);
        if (c == null) {
            return false;
        }
        WorkshopState st = state();
        if (st.exhibited.contains(s.target())) {
            error(player, "already_exhibited");
            return false;
        }
        int slots = w.table("slots", lv, lv * 3) + (fr.terresbrisees.expansion.ExpansionManager.relic(w.building()) ? 3 : 0);
        if (st.exhibited.size() >= slots) {
            error(player, "slots_full", slots);
            return false;
        }
        if (!BuildingManager.pay(player, List.of(new Cost(TerresBrisees.shard(c), 1)))) {
            return false;
        }
        st.exhibited.add(s.target());
        st.counters.merge("exhibited_max", st.exhibited.size(), Math::max);
        TerresBrisees.LOGGER.info("Éclat exposé par {} : {} ({}/{})", player.getScoreboardName(), c.id(), st.exhibited.size(), slots);
        result(player, w, msg("exhibited", new ItemStack(TerresBrisees.shard(c)).getHoverName(), st.exhibited.size(), slots));
        return true;
    }

    private static boolean retrieve(ServerPlayer player, Workshop w, Service s) {
        ShardColor c = color(s);
        if (c == null || !state().exhibited.remove(s.target())) {
            error(player, "not_exhibited");
            return false;
        }
        give(player, List.of(new Cost(TerresBrisees.shard(c), 1)));
        for (WorkshopState.Player p : state().players.values()) {
            if (p.attuned.equals(c.id())) {
                p.attuned = "";
            }
        }
        TerresBrisees.LOGGER.info("Éclat repris par {} : {}", player.getScoreboardName(), c.id());
        result(player, w, msg("retrieved", new ItemStack(TerresBrisees.shard(c)).getHoverName()));
        return true;
    }

    private static boolean attune(ServerPlayer player, Workshop w, Service s, WorkshopState.Player p) {
        ShardColor c = color(s);
        if (c == null || !state().exhibited.contains(s.target())) {
            error(player, "not_exhibited");
            return false;
        }
        Effect e = w.attunements().get(c.id());
        if (e == null || !pay(player, s)) {
            return false;
        }
        p.attuned = c.id();
        attuned(player, w, p);
        MobEffect me = BuiltInRegistries.MOB_EFFECT.getValue(e.effect());
        TerresBrisees.LOGGER.info("Accord de {} avec l’éclat {} : {}", player.getScoreboardName(), c.id(), e.effect());
        result(player, w, msg("attuned", new ItemStack(TerresBrisees.shard(c)).getHoverName(), me.getDisplayName()));
        return true;
    }

    private static void attuned(ServerPlayer player, Workshop w, WorkshopState.Player p) {
        Effect e = w.attunements().get(p.attuned);
        if (e == null) {
            return;
        }
        int amp = e.amplifier() + (state().exhibited.size() >= (int) w.setting("harmony", 8) ? 1 : 0);
        passive(player, new Effect(e.effect(), e.seconds(), amp));
    }

    public static int compassTier(ItemStack st) {
        CustomData d = st.get(DataComponents.CUSTOM_DATA);
        return d == null ? 0 : d.copyTag().getIntOr(COMPASS_TIER, 0);
    }

    private static boolean compass(ServerPlayer player, Workshop w, Service s, int lv) {
        Inventory inv = player.getInventory();
        ItemStack target = ItemStack.EMPTY;
        ItemStack held = player.getMainHandItem();
        lv = Math.min(lv, 5);
        if (held.getItem() instanceof ShardCompassItem && compassTier(held) < lv) {
            target = held;
        } else {
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack st = inv.getItem(i);
                if (st.getItem() instanceof ShardCompassItem && compassTier(st) < lv
                        && (target.isEmpty() || compassTier(st) < compassTier(target))) {
                    target = st;
                }
            }
        }
        if (target.isEmpty()) {
            error(player, "no_compass", lv);
            return false;
        }
        if (!pay(player, s)) {
            return false;
        }
        int tier = compassTier(target) + 1;
        CustomData.update(DataComponents.CUSTOM_DATA, target, tag -> tag.putInt(COMPASS_TIER, tier));
        fr.terresbrisees.completion.AchievementProgress.best("s_boussole", tier);
        target.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        inv.setChanged();
        TerresBrisees.LOGGER.info("Boussole améliorée par {} : {} au rang {}", player.getScoreboardName(),
                BuiltInRegistries.ITEM.getKey(target.getItem()), tier);
        result(player, w, msg("compass_upgraded", target.getHoverName(), tier, msg("compass_tier." + Math.min(5, tier))));
        return true;
    }

    /** What an upgraded compass adds when used. */
    public static void compassBonus(ServerPlayer player, ShardDefinition def, GlobalPos real, GlobalPos aim, int tier) {
        MutableComponent text = msg("compass_coords", Component.translatable(def.dungeon().name()), real.pos().getX(), real.pos().getY(),
                real.pos().getZ(), direction(player, aim.pos()));
        if (tier >= 3) {
            text.append(" ").append(msg("compass_boss", Component.translatable(def.boss().name()), (int) def.boss().health()));
            for (Completion.SecretRoom r : CompletionLoader.get().rooms().values()) {
                if (r.shard().equals(def.id()) && !r.hint().isEmpty() && !world().completion.rooms.contains(r.id())) {
                    text.append(" ").append(msg("clue_room", Component.translatable(r.hint())));
                }
            }
        }
        player.sendSystemMessage(text.withStyle(ChatFormatting.LIGHT_PURPLE));
        if (tier >= 4) {
            player.addEffect(new MobEffectInstance(MobEffects.SPEED, 600, 0));
        }
        if (tier >= 5) {
            player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 1200, 0));
            player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 600, 0));
        }
        TerresBrisees.LOGGER.info("Boussole accordée de rang {} utilisée par {} vers {}", tier, player.getScoreboardName(), def.id());
    }

    // ------------------------------------------------------------------ library

    private static boolean lore(ServerPlayer player, Workshop w, Service s) {
        if (!pay(player, s)) {
            return false;
        }
        give(player, s.output());
        openPage(s.target());
        TerresBrisees.LOGGER.info("Chronique restaurée par {} : {}", player.getScoreboardName(), s.target());
        result(player, w, msg("lore", name(s)));
        return true;
    }

    private static void openPage(Identifier page) {
        if (page != null && ContentLoader.get().pages().stream().anyMatch(p -> p.id().equals(page)) && world().progress.pages.add(page)) {
            ProgressionManager.syncAll();
        }
    }

    // ------------------------------------------------------------------ greenhouse

    private static boolean grow(ServerPlayer player, Workshop w, Service s, WorkshopState.Player p, String key, int lv) {
        int plots = w.table("plots", lv, lv);
        if (p.growing.size() >= plots) {
            error(player, "plots_full", plots);
            return false;
        }
        if (!pay(player, s)) {
            return false;
        }
        int time = (int) Math.max(1, Math.round(s.seconds() * Math.max(0.3, Math.pow(w.setting("grow_per_level", 0.85), lv - 1))));
        if (fr.terresbrisees.expansion.ExpansionManager.relic(w.building())) {
            time = Math.max(1, time / 2);
        }
        p.growing.put(key, now() + time);
        TerresBrisees.LOGGER.info("Culture lancée par {} : {} ({} s)", player.getScoreboardName(), s.id(), time);
        result(player, w, msg("planted", name(s), time));
        return true;
    }

    private static void harvest(ServerPlayer player, Workshop w, Service s, WorkshopState.Player p, String key) {
        long left = p.growing.get(key) - now();
        if (left > 0) {
            error(player, "growing", left);
            return;
        }
        p.growing.remove(key);
        List<Cost> got = relicYield(w, s.output());
        give(player, got);
        if (got.stream().anyMatch(c -> ExtensionItems.CROP_IDS.stream().anyMatch(id -> ExtensionItems.get(id) == c.item()))) {
            count("harvest", 1);
        }
        TerresBrisees.LOGGER.info("Récolte de {} : {}", player.getScoreboardName(), ActivityManager.text(s.output()));
        result(player, w, msg("harvested", items(got)));
        dirty();
    }

    public static int greenhouseLevel(ServerLevel level, BlockPos pos) {
        WorldState ws = world();
        if (ws == null) {
            return 0;
        }
        Workshop w = offering(Kind.FERTILIZE);
        Site site = w == null ? null : ws.sites.get(w.building());
        return site != null && site.bound() && site.dimension == level.dimension() && site.bounds.isInside(pos) ? site.effectiveLevel() : 0;
    }

    private static boolean fertilize(ServerPlayer player, Workshop w, Service s, int lv) {
        Site site = world().sites.get(w.building());
        ServerLevel level = site == null ? null : server().getLevel(site.dimension);
        if (level == null) {
            return false;
        }
        List<BlockPos> crops = new ArrayList<>();
        var b = site.bounds;
        for (BlockPos pos : BlockPos.betweenClosed(b.minX(), b.minY(), b.minZ(), b.maxX(), Math.min(b.maxY(), b.minY() + 4), b.maxZ())) {
            BlockState st = level.getBlockState(pos);
            if (st.getBlock() instanceof CropBlock c && !c.isMaxAge(st)) {
                crops.add(pos.immutable());
            }
        }
        if (crops.isEmpty()) {
            error(player, "no_crops");
            return false;
        }
        if (!pay(player, s)) {
            return false;
        }
        for (BlockPos pos : crops) {
            BlockState st = level.getBlockState(pos);
            CropBlock c = (CropBlock) st.getBlock();
            level.setBlock(pos, c.getStateForAge(Math.min(c.getMaxAge(), c.getAge(st) + 2 + Math.min(lv, 5))), 2);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 4, 0.3, 0.3, 0.3, 0);
        }
        TerresBrisees.LOGGER.info("Serre fertilisée par {} : {} culture(s)", player.getScoreboardName(), crops.size());
        result(player, w, msg("fertilized", crops.size()));
        return true;
    }

    // ------------------------------------------------------------------ items

    public static void apply(ServerPlayer player, List<Effect> effects, double scale) {
        for (Effect e : effects) {
            BuiltInRegistries.MOB_EFFECT.get(e.effect()).ifPresent(h -> {
                if (h.value().isInstantenous()) {
                    player.addEffect(new MobEffectInstance(h, 1, e.amplifier()));
                } else {
                    player.addEffect(new MobEffectInstance(h, (int) (e.seconds() * 20 * scale), e.amplifier()));
                }
            });
        }
    }

    private static void passive(ServerPlayer player, Effect e) {
        BuiltInRegistries.MOB_EFFECT.get(e.effect()).ifPresent(h -> {
            MobEffectInstance cur = player.getEffect(h);
            if (cur == null || cur.getAmplifier() < e.amplifier() || (cur.getAmplifier() == e.amplifier() && cur.getDuration() < 260)) {
                player.addEffect(new MobEffectInstance(h, 320, e.amplifier(), true, false, true));
            }
        });
    }

    private static int cure(ServerPlayer player) {
        List<Holder<MobEffect>> bad = new ArrayList<>();
        for (MobEffectInstance i : player.getActiveEffects()) {
            if (i.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
                bad.add(i.getEffect());
            }
        }
        bad.forEach(player::removeEffect);
        player.clearFire();
        return bad.size();
    }

    static void consumed(ServerPlayer player, Use use) {
        switch (use.power()) {
            case HEAL -> player.heal((float) use.amount());
            case CURE -> {
                int n = cure(player);
                if (use.amount() > 0) {
                    player.heal((float) use.amount());
                }
                TerresBrisees.LOGGER.info("Antidote bu par {} : {} effet(s) dissipé(s)", player.getScoreboardName(), n);
            }
            default -> {}
        }
        apply(player, use.effects(), 1);
        TerresBrisees.LOGGER.info("{} consomme {}", player.getScoreboardName(), BuiltInRegistries.ITEM.getKey(use.item()));
        fr.terresbrisees.completion.AchievementProgress.discover("utilise", BuiltInRegistries.ITEM.getKey(use.item()));
    }

    static boolean useItem(ServerPlayer player, ItemStack stack, InteractionHand hand, Use use) {
        if (state() == null) {
            return false;
        }
        ServerLevel level = player.level();
        switch (use.power()) {
            case LIGHT -> {
                for (Mob m : hostiles(level, player, use.radius())) {
                    m.addEffect(new MobEffectInstance(MobEffects.GLOWING, 400, 0));
                }
                level.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 1, player.getZ(), 40, 1, 1, 1, 0.1);
            }
            case RECALL -> {
                Site site = use.destination() == null ? null : world().sites.get(use.destination());
                if (site == null || !site.bound() || site.effectiveLevel() <= 0) {
                    error(player, "no_village");
                    return false;
                }
                ServerLevel to = server().getLevel(site.dimension);
                BlockPos at = front(site, 0);
                to.getChunkAt(at);
                BlockPos spot = ProgressionManager.landing(to, at);
                player.teleportTo(to, spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, Set.of(), player.getYRot(), player.getXRot(), true);
                player.resetFallDistance();
            }
            case BLINK -> {
                Vec3 look = player.getLookAngle();
                Vec3 from = player.position();
                Vec3 best = null;
                for (double d = 1; d <= use.radius(); d += 0.5) {
                    Vec3 c = from.add(look.scale(d));
                    AABB box = player.getBoundingBox().move(c.subtract(from));
                    if (!level.noCollision(player, box)) {
                        break;
                    }
                    best = c;
                }
                if (best == null) {
                    error(player, "no_room");
                    return false;
                }
                level.sendParticles(ParticleTypes.PORTAL, from.x, from.y + 1, from.z, 30, 0.3, 0.6, 0.3, 0.2);
                player.teleportTo(best.x, best.y, best.z);
                player.resetFallDistance();
            }
            case WARD -> {
                for (ServerPlayer o : level.players()) {
                    if (o != player && o.distanceTo(player) <= use.radius()) {
                        apply(o, use.effects(), 1);
                    }
                }
                level.sendParticles(ParticleTypes.ENCHANT, player.getX(), player.getY() + 1, player.getZ(), 60, 1, 1, 1, 0.5);
            }
            case STORM -> {
                List<Mob> mobs = hostiles(level, player, use.radius());
                if (mobs.isEmpty()) {
                    error(player, "no_target");
                    return false;
                }
                for (Mob m : mobs) {
                    LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level, EntitySpawnReason.EVENT);
                    if (bolt != null) {
                        bolt.snapTo(m.getX(), m.getY(), m.getZ(), 0, 0);
                        bolt.setVisualOnly(true);
                        level.addFreshEntity(bolt);
                    }
                    m.hurtServer(level, level.damageSources().indirectMagic(player, player), (float) use.amount());
                }
            }
            case SKY -> player.sendSystemMessage(sky(level).copy().withStyle(ChatFormatting.AQUA));
            case SHARDS -> player.sendSystemMessage(shardReading(player).copy().withStyle(ChatFormatting.AQUA));
            case READ -> {
                player.sendSystemMessage(Component.translatable(use.text()).withStyle(ChatFormatting.ITALIC, ChatFormatting.GOLD));
                openPage(use.page());
            }
            case HEAL, CURE, NONE -> consumed(player, use);
        }
        if (use.power() != Workshops.Power.HEAL && use.power() != Workshops.Power.CURE && use.power() != Workshops.Power.NONE) {
            apply(player, use.effects(), 1);
        }
        TerresBrisees.LOGGER.info("{} utilise {} ({})", player.getScoreboardName(), BuiltInRegistries.ITEM.getKey(use.item()),
                use.power().name().toLowerCase(Locale.ROOT));
        fr.terresbrisees.activity.Vocations.onMagicUsed(player, use.item());
        fr.terresbrisees.completion.AchievementProgress.discover("utilise", BuiltInRegistries.ITEM.getKey(use.item()));
        if (use.cooldown() > 0) {
            player.getCooldowns().addCooldown(stack, use.cooldown() * 20);
        }
        if (stack.isDamageableItem()) {
            stack.hurtAndBreak(1, player, hand);
        } else if (use.power() == Workshops.Power.SHARDS) {
            stack.consume(1, player);
        }
        return true;
    }

    private static List<Mob> hostiles(ServerLevel level, ServerPlayer player, int radius) {
        return level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(radius), m -> m instanceof Enemy && m.isAlive());
    }

    // ------------------------------------------------------------------ world

    private static void onStation(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || state() == null || event.getHand() != InteractionHand.MAIN_HAND
                || player.isShiftKeyDown()) {
            return;
        }
        for (Workshop w : defs().workshops().values()) {
            Site site = world().sites.get(w.building());
            if (w.station() == null || site == null || !site.bound() || site.effectiveLevel() <= 0 || site.dimension != player.level().dimension()) {
                continue;
            }
            BlockPos at = site.origin.offset(Schematic.rotate(site.definition.station(w.station()), site.definition.footprint(), site.rotation));
            if (at.equals(event.getPos())) {
                event.setCancellationResult(InteractionResult.SUCCESS_SERVER);
                event.setCanceled(true);
                sync(player);
                PacketDistributor.sendToPlayer(player, new Payloads.OpenWorkshop(w.id()));
                TerresBrisees.LOGGER.info("{} ouvre l’atelier {} depuis son poste", player.getScoreboardName(), w.id().getPath());
                return;
            }
        }
    }

    private static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer) || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (event.getPlacedBlock().getBlock() instanceof BrokenCrop) {
            return;
        }
        PLACED.add(GlobalPos.of(level.dimension(), event.getPos().immutable()));
        if (PLACED.size() > 20000) {
            PLACED.remove(PLACED.iterator().next());
        }
    }

    private static <T> boolean matches(List<String> targets, Holder<T> h, ResourceKey<? extends Registry<T>> reg) {
        if (targets.isEmpty()) {
            return true;
        }
        for (String t : targets) {
            if (t.startsWith("#") ? h.is(TagKey.create(reg, Identifier.parse(t.substring(1)))) : h.is(Identifier.parse(t))) {
                return true;
            }
        }
        return false;
    }

    private static void find(Find f, ServerLevel level, BlockPos pos, Vec3 at, Collection<ItemEntity> drops, ServerPlayer player) {
        if (f.requires() != null && BuildingManager.levelOf(f.requires().building()) < f.requires().level()) {
            return;
        }
        if (!f.biomes().isEmpty()) {
            var biome = level.getBiome(pos);
            if (f.biomes().stream().noneMatch(biome::is)) {
                return;
            }
        }
        if (level.getRandom().nextDouble() >= f.chance()) {
            return;
        }
        ItemEntity e = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(f.item(), f.count()));
        e.setDefaultPickUpDelay();
        drops.add(e);
        TerresBrisees.LOGGER.info("Trouvaille de {} : {} x {}", player.getScoreboardName(), f.count(), BuiltInRegistries.ITEM.getKey(f.item()));
    }

    private static void onBlockDrops(BlockDropsEvent event) {
        if (state() == null || event.isCanceled() || !(event.getBreaker() instanceof ServerPlayer player)) {
            return;
        }
        if (PLACED.remove(GlobalPos.of(event.getLevel().dimension(), event.getPos()))) {
            return;
        }
        BlockState st = event.getState();
        if (st.getBlock() instanceof BrokenCrop c && c.isMaxAge(st)) {
            count("harvest", 1);
            int gh = greenhouseLevel(event.getLevel(), event.getPos());
            if (gh >= 3 && !event.getDrops().isEmpty()) {
                ItemEntity first = event.getDrops().getFirst();
                event.getDrops().add(new ItemEntity(event.getLevel(), first.getX(), first.getY(), first.getZ(), first.getItem().copyWithCount(1)));
            }
            return;
        }
        for (Find f : defs().finds()) {
            if (f.trigger() == Workshops.Trigger.BREAK && matches(f.targets(), st.typeHolder(), Registries.BLOCK)) {
                find(f, event.getLevel(), event.getPos(), Vec3.atCenterOf(event.getPos()), event.getDrops(), player);
            }
        }
    }

    private static void onLivingDrops(LivingDropsEvent event) {
        if (state() == null || event.isCanceled() || !(event.getEntity().level() instanceof ServerLevel level)
                || event.getEntity() instanceof ServerPlayer) {
            return;
        }
        if (event.getEntity().entityTags().stream().anyMatch(t -> t.startsWith(GUARD_TAG))) {
            event.getDrops().clear();
            return;
        }
        Entity k = event.getSource().getEntity();
        if (!(k instanceof ServerPlayer)) {
            k = event.getEntity().getKillCredit();
        }
        if (!(k instanceof ServerPlayer player)) {
            return;
        }
        for (Find f : defs().finds()) {
            if (f.trigger() == Workshops.Trigger.KILL && matches(f.targets(), event.getEntity().typeHolder(), Registries.ENTITY_TYPE)) {
                find(f, level, event.getEntity().blockPosition(), event.getEntity().position(), event.getDrops(), player);
            }
        }
    }

    private static long lastDay = -1;

    private static void onTick(ServerTickEvent.Post event) {
        WorkshopState s = state();
        if (s == null || ++ticks % 40 != 0) {
            return;
        }
        relaxMarket();
        long day = day();
        if (day != lastDay) {
            if (lastDay >= 0) {
                syncAll();
            }
            lastDay = day;
        }
        Workshop barracks = offering(Kind.GUARD);
        if (barracks != null) {
            keepGuards(barracks);
            defend(barracks);
        }
        Workshop sanctuary = offering(Kind.ATTUNE);
        if (sanctuary != null && level(sanctuary) > 0) {
            for (ServerPlayer p : server().getPlayerList().getPlayers()) {
                WorkshopState.Player wp = s.players.get(p.getUUID());
                if (wp != null && !wp.attuned.isEmpty() && p.isAlive()) {
                    attuned(p, sanctuary, wp);
                }
            }
        }
    }

    // ------------------------------------------------------------------ administration

    public static String describe(ServerPlayer player) {
        WorkshopState s = state();
        WorkshopState.Player p = s.player(player.getUUID());
        StringBuilder out = new StringBuilder("Ateliers de " + player.getScoreboardName() + " :");
        out.append("\n  recherches : ").append(s.research.isEmpty() ? "aucune" : String.join(", ", s.research));
        out.append("\n  savoirs : ").append(p.known.isEmpty() ? "aucun" : String.join(", ", p.known));
        out.append("\n  éclats exposés : ").append(s.exhibited.size()).append(", accord : ").append(p.attuned.isEmpty() ? "aucun" : p.attuned);
        out.append("\n  postes de garde : ").append(s.guards);
        out.append("\n  cultures en cours : ").append(p.growing.size());
        out.append("\n  marché : jour ").append(day());
        for (Workshop w : defs().workshops().values()) {
            int lv = level(w);
            if (lv <= 0) {
                continue;
            }
            out.append("\n  ").append(w.id().getPath()).append(" niveau ").append(lv);
            for (Service sv : w.services()) {
                if (WorkshopRules.market(sv.kind()) && sv.level() <= lv) {
                    out.append("\n    ").append(sv.id()).append(" : ").append(price(w, sv, player, lv, day())).append(" denier(s)");
                }
            }
        }
        return out.toString();
    }

    private static MutableComponent msg(String key, Object... args) {
        return Component.translatable("message.terres_brisees.workshop." + key, args);
    }

    private static void error(ServerPlayer player, String key, Object... args) {
        player.sendSystemMessage(msg(key, args).withStyle(ChatFormatting.RED));
    }
}
