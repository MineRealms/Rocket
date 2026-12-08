package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import cn.minerealms.ImmersiveAstra.rocket.MissionPhase;
import cn.minerealms.ImmersiveAstra.rocket.RocketEntity;
import cn.minerealms.ImmersiveAstra.rocket.RocketParts;
import cn.minerealms.ImmersiveAstra.rocket.RocketSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Engine sound travels through air or the crew's vehicle, never across empty vacuum. */
public final class RocketAudio {
    private static final Map<Integer,EngineLoop> LOOPS=new HashMap<>();
    private static final Map<Integer,Integer> PARTS=new HashMap<>();
    private static Level world;
    private static int starts,separations,rcsPulses;
    private RocketAudio(){}
    public static void reload(){LOOPS.values().forEach(EngineLoop::finish);LOOPS.clear();PARTS.clear();HvAudio.reload();}
    static void tick(Minecraft mc){
        if(world!=mc.level||mc.player==null){reload();world=mc.level;}
        if(mc.level==null||mc.player==null)return;
        HvAudio.tick(mc);
        Set<Integer> visible=new HashSet<>();
        for(RocketEntity rocket:mc.level.getEntitiesOfClass(RocketEntity.class,mc.player.getBoundingBox().inflate(320))){
            visible.add(rocket.getId());RocketEffects.tick(rocket);
            boolean crew=mc.player.getVehicle()==rocket;
            var environment=PlanetRegistry.clientEnvironment(mc.level.dimension());
            boolean audible=crew||environment==null||!environment.orbitLike();
            EngineLoop loop=LOOPS.get(rocket.getId());
            boolean burning=rocket.engineThrottle(0)>.01&&rocket.phase()!=MissionPhase.DEBRIS;
            if(loop!=null&&(!burning||!audible||loop.cabin!=crew||loop.isStopped())){loop.finish();LOOPS.remove(rocket.getId());loop=null;}
            if(burning&&audible&&loop==null){
                loop=new EngineLoop(rocket,crew);LOOPS.put(rocket.getId(),loop);mc.getSoundManager().play(loop);starts++;
                if(rocket.phase()==MissionPhase.COUNTDOWN||rocket.telemetry().getInt("PhaseTicks")<8)oneShot(mc,rocket,RocketSounds.IGNITION.get(),crew,.38f,.9f);
            }
            Integer previous=PARTS.put(rocket.getId(),rocket.parts());
            if(previous!=null&&(previous&~rocket.parts())!=0&&rocket.phase()!=MissionPhase.DEBRIS&&audible){oneShot(mc,rocket,RocketSounds.SEPARATION.get(),crew,.45f,1);separations++;}
            if(crew&&rocket.rcsDemand().lengthSqr()>.02&&rocket.tickCount%6==0){oneShot(mc,rocket,RocketSounds.RCS.get(),true,.2f,1);rcsPulses++;}
        }
        LOOPS.entrySet().removeIf(e->{if(visible.contains(e.getKey()))return false;e.getValue().finish();return true;});
        PARTS.keySet().retainAll(visible);
    }
    private static void oneShot(Minecraft mc,RocketEntity rocket,SoundEvent sound,boolean crew,float volume,float pitch){
        if(crew)mc.getSoundManager().play(SimpleSoundInstance.forUI(sound,pitch,volume));
        else mc.level.playLocalSound(rocket.getX(),rocket.getY(),rocket.getZ(),sound,SoundSource.BLOCKS,volume*8,pitch,false);
    }
    public static String status(){return "loops="+LOOPS.size()+", starts="+starts+", separations="+separations+", rcs="+rcsPulses;}
    private static final class EngineLoop extends AbstractTickableSoundInstance {
        private final RocketEntity rocket;
        private final boolean cabin;
        EngineLoop(RocketEntity rocket,boolean cabin){
            super(cabin?RocketSounds.CABIN.get():RocketSounds.BURN.get(),SoundSource.BLOCKS,RandomSource.create());
            this.rocket=rocket;this.cabin=cabin;looping=true;delay=0;relative=cabin;
            attenuation=cabin?Attenuation.NONE:Attenuation.LINEAR;tick();
        }
        void finish(){stop();}
        @Override public void tick(){
            Minecraft mc=Minecraft.getInstance();
            if(rocket.isRemoved()||rocket.level()!=mc.level||rocket.engineThrottle(0)<=.005){stop();return;}
            float throttle=rocket.engineThrottle(0);
            volume=(cabin?.38f:16f)*throttle;
            pitch=(rocket.parts()&RocketParts.S1)!=0?.72f:(rocket.parts()&RocketParts.S2)!=0?.9f:1.08f;
            if(!cabin){
                double nozzle=(rocket.parts()&RocketParts.S1)!=0?-113:(rocket.parts()&RocketParts.S2)!=0?-66.8:(rocket.parts()&RocketParts.S3)!=0?-35.9:-12.4;
                Vec3 p=rocket.renderLocalToWorld(new Vec3(0,nozzle,0).subtract(rocket.renderOffset()),1);x=p.x;y=p.y;z=p.z;
            }else{x=0;y=0;z=0;}
        }
    }
}
