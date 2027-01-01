package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.HedraBlock;
import com.oliver.daedalon.block.HedraOrientation;
import com.oliver.daedalon.item.DaedalonDebugProperties;
import com.oliver.daedalon.registry.DecorMaterial;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.Items;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.GameType;

public final class HedraGameTests {
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void widthsFacingsAndDebugStickUseOnlyTheOwnerBlock(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(3, 2, 3));
        ServerPlayer player = context.makeMockServerPlayerInLevel();
        world.getServer().getPlayerList().getOps().add(new ServerOpListEntry(player.getGameProfile(), 4, false));
        player.setGameMode(GameType.CREATIVE);
        ItemStack stick = Items.DEBUG_STICK.getDefaultInstance();
        player.setItemInHand(InteractionHand.MAIN_HAND, stick);
        VoxelShape[][] shared = new VoxelShape[3][4];
        VoxelShape[][] sharedOutlines = new VoxelShape[3][4];
        Direction[] facings = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
        for (DecorMaterial material : DecorMaterial.values()) {
            for (boolean aged : new boolean[]{false, true}) {
                String id = material.id() + (aged ? "_aged" : "") + "_hedra";
                Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", id));
                context.assertTrue(block instanceof HedraBlock, "Missing hedra " + id);
                context.assertTrue(block.defaultBlockState().getValue(HedraBlock.WIDTH) == 3, "Default must be 3m");
                context.assertTrue(block.getStateDefinition().getPossibleStates().size() == 48,
                        "Four orientations must retain the saved legacy facings");
                for (int width = 2; width <= 4; width++) {
                    for (int f = 0; f < facings.length; f++) {
                        Direction facing = facings[f];
                        BlockState state = block.defaultBlockState().setValue(HedraBlock.WIDTH, width).setValue(HedraBlock.FACING, facing);
                        world.setBlock(anchor, state, Block.UPDATE_ALL);
                        VoxelShape shape = state.getCollisionShape(world, anchor, CollisionContext.empty());
                        var bounds = shape.bounds();
                        boolean alongX = facing.getAxis() == Direction.Axis.Z;
                        double spanX = bounds.maxX - bounds.minX;
                        double spanZ = bounds.maxZ - bounds.minZ;
                        context.assertTrue(Math.abs((alongX ? spanX : spanZ) - width) < 1.0E-6, "Collision width mismatch");
                        context.assertTrue(Math.abs(bounds.maxY - 0.6) < 1.0E-6 && Math.abs(bounds.minY) < 1.0E-6, "Seat must stay 0.6m high and grounded");
                        double expectedDepth = HedraBlock.DEPTH;
                        context.assertTrue(Math.abs((alongX ? spanZ : spanX) - expectedDepth) < 2.0E-6,
                                "Depth must stay fixed across widths");
                        context.assertTrue(world.getBlockEntity(anchor) == null, "Hedra must not allocate a controller");
                        if (shared[width-2][f] == null) shared[width-2][f] = shape;
                        context.assertTrue(shared[width-2][f] == shape, "Materials must share cached collision shapes");
                        VoxelShape outline = state.getShape(world, anchor, CollisionContext.empty());
                        var selection = outline.bounds();
                        double selectionX = selection.maxX - selection.minX;
                        double selectionZ = selection.maxZ - selection.minZ;
                        double selectionWidth = alongX ? selectionX : selectionZ;
                        double selectionDepth = alongX ? selectionZ : selectionX;
                        context.assertTrue(Math.abs(selectionWidth-width) < 1.0E-6
                                && Math.abs(selectionDepth-expectedDepth) < 1.0E-6
                                && Math.abs(selection.maxY-selection.minY-0.6) < 1.0E-6,
                                "Selection must match the measured seat width, height and depth");
                        context.assertTrue(outline == shape, "Selection and collision must follow the same sculpted bench");
                        if (sharedOutlines[width-2][f] == null) sharedOutlines[width-2][f] = outline;
                        context.assertTrue(sharedOutlines[width-2][f] == outline, "Materials must share cached selection shapes");
                    }
                }
            }
        }
        Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_hedra"));
        world.setBlock(anchor, block.defaultBlockState(), Block.UPDATE_ALL);
        Vec3 throughGapStart = Vec3.atLowerCornerOf(anchor).add(0.5, 0.24, 2.0);
        Vec3 throughGapEnd = Vec3.atLowerCornerOf(anchor).add(0.5, 0.24, -1.0);
        BlockState defaultState = block.defaultBlockState();
        context.assertTrue(defaultState.getShape(world, anchor).clip(throughGapStart, throughGapEnd, anchor) == null,
                "Selection must pass below the seat");
        context.assertTrue(defaultState.getCollisionShape(world, anchor).clip(throughGapStart, throughGapEnd, anchor) == null,
                "Movement must pass between the bench legs");
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(anchor), Direction.UP, anchor, false);
        // A remembered control absent on this furniture must select width first.
        TestComponents.put(stick, DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT, "offset");
        int expectedWidth = 3;
        for (int i = 0; i < 36; i++) {
            Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
            expectedWidth = expectedWidth == 4 ? 2 : expectedWidth + 1;
            context.assertTrue(world.getBlockState(anchor).getValue(HedraBlock.WIDTH) == expectedWidth, "Debug width cycle stopped");
        }
        player.setShiftKeyDown(true);
        Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        context.assertTrue(world.getBlockState(anchor).getValue(HedraBlock.WIDTH) == 2, "Sneak must reverse width cycle");
        player.setShiftKeyDown(false);
        Items.DEBUG_STICK.canAttackBlock(world.getBlockState(anchor), world, anchor, player);
        context.assertTrue("orientation".equals(TestComponents.data(stick).getString(DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT)), "Left click must select orientation");
        Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        context.assertTrue(HedraBlock.orientation(world.getBlockState(anchor)) == HedraOrientation.DIAGONAL,
                "The first orientation edit must retain the original diagonal");
        for (int i = 0; i < 12; i++) {
            HedraOrientation expected = HedraOrientation.values()[(i + 2) % 4];
            Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
            BlockState edited = world.getBlockState(anchor);
            context.assertTrue(HedraBlock.orientation(edited) == expected, "Debug must cycle all four axes");
            context.assertTrue(edited.getValue(HedraBlock.FACING) == Direction.SOUTH, "Debug axes must be absolute");
        }
        player.setShiftKeyDown(true);
        Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        context.assertTrue(HedraBlock.orientation(world.getBlockState(anchor)) == HedraOrientation.STRAIGHT,
                "Sneak must reverse the four-choice orientation cycle");
        for (int i = 0; i < 12; i++) {
            Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
            context.assertTrue(HedraBlock.orientation(world.getBlockState(anchor))
                            == HedraOrientation.values()[Math.floorMod(-i - 1, 4)],
                    "Reverse cycling must include both diagonals and wrap without skipping an axis");
        }
        player.setShiftKeyDown(false);
        // A pre-orientation stick must edit the bench axis, not unexpectedly resize it.
        TestComponents.put(stick, DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT, "facing");
        BlockState legacyPose = block.defaultBlockState().setValue(HedraBlock.WIDTH, 4).setValue(HedraBlock.FACING, Direction.EAST);
        world.setBlock(anchor, legacyPose, Block.UPDATE_ALL);
        Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        context.assertTrue(world.getBlockState(anchor).getValue(HedraBlock.WIDTH) == 4
                        && HedraBlock.orientation(world.getBlockState(anchor)) == HedraOrientation.DIAGONAL_135,
                "A legacy facing selection must cycle the current absolute orientation and preserve width");
        for (int width = 2; width <= 4; width++) {
            BlockState original = block.defaultBlockState().setValue(HedraBlock.WIDTH, width);
            for (HedraOrientation orientation : HedraOrientation.values()) {
                BlockState posed = HedraBlock.withOrientation(original, orientation);
                var collision = posed.getCollisionShape(world, anchor).bounds();
                var outline = posed.getShape(world, anchor).bounds();
                boolean diagonal = (orientation.eighthTurns & 1) != 0;
                double spanX = orientation == HedraOrientation.STRAIGHT ? width : HedraBlock.DEPTH;
                double spanZ = orientation == HedraOrientation.STRAIGHT_90 ? width : HedraBlock.DEPTH;
                if (diagonal) {
                    // Extrema of the rounded seat ends in the 45-degree source frame.
                    double longSide = 1.7762713262 + (width - 2) / Math.sqrt(2);
                    double shortSide = 1.7761058632 + (width - 2) / Math.sqrt(2);
                    spanX = orientation.eighthTurns == 1 ? shortSide : longSide;
                    spanZ = orientation.eighthTurns == 1 ? longSide : shortSide;
                }
                context.assertTrue(Math.abs(collision.getXsize() - spanX) < 2e-6
                                && Math.abs(collision.getZsize() - spanZ) < 2e-6,
                        "Every selectable axis must rotate the measured collision with the mesh");
                context.assertTrue(Math.abs(outline.getYsize() - .6) < 1e-6,
                        "Rotation must keep the selection grounded at seat height");
                double angle = orientation.eighthTurns * Math.PI / 4;
                double x = Math.cos(angle) * width * .4, z = Math.sin(angle) * width * .4;
                VoxelShape exactCollision = posed.getCollisionShape(world, anchor);
                context.assertTrue(contains(exactCollision, .5 + x, .5, .5 + z),
                        "The rotated seat collision must follow the selected axis, including the opposite diagonal");
                double supportDistance = width * .5 - .285;
                double supportX = Math.cos(angle) * supportDistance, supportZ = Math.sin(angle) * supportDistance;
                context.assertTrue(contains(exactCollision, .5 + supportX, .2, .5 + supportZ),
                        "Carved support collision must follow the selected diagonal below the seat");
                context.assertTrue(!contains(exactCollision, .5 - supportZ, .2, .5 + supportX),
                        "Matching seat bounding boxes must not conceal supports rotated onto the wrong diagonal");
                for (Mirror mirror : Mirror.values()) {
                    BlockState reflected = posed.mirror(mirror);
                    int expected = mirror == Mirror.NONE ? orientation.eighthTurns
                            : Math.floorMod(-orientation.eighthTurns, 4);
                    context.assertTrue(HedraBlock.eighthTurns(reflected) == expected,
                            "Each mirror must swap the two diagonals without changing cardinal axes");
                    context.assertTrue(reflected.mirror(mirror).equals(posed),
                            "Mirroring twice must recover the saved pose");
                }
                context.assertTrue(HedraBlock.eighthTurns(posed.rotate(Rotation.CLOCKWISE_90))
                                == (HedraBlock.eighthTurns(posed) + 2) % 4,
                        "Structure rotation must rotate cardinal and diagonal axes correctly");
            }
            // Old states combine a hidden cardinal facing with one of the three
            // published orientations. Their saved physical axes must not change.
            for (Direction facing : facings) {
                for (HedraOrientation legacy : new HedraOrientation[]{HedraOrientation.STRAIGHT,
                        HedraOrientation.DIAGONAL, HedraOrientation.STRAIGHT_90}) {
                    BlockState saved = original.setValue(HedraBlock.FACING, facing).setValue(HedraBlock.ORIENTATION, legacy);
                    int expected = Math.floorMod((facing.getAxis() == Direction.Axis.X ? 2 : 0) + legacy.eighthTurns, 4);
                    context.assertTrue(HedraBlock.eighthTurns(saved) == expected,
                            "Every legacy facing/orientation combination must retain its rendered axis");
                    BlockState loaded = roundTrip(saved);
                    context.assertTrue(loaded.equals(saved) && HedraBlock.eighthTurns(loaded) == expected,
                            "Legacy saved values must round-trip without canonicalising their facing");
                }
                BlockState appended = original.setValue(HedraBlock.FACING, facing)
                        .setValue(HedraBlock.ORIENTATION, HedraOrientation.DIAGONAL_135);
                context.assertTrue(roundTrip(appended).equals(appended),
                        "The appended opposite diagonal must persist for every saved facing");
                for (HedraOrientation orientation : HedraOrientation.values()) {
                    BlockState saved = original.setValue(HedraBlock.FACING, facing).setValue(HedraBlock.ORIENTATION, orientation);
                    int turn = HedraBlock.eighthTurns(saved);
                    for (Rotation rotation : Rotation.values()) {
                        int quarterTurns = switch (rotation) {
                            case NONE -> 0;
                            case CLOCKWISE_90 -> 1;
                            case CLOCKWISE_180 -> 2;
                            case COUNTERCLOCKWISE_90 -> 3;
                        };
                        context.assertTrue(HedraBlock.eighthTurns(saved.rotate(rotation)) == (turn + 2 * quarterTurns) % 4,
                                "Structure rotations must preserve every legacy/composed axis");
                    }
                    for (Mirror mirror : Mirror.values()) {
                        int expectedMirror = mirror == Mirror.NONE ? turn : Math.floorMod(-turn, 4);
                        context.assertTrue(HedraBlock.eighthTurns(saved.mirror(mirror)) == expectedMirror,
                                "Both mirrors must reflect every saved/composed axis correctly");
                    }
                }
            }
        }
        float[] yaws = {0, 45, 90, 135, 180, 225, 270, 315,
                22.49F, 22.51F, 67.49F, 67.51F, 112.49F, 112.51F, 157.49F, 157.51F, -22.49F, -22.51F};
        int[] placementAxes = {0, 1, 2, 3, 0, 1, 2, 3, 0, 1, 1, 2, 2, 3, 3, 0, 0, 3};
        for (int i = 0; i < yaws.length; i++) {
            player.setYRot(yaws[i]);
            BlockState placement = block.getStateForPlacement(new BlockPlaceContext(player, InteractionHand.MAIN_HAND,
                    block.asItem().getDefaultInstance(), hit));
            context.assertTrue(placement != null && HedraBlock.eighthTurns(placement) == placementAxes[i],
                    "Fresh placement must snap to the nearest of all four axes at yaw " + yaws[i]);
            context.assertTrue(placement.getValue(HedraBlock.WIDTH) == 3,
                    "Orientation snapping must retain the default bench width");
        }
        for (BlockPos pos : BlockPos.betweenClosed(anchor.offset(-2,0,-2),anchor.offset(2,0,2))) {
            if (!pos.equals(anchor)) context.assertTrue(world.getBlockState(pos).isAir(), "Width edits must not create proxy blocks");
        }
        world.setBlock(anchor, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        context.succeed();
    }

    private static BlockState roundTrip(BlockState state) {
        var encoded = BlockState.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, state)
                .result().orElseThrow();
        return BlockState.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, encoded).result().orElseThrow();
    }

    private static boolean contains(VoxelShape shape, double x, double y, double z) {
        return shape.toAabbs().stream().anyMatch(box -> box.minX <= x && x <= box.maxX
                && box.minY <= y && y <= box.maxY && box.minZ <= z && z <= box.maxZ);
    }
}
