package fr.terresbrisees.shard;

import fr.terresbrisees.data.ShardDefinition;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.LodestoneTracker;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;

/** Points to the dungeon of its shard color. */
public class ShardCompassItem extends Item {
    private final ShardColor color;

    public ShardCompassItem(ShardColor color, Properties properties) {
        super(properties);
        this.color = color;
    }

    private GlobalPos target(ServerLevel level, ShardDefinition def, int tier) {
        GlobalPos t = def == null || locked(def) ? null : DungeonManager.target(def);
        if (t == null || t.dimension() == level.dimension()) {
            return t;
        }
        if (def.compass().dimensionOnly() && tier < 2) {
            return null;
        }
        ServerLevel other = level.getServer().getLevel(t.dimension());
        if (other == null) {
            return null;
        }
        double scale = DimensionType.getTeleportationScale(other.dimensionType(), level.dimensionType());
        BlockPos p = t.pos();
        return GlobalPos.of(level.dimension(), new BlockPos((int) Math.floor(p.getX() * scale), p.getY(), (int) Math.floor(p.getZ() * scale)));
    }

    private static boolean locked(ShardDefinition def) {
        var r = def.compass().requires();
        return r != null && fr.terresbrisees.building.BuildingManager.levelOf(r.building()) < r.level();
    }

    @Override
    public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, EquipmentSlot slot) {
        LodestoneTracker current = stack.get(DataComponents.LODESTONE_TRACKER);
        boolean stale = current == null || current.target().map(t -> t.dimension() != level.dimension()).orElse(false);
        if (owner.tickCount % 20 != 0 && !stale) {
            return;
        }
        LodestoneTracker next = new LodestoneTracker(Optional.ofNullable(target(level, DungeonManager.byColor(color), fr.terresbrisees.workshop.WorkshopManager.compassTier(stack))), false);
        if (!Objects.equals(stack.get(DataComponents.LODESTONE_TRACKER), next)) {
            stack.set(DataComponents.LODESTONE_TRACKER, next);
        }
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (level instanceof ServerLevel server && player instanceof ServerPlayer sp) {
            ShardDefinition def = DungeonManager.byColor(color);
            GlobalPos real = def == null ? null : DungeonManager.target(def);
            int tier = fr.terresbrisees.workshop.WorkshopManager.compassTier(player.getItemInHand(hand));
            GlobalPos t = target(server, def, tier);
            Component msg;
            if (def != null && locked(def)) {
                var r = def.compass().requires();
                msg = Component.translatable("message.terres_brisees.compass_locked",
                        fr.terresbrisees.building.BuildingManager.name(r.building()), r.level());
            } else if (real == null) {
                msg = Component.translatable("message.terres_brisees.compass_none");
            } else if (t == null) {
                var dim = real.dimension().identifier();
                msg = Component.translatable("message.terres_brisees.compass_other_dimension",
                        Component.translatableWithFallback("dimension_name.terres_brisees." + dim.getNamespace() + "." + dim.getPath(), dim.toString()));
            } else {
                int dist = (int) Math.round(Math.hypot(t.pos().getX() - sp.getX(), t.pos().getZ() - sp.getZ()));
                msg = Component.translatable(real.dimension() == server.dimension() ? "message.terres_brisees.compass_target"
                        : "message.terres_brisees.compass_far", Component.translatable(def.dungeon().name()), dist);
            }
            sp.sendOverlayMessage(msg);
            if (tier > 0 && real != null && !locked(def)) {
                fr.terresbrisees.workshop.WorkshopManager.compassBonus(sp, def, real, t == null ? real : t, tier);
                sp.getCooldowns().addCooldown(sp.getItemInHand(hand), 100);
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
        out.accept(Component.translatable("tooltip.terres_brisees.compass").withStyle(ChatFormatting.GRAY));
        int tier = fr.terresbrisees.workshop.WorkshopManager.compassTier(stack);
        if (tier > 0) {
            out.accept(Component.translatable("tooltip.terres_brisees.compass_tier", tier).withStyle(ChatFormatting.LIGHT_PURPLE));
        }
    }
}
