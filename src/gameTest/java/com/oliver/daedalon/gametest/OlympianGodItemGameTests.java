package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.DecorOrientation;
import com.oliver.daedalon.block.StatueBlock;
import com.oliver.daedalon.item.OlympianGodCycle;
import com.oliver.daedalon.item.OlympianGodItem;
import com.oliver.daedalon.registry.ModItems;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.GameType;

import java.util.concurrent.atomic.AtomicReference;

/** Real placement, persisted stack state and creative synchronization for the selector item. */
public final class OlympianGodItemGameTests {
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void everyFinishPlacesTwoCompleteSetsWithoutReplacingAnyRealStatueItem(GameTestHelper context) {
        var world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(30, 3, 30));
        var player = context.makeMockServerPlayerInLevel();
        context.assertTrue(ModItems.olympianGodItems().size() == 56,
                "The selector needs every standard/aged stone and both metals");
        int placements = 0;
        for (Item item : ModItems.olympianGodItems()) {
            context.assertTrue(item instanceof OlympianGodItem && !(item instanceof BlockItem),
                    "Selectors must be item-only so real statue block items remain intact");
            context.assertTrue(ModItems.catalogueItems().contains(item) && !ModItems.blockItems().contains(item),
                    "Selectors belong in Creative without pretending to be registered blocks");
            var selector = (OlympianGodItem) item;
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
            context.assertTrue(!BuiltInRegistries.BLOCK.containsKey(id), "The selector must not register a duplicate world block");
            String prefix = id.getPath().substring(0, id.getPath().length() - ("_" + OlympianGodItem.ID_SUFFIX).length());
            ItemStack stack = item.getDefaultInstance();
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            for (int placed = 0; placed < 24; placed++) {
                clearTarget(context, anchor);
                String subject = OlympianGodCycle.SUBJECTS.get(placed % 12);
                ResourceLocation targetId = ResourceLocation.fromNamespaceAndPath("daedalon", prefix + "_" + subject + "_statue");
                Item actualItem = BuiltInRegistries.ITEM.get(targetId);
                context.assertTrue(selector.nextStatueItem(stack) == actualItem,
                        "Next target must keep its material and the approved order: " + id + " / " + placed);
                context.assertTrue(use(player, InteractionHand.MAIN_HAND, anchor).consumesAction(),
                        "Ordinary clear-space placement failed: " + id + " / " + placed);
                var state = world.getBlockState(anchor);
                context.assertTrue(BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(targetId),
                        "The selector placed the wrong real statue: " + id + " / " + placed);
                context.assertTrue(state.getBlock().asItem() == actualItem && state.getBlock().asItem() != selector,
                        "Pick/drop identity must remain the original real statue item: " + targetId);
                context.assertTrue(OlympianGodItem.nextIndex(stack) == (placed + 1) % 12 && stack.getCount() == 1,
                        "Creative must advance exactly once without consuming the selector: " + id + " / " + placed);
                if (placed == 6) {
                    stack = ItemStack.parse(context.getLevel().registryAccess(), stack.save(context.getLevel().registryAccess())).orElseThrow();
                    player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                    context.assertTrue(OlympianGodItem.nextIndex(stack) == 7,
                            "Saving/reloading a partially placed set must preserve its cursor: " + id);
                }
                placements++;
            }
            context.assertTrue(selector.nextStatueItem(stack) == BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("daedalon", prefix + "_zeus_statue")),
                    "Both complete sets must wrap back to Zeus: " + id);
        }
        clearTarget(context, anchor);
        world.removeBlock(anchor.below(), false);
        context.assertTrue(placements == 1344, "Cover all 56 finishes with two complete twelve-god cycles");
        System.out.println("DAEDALON_OLYMPIAN_SELECTOR passed finishes=56 placements=" + placements + " sets=112");
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void separatePlayersStacksAndHandsKeepIndependentSavedCursorsAndPublishCreativeUpdates(GameTestHelper context) {
        BlockPos anchor = context.absolutePos(new BlockPos(30, 3, 30));
        ServerPlayer first = context.makeMockServerPlayerInLevel();
        ServerPlayer second = context.makeMockServerPlayerInLevel();
        OlympianGodItem item = selector("glacium");
        ItemStack firstStack = item.getDefaultInstance(), secondStack = item.getDefaultInstance();
        first.setItemInHand(InteractionHand.MAIN_HAND, firstStack);
        second.setItemInHand(InteractionHand.MAIN_HAND, secondStack);
        var synchronizedStack = new AtomicReference<ItemStack>();
        ContainerListener listener = new ContainerListener() {
            @Override public void slotChanged(AbstractContainerMenu handler, int slot, ItemStack stack) {
                if (stack.is(item)) synchronizedStack.set(stack.copy());
            }
            @Override public void dataChanged(AbstractContainerMenu handler, int property, int value) { }
        };
        first.containerMenu.addSlotListener(listener);
        clearTarget(context, anchor);
        context.assertTrue(use(first, InteractionHand.MAIN_HAND, anchor).consumesAction(), "First player's Zeus must place");
        context.assertTrue(OlympianGodItem.nextIndex(firstStack) == 1 && OlympianGodItem.nextIndex(secondStack) == 0,
                "One player must not advance another player's fresh selector");
        context.assertTrue(synchronizedStack.get() != null && OlympianGodItem.nextIndex(synchronizedStack.get()) == 1,
                "Creative placement must publish changed cursor NBT even when stack count stays the same");
        clearTarget(context, anchor);
        context.assertTrue(use(second, InteractionHand.MAIN_HAND, anchor).consumesAction()
                        && BuiltInRegistries.BLOCK.getKey(context.getLevel().getBlockState(anchor).getBlock()).getPath().equals("glacium_zeus_statue"),
                "The second player must still start with Zeus");
        ItemStack restored = ItemStack.parse(context.getLevel().registryAccess(), firstStack.save(context.getLevel().registryAccess())).orElseThrow();
        first.setItemInHand(InteractionHand.MAIN_HAND, restored);
        clearTarget(context, anchor);
        context.assertTrue(use(first, InteractionHand.MAIN_HAND, anchor).consumesAction()
                        && BuiltInRegistries.BLOCK.getKey(context.getLevel().getBlockState(anchor).getBlock()).getPath().equals("glacium_hera_statue"),
                "A reloaded held selector must continue with Hera");
        context.assertTrue(OlympianGodItem.nextIndex(restored) == 2 && OlympianGodItem.nextIndex(secondStack) == 1,
                "Saved progress must remain per stack rather than per item type");
        ItemStack offhand = item.getDefaultInstance();
        first.setItemInHand(InteractionHand.OFF_HAND, offhand);
        clearTarget(context, anchor);
        context.assertTrue(use(first, InteractionHand.OFF_HAND, anchor).consumesAction() && OlympianGodItem.nextIndex(offhand) == 1
                        && OlympianGodItem.nextIndex(restored) == 2,
                "Offhand must have its own cursor and leave the main hand unchanged");
        first.containerMenu.removeSlotListener(listener);
        clearTarget(context, anchor);
        context.getLevel().removeBlock(anchor.below(), false);
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void failedPlacementDoesNotAdvanceOrConsumeAndNormalPlacementNbtAndSurvivalCountsRemainValid(GameTestHelper context) {
        var world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(30, 3, 30));
        var player = context.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        OlympianGodItem item = selector("bronze");
        ItemStack stack = new ItemStack(item, 3);
        TestComponents.put(stack, "SelectorMarker", "preserve-me");
        TestComponents.state(stack, "size", "large");
        TestComponents.state(stack, "offset", "true");
        TestComponents.state(stack, "orientation", "diagonal");
        TestComponents.state(stack, "facing", "east");
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        clearTarget(context, anchor);
        world.setBlock(anchor, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        var beforeFailure = stack.save(context.getLevel().registryAccess());
        context.assertTrue(!use(player, InteractionHand.MAIN_HAND, anchor).consumesAction(), "Occupied placement must fail normally");
        context.assertTrue(beforeFailure.equals(stack.save(context.getLevel().registryAccess())) && stack.getCount() == 3,
                "Failed placement must leave the complete held stack and cursor untouched");
        clearTarget(context, anchor);
        context.assertTrue(use(player, InteractionHand.MAIN_HAND, anchor).consumesAction(), "Cleared placement must accept Zeus");
        var state = world.getBlockState(anchor);
        context.assertTrue(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().equals("bronze_zeus_statue")
                        && state.getValue(StatueBlock.SIZE) == StatueBlock.StatueSize.LARGE && state.getValue(StatueBlock.OFFSET)
                        && state.getValue(StatueBlock.ORIENTATION) == DecorOrientation.DIAGONAL && state.getValue(StatueBlock.FACING) == Direction.EAST,
                "Normal block state component size, offset and eight-way pose must reach the actual statue");
        context.assertTrue(stack.getCount() == 2 && OlympianGodItem.nextIndex(stack) == 1,
                "Survival must consume exactly one selector unit and advance once");
        context.assertTrue(player.getMainHandItem() == stack && TestComponents.data(stack).getString("SelectorMarker").equals("preserve-me"),
                "Delegation must not replace the held item or erase unrelated selector data");
        TestComponents.put(stack, OlympianGodItem.NEXT_OLYMPIAN_NBT, Integer.MAX_VALUE);
        clearTarget(context, anchor);
        context.assertTrue(use(player, InteractionHand.MAIN_HAND, anchor).consumesAction()
                        && BuiltInRegistries.BLOCK.getKey(world.getBlockState(anchor).getBlock()).getPath().equals("bronze_zeus_statue")
                        && stack.getCount() == 1 && OlympianGodItem.nextIndex(stack) == 1,
                "Malformed saved progress must safely restart at Zeus and retain normal consumption");
        clearTarget(context, anchor);
        context.assertTrue(use(player, InteractionHand.MAIN_HAND, anchor).consumesAction() && stack.isEmpty(),
                "The last survival unit must place normally and leave an empty hand");
        clearTarget(context, anchor);
        world.removeBlock(anchor.below(), false);
        context.succeed();
    }

    private static OlympianGodItem selector(String prefix) {
        return (OlympianGodItem) BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("daedalon", prefix + "_" + OlympianGodItem.ID_SUFFIX));
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void sideClicksCycleEveryFinishInPlaceAndPreservePoseAndHeldProgress(GameTestHelper context) {
        var world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(30, 3, 30));
        var player = context.makeMockServerPlayerInLevel();
        // A tool in another finish must preserve the clicked statue's finish.
        ItemStack tool = new ItemStack(selector("bronze"), 3);
        TestComponents.put(tool, OlympianGodItem.NEXT_OLYMPIAN_NBT, 7);
        TestComponents.put(tool, "Marker", "unchanged");
        player.setItemInHand(InteractionHand.OFF_HAND, tool);
        var heldBefore = tool.save(context.getLevel().registryAccess());
        int swaps = 0;
        int finishes = 0;
        Direction[] facings = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
        for (Item item : ModItems.olympianGodItems()) {
            String path = BuiltInRegistries.ITEM.getKey(item).getPath();
            String prefix = path.substring(0, path.length() - ("_" + OlympianGodItem.ID_SUFFIX).length());
            var first = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", prefix + "_zeus_statue"));
            for (int pose = 0; pose < 8; pose++) {
                var size = StatueBlock.StatueSize.values()[(finishes + pose) % 3];
                Direction facing = facings[pose / 2];
                boolean offset = (finishes + pose) % 2 == 0;
                var orientation = pose % 2 == 0 ? DecorOrientation.STRAIGHT : DecorOrientation.DIAGONAL;
                world.setBlock(anchor, first.defaultBlockState().setValue(StatueBlock.SIZE, size)
                        .setValue(StatueBlock.FACING, facing).setValue(StatueBlock.OFFSET, offset)
                        .setValue(StatueBlock.ORIENTATION, orientation), Block.UPDATE_ALL);
                DiagonalDecorGameTests.assertRenderedFront(context, world.getBlockState(anchor));
                for (boolean backwards : new boolean[]{false, true}) {
                    player.setShiftKeyDown(backwards);
                    for (int step = 1; step <= 12; step++) {
                        context.assertTrue(useSide(player, InteractionHand.OFF_HAND, anchor).consumesAction(), "A side click must swap " + prefix);
                        var after = world.getBlockState(anchor);
                        String expected = prefix + "_" + OlympianGodCycle.subject(Math.floorMod(backwards ? -step : step, 12)) + "_statue";
                        context.assertTrue(BuiltInRegistries.BLOCK.getKey(after.getBlock()).getPath().equals(expected)
                                        && after.getValue(StatueBlock.SIZE) == size && after.getValue(StatueBlock.FACING) == facing
                                        && after.getValue(StatueBlock.OFFSET) == offset && after.getValue(StatueBlock.ORIENTATION) == orientation,
                                "Swapping must retain finish, size, offset and eight-way facing: " + expected);
                        DiagonalDecorGameTests.assertRenderedFront(context, after);
                        context.assertTrue(heldBefore.equals(tool.save(context.getLevel().registryAccess())),
                                "Editing must not consume or advance the independent placement selector");
                        swaps++;
                    }
                }
            }
            finishes++;
        }
        context.assertTrue(finishes == 56 && swaps == 10752,
                "Exercise forward/reverse cycles in all eight directions and every finish");
        world.removeBlock(anchor, false);
        System.out.println("DAEDALON_OLYMPIAN_SIDE_SWAP passed finishes=56 swaps=" + swaps);
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void sideEditingRespectsAdventureAndSneakingAndNeverConsumesSurvivalTool(GameTestHelper context) {
        var world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(30, 3, 30));
        var player = context.makeMockServerPlayerInLevel();
        ItemStack tool = selector("glacium").getDefaultInstance();
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        var zeus = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", "silver_zeus_statue")).defaultBlockState()
                .setValue(StatueBlock.SIZE, StatueBlock.StatueSize.LARGE);
        world.setBlock(anchor, zeus, Block.UPDATE_ALL);
        player.setGameMode(GameType.ADVENTURE);
        context.assertTrue(!useSide(player, InteractionHand.MAIN_HAND, anchor).consumesAction() && world.getBlockState(anchor) == zeus,
                "An adventure player must not edit a statue");
        UseOnContext restricted = new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(anchor).add(.5, 0, 0), Direction.EAST, anchor, false));
        context.assertTrue(!tool.getItem().useOn(restricted).consumesAction() && world.getBlockState(anchor) == zeus,
                "The editor's own permission guard must reject Adventure even when called directly");
        player.setGameMode(GameType.SURVIVAL);
        player.setShiftKeyDown(true);
        context.assertTrue(useSide(player, InteractionHand.MAIN_HAND, anchor).consumesAction()
                        && BuiltInRegistries.BLOCK.getKey(world.getBlockState(anchor).getBlock()).getPath().equals("silver_dionysus_statue"),
                "Sneaking must go backwards from Zeus to Dionysus in the clicked finish");
        player.setShiftKeyDown(false);
        context.assertTrue(useSide(player, InteractionHand.MAIN_HAND, anchor).consumesAction() && world.getBlockState(anchor) == zeus,
                "Forward editing must wrap Dionysus back to Zeus");
        context.assertTrue(tool.getCount() == 1 && OlympianGodItem.nextIndex(tool) == 0 && tool.getComponentsPatch().isEmpty(),
                "Survival editing must leave count and the fresh placement cursor unchanged");
        player.setGameMode(GameType.CREATIVE);
        // The fitted statue can end below the nominal three-block cell boundary.
        // Aim at the top face of its actual outline, as the player's raycast does.
        var crown = zeus.getShape(world, anchor).toAabbs().stream()
                .max(java.util.Comparator.comparingDouble(box -> box.maxY)).orElseThrow();
        Vec3 hit = Vec3.atLowerCornerOf(anchor).add(crown.getCenter().x, crown.maxY, crown.getCenter().z);
        UseOnContext top = new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(hit, Direction.UP, anchor, false));
        context.assertTrue(tool.useOn(top).consumesAction() && world.getBlockState(anchor) == zeus
                        && BuiltInRegistries.BLOCK.getKey(world.getBlockState(anchor.above(3)).getBlock()).getPath().equals("glacium_zeus_statue")
                        && OlympianGodItem.nextIndex(tool) == 1,
                "A top click must place the selected statue on the crown and advance placement, not edit the support"
                        + " (height " + crown.maxY + ", block " + world.getBlockState(anchor.above(3))
                        + ", cursor " + OlympianGodItem.nextIndex(tool) + ")");
        world.removeBlock(anchor.above(3), false);
        world.removeBlock(anchor, false);
        context.succeed();
    }

    private static net.minecraft.world.InteractionResult useSide(ServerPlayer player, InteractionHand hand, BlockPos anchor) {
        return player.getItemInHand(hand).useOn(new UseOnContext(player, hand,
                new BlockHitResult(Vec3.atCenterOf(anchor).add(.5, 0, 0), Direction.EAST, anchor, false)));
    }

    private static void clearTarget(GameTestHelper context, BlockPos anchor) {
        context.getLevel().setBlock(anchor, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        context.getLevel().setBlock(anchor.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
    }

    private static net.minecraft.world.InteractionResult use(ServerPlayer player, InteractionHand hand, BlockPos anchor) {
        BlockPos support = anchor.below();
        return player.getItemInHand(hand).useOn(new UseOnContext(player, hand,
                new BlockHitResult(Vec3.atLowerCornerOf(support).add(.5, 1, .5), Direction.UP, support, false)));
    }
}
