package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.FriezeBlock;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import com.oliver.daedalon.registry.ModBlocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Run the same placement contract against the independently authored Ionic mesh. */
public final class IonicFriezeGameTests {
    private final FriezeGameTests contract=new FriezeGameTests(FriezeBlock.Style.IONIC);

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void materialChangesJoinButDifferentDesignsKeepTheirEnds(GameTestHelper context) {
        var world=context.getLevel(); var pos=context.absolutePos(new BlockPos(3,2,3));
        var ionic=ModBlocks.blocks().stream().filter(b -> b instanceof FriezeBlock f && f.style()==FriezeBlock.Style.IONIC).toList();
        var corinthian=ModBlocks.blocks().stream().filter(b -> b instanceof FriezeBlock f && f.style()==FriezeBlock.Style.CORINTHIAN).findFirst().orElseThrow();
        for (Direction facing:Direction.Plane.HORIZONTAL) {
            var state=ionic.get(0).defaultBlockState().setValue(FriezeBlock.FACING,facing);
            var edge=facing.getCounterClockWise(); var next=pos.relative(edge);
            world.setBlock(pos,state,Block.UPDATE_ALL);
            world.setBlock(next,ionic.get(1).defaultBlockState().setValue(FriezeBlock.FACING,facing),Block.UPDATE_ALL);
            context.assertTrue(FriezeBlock.connected(world,pos,state,1),"Same design failed across finishes");
            world.setBlock(next,corinthian.defaultBlockState().setValue(FriezeBlock.FACING,facing),Block.UPDATE_ALL);
            context.assertTrue(!FriezeBlock.connected(world,pos,state,1),"Ionic hid its end against a different profile");
            context.assertTrue(!FriezeBlock.connected(world,next,world.getBlockState(next),0),"Corinthian hid its end against Ionic");
            world.setBlock(next,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
            world.setBlock(pos.relative(facing),corinthian.defaultBlockState().setValue(FriezeBlock.FACING,edge),Block.UPDATE_ALL);
            context.assertTrue(world.getBlockState(pos).getValue(FriezeBlock.JOIN)==FriezeBlock.Join.STRAIGHT,"Different design forced a corner");
            world.setBlock(pos.relative(facing),Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
            world.setBlock(pos,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
        }
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void angledPlacementFinishesStraightWallsAndPreservesTheChosenCorner(GameTestHelper context) { contract.angledPlacementFinishesStraightWallsAndPreservesTheChosenCorner(context); }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void wallSurfacesFormCornersWithoutAnotherFrieze(GameTestHelper context) { contract.wallSurfacesFormCornersWithoutAnotherFrieze(context); }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void backingWallPreventsSpuriousTurnAndTwoSideWallsStayFlat(GameTestHelper context) { contract.backingWallPreventsSpuriousTurnAndTwoSideWallsStayFlat(context); }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void anyLengthRunsJoinAndBrokenEndsCloseInEveryFacing(GameTestHelper context) { contract.anyLengthRunsJoinAndBrokenEndsCloseInEveryFacing(context); }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void automaticCornersHaveReciprocalConnectionsAndRecoverOnRemoval(GameTestHelper context) { contract.automaticCornersHaveReciprocalConnectionsAndRecoverOnRemoval(context); }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void allFinishesStayOneMetreHighAndPhaseSurvivesNegativeCoordinates(GameTestHelper context) { contract.allFinishesStayOneMetreHighAndPhaseSurvivesNegativeCoordinates(context); }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void wallAndSideClicksPlaceFacingCorrectlyAndInheritPattern(GameTestHelper context) { contract.wallAndSideClicksPlaceFacingCorrectlyAndInheritPattern(context); }
}
