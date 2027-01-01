package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.DecorOrientation;
import com.oliver.daedalon.block.DecorShapeTransforms;
import com.oliver.daedalon.block.ExedraBlock;
import com.oliver.daedalon.block.SpartanStatueBlock;
import com.oliver.daedalon.block.StatueBlock;
import com.oliver.daedalon.item.DaedalonDebugProperties;
import com.oliver.daedalon.item.DecorRotationControl;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.Items;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.GameType;
import java.util.Collections;
import java.util.IdentityHashMap;

public final class DiagonalDecorGameTests {
    private static final Direction[] FACINGS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static final int SCULPTURE_PROFILES = 38;

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void actualDebugStickTurnsEveryProfileThroughOneEightPositionControl(GameTestHelper context) {
        var world = context.getLevel();
        var anchor = context.absolutePos(new BlockPos(3, 3, 3));
        var player = context.makeMockServerPlayerInLevel();
        world.getServer().getPlayerList().getOps().add(new ServerOpListEntry(player.getGameProfile(), 4, false));
        player.setGameMode(GameType.CREATIVE);
        ItemStack stick = Items.DEBUG_STICK.getDefaultInstance();
        player.setItemInHand(InteractionHand.MAIN_HAND, stick);
        var usage = new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(anchor), Direction.UP, anchor, false));
        var profiles = Collections.newSetFromMap(new IdentityHashMap<StatueBlock.Profile, Boolean>());
        var blocks = new java.util.ArrayList<Block>();
        blocks.add(BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_exedra")));
        for (var block : BuiltInRegistries.BLOCK) {
            if (block instanceof StatueBlock statue && profiles.add(statue.statueProfile())) blocks.add(block);
        }
        String[] directions = {"north", "north_east", "east", "south_east", "south", "south_west", "west", "north_west"};
        int edits = 0;
        for (var block : blocks) {
            var initial = block.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
            var controls = DaedalonDebugProperties.ordered(block.getStateDefinition().getProperties());
            var controlNames = controls.stream().map(property -> property.getName()).toList();
            context.assertTrue(controlNames.equals(block instanceof ExedraBlock
                            ? java.util.List.of("width", "facing") : java.util.List.of("size", "offset", "facing")),
                    "Only one rotation control may appear: " + block + " / " + controlNames);
            world.setBlock(anchor, initial, Block.UPDATE_ALL);
            // A stick that remembered the former separate half-step control must recover here.
            TestComponents.put(stick, DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT, "orientation");
            player.setShiftKeyDown(false);
            for (int step = 1; step <= 8; step++) {
                context.assertTrue(Items.DEBUG_STICK.useOn(usage).consumesAction(), "Orientation edit was not handled");
                var state = world.getBlockState(anchor);
                if (state.getBlock() instanceof StatueBlock) assertRenderedFront(context, state);
                context.assertTrue(DecorRotationControl.valueName(state).equals(directions[step % 8]),
                        "Debug stick must turn clockwise by 45 degrees: " + block + " / " + step + " / " + state);
                context.assertTrue(state.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                                .setValue(DecorOrientation.PROPERTY, DecorOrientation.STRAIGHT) == initial,
                        "Orientation edits must retain every other selected control");
                edits++;
            }
            context.assertTrue(world.getBlockState(anchor) == initial, "Eight right-clicks must restore the original pose");
            context.assertTrue(TestComponents.data(stick).getString(DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT).equals("facing"),
                    "The combined control must retain the existing remembered facing name");
            player.setShiftKeyDown(true);
            for (int step = 1; step <= 8; step++) {
                Items.DEBUG_STICK.useOn(usage);
                var state = world.getBlockState(anchor);
                if (state.getBlock() instanceof StatueBlock) assertRenderedFront(context, state);
                context.assertTrue(DecorRotationControl.valueName(state).equals(directions[Math.floorMod(-step, 8)]),
                        "Crouch must reverse every 45-degree step: " + block + " / " + step);
                edits++;
            }
            context.assertTrue(world.getBlockState(anchor) == initial, "Eight reverse edits must restore the original pose");
            player.setShiftKeyDown(false);
            Items.DEBUG_STICK.canAttackBlock(world.getBlockState(anchor), world, anchor, player);
            context.assertTrue(TestComponents.data(stick).getString(DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT)
                            .equals(block instanceof ExedraBlock ? "width" : "size"),
                    "Selecting the next control must not expose a second orientation attribute");
            world.removeBlock(anchor, false);
        }
        context.assertTrue(profiles.size() == SCULPTURE_PROFILES && edits == blocks.size() * 16,
                "Cover all statue and bust mesh profiles, plus Exedra");
        System.out.println("DAEDALON_EIGHT_WAY_DEBUG passed profiles=" + profiles.size() + " edits=" + edits);
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void everyStatueProfileKeepsDiagonalShapesGroundedAndOffsetsAligned(GameTestHelper context) {
        var profiles = Collections.newSetFromMap(new IdentityHashMap<StatueBlock.Profile, Boolean>());
        int blocks = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            if (!(block instanceof StatueBlock statue) || !BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals("daedalon")) continue;
            blocks++;
            context.assertTrue(block.defaultBlockState().getValue(StatueBlock.ORIENTATION) == DecorOrientation.STRAIGHT,
                    "Existing statue defaults must remain straight");
            context.assertTrue(block.getStateDefinition().getPossibleStates().size() == 48, "Statue must have exactly eight poses per size/offset");
            if (!profiles.add(statue.statueProfile())) continue;
            for (var size : StatueBlock.StatueSize.values()) {
                for (Direction facing : FACINGS) {
                    BlockState cardinal = block.defaultBlockState().setValue(StatueBlock.SIZE, size).setValue(StatueBlock.FACING, facing);
                    assertRenderedFront(context, cardinal);
                    var straight = checkedSculptureShape(context, cardinal);
                    BlockState diagonal = cardinal.setValue(StatueBlock.ORIENTATION, DecorOrientation.DIAGONAL);
                    BlockState offsetCardinal = cardinal.setValue(StatueBlock.OFFSET, true);
                    BlockState offsetDiagonal = diagonal.setValue(StatueBlock.OFFSET, true);
                    assertRenderedFront(context, diagonal);
                    assertRenderedFront(context, offsetCardinal);
                    assertRenderedFront(context, offsetDiagonal);
                    var turned = checkedSculptureShape(context, diagonal);
                    checkedSculptureShape(context, offsetCardinal);
                    checkDiagonalBounds(context, straight, turned);
                    var offset = checkedSculptureShape(context, offsetDiagonal).bounds();
                    var centre = turned.bounds();
                    if (block instanceof SpartanStatueBlock) centre = new net.minecraft.world.phys.AABB(
                            1-centre.maxZ, centre.minY, centre.minX, 1-centre.minZ, centre.maxY, centre.maxX);
                    double d = Math.sqrt(.5) * DecorShapeTransforms.OFFSET_DISTANCE;
                    double x = d * (facing.getStepX() - facing.getStepZ());
                    double z = d * (facing.getStepX() + facing.getStepZ());
                    near(context, centre.minX + x, offset.minX, "Offset X must follow diagonal facing");
                    near(context, centre.minZ + z, offset.minZ, "Offset Z must follow diagonal facing");
                    near(context, centre.minY, offset.minY, "Offset must stay grounded");
                    checkTransforms(context, diagonal);
                }
            }
        }
        context.assertTrue(blocks == SCULPTURE_PROFILES * 56 && profiles.size() == SCULPTURE_PROFILES,
                "Must cover all statue and bust meshes in all 56 finishes");
        context.succeed();
    }

    /**
     * Applies the renderer's actual profile transform to the independently
     * reviewed OBJ front vector, rather than trusting the saved facing label.
     * The four normalized meshes, all source hashes and the published
     * Spartan's retained east-profile convention are recorded in
     * docs/evidence/statue-source-facing.json.
     */
    static void assertRenderedFront(GameTestHelper context, BlockState state) {
        Vec3 front = renderedFront(state);
        Direction facing = state.getValue(StatueBlock.FACING);
        int halfStep = state.getValue(StatueBlock.ORIENTATION).ordinal();
        double angle = switch (facing) {
            case NORTH -> 0;
            case EAST -> Math.PI / 2;
            case SOUTH -> Math.PI;
            case WEST -> Math.PI * 1.5;
            default -> throw new AssertionError("Statue facing must be horizontal");
        } + halfStep * Math.PI / 4;
        // Centred published Spartans retain their old frame. Every offset
        // sculpture must look back towards the cell that owns its state.
        boolean offset = state.getValue(StatueBlock.OFFSET);
        angle += state.getBlock() instanceof SpartanStatueBlock && !offset ? Math.PI / 2 : Math.PI;
        near(context, Math.sin(angle), front.x, "Rendered front X must point into the owner: " + state);
        near(context, -Math.cos(angle), front.z, "Rendered front Z must point into the owner: " + state);
        if (offset) {
            float offsetX = DecorOrientation.rotateX(facing.getStepX(), facing.getStepZ(), halfStep);
            float offsetZ = DecorOrientation.rotateZ(facing.getStepX(), facing.getStepZ(), halfStep);
            near(context, -1, front.x * offsetX + front.z * offsetZ,
                    "Offset statue front must point towards its owner, never away or sideways: " + state);
        }
    }

    private static Vec3 renderedFront(BlockState state) {
        String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        boolean northSource = path.endsWith("_hermes_statue") || path.endsWith("_hephaestus_statue")
                || path.endsWith("_hestia_statue") || path.endsWith("_hestia_bust");
        float sourceFrontZ = northSource ? -1.0F : 1.0F;
        Direction facing = state.getValue(StatueBlock.FACING);
        int halfStep = state.getValue(StatueBlock.ORIENTATION).ordinal();
        int renderedTurns = ((StatueBlock) state.getBlock())
                .rotationStepsForPose(facing, state.getValue(StatueBlock.OFFSET)) * 2 + halfStep;
        float frontX = DecorOrientation.rotateX(0, sourceFrontZ, renderedTurns);
        float frontZ = DecorOrientation.rotateZ(0, sourceFrontZ, renderedTurns);
        return new Vec3(frontX, 0, frontZ);
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void realSculpturePlacementsFacePlayerAndPublishedSpartanKeepsItsConvention(GameTestHelper context) {
        var world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(30, 3, 30));
        var player = context.makeMockServerPlayerInLevel();
        var profiles = Collections.newSetFromMap(new IdentityHashMap<StatueBlock.Profile, Boolean>());
        int facingPlayer = 0;
        int legacyPlacements = 0;
        world.setBlock(anchor.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        for (Block block : BuiltInRegistries.BLOCK) {
            if (!(block instanceof StatueBlock statue) || !profiles.add(statue.statueProfile())) continue;
            for (Direction look : FACINGS) {
                world.removeBlock(anchor, false);
                player.moveTo(anchor.getX() + .5 - look.getStepX() * 3,
                        anchor.getY(), anchor.getZ() + .5 - look.getStepZ() * 3, look.toYRot(), 0);
                context.assertTrue(player.getDirection() == look, "Mock player must look towards the placement");
                ItemStack stack = block.asItem().getDefaultInstance();
                player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                var usage = new UseOnContext(player, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atLowerCornerOf(anchor.below()).add(.5, 1, .5), Direction.UP, anchor.below(), false));
                context.assertTrue(stack.useOn(usage).consumesAction(), "Actual sculpture item placement must succeed: " + block);
                BlockState placed = world.getBlockState(anchor);
                Direction expectedFacing = look;
                context.assertTrue(placed == block.defaultBlockState().setValue(StatueBlock.FACING, expectedFacing),
                        "Placement must retain default size/offset/orientation and the intended facing: " + block);
                assertRenderedFront(context, placed);
                if (block instanceof SpartanStatueBlock) {
                    legacyPlacements++;
                } else {
                    Vec3 front = renderedFront(placed);
                    near(context, -look.getStepX(), front.x, "Fresh sculpture front must face the player on X");
                    near(context, -look.getStepZ(), front.z, "Fresh sculpture front must face the player on Z");
                    facingPlayer++;
                }
            }
        }
        context.assertTrue(profiles.size() == SCULPTURE_PROFILES && facingPlayer == (SCULPTURE_PROFILES - 1) * FACINGS.length
                        && legacyPlacements == FACINGS.length,
                "Place all current meshes towards the player and retain the four published Spartan facings");
        world.removeBlock(anchor, false);
        world.removeBlock(anchor.below(), false);
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void publishedSpartanRetainsCentredLegacyPosesAndCorrectsOnlyOffsetFronts(GameTestHelper context) throws Exception {
        // Freeze the published pose conventions independently of the model-derived collision geometry.
        int finishes = 0;
        int poses = 0;
        int[] legacyQuarterTurns = {3, 0, 1, 2};
        for (Block block : BuiltInRegistries.BLOCK) {
            if (!(block instanceof SpartanStatueBlock statue)) continue;
            finishes++;
            context.assertTrue(statue.modelSupportCenterX() == .41134763F
                            && statue.modelGroundContactY() == .0625F && statue.modelSupportCenterZ() == -.14984404F,
                    "Published Spartan render pivot must remain unchanged");
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                Direction facing = state.getValue(StatueBlock.FACING);
                int index = java.util.List.of(FACINGS).indexOf(facing);
                context.assertTrue(statue.rotationStepsFromSource(facing) == legacyQuarterTurns[index]
                                && SpartanStatueBlock.rotationStepsFromEast(facing) == legacyQuarterTurns[index],
                        "Published Spartan renderer and public helper must retain their legacy turns");
                boolean offset = state.getValue(StatueBlock.OFFSET);
                int orientation = state.getValue(StatueBlock.ORIENTATION).ordinal();
                int turns = (offset ? index : legacyQuarterTurns[index]) * 2 + orientation;
                float scale = state.getValue(StatueBlock.SIZE).scale();
                float dx=(.5F-.41134763F)*scale, dz=(.5F+.14984404F)*scale;
                double x=.5 + DecorOrientation.rotateX(dx,dz,turns);
                double z=.5 + DecorOrientation.rotateZ(dx,dz,turns);
                if (offset) {
                    x += DecorOrientation.rotateX(facing.getStepX(),facing.getStepZ(),orientation) * DecorShapeTransforms.OFFSET_DISTANCE;
                    z += DecorOrientation.rotateZ(facing.getStepX(),facing.getStepZ(),orientation) * DecorShapeTransforms.OFFSET_DISTANCE;
                }
                var expected = com.oliver.daedalon.block.MeshVoxelShapes.pose("statue_spartan_promachos", turns,
                        scale, scale, scale, x, -.0625F * scale, z);
                context.assertTrue(shape(context, state)==expected, "Spartan collision must follow its published pose: " + state);
                assertRenderedFront(context, state);
                poses++;
            }
        }
        context.assertTrue(finishes == 56 && poses == 2688, "Cover all published Spartan materials and 48 poses");
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void exedraHasEightCachedPosesAtEveryWidthWithoutChangingHeight(GameTestHelper context) {
        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_exedra"));
        for (int width = 2; width <= 4; width++) {
            for (Direction facing : FACINGS) {
                var straight = block.defaultBlockState().setValue(ExedraBlock.WIDTH, width).setValue(ExedraBlock.FACING, facing);
                var diagonal = straight.setValue(ExedraBlock.ORIENTATION, DecorOrientation.DIAGONAL);
                var shape = shape(context, diagonal);
                checkDiagonalBounds(context, shape(context, straight), shape);
                near(context, 1, shape.max(Direction.Axis.Y), "Exedra height must remain one metre");
                context.assertTrue(shape(context, diagonal) == shape, "Exedra diagonal shape must be cached");
                checkTransforms(context, diagonal);
                Block other = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_aged_exedra"));
                context.assertTrue(shape(context, other.defaultBlockState().setValue(ExedraBlock.WIDTH, width)
                        .setValue(ExedraBlock.FACING, facing).setValue(ExedraBlock.ORIENTATION, DecorOrientation.DIAGONAL)) == shape,
                        "Exedra materials must share diagonal geometry");
            }
        }
        context.succeed();
    }

    private static VoxelShape shape(GameTestHelper context, BlockState state) {
        return state.getCollisionShape(context.getLevel(), BlockPos.ZERO, CollisionContext.empty());
    }

    private static VoxelShape checkedSculptureShape(GameTestHelper context, BlockState state) {
        var world = context.getLevel();
        var collision = shape(context, state);
        int boxes = collision.toAabbs().size();
        context.assertTrue(boxes > 0 && boxes <= 50, "Sculpture uses " + boxes + " boxes: " + state);
        context.assertTrue(shape(context, state) == collision
                        && state.getShape(world, BlockPos.ZERO, CollisionContext.empty()) == collision
                        && state.getInteractionShape(world, BlockPos.ZERO) == collision,
                "Collision, outline and picking must reuse the cached sculpture shape: " + state);
        return collision;
    }

    private static void checkDiagonalBounds(GameTestHelper context, VoxelShape straight, VoxelShape diagonal) {
        double[] extremes = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};
        double d = Math.sqrt(.5);
        straight.forAllBoxes((x0, y0, z0, x1, y1, z1) -> {
            extremes[0] = Math.min(extremes[0], .5 + d * (x0 - z1));
            extremes[1] = Math.min(extremes[1], .5 + d * (x0 + z0 - 1));
            extremes[2] = Math.max(extremes[2], .5 + d * (x1 - z0));
            extremes[3] = Math.max(extremes[3], .5 + d * (x1 + z1 - 1));
        });
        var box = diagonal.bounds();
        // The diagonal is measured from triangles before voxelization. Rotating an already
        // voxelized cardinal surface can overstate its horizontal extent by one source cell diagonal.
        double tolerance = Math.sqrt(2) / 32 + 1e-5;
        context.assertTrue(Math.abs(extremes[0]-box.minX)<=tolerance && Math.abs(extremes[1]-box.minZ)<=tolerance
                && Math.abs(extremes[2]-box.maxX)<=tolerance && Math.abs(extremes[3]-box.maxZ)<=tolerance,
                "Turned collision must follow the source surface within one cell diagonal");
        near(context, straight.min(Direction.Axis.Y), box.minY, "Rotation must preserve ground contact");
        near(context, straight.max(Direction.Axis.Y), box.maxY, "Rotation must preserve height");
    }

    private static void checkTransforms(GameTestHelper context, BlockState state) {
        var rotated = state;
        for (int i = 0; i < 4; i++) rotated = rotated.rotate(Rotation.CLOCKWISE_90);
        context.assertTrue(rotated == state, "Four copied quarter turns must restore original state");
        for (var mirror : new Mirror[]{Mirror.FRONT_BACK, Mirror.LEFT_RIGHT}) {
            context.assertTrue(state.mirror(mirror).mirror(mirror) == state, "Mirroring twice must restore diagonal pose");
            Direction facing = state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING);
            Direction reflected = mirror.getRotation(facing).rotate(facing).getCounterClockWise();
            context.assertTrue(state.mirror(mirror).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING) == reflected,
                    "Mirror must reverse the diagonal half step");
        }
    }

    private static void near(GameTestHelper context, double expected, double actual, String message) {
        context.assertTrue(Math.abs(expected - actual) < 1e-6, message + ": expected " + expected + ", got " + actual);
    }
}
