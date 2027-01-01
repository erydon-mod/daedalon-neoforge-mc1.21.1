package com.oliver.daedalon.mixin.client.axiom;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.oliver.daedalon.Daedalon;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Items;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.moulberry.axiom.editor.EditorUI", remap = false)
abstract class EditorBlockPickMixin {
    @WrapOperation(method = {"handleBasicInputs", "drawOverlayInternal"}, at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;", remap = true))
    private static BlockState daedalon$plainEditorPick(ClientLevel world, BlockPos pos, Operation<BlockState> original) {
        BlockState state = original.call(world, pos);
        if (!Daedalon.MOD_ID.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace())) return state;
        if (state.getBlock().asItem() == Items.AIR) {
            // Hidden footprint cells expose their owner through normal block picking.
            var picked = state.getBlock().getCloneItemStack(world, pos, state);
            if (picked.getItem() instanceof BlockItem item) return item.getBlock().defaultBlockState();
            return state;
        }
        return state.getBlock().defaultBlockState();
    }
}
