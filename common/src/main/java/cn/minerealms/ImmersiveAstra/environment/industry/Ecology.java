package cn.minerealms.ImmersiveAstra.environment.industry;

import cn.minerealms.ImmersiveAstra.belt.salvage.SalvagePlatform;
import cn.minerealms.ImmersiveAstra.civilization.ThreatPolicy;
import cn.minerealms.ImmersiveAstra.station.DirectoryBridge;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;

/** One ordinary exhaust provider. IIIC's inventory is read-only and never converted into items. */
final class Ecology {
    private static final Set<String> WILDLIFE=Set.of("salt_swarm","mossback","redlight_skimmer",
            "sulfur_glider","proxima_veil_deer","proxima_suncrest","mercury_scree_beetle","crystal_bug",
            "europa_giant_krill","proxima_mushroom_follower","fissure_mite");
    private static Method meter;
    private static Supplier<?> enabled;
    static {
        if(SalvagePlatform.loaded("integratedindustrialcraft")) {
            try {
                enabled=(Supplier<?>)Class.forName("cn.minerealms.iic.pollution.config.PollutionConfigSpec")
                        .getField("ENABLE_POLLUTION").get(null);
                meter=Class.forName("cn.minerealms.iic.api.I3CAPI")
                        .getMethod("getTemporaryPollution",ServerLevel.class,ChunkPos.class);
            }catch(ReflectiveOperationException|RuntimeException|LinkageError ex){disable(ex);}
        }
    }
    private static void disable(Throwable ex) {
        meter=null;
        com.mojang.logging.LogUtils.getLogger().warn("IIIC environment bridge unavailable",ex);
    }
    static boolean iiic() {
        try {return meter!=null && Boolean.TRUE.equals(enabled.get());}
        catch(RuntimeException|LinkageError ex){disable(ex);return false;}
    }
    static double sample(ServerLevel l,BlockPos p) {
        double raw=PollutionBridge.sample(l,p);
        if(raw>=0 || !iiic())return raw;
        try {
            double temporary=((Number)meter.invoke(null,l,new ChunkPos(p))).doubleValue();
            // Scale the reference temporary threshold (200) onto IA's 25-unit input range.
            return Double.isFinite(temporary)?Math.max(0,temporary/8):-1;
        } catch(ReflectiveOperationException|RuntimeException|LinkageError ex){disable(ex);return -1;}
    }
    static int provider(ServerLevel l,BlockPos p) {return PollutionBridge.sample(l,p)>=0?1:iiic()?2:0;}
    static int external(ServerLevel l,BlockPos p) {return (int)Math.min(100,sample(l,p)*4);}
    static boolean conflict(){return iiic() && SalvagePlatform.loaded("pollution");}

    static void tick(ServerLevel level) {
        if(level.players().isEmpty())return;
        boolean patrol=level.getServer().getTickCount()%100==0;
        var visited=new HashSet<Integer>();
        for(var player:level.players()) {
            BlockPos at=player.blockPosition();
            if(!level.hasChunkAt(at))continue;
            long key=EcoGrid.key(level,at);
            EcoGrid grid=EcoGrid.of(level);
            int dust=grid.read(key,0),acid=grid.read(key,2);
            int climate=Biosphere.baseline(level,at);
            if((level.getServer().getTickCount() % 100 == 0 || dust+acid+climate>0)
                    && player.connection!=null) {
                CompoundTag signal=new CompoundTag();
                signal.putBoolean("EcoAir",true);
                signal.putInt("haze",Math.max(dust,acid));
                signal.putInt("baseline",climate);
                signal.putString("world",level.dimension().location().toString());
                DirectoryBridge.send(player,signal);
            }
            if(dust+acid>=30 && !player.isSpectator()) {
                var rng=level.random;
                level.sendParticles(acid>dust?ParticleTypes.SMOKE:ParticleTypes.ASH,at.getX()+rng.nextInt(11)-5,at.getY()+1.3,
                        at.getZ()+rng.nextInt(11)-5,3,1.4,.4,1.4,.01);
            }
            if(!patrol || IndustryData.mode()==IndustrialLoad.Mode.EXPLORATION || player.isSpectator())continue;
            for(Mob mob:level.getEntitiesOfClass(Mob.class,new AABB(at).inflate(32,14,32))) {
                if(visited.size()>=64)break;
                var type=BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType());
                if(!type.getNamespace().equals("immersiveastra") || !WILDLIFE.contains(type.getPath())
                        || !visited.add(mob.getId()) || mob.hasCustomName() || mob.isPersistenceRequired()
                        || mob.isPassenger() || mob.isLeashed() || mob.isNoAi() || mob.getTarget()!=null
                        || ThreatPolicy.protectedMob(mob))continue;
                var here=mob.blockPosition();
                int pressure=burden(level,here);
                if(pressure<35)continue;
                BlockPos best=null;
                for(var dir:net.minecraft.core.Direction.Plane.HORIZONTAL) {
                    var escape=here.relative(dir,12);
                    if(!level.hasChunkAt(escape))continue;
                    int next=burden(level,escape);
                    if(next+5<pressure) {best=escape;pressure=next;}
                }
                if(best!=null)mob.getNavigation().moveTo(best.getX()+.5,best.getY(),best.getZ()+.5,1.08);
            }
        }
    }
    private static int burden(ServerLevel l,BlockPos p) {
        var g=EcoGrid.of(l);
        long cell=EcoGrid.key(l,p);
        return Math.max(Math.max(g.read(cell,0),g.read(cell,2)),Math.max(g.read(cell,3),g.read(cell,4)));
    }
}
