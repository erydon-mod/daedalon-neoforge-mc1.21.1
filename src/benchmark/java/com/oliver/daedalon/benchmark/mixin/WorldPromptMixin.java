package com.oliver.daedalon.benchmark.mixin;

import com.oliver.daedalon.benchmark.BenchmarkClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldOpenFlows.class)
abstract class WorldPromptMixin {
    @Inject(method = "askForBackup", at = @At("HEAD"), cancellable = true)
    private void acceptDisposableWorld(LevelStorageSource.LevelStorageAccess world, boolean customized,
                                       Runnable proceed, Runnable close, CallbackInfo callback) {
        if (!customized && BenchmarkClient.WORLD.equals(world.getLevelId())
                && BenchmarkClient.isDisposable(Minecraft.getInstance().gameDirectory.toPath())) {
            callback.cancel();
            proceed.run();
        }
    }
}
