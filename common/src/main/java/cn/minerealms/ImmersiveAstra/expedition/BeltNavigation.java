package cn.minerealms.ImmersiveAstra.expedition;

import cn.minerealms.ImmersiveAstra.belt.life.BeltEncounters;
import cn.minerealms.ImmersiveAstra.belt.ruins.BeltRuins;
import cn.minerealms.ImmersiveAstra.belt.salvage.Salvage;
import cn.minerealms.ImmersiveAstra.freight.OrbitalFerry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;

import static cn.minerealms.ImmersiveAstra.expedition.Expeditions.*;
import static cn.minerealms.ImmersiveAstra.expedition.ExpeditionPlatform.*;

/** Spectral candidates are pure seeded predictions. Only the near field may read loaded blocks. */
final class BeltNavigation {
    private static final int CELL=128;
    static final int DEEP=6144;
    private static final Map<MinecraftServer, Cache> cache=new WeakHashMap<>();
    private static final class Cache {
        final LinkedHashMap<Key,List<BeltField.Rock>> signals=new LinkedHashMap<>(64,.75f,true);
        final Map<ServerPlayer,Long> cooldown=new WeakHashMap<>();
        final Map<ServerPlayer,Pulse> thrust=new WeakHashMap<>();
    }
    // The movement packet sent back by a client does not carry the last authoritative impulse.
    private record Pulse(long tick,net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> world,Vec3 motion) {}
    private record Key(int x,int z,int range) {}
    private record Echo(BeltField.Rock rock,BlockPos entry,double distance) {}

    static void clear(MinecraftServer server) {cache.remove(server);}
    private static Cache of(ServerPlayer p) {return cache.computeIfAbsent(p.server,k->new Cache());}

    private static List<BeltField.Rock> candidates(ServerPlayer p,int range) {
        var data=of(p);
        BlockPos at=p.blockPosition();
        int cx=Math.floorDiv(at.getX(),CELL)*CELL+CELL/2;
        int cz=Math.floorDiv(at.getZ(),CELL)*CELL+CELL/2;
        var rocks=data.signals.computeIfAbsent(new Key(cx,cz,range),
                key->cn.minerealms.ImmersiveAstra.expedition.BeltRegions.nearby(p.serverLevel(),cx,cz,range+CELL/2));
        if(data.signals.size()>128)data.signals.remove(data.signals.keySet().iterator().next());
        return rocks;
    }

    private static double approach(ServerPlayer p,double speed) {
        if(!p.level().dimension().equals(BELT))return speed;
        double nearest=BeltFlights.distanceToShuttle(p);
        for(var rock:candidates(p,32)){
            if(rock.site()==BeltField.NONE)continue;
            double d=p.distanceToSqr(rock.x()+.5,rock.y(),rock.z()+rock.range()+.5);
            if(d<32*32)nearest=Math.min(nearest,Math.sqrt(d));
        }
        return BeltKinematics.approachSpeed(speed,nearest);
    }

    static void scan(ServerPlayer p,int range) {
        if(!p.level().dimension().equals(BELT) || p.isSpectator()
                || !p.isCreative() && count(p,item("orbital_atlas"))==0) { tell(p,"pack");return; }
        if(BeltEncounters.jammed(p))return;
        var level=p.serverLevel();
        var data=of(p);
        long tick=level.getGameTime();
        if(data.cooldown.getOrDefault(p,0L)>tick)return;
        data.cooldown.put(p,tick+(range>1024?80:20));
        BlockPos at=p.blockPosition();
        var candidates=candidates(p,range);
        var echoes=new ArrayList<Echo>();
        double closest=Double.MAX_VALUE;
        BeltField.Rock nearest=null;
        for(var rock:candidates) {
            double dist=at.distSqr(new BlockPos(rock.x(),rock.y(),rock.z()));
            if(dist<closest) {nearest=rock;closest=dist;}
            if(rock.site()==0)continue;
            var entry=new BlockPos(rock.x(),rock.y(),rock.z()+rock.range());
            double d=at.distSqr(entry);
            if(d<=(double)range*range)echoes.add(new Echo(rock,entry,Math.sqrt(d)));
        }
        echoes.sort(Comparator.comparingDouble(Echo::distance));
        int live=0;
        for(var echo:echoes) {
            var r=echo.rock;
            if(BeltRuins.exhausted(level,r))continue;
            var name=msg("site"+r.site());
            if(echo.distance>1024) {
                int bearing=(int)Math.round(Math.toDegrees(Math.atan2(echo.entry.getX()-at.getX(),at.getZ()-echo.entry.getZ())));
                tell(p,"bearing",name,Math.floorMod(bearing,360),Math.round(echo.distance/50)*50);
            } else {
                boolean loaded=level.hasChunkAt(echo.entry);
                tell(p,loaded?"signal":"echo",name,echo.entry.toShortString(),(int)Math.round(echo.distance));
            }
            if(++live==4)break;
        }
        if(live==0) {
            if(range<DEEP)tell(p,"extend",range<2048?2048:DEEP);
            if(nearest!=null)tell(p,"nearest",new BlockPos(nearest.x(),nearest.y(),nearest.z()).toShortString());
            tell(p,"relay");
        }
        BeltFlights.showAnchor(p);
    }

    static void brake(ServerPlayer p) {
        var data=cache.get(p.server);
        if(data!=null)data.thrust.remove(p);
        p.setDeltaMovement(Vec3.ZERO);
        p.hurtMarked=true;
        p.fallDistance=0;
    }

    static void thrust(ServerPlayer p) {
        if(p.getY()<12){brake(p);return;}
        var level=p.serverLevel();
        var data=of(p);
        long now=level.getGameTime();
        var last=data.thrust.get(p);
        if(last!=null && last.world!=level.dimension())last=null;
        if(last!=null && last.tick==now)return;
        var prior=last!=null && now-last.tick==1 ? last.motion : p.getDeltaMovement();
        Vec3 aim=p.getLookAngle();
        boolean towing=Salvage.towing(p);
        int grade=BeltFlights.returnGrade(p);
        double top=towing ? BeltKinematics.towSpeed(Salvage.heavy(p),Salvage.towDistance(p))
                : grade>=2||count(p,item("xenon_drive"))>0?2.2:1.6;
        top=approach(p,top);
        double accel=towing?.06:.12;
        double speed=Math.min(top, Math.max(.26,prior.dot(aim)+accel));
        if(level.dimension().equals(BELT))speed=Math.min(speed,.6+Math.max(0,p.getTicksUsingItem()-5)*accel);
        var intended=aim.scale(speed);
        if(speed>0&&p.onGround()&&intended.y<.08)intended=new Vec3(intended.x,.08,intended.z);
        Vec3 v=limit(level,p,p.getBoundingBox(),intended,.16,p.getUUID(),false);
        data.thrust.put(p,new Pulse(now,level.dimension(),v));
        p.setDeltaMovement(v);
        p.hurtMarked=true;
        p.fallDistance=0;
    }

    static boolean coast(ServerPlayer p) {
        var data=cache.get(p.server);
        if(data==null)return false;
        Pulse pulse=data.thrust.get(p);
        if(pulse==null)return false;
        long dt=p.level().getGameTime()-pulse.tick;
        if(pulse.world!=p.level().dimension()||p.getY()<12||dt>20||dt<0||!suited(p)||count(p,item("belt_pack"))==0) {
            data.thrust.remove(p);return false;
        }
        if(dt>1) {
            var v=pulse.motion;
            if(v.lengthSqr()<.004){brake(p);return false;}
            v=v.normalize().scale(Math.max(0,v.length()-.16));
            v=limit(p.serverLevel(),p,p.getBoundingBox(),v,.16,p.getUUID(),false);
            data.thrust.put(p,new Pulse(pulse.tick,pulse.world,v));
            p.setDeltaMovement(v);
            p.hurtMarked=true;
        }
        p.fallDistance=0;
        return true;
    }

    /** Query only loaded chunks. A sweep usually crosses nothing but empty sections;
     * do not iterate thousands of air states or look up entities once per segment. */
    private static boolean freeBlocks(ServerLevel world,Entity craft,AABB box) {
        var border=world.getWorldBorder();
        if(box.minX<border.getMinX() || box.maxX>border.getMaxX()
                || box.minZ<border.getMinZ() || box.maxZ>border.getMaxZ()
                || box.minY<world.getMinBuildHeight() || box.maxY>=world.getMaxBuildHeight())return false;
        int x0=(int)Math.floor(box.minX-1)>>4, x1=(int)Math.floor(box.maxX+1)>>4;
        int z0=(int)Math.floor(box.minZ-1)>>4, z1=(int)Math.floor(box.maxZ+1)>>4;
        int y0=Math.max(0,world.getSectionIndex((int)Math.floor(box.minY-1)));
        int y1=world.getSectionIndex((int)Math.floor(box.maxY+1));
        boolean empty=true;
        var source=world.getChunkSource();
        for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++){
            var chunk=source.getChunkNow(x,z);
            if(chunk==null)return false;
            if(!empty)continue;
            var sections=chunk.getSections();
            for(int i=y0;i<=y1 && i<sections.length;i++){
                if(!sections[i].hasOnlyAir()){empty=false;break;}
            }
        }
        return !cn.minerealms.ImmersiveAstra.belt.asteroid.Asteroids.intersects(world,box)
                && (empty || !world.getBlockCollisions(craft,box).iterator().hasNext() && !world.containsAnyLiquid(box));
    }

    private static List<Entity> hazards(ServerLevel world,Entity craft,AABB box,UUID captain) {
        return world.getEntities(craft,box,e->!e.isSpectator() && (craft==null||!craft.hasPassenger(e))
                && (e instanceof LivingEntity || e instanceof OrbitalFerry || e.canBeCollidedWith() || e.isPickable())
                && !Salvage.isTowOf(e,captain));
    }

    static boolean clear(ServerLevel world, Entity craft, AABB box, UUID captain) {
        return !cn.minerealms.ImmersiveAstra.belt.salvage.ExternalHulls.blocked(world,box) && freeBlocks(world,craft,box) && hazards(world,craft,box,captain).isEmpty();
    }

    static boolean boardingClear(ServerLevel world, Entity craft, AABB box, UUID captain,List<ServerPlayer> party) {
        return !cn.minerealms.ImmersiveAstra.belt.salvage.ExternalHulls.blocked(world,box) && freeBlocks(world,craft,box) && party.containsAll(hazards(world,craft,box,captain));
    }

    private static boolean passable(ServerLevel world,Entity craft,AABB box,List<Entity> nearby){
        for(var obstacle:nearby)if(obstacle.getBoundingBox().intersects(box))return false;
        return freeBlocks(world,craft,box);
    }

    static Vec3 limit(ServerLevel world,Entity craft,AABB body,Vec3 motion,double brake,UUID pilot,boolean ship) {
        double speed=motion.length();
        if(speed<1e-5)return Vec3.ZERO;
        Vec3 axis=motion.scale(1/speed);
        double look=BeltKinematics.brakingDistance(speed,brake);
        // Narrow sweeps along the actual course avoid querying an entire diagonal cuboid.
        var sweep=body.expandTowards(axis.scale(look));
        if(cn.minerealms.ImmersiveAstra.belt.salvage.ExternalHulls.blocked(world,sweep))return Vec3.ZERO;
        var nearby=hazards(world,craft,sweep,pilot);
        double step=ship?5:2;
        for(double d=0;d<look;d+=step) {
            double n=Math.min(step,look-d);
            var segment=body.move(axis.scale(d)).expandTowards(axis.scale(n));
            if(passable(world,craft,segment,nearby))continue;
            if(d==0) {
                double lo=0,hi=n;
                for(int i=0;i<5;i++){
                    double mid=(lo+hi)*.5;
                    if(passable(world,craft,body.expandTowards(axis.scale(mid)),nearby))lo=mid;else hi=mid;
                }
                d=lo;
            }
            return axis.scale(Math.min(speed,BeltKinematics.limit(d,brake)));
        }
        return motion;
    }
}
