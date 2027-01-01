package com.oliver.daedalon.block;

import com.oliver.daedalon.block.entity.FountainBasinBlockEntity;
import com.oliver.daedalon.registry.ModBlocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.util.StringRepresentable;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;

import java.util.List;

/** A scalable, hollow fountain basin with bucket-controlled, contained water. */
public final class FountainBasinBlock extends Block implements SimpleWaterloggedBlock, EntityBlock {
    public static final EnumProperty<Size> SIZE = EnumProperty.create("size", Size.class);
    public static final BooleanProperty RAISED_BASE = BooleanProperty.create("raised_base");
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    public static final float MEDIUM_MODEL_SCALE = 4.0F;
    public static final float LARGE_MODEL_SCALE = 5.0F;
    public static final float NORMALIZED_MODEL_HEIGHT = 0.26585404F;

    /** Medium-size coordinates measured against the supplied Gothic basin mesh. */
    public static final float MEDIUM_BASIN_FLOOR_Y = 0.40F;
    public static final float MEDIUM_BASE_HALF_WIDTH = 1.9866667F;
    public static final float MEDIUM_BASE_STRAIGHT_HALF_LENGTH = 0.80F;
    public static final float MEDIUM_RIM_HALF_WIDTH = 1.9733334F;
    public static final float MEDIUM_RIM_STRAIGHT_HALF_LENGTH = 0.73333335F;

    /** Medium-size coordinates measured just inside the Gothic basin's rim. */
    public static final float MEDIUM_WATER_SURFACE_Y = 0.9066667F;
    public static final float MEDIUM_WATER_HALF_WIDTH = 1.5866667F;
    public static final float MEDIUM_WATER_BEVEL = 0.6533333F;

    private final Style style;

    public FountainBasinBlock(Properties settings, Style style) {
        super(settings.dynamicShape().pushReaction(PushReaction.BLOCK));
        FountainBasinGeometry.initialize();
        this.style = style;
        registerDefaultState(getStateDefinition().any()
                .setValue(SIZE, Size.MEDIUM)
                .setValue(RAISED_BASE, false)
                .setValue(WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SIZE, RAISED_BASE, WATERLOGGED);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag type) {
        super.appendHoverText(stack, context, tooltip, type);
        tooltip.add(Component.translatable("tooltip.daedalon.fountain.raised_base").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.daedalon.fountain.raised_base_water").withStyle(ChatFormatting.GRAY));
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FountainBasinBlockEntity(pos, state);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState placement = defaultBlockState().setValue(
                WATERLOGGED,
                context.getLevel().getFluidState(context.getClickedPos()).getType() == Fluids.WATER
        );
        return canOccupyParts(context.getLevel(), context.getClickedPos(), placement)
                ? placement
                : null;
    }

    @Override
    public void onPlace(BlockState state,
                             Level world,
                             BlockPos pos,
                             BlockState oldState,
                             boolean notify) {
        super.onPlace(state, world, pos, oldState, notify);
        if (!world.isClientSide && !oldState.is(this)) {
            syncParts(world, pos, state);
        }
    }

    @Override
    public ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack usedStack, BlockState state,
                              Level world,
                              BlockPos pos,
                              Player player,
                              InteractionHand hand,
                              BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND
                || !player.isSecondaryUseActive()
                || !player.getItemInHand(hand).isEmpty()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        FountainBasinBlockEntity basin = blockEntity(world, pos);
        if (basin == null || !basin.hasPlinth()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!world.isClientSide) {
            basin.removeTopPlinthUse();
        }
        return ItemInteractionResult.sidedSuccess(world.isClientSide);
    }

    @Override
    public void onRemove(BlockState state,
                                Level world,
                                BlockPos pos,
                                BlockState newState,
                                boolean moved) {
        if (!world.isClientSide) {
            if (newState.is(this)) {
                // Any state edit also repairs prototype basins placed before the
                // per-cell interaction parts were introduced.
                syncParts(world, pos, newState);
            } else {
                removeOwnedParts(world, pos);
            }
        }
        super.onRemove(state, world, pos, newState, moved);
    }

    @Override
    public boolean canPlaceLiquid(Player player, BlockGetter world, BlockPos pos, BlockState state, Fluid fluid) {
        BlockState filledState = state.setValue(WATERLOGGED, true);
        return !state.getValue(WATERLOGGED)
                && fluid == Fluids.WATER
                && prepareStateChange(world, pos, filledState);
    }

    @Override
    public boolean placeLiquid(LevelAccessor world,
                                    BlockPos pos,
                                    BlockState state,
                                    FluidState fluidState) {
        BlockState filledState = state.setValue(WATERLOGGED, true);
        if (state.getValue(WATERLOGGED)
                || fluidState.getType() != Fluids.WATER
                || !prepareStateChange(world, pos, filledState)) {
            return false;
        }
        if (!world.isClientSide()) {
            return world.setBlock(pos, filledState, Block.UPDATE_ALL);
        }
        // Upper bowl water stays contained. Raised-base edge helpers schedule
        // their native water ticks when the controller state synchronizes.
        return true;
    }

    @Override
    public VoxelShape getShape(BlockState state,
                                      BlockGetter world,
                                      BlockPos pos,
                                      CollisionContext context) {
        return outlinePartShape(world, pos, state, 0, 0, 0);
    }

    @Override
    public VoxelShape getInteractionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return outlinePartShape(world, pos, state, 0, 0, 0);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state,
                                        BlockGetter world,
                                        BlockPos pos,
                                        CollisionContext context) {
        FountainBasinBlockEntity basin = blockEntity(world, pos);
        return basin == null || !basin.hasPlinth()
                ? FountainBasinGeometry.collisionPartShape(style, state.getValue(SIZE), state.getValue(RAISED_BASE), 0, 0, 0)
                : basin.collisionPartShape(state, 0, 0, 0);
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return Shapes.empty();
    }

    // This hollow decor is non-occluding. Never ask its block entity for a
    // dynamic outline from the asynchronous lighting/chunk-generation path.
    @Override
    public int getLightBlock(BlockState state, BlockGetter world, BlockPos pos) {
        return 0;
    }

    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter world, BlockPos pos) {
        return true;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    public Style style() {
        return style;
    }

    public static float baseRise(BlockState state) {
        return state.getValue(RAISED_BASE) ? 1.0F : 0.0F;
    }

    /** Used by the debug stick so growing a basin never overwrites another build. */
    public boolean canChangeSize(LevelAccessor world, BlockPos pos, BlockState updatedState) {
        return prepareStateChange(world, pos, updatedState);
    }

    public static VoxelShape collisionShape(Size size) {
        return FountainBasinGeometry.collisionShape(size);
    }

    public static VoxelShape collisionShape(Style style, Size size) {
        return FountainBasinGeometry.collisionShape(style, size);
    }

    public static VoxelShape outlineShape(Size size, boolean waterlogged) {
        return FountainBasinGeometry.outlineShape(size, waterlogged);
    }

    public static VoxelShape outlineShape(Style style, Size size, boolean waterlogged) {
        return FountainBasinGeometry.outlineShape(style, size, waterlogged);
    }

    static VoxelShape collisionPartShape(BlockGetter world,
                                         BlockPos anchorPos,
                                         BlockState anchorState,
                                         int offsetX,
                                         int offsetY,
                                         int offsetZ) {
        FountainBasinBlockEntity basin = blockEntity(world, anchorPos);
        if (basin == null || !basin.hasPlinth()) {
            return FountainBasinGeometry.collisionPartShape(
                    styleOf(anchorState), anchorState.getValue(SIZE), anchorState.getValue(RAISED_BASE), offsetX, offsetY, offsetZ
            );
        }
        return basin.collisionPartShape(anchorState, offsetX, offsetY, offsetZ);
    }

    static VoxelShape outlinePartShape(BlockGetter world,
                                       BlockPos anchorPos,
                                       BlockState anchorState,
                                       int offsetX,
                                       int offsetY,
                                       int offsetZ) {
        FountainBasinBlockEntity basin = blockEntity(world, anchorPos);
        if (basin == null || !basin.hasPlinth()) {
            return FountainBasinGeometry.outlinePartShape(
                    styleOf(anchorState),
                    anchorState.getValue(SIZE),
                    anchorState.getValue(WATERLOGGED),
                    anchorState.getValue(RAISED_BASE),
                    offsetX,
                    offsetY,
                    offsetZ
            );
        }
        return basin.outlinePartShape(anchorState, offsetX, offsetY, offsetZ);
    }

    /**
     * Returns the contained water surface height relative to one cell already
     * visited by vanilla's fluid scan, or zero when that cell is not part of a
     * filled fountain. This keeps normal water behaviour without a second world
     * scan for every loaded entity.
     */
    public static double containedWaterSurfaceHeight(BlockGetter world,
                                                     BlockPos cellPos,
                                                     BlockState cellState,
                                                     AABB entityBox) {
        BlockPos anchorPos;
        if (cellState.getBlock() instanceof FountainBasinBlock) {
            anchorPos = cellPos;
        } else if (cellState.getBlock() instanceof FountainBasinPartBlock) {
            anchorPos = FountainBasinPartBlock.resolveAnchorPos(world, cellPos, cellState);
        } else {
            return 0.0D;
        }
        if (anchorPos == null) {
            return 0.0D;
        }

        BlockState anchorState = world.getBlockState(anchorPos);
        if (!(anchorState.getBlock() instanceof FountainBasinBlock anchorBlock)
                || !anchorState.getValue(WATERLOGGED)) {
            return 0.0D;
        }

        AABB box = entityBox.deflate(0.001D);
        double containedDepth = FountainBasinGeometry.containedWaterHeight(
                anchorPos.above((int) baseRise(anchorState)),
                anchorBlock.style(),
                anchorState.getValue(SIZE),
                box
        );
        FountainBasinBlockEntity basin = blockEntity(world, anchorPos);
        if (basin != null) {
            containedDepth = Math.max(
                    containedDepth,
                    basin.layout(anchorState).containedBowlWaterHeight(anchorPos, box)
            );
        }
        return containedDepth <= 0.0D
                ? 0.0D
                : box.minY + containedDepth - cellPos.getY();
    }

    static double containedWaterHeight(BlockPos anchorPos, Size size, AABB box) {
        return FountainBasinGeometry.containedWaterHeight(anchorPos, size, box);
    }

    static double containedWaterHeight(BlockPos anchorPos, Style style, Size size, AABB box) {
        return FountainBasinGeometry.containedWaterHeight(anchorPos, style, size, box);
    }

    private static boolean canOccupyParts(BlockGetter world,
                                          BlockPos anchorPos,
                                          BlockState anchorState) {
        return canOccupyAssembly(
                world,
                anchorPos,
                anchorState,
                plinthState(world, anchorPos),
                bowlCount(world, anchorPos)
        );
    }

    /** Validates and primes the layout cache for an immediately following state edit. */
    private boolean prepareStateChange(BlockGetter world,
                                       BlockPos anchorPos,
                                       BlockState updatedState) {
        if (!updatedState.is(this)) {
            return false;
        }
        FountainBasinBlockEntity basin = blockEntity(world, anchorPos);
        return basin == null
                ? canOccupyAssembly(world, anchorPos, updatedState, null, 0)
                : basin.prepareStateChange(world, updatedState);
    }

    public static boolean canOccupyAssembly(BlockGetter world,
                                            BlockPos anchorPos,
                                            BlockState anchorState,
                                            BlockState plinthState,
                                            int bowlCount) {
        FountainAssemblyLayout layout = FountainAssemblyLayout.create(
                styleOf(anchorState),
                anchorState.getValue(SIZE),
                anchorState.getValue(WATERLOGGED),
                anchorState.getValue(RAISED_BASE),
                plinthState,
                bowlCount
        );
        return canOccupyAssembly(world, anchorPos, layout);
    }

    public static boolean canOccupyAssembly(BlockGetter world,
                                            BlockPos anchorPos,
                                            FountainAssemblyLayout layout) {
        if (layout.maximumY() > FountainBasinGeometry.MAX_PART_Y + 1.0D) {
            return false;
        }
        for (int offsetY = 0; offsetY <= FountainBasinGeometry.MAX_PART_Y; offsetY++) {
            for (int offsetX = -FountainBasinGeometry.PART_RADIUS;
                 offsetX <= FountainBasinGeometry.PART_RADIUS;
                 offsetX++) {
                for (int offsetZ = -FountainBasinGeometry.PART_RADIUS;
                     offsetZ <= FountainBasinGeometry.PART_RADIUS;
                     offsetZ++) {
                    if (isAnchorOffset(offsetX, offsetY, offsetZ)
                            || layout.outlinePartShape(offsetX, offsetY, offsetZ).isEmpty()) {
                        continue;
                    }
                    BlockPos partPos = anchorPos.offset(offsetX, offsetY, offsetZ);
                    if (world.isOutsideBuildHeight(partPos)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    public static void refreshAssembly(Level world, BlockPos anchorPos, BlockState anchorState) {
        if (!world.isClientSide && anchorState.getBlock() instanceof FountainBasinBlock) {
            syncParts(world, anchorPos, anchorState);
        }
    }

    private static void syncParts(Level world, BlockPos anchorPos, BlockState anchorState) {
        FountainBasinPartBlock partBlock = ModBlocks.fountainBasinPart();
        boolean[] required = new boolean[FountainBasinGeometry.PART_SHAPE_COUNT];
        FountainBasinBlockEntity basin = blockEntity(world, anchorPos);
        FountainAssemblyLayout layout = basin == null || !basin.hasPlinth()
                ? null
                : basin.layout(anchorState);

        for (int offsetY = 0; offsetY <= FountainBasinGeometry.MAX_PART_Y; offsetY++) {
            for (int offsetX = -FountainBasinGeometry.PART_RADIUS;
                 offsetX <= FountainBasinGeometry.PART_RADIUS;
                 offsetX++) {
                for (int offsetZ = -FountainBasinGeometry.PART_RADIUS;
                     offsetZ <= FountainBasinGeometry.PART_RADIUS;
                     offsetZ++) {
                    VoxelShape partShape = layout == null
                            ? FountainBasinGeometry.outlinePartShape(
                                    styleOf(anchorState),
                                    anchorState.getValue(SIZE),
                                    anchorState.getValue(WATERLOGGED),
                                    anchorState.getValue(RAISED_BASE),
                                    offsetX,
                                    offsetY,
                                    offsetZ
                            )
                            : layout.outlinePartShape(offsetX, offsetY, offsetZ);
                    if (!isAnchorOffset(offsetX, offsetY, offsetZ)
                            && !partShape.isEmpty()) {
                        required[FountainBasinGeometry.partIndex(
                                offsetX,
                                offsetY,
                                offsetZ
                        )] = true;
                    }
                }
            }
        }

        for (int offsetY = 0; offsetY <= FountainBasinGeometry.MAX_PART_Y; offsetY++) {
            for (int offsetX = -FountainBasinGeometry.PART_RADIUS;
                 offsetX <= FountainBasinGeometry.PART_RADIUS;
                 offsetX++) {
                for (int offsetZ = -FountainBasinGeometry.PART_RADIUS;
                     offsetZ <= FountainBasinGeometry.PART_RADIUS;
                     offsetZ++) {
                    if (isAnchorOffset(offsetX, offsetY, offsetZ)) {
                        continue;
                    }
                    int index = FountainBasinGeometry.partIndex(offsetX, offsetY, offsetZ);
                    BlockPos partPos = anchorPos.offset(offsetX, offsetY, offsetZ);
                    BlockState existing = world.getBlockState(partPos);
                    boolean owned = FountainBasinPartBlock.isOwnedBy(
                            existing,
                            partPos,
                            anchorPos
                    );
                    if (owned && !required[index]) {
                        world.setBlock(
                                partPos,
                                releasedPartState(existing),
                                Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS
                        );
                    } else if (required[index]) {
                        boolean wet = anchorState.getValue(RAISED_BASE) && anchorState.getValue(WATERLOGGED)
                                && FountainBasinGeometry.allowsSurroundingWater(styleOf(anchorState),
                                anchorState.getValue(SIZE), offsetX, offsetY, offsetZ);
                        if (!owned && !existing.isAir()
                                && !(wet && existing.is(Blocks.WATER) && existing.getFluidState().isSource())) continue;
                        BlockState desired = partBlock.stateForOffset(offsetX, offsetY, offsetZ)
                                .setValue(FountainBasinPartBlock.WATERLOGGED, wet);
                        if (existing != desired) world.setBlock(partPos, desired, Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                        if (wet) world.scheduleTick(partPos, Fluids.WATER, Fluids.WATER.getTickDelay(world));
                    }
                }
            }
        }
    }

    private static BlockState plinthState(BlockGetter world, BlockPos anchorPos) {
        FountainBasinBlockEntity basin = blockEntity(world, anchorPos);
        return basin == null ? null : basin.plinthState();
    }

    private static int bowlCount(BlockGetter world, BlockPos anchorPos) {
        FountainBasinBlockEntity basin = blockEntity(world, anchorPos);
        return basin == null ? 0 : basin.bowlCount();
    }

    private static FountainBasinBlockEntity blockEntity(BlockGetter world, BlockPos pos) {
        BlockEntity blockEntity = world.getBlockEntity(pos);
        return blockEntity instanceof FountainBasinBlockEntity basin ? basin : null;
    }

    private static void removeOwnedParts(Level world, BlockPos anchorPos) {
        for (int offsetY = 0; offsetY <= FountainBasinGeometry.MAX_PART_Y; offsetY++) {
            for (int offsetX = -FountainBasinGeometry.PART_RADIUS;
                 offsetX <= FountainBasinGeometry.PART_RADIUS;
                 offsetX++) {
                for (int offsetZ = -FountainBasinGeometry.PART_RADIUS;
                     offsetZ <= FountainBasinGeometry.PART_RADIUS;
                     offsetZ++) {
                    if (isAnchorOffset(offsetX, offsetY, offsetZ)) {
                        continue;
                    }
                    BlockPos partPos = anchorPos.offset(offsetX, offsetY, offsetZ);
                    BlockState partState = world.getBlockState(partPos);
                    if (FountainBasinPartBlock.isOwnedBy(
                            partState,
                            partPos,
                            anchorPos
                    )) {
                        world.setBlock(
                                partPos,
                                releasedPartState(partState),
                                Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS
                        );
                    }
                }
            }
        }
    }

    private static boolean isAnchorOffset(int offsetX, int offsetY, int offsetZ) {
        return offsetX == 0 && offsetY == 0 && offsetZ == 0;
    }

    private static BlockState releasedPartState(BlockState state) {
        return state.hasProperty(FountainBasinPartBlock.WATERLOGGED) && state.getValue(FountainBasinPartBlock.WATERLOGGED)
                ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
    }

    private static Style styleOf(BlockState state) {
        if (state.getBlock() instanceof FountainBasinBlock basin) {
            return basin.style();
        }
        throw new IllegalArgumentException("Expected a fountain basin block state");
    }

    public enum Size implements StringRepresentable {
        SMALL("small", 3.0F),
        MEDIUM("medium", MEDIUM_MODEL_SCALE),
        LARGE("large", LARGE_MODEL_SCALE);

        private final String name;
        private final float modelScale;

        Size(String name, float modelScale) {
            this.name = name;
            this.modelScale = modelScale;
        }

        public float modelScale() {
            return modelScale;
        }

        public float mediumRatio() {
            return modelScale / MEDIUM_MODEL_SCALE;
        }

        public float renderScale() {
            return modelScale / LARGE_MODEL_SCALE;
        }

        public float basinFloorY() {
            return MEDIUM_BASIN_FLOOR_Y * mediumRatio();
        }

        public float basinFloorY(Style style) {
            return style.basinFloorY(this);
        }

        public float waterSurfaceY() {
            return MEDIUM_WATER_SURFACE_Y * mediumRatio();
        }

        public float waterSurfaceY(Style style) {
            return style.waterSurfaceY(this);
        }

        public float waterHalfWidth() {
            return MEDIUM_WATER_HALF_WIDTH * mediumRatio();
        }

        public float waterHalfWidth(Style style) {
            return style.waterHalfWidth(this);
        }

        public float waterBevel() {
            return MEDIUM_WATER_BEVEL * mediumRatio();
        }

        public float waterBevel(Style style) {
            return style.waterBevel(this);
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
        GOTHIC(
                "gothic_fountain_basin",
                "fountain_gothic_basin",
                "Gothic Fountain Basin",
                FountainBowlModel.Style.GOTHIC,
                new GeometryProfile(
                        0.26585404F,
                        0.10000000F,
                        0.49666668F,
                        0.20000000F,
                        0.49333335F,
                        0.18333334F,
                        0.22666667F,
                        0.39666668F,
                        0.16333333F
                )
        ),
        GEORGIAN(
                "georgian_fountain_basin",
                "fountain_georgian_basin",
                "Georgian Fountain Basin",
                FountainBowlModel.Style.GREEK,
                new GeometryProfile(
                        0.21243666F,
                        0.08000000F,
                        0.42000000F,
                        0.17000000F,
                        0.41500000F,
                        0.17000000F,
                        0.19000000F,
                        0.37000000F,
                        0.15000000F
                )
        ),
        GREEK(
                "greek_fountain_basin",
                "fountain_greek_basin",
                "Greek Fountain Basin",
                FountainBowlModel.Style.GEORGIAN,
                new GeometryProfile(
                        0.20023336F,
                        0.08000000F,
                        0.48000000F,
                        0.18000000F,
                        0.46000000F,
                        0.16000000F,
                        0.18000000F,
                        0.29500000F,
                        0.12200000F
                )
        );

        private final String idSuffix;
        private final String resourceStem;
        private final String displayName;
        private final FountainBowlModel.Style bowlStyle;
        private final GeometryProfile geometry;

        Style(String idSuffix,
              String resourceStem,
              String displayName,
              FountainBowlModel.Style bowlStyle,
              GeometryProfile geometry) {
            this.idSuffix = idSuffix;
            this.resourceStem = resourceStem;
            this.displayName = displayName;
            this.bowlStyle = bowlStyle;
            this.geometry = geometry;
        }

        public String idSuffix() {
            return idSuffix;
        }

        public String resourceStem() {
            return resourceStem;
        }

        public String displayName() {
            return displayName;
        }

        public FountainBowlModel.Style bowlStyle() {
            return bowlStyle;
        }

        public GeometryProfile geometry() {
            return geometry;
        }

        public float modelHeight(Size size) {
            return geometry.modelHeight() * size.modelScale();
        }

        public float basinFloorY(Size size) {
            return geometry.basinFloorY() * size.modelScale();
        }

        public float baseHalfWidth(Size size) {
            return geometry.baseHalfWidth() * size.modelScale();
        }

        public float baseStraightHalfLength(Size size) {
            return geometry.baseStraightHalfLength() * size.modelScale();
        }

        public float rimHalfWidth(Size size) {
            return geometry.rimHalfWidth() * size.modelScale();
        }

        public float rimStraightHalfLength(Size size) {
            return geometry.rimStraightHalfLength() * size.modelScale();
        }

        public float outlineBaseHalfWidth(Size size) {
            return (this == GOTHIC ? geometry.baseHalfWidth() : 0.50000000F)
                    * size.modelScale();
        }

        public float outlineBaseStraightHalfLength(Size size) {
            float normalized = switch (this) {
                case GOTHIC -> geometry.baseStraightHalfLength();
                case GEORGIAN -> 0.20700000F;
                case GREEK -> 0.28400000F;
            };
            return normalized * size.modelScale();
        }

        public float outlineRimHalfWidth(Size size) {
            return (this == GOTHIC ? geometry.rimHalfWidth() : 0.50000000F)
                    * size.modelScale();
        }

        public float outlineRimStraightHalfLength(Size size) {
            float normalized = switch (this) {
                case GOTHIC -> geometry.rimStraightHalfLength();
                case GEORGIAN -> 0.20700000F;
                case GREEK -> 0.28400000F;
            };
            return normalized * size.modelScale();
        }

        public float waterSurfaceY(Size size) {
            return geometry.waterSurfaceY() * size.modelScale();
        }

        public float waterHalfWidth(Size size) {
            FountainWaterShape outline = waterOutline();
            return (outline == null ? geometry.waterHalfWidth() : outline.halfWidth()) * size.modelScale();
        }

        public float waterBevel(Size size) {
            return geometry.waterBevel() * size.modelScale();
        }

        /** Gothic retains its authored octagon; the other basins use measured contours. */
        public FountainWaterShape waterOutline() {
            return switch (this) {
                case GOTHIC -> null;
                case GEORGIAN -> FountainWaterShape.GEORGIAN;
                case GREEK -> FountainWaterShape.GREEK;
            };
        }
    }

    public record GeometryProfile(float modelHeight,
                                  float basinFloorY,
                                  float baseHalfWidth,
                                  float baseStraightHalfLength,
                                  float rimHalfWidth,
                                  float rimStraightHalfLength,
                                  float waterSurfaceY,
                                  float waterHalfWidth,
                                  float waterBevel) {
    }
}
