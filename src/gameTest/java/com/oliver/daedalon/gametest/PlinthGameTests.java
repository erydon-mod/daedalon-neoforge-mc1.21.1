package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.PlinthBlock;
import com.oliver.daedalon.client.search.PlinthSearchVocabulary;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.Items;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

public final class PlinthGameTests {
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void fountainSearchAndTooltipsCoverEveryPlinth(GameTestHelper context) {
        var fountain = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("daedalon", "fountain"));
        var waterFeature = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("daedalon", "water_feature"));
        int count = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            if (!(block instanceof PlinthBlock plinth) || !plinth.supportsFountains()) continue;
            count++;
            var stack = block.asItem().getDefaultInstance();
            context.assertTrue(stack.is(fountain) && stack.is(waterFeature),
                    "Every plinth must appear in fountain and water feature tag searches");
            var terms = PlinthSearchVocabulary.terms(stack);
            context.assertTrue(terms.contains("fountain") && terms.contains("fountains"),
                    "All browser aliases must include singular and plural fountain searches");
            for (var tooltipContext : new TooltipFlag[]{TooltipFlag.NORMAL, TooltipFlag.NORMAL.asCreative()}) {
                var tooltip = stack.getTooltipLines(Item.TooltipContext.EMPTY, null, tooltipContext);
                for (String key : new String[]{"tooltip.daedalon.plinth.fountain", "tooltip.daedalon.plinth.fountain_use"}) {
                    context.assertTrue(tooltip.stream().anyMatch(line -> line.getContents() instanceof TranslatableContents text
                                    && text.getKey().equals(key)),
                            "Hover and Creative indexing must both include " + key);
                }
            }
        }
        context.assertTrue(count == 270, "Cover all five styles and 54 normal/aged finishes");
        var unrelated = Items.STONE.getDefaultInstance();
        context.assertTrue(PlinthSearchVocabulary.terms(unrelated).isEmpty(), "Ordinary blocks must not gain fountain aliases");
        context.assertTrue(PlinthSearchVocabulary.appendTerms("stone", unrelated).equals("stone"),
                "Unrelated REI entries must keep their original search text");
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void allPlinthStatesFillDrainAndPersist(GameTestHelper context) {
        var world = context.getLevel();
        BlockPos pos = context.absolutePos(new BlockPos(2, 2, 2));
        int count = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            if (!(block instanceof PlinthBlock plinth)) continue;
            count++;
            CompoundTag legacy = new CompoundTag();
            legacy.putString("Name", BuiltInRegistries.BLOCK.getKey(block).toString());
            context.assertTrue(BlockState.CODEC.parse(NbtOps.INSTANCE, legacy).result().orElseThrow()
                    == block.defaultBlockState(), "Legacy plinths must load dry without changing appearance");
            for (BlockState dry : block.getStateDefinition().getPossibleStates()) {
                if (dry.getValue(PlinthBlock.WATERLOGGED)) continue;
                world.setBlock(pos, dry, Block.UPDATE_ALL);
                context.assertTrue(!plinth.canPlaceLiquid(null, world, pos, dry, Fluids.LAVA), "Plinths must reject lava");
                context.assertTrue(plinth.placeLiquid(world, pos, dry, Fluids.WATER.getSource(false)),
                        "Every plinth state must accept water");
                BlockState wet = world.getBlockState(pos);
                context.assertTrue(wet == dry.setValue(PlinthBlock.WATERLOGGED, true), "Filling must preserve size, offset and facing");
                context.assertTrue(wet.getFluidState().isSource(), "Waterlogged plinth must retain source water");
                var saved = BlockState.CODEC.encodeStart(NbtOps.INSTANCE, wet).result().orElseThrow();
                context.assertTrue(BlockState.CODEC.parse(NbtOps.INSTANCE, saved).result().orElseThrow() == wet,
                        "Waterlogging must survive save and load");
                context.assertTrue(plinth.pickupBlock(null, world, pos, wet).is(Items.WATER_BUCKET), "Bucket must recover water");
                context.assertTrue(world.getBlockState(pos) == dry, "Draining must leave the plinth intact");
            }
        }
        context.assertTrue(count == 280, "All five styles, 54 stone finishes and both metals must be covered");
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void placementInWaterKeepsTheSource(GameTestHelper context) {
        var world = context.getLevel();
        var player = context.makeMockServerPlayerInLevel();
        BlockPos pos = context.absolutePos(new BlockPos(2, 2, 2));
        world.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        for (PlinthBlock.Style style : PlinthBlock.Style.values()) {
            var block = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_" + style.styleId() + "_plinth"));
            world.setBlock(pos, Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
            var placement = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, block.asItem().getDefaultInstance(),
                    new BlockHitResult(Vec3.atBottomCenterOf(pos), Direction.UP, pos.below(), false));
            var state = block.getStateForPlacement(placement);
            context.assertTrue(placement.getClickedPos().equals(pos), "Placement must target water cell");
            context.assertTrue(state.getValue(PlinthBlock.WATERLOGGED), "Underwater placement must preserve source water");
            world.setBlock(pos, state, Block.UPDATE_ALL);
            context.assertTrue(world.getFluidState(pos).isSource(), "Placed plinth must contain source water");
        }
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 100)
    public void flowingWaterDoesNotBreakPlinths(GameTestHelper context) {
        var world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(0, 2, 0));
        for (PlinthBlock.Style style : PlinthBlock.Style.values()) {
            BlockPos pos = origin.offset(style.ordinal(), 0, 1);
            world.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            world.setBlock(pos.south().below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            BlockState state = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_" + style.styleId() + "_plinth"))
                    .defaultBlockState().setValue(PlinthBlock.SIZE, PlinthBlock.Size.SMALL);
            world.setBlock(pos, state, Block.UPDATE_ALL);
            // Water must meet the plinth before finding an easier downhill route.
            world.setBlock(pos.above(), Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
        }
        context.runAtTickTime(40, () -> {
            for (PlinthBlock.Style style : PlinthBlock.Style.values()) {
                BlockPos pos = origin.offset(style.ordinal(), 0, 1);
                var state = world.getBlockState(pos);
                context.assertTrue(state.getBlock() instanceof PlinthBlock, "Flowing water must not wash away " + style);
                // Java's standard Waterloggable accepts source water, not flowing water.
                // Flow must leave the decoration intact; a bucket fills its water cell.
                context.assertTrue(((PlinthBlock) state.getBlock()).placeLiquid(
                        world, pos, state, Fluids.WATER.getSource(false)), "Source water must fill " + style);
                world.setBlock(pos.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                world.setBlock(pos.south(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                world.getBlockState(pos).updateShape(
                        Direction.SOUTH, Blocks.AIR.defaultBlockState(), world, pos, pos.south());
            }
        });
        context.runAtTickTime(60, () -> {
            for (PlinthBlock.Style style : PlinthBlock.Style.values()) {
                BlockPos pos = origin.offset(style.ordinal(), 0, 1);
                context.assertTrue(world.getFluidState(pos.south()).getType() != Fluids.EMPTY,
                        "Waterlogged plinth must resume flowing after a neighbor update");
            }
            context.succeed();
        });
    }
}
