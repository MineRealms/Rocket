package cn.minerealms.ImmersiveAstra.client.elevator;

import cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import java.util.WeakHashMap;

/** All distances are in the same local frame as the exported bogies. */
public final class LiftAnimation {
    private static final ResourceLocation WHITE = ResourceLocation.fromNamespaceAndPath("immersiveastra", "spacecraft/elevator/standard_station/palette/sm_cold_white.png");
    private static final WeakHashMap<ElevatorCabinEntity,Door> DOORS=new WeakHashMap<>();
    private static final class Door {
        float last, opening;
        boolean warned;
    }
    private LiftAnimation() {}
    public static double door(ElevatorCabinEntity car,float partial) {
        Door state=DOORS.computeIfAbsent(car,key->new Door());
        float now=car.tickCount+partial;
        float step=Math.min(1,Math.max(0,now-state.last)/14);
        int delay=car.countdown();
        if (state.last==0 && !car.moving()) state.opening=1;
        if(car.moving()) state.opening=0;
        else if(delay>0) state.opening=Math.min(state.opening,Math.min(1,Math.max(0,(delay-partial)/16f)));
        else state.opening=Math.min(1,state.opening+step);
        state.last=now;
        var mc=Minecraft.getInstance();
        if(delay>0 && !state.warned && mc.player!=null && mc.player.getVehicle()!=car && mc.player.distanceToSqr(car)<24*24) {
            state.warned=true;
            ElevatorRide.announce(0);
        }
        if(delay==0) state.warned=false;
        return slide(car.heavy(),state.opening);
    }
    public static double slide(boolean heavy,double t) {
        return (heavy?3.04:1.16)*t*t*(3-2*t);
    }

    /** Repeating traction bands, moving toward the active carriage. No world changes or shader state. */
    public static void rail(PoseStack pose, MultiBufferSource buffers, boolean heavy,double time,double height) {
        // Heavy guide rail blocks already provide their own emissive strips.
        if(heavy) return;
        var v=buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        double y= ((time*.20)%16+16)%16;
        for(int i=0;i<2;i++,y+=16) {
            if(y+1.5>height) continue;
            for(int side=-1;side<=1;side+=2) {
                for(int col=-2;col<=2;col++) {
                    float x=col*6;
                    float z=side*4.94f;
                    LiftGlow.panel(pose,v,x,(float)y,z,.125f,1.15f,0xff67e5e6);
                    LiftGlow.panel(pose,v,x,(float)y+1.28f,z,.125f,.13f,0xfff2fbef);
                }
            }
        }
    }
    public static void lights(PoseStack pose,MultiBufferSource buffers,boolean heavy,boolean cargo,double opening,float time) {
        var v=buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        int color=opening>.1?0xff59f8bb:cargo?0xffffb446:0xff81d9ff;
        float width=heavy?3.0f:1.65f;
        {
            float z=(heavy?9.03f:2.52f), y=heavy?7.16f:3.42f;
            for(int i=0;i<9;i++) {
                boolean active=opening>.1 || i==(int)(time/3)%9;
                LiftGlow.panel(pose,v,(i-4)*width*.208f,y,z,width*.15f,heavy?.14f:.09f,active?color:0xff355067);
            }
        }
    }
}
