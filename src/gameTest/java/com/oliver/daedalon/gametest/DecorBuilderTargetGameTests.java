package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.DecorBuilderTarget;
import com.oliver.daedalon.block.DecorOverhangs;
import com.oliver.daedalon.block.FinialBlock;
import com.oliver.daedalon.block.FinialRaycast;
import com.oliver.daedalon.block.SizedDecorBlock;
import com.oliver.daedalon.block.UrnBlock;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;

import java.util.Collections;
import java.util.IdentityHashMap;

public final class DecorBuilderTargetGameTests {
    private static final BlockPos OWNER = new BlockPos(-1, 72, 15);

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void shiftedOwnerCannotSelectThroughStoneOrLeaveAPhantomTarget(GameTestHelper context) {
        var world = context.getLevel();
        var owner = context.absolutePos(new BlockPos(3, 33, 3));
        var urn = BuiltInRegistries.BLOCK.stream().filter(UrnBlock.class::isInstance)
                .map(block -> block.defaultBlockState().setValue(UrnBlock.SIZE, UrnBlock.UrnSize.SMALL)
                        .setValue(UrnBlock.FACING, Direction.EAST).setValue(UrnBlock.OFFSET, true))
                .filter(state -> state.getShape(world, owner).min(Direction.Axis.X) > 1)
                .findFirst().orElseThrow();
        var shape = urn.getShape(world, owner);
        var aim = Vec3.atLowerCornerOf(owner).add(shape.toAabbs().get(0).getCenter());
        var start = aim.add(-4, 0, 0);
        var east = new Vec3(1, 0, 0);
        var projected = shape.clip(start, aim, owner);
        context.assertTrue(projected != null, "Expected a projected urn outline");
        world.setBlockAndUpdate(owner, urn);
        try {
            world.setBlockAndUpdate(owner.east(), Blocks.STONE.defaultBlockState());
            var blocked = DecorBuilderTarget.resolve(world, start, east, projected);
            context.assertTrue(blocked.getBlockPos().equals(owner.east()), "Picked the urn through a solid face");
            world.removeBlock(owner.east(), false);
            var above = aim.add(0, 4, 0);
            var down = new Vec3(0, -1, 0);
            var miss = BlockHitResult.miss(aim, Direction.DOWN, BlockPos.containing(aim));
            var exposed = DecorBuilderTarget.resolve(world, above, down, miss);
            context.assertTrue(exposed.getBlockPos().equals(owner), "Missed exposed urn");
            var tied = exposed.withPosition(owner.east());
            context.assertTrue(DecorBuilderTarget.resolve(world, above, down, tied) == tied, "Replaced a tied resident");
            world.removeBlock(owner, false);
            context.assertTrue(DecorBuilderTarget.resolve(world, above, down, miss) == miss, "Removed urn still selectable");
        } finally {
            world.removeBlock(owner.east(), false);
            world.removeBlock(owner, false);
        }
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void everyOffsetPoseCanBeTargetedFromOutsideItsOwnerCell(GameTestHelper context) {
        var view = new SingleOwnerView();
        var models = Collections.newSetFromMap(new IdentityHashMap<VoxelShape, Boolean>());
        int blocks = 0, poses = 0, overhangs = 0;
        for (var block : BuiltInRegistries.BLOCK) {
            if (!BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals("daedalon")) continue;
            if (block.getStateDefinition().getProperty("offset") == null && !(block instanceof FinialBlock)) continue;
            blocks++;
            var base = block.defaultBlockState();
            context.assertTrue(DecorOverhangs.candidate(base), "Missing offset block in the index: " + base);
            // Finishes of the same design share the same cached shapes and poses.
            if (!models.add(base.getShape(view, OWNER))) continue;
            for (var state : block.getStateDefinition().getPossibleStates()) {
                view.set(state);
                var shape = block instanceof SizedDecorBlock ? SizedDecorBlock.fullShape(state)
                        : state.getShape(view, OWNER);
                if (checkTarget(view, shape)) overhangs++;
                poses++;
            }
        }
        context.assertTrue(overhangs > 0 && poses > overhangs, "Expected overhanging and in-cell poses");
        System.out.printf("DAEDALON_BUILDER_TARGETS blocks=%d models=%d poses=%d overhangs=%d%n",
                blocks, models.size(), poses, overhangs);
        context.succeed();
    }

    private static boolean checkTarget(SingleOwnerView view, VoxelShape shape) {
        var boxes = shape.toAabbs();
        Vec3 aim = boxes.get(0).getCenter();
        Direction direction = Direction.DOWN;
        boolean outside = false;
        // Aim parallel to the owner's face through a real protruding box. The ray
        // never enters the owner's cell, so a cell-only picker would miss it.
        search:
        for (var axis : new Direction.Axis[]{Direction.Axis.X, Direction.Axis.Z, Direction.Axis.Y}) {
            for (var box : boxes) {
                double min = box.min(axis), max = box.max(axis);
                if (min < -1e-6) max = Math.min(max, 0);
                else if (max > 1 + 1e-6) min = Math.max(min, 1);
                else continue;
                aim = box.getCenter().with(axis, (min + max) / 2);
                if (axis == Direction.Axis.Y) direction = Direction.EAST;
                outside = true;
                break search;
            }
        }
        Vec3 ray = Vec3.atLowerCornerOf(direction.getNormal());
        Vec3 start = Vec3.atLowerCornerOf(OWNER).add(aim).subtract(ray.scale(8));
        Vec3 end = start.add(ray.scale(64));
        var expected = shape.clip(start, end, OWNER);
        if (expected == null) throw new AssertionError("Fixture missed occupied geometry: " + view.state);
        var original = outside ? BlockHitResult.miss(end, direction, BlockPos.containing(end)) : expected;
        var hit = DecorBuilderTarget.resolve(view, start, ray, original);
        if (hit.getType() != HitResult.Type.BLOCK || !hit.getBlockPos().equals(OWNER)
                || hit.getLocation().distanceToSqr(expected.getLocation()) > 1e-10) {
            throw new AssertionError("Wrong Builder target for " + view.state + " from " + start
                    + " toward " + direction + ", expected " + expected + ", got " + hit);
        }
        return outside;
    }

    /** The owner can change pose at a chunk boundary without placing helpers in the surrounding air. */
    private static final class SingleOwnerView implements BlockGetter, FinialRaycast.IndexedWorld {
        private FinialRaycast.Index index = new FinialRaycast.Index();
        private BlockState state = Blocks.AIR.defaultBlockState();

        void set(BlockState next) {
            state = next;
            FinialRaycast.update(this, OWNER, state);
        }

        @Override public FinialRaycast.Index daedalon$index(boolean create) { return index; }
        @Override public void daedalon$clearIndex() { index = new FinialRaycast.Index(); }
        @Override public BlockState getBlockState(BlockPos pos) { return OWNER.equals(pos) ? state : Blocks.AIR.defaultBlockState(); }
        @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
        @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        @Override public int getHeight() { return 384; }
        @Override public int getMinBuildHeight() { return -64; }
    }
}
