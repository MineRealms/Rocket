package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import cn.minerealms.ImmersiveAstra.belt.salvage.SalvagePlatform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import java.util.*;
import static cn.minerealms.ImmersiveAstra.belt.vessel.VesselLedger.*;

/** No extra tickets. All scheduling, exposure, supply accounting and assistance run on the server. */
public final class BeltWeather {
    private static final long RESERVE=500_000, SHIELD=24_000, REPAIR=48_000;
    private static final Direction[] SIDES=Direction.values();

    private static boolean valid(ServerPlayer p,Ship s){
        return s!=null&&s.paired()&&s.phase==Phase.LIVE&&s.member(p.getUUID())&&p.isAlive()&&!p.isSpectator()
                &&p.server.getPlayerList().getPlayer(p.getUUID())==p;
    }

    private static boolean belt(ServerLevel level,Ship s){
        return level!=null&&level.dimension().equals(Expeditions.BELT)
                &&VesselNavigation.status(s).stage()==VesselNavigation.Stage.FREE;
    }

    private static void notify(HullWeather w,List<ServerPlayer> crew,String key,Object... args){
        w.noticeUntil=w.lastSeen+50;
        var text=Component.translatable("ia.hull."+key,args);
        if(w.hull<30)text.withStyle(net.minecraft.ChatFormatting.RED);
        else if(w.hull<60)text.withStyle(net.minecraft.ChatFormatting.GOLD);
        for(var p:crew)p.displayClientMessage(text,true);
    }

    private static int face(Ship s,Direction d){
        var v=new Vector3f(d.getStepX(),d.getStepY(),d.getStepZ());
        s.body.attitude.transformInverse(v);
        return Direction.getNearest(v.x,v.y,v.z).ordinal();
    }

    private static int supplies(ServerPlayer p,String id,int take){
        var item=BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("immersiveastra",id));
        if(item.isEmpty())return 0;
        int total=0;
        for(ItemStack stack:p.getInventory().items)if(stack.is(item.get()))total+=stack.getCount();
        if(take>0&&total>=take)for(ItemStack stack:p.getInventory().items)if(stack.is(item.get())){
            int amount=Math.min(take,stack.getCount());
            stack.shrink(amount);take-=amount;
            if(take==0)break;
        }
        return total;
    }

    private static boolean repair(ServerPlayer p,Ship s,boolean auto){
        boolean docked=VesselNavigation.locked(s);
        int cost=s.weather.cost(docked);
        if(cost==0||VesselNavigation.engaged(s)||auto&&s.weather.distress())return false;
        if(auto){
            if(s.energy-VesselNavigation.reserve(s)<RESERVE+REPAIR||supplies(p,"repair_drone",0)==0)return false;
        }else if(!docked&&!s.weather.disabled()&&Vessels.aboard(p)==s)return false;
        if(supplies(p,"hull_patch",cost)<cost)return false;
        if(auto)s.energy-=REPAIR;
        s.weather.repair(docked);
        VesselNavigation.clearHullWarning(s);
        s.dirty=true;
        return true;
    }

    private static void begin(ServerLevel level,Ship ship,VesselLedger book){
        var pos=BlockPos.containing(ship.origin);
        int dir=level.random.nextInt(6);
        // All attended ships in this pocket get the same source and start time.
        for(var s:book.ships.values()){
            if(s.phase!=Phase.LIVE||!s.paired()||!s.world.equals(ship.world)||!belt(level,s))continue;
            var w=s.weather;
            if(!w.trained||w.left>0||w.disabled()||s.origin.distanceToSqr(ship.origin)>HullWeather.RADIUS*HullWeather.RADIUS
                    ||s.origin.x*s.origin.x+s.origin.z*s.origin.z<360*360
                    ||s!=ship&&(w.lastSeen==Long.MIN_VALUE||level.getGameTime()-w.lastSeen>20))continue;
            w.begin(pos.getX(),pos.getY(),pos.getZ(),dir);
            s.dirty=true;
        }
    }

    static void tick(ServerLevel inner,ServerLevel outside,Ship s,VesselLedger book){
        if(book.offline||!belt(outside,s))return;
        var crew=attending(inner,outside,s);
        if(!crew.isEmpty()){
            boolean launch=s.weather.wave();
            advance(outside,s,book,crew);
            // Persist the wave reservation even while the ship is moving.
            if(launch&&s.dirty)book.write(s);
        }
    }

    private static List<ServerPlayer> attending(ServerLevel inner,ServerLevel outside,Ship s){
        var crew=new ArrayList<ServerPlayer>();
        for(var p:inner.players())if(s.contains(p.blockPosition())&&valid(p,s))crew.add(p);
        for(var p:outside.players())if(p.distanceToSqr(s.origin)<=24*24&&valid(p,s))crew.add(p);
        return crew;
    }

    static void fly(ServerLevel inner,ServerLevel outside,Ship s,VesselLedger book){
        if(book.offline||!belt(outside,s)||s.weather.disabled()){BeltMeteor.clear(s);return;}
        var crew=attending(inner,outside,s);
        if(crew.isEmpty()){BeltMeteor.clear(s);return;}
        flight(outside,s,crew);
        if(s.meteor==null&&s.dirty)book.write(s);
    }

    static void flight(ServerLevel outside,Ship s,List<ServerPlayer> crew){
        var m=s.meteor;
        if(m==null)return;
        var at=m.advance(outside,s);
        if(at==null)return;
        var w=s.weather;
        if(!m.scrape&&w.aid==1){w.aid=4;s.dirty=true;return;}
        int damage=m.scrape?8:18;
        if(!m.scrape&&w.aid==3&&w.left<=15)damage=5;
        else if(w.shield){
            if(s.energy-VesselNavigation.reserve(s)>=RESERVE+SHIELD){damage/=2;s.energy-=SHIELD;}
            else for(var p:crew)p.sendSystemMessage(Component.translatable("ia.hull.low"));
        }
        int k=face(s,m.source);
        w.impact(k,damage);
        if(w.disabled()){s.halt();s.body.velocity=Vec3.ZERO;s.body.spin.zero();}
        outside.sendParticles(ParticleTypes.CRIT,at.x,at.y,at.z,16,.8,.8,.8,.12);
        if(m.scrape)notify(w,crew,"scrape");
        else notify(w,crew,"impact",SIDES[k].getName(),damage,w.plates[k],w.hull,w.left);
        s.dirty=true;
    }

    static void advance(ServerLevel outside,Ship s,VesselLedger book,List<ServerPlayer> crew){
        var w=s.weather;
        long now=outside.getGameTime();
        if(w.lastSeen==Long.MIN_VALUE||now-w.lastSeen>20)w.resume=5;
        w.lastSeen=now;
        if(w.resume>0){w.resume--;return;}
        if(w.drone&&now%100<20)for(var p:crew)if(p.getUUID().equals(s.owner)&&repair(p,s,true)){
            notify(w,crew,"patched",w.hull);break;
        }
        if(w.disabled()){
            if(w.emergency>0){
                if(w.countDown())BeltMeteor.clear(s);
                s.dirty=true;
            }
            if(w.distress())notify(w,crew,"distress",BlockPos.containing(s.origin).toShortString(),w.cost(false));
            else notify(w,crew,"sos",w.emergency,w.cost(false));
            return;
        }
        if(now%600<20)s.dirty=true;
        if(w.grace>0){w.grace--;return;}
        if(w.left==0){
            if(s.origin.x*s.origin.x+s.origin.z*s.origin.z<360*360)return;
            if(w.wait>0){w.wait--;return;}
            if(!w.trained){
                w.trained=true;w.wait=1200+outside.random.nextInt(901);
                BeltMeteor.launch(outside,s,SIDES[outside.random.nextInt(6)],true);
                s.dirty=true;return;
            }
            begin(outside,s,book);
        }
        Direction d=SIDES[w.direction];
        boolean inside=w.inside(s.origin.x-w.x,s.origin.y-w.y,s.origin.z-w.z);
        if(w.wave()){
            if(w.claimWave()&&inside)BeltMeteor.launch(outside,s,d,false);
            s.dirty=true;
        }else if(w.left%5==0||w.left>45&&w.left<=50)
            notify(w,crew,inside?"alert":"safe",Math.max(0,w.left-45),d.getName(),w.left);
        if(--w.left==0){
            w.wait=1200+outside.random.nextInt(901);w.aid=0;s.dirty=true;
            notify(w,crew,"over",w.hull);
        }
    }

    /** Optional mrarmory bridge. Only a currently crewed craft may spend its own event choice. */
    public static boolean support(ServerPlayer p,String id){
        if(!p.server.isSameThread()||!SalvagePlatform.loaded("mrarmory")||!SalvagePlatform.loaded("gcyr"))return false;
        Ship s=Vessels.aboard(p);
        if(!valid(p,s)||!belt(Vessels.exterior(p.server,s),s)||Vessels.log(p.server).offline)return false;
        var w=s.weather;
        if(w.left<5||w.disabled()||w.aid!=0)return false;
        int option=switch(id){case "sunrise"->1;case "tranquility"->2;case "judgement"->3;default->0;};
        if(option==0)return false;
        w.aid=option;
        if(!Vessels.log(p.server).write(s)){w.aid=0;return false;}
        p.sendSystemMessage(Component.translatable("ia.hull."+id,w.x,w.y,w.z,SIDES[w.direction].getName()));
        return true;
    }

    static int command(ServerPlayer p,Ship s,String op){
        if(!valid(p,s)||Vessels.log(p.server).offline)return 0;
        var w=s.weather;
        switch(op){
            case "shield","drone" -> {
                if(!s.owner.equals(p.getUUID())||w.distress())return 0;
                if(op.equals("shield"))w.shield=!w.shield;else w.drone=!w.drone;
            }
            case "rescue" -> {return VesselRescue.evacuate(p,s)?1:0;}
            case "repair" -> {
                if(!repair(p,s,false)){
                    p.sendSystemMessage(Component.translatable("ia.hull.need",w.cost(VesselNavigation.locked(s))));
                    return 0;
                }
            }
            case "drill" -> {
                if(!p.hasPermissions(2)||!s.owner.equals(p.getUUID())||!belt(Vessels.exterior(p.server,s),s)
                        ||w.left>0||w.disabled())return 0;
                w.trained=true;w.grace=0;
                var pos=BlockPos.containing(s.origin);w.begin(pos.getX(),pos.getY(),pos.getZ(),1);
            }
            case "status" -> {}
            default -> {return 0;}
        }
        if(!op.equals("status")&&!Vessels.log(p.server).write(s))return 0;
        if(w.disabled())p.sendSystemMessage(Component.translatable("ia.hull.help",w.emergency,w.cost(false)));
        p.sendSystemMessage(Component.translatable("ia.hull.status",w.hull,Arrays.toString(w.plates),
                w.shield,w.drone,w.left,s.energy));
        return 1;
    }

    private BeltWeather(){}
}
