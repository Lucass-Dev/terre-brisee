package fr.terresbrisees.activity;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.data.Activities.Bonus;
import fr.terresbrisees.data.Activities.Family;
import fr.terresbrisees.data.Activities.Goal;
import fr.terresbrisees.data.Activities.GoalKind;
import fr.terresbrisees.data.Activities.SourceKind;
import fr.terresbrisees.data.Activities.Vocation;
import fr.terresbrisees.data.Activities.VocationLevel;
import fr.terresbrisees.data.Activities.XpSource;
import fr.terresbrisees.data.ActivityLoader;
import fr.terresbrisees.network.Payloads;
import fr.terresbrisees.shard.ShardBoss;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.brewing.PlayerBrewedPotionEvent;
import net.neoforged.neoforge.event.entity.living.AnimalTameEvent;
import net.neoforged.neoforge.event.entity.living.BabyEntitySpawnEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEnchantItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * Professions and classes. A player may hold all of them; every one held earns its own experience and gives its own bonus,
 * and its higher ranks wait for the linked building.
 */
public final class Vocations {
    /** Experience for using a service of the linked building's workshop. */
    private static final int SERVICE_XP = 4;
    /** Blocks placed by players, which earn no experience when broken again. */
    private static final Set<GlobalPos> PLACED = new LinkedHashSet<>();
    private static final Map<UUID, Long> LAST_BLOCK = new HashMap<>();

    private Vocations() {}

    static void register(IEventBus bus) {
        bus.addListener(EventPriority.LOWEST, Vocations::onDeath);
        bus.addListener(EventPriority.LOWEST, Vocations::onBlockDrops);
        bus.addListener(EventPriority.LOWEST, Vocations::onLivingDrops);
        bus.addListener(EventPriority.LOWEST, Vocations::onFish);
        bus.addListener(EventPriority.LOWEST, Vocations::onPlace);
        bus.addListener(Vocations::onCraft);
        bus.addListener(Vocations::onSmelt);
        bus.addListener(Vocations::onDamage);
        bus.addListener(Vocations::onHeal);
        bus.addListener(EventPriority.LOWEST, Vocations::onShield);
        bus.addListener(Vocations::onEnchant);
        bus.addListener(Vocations::onBrew);
        bus.addListener(Vocations::onUseItem);
        bus.addListener(EventPriority.LOWEST, Vocations::onBreed);
        bus.addListener(EventPriority.LOWEST, Vocations::onTame);
    }

    private static ActivityState state() {
        var w = BuildingManager.state();
        return w == null ? null : w.activities;
    }

    private static Map<Identifier, Vocation> defs() {
        return ActivityLoader.get().vocations();
    }

    private static void dirty() {
        BuildingManager.state().setDirty();
    }

    /** The vocations the player holds, in display order. */
    public static List<Vocation> held(ServerPlayer player) {
        ActivityState s = state();
        ActivityState.Player p = s == null ? null : s.players.get(player.getUUID());
        if (p == null || p.vocations.isEmpty()) {
            return List.of();
        }
        return defs().values().stream().filter(v -> p.vocations.contains(v.id())).toList();
    }

    private static int xp(ServerPlayer player, Vocation v) {
        return state().player(player.getUUID()).xp(v.id());
    }

    private static VocationLevel rank(ServerPlayer player, Vocation v) {
        return v.at(v.level(xp(player, v)));
    }

    /** The summed bonus of every held vocation of one kind. */
    private static double bonus(ServerPlayer player, Bonus kind) {
        double sum = 0;
        for (Vocation v : held(player)) {
            if (v.bonus() == kind) {
                sum += rank(player, v).bonus();
            }
        }
        return sum;
    }

    /** The rank of one vocation for this player, or 0 when it is not held. */
    public static int level(ServerPlayer player, Identifier id) {
        Vocation v = defs().get(id);
        return v == null || !held(player).contains(v) ? 0 : v.level(xp(player, v));
    }

    // ------------------------------------------------------------------ choosing and unlocking

    public static void choose(ServerPlayer player, Payloads.VocationChoice choice) {
        if (state() == null || player.isSpectator()) {
            return;
        }
        ActivityState.Player p = state().player(player.getUUID());
        if (p.chosen) {
            return;
        }
        List<Vocation> picked = new ArrayList<>();
        for (Family family : Family.values()) {
            Identifier id = family == Family.CLASSE ? choice.classe() : choice.profession();
            if (held(player).stream().anyMatch(v -> v.family() == family)) {
                continue;
            }
            Vocation v = id == null ? null : defs().get(id);
            if (v == null || v.family() != family) {
                error(player, "choice_incomplete");
                ActivityManager.sync(player);
                return;
            }
            picked.add(v);
        }
        p.chosen = true;
        for (Vocation v : picked) {
            p.vocations.add(v.id());
            p.quests.remove(v.id());
            TerresBrisees.LOGGER.info("Choix de départ de {} : {} {}", player.getScoreboardName(), family(v), v.id().getPath());
        }
        dirty();
        player.sendSystemMessage(msg("chosen", names(held(player))).withStyle(ChatFormatting.GREEN));
        TerresBrisees.LOGGER.info("Vocations de {} : {}", player.getScoreboardName(), list(held(player)));
        held(player).forEach(v -> applyEffect(player, v));
        ActivityManager.sync(player);
        fr.terresbrisees.completion.CompletionManager.refresh();
    }

    static void startQuest(ServerPlayer player, Identifier id) {
        Vocation v = defs().get(id);
        ActivityState.Player p = state().player(player.getUUID());
        if (v == null || !p.chosen || p.vocations.contains(id) || p.quests.containsKey(id)) {
            return;
        }
        if (BuildingManager.levelOf(v.building()) < 1) {
            error(player, "building", BuildingManager.name(v.building()), 1);
            return;
        }
        p.quests.put(id, new ArrayList<>(Collections.nCopies(v.quest().goals().size(), 0)));
        dirty();
        TerresBrisees.LOGGER.info("Quête de vocation commencée par {} : {}", player.getScoreboardName(), id.getPath());
        player.sendSystemMessage(msg("quest_started", Component.translatable(v.name())).withStyle(ChatFormatting.GREEN));
    }

    /** Hands over as many of the requested items as the player carries. */
    static void deliver(ServerPlayer player, Identifier id) {
        Vocation v = defs().get(id);
        ActivityState.Player p = state().player(player.getUUID());
        List<Integer> progress = v == null ? null : progress(p, v);
        if (progress == null) {
            return;
        }
        List<String> given = new ArrayList<>();
        for (int i = 0; i < progress.size(); i++) {
            Goal goal = v.quest().goals().get(i);
            if (goal.kind() != GoalKind.COLLECT) {
                continue;
            }
            Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(goal.target()));
            int wanted = goal.count() - progress.get(i);
            int n = player.hasInfiniteMaterials() ? wanted : Math.min(wanted, BuildingManager.countPlain(player.getInventory(), item));
            if (n <= 0) {
                continue;
            }
            if (!player.hasInfiniteMaterials()) {
                BuildingManager.consumePlain(player.getInventory(), item, n);
            }
            progress.set(i, progress.get(i) + n);
            given.add(n + " x " + goal.target());
        }
        if (given.isEmpty()) {
            error(player, "nothing_to_deliver");
            return;
        }
        dirty();
        TerresBrisees.LOGGER.info("Quête de vocation {} de {} : remis {}", id.getPath(), player.getScoreboardName(), String.join(", ", given));
        finish(player, v);
    }

    /** The progress of a started quest, resized if its data changed. */
    private static List<Integer> progress(ActivityState.Player p, Vocation v) {
        List<Integer> progress = p.quests.get(v.id());
        if (progress == null || p.vocations.contains(v.id())) {
            return null;
        }
        while (progress.size() < v.quest().goals().size()) {
            progress.add(0);
        }
        while (progress.size() > v.quest().goals().size()) {
            progress.removeLast();
        }
        return progress;
    }

    private static void finish(ServerPlayer player, Vocation v) {
        ActivityState.Player p = state().player(player.getUUID());
        List<Integer> progress = progress(p, v);
        if (progress == null) {
            return;
        }
        for (int i = 0; i < progress.size(); i++) {
            if (progress.get(i) < v.quest().goals().get(i).count()) {
                return;
            }
        }
        p.quests.remove(v.id());
        p.vocations.add(v.id());
        dirty();
        TerresBrisees.LOGGER.info("Vocation débloquée par {} : {} {}", player.getScoreboardName(), family(v), v.id().getPath());
        TerresBrisees.LOGGER.info("Vocations de {} : {}", player.getScoreboardName(), list(held(player)));
        player.sendSystemMessage(msg("unlocked", Component.translatable(v.name())).withStyle(ChatFormatting.GOLD));
        ActivityManager.give(player, v.quest().reward());
        applyEffect(player, v);
        ActivityManager.sync(player);
        fr.terresbrisees.completion.CompletionManager.refresh();
    }

    // ------------------------------------------------------------------ experience

    private static void earn(ServerPlayer player, Vocation v, int xp) {
        ActivityState.Player p = state().player(player.getUUID());
        int before = p.xp(v.id());
        int building = BuildingManager.levelOf(v.building());
        int max = v.maxXp(building);
        // Experience already earned before the building requirement existed is never taken away.
        int after = Math.max(before, Math.min(max, before + xp));
        if (after == before) {
            return;
        }
        p.xp.put(v.id(), after);
        dirty();
        int from = v.level(before), to = v.level(after);
        for (int l = from + 1; l <= to; l++) {
            VocationLevel lv = v.at(l);
            TerresBrisees.LOGGER.info("{} {} de {} passé au rang {} : bonus {} %{}", family(v), v.id().getPath(), player.getScoreboardName(), l,
                    Math.round(lv.bonus() * 100), lv.effect() == null ? "" : ", effet " + lv.effect() + " " + (lv.amplifier() + 1));
            player.sendSystemMessage(msg("level", Component.translatable(v.name()), l,
                    Component.translatable("gui.terres_brisees.activity.bonus." + v.bonus().name().toLowerCase(java.util.Locale.ROOT),
                            Math.round(lv.bonus() * 100))).withStyle(ChatFormatting.GOLD));
            ActivityManager.give(player, lv.reward());
        }
        int cap = v.cap(building);
        if (after == max && cap < v.levels().size()) {
            player.sendSystemMessage(msg("capped", Component.translatable(v.name()), cap + 1, BuildingManager.name(v.building()),
                    v.at(cap + 1).building()).withStyle(ChatFormatting.YELLOW));
            TerresBrisees.LOGGER.info("{} {} de {} bloqué au rang {} : {} niveau {} requis", family(v), v.id().getPath(),
                    player.getScoreboardName(), cap, v.building().getPath(), v.at(cap + 1).building());
        }
        if (to > from) {
            applyEffect(player, v);
            ActivityManager.sync(player);
        } else {
            ActivityManager.pending(player);
        }
    }

    private static <T> boolean earnFrom(ServerPlayer player, Vocation v, SourceKind kind, Holder<T> target, ResourceKey<net.minecraft.core.Registry<T>> reg,
            int times) {
        for (XpSource s : v.sources()) {
            if (s.kind() == kind && (target == null || s.matches(target, reg))) {
                earn(player, v, s.xp() * times);
                return true;
            }
        }
        return false;
    }

    private static <T> void earnAll(ServerPlayer player, SourceKind kind, Holder<T> target, ResourceKey<net.minecraft.core.Registry<T>> reg, int times) {
        for (Vocation v : held(player)) {
            earnFrom(player, v, kind, target, reg, times);
        }
    }

    /** Called after a successful workshop service. */
    public static void onService(ServerPlayer player, Identifier building) {
        for (Vocation v : held(player)) {
            if (v.building().equals(building)) {
                earn(player, v, SERVICE_XP);
            }
        }
    }

    /** Called when a magic item of the pack was used. */
    public static void onMagicUsed(ServerPlayer player, Item item) {
        earnAll(player, SourceKind.USE_ITEM, item.builtInRegistryHolder(), Registries.ITEM, 1);
    }

    public static int familiarXp(ServerPlayer player, int xp) {
        return xp + (int) Math.ceil(xp * bonus(player, Bonus.FAMILIAR));
    }

    // ------------------------------------------------------------------ effects and drops

    static void tick(Collection<ServerPlayer> players) {
        for (ServerPlayer p : players) {
            if (p.isAlive()) {
                held(p).forEach(v -> applyEffect(p, v));
            }
        }
    }

    private static void applyEffect(ServerPlayer player, Vocation v) {
        VocationLevel lv = rank(player, v);
        if (lv.effect() == null) {
            return;
        }
        BuiltInRegistries.MOB_EFFECT.get(lv.effect()).ifPresent(e -> {
            MobEffectInstance cur = player.getEffect(e);
            if (cur == null || cur.getAmplifier() < lv.amplifier() || (cur.getAmplifier() == lv.amplifier() && cur.getDuration() < 260)) {
                player.addEffect(new MobEffectInstance(e, 320, lv.amplifier(), true, false, true));
            }
        });
    }

    private static boolean roll(ServerPlayer player, Vocation v) {
        double chance = v.bonus() == Bonus.DROPS ? rank(player, v).bonus() : 0;
        return chance > 0 && player.getRandom().nextDouble() < chance;
    }

    private static boolean bonusDrops(ServerPlayer player, Vocation v, Collection<ItemEntity> drops) {
        if (drops.isEmpty() || !roll(player, v)) {
            return false;
        }
        List<ItemEntity> extra = new ArrayList<>();
        for (ItemEntity d : drops) {
            ItemEntity copy = new ItemEntity(d.level(), d.getX(), d.getY(), d.getZ(), d.getItem().copy());
            copy.setDefaultPickUpDelay();
            extra.add(copy);
        }
        drops.addAll(extra);
        TerresBrisees.LOGGER.info("Bonus de métier {} pour {} : {}", v.id().getPath(), player.getScoreboardName(),
                extra.stream().map(e -> stack(e.getItem())).collect(Collectors.joining(", ")));
        return true;
    }

    private static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer) || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (event.getPlacedBlock().getBlock() instanceof CropBlock) {
            return;
        }
        PLACED.add(GlobalPos.of(level.dimension(), event.getPos().immutable()));
        if (PLACED.size() > 20000) {
            PLACED.remove(PLACED.iterator().next());
        }
    }

    private static void onBlockDrops(BlockDropsEvent event) {
        if (state() == null || event.isCanceled() || !(event.getBreaker() instanceof ServerPlayer player)) {
            return;
        }
        if (PLACED.remove(GlobalPos.of(event.getLevel().dimension(), event.getPos()))) {
            return;
        }
        BlockState st = event.getState();
        boolean doubled = false;
        for (Vocation v : held(player)) {
            for (XpSource s : v.sources()) {
                if (s.kind() != SourceKind.BREAK || !s.matches(st.typeHolder(), Registries.BLOCK)) {
                    continue;
                }
                if (s.mature() && st.getBlock() instanceof CropBlock c && !c.isMaxAge(st)) {
                    continue;
                }
                if (s.ignoreSameDrop() && event.getDrops().stream().anyMatch(d -> d.getItem().is(st.getBlock().asItem()))) {
                    continue;
                }
                earn(player, v, s.xp());
                // At most one extra copy, however many vocations match.
                doubled = doubled || bonusDrops(player, v, event.getDrops());
                break;
            }
        }
    }

    private static ServerPlayer killer(LivingEntity e, DamageSource src) {
        Entity k = src.getEntity();
        if (!(k instanceof ServerPlayer)) {
            k = e.getKillCredit();
        }
        return k instanceof ServerPlayer p ? p : null;
    }

    private static void onLivingDrops(LivingDropsEvent event) {
        if (state() == null || event.isCanceled() || event.getEntity().level().isClientSide() || event.getEntity() instanceof ShardBoss) {
            return;
        }
        ServerPlayer player = killer(event.getEntity(), event.getSource());
        if (player == null) {
            return;
        }
        for (Vocation v : held(player)) {
            for (XpSource s : v.sources()) {
                if (s.kind() == SourceKind.KILL && s.matches(event.getEntity().typeHolder(), Registries.ENTITY_TYPE)) {
                    if (bonusDrops(player, v, event.getDrops())) {
                        return;
                    }
                    break;
                }
            }
        }
    }

    private static boolean holds(ServerPlayer player, Item item) {
        return player.getItemInHand(InteractionHand.MAIN_HAND).is(item) || player.getItemInHand(InteractionHand.OFF_HAND).is(item);
    }

    private static boolean holdsMagic(ServerPlayer player) {
        for (InteractionHand hand : InteractionHand.values()) {
            Identifier id = BuiltInRegistries.ITEM.getKey(player.getItemInHand(hand).getItem());
            if (id.getNamespace().equals(TerresBrisees.MOD_ID) && (id.getPath().startsWith("baguette_") || id.getPath().startsWith("sceptre_")
                    || id.getPath().startsWith("grimoire_") || id.getPath().startsWith("orbe_") || id.getPath().startsWith("talisman_"))) {
                return true;
            }
        }
        return false;
    }

    private static boolean magic(DamageSource src) {
        return src.is(DamageTypes.MAGIC) || src.is(DamageTypes.INDIRECT_MAGIC);
    }

    private static void onDeath(LivingDeathEvent event) {
        if (state() == null || event.isCanceled() || event.getEntity().level().isClientSide() || event.getEntity() instanceof ServerPlayer) {
            return;
        }
        ServerPlayer player = killer(event.getEntity(), event.getSource());
        if (player == null) {
            return;
        }
        DamageSource src = event.getSource();
        boolean ranged = src.getDirectEntity() instanceof Projectile || src.is(DamageTypeTags.IS_PROJECTILE);
        boolean melee = src.getDirectEntity() == player && !magic(src) && !ranged;
        boolean shield = holds(player, Items.SHIELD);
        boolean arcane = magic(src) || holdsMagic(player);
        boolean familiar = fr.terresbrisees.expansion.ExpansionManager.familiarOut(player);
        var type = event.getEntity().typeHolder();
        for (Vocation v : held(player)) {
            earnFrom(player, v, SourceKind.KILL, type, Registries.ENTITY_TYPE, 1);
            if (melee) {
                earnFrom(player, v, SourceKind.MELEE_KILL, type, Registries.ENTITY_TYPE, 1);
            }
            if (ranged) {
                earnFrom(player, v, SourceKind.RANGED_KILL, type, Registries.ENTITY_TYPE, 1);
            }
            if (shield) {
                earnFrom(player, v, SourceKind.SHIELD_KILL, type, Registries.ENTITY_TYPE, 1);
            }
            if (arcane) {
                earnFrom(player, v, SourceKind.ARCANE_KILL, type, Registries.ENTITY_TYPE, 1);
            }
            if (familiar) {
                earnFrom(player, v, SourceKind.FAMILIAR_KILL, type, Registries.ENTITY_TYPE, 1);
            }
        }
        questKill(player, event.getEntity());
    }

    private static void questKill(ServerPlayer player, LivingEntity victim) {
        ActivityState.Player p = state().players.get(player.getUUID());
        if (p == null || p.quests.isEmpty()) {
            return;
        }
        Identifier type = BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType());
        for (Identifier id : List.copyOf(p.quests.keySet())) {
            Vocation v = defs().get(id);
            List<Integer> progress = v == null ? null : progress(p, v);
            if (progress == null) {
                continue;
            }
            for (int i = 0; i < progress.size(); i++) {
                Goal goal = v.quest().goals().get(i);
                if (goal.kind() == GoalKind.KILL && progress.get(i) < goal.count() && Identifier.parse(goal.target()).equals(type)) {
                    progress.set(i, progress.get(i) + 1);
                    dirty();
                    TerresBrisees.LOGGER.info("Quête de vocation {} de {} : {} {}/{}", id.getPath(), player.getScoreboardName(), goal.target(),
                            progress.get(i), goal.count());
                    player.sendOverlayMessage(msg("quest_progress", Component.translatable(v.name()), progress.get(i), goal.count()));
                    ActivityManager.pending(player);
                    finish(player, v);
                    break;
                }
            }
        }
    }

    private static void onDamage(LivingIncomingDamageEvent event) {
        if (state() == null || event.getEntity().level().isClientSide()) {
            return;
        }
        DamageSource src = event.getSource();
        if (event.getEntity() instanceof ServerPlayer victim) {
            double guard = src.getEntity() == null ? 0 : Math.min(0.5, bonus(victim, Bonus.GUARD));
            if (guard > 0) {
                event.setAmount((float) (event.getAmount() * (1 - guard)));
            }
            return;
        }
        if (!(src.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        double extra = 0;
        if (magic(src)) {
            extra += bonus(player, Bonus.ARCANE);
        } else if (src.getDirectEntity() instanceof Projectile) {
            extra += bonus(player, Bonus.RANGED);
        } else if (src.getDirectEntity() == player) {
            extra += bonus(player, Bonus.MELEE);
            if (holdsMagic(player)) {
                extra += bonus(player, Bonus.ARCANE);
            }
        }
        if (extra > 0) {
            event.setAmount((float) (event.getAmount() * (1 + extra)));
        }
    }

    private static void onHeal(LivingHealEvent event) {
        if (state() == null || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        double extra = bonus(player, Bonus.HEALING);
        if (extra > 0) {
            event.setAmount((float) (event.getAmount() * (1 + extra)));
        }
    }

    private static void onShield(LivingShieldBlockEvent event) {
        if (state() == null || !(event.getEntity() instanceof ServerPlayer player) || !event.getBlocked()
                || !(event.getDamageSource().getEntity() instanceof LivingEntity attacker)) {
            return;
        }
        long now = player.level().getGameTime();
        if (now - LAST_BLOCK.getOrDefault(player.getUUID(), -100L) < 20) {
            return;
        }
        LAST_BLOCK.put(player.getUUID(), now);
        earnAll(player, SourceKind.SHIELD, attacker.typeHolder(), Registries.ENTITY_TYPE, 1);
    }

    private static void onEnchant(PlayerEnchantItemEvent event) {
        if (state() != null && event.getEntity() instanceof ServerPlayer player) {
            earnAll(player, SourceKind.ENCHANT, event.getEnchantedItem().typeHolder(), Registries.ITEM, 1);
        }
    }

    private static void onBrew(PlayerBrewedPotionEvent event) {
        if (state() != null && event.getEntity() instanceof ServerPlayer player) {
            earnAll(player, SourceKind.BREW, event.getStack().typeHolder(), Registries.ITEM, 1);
        }
    }

    private static void onUseItem(LivingEntityUseItemEvent.Finish event) {
        if (state() != null && event.getEntity() instanceof ServerPlayer player) {
            earnAll(player, SourceKind.DRINK, event.getItem().typeHolder(), Registries.ITEM, 1);
        }
    }

    private static void onBreed(BabyEntitySpawnEvent event) {
        if (state() != null && !event.isCanceled() && event.getCausedByPlayer() instanceof ServerPlayer player) {
            earnAll(player, SourceKind.BREED, event.getParentA().typeHolder(), Registries.ENTITY_TYPE, 1);
        }
    }

    private static void onTame(AnimalTameEvent event) {
        if (state() != null && !event.isCanceled() && event.getTamer() instanceof ServerPlayer player) {
            earnAll(player, SourceKind.TAME, event.getAnimal().typeHolder(), Registries.ENTITY_TYPE, 1);
        }
    }

    private static void onFish(ItemFishedEvent event) {
        if (state() == null || event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean doubled = false;
        for (Vocation v : held(player)) {
            for (XpSource s : v.sources()) {
                if (s.kind() == SourceKind.FISH && event.getDrops().stream().anyMatch(d -> s.matches(d.typeHolder(), Registries.ITEM))) {
                    earn(player, v, s.xp());
                    if (!doubled && roll(player, v)) {
                        doubled = true;
                        List<ItemStack> extra = event.getDrops().stream().map(ItemStack::copy).toList();
                        extra.forEach(e -> player.getInventory().placeItemBackInInventory(e.copy()));
                        TerresBrisees.LOGGER.info("Bonus de métier {} pour {} : {}", v.id().getPath(), player.getScoreboardName(),
                                extra.stream().map(Vocations::stack).collect(Collectors.joining(", ")));
                    }
                    break;
                }
            }
        }
    }

    private static void onCraft(PlayerEvent.ItemCraftedEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            made(player, SourceKind.CRAFT, event.getCrafting(), event.getCrafting().getCount());
        }
    }

    private static void onSmelt(PlayerEvent.ItemSmeltedEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            made(player, SourceKind.SMELT, event.getSmelting(), Math.max(1, event.getAmountRemoved()));
        }
    }

    private static void made(ServerPlayer player, SourceKind kind, ItemStack stack, int count) {
        if (state() == null || stack.isEmpty()) {
            return;
        }
        boolean doubled = false;
        for (Vocation v : held(player)) {
            if (!earnFrom(player, v, kind, stack.typeHolder(), Registries.ITEM, count) || kind != SourceKind.SMELT || doubled) {
                continue;
            }
            // Crafted gear is never duplicated, only smelted goods.
            int extra = 0;
            for (int i = 0; i < count; i++) {
                if (roll(player, v)) {
                    extra++;
                }
            }
            if (extra > 0) {
                ItemStack copy = stack.copyWithCount(Math.min(extra, stack.getMaxStackSize()));
                TerresBrisees.LOGGER.info("Bonus de métier {} pour {} : {}", v.id().getPath(), player.getScoreboardName(), stack(copy));
                player.getInventory().placeItemBackInInventory(copy);
                doubled = true;
            }
        }
    }

    // ------------------------------------------------------------------ helpers

    /** Distinct vocations held by at least one player. */
    public static int unlockedByAnyone() {
        ActivityState s = state();
        if (s == null) {
            return 0;
        }
        return (int) defs().keySet().stream().filter(id -> s.players.values().stream().anyMatch(p -> p.vocations.contains(id))).count();
    }

    static String describe(ServerPlayer player) {
        ActivityState.Player p = state().player(player.getUUID());
        StringBuilder out = new StringBuilder("\n  choix de départ ").append(p.chosen ? "fait" : "à faire");
        for (Vocation v : held(player)) {
            VocationLevel lv = rank(player, v);
            out.append("\n  ").append(family(v)).append(' ').append(v.id().getPath()).append(" rang ").append(v.level(p.xp(v.id())))
                    .append(" (").append(p.xp(v.id())).append(" XP, bonus ").append(Math.round(lv.bonus() * 100)).append(" %)");
        }
        p.quests.forEach((id, progress) -> out.append("\n  quête de vocation ").append(id.getPath()).append(' ').append(progress));
        return out.toString();
    }

    private static String family(Vocation v) {
        return v.family() == Family.CLASSE ? "classe" : "métier";
    }

    private static String list(List<Vocation> held) {
        return held.stream().map(v -> family(v) + " " + v.id().getPath()).collect(Collectors.joining(", "));
    }

    private static MutableComponent names(List<Vocation> held) {
        MutableComponent out = Component.empty();
        for (int i = 0; i < held.size(); i++) {
            out.append(i == 0 ? "" : ", ").append(Component.translatable(held.get(i).name()));
        }
        return out;
    }

    private static String stack(ItemStack st) {
        return st.getCount() + " x " + BuiltInRegistries.ITEM.getKey(st.getItem());
    }

    private static MutableComponent msg(String key, Object... args) {
        return Component.translatable("message.terres_brisees.vocation." + key, args);
    }

    private static void error(ServerPlayer player, String key, Object... args) {
        player.sendSystemMessage(msg(key, args).withStyle(ChatFormatting.RED));
    }
}
