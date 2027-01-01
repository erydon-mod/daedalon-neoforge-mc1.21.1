package com.oliver.daedalon.mixin.client;

import com.oliver.daedalon.client.DaedalonPropertyPickGesture;
import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
abstract class PropertyPickKeyboardMixin {
    @Inject(method = "keyPress", at = @At("HEAD"))
    private void daedalon$copyConfiguredBlock(long window, int key, int scanCode, int action, int modifiers, CallbackInfo ci) {
        DaedalonPropertyPickGesture.key(window, key, action, modifiers);
    }
}
