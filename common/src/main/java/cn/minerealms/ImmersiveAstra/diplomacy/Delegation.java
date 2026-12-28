package cn.minerealms.ImmersiveAstra.diplomacy;

import cn.minerealms.ImmersiveAstra.freight.OrbitalFerry;
import cn.minerealms.ImmersiveAstra.frontier.vehicle.ArmoredVehicles;
import cn.minerealms.ImmersiveAstra.frontier.vehicle.StarPilot;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import static cn.minerealms.ImmersiveAstra.diplomacy.Envoys.*;

/** The vehicle and crew only visualize the active leg. Never persist a second copy of the manifest. */
final class Delegation {
    static final String CREW="ia_delegation";
    private static final Map<MinecraftServer,Map<UUID,Delegation>> active=new HashMap<>();
    private final StarPilot pilot;
    private final OrbitalFerry ferry;
    private final Vec3 pad;
    private final boolean inbound;
    private boolean settled;
    private Delegation(StarPilot pilot, OrbitalFerry ferry, Vec3 pad, boolean inbound) {
        this.pilot=pilot;
        this.ferry=ferry;
        this.pad=pad;
        this.inbound=inbound;
    }

    static void stop(MinecraftServer server) {
        var flights=active.remove(server);
        if (flights!=null) flights.values().forEach(Delegation::close);
    }
    static void clear(MinecraftServer server, UUID owner) {
        var flights=active.get(server);
        if (flights==null) return;
        var flight=flights.remove(owner);
        if (flight!=null) flight.close();
    }
    private void close() {
        if (!settled) pilot.discard();
        ferry.discard();
    }
    private boolean alive() {
        return ferry.isAlive() && pilot.isAlive() && pilot.getVehicle()==ferry;
    }
    static boolean present(ServerPlayer p) {
        var trip=active.getOrDefault(p.server,Map.of()).get(p.getUUID());
        return trip!=null && trip.inbound && trip.alive() && trip.ferry.level()==p.level()
                && trip.ferry.position().distanceToSqr(trip.pad)<.01;
    }

    static boolean settle(ServerPlayer player, CompoundTag port) {
        var trip=active.getOrDefault(player.server,Map.of()).get(player.getUUID());
        if (trip==null || !present(player)) return false;
        var world=player.serverLevel();
        var pos=BlockPos.of(port.getLong("Pos"));
        if (world.getEntitiesOfClass(StarPilot.class,new AABB(pos).inflate(48),
                m -> m.getTags().contains("ia_settled")).size()>=2) return false;
        var pilot=trip.pilot;
        trip.ferry.releasePassengers();
        pilot.moveTo(pos.getX()+.5,pos.getY(),pos.getZ()+.5,0,0);
        pilot.removeTag(CREW);
        pilot.addTag("ia_settled");
        pilot.setInvulnerable(false);
        pilot.setNoAi(false);
        pilot.setPersistenceRequired();
        pilot.restrictTo(pos,16);
        trip.settled=true;
        return true;
    }

    private static Delegation spawn(ServerPlayer owner, CompoundTag data, boolean inbound, int elapsed) {
        var world=owner.serverLevel();
        var pos=BlockPos.of(data.getCompound(inbound ? AWAY : HOME).getLong("Pos"));
        var pad=Vec3.atBottomCenterOf(pos).add(0,.25,0);
        for (var other:active.getOrDefault(owner.server,Map.of()).values())
            if (other.ferry.level()==world && other.pad.distanceToSqr(pad)<25) return null;
        var pilot=ArmoredVehicles.PILOT.get().create(world);
        if (pilot==null) return null;
        pilot.setNoAi(true);
        pilot.setInvulnerable(true);
        pilot.addTag(CREW);
        var ship=new OrbitalFerry(world);
        ship.delegation(pilot.getUUID(),body(data,HOME),body(data,AWAY),2*LEG+CRUISE,inbound);
        var trip=new Delegation(pilot,ship,pad,inbound);
        trip.move(elapsed);
        pilot.setPos(ship.position());
        if (!world.addFreshEntity(ship) || !world.addFreshEntity(pilot) || !pilot.startRiding(ship,true)) {
            trip.close();
            return null;
        }
        return trip;
    }
    private static String body(CompoundTag data, String key) {
        var id=data.getCompound(key).getString("World");
        return id.substring(id.indexOf(':')+1);
    }
    private void move(int elapsed) {
        double f=Math.min(1,Math.max(0,elapsed/(double)LEG));
        double lift=inbound ? 1-f : f;
        ferry.sail(pad.add(0,22*lift*lift,0), (inbound ? LEG+CRUISE : 0)+elapsed);
    }

    static void tick(MinecraftServer server) {
        var clock=server.overworld().getGameTime();
        var flights=active.computeIfAbsent(server,s -> new HashMap<>());
        var players=server.getPlayerList();
        for (var it=flights.entrySet().iterator();it.hasNext();) {
            var entry=it.next();
            var p=players.getPlayer(entry.getKey());
            var trip=entry.getValue();
            if (p==null || !trip.alive() || p.level()!=trip.ferry.level() || !p.isAlive() || p.isSpectator()
                    || p.position().distanceToSqr(trip.pad)>32*32) {
                trip.close();
                it.remove();
            }
        }
        for (var owner:players.getPlayers()) advance(owner, clock);
    }

    static void advance(ServerPlayer owner, long clock) {
        var server=owner.server;
        var ledger=book(server);
        var flights=active.computeIfAbsent(server,s -> new HashMap<>());
        var key=owner.getUUID();
        var data=ledger.find(key);
        if (data==null || data.getInt(PHASE)==IDLE) return;
        int phase=data.getInt(PHASE);
        long due=data.getLong("Due");
        if (clock>=data.getLong("Expires") || phase==VISIT && clock>=due) {
            cancel(owner,ledger.edit(key));
            say(owner,false,"访问超时，任务已关闭。");
            return;
        }
        if (phase==TRANSIT && clock<due || !owner.isAlive() || owner.isSpectator()) return;
        var trip=flights.get(key);
        if (trip==null && clock%10!=0) return;
        boolean inbound=phase!=BOARDING;
        if ((trip==null || clock%10==0 || clock>=due && !inbound)
                && !authorized(owner,data.getCompound(inbound ? AWAY : HOME))) {
            clear(server,key);
            return;
        }
        if (phase==BOARDING && clock>=due && trip==null) {
            ledger.edit(key).putLong("Due",clock+LEG);
            due=clock+LEG;
        }
        int elapsed=phase==TRANSIT ? 0 : (int)Math.min(LEG, Math.max(0,
                clock-due+(phase==VISIT ? VISIT_TIME : LEG)));
        if (trip==null) {
            trip=spawn(owner,data,inbound,elapsed);
            if (trip==null) return;
            flights.put(key,trip);
            if (phase==TRANSIT) {
                ledger.edit(key).putInt(PHASE,VISIT);
                data.putLong("Due",clock+VISIT_TIME);
                say(owner,true,"使团正在降落，请在两分钟内交付铜锭或接纳领航员。");
            }
        }
        if (elapsed<LEG || !present(owner)) trip.move(elapsed);
        if (phase==BOARDING && clock>=due) {
            clear(server,key);
            ledger.edit(key).putInt(PHASE,TRANSIT);
            data.putLong("Due",clock+CRUISE);
        }
    }
}
