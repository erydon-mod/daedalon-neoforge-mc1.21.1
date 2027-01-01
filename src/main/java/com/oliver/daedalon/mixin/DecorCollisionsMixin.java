package com.oliver.daedalon.mixin;

import com.oliver.daedalon.block.DecorOverhangs;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.level.CollisionGetter;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Iterator;
import java.util.function.BiFunction;

@Mixin(BlockCollisions.class)
abstract class DecorCollisionsMixin<T> {
    @Shadow @Final private CollisionGetter collisionGetter;
    @Shadow @Final private AABB box;
    @Shadow @Final private CollisionContext context;
    @Shadow @Final private boolean onlySuffocatingBlocks;
    @Shadow @Final private BiFunction<BlockPos.MutableBlockPos,VoxelShape,T> resultProvider;
    @Shadow @Final private BlockPos.MutableBlockPos pos;
    @Unique private Iterator<DecorOverhangs.Collision> daedalon$extra;

    @Inject(method="computeNext",at=@At("HEAD"),cancellable=true)
    private void daedalon$protrusions(CallbackInfoReturnable<T> ci) {
        if (daedalon$extra==null) daedalon$extra=DecorOverhangs.collisions(collisionGetter,box,context,onlySuffocatingBlocks).iterator();
        if (daedalon$extra.hasNext()) {
            var hit=daedalon$extra.next();
            ci.setReturnValue(resultProvider.apply(pos.set(hit.owner()),hit.shape()));
        }
    }
}
