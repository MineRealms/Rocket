package cn.minerealms.ImmersiveAstra.belt.vessel;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import java.io.*;

/** Mesh in local metres baked by art/vessel_dock/export.py, never read from a server packet. */
final class VesselMechanism {
    private static final ResourceLocation SKIN=ResourceLocation.parse("immersiveastra:textures/entity/vessel_gear.png");
    private record Face(int group,int material,float nx,float ny,float nz,float[] xyz){}
    private static final Face[] MESH=read();
    private static Face[] read(){
        try(var in=new DataInputStream(new BufferedInputStream(java.util.Objects.requireNonNull(
                VesselMechanism.class.getResourceAsStream("/assets/immersiveastra/models/vessel/gantry.bin"))))){
            int count=in.readInt();if(count<1||count>8192)throw new IOException("Invalid gantry mesh");
            Face[] out=new Face[count];
            for(int i=0;i<count;i++){
                float[] xyz=new float[12];
                out[i]=new Face(in.readUnsignedByte(),in.readUnsignedByte(),in.readByte()/127f,in.readByte()/127f,in.readByte()/127f,xyz);
                for(int j=0;j<12;j++)xyz[j]=in.readShort()/1024f;
            }
            return out;
        }catch(IOException|RuntimeException missing){
            com.mojang.logging.LogUtils.getLogger().warn("IA docking clamp unavailable",missing);
            return new Face[0];
        }
    }
    private static float open(float position,float start,float length){
        float x=Math.max(0,Math.min(1,(position-start)/length));return 1-x*x*(3-2*x);
    }
    static void draw(VesselView view,float partial,PoseStack stack,MultiBufferSource buffers,int light){
        if((view.mechanism()&7)==0)return;
        float c=view.coupling(partial);
        boolean active=(view.mechanism()&1024)!=0;
        if(!view.isGear()&&!active)return;
        var out=buffers.getBuffer(RenderType.entityCutoutNoCull(SKIN));
        if(view.isGear()){
            float jaw=.84f*open(c,.48f,.32f),ram=-1.47f*open(c,.08f,.42f);
            float sleeve=-1.04f*open(c,0,.35f),tube=-1.42f*open(c,.72f,.28f);
            int lit=(light&0xffff0000)|Math.max(96,light&0xffff);
            var pose=stack.last();
            for(var face:MESH){
                float x=face.group==3?-jaw:face.group==4?jaw:0;
                float z=switch(face.group){case 1->sleeve;case 2,3,4->ram;case 5->tube;default->0;};

                float u=(face.material%4+.5f)*.25f,v=(face.material/4+.5f)*.25f;
                for(int j=0;j<12;j+=3)VesselRendering.vertex(out,pose,face.xyz[j]+x,face.xyz[j+1],face.xyz[j+2]+z,
                    u,v,face.material==5?LightTexture.FULL_BRIGHT:lit,face.nx,face.ny,face.nz);
            }
        }
        if(active)for(long packed:view.activeCells()){
            BlockPos p=BlockPos.of(packed);
            if(!view.geometry.getBlockState(p).hasBlockEntity())continue;
            for(Direction d:Direction.values()){
                if(!view.geometry.getBlockState(p.relative(d)).isAir())continue;
                stack.pushPose();stack.translate(p.getX(),p.getY(),p.getZ());stack.mulPose(d.getRotation());
                lamp(out,stack.last(),((view.tickCount+partial)%20f)/20f);stack.popPose();
            }
        }
    }
    // Only public machine activity is replicated. No inventory, upgrades or recipe data.
    private static void lamp(VertexConsumer out,PoseStack.Pose pose,float progress){
        float x=-.33f+.58f*progress;
        for(int i=0;i<4;i++)VesselRendering.vertex(out,pose,x+(i<2?0:.08f),.504f,(i==0||i==3)?.32f:.38f,
                .375f,.375f,LightTexture.FULL_BRIGHT,0,1,0);
    }
}
