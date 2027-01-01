package com.oliver.daedalon.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.oliver.daedalon.block.LandingParticleSurface;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(LivingEntity.class)
abstract class LandingParticlesMixin {
    // The server knows the exact supporting cell. Clients only receive the
    // effect's state and a spread of positions above the struck surface.
    @ModifyArg(method = "checkFallDamage", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/particles/BlockParticleOption;<init>(Lnet/minecraft/core/particles/ParticleType;Lnet/minecraft/world/level/block/state/BlockState;)V"),
            index = 1, require = 1)
    private BlockState daedalon$landingSurface(BlockState state, @Local(argsOnly = true) BlockPos pos) {
        return LandingParticleSurface.resolve(((LivingEntity)(Object)this).level(), pos, state);
    }
}
