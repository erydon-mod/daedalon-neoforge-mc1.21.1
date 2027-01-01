package com.oliver.daedalon.mixin;

import com.oliver.daedalon.Daedalon;
import com.oliver.daedalon.block.CapitalBlock;
import com.oliver.daedalon.block.AnthophorosBlock;
import com.oliver.daedalon.block.CapitalPartBlock;
import com.oliver.daedalon.block.FinialBlock;
import com.oliver.daedalon.block.FriezeBlock;
import com.oliver.daedalon.block.HedraBlock;
import com.oliver.daedalon.block.FountainBasinBlock;
import com.oliver.daedalon.block.MonopterosBlock;
import com.oliver.daedalon.block.MonopterosPartBlock;
import com.oliver.daedalon.block.ObeliskPartBlock;
import com.oliver.daedalon.block.SizedDecorBlock;
import com.oliver.daedalon.block.FountainBasinPartBlock;
import com.oliver.daedalon.block.FountainBowlModel;
import com.oliver.daedalon.block.PlinthBlock;
import com.oliver.daedalon.block.LanternBlock;
import com.oliver.daedalon.block.LanternChainBlock;
import com.oliver.daedalon.block.LanternPartBlock;
import com.oliver.daedalon.block.LanternPlacement;
import com.oliver.daedalon.block.LouterionBasinBlock;
import com.oliver.daedalon.block.entity.FountainBasinBlockEntity;
import com.oliver.daedalon.item.DaedalonDebugProperties;
import com.oliver.daedalon.item.DecorRotationControl;
import net.minecraft.world.item.component.DebugStickState;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DebugStickItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** Makes Daedalon model controls consistent without changing vanilla blocks. */
// Run before ERYDON's older companion fallback so current Daedalon owns all of its controls.
@Mixin(value = DebugStickItem.class, priority = 800)
abstract class DebugStickItemMixin {
    private static final String BASIN_SIZE_CONTROL = "basin_size";
    private static final String RAISED_BASE_CONTROL = "raised_base";
    private static final String PLINTH_SIZE_CONTROL = "plinth_size";
    private static final String TIER_CONTROL = "tiers";
    private static final String WATERLOGGED_CONTROL = "waterlogged";
    private static final String FACING_CONTROL = "facing";

    @Inject(method = "handleInteraction", at = @At("HEAD"), cancellable = true)
    private void daedalon$useOrderedRememberedProperty(
            Player player,
            BlockState state,
            LevelAccessor world,
            BlockPos pos,
            boolean update,
            ItemStack stack,
            CallbackInfoReturnable<Boolean> callback
    ) {
        BlockState targetState = state;
        BlockPos targetPos = pos;
        if (state.getBlock() instanceof LanternPartBlock || state.getBlock() instanceof LanternChainBlock) {
            targetPos=LanternPlacement.resolveOwner(world,pos);
            if (targetPos==null) { callback.setReturnValue(false);return; }
            targetState=world.getBlockState(targetPos);
        }
        if (state.getBlock() instanceof CapitalPartBlock) {
            targetPos = CapitalPartBlock.resolveAnchorPos(world, pos, state);
            if (targetPos==null) { callback.setReturnValue(false); return; }
            targetState = world.getBlockState(targetPos);
            if (!(targetState.getBlock() instanceof CapitalBlock)
                    || targetState.getValue(CapitalBlock.SIZE) != CapitalBlock.Size.DOUBLE) {
                callback.setReturnValue(false);
                return;
            }
            CapitalPartBlock.repairOffsets(world,targetPos);
        }
        if (state.getBlock() instanceof FountainBasinPartBlock) {
            BlockPos anchorPos = FountainBasinPartBlock.resolveAnchorPos(world, pos, state);
            if (anchorPos == null) {
                callback.setReturnValue(false);
                return;
            }
            targetPos = anchorPos;
            targetState = world.getBlockState(anchorPos);
        }

        if (state.getBlock() instanceof MonopterosPartBlock) {
            BlockPos anchorPos = MonopterosPartBlock.resolveAnchorPos(world, pos, state);
            if (anchorPos == null) { callback.setReturnValue(false); return; }
            targetPos = anchorPos;
            targetState = world.getBlockState(anchorPos);
        }
        if (state.getBlock() instanceof ObeliskPartBlock) {
            BlockPos anchorPos = ObeliskPartBlock.resolveAnchorPos(world, pos, state);
            if (anchorPos == null) { callback.setReturnValue(false); return; }
            targetPos = anchorPos;
            targetState = world.getBlockState(anchorPos);
        }
        if (com.oliver.daedalon.glaux.GlauxRegistry.isGlaux(targetState)) {
            targetPos = com.oliver.daedalon.glaux.GlauxRegistry.basePos(world, targetPos);
            targetState = world.getBlockState(targetPos);
        }
        if (!Daedalon.MOD_ID.equals(BuiltInRegistries.BLOCK.getKey(targetState.getBlock()).getNamespace())) {
            return;
        }
        if (!player.canUseGameMasterBlocks()) {
            callback.setReturnValue(false);
            return;
        }

        if (targetState.getBlock() instanceof FountainBasinBlock basinBlock
                && world.getBlockEntity(targetPos) instanceof FountainBasinBlockEntity basin) {
            editFountain(
                    player,
                    stack,
                    update,
                    player.isSecondaryUseActive(),
                    world,
                    targetPos,
                    targetState,
                    basinBlock,
                    basin,
                    callback
            );
            return;
        }

        List<Property<?>> properties = DaedalonDebugProperties.ordered(targetState);
        String rememberedName = rememberedName(stack, targetState, state);
        Property<?> selected = DaedalonDebugProperties.selectControl(properties,
                DaedalonDebugProperties.remembered(properties, rememberedName), update, player.isSecondaryUseActive());
        if (selected == null) {
            sendMessage(player, Component.translatable(
                    "item.minecraft.debug_stick.empty",
                    BuiltInRegistries.BLOCK.getKey(targetState.getBlock()).toString()
            ));
            callback.setReturnValue(false);
            return;
        }
        rememberProperty(stack, targetState, state, selected.getName());

        if (update) {
            boolean backwards = player.isSecondaryUseActive();
            BlockState updated;
            if (selected == FriezeBlock.MANUAL_CORNER) {
                updated = FriezeBlock.cycleManualCorner(world, targetPos, targetState, backwards);
            } else {
                updated = cycleState(targetState, selected, backwards);
                if (updated.getBlock() instanceof FriezeBlock) {
                    updated = FriezeBlock.refresh(world, targetPos, updated);
                }
            }
            if (targetState.getBlock() instanceof LanternBlock && !LanternBlock.canOccupy(world,targetPos,updated)) {
                callback.setReturnValue(true);
                return;
            }
            if (targetState.getBlock() instanceof FinialBlock finial
                    && selected == FinialBlock.SIZE
                    && !finial.canSurvive(updated,world,targetPos)) {
                callback.setReturnValue(true);
                return;
            }
            if (targetState.getBlock() instanceof CapitalBlock capital
                    && selected == CapitalBlock.SIZE
                    && !capital.canChangeSize(world,targetPos,updated)) {
                callback.setReturnValue(true);
                return;
            }
            if (targetState.getBlock() instanceof FountainBasinBlock basin
                    && (selected == FountainBasinBlock.SIZE || selected == FountainBasinBlock.RAISED_BASE)
                    && !basin.canChangeSize(world, targetPos, updated)) {
                callback.setReturnValue(true);
                return;
            }
            if (targetState.getBlock() instanceof LouterionBasinBlock basin
                    && selected == LouterionBasinBlock.SIZE && !basin.canSurvive(updated, world, targetPos)) {
                callback.setReturnValue(true);
                return;
            }
            if (targetState.getBlock() instanceof MonopterosBlock && !MonopterosBlock.canOccupy(world, targetPos, updated)) {
                callback.setReturnValue(true);
                return;
            }
            if (targetState.getBlock() instanceof SizedDecorBlock
                    && !SizedDecorBlock.canChangeSize(world, targetPos, updated)) {
                callback.setReturnValue(true);
                return;
            }
            world.setBlock(targetPos, updated, updated.getBlock() instanceof FriezeBlock
                    || com.oliver.daedalon.glaux.GlauxRegistry.isGlaux(updated) ? 3 : 18);
            sendMessage(player, Component.translatable(
                    "item.minecraft.debug_stick.update",
                    displayPropertyName(updated, selected),
                    displayValueName(updated, selected)
            ));
        } else {
            sendMessage(player, Component.translatable(
                    "item.minecraft.debug_stick.select",
                    displayPropertyName(targetState, selected),
                    displayValueName(targetState, selected)
            ));
        }
        callback.setReturnValue(true);
    }

    private static void editFountain(Player player,
                                     ItemStack stack,
                                     boolean update,
                                     boolean backwards,
                                     LevelAccessor world,
                                     BlockPos pos,
                                     BlockState basinState,
                                     FountainBasinBlock basinBlock,
                                     FountainBasinBlockEntity basin,
                                     CallbackInfoReturnable<Boolean> callback) {
        BlockState plinth = basin.plinthState();
        List<String> controls = DaedalonDebugProperties.fountainControls(plinth != null);
        String rememberedName = rememberedName(stack, basinState, basinState);
        rememberedName = rememberedFountainControl(rememberedName, plinth != null);
        String selected = DaedalonDebugProperties.selectControl(controls, rememberedName, update, backwards);
        rememberControl(stack, selected);

        if (update) {
            String updatedValue;
            boolean replaced;
            switch (selected) {
                case BASIN_SIZE_CONTROL -> {
                    BlockState updated = cycleState(
                            basinState,
                            FountainBasinBlock.SIZE,
                            backwards
                    );
                    if (!basinBlock.canChangeSize(world, pos, updated)) {
                        callback.setReturnValue(true);
                        return;
                    }
                    replaced = world.setBlock(pos, updated, 18);
                    updatedValue = valueName(updated, FountainBasinBlock.SIZE);
                }
                case RAISED_BASE_CONTROL -> {
                    BlockState updated = cycleState(basinState, FountainBasinBlock.RAISED_BASE, backwards);
                    replaced = basinBlock.canChangeSize(world, pos, updated) && world.setBlock(pos, updated, 18);
                    updatedValue = valueName(updated, FountainBasinBlock.RAISED_BASE);
                }
                case PLINTH_SIZE_CONTROL -> {
                    BlockState updated = cycleState(plinth, PlinthBlock.SIZE, backwards);
                    replaced = basin.replacePlinth(updated);
                    updatedValue = valueName(updated, PlinthBlock.SIZE);
                }
                case TIER_CONTROL -> {
                    FountainBowlModel.TierCount updated = DaedalonDebugProperties.cycle(
                            basin.allowedTierCounts(),
                            basin.tierCount(),
                            backwards
                    );
                    replaced = basin.replaceTierCount(updated);
                    updatedValue = updated.getSerializedName();
                }
                case WATERLOGGED_CONTROL -> {
                    BlockState updated = cycleState(
                            basinState,
                            FountainBasinBlock.WATERLOGGED,
                            backwards
                    );
                    replaced = basinBlock.canChangeSize(world, pos, updated)
                            && world.setBlock(pos, updated, 18);
                    updatedValue = valueName(updated, FountainBasinBlock.WATERLOGGED);
                }
                case FACING_CONTROL -> {
                    BlockState updated = cycleState(plinth, PlinthBlock.FACING, backwards);
                    replaced = basin.replacePlinth(updated);
                    updatedValue = valueName(updated, PlinthBlock.FACING);
                }
                default -> {
                    callback.setReturnValue(false);
                    return;
                }
            }
            if (!replaced) {
                callback.setReturnValue(true);
                return;
            }
            sendMessage(player, Component.translatable(
                    "item.minecraft.debug_stick.update",
                    selected,
                    updatedValue
            ));
        } else {
            sendMessage(player, Component.translatable(
                    "item.minecraft.debug_stick.select",
                    selected,
                    fountainValueName(basinState, plinth, basin, selected)
            ));
        }
        callback.setReturnValue(true);
    }

    private static String rememberedName(ItemStack stack, BlockState owner, BlockState clicked) {
        String remembered = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                .copyTag().getString(DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT);
        if (!remembered.isEmpty()) return remembered;
        var vanilla = stack.getOrDefault(DataComponents.DEBUG_STICK_STATE, DebugStickState.EMPTY);
        var property = vanilla.properties().get(owner.getBlockHolder());
        if (property == null) property = vanilla.properties().get(clicked.getBlockHolder());
        return property == null ? "" : property.getName();
    }

    private static void rememberControl(ItemStack stack, String name) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack,
                tag -> tag.putString(DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT, name));
    }

    private static void rememberProperty(ItemStack stack, BlockState owner, BlockState clicked, String name) {
        rememberControl(stack, name);
        // The vanilla component can only serialize properties declared on its target block.
        var selection = stack.getOrDefault(DataComponents.DEBUG_STICK_STATE, DebugStickState.EMPTY);
        var ownerProperty = owner.getBlock().getStateDefinition().getProperty(name);
        var clickedProperty = clicked.getBlock().getStateDefinition().getProperty(name);
        if (ownerProperty != null) selection = selection.withProperty(owner.getBlockHolder(), ownerProperty);
        if (clickedProperty != null) selection = selection.withProperty(clicked.getBlockHolder(), clickedProperty);
        stack.set(DataComponents.DEBUG_STICK_STATE, selection);
    }

    private static String rememberedFountainControl(String rememberedName, boolean hasPlinth) {
        if ("bowls".equals(rememberedName)) {
            return hasPlinth ? TIER_CONTROL : BASIN_SIZE_CONTROL;
        }
        if ("size".equals(rememberedName)) {
            return hasPlinth ? PLINTH_SIZE_CONTROL : BASIN_SIZE_CONTROL;
        }
        return rememberedName;
    }

    private static String fountainValueName(BlockState basinState,
                                            BlockState plinth,
                                            FountainBasinBlockEntity basin,
                                            String control) {
        return switch (control) {
            case BASIN_SIZE_CONTROL -> valueName(basinState, FountainBasinBlock.SIZE);
            case RAISED_BASE_CONTROL -> valueName(basinState, FountainBasinBlock.RAISED_BASE);
            case PLINTH_SIZE_CONTROL -> valueName(plinth, PlinthBlock.SIZE);
            case TIER_CONTROL -> basin.tierCount().getSerializedName();
            case WATERLOGGED_CONTROL -> valueName(
                    basinState,
                    FountainBasinBlock.WATERLOGGED
            );
            case FACING_CONTROL -> valueName(plinth, PlinthBlock.FACING);
            default -> "";
        };
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static BlockState cycleState(BlockState state, Property property, boolean backwards) {
        if(state.getBlock() instanceof LanternBlock && property==LanternBlock.LIGHT)
            return LanternBlock.withLight(state,DaedalonDebugProperties.cycle(DaedalonDebugProperties.orderedValues(LanternBlock.LIGHT),LanternBlock.light(state),backwards));
        if(state.getBlock() instanceof LanternBlock && property==LanternBlock.MOUNT)
            return LanternBlock.withMount(state,DaedalonDebugProperties.cycle(DaedalonDebugProperties.orderedValues(LanternBlock.MOUNT),state.getValue(LanternBlock.MOUNT),backwards));
        if(state.getBlock() instanceof HedraBlock && property==HedraBlock.ORIENTATION)
            return HedraBlock.withOrientation(state,DaedalonDebugProperties.cycle(DaedalonDebugProperties.orderedValues(HedraBlock.ORIENTATION),HedraBlock.orientation(state),backwards));
        if (property == BlockStateProperties.HORIZONTAL_FACING && DecorRotationControl.appliesTo(state)) {
            return DecorRotationControl.cycle(state, backwards);
        }
        Comparable current = state.getValue(property);
        Comparable next = (Comparable) DaedalonDebugProperties.cycle(
                DaedalonDebugProperties.orderedValues(property),
                current,
                backwards
        );
        return state.setValue(property, next);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static String valueName(BlockState state, Property property) {
        if(state.getBlock() instanceof LanternBlock && property==LanternBlock.LIGHT) return LanternBlock.light(state).getSerializedName();
        if(state.getBlock() instanceof HedraBlock && property==HedraBlock.ORIENTATION) return HedraBlock.orientation(state).getSerializedName();
        return property.getName(state.getValue(property));
    }

    private static Object displayPropertyName(BlockState state, Property<?> property) {
        if (state.getBlock() instanceof AnthophorosBlock && property == AnthophorosBlock.CONTENTS)
            return Component.translatable("property.daedalon.planter_contents");
        if (property == FriezeBlock.MANUAL_CORNER) return Component.translatable("property.daedalon.manual_corner");
        if(state.getBlock() instanceof LanternBlock && property==LanternBlock.LIGHT) return Component.translatable("property.daedalon.lantern_light");
        if(state.getBlock() instanceof LanternBlock && property==LanternBlock.MOUNT) return Component.translatable("property.daedalon.lantern_mount");
        if(state.getBlock() instanceof HedraBlock && property==HedraBlock.ORIENTATION) return Component.translatable("property.daedalon.orientation");
        if (property == BlockStateProperties.HORIZONTAL_FACING && DecorRotationControl.appliesTo(state)) {
            return Component.translatable("property.daedalon.orientation");
        }
        if (state.getBlock() instanceof CapitalBlock) {
            if (property == CapitalBlock.SIZE) return Component.translatable("property.daedalon.capital_size");
            if (property.getName().equals("capital_orientation")) return Component.translatable("property.daedalon.capital_orientation");
        }
        return property.getName();
    }

    private static Object displayValueName(BlockState state, Property<?> property) {
        if (state.getBlock() instanceof AnthophorosBlock && property == AnthophorosBlock.CONTENTS)
            return Component.translatable("option.daedalon.planter.contents." + valueName(state, property));
        if (property == FriezeBlock.MANUAL_CORNER) {
            FriezeBlock.CornerMode mode = state.getValue(FriezeBlock.MANUAL_CORNER);
            String option = switch (mode) {
                case AUTOMATIC -> "automatic";
                case FIRST_FACE -> "first_face";
                case SECOND_FACE -> "second_face";
                case CORNER -> "corner";
            };
            if (mode != FriezeBlock.CornerMode.AUTOMATIC && state.getValue(FriezeBlock.JOIN) == FriezeBlock.Join.STRAIGHT) {
                option = "locked";
            }
            return Component.translatable("option.daedalon.manual_corner." + option);
        }
        if(state.getBlock() instanceof LanternBlock && property==LanternBlock.LIGHT) return Component.translatable("option.daedalon.lantern.light."+LanternBlock.light(state).getSerializedName());
        if(state.getBlock() instanceof LanternBlock && property==LanternBlock.MOUNT) return Component.translatable("option.daedalon.lantern.mount."+state.getValue(LanternBlock.MOUNT).getSerializedName());
        if(state.getBlock() instanceof HedraBlock && property==HedraBlock.ORIENTATION) return Component.translatable("option.daedalon.hedra.orientation."+valueName(state,property));
        if (property == BlockStateProperties.HORIZONTAL_FACING && DecorRotationControl.appliesTo(state)) {
            return Component.translatable("option.daedalon.orientation." + DecorRotationControl.valueName(state));
        }
        if (state.getBlock() instanceof CapitalBlock) {
            if (property == CapitalBlock.SIZE) return Component.translatable("option.daedalon.capital.size." + valueName(state, property));
            if (property.getName().equals("capital_orientation")) return Component.translatable("option.daedalon.capital.orientation." + valueName(state, property));
        }
        return valueName(state, property);
    }

    private static void sendMessage(Player player, Component message) {
        ((ServerPlayer) player).sendSystemMessage(message, true);
    }
}
