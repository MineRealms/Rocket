package cn.minerealms.ImmersiveAstra.environment.industry;

import cn.minerealms.ImmersiveAstra.environment.weather.PlanetWeather;
import cn.minerealms.ImmersiveAstra.station.DirectoryBridge;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;

public final class EnvironmentPanel {
    private EnvironmentPanel() {}
    private static final int WIDTH=11, AREA=WIDTH*WIDTH;
    private static final Set<String> ACTIONS=Set.of("read","report","consent","revoke","room_enable","room_vent","room_exchange",
            "plant_pause","plant_resume","plant_bypass","plant_seal","plant_outlet","plant_unload",
            "bio_seed","bio_orbit","bio_vote","bio_supply","bio_enable","bio_pause","bio_revert","bio_protect","bio_reserve");
    private static final Map<ServerPlayer,Session> SESSIONS=new WeakHashMap<>();
    private record Session(long nonce,long tick,BlockPos at,String dimension,String plant,String room,UUID revision) {}
    private static String target(CompoundTag tag,String key) {
        var t=tag.getCompound(key);
        return t.getString("pos")+"/"+t.getString("mode")+"/"+(t.hasUUID("id")?t.getUUID("id"):"");
    }
    private static boolean targetChanged(ServerPlayer p,String action,Session previous) {
        var probe=new CompoundTag();
        if(action.startsWith("plant_")){
            Abatement.describe(p,probe);
            return !target(probe,"plant").equals(previous.plant);
        }
        if(action.startsWith("room_")){
            RoomClimate.describe(p,probe);
            return !target(probe,"room").equals(previous.room);
        }
        return false;
    }

    static void stop(MinecraftServer server) {
        SESSIONS.keySet().removeIf(p->p.getServer()==server);
    }

    public static int open(ServerPlayer p) {
        var last=SESSIONS.get(p);
        if(last!=null && p.serverLevel().getGameTime()-last.tick<3)return 0;
        send(p,true,null);
        return 1;
    }

    public static void request(ServerPlayer p,String action,long nonce) {
        Session session=SESSIONS.get(p);
        if(session==null || session.nonce!=nonce || !ACTIONS.contains(action))return;
        ServerLevel level=p.serverLevel();
        long elapsed=level.getGameTime()-session.tick;
        if(elapsed<2)return;
        if(elapsed>1200 || !p.isAlive() || !p.level().dimension().location().toString().equals(session.dimension)){
            SESSIONS.remove(p);
            return;
        }
        boolean read=action.equals("read");
        if(read && elapsed<15)return;
        SESSIONS.remove(p);
        Component message=null;
        if(!read) {
            if(p.isSpectator() || !p.blockPosition().equals(session.at) || targetChanged(p,action,session) || action.startsWith("bio_")
                    && Set.of("bio_enable","bio_pause","bio_revert","bio_protect").contains(action) && !p.hasPermissions(2)) {
                message=Component.translatable("ia.eco.retry");
            } else if(action.equals("consent") || action.equals("revoke")) {
                boolean allow=action.equals("consent");
                boolean ok=EcoGrid.of(level).consent(level,session.at,p.getUUID(),session.revision,allow);
                message=Component.translatable(!ok?"ia.eco.retry":allow?"ia.eco.agreed":"ia.eco.revoked");
            } else if(action.equals("report")) Industry.report(p);
            else if(action.startsWith("bio_"))message=Biosphere.action(p,action);
            else if(action.startsWith("plant_"))message=Abatement.action(p,action);
            else message=RoomClimate.action(p,action);
        }
        send(p,false,message);
    }

    private static void send(ServerPlayer p,boolean open,Component message) {
        CompoundTag out=snapshot(p);
        ServerLevel level=p.serverLevel();
        long nonce=UUID.randomUUID().getLeastSignificantBits();
        SESSIONS.put(p,new Session(nonce,level.getGameTime(),p.blockPosition(),level.dimension().location().toString(),
                target(out,"plant"),target(out,"room"),out.hasUUID("agreement")?out.getUUID("agreement"):null));
        out.putLong("nonce",nonce);
        out.putBoolean("EcoPanel",open);
        if(message!=null)out.putString("notice",DirectoryBridge.ecoText(message,level));
        DirectoryBridge.send(p,out);
    }

    public static CompoundTag snapshot(ServerPlayer p) {
        CompoundTag out=new CompoundTag();
        ServerLevel level=p.serverLevel();
        BlockPos at=p.blockPosition();
        out.putString("world",level.dimension().location().toString());
        out.putBoolean("admin",p.hasPermissions(2));
        out.putBoolean("observer",p.isSpectator());
        out.putLong("at",at.asLong());
        out.putInt("wind",EcoGrid.wind(level));
        out.putLong("time",level.getGameTime());
        var forecast=PlanetWeather.forecast(level,at);
        out.putInt("light",forecast.light());
        out.putInt("weather",forecast.intensity());
        out.putInt("eta",forecast.seconds());
        out.putInt("external",Ecology.external(level,at));
        out.putInt("provider",Ecology.provider(level,at));
        out.putBoolean("conflict",Ecology.conflict());
        int[] readings=new int[6];
        byte[] map=new byte[AREA*7];
        Arrays.fill(map,(byte)-1);
        var grid=EcoGrid.of(level);
        long local=EcoGrid.key(level,at);
        for(int i=0;i<6;i++)readings[i]=grid.read(local,i);
        grid.agreement(local,p.getUUID(),out);
        out.putIntArray("readings",readings);
        out.putBoolean("underground",SectionPos.y(local)!=EcoGrid.SURFACE);
        for(int i=0;i<AREA;i++) {
            int x=(at.getX()>>4)+i%WIDTH-WIDTH/2,z=(at.getZ()>>4)+i/WIDTH-WIDTH/2;
            var chunk=level.getChunkSource().getChunkNow(x,z);
            if(chunk==null)continue;
            long top=SectionPos.asLong(x,EcoGrid.SURFACE,z);
            for(int k=0;k<6;k++)map[i+k*AREA]=(byte)grid.read(top,k);
            map[i+6*AREA]=(byte)Math.max(0,Math.min(100,50+(chunk.getHeight(
                    Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,8,8)-at.getY())/2));
        }
        out.putByteArray("map",map);
        for(String key:new String[]{"env_stress","env_service","env_threat","env_relations","env_net","env_reserve"})
            out.putInt(key,Industry.metric(level,at,p.getUUID(),key));
        Abatement.describe(p,out);
        RoomClimate.describe(p,out);
        Biosphere.describe(p,out);
        return out;
    }
}
