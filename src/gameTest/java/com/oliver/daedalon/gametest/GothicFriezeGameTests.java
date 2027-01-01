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

/** Run the same placement contract against the independently authored Gothic mesh. */
public final class GothicFriezeGameTests {
    private final FriezeGameTests contract=new FriezeGameTests(FriezeBlock.Style.GOTHIC);

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void oneBlockRepeatAlwaysSelectsItsOnlySection(GameTestHelper context) {
        for (Direction facing:Direction.Plane.HORIZONTAL) for (int x=-12;x<=12;x++) for (int offset=0;offset<3;offset++) {
            context.assertTrue(FriezeBlock.Style.GOTHIC.section(new BlockPos(x,2,-x),facing,offset)==0,
                    "Gothic selected a missing section");
        }
        context.assertTrue(FriezeBlock.Style.GOTHIC.displaySection()==0,"Gothic item selected an empty mesh");
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void materialChangesJoinButDifferentDesignsKeepTheirEnds(GameTestHelper context) {
        var world=context.getLevel(); var pos=context.absolutePos(new BlockPos(3,2,3));
        var gothic=ModBlocks.blocks().stream().filter(b -> b instanceof FriezeBlock f && f.style()==FriezeBlock.Style.GOTHIC).toList();
        var corinthian=ModBlocks.blocks().stream().filter(b -> b instanceof FriezeBlock f && f.style()==FriezeBlock.Style.CORINTHIAN).findFirst().orElseThrow();
        for (Direction facing:Direction.Plane.HORIZONTAL) {
            var state=gothic.get(0).defaultBlockState().setValue(FriezeBlock.FACING,facing);
            var edge=facing.getCounterClockWise(); var next=pos.relative(edge);
            world.setBlock(pos,state,Block.UPDATE_ALL);
            world.setBlock(next,gothic.get(1).defaultBlockState().setValue(FriezeBlock.FACING,facing),Block.UPDATE_ALL);
            context.assertTrue(FriezeBlock.connected(world,pos,state,1),"Same design failed across finishes");
            world.setBlock(next,corinthian.defaultBlockState().setValue(FriezeBlock.FACING,facing),Block.UPDATE_ALL);
            context.assertTrue(!FriezeBlock.connected(world,pos,state,1),"Gothic hid its end against a different profile");
            context.assertTrue(!FriezeBlock.connected(world,next,world.getBlockState(next),0),"Corinthian hid its end against Gothic");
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
