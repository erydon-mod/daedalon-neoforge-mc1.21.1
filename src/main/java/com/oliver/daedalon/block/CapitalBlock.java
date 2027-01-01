package com.oliver.daedalon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.InteractionHand;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.world.phys.shapes.BooleanOp;

/** A circular-shaft capital with standard and two-block-wide placement. */
public class CapitalBlock extends Block {
    public static final EnumProperty<CapitalOrientation> ORIENTATION = EnumProperty.create(
            "capital_orientation", CapitalOrientation.class,
            CapitalOrientation.STRAIGHT, CapitalOrientation.DIAGONAL);
    public static final EnumProperty<CapitalOrientation> IONIC_ORIENTATION = EnumProperty.create(
            "capital_orientation", CapitalOrientation.class);
    public static final EnumProperty<Size> SIZE = EnumProperty.create("size", Size.class);
    public static final EnumProperty<CapitalTransition> SUPPORT = EnumProperty.create("capital_support", CapitalTransition.class);
    private final Style style;

    protected CapitalBlock(Properties settings, Style style) {
        super(settings);
        this.style = style;
        registerDefaultState(getStateDefinition().any()
                .setValue(orientationProperty(), CapitalOrientation.STRAIGHT)
                .setValue(SIZE, Size.STANDARD).setValue(SUPPORT, CapitalTransition.NONE));
    }

    public static CapitalBlock create(Properties settings, Style style) {
        return style == Style.GREEK_IONIC ? new Ionic(settings) : new CapitalBlock(settings, style);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ORIENTATION, SIZE, SUPPORT);
    }

    public EnumProperty<CapitalOrientation> orientationProperty() {
        return style == Style.GREEK_IONIC ? IONIC_ORIENTATION : ORIENTATION;
    }

    public CapitalOrientation orientation(BlockState state) {
        return state.getValue(orientationProperty());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        int degrees = switch (rotation) {
            case CLOCKWISE_90 -> 90;
            case CLOCKWISE_180 -> 180;
            case COUNTERCLOCKWISE_90 -> -90;
            default -> 0;
        };
        Direction facing = state.getValue(SUPPORT).pilasterFacing();
        if (facing != null) state = state.setValue(SUPPORT, CapitalTransition.pilaster(rotation.rotate(facing)));
        return state.setValue(orientationProperty(), orientation(state).turn(degrees, style == Style.GREEK_IONIC));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        Direction facing = state.getValue(SUPPORT).pilasterFacing();
        if (facing != null) state = state.setValue(SUPPORT, CapitalTransition.pilaster(mirror.mirror(facing)));
        if (mirror == Mirror.NONE) return state;
        CapitalOrientation orientation = orientation(state);
        int reflectedAngle = (mirror == Mirror.LEFT_RIGHT ? 180 : 0) - orientation.degrees;
        return state.setValue(orientationProperty(),
                orientation.turn(reflectedAngle - orientation.degrees, style == Style.GREEK_IONIC));
    }

    // State properties are declared during Block construction, before instance fields exist.
    private static final class Ionic extends CapitalBlock {
        private Ionic(Properties settings) { super(settings, Style.GREEK_IONIC); }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(IONIC_ORIENTATION, SIZE, SUPPORT);
        }
    }

    @Override
    public VoxelShape getShape(
            BlockState state,
            BlockGetter world,
            BlockPos pos,
            CollisionContext context
    ) {
        return shapeForCell(state, 0, 0, 0);
    }

    @Override
    public VoxelShape getCollisionShape(
            BlockState state,
            BlockGetter world,
            BlockPos pos,
            CollisionContext context
    ) {
        return shapeForCell(state, 0, 0, 0);
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return Shapes.empty();
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    public Style style() {
        return style;
    }

    public enum Size implements StringRepresentable {
        STANDARD("standard"), DOUBLE("double");
        private final String id;
        Size(String id) { this.id = id; }
        @Override public String getSerializedName() { return id; }
    }

    public VoxelShape shapeForCell(BlockState state, int x, int y, int z) {
        return style.shape(orientation(state), geometrySupport(state), state.getValue(SIZE), x, y, z);
    }

    public static CapitalTransition geometrySupport(BlockState state) {
        var s = state.getValue(SUPPORT);
        return s.isPilaster() && state.getValue(SIZE) != Size.STANDARD ? CapitalTransition.NONE : s;
    }

    public float fitScale(BlockState state) {
        return CapitalFit.scale(style.styleId(), geometrySupport(state), state.getValue(SIZE));
    }

    /** Full render envelope, independently of the cells reserved for placement and collision. */
    public AABB renderedBounds(BlockState state) {
        return style.renderBounds[orientation(state).ordinal()][geometrySupport(state).ordinal()][state.getValue(SIZE).ordinal()];
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        Size size = CapitalSupportPlacement.isLargeColumnTop(context.getLevel(), context.getClickedPos())
                || context.getPlayer() != null && context.getPlayer().isShiftKeyDown()
                ? Size.DOUBLE : Size.STANDARD;
        BlockState state = defaultBlockState().setValue(SIZE, size);
        if (style == Style.GREEK_IONIC && context.getPlayer() != null) {
            // The authored front points south.
            int degrees = (int) context.getHorizontalDirection().getOpposite().toYRot();
            state = state.setValue(IONIC_ORIENTATION, CapitalOrientation.STRAIGHT.turn(degrees, true));
        }
        state = CapitalSupportPlacement.fitted(state, context.getLevel(), context.getClickedPos());
        return size == Size.STANDARD || canOccupy(context.getLevel(), context.getClickedPos()) ? state : null;
    }

    @Override public BlockState updateShape(BlockState state, Direction direction, BlockState neighbour,
            LevelAccessor world, BlockPos pos, BlockPos neighbourPos) {
        return direction == Direction.DOWN ? CapitalSupportPlacement.fitted(state, world, pos) : state;
    }

    /** Placement, commands and helper support changes all use the same bounded refresh. */
    public static void refreshSupport(LevelAccessor world, BlockPos pos, BlockState state) {
        if (world instanceof Level level && !level.isClientSide && state.getBlock() instanceof CapitalBlock) {
            BlockState fitted = CapitalSupportPlacement.fitted(state, world, pos);
            if (fitted != state) world.setBlock(pos, fitted, Block.UPDATE_ALL);
        }
    }

    public static boolean canOccupy(LevelAccessor world, BlockPos anchor) {
        for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
            if (x == 0 && y == 0 && z == 0) continue;
            BlockPos pos = anchor.offset(x, y, z);
            if (world.isOutsideBuildHeight(pos) || !world.getWorldBorder().isWithinBounds(pos)) return false;
        }
        return true;
    }

    public boolean canChangeSize(LevelAccessor world,BlockPos anchor,BlockState updatedState) {
        return updatedState.getValue(SIZE)!=Size.DOUBLE || canOccupy(world,anchor);
    }

    private static void sync(Level world, BlockPos anchor, BlockState state) {
        for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
            if (x == 0 && y == 0 && z == 0) continue;
            BlockPos pos = anchor.offset(x, y, z);
            BlockState existing = world.getBlockState(pos);
            if (state.getValue(SIZE) == Size.DOUBLE) {
                if (existing.isAir()) world.setBlock(pos, com.oliver.daedalon.registry.ModBlocks.capitalPart()
                        .stateForOffset(x, y, z), Block.UPDATE_ALL);
            } else if (CapitalPartBlock.isOwnedBy(existing, pos, anchor)) {
                world.removeBlock(pos, false);
            }
        }
    }

    @Override public void onPlace(BlockState state, Level world, BlockPos pos, BlockState oldState, boolean notify) {
        super.onPlace(state, world, pos, oldState, notify);
        refreshSupport(world, pos, state);
        if (!world.isClientSide && state.getValue(SIZE) == Size.DOUBLE && canOccupy(world, pos)) sync(world, pos, state);
    }

    @Override public void onRemove(BlockState state, Level world, BlockPos pos, BlockState next, boolean moved) {
        if (!world.isClientSide && next.is(this) && next.getValue(SIZE) == Size.DOUBLE
                && state.getValue(SIZE) != Size.DOUBLE && !canOccupy(world, pos)) {
            // Direct edits at build limits cannot reserve cells outside the world.
            world.setBlock(pos, state, Block.UPDATE_ALL);
        } else if (!world.isClientSide && (!next.is(this) || next.getValue(SIZE) != state.getValue(SIZE))) {
            sync(world, pos, next.is(this) ? next : state.setValue(SIZE, Size.STANDARD));
        }
        super.onRemove(state, world, pos, next, moved);
        if (!world.isClientSide && next.is(this) && world.getBlockState(pos) == next) refreshSupport(world, pos, next);
    }

    @Override public ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack usedStack, BlockState state, Level world, BlockPos pos,
                                        Player player, InteractionHand hand, BlockHitResult hit) {
        if (!player.isShiftKeyDown() || !player.getItemInHand(hand).isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        Size next = state.getValue(SIZE) == Size.STANDARD ? Size.DOUBLE : Size.STANDARD;
        if (next == Size.DOUBLE && !canOccupy(world, pos)) {
            return ItemInteractionResult.FAIL;
        }
        if (!world.isClientSide) {
            world.setBlock(pos, CapitalSupportPlacement.fitted(state.setValue(SIZE, next), world, pos), Block.UPDATE_ALL);
        }
        return ItemInteractionResult.sidedSuccess(world.isClientSide);
    }

    public enum Style {
        BYZANTINE("byzantine", "Byzantine", 0.970513107, 0.970429544),
        CORINTHIAN("corinthian", "Corinthian", 0.903620366, 0.902639683),
        GOTHIC("gothic", "Gothic", 0.979547970, 0.978666574),
        GREEK_IONIC("greek_ionic", "Greek Ionic", 1.317061573, 0.941511460),
        ROMAN_COMPOSITE("roman_composite", "Roman Composite", 0.912417446, 0.914758735),
        TUSCAN("tuscan", "Tuscan", 0.992720929, 1.000345088);

        private final String styleId;
        private final String displayName;
        private final String resourceStem;
        private final int supports = CapitalTransition.values().length;
        private final int sizes = Size.values().length;
        private final AtomicReferenceArray<VoxelShape> shapes =
                new AtomicReferenceArray<>(CapitalOrientation.values().length * supports * sizes);
        private final AABB[][][] renderBounds;

        Style(String styleId, String displayName, double width, double depth) {
            this.styleId = styleId;
            this.displayName = displayName;
            this.resourceStem = "capital_" + styleId;
            this.renderBounds = new AABB[CapitalOrientation.values().length][CapitalTransition.values().length][Size.values().length];
            for (CapitalOrientation orientation : CapitalOrientation.values()) {
                for (CapitalTransition transition : CapitalTransition.values()) {
                    for (Size size : Size.values()) {
                        var profile = transition == CapitalTransition.NONE || transition.isPilaster() ? null : transition.profile(size);
                        AABB bounds = CapitalFit.bounds(width, depth, orientation, size, CapitalFit.scale(styleId, transition, size));
                        if (transition.isPilaster() && size == Size.STANDARD)
                            bounds = CapitalPilaster.placed(bounds.minmax(new AABB(0,0,0,1,CapitalPilaster.SEAT,1)),
                                    transition.pilasterFacing(),0);
                        if (profile != null) {
                            double multiple = size == Size.DOUBLE ? 2 : 1;
                            bounds = bounds.minmax(new AABB(profile.minX() * multiple, 0, profile.minZ() * multiple,
                                    profile.maxX() * multiple, CapitalTransition.HEIGHT * multiple, profile.maxZ() * multiple));
                        }
                        renderBounds[orientation.ordinal()][transition.ordinal()][size.ordinal()] = bounds;
                    }
                }
            }
        }

        public String styleId() {
            return styleId;
        }

        public String displayName() {
            return displayName;
        }

        public String resourceStem() {
            return resourceStem;
        }

        private VoxelShape shape(CapitalOrientation orientation, CapitalTransition transition, Size size, int x, int y, int z) {
            int index = (orientation.ordinal() * supports + transition.ordinal()) * sizes + size.ordinal();
            VoxelShape shape = shapes.get(index);
            if (shape == null) {
                shapes.compareAndSet(index, null, buildShape(orientation, transition, size));
                shape = shapes.get(index);
            }
            return DecorShapeCells.part(shape, x, y, z);
        }

        private VoxelShape buildShape(CapitalOrientation orientation, CapitalTransition support, Size size) {
            double top = size == Size.DOUBLE ? 2 : 1;
            double scale = top * CapitalFit.scale(styleId, support, size);
            boolean half = support.isPilaster() && size == Size.STANDARD;
            double heightScale = half ? CapitalPilaster.BODY_SCALE : scale;
            VoxelShape body = MeshVoxelShapes.pose(resourceStem, orientation.degrees / 45,
                    scale, heightScale, scale, top * .5, top - heightScale, top * .5);
            if (half) {
                var d = support.pilasterFacing();
                var clip = CapitalPilaster.placed(body.bounds(),d,CapitalPilaster.SEAT);
                body = Shapes.joinUnoptimized(body.move(-.5*d.getStepX(),0,-.5*d.getStepZ()),
                        Shapes.create(clip),BooleanOp.AND);
            }
            return support == CapitalTransition.NONE ? body : Shapes.joinUnoptimized(
                    body, CapitalCollarShapes.shape(support, size), BooleanOp.OR);
        }
    }
}
