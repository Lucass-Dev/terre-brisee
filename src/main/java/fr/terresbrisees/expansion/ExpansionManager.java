package fr.terresbrisees.expansion;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.activity.ActivityManager;
import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.building.Site;
import fr.terresbrisees.building.WorldState;
import fr.terresbrisees.completion.CompletionManager;
import fr.terresbrisees.completion.CompletionState;
import fr.terresbrisees.data.ActivityLoader;
import fr.terresbrisees.data.BuildingDefinition.Cost;
import fr.terresbrisees.data.BuildingDefinition.Requirement;
import fr.terresbrisees.data.CompletionLoader;
import fr.terresbrisees.data.ContentLoader;
import fr.terresbrisees.data.Expansion;
import fr.terresbrisees.data.ShardDefinition;
import fr.terresbrisees.data.WorkshopLoader;
import fr.terresbrisees.data.Workshops.Service;
import fr.terresbrisees.data.Workshops.Workshop;
import fr.terresbrisees.dimension.PortalManager;
import fr.terresbrisees.network.Payloads;
import fr.terresbrisees.progression.ProgressState;
import fr.terresbrisees.progression.ProgressionManager;
import fr.terresbrisees.shard.DungeonManager;
import fr.terresbrisees.shard.ShardBoss;
import fr.terresbrisees.shard.ShardState;
import fr.terresbrisees.workshop.WorkshopManager;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.block.CropGrowEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Runs the 1.2.0 content on the server. */
public final class ExpansionManager {
    private static final String TIDE_TAG = "terres_brisees.maree";
    private static final String RAID_TAG = "terres_brisees.defi";
    private static final String AMBUSH_TAG = "terres_brisees.embuscade";
    private static final List<String> STRUCTURES = List.of("village", "desert_pyramid", "jungle_pyramid", "swamp_hut", "igloo",
            "pillager_outpost", "mansion", "monument", "mineshaft", "stronghold", "ruined_portal", "shipwreck", "ocean_ruin",
            "buried_treasure", "fortress", "bastion_remnant", "end_city", "ancient_city", "trail_ruins", "trial_chambers", "nether_fossil");

    private static int ticks;
    private static Companion caravan;
    private static final Map<UUID, Companion> ALLIES = new HashMap<>();
    private static final Map<UUID, String> SENT = new HashMap<>();
    private static final Set<UUID> TOUCHED = new HashSet<>();
    private static final Set<GlobalPos> PLACED = new java.util.LinkedHashSet<>();
    private static Map<Item, String> products = Map.of();
    private static Expansion indexed;
    private static boolean completionDirty;

    private ExpansionManager() {}

    public static void register(IEventBus bus) {
        bus.addListener(ExpansionManager::onTick);
        bus.addListener((ServerStoppedEvent e) -> {
            caravan = null;
            ALLIES.clear();
            SENT.clear();
            TOUCHED.clear();
            PLACED.clear();
            Familiars.clear();
        });
        bus.addListener(EventPriority.LOWEST, ExpansionManager::onPlace);
        bus.addListener(EventPriority.LOW, ExpansionManager::onBlockDrops);
        bus.addListener(EventPriority.LOW, ExpansionManager::onLivingDrops);
        bus.addListener(EventPriority.LOW, ExpansionManager::onDeath);
        bus.addListener(EventPriority.LOW, ExpansionManager::onChest);
        bus.addListener(ExpansionManager::onGrow);
        bus.addListener(ExpansionManager::onFish);
    }

    // ------------------------------------------------------------------ helpers

    static WorldState world() {
        return BuildingManager.state();
    }

    static ExpansionState state() {
        WorldState w = world();
        return w == null ? null : w.expansion;
    }

    static MinecraftServer server() {
        return BuildingManager.server();
    }

    public static Expansion defs() {
        return WorkshopLoader.get().expansion();
    }

    private static boolean ready() {
        return state() != null && defs().present();
    }

    static long now() {
        return System.currentTimeMillis() / 1000;
    }

    static void dirty() {
        world().setDirty();
    }

    static boolean met(Requirement r) {
        return BuildingManager.levelOf(r.building()) >= r.level();
    }

    static void locked(ServerPlayer p, Requirement r) {
        p.sendSystemMessage(Component.translatable("message.terres_brisees.workshop.locked", BuildingManager.name(r.building()), r.level())
                .withStyle(ChatFormatting.RED));
    }

    static MutableComponent msg(String key, Object... args) {
        return Component.translatable("message.terres_brisees.expansion." + key, args);
    }

    static void tell(ServerPlayer p, String key, Object... args) {
        p.sendSystemMessage(msg(key, args).withStyle(ChatFormatting.GOLD));
    }

    static void error(ServerPlayer p, String key, Object... args) {
        p.sendSystemMessage(msg(key, args).withStyle(ChatFormatting.RED));
    }

    private static void broadcast(String key, Object... args) {
        server().getPlayerList().broadcastSystemMessage(msg(key, args).withStyle(ChatFormatting.LIGHT_PURPLE), false);
    }

    static void count(String counter) {
        world().workshops.counters.merge(counter, 1, Integer::sum);
        completionDirty = true;
        dirty();
    }

    static void give(ServerPlayer p, List<Cost> items) {
        ActivityManager.give(p, items);
        items.forEach(c -> obtained(c.item()));
    }

    static Component items(List<Cost> list) {
        MutableComponent out = Component.empty();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) {
                out.append(", ");
            }
            out.append(list.get(i).count() + " × ").append(new ItemStack(list.get(i).item()).getHoverName());
        }
        return out;
    }

    static Identifier biome(ServerLevel level, BlockPos pos) {
        Holder<Biome> h = level.getBiome(pos);
        return h.unwrapKey().map(ResourceKey::identifier).orElse(Identifier.withDefaultNamespace("plains"));
    }

    static Component biomeName(Identifier b) {
        return Component.translatable("biome." + b.getNamespace() + "." + b.getPath());
    }

    static long clock() {
        return server().overworld().getOverworldClockTime();
    }

    public static long day() {
        return clock() / 24000L;
    }

    static void touch(ServerPlayer p) {
        TOUCHED.add(p.getUUID());
    }

    // ------------------------------------------------------------------ completion

    public static void milestone(String id) {
        Expansion.Milestone m = defs().milestone(id);
        if (m == null || !state().milestones.add(id)) {
            return;
        }
        dirty();
        completionDirty = true;
        TerresBrisees.LOGGER.info("Jalon de complétion atteint : {} ({})", id, m.part());
        server().getPlayerList().broadcastSystemMessage(msg("milestone", Component.translatable(m.name())).withStyle(ChatFormatting.AQUA), false);
        var parts = CompletionManager.parts();
        TerresBrisees.LOGGER.info("Complétion : {} % ({}/{})", CompletionManager.percent(parts), CompletionManager.done(parts),
                CompletionManager.total(parts));
    }

    public static List<CompletionManager.Part> parts() {
        List<CompletionManager.Part> out = new ArrayList<>();
        Expansion d = defs();
        if (!d.present()) {
            return out;
        }
        for (String part : Expansion.PARTS) {
            int done = 0, total = 0;
            for (Expansion.Milestone m : d.milestones()) {
                if (m.part().equals(part)) {
                    total++;
                    if (state().milestones.contains(m.id())) {
                        done++;
                    }
                }
            }
            out.add(new CompletionManager.Part(part, done, total));
        }
        return out;
    }

    public static boolean forcePart(String part, String except) {
        if (!Expansion.PARTS.contains(part)) {
            return false;
        }
        for (Expansion.Milestone m : defs().milestones()) {
            if (m.part().equals(part) && !m.id().equals(except)) {
                state().milestones.add(m.id());
            }
        }
        return true;
    }

    /** Counts a farm product or a rare good the first time someone holds it. */
    static void obtained(Item item) {
        Expansion d = defs();
        if (indexed != d) {
            Map<Item, String> map = new HashMap<>();
            for (Expansion.Milestone m : d.milestones()) {
                if (m.id().startsWith("produit_") || m.id().startsWith("rare_")) {
                    map.put(m.icon(), m.id());
                }
            }
            products = map;
            indexed = d;
        }
        String id = products.get(item);
        if (id != null && !state().milestones.contains(id)) {
            milestone(id);
        }
    }

    // ------------------------------------------------------------------ seasons

    public static Expansion.Season season() {
        return defs().season(day(), null);
    }

    static Expansion.Season seasonAt(ServerLevel level, BlockPos pos) {
        Identifier b = biome(level, pos);
        return defs().season(day(), defs().biomes().contains(b) ? b : null);
    }

    public static boolean inSeason(Service s) {
        return s.season().isEmpty() || !defs().present() || season().id().equals(s.season());
    }

    private static void seasons() {
        ExpansionState s = state();
        String cur = season().id();
        String before = s.text("season");
        if (!cur.equals(before)) {
            s.texts.put("season", cur);
            dirty();
            if (!before.isEmpty()) {
                broadcast("season", Component.translatable(season().name()));
                TerresBrisees.LOGGER.info("Nouvelle saison au village : {}", cur);
            }
        }
    }

    private static void ambience(ServerPlayer p) {
        ServerLevel level = p.level();
        Identifier b = biome(level, p.blockPosition());
        if (!defs().biomes().contains(b)) {
            return;
        }
        Expansion.Season season = defs().season(day(), b);
        ParticleOptions type = switch (season.id()) {
            case "floraison" -> ParticleTypes.CHERRY_LEAVES;
            case "ardeur" -> ParticleTypes.SMALL_FLAME;
            case "declin" -> new DustParticleOptions(season.color(), 1.5f);
            default -> ParticleTypes.SNOWFLAKE;
        };
        level.sendParticles(p, type, false, false, p.getX(), p.getY() + 3, p.getZ(), season.id().equals("ardeur") ? 6 : 14, 8, 3, 8, 0.01);
        if (b.equals(tide())) {
            level.sendParticles(p, ParticleTypes.REVERSE_PORTAL, false, false, p.getX(), p.getY() + 1, p.getZ(), 20, 6, 2, 6, 0.05);
        }
    }

    // ------------------------------------------------------------------ tides

    public static Identifier tide() {
        String t = state().text("tide");
        return t.isEmpty() ? null : Identifier.tryParse(t);
    }

    private static void tides() {
        ExpansionState s = state();
        Expansion d = defs();
        long day = day();
        Identifier cur = tide();
        if (cur != null) {
            if (day >= s.num("tide_end", 0)) {
                s.texts.remove("tide");
                s.numbers.put("tide_next", day + Math.max(1, d.tideEvery() - d.tideDays()));
                dirty();
                broadcast("tide_end");
                TerresBrisees.LOGGER.info("Fin de la marée de fracture : {}", cur);
            }
            return;
        }
        if (!met(d.tideRequires())) {
            return;
        }
        if (!s.numbers.containsKey("tide_next")) {
            s.numbers.put("tide_next", day + 1);
            dirty();
            return;
        }
        if (day >= s.num("tide_next", 0)) {
            List<Identifier> surface = ContentLoader.get().shards().values().stream().filter(x -> x.dimension() == Level.OVERWORLD)
                    .map(ShardDefinition::biome).toList();
            if (!surface.isEmpty()) {
                startTide(surface.get(server().overworld().getRandom().nextInt(surface.size())));
            }
        }
    }

    public static void startTide(Identifier biome) {
        ExpansionState s = state();
        s.texts.put("tide", biome.toString());
        s.numbers.put("tide_kills", 0L);
        s.numbers.put("tide_end", day() + defs().tideDays());
        dirty();
        broadcast("tide_start", biomeName(biome), defs().tideDays());
        TerresBrisees.LOGGER.info("Marée de fracture dans {} jusqu’au jour {}", biome, s.num("tide_end", 0));
    }

    private static boolean inTide(ServerLevel level, BlockPos pos) {
        Identifier t = tide();
        return t != null && t.equals(biome(level, pos));
    }

    private static void tideMonsters(ServerPlayer p) {
        ServerLevel level = p.level();
        if (p.isCreative() || !inTide(level, p.blockPosition()) || level.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL) {
            return;
        }
        int near = level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(40), m -> m.entityTags().contains(TIDE_TAG)).size();
        if (near >= 6) {
            return;
        }
        for (int i = 0; i < 2; i++) {
            spawnAround(level, p.blockPosition(), 14, 24, TIDE_TAG, p);
        }
    }

    private static Mob spawnAround(ServerLevel level, BlockPos center, int min, int max, String tag, ServerPlayer target) {
        var r = level.getRandom();
        EntityType<?>[] types = {EntityType.ZOMBIE, EntityType.SKELETON, EntityType.SPIDER, EntityType.HUSK, EntityType.VINDICATOR};
        for (int tries = 0; tries < 8; tries++) {
            double a = r.nextDouble() * Math.PI * 2;
            double dist = min + r.nextDouble() * (max - min);
            int x = center.getX() + (int) (Math.cos(a) * dist), z = center.getZ() + (int) (Math.sin(a) * dist);
            BlockPos probe = new BlockPos(x, center.getY(), z);
            if (!level.isLoaded(probe)) {
                continue;
            }
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            BlockPos at = Math.abs(y - center.getY()) > 12 ? ProgressionManager.landing(level, probe) : new BlockPos(x, y, z);
            if (!level.getFluidState(at.below()).isEmpty() || !level.getBlockState(at).isAir()) {
                continue;
            }
            Entity e = types[r.nextInt(types.length)].create(level, EntitySpawnReason.EVENT);
            if (!(e instanceof Mob m)) {
                return null;
            }
            m.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, r.nextFloat() * 360, 0);
            net.neoforged.neoforge.event.EventHooks.finalizeMobSpawn(m, level, level.getCurrentDifficultyAt(at), EntitySpawnReason.EVENT, null);
            m.addTag(tag);
            m.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 20 * 600, 0, true, false));
            if (target != null) {
                m.setTarget(target);
            }
            level.addFreshEntity(m);
            return m;
        }
        return null;
    }

    // ------------------------------------------------------------------ world events

    private static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p) || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        BlockState st = event.getPlacedBlock();
        if (st.getBlock() instanceof AdvancedCrop c) {
            if (!c.thriving(level, event.getPos())) {
                error(p, c.kind.equals("irrigated") ? "crop_irrigated" : "crop_greenhouse");
            }
            return;
        }
        PLACED.add(GlobalPos.of(level.dimension(), event.getPos().immutable()));
        if (PLACED.size() > 20000) {
            PLACED.remove(PLACED.iterator().next());
        }
    }

    private static void onGrow(CropGrowEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getState().getBlock() instanceof CropBlock)
                || event.getState().getBlock() instanceof AdvancedCrop || event.getResult() != CropGrowEvent.Pre.Result.DEFAULT) {
            return;
        }
        BlockPos pos = event.getPos();
        if (level.getRandom().nextInt(4) != 0) {
            return;
        }
        if (Farming.irrigated(level, pos) || Farming.sheltered(level, pos)) {
            event.setResult(CropGrowEvent.Pre.Result.GROW);
        }
    }

    private static void drop(ServerLevel level, Vec3 at, Item item, int n, java.util.Collection<ItemEntity> drops) {
        ItemEntity e = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(item, n));
        e.setDefaultPickUpDelay();
        drops.add(e);
    }

    private static void onBlockDrops(BlockDropsEvent event) {
        if (!ready() || event.isCanceled() || !(event.getBreaker() instanceof ServerPlayer player)) {
            return;
        }
        ServerLevel level = event.getLevel();
        BlockPos pos = event.getPos();
        BlockState st = event.getState();
        Vec3 at = Vec3.atCenterOf(pos);
        if (st.getBlock() instanceof CropBlock c) {
            if (!c.isMaxAge(st)) {
                return;
            }
            if (inTide(level, pos)) {
                for (ItemEntity e : List.copyOf(event.getDrops())) {
                    event.getDrops().add(new ItemEntity(level, at.x, at.y, at.z, e.getItem().copy()));
                }
            }
            if (c instanceof AdvancedCrop a && a.kind.equals("greenhouse") && level.getRandom().nextInt(3) == 0) {
                drop(level, at, ExpansionRegistry.item(a.crop), 1, event.getDrops());
            }
            if (defs().biomes().contains(biome(level, pos)) && level.getRandom().nextInt(4) == 0) {
                drop(level, at, seasonAt(level, pos).harvest(), 1, event.getDrops());
            }
            harvested(player, level, pos, st);
            return;
        }
        if (PLACED.remove(GlobalPos.of(level.dimension(), pos))) {
            return;
        }
        Identifier b = biome(level, pos);
        if (!defs().biomes().contains(b)) {
            return;
        }
        boolean plant = st.is(BlockTags.LEAVES) || st.is(BlockTags.FLOWERS) || st.is(BlockTags.REPLACEABLE_BY_TREES)
                || st.is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK) || st.is(net.minecraft.world.level.block.Blocks.SHORT_GRASS);
        if (level.getRandom().nextDouble() < (plant ? 0.12 : 0.01)) {
            drop(level, at, defs().season(day(), b).harvest(), 1, event.getDrops());
        }
    }

    static void harvested(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState st) {
        if (st.getBlock() instanceof AdvancedCrop a) {
            count("x_culture");
            fr.terresbrisees.completion.AchievementProgress.discover("recolte", a.crop);
            obtained(ExpansionRegistry.item(a.crop));
        }
        progress(player, "harvest", 1);
    }

    private static ServerPlayer killer(net.minecraft.world.entity.LivingEntity e, net.minecraft.world.damagesource.DamageSource src) {
        Entity k = src.getEntity();
        if (!(k instanceof ServerPlayer)) {
            k = e.getKillCredit();
        }
        return k instanceof ServerPlayer p ? p : null;
    }

    private static void onLivingDrops(LivingDropsEvent event) {
        if (!ready() || event.isCanceled() || !(event.getEntity().level() instanceof ServerLevel level) || !fr.terresbrisees.completion.AchievementProgress.hostile(event.getEntity())) {
            return;
        }
        ServerPlayer p = killer(event.getEntity(), event.getSource());
        if (p == null) {
            return;
        }
        BlockPos pos = event.getEntity().blockPosition();
        if (inTide(level, pos) || event.getEntity().entityTags().contains(TIDE_TAG)) {
            if (level.getRandom().nextInt(2) == 0) {
                drop(level, event.getEntity().position(), defs().fragment(), 1, event.getDrops());
            }
            count("x_maree");
            Identifier tide = tide();
            if (tide != null) {
                long kills = state().num("tide_kills", 0) + 1;
                state().numbers.put("tide_kills", kills);
                fr.terresbrisees.completion.AchievementProgress.best("s_maree_max", (int) kills);
                fr.terresbrisees.completion.AchievementProgress.discover("maree", tide);
            }
            milestone("maree");
        }
        Identifier b = biome(level, pos);
        if (defs().biomes().contains(b) && level.getRandom().nextInt(6) == 0) {
            drop(level, event.getEntity().position(), defs().season(day(), b).harvest(), 1, event.getDrops());
        }
    }

    private static void onDeath(LivingDeathEvent event) {
        if (!ready() || event.isCanceled() || event.getEntity().level().isClientSide() || !fr.terresbrisees.completion.AchievementProgress.hostile(event.getEntity())) {
            return;
        }
        ServerPlayer p = killer(event.getEntity(), event.getSource());
        if (p == null) {
            return;
        }
        progress(p, "hunt", 1);
        if (event.getEntity().entityTags().contains(RAID_TAG)) {
            progress(p, "defense", 1);
        }
    }

    private static void onFish(ItemFishedEvent event) {
        if (!ready() || event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p)) {
            return;
        }
        ServerLevel level = p.level();
        Identifier b = biome(level, p.blockPosition());
        for (Expansion.Fish f : defs().fish()) {
            if (f.biomes().contains(b) && level.getRandom().nextInt(3) == 0) {
                Item got = level.getRandom().nextBoolean() ? f.fry() : f.product();
                give(p, List.of(new Cost(got, 1)));
                return;
            }
        }
    }

    private static void onChest(PlayerInteractEvent.RightClickBlock event) {
        if (!ready() || event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p) || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        ServerLevel level = p.level();
        BlockPos pos = event.getPos();
        if (!(level.getBlockEntity(pos) instanceof RandomizableContainer c) || c.getLootTable() == null) {
            return;
        }
        var key = c.getLootTable();
        if (state().chests.removeIf(m -> m.pos().equals(pos) && m.dimension().equals(level.dimension().identifier()))) {
            dirty();
        }
        if (inTide(level, pos)) {
            c.unpackLootTable(p);
            var table = server().reloadableRegistries().getLootTable(key);
            LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(pos))
                    .withLuck(p.getLuck()).withParameter(LootContextParams.THIS_ENTITY, p).create(LootContextParamSets.CHEST);
            int n = 0;
            for (ItemStack st : table.getRandomItems(params)) {
                n++;
                boolean stored = false;
                for (int i = 0; i < c.getContainerSize() && !stored; i++) {
                    if (c.getItem(i).isEmpty()) {
                        c.setItem(i, st);
                        stored = true;
                    }
                }
                if (!stored) {
                    p.getInventory().placeItemBackInInventory(st);
                }
            }
            c.setChanged();
            tell(p, "tide_chest");
            TerresBrisees.LOGGER.info("Coffre enrichi par la marée en {} : {} pile(s) en plus", pos.toShortString(), n);
        }
    }

    // ------------------------------------------------------------------ maps

    private static void survey(ServerPlayer p) {
        ServerLevel level = p.level();
        BlockPos pos = p.blockPosition();
        Identifier dim = level.dimension().identifier();
        ExpansionState s = state();
        var start = level.structureManager().getStructureWithPieceAt(pos, h -> true);
        if (start.isValid()) {
            Identifier id = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getKey(start.getStructure());
            String kind = "other";
            if (id != null) {
                for (String k : STRUCTURES) {
                    if (id.getPath().startsWith(k)) {
                        kind = k;
                        break;
                    }
                }
            }
            mark(p, dim, kind, start.getBoundingBox().getCenter());
        }
        for (ShardState.Dungeon d : world().shards.dungeons.values()) {
            ShardDefinition def = DungeonManager.definition(d.shard);
            if (def != null && d.built && d.dimension == level.dimension() && DungeonManager.bounds(def, d).isInside(pos)) {
                mark(p, dim, "donjon:" + def.id(), DungeonManager.bounds(def, d).getCenter());
            }
        }
        int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
        for (int x = cx - 1; x <= cx + 1; x++) {
            for (int z = cz - 1; z <= cz + 1; z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be instanceof RandomizableContainer c && c.getLootTable() != null && be.getBlockPos().distSqr(pos) < 32 * 32) {
                        ExpansionState.Mark m = new ExpansionState.Mark(dim, "chest", be.getBlockPos().immutable());
                        if (!s.chests.contains(m)) {
                            s.chests.add(m);
                            if (s.chests.size() > 400) {
                                s.chests.removeFirst();
                            }
                            dirty();
                        }
                    }
                }
            }
        }
        if (s.chests.removeIf(m -> m.dimension().equals(dim) && level.isLoaded(m.pos())
                && !(level.getBlockEntity(m.pos()) instanceof RandomizableContainer c && c.getLootTable() != null))) {
            dirty();
        }
    }

    private static void mark(ServerPlayer p, Identifier dim, String kind, BlockPos center) {
        ExpansionState s = state();
        ExpansionState.Mark m = new ExpansionState.Mark(dim, kind, center.immutable());
        if (s.structures.contains(m)) {
            return;
        }
        s.structures.add(m);
        if (s.structures.size() > 300) {
            s.structures.removeFirst();
        }
        dirty();
        TerresBrisees.LOGGER.info("Structure relevée par {} : {} en {}", p.getScoreboardName(), kind, center.toShortString());
    }

    static BlockPos nearestChest(ServerLevel level, BlockPos from, int radius) {
        Identifier dim = level.dimension().identifier();
        return state().chests.stream().filter(m -> m.dimension().equals(dim) && m.pos().distSqr(from) <= radius * radius)
                .map(ExpansionState.Mark::pos).min(Comparator.comparingDouble(b -> b.distSqr(from))).orElse(null);
    }

    public static void openMap(ServerPlayer p, boolean star) {
        if (!ready()) {
            return;
        }
        survey(p);
        milestone("carte");
        TerresBrisees.LOGGER.info("{} lit une carte {} : {} structure(s), {} coffre(s)", p.getScoreboardName(), star ? "stellaire" : "dessinée",
                state().structures.size(), state().chests.size());
        send(p, star ? "map_star" : "map");
    }

    // ------------------------------------------------------------------ caravan

    private static Site site(Identifier b) {
        Site s = world().sites.get(b);
        return s != null && s.bound() && s.effectiveLevel() > 0 ? s : null;
    }

    private static boolean startCaravan(ServerPlayer p, Workshop w, Service sv) {
        ExpansionState s = state();
        if (s.caravan != null) {
            error(p, "caravan_busy");
            return false;
        }
        Site market = site(defs().market());
        if (market == null) {
            return false;
        }
        ServerLevel level = server().getLevel(market.dimension);
        BlockPos home = ProgressionManager.landing(level, WorkshopManager.front(market, 0));
        List<ShardDefinition> options = new ArrayList<>(ContentLoader.get().shards().values().stream()
                .filter(d -> d.dimension() == market.dimension).toList());
        java.util.Collections.shuffle(options, new java.util.Random(level.getRandom().nextLong()));
        Identifier biome = null;
        BlockPos dest = null;
        var source = level.getChunkSource().getGenerator().getBiomeSource();
        var sampler = level.getChunkSource().randomState().sampler();
        Map<Identifier, BlockPos> found = new HashMap<>();
        Set<Identifier> wanted = new HashSet<>();
        options.forEach(d -> wanted.add(d.biome()));
        double turn = level.getRandom().nextDouble() * Math.PI * 2;
        int sampleY = level.getSeaLevel() + 16;
        for (int r = 200; r <= 480; r += 40) {
            for (int k = 0; k < 24; k++) {
                double ang = turn + k * Math.PI / 12;
                int x = home.getX() + (int) (Math.cos(ang) * r), z = home.getZ() + (int) (Math.sin(ang) * r);
                Holder<Biome> h = source.getNoiseBiome(x >> 2, sampleY >> 2, z >> 2, sampler);
                h.unwrapKey().map(ResourceKey::identifier).filter(wanted::contains).ifPresent(id -> found.putIfAbsent(id, new BlockPos(x, sampleY, z)));
            }
        }
        // The first caravans come from different biomes, so that every world can see three of them.
        Set<Identifier> skip = new HashSet<>();
        if (fr.terresbrisees.completion.AchievementProgress.discoveredCount("caravane") < 3) {
            for (ShardDefinition d : options) {
                if (fr.terresbrisees.completion.AchievementProgress.discovered("caravane", d.biome())) {
                    skip.add(d.biome());
                }
            }
        }
        for (ShardDefinition d : options) {
            if (found.containsKey(d.biome()) && !skip.contains(d.biome())) {
                biome = d.biome();
                dest = found.get(biome);
                break;
            }
        }
        if (dest == null) {
            double best = Double.MAX_VALUE;
            for (ShardDefinition d : options) {
                GlobalPos t = DungeonManager.target(d);
                if (t == null || skip.contains(d.biome())) {
                    continue;
                }
                double dx = t.pos().getX() - home.getX(), dz = t.pos().getZ() - home.getZ();
                double dist = Math.hypot(dx, dz);
                if (dist >= 160 && dist < best) {
                    best = dist;
                    biome = d.biome();
                    double k = Math.min(1, 480 / dist);
                    dest = new BlockPos(home.getX() + (int) (dx * k), t.pos().getY(), home.getZ() + (int) (dz * k));
                }
            }
        }
        if (dest == null && !found.isEmpty()) {
            var any = found.entrySet().iterator().next();
            biome = any.getKey();
            dest = any.getValue();
        }
        if (dest == null) {
            error(p, "caravan_none_found");
            return false;
        }
        if (!BuildingManager.pay(p, sv.cost())) {
            return false;
        }
        s.caravan = new ExpansionState.Caravan(biome, home, dest, home.getX() + 0.5, home.getY(), home.getZ() + 0.5, false,
                List.of(p.getUUID()), 0);
        dirty();
        broadcast("caravan_start", biomeName(biome), dest.getX(), dest.getZ());
        TerresBrisees.LOGGER.info("Caravane lancée par {} vers {} en {}", p.getScoreboardName(), biome, dest.toShortString());
        keepCaravan();
        return true;
    }

    static boolean caravanAlive(Companion c) {
        return state() != null && state().caravan != null && caravan == c;
    }

    private static ServerLevel caravanLevel() {
        Site market = world().sites.get(defs().market());
        return market == null ? server().overworld() : server().getLevel(market.dimension);
    }

    private static void keepCaravan() {
        ExpansionState.Caravan c = state().caravan;
        if (c == null) {
            if (caravan != null) {
                caravan.discard();
                caravan = null;
            }
            return;
        }
        ServerLevel level = caravanLevel();
        if (level == null || !level.isLoaded(c.pos()) || !level.isPositionEntityTicking(c.pos())) {
            return;
        }
        if (caravan == null || caravan.isRemoved()) {
            caravan = ExpansionRegistry.CARAVAN.get().create(level, EntitySpawnReason.EVENT);
            if (caravan == null) {
                return;
            }
            caravan.kind = "caravane";
            caravan.look("caravane", "caravane");
            caravan.setNoGravity(true);
            caravan.noPhysics = true;
            caravan.setCustomName(msg("caravan_name"));
            caravan.setCustomNameVisible(true);
            caravan.snapTo(c.x, c.y, c.z, 0, 0);
            level.addFreshEntity(caravan);
        }
    }

    private static List<ServerPlayer> escorts(ServerLevel level, ExpansionState.Caravan c) {
        int r = defs().escortRadius();
        return level.players().stream().filter(p -> !p.isSpectator() && p.isAlive() && p.distanceToSqr(c.x, c.y, c.z) <= r * r).toList();
    }

    private static boolean moving;

    private static void caravanTick() {
        ExpansionState s = state();
        ExpansionState.Caravan c = s.caravan;
        if (c == null) {
            return;
        }
        ServerLevel level = caravanLevel();
        if (level == null) {
            return;
        }
        List<ServerPlayer> near = escorts(level, c);
        boolean ambush = !level.getEntitiesOfClass(Mob.class, new AABB(c.pos()).inflate(12), m -> m.isAlive() && m.entityTags().contains(AMBUSH_TAG))
                .isEmpty();
        moving = !near.isEmpty() && !ambush;
        if (!moving) {
            if (near.isEmpty() && ticks % 200 == 0) {
                for (UUID u : c.escort) {
                    ServerPlayer p = server().getPlayerList().getPlayer(u);
                    if (p != null) {
                        p.sendOverlayMessage(msg("caravan_wait"));
                    }
                }
            }
            return;
        }
        near.forEach(p -> c.escort.add(p.getUUID()));
        BlockPos goal = c.returning ? c.home : c.destination;
        double dx = goal.getX() + 0.5 - c.x, dz = goal.getZ() + 0.5 - c.z;
        double dist = Math.hypot(dx, dz);
        if (dist < (c.returning ? 3 : 12)) {
            if (!c.returning) {
                c.returning = true;
                broadcast("caravan_arrived");
                TerresBrisees.LOGGER.info("Caravane chargée dans {}", c.biome);
                dirty();
                return;
            }
            finishCaravan(level, c, near);
            return;
        }
        double step = Math.min(dist, 0.12);
        c.x += dx / dist * step;
        c.z += dz / dist * step;
        BlockPos at = BlockPos.containing(c.x, c.y, c.z);
        if (level.isLoaded(at)) {
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
            c.y += Math.clamp(y - c.y, -0.5, 0.5);
        }
        double before = c.travelled;
        c.travelled += step;
        if ((int) (before / 80) != (int) (c.travelled / 80) && level.getDifficulty() != net.minecraft.world.Difficulty.PEACEFUL) {
            for (int i = 0; i < 3; i++) {
                spawnAround(level, c.pos(), 6, 10, AMBUSH_TAG, near.getFirst());
            }
            near.forEach(p -> p.sendSystemMessage(msg("caravan_ambush").withStyle(ChatFormatting.RED)));
            TerresBrisees.LOGGER.info("Embuscade contre la caravane en {}", c.pos().toShortString());
        }
        if (caravan != null && !caravan.isRemoved()) {
            float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90);
            caravan.snapTo(c.x, c.y, c.z, yaw, 0);
            caravan.setYBodyRot(yaw);
            caravan.setYHeadRot(yaw);
        }
        if (ticks % 20 == 0) {
            dirty();
        }
    }

    private static void finishCaravan(ServerLevel level, ExpansionState.Caravan c, List<ServerPlayer> near) {
        Expansion d = defs();
        int lv = BuildingManager.levelOf(d.market());
        for (UUID u : c.escort) {
            ServerPlayer p = server().getPlayerList().getPlayer(u);
            if (p == null) {
                continue;
            }
            List<Cost> out = new ArrayList<>();
            int n = 1 + lv / 8;
            for (int i = 0; i < n; i++) {
                out.add(new Cost(d.goods().get(level.getRandom().nextInt(d.goods().size())), 1));
            }
            out.add(new Cost(fr.terresbrisees.workshop.ExtensionItems.get("denier"), 24 + lv * 2));
            give(p, out);
            tell(p, "caravan_done", items(out));
            TerresBrisees.LOGGER.info("Caravane rentrée : {} reçoit {}", p.getScoreboardName(), ActivityManager.text(out));
        }
        state().caravan = null;
        keepCaravan();
        count("x_caravane");
        fr.terresbrisees.completion.AchievementProgress.discover("caravane", c.biome);
        milestone("caravane");
        dirty();
    }

    // ------------------------------------------------------------------ relay

    private static boolean relay(ServerPlayer p, String where) {
        ExpansionState s = state();
        Site relay = site(defs().relay());
        if (relay == null) {
            error(p, "relay_locked");
            return false;
        }
        if (where.equals("surface")) {
            returnToRelay(p);
            return true;
        }
        Identifier dim = TerresBrisees.id(where);
        ServerLevel to = server().getLevel(ResourceKey.create(Registries.DIMENSION, dim));
        if (to == null) {
            return false;
        }
        ExpansionState.Mark gate = s.gates.get(dim);
        var block = ExpansionRegistry.block("porte_relais");
        if (gate == null || !to.getBlockState(gate.pos()).is(block)) {
            BlockPos at = PortalManager.gate(to, relay.origin.offset(24, 0, 24), block);
            if (at == null) {
                return false;
            }
            gate = new ExpansionState.Mark(dim, "gate", at.immutable());
            s.gates.put(dim, gate);
            dirty();
        }
        boolean crossed = p.level() != to;
        PortalManager.carry(p, to, gate.pos());
        tell(p, "relay", Component.translatableWithFallback("dimension_name.terres_brisees." + dim.getNamespace() + "." + dim.getPath(), dim.getPath()));
        if (crossed) {
            count("x_relais");
        }
        milestone("relais_" + where);
        TerresBrisees.LOGGER.info("Relais : {} passe vers {} en {}", p.getScoreboardName(), dim, gate.pos().toShortString());
        return true;
    }

    public static void returnToRelay(ServerPlayer p) {
        if (!ready()) {
            return;
        }
        Site relay = site(defs().relay());
        if (relay == null) {
            error(p, "relay_locked");
            return;
        }
        ServerLevel level = server().getLevel(relay.dimension);
        BlockPos front = WorkshopManager.front(relay, 0);
        level.getChunkAt(front);
        BlockPos spot = ProgressionManager.landing(level, front);
        boolean crossed = p.level() != level;
        p.teleportTo(level, spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, Set.of(), p.getYRot(), p.getXRot(), true);
        p.resetFallDistance();
        Identifier dim = level.dimension().identifier();
        tell(p, "relay", Component.translatableWithFallback("dimension_name.terres_brisees." + dim.getNamespace() + "." + dim.getPath(), dim.getPath()));
        if (crossed) {
            count("x_relais");
        }
        TerresBrisees.LOGGER.info("Relais : {} revient au relais", p.getScoreboardName());
    }

    // ------------------------------------------------------------------ alliances

    public static void trust(ServerPlayer p, Identifier faction, int gain) {
        if (!ready()) {
            return;
        }
        for (Expansion.Alliance a : defs().alliances()) {
            if (!a.faction().equals(faction)) {
                continue;
            }
            String k = faction.getPath();
            int before = state().trust.getOrDefault(k, 0);
            int after = before + gain;
            state().trust.put(k, after);
            dirty();
            TerresBrisees.LOGGER.info("Confiance d’alliance {} : {} -> {}", k, before, after);
            if (before < a.trust() && after >= a.trust()) {
                var f = ActivityLoader.get().factions().get(faction);
                broadcast("alliance", Component.translatable(f == null ? k : f.name()), BuildingManager.name(a.building()));
                milestone("alliance_" + k);
                ProgressionManager.refresh();
            }
        }
    }

    /** Alliance quests wait until the faction trusts the village. */
    public static boolean questAllowed(Identifier quest) {
        String path = quest.getPath();
        if (!path.startsWith("alliance_") || state() == null) {
            return true;
        }
        for (Expansion.Alliance a : defs().alliances()) {
            if (path.equals("alliance_" + a.faction().getPath())) {
                return state().trust.getOrDefault(a.faction().getPath(), 0) >= a.trust();
            }
        }
        return true;
    }

    private static boolean summonAlly(ServerPlayer p, String faction) {
        Expansion.Alliance a = defs().alliances().stream().filter(x -> x.faction().getPath().equals(faction)).findFirst().orElse(null);
        if (a == null) {
            return false;
        }
        ServerLevel level = p.level();
        Companion c = ExpansionRegistry.ALLY.get().create(level, EntitySpawnReason.EVENT);
        if (c == null) {
            return false;
        }
        c.owner = p.getUUID();
        c.kind = faction;
        c.life = 20 * 180;
        c.look("allie", "allie_" + faction);
        c.setCustomName(Component.translatable(a.ally()));
        c.setCustomNameVisible(true);
        c.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE).setBaseValue(1.3);
        c.snapTo(p.getX() + 1.5, p.getY(), p.getZ() + 1.5, p.getYRot(), 0);
        level.addFreshEntity(c);
        ALLIES.put(p.getUUID(), c);
        tell(p, "ally", Component.translatable(a.ally()));
        milestone("allie_" + faction);
        TerresBrisees.LOGGER.info("Boss allié {} appelé par {}", faction, p.getScoreboardName());
        return true;
    }

    static void allyStep(ServerLevel level, Companion c, ServerPlayer p) {
        if (--c.life <= 0 || ALLIES.get(p.getUUID()) != c) {
            if (c.life <= 0) {
                tell(p, "ally_gone", c.getCustomName());
                ALLIES.remove(p.getUUID());
            }
            c.discard();
            return;
        }
        Mob target = level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(14), m -> m instanceof Enemy && m.isAlive())
                .stream().min(Comparator.comparingDouble(m -> m.distanceToSqr(c))).orElse(null);
        if (target == null) {
            c.follow(p.position(), 3, 1.2);
            return;
        }
        c.follow(target.position(), 2, 1.4);
        c.getLookControl().setLookAt(target);
        if (c.distanceTo(target) < 3.5 + target.getBbWidth() / 2 && c.timer % 20 == 0) {
            c.act();
            Expansion.Alliance a = defs().alliances().stream().filter(x -> x.faction().getPath().equals(c.kind)).findFirst().orElse(null);
            int lv = a == null ? 1 : BuildingManager.levelOf(a.building());
            target.hurtServer(level, level.damageSources().playerAttack(p), 8 + lv * 0.5f);
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), target.getY() + 1, target.getZ(), 1, 0, 0, 0, 0);
        }
    }

    // ------------------------------------------------------------------ challenges

    private static void challenges() {
        ExpansionState s = state();
        Expansion d = defs();
        if (!met(d.challengeRequires()) || d.challenges().isEmpty()) {
            return;
        }
        long week = day() / 7;
        String status = s.text("challenge_status");
        if (status.equals("running")) {
            Expansion.Challenge ch = d.challenge(s.text("challenge"));
            if (ch == null) {
                s.texts.put("challenge_status", "failed");
                return;
            }
            if (clock() >= s.num("challenge_end", 0)) {
                s.texts.put("challenge_status", "failed");
                clearRaid();
                broadcast("challenge_failed", Component.translatable(ch.name()));
                TerresBrisees.LOGGER.info("Défi de village échoué : {}", ch.id());
                dirty();
                return;
            }
            if (ch.kind().equals("defense") && ticks % 100 == 0) {
                raid();
            }
            return;
        }
        if (s.num("challenge_week", -1) != week) {
            offer(d.challenges().get((int) Math.floorMod(week, d.challenges().size())).id());
        }
    }

    public static void offer(String id) {
        ExpansionState s = state();
        Expansion.Challenge ch = defs().challenge(id);
        if (ch == null) {
            return;
        }
        clearRaid();
        s.numbers.put("challenge_week", day() / 7);
        s.texts.put("challenge", id);
        s.texts.put("challenge_status", "ready");
        s.numbers.put("challenge_progress", 0L);
        s.helpers.clear();
        dirty();
        broadcast("challenge_new", Component.translatable(ch.name()));
        TerresBrisees.LOGGER.info("Défi de village proposé : {}", id);
    }

    private static void startChallenge(ServerPlayer p) {
        ExpansionState s = state();
        Expansion.Challenge ch = defs().challenge(s.text("challenge"));
        if (ch == null || !s.text("challenge_status").equals("ready")) {
            return;
        }
        long t = clock();
        long tod = t % 24000;
        long end;
        if (ch.kind().equals("defense")) {
            if (tod < 13000) {
                var clockHolder = server().registryAccess().lookupOrThrow(Registries.WORLD_CLOCK).getOrThrow(WorldClocks.OVERWORLD);
                server().clockManager().setTotalTicks(clockHolder, t - tod + 13000);
                t = clock();
                tod = t % 24000;
            }
            end = t - tod + 24000;
            broadcast("challenge_night");
        } else {
            if (tod >= 12000) {
                error(p, "challenge_wrong_time");
                return;
            }
            end = t - tod + 13000;
        }
        s.numbers.put("challenge_end", end);
        s.numbers.put("challenge_progress", 0L);
        s.texts.put("challenge_status", "running");
        s.helpers.clear();
        s.helpers.add(p.getUUID());
        dirty();
        broadcast("challenge_start", Component.translatable(ch.name()));
        TerresBrisees.LOGGER.info("Défi de village lancé par {} : {}", p.getScoreboardName(), ch.id());
        if (ch.kind().equals("defense")) {
            raid();
        }
    }

    private static Site village() {
        Site m = site(TerresBrisees.id("mairie"));
        return m != null ? m : world().sites.values().stream().filter(x -> x.bound() && x.effectiveLevel() > 0).findFirst().orElse(null);
    }

    private static void raid() {
        Site v = village();
        if (v == null) {
            return;
        }
        ServerLevel level = server().getLevel(v.dimension);
        BlockPos c = v.monument() ? v.entrance(0) : v.bounds.getCenter();
        if (level == null || !level.isLoaded(c)) {
            return;
        }
        int near = level.getEntitiesOfClass(Mob.class, new AABB(c).inflate(64), m -> m.entityTags().contains(RAID_TAG)).size();
        ServerPlayer target = level.players().stream().filter(p -> !p.isSpectator() && p.blockPosition().distSqr(c) < 96 * 96).findFirst().orElse(null);
        if (target == null) {
            return;
        }
        for (int i = near; i < Math.min(8, near + 3); i++) {
            spawnAround(level, c, 18, 28, RAID_TAG, target);
        }
    }

    private static void clearRaid() {
        for (ServerLevel level : server().getAllLevels()) {
            for (Entity e : com.google.common.collect.Lists.newArrayList(level.getAllEntities())) {
                if (e.entityTags().contains(RAID_TAG)) {
                    e.discard();
                }
            }
        }
    }

    private static void deliver(ServerPlayer p) {
        ExpansionState s = state();
        Expansion.Challenge ch = defs().challenge(s.text("challenge"));
        if (ch == null || ch.item() == null || !s.text("challenge_status").equals("running")) {
            return;
        }
        int missing = ch.goal() - (int) s.num("challenge_progress", 0);
        int n = Math.min(missing, BuildingManager.count(p.getInventory(), ch.item()));
        if (n <= 0) {
            p.sendSystemMessage(Component.translatable("message.terres_brisees.nothing_to_deliver").withStyle(ChatFormatting.RED));
            return;
        }
        BuildingManager.consume(p.getInventory(), ch.item(), n);
        broadcast("challenge_delivered", p.getDisplayName(), n);
        progress(p, "delivery", n);
    }

    static void progress(ServerPlayer p, String kind, int n) {
        ExpansionState s = state();
        if (!s.text("challenge_status").equals("running")) {
            return;
        }
        Expansion.Challenge ch = defs().challenge(s.text("challenge"));
        if (ch == null || !ch.kind().equals(kind)) {
            return;
        }
        long v = Math.min(ch.goal(), s.num("challenge_progress", 0) + n);
        s.numbers.put("challenge_progress", v);
        s.helpers.add(p.getUUID());
        dirty();
        if (v >= ch.goal()) {
            s.texts.put("challenge_status", "done");
            clearRaid();
            broadcast("challenge_done", Component.translatable(ch.name()));
            for (UUID u : s.helpers) {
                ServerPlayer h = server().getPlayerList().getPlayer(u);
                if (h != null) {
                    give(h, ch.reward());
                }
            }
            count("x_defi");
            milestone("defi_" + ch.id());
            TerresBrisees.LOGGER.info("Défi de village réussi : {}", ch.id());
        }
    }

    // ------------------------------------------------------------------ relics

    /** Whether the player's familiar is at their side. */
    public static boolean familiarOut(ServerPlayer player) {
        return Familiars.out(player);
    }

    public static boolean relic(Identifier building) {
        ExpansionState s = state();
        if (s == null || s.relics.isEmpty()) {
            return false;
        }
        for (Expansion.Relic r : defs().relics()) {
            if (r.building().equals(building) && s.relics.contains(r.id())) {
                return true;
            }
        }
        return false;
    }

    private static void findRelic(ServerPlayer p) {
        BlockPos pos = p.blockPosition();
        for (Expansion.Relic r : defs().relics()) {
            var room = CompletionLoader.get().rooms().get(r.room());
            if (room == null) {
                continue;
            }
            ShardState.Dungeon d = world().shards.dungeons.get(room.shard());
            if (d == null || !d.built || d.dimension != p.level().dimension()
                    || !BoundingBox.fromCorners(d.origin.offset(room.min()), d.origin.offset(room.max())).isInside(pos)) {
                continue;
            }
            ExpansionState.Player mine = state().player(p.getUUID());
            if (state().relics.contains(r.id())) {
                continue;
            }
            ExpansionState s = state();
            if (!mine.relics.add(r.id())) {
                // A lost relic can be found again while nobody carries it.
                long key = now();
                if (key < s.num("relic_" + r.id(), 0) || server().getPlayerList().getPlayers().stream()
                        .anyMatch(o -> BuildingManager.count(o.getInventory(), r.item()) > 0 || o.getEnderChestInventory().countItem(r.item()) > 0)) {
                    continue;
                }
            }
            s.numbers.put("relic_" + r.id(), now() + 600);
            give(p, List.of(new Cost(r.item(), 1)));
            tell(p, "relic_found", new ItemStack(r.item()).getHoverName());
            TerresBrisees.LOGGER.info("Relique de bâtisseur trouvée par {} : {}", p.getScoreboardName(), r.id());
            dirty();
        }
    }

    private static void installRelic(ServerPlayer p, String id) {
        for (Expansion.Relic r : defs().relics()) {
            if (!r.id().equals(id)) {
                continue;
            }
            if (state().relics.contains(id)) {
                error(p, "relic_already");
                return;
            }
            if (!BuildingManager.pay(p, List.of(new Cost(r.item(), 1)))) {
                return;
            }
            state().relics.add(id);
            count("x_relique");
            milestone("relique_" + id);
            broadcast("relic_installed", new ItemStack(r.item()).getHoverName(), BuildingManager.name(r.building()));
            TerresBrisees.LOGGER.info("Relique de bâtisseur installée par {} : {} pour {}", p.getScoreboardName(), id, r.building());
            BuildingManager.syncStorage();
            WorkshopManager.sync(p);
            return;
        }
    }

    // ------------------------------------------------------------------ epilogue

    public static boolean epilogue() {
        WorldState w = world();
        return w != null && defs().present() && w.completion.finale == CompletionState.Finale.DONE;
    }

    public static void bossDefeated(ServerLevel level, ShardBoss boss, ShardDefinition def) {
        if (!ready() || !epilogue()) {
            return;
        }
        ItemEntity e = boss.spawnAtLocation(level, new ItemStack(defs().echo(), 1));
        if (e != null) {
            e.setUnlimitedLifetime();
            e.setGlowingTag(true);
        }
        count("x_echo");
        milestone("echo_" + def.id().getPath());
        broadcast("echo");
        TerresBrisees.LOGGER.info("Écho de la Fracture lâché par {}", def.id());
    }

    private static void epilogueTick() {
        if (!epilogue()) {
            return;
        }
        ExpansionState s = state();
        if (s.num("epilogue", 0) == 0) {
            s.numbers.put("epilogue", 1L);
            dirty();
            broadcast("epilogue_open");
            TerresBrisees.LOGGER.info("Épilogue ouvert : les donjons deviennent plus dangereux");
        }
        for (Identifier q : defs().epilogue()) {
            ProgressState.Quest st = world().progress.quests.get(q);
            if (st != null && st.status == ProgressState.Status.DONE) {
                milestone(q.getPath());
            }
        }
    }

    // ------------------------------------------------------------------ workshop services

    public static boolean service(ServerPlayer p, Workshop w, Service sv) {
        if (!ready() || sv.target() == null) {
            return false;
        }
        String a = sv.target().getPath();
        if (a.equals("caravane")) {
            return startCaravan(p, w, sv);
        }
        if (a.equals("familiers")) {
            send(p, "familiers");
            return true;
        }
        if (a.equals("releve")) {
            WorkshopManager.result(p, w, msg("map_summary", state().structures.size(), state().chests.size()));
            return true;
        }
        if (a.equals("maree")) {
            Identifier t = tide();
            WorkshopManager.result(p, w, t != null ? msg("tide_info", biomeName(t), state().num("tide_end", 0) - day())
                    : msg("tide_none", Math.max(1, state().num("tide_next", day() + 1) - day())));
            return true;
        }
        if (a.startsWith("entrainer")) {
            ExpansionState.Familiar mine = Familiars.active(p);
            if (mine == null) {
                error(p, "familiar_none");
                return false;
            }
            if (mine.level >= defs().maxLevel()) {
                error(p, "familiar_max");
                return false;
            }
            if (!BuildingManager.pay(p, sv.cost())) {
                return false;
            }
            Expansion.Familiar f = defs().familiar(mine.id);
            int xp = a.endsWith("maitre") ? 150 : 60;
            WorkshopManager.result(p, w, msg("familiar_fed", Component.translatable(f.name()), xp));
            Familiars.gain(p, f, mine, xp);
            return true;
        }
        if (a.startsWith("relais_")) {
            if (!BuildingManager.pay(p, sv.cost())) {
                return false;
            }
            String where = a.substring(7).replace("_beni", "");
            if (!relay(p, where)) {
                return false;
            }
            WorkshopManager.apply(p, sv.effects(), 1);
            return true;
        }
        if (a.startsWith("commun_")) {
            if (!BuildingManager.pay(p, sv.cost())) {
                return false;
            }
            give(p, sv.output());
            ActivityManager.addReputation(p, TerresBrisees.id(a.substring(7)), Math.max(1, sv.reputation()));
            count("x_commun");
            milestone("contrat_commun");
            WorkshopManager.result(p, w, msg("common", items(sv.output())));
            return true;
        }
        if (a.startsWith("allie_")) {
            Companion cur = ALLIES.get(p.getUUID());
            if (cur != null && !cur.isRemoved()) {
                error(p, "ally_busy");
                return false;
            }
            return BuildingManager.pay(p, sv.cost()) && summonAlly(p, a.substring(6));
        }
        return false;
    }

    /** Called after any workshop service succeeded. */
    public static void afterService(ServerPlayer p, Workshop w, Service sv) {
        if (!ready()) {
            return;
        }
        String b = w.building().getPath();
        if ((b.equals("taverne") || b.equals("marche")) && sv.faction() != null && sv.reputation() > 0) {
            trust(p, sv.faction(), sv.reputation());
        }
        if (!sv.season().isEmpty()) {
            milestone("saison_" + sv.season());
        }
        sv.output().forEach(c -> obtained(c.item()));
    }

    // ------------------------------------------------------------------ actions and sync

    public static void handle(ServerPlayer p, Payloads.ExpansionAction a) {
        if (!ready() || p.isSpectator()) {
            return;
        }
        switch (a.action()) {
            case "adopt" -> Familiars.adopt(p, a.arg());
            case "summon" -> Familiars.summon(p, a.arg());
            case "skin" -> Familiars.skin(p, a.arg());
            case "buy_skin" -> Familiars.buySkin(p, a.arg());
            case "feed" -> Familiars.feed(p, a.arg());
            case "challenge" -> startChallenge(p);
            case "deliver" -> deliver(p);
            case "relic" -> installRelic(p, a.arg());
            case "abandon" -> {
                if (state().caravan != null) {
                    state().caravan = null;
                    keepCaravan();
                    dirty();
                    broadcast("caravan_lost");
                }
            }
            default -> {}
        }
        send(p, "");
        CompletionManager.refresh();
    }

    private static JsonArray marks(List<ExpansionState.Mark> list, Identifier dim) {
        JsonArray out = new JsonArray();
        for (ExpansionState.Mark m : list) {
            if (m.dimension().equals(dim)) {
                JsonArray e = new JsonArray();
                e.add(m.kind());
                e.add(m.pos().getX());
                e.add(m.pos().getZ());
                out.add(e);
            }
        }
        return out;
    }

    private static JsonObject view(ServerPlayer p, String open) {
        ExpansionState s = state();
        Expansion d = defs();
        JsonObject o = new JsonObject();
        long day = day();
        o.addProperty("day", day);
        Identifier here = biome(p.level(), p.blockPosition());
        if (d.biomes().contains(here)) {
            o.addProperty("here", here.toString());
        }
        Identifier t = tide();
        o.addProperty("tide", t == null ? "" : t.toString());
        o.addProperty("tide_left", t == null ? Math.max(0, s.num("tide_next", day + 1) - day) : Math.max(0, s.num("tide_end", day) - day));
        o.addProperty("tide_open", met(d.tideRequires()));
        if (s.caravan != null) {
            JsonObject c = new JsonObject();
            ExpansionState.Caravan cv = s.caravan;
            c.addProperty("biome", cv.biome.toString());
            c.addProperty("x", (int) cv.x);
            c.addProperty("z", (int) cv.z);
            BlockPos goal = cv.returning ? cv.home : cv.destination;
            c.addProperty("gx", goal.getX());
            c.addProperty("gz", goal.getZ());
            c.addProperty("back", cv.returning);
            c.addProperty("moving", moving);
            o.add("caravan", c);
        }
        JsonObject trust = new JsonObject();
        s.trust.forEach(trust::addProperty);
        o.add("trust", trust);
        JsonObject ch = new JsonObject();
        ch.addProperty("open", met(d.challengeRequires()));
        ch.addProperty("id", s.text("challenge"));
        ch.addProperty("status", s.text("challenge_status"));
        ch.addProperty("progress", s.num("challenge_progress", 0));
        ch.addProperty("left", Math.max(0, (s.num("challenge_end", 0) - clock()) / 20));
        ch.addProperty("next", 7 - day % 7);
        o.add("challenge", ch);
        JsonArray relics = new JsonArray();
        s.relics.forEach(relics::add);
        o.add("relics", relics);
        JsonArray ms = new JsonArray();
        s.milestones.forEach(ms::add);
        o.add("milestones", ms);
        o.addProperty("epilogue", epilogue());
        ExpansionState.Player mine = s.players.get(p.getUUID());
        JsonObject fams = new JsonObject();
        if (mine != null) {
            for (ExpansionState.Familiar f : mine.familiars.values()) {
                JsonObject e = new JsonObject();
                e.addProperty("level", f.level);
                e.addProperty("xp", f.xp);
                e.addProperty("skin", f.skin);
                JsonArray sk = new JsonArray();
                f.skins.forEach(sk::add);
                e.add("skins", sk);
                fams.add(f.id, e);
            }
        }
        o.add("familiars", fams);
        o.addProperty("active", mine == null ? "" : mine.active);
        if (open.startsWith("map")) {
            Identifier dim = p.level().dimension().identifier();
            o.add("structures", marks(s.structures, dim));
            o.add("chests", marks(s.chests, dim));
            List<ExpansionState.Mark> dungeons = new ArrayList<>();
            if (open.equals("map_star")) {
                for (ShardDefinition sd : ContentLoader.get().shards().values()) {
                    GlobalPos g = DungeonManager.target(sd);
                    if (g != null) {
                        dungeons.add(new ExpansionState.Mark(g.dimension().identifier(), "donjon:" + sd.id(), g.pos()));
                    }
                }
            }
            o.add("dungeons", marks(dungeons, dim));
            Site v = village();
            o.add("village", marks(v == null ? List.of() : List.of(new ExpansionState.Mark(v.dimension.identifier(), "village", v.monument() ? v.entrance(0) : v.bounds.getCenter())), dim));
        }
        return o;
    }

    public static void login(ServerPlayer p) {
        if (ready()) {
            send(p, "");
        }
    }

    static void send(ServerPlayer p, String open) {
        String json = view(p, open).toString();
        SENT.put(p.getUUID(), json);
        PacketDistributor.sendToPlayer(p, new Payloads.ExpansionView(json, open));
    }

    // ------------------------------------------------------------------ tick

    private static void onTick(ServerTickEvent.Post event) {
        if (!ready()) {
            return;
        }
        ticks++;
        caravanTick();
        for (UUID u : TOUCHED) {
            ServerPlayer p = server().getPlayerList().getPlayer(u);
            if (p != null) {
                send(p, "");
            }
        }
        TOUCHED.clear();
        if (ticks % 20 != 0) {
            return;
        }
        seasons();
        tides();
        challenges();
        epilogueTick();
        keepCaravan();
        Farming.tick();
        if (completionDirty) {
            completionDirty = false;
            CompletionManager.refresh();
        }
        for (ServerPlayer p : server().getPlayerList().getPlayers()) {
            Familiars.keep(p);
            if (p.isSpectator()) {
                continue;
            }
            ambience(p);
            findRelic(p);
            var inv = p.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack st = inv.getItem(i);
                if (!st.isEmpty()) {
                    obtained(st.getItem());
                }
            }
            if (ticks % 40 == 0) {
                survey(p);
            }
            if (ticks % 200 == 0) {
                tideMonsters(p);
            }
            String json = view(p, "").toString();
            if (!json.equals(SENT.get(p.getUUID()))) {
                SENT.put(p.getUUID(), json);
                PacketDistributor.sendToPlayer(p, new Payloads.ExpansionView(json, ""));
            }
        }
    }

    // ------------------------------------------------------------------ administration

    public static String describe() {
        ExpansionState s = state();
        StringBuilder out = new StringBuilder("Monde vivant, jour " + day() + " : saison " + season().id());
        Identifier t = tide();
        out.append("\n  marée : ").append(t == null ? "aucune" : t.getPath() + " jusqu’au jour " + s.num("tide_end", 0));
        if (s.caravan != null) {
            out.append("\n  caravane : ").append(s.caravan.biome.getPath()).append(" en ").append(s.caravan.pos().toShortString())
                    .append(s.caravan.returning ? " (retour)" : " (aller)").append(moving ? ", avance" : ", attend");
        } else {
            out.append("\n  caravane : aucune");
        }
        out.append("\n  confiance : ").append(s.trust);
        out.append("\n  défi : ").append(s.text("challenge")).append(' ').append(s.text("challenge_status")).append(' ')
                .append(s.num("challenge_progress", 0));
        out.append("\n  reliques : ").append(s.relics.size());
        out.append("\n  structures relevées : ").append(s.structures.size()).append(", coffres fermés : ").append(s.chests.size());
        out.append("\n  bassins et mangeoires : ").append(s.plots.size());
        out.append("\n  épilogue : ").append(epilogue() ? "ouvert" : "fermé");
        for (ExpansionState.Player p : s.players.values()) {
            for (ExpansionState.Familiar f : p.familiars.values()) {
                out.append("\n  familier ").append(f.id).append(" niveau ").append(f.level).append(", apparence ").append(f.skin.isEmpty() ? "aucune" : f.skin)
                        .append(" ").append(f.skins).append(f.id.equals(p.active) ? " (actif)" : "");
            }
        }
        out.append("\n  jalons : ").append(s.milestones.size()).append('/').append(defs().milestones().size());
        return out.toString();
    }
}
