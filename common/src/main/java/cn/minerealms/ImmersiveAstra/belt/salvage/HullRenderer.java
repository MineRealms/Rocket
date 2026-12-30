package cn.minerealms.ImmersiveAstra.belt.salvage;

import java.util.*;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;

public final class HullRenderer extends EntityRenderer<MovingHull> {
    private record FaceBatch(BlockPos local, int emission,List<BakedQuad> quads) {}
    private final Map<Hull,List<FaceBatch>> cache=new WeakHashMap<>();
    private Object epoch;
    public HullRenderer(EntityRendererProvider.Context c){super(c);shadowRadius=0;}
    @Override public ResourceLocation getTextureLocation(MovingHull e){return TextureAtlas.LOCATION_BLOCKS;}
    private static List<FaceBatch> bake(Hull hull){
        var models=Minecraft.getInstance().getBlockRenderer();
        var occupied=new HashSet<BlockPos>();
        for(var cell:hull.cells)occupied.add(cell.pos());
        var result=new ArrayList<FaceBatch>();
        var random=RandomSource.create(17L);
        for(var cell:hull.cells){
            var state=cell.state();
            var model=models.getBlockModel(state);
            var quads=new ArrayList<>(model.getQuads(state,null,random));
            for(var f:Direction.values()){
                if(!occupied.contains(cell.pos().relative(f)))quads.addAll(model.getQuads(state,f,random));
            }
            if(!quads.isEmpty())result.add(new FaceBatch(cell.pos(),state.getLightEmission(),quads));
        }
        return result;
    }
    @Override public void render(MovingHull e,float yaw,float partial,PoseStack pose,MultiBufferSource source,int light){
        if(e.hull==null)return;
        var models=Minecraft.getInstance().getModelManager().getMissingModel();
        if(epoch!=models){cache.clear();epoch=models;}
        pose.pushPose();
        if (e.hull.natural) {
            pose.translate(0, e.pose.pivot, 0);
            pose.mulPose(com.mojang.math.Axis.XP.rotation(e.renderAngle(partial)));
            pose.translate(0, -e.pose.pivot, 0);
        }
        var out=source.getBuffer(RenderType.entitySolid(TextureAtlas.LOCATION_BLOCKS));
        for(var batch:cache.computeIfAbsent(e.hull,HullRenderer::bake)){
            pose.pushPose();
            var p=batch.local();
            pose.translate(p.getX()-.5,p.getY(),p.getZ()-.5);
            int bright=(light&0xffff0000)|Math.max(light&0xffff,Math.max(112,batch.emission()*16));
            for(var q:batch.quads){
                float v=switch(q.getDirection()){case UP->1f;case DOWN->.72f;case NORTH,SOUTH->.92f;default->.82f;};
                HullRendering.emit(out,pose.last(),q,v,bright);
            }
            pose.popPose();
        }
        pose.popPose();
        super.render(e,yaw,partial,pose,source,light);
    }
}
