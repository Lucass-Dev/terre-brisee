package fr.terresbrisees.workshop;

import fr.terresbrisees.data.WorkshopLoader;
import fr.terresbrisees.data.Workshops;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/** An item whose behaviour comes from data/item_use. */
public class WorkshopItem extends Item {
    /** Installed by the client entry point, so that tooltips and client-side use know the definitions. */
    public static Supplier<Workshops> clientDefs = () -> Workshops.EMPTY;

    public WorkshopItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (stack.has(DataComponents.CONSUMABLE)) {
            return super.use(level, player, hand);
        }
        Workshops defs = level.isClientSide() ? clientDefs.get() : WorkshopLoader.get();
        Workshops.Use use = defs.uses().get(this);
        if (use == null) {
            return InteractionResult.PASS;
        }
        if (player instanceof ServerPlayer sp) {
            return WorkshopManager.useItem(sp, stack, hand, use) ? InteractionResult.SUCCESS : InteractionResult.FAIL;
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (entity instanceof ServerPlayer sp) {
            Workshops.Use use = WorkshopLoader.get().uses().get(this);
            if (use != null) {
                WorkshopManager.consumed(sp, use);
            }
        }
        return super.finishUsingItem(stack, level, entity);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
        String key = getDescriptionId().replace("item.", "tooltip.");
        if (Language.getInstance().has(key)) {
            out.accept(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        }
    }
}
