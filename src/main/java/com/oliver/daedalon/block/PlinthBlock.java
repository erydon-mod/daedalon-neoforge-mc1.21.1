package com.oliver.daedalon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;

import java.util.List;

/** Half-, one-, and two-metre plinths that can also control a fountain assembly. */
public final class PlinthBlock extends Block implements SimpleWaterloggedBlock {
    public static final EnumProperty<Size> SIZE = EnumProperty.create("size", Size.class);
    public static final BooleanProperty OFFSET = BooleanProperty.create("offset");
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    private final Style style;
    private final String fountainMaterialKey;

    /** Decorative metal plinths retain placement controls without fountain attachments. */
    public PlinthBlock(Properties settings, Style style) {
        this(settings, style, null);
    }

    public PlinthBlock(Properties settings, Style style, String fountainMaterialKey) {
        super(settings.dynamicShape());
        this.style = style;
        if (fountainMaterialKey != null && fountainMaterialKey.isBlank()) {
            throw new IllegalArgumentException("Fountain material key must not be blank");
        }
        this.fountainMaterialKey = fountainMaterialKey;
        registerDefaultState(getStateDefinition().any()
                .setValue(SIZE, Size.MEDIUM)
                .setValue(OFFSET, false)
                .setValue(FACING, Direction.NORTH)
                .setValue(WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SIZE, OFFSET, FACING, WATERLOGGED);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag type) {
        super.appendHoverText(stack, context, tooltip, type);
        if (!supportsFountains()) return;
        tooltip.add(Component.translatable("tooltip.daedalon.plinth.fountain").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.daedalon.plinth.fountain_use").withStyle(ChatFormatting.GRAY));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection())
                .setValue(WATERLOGGED, context.getLevel().getFluidState(context.getClickedPos()).getType() == Fluids.WATER);
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction,
                                                BlockState neighborState, LevelAccessor world,
                                                BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) {
            world.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(world));
        }
        return super.updateShape(state, direction, neighborState, world, pos, neighborPos);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public VoxelShape getShape(BlockState state,
                                      BlockGetter world,
                                      BlockPos pos,
                                      CollisionContext context) {
        return shape(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state,
                                        BlockGetter world,
                                        BlockPos pos,
                                        CollisionContext context) {
        return shape(state);
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return Shapes.empty();
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    public double connectionRise(BlockState state) {
        return state.getValue(SIZE).height();
    }

    public VoxelShape assemblyCollisionShape(BlockState state) {
        float scale = state.getValue(SIZE).renderScale();
        return MeshVoxelShapes.pose(style.resourceStem(), DecorShapeTransforms.horizontalIndex(state.getValue(FACING)) * 2,
                scale, scale, scale, .5, 0, .5);
    }

    public VoxelShape assemblyOutlineShape(BlockState state, boolean filled) {
        return assemblyCollisionShape(state);
    }

    public Style style() {
        return style;
    }

    /** Only stone/aged plinths have an authored fountain bowl material. */
    public boolean supportsFountains() {
        return fountainMaterialKey != null;
    }

    /** Selects the internal bowl material without creating bowl block or item IDs. */
    public String fountainMaterialKey() {
        if (!supportsFountains()) throw new IllegalStateException("Decorative plinth has no fountain material");
        return fountainMaterialKey;
    }

    private VoxelShape shape(BlockState state) {
        float scale = state.getValue(SIZE).renderScale();
        Direction facing = state.getValue(FACING);
        boolean offset = state.getValue(OFFSET);
        return MeshVoxelShapes.pose(style.resourceStem(), DecorShapeTransforms.horizontalIndex(facing) * 2, scale, scale, scale,
                .5 + (offset ? facing.getStepX() * DecorShapeTransforms.OFFSET_DISTANCE : 0),
                offset ? DecorShapeTransforms.OFFSET_BASE_Y : 0,
                .5 + (offset ? facing.getStepZ() * DecorShapeTransforms.OFFSET_DISTANCE : 0));
    }

    public enum Size implements StringRepresentable {
        SMALL("small", 0.25F, 0.5F),
        MEDIUM("medium", 0.5F, 1.0F),
        LARGE("large", 1.0F, 2.0F);

        private final String name;
        private final float renderScale;
        private final float height;

        Size(String name, float renderScale, float height) {
            this.name = name;
            this.renderScale = renderScale;
            this.height = height;
        }

        public float renderScale() {
            return renderScale;
        }

        public float height() {
            return height;
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    public enum Style {
        ASTRAGALOS("astragalos", "plinth_astragalos", "Astragalos", 0.603108658, 1.0, 0.602949901),
        BATHRON("bathron", "plinth_bathron", "Bathron", 0.811787311, 1.0, 0.812034223),
        KION("kion", "plinth_kion", "Kion", 0.998954339, 1.0, 1.0),
        STEPHANOS("stephanos", "plinth_stephanos", "Stephanos", 0.831943020, 1.0, 0.831934729),
        TRIPHYLLON("triphyllon", "plinth_triphyllon", "Triphyllon", 0.957103561, 1.0, 0.973928089);

        private final String styleId;
        private final String resourceStem;
        private final String displayName;

        Style(String styleId, String resourceStem, String displayName,
              double width, double height, double depth) {
            this.styleId = styleId;
            this.resourceStem = resourceStem;
            this.displayName = displayName;
        }

        public String styleId() {
            return styleId;
        }

        public String resourceStem() {
            return resourceStem;
        }

        public String displayName() {
            return displayName;
        }

        /** Legacy standalone lookup; assembled basins select their matching bowl style. */
        public FountainBowlModel.Style fountainBowlStyle() {
            return FountainBowlModel.Style.GOTHIC;
        }
    }
}
