package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.FriezeBlock;
import com.oliver.daedalon.registry.ModBlocks;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;

public final class FriezeSupportGameTests {
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void sideSupportUsesSavedGeometryWithoutQueryingNeighbours(GameTestHelper context) {
        // Looking up a neighbouring cornice here would ask for frieze support again.
        BlockGetter noReads = new BlockGetter() {
            @Override public BlockState getBlockState(BlockPos pos) { throw new AssertionError("Side support queried a block"); }
            @Override public BlockEntity getBlockEntity(BlockPos pos) { throw new AssertionError("Side support queried a block entity"); }
            @Override public FluidState getFluidState(BlockPos pos) { throw new AssertionError("Side support queried a fluid"); }
            @Override public int getHeight() { return 384; }
            @Override public int getMinBuildHeight() { return -64; }
        };
        BlockPos pos = new BlockPos(-17, 70, 16);
        for (FriezeBlock.Style style : FriezeBlock.Style.values()) {
            Block block = ModBlocks.blocks().stream()
                    .filter(candidate -> candidate instanceof FriezeBlock frieze && frieze.style() == style)
                    .findFirst().orElseThrow();
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                BlockState saved = state.getValue(FriezeBlock.MANUAL_CORNER) == FriezeBlock.CornerMode.AUTOMATIC
                        ? state.setValue(FriezeBlock.MANUAL_CORNER, FriezeBlock.CornerMode.CORNER) : state;
                var isolatedShape = saved.getCollisionShape(EmptyBlockGetter.INSTANCE, pos);
                context.assertTrue(!Shapes.joinIsNotEmpty(state.getBlockSupportShape(noReads, pos), isolatedShape,
                                BooleanOp.NOT_SAME),
                        "Side support lost the saved join, visible arms or profile phase for " + state);
                for (Direction face : Direction.values()) {
                    context.assertTrue(state.isFaceSturdy(noReads, pos, face) == Block.isFaceFull(isolatedShape, face),
                            "Full side support differed from the isolated panel on " + face + " for " + state);
                }
            }
        }
        context.succeed();
    }
}
