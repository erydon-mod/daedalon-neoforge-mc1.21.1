package com.oliver.daedalon.mixin.compat.lithium;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.oliver.daedalon.block.DecorOverhangs;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import java.util.ArrayList;
import java.util.List;

@Pseudo
@Mixin(targets="net.caffeinemc.mods.lithium.common.entity.LithiumEntityCollisions",remap=false)
abstract class DecorCollisionsMixin {
    @ModifyReturnValue(method="getBlockCollisions",at=@At("RETURN"),remap=false)
    private static List<VoxelShape> daedalon$movement(List<VoxelShape> original,Level world,Entity entity,AABB box) {
        var extra=DecorOverhangs.collisions(world,box,entity==null?CollisionContext.empty():CollisionContext.of(entity),false);
        if (extra.isEmpty()) return original;
        var result=new ArrayList<>(original);
        for (var hit:extra) result.add(hit.shape());
        return result;
    }

    @ModifyReturnValue(method="doesBoxCollideWithBlocks",at=@At("RETURN"),remap=false)
    private static boolean daedalon$intersects(boolean original,Level world,Entity entity,AABB box) {
        return original || !DecorOverhangs.collisions(world,box,entity==null?CollisionContext.empty():CollisionContext.of(entity),false).isEmpty();
    }
}
