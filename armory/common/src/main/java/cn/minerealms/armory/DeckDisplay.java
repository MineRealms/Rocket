package cn.minerealms.armory;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

/** Purely cosmetic deck skin. No gameplay callbacks, extra inventories or world edits. */
final class DeckDisplay implements BlockEntityRenderer<LaserTile> {
    private static final ResourceLocation PLINTH=ResourceLocation.parse("gtceu:robust_machine_casing");
    private static final ModelPart BASE=base(), CAROUSEL=carousel(), POD=pod(), GLASS=glass();
    private static final RenderType IV=surface("iv"), LUV=surface("luv");
    private static RenderType surface(String tier){
        return RenderType.entityCutoutNoCull(ResourceLocation.fromNamespaceAndPath(Armory.ID,
                "textures/entity/optics/deck_"+tier+".png"));
    }
    DeckDisplay(BlockEntityRendererProvider.Context context){}
    private static ModelPart bake(MeshDefinition mesh){return LayerDefinition.create(mesh,128,128).bakeRoot();}
    private static void flutes(MeshDefinition mesh,String name,int count,int r,int width,int y,int h,int v){
        for(int i=0;i<count;i++){
            var c=CubeListBuilder.create().texOffs(0,v).addBox(-width/2f,y,r-2,width,h,4);
            mesh.getRoot().addOrReplaceChild(name+i,c,PartPose.offsetAndRotation(0,0,0,0,i*2*(float)Math.PI/count,0));
        }
    }
    private static ModelPart base(){
        var m=new MeshDefinition();
        flutes(m,"rim",20,21,7,0,3,32);
        flutes(m,"band",20,19,7,3,2,64);
        var c=CubeListBuilder.create().texOffs(0,0).addBox(-15,0,-15,30,4,30)
                .texOffs(0,32).addBox(-12,4,-12,24,2,24);
        m.getRoot().addOrReplaceChild("turntable",c,PartPose.ZERO);
        return bake(m);
    }
    private static ModelPart carousel(){
        var m=new MeshDefinition();
        flutes(m,"sleeve",16,14,6,4,4,0);
        var c=CubeListBuilder.create().texOffs(0,32).addBox(-11,5,-10,22,3,20);
        for(int x:new int[]{-13,9}){
            c.texOffs(0,0).addBox(x,7,-6,4,13,12)
             .texOffs(0,32).addBox(x-1,13,-4,6,8,8)
             .texOffs(0,64).addBox(x-1.2f,15,-2,6.4f,4,4);
        }
        m.getRoot().addOrReplaceChild("cheeks",c,PartPose.ZERO);
        return bake(m);
    }
    private static ModelPart pod(){
        var m=new MeshDefinition();
        var c=CubeListBuilder.create().texOffs(0,0).addBox(-8,-5,-10,16,10,20)
                .texOffs(0,32).addBox(-6,-7,-9,12,14,18)
                .texOffs(0,0).addBox(-5,6,-7,10,2,14)
                .texOffs(0,32).addBox(-6,-5,-13,12,10,4);
        for(int z:new int[]{-8,5})c.texOffs(0,64).addBox(-8.25f,-5.5f,z,16.5f,11,1.5f);
        for(int y=-3;y<=3;y+=2)c.texOffs(0,32).addBox(-6,y,9,12,1,2);
        m.getRoot().addOrReplaceChild("dome",c,PartPose.ZERO);
        return bake(m);
    }
    private static ModelPart glass(){
        var m=new MeshDefinition();
        m.getRoot().addOrReplaceChild("lens",CubeListBuilder.create()
                .texOffs(0,96).addBox(-4,-3,-13.4f,8,6,1)
                .texOffs(0,96).addBox(-3,-4,-13.5f,6,8,1),PartPose.ZERO);
        return bake(m);
    }
    private static boolean clear(LaserTile tile){
        var world=tile.getLevel();
        var origin=tile.getBlockPos();
        if(world==null || !world.hasChunksAt(origin.offset(-1,0,-1),origin.offset(1,2,1)))return false;
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){
            BlockPos p=origin.offset(x,0,z);
            if((x!=0||z!=0) && !PLINTH.equals(BuiltInRegistries.BLOCK.getKey(world.getBlockState(p).getBlock())))return false;
            if(!world.isEmptyBlock(p.above()) || !world.isEmptyBlock(p.above(2)))return false;
        }
        return true;
    }
    @Override public boolean shouldRenderOffScreen(LaserTile tile){return true;}
    @Override public void render(LaserTile tile,float partial,PoseStack poses,MultiBufferSource out,int light,int overlay){
        if(!clear(tile))return;
        var world=tile.getLevel();
        var render=tile.getBlockState().is(Armory.BLOCKS.get(Gear.LUV_LASER_CANNON).get())?LUV:IV;
        var buffer=out.getBuffer(render);
        light=LevelRenderer.getLightColor(world,tile.getBlockPos().above());
        float phase=(world.getGameTime()%1200+partial)*(float)Math.PI/600;
        poses.pushPose();
        try{
            poses.translate(.5,1.001,.5);
            BASE.render(poses,buffer,light,overlay);
            poses.mulPose(Axis.YP.rotation(phase));
            CAROUSEL.render(poses,buffer,light,overlay);
            poses.translate(0,17/16f,0);
            poses.mulPose(Axis.XP.rotationDegrees(10+12*(float)Math.sin(phase*3)));
            POD.render(poses,buffer,light,overlay);
            GLASS.render(poses,buffer,LightTexture.FULL_BRIGHT,overlay);
        }finally{poses.popPose();}
    }
}
