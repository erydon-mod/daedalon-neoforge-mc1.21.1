package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.FountainAssemblyLayout;
import com.oliver.daedalon.block.FountainBasinBlock;
import com.oliver.daedalon.block.FountainBasinPartBlock;
import com.oliver.daedalon.block.FountainBowlModel;
import com.oliver.daedalon.block.PlinthBlock;
import com.oliver.daedalon.block.entity.FountainBasinBlockEntity;
import com.oliver.daedalon.item.DaedalonDebugProperties;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.Items;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.FluidTags;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.GameType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/** Real server state, helper-cell, debug-stick and fluid regressions for raised bases. */
public final class RaisedFountainGameTests {
    private static final double EPSILON = 1.0E-5D;
    private static final int MAX_Y = 6;

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void everyBasinKeepsItsWidthAndMovesItsBowlAndContainedWaterUpOneBlock(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(3, 2, 3));
        for (var style : FountainBasinBlock.Style.values()) {
            for (var size : FountainBasinBlock.Size.values()) {
                clear(world, anchor);
                String label = style + " " + size;
                BlockState original = state(style, size);
                context.assertTrue(!original.getValue(FountainBasinBlock.RAISED_BASE), "Existing/default basins stay unraised: " + label);
                context.assertTrue(FountainBasinBlock.baseRise(original) == 0, "Default rise must be zero: " + label);
                BlockState normal = original.setValue(FountainBasinBlock.WATERLOGGED, true);
                world.setBlock(anchor, normal, Block.UPDATE_ALL);
                Map<BlockPos, VoxelShape> collision = collisionCells(world, anchor);
                AABB originalBounds = collisionBounds(collision, 0);
                AABB probe = basinWaterProbe(anchor, style, size, 0);
                double surface = globalContainedSurface(context, world, probe, label);

                BlockState raised = normal.setValue(FountainBasinBlock.RAISED_BASE, true);
                context.assertTrue(((FountainBasinBlock) raised.getBlock()).canChangeSize(world, anchor, raised),
                        "Clear raised basin must fit: " + label);
                world.setBlock(anchor, raised, Block.UPDATE_ALL);
                Map<BlockPos, VoxelShape> raisedCollision = collisionCells(world, anchor);
                AABB raisedBounds = collisionBounds(raisedCollision, 0);
                AABB raisedUpperBounds = collisionBounds(raisedCollision, 1);
                for (var cell : collision.entrySet()) {
                    BlockPos offset = cell.getKey();
                    if (offset.getY() == MAX_Y) {
                        context.assertTrue(cell.getValue().isEmpty(), "The shallow original basin must leave room to rise: " + label);
                        continue;
                    }
                    context.assertTrue(!Shapes.joinIsNotEmpty(cell.getValue(), raisedCollision.get(offset.above()),
                                    BooleanOp.NOT_SAME),
                            "Actual basin collision must move exactly +1 in every helper cell: " + label + " " + offset);
                }
                for (Direction.Axis axis : new Direction.Axis[]{Direction.Axis.X, Direction.Axis.Z}) {
                    near(context, originalBounds.min(axis), raisedUpperBounds.min(axis), label + " unchanged upper min" + axis);
                    near(context, originalBounds.max(axis), raisedUpperBounds.max(axis), label + " unchanged upper max" + axis);
                    context.assertTrue(raisedBounds.min(axis) >= 0.5 - size.modelScale() / 2 - EPSILON
                                    && raisedBounds.max(axis) <= 0.5 + size.modelScale() / 2 + EPSILON,
                            "The authored foundation must stay inside the existing visual footprint: " + label + " " + axis);
                }
                near(context, originalBounds.minY + 1, raisedUpperBounds.minY, label + " upper minimum height");
                near(context, originalBounds.maxY + 1, raisedUpperBounds.maxY, label + " upper maximum height");
                context.assertTrue(Shapes.joinIsNotEmpty(raisedCollision.get(BlockPos.ZERO),
                                Shapes.box(0.45, 0.45, 0.45, 0.55, 0.55, 0.55), BooleanOp.AND),
                        "The raised foundation must fill the former space beneath its centre: " + label);
                near(context, surface + 1, globalContainedSurface(context, world, probe.move(0, 1, 0), label),
                        label + " contained water rise");
                BlockPos oldCell = BlockPos.containing(probe.getCenter().x, probe.minY, probe.getCenter().z);
                context.assertTrue(FountainBasinBlock.containedWaterSurfaceHeight(world, oldCell,
                                world.getBlockState(oldCell), probe) == 0,
                        "The former unraised bowl level must no longer contain bowl water: " + label);
            }
        }
        clear(world, anchor);
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void assembledControlsPreserveOverlappingBuildsTiersAndSavedState(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(3, 2, 3));
        ServerPlayer player = context.makeMockServerPlayerInLevel();
        world.getServer().getPlayerList().getOps().add(new ServerOpListEntry(player.getGameProfile(), 4, false));
        player.setGameMode(GameType.CREATIVE);
        var stick = Items.DEBUG_STICK.getDefaultInstance();
        TestComponents.put(stick, DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT, "raised_base");
        player.setItemInHand(InteractionHand.MAIN_HAND, stick);
        for (var style : FountainBasinBlock.Style.values()) {
            for (var size : FountainBasinBlock.Size.values()) {
                clear(world, anchor);
                String label = style + " " + size;
                BlockState normal = state(style, size).setValue(FountainBasinBlock.WATERLOGGED, true);
                world.setBlock(anchor, normal, Block.UPDATE_ALL);
                var basin = (FountainBasinBlockEntity) world.getBlockEntity(anchor);
                context.assertTrue(basin != null, "Basin controller missing: " + label);
                BlockState plinth = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_astragalos_plinth"))
                        .defaultBlockState().setValue(PlinthBlock.SIZE, PlinthBlock.Size.LARGE)
                        .setValue(PlinthBlock.FACING, Direction.EAST);
                context.assertTrue(basin.addPlinthUse(plinth) == FountainBasinBlockEntity.AdditionResult.PLINTH_ADDED,
                        "Large plinth must attach: " + label);
                context.assertTrue(basin.replaceTierCount(FountainBowlModel.TierCount.THREE), "All three bowls must fit: " + label);
                FountainAssemblyLayout original = basin.layout(normal);
                BlockState raised = normal.setValue(FountainBasinBlock.RAISED_BASE, true);
                FountainAssemblyLayout candidate = basin.layout(raised);
                BlockPos obstruction = newCell(anchor, original, candidate);
                context.assertTrue(obstruction != null, "Regression needs a newly occupied raised cell: " + label);
                world.setBlock(obstruction, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                var savedComponents = basin.saveWithoutMetadata(world.registryAccess());
                useRaisedControl(player, anchor.east());
                context.assertTrue(world.getBlockState(anchor) == raised, "Raised base must be allowed beside an obstruction: " + label);
                context.assertTrue(world.getBlockEntity(anchor) == basin && basin.saveWithoutMetadata(world.registryAccess()).equals(savedComponents),
                        "Obstructed toggle changed paid components/controller: " + label);
                context.assertTrue(world.getBlockState(obstruction).is(Blocks.STONE), "Raising through the neighbouring build replaced masonry: " + label);

                useRaisedControl(player, anchor.east());
                world.setBlock(obstruction, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                useRaisedControl(player, anchor.east());
                context.assertTrue(world.getBlockState(anchor) == raised, "Unobstructed debug-stick toggle failed: " + label);
                context.assertTrue(world.getBlockEntity(anchor) == basin && basin.saveWithoutMetadata(world.registryAccess()).equals(savedComponents),
                        "Raising must preserve the controller and all paid components: " + label);
                FountainAssemblyLayout actual = basin.layout(raised);
                near(context, original.plinth().baseY() + 1, actual.plinth().baseY(), label + " plinth base");
                near(context, original.plinth().connectionY() + 1, actual.plinth().connectionY(), label + " plinth connection");
                context.assertTrue(original.plinth().state() == actual.plinth().state(), "Plinth size/facing changed: " + label);
                context.assertTrue(actual.bowls().size() == 3, "Bowl count changed: " + label);
                for (int i = 0; i < 3; i++) {
                    var oldBowl = original.bowls().get(i);
                    var newBowl = actual.bowls().get(i);
                    context.assertTrue(oldBowl.style() == newBowl.style() && oldBowl.size() == newBowl.size(),
                            "Bowl style/size changed: " + label + " #" + i);
                    near(context, oldBowl.baseY() + 1, newBowl.baseY(), label + " bowl base #" + i);
                    near(context, oldBowl.connectionY() + 1, newBowl.connectionY(), label + " bowl connection #" + i);
                }
                near(context, original.maximumY() + 1, actual.maximumY(), label + " whole assembly height");

                BlockState loadedState = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), NbtUtils.writeBlockState(raised));
                var loaded = new FountainBasinBlockEntity(anchor, loadedState);
                loaded.loadAdditional(savedComponents, world.registryAccess());
                context.assertTrue(loadedState == raised && loaded.saveWithoutMetadata(world.registryAccess()).equals(savedComponents),
                        "Raised/size/water and components must survive state+NBT serialization: " + label);
                near(context, actual.maximumY(), loaded.layout(loadedState).maximumY(), label + " restored assembly height");
                useRaisedControl(player, anchor);
                context.assertTrue(world.getBlockState(anchor) == normal && basin.saveWithoutMetadata(world.registryAccess()).equals(savedComponents),
                        "Returning to the existing height must preserve all state: " + label);
            }
        }
        clear(world, anchor);
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void raisedPartialBaseCellsUseNativeWaterAndRestoreItWhenBroken(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(3, 2, 3));
        for (var style : FountainBasinBlock.Style.values()) {
            for (var size : FountainBasinBlock.Size.values()) {
                clear(world, anchor);
                String label = style + " " + size;
                BlockState dry = state(style, size).setValue(FountainBasinBlock.RAISED_BASE, true);
                world.setBlock(anchor, dry, Block.UPDATE_ALL);
                var partial = new ArrayList<BlockPos>();
                var solid = new ArrayList<BlockPos>();
                var upper = new ArrayList<BlockPos>();
                for (var entry : snapshot(world, anchor).entrySet()) {
                    if (!(entry.getValue().getBlock() instanceof FountainBasinPartBlock)) continue;
                    BlockPos pos = entry.getKey();
                    context.assertTrue(world.getFluidState(pos).isEmpty(), "Dry raised cells must be dry: " + label);
                    if (pos.getY() != anchor.getY()) {
                        upper.add(pos);
                    } else {
                        VoxelShape stone = entry.getValue().getCollisionShape(world, pos);
                        if (!stone.isEmpty() && Shapes.joinIsNotEmpty(Shapes.block(), stone, BooleanOp.ONLY_FIRST)) {
                            partial.add(pos);
                        } else {
                            solid.add(pos);
                        }
                    }
                }
                context.assertTrue(!partial.isEmpty() && !upper.isEmpty(), "Need partial lower and contained-only upper cells: " + label);
                BlockPos rim = partial.get(0);
                SimpleWaterloggedBlock proxy = (SimpleWaterloggedBlock) world.getBlockState(rim).getBlock();
                context.assertTrue(proxy.placeLiquid(world, rim, world.getBlockState(rim), Fluids.WATER.getSource(false)),
                        "Filling through the base must fill the one controlling basin: " + label);
                for (BlockPos pos : partial) {
                    context.assertTrue(world.getFluidState(pos).is(FluidTags.WATER) && world.getFluidState(pos).isSource(),
                            "A wet partial foundation cell must expose ordinary still water: " + label + " " + pos);
                }
                // Filling can add a cell containing only the high bowl's water
                // surface, so include helpers that were absent from the dry view.
                for (var entry : snapshot(world, anchor).entrySet()) {
                    if (entry.getKey().getY() > anchor.getY()
                            && FountainBasinPartBlock.isOwnedBy(entry.getValue(), entry.getKey(), anchor)
                            && !upper.contains(entry.getKey())) upper.add(entry.getKey());
                }
                context.assertTrue(world.getFluidState(anchor).isEmpty(), "The solid controller cell must remain dry: " + label);
                for (BlockPos pos : solid) context.assertTrue(world.getFluidState(pos).isEmpty(), "Solid base cell became water: " + label);
                for (BlockPos pos : upper) context.assertTrue(world.getFluidState(pos).isEmpty(), "Contained upper water must not become a fluid block: " + label);
                globalContainedSurface(context, world, basinWaterProbe(anchor, style, size, 1), label);
                context.assertTrue(proxy.pickupBlock(null, world, rim, world.getBlockState(rim)).is(Items.WATER_BUCKET),
                        "One bucket must drain both the basin and its lower cells: " + label);
                for (BlockPos pos : partial) context.assertTrue(world.getFluidState(pos).isEmpty(), "Drained base cell retained water: " + label);
                context.assertTrue(proxy.placeLiquid(world, rim, world.getBlockState(rim), Fluids.WATER.getSource(false)),
                        "The drained raised base must fill again: " + label);
                world.destroyBlock(anchor, false);
                for (BlockPos pos : partial) context.assertTrue(world.getBlockState(pos).is(Blocks.WATER),
                        "Breaking a wet partial base must restore ordinary water: " + label + " " + pos);
                for (BlockPos pos : solid) context.assertTrue(world.getBlockState(pos).isAir(), "Broken solid/dry base must become air: " + label);
                for (BlockPos pos : upper) context.assertTrue(world.getBlockState(pos).isAir(), "Broken upper contained-only cell must become air: " + label);
                context.assertTrue(world.getBlockState(anchor).isAir(), "Broken solid controller must become air: " + label);
            }
        }
        clear(world, anchor);
        context.succeed();
    }

    private static BlockState state(FountainBasinBlock.Style style, FountainBasinBlock.Size size) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_" + style.idSuffix()))
                .defaultBlockState().setValue(FountainBasinBlock.SIZE, size);
    }

    private static AABB basinWaterProbe(BlockPos anchor, FountainBasinBlock.Style style, FountainBasinBlock.Size size, int rise) {
        return new AABB(anchor.getX() + 0.4, anchor.getY() + rise + style.basinFloorY(size) + 0.02,
                anchor.getZ() + 0.4, anchor.getX() + 0.6,
                anchor.getY() + rise + style.waterSurfaceY(size) + 0.1, anchor.getZ() + 0.6);
    }

    private static double globalContainedSurface(GameTestHelper context, ServerLevel world, AABB probe, String label) {
        BlockPos cell = BlockPos.containing(probe.getCenter().x, probe.minY, probe.getCenter().z);
        double height = FountainBasinBlock.containedWaterSurfaceHeight(world, cell, world.getBlockState(cell), probe);
        context.assertTrue(height > 0, "Contained bowl water was not found in its actual owner cell: " + label);
        return cell.getY() + height;
    }

    private static void useRaisedControl(ServerPlayer player, BlockPos anchor) {
        TestComponents.put(player.getMainHandItem(), DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT, "raised_base");
        Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(anchor), Direction.UP, anchor, false)));
    }

    private static BlockPos newCell(BlockPos anchor, FountainAssemblyLayout oldLayout, FountainAssemblyLayout raised) {
        for (int y = MAX_Y; y >= 0; y--) for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            if (oldLayout.outlinePartShape(x, y, z).isEmpty() && !raised.outlinePartShape(x, y, z).isEmpty()) {
                return anchor.offset(x, y, z);
            }
        }
        return null;
    }

    private static Map<BlockPos, VoxelShape> collisionCells(ServerLevel world, BlockPos anchor) {
        Map<BlockPos, VoxelShape> result = new LinkedHashMap<>();
        for (var entry : snapshot(world, anchor).entrySet()) {
            BlockPos pos = entry.getKey();
            VoxelShape shape = pos.equals(anchor) || FountainBasinPartBlock.isOwnedBy(entry.getValue(), pos, anchor)
                    ? entry.getValue().getCollisionShape(world, pos, CollisionContext.empty()) : Shapes.empty();
            result.put(pos.subtract(anchor), shape);
        }
        return result;
    }

    /** Numeric bounds preserve the width checks without simplifying a giant union. */
    private static AABB collisionBounds(Map<BlockPos, VoxelShape> cells, int minimumCellY) {
        double minX = Double.POSITIVE_INFINITY, minY = minX, minZ = minX;
        double maxX = Double.NEGATIVE_INFINITY, maxY = maxX, maxZ = maxX;
        for (var cell : cells.entrySet()) {
            BlockPos offset = cell.getKey();
            VoxelShape shape = cell.getValue();
            if (offset.getY() < minimumCellY || shape.isEmpty()) continue;
            minX = Math.min(minX, offset.getX() + shape.min(Direction.Axis.X));
            minY = Math.min(minY, offset.getY() + shape.min(Direction.Axis.Y));
            minZ = Math.min(minZ, offset.getZ() + shape.min(Direction.Axis.Z));
            maxX = Math.max(maxX, offset.getX() + shape.max(Direction.Axis.X));
            maxY = Math.max(maxY, offset.getY() + shape.max(Direction.Axis.Y));
            maxZ = Math.max(maxZ, offset.getZ() + shape.max(Direction.Axis.Z));
        }
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private static Map<BlockPos, BlockState> snapshot(ServerLevel world, BlockPos anchor) {
        Map<BlockPos, BlockState> result = new LinkedHashMap<>();
        for (int y = 0; y <= MAX_Y; y++) for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            BlockPos pos = anchor.offset(x, y, z);
            result.put(pos, world.getBlockState(pos));
        }
        return result;
    }

    private static void clear(ServerLevel world, BlockPos anchor) {
        world.setBlock(anchor, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        for (BlockPos pos : snapshot(world, anchor).keySet()) {
            world.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        }
    }

    private static void near(GameTestHelper context, double expected, double actual, String label) {
        context.assertTrue(Math.abs(expected - actual) < EPSILON,
                label + ": expected " + expected + ", found " + actual);
    }
}
