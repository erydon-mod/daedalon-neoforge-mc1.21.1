package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.AnthophorosBlock;
import com.oliver.daedalon.item.DaedalonDebugProperties;
import com.oliver.daedalon.registry.ModBlocks;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.Items;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.GameType;

public final class AnthophorosGameTests {
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void hollowWidthsAndBronzeShareStaticShapesAndReliableControls(GameTestHelper context) {
        var world = context.getLevel();
        var anchor = context.absolutePos(new BlockPos(3, 2, 3));
        var player = context.makeMockServerPlayerInLevel();
        world.getServer().getPlayerList().getOps().add(new ServerOpListEntry(player.getGameProfile(), 4, false));
        player.setGameMode(GameType.CREATIVE);
        var stick = Items.DEBUG_STICK.getDefaultInstance();
        player.setItemInHand(InteractionHand.MAIN_HAND, stick);
        var hit = new BlockHitResult(Vec3.atCenterOf(anchor), Direction.UP, anchor, false);
        var blocks = ModBlocks.blocks().stream().filter(b -> b instanceof AnthophorosBlock).toList();
        context.assertTrue(blocks.size() == 55, "All 54 stones/aged and bronze must register");
        VoxelShape[][] cached = new VoxelShape[3][4];
        Direction[] facings = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
        for (var block : blocks) {
            context.assertTrue(block.defaultBlockState().getValue(AnthophorosBlock.WIDTH) == 3, "Default width must be 3m");
            context.assertTrue(block.defaultBlockState().getValue(AnthophorosBlock.CONTENTS) == AnthophorosBlock.Contents.EMPTY,
                    "Existing planters and new placements must default to empty");
            context.assertTrue(block.getStateDefinition().getPossibleStates().size() == 36, "Width, facing and three exclusive contents are needed");
            for (int width = 2; width <= 4; width++) {
                for (int f = 0; f < facings.length; f++) {
                    var state = block.defaultBlockState().setValue(AnthophorosBlock.WIDTH, width).setValue(AnthophorosBlock.FACING, facings[f]);
                    world.setBlock(anchor, state, Block.UPDATE_ALL);
                    var shape = state.getCollisionShape(world, anchor);
                    var bounds = shape.bounds();
                    boolean alongX = facings[f].getAxis() == Direction.Axis.Z;
                    double spanX = bounds.maxX - bounds.minX;
                    double spanZ = bounds.maxZ - bounds.minZ;
                    context.assertTrue(Math.abs((alongX ? spanX : spanZ) - width) < 1e-6, "Width mismatch");
                    context.assertTrue(Math.abs((alongX ? spanZ : spanX) - AnthophorosBlock.DEPTH) < 1e-6, "Depth must not scale");
                    context.assertTrue(bounds.minY == 0 && bounds.maxY == 1, "Height must stay 1m");
                    if (cached[width-2][f] == null) cached[width-2][f] = shape;
                    context.assertTrue(cached[width-2][f] == shape, "Every finish must reuse cached shapes");
                    var floorHit = shape.clip(Vec3.atLowerCornerOf(anchor).add(.5, 2, .5), Vec3.atLowerCornerOf(anchor).add(.5, 0, .5), anchor);
                    context.assertTrue(floorHit != null && Math.abs(floorHit.getLocation().y - anchor.getY() - AnthophorosBlock.FLOOR_HEIGHT) <= 1.0/32,
                            "Interior must remain hollow and selectable down to the floor");
                    for (var contents : AnthophorosBlock.Contents.values()) {
                        var filled = state.setValue(AnthophorosBlock.CONTENTS, contents);
                        world.setBlock(anchor, filled, Block.UPDATE_ALL);
                        var contentShape = filled.getCollisionShape(world, anchor);
                        context.assertTrue(filled.getShape(world, anchor) == contentShape,
                                "Selection must follow the same planter and solid fill as movement");
                        if (contents == AnthophorosBlock.Contents.EARTH) {
                            var earth = contentShape.clip(Vec3.atLowerCornerOf(anchor).add(.5,2,.5), Vec3.atLowerCornerOf(anchor).add(.5,0,.5), anchor);
                            context.assertTrue(earth != null && Math.abs(earth.getLocation().y-anchor.getY()
                                    - com.oliver.daedalon.block.AnthophorosFillProfile.forWidth(width).surfaceY())<1e-6,
                                    "The earthen surface must be solid at the rendered fill height");
                        } else {
                            context.assertTrue(contentShape == shape,"An empty or water-filled planter must retain its hollow shape");
                        }
                        context.assertTrue(world.getFluidState(anchor).isEmpty(),
                                "Contained water must not become a spilling world fluid");
                    }
                    context.assertTrue(world.getBlockEntity(anchor) == null, "No controller is needed");
                }
            }
            world.setBlock(anchor, block.defaultBlockState(), Block.UPDATE_ALL);
            TestComponents.put(stick, DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT, "waterlogged");
            int expected = 3;
            for (int i = 0; i < 12; i++) {
                Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
                expected = expected == 4 ? 2 : expected + 1;
                context.assertTrue(world.getBlockState(anchor).getValue(AnthophorosBlock.WIDTH) == expected, "Width control stopped");
            }
            player.setShiftKeyDown(true);
            Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
            context.assertTrue(world.getBlockState(anchor).getValue(AnthophorosBlock.WIDTH) == 2, "Sneak must reverse width");
            player.setShiftKeyDown(false);
            Items.DEBUG_STICK.canAttackBlock(world.getBlockState(anchor), world, anchor, player);
            Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
            context.assertTrue(world.getBlockState(anchor).getValue(AnthophorosBlock.FACING) == Direction.WEST, "Facing must cycle independently");
            Items.DEBUG_STICK.canAttackBlock(world.getBlockState(anchor), world, anchor, player);
            for (var contents : new AnthophorosBlock.Contents[]{AnthophorosBlock.Contents.EARTH,
                    AnthophorosBlock.Contents.WATER, AnthophorosBlock.Contents.EMPTY}) {
                Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
                var changed = world.getBlockState(anchor);
                context.assertTrue(changed.getValue(AnthophorosBlock.CONTENTS) == contents, "Contents must cycle Empty, Earth, Water");
                context.assertTrue(changed.getValue(AnthophorosBlock.WIDTH) == 2 && changed.getValue(AnthophorosBlock.FACING) == Direction.WEST,
                        "Changing contents must preserve width and facing");
            }
        }
        for (BlockPos pos : BlockPos.betweenClosed(anchor.offset(-2,0,-2),anchor.offset(2,0,2))) {
            if (!pos.equals(anchor)) context.assertTrue(world.getBlockState(pos).isAir(), "No hidden neighbour writes");
        }
        world.setBlock(anchor, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void bucketAndEarthInteractionsKeepContentsExclusive(GameTestHelper context) {
        var world = context.getLevel();
        var anchor = context.absolutePos(new BlockPos(3, 2, 3));
        var player = context.makeMockServerPlayerInLevel();
        var hit = new BlockHitResult(Vec3.atCenterOf(anchor), Direction.UP, anchor, false);
        var planter = (AnthophorosBlock) ModBlocks.blocks().stream()
                .filter(block -> block instanceof AnthophorosBlock).findFirst().orElseThrow();
        for (int width = 2; width <= 4; width++) {
            for (var facing : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
                var empty = planter.defaultBlockState().setValue(AnthophorosBlock.WIDTH, width).setValue(AnthophorosBlock.FACING, facing);
                world.setBlock(anchor, empty, Block.UPDATE_ALL);
                context.assertTrue(planter.pickupBlock(null, world, anchor, empty).isEmpty(), "Empty planter must not supply a water bucket");
                context.assertTrue(!planter.placeLiquid(world, anchor, empty, Fluids.LAVA.defaultFluidState()),
                        "Only water can fill a planter");
                context.assertTrue(planter.placeLiquid(world, anchor, empty, Fluids.WATER.getSource(false)),
                        "Water bucket path must fill the empty planter");
                var water = world.getBlockState(anchor);
                context.assertTrue(water.getValue(AnthophorosBlock.CONTENTS) == AnthophorosBlock.Contents.WATER,
                        "Water fill must select exactly the water contents");
                context.assertTrue(!planter.placeLiquid(world, anchor, water, Fluids.WATER.getSource(false)),
                        "Already filled planter must reject another bucket");
                player.setItemInHand(InteractionHand.MAIN_HAND, Items.DIRT.getDefaultInstance());
                context.assertTrue(!planter.useItemOn(player.getMainHandItem(), water, world, anchor, player, InteractionHand.MAIN_HAND, hit).consumesAction(),
                        "Earth must not replace contained water");
                context.assertTrue(world.getBlockState(anchor).equals(water), "Rejected earth must preserve water");
                context.assertTrue(planter.pickupBlock(null, world, anchor, water).is(Items.WATER_BUCKET),
                        "Bucket drain must return the water bucket");
                context.assertTrue(world.getBlockState(anchor).equals(empty), "Draining must preserve width and facing");
                context.assertTrue(planter.pickupBlock(null, world, anchor, world.getBlockState(anchor)).isEmpty(),
                        "The drained planter must not supply a second bucket");

                for (var dirt : new net.minecraft.world.item.Item[]{Items.DIRT, Items.COARSE_DIRT, Items.ROOTED_DIRT}) {
                    player.setItemInHand(InteractionHand.MAIN_HAND, dirt.getDefaultInstance());
                    context.assertTrue(planter.useItemOn(player.getMainHandItem(), world.getBlockState(anchor), world, anchor, player, InteractionHand.MAIN_HAND, hit).consumesAction(),
                            "Supported earth items must fill an empty planter");
                    var earth = world.getBlockState(anchor);
                    context.assertTrue(earth.getValue(AnthophorosBlock.CONTENTS) == AnthophorosBlock.Contents.EARTH,
                            "Earth fill must select exactly the earth contents");
                    context.assertTrue(!planter.placeLiquid(world, anchor, earth, Fluids.WATER.getSource(false)),
                            "Water must not replace earth");
                    context.assertTrue(planter.pickupBlock(null, world, anchor, earth).isEmpty(), "Earth must not yield a water bucket");
                    context.assertTrue(world.getBlockState(anchor).equals(earth), "Rejected fluid actions must preserve earth");
                    player.setItemInHand(InteractionHand.MAIN_HAND, Items.IRON_SHOVEL.getDefaultInstance());
                    context.assertTrue(planter.useItemOn(player.getMainHandItem(), earth, world, anchor, player, InteractionHand.MAIN_HAND, hit).consumesAction(),
                            "A shovel must remove earth");
                    context.assertTrue(world.getBlockState(anchor).equals(empty), "Removing earth must preserve width and facing");
                }
                context.assertTrue(world.getFluidState(anchor).isEmpty(), "Contents must never expose a world fluid");
                context.assertTrue(world.getBlockEntity(anchor) == null, "Contents must not allocate a controller");
            }
        }
        for (BlockPos pos : BlockPos.betweenClosed(anchor.offset(-2,0,-2), anchor.offset(2,0,2))) {
            if (!pos.equals(anchor)) context.assertTrue(world.getBlockState(pos).isAir(), "Contained fills must not write neighbours");
        }
        world.setBlock(anchor, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        context.succeed();
    }
}
