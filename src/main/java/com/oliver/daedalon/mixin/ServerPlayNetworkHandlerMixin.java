package com.oliver.daedalon.mixin;

import com.oliver.daedalon.block.TallDecorPlacement;
import com.oliver.daedalon.block.FinialBlock;
import com.oliver.daedalon.block.FinialSupportPlacement;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class ServerPlayNetworkHandlerMixin {
    @Shadow
    public ServerPlayer player;

    @WrapOperation(method = "handleUseItemOn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;canInteractWithBlock(Lnet/minecraft/core/BlockPos;D)Z"))
    private boolean daedalon$reachToVisiblePiece(ServerPlayer actor, BlockPos pos, double margin,
            Operation<Boolean> original, ServerboundUseItemOnPacket packet) {
        if (original.call(actor, pos, margin)) return true;
        Vec3 eye = actor.getEyePosition();
        Vec3 hit = packet.getHitResult().getLocation();
        double reach = actor.blockInteractionRange() + margin;
        return eye.distanceToSqr(hit) < reach * reach
                && TallDecorPlacement.hasVisibleRemoteSurface(actor, eye, Vec3.atCenterOf(pos), hit);
    }

    @Redirect(
            method = "handleUseItemOn",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/phys/Vec3;subtract(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;",
                    ordinal = 0
            )
    )
    private Vec3 daedalon$validateExtendedOutlineHit(Vec3 hit, Vec3 registeredBlockCenter,
                                                     ServerboundUseItemOnPacket packet) {
        Vec3 delta=TallDecorPlacement.serverValidationDelta(
                player.serverLevel(),
                hit,
                registeredBlockCenter
        );
        return player.getItemInHand(packet.getHand()).getItem() instanceof BlockItem item
                && item.getBlock() instanceof FinialBlock
                ? FinialSupportPlacement.serverValidationDelta(player.serverLevel(),hit,registeredBlockCenter,delta)
                : delta;
    }
}
