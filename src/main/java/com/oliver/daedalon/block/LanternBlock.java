package com.oliver.daedalon.block;

import com.oliver.daedalon.registry.ModBlocks;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import java.util.List;

/** One lantern item chooses its mounting from the clicked support face. */
public final class LanternBlock extends Block {
    public static final EnumProperty<Mount> MOUNT=EnumProperty.create("mount",Mount.class);
    public static final EnumProperty<Size> SIZE=EnumProperty.create("size",Size.class);
    public static final DirectionProperty FACING=BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty CANOPY=BooleanProperty.create("canopy");
    public static final BooleanProperty LIT=BlockStateProperties.LIT;
    public static final EnumProperty<Brightness> BRIGHTNESS=EnumProperty.create("brightness",Brightness.class);
    /** Virtual debug control; saved legacy fields retain world/structure compatibility. */
    public static final EnumProperty<Light> LIGHT=EnumProperty.create("light",Light.class);
    private final Style style;

    public LanternBlock(Properties settings,Style style) {
        super(settings.dynamicShape().noOcclusion().pushReaction(PushReaction.BLOCK).noTerrainParticles());
        this.style=style;
        registerDefaultState(getStateDefinition().any().setValue(MOUNT,Mount.PIER).setValue(SIZE,Size.LARGE)
                .setValue(FACING,Direction.SOUTH).setValue(CANOPY,true).setValue(LIT,true).setValue(BRIGHTNESS,Brightness.FULL));
    }
    public Style style() { return style; }
    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag type) {
        super.appendHoverText(stack, context, tooltip, type);
        tooltip.add(Component.translatable("tooltip.daedalon.lantern.mount").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.daedalon.lantern.size").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.daedalon.lantern.chain").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.daedalon.lantern.stack").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.daedalon.lantern.light").withStyle(ChatFormatting.GRAY));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) { builder.add(MOUNT,SIZE,FACING,CANOPY,LIT,BRIGHTNESS); }
    public static int lightLevel(BlockState state) { return state.getValue(LIT)?state.getValue(BRIGHTNESS).lightLevel:0; }
    public static Light light(BlockState state) { return !state.getValue(LIT)?Light.OFF:state.getValue(BRIGHTNESS)==Brightness.LOW?Light.LOW:Light.BRIGHT; }
    public static BlockState withLight(BlockState state,Light light) {
        return light==Light.OFF?state.setValue(LIT,false):state.setValue(LIT,true).setValue(BRIGHTNESS,light==Light.LOW?Brightness.LOW:Brightness.FULL);
    }
    /** A manually selected hanging body starts a new suspension at this owner. */
    public static BlockState withMount(BlockState state,Mount mount) {
        BlockState changed=state.setValue(MOUNT,mount);
        return mount==Mount.HANGING?changed.setValue(CANOPY,true):changed;
    }
    public static Mount mountForSide(Direction side) {
        return LanternGeometry.mountForSide(side);
    }
    public static Direction facingForSide(Direction side) { return LanternGeometry.facingForSide(side); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction clicked=LanternPlacement.clickedSide(context);
        BlockState state=defaultBlockState().setValue(MOUNT,mountForSide(clicked)).setValue(FACING,facingForSide(clicked));
        var tag=context.getItemInHand().get(DataComponents.BLOCK_STATE);
        if (tag!=null && tag.get(SIZE)==Size.SMALL) state=state.setValue(SIZE,Size.SMALL);
        if (tag!=null && Boolean.FALSE.equals(tag.get(LIT))) state=state.setValue(LIT,false);
        if (tag!=null && tag.get(BRIGHTNESS)==Brightness.LOW) state=state.setValue(BRIGHTNESS,Brightness.LOW);
        if (tag!=null && tag.properties().containsKey("light")) {
            var selected=LIGHT.getValue(tag.properties().get("light"));
            if(selected.isPresent()) state=withLight(state,selected.get());
        }
        if (context instanceof LanternPlacement.LowerPlacement) state=state.setValue(MOUNT,Mount.HANGING).setValue(CANOPY,false);
        return canOccupy(context.getLevel(),context.getClickedPos(),state) ? state : null;
    }
    public static boolean needsLowerPart(BlockState state) { return state.getValue(MOUNT)==Mount.HANGING || state.getValue(MOUNT)==Mount.WALL && state.getValue(SIZE)==Size.LARGE; }
    public static boolean needsUpperPart(BlockState state) { return state.getValue(MOUNT)!=Mount.HANGING && state.getValue(SIZE)==Size.LARGE; }
    public static boolean needsPart(BlockState state,int offset) { return offset<0?needsLowerPart(state):needsUpperPart(state); }
    /** A lantern's optional interaction cells must stay inside the world. */
    public static boolean canOccupy(LevelAccessor world,BlockPos pos,BlockState state) {
        if (world.isOutsideBuildHeight(pos) || !world.getWorldBorder().isWithinBounds(pos)) return false;
        for (int offset:new int[]{-1,1}) if(needsPart(state,offset)) {
            BlockPos part=pos.above(offset);
            if (world.isOutsideBuildHeight(part) || !world.getWorldBorder().isWithinBounds(part)) return false;
        }
        return true;
    }
    @Override public void onPlace(BlockState state,Level world,BlockPos pos,BlockState oldState,boolean notify) {
        super.onPlace(state,world,pos,oldState,notify);
        if (!world.isClientSide) syncPart(world,pos,state);
    }
    @Override public void onRemove(BlockState state,Level world,BlockPos pos,BlockState next,boolean moved) {
        if (!world.isClientSide) {
            // Palette/material replacement keeps the same assembly when the
            // next lantern retains its hanging mount, even across designs.
            if (next.getBlock() instanceof LanternBlock) {
                if (next.getValue(MOUNT)!=Mount.HANGING) LanternPlacement.clearChainAbove(world,pos);
                syncPart(world,pos,next);
            }
            else {
                clearParts(world,pos);
                // Extension transfers the owner below a new chain cell.
                if (!(next.getBlock() instanceof LanternChainBlock)) LanternPlacement.clearChainAbove(world,pos);
            }
        }
        super.onRemove(state,world,pos,next,moved);
    }
    private static void syncPart(Level world,BlockPos pos,BlockState state) {
        if (!canOccupy(world,pos,state)) return;
        for(int offset:new int[]{-1,1}) {
            BlockPos part=pos.above(offset);
            BlockState existing = world.getBlockState(part);
            if (needsPart(state,offset)) {
                if (existing.isAir() || LanternPartBlock.isOrphaned(world, part, existing)) {
                    world.setBlock(part,LanternPartBlock.withCellYOffset(ModBlocks.lanternPart().defaultBlockState(),offset),Block.UPDATE_ALL);
                }
            } else if (LanternPartBlock.isOwnedBy(existing,part,pos)) world.removeBlock(part,false);
        }
        if (state.getValue(MOUNT)==Mount.HANGING) LanternPlacement.syncChainSize(world,pos,state.getValue(SIZE));
    }
    private static void clearParts(Level world,BlockPos pos) {
        for(int offset:new int[]{-1,1}) {
            BlockPos part=pos.above(offset);
            if(LanternPartBlock.isOwnedBy(world.getBlockState(part),part,pos)) world.removeBlock(part,false);
        }
    }
    @Override public VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) {
        return LanternGeometry.placedShape(style,state,LanternSupport.offset(world,pos,state),0);
    }
    @Override public VoxelShape getCollisionShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) { return getShape(state,world,pos,context); }
    @Override public VoxelShape getOcclusionShape(BlockState state,BlockGetter world,BlockPos pos) { return Shapes.empty(); }
    // Lighting must not derive opacity from the neighbour-aware interaction shape.
    @Override public int getLightBlock(BlockState state,BlockGetter world,BlockPos pos) { return 0; }
    @Override public boolean propagatesSkylightDown(BlockState state,BlockGetter world,BlockPos pos) { return true; }
    @Override public BlockState rotate(BlockState state,Rotation rotation) { return state.setValue(FACING,rotation.rotate(state.getValue(FACING))); }
    @Override public BlockState mirror(BlockState state,Mirror mirror) { return rotate(state,mirror.getRotation(state.getValue(FACING))); }
    @Override public ItemStack getCloneItemStack(LevelReader world,BlockPos pos,BlockState state) {
        ItemStack stack=super.getCloneItemStack(world,pos,state);
        stack.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY
                .with(SIZE,state).with(LIT,state).with(BRIGHTNESS,state).with(LIGHT,light(state)));
        return stack;
    }

    public enum Mount implements StringRepresentable {
        PIER("pier"),WALL("wall"),HANGING("hanging");
        private final String id;
        Mount(String id) { this.id=id; }
        @Override public String getSerializedName() { return id; }
    }
    public enum Size implements StringRepresentable {
        SMALL("small",.75F),LARGE("large",1.25F);
        private final String id;
        public final float metres;
        Size(String id,float metres) { this.id=id;this.metres=metres; }
        @Override public String getSerializedName() { return id; }
    }
    public enum Brightness implements StringRepresentable {
        FULL("full",15),LOW("low",10);
        private final String id;
        public final int lightLevel;
        Brightness(String id,int lightLevel) { this.id=id;this.lightLevel=lightLevel; }
        @Override public String getSerializedName() { return id; }
    }
    public enum Light implements StringRepresentable {
        LOW("low"),BRIGHT("bright"),OFF("off");
        private final String id;
        Light(String id) { this.id=id; }
        @Override public String getSerializedName() { return id; }
    }
    /** Bounds are shared by all stone and aged finishes of a design. */
    public enum Style {
        GEORGIAN(.642481626,.556405426,.575383722,.319776624,.575383722,.498296976),
        GOTHIC(.385001302,.444090605,.359805853,.320600510,.359805853,.415060193),
        BYZANTINE(.524109424,.454412908,.431406439,.386550040,.497530371,.431406439);
        public final double width,depth,wallWidth,wallDepth,hangingWidth,hangingDepth;
        Style(double width,double depth,double wallWidth,double wallDepth,double hangingWidth,double hangingDepth) {
            this.width=width;this.depth=depth;this.wallWidth=wallWidth;this.wallDepth=wallDepth;this.hangingWidth=hangingWidth;this.hangingDepth=hangingDepth;
        }
        public String id() { return name().toLowerCase(java.util.Locale.ROOT); }
    }
}
