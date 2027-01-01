package com.oliver.daedalon.mixin.client;

import com.oliver.daedalon.client.model.obj.MonopterosRenderBounds;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class WorldRendererMixin {
    @Inject(method="setLevel",at=@At("HEAD"))
    private void daedalon$resetPavilionBounds(ClientLevel world,CallbackInfo callback) {
        MonopterosRenderBounds.clear();
    }
}
