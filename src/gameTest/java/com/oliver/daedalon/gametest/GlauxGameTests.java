package com.oliver.daedalon.gametest;

import com.oliver.daedalon.glaux.GlauxBlock;
import com.oliver.daedalon.glaux.GlauxRegistry;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.Items;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.GameType;

/** Actual server placement, break/drop and persistence contracts for the new owl. */
public final class GlauxGameTests {
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void singleBronzeRegistrationHasNoSizeOrMaterialStates(GameTestHelper context) {
        context.assertTrue(BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", "glaux")) == GlauxRegistry.BLOCK, "Glaux must be registered on a dedicated server");
        context.assertTrue(GlauxRegistry.BLOCK.getStateDefinition().getPossibleStates().size() == 8, "Only four facings and two internal halves are allowed");
        context.assertTrue(com.oliver.daedalon.registry.ModItems.catalogueItems().stream().filter(item -> item == GlauxRegistry.ITEM).count() == 1,
                "Creative and browser catalogue must contain exactly one Glaux");
        for (var property : GlauxRegistry.BLOCK.getStateDefinition().getProperties())
            context.assertTrue(property.getName().equals("facing") || property.getName().equals("half"), "No resizing or material variants");
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void placementCreatesOneLowerBlockEntityAndMatchingUpperHalf(GameTestHelper context) {
        var player = context.makeMockServerPlayerInLevel();
        for (int i = 0; i < 4; i++) {
            // Keep all four placements inside the eight-wide test structure, clear of its barrier.
            BlockPos support = context.absolutePos(new BlockPos(1 + i * 2, 1, 2));
            context.getLevel().setBlock(support, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            player.setYRot(i * 90);
            ItemStack stack = new ItemStack(GlauxRegistry.ITEM);
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            var hit = new BlockHitResult(Vec3.atCenterOf(support).add(0, .5, 0), Direction.UP, support, false);
            var result = GlauxRegistry.ITEM.place(new BlockPlaceContext(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)));
            BlockPos lower = support.above();
            BlockState bottom = context.getLevel().getBlockState(lower), top = context.getLevel().getBlockState(lower.above());
            context.assertTrue(result.consumesAction(), "Glaux placement failed");
            context.assertTrue(GlauxRegistry.isGlaux(bottom) && GlauxRegistry.isGlaux(top), "Both fixed-height cells must exist");
            context.assertTrue(bottom.getValue(GlauxBlock.HALF) == DoubleBlockHalf.LOWER && top.getValue(GlauxBlock.HALF) == DoubleBlockHalf.UPPER, "Incorrect owner half");
            context.assertTrue(bottom.getValue(GlauxBlock.FACING) == top.getValue(GlauxBlock.FACING), "The two cells lost their facing");
            context.assertTrue(context.getLevel().getBlockEntity(lower) != null && context.getLevel().getBlockEntity(lower.above()) == null, "Exactly one block entity is required");
            context.assertTrue(GlauxRegistry.basePos(context.getLevel(), lower.above()).equals(lower), "Upper interaction must resolve the same owl");
        }
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void eitherPlacementOrderPreservesTheOwlAndChestThroughSaveAndRemoval(GameTestHelper context) {
        var world = context.getLevel();
        var player = survivalPlayer(context);
        for (boolean owlFirst : new boolean[]{false, true}) {
            // Both originals and restored copies need entity tracking for the immediate drop checks.
            BlockPos base = context.absolutePos(new BlockPos(1, 2, owlFirst ? 6 : 1));
            BlockPos top = base.above();
            BlockPos restoredBase = base.east(4);
            world.setBlock(base.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            world.setBlock(top.east(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            world.removeBlock(base, false);
            world.removeBlock(top, false);
            world.removeBlock(restoredBase, false);
            world.removeBlock(restoredBase.above(), false);
            if (owlFirst) {
                placeOne(context, player, GlauxRegistry.ITEM, base.below(), Direction.UP);
                context.assertTrue(world.getBlockState(top).is(GlauxRegistry.BLOCK), "Available space must receive the upper half");
            }
            placeOne(context, player, (BlockItem) Items.CHEST, top.east(), Direction.WEST);
            var chest = (ChestBlockEntity) world.getBlockEntity(top);
            chest.setItem(0, new ItemStack(Items.DIAMOND, 7));
            if (!owlFirst) placeOne(context, player, GlauxRegistry.ITEM, base.below(), Direction.UP);
            BlockState owl = world.getBlockState(base);
            context.assertTrue(owl.is(GlauxRegistry.BLOCK) && owl.getValue(GlauxBlock.HALF) == DoubleBlockHalf.LOWER
                    && world.getBlockEntity(base) != null, "The owl owner and its block entity must survive both orders");
            context.assertTrue(world.getBlockEntity(top) == chest && chest.getItem(0).getCount() == 7,
                    "Installing either block must retain the same chest and contents");

            var snapshot = new StructureTemplate();
            snapshot.fillFromWorld(world, base.below(), new BlockPos(1, 3, 1), false, null);
            var restored = new StructureTemplate();
            restored.load(BuiltInRegistries.BLOCK.asLookup(), snapshot.save(new CompoundTag()));
            context.assertTrue(restored.placeInWorld(world, restoredBase.below(), restoredBase.below(),
                    new StructurePlaceSettings(), world.random, Block.UPDATE_ALL), "The saved pair must load");
            var savedChest = (ChestBlockEntity) world.getBlockEntity(restoredBase.above());
            context.assertTrue(world.getBlockState(restoredBase) == owl && world.getBlockEntity(restoredBase) != null
                    && savedChest != null && savedChest.getItem(0).is(Items.DIAMOND) && savedChest.getItem(0).getCount() == 7,
                    "Saving must keep the owl's facing, owner and chest inventory");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_PICKAXE));
            if (owlFirst) world.removeBlock(restoredBase.below(), false);
            else context.assertTrue(player.gameMode.destroyBlock(restoredBase), "Mining the owner failed");
            context.assertTrue(world.getBlockState(restoredBase).isAir() && world.getBlockEntity(restoredBase.above()) == savedChest
                    && savedChest.getItem(0).getCount() == 7, "Mining the owl or losing its support must preserve the chest");
            int drops = world.getEntitiesOfClass(ItemEntity.class, new AABB(restoredBase).inflate(1.25),
                    item -> item.getItem().is(GlauxRegistry.ITEM)).stream().mapToInt(item -> item.getItem().getCount()).sum();
            context.assertTrue(drops == 1, "Removing the independent owl must drop exactly one item, got " + drops + " (owl first = " + owlFirst + ")");
            world.removeBlock(base, false);
            world.removeBlock(top, false);
            world.removeBlock(restoredBase.above(), false);
        }
        context.succeed();
    }

    private static void placeOne(GameTestHelper context, net.minecraft.server.level.ServerPlayer player,
                                 BlockItem item, BlockPos surface, Direction side) {
        var stack = new ItemStack(item, 2);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var hit = new BlockHitResult(Vec3.atCenterOf(surface).add(Vec3.atLowerCornerOf(side.getNormal()).scale(.5)),
                side, surface, false);
        var placement = new BlockPlaceContext(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        context.assertTrue(item.place(placement).consumesAction() && stack.getCount() == 1,
                "Survival placement must install and consume one " + item);
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void eitherHalfBreaksAsOneItemInSurvival(GameTestHelper context) {
        var player = survivalPlayer(context);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_PICKAXE));
        for (int half = 0; half < 2; half++) {
            BlockPos lower = fixture(context, 2 + half * 4);
            context.assertTrue(player.gameMode.destroyBlock(lower.above(half)), "Player could not break Glaux");
            context.assertTrue(context.getLevel().getBlockState(lower).isAir() && context.getLevel().getBlockState(lower.above()).isAir(), "Breaking one half left an orphan");
            AABB area = new AABB(lower).inflate(1.5);
            int count = context.getLevel().getEntitiesOfClass(ItemEntity.class, area, item -> item.getItem().is(GlauxRegistry.ITEM)).stream().mapToInt(item -> item.getItem().getCount()).sum();
            context.assertTrue(count == 1, "Broken half " + half + " must drop exactly one owl; got " + count);
        }
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void creativeBreakDoesNotDuplicateTheOwl(GameTestHelper context) {
        var player = context.makeMockServerPlayerInLevel();
        BlockPos lower = fixture(context, 2);
        context.assertTrue(player.gameMode.destroyBlock(lower.above()), "Creative break failed");
        context.assertTrue(context.getLevel().getBlockState(lower).isAir() && context.getLevel().getBlockState(lower.above()).isAir(), "Creative upper break left a half");
        context.assertTrue(context.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(lower).inflate(2), item -> item.getItem().is(GlauxRegistry.ITEM)).isEmpty(), "Creative break created a duplicate item");
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void editingEitherFacingKeepsBothHalvesTogether(GameTestHelper context) {
        BlockPos lower = fixture(context, 2);
        context.getLevel().setBlock(lower.above(), context.getLevel().getBlockState(lower.above()).setValue(GlauxBlock.FACING, Direction.WEST), Block.UPDATE_ALL);
        context.assertTrue(context.getLevel().getBlockState(lower).getValue(GlauxBlock.FACING) == Direction.WEST, "Upper edit lost the lower facing");
        context.getLevel().setBlock(lower, context.getLevel().getBlockState(lower).setValue(GlauxBlock.FACING, Direction.NORTH), Block.UPDATE_ALL);
        context.assertTrue(context.getLevel().getBlockState(lower.above()).getValue(GlauxBlock.FACING) == Direction.NORTH, "Lower edit lost the upper facing");
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void removingSupportDropsOneOwlWithoutAnOrphan(GameTestHelper context) {
        BlockPos lower = fixture(context, 2);
        context.getLevel().setBlock(lower.below(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        context.assertTrue(context.getLevel().getBlockState(lower).isAir() && context.getLevel().getBlockState(lower.above()).isAir(), "Lost support left part of Glaux behind");
        int count = context.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(lower).inflate(2), item -> item.getItem().is(GlauxRegistry.ITEM)).stream().mapToInt(item -> item.getItem().getCount()).sum();
        context.assertTrue(count == 1, "Lost support should drop one whole owl, got " + count);
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void debugStickRotatesWholeOwlWithoutExposingInternalHalves(GameTestHelper context) {
        var player = context.makeMockServerPlayerInLevel();
        context.getLevel().getServer().getPlayerList().getOps().add(new net.minecraft.server.players.ServerOpListEntry(player.getGameProfile(), 4, false));
        player.setGameMode(GameType.CREATIVE);
        BlockPos lower = fixture(context, 2), upper = lower.above();
        var stick = Items.DEBUG_STICK.getDefaultInstance();
        player.setItemInHand(InteractionHand.MAIN_HAND, stick);
        context.assertTrue(com.oliver.daedalon.item.DaedalonDebugProperties.ordered(context.getLevel().getBlockState(upper)).equals(java.util.List.of(GlauxBlock.FACING)), "Only Facing is a player control");
        Items.DEBUG_STICK.canAttackBlock(context.getLevel().getBlockState(upper), context.getLevel(), upper, player);
        context.assertTrue(TestComponents.data(stick).getString(com.oliver.daedalon.item.DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT).equals("facing"), "A stick must not select the internal half");
        Direction original = context.getLevel().getBlockState(lower).getValue(GlauxBlock.FACING);
        Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(upper), Direction.UP, upper, false)));
        var bottom = context.getLevel().getBlockState(lower);
        var top = context.getLevel().getBlockState(upper);
        context.assertTrue(bottom.getValue(GlauxBlock.FACING) != original && bottom.getValue(GlauxBlock.FACING) == top.getValue(GlauxBlock.FACING), "Upper debug-stick use must rotate the entire owl");
        context.assertTrue(bottom.getValue(GlauxBlock.HALF) == DoubleBlockHalf.LOWER && top.getValue(GlauxBlock.HALF) == DoubleBlockHalf.UPPER, "Debug editing changed the internal halves");
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void blockEntityDoesNotPersistConversationOrIdentity(GameTestHelper context) {
        BlockPos lower = fixture(context, 2);
        var data = context.getLevel().getBlockEntity(lower).saveWithoutMetadata(context.getLevel().registryAccess());
        context.assertTrue(data.isEmpty(), "Cosmetic/client conversation must not be saved in the world");
        context.succeed();
    }

    private static BlockPos fixture(GameTestHelper context, int x) {
        BlockPos lower = context.absolutePos(new BlockPos(x, 2, 2));
        context.getLevel().setBlock(lower.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        var state = GlauxRegistry.BLOCK.defaultBlockState();
        context.getLevel().setBlock(lower, state, Block.UPDATE_ALL);
        context.getLevel().setBlock(lower.above(), state.setValue(GlauxBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
        return lower;
    }

    private static net.minecraft.server.level.ServerPlayer survivalPlayer(GameTestHelper context) {
        // TestContext's creative server-player subclass hardcodes isCreative()
        // to true, even after changeGameMode. Use a real survival player here.
        var world = context.getLevel();
        var profile = new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "GlauxSurvival");
        var data = net.minecraft.server.network.CommonListenerCookie.createInitial(profile, false);
        var player = new net.minecraft.server.level.ServerPlayer(world.getServer(), world, profile, data.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        world.getServer().getPlayerList().placeNewPlayer(connection, player, data);
        player.setGameMode(GameType.SURVIVAL);
        context.assertTrue(!player.isCreative(), "The survival fixture must exercise the actual survival drop path");
        return player;
    }
}
