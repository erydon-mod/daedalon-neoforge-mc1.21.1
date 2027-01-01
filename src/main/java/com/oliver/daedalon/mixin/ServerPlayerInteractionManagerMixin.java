package com.oliver.daedalon.mixin;

import com.oliver.daedalon.block.TallDecorPlacement;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

/** Validates mining reach against a Daedalon model's real extended outline. */
@Mixin(ServerPlayerGameMode.class)
abstract class ServerPlayerInteractionManagerMixin {
    @Shadow
    protected ServerLevel level;

    @WrapOperation(method = "handleBlockBreakAction", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;canInteractWithBlock(Lnet/minecraft/core/BlockPos;D)Z"))
    private boolean daedalon$reachToExtendedOutline(ServerPlayer player, BlockPos pos, double margin,
                                                    Operation<Boolean> original) {
        if (original.call(player, pos, margin)) return true;
        double reach = player.blockInteractionRange() + margin;
        return TallDecorPlacement.serverBreakingDistanceSquared(level, player.getEyePosition(),
                Vec3.atCenterOf(pos), reach) < reach * reach;
    }
}
