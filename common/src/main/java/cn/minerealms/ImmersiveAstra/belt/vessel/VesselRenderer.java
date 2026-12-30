package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.client.render.CabinSky;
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
    private static final int EXTERIOR_LIGHT=LightTexture.pack(9,14);
    private final Map<VesselView,RegionMeshes> cache=new WeakHashMap<>();
    private Object epoch;

    private final VesselContainers containers;
    public VesselRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius=0;
        containers=new VesselContainers(context);
    }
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

    private static final class RegionMeshes {
        VesselGeometry last;
        final Mesh[] parts=new Mesh[VesselGeometry.REGIONS];
        void rebuild(VesselGeometry hull){
            if(last==hull)return;
            var changed=new BitSet(parts.length);
            if(last==null||!last.lids.equals(hull.lids))changed.set(0,parts.length);
            else{
                for(var e:hull.cells.entrySet())if(last.cells.get(e.getKey())!=e.getValue())invalidate(changed,e.getKey());
                for(var p:last.cells.keySet())if(!hull.cells.containsKey(p))invalidate(changed,p);
            }
            var cells=hull.split();
            for(int i=changed.nextSetBit(0);i>=0;i=changed.nextSetBit(i+1))
                parts[i]=cells.get(i).isEmpty()?null:bake(hull,cells.get(i));
            last=hull;
        }
        static void invalidate(BitSet changed,BlockPos p){
            // A change on a boundary also changes visible faces and window trim across it.
            for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++){
                var n=p.offset(x,y,z);
                if(n.getZ()>=-7&&n.getZ()<=31)changed.set(VesselGeometry.region(n));
            }
        }
    }

    private static Mesh bake(VesselGeometry hull,Map<BlockPos,BlockState> section) {
        var scene=new Scene(hull);
        var mesh=new Mesh(new ArrayList<>(),new ArrayList<>());
        for (var entry:section.entrySet()) {
            var p=entry.getKey();
            var state=entry.getValue();
            if(hull.lids.contains(p))continue;
            int mask=0;
            for (var face:SIDES) {
                var n=p.relative(face);
                try {
                    if (!net.minecraft.world.level.block.Block.shouldRenderFace(state,hull,p,face,n)) continue;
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

    private final Map<Integer,Mesh> distantRocks=new HashMap<>();
    private static final String[] MATERIALS={"carbon_crust","silicate_crust","meteoric_iron","frost_breccia","void_breccia"};
    private static Mesh rock(int variant){
        var state=net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(ResourceLocation.parse(
                "immersiveastra:"+MATERIALS[variant%5])).defaultBlockState();
        if(state.isAir())state=Blocks.DEEPSLATE.defaultBlockState();
        int r=variant>=20?7:3;
        var rock=new cn.minerealms.ImmersiveAstra.expedition.BeltField.Rock(0,0,0,r,variant%5,(variant%20)/5,0,(variant%20)*107L,1,0,1,1);
        var cells=new LinkedHashMap<BlockPos,BlockState>();
        for(int x=-r;x<=r;x++)for(int y=-r;y<=r;y++)for(int z=-r;z<=r;z++)
            if(rock.density(x,y,z)<0)cells.put(new BlockPos(x,y,z),state);
        return bake(new VesselGeometry(cells),cells);
    }
    private void backdrop(VesselView view,float t,PoseStack stack,MultiBufferSource buffers){
        var field=view.getEntityData().get(VesselView.WORKING);
        var verts=field.getIntArray("rocks");
        var centers=field.getLongArray("centers");
        float blend=view.vista("progress",t);
        float bx=view.vista("bx",t),by=view.vista("by",t),bz=view.vista("bz",t);
        // Both endpoints share one optical path. The real handoff occurs exactly at its midpoint.
        // Bend only the distant approach, restoring exact world offsets near the belt.
        double height=Math.max(0,by-176)+Math.max(0,.5-blend)*13000;
        double tArc=Math.min(1,Math.max(0,(height-384)/3000));
        double arc=1.36*tArc*tArc*(3-2*tArc);
        double optical=height/(1+tArc*height/2300);
        double forward=optical*Math.sin(arc);
        double dx=forward*(.94*view.vista("fx",t)-.341174*view.vista("fz",t));
        double dz=forward*(.94*view.vista("fz",t)+.341174*view.vista("fx",t));
        double dy=Math.min(176,by)+optical*Math.cos(arc);
        // Move the projection origin to the actual eye in exterior coordinates.
        // Scaling around the ship centre magnifies parallax for a crew member
        // away from the helm, especially at a third-person camera offset.
        var camera=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(view.getPosition(t));
        var eye=new Vector3f((float)camera.x,(float)camera.y,(float)camera.z);
        view.sceneRotation(t).transformInverse(eye);
        stack.translate(eye.x,eye.y,eye.z);
        var origin=new net.minecraft.world.phys.Vec3(view.beltCoordinate("wx",t)+eye.x,
                by+eye.y,view.beltCoordinate("wz",t)+eye.z);
        boolean inBelt=Double.isFinite(origin.x)&&Double.isFinite(origin.z);
        var sun=CabinSky.exteriorSun(view,t);
        var farShade=new float[SIDES.length];
        var normal=new Vector3f();
        for(int i=0;i+7<verts.length;i+=8){
            if(inBelt&&i/8<centers.length&&cn.minerealms.ImmersiveAstra.belt.asteroid.AsteroidRenderer
                    .cabin(centers[i/8],origin,stack,buffers,sun))continue;
            double x=verts[i]+bx+dx-eye.x,y=verts[i+1]-dy-eye.y,z=verts[i+2]+bz+dz-eye.z;
            double distance=Math.sqrt(x*x+y*y+z*z);
            int r=verts[i+3],type=verts[i+4];
            if(type<0||type>=20||r<1||distance<r+16||r/distance<.003||blend<.02)continue;
            boolean detailed=r/distance>.07;
            var mesh=distantRocks.computeIfAbsent(type+(detailed?20:0),VesselRenderer::rock);
            float size=(float)(r/(detailed?7d:3d)*Math.min(1,(blend-.02)*10));
            stack.pushPose();
            stack.translate(x,y,z);
            var rotation=new org.joml.Quaternionf().rotationY(-verts[i+7]*.001f);
            stack.mulPose(rotation);
            for(var side:SIDES){
                normal.set(side.getStepX(),side.getStepY(),side.getStepZ()).rotate(rotation);
                farShade[side.ordinal()]=.67f+.33f*(float)Math.sqrt(Math.max(0,normal.dot(sun)));
            }
            stack.scale(size,size*verts[i+5]*.001f,size*verts[i+6]*.001f);
            draw(mesh.solid,RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS),stack,buffers,EXTERIOR_LIGHT,farShade);
            stack.popPose();
        }
        double x=view.vista("px",t)-eye.x,y=view.vista("py",t)-Math.max(0,blend-.5)*13000-eye.y,z=view.vista("pz",t)-eye.z;
        stack.translate(x,y,z);
    }

    @Override public void render(VesselView view,float yaw,float partial,PoseStack stack,MultiBufferSource buffers,int light) {
        if (view.geometry==null) return;
        // Only projections live in the interior dimension. Its real blocks, glass
        // and crew keep vanilla depth. Apply the radial map once after all poses.
        boolean cabin=view.level().dimension().equals(Vessels.WORLD);
        if(cabin){
            var source=buffers;
            buffers=type->VesselRendering.window(source.getBuffer(type));
            // Sampling the interior lightmap at the projection marker made the port
            // and nearby ships flash as they crossed a lamp or an unlit cabin wall.
            light=EXTERIOR_LIGHT;
        }
        var atlas=Minecraft.getInstance().getModelManager().getMissingModel();
        if (epoch!=atlas) {epoch=atlas;cache.clear();distantRocks.clear();}
        var meshes=cache.computeIfAbsent(view,v->new RegionMeshes());
        meshes.rebuild(view.geometry);
        var q=view.orientation(partial);
        var sun=cabin?CabinSky.localSun(partial):null;
        var shade=new float[6];
        var normal=new Vector3f();
        for (var side:SIDES) {
            normal.set(side.getStepX(),side.getStepY(),side.getStepZ()).rotate(q);
            shade[side.ordinal()]=.87f+.13f*(sun==null?normal.y:normal.dot(sun));
        }
        stack.pushPose();
        stack.mulPose(q);
        if(view.isVista())backdrop(view,partial,stack,buffers);
        for(var mesh:meshes.parts)if(mesh!=null)draw(mesh.solid,RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS),stack,buffers,light,shade);
        containers.draw(view,partial,stack,buffers,light);
        VesselMechanism.draw(view,partial,stack,buffers,light);
        for(var mesh:meshes.parts)if(mesh!=null)draw(mesh.glass,RenderType.entityTranslucent(TextureAtlas.LOCATION_BLOCKS),stack,buffers,light,shade);
        stack.popPose();
        super.render(view,yaw,partial,stack,buffers,light);
    }
}
