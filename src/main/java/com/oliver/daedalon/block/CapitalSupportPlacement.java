package com.oliver.daedalon.block;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.metadata.CustomValue;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.BlockGetter;

/** Optional ERYDON support detection without a compile-time dependency on ERYDON. */
public final class CapitalSupportPlacement {
    private static final java.util.Map<Block, ColumnSupport> TRANSITIONS =
            new java.util.concurrent.ConcurrentHashMap<>();
    private CapitalSupportPlacement() {}

    /** One support read, or four for a double capital; never a render/light-thread world query. */
    public static BlockState fitted(BlockState capital, BlockGetter world, BlockPos anchor) {
        int width = capital.getValue(CapitalBlock.SIZE) == CapitalBlock.Size.DOUBLE ? 2 : 1;
        BlockState first = world.getBlockState(anchor.below());
        ColumnSupport column = TRANSITIONS.computeIfAbsent(first.getBlock(), CapitalSupportPlacement::transitionFor);
        CapitalTransition transition = column.transition(first);
        if (width == 1) {
            transition = column.orientedShaft(first, transition);
            CapitalTransition previous = capital.getValue(CapitalBlock.SUPPORT);
            if (transition != previous && capital.getBlock() instanceof CapitalBlock block) {
                capital = capital.setValue(block.orientationProperty(),
                        transition.fitOrientation(previous, block.orientation(capital)));
            }
        } else if (transition.isPilaster()) {
            transition = CapitalTransition.NONE;
        } else if (transition != CapitalTransition.NONE) {
            for (int x = 0; x < width; x++) for (int z = 0; z < width; z++) {
                if (x + z > 0) {
                    BlockState next = world.getBlockState(anchor.offset(x, -1, z));
                    if (!next.is(first.getBlock()) || column.transition(next) != transition) transition = CapitalTransition.NONE;
                }
            }
        }
        return capital.setValue(CapitalBlock.SUPPORT, transition);
    }

    // Earlier releases store the same two end flags but leave a bare shaft straight.
    private static final class WholeColumnRotation {
        static final boolean AVAILABLE = FabricLoader.getInstance().getModContainer("erydon")
                .map(mod -> supportsRotation(mod.getMetadata().getCustomValue("erydon:whole_column_rotation")))
                .orElse(false);
    }

    static boolean supportsRotation(CustomValue value) {
        return value != null && value.getType() == CustomValue.CvType.BOOLEAN && value.getAsBoolean();
    }

    private static ColumnSupport transitionFor(Block block) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
        if (!"erydon".equals(id.getNamespace())) return new ColumnSupport(CapitalTransition.NONE, null, null, null, null, null);
        CapitalTransition head = id.getPath().endsWith("_column_square") ? CapitalTransition.SQUARE
                : id.getPath().endsWith("_column_gothic") ? CapitalTransition.GOTHIC : CapitalTransition.NONE;
        var schema = block.getStateDefinition();
        DirectionProperty facing = id.getPath().endsWith("_column_circular_pilaster")
                && schema.getProperty("facing") instanceof DirectionProperty d
                && d.getPossibleValues().equals(BlockStateProperties.HORIZONTAL_FACING.getPossibleValues()) ? d : null;
        var part = schema.getProperty("part");
        // Only a structural discriminator is evidence of a bare non-head part.
        if (facing != null && !(part instanceof EnumProperty<?> && part.getValue("capital").isPresent())) part = null;
        boolean rotates = head != CapitalTransition.NONE && WholeColumnRotation.AVAILABLE;
        return new ColumnSupport(head, part, schema.getProperty("capital"), facing,
                rotates ? schema.getProperty("capital_orientation") : null,
                rotates ? schema.getProperty("base_orientation") : null);
    }

    private record ColumnSupport(CapitalTransition head, Property<?> part, Property<?> capital, DirectionProperty facing,
                                 Property<?> capitalTurn, Property<?> baseTurn) {
        CapitalTransition orientedShaft(BlockState support, CapitalTransition transition) {
            if (transition != CapitalTransition.SQUARE_SHAFT && transition != CapitalTransition.GOTHIC_SHAFT)
                return transition;
            // Match ERYDON's interpretation of older saves with independently turned ends.
            boolean turned = capitalTurn != null && "diagonal".equals(namedValue(support, capitalTurn))
                    || baseTurn != null && "diagonal".equals(namedValue(support, baseTurn));
            return turned ? transition.turnedShaft() : transition;
        }

        CapitalTransition transition(BlockState state) {
            if (head == CapitalTransition.NONE && facing == null) return head;
            boolean shaft = part != null && !"capital".equals(namedValue(state, part))
                    || capital != null && "none".equals(namedValue(state, capital));
            if (facing != null) return shaft ? CapitalTransition.pilaster(state.getValue(facing)) : CapitalTransition.NONE;
            return !shaft ? head : head == CapitalTransition.SQUARE
                    ? CapitalTransition.SQUARE_SHAFT : CapitalTransition.GOTHIC_SHAFT;
        }
    }

    private static String namedValue(BlockState state, Property<?> property) {
        Object value = state.getValues().get(property);
        return value instanceof StringRepresentable named ? named.getSerializedName() : "";
    }

    public static BlockPlaceContext redirect(BlockPlaceContext context, Block block) {
        if (!(block instanceof CapitalBlock) || context.getClickedFace() != Direction.UP) return context;
        BlockPos target = context.getClickedPos();
        BlockPos anchor = largeColumnAnchor(context.getLevel(), target);
        if (anchor == null || anchor.equals(target)) return context;
        BlockHitResult alignedHit = new BlockHitResult(
                new Vec3(anchor.getX() + 0.5, target.getY(), anchor.getZ() + 0.5),
                Direction.UP, anchor.below(), false);
        return new AlignedPlacementContext(context, alignedHit);
    }

    public static boolean isLargeColumnTop(BlockGetter world, BlockPos target) {
        return largeColumnAnchor(world, target) != null;
    }

    private static BlockPos largeColumnAnchor(BlockGetter world, BlockPos target) {
        BlockPos supportPos = target.below();
        BlockState selected = world.getBlockState(supportPos);
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(selected.getBlock());
        if (!"erydon".equals(id.getNamespace()) || !id.getPath().endsWith("_column_circular_double")
                || !"capital_upper".equals(section(selected))) return null;
        Integer x = quadrant(selected, "part_x"), z = quadrant(selected, "part_z");
        if (x == null || z == null) return null;
        BlockPos anchor = target.offset(-x, 0, -z);
        for (int dx = 0; dx < 2; dx++) for (int dz = 0; dz < 2; dz++) {
            BlockPos cell = anchor.offset(dx, -1, dz);
            BlockState state = world.getBlockState(cell);
            if (!state.is(selected.getBlock()) || !"capital_upper".equals(section(state))
                    || !Integer.valueOf(dx).equals(quadrant(state, "part_x"))
                    || !Integer.valueOf(dz).equals(quadrant(state, "part_z"))) return null;
            if (world.getBlockState(cell.above()).is(selected.getBlock())) return null;
        }
        return anchor;
    }

    private static Integer quadrant(BlockState state, String name) {
        Property<?> property = state.getBlock().getStateDefinition().getProperty(name);
        return property instanceof IntegerProperty integer ? state.getValue(integer) : null;
    }

    private static String section(BlockState state) {
        Property<?> property = state.getBlock().getStateDefinition().getProperty("section");
        Object value = property == null ? null : state.getValues().get(property);
        return value instanceof StringRepresentable named ? named.getSerializedName() : "";
    }

    private static final class AlignedPlacementContext extends BlockPlaceContext {
        private AlignedPlacementContext(BlockPlaceContext original, BlockHitResult hit) {
            super(original.getLevel(), original.getPlayer(), original.getHand(), original.getItemInHand(), hit);
            this.replaceClicked = false;
        }
    }
}
