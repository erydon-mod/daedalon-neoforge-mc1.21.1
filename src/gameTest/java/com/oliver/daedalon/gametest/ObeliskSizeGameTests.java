package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.DecorAssemblySelection;
import com.oliver.daedalon.block.DecorPreviewBounds;
import com.oliver.daedalon.block.DecorShapeTransforms;
import com.oliver.daedalon.block.ObeliskPartBlock;
import com.oliver.daedalon.block.ObeliskPartsGeometry;
import com.oliver.daedalon.block.SizedDecorBlock;
import com.oliver.daedalon.item.DaedalonDebugProperties;
import com.oliver.daedalon.registry.ModBlocks;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.Items;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ClipContext;

/** Real shared-size, helper collision, blocked editing and placement regressions. */
public final class ObeliskSizeGameTests {
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void allFinishesUseThreeSizesAndShareCompleteFiveBlockInteractionCells(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(3, 2, 3));
        int variants = 0;
        for (Block block : ModBlocks.blocks()) {
            if (!(block instanceof SizedDecorBlock)) continue;
            context.assertTrue(block.defaultBlockState().getValue(SizedDecorBlock.SIZE) == SizedDecorBlock.Size.MEDIUM,
                    "Obelisks must default to the three-block Medium size");
            context.assertTrue(block.getStateDefinition().getPossibleStates().size() == 24, "Every finish needs three sizes, two offsets and four directions");
            var saved = NbtUtils.writeBlockState(block.defaultBlockState());
            saved.getCompound("Properties").putString("size", "extra_large");
            var migrated = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), saved);
            context.assertTrue(migrated.getValue(SizedDecorBlock.SIZE) == SizedDecorBlock.Size.LARGE
                            && "large".equals(NbtUtils.writeBlockState(migrated).getCompound("Properties").getString("size")),
                    "Unpublished Extra Large saves must read and resave as Large without a fourth choice");
            for (var size : new SizedDecorBlock.Size[]{SizedDecorBlock.Size.SMALL, SizedDecorBlock.Size.MEDIUM}) {
                BlockState state = block.defaultBlockState().setValue(SizedDecorBlock.SIZE, size);
                var collision = state.getCollisionShape(world, anchor);
                context.assertTrue(collision == SizedDecorBlock.fullShape(size), "Smaller sizes reuse their complete cached collision");
                context.assertTrue(Math.abs(collision.max(Direction.Axis.Y) - 3 * size.scale()) < 1e-6,
                        "Small and Medium must use their approved two- and three-block heights");
            }
            BlockState xl = block.defaultBlockState().setValue(SizedDecorBlock.SIZE, SizedDecorBlock.Size.LARGE);
            clear(world, anchor);
            world.setBlock(anchor, xl, Block.UPDATE_ALL);
            context.assertTrue(SizedDecorBlock.fullShape(SizedDecorBlock.Size.LARGE).max(Direction.Axis.Y) == 5,
                    "Large must be exactly five blocks high");
            context.assertTrue(DecorAssemblySelection.cells(world, anchor).size() == 13,
                    "Axiom assembly selection must include the owner and the twelve physical helpers");
            double volume = 0;
            for (BlockPos offset : ObeliskPartsGeometry.offsets()) {
                BlockPos pos = anchor.offset(offset);
                BlockState state = world.getBlockState(pos);
                // The authored foot occupies a 3x3 base. The taper stays inside its central cell at every higher level.
                if (offset.getY() > 0 && (offset.getX() != 0 || offset.getZ() != 0)) {
                    context.assertTrue(state.isAir(), "The taper must leave neighbouring cells available");
                    continue;
                }
                context.assertTrue(pos.equals(anchor) || ObeliskPartBlock.isOwnedBy(state, pos, anchor),
                        "The five-block model must own each occupied cell");
                var collision = state.getCollisionShape(world, pos, CollisionContext.empty());
                context.assertTrue(collision == ObeliskPartsGeometry.collision(offset.getX(), offset.getY(), offset.getZ()),
                        "All materials must reuse the same cached local collision");
                context.assertTrue(state.getShape(world, pos) == collision,
                        "Large outline rays must stay in the same local cell as physical collision");
                var bounds = collision.bounds();
                context.assertTrue(bounds.minX >= 0 && bounds.maxX <= 1 && bounds.minY >= 0 && bounds.maxY <= 1
                                && bounds.minZ >= 0 && bounds.maxZ <= 1,
                        "Each physical collision cell must stay within its own block");
                volume += volume(collision);
                if (!pos.equals(anchor)) context.assertTrue(!state.shouldSpawnTerrainParticles()
                                && state.getLightBlock(null, pos) == 0 && state.propagatesSkylightDown(null, pos),
                        "Invisible cells must be debris-free and safe for asynchronous lighting");
            }
            context.assertTrue(Math.abs(volume - volume(SizedDecorBlock.fullShape(xl))) < 1e-8,
                    "Clipping the authored profile into world cells must preserve its volume");
            variants++;
        }
        context.assertTrue(variants == 55, "Cover all 27 stone materials, aged forms and Bronze");
        clear(world, anchor);
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void blockedGrowthAndHelperDebuggingPreserveNeighbouringBuilds(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(3, 2, 3));
        clear(world, anchor);
        var block = requireObelisk("aganite_obeliskos_monument");
        BlockState medium = block.defaultBlockState().setValue(SizedDecorBlock.SIZE, SizedDecorBlock.Size.MEDIUM);
        world.setBlock(anchor, medium, Block.UPDATE_ALL);
        BlockPos obstruction = anchor.above(4);
        world.setBlock(obstruction, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        ServerPlayer player = operator(context);
        player.setItemInHand(InteractionHand.MAIN_HAND, Items.DEBUG_STICK.getDefaultInstance());
        editSize(player, anchor);
        context.assertTrue(world.getBlockState(anchor).getValue(SizedDecorBlock.SIZE) == SizedDecorBlock.Size.LARGE
                        && world.getBlockState(obstruction).is(Blocks.STONE),
                "Growth must preserve neighbouring blocks");
        world.setBlock(anchor, medium, Block.UPDATE_ALL);
        world.setBlock(obstruction, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        editSize(player, anchor);
        context.assertTrue(world.getBlockState(anchor).getValue(SizedDecorBlock.SIZE) == SizedDecorBlock.Size.LARGE,
                "A clear enlargement must reach the five-block Large size");
        BlockPos rim = anchor.above(4);
        context.assertTrue(DecorAssemblySelection.cells(world, rim).size() == 13,
                "Selection from an upper overhanging cell must resolve the complete assembly");
        for (int[] direction : new int[][]{{1, 0}, {0, 1}, {-1, 0}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
            Vec3 centre = Vec3.atBottomCenterOf(anchor).add(0, 4.5, 0);
            Vec3 start = centre.add(direction[0] * 3, 0, direction[1] * 3);
            Vec3 end = centre.add(direction[0] * -.5, 0, direction[1] * -.5);
            var hit = world.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE,
                    ClipContext.Fluid.NONE, player));
            context.assertTrue(world.getBlockState(hit.getBlockPos()).getBlock() instanceof ObeliskPartBlock,
                    "Every side and diagonal ray above the owner must reach the actual five-block model");
            Vec3 point = hit.getLocation();
            BlockPos cell = hit.getBlockPos();
            context.assertTrue(point.x >= cell.getX() - 1e-6 && point.x <= cell.getX() + 1 + 1e-6
                            && point.y >= cell.getY() - 1e-6 && point.y <= cell.getY() + 1 + 1e-6
                            && point.z >= cell.getZ() - 1e-6 && point.z <= cell.getZ() + 1 + 1e-6,
                    "The reported hit must belong to its real packet/collision cell");
        }
        editSize(player, rim);
        context.assertTrue(world.getBlockState(anchor).getValue(SizedDecorBlock.SIZE) == SizedDecorBlock.Size.SMALL,
                "Debugging an upper cell must edit its owner and wrap to Small");
        context.assertTrue(DecorAssemblySelection.cells(world, anchor).isEmpty(), "Small obelisks stay owner-only");
        for (BlockPos offset : ObeliskPartsGeometry.offsets()) if (!offset.equals(BlockPos.ZERO)) {
            context.assertTrue(world.getBlockState(anchor.offset(offset)).isAir(), "Shrinking must remove every owned helper");
        }
        BlockPos high = new BlockPos(anchor.getX(), world.getMaxBuildHeight() - 4, anchor.getZ());
        context.assertTrue(!SizedDecorBlock.canChangeSize(world, high, medium.setValue(SizedDecorBlock.SIZE, SizedDecorBlock.Size.LARGE)),
                "The complete five-block model must fit inside world height");
        clear(world, anchor);
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void materialSwapsKeepTheAssemblyAndBreakingAWetRimRestoresWater(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(3, 2, 3));
        clear(world, anchor);
        BlockPos wet = anchor.offset(1, 0, 0);
        world.setBlock(wet, Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
        BlockState first = requireObelisk("aganite_obeliskos_monument").defaultBlockState()
                .setValue(SizedDecorBlock.SIZE, SizedDecorBlock.Size.LARGE);
        world.setBlock(anchor, first, Block.UPDATE_ALL);
        context.assertTrue(world.getFluidState(wet).getType() == Fluids.WATER, "A partial wet edge must preserve surrounding water");
        BlockState second = requireObelisk("glacium_aged_obeliskos_monument").defaultBlockState()
                .setValue(SizedDecorBlock.SIZE, SizedDecorBlock.Size.LARGE);
        world.setBlock(anchor, second, Block.UPDATE_ALL);
        context.assertTrue(world.getBlockState(anchor) == second && DecorAssemblySelection.cells(world, anchor).size() == 13,
                "A material/finish swap must retain its new owner and all 13 occupied cells");
        context.assertTrue(world.getFluidState(wet).getType() == Fluids.WATER, "A material swap must not erase edge water");
        context.assertTrue(world.getBlockState(wet).getBlock().getCloneItemStack(world, wet, world.getBlockState(wet)).is(second.getBlock().asItem()),
                "Picking an upper/rim cell must return the correct owner's material");
        world.destroyBlock(wet, false);
        context.assertTrue(world.getBlockState(anchor).isAir(), "Breaking a helper must remove its one owner");
        context.assertTrue(world.getBlockState(wet).is(Blocks.WATER), "Removing the assembly must restore a wet edge's source");
        for (BlockPos offset : ObeliskPartsGeometry.offsets()) context.assertTrue(
                !(world.getBlockState(anchor.offset(offset)).getBlock() instanceof ObeliskPartBlock),
                "Breaking must not leave invisible parts behind");
        clear(world, anchor);
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void nbtLargePlacementValidatesBeforeWritingAndSupportsBlocksOnItsCrown(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(3, 2, 3));
        clear(world, anchor);
        world.setBlock(anchor.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        ServerPlayer player = operator(context);
        ItemStack stack = requireObelisk("aganite_obeliskos_monument").asItem().getDefaultInstance();
        TestComponents.state(stack, "size", "large");
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos obstruction = anchor.above(4);
        world.setBlock(obstruction, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        UseOnContext use = new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(
                Vec3.atCenterOf(anchor.below()).add(0, .5, 0), Direction.UP, anchor.below(), false));
        for (String name : new String[]{"large", "extra_large"}) {
            TestComponents.state(stack, "size", name);
            context.assertTrue(stack.getItem().useOn(use).consumesAction()
                            && world.getBlockState(anchor).getValue(SizedDecorBlock.SIZE) == SizedDecorBlock.Size.LARGE
                            && world.getBlockState(obstruction).is(Blocks.STONE),
                    "Tagged Large size and its prior alias must preserve masonry");
            world.removeBlock(anchor, false);
            context.assertTrue(world.getBlockState(obstruction).is(Blocks.STONE), "Removal changed the occupied rim cell");
        }
        world.setBlock(obstruction, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        context.assertTrue(stack.getItem().useOn(use).consumesAction(), "A clear NBT-selected five-block obelisk must place");
        context.assertTrue(world.getBlockState(anchor).getValue(SizedDecorBlock.SIZE) == SizedDecorBlock.Size.LARGE
                        && DecorAssemblySelection.cells(world, anchor).size() == 13,
                "NBT placement must build the complete selected-size assembly");
        player.setItemInHand(InteractionHand.MAIN_HAND, Items.STONE.getDefaultInstance());
        BlockPos crown = anchor.above(4);
        UseOnContext top = new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(
                Vec3.atBottomCenterOf(anchor.above(5)), Direction.UP, crown, false));
        context.assertTrue(Items.STONE.useOn(top).consumesAction() && world.getBlockState(anchor.above(5)).is(Blocks.STONE),
                "Normal block items must place directly above the complete five-block crown");
        world.setBlock(anchor.above(5), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        clear(world, anchor);
        world.setBlock(anchor.below(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void alcoveOffsetMatchesPlinthDistanceAndLargeCellsFollowEveryDirection(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(3, 2, 3));
        SizedDecorBlock block = requireObelisk("aganite_obeliskos_monument");
        for (var size : SizedDecorBlock.Size.values()) for (Direction facing : Direction.Plane.HORIZONTAL) {
            BlockState state = block.defaultBlockState().setValue(SizedDecorBlock.SIZE, size)
                    .setValue(SizedDecorBlock.OFFSET, true).setValue(SizedDecorBlock.FACING, facing);
            var centred = SizedDecorBlock.fullShape(size).bounds();
            var moved = SizedDecorBlock.fullShape(state).bounds();
            double distance = DecorShapeTransforms.OFFSET_DISTANCE;
            context.assertTrue(Math.abs(moved.minX - centred.minX - facing.getStepX() * distance) < 1e-9
                            && Math.abs(moved.minZ - centred.minZ - facing.getStepZ() * distance) < 1e-9
                            && moved.minY == centred.minY && moved.maxY == centred.maxY,
                    "Every size must use the same horizontal alcove offset as statues and plinths without changing height");
            context.assertTrue(DecorPreviewBounds.bounds(state).equals(moved), "Axiom's preview must include the full displaced monument");
            context.assertTrue(state.rotate(Rotation.CLOCKWISE_90).getValue(SizedDecorBlock.FACING) == facing.getClockWise()
                            && state.mirror(Mirror.LEFT_RIGHT).getValue(SizedDecorBlock.FACING)
                            == (facing.getAxis() == Direction.Axis.Z ? facing.getOpposite() : facing),
                    "Rotation and mirroring must carry the offset direction");
            context.assertTrue(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), NbtUtils.writeBlockState(state)) == state,
                    "Saved offset/size/facing must round-trip exactly");
            clear(world, anchor);
            world.setBlock(anchor, state, Block.UPDATE_ALL);
            if (size != SizedDecorBlock.Size.LARGE) continue;
            var selected = new java.util.HashSet<>(DecorAssemblySelection.cells(world, anchor));
            var expected = new java.util.HashSet<BlockPos>();
            for (int side = -1; side <= 1; side++) {
                var foot = anchor.relative(facing.getClockWise(), side);
                expected.add(foot);
                expected.add(foot.relative(facing));
            }
            for (int y = 1; y <= 4; y++) {
                expected.add(anchor.above(y).relative(facing));
                if (y <= 2) expected.add(anchor.above(y));
            }
            // A conservative voxel can graze the inner cell at the third height.
            if (!ObeliskPartsGeometry.collision(state, 0, 3, 0).isEmpty()) expected.add(anchor.above(3));
            context.assertTrue(selected.equals(expected), "The actual base, taper and crown must own only their model cells");
            double volume = 0;
            for (BlockPos offset : ObeliskPartsGeometry.offsets()) {
                BlockPos pos = anchor.offset(offset);
                BlockState found = world.getBlockState(pos);
                var collision = ObeliskPartsGeometry.collision(state, offset.getX(), offset.getY(), offset.getZ());
                if (collision.isEmpty()) {
                    context.assertTrue(found.isAir(), "Offset must leave unoccupied alcove cells free");
                    continue;
                }
                context.assertTrue(pos.equals(anchor) || ObeliskPartBlock.isOwnedBy(found, pos, anchor),
                        "Every displaced collision cell must belong to the one owner");
                context.assertTrue(found.getCollisionShape(world, pos) == collision,
                        "Owner and helpers must reuse the correct directional collision cache");
                var box = collision.bounds();
                context.assertTrue(box.minX >= 0 && box.maxX <= 1 && box.minZ >= 0 && box.maxZ <= 1,
                        "Displaced collision must stay local to its actual helper cell");
                volume += volume(collision);
            }
            context.assertTrue(Math.abs(volume - volume(SizedDecorBlock.fullShape(state))) < 1e-8,
                    "The shifted helper cells must cover the whole mesh footprint exactly once");
        }
        clear(world, anchor);
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void blockedOffsetDirectionPreservesNeighboursAndSuccessfulEditsRestoreOldWetCells(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(3, 2, 3));
        clear(world, anchor);
        BlockPos wet = anchor.offset(-1, 0, -1);
        world.setBlock(wet, Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
        BlockState north = requireObelisk("aganite_obeliskos_monument").defaultBlockState()
                .setValue(SizedDecorBlock.SIZE, SizedDecorBlock.Size.LARGE).setValue(SizedDecorBlock.OFFSET, true)
                .setValue(SizedDecorBlock.FACING, Direction.NORTH);
        world.setBlock(anchor, north, Block.UPDATE_ALL);
        ServerPlayer player = operator(context);
        player.setItemInHand(InteractionHand.MAIN_HAND, Items.DEBUG_STICK.getDefaultInstance());
        BlockPos obstruction = anchor.above(4).east();
        world.setBlock(obstruction, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        editControl(player, anchor, "facing");
        context.assertTrue(world.getBlockState(anchor).getValue(SizedDecorBlock.FACING)==Direction.EAST && world.getBlockState(obstruction).is(Blocks.STONE),
                "Turning the alcove model must preserve neighbouring construction");
        world.setBlock(anchor, north, Block.UPDATE_ALL);
        world.setBlock(obstruction, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        editControl(player, anchor, "facing");
        BlockState east = world.getBlockState(anchor);
        context.assertTrue(east.is(north.getBlock()) && east.getValue(SizedDecorBlock.FACING) == Direction.EAST
                        && east.getValue(SizedDecorBlock.OFFSET)
                        && DecorAssemblySelection.cells(world, anchor).size() == ObeliskPartsGeometry.offsets(east).size(),
                "A clear direction edit must move the complete tapered assembly without breaking its owner");
        context.assertTrue(world.getBlockState(wet).is(Blocks.WATER), "Vacated wet edge cells must restore their water");
        for (BlockPos offset : ObeliskPartsGeometry.offsets()) {
            if (ObeliskPartsGeometry.contains(east, offset)) continue;
            context.assertTrue(!(world.getBlockState(anchor.offset(offset)).getBlock() instanceof ObeliskPartBlock),
                    "Moving an offset must not leave old helper cells behind");
        }
        editControl(player, anchor, "offset");
        context.assertTrue(!world.getBlockState(anchor).getValue(SizedDecorBlock.OFFSET)
                        && DecorAssemblySelection.cells(world, anchor).size() == 13,
                "Turning offset off must rebuild the complete centred footprint");
        editSize(player, anchor);
        context.assertTrue(world.getBlockState(anchor).getValue(SizedDecorBlock.SIZE) == SizedDecorBlock.Size.SMALL,
                "Shrinking must retain the selected size and clear every no-longer-needed helper");
        for (BlockPos offset : ObeliskPartsGeometry.offsets()) context.assertTrue(
                !(world.getBlockState(anchor.offset(offset)).getBlock() instanceof ObeliskPartBlock),
                "Shrinking must remove all owned helper cells");
        clear(world, anchor);
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void centringOffsetClearsWaterOnlyFromRetainedCellsThatBecomeSolid(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(3, 2, 3));
        ServerPlayer player = operator(context);
        player.setItemInHand(InteractionHand.MAIN_HAND, Items.DEBUG_STICK.getDefaultInstance());
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            clear(world, anchor);
            BlockPos central = anchor.above(2);
            BlockPos edge = central.relative(facing);
            world.setBlock(central, Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
            world.setBlock(edge, Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
            BlockState offset = requireObelisk("aganite_obeliskos_monument").defaultBlockState()
                    .setValue(SizedDecorBlock.SIZE, SizedDecorBlock.Size.LARGE).setValue(SizedDecorBlock.OFFSET, true)
                    .setValue(SizedDecorBlock.FACING, facing);
            world.setBlock(anchor, offset, Block.UPDATE_ALL);
            context.assertTrue(world.getBlockState(central).getValue(ObeliskPartBlock.WATERLOGGED)
                            && world.getBlockState(edge).getValue(ObeliskPartBlock.WATERLOGGED),
                    "The offset footprint must preserve water in both partial helper cells");
            editControl(player, anchor, "offset");
            context.assertTrue(world.getBlockState(anchor) == offset.setValue(SizedDecorBlock.OFFSET, false),
                    "Water normalization must not break or alter the centred monument");
            context.assertTrue(ObeliskPartBlock.isOwnedBy(world.getBlockState(central), central, anchor)
                            && world.getBlockState(central).getValue(ObeliskPartBlock.WATERLOGGED),
                    "The centred tapered shaft must retain water in its partial cell");
            context.assertTrue(world.getBlockState(edge).is(Blocks.WATER),
                    "Moving the tapered shaft must release water from its old edge");
            world.destroyBlock(anchor, false);
            context.assertTrue(world.getBlockState(central).is(Blocks.WATER) && world.getBlockState(edge).is(Blocks.WATER),
                    "Removal must restore both source cells");
        }
        clear(world, anchor);
        context.succeed();
    }

    private static double volume(net.minecraft.world.phys.shapes.VoxelShape shape) {
        return shape.toAabbs().stream().mapToDouble(box -> box.getXsize() * box.getYsize() * box.getZsize()).sum();
    }

    private static SizedDecorBlock requireObelisk(String path) {
        return (SizedDecorBlock) ModBlocks.blocksById().get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("daedalon", path));
    }
    private static ServerPlayer operator(GameTestHelper context) {
        var player = context.makeMockServerPlayerInLevel();
        context.getLevel().getServer().getPlayerList().getOps().add(new ServerOpListEntry(player.getGameProfile(), 4, false));
        player.setGameMode(GameType.CREATIVE);
        return player;
    }
    private static void editSize(ServerPlayer player, BlockPos pos) {
        editControl(player, pos, "size");
    }
    private static void editControl(ServerPlayer player, BlockPos pos, String name) {
        TestComponents.put(player.getMainHandItem(), DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT, name);
        Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)));
    }
    private static void clear(ServerLevel world, BlockPos anchor) {
        world.setBlock(anchor, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        for (BlockPos offset : ObeliskPartsGeometry.offsets()) {
            world.setBlock(anchor.offset(offset), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        }
    }
}
