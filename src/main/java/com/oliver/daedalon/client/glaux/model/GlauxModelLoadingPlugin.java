package com.oliver.daedalon.client.glaux.model;

import com.oliver.daedalon.client.model.obj.DecorSurfaceLighting;
import com.oliver.daedalon.client.model.obj.GlauxObjBridge;
import com.oliver.daedalon.client.model.obj.MonopterosRenderBounds;
import com.oliver.daedalon.glaux.GlauxBlock;
import com.oliver.daedalon.glaux.GlauxShape;
import net.fabricmc.fabric.api.client.model.loading.v1.PreparableModelLoadingPlugin;
import net.fabricmc.fabric.api.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.renderer.v1.model.FabricBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.Material;
import net.minecraft.world.item.ItemStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Function;
import java.util.function.Supplier;

public final class GlauxModelLoadingPlugin {
    private static final ResourceLocation DISPLAY=ResourceLocation.fromNamespaceAndPath("daedalon","block/mesh/glaux_display");
    private static final ResourceLocation UPPER_BODY = ResourceLocation.fromNamespaceAndPath("daedalon", "block/glaux/glaux_body_upper");
    private GlauxModelLoadingPlugin() { }
    public static void register() {
        PreparableModelLoadingPlugin.register((manager,executor)->CompletableFuture.supplyAsync(()->{try{return GlauxObjBridge.prepare(manager);}catch(Exception e){throw new CompletionException(e);}},executor),(prepared,context)->{
            context.resolveModel().register(request->{String path=request.id().getPath();if(!request.id().getNamespace().equals("daedalon"))return null;
                String kind=switch(path){case "block/glaux/glaux_body_lower"->"body_lower";case "block/glaux/glaux_body_upper"->"body_upper";case "item/glaux"->"item";default->null;};
                return kind==null?null:new Model(prepared,kind,request.id());
            });
        });
    }
    private record Model(GlauxObjBridge.Prepared prepared,String kind,ResourceLocation modelId) implements UnbakedModel {
        @Override public Collection<ResourceLocation> getDependencies(){return kind.equals("body_lower") ? List.of(DISPLAY, UPPER_BODY) : List.of(DISPLAY);}
        @Override public void resolveParents(Function<ResourceLocation,UnbakedModel> loader) { }
        @Override public BakedModel bake(ModelBaker baker,Function<Material,TextureAtlasSprite> getter,ModelState settings) {
            BakedModel metadata=baker.bake(DISPLAY,settings);
            GlauxHeadMeshes.current=prepared.heads(getter);
            BakedModel baked=prepared.staticModel(kind,metadata,getter,modelId);
            if (kind.equals("item")) return baked;
            BakedModel upper = kind.equals("body_lower") ? baker.bake(UPPER_BODY, settings) : null;
            return new Facing(baked, upper);
        }
    }
    private static final class Facing implements BakedModel,FabricBakedModel {
        private final BakedModel delegate;
        private final BakedModel upper;
        private static final RenderContext.QuadTransform RAISE = quad -> {
            for (int i = 0; i < 4; i++) quad.pos(i, quad.x(i), quad.y(i) + 1, quad.z(i));
            return true;
        };
        private Facing(BakedModel delegate, BakedModel upper) {
            this.delegate = delegate;
            this.upper = upper;
        }
        @Override public boolean isVanillaAdapter(){return false;}
        @Override public void emitBlockQuads(BlockAndTintGetter world,BlockState state,BlockPos pos,Supplier<RandomSource> random,RenderContext context){
            BlockPos upperPos = upper != null && world != null ? pos.above() : null;
            BlockState upperState = state.getValue(GlauxBlock.HALF) == DoubleBlockHalf.LOWER
                    ? state.setValue(GlauxBlock.HALF, DoubleBlockHalf.UPPER) : state;
            boolean sharedCell = upperPos != null && world.getBlockState(upperPos) != upperState;
            MonopterosRenderBounds.mark(pos, sharedCell ? GlauxShape.bounds(state.getValue(GlauxBlock.FACING))
                    : state.getShape(world, pos).bounds());
            emitBody(world, state, pos, random, context);
            if (sharedCell) {
                context.pushTransform(RAISE);
                try {
                    if (upper instanceof Facing body) body.emitBody(world, upperState, upperPos, random, context);
                    else ((FabricBakedModel) upper).emitBlockQuads(world, upperState, upperPos, random, context);
                } finally {
                    context.popTransform();
                }
            }
        }
        private void emitBody(BlockAndTintGetter world, BlockState state, BlockPos pos, Supplier<RandomSource> random,
                              RenderContext context) {
            DecorSurfaceLighting.emit(world, pos, context, () -> {
                context.pushTransform(Turn.CACHE[state.getValue(GlauxBlock.FACING).get2DDataValue()]);
                try {
                    ((FabricBakedModel) delegate).emitBlockQuads(world, state, pos, random, context);
                } finally {
                    context.popTransform();
                }
            });
        }
        @Override public void emitItemQuads(ItemStack stack,Supplier<RandomSource> random,RenderContext context){((FabricBakedModel)delegate).emitItemQuads(stack,random,context);}
        @Override public List<BakedQuad> getQuads(BlockState state,Direction face,RandomSource random){return delegate.getQuads(state,face,random);}
        @Override public boolean useAmbientOcclusion(){return delegate.useAmbientOcclusion();}
        @Override public boolean isGui3d(){return delegate.isGui3d();}
        @Override public boolean usesBlockLight(){return delegate.usesBlockLight();}
        @Override public boolean isCustomRenderer(){return delegate.isCustomRenderer();}
        @Override public TextureAtlasSprite getParticleIcon(){return delegate.getParticleIcon();}
        @Override public ItemTransforms getTransforms(){return delegate.getTransforms();}
        @Override public ItemOverrides getOverrides(){return delegate.getOverrides();}
    }
    private static final class Turn implements RenderContext.QuadTransform {
        private static final Turn[] CACHE=new Turn[4];
        static{for(Direction d:Direction.Plane.HORIZONTAL)CACHE[d.get2DDataValue()]=new Turn(GlauxBlock.rotationDegrees(d));}
        private final float c,s;
        private Turn(float degrees){double a=Math.toRadians(degrees);c=(float)Math.rint(Math.cos(a));s=(float)Math.rint(Math.sin(a));}
        @Override public boolean transform(MutableQuadView q){for(int v=0;v<4;v++){float x=q.x(v)-.5F,z=q.z(v)-.5F;q.pos(v,.5F+c*x+s*z,q.y(v),.5F+c*z-s*x);if(q.hasNormal(v)){float nx=q.normalX(v),nz=q.normalZ(v);q.normal(v,c*nx+s*nz,q.normalY(v),c*nz-s*nx);}}q.cullFace(null);Direction f=q.nominalFace();if(f!=null)q.nominalFace(Direction.getNearest(c*f.getStepX()+s*f.getStepZ(),f.getStepY(),c*f.getStepZ()-s*f.getStepX()));return true;}
    }
}
