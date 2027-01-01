package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.DecorAssemblySelection;
import com.oliver.daedalon.block.DecorPreviewBounds;
import com.oliver.daedalon.block.FountainAssemblyLayout;
import com.oliver.daedalon.block.FountainBasinBlock;
import com.oliver.daedalon.block.FountainBasinPartBlock;
import com.oliver.daedalon.block.FountainBowlModel;
import com.oliver.daedalon.block.FountainWaterShape;
import com.oliver.daedalon.block.LouterionBasinBlock;
import com.oliver.daedalon.block.PlinthBlock;
import com.oliver.daedalon.block.TwoSizeDecorBlock;
import com.oliver.daedalon.block.entity.FountainBasinBlockEntity;
import com.oliver.daedalon.item.DaedalonDebugProperties;
import com.oliver.daedalon.item.LouterionBasinItem;
import com.oliver.daedalon.registry.ModItems;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.Items;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;

/** Runs only in build/gametest, with the production registries and mixins loaded. */
public final class FountainGameTests {
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void louterionBucketWaterStaysInTheBasin(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(3, 2, 3));
        for (String name : new String[]{"aganite_louterion_basin", "aganite_aged_louterion_basin",
                "aganite_pege_fountain", "aganite_aged_pege_fountain"}) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("daedalon", name);
            LouterionBasinBlock basin = (LouterionBasinBlock) BuiltInRegistries.BLOCK.get(id);
            BlockState dry = basin.defaultBlockState();
            var savedWithoutProperties = new CompoundTag();
            savedWithoutProperties.putString("Name", id.toString());
            var blockLookup = BuiltInRegistries.BLOCK.asLookup();
            context.assertTrue(dry.getValue(LouterionBasinBlock.SIZE) == TwoSizeDecorBlock.Size.SMALL
                            && !dry.getValue(LouterionBasinBlock.WATERLOGGED)
                            && NbtUtils.readBlockState(blockLookup, savedWithoutProperties) == dry,
                    "Old Louterion placements must load small and dry with the same block ID");

            var placement = new DirectionalPlaceContext(world, anchor, Direction.NORTH,
                    new ItemStack(basin.asItem()), Direction.UP);
            context.assertTrue(basin.getStateForPlacement(placement) == dry, "Dry placements must remain dry");
            world.setBlock(anchor, Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
            BlockState wet = basin.getStateForPlacement(placement);
            context.assertTrue(wet.getValue(LouterionBasinBlock.WATERLOGGED), "Placement in source water must fill the basin");
            var savedWet = NbtUtils.writeBlockState(wet);
            savedWet.getCompound("Properties").remove("size");
            context.assertTrue(NbtUtils.readBlockState(blockLookup, savedWet) == wet,
                    "A saved waterlogged Louterion from before sizing must stay wet and small");
            world.setBlock(anchor, dry, Block.UPDATE_ALL);

            context.assertTrue(basin.pickupBlock(null, world, anchor, dry).isEmpty(), "A dry Louterion cannot supply a bucket");
            context.assertTrue(!basin.placeLiquid(world, anchor, dry, Fluids.LAVA.defaultFluidState()),
                    "A Louterion only accepts water");
            context.assertTrue(basin.placeLiquid(world, anchor, dry, Fluids.WATER.getSource(false)),
                    "A water bucket must fill a dry Louterion");
            context.assertTrue(world.getBlockState(anchor) == wet && world.getFluidState(anchor).isEmpty(),
                    "Filling must set waterlogged without exposing a full-block fluid");
            context.assertTrue(wet.getCollisionShape(world, anchor) == dry.getCollisionShape(world, anchor),
                    "Water must leave the Louterion's existing collision intact");
            context.assertTrue(NbtUtils.readBlockState(blockLookup, NbtUtils.writeBlockState(wet)) == wet,
                    "A filled Louterion must survive a saved state round trip");
            context.assertTrue(!basin.placeLiquid(world, anchor, wet, Fluids.WATER.getSource(false)),
                    "A filled Louterion cannot take a second water bucket");
            context.assertTrue(basin.pickupBlock(null, world, anchor, wet).is(Items.WATER_BUCKET)
                            && world.getBlockState(anchor) == dry,
                    "Draining must return one water bucket and leave the Louterion in place");
            world.setBlock(anchor, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void pegeKeepsBothBowlsFilledWhenResized(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos owner = context.absolutePos(new BlockPos(3, 2, 3));
        var pege = (LouterionBasinBlock) BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_pege_fountain"));
        BlockState small = pege.defaultBlockState();
        BlockState large = small.setValue(LouterionBasinBlock.SIZE, TwoSizeDecorBlock.Size.LARGE);
        var wet = large.setValue(LouterionBasinBlock.WATERLOGGED, true);
        world.setBlock(owner, small, Block.UPDATE_ALL);
        world.setBlock(owner, large, Block.UPDATE_ALL);
        BlockPos rim = owner.east().above();
        BlockState part = world.getBlockState(rim);
        context.assertTrue(owner.equals(FountainBasinPartBlock.resolveAnchorPos(world, rim, part)),
                "The Large Pege must own its projecting rim");
        context.assertTrue(pege.waterSurfaces().size() == 2
                        && ((SimpleWaterloggedBlock) part.getBlock()).placeLiquid(world, rim, part, Fluids.WATER.getSource(false))
                        && world.getBlockState(owner) == wet && world.getFluidState(rim).isEmpty(),
                "One bucket at the rim must fill both Pege tiers without leaking");
        BlockState smallWet = wet.setValue(LouterionBasinBlock.SIZE, TwoSizeDecorBlock.Size.SMALL);
        world.setBlock(owner, smallWet, Block.UPDATE_ALL);
        context.assertTrue(world.getBlockState(rim).isAir()
                        && pege.pickupBlock(null, world, owner, smallWet).is(Items.WATER_BUCKET)
                        && world.getBlockState(owner) == small,
                "Shrinking Pege must release its rim and retain one bucket of water");
        world.setBlock(owner, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void tallLouterionDoublesItsShapeAndReservesItsRim(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(3, 2, 3));
        BlockPos upper = anchor.above();
        LouterionBasinBlock basin = (LouterionBasinBlock) BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_louterion_basin"));
        BlockState small = basin.defaultBlockState().setValue(LouterionBasinBlock.WATERLOGGED, true);
        BlockState large = small.setValue(LouterionBasinBlock.SIZE, TwoSizeDecorBlock.Size.LARGE);
        var catalogueStacks = ModItems.catalogueStacks(basin.asItem());
        context.assertTrue(catalogueStacks.size() == 2, "The creative catalogue must offer both Louterion heights");
        ItemStack normalStack = catalogueStacks.get(0);
        ItemStack largeStack = catalogueStacks.get(1);
        context.assertTrue(normalStack.getItem() == basin.asItem() && largeStack.getItem() == basin.asItem()
                        && !LouterionBasinItem.isLarge(normalStack) && LouterionBasinItem.isLarge(largeStack)
                        && !normalStack.getHoverName().equals(largeStack.getHoverName()),
                "Catalogue variants must share the original item ID and show distinct sizes");
        var placement = new DirectionalPlaceContext(world, anchor, Direction.NORTH, largeStack, Direction.UP);
        var player = context.makeMockServerPlayerInLevel();
        world.getServer().getPlayerList().getOps().add(new ServerOpListEntry(player.getGameProfile(), 4, false));
        player.setGameMode(GameType.CREATIVE);
        ItemStack stick = Items.DEBUG_STICK.getDefaultInstance();
        TestComponents.put(stick, DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT, "size");
        player.setItemInHand(InteractionHand.MAIN_HAND, stick);
        var lowerHit = new BlockHitResult(Vec3.atCenterOf(anchor), Direction.EAST, anchor, false);

        world.setBlock(anchor, small, Block.UPDATE_ALL);
        BlockPos corner = upper.east().south();
        world.setBlock(corner, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        context.assertTrue(basin.getStateForPlacement(placement) != null,
                "A tagged Large Louterion can share its decorative footprint with masonry");
        Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, lowerHit));
        context.assertTrue(world.getBlockState(anchor) == large && world.getBlockState(corner).is(Blocks.STONE),
                "Growth must preserve the contained water and the neighbouring rim block");
        context.assertTrue(!basin.canSurvive(large, world, anchor.atY(world.getMaxBuildHeight() - 1)),
                "The tall basin cannot extend above the build limit");

        Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, lowerHit));
        world.setBlock(corner, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        BlockState placed = basin.getStateForPlacement(placement);
        context.assertTrue(placed != null && LouterionBasinBlock.isLarge(placed),
                "A tagged tall Louterion fits under clear headroom");
        Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, lowerHit));
        context.assertTrue(world.getBlockState(anchor) == large && world.getFluidState(anchor).isEmpty(),
                "Resize must keep the water contained in the same block");
        ItemStack pickedLarge = basin.getCloneItemStack(world, anchor, large);
        context.assertTrue(ItemStack.isSameItemSameComponents(pickedLarge, largeStack)
                        && ItemStack.isSameItemSameComponents(basin.getCloneItemStack(world, anchor, small), normalStack),
                "Pick Block must copy the size using the normal dry catalogue item");
        AABB smallBox = LouterionBasinBlock.fullCollisionShape(small).bounds();
        AABB largeBox = LouterionBasinBlock.fullCollisionShape(large).bounds();
        context.assertTrue(Math.abs(largeBox.getXsize() - 2 * smallBox.getXsize()) < 1.0E-6
                        && Math.abs(largeBox.getYsize() - 2 * smallBox.getYsize()) < 1.0E-6
                        && Math.abs(largeBox.getZsize() - 2 * smallBox.getZsize()) < 1.0E-6
                        && DecorPreviewBounds.bounds(large).equals(largeBox),
                "Large must double all three dimensions and Axiom must see the full placed shape");
        Vec3 bowlCenter = Vec3.atCenterOf(anchor).add(0.0D, 1.36D, 0.0D);
        AABB diagonalContact = AABB.ofSize(bowlCenter.add(0.64D, 0.0D, 0.64D), 0.04D, 0.04D, 0.04D);
        context.assertTrue(world.getBlockCollisions(null, diagonalContact).iterator().hasNext(),
                "Vanilla collision queries must reach the diagonal upper rim");
        context.assertTrue(!world.getBlockCollisions(null, AABB.ofSize(bowlCenter, 0.2D, 0.04D, 0.2D)).iterator().hasNext(),
                "Bowl center above its floor must remain open, even when filled");
        context.assertTrue(!world.getBlockCollisions(null,
                        AABB.ofSize(Vec3.atCenterOf(anchor).add(0.42D, 0.35D, 0.42D), 0.04D, 0.04D, 0.04D)).iterator().hasNext(),
                "Collision near the shaft must not fill the original square pedestal bounds");

        var sideRay = new ClipContext(bowlCenter.add(2.5D, 0.0D, 0.0D), bowlCenter,
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player);
        BlockHitResult upperHit = world.clip(sideRay);
        BlockState rim = world.getBlockState(upperHit.getBlockPos());
        context.assertTrue(upperHit.getType() == HitResult.Type.BLOCK && upperHit.getBlockPos().equals(upper.east())
                        && anchor.equals(FountainBasinPartBlock.resolveAnchorPos(world, upperHit.getBlockPos(), rim)),
                "A side ray must hit the rim in its real cell and find the owner");
        context.assertTrue(DecorAssemblySelection.cells(world, corner).size() == 14,
                "Axiom must include the owner, four foot edges and nine upper cells");
        BlockPos occluder = upper.east(2);
        world.setBlock(occluder, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        context.assertTrue(world.clip(sideRay).getBlockPos().equals(occluder),
                "A nearer block must obscure the basin's upper outline");
        world.setBlock(occluder, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);

        var downRay = new ClipContext(bowlCenter.add(0.0D, 1.0D, 0.0D), bowlCenter.add(0.0D, -0.4D, 0.0D),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player);
        BlockHitResult waterHit = world.clip(downRay);
        double waterLevel = FountainWaterShape.LOUTERION.surfaceY() * LouterionBasinBlock.LARGE_SCALE;
        context.assertTrue(waterHit.getBlockPos().equals(upper)
                        && Math.abs(waterHit.getLocation().y - anchor.getY() - waterLevel) < 1.0E-5D,
                "Looking down into a wet basin must target the water surface");
        SimpleWaterloggedBlock rimBlock = (SimpleWaterloggedBlock) rim.getBlock();

        context.assertTrue(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), NbtUtils.writeBlockState(large)) == large,
                "Water and tall size must survive a save round trip together");
        context.assertTrue(rimBlock.pickupBlock(null, world, upperHit.getBlockPos(), rim).is(Items.WATER_BUCKET)
                        && LouterionBasinBlock.isLarge(world.getBlockState(anchor)),
                "Draining a tall basin from its rim must preserve its size");
        context.assertTrue(world.clip(downRay).getLocation().y < waterHit.getLocation().y - 0.05D,
                "The dry outline must target the bowl floor below the previous water surface");
        Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, upperHit));
        context.assertTrue(world.getBlockState(anchor) == basin.defaultBlockState() && world.getBlockState(corner).isAir()
                        && world.clip(sideRay).getType() == HitResult.Type.MISS,
                "Resizing from the rim must immediately clear Large part cells");
        world.setBlock(anchor, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void missingOldLouterionPartsRecoverWithoutReplacingBlocks(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(3, 2, 3));
        LouterionBasinBlock basin = (LouterionBasinBlock) BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_louterion_basin"));
        BlockState largeWet = basin.defaultBlockState().setValue(LouterionBasinBlock.SIZE, TwoSizeDecorBlock.Size.LARGE)
                .setValue(LouterionBasinBlock.WATERLOGGED, true);
        BlockState loaded = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), NbtUtils.writeBlockState(largeWet));
        world.setBlock(anchor, loaded, Block.UPDATE_ALL);
        for (BlockPos cell : DecorAssemblySelection.cells(world, anchor)) {
            if (!cell.equals(anchor)) world.setBlock(cell, Blocks.AIR.defaultBlockState(), Block.UPDATE_KNOWN_SHAPE);
        }
        BlockPos existingCorner = anchor.above().east().south();
        world.setBlock(existingCorner, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        context.assertTrue(world.getBlockState(anchor) == largeWet && world.getBlockState(anchor.above()).isAir(),
                "Fixture must represent a saved Large, filled basin that predates part cells");

        context.assertTrue(basin.pickupBlock(null, world, anchor, loaded).is(Items.WATER_BUCKET),
                "An obstructed old Large basin must still give up its water");
        BlockState dry = world.getBlockState(anchor);
        context.assertTrue(dry == largeWet.setValue(LouterionBasinBlock.WATERLOGGED, false)
                        && world.getBlockState(existingCorner).is(Blocks.STONE)
                        && DecorAssemblySelection.cells(world, anchor).size() == 13,
                "Repair must keep the saved size, leave the obstruction and reserve the remaining cells");
        BlockPos clearRim = anchor.above().east();
        world.setBlock(clearRim, Blocks.AIR.defaultBlockState(), Block.UPDATE_KNOWN_SHAPE);
        ServerChunkEvents.CHUNK_LOAD.invoker().onChunkLoad(world, world.getChunkAt(anchor));
        context.runAfterDelay(2, () -> {
            BlockState clearRimState = world.getBlockState(clearRim);
            context.assertTrue(world.getBlockState(anchor) == dry
                            && world.getBlockState(existingCorner).is(Blocks.STONE)
                            && anchor.equals(FountainBasinPartBlock.resolveAnchorPos(world, clearRim, clearRimState)),
                    "The chunk-load repair must restore missing parts without changing contents or the obstruction");
            context.assertTrue(((SimpleWaterloggedBlock) clearRimState.getBlock()).placeLiquid(world, clearRim,
                            clearRimState, Fluids.WATER.getSource(false)) && world.getBlockState(anchor) == largeWet,
                    "The repaired rim must fill the original saved basin");
            world.setBlock(anchor, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            context.assertTrue(world.getBlockState(clearRim).isAir() && world.getBlockState(existingCorner).is(Blocks.STONE),
                    "Removing a migrated basin must clean up its parts and preserve nearby blocks");
            world.setBlock(existingCorner, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            context.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void repeatedControlsKeepEveryFountainEditable(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(3, 2, 3));
        ServerPlayer player = context.makeMockServerPlayerInLevel();
        world.getServer().getPlayerList().getOps().add(new ServerOpListEntry(player.getGameProfile(), 4, false));
        player.setGameMode(GameType.CREATIVE);
        // Complete the mock client's initial login teleport before sending use packets.
        player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(1));
        ItemStack stick = Items.DEBUG_STICK.getDefaultInstance();
        player.setItemInHand(InteractionHand.MAIN_HAND, stick);
        context.assertTrue(player.canUseGameMasterBlocks(), "Test player must be allowed to use the debug stick");

        for (FountainBasinBlock.Style style : FountainBasinBlock.Style.values()) {
            for (FountainBasinBlock.Size size : FountainBasinBlock.Size.values()) {
                BlockState state = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_" + style.idSuffix()))
                        .defaultBlockState().setValue(FountainBasinBlock.SIZE, size);
                world.setBlock(anchor, state, Block.UPDATE_ALL);
                FountainBasinBlockEntity basin = (FountainBasinBlockEntity) world.getBlockEntity(anchor);
                context.assertTrue(basin != null, "Placed basin must have its controller");
                BlockState plinth = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_astragalos_plinth"))
                        .defaultBlockState().setValue(PlinthBlock.SIZE, PlinthBlock.Size.LARGE);
                context.assertTrue(basin.addPlinthUse(plinth) == FountainBasinBlockEntity.AdditionResult.PLINTH_ADDED,
                        "Plinth placement failed for " + style + " " + size);
                context.assertTrue(basin.replaceTierCount(FountainBowlModel.TierCount.THREE), "Three bowls must fit");
                FountainAssemblyLayout dry = basin.layout(state);
                BlockPos rim = anchor.east();
                context.assertTrue(world.getBlockState(rim).getBlock() instanceof FountainBasinPartBlock,
                        "Rim must have a local interaction cell");
                context.assertTrue(state.shouldSpawnTerrainParticles(),
                        "The visible fountain must retain its material-coloured breaking particles");
                for (BlockState partState : world.getBlockState(rim).getBlock().getStateDefinition().getPossibleStates()) {
                    context.assertTrue(!partState.shouldSpawnTerrainParticles(),
                            "Invisible fountain cells must never emit missing-texture breaking particles");
                }
                // Null deliberately fails if lighting tries to query a chunk or controller.
                for (BlockState lightingState : new BlockState[]{state, world.getBlockState(rim)}) {
                    context.assertTrue(lightingState.getLightBlock(null, anchor) == 0
                                    && lightingState.propagatesSkylightDown(null, anchor),
                            "Lighting queries must not resolve dynamic fountain shapes");
                }
                BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(rim), Direction.UP, rim, false);

                TestComponents.put(stick, DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT, "waterlogged");
                long start = System.nanoTime();
                for (int toggle = 0; toggle < 64; toggle++) {
                    Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
                    BlockState current = world.getBlockState(anchor);
                    context.assertTrue(current.getValue(FountainBasinBlock.WATERLOGGED) == (toggle % 2 == 0),
                            "Water toggle stopped responding: " + style + " " + size + " toggle " + toggle);
                    context.assertTrue(world.getBlockEntity(anchor) == basin && basin.bowlCount() == 3,
                            "Water changes must preserve the controller and all tiers");
                    context.assertTrue(basin.layout(current).collisionPartShape(0, 0, 0)
                                    == dry.collisionPartShape(0, 0, 0),
                            "Water changes must reuse collision geometry");
                }
                System.out.printf("FountainGameTest %s %s: 64 debug water toggles %.3f ms%n",
                        style, size, (System.nanoTime() - start) / 1_000_000.0);

                // Waterlogged is last, so ordinary left-click wraps to the primary Basin Size control.
                Items.DEBUG_STICK.canAttackBlock(world.getBlockState(rim), world, rim, player);
                context.assertTrue("basin_size".equals(TestComponents.data(stick)
                        .getString(DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT)), "Waterlogged selection must wrap to Basin Size");
                for (String control : new String[]{"plinth_size", "tiers", "basin_size"}) {
                    TestComponents.put(stick, DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT, control);
                    Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
                }
                context.assertTrue(basin.bowlCount() == 0, "Tier control must cycle independently to none");
                context.assertTrue(basin.plinthState().getValue(PlinthBlock.SIZE) != PlinthBlock.Size.LARGE,
                        "Plinth control must remain editable");
                context.assertTrue(world.getBlockState(anchor).getValue(FountainBasinBlock.SIZE) != size,
                        "Basin size control must remain editable");

                SimpleWaterloggedBlock proxy = (SimpleWaterloggedBlock) world.getBlockState(rim).getBlock();
                context.assertTrue(proxy.placeLiquid(world, rim, world.getBlockState(rim), Fluids.WATER.defaultFluidState()),
                        "Bucket filling through a rim cell must reach the basin");
                context.assertTrue(proxy.pickupBlock(null, world, rim, world.getBlockState(rim)).is(Items.WATER_BUCKET),
                        "Bucket draining through a rim cell must reach the basin");
                context.assertTrue(world.getFluidState(rim).isEmpty(), "Proxy cells must not create outside water");

                // Loading saved component data must neither erase it nor rebuild the world.
                var saved = basin.saveWithoutMetadata(world.registryAccess());
                basin.loadAdditional(saved, world.registryAccess());
                context.assertTrue(saved.equals(basin.saveWithoutMetadata(world.registryAccess())), "Component data must survive an NBT round trip");
                TestComponents.put(stick, DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT, "waterlogged");
                Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
                context.assertTrue(world.getBlockState(anchor).getValue(FountainBasinBlock.WATERLOGGED),
                        "The loaded fountain must remain editable");
                world.setBlock(anchor, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
        context.succeed();
    }

    // The player's eye is at x=10. An eight-wide test puts a barrier between the eye and the rim.
    @GameTest(template = "daedalon_gametest:wide", timeoutTicks = 100)
    public void rimHitPassesVanillaReachWithoutMovingHitToAnchor(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(3, 2, 3));
        ServerPlayer player = context.makeMockServerPlayerInLevel();
        world.getServer().getPlayerList().getOps().add(new ServerOpListEntry(player.getGameProfile(), 4, false));
        player.setGameMode(GameType.CREATIVE);
        player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(1));
        ItemStack stick = Items.DEBUG_STICK.getDefaultInstance();
        TestComponents.put(stick, DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT, "waterlogged");
        player.setItemInHand(InteractionHand.MAIN_HAND, stick);
        int sequence = 0;
        for (FountainBasinBlock.Style style : FountainBasinBlock.Style.values()) {
            BlockState state = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_" + style.idSuffix()))
                    .defaultBlockState().setValue(FountainBasinBlock.SIZE, FountainBasinBlock.Size.LARGE);
            world.setBlock(anchor, state, Block.UPDATE_ALL);
            player.setPos(anchor.getX() + 7.0, anchor.getY() - 1.1, anchor.getZ() + 0.5);
            Vec3 eye = player.getEyePosition();
            BlockHitResult hit = world.clip(new ClipContext(eye,
                    new Vec3(anchor.getX() + 0.5, eye.y, anchor.getZ() + 0.5),
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
            BlockState rim = world.getBlockState(hit.getBlockPos());
            context.assertTrue(hit.getType() == HitResult.Type.BLOCK && !hit.getBlockPos().equals(anchor)
                            && rim.getBlock() instanceof FountainBasinPartBlock
                            && anchor.equals(FountainBasinPartBlock.resolveAnchorPos(world, hit.getBlockPos(), rim)),
                    "Raycast must hit the actual rim for " + style + ", hit " + rim + " at " + hit.getBlockPos());
            context.assertTrue(eye.distanceToSqr(Vec3.atCenterOf(anchor)) > 6.0 * 6.0,
                    "This regression must exercise an anchor beyond server interaction reach");
            context.assertTrue(eye.distanceToSqr(hit.getLocation()) < 5.0 * 5.0,
                    "The visible rim must still be inside creative-mode reach");
            player.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, hit, sequence++));
            context.assertTrue(world.getBlockState(anchor).getValue(FountainBasinBlock.WATERLOGGED),
                    "Vanilla packet reach validation rejected a reachable rim: " + style);
            world.setBlock(anchor, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        context.succeed();
    }
}
