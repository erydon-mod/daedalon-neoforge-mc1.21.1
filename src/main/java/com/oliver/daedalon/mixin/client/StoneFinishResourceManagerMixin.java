package com.oliver.daedalon.mixin.client;

import com.oliver.daedalon.client.finish.DaedalonStoneFinishLabelsPack;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

/** Like ERYDON's label overlay, resolve names during language/resource loading. */
@Mixin(MultiPackResourceManager.class)
abstract class StoneFinishResourceManagerMixin {
    @ModifyVariable(method = "<init>", at = @At("HEAD"), argsOnly = true)
    private static List<PackResources> daedalon$stoneFinishLabels(List<PackResources> packs,
                                                               PackType type, List<PackResources> original) {
        return DaedalonStoneFinishLabelsPack.append(type, packs);
    }
}
