package com.oliver.daedalon.block;

import com.oliver.daedalon.item.DaedalonBlockPick;
import com.oliver.daedalon.registry.ModBlocks;
import java.util.HashMap;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import java.util.ArrayList;
import java.util.List;

/** Bounded click-time chain edits. No periodic search or block entity is required. */
public final class LanternPlacement {
    public static final int MAX_CHAIN=64;
    private static final ThreadLocal<UseOnContext> ORIGINAL_USE=new ThreadLocal<>();
    private LanternPlacement() {}
    /** Own the original face/hit before any general block-item context redirects. */
    public static InteractionResult use(UseOnContext original,BlockItem item) {
        InteractionResult extended=tryExtend(original,item.getBlock());
        if(extended!=null) return extended;
        // Vanilla reapplies the block state component after getPlacementState. Old picked
        // items must not override mounting selected by this new support click.
        var tag=original.getItemInHand().get(DataComponents.BLOCK_STATE);
        if (tag != null && !DaedalonBlockPick.copied(original.getItemInHand())) {
            var values = new HashMap<>(tag.properties());
            values.remove("mount");
            values.remove("facing");
            values.remove("canopy");
            original.getItemInHand().set(DataComponents.BLOCK_STATE, new BlockItemStateProperties(values));
        }
        UseOnContext previous=ORIGINAL_USE.get();ORIGINAL_USE.set(original);
        try { return item.place(new OriginalPlacement(original)); }
        finally { if(previous==null) ORIGINAL_USE.remove();else ORIGINAL_USE.set(previous); }
    }
    public static Direction clickedSide(BlockPlaceContext context) {
        UseOnContext original=ORIGINAL_USE.get();return original==null?context.getClickedFace():original.getClickedFace();
    }

    public static BlockPos resolveOwner(BlockGetter world,BlockPos pos) {
        BlockState state=world.getBlockState(pos);
        if (state.getBlock() instanceof LanternBlock) return pos.immutable();
        if (state.getBlock() instanceof LanternPartBlock) return LanternPartBlock.resolveAnchorPos(world,pos,state);
        if (!(state.getBlock() instanceof LanternChainBlock)) return null;
        for (int i=1;i<=MAX_CHAIN+1;i++) {
            BlockPos below=pos.below(i);BlockState found=world.getBlockState(below);
            if (found.getBlock() instanceof LanternChainBlock) continue;
            return found.getBlock() instanceof LanternBlock && found.getValue(LanternBlock.MOUNT)==LanternBlock.Mount.HANGING?below:null;
        }
        return null;
    }
    public static List<BlockPos> assemblyCells(BlockGetter world,BlockPos hit) {
        BlockPos owner=resolveOwner(world,hit);
        if (owner==null) return List.of();
        List<BlockPos> result=new ArrayList<>();result.add(owner);
        for(int offset:new int[]{-1,1}) {
            BlockPos part=owner.above(offset);
            if(LanternPartBlock.isOwnedBy(world.getBlockState(part),part,owner)) result.add(part);
        }
        for (int i=1;i<=MAX_CHAIN;i++) {
            BlockPos chain=owner.above(i);
            if (!(world.getBlockState(chain).getBlock() instanceof LanternChainBlock)) break;
            result.add(chain);
        }
        return List.copyOf(result);
    }
    public static void clearChainAbove(Level world,BlockPos owner) {
        for (int i=1;i<=MAX_CHAIN;i++) {
            BlockPos pos=owner.above(i);
            if (!(world.getBlockState(pos).getBlock() instanceof LanternChainBlock)) break;
            world.removeBlock(pos,false);
        }
    }
    public static void syncChainSize(Level world,BlockPos owner,LanternBlock.Size size) {
        for (int i=1;i<=MAX_CHAIN;i++) {
            BlockPos pos=owner.above(i);BlockState state=world.getBlockState(pos);
            if (!(state.getBlock() instanceof LanternChainBlock)) break;
            if (state.getValue(LanternBlock.SIZE)!=size) world.setBlock(pos,state.setValue(LanternBlock.SIZE,size),Block.UPDATE_ALL);
        }
    }
    /** Returns null for ordinary item placement. Chain adjustment does not create or consume a lantern. */
    public static InteractionResult tryExtend(UseOnContext context,Block requested) {
        if (!(requested instanceof LanternBlock) || context.getClickedFace()!=Direction.DOWN) return null;
        Player player=context.getPlayer();
        if (player!=null && player.isSecondaryUseActive()) return null;
        Level world=context.getLevel();BlockPos owner=resolveOwner(world,context.getClickedPos());
        if (owner==null) return null;
        BlockState old=world.getBlockState(owner);
        if (old.getValue(LanternBlock.MOUNT)!=LanternBlock.Mount.HANGING) return null;
        if (assemblyCells(world,owner).stream().filter(p->world.getBlockState(p).getBlock() instanceof LanternChainBlock).count()>=MAX_CHAIN) return InteractionResult.FAIL;
        BlockPos target=owner.below();BlockState found=world.getBlockState(target);
        if (!found.isAir() && !LanternPartBlock.isOwnedBy(found,target,owner)) return InteractionResult.FAIL;
        BlockState lowered=old.setValue(LanternBlock.CANOPY,false);
        if (!LanternBlock.canOccupy(world,target,lowered)) return InteractionResult.FAIL;
        if (player!=null && (!player.getAbilities().mayBuild || !world.mayInteract(player,owner) || !world.mayInteract(player,target)
                || LanternBlock.needsLowerPart(lowered) && !world.mayInteract(player,target.below()))) return InteractionResult.FAIL;
        if (world.isClientSide) return InteractionResult.SUCCESS;
        // Transfer the owner into its new cell before syncing any available interaction cells.
        BlockState chain=ModBlocks.lanternChain().defaultBlockState().setValue(LanternBlock.SIZE,old.getValue(LanternBlock.SIZE)).setValue(LanternBlock.CANOPY,old.getValue(LanternBlock.CANOPY));
        world.setBlock(owner,chain,Block.UPDATE_ALL);
        world.setBlock(target,lowered,Block.UPDATE_ALL);
        return InteractionResult.CONSUME;
    }
    public static BlockPlaceContext redirect(BlockPlaceContext context,Block requested) {
        if (!(requested instanceof LanternBlock) || clickedSide(context)!=Direction.DOWN || context.getPlayer()==null || !context.getPlayer().isSecondaryUseActive()) return context;
        UseOnContext original=ORIGINAL_USE.get();
        BlockPos support=original!=null?original.getClickedPos():context.replacingClickedOnBlock()?context.getClickedPos():context.getClickedPos().relative(context.getClickedFace().getOpposite());
        BlockPos owner=resolveOwner(context.getLevel(),support);
        if (owner==null) return context;
        BlockState found=context.getLevel().getBlockState(owner);
        if (found.getValue(LanternBlock.MOUNT)!=LanternBlock.Mount.HANGING) return context;
        BlockPos target=owner.below(LanternBlock.needsLowerPart(found)?2:1);
        return new LowerPlacement(context,target);
    }
    private static final class OriginalPlacement extends BlockPlaceContext {
        private OriginalPlacement(UseOnContext original) {
            super(original.getLevel(),original.getPlayer(),original.getHand(),original.getItemInHand(),
                    new BlockHitResult(original.getClickLocation(),original.getClickedFace(),original.getClickedPos(),original.isInside()));
        }
    }
    public static final class LowerPlacement extends BlockPlaceContext {
        private final BlockPos target;
        private LowerPlacement(BlockPlaceContext original,BlockPos target) { super(original);this.target=target;replaceClicked=false; }
        @Override public BlockPos getClickedPos() { return target==null?super.getClickedPos():target; }
        @Override public Direction getClickedFace() { return Direction.DOWN; }
    }
}
