package com.oliver.daedalon.block;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;

/** Thin supports and their adjacent owner cells share accurate lantern targeting. */
public final class LanternRaycast {
    private LanternRaycast() {}
    public static BlockHitResult closest(BlockGetter world,Vec3 start,Vec3 end,BlockPos cell,BlockState cellState,BlockHitResult best) {
        // Vanilla tests an owner's shape against the entire ray. A translated
        // hit in a later DDA cell must not skip an opaque cell in between.
        if(best!=null && best.getBlockPos().equals(cell) && !contains(cell,best.getLocation())
                && wallPart(world,cell,cellState)) best=null;
        // Detached previews have no chunk index. Search just the bounded wall-lantern footprint.
        for(int dx=-1;dx<=1;dx++) for(int dy=-1;dy<=1;dy++) for(int dz=-1;dz<=1;dz++) {
            BlockPos anchor=cell.offset(dx,dy,dz);
            BlockState owner=world.getBlockState(anchor);
            if(!(owner.getBlock() instanceof LanternBlock) || owner.getValue(LanternBlock.MOUNT)!=LanternBlock.Mount.WALL) continue;
            var shape=DecorAssemblyShapes.part(world,anchor,owner,-dx,-dy,-dz,true);
            if(shape.isEmpty()) continue;
            var hit=shape.clip(start,end,cell);
            if(hit!=null && contains(cell,hit.getLocation()) && (best==null || hit.getLocation().distanceToSqr(start)<best.getLocation().distanceToSqr(start))) {
                BlockPos helper=anchor.atY(cell.getY());
                best=hit.withPosition(DecorAssemblyShapes.isOwnedHelper(world.getBlockState(helper),helper,anchor,owner)?helper:anchor);
            }
        }
        return best;
    }
    private static boolean wallPart(BlockGetter world,BlockPos pos,BlockState state) {
        if(state.getBlock() instanceof LanternBlock) return state.getValue(LanternBlock.MOUNT)==LanternBlock.Mount.WALL;
        if(!(state.getBlock() instanceof LanternPartBlock)) return false;
        BlockPos anchor=LanternPartBlock.resolveAnchorPos(world,pos,state);
        return anchor!=null && world.getBlockState(anchor).getValue(LanternBlock.MOUNT)==LanternBlock.Mount.WALL;
    }
    private static boolean contains(BlockPos cell,Vec3 point) {
        double epsilon=1e-7;
        return point.x>=cell.getX()-epsilon && point.x<=cell.getX()+1+epsilon
                && point.y>=cell.getY()-epsilon && point.y<=cell.getY()+1+epsilon
                && point.z>=cell.getZ()-epsilon && point.z<=cell.getZ()+1+epsilon;
    }
}
