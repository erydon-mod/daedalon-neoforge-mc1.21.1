package com.oliver.daedalon.mixin;

import com.oliver.daedalon.block.DecorOverhangs;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockGetter.class)
public interface FinialRaycastMixin {
    @WrapOperation(method="clip(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;",
            at=@At(value="INVOKE",target="Lnet/minecraft/world/level/BlockGetter;traverseBlocks(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Ljava/lang/Object;Ljava/util/function/BiFunction;Ljava/util/function/Function;)Ljava/lang/Object;"))
    private Object daedalon$withRayType(Vec3 start,Vec3 end,Object context,
                                       java.util.function.BiFunction<?,?,?> step,java.util.function.Function<?,?> miss,
                                       Operation<Object> original) {
        if (!com.oliver.daedalon.block.FinialRaycast.active((BlockGetter)this))
            return original.call(start,end,context,step,miss);
        var prior=DecorOverhangs.CURRENT_RAY.get();
        DecorOverhangs.CURRENT_RAY.set((ClipContext)context);
        try { return original.call(start,end,context,step,miss); }
        finally {
            if (prior==null) DecorOverhangs.CURRENT_RAY.remove();
            else DecorOverhangs.CURRENT_RAY.set(prior);
        }
    }
    @ModifyReturnValue(method="clipWithInteractionOverride",at=@At("RETURN"))
    default BlockHitResult daedalon$targetFittedFinial(BlockHitResult original,Vec3 start,Vec3 end,
                                                      BlockPos pos,VoxelShape shape,BlockState state) {
        return DecorOverhangs.closest((BlockGetter)this,start,end,pos,state,original,DecorOverhangs.CURRENT_RAY.get());
    }
}
