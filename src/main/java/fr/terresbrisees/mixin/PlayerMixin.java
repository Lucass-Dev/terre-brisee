package fr.terresbrisees.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import fr.terresbrisees.progression.ProgressionManager;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Player.class)
public abstract class PlayerMixin {
    @ModifyExpressionValue(method = {"dropEquipment", "getBaseExperienceReward"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/gamerules/GameRules;get(Lnet/minecraft/world/level/gamerules/GameRule;)Ljava/lang/Object;"))
    private Object terresBrisees$keep(Object original) {
        return ProgressionManager.keepsInventory((Player) (Object) this) ? Boolean.TRUE : original;
    }
}
