package fr.terresbrisees.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import fr.terresbrisees.progression.ProgressionManager;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {
    @ModifyExpressionValue(method = "restoreFrom",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/gamerules/GameRules;get(Lnet/minecraft/world/level/gamerules/GameRule;)Ljava/lang/Object;"))
    private Object terresBrisees$keep(Object original) {
        return ProgressionManager.takeKeptInventory((ServerPlayer) (Object) this) ? Boolean.TRUE : original;
    }
}
