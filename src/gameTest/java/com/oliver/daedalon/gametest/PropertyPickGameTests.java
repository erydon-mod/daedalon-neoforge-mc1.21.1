package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.FountainBasinBlock;
import com.oliver.daedalon.block.CapitalBlock;
import com.oliver.daedalon.block.CapitalPartBlock;
import com.oliver.daedalon.block.FountainBasinPartBlock;
import com.oliver.daedalon.block.LanternBlock;
import com.oliver.daedalon.block.LanternPartBlock;
import com.oliver.daedalon.block.LouterionBasinBlock;
import com.oliver.daedalon.block.MonopterosPartBlock;
import com.oliver.daedalon.block.ObeliskPartBlock;
import com.oliver.daedalon.block.SizedDecorBlock;
import com.oliver.daedalon.block.TwoSizeDecorBlock;
import com.oliver.daedalon.block.entity.FountainBasinBlockEntity;
import com.oliver.daedalon.item.DaedalonBlockPick;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class PropertyPickGameTests {
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void allHelperFamiliesPreserveContainersInBothPlacementOrders(GameTestHelper test) {
        var world = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        var anchor = test.absolutePos(new BlockPos(6, 92, 6));
        var families = List.of(
                state("aganite_tuscan_capital").setValue(CapitalBlock.SIZE, CapitalBlock.Size.DOUBLE),
                state("glacium_aged_gothic_lantern").setValue(LanternBlock.MOUNT, LanternBlock.Mount.WALL),
                state("aganite_louterion_basin").setValue(LouterionBasinBlock.SIZE, TwoSizeDecorBlock.Size.LARGE),
                state("aganite_pege_fountain").setValue(LouterionBasinBlock.SIZE, TwoSizeDecorBlock.Size.LARGE),
                state("aganite_gothic_fountain_basin").setValue(FountainBasinBlock.SIZE, FountainBasinBlock.Size.LARGE),
                state("bronze_monopteros_dome"),
                state("aganite_obeliskos_monument").setValue(SizedDecorBlock.SIZE, SizedDecorBlock.Size.LARGE));
        for (var owner : families) {
            world.setBlock(anchor, owner, Block.UPDATE_ALL);
            var decoration = DaedalonBlockPick.pick(world, anchor, world.getBlockState(anchor), true);
            var cell = BlockPos.betweenClosedStream(anchor.offset(-4, -1, -4), anchor.offset(4, 8, 4))
                    .filter(p -> helper(world.getBlockState(p)) && world.isEmptyBlock(p.east()))
                    .findFirst().orElseThrow().immutable();
            var support = cell.east();
            world.setBlock(support, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Blocks.CHEST));
            var hit = new BlockHitResult(Vec3.atCenterOf(support).add(-0.5, 0, 0), Direction.WEST, support, false);
            var use = new UseOnContext(player, InteractionHand.MAIN_HAND, hit);
            test.assertTrue(player.getMainHandItem().useOn(use).consumesAction()
                    && world.getBlockState(cell).is(Blocks.CHEST), "Adjacent-face placement must fill a helper of " + owner);
            var chest = (ChestBlockEntity) world.getBlockEntity(cell);
            chest.setItem(0, new ItemStack(Items.DIAMOND, 7));
            test.assertTrue(world.getBlockState(anchor).is(owner.getBlock()), "Replacing a helper removed " + owner);
            world.removeBlock(anchor, false);
            test.assertTrue(place(world, anchor, decoration), "The sized item could not be placed beside a chest: " + owner);
            test.assertTrue(world.getBlockState(anchor).is(owner.getBlock()) && world.getBlockEntity(cell) == chest
                    && chest.getItem(0).is(Items.DIAMOND) && chest.getItem(0).getCount() == 7,
                    "A decoration placed after a chest must preserve its inventory: " + owner);
            world.removeBlock(anchor, false);
            test.assertTrue(world.getBlockEntity(cell) == chest && chest.getItem(0).getCount() == 7,
                    "Removing a decoration changed the player's chest: " + owner);
            chest.clearContent();
            world.removeBlock(cell, false);
            world.removeBlock(support, false);
        }
        test.succeed();
    }

    private static boolean helper(BlockState state) {
        var block = state.getBlock();
        return block instanceof CapitalPartBlock || block instanceof LanternPartBlock
                || block instanceof FountainBasinPartBlock || block instanceof ObeliskPartBlock
                || block instanceof MonopterosPartBlock;
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void crossingCapitalsKeepTheirOwnHelpersDuringEdits(GameTestHelper test) {
        var world = test.getLevel();
        var west = test.absolutePos(new BlockPos(5, 98, 5));
        var east = west.offset(1, 0, -1);
        var shared = west.east();
        var capital = state("aganite_tuscan_capital").setValue(CapitalBlock.SIZE, CapitalBlock.Size.DOUBLE);
        for (var first : List.of(west, east)) {
            var second = first.equals(west) ? east : west;
            world.setBlock(first, capital, Block.UPDATE_ALL);
            world.setBlock(second, capital, Block.UPDATE_ALL);
            CapitalPartBlock.repairOffsets(world, second);
            for (var part : List.of(shared, shared.above())) {
                test.assertTrue(CapitalPartBlock.isOwnedBy(world.getBlockState(part), part, first),
                        "The second capital stole a helper from the first capital");
            }
            world.removeBlock(second, false);
            test.assertTrue(CapitalPartBlock.isOwnedBy(world.getBlockState(shared), shared, first),
                    "Removing a crossing capital damaged its neighbour");
            world.removeBlock(first, false);
        }
        test.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void legacyObeliskHelpersDoNotBreakTheTaperedMonument(GameTestHelper test) {
        var world = test.getLevel();
        var anchor = test.absolutePos(new BlockPos(3, 104, 3));
        var large = state("aganite_obeliskos_monument").setValue(SizedDecorBlock.SIZE, SizedDecorBlock.Size.LARGE);
        world.setBlock(anchor, large, Block.UPDATE_ALL);
        var pos = anchor.offset(1, 4, 0);
        var helper = com.oliver.daedalon.registry.ModBlocks.obeliskosPart().stateForOffset(pos.subtract(anchor));
        world.setBlock(pos, helper, Block.UPDATE_ALL);
        test.assertTrue(ObeliskPartBlock.resolveAnchorPos(world, pos, helper) == null,
                "An obsolete cell outside the taper must not select a monument");
        helper.getBlock().playerWillDestroy(world, pos, helper, test.makeMockServerPlayerInLevel());
        test.assertTrue(world.getBlockState(anchor) == large, "Mining an obsolete cell removed the monument");
        test.assertTrue(place(world, pos, new ItemStack(Blocks.STONE)), "Old helper blocked a new placement");
        world.setBlock(pos, helper, Block.UPDATE_ALL);
        world.setBlock(anchor, large.setValue(SizedDecorBlock.FACING, Direction.EAST), Block.UPDATE_ALL);
        test.assertTrue(world.isEmptyBlock(pos), "Refreshing the monument must clear obsolete owned cells");
        world.removeBlock(anchor, false);
        test.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void pickMountedLanternFromItsLowerCell(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        BlockPos src = test.absolutePos(new BlockPos(2, 46, 2));
        BlockPos dst = src.above(8);
        world.removeBlock(src, false);
        world.removeBlock(dst, false);
        BlockState mounted = LanternBlock.withLight(state("glacium_aged_gothic_lantern"), LanternBlock.Light.LOW)
                .setValue(LanternBlock.MOUNT, LanternBlock.Mount.WALL).setValue(LanternBlock.FACING, Direction.WEST);
        world.setBlock(src, mounted, Block.UPDATE_ALL);
        BlockState helper = world.getBlockState(src.below());
        test.assertTrue(helper.getBlock() instanceof LanternPartBlock, "Wall lantern needs a lower helper");
        ItemStack plain = DaedalonBlockPick.pick(world, src.below(), helper, false);
        test.assertTrue(plain.is(mounted.getBlock().asItem()) && plain.getComponentsPatch().isEmpty(), "Middle pick should be a plain lantern");
        ItemStack copy = DaedalonBlockPick.pick(world, src.below(), helper, true);
        world.setBlockAndUpdate(dst.below(), Blocks.OBSIDIAN.defaultBlockState());
        test.assertTrue(place(world, dst, copy.copy()) && world.getBlockState(dst) == mounted,
                "Copied lantern mount and facing must survive beside an obstruction");
        world.removeBlock(dst, false);
        test.assertTrue(world.getBlockState(dst.below()).is(Blocks.OBSIDIAN), "Lantern placement or removal changed the neighbour");
        world.removeBlock(dst.below(), false);
        test.assertTrue(place(world, dst, copy), "Could not place copied lantern in open space");
        test.assertTrue(world.getBlockState(dst) == mounted && LanternPartBlock.isOwnedBy(world.getBlockState(dst.below()), dst.below(), dst),
                "Placed lantern lost its facing, wall mount, brightness or helper");
        test.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void copyAssembledFountainFromItsRim(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        BlockPos src = test.absolutePos(new BlockPos(2, 67, 2));
        BlockPos dst = src.above(12);
        world.removeBlock(src, false);
        world.removeBlock(dst, false);
        BlockState basin = state("aganite_" + FountainBasinBlock.Style.values()[0].idSuffix());
        BlockState plinth = state("aganite_astragalos_plinth");
        world.setBlock(src, basin, Block.UPDATE_ALL);
        FountainBasinBlockEntity source = (FountainBasinBlockEntity)world.getBlockEntity(src);
        for (int i = 0; i < 3; i++) source.addPlinthUse(plinth);
        test.assertTrue(source.bowlCount() == 2, "Fountain fixture must have two bowls");
        BlockPos rim = BlockPos.betweenClosedStream(src.offset(-3, 0, -3), src.offset(3, 0, 3))
                .filter(p -> FountainBasinPartBlock.isOwnedBy(world.getBlockState(p), p, src))
                .findFirst().orElseThrow().immutable();
        ItemStack plain = DaedalonBlockPick.pick(world, rim, world.getBlockState(rim), false);
        test.assertTrue(plain.getComponentsPatch().isEmpty() && plain.is(basin.getBlock().asItem()), "Plain pick from rim must give a clean basin");
        ItemStack copy = DaedalonBlockPick.pick(world, rim, world.getBlockState(rim), true);
        BlockPos highest = BlockPos.betweenClosedStream(src, src.above(16)).filter(p -> FountainBasinPartBlock.isOwnedBy(world.getBlockState(p), p, src))
                .map(BlockPos::immutable).max(java.util.Comparator.comparingInt(BlockPos::getY)).orElseThrow();
        BlockPos upper = dst.offset(highest.subtract(src));
        world.setBlockAndUpdate(upper, Blocks.OBSIDIAN.defaultBlockState());
        test.assertTrue(place(world, dst, copy.copy()), "Copied fountain assembly must fit around existing masonry");
        FountainBasinBlockEntity mixed = (FountainBasinBlockEntity)world.getBlockEntity(dst);
        test.assertTrue(mixed.plinthState() == source.plinthState() && mixed.bowlCount() == 2,
                "Overlapping a neighbouring block changed the copied components");
        world.removeBlock(dst, false);
        test.assertTrue(world.getBlockState(upper).is(Blocks.OBSIDIAN), "Fountain removal removed a foreign block");
        world.removeBlock(upper, false);
        test.assertTrue(place(world, dst, copy), "Copied fountain did not place");
        FountainBasinBlockEntity result = (FountainBasinBlockEntity)world.getBlockEntity(dst);
        test.assertTrue(result.plinthState() == source.plinthState() && result.bowlCount() == 2, "Lost fountain plinth or bowls");
        test.assertTrue(FountainBasinPartBlock.isOwnedBy(world.getBlockState(upper), upper, dst), "Upper helper did not follow the copied bowls");
        test.succeed();
    }

    private static BlockState state(String id) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", id)).defaultBlockState();
    }

    private static boolean place(ServerLevel world, BlockPos pos, ItemStack stack) {
        return ((BlockItem)stack.getItem()).place(new DirectionalPlaceContext(world, pos, Direction.NORTH, stack, Direction.UP)).consumesAction();
    }
}
