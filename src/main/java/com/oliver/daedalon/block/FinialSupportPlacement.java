package com.oliver.daedalon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.util.StringRepresentable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;

/** Optional coping/slope fitting; Daedalon remains usable without ERYDON installed. */
public final class FinialSupportPlacement {
    private FinialSupportPlacement() { }

    public static final class Placement extends BlockPlaceContext {
        public final BlockPos supportPos;
        public final boolean offset;
        private final BlockPos target;
        private Placement(BlockPlaceContext original,BlockPos support,BlockPos target,boolean offset) {
            super(original); supportPos=support; this.target=target; this.offset=offset; replaceClicked=false;
        }
        @Override public BlockPos getClickedPos() { return target==null ? super.getClickedPos() : target; }
        @Override public Direction getClickedFace() { return Direction.UP; }
    }

    public static BlockPlaceContext redirect(BlockPlaceContext context,Block block) {
        if(!(block instanceof FinialBlock)) return context;
        BlockPos support=context.replacingClickedOnBlock() ? context.getClickedPos()
                : context.getClickedPos().relative(context.getClickedFace().getOpposite());
        BlockState found=context.getLevel().getBlockState(support);
        var fit=matched(found,context.getLevel(),support);
        if(fit==null) return context;
        BlockPos target=support.above();
        boolean offset=false;
        if(fit.profile()==FinialSupport.Profile.STEEP_UPPER && !context.getLevel().getBlockState(target).canBeReplaced()) {
            BlockState above=context.getLevel().getBlockState(target);
            if(profile(above)==FinialSupport.Profile.STEEP_LOWER && direction(above)==fit.facing()) {
                target=target.relative(fit.facing()); offset=true;
            }
        }
        return new Placement(context,support,target,offset);
    }

    public static BlockState fitted(BlockState finial,BlockGetter world,BlockPos support) {
        BlockState found=world.getBlockState(support);
        Matched fit=matched(found,world,support);
        if(fit==null) {
            return finial.getValue(FinialBlock.SUPPORT)==FinialSupport.Profile.HALF_HEIGHT
                    && Block.isFaceFull(found.getCollisionShape(world,support),Direction.UP)
                    ? finial.setValue(FinialBlock.SUPPORT,FinialSupport.Profile.NONE) : finial;
        }
        FinialSupport.Profile profile=fit.profile();
        Direction facing=profile==FinialSupport.Profile.NONE || profile==FinialSupport.Profile.HALF_HEIGHT
                ? finial.getValue(FinialBlock.FACING) : fit.facing();
        if(profile.coping && !profile.offset && profile.start==.5 && named(found,"offset").equals("true"))
            profile=FinialSupport.Profile.find("steep_upper_offset",true,profile.grand());
        if(profile==FinialSupport.Profile.STEEP_UPPER && finial.getValue(FinialBlock.SUPPORT)==FinialSupport.Profile.STEEP_UPPER_OFFSET)
            profile=FinialSupport.Profile.STEEP_UPPER_OFFSET;
        return finial.setValue(FinialBlock.SUPPORT,profile).setValue(FinialBlock.FACING,facing);
    }

    public static BlockPos supportPos(BlockState state,BlockPos owner) {
        return state.getValue(FinialBlock.SUPPORT)==FinialSupport.Profile.STEEP_UPPER_OFFSET
                ? owner.below().relative(state.getValue(FinialBlock.FACING).getOpposite()) : owner.below();
    }

    private record Matched(FinialSupport.Profile profile,Direction facing) { }
    private static Matched matched(BlockState state,BlockGetter world,BlockPos pos) {
        if(state.getBlock() instanceof SlabBlock) {
            return new Matched(state.getValue(SlabBlock.TYPE)==SlabType.BOTTOM
                    ? FinialSupport.Profile.HALF_HEIGHT : FinialSupport.Profile.NONE,Direction.EAST);
        }
        if(isHalfHeightLayer(state)) return new Matched(FinialSupport.Profile.HALF_HEIGHT,Direction.EAST);
        FinialSupport.Profile profile=profile(state);
        if(profile!=null) return new Matched(profile,direction(state));
        var id=BuiltInRegistries.BLOCK.getKey(state.getBlock());
        // Ask ERYDON's authoritative paired-wall resolver only when that optional family is present.
        if(!id.getNamespace().equals("erydon") || !id.getPath().contains("slope_vertical")) return null;
        return VerticalSupport.read(state,world,pos);
    }

    private static final class VerticalSupport {
        private static final java.lang.reflect.Method SUPPORT,SURFACE,FACING;
        static {
            java.lang.reflect.Method support=null,surface=null,facing=null;
            try {
                var block=Class.forName("com.oliver.erydon.block.CopingBlock");
                support=block.getMethod("support",BlockState.class,BlockGetter.class,BlockPos.class);
                var result=support.getReturnType();
                surface=result.getMethod("surface"); facing=result.getMethod("facing");
            } catch(ReflectiveOperationException | LinkageError absent) { support=null; }
            SUPPORT=support; SURFACE=surface; FACING=facing;
        }
        private static Matched read(BlockState state,BlockGetter world,BlockPos pos) {
            if(SUPPORT==null) return null;
            try {
                Object result=SUPPORT.invoke(null,state,world,pos);
                if(result==null) return null;
                Object surface=SURFACE.invoke(result),facing=FACING.invoke(result);
                if(!(surface instanceof StringRepresentable named) || !(facing instanceof Direction direction)) return null;
                var profile=FinialSupport.Profile.find(named.getSerializedName(),false);
                return profile.alignment==FinialSupport.Alignment.AXIS ? null : new Matched(profile,direction);
            } catch(ReflectiveOperationException invalid) { return null; }
        }
    }

    private static FinialSupport.Profile profile(BlockState state) {
        var id=BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if(isCoping(state)) {
            String surface=named(state,"surface");
            FinialSupport.Profile profile=FinialSupport.Profile.find(surface,true,id.getPath().endsWith("_coping_georgian_grand"));
            return profile==FinialSupport.Profile.NONE ? null : profile;
        }
        if(!id.getNamespace().equals("erydon") && !id.getNamespace().equals("themelios")) return null;
        if(!named(state,"half").equals("bottom") || !named(state,"shape").equals("straight")) return null;
        String path=id.getPath();
        for(String surface:new String[]{"shallow_lower","shallow_upper","steep_lower","steep_upper"})
            if(path.endsWith("_slope_"+surface) || path.endsWith("_"+surface+"_slope"))
                return FinialSupport.Profile.find(surface,false);
        return path.endsWith("_slope") ? FinialSupport.Profile.SLOPE : null;
    }

    private static boolean isCoping(BlockState state) {
        var id=BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return id.getNamespace().equals("erydon") && (id.getPath().endsWith("_coping_georgian")
                || id.getPath().endsWith("_coping_georgian_grand"));
    }

    /** A valid coping overhang can exceed vanilla's one-block hit-to-owner allowance. */
    public static Vec3 serverValidationDelta(BlockGetter world,Vec3 hit,Vec3 registeredBlockCenter,Vec3 original) {
        if(Math.abs(original.x)<1.0000001 && Math.abs(original.y)<1.0000001 && Math.abs(original.z)<1.0000001)
            return original;
        BlockPos pos=BlockPos.containing(registeredBlockCenter);
        BlockState state=world.getBlockState(pos);
        if(!isCoping(state)) return original;
        var outline=state.getShape(world,pos,CollisionContext.empty());
        return !outline.isEmpty() && TallDecorPlacement.containsHit(outline,pos,hit)
                ? TallDecorPlacement.clampForVanillaPacketCheck(original) : original;
    }

    private static boolean isHalfHeightLayer(BlockState state) {
        var id=BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if((!id.getNamespace().equals("erydon") && !id.getNamespace().equals("themelios"))
                || !named(state,"layers").equals("4")) return false;
        if(id.getPath().endsWith("_layer")) return named(state,"top").equals("false");
        if(!id.getPath().endsWith("_layer_multiface") || !named(state,"down").equals("true")) return false;
        for(String face:new String[]{"up","north","south","east","west"})
            if(!named(state,face).equals("false")) return false;
        return true;
    }

    private static Direction direction(BlockState state) {
        Direction result=Direction.byName(named(state,"facing"));
        return result!=null && result.getAxis().isHorizontal() ? result : Direction.EAST;
    }
    public static String named(BlockState state,String name) {
        Property<?> property=state.getBlock().getStateDefinition().getProperty(name);
        Object value=property==null ? null : state.getValues().get(property);
        if(value instanceof StringRepresentable named) return named.getSerializedName();
        return value==null ? "" : value.toString();
    }

    public static boolean isClear(BlockState state, LevelReader world, BlockPos owner) {
        if (!(state.getBlock() instanceof FinialBlock finial)) return true;
        var bounds = finial.getShape(state, world, owner, CollisionContext.empty()).bounds().move(owner);
        BlockPos min = BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ);
        BlockPos max = BlockPos.containing(Math.ceil(bounds.maxX) - 1, Math.ceil(bounds.maxY) - 1, Math.ceil(bounds.maxZ) - 1);
        return !world.isOutsideBuildHeight(min) && !world.isOutsideBuildHeight(max)
                && world.getWorldBorder().isWithinBounds(min) && world.getWorldBorder().isWithinBounds(max);
    }
}
