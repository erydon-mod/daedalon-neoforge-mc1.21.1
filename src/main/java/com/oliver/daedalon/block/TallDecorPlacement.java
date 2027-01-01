package com.oliver.daedalon.block;

import com.oliver.daedalon.Daedalon;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;

/**
 * Places any block item above the complete outline of a tall Daedalon model.
 *
 * <p>Minecraft normally rejects a packet whose hit position is more than one
 * block from the centre of its registered block position. Tall OBJ outlines
 * legitimately extend beyond that range, so the server-side packet check also
 * uses this class to validate hits against the real outline before normalising
 * that one distance measurement.</p>
 */
public final class TallDecorPlacement {
    private static final double HEIGHT_EPSILON = 1.0E-7D;
    private static final double HIT_EPSILON = 1.0E-4D;
    private static final int HORIZONTAL_SEARCH_RADIUS = 3;
    private static final int VERTICAL_SEARCH_DEPTH = 8;

    private TallDecorPlacement() {
    }

    /** A direct hit uses the model as a support. A placement aimed into a helper may occupy its cell. */
    public static boolean placingIntoHelper(BlockPlaceContext context) {
        // Automatic contexts target an exact cell and compute canReplaceExisting by calling canReplace again.
        return context instanceof DirectionalPlaceContext || !context.replacingClickedOnBlock();
    }

    public static BlockPlaceContext redirect(BlockPlaceContext context) {
        if (context.getClickedFace() != Direction.UP) {
            return context;
        }

        Support support = findTallSupport(context);
        if (support == null) {
            return context;
        }

        BlockPos targetPos = support.pos().above(placementRise(support.maximumY()));
        Vec3 originalHit = context.getClickLocation();
        BlockHitResult elevatedHit = new BlockHitResult(
                new Vec3(
                        originalHit.x,
                        support.pos().getY() + support.maximumY(),
                        originalHit.z
                ),
                Direction.UP,
                targetPos.below(),
                false
        );
        return new ElevatedPlacementContext(context, elevatedHit);
    }

    public static Vec3 serverValidationDelta(BlockGetter world,
                                              Vec3 hit,
                                              Vec3 registeredBlockCenter) {
        Vec3 vanillaDelta = hit.subtract(registeredBlockCenter);
        BlockPos registeredPos = BlockPos.containing(registeredBlockCenter);
        BlockState state = world.getBlockState(registeredPos);
        if (!Daedalon.MOD_ID.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace())) {
            return vanillaDelta;
        }

        VoxelShape outline = state.getShape(world, registeredPos, CollisionContext.empty());
        boolean validHit = !outline.isEmpty() && containsHit(outline, registeredPos, hit)
                || assemblySurfaceAt(world,registeredPos,state,hit);
        if (!validHit) {
            return vanillaDelta;
        }

        return clampForVanillaPacketCheck(vanillaDelta);
    }

    private static boolean assemblySurfaceAt(BlockGetter world,BlockPos owner,BlockState state,Vec3 hit) {
        if (!DecorAssemblyShapes.isAssembly(state)) return false;
        var bounds=DecorAssemblyShapes.bounds(world,owner,state).move(owner).inflate(HIT_EPSILON);
        if (!bounds.contains(hit)) return false;
        // A face on the integer plane belongs to either adjacent cell, whichever actually has geometry.
        var lower=BlockPos.containing(hit.x-HIT_EPSILON,hit.y-HIT_EPSILON,hit.z-HIT_EPSILON);
        var upper=BlockPos.containing(hit.x+HIT_EPSILON,hit.y+HIT_EPSILON,hit.z+HIT_EPSILON);
        for (var cell:BlockPos.betweenClosed(lower,upper)) {
            var local=cell.subtract(owner);
            var piece=DecorAssemblyShapes.part(world,owner,state,local.getX(),local.getY(),local.getZ(),true);
            if (!piece.isEmpty() && containsHit(piece,cell,hit)) return true;
        }
        return false;
    }

    /** Check long, remote assembly hits against the same nearest surface the player can actually see. */
    public static boolean hasVisibleRemoteSurface(net.minecraft.server.level.ServerPlayer player,Vec3 eye,
                                                  Vec3 centre,Vec3 hit) {
        double centreDistance=eye.distanceToSqr(centre);
        var world=player.serverLevel();
        var pos=BlockPos.containing(centre);
        var state=world.getBlockState(pos);
        if (!DecorOverhangs.candidate(state) || eye.distanceToSqr(hit)>=centreDistance) return false;
        var end=hit.add(hit.subtract(eye).normalize().scale(.001));
        var visible=world.clip(new net.minecraft.world.level.ClipContext(eye,end,
                net.minecraft.world.level.ClipContext.Block.OUTLINE,net.minecraft.world.level.ClipContext.Fluid.NONE,player));
        return visible.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK && visible.getBlockPos().equals(pos)
                && visible.getLocation().distanceToSqr(hit)<1e-5;
    }

    /**
     * Measures mining reach to the nearest point of an extended Daedalon model,
     * rather than to the centre of the one block that registers that model.
     */
    public static double serverBreakingDistanceSquared(BlockGetter world,
                                                       Vec3 eye,
                                                       Vec3 registeredBlockCenter, double reach) {
        double vanillaDistance = eye.distanceToSqr(registeredBlockCenter);
        BlockPos registeredPos = BlockPos.containing(registeredBlockCenter);
        BlockState state = world.getBlockState(registeredPos);
        if (!Daedalon.MOD_ID.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace())) {
            return vanillaDistance;
        }

        VoxelShape outline = state.getShape(world, registeredPos, CollisionContext.empty());
        if (vanillaDistance >= reach * reach
                && DecorAssemblyShapes.isAssembly(state)) {
            var bounds=DecorAssemblyShapes.bounds(world,registeredPos,state);
            if (!bounds.move(registeredPos).inflate(reach).contains(eye))
                return vanillaDistance;
            double shortest=vanillaDistance;
            for (int y=(int)Math.floor(bounds.minY);y<(int)Math.ceil(bounds.maxY);y++)
                for (int x=(int)Math.floor(bounds.minX);x<(int)Math.ceil(bounds.maxX);x++)
                    for (int z=(int)Math.floor(bounds.minZ);z<(int)Math.ceil(bounds.maxZ);z++) {
                        var piece=DecorAssemblyShapes.part(world,registeredPos,state,x,y,z,true);
                        if (piece.isEmpty()) continue;
                        var cell=Vec3.atLowerCornerOf(registeredPos.offset(x,y,z));
                        var closest=piece.closestPointTo(eye.subtract(cell));
                        if (closest.isPresent()) shortest=Math.min(shortest,closest.get().add(cell).distanceToSqr(eye));
                    }
            return shortest;
        }
        if (outline.isEmpty()) {
            return vanillaDistance;
        }
        Vec3 localEye = eye.subtract(
                registeredPos.getX(),
                registeredPos.getY(),
                registeredPos.getZ()
        );
        return outline.closestPointTo(localEye)
                .map(closest -> closest.add(
                        registeredPos.getX(),
                        registeredPos.getY(),
                        registeredPos.getZ()
                ))
                .map(eye::distanceToSqr)
                .orElse(vanillaDistance);
    }

    private static Support findTallSupport(BlockPlaceContext context) {
        Vec3 hit = context.getClickLocation();
        BlockPos placementPos = context.getClickedPos();
        int anchorX = (int) Math.floor(hit.x);
        int anchorZ = (int) Math.floor(hit.z);
        int startY = Math.max(placementPos.getY(), (int) Math.floor(hit.y));
        Support best = null;
        double bestTopDistance = Double.POSITIVE_INFINITY;
        double bestHorizontalDistance = Double.POSITIVE_INFINITY;

        for (int y = startY; y >= startY - VERTICAL_SEARCH_DEPTH; y--) {
            for (int x = anchorX - HORIZONTAL_SEARCH_RADIUS;
                 x <= anchorX + HORIZONTAL_SEARCH_RADIUS;
                 x++) {
                for (int z = anchorZ - HORIZONTAL_SEARCH_RADIUS;
                     z <= anchorZ + HORIZONTAL_SEARCH_RADIUS;
                     z++) {
                    BlockPos candidatePos = new BlockPos(x, y, z);
                    BlockState candidateState = context.getLevel().getBlockState(candidatePos);
                    if (!Daedalon.MOD_ID.equals(
                            BuiltInRegistries.BLOCK.getKey(candidateState.getBlock()).getNamespace()
                    )) {
                        continue;
                    }

                    VoxelShape outline = candidateState.getShape(
                            context.getLevel(),
                            candidatePos,
                            CollisionContext.empty()
                    );
                    if (outline.isEmpty()) {
                        continue;
                    }
                    double maximumY = outline.max(Direction.Axis.Y);
                    if (placementRise(maximumY) <= 1
                            || !containsHorizontalHit(outline, candidatePos, hit)) {
                        continue;
                    }

                    double worldTop = candidatePos.getY() + maximumY;
                    if (worldTop + HIT_EPSILON < hit.y) {
                        continue;
                    }
                    double topDistance = Math.abs(worldTop - hit.y);
                    double horizontalDistance = squaredHorizontalDistance(candidatePos, hit);
                    if (topDistance < bestTopDistance - HIT_EPSILON
                            || (Math.abs(topDistance - bestTopDistance) <= HIT_EPSILON
                            && horizontalDistance < bestHorizontalDistance)) {
                        best = new Support(candidatePos, maximumY);
                        bestTopDistance = topDistance;
                        bestHorizontalDistance = horizontalDistance;
                    }
                }
            }
        }
        return best;
    }

    private static boolean containsHorizontalHit(VoxelShape outline, BlockPos pos, Vec3 hit) {
        double localX = hit.x - pos.getX();
        double localZ = hit.z - pos.getZ();
        return contains(
                localX,
                outline.min(Direction.Axis.X),
                outline.max(Direction.Axis.X)
        ) && contains(
                localZ,
                outline.min(Direction.Axis.Z),
                outline.max(Direction.Axis.Z)
        );
    }

    static boolean containsHit(VoxelShape outline, BlockPos pos, Vec3 hit) {
        double localX = hit.x - pos.getX();
        double localY = hit.y - pos.getY();
        double localZ = hit.z - pos.getZ();
        boolean[] contained = {false};
        outline.forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) -> {
            if (!contained[0]
                    && contains(localX, minX, maxX)
                    && contains(localY, minY, maxY)
                    && contains(localZ, minZ, maxZ)) {
                contained[0] = true;
            }
        });
        return contained[0];
    }

    static boolean contains(double value, double minimum, double maximum) {
        return value >= minimum - HIT_EPSILON && value <= maximum + HIT_EPSILON;
    }

    static double clampForVanillaPacketCheck(double value) {
        return Math.max(-1.0D, Math.min(1.0D, value));
    }

    static Vec3 clampForVanillaPacketCheck(Vec3 delta) {
        return new Vec3(
                clampForVanillaPacketCheck(delta.x),
                clampForVanillaPacketCheck(delta.y),
                clampForVanillaPacketCheck(delta.z)
        );
    }

    private static double squaredHorizontalDistance(BlockPos pos, Vec3 hit) {
        double deltaX = pos.getX() + 0.5D - hit.x;
        double deltaZ = pos.getZ() + 0.5D - hit.z;
        return deltaX * deltaX + deltaZ * deltaZ;
    }

    static int placementRise(double maximumY) {
        if (!Double.isFinite(maximumY) || maximumY <= 0.0D) {
            return 1;
        }
        return Math.max(1, (int) Math.ceil(maximumY - HEIGHT_EPSILON));
    }

    private record Support(BlockPos pos, double maximumY) {
    }

    private static final class ElevatedPlacementContext extends BlockPlaceContext {
        private ElevatedPlacementContext(BlockPlaceContext original, BlockHitResult hit) {
            super(
                    original.getLevel(),
                    original.getPlayer(),
                    original.getHand(),
                    original.getItemInHand(),
                    hit
            );
            // The virtual support cell can be air because a tall OBJ is still
            // represented by one registered block. Preserve normal top-click
            // placement directions while using the elevated placementPos.
            this.replaceClicked = false;
        }
    }
}
