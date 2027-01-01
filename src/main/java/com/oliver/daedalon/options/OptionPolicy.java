package com.oliver.daedalon.options;

import com.oliver.daedalon.block.*;
import com.oliver.daedalon.glaux.GlauxRegistry;
import com.oliver.daedalon.item.DaedalonDebugProperties;
import com.oliver.daedalon.item.DecorRotationControl;
import com.oliver.daedalon.item.OlympianGodItem;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;

import java.util.ArrayList;
import java.util.List;

/** Resolve the owner before listing controls. The client and server replay the same state transitions. */
public final class OptionPolicy {
    private OptionPolicy() {}

    public static BlockPos anchor(BlockGetter world, BlockPos pos) {
        var state = world.getBlockState(pos);
        var block = state.getBlock();
        BlockPos owner = pos;
        if (block instanceof LanternPartBlock || block instanceof LanternChainBlock)
            owner = LanternPlacement.resolveOwner(world, pos);
        else if (block instanceof CapitalPartBlock) owner = CapitalPartBlock.resolveAnchorPos(world, pos, state);
        else if (block instanceof FountainBasinPartBlock) owner = FountainBasinPartBlock.resolveAnchorPos(world, pos, state);
        else if (block instanceof MonopterosPartBlock) owner = MonopterosPartBlock.resolveAnchorPos(world, pos, state);
        else if (block instanceof ObeliskPartBlock) owner = ObeliskPartBlock.resolveAnchorPos(world, pos, state);
        else if (GlauxRegistry.isGlaux(state)) owner = GlauxRegistry.basePos(world, pos);
        return owner == null ? pos : owner;
    }

    public static List<Property<?>> controls(BlockGetter world, BlockPos pos, BlockState state) {
        if (!Options.owns(state)) return List.of();
        return DaedalonDebugProperties.ordered(state);
    }

    public static String label(BlockState state, Property<?> property) {
        if (property == LanternBlock.LIGHT) return LanternBlock.light(state).getSerializedName();
        if (property == BlockStateProperties.HORIZONTAL_FACING && DecorRotationControl.appliesTo(state))
            return DecorRotationControl.valueName(state);
        if (property == HedraBlock.ORIENTATION) return HedraBlock.orientation(state).getSerializedName();
        if (property == FriezeBlock.MANUAL_CORNER && state.getValue(FriezeBlock.JOIN) == FriezeBlock.Join.STRAIGHT
                && state.getValue(FriezeBlock.MANUAL_CORNER) != FriezeBlock.CornerMode.AUTOMATIC) return "locked";
        return null;
    }

    public static List<BlockState> choices(BlockGetter world, BlockPos pos, BlockState state, Property<?> property) {
        if (property == LanternBlock.LIGHT)
            return DaedalonDebugProperties.orderedValues(LanternBlock.LIGHT).stream()
                    .map(v -> v == LanternBlock.light(state) ? state : LanternBlock.withLight(state, v)).toList();
        if (property == LanternBlock.MOUNT)
            return DaedalonDebugProperties.orderedValues(LanternBlock.MOUNT).stream()
                    .map(v -> v == state.getValue(LanternBlock.MOUNT) ? state : LanternBlock.withMount(state, v)).toList();
        if (property == HedraBlock.ORIENTATION)
            return DaedalonDebugProperties.orderedValues(HedraBlock.ORIENTATION).stream()
                    .map(v -> v == HedraBlock.orientation(state) ? state : HedraBlock.withOrientation(state, v)).toList();
        if (property == BlockStateProperties.HORIZONTAL_FACING && DecorRotationControl.appliesTo(state)) {
            var values = new ArrayList<BlockState>(8);
            BlockState pose = state.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                    .setValue(DecorOrientation.PROPERTY, DecorOrientation.STRAIGHT);
            for (int i = 0; i < 8; ++i) {
                values.add(pose);
                pose = DecorRotationControl.cycle(pose, false);
            }
            return List.copyOf(values);
        }
        if (property == FriezeBlock.MANUAL_CORNER && state.getValue(FriezeBlock.JOIN) == FriezeBlock.Join.STRAIGHT)
            return List.of(state.setValue(FriezeBlock.MANUAL_CORNER, FriezeBlock.CornerMode.AUTOMATIC),
                    state.setValue(FriezeBlock.MANUAL_CORNER, FriezeBlock.CornerMode.CORNER));
        if (property == FriezeBlock.PATTERN && state.getBlock() instanceof FriezeBlock frieze)
            return Options.values(state, property).stream()
                    .filter(v -> v.getValue(FriezeBlock.PATTERN) < frieze.style().sections()).toList();
        if (property == BlockStateProperties.HORIZONTAL_FACING)
            return List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST).stream()
                    .map(v -> state.setValue(BlockStateProperties.HORIZONTAL_FACING, v)).toList();
        return Options.values(state, property);
    }

    public static boolean apply(ServerPlayer player, BlockPos pos, BlockState expected, BlockState desired) {
        var world = player.serverLevel();
        if (!world.hasChunkAt(pos) || world.getBlockState(pos) != expected || !desired.is(expected.getBlock())
                || !Options.owns(expected) || expected == desired) return false;
        var block = expected.getBlock();
        if (block instanceof FriezeBlock) desired = FriezeBlock.refresh(world, pos, desired);
        if (block instanceof CapitalBlock) desired = CapitalSupportPlacement.fitted(desired, world, pos);
        if (!OptionFootprint.permits(player, pos, expected, desired)) return false;
        // Same update path as the debug stick. The owner runs its existing helper sync on replacement.
        return world.setBlock(pos, desired,
                block instanceof FriezeBlock || GlauxRegistry.isGlaux(desired) ? Block.UPDATE_ALL : 18);
    }

    public static void registerPrimary() {
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || !player.mayBuild()) return InteractionResult.PASS;
            var clicked = hit.getBlockPos();
            if (!world.hasChunkAt(clicked) || !Options.owns(world.getBlockState(clicked))) return InteractionResult.PASS;
            var pos = anchor(world, clicked);
            if (!world.hasChunkAt(pos)) return InteractionResult.FAIL;
            var state = world.getBlockState(pos);
            var stack = player.getItemInHand(hand);
            if (stack.isEmpty()) stack = player.getOffhandItem();
            if (!primary(state, stack, player.isSecondaryUseActive())) return InteractionResult.PASS;
            var properties = controls(world, pos, state);
            if (properties.isEmpty()) return InteractionResult.PASS;
            Property<?> property = state.getBlock() instanceof LanternBlock ? LanternBlock.LIGHT : properties.get(0);
            // Water is supplied with a bucket or through the Creative options editor.
            if (property == BlockStateProperties.WATERLOGGED || property == AnthophorosBlock.CONTENTS) return InteractionResult.PASS;
            var values = choices(world, pos, state, property);
            if (values.size() < 2) return InteractionResult.PASS;
            if (!world.isClientSide && player instanceof ServerPlayer server) {
                if (!player.mayInteract(world, clicked) || !world.mayInteract(player, clicked)) return InteractionResult.FAIL;
                apply(server, pos, state, DaedalonDebugProperties.cycle(values, state, player.isSecondaryUseActive()));
            }
            return InteractionResult.sidedSuccess(world.isClientSide);
        });
    }

    static boolean primary(BlockState state, ItemStack stack, boolean reverse) {
        if (!Options.primary(state, stack) || GlauxRegistry.isGlaux(state)
                || stack.getItem() instanceof OlympianGodItem) return false;
        if (stack.getItem() instanceof BlockItem placement) {
            if (reverse || placement.getBlock() == state.getBlock()) return false;
            if (state.getBlock() instanceof FountainBasinBlock && placement.getBlock() instanceof PlinthBlock) return false;
            if (state.getBlock() instanceof LanternBlock && placement.getBlock() instanceof LanternBlock) return false;
        }
        if (state.getBlock() instanceof FountainBasinBlock && reverse && stack.isEmpty()) return false;
        if (state.getBlock() instanceof AnthophorosBlock && !stack.isEmpty()) return false;
        return true;
    }
}
