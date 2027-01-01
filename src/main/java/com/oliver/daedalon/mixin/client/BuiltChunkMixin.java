package com.oliver.daedalon.mixin.client;

import com.oliver.daedalon.client.model.obj.MonopterosRenderBounds;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Vanilla/Indigo equivalent of the optional Sodium frustum correction. */
@Mixin(SectionRenderDispatcher.RenderSection.class)
abstract class BuiltChunkMixin {
    @Inject(method="getBoundingBox",at=@At("RETURN"),cancellable=true)
    private void daedalon$includePavilionRoof(CallbackInfoReturnable<AABB> callback) {
        AABB original=callback.getReturnValue();
        AABB extended=MonopterosRenderBounds.get(((int)original.minX)>>4,((int)original.minY)>>4,((int)original.minZ)>>4);
        if (extended!=null) callback.setReturnValue(extended);
    }
}
