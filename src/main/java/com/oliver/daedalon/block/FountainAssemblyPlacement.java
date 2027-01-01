package com.oliver.daedalon.block;

import com.oliver.daedalon.block.entity.FountainBasinBlockEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** Turns repeated uses of one plinth into a fixed fountain stack. */
public final class FountainAssemblyPlacement {
    private FountainAssemblyPlacement() {
    }

    /** Returns null when normal BlockItem placement should continue. */
    public static InteractionResult tryAttach(UseOnContext context, Block requestedBlock) {
        if (!(requestedBlock instanceof PlinthBlock plinth) || !plinth.supportsFountains()) {
            return null;
        }

        Level world = context.getLevel();
        BlockPos anchorPos = resolveAnchor(world, context.getClickedPos());
        if (anchorPos == null) {
            return null;
        }
        if (world.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!(world.getBlockEntity(anchorPos) instanceof FountainBasinBlockEntity basin)) {
            return InteractionResult.FAIL;
        }

        BlockState plinthState = requestedBlock.defaultBlockState()
                .setValue(PlinthBlock.OFFSET, false)
                .setValue(PlinthBlock.FACING, context.getHorizontalDirection());
        FountainBasinBlockEntity.AdditionResult result = basin.addPlinthUse(plinthState);
        Player player = context.getPlayer();
        switch (result) {
            case PLINTH_ADDED -> message(player, "message.daedalon.fountain_plinth_added");
            case BOWL_ADDED -> message(player, "message.daedalon.fountain_bowl_added");
            case COMPLETE -> {
                message(player, "message.daedalon.fountain_assembly_complete");
                return InteractionResult.FAIL;
            }
            case WRONG_PLINTH -> {
                message(player, "message.daedalon.fountain_plinth_mismatch");
                return InteractionResult.FAIL;
            }
            case BLOCKED -> {
                return InteractionResult.FAIL;
            }
        }

        if (player == null || !player.isCreative()) {
            context.getItemInHand().shrink(1);
        }
        return InteractionResult.CONSUME;
    }

    private static BlockPos resolveAnchor(Level world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        if (state.getBlock() instanceof FountainBasinBlock) {
            return pos.immutable();
        }
        if (state.getBlock() instanceof FountainBasinPartBlock) {
            BlockPos anchor = FountainBasinPartBlock.resolveAnchorPos(world, pos, state);
            if (anchor != null && world.getBlockState(anchor).getBlock() instanceof FountainBasinBlock) return anchor;
        }
        return null;
    }

    private static void message(Player player, String key) {
        if (player != null) {
            player.displayClientMessage(Component.translatable(key), true);
        }
    }
}
