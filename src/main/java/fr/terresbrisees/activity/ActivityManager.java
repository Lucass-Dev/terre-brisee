package fr.terresbrisees.activity;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.building.Site;
import fr.terresbrisees.data.Activities;
import fr.terresbrisees.data.Activities.Contract;
import fr.terresbrisees.data.Activities.Faction;
import fr.terresbrisees.data.Activities.OptionalBoss;
import fr.terresbrisees.data.Activities.Profession;
import fr.terresbrisees.data.Activities.SourceKind;
import fr.terresbrisees.data.Activities.XpSource;
import fr.terresbrisees.data.ActivityLoader;
import fr.terresbrisees.data.BuildingDefinition.Cost;
import fr.terresbrisees.data.BuildingDefinition.Requirement;
import fr.terresbrisees.data.Schematic;
import fr.terresbrisees.data.ShardDefinition;
import fr.terresbrisees.network.Payloads;
import fr.terresbrisees.progression.ProgressionManager;
import fr.terresbrisees.shard.DungeonManager;
import fr.terresbrisees.shard.ShardBoss;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Runs factions, professions, hunting contracts and optional bosses on the server. */
public final class ActivityManager {
    private static final String NPC_TAG = "terres_brisees.faction.";
    /** An optional boss left alone this long disappears, so that it can be summoned again. */
    private static final long BOSS_TIMEOUT = 30 * 60;

    private static int ticks;
    private static final Set<UUID> PENDING = new HashSet<>();
    /** Blocks placed by players, which earn no profession experience when broken again. */
    private static final Set<GlobalPos> PLACED = new LinkedHashSet<>();

    private ActivityManager() {}

    public static void register(IEventBus bus) {
        bus.addListener(ActivityManager::onTick);
        bus.addListener(EventPriority.LOWEST, ActivityManager::onDeath);
        bus.addListener(EventPriority.LOWEST, ActivityManager::onBlockDrops);
        bus.addListener(EventPriority.LOWEST, ActivityManager::onLivingDrops);
        bus.addListener(EventPriority.LOWEST, ActivityManager::onFish);
        bus.addListener(EventPriority.LOWEST, ActivityManager::onPlace);
        bus.addListener(ActivityManager::onCraft);
        bus.addListener(ActivityManager::onSmelt);
        bus.addListener(ActivityManager::onInteract);
    }

    private static ActivityState state() {
        var w = BuildingManager.state();
        return w == null ? null : w.activities;
    }

    private static MinecraftServer server() {
        return BuildingManager.server();
    }

    private static Activities defs() {
        return ActivityLoader.get();
    }

    private static long now() {
        return System.currentTimeMillis() / 1000;
    }

    private static void dirty() {
        BuildingManager.state().setDirty();
    }

    private static boolean met(List<Requirement> reqs) {
        return reqs.stream().allMatch(r -> BuildingManager.levelOf(r.building()) >= r.level());
    }

    // ------------------------------------------------------------------ sync

    public static void onLogin(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new Payloads.ActivityContent(defs().sources()));
        sync(player);
    }

    public static void onReloaded() {
        EDGES.clear();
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
        ActivityState s = state();
        if (s == null) {
            return;
        }
        PENDING.remove(player.getUUID());
        ActivityState.Player p = s.player(player.getUUID());
        PacketDistributor.sendToPlayer(player, new Payloads.ActivityView(Map.copyOf(p.reputation), Map.copyOf(p.requests), p.profession,
                Map.copyOf(p.xp), p.contract, p.kills, Map.copyOf(p.contractsDone), left(p.contractCooldowns),
                List.copyOf(s.active.keySet()), Map.copyOf(s.victories), left(s.bossCooldowns)));
    }

    private static Map<Identifier, Integer> left(Map<Identifier, Long> cooldowns) {
        Map<Identifier, Integer> out = new HashMap<>();
        long now = now();
        cooldowns.forEach((k, v) -> {
            if (v > now) {
                out.put(k, (int) (v - now));
            }
        });
        return out;
    }

    private static long cooldown(Map<Identifier, Long> cooldowns, Identifier id) {
        return Math.max(0, cooldowns.getOrDefault(id, 0L) - now());
    }

    // ------------------------------------------------------------------ actions

    public static void handle(ServerPlayer player, Payloads.ActivityAction a) {
        if (state() == null || player.isSpectator()) {
            return;
        }
        switch (a.kind()) {
            case FULFILL -> fulfill(player, a.id());
            case TRADE -> trade(player, a.id(), a.index());
            case CHOOSE_PROFESSION -> choose(player, a.id());
            case ACCEPT_CONTRACT -> accept(player, a.id());
            case ABANDON_CONTRACT -> abandon(player);
            case SUMMON_BOSS -> summon(player, a.id());
        }
        sync(player);
    }

    private static boolean allowed(ServerPlayer player, List<Requirement> reqs) {
        if (met(reqs)) {
            return true;
        }
        error(player, "locked");
        return false;
    }

    private static void fulfill(ServerPlayer player, Identifier id) {
        Faction f = defs().factions().get(id);
        if (f == null || !allowed(player, f.requires())) {
            return;
        }
        ActivityState.Player p = state().player(player.getUUID());
        Activities.Request r = f.request(p.requests(id), p.reputation(id));
        if (!BuildingManager.pay(player, r.items())) {
            return;
        }
        p.requests.merge(id, 1, Integer::sum);
        TerresBrisees.LOGGER.info("Requête de faction accomplie par {} : {} ({})", player.getScoreboardName(), id, text(r.items()));
        give(player, r.reward());
        addReputation(player, id, r.gain());
        dirty();
    }

    private static void addReputation(ServerPlayer player, Identifier id, int gain) {
        Faction f = defs().factions().get(id);
        if (f == null || gain <= 0) {
            return;
        }
        ActivityState.Player p = state().player(player.getUUID());
        int before = p.reputation(id);
        int after = before + gain;
        p.reputation.put(id, after);
        Activities.Rank old = f.rank(before), rank = f.rank(after);
        TerresBrisees.LOGGER.info("Réputation de {} auprès de {} : {} -> {} (rang {})", player.getScoreboardName(), id, before, after, rank.name());
        player.sendSystemMessage(msg("reputation", Component.translatable(f.name()), gain, after).withStyle(ChatFormatting.GREEN));
        if (rank != old) {
            player.sendSystemMessage(msg("rank_up", Component.translatable(f.name()), Component.translatable(rank.name())).withStyle(ChatFormatting.GOLD));
        }
        dirty();
    }

    private static void trade(ServerPlayer player, Identifier id, int index) {
        Faction f = defs().factions().get(id);
        if (f == null || index < 0 || index >= f.trades().size() || !allowed(player, f.requires())) {
            return;
        }
        Activities.Trade t = f.trades().get(index);
        if (state().player(player.getUUID()).reputation(id) < t.reputation()) {
            error(player, "reputation_low", t.reputation());
            return;
        }
        if (!BuildingManager.pay(player, t.cost())) {
            return;
        }
        give(player, t.reward());
        TerresBrisees.LOGGER.info("Échange de {} avec {} : {} contre {}", player.getScoreboardName(), id, text(t.cost()), text(t.reward()));
    }

    // ------------------------------------------------------------------ NPCs

    private static final Map<fr.terresbrisees.data.BuildingDefinition.Level, int[]> EDGES = new java.util.IdentityHashMap<>();

    private static void keepNpcs() {
        for (Faction f : defs().factions().values()) {
            Site site = BuildingManager.state().sites.get(f.npc().building());
            if (site == null || !site.bound() || site.effectiveLevel() <= 0 || !met(f.requires())) {
                continue;
            }
            ServerLevel level = server().getLevel(site.dimension);
            if (level == null) {
                continue;
            }
            var fp = site.definition.footprint();
            // Stand just in front of what is built so far.
            int[] edge = EDGES.computeIfAbsent(site.levelDefinition, lv -> {
                int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = 0;
                for (Schematic.Entry e : lv.schematic().blocks()) {
                    minX = Math.min(minX, e.pos().getX());
                    maxX = Math.max(maxX, e.pos().getX());
                    maxZ = Math.max(maxZ, e.pos().getZ());
                }
                return new int[] {(minX + maxX) / 2, maxZ};
            });
            int x = Math.clamp(edge[0] + f.npc().offset(), 0, fp.getX() - 1);
            int z = Math.max(1, edge[1]);
            BlockPos front = site.origin.offset(Schematic.rotate(new BlockPos(x, 0, z), fp, site.rotation));
            BlockPos inner = site.origin.offset(Schematic.rotate(new BlockPos(x, 0, z - 1), fp, site.rotation));
            BlockPos dir = front.subtract(inner);
            BlockPos at = front.offset(dir.multiply(2));
            if (!level.isLoaded(at) || !level.isPositionEntityTicking(at)) {
                continue;
            }
            String tag = NPC_TAG + f.id().getPath();
            List<Villager> found = level.getEntitiesOfClass(Villager.class, new AABB(at).inflate(96), v -> v.entityTags().contains(tag));
            BlockPos spot = ProgressionManager.landing(level, at);
            float yaw = (float) Math.toDegrees(Math.atan2(-dir.getX(), dir.getZ()));
            if (found.isEmpty()) {
                Villager v = EntityType.VILLAGER.create(level, EntitySpawnReason.EVENT);
                if (v == null) {
                    continue;
                }
                v.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, yaw, 0);
                v.setYHeadRot(yaw);
                v.setYBodyRot(yaw);
                ResourceKey<VillagerProfession> prof = ResourceKey.create(Registries.VILLAGER_PROFESSION, f.npc().profession());
                if (level.registryAccess().lookupOrThrow(Registries.VILLAGER_PROFESSION).containsKey(prof)) {
                    v.setVillagerData(v.getVillagerData().withProfession(level.registryAccess(), prof).withLevel(5));
                }
                v.setVillagerXp(1);
                v.setNoAi(true);
                v.setInvulnerable(true);
                v.setSilent(true);
                v.setPersistenceRequired();
                v.setCustomName(Component.translatable(f.npc().name()));
                v.setCustomNameVisible(true);
                v.addTag(tag);
                level.addFreshEntity(v);
                TerresBrisees.LOGGER.info("PNJ de faction apparu : {} en {}", f.id(), spot.toShortString());
                continue;
            }
            Villager v = found.getFirst();
            for (int i = 1; i < found.size(); i++) {
                found.get(i).discard();
            }
            if (v.blockPosition().distSqr(spot) > 4) {
                v.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, yaw, 0);
                v.setYHeadRot(yaw);
                v.setYBodyRot(yaw);
            }
        }
    }

    private static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || state() == null) {
            return;
        }
        for (String tag : event.getTarget().entityTags()) {
            if (!tag.startsWith(NPC_TAG)) {
                continue;
            }
            event.setCancellationResult(InteractionResult.SUCCESS_SERVER);
            event.setCanceled(true);
            if (event.getHand() != InteractionHand.MAIN_HAND) {
                return;
            }
            String path = tag.substring(NPC_TAG.length());
            for (Faction f : defs().factions().values()) {
                if (f.id().getPath().equals(path)) {
                    sync(player);
                    PacketDistributor.sendToPlayer(player, new Payloads.OpenFaction(f.id()));
                    TerresBrisees.LOGGER.info("{} parle au PNJ de {}", player.getScoreboardName(), f.id());
                    return;
                }
            }
            return;
        }
    }

    // ------------------------------------------------------------------ professions

    private static void choose(ServerPlayer player, Identifier id) {
        Profession pr = defs().professions().get(id);
        if (pr == null || !allowed(player, pr.requires())) {
            return;
        }
        ActivityState.Player p = state().player(player.getUUID());
        p.profession = id;
        dirty();
        TerresBrisees.LOGGER.info("Métier choisi par {} : {} (niveau {})", player.getScoreboardName(), id, pr.level(p.xp(id)));
        player.sendSystemMessage(msg("profession_chosen", Component.translatable(pr.name())).withStyle(ChatFormatting.GREEN));
    }

    private static Profession profession(ServerPlayer player) {
        ActivityState.Player p = state().players.get(player.getUUID());
        return p == null || p.profession == null ? null : defs().professions().get(p.profession);
    }

    private static void earn(ServerPlayer player, Profession pr, int xp) {
        ActivityState.Player p = state().player(player.getUUID());
        int before = p.xp(pr.id());
        int max = pr.levels().getLast().xp();
        int after = Math.min(max, before + xp);
        if (after == before) {
            return;
        }
        p.xp.put(pr.id(), after);
        dirty();
        int from = pr.level(before), to = pr.level(after);
        for (int l = from + 1; l <= to; l++) {
            Activities.ProfessionLevel lv = pr.at(l);
            TerresBrisees.LOGGER.info("Métier {} de {} passé au niveau {} : bonus {} %{}", pr.id(), player.getScoreboardName(), l,
                    Math.round(lv.bonus() * 100), lv.effect() == null ? "" : ", effet " + lv.effect() + " " + (lv.amplifier() + 1));
            player.sendSystemMessage(msg("profession_level", Component.translatable(pr.name()), l, Math.round(lv.bonus() * 100))
                    .withStyle(ChatFormatting.GOLD));
            give(player, lv.reward());
        }
        if (to > from) {
            applyEffect(player, pr);
            sync(player);
        } else {
            PENDING.add(player.getUUID());
        }
    }

    private static void applyEffect(ServerPlayer player, Profession pr) {
        Activities.ProfessionLevel lv = pr.at(pr.level(state().player(player.getUUID()).xp(pr.id())));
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

    private static boolean roll(ServerPlayer player, Profession pr) {
        double bonus = pr.at(pr.level(state().player(player.getUUID()).xp(pr.id()))).bonus();
        return bonus > 0 && player.getRandom().nextDouble() < bonus;
    }

    private static void bonusDrops(ServerPlayer player, Profession pr, Collection<ItemEntity> drops) {
        if (drops.isEmpty() || !roll(player, pr)) {
            return;
        }
        List<ItemEntity> extra = new ArrayList<>();
        for (ItemEntity d : drops) {
            ItemEntity copy = new ItemEntity(d.level(), d.getX(), d.getY(), d.getZ(), d.getItem().copy());
            copy.setDefaultPickUpDelay();
            extra.add(copy);
        }
        drops.addAll(extra);
        TerresBrisees.LOGGER.info("Bonus de métier {} pour {} : {}", pr.id(), player.getScoreboardName(),
                extra.stream().map(e -> stack(e.getItem())).collect(Collectors.joining(", ")));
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
        Profession pr = profession(player);
        if (pr == null) {
            return;
        }
        BlockState st = event.getState();
        for (XpSource s : pr.sources()) {
            if (s.kind() != SourceKind.BREAK || !s.matches(st.typeHolder(), Registries.BLOCK)) {
                continue;
            }
            if (s.mature() && st.getBlock() instanceof CropBlock c && !c.isMaxAge(st)) {
                continue;
            }
            if (s.ignoreSameDrop() && event.getDrops().stream().anyMatch(d -> d.getItem().is(st.getBlock().asItem()))) {
                continue;
            }
            earn(player, pr, s.xp());
            bonusDrops(player, pr, event.getDrops());
            return;
        }
    }

    private static ServerPlayer killer(net.minecraft.world.entity.LivingEntity e, net.minecraft.world.damagesource.DamageSource src) {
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
        Profession pr = player == null ? null : profession(player);
        if (pr == null) {
            return;
        }
        for (XpSource s : pr.sources()) {
            if (s.kind() == SourceKind.KILL && s.matches(event.getEntity().typeHolder(), Registries.ENTITY_TYPE)) {
                bonusDrops(player, pr, event.getDrops());
                return;
            }
        }
    }

    private static void onFish(ItemFishedEvent event) {
        if (state() == null || event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Profession pr = profession(player);
        if (pr == null) {
            return;
        }
        for (XpSource s : pr.sources()) {
            if (s.kind() == SourceKind.FISH && event.getDrops().stream().anyMatch(d -> s.matches(d.typeHolder(), Registries.ITEM))) {
                earn(player, pr, s.xp());
                if (roll(player, pr)) {
                    List<ItemStack> extra = event.getDrops().stream().map(ItemStack::copy).toList();
                    extra.forEach(e -> player.getInventory().placeItemBackInInventory(e.copy()));
                    TerresBrisees.LOGGER.info("Bonus de métier {} pour {} : {}", pr.id(), player.getScoreboardName(),
                            extra.stream().map(ActivityManager::stack).collect(Collectors.joining(", ")));
                }
                return;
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
        Profession pr = profession(player);
        if (pr == null) {
            return;
        }
        for (XpSource s : pr.sources()) {
            if (s.kind() == kind && s.matches(stack.typeHolder(), Registries.ITEM)) {
                earn(player, pr, s.xp() * count);
                int extra = 0;
                // Crafted gear is never duplicated, only smelted goods.
                for (int i = 0; kind == SourceKind.SMELT && i < count; i++) {
                    if (roll(player, pr)) {
                        extra++;
                    }
                }
                if (extra > 0) {
                    ItemStack copy = stack.copyWithCount(Math.min(extra, stack.getMaxStackSize()));
                    TerresBrisees.LOGGER.info("Bonus de métier {} pour {} : {}", pr.id(), player.getScoreboardName(), stack(copy));
                    player.getInventory().placeItemBackInInventory(copy);
                }
                return;
            }
        }
    }

    // ------------------------------------------------------------------ kills and contracts

    private static void onDeath(LivingDeathEvent event) {
        if (state() == null || event.isCanceled() || event.getEntity().level().isClientSide() || event.getEntity() instanceof ServerPlayer) {
            return;
        }
        ServerPlayer player = killer(event.getEntity(), event.getSource());
        if (player == null) {
            return;
        }
        Profession pr = profession(player);
        if (pr != null) {
            for (XpSource s : pr.sources()) {
                if (s.kind() == SourceKind.KILL && s.matches(event.getEntity().typeHolder(), Registries.ENTITY_TYPE)) {
                    earn(player, pr, s.xp());
                    break;
                }
            }
        }
        ActivityState.Player p = state().players.get(player.getUUID());
        Contract c = p == null || p.contract == null ? null : defs().contracts().get(p.contract);
        if (c == null || !c.target().equals(BuiltInRegistries.ENTITY_TYPE.getKey(event.getEntity().getType()))) {
            return;
        }
        p.kills++;
        dirty();
        TerresBrisees.LOGGER.info("Contrat de chasse {} de {} : {}/{}", c.id(), player.getScoreboardName(), p.kills, c.count());
        if (p.kills < c.count()) {
            player.sendOverlayMessage(msg("contract_progress", Component.translatable(c.name()), p.kills, c.count()));
            sync(player);
            return;
        }
        p.contract = null;
        p.kills = 0;
        p.contractsDone.merge(c.id(), 1, Integer::sum);
        if (c.cooldownSeconds() > 0) {
            p.contractCooldowns.put(c.id(), now() + c.cooldownSeconds());
        }
        give(player, c.reward());
        TerresBrisees.LOGGER.info("Contrat de chasse terminé par {} : {}, récompense versée : {}", player.getScoreboardName(), c.id(), text(c.reward()));
        player.sendSystemMessage(msg("contract_done", Component.translatable(c.name())).withStyle(ChatFormatting.GOLD));
        if (c.faction() != null) {
            addReputation(player, c.faction(), c.reputation());
        }
        sync(player);
    }

    private static void accept(ServerPlayer player, Identifier id) {
        Contract c = defs().contracts().get(id);
        if (c == null || !allowed(player, c.requires())) {
            return;
        }
        ActivityState.Player p = state().player(player.getUUID());
        if (p.contract != null && defs().contracts().containsKey(p.contract)) {
            error(player, "contract_busy");
            return;
        }
        long left = cooldown(p.contractCooldowns, id);
        if (left > 0) {
            error(player, "cooldown", left);
            return;
        }
        p.contract = id;
        p.kills = 0;
        dirty();
        TerresBrisees.LOGGER.info("Contrat de chasse accepté par {} : {} ({} x {})", player.getScoreboardName(), id, c.count(), c.target());
        player.sendSystemMessage(msg("contract_accepted", Component.translatable(c.name())).withStyle(ChatFormatting.GREEN));
    }

    private static void abandon(ServerPlayer player) {
        ActivityState.Player p = state().player(player.getUUID());
        if (p.contract != null) {
            TerresBrisees.LOGGER.info("Contrat de chasse abandonné par {} : {}", player.getScoreboardName(), p.contract);
            p.contract = null;
            p.kills = 0;
            dirty();
        }
    }

    // ------------------------------------------------------------------ optional bosses

    public static ShardDefinition bossDefinition(Identifier id) {
        OptionalBoss b = defs().bosses().get(id);
        return b == null ? null : b.def();
    }

    public static boolean stillActive(ShardBoss boss) {
        ActivityState s = state();
        if (s == null) {
            return true;
        }
        ActivityState.Active a = s.active.get(boss.shard());
        return a != null && a.entity().equals(boss.getUUID());
    }

    private static void summon(ServerPlayer player, Identifier id) {
        OptionalBoss b = defs().bosses().get(id);
        if (b == null || !allowed(player, b.requires())) {
            return;
        }
        ActivityState s = state();
        if (s.active.containsKey(id)) {
            error(player, "boss_active");
            return;
        }
        long left = cooldown(s.bossCooldowns, id);
        if (left > 0) {
            error(player, "cooldown", left);
            return;
        }
        ServerLevel level = player.level();
        if (level.dimension() != b.dimension()) {
            error(player, "boss_dimension");
            return;
        }
        if (level.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL) {
            error(player, "boss_peaceful");
            return;
        }
        for (Site site : BuildingManager.state().sites.values()) {
            if (site.dimension == level.dimension() && site.bound()
                    && site.bounds.inflatedBy(b.villageDistance()).isInside(player.blockPosition())) {
                error(player, "boss_village", b.villageDistance());
                return;
            }
        }
        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0, look.z);
        flat = flat.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : flat.normalize();
        BlockPos spot = null;
        for (int i = 0; i < 8 && spot == null; i++) {
            Vec3 d = flat.yRot((float) (i * Math.PI / 4));
            BlockPos at = BlockPos.containing(player.position().add(d.scale(7)));
            BlockPos cand = ProgressionManager.landing(level, at);
            if (Math.abs(cand.getY() - player.getBlockY()) <= 4 && clear(level, cand)) {
                spot = cand;
            }
        }
        if (spot == null) {
            error(player, "boss_space");
            return;
        }
        if (!BuildingManager.pay(player, b.offering())) {
            return;
        }
        ShardBoss boss = TerresBrisees.OPTIONAL_BOSS.get().create(level, EntitySpawnReason.EVENT);
        if (boss == null) {
            give(player, b.offering());
            return;
        }
        boss.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, player.getYRot() + 180, 0);
        int colors = DungeonManager.state().obtained.size();
        boss.setup(b.def(), colors);
        boss.addTag(DungeonManager.tag(id));
        s.active.put(id, new ActivityState.Active(id, boss.getUUID(), player.getUUID(), now()));
        dirty();
        level.addFreshEntity(boss);
        boss.setTarget(player);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.SOUL_FIRE_FLAME, boss.getX(), boss.getY() + 1, boss.getZ(), 60, 1, 1, 1, 0.05);
        TerresBrisees.LOGGER.info("Boss optionnel invoqué par {} : {} ({} PV) en {}, offrande : {}", player.getScoreboardName(), id,
                (int) boss.getMaxHealth(), spot.toShortString(), text(b.offering()));
        server().getPlayerList().broadcastSystemMessage(msg("boss_summoned", player.getDisplayName(), Component.translatable(b.name()))
                .withStyle(ChatFormatting.RED), false);
        syncAll();
    }

    private static boolean clear(ServerLevel level, BlockPos p) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = 0; dy < 4; dy++) {
                    BlockPos q = p.offset(dx, dy, dz);
                    if (!level.getBlockState(q).getCollisionShape(level, q).isEmpty()) {
                        return false;
                    }
                }
            }
        }
        return level.getFluidState(p).isEmpty();
    }

    public static void onBossDefeated(ServerLevel level, ShardBoss boss, ShardDefinition def) {
        ActivityState s = state();
        OptionalBoss b = defs().bosses().get(def.id());
        if (s == null || b == null) {
            return;
        }
        ActivityState.Active a = s.active.remove(def.id());
        LootTable table = server().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, def.boss().lootTable()));
        LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, boss.position())
                .create(LootContextParamSets.CHEST);
        double extra = boss.colors() * def.boss().scaling().lootRolls();
        int rolls = 1 + (int) Math.floor(extra) + (level.getRandom().nextDouble() < extra - Math.floor(extra) ? 1 : 0);
        List<String> loot = new ArrayList<>();
        for (int i = 0; i < rolls; i++) {
            table.getRandomItems(params, st -> {
                loot.add(stack(st));
                ItemEntity drop = boss.spawnAtLocation(level, st);
                if (drop != null) {
                    drop.setUnlimitedLifetime();
                }
            });
        }
        int wins = s.victories.merge(def.id(), 1, Integer::sum);
        if (b.cooldownSeconds() > 0) {
            s.bossCooldowns.put(def.id(), now() + b.cooldownSeconds());
        }
        dirty();
        clearMinions(level, boss.position(), def.id());
        TerresBrisees.LOGGER.info("Boss optionnel vaincu : {} (victoire n°{}), butin lâché : {}", def.id(), wins, String.join(", ", loot));
        server().getPlayerList().broadcastSystemMessage(msg("boss_defeated", Component.translatable(b.name())).withStyle(ChatFormatting.GOLD), false);
        if (b.faction() != null && b.reputation() > 0) {
            Set<ServerPlayer> credited = new LinkedHashSet<>();
            if (boss.getKillCredit() instanceof ServerPlayer k) {
                credited.add(k);
            }
            if (a != null && server().getPlayerList().getPlayer(a.summoner()) instanceof ServerPlayer sm) {
                credited.add(sm);
            }
            credited.forEach(p -> addReputation(p, b.faction(), b.reputation()));
        }
        syncAll();
    }

    private static void clearMinions(ServerLevel level, Vec3 at, Identifier id) {
        String tag = DungeonManager.tag(id);
        for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(at, at).inflate(64), m -> !(m instanceof ShardBoss) && m.entityTags().contains(tag))) {
            m.discard();
        }
    }

    // ------------------------------------------------------------------ tick

    private static void onTick(ServerTickEvent.Post event) {
        ActivityState s = state();
        if (s == null) {
            return;
        }
        ticks++;
        if (ticks % 10 == 0 && !PENDING.isEmpty()) {
            for (UUID id : List.copyOf(PENDING)) {
                ServerPlayer p = server().getPlayerList().getPlayer(id);
                if (p != null) {
                    sync(p);
                }
            }
            PENDING.clear();
        }
        if (ticks % 40 != 0) {
            return;
        }
        keepNpcs();
        for (ServerPlayer p : server().getPlayerList().getPlayers()) {
            Profession pr = profession(p);
            if (pr != null && p.isAlive()) {
                applyEffect(p, pr);
            }
        }
        boolean expired = false;
        for (ActivityState.Active a : List.copyOf(s.active.values())) {
            if (now() - a.since() > BOSS_TIMEOUT) {
                s.active.remove(a.boss());
                expired = true;
                TerresBrisees.LOGGER.info("Boss optionnel disparu : {}", a.boss());
            }
        }
        if (expired) {
            dirty();
            syncAll();
        }
    }

    // ------------------------------------------------------------------ helpers

    private static void give(ServerPlayer player, List<Cost> items) {
        for (Cost c : items) {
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

    private static String stack(ItemStack st) {
        return st.getCount() + " x " + BuiltInRegistries.ITEM.getKey(st.getItem());
    }

    private static String text(List<Cost> items) {
        return items.isEmpty() ? "rien" : items.stream().map(c -> c.count() + " x " + BuiltInRegistries.ITEM.getKey(c.item()))
                .collect(Collectors.joining(", "));
    }

    public static String describe(ServerPlayer player) {
        ActivityState s = state();
        ActivityState.Player p = s.player(player.getUUID());
        StringBuilder out = new StringBuilder(player.getScoreboardName()).append(" :");
        for (Faction f : defs().factions().values()) {
            out.append("\n  faction ").append(f.id().getPath()).append(" réputation ").append(p.reputation(f.id()))
                    .append(" (").append(p.requests(f.id())).append(" requête(s))");
        }
        Profession pr = profession(player);
        out.append("\n  métier ").append(pr == null ? "aucun" : pr.id().getPath() + " niveau " + pr.level(p.xp(pr.id())) + " (" + p.xp(pr.id())
                + " XP, bonus " + Math.round(pr.at(pr.level(p.xp(pr.id()))).bonus() * 100) + " %)");
        Contract c = p.contract == null ? null : defs().contracts().get(p.contract);
        out.append("\n  contrat ").append(c == null ? "aucun" : c.id().getPath() + " " + p.kills + "/" + c.count());
        for (OptionalBoss b : defs().bosses().values()) {
            out.append("\n  boss ").append(b.id().getPath()).append(" victoires ").append(s.victories.getOrDefault(b.id(), 0))
                    .append(s.active.containsKey(b.id()) ? " (invoqué)" : "");
        }
        return out.toString();
    }

    private static MutableComponent msg(String key, Object... args) {
        return Component.translatable("message.terres_brisees.activity." + key, args);
    }

    private static void error(ServerPlayer player, String key, Object... args) {
        player.sendSystemMessage(msg(key, args).withStyle(ChatFormatting.RED));
    }
}
