package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.ExedraBlock;
import com.oliver.daedalon.block.DecorOrientation;
import com.oliver.daedalon.item.DaedalonDebugProperties;
import com.oliver.daedalon.registry.DecorMaterial;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.GameType;

public final class ExedraGameTests {
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void widthsFacingsAndDebugStickUseOnlyTheOwnerBlock(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(3, 2, 3));
        ServerPlayer player = context.makeMockServerPlayerInLevel();
        world.getServer().getPlayerList().getOps().add(new ServerOpListEntry(player.getGameProfile(), 4, false));
        player.setGameMode(GameType.CREATIVE);
        ItemStack stick = Items.DEBUG_STICK.getDefaultInstance();
        player.setItemInHand(InteractionHand.MAIN_HAND, stick);
        VoxelShape[][] shared = new VoxelShape[3][4];
        Direction[] facings = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
        for (DecorMaterial material : DecorMaterial.values()) {
            for (boolean aged : new boolean[]{false, true}) {
                String id = material.id() + (aged ? "_aged" : "") + "_exedra";
                Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", id));
                context.assertTrue(block instanceof ExedraBlock, "Missing exedra " + id);
                context.assertTrue(block.defaultBlockState().getValue(ExedraBlock.WIDTH) == 3, "Default must be 3m");
                context.assertTrue(block.getStateDefinition().getPossibleStates().size() == 24, "Width, facing and diagonal orientation states are needed");
                for (int width = 2; width <= 4; width++) {
                    for (int f = 0; f < facings.length; f++) {
                        Direction facing = facings[f];
                        BlockState state = block.defaultBlockState().setValue(ExedraBlock.WIDTH, width).setValue(ExedraBlock.FACING, facing);
                        world.setBlock(anchor, state, Block.UPDATE_ALL);
                        VoxelShape shape = state.getCollisionShape(world, anchor, CollisionContext.empty());
                        var bounds = shape.bounds();
                        boolean alongX = facing.getAxis() == Direction.Axis.Z;
                        double spanX = bounds.maxX - bounds.minX;
                        double spanZ = bounds.maxZ - bounds.minZ;
                        context.assertTrue(Math.abs((alongX ? spanX : spanZ) - width) < 1.0E-6, "Collision width mismatch");
                        context.assertTrue(Math.abs(bounds.maxY - 1.0) < 1.0E-6 && Math.abs(bounds.minY) < 1.0E-6, "Height/ground must stay fixed");
                        double expectedDepth = width * (1.013337 / 1.89977);
                        context.assertTrue(Math.abs((alongX ? spanZ : spanX) - expectedDepth) < 2.0E-6,
                                "Depth must preserve the source footprint proportions");
                        context.assertTrue(world.getBlockEntity(anchor) == null, "Exedra must not allocate a controller");
                        if (shared[width-2][f] == null) shared[width-2][f] = shape;
                        context.assertTrue(shared[width-2][f] == shape, "Materials must share cached collision shapes");
                    }
                }
            }
        }
        Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_exedra"));
        world.setBlock(anchor, block.defaultBlockState(), Block.UPDATE_ALL);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(anchor), Direction.UP, anchor, false);
        // A remembered control absent on this furniture must select width first.
        TestComponents.put(stick, DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT, "offset");
        int expectedWidth = 3;
        for (int i = 0; i < 36; i++) {
            Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
            expectedWidth = expectedWidth == 4 ? 2 : expectedWidth + 1;
            context.assertTrue(world.getBlockState(anchor).getValue(ExedraBlock.WIDTH) == expectedWidth, "Debug width cycle stopped");
        }
        player.setShiftKeyDown(true);
        Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        context.assertTrue(world.getBlockState(anchor).getValue(ExedraBlock.WIDTH) == 2, "Sneak must reverse width cycle");
        player.setShiftKeyDown(false);
        Items.DEBUG_STICK.canAttackBlock(world.getBlockState(anchor), world, anchor, player);
        context.assertTrue("facing".equals(TestComponents.data(stick).getString(DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT)), "Left click must select facing");
        Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        context.assertTrue(world.getBlockState(anchor).getValue(ExedraBlock.FACING) == Direction.SOUTH
                && world.getBlockState(anchor).getValue(ExedraBlock.ORIENTATION) == DecorOrientation.DIAGONAL,
                "Orientation must advance from South to South-west in one 45-degree step");
        for (BlockPos pos : BlockPos.betweenClosed(anchor.offset(-2,0,-2),anchor.offset(2,0,2))) {
            if (!pos.equals(anchor)) context.assertTrue(world.getBlockState(pos).isAir(), "Width edits must not create proxy blocks");
        }
        world.setBlock(anchor, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        context.succeed();
    }
}
