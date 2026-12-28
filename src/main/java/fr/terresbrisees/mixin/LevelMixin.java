package fr.terresbrisees.mixin;

import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.building.Protection;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Level.class)
public abstract class LevelMixin {
    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At("HEAD"), cancellable = true)
    private void terresBrisees$guardSet(BlockPos pos, BlockState state, int flags, int limit, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof ServerLevel level && Protection.forbids(level, pos, state)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z",
            at = @At("HEAD"), cancellable = true)
    private void terresBrisees$guardDestroy(BlockPos pos, boolean drops, Entity breaker, int limit, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof ServerLevel level && Protection.isLocked(level, pos)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "markAndNotifyBlock", at = @At("HEAD"))
    private void terresBrisees$track(BlockPos pos, LevelChunk chunk, BlockState old, BlockState state, int flags, int limit, CallbackInfo ci) {
        if ((Object) this instanceof ServerLevel level) {
            BuildingManager.onBlockChanged(level, pos, level.getBlockState(pos));
        }
    }
}
