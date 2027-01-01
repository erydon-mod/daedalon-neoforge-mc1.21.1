package com.oliver.daedalon.mixin.compat.starlight;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.oliver.daedalon.block.MonopterosLightOcclusion;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class MonopterosLightStateMixin {
    @Dynamic("Added by Starlight")
    @ModifyReturnValue(method = "isConditionallyFullOpaque", at = @At("RETURN"), remap = false)
    private boolean daedalon$testDirectionalOpacity(boolean original) {
        return original || MonopterosLightOcclusion.canOcclude((BlockState) (Object) this);
    }

    @Dynamic("Added by Starlight")
    @ModifyReturnValue(method = "getOpacityIfCached", at = @At("RETURN"), remap = false)
    private int daedalon$keepDirectionalState(int original) {
        return original >= 0 && MonopterosLightOcclusion.canOcclude((BlockState) (Object) this) ? -1 : original;
    }
}
