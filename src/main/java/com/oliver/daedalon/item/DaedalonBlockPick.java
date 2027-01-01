package com.oliver.daedalon.item;

import com.oliver.daedalon.block.CapitalBlock;
import com.oliver.daedalon.block.CapitalPartBlock;
import com.oliver.daedalon.block.FountainBasinBlock;
import com.oliver.daedalon.block.FountainBasinPartBlock;
import com.oliver.daedalon.block.LanternBlock;
import com.oliver.daedalon.block.LanternChainBlock;
import com.oliver.daedalon.block.LanternPartBlock;
import com.oliver.daedalon.block.LanternPlacement;
import com.oliver.daedalon.block.LouterionBasinBlock;
import com.oliver.daedalon.block.MonopterosBlock;
import com.oliver.daedalon.block.MonopterosPartBlock;
import com.oliver.daedalon.block.ObeliskPartBlock;
import com.oliver.daedalon.block.SizedDecorBlock;
import com.oliver.daedalon.block.entity.FountainBasinBlockEntity;
import com.oliver.daedalon.glaux.GlauxBlock;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** Both pick actions start with the item for the visible object's owner. */
public final class DaedalonBlockPick {
    private static final String COPIED = "daedalon:copied_properties";

    private DaedalonBlockPick() {}

    public static boolean owns(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("daedalon");
    }

    public static ItemStack pick(LevelReader world, BlockPos hit, BlockState hitState, boolean properties) {
        BlockPos pos = owner(world, hit, hitState);
        if (pos == null) return ItemStack.EMPTY;
        BlockState state = world.getBlockState(pos);
        ItemStack stack = new ItemStack(state.getBlock());
        if (stack.isEmpty() || !properties) return stack;

        BlockItemStateProperties values = BlockItemStateProperties.EMPTY;
        for (Property<?> property : state.getProperties()) {
            if (property != BlockStateProperties.DOUBLE_BLOCK_HALF) values = values.with(property, state);
        }
        if (!values.isEmpty()) stack.set(DataComponents.BLOCK_STATE, values);
        if (state.getBlock() instanceof FountainBasinBlock && world.getBlockEntity(pos) instanceof FountainBasinBlockEntity basin) {
            basin.saveToItem(stack, world.registryAccess());
        }
        if (!values.isEmpty() || stack.has(DataComponents.BLOCK_ENTITY_DATA)) {
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putBoolean(COPIED, true));
        }
        return stack;
    }

    private static @Nullable BlockPos owner(BlockGetter world, BlockPos hit, BlockState state) {
        Block block = state.getBlock();
        if (block instanceof CapitalPartBlock) return CapitalPartBlock.resolveAnchorPos(world, hit, state);
        if (block instanceof MonopterosPartBlock) return MonopterosPartBlock.resolveAnchorPos(world, hit, state);
        if (block instanceof FountainBasinPartBlock) return FountainBasinPartBlock.resolveAnchorPos(world, hit, state);
        if (block instanceof ObeliskPartBlock) return ObeliskPartBlock.resolveAnchorPos(world, hit, state);
        if (block instanceof LanternChainBlock || block instanceof LanternPartBlock) return LanternPlacement.resolveOwner(world, hit);
        if (block instanceof GlauxBlock && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
            BlockState lower = world.getBlockState(hit.below());
            return lower.is(block) && lower.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER ? hit.below() : null;
        }
        return hit;
    }

    private static <T extends Comparable<T>> BlockState readProperty(BlockItemStateProperties values, BlockState state, Property<T> property) {
        if (property == BlockStateProperties.DOUBLE_BLOCK_HALF) return state;
        T value = values.get(property);
        return value == null ? state : state.setValue(property, value);
    }

    public static boolean copied(ItemStack stack) {
        var data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().getBoolean(COPIED);
    }

    public static boolean requiresFootprintPlacement(ItemStack stack) {
        if (!copied(stack) || !(stack.getItem() instanceof BlockItem item)) return false;
        Block block = item.getBlock();
        return block instanceof GlauxBlock || block instanceof LanternBlock || block instanceof CapitalBlock
                || block instanceof SizedDecorBlock || block instanceof MonopterosBlock
                || block instanceof LouterionBasinBlock || block instanceof FountainBasinBlock;
    }

    /** Check the copied footprint before vanilla writes the anchor or any of its helper blocks. */
    public static @Nullable BlockState placement(Block block, BlockPlaceContext context, @Nullable BlockState ordinary) {
        Level world = context.getLevel();
        BlockPos pos = context.getClickedPos();
        BlockState state = ordinary == null ? block.defaultBlockState() : ordinary;
        var values = context.getItemInHand().get(DataComponents.BLOCK_STATE);
        if (values != null) {
            for (Property<?> property : state.getProperties()) state = readProperty(values, state, property);
        }
        boolean fits;
        if (block instanceof CapitalBlock capital) fits = capital.canChangeSize(world, pos, state);
        else if (block instanceof LanternBlock) fits = LanternBlock.canOccupy(world, pos, state);
        else if (block instanceof MonopterosBlock) fits = MonopterosBlock.canOccupy(world, pos, state);
        else if (block instanceof SizedDecorBlock) fits = SizedDecorBlock.canChangeSize(world, pos, state);
        else if (block instanceof FountainBasinBlock) {
            var data = context.getItemInHand().get(DataComponents.BLOCK_ENTITY_DATA);
            FountainBasinBlockEntity basin = new FountainBasinBlockEntity(pos, state);
            if (data != null) basin.loadAdditional(data.copyTag(), world.registryAccess());
            fits = FountainBasinBlock.canOccupyAssembly(world, pos, state, basin.plinthState(), basin.bowlCount());
        } else fits = ordinary != null;
        return fits ? state : null;
    }
}
