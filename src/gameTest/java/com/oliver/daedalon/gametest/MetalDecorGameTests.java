package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.BustBlock;
import com.oliver.daedalon.block.CorbelBlock;
import com.oliver.daedalon.block.FinialBlock;
import com.oliver.daedalon.block.FriezeBlock;
import com.oliver.daedalon.block.PanelBlock;
import com.oliver.daedalon.block.FountainAssemblyPlacement;
import com.oliver.daedalon.block.PlinthBlock;
import com.oliver.daedalon.block.StatueBlock;
import com.oliver.daedalon.block.UrnBlock;
import com.oliver.daedalon.block.entity.FountainBasinBlockEntity;
import com.oliver.daedalon.registry.DecorMetal;
import com.oliver.daedalon.registry.ArchitecturalFinish;
import com.oliver.daedalon.registry.ModBlocks;
import com.oliver.daedalon.client.search.PlinthSearchVocabulary;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

public final class MetalDecorGameTests {
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void carvedFinishesRetainPlacementControlsAndMaterialTags(GameTestHelper context) {
        int count = 0;
        for (Block stone : ModBlocks.blocks()) {
            if (!(stone instanceof FriezeBlock) && !(stone instanceof PanelBlock)) continue;
            String path = BuiltInRegistries.BLOCK.getKey(stone).getPath();
            if (!path.startsWith("aganite_") || path.startsWith("aganite_aged_")) continue;
            String suffix = path.substring("aganite_".length());
            for (ArchitecturalFinish finish : ArchitecturalFinish.values()) {
                if (stone instanceof PanelBlock && !finish.supportsPanel()) continue;
                ResourceLocation id = ResourceLocation.fromNamespaceAndPath("daedalon", finish.id() + "_" + suffix);
                Block block = BuiltInRegistries.BLOCK.get(id);
                context.assertTrue(stone.getClass() == block.getClass(), "Finish changed block type: " + id);
                context.assertTrue(stone.getStateDefinition().getProperties().equals(block.getStateDefinition().getProperties()),
                        "Finish changed placement controls: " + id);
                context.assertTrue(stone.getStateDefinition().getPossibleStates().size() == block.getStateDefinition().getPossibleStates().size(),
                        "Finish changed state variants: " + id);
                context.assertTrue(BuiltInRegistries.ITEM.get(id) == block.asItem(), "Missing finish item: " + id);
                context.assertTrue(block.defaultBlockState().is(TagKey.create(Registries.BLOCK,
                        ResourceLocation.fromNamespaceAndPath("daedalon", finish.id()))), "Missing finish search tag: " + id);
                boolean metal = block.defaultBlockState().is(TagKey.create(Registries.BLOCK,
                        ResourceLocation.fromNamespaceAndPath("material", "metal")));
                context.assertTrue(metal == (finish == ArchitecturalFinish.BRONZE || finish == ArchitecturalFinish.SILVER), "Wrong finish material: " + id);
                count++;
            }
        }
        context.assertTrue(count == 36, "Expected 36 carved finishes, found " + count);
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void everyMetalDecorVariantRetainsItsStoneControlsAndTags(GameTestHelper context) {
        int count = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
            if (!id.getNamespace().equals("daedalon") || !requestedFamily(block)) continue;
            String path = id.getPath();
            if (!path.startsWith("bronze_") && !path.startsWith("silver_")) continue;
            count++;
            String metal = path.substring(0, path.indexOf('_'));
            String suffix = path.substring(path.indexOf('_') + 1);
            ResourceLocation stoneId = ResourceLocation.fromNamespaceAndPath("daedalon", suffix.equals("spartan_promachos_statue")
                    ? "statue_spartan_promachos_aganite" : "aganite_" + suffix);
            Block stone = BuiltInRegistries.BLOCK.get(stoneId);
            context.assertTrue(stone.getClass() == block.getClass(), "Block type changed for " + id);
            context.assertTrue(stone.getStateDefinition().getProperties().equals(block.getStateDefinition().getProperties()),
                    "Placement controls changed for " + id);
            context.assertTrue(stone.getStateDefinition().getPossibleStates().size() == block.getStateDefinition().getPossibleStates().size(),
                    "State variants changed for " + id);
            context.assertTrue(BuiltInRegistries.ITEM.get(id) == block.asItem(), "Missing matching block item for " + id);
            context.assertTrue(block.defaultBlockState().is(TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("daedalon", metal))),
                    "Missing metal search tag for " + id);
            context.assertTrue(!block.defaultBlockState().is(TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("material", "stone"))),
                    "Metal classified as stone: " + id);
            if (block instanceof PlinthBlock plinth) {
                context.assertTrue(!plinth.supportsFountains(), "Metal plinth must stay decorative: " + id);
                var stack = block.asItem().getDefaultInstance();
                context.assertTrue(PlinthSearchVocabulary.terms(stack).isEmpty(), "Decorative plinth has fountain aliases: " + id);
                context.assertTrue(stack.getTooltipLines(Item.TooltipContext.EMPTY, null, TooltipFlag.NORMAL).stream().noneMatch(line ->
                                line.getContents() instanceof TranslatableContents text
                                        && text.getKey().startsWith("tooltip.daedalon.plinth.fountain")),
                        "Decorative plinth has fountain instructions: " + id);
            }
        }
        // 38 statue/bust profiles (including both horses), 11 urns and five each of plinths, finials and corbels.
        context.assertTrue(count == 128, "Expected 128 bronze/silver decorations, found " + count);
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void metalPlinthsCannotBecomeFountainAttachments(GameTestHelper context) {
        BlockPos anchor = context.absolutePos(new BlockPos(3, 2, 3));
        Block basinBlock = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_gothic_fountain_basin"));
        context.getLevel().setBlock(anchor, basinBlock.defaultBlockState(), Block.UPDATE_ALL);
        FountainBasinBlockEntity basin = (FountainBasinBlockEntity) context.getLevel().getBlockEntity(anchor);
        var player = context.makeMockServerPlayerInLevel();
        for (PlinthBlock.Style style : PlinthBlock.Style.values()) {
            for (DecorMetal metal : DecorMetal.values()) {
                Block plinth = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", metal.id() + "_" + style.styleId() + "_plinth"));
                context.assertTrue(basin.addPlinthUse(plinth.defaultBlockState()) == FountainBasinBlockEntity.AdditionResult.BLOCKED,
                        "Metal plinth accepted by fountain: " + style + " " + metal);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(plinth));
                var hit = new BlockHitResult(Vec3.atCenterOf(anchor), Direction.UP, anchor, false);
                context.assertTrue(FountainAssemblyPlacement.tryAttach(new UseOnContext(player, InteractionHand.MAIN_HAND, hit), plinth) == null,
                        "Metal plinth must retain ordinary item placement");
                context.assertTrue(!basin.hasPlinth(), "Rejected metal plinth must not change the fountain");
            }
        }
        context.succeed();
    }

    private static boolean requestedFamily(Block block) {
        return block instanceof UrnBlock || block instanceof StatueBlock || block instanceof BustBlock
                || block instanceof PlinthBlock || block instanceof FinialBlock || block instanceof CorbelBlock;
    }
}
