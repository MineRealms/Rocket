package cn.minerealms.ImmersiveAstra.belt.asteroid;

import cn.minerealms.ImmersiveAstra.belt.vessel.Vessels;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import net.minecraftforge.client.event.InputEvent;

/** The server sends subscriptions by distance to the rock's edge. Keep the local anchor in a
 * client chunk even if the rock centre itself is outside vanilla entity tracking distance. */
public final class AsteroidClient {
    private static ClientLevel world;
    private static int next=-100000000;
    private static int last=-100;
    public static void bind(){
        AsteroidPlatform.client=AsteroidClient::receive;
        var events=net.minecraftforge.common.MinecraftForge.EVENT_BUS;
        events.addListener((net.minecraftforge.event.TickEvent.ClientTickEvent e)->{if(e.phase==net.minecraftforge.event.TickEvent.Phase.END)tick();});
        events.addListener((InputEvent.InteractionKeyMappingTriggered e)->{
            var mc=Minecraft.getInstance();
            if(!e.isAttack()||mc.player==null||mc.screen!=null||mc.level==null||mc.level!=world
                ||Asteroids.client.isEmpty()||Asteroids.target(mc.player)==null)return;
            e.setCanceled(true);e.setSwingHand(true);strike(mc);
        });
    }
    private static void strike(Minecraft mc){
        int now=mc.player.tickCount;
        if(now>=last&&now-last<3)return;
        last=now;AsteroidPlatform.strike();
    }
    private static void reset(ClientLevel current){
        if(world==current)return;
        Asteroids.client.clear();world=current;last=-100;
    }
    private static void tick(){
        var mc=Minecraft.getInstance();reset(mc.level);
        if(world==null||mc.player==null||!world.dimension().equals(Expeditions.BELT)||Asteroids.client.isEmpty())return;
        for(var e:Asteroids.client.values()){
            if(e.distanceToSqr(mc.player)>64){
                e.setPos(mc.player.getX(),mc.player.getY(),mc.player.getZ());e.setOldPosAndRot();
            }
        }
        if(mc.screen==null&&!mc.isPaused()&&mc.isWindowActive()&&mc.options.keyAttack.isDown()
            &&Asteroids.target(mc.player)!=null)strike(mc);
    }
    private static void receive(CompoundTag t){
        var mc=Minecraft.getInstance();reset(mc.level);
        if(world==null||mc.player==null||!(world.dimension().equals(Expeditions.BELT)||world.dimension().equals(Vessels.WORLD)))return;
        long key=t.getLong("at");
        var e=Asteroids.client.get(key);
        if(t.getBoolean("remove")||t.contains("r")){
            if(e!=null){Asteroids.client.remove(key);e.discard();}
            if(t.getBoolean("remove"))return;
            if(t.getInt("r")<1||t.getInt("r")>96||t.getInt("type")<0||t.getInt("type")>4)return;
            e=AsteroidPlatform.create(world);e.setId(next--);
            e.bind(AsteroidShape.from(t),mc.player.getX(),mc.player.getY(),mc.player.getZ());
            if(world.dimension().equals(Expeditions.BELT))world.putNonPlayerEntity(e.getId(),e);
            Asteroids.client.put(key,e);
        }else if(e!=null){
            if(t.contains("edits"))e.shape().edits.read(t.getCompound("edits"));
            if(t.contains("cut")){
                var at=BlockPos.of(t.getLong("cut"));var r=e.rock();
                e.shape().edits.cut(at.getX()-r.x(),at.getY()-r.y(),at.getZ()-r.z());
            }
        }
    }
}
