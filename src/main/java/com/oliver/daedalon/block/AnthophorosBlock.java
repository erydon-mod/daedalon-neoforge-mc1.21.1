package com.oliver.daedalon.block;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.gameevent.GameEvent;

/** Hollow planter with contained earth or water and one shared mesh per width. */
public final class AnthophorosBlock extends BenchBlock implements SimpleWaterloggedBlock {
    public static final EnumProperty<Contents> CONTENTS = EnumProperty.create("contents", Contents.class);
    public static final double HEIGHT = 1.0;
    public static final double DEPTH = 1.188486;
    public static final double FLOOR_HEIGHT = 0.26;

    public AnthophorosBlock(Properties settings) {
        super(settings, "anthophoros");
        registerDefaultState(defaultBlockState().setValue(CONTENTS, Contents.EMPTY));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(CONTENTS);
    }

    @Override
    public ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack usedStack, BlockState state, Level world, BlockPos pos, Player player,
                              InteractionHand hand, BlockHitResult hit) {
        ItemStack held = player.getItemInHand(hand);
        Contents contents = state.getValue(CONTENTS);
        boolean addingEarth = contents.canFillWith(Contents.EARTH)
                && (held.is(Items.DIRT) || held.is(Items.COARSE_DIRT) || held.is(Items.ROOTED_DIRT));
        boolean removingEarth = contents == Contents.EARTH && held.getItem() instanceof ShovelItem;
        if (!addingEarth && !removingEarth) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!world.isClientSide && world.setBlock(pos,
                state.setValue(CONTENTS, addingEarth ? Contents.EARTH : Contents.EMPTY), Block.UPDATE_ALL)) {
            if (!player.getAbilities().instabuild) {
                if (addingEarth) {
                    held.shrink(1);
                } else {
                    Block.popResource(world, pos, new ItemStack(Items.DIRT));
                    held.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
                }
            }
            world.playSound(null, pos, addingEarth ? SoundEvents.GRAVEL_PLACE : SoundEvents.GRAVEL_BREAK,
                    SoundSource.BLOCKS, 1.0F, 1.0F);
            world.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
        }
        return ItemInteractionResult.sidedSuccess(world.isClientSide);
    }

    @Override
    public boolean canPlaceLiquid(Player player, BlockGetter world, BlockPos pos, BlockState state, Fluid fluid) {
        return state.getValue(CONTENTS).canFillWith(Contents.WATER) && fluid == Fluids.WATER;
    }

    @Override
    public boolean placeLiquid(LevelAccessor world, BlockPos pos, BlockState state, FluidState fluidState) {
        if (!canPlaceLiquid(null, world, pos, state, fluidState.getType())) return false;
        // Like the fountain, this is contained water: do not expose an ordinary
        // FluidState or schedule water ticks that would spill through the shell.
        return world.isClientSide() || world.setBlock(pos, state.setValue(CONTENTS, Contents.WATER), Block.UPDATE_ALL);
    }

    @Override
    public ItemStack pickupBlock(Player player, LevelAccessor world, BlockPos pos, BlockState state) {
        if (state.getValue(CONTENTS) != Contents.WATER) return ItemStack.EMPTY;
        if (!world.isClientSide() && !world.setBlock(pos, state.setValue(CONTENTS, Contents.EMPTY), Block.UPDATE_ALL)) {
            return ItemStack.EMPTY;
        }
        return new ItemStack(Items.WATER_BUCKET);
    }

    public enum Contents implements StringRepresentable {
        EMPTY("empty"), EARTH("earth"), WATER("water");

        private final String id;

        Contents(String id) {
            this.id = id;
        }

        /** Filling never replaces existing contents or accepts an empty fill. */
        public boolean canFillWith(Contents fill) {
            return this == EMPTY && (fill == EARTH || fill == WATER);
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    private static final java.util.Map<VoxelShape,VoxelShape> EARTH_SHAPES = new java.util.concurrent.ConcurrentHashMap<>();

    @Override
    protected VoxelShape shape(BlockState state) {
        VoxelShape shell = super.shape(state);
        if (state.getValue(CONTENTS) != Contents.EARTH) return shell;
        return EARTH_SHAPES.computeIfAbsent(shell, key -> {
            AnthophorosFillProfile fill = AnthophorosFillProfile.forWidth(state.getValue(WIDTH));
            boolean alongX = state.getValue(FACING).getAxis() == Direction.Axis.Z;
            double x = alongX ? fill.halfWidth() : fill.halfDepth();
            double z = alongX ? fill.halfDepth() : fill.halfWidth();
            return net.minecraft.world.phys.shapes.Shapes.joinUnoptimized(key, net.minecraft.world.phys.shapes.Shapes.box(
                    .5 - x, FLOOR_HEIGHT, .5 - z, .5 + x, fill.surfaceY(), .5 + z), net.minecraft.world.phys.shapes.BooleanOp.OR);
        });
    }
}
