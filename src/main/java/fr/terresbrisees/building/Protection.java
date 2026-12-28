package fr.terresbrisees.building;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.activity.ActivityManager;
import fr.terresbrisees.data.Schematic;
import fr.terresbrisees.workshop.WorkshopManager;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent;
import net.neoforged.neoforge.event.entity.EntityStruckByLightningEvent;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;

/** Locks the structural blocks of completed buildings while leaving them usable, and keeps the village characters alive. */
public final class Protection {
    private static final Map<UUID, Long> LAST_WARNING = new HashMap<>();

    private Protection() {}

    public static void register(IEventBus bus) {
        bus.addListener(EventPriority.HIGHEST, Protection::onBreak);
        bus.addListener(EventPriority.HIGHEST, Protection::onPlace);
        bus.addListener(EventPriority.HIGHEST, Protection::onTool);
        bus.addListener(EventPriority.HIGHEST, Protection::onFluid);
        bus.addListener(EventPriority.HIGHEST, Protection::onTrample);
        bus.addListener(EventPriority.HIGHEST, Protection::onMob);
        bus.addListener(EventPriority.HIGHEST, Protection::onPiston);
        bus.addListener(EventPriority.LOWEST, Protection::onExplosion);
        bus.addListener(EventPriority.LOWEST, Protection::onDamageCheck);
        bus.addListener(Protection::onLightning);
    }

    /** Faction NPCs and village guards, including those saved by older versions. */
    private static boolean villageCharacter(Entity entity) {
        return entity.entityTags().stream()
                .anyMatch(t -> t.startsWith(ActivityManager.NPC_TAG) || t.startsWith(WorkshopManager.GUARD_TAG));
    }

    private static void onDamageCheck(EntityInvulnerabilityCheckEvent event) {
        DamageSource source = event.getSource();
        // The invulnerable flag alone lets creative players through. Only /kill and the void, which have no attacker, still apply.
        boolean operator = source.getEntity() == null && source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
        if (!operator && villageCharacter(event.getEntity())) {
            event.setInvulnerable(true);
        }
    }

    private static void onLightning(EntityStruckByLightningEvent event) {
        // Lightning turns a villager into a witch without dealing damage first.
        if (villageCharacter(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    private static boolean bypassing;

    /** Runs the mod's own block writes without protection. */
    static void bypass(Runnable action) {
        boolean before = bypassing;
        bypassing = true;
        try {
            action.run();
        } finally {
            bypassing = before;
        }
    }

    private static Site siteAt(LevelAccessor accessor, BlockPos pos) {
        WorldState state = BuildingManager.state();
        if (bypassing || state == null || state.sites.isEmpty() || !(accessor instanceof ServerLevel level)) {
            return null;
        }
        for (Site site : state.sites.values()) {
            if (site.dimension == level.dimension() && site.lockedAt(pos) != null) {
                return site;
            }
        }
        return null;
    }

    public static boolean isLocked(LevelAccessor level, BlockPos pos) {
        return siteAt(level, pos) != null;
    }

    /** Whether replacing the block at pos with next would break the protection. */
    public static boolean forbids(LevelAccessor level, BlockPos pos, BlockState next) {
        Site site = siteAt(level, pos);
        return site != null && !Schematic.matches(site.lockedAt(pos), next);
    }

    private static void onBreak(BreakBlockEvent event) {
        Site site = siteAt(event.getLevel(), event.getPos());
        if (site == null) {
            return;
        }
        event.setCanceled(true);
        if (event.getPlayer() instanceof ServerPlayer player) {
            long now = player.level().getGameTime();
            Long last = LAST_WARNING.get(player.getUUID());
            if (last == null || now - last > 40) {
                LAST_WARNING.put(player.getUUID(), now);
                player.sendOverlayMessage(Component.translatable("message.terres_brisees.protected",
                        Component.translatable(site.definition.name())).withStyle(ChatFormatting.GOLD));
                TerresBrisees.LOGGER.info("Protection : casse refusée à {} en {} ({})",
                        player.getScoreboardName(), event.getPos().toShortString(), site.building);
            }
        }
    }

    private static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            for (var snap : multi.getReplacedBlockSnapshots()) {
                if (isLocked(event.getLevel(), snap.getPos())) {
                    event.setCanceled(true);
                    return;
                }
            }
        } else if (isLocked(event.getLevel(), event.getPos())) {
            event.setCanceled(true);
        }
    }

    private static void onTool(BlockEvent.BlockToolModificationEvent event) {
        if (isLocked(event.getLevel(), event.getPos())) {
            event.setCanceled(true);
        }
    }

    private static void onFluid(BlockEvent.FluidPlaceBlockEvent event) {
        if (isLocked(event.getLevel(), event.getPos())) {
            event.setCanceled(true);
        }
    }

    private static void onTrample(BlockEvent.FarmlandTrampleEvent event) {
        if (isLocked(event.getLevel(), event.getPos())) {
            event.setCanceled(true);
        }
    }

    private static void onMob(LivingDestroyBlockEvent event) {
        if (isLocked(event.getEntity().level(), event.getPos())) {
            event.setCanceled(true);
            note(event.getEntity().level(), "destruction par " + event.getEntity().getType().toShortString(), event.getPos());
        }
    }

    private static void onPiston(PistonEvent.Pre event) {
        WorldState state = BuildingManager.state();
        if (state == null || state.sites.isEmpty() || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        boolean near = false;
        for (Site site : state.sites.values()) {
            if (site.hasProtection() && site.dimension == level.dimension()
                    && site.bounds.inflatedBy(13).isInside(event.getPos())) {
                near = true;
                break;
            }
        }
        if (!near) {
            return;
        }
        if (isLocked(level, event.getPos()) || isLocked(level, event.getFaceOffsetPos())) {
            event.setCanceled(true);
            note(level, "piston", event.getPos());
            return;
        }
        PistonStructureResolver resolver = event.getStructureHelper();
        if (resolver != null && resolver.resolve()) {
            for (BlockPos p : resolver.getToPush()) {
                if (isLocked(level, p)) {
                    event.setCanceled(true);
                    note(level, "piston", p);
                    return;
                }
            }
            for (BlockPos p : resolver.getToDestroy()) {
                if (isLocked(level, p)) {
                    event.setCanceled(true);
                    note(level, "piston", p);
                    return;
                }
            }
        }
    }

    private static long lastNote;

    private static void note(net.minecraft.world.level.Level level, String cause, BlockPos pos) {
        long now = level.getGameTime();
        if (now - lastNote > 100 || now < lastNote) {
            lastNote = now;
            TerresBrisees.LOGGER.info("Protection : {} bloqué en {}", cause, pos.toShortString());
        }
    }

    private static void onExplosion(ExplosionEvent.Detonate event) {
        int before = event.getAffectedBlocks().size();
        event.getAffectedBlocks().removeIf(p -> isLocked(event.getLevel(), p));
        int saved = before - event.getAffectedBlocks().size();
        if (saved > 0) {
            TerresBrisees.LOGGER.info("Protection : {} bloc(s) épargné(s) par une explosion", saved);
        }
    }
}
