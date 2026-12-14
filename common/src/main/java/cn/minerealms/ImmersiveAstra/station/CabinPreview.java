package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import java.util.*;

/** Orthographic, depth-tested voxel preview. Only redraw the texture when the model or view changes. */
final class CabinPreview {
    private DynamicTexture texture;
    private ResourceLocation image;
    private double[] buffer;
    private int w,h;
    double yaw=-0.65, pitch=0.39;
    private double co,si,cp,sp,scale,ox,oy,oz;
    private final double[][] corners=new double[8][3];
    private static final int[][] FACES={{0,2,6,4},{1,3,7,5},{0,1,5,4},{2,3,7,6},{0,1,3,2},{4,5,7,6}};
    private static final double[] SHADE={.74,.84,.53,1,.90,.68};

    void close(){
        if(image!=null)Minecraft.getInstance().getTextureManager().release(image);
        image=null;texture=null;
    }
    private void project(double x,double y,double z,double[] out){
        double tx=x*co+z*si, tz=z*co-x*si;
        out[0]=w*.5+tx*scale;
        out[1]=h*.5-(y*cp+tz*sp)*scale;
        out[2]=y*sp-tz*cp;
    }
    int[] pin(BlockPos p){
        var a=new double[3];
        project(p.getX()-ox,p.getY()-oy,p.getZ()-oz,a);
        return new int[]{(int)(a[0]/2),(int)(a[1]/2)};
    }
    void update(Map<BlockPos,Integer> cells,int width,int height,boolean ground){
        if(cells.isEmpty())return;
        if(texture==null || w!=2*width || h!=2*height){
            close();w=width*2;h=height*2;
            texture=new DynamicTexture(w,h,false);
            buffer=new double[w*h];
            image=Minecraft.getInstance().getTextureManager().register("ia_cabin",texture);
        }
        co=Math.cos(yaw);si=Math.sin(yaw);cp=Math.cos(pitch);sp=Math.sin(pitch);
        int ax=999,ay=999,az=999,bx=-999,by=-999,bz=-999;
        for(var p:cells.keySet()){
            ax=Math.min(ax,p.getX());ay=Math.min(ay,p.getY());az=Math.min(az,p.getZ());
            bx=Math.max(bx,p.getX());by=Math.max(by,p.getY());bz=Math.max(bz,p.getZ());
        }
        ox=(ax+bx)*.5;oy=(ay+by)*.5;oz=(az+bz)*.5;
        double dx=bx-ax+1,dy=by-ay+1,dz=bz-az+1;
        scale=.88*Math.min(w/(Math.abs(co)*dx+Math.abs(si)*dz),
                h/(cp*dy+Math.abs(sp)*(Math.abs(co)*dz+Math.abs(si)*dx)));
        Arrays.fill(buffer,Double.NEGATIVE_INFINITY);
        var pixels=texture.getPixels();
        pixels.fillRect(0,0,w,h,0);
        for(var e:cells.entrySet()){
            BlockPos p=e.getKey();
            double x=p.getX()-ox,y=p.getY()-oy,z=p.getZ()-oz;
            for(int i=0;i<8;i++)project(x+(i&1)-.5,y+((i>>1)&1)-.5,z+((i>>2)&1)-.5,corners[i]);
            for(int axis=0;axis<3;axis++){
                int base=axis*2;
                int face=base+(corners[1<<axis][2]>corners[0][2]?1:0);
                var indices=FACES[face];
                int rgb=e.getValue();
                double shade=SHADE[face];
                int color=0xff000000 | ((int)((rgb&255)*shade)<<16) | ((int)(((rgb>>8)&255)*shade)<<8)
                        | (int)(((rgb>>16)&255)*shade);
                quad(corners[indices[0]],corners[indices[1]],corners[indices[3]],color,ground);
            }
        }
        texture.upload();
    }
    private void quad(double[] a,double[] b,double[] d,int color,boolean lines){
        double ux=b[0]-a[0],uy=b[1]-a[1],vx=d[0]-a[0],vy=d[1]-a[1];
        double det=ux*vy-uy*vx;
        if(Math.abs(det)<.001)return;
        int x0=Math.max(0,(int)(a[0]+Math.min(0,ux)+Math.min(0,vx)));
        int y0=Math.max(0,(int)(a[1]+Math.min(0,uy)+Math.min(0,vy)));
        int x1=Math.min(w,(int)Math.ceil(a[0]+Math.max(0,ux)+Math.max(0,vx)));
        int y1=Math.min(h,(int)Math.ceil(a[1]+Math.max(0,uy)+Math.max(0,vy)));
        for(int y=y0;y<y1;y++)for(int x=x0;x<x1;x++){
            double u=((x+.5-a[0])*vy-(y+.5-a[1])*vx)/det;
            double v=((y+.5-a[1])*ux-(x+.5-a[0])*uy)/det;
            if(u<0||u>1||v<0||v>1)continue;
            double z=a[2]+u*(b[2]-a[2])+v*(d[2]-a[2]);
            if(z<=buffer[x+y*w])continue;
            buffer[x+y*w]=z;
            boolean edge=lines && Math.min(Math.min(u,1-u),Math.min(v,1-v))*scale<.8;
            texture.getPixels().setPixelRGBA(x,y,edge?0xff432916:color);
        }
    }
    void draw(GuiGraphics g,int x,int y){
        if(image!=null)g.blit(image,x,y,w/2,h/2,0,0,w,h,w,h);
    }
}
