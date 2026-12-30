package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

/** Round-robin one demand at a time. Only port identities and decisions cross worlds, never items. */
final class PlanetNetwork {
    private PlanetNetwork() {}
    // The flight's 80-tick lease can expire halfway through unloading or a
    // builder's 300-tick obstacle backoff. Only a NEW receipt can extend the
    // loaded depot's entity-ticking window. Polling and reload cannot renew it.
    private static final net.minecraft.server.level.TicketType<net.minecraft.world.level.ChunkPos> UNLOAD =
            net.minecraft.server.level.TicketType.create("bandfolk_unload",
                    Comparator.comparingLong(net.minecraft.world.level.ChunkPos::toLong),1200);

    // A newly arrived crew can outlive the ordinary unloading window while
    // a blocked cell is being refunded. Grant one finite handover per landing.
    private static final int HANDOVER_TICKS=2000;
    private static final net.minecraft.server.level.TicketType<net.minecraft.world.level.ChunkPos> HANDOVER =
            net.minecraft.server.level.TicketType.create("bandfolk_handover",
                    Comparator.comparingLong(net.minecraft.world.level.ChunkPos::toLong),HANDOVER_TICKS);

    static void handover(ServerLevel level,CompoundTag request,long now) {
        var chunk=new net.minecraft.world.level.ChunkPos(PlanetSupply.pos(request.getCompound("Depot")));
        level.getChunkSource().addRegionTicket(HANDOVER,chunk,2,chunk,true);
        request.putLong("UnloadUntil",now+HANDOVER_TICKS);
    }

    static ServerLevel world(ServerLevel context,CompoundTag point) {
        var key=ResourceLocation.tryParse(point.getString("World"));
        return key==null?null:context.getServer().getLevel(ResourceKey.create(Registries.DIMENSION,key));
    }

    static CompoundTag port(ServerLevel level,Band band,CompoundTag r,CompoundTag request) {
        if (level==null) return new CompoundTag();
        request.putUUID("Id",r.getUUID("Id"));
        if (r.hasUUID("Port")) request.putUUID("Port",r.getUUID("Port"));
        return CrewSpace.freight("factoryNetwork",level,PlanetSupply.pos(r.getCompound("Destination")),
                band.commander,CrewOrders.stack(level,r,"Sample"),request);
    }


    static void tick(ServerLevel context,Band band,CompoundTag office,long now) {
        var rows=office.getList("Rules",10);
        for (int i=0;i<rows.size();i++) {
            int index=Math.floorMod(office.getInt("Cursor")+i,rows.size());
            var request=rows.getCompound(index);
            if (!"需求".equals(request.getString("Mode"))) continue;
            office.putInt("Cursor",(index+1)%rows.size());
            balance(context,band,office,request,now);
            break;
        }
    }

    private static void balance(ServerLevel context,Band band,CompoundTag office,CompoundTag request,long now) {
        var depot=request.getCompound("Depot");
        var level=world(context,depot);
        if (level==null) return;
        var receipt=request.getCompound("Receipt");
        var offers=office.getList("Rules",10);
        CompoundTag old=null;
        if (receipt.hasUUID("Sender")) for (var raw:offers) {
            var offer=(CompoundTag)raw;
            if (offer.hasUUID("Port") && receipt.getUUID("Sender").equals(offer.getUUID("Port"))) old=offer;
        }
        boolean enabled=office.getBoolean("Network") && office.getBoolean("Run") && PlanetSupply.allowed(band,request);
        if (old!=null) enabled &= PlanetSupply.allowed(band,old);
        var query=receipt.copy();
        if (old!=null && enabled && !PlanetSupply.hold(level,band)) {
            var warehouse=PlanetSupply.store(level,band,PlanetSupply.pos(depot));
            var sample=CrewOrders.stack(level,request,"Sample");
            if (warehouse!=null && PlanetSupply.missing(level,band,request,sample,warehouse)>0
                    && HandJobs.capacity(warehouse,sample)>0) query.putBoolean("Renew",true);
        }
        var state=port(level,band,request,query);
        if (old!=null) {
            if (!enabled) {
                var stop=receipt.copy();
                stop.putBoolean("StopNew",true);
                state=port(level,band,request,stop);
            }
            if (!state.hasUUID("Port") || state.getBoolean("Occupied")) {
                var town=PlanetSupply.town(office,depot);
                if (town!=null && town.getCompound("Passengers").hasUUID("Demand")
                        && request.getUUID("Id").equals(town.getCompound("Passengers").getUUID("Demand")))
                    ColonyMigration.cancel(world(context,old.getCompound("Depot")),town,"等待货运授权复核");
                old.putBoolean("Hold",true);
                request.putString("Note","等待收货口上线或人工核对航线");
                return;
            }
            ColonyMigration.reconcile(level,band,office,request,old,state,now);
            if (state.getLong("Signed")>request.getLong("Evaluated")) {
                var at=PlanetSupply.pos(depot);
                if (enabled && PlanetSupply.store(level,band,at)!=null) {
                    var chunk=new net.minecraft.world.level.ChunkPos(at);
                    level.getChunkSource().addRegionTicket(UNLOAD,chunk,2,chunk,true);
                    request.putLong("UnloadUntil",Math.max(request.getLong("UnloadUntil"),now+1200));
                }
                request.putLong("Evaluated",state.getLong("Signed"));
                request.putLong("Signed",state.getLong("Signed"));
                request.putLong("ReceivedAt",now);
                request.put("ReceivedFrom",old.getCompound("Depot").copy());
            }
            if (enabled && now<request.getLong("UnloadUntil") && level.hasChunkAt(PlanetSupply.pos(depot)))
                level.resetEmptyTime();
            old.putBoolean("Hold",!enabled || state.getBoolean("Busy"));
            if (state.getBoolean("Busy")) return;
            var town=PlanetSupply.town(office,depot);
            if (enabled && town!=null && town.contains("Passengers")) return;
        }
        if (!state.hasUUID("Port") || state.getBoolean("Occupied")) return;
        var item=CrewOrders.stack(level,request,"Sample");
        var local=PlanetSupply.store(level,band,PlanetSupply.pos(depot));
        int need=enabled && local!=null ? PlanetSupply.missing(level,band,request,item,local) : 0;
        if (old!=null) {
            boolean hold=need<=state.getInt("Available") || HandJobs.capacity(local,item)<1;
            old.putBoolean("Hold",hold);
            if (!enabled || need==0 && now>=request.getLong("Review")) {
                var release=receipt.copy();
                release.putBoolean("Release",true);
                if (port(level,band,request,release).getBoolean("Released")) {
                    old.remove("Freight");
                    old.remove("Hold");
                    request.remove("Receipt");
                    request.putString("Note","航次已结清");
                }
            }
            return;
        }
        if (!enabled || local==null || need<=state.getInt("Available") || HandJobs.capacity(local,item)<1
                || PlanetSupply.hold(level,band)) return;
        int amount=Math.min(128,need-state.getInt("Available"));
        var sorted=new ArrayList<CompoundTag>();
        for (var raw:offers) {
            var offer=(CompoundTag)raw;
            if ("供给".equals(offer.getString("Mode")) && !offer.contains("Freight") && PlanetSupply.allowed(band,offer)
                    && FactoryLine.same(item,CrewOrders.stack(level,offer,"Sample"))) sorted.add(offer);
        }
        sorted.sort(Comparator.comparingInt((CompoundTag o)->o.getInt("Rank")).reversed());
        for (var offer:sorted) {
            var source=offer.getCompound("Depot");
            var from=world(context,source);
            if (from==null || from==level || PlanetSupply.hold(from,band)) continue;
            boolean reverse=false;
            for (var raw:offers) {
                var prior=(CompoundTag)raw;
                if (!prior.contains("ReceivedAt") || now-prior.getLong("ReceivedAt")>=1200) continue;
                if (source.equals(prior.getCompound("Depot")) && depot.equals(prior.getCompound("ReceivedFrom"))
                        && FactoryLine.same(item,CrewOrders.stack(level,prior,"Sample"))) reverse=true;
            }
            if (reverse) continue;
            var stock=PlanetSupply.store(from,band,PlanetSupply.pos(source));
            if (stock==null) continue;
            var probe=new CompoundTag();
            probe.putUUID("Id",request.getUUID("Id"));
            var available=port(from,band,offer,probe);
            if (!available.getBoolean("Sending") || available.getBoolean("Occupied")) continue;
            int usable=Math.max(0,FactoryLine.count(stock,item)-PlanetSupply.keep(from,band,item))+available.getInt("Available");
            if (usable<=0 && !PlanetSupply.base(band,from).contains("机器")) continue;
            var pick=new CompoundTag();
            pick.putUUID("Pick",offer.getUUID("Port"));
            pick.putInt("Amount",amount);
            var linked=port(level,band,request,pick);
            if (!linked.hasUUID("Route")) continue;
            offer.put("Freight",linked.copy());
            request.put("Receipt",linked);
            request.putLong("Evaluated",linked.getLong("Signed"));
            request.putLong("Review",now+240);
            request.putString("Note","已配货船，等待装运");
            return;
        }
        request.putString("Note","等待可用货源、已服役货船和港口，缺 "+amount);
    }
}
