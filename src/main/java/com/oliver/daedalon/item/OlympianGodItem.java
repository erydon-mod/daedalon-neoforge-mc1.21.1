package com.oliver.daedalon.item;

import com.oliver.daedalon.block.StatueBlock;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.gameevent.GameEvent;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** A saved per-stack selector which places ordinary, material-matched statue blocks. */
public final class OlympianGodItem extends Item {
    public static final String ID_SUFFIX = "olympian_god_statue";
    public static final String NEXT_OLYMPIAN_NBT = "DaedalonNextOlympian";
    // Registered once with the selectors; side-click editing performs no ID parsing or scans.
    private static final Map<Block, SwapTargets> SWAP_TARGETS = new IdentityHashMap<>();

    private final BlockItem[] statues;

    public OlympianGodItem(Properties settings, String materialPrefix) {
        super(settings);
        statues = new BlockItem[OlympianGodCycle.SUBJECTS.size()];
        for (int i = 0; i < statues.length; i++) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("daedalon", materialPrefix + "_"
                    + OlympianGodCycle.SUBJECTS.get(i) + "_statue");
            if (!(BuiltInRegistries.ITEM.get(id) instanceof BlockItem item)
                    || !(item.getBlock() instanceof StatueBlock)) {
                throw new IllegalStateException("Missing Olympian placement target: " + id);
            }
            statues[i] = item;
        }
        for (int i = 0; i < statues.length; i++) {
            SWAP_TARGETS.put(statues[i].getBlock(), new SwapTargets(
                    statues[(i + 1) % statues.length].getBlock(),
                    statues[(i + statues.length - 1) % statues.length].getBlock()));
        }
    }

    /** The tooltip and placement share the same cached target; neither scans the registry. */
    public BlockItem nextStatueItem(ItemStack stack) {
        return statues[nextIndex(stack)];
    }

    public static int nextIndex(ItemStack stack) {
        var data = stack.get(DataComponents.CUSTOM_DATA);
        return OlympianGodCycle.index(data == null ? 0 : data.copyTag().getInt(NEXT_OLYMPIAN_NBT));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        ItemStack selector = context.getItemInHand();
        if (selector.isEmpty()) return InteractionResult.FAIL;

        var state = context.getLevel().getBlockState(context.getClickedPos());
        SwapTargets swap = context.getClickedFace().getAxis().isHorizontal() ? SWAP_TARGETS.get(state.getBlock()) : null;
        if (swap != null) {
            var world = context.getLevel();
            var pos = context.getClickedPos();
            var player = context.getPlayer();
            if (player == null || !world.mayInteract(player, pos)
                    || !player.mayBuild() || !player.mayUseItemAt(pos, context.getClickedFace(), selector)) {
                return InteractionResult.FAIL;
            }
            Block target = player.isShiftKeyDown() ? swap.previous() : swap.next();
            var replacement = target.withPropertiesOf(state);
            if (!replacement.canSurvive(world, pos)) return InteractionResult.FAIL;
            if (!world.isClientSide) {
                if (!world.setBlock(pos, replacement, Block.UPDATE_ALL)) return InteractionResult.FAIL;
                world.playSound(null, pos, replacement.getSoundType().getPlaceSound(), SoundSource.BLOCKS, .5F, 1F);
                world.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
            }
            // Editing an existing statue neither consumes the item nor changes its placement cursor.
            return InteractionResult.sidedSuccess(world.isClientSide);
        }

        int index = nextIndex(selector);
        BlockItem target = statues[index];
        ItemStack placementStack = target.getDefaultInstance();
        // Only ordinary statue state belongs to the placed model. The selector's
        // cursor, custom name and any unrelated item data remain on the selector.
        var stateTag = selector.get(DataComponents.BLOCK_STATE);
        if (stateTag != null) placementStack.set(DataComponents.BLOCK_STATE, stateTag);

        InteractionResult result = target.useOn(new StatueUsageContext(context, placementStack));
        if (result.consumesAction() && !context.getLevel().isClientSide) {
            var player = context.getPlayer();
            if (player == null || !player.getAbilities().instabuild) selector.shrink(1);
            if (!selector.isEmpty()) {
                CustomData.update(DataComponents.CUSTOM_DATA, selector,
                        tag -> tag.putInt(NEXT_OLYMPIAN_NBT, OlympianGodCycle.next(index)));
            }
            if (player != null) player.getInventory().setChanged();
            // Creative keeps the stack count, so explicitly publish its changed
            // NBT too. No client-only cursor can drift after a rejected placement.
            if (player instanceof ServerPlayer serverPlayer) {
                serverPlayer.containerMenu.broadcastChanges();
            }
        }
        return result;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag type) {
        super.appendHoverText(stack, context, tooltip, type);
        tooltip.add(Component.translatable("tooltip.daedalon.olympian_god.cycle").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.daedalon.olympian_god.swap").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.daedalon.olympian_god.next", nextStatueItem(stack).getDescription())
                .withStyle(ChatFormatting.GRAY));
    }

    private record SwapTargets(Block next, Block previous) { }

    private static final class StatueUsageContext extends UseOnContext {
        private StatueUsageContext(UseOnContext source, ItemStack stack) {
            super(source.getLevel(), source.getPlayer(), source.getHand(), stack,
                    new BlockHitResult(source.getClickLocation(), source.getClickedFace(), source.getClickedPos(),
                            source.isInside()));
        }
    }
}
