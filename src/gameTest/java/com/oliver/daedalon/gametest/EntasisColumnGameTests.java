package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.EntasisColumnBlock;
import com.oliver.daedalon.block.EntasisProfile;
import com.oliver.daedalon.registry.DecorMaterial;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;

import java.util.HashSet;
import java.util.List;
import java.util.stream.Collectors;

public final class EntasisColumnGameTests {
    private static final String COLUMN_ID = "daedalon:aganite_entasis_column";

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void allStoneFinishesHaveTheirOwnBlockAndItem(GameTestHelper context) {
        var expected = new HashSet<ResourceLocation>();
        for (DecorMaterial material : DecorMaterial.values()) {
            for (String finish : List.of("", "_aged")) {
                var id = ResourceLocation.fromNamespaceAndPath("daedalon", material.id() + finish + "_entasis_column");
                Block block = BuiltInRegistries.BLOCK.get(id);
                context.assertTrue(block instanceof EntasisColumnBlock, "Missing entasis column " + id);
                context.assertTrue(BuiltInRegistries.ITEM.get(id) instanceof BlockItem item && item.getBlock() == block,
                        "Missing matching entasis column item " + id);
                expected.add(id);
            }
        }
        var actual = BuiltInRegistries.BLOCK.stream().filter(EntasisColumnBlock.class::isInstance)
                .map(BuiltInRegistries.BLOCK::getKey).collect(Collectors.toSet());
        context.assertTrue(expected.size() == 54 && actual.equals(expected),
                "Entasis should register exactly one fresh and one aged column for each of 27 stones");
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void itemPlacementRescalesShortShaftAndKeepsOneFoot(GameTestHelper context) {
        EntasisColumnBlock column = column(COLUMN_ID);
        var world = context.getLevel();
        var player = context.makeMockServerPlayerInLevel();
        BlockPos bottom = context.absolutePos(new BlockPos(2, 2, 2));
        world.setBlock(bottom.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);

        for (int height = 1; height <= 3; height++) {
            BlockPos support = bottom.above(height - 2);
            var hit = new BlockHitResult(Vec3.atCenterOf(support).add(0, 0.5, 0), Direction.UP, support, false);
            player.setItemInHand(InteractionHand.MAIN_HAND, column.asItem().getDefaultInstance());
            var placement = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, player.getMainHandItem(), hit);
            context.assertTrue(((BlockItem) column.asItem()).place(placement).consumesAction(),
                    "The column item should place at height " + height);
            assertStack(context, bottom, height, COLUMN_ID);
        }

        BlockState base = world.getBlockState(bottom);
        BlockState middle = world.getBlockState(bottom.above());
        BlockState top = world.getBlockState(bottom.above(2));
        double baseWidth = base.getShape(world, bottom).bounds().getXsize();
        double middleWidth = middle.getShape(world, bottom.above()).bounds().getXsize();
        double topWidth = top.getShape(world, bottom.above(2)).bounds().getXsize();
        context.assertTrue(baseWidth > middleWidth && middleWidth > topWidth && baseWidth < 1,
                "The selection outline should follow the visible taper");

        var shaftCollision = middle.getCollisionShape(world, bottom.above());
        context.assertTrue(shaftCollision == top.getCollisionShape(world, bottom.above(2))
                        && shaftCollision.toAabbs().stream().allMatch(box -> box.minY == 0 && box.maxY == 1),
                "The shaft collision must use the same full-height footprint at every taper slice");
        var plinth = Shapes.joinUnoptimized(base.getCollisionShape(world, bottom), shaftCollision,
                BooleanOp.ONLY_FIRST);
        context.assertTrue(!plinth.isEmpty() && plinth.max(Direction.Axis.Y) == EntasisProfile.PLINTH_HEIGHT,
                "Only the foot plinth should extend beyond the straight shaft collision");
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void tallShaftRecalculatesAcrossTheEightBlockLimitAndWhenSplit(GameTestHelper context) {
        var world = context.getLevel();
        BlockPos bottom = context.absolutePos(new BlockPos(2, 2, 2));
        for (int y = 0; y < 11; y++) {
            setBlock(context, bottom.above(y), COLUMN_ID);
            assertStack(context, bottom, y + 1, COLUMN_ID);
        }

        context.assertTrue(world.destroyBlock(bottom.above(10), false), "Breaking the top should succeed");
        assertStack(context, bottom, 10, COLUMN_ID);

        BlockPos cut = bottom.above(4);
        setBlock(context, cut, "minecraft:stone");
        assertStack(context, bottom, 4, COLUMN_ID);
        assertStack(context, cut.above(), 5, COLUMN_ID);
        setBlock(context, cut, COLUMN_ID);
        assertStack(context, bottom, 10, COLUMN_ID);

        setBlock(context, bottom.above(5), COLUMN_ID + "[slice=0,base=true]");
        assertStack(context, bottom, 10, COLUMN_ID);
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void agedColumnsTaperIndependentlyWhenStackedOnFreshStone(GameTestHelper context) {
        String freshId = "daedalon:glacium_entasis_column";
        String agedId = "daedalon:glacium_aged_entasis_column";
        BlockPos bottom = context.absolutePos(new BlockPos(2, 2, 2));
        setBlock(context, bottom, freshId);
        setBlock(context, bottom.above(), freshId);

        BlockPos agedBottom = bottom.above(2);
        for (int y = 0; y < 9; y++) {
            setBlock(context, agedBottom.above(y), agedId);
            assertStack(context, agedBottom, y + 1, agedId);
        }
        assertStack(context, bottom, 2, freshId);

        setBlock(context, agedBottom, freshId);
        assertStack(context, bottom, 3, freshId);
        assertStack(context, agedBottom.above(), 8, agedId);
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void editorPasteReprofilesAcrossSectionsAndAfterUndo(GameTestHelper context) {
        BlockPos bottom = context.absolutePos(new BlockPos(2, 2, 2));
        BlockState one = column(COLUMN_ID).defaultBlockState();
        // Axiom may write in any order. Every incoming state here has a foot.
        for (int y = 18; y >= 0; y--) setSection(context, bottom.above(y), one);
        context.assertTrue(context.getLevel().getBlockState(bottom.above(10)).getValue(EntasisColumnBlock.BASE),
                "Fixture must bypass the normal placement callback");
        context.runAtTickTime(3, () -> {
            assertStack(context, bottom, 19, COLUMN_ID);
            setSection(context, bottom.above(9), Blocks.AIR.defaultBlockState());
            setSection(context, bottom.above(5), one);
        });
        context.runAtTickTime(6, () -> {
            assertStack(context, bottom, 9, COLUMN_ID);
            assertStack(context, bottom.above(10), 9, COLUMN_ID);
            // Pasting the cut piece back joins both stacks.
            setSection(context, bottom.above(9), one);
        });
        context.runAtTickTime(9, () -> {
            assertStack(context, bottom, 19, COLUMN_ID);
            context.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void editorReplacementKeepsFinishesSeparateAndRefreshesBothNeighbours(GameTestHelper context) {
        String agedId = "daedalon:aganite_aged_entasis_column";
        BlockPos bottom = context.absolutePos(new BlockPos(2, 2, 2));
        BlockState one = column(COLUMN_ID).defaultBlockState();
        BlockState aged = column(agedId).defaultBlockState();
        for (int y = 0; y < 8; y++) setSection(context, bottom.above(y), one);
        context.runAtTickTime(3, () -> {
            assertStack(context, bottom, 8, COLUMN_ID);
            setSection(context, bottom.above(2), aged);
            setSection(context, bottom.above(3), one);
            setSection(context, bottom.above(3), aged);
            setSection(context, bottom.above(7), Blocks.STONE.defaultBlockState());
        });
        context.runAtTickTime(6, () -> {
            assertStack(context, bottom, 2, COLUMN_ID);
            assertStack(context, bottom.above(2), 2, agedId);
            assertStack(context, bottom.above(4), 3, COLUMN_ID);
            context.assertTrue(context.getLevel().getBlockState(bottom.above(7)).is(Blocks.STONE),
                    "Refresh must never replace a non-column block");
            setSection(context, bottom.above(4), one.setValue(EntasisColumnBlock.BASE, false));
        });
        context.runAtTickTime(9, () -> {
            assertStack(context, bottom.above(4), 3, COLUMN_ID);
            context.succeed();
        });
    }

    // The no-neighbour-update and block-buffer paths in Axiom 6.2.1 use this overload.
    private static void setSection(GameTestHelper context, BlockPos pos, BlockState state) {
        var world = context.getLevel();
        var section = world.getChunk(pos).getSection(world.getSectionIndex(pos.getY()));
        section.setBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15, state, true);
    }

    private static EntasisColumnBlock column(String blockId) {
        return (EntasisColumnBlock) BuiltInRegistries.BLOCK.get(ResourceLocation.parse(blockId));
    }

    private static void setBlock(GameTestHelper context, BlockPos pos, String block) {
        var world = context.getLevel();
        var server = world.getServer();
        try {
            int result = server.getCommands().getDispatcher().execute(
                    "setblock " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " " + block,
                    server.createCommandSourceStack().withLevel(world).withSuppressedOutput());
            context.assertTrue(result == 1, "Expected the setblock command to succeed at " + pos);
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException ex) {
            throw new AssertionError("Could not set block at " + pos, ex);
        }
    }

    private static void assertStack(GameTestHelper context, BlockPos bottom, int height, String blockId) {
        EntasisColumnBlock block = column(blockId);
        int taperHeight = Math.min(8, height);
        int taperStart = height - taperHeight;
        for (int y = 0; y < height; y++) {
            BlockState state = context.getLevel().getBlockState(bottom.above(y));
            int slice = y < taperStart ? EntasisProfile.STRAIGHT : EntasisProfile.slice(taperHeight, y - taperStart);
            context.assertTrue(state.is(block)
                    && state.getValue(EntasisColumnBlock.SLICE) == slice
                    && state.getValue(EntasisColumnBlock.BASE) == (y == 0),
                    "Incorrect slice or foot at cell " + y + " of a " + height + "-block shaft");
        }
    }
}
