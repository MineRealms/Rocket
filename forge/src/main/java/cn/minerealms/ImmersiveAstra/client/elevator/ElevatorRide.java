package cn.minerealms.ImmersiveAstra.client.elevator;

import cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity;
import cn.minerealms.ImmersiveAstra.rocket.RocketSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

import static cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity.LENGTH;

/** Local instruments follow the real cabin, including its change of world and any stop at the seam. */
final class ElevatorRide {
    private ElevatorRide() {}
    private static Motor motor;
    private static boolean active, heavy, up, travelled, chimed, moving;
    private static double distance, progress, velocity;
    private static int lane, missing, stationary, countdown, seat, riders;
    private static double seconds;
    private static boolean warned, approach;
    private static long ground, orbit;
    private static long handoffUntil;
    private static final double SEAM=LENGTH-64;

    static void tick() {
        var mc=Minecraft.getInstance();
        if(mc.isPaused()) return;
        if (atHandoff() && mc.screen instanceof net.minecraft.client.gui.screens.ReceivingLevelScreen) return;
        if(mc.player==null || mc.level==null || !mc.player.isAlive()) {
            reset();
            return;
        }
        if (!(mc.player.getVehicle() instanceof ElevatorCabinEntity cabin)) {
            // A server sends removal, world change and passenger attachment separately.
            if(active && (++missing>12 || progress>.996 || mc.player.isPassenger())) reset();
            return;
        }
        double d=Math.min(LENGTH,Math.max(0,cabin.distanceUp(cabin.getY())));
        if(!active || heavy!=cabin.heavy() || lane!=cabin.lane()
                || ground!=cabin.datum(true).asLong() || orbit!=cabin.datum(false).asLong()) {
            reset();
            active=true;
            heavy=cabin.heavy();
            lane=cabin.lane();
            ground=cabin.datum(true).asLong();
            orbit=cabin.datum(false).asLong();
            up=d<LENGTH*.5;
            distance=d;
        }
        countdown=cabin.countdown();
        seconds=cabin.duration()>0?cabin.duration()/20.0:heavy?45:25;
        riders=cabin.getPassengers().size();
        seat=cabin.seatIndex(mc.player.getUUID())+1;
        if(countdown>0 && !warned) {
            announce(0);
            warned=true;
        }
        if(!moving && countdown<=0) warned=false;
        // The Forge rider may wait at the controls before starting the drive.
        if(!moving && cabin.moving() && Math.min(d,LENGTH-d)<6) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(RocketSounds.LIFT_LOCK.get(),heavy?.83f:1f,.38f));
        }
        moving=cabin.moving();
        double delta=d-distance;
        if(Math.abs(delta)>.001 && Math.abs(delta)<90) {
            up=delta>0;
            travelled=true;
            stationary=0;
        } else stationary++;
        double maxSpeed=LENGTH*1.5/seconds;
        double measured=Math.min(maxSpeed,Math.abs(delta)*20/(missing+1));
        velocity=stationary>=5 || !cabin.moving()?0:velocity*.68+measured*.32;
        distance=d;
        if(cabin.moving() && Math.abs(distance-SEAM)<36 && stationary<5)
            handoffUntil=net.minecraft.Util.getMillis()+2500L;
        if(Math.abs(distance-SEAM)>54) handoffUntil=0;
        missing=0;
        // Invert the same smoothstep used by both controllers. A stopped drive freezes the ETA.
        double normalized=(up?distance:LENGTH-distance)/LENGTH;
        progress=.5-Math.sin(Math.asin(1-2*normalized)/3);
        if(!moving) {
            travelled=false;
            stopMotor();
        } else if(motor==null || motor.isStopped() || !mc.getSoundManager().isActive(motor)) {
            motor=new Motor();
            mc.getSoundManager().play(motor);
        }
        if(travelled && !approach && (1-progress)*seconds<=3.3 && progress<.98) {
            announce(up?1:2);
            approach=true;
        }
        if(travelled && !chimed && progress>.98 && stationary<5) {
            chimed=true;
            mc.getSoundManager().play(SimpleSoundInstance.forUI(RocketSounds.LIFT_ARRIVAL.get(),1,.4f));
        }
        if(progress<.2) chimed=false;
    }

    static void announce(int id) {
        var mc=Minecraft.getInstance();
        boolean zh=mc.getLanguageManager().getSelected().startsWith("zh");
        var sound=switch(id) {
            case 0 -> zh?RocketSounds.LIFT_ZH_0:RocketSounds.LIFT_EN_0;
            case 1 -> zh?RocketSounds.LIFT_ZH_1:RocketSounds.LIFT_EN_1;
            default -> zh?RocketSounds.LIFT_ZH_2:RocketSounds.LIFT_EN_2;
        };
        mc.getSoundManager().play(SimpleSoundInstance.forUI(sound.get(),1,.64f));
    }

    private static void stopMotor() {
        if(motor!=null) motor.finish();
        motor=null;
    }
    private static void reset() {
        stopMotor();
        active=travelled=chimed=moving=warned=approach=false;
        velocity=progress=0;
        handoffUntil=0;
        missing=stationary=0;
    }

    private static final class Motor extends AbstractTickableSoundInstance {
        Motor() {
            super(RocketSounds.LIFT_TRACTION.get(), SoundSource.BLOCKS, RandomSource.create());
            looping=true;
            relative=true;
            attenuation=Attenuation.NONE;
            tick();
        }
        void finish() { stop(); }
        @Override public void tick() {
            if(!active || Minecraft.getInstance().player==null) { stop(); return; }
            float speed=(float)(velocity*seconds/(1.5*LENGTH));
            volume=.09f+speed*.3f;
            pitch=(heavy?.62f:.78f)+.58f*speed;
        }
    }

    private static boolean atHandoff() {
        return active && handoffUntil>net.minecraft.Util.getMillis();
    }

    // Only replace the paint of a dimension loading screen at the cable joint.
    // Leave vanilla world readiness, timeouts, input, and every other GUI untouched.
    static boolean transition(GuiGraphics g) {
        if(!atHandoff()) return false;
        int w=g.guiWidth(), h=g.guiHeight(), x=w/2, y=h/2;
        int accent=heavy?0xffffbd66:0xff7cead9;
        g.fill(0,0,w,h,0xff091420);
        for (int i=0;i<w;i+=32) g.fill(i,0,i+1,h,0xff11202e);
        int scroll=(int)(net.minecraft.Util.getMillis()/6%30);
        for(int i=-30;i<h+30;i+=30) {
            int row=i+(up?scroll:-scroll);
            g.fill(x-67,row,x-65,row+9,accent);
            g.fill(x+65,row,x+67,row+9,accent);
        }
        g.fill(x-58,0,x+58,h,0xff102435);
        g.fill(x-58,y-19,x+58,y+19,0xff091420);
        var font=Minecraft.getInstance().font;
        g.drawCenteredString(font,"X-60  /  0"+(lane+1),x,y-11,0xffecf3f9);
        g.drawCenteredString(font,Component.translatable("ia.lift.handoff"),x,y+3,accent);
        if(!Minecraft.getInstance().options.hideGui) instrument(g);
        return true;
    }

    static void render(GuiGraphics g) {
        var mc=Minecraft.getInstance();
        if(mc.options.hideGui || mc.player==null || mc.screen!=null || g.guiWidth()<210) return;
        if(active) instrument(g);
        else if(mc.player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.freight.OrbitalFerry ferry) {
            int w=g.guiWidth(), h=g.guiHeight(), cx=w/2, y=h-92;
            if(ferry.helmThrottle()>=0)return; // Local speed/coordinates are supplied by the pilot HUD.
            double t=Math.max(0,Math.min(1,ferry.elapsed()/(double)Math.max(1,ferry.duration())));
            int ship=cx-74+(int)Math.round(148*t*t*(3-2*t));
            g.fill(cx-94,y,cx+94,y+34,0xdf0c1c28);
            g.drawCenteredString(mc.font,Component.translatable("immersiveastra.liftshuttle.cabin"),cx,y+5,0xffd8f4ff);
            g.fill(cx-74,y+23,cx+75,y+24,0xff405f70);
            g.fill(cx-74,y+23,ship,y+24,0xff74e3cb);
            for(int s=-1;s<=1;s+=2) g.fill(cx+s*74-2,y+19,cx+s*74+2,y+28,0xff83bdd4);
            g.fill(ship-4,y+21,ship+5,y+26,0xffe9faff);
            g.fill(ship-2,y+19,ship+1,y+28,0xffabf8e2);
            for(int i=0;i<3;i++) {
                int px=ship-7-(ferry.tickCount/2+4*i)%13;
                g.fill(px,y+23,px+2,y+24,0xff73e7ff);
            }
        }
    }

    private static void instrument(GuiGraphics g) {
        var mc=Minecraft.getInstance();
        boolean arrived=!moving && countdown==0 && progress>.999;
        String phase=countdown>0?"lock":arrived?"arrived":missing>0 || atHandoff()?"handoff":
                !moving && progress<.001?"boarding":stationary>4?"hold":progress<.03?"lock":
                progress<.32?"accel":progress<.68?"cruise":progress<.93?"brake":"dock";
        int left=9, top=Math.max(8,g.guiHeight()-144), width=178;
        int accent=heavy?0xffffbd66:0xff7cead9;
        int ink=0xffeef8ff;
        g.fill(left,top,left+width,top+46,0xd2091420);
        g.fill(left,top,left+2,top+46,accent);
        g.fill(left+3,top+1,left+width-1,top+15,0xb62a4052);
        String code=(heavy?"X-60 UHV":"X-60 UV")+" / 0"+(lane+1);
        g.drawString(mc.font,code,left+8,top+4,ink,false);
        var mode=Component.translatable("ia.lift."+(up?"up":"down")).append("   ")
                .append(Component.translatable("ia.lift."+phase));
        g.drawString(mc.font,mode,left+width-7-mc.font.width(mode),top+4,accent,false);
        String speed=Math.round(velocity)+" m/s";
        String eta=countdown>0?"T−"+((countdown+19)/20)+" s":arrived?"0 s":!moving || stationary>4?"-- s":(int)Math.ceil((1-progress)*seconds)+" s";
        g.drawString(mc.font,speed,left+8,top+20,ink,false);
        g.drawString(mc.font,Math.round(up?LENGTH-distance:distance)+" m",left+68,top+20,ink,false);
        g.drawString(mc.font,eta,left+width-7-mc.font.width(eta),top+20,accent,false);
        g.fill(left,top+46,left+width,top+60,0xe0162736);
        g.drawString(mc.font,Component.translatable("ia.lift.seat",seat,riders,heavy?4:2),left+8,top+48,accent,false);
        int x=left+8, y=top+36;
        g.fill(x,y,x+151,y+3,0xff38505e);
        int filled=(int)Math.round(151*(up?distance:LENGTH-distance)/LENGTH);
        g.fill(x,y,x+filled,y+3,accent);
        for (int i=1;i<10;i++) g.fill(x+15*i,y,x+15*i+1,y+3,0xb6091420);
        g.fill(x+filled-1,y-2,x+filled+1,y+5,ink);
    }
}
