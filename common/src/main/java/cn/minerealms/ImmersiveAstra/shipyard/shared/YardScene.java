package cn.minerealms.ImmersiveAstra.shipyard.shared;

import cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyardMachine;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.resources.ResourceLocation;

/** One kinematic model for the Assimp and vanilla vertex backends. Units follow art/shipyard/yard.py. */
public final class YardScene {
    public static final ResourceLocation PALETTE = ResourceLocation.fromNamespaceAndPath("immersiveastra","shipyard/enamel.png");
    public interface Draw { void mesh(String key, PoseStack pose, int light); }
    private YardScene() {}

    public static float paletteU(String material) {
        int index = material.length() >= 3 && material.charAt(0)=='y'
                && Character.isDigit(material.charAt(1)) && Character.isDigit(material.charAt(2))
                ? Integer.parseInt(material.substring(1,3)) : 0;
        return (Math.min(16,index)+.5f)/32f;
    }
    public static boolean luminous(float u) { return u >= 12f/32; }
    private static double ease(double t) {
        t=Math.max(0,Math.min(t,1));
        return t*t*(3-2*t);
    }
    private static void part(Draw draw, PoseStack p, int light, String id, double x, double y, double z) {
        p.pushPose();
        p.translate(x,y,z);
        draw.mesh(id,p,light);
        p.popPose();
    }

    public static void render(OrbitalShipyardMachine machine, PoseStack p, Draw draw, int light, double tick, float partial) {
        var yard=machine.yard();
        var hull=machine.hull();
        boolean moving=machine.isDeparting(), working=machine.isBuilding();
        String ship=hull==null?"":hull.name().toLowerCase(java.util.Locale.ROOT);
        double build=machine.constructionProgress(), depart=moving?Math.min(1,machine.departureProgress()+partial/160.):0;
        double open=hull==null?1:ease((depart-.13)/.15);
        double feed=hull==null?0:ease((build-.65)/.24)*(1-ease(depart/.13));
        double seal=hull==null?0:ease(build/.09)*(1-ease(depart/.25));
        double travel= -6.5+12*ease(build)*(1-ease(depart/.35));
        double radius=switch(ship){case "freighter"->2.81;case "lander"->1.76;case "probe"->1.31;default->1.59;};
        int metal=LightTexture.pack(Math.max(working?11:5,LightTexture.block(light)),LightTexture.sky(light));
        p.pushPose();
        p.translate(0,yard.height()*.5,(yard.length()-1)*.5);
        float size=yard.width()/15f;
        p.scale(size,size,size);
        draw.mesh("ways",p,metal);
        part(draw,p,metal,"bridge",0,0,travel);
        if(working || moving) {
            part(draw,p,metal,"work",0,0,travel);
            if((tick%16)<9)part(draw,p,metal,"warning",0,0,travel);
        }
        for(int side=-1;side<=1;side+=2) {
            p.pushPose();
            if(side<0)p.mulPose(Axis.YP.rotationDegrees(180));
            for(int j=-1;j<=1;j+=2) {
                part(draw,p,metal,"shutter",5.078, -1.32, -7.66*side+j*(.44+.77*seal));
                part(draw,p,metal,"claw",radius+.22+(4.72-radius)*open,0,3*j);
            }
            double nozzle=5.14-(5.14-radius)*feed;
            part(draw,p,metal,"coupler",nozzle,.44,side*1.34);
            p.pushPose();
            p.translate(5.79,.44,side*1.34);
            p.scale((float)(5.65-nozzle),1,1);
            draw.mesh("hose",p,metal);
            p.popPose();
            double wrist=working?.13*Math.sin(tick*.082):0;
            double fold=working?0:1;
            float angle=(float)(.73+.49*fold+wrist);
            p.translate(5.12,.6,travel*side);
            p.mulPose(Axis.ZP.rotation(-angle));
            draw.mesh("upper",p,metal);
            p.translate(-1.84,0,0);
            p.mulPose(Axis.ZP.rotation((float)(angle+.43+wrist+1.34*fold)));
            draw.mesh("wrist",p,metal);
            if(working && ((long)tick%5)<3)part(draw,p,metal,"arc",-2.1,0,0);
            p.popPose();
        }
        if(hull!=null) {
            double burn=Math.max(0,(depart-.29)/.71);
            // Cast off horizontally. Pitch up only when the aft nozzles are clear of the gantry.
            p.translate(0,yard.flightClimb(depart)/size,yard.flightDistance(depart)/size);
            p.mulPose(Axis.XP.rotation((float)yard.flightPitch(depart)));
            vessel(ship,p,draw,metal,build,ease(burn*5),tick);
        }
        p.popPose();
    }

    public static void drive(boolean cargo,int grade,PoseStack p,Draw draw,int light) {
        if(grade<1 || grade>5)return;
        for(int side:new int[]{-1,1}) {
            for(int row=0;row<(cargo?2:1);row++){
                p.pushPose();
                float size=cargo?.42f:.49f;
                p.translate(side*(cargo?1.37:.76),cargo?(row==0?-.59:.68):0,(cargo?-7.51:-6.11)+size*1.75);
                p.scale(size,size,size);
                draw.mesh("drive_"+grade,p,light);
                p.popPose();
            }
        }
    }

    public static void vessel(String ship, PoseStack p, Draw draw, int light, double build, double thrust, double tick) {
        draw.mesh(ship+"_0",p,light);
        if(build>=.31)draw.mesh(ship+"_1",p,light);
        if(build>=.71)draw.mesh(ship+"_2",p,light);
        if(thrust<=0)return;
        switch(ship) {
            case "probe" -> exhaust(draw,p,0,0,-4.65,.87,thrust,tick);
            case "lander" -> exhaust(draw,p,0,0,-3.88,1.22,thrust,tick);
            case "shuttle" -> {
                for(int s=-1;s<=1;s+=2) exhaust(draw,p,.76*s,0,-6.11,.679,thrust,tick);
            }
            case "freighter" -> {
                for(int s=-1;s<=1;s+=2) {
                    exhaust(draw,p,1.37*s,-.59,-7.51,.604,thrust,tick);
                    exhaust(draw,p,1.37*s,.68,-7.51,.604,thrust,tick);
                }
            }
        }
    }
    private static void exhaust(Draw draw,PoseStack p,double x,double y,double z,double r,double thrust,double tick) {
        p.pushPose();
        p.translate(x,y,z-.03);
        p.scale((float)r,(float)r,(float)(thrust*r*(2.1+.15*Math.sin(tick*1.7+x))));
        draw.mesh("plume",p,LightTexture.FULL_BRIGHT);
        p.popPose();
    }
}
