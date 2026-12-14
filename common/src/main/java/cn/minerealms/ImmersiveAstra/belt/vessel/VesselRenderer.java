package cn.minerealms.ImmersiveAstra.belt.vessel;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import org.joml.Vector3f;

/** Bake on grid changes, never on attitude/position updates. Atlas quads follow the normal shader path. */
public final class VesselRenderer extends EntityRenderer<VesselView> {
    private static final Direction[] SIDES=Direction.values();
    private final Map<VesselGeometry,Mesh> cache=new WeakHashMap<>();
    private Object epoch;

    public VesselRenderer(EntityRendererProvider.Context context) {super(context);shadowRadius=0;}
    @Override public ResourceLocation getTextureLocation(VesselView entity) {return TextureAtlas.LOCATION_BLOCKS;}

    // Local neighbours for connected models and GT's static default render state. A model querying
    // a machine never sees an unrelated real-world block entity at the same local coordinate.
    private record Scene(VesselGeometry hull) implements BlockAndTintGetter {
        @Override public BlockEntity getBlockEntity(BlockPos p) {return null;}
        @Override public BlockState getBlockState(BlockPos p) {return hull.getBlockState(p);}
        @Override public FluidState getFluidState(BlockPos p) {return hull.getFluidState(p);}
        @Override public int getHeight() {return hull.getHeight();}
        @Override public int getMinBuildHeight() {return hull.getMinBuildHeight();}
        @Override public float getShade(Direction face,boolean shade) {return 1f;}
        @Override public int getBlockTint(BlockPos p,ColorResolver resolver) {return 0xffffff;}
        @Override public LevelLightEngine getLightEngine() {return Minecraft.getInstance().level.getLightEngine();}
        @Override public int getBrightness(net.minecraft.world.level.LightLayer layer,BlockPos pos) {return 15;}
        @Override public int getRawBrightness(BlockPos pos,int darken) {return 15-darken;}
    }

    interface Faces {List<BakedQuad> get(Direction side,RandomSource random);}
    record Layer(boolean translucent,Faces faces) {}
    private record Face(BakedQuad quad,int color) {}
    private record Batch(BlockPos pos,int emission,List<Face> faces) {}
    private record Mesh(List<Batch> solid,List<Batch> glass) {}

    private static List<Face> collect(Faces source,Scene scene,BlockState state,BlockPos pos,int mask) {
        var list=new ArrayList<Face>();
        var random=RandomSource.create();
        long seed=pos.asLong();
        for (int i=-1;i<SIDES.length;i++) {
            if (i>=0&&(mask&(1<<i))==0) continue;
            random.setSeed(seed);
            for (var q:source.get(i<0?null:SIDES[i],random)) {
                if (MissingTextureAtlasSprite.getLocation().equals(q.getSprite().contents().name())) continue;
                int color=0xffffff;
                if (q.isTinted()) {
                    try {
                        color=Minecraft.getInstance().getBlockColors().getColor(state,scene,pos,q.getTintIndex());
                    } catch (RuntimeException unsupportedTint) {
                        // A tint dependent on an unsynchronized machine stays neutral.
                    }
                }
                list.add(new Face(q,color));
            }
        }
        return list;
    }

    private static void append(Mesh mesh,Scene scene,BlockState state,BlockPos pos,int mask) {
        var mc=Minecraft.getInstance();
        var missing=mc.getModelManager().getMissingModel();
        try {
            var model=mc.getBlockRenderer().getBlockModel(state);
            if (model!=missing) {
                var opaque=new ArrayList<Face>();
                var glass=new ArrayList<Face>();
                for (var layer:VesselRendering.faces(model,scene,pos,state))
                    (layer.translucent?glass:opaque).addAll(collect(layer.faces,scene,state,pos,mask));
                if (!opaque.isEmpty()) mesh.solid.add(new Batch(pos,state.getLightEmission(),opaque));
                if (!glass.isEmpty()) mesh.glass.add(new Batch(pos,state.getLightEmission(),glass));
                if (!opaque.isEmpty()||!glass.isEmpty()) return;
            }
        } catch (RuntimeException missingMachine) {
            // Try the inventory model without a stack tag or component patch.
        }
        try {
            var item=new ItemStack(state.getBlock());
            if (!item.isEmpty()) {
                var model=mc.getItemRenderer().getModel(item,null,null,0);
                if (model!=missing&&!model.isCustomRenderer()) {
                    var list=collect((side,rng)->model.getQuads(null,side,rng),scene,state,pos,mask);
                    if (!list.isEmpty()) {
                        boolean glass=ItemBlockRenderTypes.getChunkRenderType(state)==RenderType.translucent();
                        (glass?mesh.glass:mesh.solid).add(new Batch(pos,state.getLightEmission(),list));
                        return;
                    }
                }
            }
        } catch (RuntimeException missingItem) {
            // Unavailable model or a custom renderer that needs its real machine.
        }
        var metal=Blocks.IRON_BLOCK.defaultBlockState();
        var model=mc.getBlockRenderer().getBlockModel(metal);
        var quads=collect((side,rng)->model.getQuads(metal,side,rng),scene,metal,pos,mask);
        mesh.solid.add(new Batch(pos,state.getLightEmission(),quads));
    }

    private static Mesh bake(VesselGeometry hull) {
        var scene=new Scene(hull);
        var mesh=new Mesh(new ArrayList<>(),new ArrayList<>());
        for (var entry:hull.cells.entrySet()) {
            var p=entry.getKey();
            var state=entry.getValue();
            int mask=0;
            for (var face:SIDES) {
                var n=p.relative(face);
                var other=hull.getBlockState(n);
                try {
                    if (other.isSolidRender(hull,n)||state.skipRendering(other,face)) continue;
                } catch (RuntimeException dynamicNeighbour) {
                    // Leave the face visible rather than cut a hole in a modded model.
                }
                mask|=1<<face.ordinal();
            }
            if (mask==0) continue;
            append(mesh,scene,state,p,mask);
        }
        return mesh;
    }

    private static void draw(List<Batch> batches,RenderType type,PoseStack stack,MultiBufferSource buffers,int light,float[] shade) {
        if (batches.isEmpty()) return;
        var out=buffers.getBuffer(type);
        for (var batch:batches) {
            stack.pushPose();
            var p=batch.pos;
            stack.translate(p.getX()-.5,p.getY()-.5,p.getZ()-.5);
            int bright=light&0xffff0000 | Math.max(light&0xffff,Math.max(96,batch.emission*16));
            for (var face:batch.faces) {
                var q=face.quad;
                float k=(batch.emission>0||!q.isShade()?1:shade[q.getDirection().ordinal()])/255f;
                VesselRendering.emit(out,stack.last(),q,((face.color>>16)&255)*k,((face.color>>8)&255)*k,(face.color&255)*k,bright);
            }
            stack.popPose();
        }
    }

    @Override public void render(VesselView view,float yaw,float partial,PoseStack stack,MultiBufferSource buffers,int light) {
        if (view.geometry==null) return;
        var atlas=Minecraft.getInstance().getModelManager().getMissingModel();
        if (epoch!=atlas) {epoch=atlas;cache.clear();}
        var mesh=cache.computeIfAbsent(view.geometry,VesselRenderer::bake);
        var q=view.orientation(partial);
        var shade=new float[6];
        var normal=new Vector3f();
        for (var side:SIDES) {
            normal.set(side.getStepX(),side.getStepY(),side.getStepZ()).rotate(q);
            shade[side.ordinal()]=.87f+.13f*normal.y;
        }
        stack.pushPose();
        stack.mulPose(q);
        draw(mesh.solid,RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS),stack,buffers,light,shade);
        draw(mesh.glass,RenderType.entityTranslucent(TextureAtlas.LOCATION_BLOCKS),stack,buffers,light,shade);
        stack.popPose();
        super.render(view,yaw,partial,stack,buffers,light);
    }
}
