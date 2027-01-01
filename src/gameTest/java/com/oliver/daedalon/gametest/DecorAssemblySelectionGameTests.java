package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.DecorAssemblySelection;
import com.oliver.daedalon.block.FountainBasinBlock;
import com.oliver.daedalon.block.FountainBasinPartBlock;
import com.oliver.daedalon.block.MonopterosBlock;
import com.oliver.daedalon.block.MonopterosPartBlock;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;

import java.util.HashSet;
import java.util.Set;

public final class DecorAssemblySelectionGameTests {
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 400)
    public void selectingAnyPartIncludesOnlyItsCompleteObject(GameTestHelper context) {
        var world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(160, 10, 160));
        BlockPos neighbour = anchor.offset(5, 0, 0);
        world.setBlock(neighbour, Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        for (String id : new String[]{"bronze_monopteros_dome", "calacattum_gothic_fountain_basin",
                "calacattum_georgian_fountain_basin", "calacattum_greek_fountain_basin"}) {
            Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", id));
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                world.setBlock(anchor, state, Block.UPDATE_ALL);
                Set<BlockPos> expected = new HashSet<>();
                expected.add(anchor);
                for (int y = 0; y < 7; y++) for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) {
                    BlockPos pos = anchor.offset(x, y, z);
                    var part = world.getBlockState(pos);
                    if (MonopterosPartBlock.isOwnedBy(part, pos, anchor)
                            || FountainBasinPartBlock.isOwnedBy(part, pos, anchor)) expected.add(pos);
                }
                var selected = DecorAssemblySelection.cells(world, anchor);
                context.assertTrue(new HashSet<>(selected).equals(expected), "Selection must contain every owned cell");
                context.assertTrue(selected.size() == expected.size(), "No duplicate selected cells");
                context.assertTrue(!selected.contains(neighbour), "Nearby builds must remain outside the selection");
                for (BlockPos part : expected) {
                    context.assertTrue(new HashSet<>(DecorAssemblySelection.cells(world, part)).equals(expected),
                            "Every part must select the same complete object");
                }
                world.removeBlock(anchor, false);
            }
        }
        context.assertTrue(DecorAssemblySelection.cells(world, neighbour).isEmpty(), "Ordinary blocks use normal selection");
        world.removeBlock(neighbour, false);
        context.succeed();
    }
}
