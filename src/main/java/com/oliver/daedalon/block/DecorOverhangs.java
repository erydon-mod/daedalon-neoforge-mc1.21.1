package com.oliver.daedalon.block;

import com.oliver.daedalon.glaux.GlauxBlock;
import com.oliver.daedalon.mixin.DecorRaycastContext;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/** Shares the sparse overhang lookup between Minecraft's ordered voxel ray and entity broadphase. */
public final class DecorOverhangs {
    public static final ThreadLocal<ClipContext> CURRENT_RAY = new ThreadLocal<>();
    private static final double EPSILON=1e-7;
    private DecorOverhangs() {}

    public static boolean candidate(BlockState state) {
        var b=state.getBlock();
        return b instanceof BenchBlock || b instanceof TwoSizeDecorBlock || b instanceof StatueBlock
                || b instanceof PlinthBlock || b instanceof UrnBlock || b instanceof PanelBlock || b instanceof CorbelBlock
                || b instanceof FixedDecorBlock || b instanceof FacingDecorBlock || b instanceof FriezeBlock
                || b instanceof GlauxBlock || b instanceof LanternChainBlock || DecorAssemblyShapes.isAssembly(state);
    }

    // Chunk-load callbacks run before the chunk is available to world lookups.
    // Index the decoration's own geometry in local coordinates, including both shapes.
    static AABB bounds(BlockState state) {
        AABB box;
        var block = state.getBlock();
        if (DecorAssemblyShapes.isAssembly(state)) box=DecorAssemblyShapes.bounds(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, state);
        else if (block instanceof FriezeBlock) box=new AABB(-EPSILON,0,-EPSILON,1+EPSILON,1,1+EPSILON);
        else {
            var outline = state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty());
            var collision = ((com.oliver.daedalon.mixin.AuthoredCollisionAccessor) block).daedalon$authoredCollision(state, EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty());
            if (outline.isEmpty() && collision.isEmpty()) return null;
            box=outline.isEmpty() ? collision.bounds() : outline.bounds();
            if (outline!=collision && !collision.isEmpty()) box=box.minmax(collision.bounds());
        }
        return box!=null && (box.minX<0 || box.minY<0 || box.minZ<0 || box.maxX>1 || box.maxY>1 || box.maxZ>1) ? box : null;
    }

    static boolean contains(BlockPos cell,Vec3 p) {
        return p.x>=cell.getX()-EPSILON && p.x<=cell.getX()+1+EPSILON
                && p.y>=cell.getY()-EPSILON && p.y<=cell.getY()+1+EPSILON
                && p.z>=cell.getZ()-EPSILON && p.z<=cell.getZ()+1+EPSILON;
    }

    public static BlockHitResult closest(BlockGetter world,Vec3 start,Vec3 end,BlockPos cell,
                                         BlockState current,BlockHitResult vanilla,ClipContext context) {
        if (!(world instanceof FinialRaycast.IndexedWorld))
            return LanternRaycast.closest(world,start,end,cell,current,vanilla);
        var type=context==null ? null : ((DecorRaycastContext)context).daedalon$type();
        if (type!=null && type!=ClipContext.Block.OUTLINE && type!=ClipContext.Block.COLLIDER) return vanilla;
        // A hit in a future DDA cell must wait until any intervening opaque block or fluid has been tested.
        BlockHitResult best=vanilla;
        if (context!=null && best!=null && !contains(cell,best.getLocation()) && (candidate(current) || current.getBlock() instanceof LanternPartBlock))
            best=null;
        return closestOwner(world,start,end,cell,current,best,context,FinialRaycast.owners(world,cell.asLong()),type);
    }

    static BlockHitResult closestOwner(BlockGetter world, Vec3 start, Vec3 end, BlockPos cell,
                                       BlockState current, BlockHitResult best, ClipContext context,
                                       long[] owners, ClipContext.Block traversal) {
        for (long key:owners) {
            var owner=BlockPos.of(key);
            var state=world.getBlockState(owner);
            if (!candidate(state)) continue;
            boolean assembly=DecorAssemblyShapes.isAssembly(state);
            if (assembly && DecorAssemblyShapes.isOwnedHelper(current,cell,owner,state)) continue;
            VoxelShape shape;
            BlockPos origin;
            if (assembly) {
                origin=cell;
                shape=DecorAssemblyShapes.part(world,owner,state,cell.getX()-owner.getX(),cell.getY()-owner.getY(),
                        cell.getZ()-owner.getZ(),traversal!=ClipContext.Block.COLLIDER);
            } else {
                origin=owner;
                shape=context==null ? state.getShape(world,owner) : context.getBlockShape(state,world,owner);
            }
            if (shape.isEmpty()) continue;
            var hit=shape.clip(start,end,origin);
            // Direct shape queries have no traversal. Ordered rays must hit the current cell.
            if (hit==null || traversal!=null && !contains(cell,hit.getLocation())) continue;
            // Exact ties retain the actual resident block. Remaining owners are sorted by their stable coordinates.
            if (best!=null && hit.getLocation().distanceToSqr(start)>=best.getLocation().distanceToSqr(start)) continue;
            BlockPos target=target(world,state,owner,cell);
            best=assembly ? new PartHit(hit,target,owner,cell.immutable()) : hit;
        }
        return best;
    }

    private static BlockPos target(BlockGetter world,BlockState state,BlockPos owner,BlockPos cell) {
        if ((state.getBlock() instanceof LanternBlock || state.getBlock() instanceof GlauxBlock) && cell.getY()!=owner.getY()) {
            var part=owner.atY(cell.getY());
            if (DecorAssemblyShapes.isOwnedHelper(world.getBlockState(part),part,owner,state)) return part;
        }
        return owner;
    }

    /** The normal owner is used for interaction; the highlight uses the actual struck piece and live geometry. */
    public static final class PartHit extends BlockHitResult {
        private final BlockPos owner, cell;
        private PartHit(BlockHitResult hit,BlockPos target,BlockPos owner,BlockPos cell) {
            super(hit.getLocation(),hit.getDirection(),target,hit.isInside());
            this.owner=owner;
            this.cell=cell;
        }
        public VoxelShape outline(BlockGetter world) {
            return outline(world, UnaryOperator.identity());
        }

        /** Allows the renderer to cache the cell-local shape before translating it to the hit target. */
        public VoxelShape outline(BlockGetter world, UnaryOperator<VoxelShape> displayShape) {
            var state=world.getBlockState(owner);
            if (!DecorAssemblyShapes.isAssembly(state)) return Shapes.empty();
            BlockPos offset=cell.subtract(owner);
            var shape=DecorAssemblyShapes.part(world,owner,state,offset.getX(),offset.getY(),offset.getZ(),true);
            BlockPos relative=cell.subtract(getBlockPos());
            return displayShape.apply(shape).move(relative.getX(),relative.getY(),relative.getZ());
        }
    }

    public record Collision(BlockPos owner,VoxelShape shape) {}

    public static List<Collision> collisions(BlockGetter world,AABB box,CollisionContext context,boolean suffocation) {
        var cells=FinialRaycast.intersecting(world,box);
        if (cells.isEmpty()) return List.of();
        var query=Shapes.create(box);
        var hits=new ArrayList<Collision>();
        var visited=new LongOpenHashSet();
        for (var entry:cells) {
            var cell=BlockPos.of(entry.pos());
            var current=world instanceof Level real && !real.hasChunkAt(cell)
                    ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : world.getBlockState(cell);
            for (long key:entry.owners()) {
                var owner=BlockPos.of(key);
                var state=world.getBlockState(owner);
                if (!candidate(state) || suffocation && !state.isSuffocating(world,owner)) continue;
                VoxelShape shape;
                BlockPos origin;
                if (DecorAssemblyShapes.isAssembly(state)) {
                    if (DecorAssemblyShapes.isOwnedHelper(current,cell,owner,state)) continue;
                    origin=cell;
                    shape=DecorAssemblyShapes.part(world,owner,state,cell.getX()-owner.getX(),cell.getY()-owner.getY(),
                            cell.getZ()-owner.getZ(),false);
                } else {
                    if (!visited.add(key)) continue;
                    if (box.intersects(owner.getX(),owner.getY(),owner.getZ(),owner.getX()+1,owner.getY()+1,owner.getZ()+1))
                        continue; // Both native sweepers always visit a resident cell intersected by the query.
                    origin=owner;
                    shape=state.getCollisionShape(world,owner,context);
                }
                if (shape.isEmpty()) continue;
                var absolute=shape.move(origin.getX(),origin.getY(),origin.getZ());
                if (Shapes.joinIsNotEmpty(query,absolute,BooleanOp.AND)) hits.add(new Collision(target(world,state,owner,cell),absolute));
            }
        }
        return hits;
    }
}
