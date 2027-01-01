package com.oliver.daedalon.block;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.chunk.LevelChunk;
import java.util.concurrent.ConcurrentHashMap;

/** One adjacent support read per shape/bake; no saved offsets or per-quad queries. */
public final class LanternSupport {
    private record Key(BlockState support,Direction face) {}
    private static final ConcurrentHashMap<Key,Vec3> OFFSETS=new ConcurrentHashMap<>();
    private LanternSupport() {}
    public static Vec3 offset(BlockGetter world,BlockPos owner,BlockState state) {
        if(world==null || state.getValue(LanternBlock.MOUNT)!=LanternBlock.Mount.WALL) return Vec3.ZERO;
        Direction face=state.getValue(LanternBlock.FACING);
        BlockPos support=owner.relative(face.getOpposite());BlockState found=loadedState(world,support);
        String type=found.getBlock().getClass().getSimpleName();
        if(!type.equals("LayerVerticalBlock") && !type.equals("LayerVerticalTranslucentBlock")) return Vec3.ZERO;
        return OFFSETS.computeIfAbsent(new Key(found,face),ignored->{
            var boxes=found.getCollisionShape(world,support,CollisionContext.empty()).toAabbs();
            return boxes.size()==1?offset(boxes.get(0),face):Vec3.ZERO;
        });
    }
    /** Shape queries may run on lighting workers; never create or await chunks. */
    static BlockState loadedState(BlockGetter world,BlockPos pos) {
        if(world==null) return Blocks.VOID_AIR.defaultBlockState();
        if(world instanceof ServerLevel serverWorld) {
            if(!serverWorld.getServer().isSameThread()) return Blocks.VOID_AIR.defaultBlockState();
            // This get-now API returns null off the server thread and for any
            // chunk whose FULL future has not completed. World#getBlockState
            // instead schedules a synchronous chunk request from workers.
            LevelChunk chunk=serverWorld.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
            return chunk==null?Blocks.VOID_AIR.defaultBlockState():chunk.getBlockState(pos);
        }
        return world.getBlockState(pos);
    }
    /** Offset from the adjacent owner boundary to the actual clicked cuboid face. */
    public static Vec3 offset(AABB support,Direction face) {
        double x=(support.minX+support.maxX)/2-.5,y=(support.minY+support.maxY)/2-.5,z=(support.minZ+support.maxZ)/2-.5;
        return switch(face) {
            case SOUTH->new Vec3(x,y,support.maxZ-1);
            case NORTH->new Vec3(x,y,support.minZ);
            case EAST->new Vec3(support.maxX-1,y,z);
            case WEST->new Vec3(support.minX,y,z);
            default->Vec3.ZERO;
        };
    }
}
