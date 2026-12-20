package cn.minerealms.ImmersiveAstra.expedition;

import cn.minerealms.ImmersiveAstra.belt.salvage.Salvage;
import cn.minerealms.ImmersiveAstra.core.celestial.TransitPlan;
import cn.minerealms.ImmersiveAstra.freight.BeltPort;
import cn.minerealms.ImmersiveAstra.freight.FerryFlight;
import cn.minerealms.ImmersiveAstra.freight.OrbitalFerry;
import cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyardTier;
import cn.minerealms.ImmersiveAstra.shipyard.OrbitalVessels;
import cn.minerealms.ImmersiveAstra.station.StationBerths;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;

import static cn.minerealms.ImmersiveAstra.expedition.Expeditions.*;
import static cn.minerealms.ImmersiveAstra.expedition.ExpeditionPlatform.*;

/**
 * One entry per chartered shuttle in OrbitalVessels. The ledger owns the berth, crew
 * and reserved return charge. Ferry entities are disposable views of that state.
 */
public final class BeltFlights {
    private static final TicketType<UUID> TICKET=TicketType.create("astra_belt_charter",UUID::compareTo,180);
    private static final BlockPos RELAY=new BlockPos(0,124,0);
    private static final String RECOVERY="AstraBeltRecovery";
    private static final int WARM=100;
    private enum Phase { OUT, FIELD, HELM, BACK }
    private record Invite(UUID pilot,long until) {}
    private record Offer(UUID ship,int grade,int price,int reserve) {}
    private record Pin(ServerLevel world,ChunkPos chunk) {}
    private final Map<UUID,Run> runs=new LinkedHashMap<>();
    private final Map<UUID,Run> byCrew=new HashMap<>();
    private final Map<UUID,Invite> invites=new HashMap<>();
    private final Map<UUID,Invite> accepted=new HashMap<>();
    private final Set<UUID> recovering=new HashSet<>();

    private static final class Run {
        final UUID id, captain, ship, station;
        final BlockPos anchor;
        final int grade;
        final Set<Pin> tickets=new HashSet<>();
        UUID passenger;
        Phase phase;
        Vec3 berth, field;
        OrbitalFerry cabin;
        int age, wait, cost;
        boolean inbound, cruise;
        Vec3 velocity=Vec3.ZERO;
        long lastPilot;
        Run(UUID id, UUID captain, UUID passenger, UUID ship, UUID station, BlockPos anchor, int grade) {
            this.id=id;this.captain=captain;this.passenger=passenger;
            this.ship=ship;this.station=station;this.anchor=anchor;this.grade=grade;
        }
        List<UUID> crew(){return passenger==null?List.of(captain):List.of(captain,passenger);}
        boolean flying(){return phase==Phase.OUT||phase==Phase.BACK;}
        boolean onBelt(){return phase==Phase.OUT ? inbound : phase!=Phase.BACK || !inbound;}
        int duration(){return BeltKinematics.duration(grade);}
        void warm(ServerLevel level,BlockPos focus) {
            var chunk=new ChunkPos(focus);
            tickets.add(new Pin(level,chunk));
            level.getChunkSource().addRegionTicket(TICKET,chunk,3,id);
        }
        void release(MinecraftServer server) {
            for(var pin:tickets)pin.world.getChunkSource().removeRegionTicket(TICKET,pin.chunk,3,id);
            tickets.clear();
            StationBerths.get(server).release(station,id);
        }
        void detach() {
            if(cabin!=null){cabin.releasePassengers();cabin.discard();cabin=null;}
        }
        void park(ServerLevel belt) {
            release(belt.getServer());
            phase=Phase.FIELD;
            velocity=Vec3.ZERO;cruise=false;inbound=false;age=wait=0;
            lastPilot=belt.getGameTime();
            OrbitalVessels.changed(belt);
        }
    }

    private static BeltFlights get(MinecraftServer server){return OrbitalVessels.expeditions(server.overworld());}
    private void index(Run r){
        runs.put(r.id,r);
        for(var id:r.crew())byCrew.put(id,r);
    }
    private void finish(MinecraftServer server,Run r,int refund){
        r.detach();r.release(server);
        runs.remove(r.id);
        for(var id:r.crew())byCrew.remove(id,r);
        OrbitalVessels.recoverCharter(server.overworld(),r.ship,refund);
        OrbitalVessels.changed(server.overworld());
    }

    public static boolean holdsBerth(MinecraftServer server,UUID station,UUID flight){
        var r=get(server).runs.get(flight);
        return r!=null && r.flying() && r.station.equals(station);
    }

    public static boolean inTransit(ServerPlayer p){
        var run=get(p.server).byCrew.get(p.getUUID());
        return run!=null&&run.flying();
    }

    /** Only the authorised captain can export a structure. */
    public static int returnGrade(ServerPlayer p){
        var r=get(p.server).byCrew.get(p.getUUID());
        return r!=null && r.captain.equals(p.getUUID()) && p.level().dimension().equals(BELT)
                && r.phase!=Phase.OUT && authorizedPilot(p,r.station,r.anchor) ? r.grade : 0;
    }

    public void write(CompoundTag root) {
        var list=new ListTag();
        for(var r:runs.values()){
            var tag=new CompoundTag();
            tag.putUUID("Id",r.id);tag.putUUID("Captain",r.captain);
            if(r.passenger!=null)tag.putUUID("Guest",r.passenger);
            tag.putUUID("Ship",r.ship);tag.putUUID("Station",r.station);
            tag.putLong("Anchor",r.anchor.asLong());tag.putInt("Drive",r.grade);
            tag.putString("Phase",r.phase.name());tag.putLong("Seen",r.lastPilot);
            tag.putDouble("X",r.field.x);tag.putDouble("Y",r.field.y);tag.putDouble("Z",r.field.z);
            list.add(tag);
        }
        root.put("BeltCharters",list);
    }
    public void read(CompoundTag root) {
        var used=new HashSet<UUID>();
        for(var raw:root.getList("BeltCharters",Tag.TAG_COMPOUND)){
            var tag=(CompoundTag)raw;
            if(!tag.hasUUID("Id")||!tag.hasUUID("Captain")||!tag.hasUUID("Station")||!tag.hasUUID("Ship"))continue;
            var r=new Run(tag.getUUID("Id"),tag.getUUID("Captain"),tag.hasUUID("Guest")?tag.getUUID("Guest"):null,
                    tag.getUUID("Ship"),tag.getUUID("Station"),BlockPos.of(tag.getLong("Anchor")),tag.getInt("Drive"));
            if(r.grade<1||r.grade>5||runs.containsKey(r.id)||r.captain.equals(r.passenger)
                    ||r.crew().stream().anyMatch(byCrew::containsKey)||!used.add(r.ship))continue;
            r.field=new Vec3(tag.getDouble("X"),tag.getDouble("Y"),tag.getDouble("Z"));
            if(!Double.isFinite(r.field.lengthSqr())||r.field.y<8||r.field.y>BeltField.HEIGHT-6
                    ||Math.abs(r.field.x)>29999980||Math.abs(r.field.z)>29999980)r.field=new Vec3(.5,126,78.5);
            r.lastPilot=tag.getLong("Seen");
            try {r.phase=Phase.valueOf(tag.getString("Phase"));}catch(IllegalArgumentException e){r.phase=Phase.OUT;}
            index(r);
            if(r.phase!=Phase.FIELD)recovering.add(r.id);
        }
    }

    static void commands(LiteralArgumentBuilder<CommandSourceStack> root) {
        root.then(Commands.literal("scan").then(Commands.literal("far").executes(c->{
            BeltNavigation.scan(c.getSource().getPlayerOrException(),2048);return 1;}))
                .then(Commands.literal("deep").executes(c->{BeltNavigation.scan(c.getSource().getPlayerOrException(),BeltNavigation.DEEP);return 1;})));
        root.then(Commands.literal("depart").executes(c->{depart(c.getSource().getPlayerOrException());return 1;}));
        root.then(Commands.literal("helm").executes(c->{helm(c.getSource().getPlayerOrException());return 1;}));
        root.then(Commands.literal("rescue").executes(c->{rescue(c.getSource().getPlayerOrException());return 1;}));
        root.then(Commands.literal("invite").then(Commands.argument("guest",EntityArgument.player()).executes(c->{
            var p=c.getSource().getPlayerOrException();
            var guest=EntityArgument.getPlayer(c,"guest");
            var log=get(p.server);
            if(guest!=p && guest.level()==p.level() && guest.distanceToSqr(p)<144
                    && !log.byCrew.containsKey(guest.getUUID()) && !log.byCrew.containsKey(p.getUUID())){
                log.invites.put(guest.getUUID(),new Invite(p.getUUID(),p.server.overworld().getGameTime()+400));
                tell(guest,"invite",p.getName());tell(p,"sent",guest.getName());
                return 1;
            }
            tell(p,"crew");return 0;
        })));
        root.then(Commands.literal("join").executes(c->{
            var p=c.getSource().getPlayerOrException();
            var log=get(p.server);
            var invitation=log.invites.remove(p.getUUID());
            if(invitation!=null && invitation.until>p.server.overworld().getGameTime()){
                var pilot=p.server.getPlayerList().getPlayer(invitation.pilot);
                if(pilot!=null && pilot.level()==p.level() && pilot.distanceToSqr(p)<144) {
                    log.accepted.put(pilot.getUUID(),new Invite(p.getUUID(),invitation.until));
                    tell(pilot,"joined",p.getName());tell(p,"joined",pilot.getName());
                    return 1;
                }
            }
            tell(p,"crew");return 0;
        }));
    }

    private static Offer offer(ServerPlayer p,Home home) {
        var level=p.serverLevel();
        Offer best=null;
        for(var v:OrbitalVessels.inService(level)){
            if(v.hull()!=OrbitalShipyardTier.Hull.SHUTTLE||!v.station().equals(home.id())
                    ||!v.dimension().equals(level.dimension().location()))continue;
            int grade=OrbitalVessels.drive(level,v.id());
            if(grade<1||grade>5)continue;
            int price=TransitPlan.charge(grade,"earth","asteroid_belt",level.getGameTime(),false);
            int reserve=BeltKinematics.reserve(grade);
            if(OrbitalVessels.bank(level,v.id())<price+reserve)continue;
            if(best==null || grade>best.grade || grade==best.grade && v.id().compareTo(best.ship)<0)
                best=new Offer(v.id(),grade,price,reserve);
        }
        return best;
    }
    static Component preview(ServerPlayer p){
        var r=get(p.server).byCrew.get(p.getUUID());
        if(r!=null)return msg("aboard",r.grade,BlockPos.containing(r.field).toShortString());
        var home=station(p);
        var offer=home==null?null:offer(p,home);
        return offer==null?msg("charter"):msg("offer",offer.grade,BeltKinematics.duration(offer.grade)/20,offer.price,offer.reserve);
    }

    private static boolean equipped(ServerPlayer p){
        return p!=null && p.isAlive() && !p.isPassenger() && !p.isSpectator() && !p.isSleeping()
                && !busy(p) && (p.isCreative() || suited(p) && count(p,item("belt_pack"))>0);
    }

    static boolean canReturnFromMenu(ServerPlayer player) {
        var run = get(player.server).byCrew.get(player.getUUID());
        return run != null && run.captain.equals(player.getUUID()) && run.phase == Phase.FIELD
                && player.level().dimension().equals(BELT) && equipped(player)
                && authorizedPilot(player, run.station, run.anchor);
    }

    static boolean canDepart(ServerPlayer player) {
        if (get(player.server).byCrew.containsKey(player.getUUID())) return canReturnFromMenu(player);
        var home = station(player);
        return home != null && authorizedPilot(player, home.id(), home.anchor()) && equipped(player)
                && !Salvage.towing(player) && BeltPort.ready(player.serverLevel(), home.id(), home.anchor())
                && offer(player, home) != null && player.server.getLevel(BELT) != null;
    }

    static boolean canHelm(ServerPlayer player) {
        var run = get(player.server).byCrew.get(player.getUUID());
        return run != null && run.captain.equals(player.getUUID()) && (run.phase == Phase.HELM
                || canReturnFromMenu(player) && player.position().distanceToSqr(run.field) <= 24 * 24);
    }

    static void depart(ServerPlayer p){
        var log=get(p.server);
        var run=log.byCrew.get(p.getUUID());
        if(run!=null){log.returnFlight(p,run);return;}
        var level=p.serverLevel();
        var home=station(p);
        if(home==null || !authorizedPilot(p,home.id(),home.anchor()) || !equipped(p) || (!p.isCreative() && count(p,item("orbital_atlas"))==0)
                || Salvage.towing(p) || !BeltPort.ready(level,home.id(),home.anchor())){tell(p,"charter");return;}
        var offer=offer(p,home);
        if(offer==null){tell(p,"charter");return;}
        var invite=log.accepted.get(p.getUUID());
        var party=new ArrayList<ServerPlayer>();
        party.add(p);
        UUID passenger=null;
        if(invite!=null && invite.until>p.server.overworld().getGameTime()){
            var guest=p.server.getPlayerList().getPlayer(invite.pilot);
            if(!equipped(guest)||guest.level()!=level||p.distanceToSqr(guest)>=144
                    || log.byCrew.containsKey(guest.getUUID()) || !canReturn(guest,home.id(),home.anchor())
                    || Salvage.towing(guest)){tell(p,"crew");return;}
            party.add(guest);passenger=guest.getUUID();
        }
        var belt=p.server.getLevel(BELT);
        var slot=log.slot();
        var berth=BeltPort.stationLane(level,home.anchor(),p.getUUID());
        if(belt==null||slot==null||berth==null){tell(p,"blocked");return;}
        var r=new Run(UUID.randomUUID(),p.getUUID(),passenger,offer.ship,home.id(),home.anchor(),offer.grade);
        r.phase=Phase.OUT;r.berth=berth;r.field=slot;
        var claims=StationBerths.get(p.server);
        if(!claims.reserveShuttle(r.station,r.id,StationBerths.Port.P1)){tell(p,"port");return;}
        int debit=offer.price+offer.reserve;
        if(!OrbitalVessels.charter(level,r.ship,debit)){r.release(p.server);tell(p,"busy");return;}
        log.index(r);
        if(!log.board(r,level,berth,party) || !BeltPort.debit(level,r.station)){
            log.abort(p.server,r,debit);tell(p,"supplies");return;
        }
        log.accepted.remove(p.getUUID());
        for(var rider:party)tell(rider,"castoff",r.duration()/20,offer.price,offer.reserve);
    }

    private Vec3 slot(){
        for(int z:new int[]{76,90,104})for(int x:new int[]{0,14,-14,28,-28,42,-42}){
            var at=new Vec3(x+.5,126,z+.5);
            if(runs.values().stream().noneMatch(r->r.field.distanceToSqr(at)<144))return at;
        }
        return null;
    }

    static boolean intercept(ServerPlayer p,boolean back,boolean emergency) {
        var log=get(p.server);
        var r=log.byCrew.get(p.getUUID());
        if(r!=null) {
            if(emergency)rescue(p);
            else if(back)log.returnFlight(p,r);
            else tell(p,"busy");
            return true;
        }
        if(!emergency && Salvage.towing(p)){tell(p,"detach");return true;}
        return false;
    }
    static double distanceToShuttle(ServerPlayer p) {
        var r=get(p.server).byCrew.get(p.getUUID());
        return r!=null && r.phase==Phase.FIELD ? r.field.distanceTo(p.position()) : Double.POSITIVE_INFINITY;
    }
    static void showAnchor(ServerPlayer p) {
        var r=get(p.server).byCrew.get(p.getUUID());
        if(r!=null)tell(p,"aboard",r.grade,BlockPos.containing(r.field).toShortString());
    }

    private List<ServerPlayer> boardingParty(ServerPlayer p,Run r,boolean returning) {
        if(!r.captain.equals(p.getUUID()) || r.phase!=Phase.FIELD || !p.level().dimension().equals(BELT)
                || !equipped(p) || !authorizedPilot(p,r.station,r.anchor)) {
            tell(p,"captain");return null;
        }
        if(p.position().distanceToSqr(r.field)>24*24){showAnchor(p);tell(p,"approach");return null;}
        if(returning && Salvage.heavy(p) && r.grade<2){tell(p,"heavy");return null;}
        var party=new ArrayList<ServerPlayer>();party.add(p);
        if(r.passenger!=null){
            var guest=p.server.getPlayerList().getPlayer(r.passenger);
            if(guest==null || !guest.isAlive() || guest.level()!=p.level() || !canReturn(guest,r.station,r.anchor)){
                // A lost or deauthorised seat must not strand the captain. Recovery remains available to the guest.
                if(guest!=null && guest.level()==p.level())tell(guest,"crew_rescue");
                byCrew.remove(r.passenger,r);r.passenger=null;
                OrbitalVessels.changed(p.serverLevel());
                return party;
            }
            if(!equipped(guest) || guest.position().distanceToSqr(r.field)>24*24 || Salvage.towing(guest)){
                tell(p,"crew");return null;
            }
            party.add(guest);
        }
        return party;
    }

    private void returnFlight(ServerPlayer p,Run r) {
        var party=boardingParty(p,r,true);
        if(party==null)return;
        var level=p.serverLevel();
        if(home(p.server,r)==null || !beltLane(level,r,r.cabin,party)){
            tell(p,"open_sky");return;
        }
        if(!StationBerths.get(p.server).reserveShuttle(r.station,r.id,StationBerths.Port.P1)){
            tell(p,"port");return;
        }
        if(!Salvage.packTow(p)){r.release(p.server);tell(p,"detach");return;}
        r.detach();
        r.phase=Phase.BACK;
        r.cost=TransitPlan.charge(r.grade,"asteroid_belt","earth",level.getGameTime(),false);
        if(!board(r,level,r.field,party)){abort(p.server,r,0);return;}
        OrbitalVessels.changed(level);
        for(var rider:party)tell(rider,"inbound",r.duration()/20,r.cost);
    }

    static void helm(ServerPlayer p) {
        var log=get(p.server);
        var r=log.byCrew.get(p.getUUID());
        if(r==null || !r.captain.equals(p.getUUID())){tell(p,"captain");return;}
        if(r.phase==Phase.HELM) {
            r.cruise=!r.cruise;tell(p,r.cruise?"driving":"braking");return;
        }
        var party=log.boardingParty(p,r,false);
        if(party==null)return;
        var level=p.serverLevel();
        if(!BeltNavigation.boardingClear(level,r.cabin,localBox(r.field),r.captain,party)){
            tell(p,"clear_local");return;
        }
        r.detach();
        r.phase=Phase.HELM;
        if(!log.board(r,level,r.field,party)){log.abort(p.server,r,0);return;}
        r.cruise=false;
        OrbitalVessels.changed(level);
        for(var rider:party)tell(rider,"controls");
    }

    static boolean cancel(ServerPlayer p) {
        var log=get(p.server);
        var r=log.byCrew.get(p.getUUID());
        if(r==null){
            log.invites.remove(p.getUUID());
            log.accepted.remove(p.getUUID());
            log.accepted.values().removeIf(i->i.pilot.equals(p.getUUID()));
            return false;
        }
        if(r.phase==Phase.HELM){
            if(r.velocity.lengthSqr()>.01){r.cruise=false;tell(p,"braking");return true;}
            log.parkCrew(p.server,r);return true;
        }
        if(r.flying())log.abort(p.server,r,r.phase==Phase.OUT?BeltKinematics.reserve(r.grade):0);
        else tell(p,"leave");
        return true;
    }

    // Emergency evacuation is intentionally cargo-free, even after a station is decommissioned.
    private static void rescue(ServerPlayer p) {
        if(!p.level().dimension().equals(BELT)||p.isPassenger()||!p.isAlive()||p.isSpectator())return;
        var log=get(p.server);
        var r=log.byCrew.get(p.getUUID());
        if(r!=null) {
            if(r.phase!=Phase.FIELD)return;
            if(p.getUUID().equals(r.captain)){
                if(r.passenger!=null) {
                    var guest=p.server.getPlayerList().getPlayer(r.passenger);
                    if(guest!=null)tell(guest,"crew_rescue");
                }
                log.finish(p.server,r,0);
            } else {
                r.passenger=null;
                log.byCrew.remove(p.getUUID());
                OrbitalVessels.changed(p.serverLevel());
            }
        }
        earth(p);
    }

    private static ServerLevel home(MinecraftServer server,Run r) {
        var v=OrbitalVessels.find(server.overworld(),r.ship);
        if(v==null || v.phase()!=OrbitalVessels.Phase.BELT || !v.station().equals(r.station)
                || r.grade!=OrbitalVessels.drive(server.overworld(),r.ship))return null;
        return server.getLevel(dimension(v.dimension().toString()));
    }
    private static boolean beltLane(ServerLevel world,Run r,OrbitalFerry cabin,List<ServerPlayer> party) {
        if(r.field.y<12||r.field.y>BeltField.HEIGHT-17)return false;
        var lane=localBox(r.field).expandTowards(0,BeltField.HEIGHT-14-r.field.y,0);
        return BeltNavigation.boardingClear(world,cabin,lane,r.captain,party);
    }
    private static AABB localBox(Vec3 pos) {
        // Conservative for both 0 and 90 degree yaw.
        return new AABB(pos.x-5.25,pos.y-.65,pos.z-5.25,pos.x+5.25,pos.y+3.1,pos.z+5.25);
    }

    private static void mark(ServerPlayer p,Run r) {
        var tag=new CompoundTag();
        tag.putUUID("Run",r.id);
        tag.putBoolean("Belt",r.phase!=Phase.OUT);
        if(r.phase==Phase.OUT){
            tag.putUUID("Ship",r.ship);tag.putUUID("Station",r.station);
            tag.putLong("Anchor",r.anchor.asLong());
        }
        persisted(p).put(RECOVERY,tag);
    }
    private static void unmark(ServerPlayer p){persisted(p).remove(RECOVERY);}

    private boolean board(Run r,ServerLevel level,Vec3 pos,List<ServerPlayer> party){
        var ferry=new OrbitalFerry(level);
        ferry.expedition(r.captain,r.passenger,r.grade,r.duration(),r.phase==Phase.BACK,r.inbound,r.age);
        if(r.phase==Phase.HELM)ferry.helmThrottle(0);
        ferry.setPos(pos);
        ferry.setOldPosAndRot();
        if(!level.addFreshEntity(ferry))return false;
        r.cabin=ferry;
        for(var rider:party){
            if(!r.inbound)mark(rider,r);
            if(rider.level()!=level || !rider.startRiding(ferry,true))return false;
        }
        ferry.sail(pos,r.age);
        return true;
    }

    static void tick(MinecraftServer server) {
        var log=get(server);
        long now=server.overworld().getGameTime();
        if(now%100==0){
            log.invites.values().removeIf(i->i.until<now);
            log.accepted.values().removeIf(i->i.until<now);
        }
        if(!log.recovering.isEmpty()){
            for(var id:List.copyOf(log.recovering)){
                var r=log.runs.get(id);
                if(r!=null)log.abort(server,r,r.phase==Phase.OUT?BeltKinematics.reserve(r.grade):0);
                log.recovering.remove(id);
            }
        }
        if(now%10==0)for(var p:server.getPlayerList().getPlayers()){
            if(!p.isAlive() || p.isPassenger() || p.isSpectator())continue;
            var data=p.getPersistentData();
            if(!data.contains(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG,Tag.TAG_COMPOUND))continue;
            var marker=persisted(p).getCompound(RECOVERY);
            if(!marker.hasUUID("Run"))continue;
            var r=log.byCrew.get(p.getUUID());
            if(r!=null&&r.phase!=Phase.FIELD)continue;
            if(p.level()==server.overworld()){unmark(p);continue;} // Already respawned or evacuated.
            boolean field=marker.getBoolean("Belt") && r!=null && r.id.equals(marker.getUUID("Run"));
            boolean recovered=field?log.fieldExit(p,r):recoverDeparture(p,marker)||earth(p);
            if(!recovered)continue;
            unmark(p);
            if(field && p.level().dimension().equals(BELT) && r.captain.equals(p.getUUID()))Salvage.unloadTow(p);
        }
        for(var r:List.copyOf(log.runs.values())){
            if(r.phase==Phase.FIELD){if(now%20==0)log.moored(server,r);continue;}
            log.step(server,r);
        }
    }

    private void moored(MinecraftServer server,Run r){
        var belt=server.getLevel(BELT);
        var pilot=server.getPlayerList().getPlayer(r.captain);
        if(belt==null){finish(server,r,0);return;}
        if(pilot!=null && pilot.level()==belt && pilot.isAlive())r.lastPilot=belt.getGameTime();
        else if((pilot!=null && pilot.isAlive() && pilot.level()!=belt)
                || belt.getGameTime()-r.lastPilot>=36000){
            if(r.passenger!=null){
                var guest=server.getPlayerList().getPlayer(r.passenger);
                if(guest!=null && guest.level()==belt)tell(guest,"crew_rescue");
            }
            finish(server,r,0);return;
        }
        if(r.passenger!=null){
            var guest=server.getPlayerList().getPlayer(r.passenger);
            if(guest!=null&&guest.level()!=belt){
                byCrew.remove(r.passenger);r.passenger=null;OrbitalVessels.changed(belt);
            }
        }
        if(r.cabin!=null && r.cabin.isRemoved())r.cabin=null;
        if(!belt.isPositionEntityTicking(BlockPos.containing(r.field)) ||
                belt.players().stream().noneMatch(p->p.position().distanceToSqr(r.field)<160*160)) {
            r.detach();return;
        }
        if(r.cabin==null && BeltNavigation.clear(belt,null,localBox(r.field),r.captain)){
            var car=new OrbitalFerry(belt);
            car.expedition(null,null,r.grade,r.duration(),true,false,0);
            car.helmThrottle(0);
            car.setPos(r.field);car.setOldPosAndRot();
            if(belt.addFreshEntity(car))r.cabin=car;
        }
    }

    private void step(MinecraftServer server,Run r){
        var captain=server.getPlayerList().getPlayer(r.captain);
        var belt=server.getLevel(BELT);
        var base=home(server,r);
        var level=r.onBelt()?belt:base;
        var party=new ArrayList<ServerPlayer>(2);
        boolean valid=level!=null && belt!=null && base!=null && r.cabin!=null && !r.cabin.isRemoved()
                && captain!=null && authorizedPilot(captain,r.station,r.anchor);
        if(valid)for(var id:r.crew()){
            var rider=server.getPlayerList().getPlayer(id);
            if(rider==null || !rider.isAlive() || rider.isSpectator() || rider.level()!=level
                    || rider.getVehicle()!=r.cabin || !canReturn(rider,r.station,r.anchor)){
                valid=false;break;
            }
            party.add(rider);
        }
        if(!valid){abort(server,r,r.phase==Phase.OUT?BeltKinematics.reserve(r.grade):0);return;}
        if(r.phase==Phase.HELM){steer(belt,r,captain);return;}
        var claim=StationBerths.get(server).claim(r.station,StationBerths.Port.P1);
        if(claim==null || !claim.shuttle() || !claim.ship().equals(r.id)){abort(server,r,BeltKinematics.reserve(r.grade));return;}
        boolean back=r.phase==Phase.BACK;
        int duration=r.duration(),half=duration/2;
        var target=back?base:belt;
        var focus=back?r.anchor:BlockPos.containing(r.field);
        if(r.age>=half-WARM && (r.age%40==0 || r.age==half-WARM))r.warm(target,focus);
        if(!r.inbound && r.age+1>=half) {
            if(!target.isPositionEntityTicking(focus)){
                if(++r.wait>400)abort(server,r,BeltKinematics.reserve(r.grade));
                else if(r.wait%40==0)r.warm(target,focus);
                return;
            }
            if(back){
                r.berth=BeltPort.stationLane(base,r.anchor,r.captain);
                if(r.berth==null || !BeltPort.ready(base,r.station,r.anchor) ||
                        !stationExits(base,r,party).keySet().containsAll(r.crew())){
                    abort(server,r,0);return;
                }
            }else if(!beltLane(belt,r,null,List.of())){abort(server,r,BeltKinematics.reserve(r.grade));return;}
            r.age=half;r.inbound=true;
            Vec3 point=trajectory(r);
            r.detach();
            for(var player:party){
                if(back)transitionSite(player);
                if(!move(player,target,point)){abort(server,r,BeltKinematics.reserve(r.grade));return;}
            }
            if(!board(r,target,point,party)){abort(server,r,BeltKinematics.reserve(r.grade));return;}
            OrbitalVessels.changed(target);
        } else {
            var next=trajectory(r,++r.age);
            if(!BeltPort.open(level,r.cabin,r.cabin.position(),next,r.captain)){
                abort(server,r,BeltKinematics.reserve(r.grade));return;
            }
            r.cabin.sail(next,r.age);
        }
        if(r.age>=duration) {
            if(back)land(server,r,party,base);
            else parkCrew(server,r);
        } else if(r.age%20==0){
            for(var passenger:party)passenger.displayClientMessage(msg("eta",(duration-r.age+19)/20),true);
        }
    }

    private static Vec3 trajectory(Run r){return trajectory(r,r.age);}
    private static Vec3 trajectory(Run r,int age) {
        if(!r.onBelt())return FerryFlight.position(r.berth,age,r.duration(),r.inbound);
        int t=r.inbound?r.duration()-age:age;
        return r.field.add(0,(BeltField.HEIGHT-14-r.field.y)*BeltKinematics.rise(t,r.duration()),0);
    }

    private void steer(ServerLevel belt,Run r,ServerPlayer captain) {
        boolean tow=Salvage.towing(captain);
        if(tow && r.grade<2 && Salvage.heavy(captain)){
            r.cruise=false;
            if(belt.getGameTime()%40==0)tell(captain,"heavy");
        }
        double throttle=tow?(r.grade==1?.35:.55):1;
        double top=tow ? BeltKinematics.towSpeed(Salvage.heavy(captain),Salvage.towDistance(captain))
                : BeltKinematics.speed(r.grade);
        boolean drive=top>0 && r.cruise && !captain.isShiftKeyDown();
        double brake=tow?.044:.06;
        Vec3 wanted=drive?captain.getLookAngle().scale(top):Vec3.ZERO;
        Vec3 delta=wanted.subtract(r.velocity);
        double rate=delta.dot(r.velocity)<0?brake:.04*throttle;
        var trial=delta.lengthSqr()<=rate*rate?wanted:r.velocity.add(delta.normalize().scale(rate));
        // Preserve vertical recovery space and a clear emergency exit above void rescue height.
        if(trial.y>0&&r.field.y+BeltKinematics.brakingDistance(trial.y,brake)>BeltField.HEIGHT-17
                ||trial.y<0&&r.field.y-BeltKinematics.brakingDistance(-trial.y,brake)<15)
            trial=new Vec3(trial.x,0,trial.z);
        r.velocity=BeltNavigation.limit(belt,r.cabin,localBox(r.field),trial,brake,r.captain,true);
        r.field=r.field.add(r.velocity);
        r.cabin.setYRot(captain.getYRot());
        double speed=r.velocity.length();
        r.cabin.setXRot((float)(-8*r.velocity.y/Math.max(top,speed+.00001)));
        r.cabin.helmThrottle(drive?speed/top:0);
        r.cabin.sail(r.field,0);
        if(r.velocity.lengthSqr()>0)OrbitalVessels.changed(belt);
        if(belt.getGameTime()%10==0)for(var id:r.crew()){
            var player=belt.getServer().getPlayerList().getPlayer(id);
            if(player!=null)player.displayClientMessage(msg("speed",Math.round(r.velocity.length()*20),
                    Math.round(top*20),BlockPos.containing(r.field).toShortString()),true);
        }
    }

    private void parkCrew(MinecraftServer server,Run r){
        var belt=server.getLevel(BELT);
        r.detach();
        if(belt==null){finish(server,r,0);return;}
        r.park(belt);
        for(var id:r.crew()){
            var p=server.getPlayerList().getPlayer(id);
            if(p==null||!p.isAlive())continue;
            if(fieldExit(p,r))unmark(p);
            showAnchor(p);
            tell(p,"field");
        }
    }

    private static boolean move(ServerPlayer p,ServerLevel world,Vec3 point) {
        if(!p.isAlive()||p.isPassenger())return false;
        p.teleportTo(world,point.x,point.y,point.z,p.getYRot(),p.getXRot());
        if(p.level()!=world||p.position().distanceToSqr(point)>4)return false;
        p.setDeltaMovement(Vec3.ZERO);p.fallDistance=0;p.hurtMarked=true;
        return true;
    }
    private static void loadArea(ServerLevel level,BlockPos pos) {
        for(int x:new int[]{-8,8})for(int z:new int[]{-8,8})level.getChunkAt(pos.offset(x,0,z));
    }
    private static Vec3 fieldSpot(ServerLevel belt,ServerPlayer rider,Run run) {
        for(int radius:new int[]{6,7,9,0})for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}) {
            var at=run.field.add(radius*d[0],0,radius*d[1]);
            if(BeltNavigation.clear(belt,rider,EntityType.PLAYER.getDimensions().makeBoundingBox(at),run.captain))return at;
        }
        return null;
    }
    private boolean fieldExit(ServerPlayer p,Run r) {
        var belt=p.server.getLevel(BELT);
        if(belt!=null) {
            loadArea(belt,BlockPos.containing(r.field));
            var spot=fieldSpot(belt,p,r);
            if(spot!=null && move(p,belt,spot))return true;
            loadArea(belt,RELAY);
            var safe=findLanding(p,belt,RELAY,true,false);
            if(safe!=null&&move(p,belt,Vec3.atBottomCenterOf(safe)))return true;
        }
        return earth(p);
    }
    private static boolean earth(ServerPlayer p) {
        var earth=p.server.overworld();var spawn=earth.getSharedSpawnPos();
        loadArea(earth,spawn);
        var safe=findLanding(p,earth,spawn,false,false);
        var pos=safe==null?spawn:safe;
        if(!move(p,earth,Vec3.atBottomCenterOf(pos)))return false;
        tell(p,"evacuated");
        return true;
    }
    private static boolean recoverDeparture(ServerPlayer p,CompoundTag marker) {
        if(!marker.hasUUID("Ship") || !marker.hasUUID("Station"))return false;
        var vessel=OrbitalVessels.find(p.server.overworld(),marker.getUUID("Ship"));
        var station=marker.getUUID("Station");
        var anchor=BlockPos.of(marker.getLong("Anchor"));
        if(vessel==null || !vessel.station().equals(station) || !canReturn(p,station,anchor))return false;
        var base=p.server.getLevel(dimension(vessel.dimension().toString()));
        if(base==null || p.level()!=base && !p.level().dimension().equals(BELT))return false;
        loadArea(base,anchor);
        if(!BeltPort.ready(base,station,anchor))return false;
        var exit=stationExits(base,station,anchor,p.getUUID(),List.of(p)).get(p.getUUID());
        if(exit==null)return false;
        transitionSite(p);
        return move(p,base,exit);
    }
    private static Map<UUID,Vec3> stationExits(ServerLevel base,Run r,List<ServerPlayer> players) {
        return stationExits(base,r.station,r.anchor,r.captain,players);
    }
    private static Map<UUID,Vec3> stationExits(ServerLevel base,UUID station,BlockPos anchor,UUID pilot,List<ServerPlayer> players) {
        Map<UUID,Vec3> exits=new LinkedHashMap<>();
        for(var rider:players) {
            if(!canReturn(rider,station,anchor))continue;
            exits:
            for(int radius=0;radius<=5;radius++)for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){
                if(Math.max(Math.abs(x),Math.abs(z))!=radius)continue;
                for(int y=-1;y<=3;y++){
                    var feet=anchor.offset(x,y,z);
                    var at=Vec3.atBottomCenterOf(feet);
                    if(exits.values().stream().anyMatch(v->v.distanceToSqr(at)<.99)
                            || !base.hasChunkAt(feet) || !base.getBlockState(feet.below()).isFaceSturdy(base,feet.below(),net.minecraft.core.Direction.UP)
                            || !BeltPort.breathable(base,station,feet))continue;
                    var box=EntityType.PLAYER.getDimensions().makeBoundingBox(at);
                    if(BeltNavigation.clear(base,rider,box,pilot)){
                        exits.put(rider.getUUID(),at);break exits;
                    }
                }
            }
        }
        return exits;
    }
    private void land(MinecraftServer server,Run r,List<ServerPlayer> players,ServerLevel base) {
        if(!BeltPort.ready(base,r.station,r.anchor)){abort(server,r,0);return;}
        var exits=stationExits(base,r,players);
        if(exits.size()!=players.size()){abort(server,r,0);return;}
        r.detach();
        for(var player:players){
            transitionSite(player);
            if(!move(player,base,exits.get(player.getUUID()))){abort(server,r,0);return;}
        }
        int refund=Math.max(0,BeltKinematics.reserve(r.grade)-r.cost);
        finish(server,r,refund);
        for(var player:players){unmark(player);tell(player,"home",refund);}
        Salvage.unloadTow(players.get(0));
    }

    private void abort(MinecraftServer server,Run r,int outboundRefund) {
        r.detach();
        var base=home(server,r);
        var belt=server.getLevel(BELT);
        boolean field=r.phase!=Phase.OUT&&belt!=null;
        if(field)r.park(belt);
        else finish(server,r,outboundRefund);
        for(var id:r.crew()){
            var player=server.getPlayerList().getPlayer(id);
            if(player==null||!player.isAlive()||player.isPassenger())continue;
            var marker=persisted(player).getCompound(RECOVERY);
            if(!marker.hasUUID("Run") || !r.id.equals(marker.getUUID("Run")))continue;
            boolean recovered=false;
            if(field){
                recovered=fieldExit(player,r);
                if(recovered && player.level()==belt && id.equals(r.captain))Salvage.unloadTow(player);
            }else if(base!=null && canReturn(player,r.station,r.anchor)){
                loadArea(base,r.anchor);
                if(BeltPort.ready(base,r.station,r.anchor)){
                    var exit=stationExits(base,r,List.of(player)).get(id);
                    if(exit!=null){transitionSite(player);recovered=move(player,base,exit);}
                }
            }
            if(recovered||earth(player))unmark(player);
            tell(player,"abort");
        }
    }
}
