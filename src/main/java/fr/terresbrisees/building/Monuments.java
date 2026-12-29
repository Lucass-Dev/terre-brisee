package fr.terresbrisees.building;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.data.BuildingDefinition;
import fr.terresbrisees.progression.ProgressionManager;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Crystal lifts that reach the upper floors of a monument. */
public final class Monuments {
    private Monuments() {}

    public static void register(IEventBus bus) {
        bus.addListener(Monuments::onUse);
    }

    private static void onUse(PlayerInteractEvent.RightClickBlock event) {
        WorldState state = BuildingManager.state();
        if (state == null || !(event.getEntity() instanceof ServerPlayer player) || event.getHand() != InteractionHand.MAIN_HAND
                || player.isShiftKeyDown()) {
            return;
        }
        ServerLevel level = player.level();
        for (Site site : state.sites.values()) {
            if (!site.bound() || site.definition.monument() == null || site.dimension != level.dimension()
                    || !site.bounds.isInside(event.getPos())) {
                continue;
            }
            for (BuildingDefinition.Lift lift : site.definition.monument().lifts()) {
                BlockPos at = site.world(lift.from());
                if (site.effectiveLevel() < lift.level() || !at.equals(event.getPos())) {
                    continue;
                }
                event.setCancellationResult(InteractionResult.SUCCESS_SERVER);
                event.setCanceled(true);
                BlockPos to = site.world(lift.to());
                level.getChunkAt(to);
                BlockPos spot = ProgressionManager.landing(level, to);
                if (Math.abs(spot.getY() - to.getY()) > 8) {
                    player.sendOverlayMessage(Component.translatable("message.terres_brisees.lift_blocked").withStyle(ChatFormatting.RED));
                    return;
                }
                level.sendParticles(ParticleTypes.REVERSE_PORTAL, player.getX(), player.getY() + 1, player.getZ(), 40, 0.3, 0.6, 0.3, 0.05);
                player.teleportTo(level, spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, Set.of(), player.getYRot(), player.getXRot(), true);
                player.resetFallDistance();
                level.sendParticles(ParticleTypes.REVERSE_PORTAL, spot.getX() + 0.5, spot.getY() + 1, spot.getZ() + 0.5, 40, 0.3, 0.6, 0.3, 0.05);
                level.playSound(null, spot, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1.0f, 1.0f);
                player.sendOverlayMessage(Component.translatable(lift.message()).withStyle(ChatFormatting.LIGHT_PURPLE));
                TerresBrisees.LOGGER.info("Ascenseur de cristal : {} de {} vers {}", player.getScoreboardName(), at.toShortString(), spot.toShortString());
                return;
            }
        }
    }
}
