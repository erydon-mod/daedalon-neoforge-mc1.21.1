package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.*;
import com.oliver.daedalon.item.DaedalonDebugProperties;
import com.oliver.daedalon.options.OptionPolicy;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.Items;
import net.minecraft.nbt.NbtOps;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.GameType;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Checks the real registered blocks and the transformed vanilla debug-stick entry points. */
public final class DebugControlGameTests {
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void everyRegisteredModelExposesOnlyItsOrderedPlayerControls(GameTestHelper context) {
        Set<Class<?>> families = new HashSet<>();
        int checked = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            if (!BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals("daedalon")) continue;
            BlockState state = block.defaultBlockState();
            List<String> actual = controls(state);
            var options = OptionPolicy.controls(context.getLevel(), BlockPos.ZERO, state);
            context.assertTrue(options.stream().map(p -> p.getName()).toList().equals(actual),
                    "Options and Debug Stick disagree for " + block);
            for (var property : options) {
                var choices = OptionPolicy.choices(context.getLevel(), BlockPos.ZERO, state, property);
                context.assertTrue(choices.contains(state) && choices.stream().distinct().count() == choices.size(),
                        "No current choice or duplicate choices for " + block + " " + property.getName());
                if (block instanceof StatueBlock && property == StatueBlock.FACING) {
                    context.assertTrue(choices.size() == 8 && choices.stream()
                            .map(choice -> OptionPolicy.label(choice, property)).distinct().count() == 8,
                            "Eight distinct 45-degree statue poses");
                }
                if (property == LanternBlock.LIGHT) {
                    context.assertTrue(choices.stream().map(LanternBlock::light).distinct().count() == 3,
                            "A single lantern control combines lit and brightness");
                }
            }
            List<String> expected;
            if (block instanceof CapitalPartBlock || block instanceof FountainBasinPartBlock
                    || block instanceof MonopterosPartBlock || block instanceof ObeliskPartBlock || block instanceof LanternPartBlock
                    || block instanceof LanternChainBlock) expected = List.of();
            else if (block instanceof CapitalBlock) expected = List.of("size", "capital_orientation");
            else if (block instanceof FinialBlock
                    || block instanceof TwoSizeDecorBlock) expected = List.of("size");
            else if (block instanceof SizedDecorBlock) expected = List.of("size", "offset", "facing");
            else if (block instanceof StatueBlock || block instanceof UrnBlock) expected = List.of("size", "offset", "facing");
            else if (block instanceof PlinthBlock) expected = List.of("size", "offset", "facing", "waterlogged");
            else if (block instanceof LouterionBasinBlock) expected = List.of("size", "waterlogged");
            else if (block instanceof FountainBasinBlock) expected = List.of("size", "raised_base", "waterlogged");
            else if (block instanceof HedraBlock) expected = List.of("width", "orientation");
            else if (block instanceof AnthophorosBlock) expected = List.of("width", "facing", "contents");
            else if (block instanceof BenchBlock) expected = List.of("width", "facing");
            else if (block instanceof MonopterosBlock) expected = List.of("diameter");
            else if (block instanceof CorbelBlock) expected = List.of("size", "facing");
            else if (block instanceof PanelBlock) expected = List.of("size", "ceiling", "facing");
            else if (block instanceof LanternBlock) expected = List.of("size", "mount", "facing", "light");
            else if (block instanceof FriezeBlock frieze) {
                expected = frieze.style().sections() > 1 ? List.of("facing", "pattern", "manual_corner") : List.of("facing", "manual_corner");
                List<String> manual = frieze.style().sections() > 1
                        ? List.of("facing", "pattern", "manual_corner", "join") : List.of("facing", "manual_corner", "join");
                context.assertTrue(controls(state.setValue(FriezeBlock.MANUAL_CORNER, FriezeBlock.CornerMode.CORNER)).equals(manual),
                        "Manual frieze joins must follow facing/pattern: " + BuiltInRegistries.BLOCK.getKey(block));
            } else if (block instanceof FacingDecorBlock || block instanceof com.oliver.daedalon.glaux.GlauxBlock) expected = List.of("facing");
            else expected = List.of();
            context.assertTrue(actual.equals(expected), "Unexpected controls for " + BuiltInRegistries.BLOCK.getKey(block)
                    + ": expected " + expected + ", got " + actual);
            families.add(block.getClass());
            checked++;
        }
        context.assertTrue(checked > 100 && families.size() >= 16, "Audit must cover the live model registry");
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void freshAndLegacySticksSelectAndEditTheSameRealUrnControls(GameTestHelper context) {
        var world = context.getLevel();
        BlockPos pos = context.absolutePos(new BlockPos(2, 2, 2));
        var player = context.makeMockServerPlayerInLevel();
        world.getServer().getPlayerList().getOps().add(new ServerOpListEntry(player.getGameProfile(), 4, false));
        player.setGameMode(GameType.CREATIVE);
        var urn = BuiltInRegistries.BLOCK.stream().filter(block -> block instanceof UrnBlock).findFirst().orElseThrow();
        BlockState original = urn.defaultBlockState();
        world.setBlock(pos, original, Block.UPDATE_ALL);
        var stick = Items.DEBUG_STICK.getDefaultInstance();
        player.setItemInHand(InteractionHand.MAIN_HAND, stick);
        var usage = new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
        Items.DEBUG_STICK.canAttackBlock(original, world, pos, player);
        context.assertTrue(TestComponents.data(stick).getString(DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT).equals("size"),
                "A fresh left-click must select the primary Size control");
        context.assertTrue(world.getBlockState(pos) == original, "Selecting a control must preserve every state value");
        Items.DEBUG_STICK.useOn(usage);
        context.assertTrue(world.getBlockState(pos) == original.setValue(UrnBlock.SIZE, UrnBlock.UrnSize.LARGE),
                "Size must cycle medium to large through the real debug-stick entry point");
        Items.DEBUG_STICK.canAttackBlock(world.getBlockState(pos), world, pos, player);
        context.assertTrue(TestComponents.data(stick).getString(DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT).equals("offset"),
                "The next selected setting must be Offset");
        Items.DEBUG_STICK.useOn(usage);
        context.assertTrue(world.getBlockState(pos).getValue(UrnBlock.OFFSET), "Offset false must cycle to true");

        var legacy = Items.DEBUG_STICK.getDefaultInstance();
        String id = BuiltInRegistries.BLOCK.getKey(urn).toString();
        TestComponents.debug(legacy, id, "facing");
        player.setItemInHand(InteractionHand.MAIN_HAND, legacy);
        BlockState before = world.getBlockState(pos);
        Items.DEBUG_STICK.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)));
        context.assertTrue(world.getBlockState(pos) == before.setValue(UrnBlock.FACING, Direction.EAST),
                "A legacy per-block Facing selection must remain selected and cycle north to east");
        context.assertTrue(TestComponents.data(legacy).getString(DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT).equals("facing")
                        && TestComponents.selected(legacy, id).equals("facing"),
                "Both current shared and legacy vanilla selections must remain readable");
        world.removeBlock(pos, false);
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void friezeManualCornerCyclesFacesWithTheDebugStick(GameTestHelper context) {
        var world = context.getLevel();
        BlockPos pos = context.absolutePos(new BlockPos(3, 2, 3));
        var player = context.makeMockServerPlayerInLevel();
        world.getServer().getPlayerList().getOps().add(new ServerOpListEntry(player.getGameProfile(), 4, false));
        player.setGameMode(GameType.CREATIVE);

        for (FriezeBlock.Style style : FriezeBlock.Style.values()) {
            Block block = BuiltInRegistries.BLOCK.stream()
                    .filter(candidate -> candidate instanceof FriezeBlock frieze && frieze.style() == style)
                    .findFirst().orElseThrow();
            var stick = Items.DEBUG_STICK.getDefaultInstance();
            TestComponents.debug(stick,
                    BuiltInRegistries.BLOCK.getKey(block).toString(), FriezeBlock.MANUAL_CORNER.getName());
            player.setItemInHand(InteractionHand.MAIN_HAND, stick);
            var usage = new UseOnContext(player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));

            BlockState straight = block.defaultBlockState();
            world.setBlock(pos, straight, Block.UPDATE_ALL);
            Items.DEBUG_STICK.useOn(usage);
            context.assertTrue(world.getBlockState(pos) == straight.setValue(FriezeBlock.MANUAL_CORNER, FriezeBlock.CornerMode.CORNER),
                    "Manual Corner must still lock a straight frieze");
            Items.DEBUG_STICK.useOn(usage);
            context.assertTrue(world.getBlockState(pos) == straight, "A straight frieze must unlock again");
            world.removeBlock(pos, false);

            for (Direction facing : Direction.Plane.HORIZONTAL) {
                for (FriezeBlock.Join join : FriezeBlock.Join.values()) {
                    if (join == FriezeBlock.Join.STRAIGHT) continue;
                    BlockState panel = block.defaultBlockState().setValue(FriezeBlock.FACING, facing)
                            .setValue(FriezeBlock.PATTERN, style.sections() - 1);
                    BlockState corner = panel.setValue(FriezeBlock.JOIN, join);
                    boolean inner = join == FriezeBlock.Join.INNER_LEFT || join == FriezeBlock.Join.INNER_RIGHT;
                    Direction side = join.left ? facing.getClockWise() : facing.getCounterClockWise();
                    BlockPos back = pos.relative(facing.getOpposite());
                    BlockPos wall = inner ? pos.relative(side) : back.relative(side);
                    if (inner) world.setBlock(back, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                    world.setBlock(wall, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                    world.setBlock(pos, panel, Block.UPDATE_ALL);

                    for (int arm = 0; arm < 2; arm++) {
                        BlockPos neighbor = pos.relative(FriezeBlock.armEdge(corner, arm));
                        world.setBlock(neighbor, panel.setValue(FriezeBlock.FACING, FriezeBlock.armFacing(corner, arm))
                                .setValue(FriezeBlock.MANUAL_CORNER, FriezeBlock.CornerMode.CORNER), Block.UPDATE_ALL);
                    }

                    for (FriezeBlock.CornerMode mode : List.of(FriezeBlock.CornerMode.FIRST_FACE,
                            FriezeBlock.CornerMode.SECOND_FACE, FriezeBlock.CornerMode.CORNER)) {
                        Items.DEBUG_STICK.useOn(usage);
                        BlockState placed = world.getBlockState(pos);
                        context.assertTrue(placed == corner.setValue(FriezeBlock.MANUAL_CORNER, mode),
                                style + " " + facing + " " + join + " did not select " + mode);
                        var encoded = BlockState.CODEC.encodeStart(NbtOps.INSTANCE, placed).result().orElseThrow();
                        context.assertTrue(BlockState.CODEC.parse(NbtOps.INSTANCE, encoded).result().orElseThrow() == placed,
                                "The selected frieze face did not survive serialization");

                        for (int arm = 0; arm < 2; arm++) {
                            Direction edge = FriezeBlock.armEdge(corner, arm);
                            BlockPos neighborPos = pos.relative(edge);
                            BlockState neighbor = world.getBlockState(neighborPos);
                            int neighborArm = FriezeBlock.armEdge(neighbor, 0) == edge.getOpposite() ? 0 : 1;
                            boolean visible = arm == 0 ? mode != FriezeBlock.CornerMode.SECOND_FACE
                                    : mode != FriezeBlock.CornerMode.FIRST_FACE;
                            context.assertTrue(FriezeBlock.connected(world, neighborPos, neighbor, neighborArm) == visible,
                                    "A neighboring frieze connected to the wrong face");
                            if (!inner) {
                                context.assertTrue(outsideArmCollides(world, pos, placed, arm, style.depth()) == visible,
                                        "Outside collision did not follow the selected face: " + placed + " arm " + arm);
                            }
                        }

                        if (inner && mode != FriezeBlock.CornerMode.CORNER) {
                            Direction face = mode == FriezeBlock.CornerMode.FIRST_FACE
                                    ? facing : FriezeBlock.secondaryFacing(corner);
                            BlockState flat = panel.setValue(FriezeBlock.FACING, face)
                                    .setValue(FriezeBlock.MANUAL_CORNER, FriezeBlock.CornerMode.CORNER);
                            context.assertTrue(placed.getCollisionShape(world, pos) == flat.getCollisionShape(world, pos),
                                    "An inside face kept the hidden arm's collision");
                        }
                    }

                    player.setShiftKeyDown(true);
                    Items.DEBUG_STICK.useOn(usage);
                    player.setShiftKeyDown(false);
                    world.removeBlock(wall, false);
                    context.assertTrue(world.getBlockState(pos) == corner.setValue(FriezeBlock.MANUAL_CORNER, FriezeBlock.CornerMode.SECOND_FACE),
                            "Reverse cycling or a neighbor edit lost the selected face");
                    world.removeBlock(pos, false);
                    world.removeBlock(back, false);
                    for (int arm = 0; arm < 2; arm++) world.removeBlock(pos.relative(FriezeBlock.armEdge(corner, arm)), false);
                }
            }
        }
        context.succeed();
    }

    private static boolean outsideArmCollides(BlockGetter world, BlockPos pos, BlockState state, int arm, double depth) {
        // Sample well inside this half of the mitre and away from the dividing line.
        Vec3 end = Vec3.atLowerCornerOf(FriezeBlock.armEdge(state, arm).getNormal());
        Vec3 otherEnd = Vec3.atLowerCornerOf(FriezeBlock.armEdge(state, 1 - arm).getNormal());
        Vec3 sample = new Vec3(0.5, 0.5, 0.5)
                .add(end.scale(0.5 - depth * 0.2))
                .add(otherEnd.scale(0.5 - depth * 0.8));
        // Some reliefs are thinner at mid-height. A vertical ray tests the selected arm across its full carved profile.
        return state.getCollisionShape(world, pos).clip(Vec3.atLowerCornerOf(pos).add(sample).add(0, 1, 0),
                Vec3.atLowerCornerOf(pos).add(sample).add(0, -1, 0), pos) != null;
    }

    private static List<String> controls(BlockState state) {
        return DaedalonDebugProperties.ordered(state).stream().map(property -> property.getName()).toList();
    }
}
