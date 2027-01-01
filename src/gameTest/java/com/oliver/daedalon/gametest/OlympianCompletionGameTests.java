package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.BustBlock;
import com.oliver.daedalon.block.DecorOrientation;
import com.oliver.daedalon.block.StatueBlock;
import com.oliver.daedalon.registry.DecorMaterial;
import com.oliver.daedalon.registry.DecorMetal;
import com.oliver.daedalon.registry.ModItems;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/** Real registry coverage for all thirteen Olympians, with both sculptural forms. */
public final class OlympianCompletionGameTests {
    private static final List<String> SUBJECTS = List.of(
            "aphrodite", "apollo", "ares", "artemis", "athena", "demeter",
            "dionysus", "hephaestus", "hera", "hermes", "hestia", "poseidon", "zeus"
    );

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void everyOlympianHasBothFormsAndSharesOneProfileAcrossAllFinishes(GameTestHelper context) {
        var profiles = Collections.newSetFromMap(new IdentityHashMap<StatueBlock.Profile, Boolean>());
        Set<ResourceLocation> seen = new HashSet<>();
        Set<net.minecraft.world.item.Item> creativeItems = Set.copyOf(ModItems.blockItems());
        int checkedStates = 0;
        int minBoxes = Integer.MAX_VALUE;
        int maxBoxes = 0;
        for (String subject : SUBJECTS) {
            for (String form : List.of("statue", "bust")) {
                List<ResourceLocation> ids = familyIds(subject, form);
                context.assertTrue(ids.size() == 56, "Every divine form needs 54 stone and two metal finishes");
                StatueBlock reference = requireStatue(context, ids.get(0), form);
                context.assertTrue(profiles.add(reference.statueProfile()),
                        "Different gods/forms must retain separate measured profiles: " + subject + " " + form);
                BlockState referenceDefault = reference.defaultBlockState();
                VoxelShape referenceShape = collision(context, referenceDefault);
                for (ResourceLocation id : ids) {
                    context.assertTrue(seen.add(id), "Duplicate Olympian item: " + id);
                    StatueBlock block = requireStatue(context, id, form);
                    context.assertTrue(block.statueProfile() == reference.statueProfile(),
                            "Material variants must share the same measured mesh profile: " + id);
                    context.assertTrue(BuiltInRegistries.ITEM.get(id) == block.asItem() && creativeItems.contains(block.asItem()),
                            "Matching block item must be available in the Creative catalogue: " + id);
                    BlockState state = block.defaultBlockState();
                    context.assertTrue(state.getValue(StatueBlock.SIZE) == (form.equals("bust")
                                    ? StatueBlock.StatueSize.SMALL : StatueBlock.StatueSize.MEDIUM),
                            "Preserve the form's default size: " + id);
                    context.assertTrue(!state.getValue(StatueBlock.OFFSET)
                                    && state.getValue(StatueBlock.ORIENTATION) == DecorOrientation.STRAIGHT
                                    && state.getValue(StatueBlock.FACING) == Direction.NORTH,
                            "Default placement must be centred and face north: " + id);
                    context.assertTrue(block.getStateDefinition().getPossibleStates().size() == 48,
                            "Each finish needs three sizes, four facings, offset and diagonal controls: " + id);
                    context.assertTrue(collision(context, state) == referenceShape,
                            "Materials must reuse cached collision geometry: " + id);
                }
                // Existing diagonal tests exercise rotation mathematics. This checks every
                // requested divine profile is included and has all cached grounded poses.
                for (BlockState state : reference.getStateDefinition().getPossibleStates()) {
                    VoxelShape shape = collision(context, state);
                    context.assertTrue(!shape.isEmpty() && Math.abs(shape.min(Direction.Axis.Y)) < 1.0E-6,
                            "Every Olympian pose must remain grounded: " + subject + " " + form + " " + state);
                    context.assertTrue(collision(context, state) == shape,
                            "Pose shapes must be cached: " + subject + " " + form);
                    context.assertTrue(state.getShape(context.getLevel(), BlockPos.ZERO) == shape
                                    && state.getInteractionShape(context.getLevel(), BlockPos.ZERO) == shape,
                            "Sculpture outline, collision and raycasting must share one shape: " + state);
                    int boxes = shape.toAabbs().size();
                    context.assertTrue(boxes > 0 && boxes <= 50,
                            "Every Olympian pose must use at most 50 collision boxes: " + boxes + "/" + state);
                    minBoxes = Math.min(minBoxes, boxes);
                    maxBoxes = Math.max(maxBoxes, boxes);
                    checkedStates++;
                }
                if (subject.equals("hestia")
                        || (form.equals("statue") && (subject.equals("hermes") || subject.equals("hephaestus")))) {
                    context.assertTrue(reference.rotationStepsFromSource(Direction.NORTH) == 0,
                            "Newly prepared source meshes must use the measured north-facing profile: " + subject + " " + form);
                }
            }
        }
        context.assertTrue(profiles.size() == 26 && seen.size() == 1456 && checkedStates == 1248,
                "Cover all 13 gods, both forms, 56 finishes and 48 poses per measured profile");
        System.out.println("DAEDALON_OLYMPIAN_COMPLETION passed profiles=" + profiles.size()
                + " variants=" + seen.size() + " poses=" + checkedStates + " boxes=" + minBoxes + ".." + maxBoxes);
        context.succeed();
    }

    private static List<ResourceLocation> familyIds(String subject, String form) {
        List<ResourceLocation> ids = new ArrayList<>();
        for (DecorMaterial material : DecorMaterial.values()) {
            ids.add(ResourceLocation.fromNamespaceAndPath("daedalon", material.id() + "_" + subject + "_" + form));
            ids.add(ResourceLocation.fromNamespaceAndPath("daedalon", material.id() + "_aged_" + subject + "_" + form));
        }
        for (DecorMetal metal : DecorMetal.values()) {
            ids.add(ResourceLocation.fromNamespaceAndPath("daedalon", metal.id() + "_" + subject + "_" + form));
        }
        return ids;
    }

    private static StatueBlock requireStatue(GameTestHelper context, ResourceLocation id, String form) {
        context.assertTrue(BuiltInRegistries.BLOCK.containsKey(id), "Missing Olympian block: " + id);
        Block block = BuiltInRegistries.BLOCK.get(id);
        context.assertTrue(block instanceof StatueBlock, "Olympian block must use shared statue rendering: " + id);
        context.assertTrue((block instanceof BustBlock) == form.equals("bust"),
                "Olympian block has the wrong sculptural form: " + id);
        return (StatueBlock) block;
    }

    private static VoxelShape collision(GameTestHelper context, BlockState state) {
        return state.getCollisionShape(context.getLevel(), BlockPos.ZERO, CollisionContext.empty());
    }
}
