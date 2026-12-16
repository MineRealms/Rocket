package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.hv.*;
import cn.minerealms.ImmersiveAstra.hv.gt.*;
import cn.minerealms.ImmersiveAstra.station.*;
import com.google.gson.*;
import com.mojang.authlib.GameProfile;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.*;
import com.gregtechceu.gtceu.common.machine.multiblock.part.*;
import net.minecraft.commands.Commands;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.registries.ForgeRegistries;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Opt-in business verification using manufactured hardware inputs and a fake pilot. */
public final class LunarVerification extends SavedData {
    private static final UUID OWNER=UUID.nameUUIDFromBytes("astra-lunar-server-fixture".getBytes(StandardCharsets.US_ASCII));
    private static final UUID OTHER=UUID.nameUUIDFromBytes("astra-lunar-other-owner".getBytes(StandardCharsets.US_ASCII));
    private static final BlockPos[] PADS={new BlockPos(0,81,80),new BlockPos(64,81,80)};
    private String result="RUNNING",stage="NOT_STARTED";
    private boolean built;
    private long stageTicks;
    private UUID station,deliveryMission,uncrewedMission,crewMission,partialMission;
    private double initialPropellant;
    private final JsonArray checks=new JsonArray();
    private transient FakePlayer pilot;
    private boolean sawTurnJets, sawApproachJets, sawSoftCapture, sawStationApproach;
    private UUID rendezvousCarrier;
    private static boolean enabled(){return Boolean.getBoolean("astra.lunar.fixture");}
    private static boolean constructionOnly(){return Boolean.getBoolean("astra.lunar.fixtureConstructionOnly");}
    private static boolean carrierOnly(){return Boolean.getBoolean("astra.lunar.fixtureCarrierOnly");}
    private static LunarVerification get(MinecraftServer server){return server.overworld().getDataStorage().computeIfAbsent(LunarVerification::load,LunarVerification::new,"immersiveastra_lunar_verification");}
    public static int flightSteps(HvRocketEntity rocket){
        if(enabled()&&!rocket.isDebris()&&OWNER.equals(rocket.owner())&&rocket.level() instanceof ServerLevel level&&get(level.getServer()).result.equals("RUNNING"))return 20;
        return HvVerification.flightSteps(rocket);
    }
    private static void require(MinecraftServer server){if(!enabled()||!server.isDedicatedServer())throw new IllegalStateException("Requires dedicated server -Dastra.lunar.fixture=true");}
    private void check(String name,boolean passed,Object detail){JsonObject c=new JsonObject();c.addProperty("name",name);c.addProperty("passed",passed);c.add("detail",new Gson().toJsonTree(detail));checks.add(c);setDirty();if(!passed)throw new IllegalStateException(name+": "+detail);}
    private void next(String value){stage=value;stageTicks=0;setDirty();}
    private HvGroundMachine pad(MinecraftServer server,int index){return MetaMachine.getMachine(server.overworld(),PADS[index]) instanceof HvGroundMachine m?m:null;}
    private FakePlayer pilot(ServerLevel level){if(pilot==null)pilot=FakePlayerFactory.get(level,new GameProfile(OWNER,"AstraLunarFixture"));return pilot;}
    private HvRocketEntity restoredCrew(MinecraftServer server){
        if (rendezvousCarrier != null) {
            var level = server.getLevel(StationService.host(server));
            return level != null && level.getEntity(rendezvousCarrier) instanceof HvRocketEntity craft ? craft : null;
        }
        var mission=crewMission==null?null:HvProgramData.get(server).mission(crewMission);
        if(mission==null)return null;
        for(ServerLevel level:server.getAllLevels())if(level.getEntity(mission.entity) instanceof HvRocketEntity craft&&crewMission.equals(craft.missionId()))return craft;
        return null;
    }
    private HvRocketEntity deliveredCraft(MinecraftServer server){
        var s=station==null?null:StationData.get(server).station(station);
        if(s==null||s.delivery==null)return null;
        for(ServerLevel level:server.getAllLevels())if(level.getEntity(s.delivery) instanceof HvRocketEntity craft
                &&OWNER.equals(craft.owner())&&station.equals(craft.stationId()))return craft;
        return null;
    }
    private void resume(MinecraftServer server){
        require(server);if(!result.equals("RUNNING")||!stage.equals("MOON_CHECKPOINT"))throw new IllegalStateException("No lunar checkpoint pending");
        next("RESUMING");
    }
    private void resumeTick(MinecraftServer server){
        var mission=HvProgramData.get(server).mission(crewMission);
        var s=StationData.get(server).station(station);
        if(mission==null||s==null)throw new IllegalStateException("Missing saved lunar mission/station");
        var level=server.getLevel(mission.dimension);
        if(level==null||!Double.isFinite(mission.x+mission.y+mission.z))throw new IllegalStateException("Invalid saved crew location");
        int cx=BlockPos.containing(mission.x,mission.y,mission.z).getX()>>4,cz=BlockPos.containing(mission.x,mission.y,mission.z).getZ()>>4;
        // Tickets request loading; entity deserialization can finish on a later server tick.
        if(stageTicks==1)for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)level.setChunkForced(cx+x,cz+z,true);
        var craft=restoredCrew(server);
        if(craft==null){if(stageTicks>=600)throw new IllegalStateException("Timeout RESUMING: crew entity "+mission.entity+" at "+mission.dimension.location()+" chunk "+cx+","+cz);return;}
        check("restored crew authoritative ownership",OWNER.equals(craft.owner())&&station.equals(craft.stationId())&&craft.docked()&&s.orbiting("moon"),crewMission);
        check("saved mission retains reserved berth",station.equals(mission.station)&&mission.purpose==HvMissionPurpose.CREW
                &&StationService.hasCrewFlight(server,station,null),mission.phase);
        craft.keepTickets();mount(pilot((ServerLevel)craft.level()),craft);
        check("restart fake pilot explicitly remounted",craft.getFirstPassenger()==pilot&&OWNER.equals(pilot.getUUID()),"FakePlayer recreated; no real client persistence claim");
        next("DEPLOY_LANDER");
    }
    private void fail(Exception error){
        if (pilot!=null && pilot.isPassenger()) SpaceTransit.authorized(pilot::stopRiding);
        result="FAIL";JsonObject c=new JsonObject();c.addProperty("name","exception");c.addProperty("passed",false);c.addProperty("detail",stage+": "+error);checks.add(c);setDirty();
        com.mojang.logging.LogUtils.getLogger().error("Lunar verification failed at "+stage,error);
    }
    private void rendezvousFixture(MinecraftServer server) {
        require(server);
        if (built) throw new IllegalStateException("Fresh isolated world required");
        var host = server.getLevel(StationService.host(server));
        if (host == null || StationService.moon(server) == null) throw new IllegalStateException("Missing GCYR dimensions");
        var data = StationData.get(server);
        var room = data.reserve(OWNER, "Lunar rendezvous verification");
        if (room == null) throw new IllegalStateException("No free fixture berth");
        station = room.id;
        var program = HvProgramData.get(server);
        program.progress(OWNER).crewProof = UUID.randomUUID();
        program.setDirty();
        for (var cell : StationTemplate.cells(room)) {
            var pos = room.anchor().offset(cell.local());
            host.getChunkAt(pos);
            host.setBlockAndUpdate(pos, cell.state());
            var machine = MetaMachine.getMachine(host, pos);
            if (machine != null) machine.setFrontFacing(Direction.NORTH);
        }
        room.cursor = StationTemplate.cells(room).size();
        room.status = StationData.Status.READY;
        room.body = room.destination = "moon";
        room.energy = 5_000_000; room.oxygen = 3_600; room.absorber = 3_600;
        room.fuel = 12_000; room.oxidizer = 21_600;
        StationService.keep(server, room, true);
        var ship = HvEntities.ROCKET.get().create(host);
        if (ship == null) throw new IllegalStateException("No C20 entity");
        ship.initialize(HvVehicle.C20, OWNER, PADS[0], Vec3.atBottomCenterOf(PADS[0]), 180);
        var flight = new HvFlightComputer(HvVehicle.C20);
        flight.begin();
        for (int i = 0; i < 20_000 && !flight.terminal() && flight.phase()!=HvFlightComputer.Phase.ORBIT; i++) flight.step(.05);
        if (flight.phase()!=HvFlightComputer.Phase.ORBIT) throw new IllegalStateException("Fixture could not seed orbit");
        var nbt = ship.saveWithoutId(new CompoundTag());
        nbt.putUUID("Station", room.id);
        nbt.putInt("Docking", 3);
        nbt.putBoolean("CollarBerth", true);
        nbt.putString("MissionPurpose", "CREW");
        nbt.putString("Flight", new Gson().toJson(flight.snapshot()));
        ship.load(nbt);
        var face = HvMeshData.hardpoint(HvVehicle.C20,"c20","hatch_center")
                .add(.25, -HvVehicle.C20.payloadOrigin, 0);
        ship.setPos(StationTemplate.crewMatingFace(room).subtract(DockingPose.rotate(ship.visualRotation(),face)));
        host.getChunkAt(ship.blockPosition());
        if (!host.addFreshEntity(ship)) throw new IllegalStateException("C20 seed rejected");
        room.dock(ship.getUUID(), flight.totalMass());
        data.setDirty();
        rendezvousCarrier=ship.getUUID();
        built=true;
        check("fixture seeded an assembled station and an already orbiting C20",ship.sealsStationCollar(room)
                && StationTemplate.matches(host,room),ship.position());
        check("docked C20 can open the pressurized station collar",StationTemplate.openCrewCollar(host,room,true),room.anchor());
        check("coupled station collar remains pressurized",
                cn.minerealms.ImmersiveAstra.station.airlock.StationPressure.leaks(host,room).isEmpty(),room.anchor());
        check("station collar reseals",StationTemplate.openCrewCollar(host,room,false),room.anchor());
        var actor=pilot(host);
        mount(actor,ship);
        check("release restraints at the station collar",ship.crewAction(actor,2),ship.state());
        next("CHECK_STATION_EGRESS");
    }

    private void fixture(MinecraftServer server){
        require(server);if(built)return;ServerLevel level=server.overworld();HvLayout layout=HvLayout.pad(HvVehicle.C20);
        for(BlockPos site:PADS){
            for(int x=-4;x<layout.width()+4;x++)for(int z=-4;z<layout.depth()+4;z++){
                BlockPos floor=site.offset(x-layout.controllerX(),-2,z-layout.controllerZ());level.getChunk(floor);level.setChunkForced(floor.getX()>>4,floor.getZ()>>4,true);level.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
                for(int y=1;y<65;y++)level.setBlockAndUpdate(floor.above(y),Blocks.AIR.defaultBlockState());
            }
            for(var c:layout.cells()){
                var block=switch(c.symbol()){case 'S'->HvMachines.LP2.getBlock();case 'C','H'->GTBlocks.CASING_STEEL_SOLID.get();case 'I'->GTMachines.ITEM_IMPORT_BUS[GTValues.HV].getBlock();case 'O'->GTMachines.ITEM_EXPORT_BUS[GTValues.HV].getBlock();case 'F'->GTMachines.FLUID_IMPORT_HATCH[GTValues.HV].getBlock();case 'E'->GTMachines.ENERGY_INPUT_HATCH[GTValues.HV].getBlock();default->Blocks.AIR;};
                BlockPos pos=site.offset(c.x()-layout.controllerX(),c.y()-1,c.z()-layout.controllerZ());level.setBlockAndUpdate(pos,block.defaultBlockState());var m=MetaMachine.getMachine(level,pos);if(m!=null)m.setFrontFacing(Direction.NORTH);
            }
            ((HvGroundMachine)MetaMachine.getMachine(level,site)).checkPatternWithLock();
        }
        built=true;next("FIXTURE_READY");
    }
    private static void insert(HvGroundMachine pad,Item item){var left=pad.input().getInventory().insertItemInternal(0,new ItemStack(item),false);if(!left.isEmpty())throw new IllegalStateException("Pad input full");}
    private static int fill(FluidHatchPartMachine hatch,String id,int amount){var fluid=ForgeRegistries.FLUIDS.getValue(ResourceLocation.parse(id));if(fluid==null)throw new IllegalStateException("Missing fixture fluid "+id);return hatch.tank.fill(new FluidStack(fluid,amount),IFluidHandler.FluidAction.EXECUTE);}
    private static void supplyPad(HvGroundMachine pad) {
        var energy=pad.energy();
        var fuel=pad.fluid(0);
        var oxygen=pad.fluid(1);
        if (energy==null || fuel==null || oxygen==null) return; // GT part abilities may arrive after controller deserialization.
        energy.energyContainer.addEnergy(100000);
        fill(fuel,"gtceu:light_fuel",2000);
        fill(oxygen,"gtceu:liquid_oxygen",4000);
    }
    private void mount(FakePlayer actor,net.minecraft.world.entity.Entity craft){SpaceTransit.authorized(actor::stopRiding);actor.teleportTo((ServerLevel)craft.level(),craft.getX(),craft.getY(),craft.getZ(),0,0);check("pilot mounts "+stage,actor.startRiding(craft,true),craft.getUUID());}
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END||!enabled())return;var self=get(event.getServer());if(!self.result.equals("RUNNING")||!self.built||Set.of("NOT_STARTED","FIXTURE_READY","MOON_CHECKPOINT").contains(self.stage))return;
        StationService.verificationSteps=20;
        try{self.advance(event.getServer());}catch(Exception e){self.fail(e);}
    }
    private void advance(MinecraftServer server){
        if(++stageTicks>24000)throw new IllegalStateException("Timeout "+stage);
        if(stage.equals("RESUMING")){resumeTick(server);return;}
        var data=StationData.get(server);var s=station==null?null:data.station(station);var host=server.getLevel(StationService.host(server));var a=pad(server,0);var b=pad(server,1);
        for(int i=0;i<2;i++)if(pad(server,i)!=null&&pad(server,i).isFormed())supplyPad(pad(server,i));
        if(s!=null&&host!=null)for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){int cx=(s.anchor().getX()>>4)+x,cz=(s.anchor().getZ()>>4)+z;host.getChunk(cx,cz);host.setChunkForced(cx,cz,true);}
        switch(stage){
            case "FORMING": {
                if(stageTicks<60)return;check("LP2 delivery GT formed",a.isFormed(),a.status());check("LP2 crew GT formed",b.isFormed(),b.status());
                var hv=HvProgramData.get(server);hv.certifyGround(OWNER);hv.certifyVacuum(OWNER);hv.progress(OWNER).guidance=true;hv.progress(OWNER).orbital=true;hv.setDirty();
                check("fixture inputs disclosed",true,constructionOnly()
                        ?"Seeded qualifications, C20 kits for the construction shipments, exact S0 BOM, and vehicle resources."
                        :"Seeded ground, guidance, orbital and vacuum qualifications, C20 kits for all flights, exact S0 BOM, transfer stage, lander, fuel, oxygen and energy. FakePlayer covers server interactions; client and ore-chain progression require separate verification.");
                check("reserve from LP2",a.action("new_station",OWNER),a.status());s=data.owned(OWNER).get(0);station=s.id;
                check("unready crew target rejected",!b.action("next_station",OWNER),b.status());
                insert(a,LunarContent.C20_KIT.get());check("delivery assembled",a.action("assemble",OWNER),a.status());check("nonowner load rejected",!a.action("load",OTHER),a.status());
                check("bad target rejected",!a.craft().configureStation(OWNER,UUID.randomUUID(),true),"unknown UUID");check("delivery loading begins",a.action("load",OWNER),a.status());next("DELIVERY_LOADING");break;
            }
            case "DELIVERY_LOADING": {
                if(a.craft()==null||!a.craft().loaded())return;
                var delivered=new ItemStackHandler(64);delivered.deserializeNBT(s.escrow);
                String checkFlight = " ["+a.craft().getUUID()+"]";
                check("shipment cannot launch without cargo"+checkFlight,!a.action("launch",OWNER),a.status());
                var bill=StationTemplate.bill(s);
                int remainingKit=1-StationService.count(delivered,LunarContent.STATION_KIT.get());
                int required=remainingKit+bill.entrySet().stream()
                        .mapToInt(item->Math.max(0,item.getValue()-StationService.count(delivered,item.getKey()))).sum();
                boolean kitOnly=constructionOnly()&&remainingKit==1&&required<=HvCargo.MAX_CONSTRUCTION_ITEMS;
                boolean partial=kitOnly||required>HvCargo.MAX_CONSTRUCTION_ITEMS;
                int capacity=HvCargo.MAX_CONSTRUCTION_ITEMS;
                var cargo=new ItemStackHandler(64);
                int slot=0;
                if(StationService.count(delivered,LunarContent.STATION_KIT.get())==0){
                    cargo.setStackInSlot(slot++,new ItemStack(LunarContent.STATION_KIT.get()));capacity--;
                }
                if(!kitOnly){
                    for(var item:bill.entrySet()){
                        int left=Math.min(capacity,item.getValue()-StationService.count(delivered,item.getKey()));
                        while(left>0){int count=Math.min(64,left);cargo.setStackInSlot(slot++,new ItemStack(item.getKey(),count));left-=count;capacity-=count;}
                    }
                }
                UUID ship=a.craft().getUUID();
                check("nonowner cargo rejected"+checkFlight,!StationService.escrow(s,OTHER,ship,cargo,server),"escrow owner");check("shipment BOM escrow accepted"+checkFlight,StationService.escrow(s,OWNER,ship,cargo,server),StationTemplate.bill(s).size());
                check("BOM removed from source"+checkFlight,empty(cargo),"exact source exhausted");check("duplicate escrow rejected"+checkFlight,!StationService.escrow(s,OWNER,ship,cargo,server),"no duplicate debit");
                check("delivery launch begins"+checkFlight,a.action("launch",OWNER),a.status());
                if(partial)partialMission=null;
                next(partial?"PARTIAL_FLIGHT":"DELIVERY_FLIGHT");break;
            }
            case "PARTIAL_FLIGHT": {
                var craft=a.craft();
                if(craft!=null){
                    failFlight(craft);
                    if(craft.missionId()!=null)partialMission=craft.missionId();
                    return;
                }
                if(partialMission==null)return;
                var mission=HvProgramData.get(server).mission(partialMission);
                String checkFlight=" ["+partialMission+"]";
                check("partial construction flight returns and recovers"+checkFlight,mission.landed&&mission.collected&&!mission.crewed&&mission.transfers==2,mission.phase);
                var delivered=new ItemStackHandler(64);delivered.deserializeNBT(s.escrow);
                check("delivered kit remains in an unbuilt station"+checkFlight,s.status==StationData.Status.RESERVED&&s.cursor==0&&s.delivery==null
                        &&StationService.count(delivered,LunarContent.STATION_KIT.get())==1,s.status);
                check("LP2 selects the same station for the remainder"+checkFlight,a.action("new_station",OWNER),a.status());
                insert(a,LunarContent.C20_KIT.get());
                check("next construction ship assembled"+checkFlight,a.action("assemble",OWNER)&&station.equals(a.craft().stationId()),a.status());
                check("next construction ship loading"+checkFlight,a.action("load",OWNER),a.status());next("DELIVERY_LOADING");break;
            }
            case "DELIVERY_FLIGHT": {
                var delivery=deliveredCraft(server);if(delivery==null)return;deliveryMission=delivery.missionId();failFlight(delivery);
                if(s.status!=StationData.Status.READY||!delivery.docked()||a.craft()!=null)return;
                check("delivery physical orbit and handoff",delivery.computer().snapshot().orbitVerified()&&delivery.transfers()==1,delivery.computer().snapshot().elapsed());
                check("delivery releases pad and preserves docked ship and mission",!a.busy()&&!delivery.isRemoved()&&s.docked.contains(delivery.getUUID())&&HvProgramData.get(server).mission(deliveryMission)!=null,a.status());
                check("construction all cells committed",s.cursor==StationTemplate.cells(s).size()&&StationTemplate.matches(host,s),s.cursor);
                check("real GT station core formed",MetaMachine.getMachine(host,s.core()) instanceof StationMachine core&&core.isFormed(),s.core());
                var escrow=new ItemStackHandler(64);escrow.deserializeNBT(s.escrow);check("all exact BOM spent",empty(escrow),s.escrow.toString());
                if(constructionOnly()){
                    int expected=expectedShipments(s);
                    check("station built using the expected flown shipments",partialMission!=null&&!partialMission.equals(deliveryMission)
                            &&HvProgramData.get(server).missions().size()==expected,expected);
                    result="PASS";next("COMPLETE");break;
                }
                check("test selects the ready station",a.action("uncrewed_test",OWNER),a.status());
                insert(a,LunarContent.C20_KIT.get());
                check("uncrewed test assembled",a.action("assemble",OWNER),a.status());
                check("uncrewed test load begins",a.action("load",OWNER),a.status());
                next("UNCREWED_LOADING");break;
            }
            case "UNCREWED_LOADING": {
                var craft=a.craft();
                if(craft==null||!craft.loaded())return;
                var ledger=HvProgramData.get(server);
                check("crew certification rejects incomplete test",ledger.certifyCrew(OWNER)==null,a.status());
                check("uncrewed return test launch begins",a.action("launch",OWNER),a.status());
                next("UNCREWED_FLIGHT");break;
            }
            case "UNCREWED_FLIGHT", "UNCREWED_RETURN": {
                var craft=a.craft();
                if(craft!=null){
                    failFlight(craft);
                    if(craft.missionId()!=null)uncrewedMission=craft.missionId();
                    if(craft.docked()&&stage.equals("UNCREWED_FLIGHT")){
                        check("uncrewed test docks clear of the crew berth",
                                craft.getX()<=s.berth().x-12&&craft.getPassengers().isEmpty(),craft.position().toString());
                        next("UNCREWED_RETURN");
                    }
                }
                var ledger=HvProgramData.get(server);
                var mission=uncrewedMission==null?null:ledger.mission(uncrewedMission);
                if(mission!=null&&!mission.active&&!mission.landed)throw new IllegalStateException("Uncrewed test failed: "+mission.failure);
                if(mission==null||!mission.collected||craft!=null)return;
                check("uncrewed orbital test returned and was recovered",
                        stage.equals("UNCREWED_RETURN")&&!mission.crewed&&mission.landed&&mission.flight&&mission.orbit&&mission.transfers==2,mission.phase);
                check("recovered test qualifies the owner for crewed flight",ledger.certifyCrew(OWNER)!=null,uncrewedMission);
                check("crew selects ready station",b.action("next_station",OWNER),b.status());insert(b,LunarContent.C20_KIT.get());check("crew assembled",b.action("assemble",OWNER),b.status());check("crew load begins",b.action("load",OWNER),b.status());next("CREW_LOADING");break;
            }
            case "CREW_LOADING": {
                if(b.craft()==null||!b.craft().loaded())return;mount(pilot(server.overworld()),b.craft());check("crew launch begins",b.action("launch",OWNER),b.status());next("CREW_FLIGHT");break;
            }
            case "CREW_FLIGHT": {
                var craft=b.craft();if(craft==null)return;crewMission=craft.missionId();failFlight(craft);if(!craft.docked())return;
                check("crew docks same station",station.equals(craft.stationId())&&craft.transfers()==1&&s.docked.contains(craft.getUUID()),s.docked.size());
                check("crew berth is reserved by its active mission",StationService.hasCrewFlight(server,station,null)
                        &&!StationService.hasCrewFlight(server,station,craft.getUUID()),crewMission);
                var hatch=craft.hatchPosition();
                if(s.stacked())check("C20 berth transfers into the sealed service cabin",StationTemplate.dockTransfer(host,s,pilot(host))!=null,hatch.toString());
                else check("C20 hatch faces east along the S0 deck",hatch.x>craft.getX()&&Math.abs(hatch.z-craft.getZ())<.01
                        &&StationTemplate.supportsDockExit(host,s,hatch),hatch.toString());
                check("nonowner transfer rejected",!StationService.depart(s,OTHER,"moon",host),s.travel);next("STATION_SUPPLY");break;
            }
            case "STATION_SUPPLY": {
                var hatch=(FluidHatchPartMachine)MetaMachine.getMachine(host,s.anchor().offset(0,2,0));var energy=(EnergyHatchPartMachine)MetaMachine.getMachine(host,s.anchor().offset(4,2,0));energy.energyContainer.addEnergy(100000);
                if(s.fuel<190000)fill(hatch,"gtceu:light_fuel",2000);if(s.oxidizer<342000)fill(hatch,"gtceu:liquid_oxygen",4000);
                if(s.fuel<190000||s.oxidizer<342000||s.energy<7000000)return;
                var actor=pilot(host);actor.getInventory().add(new ItemStack(LunarContent.TRANSFER_STAGE.get()));double before=s.energy;StationService.qualify(s,actor,host);
                check("qualification spends hardware and energy",s.commissioned&&s.energy==before-100000&&!actor.getInventory().contains(new ItemStack(LunarContent.TRANSFER_STAGE.get())),s.energy);
                // Remove unused fixture supply from the hatch before taking the conservation snapshot.
                for(String id:List.of("gtceu:light_fuel","gtceu:liquid_oxygen"))hatch.tank.drainInternal(new FluidStack(ForgeRegistries.FLUIDS.getValue(ResourceLocation.parse(id)),Integer.MAX_VALUE),IFluidHandler.FluidAction.EXECUTE);
                initialPropellant=s.fuel*.8+s.oxidizer*1.14;
                var stationHatch=s.anchor().offset(2,1,s.stacked()?-3:0);
                var closed=host.getBlockState(stationHatch);
                host.setBlockAndUpdate(stationHatch,closed.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN,true));
                check("open station hatch blocks departure",!StationService.depart(s,OWNER,"moon",host)
                        &&s.failure.equals("Close the station hatch before departure"),s.failure);
                host.setBlockAndUpdate(stationHatch,closed);
                check("closing station hatch restores the seal",StationTemplate.matches(host,s),stationHatch.toShortString());
                var cell=StationTemplate.cells(s).get(0);host.setBlockAndUpdate(s.anchor().offset(cell.local()),Blocks.AIR.defaultBlockState());check("damaged station departure rejected",!StationService.depart(s,OWNER,"moon",host),s.failure);host.setBlockAndUpdate(s.anchor().offset(cell.local()),cell.state());
                var outsider=data.reserve(OTHER,"Other owner");StationVisibility.publish(server);
                check("own block packet permitted",StationVisibility.packet(actor,new ClientboundBlockUpdatePacket(s.anchor(),host.getBlockState(s.anchor()))),"server predicate only");
                check("foreign block packet rejected",!StationVisibility.packet(actor,new ClientboundBlockUpdatePacket(outsider.anchor(),Blocks.STONE.defaultBlockState())),"server predicate only; no two-client claim");
                check("station departure to Moon",StationService.depart(s,OWNER,"moon",host),s.failure);next("TO_MOON");break;
            }
            case "TO_MOON": {
                if(!s.orbiting("moon"))return;check("Moon arrival keeps real blocks",StationTemplate.matches(host,s)&&s.cursor==StationTemplate.cells(s).size(),s.anchor());
                check("outbound burns actual reserves",s.propellantUsed>0&&s.fuel*.8+s.oxidizer*1.14<initialPropellant,s.propellantUsed);
                var parkedCrew=restoredCrew(server);
                check("checkpoint fake pilot aboard docked C20",parkedCrew!=null&&parkedCrew.docked()&&parkedCrew.getFirstPassenger()==pilot,crewMission);
                // Vanilla saves a single player's mount with that player. The fixture pilot has no player save.
                SpaceTransit.authorized(pilot::stopRiding);
                check("checkpoint C20 eligible for world save",parkedCrew.shouldBeSaved(),parkedCrew.getUUID());
                next("MOON_CHECKPOINT");break;
            }
            case "CHECK_STATION_EGRESS": {
                var carrier=restoredCrew(server);
                var actor=pilot(host);
                if (actor.getVehicle()==carrier) {
                    carrier.crewControl(actor,0,stageTicks<15?1:0,0,stageTicks>=15);
                    return;
                }
                var berth=StationTemplate.crewVestibule(host,s,actor);
                check("C20 crew exits through the physical collar into the vestibule",berth!=null
                        && StationTemplate.hatchClosed(host,s) && actor.getVehicle()==null,berth);
                mount(actor,carrier);
                next("DEPLOY_LANDER");break;
            }
            case "DEPLOY_LANDER": {
                var actor=pilot(host);actor.getInventory().add(new ItemStack(LunarContent.LANDER.get()));double f=s.fuel,o=s.oxidizer,e=s.energy;check("lander deploys",StationService.deployLander(s,actor,host,carrierOnly()),s.failure);
                check("lander resource debit exact",s.fuel==f-1600&&s.oxidizer==o-2880&&s.energy==e-200000,s.fuel);var lander=LunarCraftEntity.forStation(host,station);
                if (carrierOnly()) {
                    var carrier=restoredCrew(server);
                    check("lander starts directly on the C20 nose",lander!=null&&lander.hardDockedTo(carrier.getUUID()),s.lander);
                    check("release C20 restraints",carrier.crewAction(actor,2),carrier.state());
                    check("sealed ship-to-ship hatches require equalization",!carrier.crewAction(actor,4)&&!lander.tunnelOpen(),lander.state());
                    next("ENTER_LANDER");break;
                }
                check("lander starts on the block station collar",lander!=null&&lander.sealsStationPort(s),s.lander);
                var vestibule = StationLunarPort.transfer(host,s,actor);
                check("station provides a pressurized boarding vestibule",vestibule!=null,s.anchor());
                SpaceTransit.authorized(actor::stopRiding);
                actor.setPos(vestibule);
                check("sealed hatch cannot skip equalization",!lander.boardFromStation(actor,s)&&!actor.isPassenger()&&!lander.tunnelOpen(),lander.state());
                next("ENTER_LANDER");break;
            }
            case "ENTER_LANDER": {
                var actor=pilot(host);
                var lander=LunarCraftEntity.forStation(host,station);
                if (carrierOnly() && actor.getVehicle()==restoredCrew(server)) { restoredCrew(server).crewAction(actor,4);return; }
                if (!actor.isPassenger()) { lander.boardFromStation(actor,s);return; }
                if (lander.tunnelOpen()) return;
                check("equalized tunnel boards the lander",actor.getVehicle()==lander,lander.state());
                check("lander descent starts",lander.action(actor,1),lander.phase());next("DESCENT");break;
            }
            case "DESCENT": {
                var lander=LunarCraftEntity.forStation(host,station);if(lander==null)return;if(lander.phase()==LunarCraftEntity.Phase.FAILED)throw new IllegalStateException(lander.state().toString());if(lander.phase()!=LunarCraftEntity.Phase.LANDED)return;
                check("actual Moon descent",lander.level().dimension().equals(StationService.moon(server))&&lander.transfers()==1&&lander.altitude()==0,lander.level().dimension().location());
                var actor=pilot((ServerLevel)lander.level());if(actor.getVehicle()!=lander)mount(actor,lander);
                check("surface pilot remains aboard",actor.getVehicle()==lander&&lander.getFirstPassenger()==actor,"Production handoff retained or explicitly remounted fake pilot");
                check("cabin cannot issue a lunar sample",!lander.action(actor,4),lander.phase());
                var access=lander.surfaceAccess((ServerLevel)lander.level(),actor);
                check("native surface access is clear outside the landing legs",access!=null,lander.position().toString());
                SpaceTransit.authorized(actor::stopRiding);
                // The fake network handler does not apply same-level teleport packets.
                actor.setPos(access);
                actor.setShiftKeyDown(true);
                BlockPos ground=BlockPos.containing(access).below();
                check("surface sample collected",lander.useSurface(actor,ground)&&lander.sampled(),"empty-hand ground interaction");
                check("surface sample cannot be collected twice",!lander.useSurface(actor,ground),"same lander flight");
                actor.setShiftKeyDown(false);
                check("surface ground interaction boards the lander",lander.useSurface(actor,ground)&&actor.getVehicle()==lander,ground.toShortString());
                check("ascent starts",lander.action(actor,3),lander.phase());next("ASCENT");break;
            }
            case "ASCENT": {
                var lander=LunarCraftEntity.forStation(host,station);if(lander==null)return;
                if(lander.phase()==LunarCraftEntity.Phase.FAILED)throw new IllegalStateException(lander.state().toString());
                if (lander.phase()==LunarCraftEntity.Phase.APPROACH) {
                    if (!sawStationApproach) {
                        var actor = pilot(host);
                        check("lander and pilot cross together before acquiring the collar",
                                lander.level() == host && actor.level() == host && actor.getVehicle() == lander
                                        && lander.transfers() == 2 && host.getEntity(lander.getUUID()) == lander,
                                lander.level().dimension().location());
                        sawStationApproach = true;
                    }
                    var snapshot = lander.state();
                    sawTurnJets |= snapshot.getString("Capture").equals("TURN") && snapshot.getInt("Jets") != 0;
                    sawApproachJets |= snapshot.getString("Capture").equals("APPROACH") && snapshot.getInt("Jets") != 0;
                    sawSoftCapture |= snapshot.getString("Capture").equals("CAPTURE");
                    return;
                }
                if(lander.phase()!=LunarCraftEntity.Phase.DOCKED)return;
                var receiver = carrierOnly() ? LunarCarrierPort.pose(restoredCrew(server)) : StationLunarPort.pose(s);
                var upperAxis = DockingPose.rotate(lander.attitude(),new Vec3(0,1,0));
                check("turn and closing maneuvers drive RCS before soft capture",
                        sawStationApproach && sawTurnJets && sawApproachJets && sawSoftCapture,lander.state());
                check("hard lock joins opposing mating faces",(carrierOnly() ? lander.hardDockedTo(restoredCrew(server).getUUID()) : lander.sealsStationPort(s))
                        && upperAxis.dot(receiver.outward())<-.998
                        && lander.matingSurface().distanceTo(receiver.center())<.03,lander.matingSurface());
                check("lander returns same host region",lander.level()==host&&station.equals(lander.stationId())&&lander.transfers()==2&&lander.detached(),lander.position());
                check("lander conservation",Math.abs(lander.state().getDouble("Propellant")+lander.propellantUsed()-4563.2)<.1&&lander.propellantUsed()>0,lander.propellantUsed());
                var actor = pilot(host);
                if(actor.getVehicle()!=lander)mount(actor,lander); // FakePlayer dimension handoff can recreate its mount.
                check("ascent pilot releases restraints",lander.action(actor,2),lander.state());
                next("EXIT_LANDER");break;
            }
            case "EXIT_LANDER": {
                var actor=pilot(host);
                var lander=LunarCraftEntity.forStation(host,station);
                if (actor.level() != host || lander.level() != host || lander.transfers() != 2)
                    throw new IllegalStateException("Crossed a dimension while passing through the collar");
                if(actor.getVehicle()==lander){lander.control(actor,0,0,0,0,true);return;}
                if (carrierOnly()) {
                    check("pilot transfers directly from the lander into the C20 nose",actor.getVehicle()==restoredCrew(server)&&!lander.tunnelOpen(),lander.state());
                } else {
                    var feet = StationLunarPort.transfer(host, s, actor);
                    check("pilot transfers through the equalized collar into the block station",!actor.isPassenger()
                            && !lander.tunnelOpen() && feet != null && actor.position().distanceToSqr(feet) < .04,
                            "pilot=" + actor.position() + ", vestibule=" + feet + ", hatchOpen=" + lander.tunnelOpen());
                }
                next("RETURN_TO_EARTH_SETUP");break;
            }
            case "RETURN_TO_EARTH_SETUP": {
                if(stageTicks<50)return;
                if (carrierOnly()) { next("PARK_LANDER");break; }
                if (rendezvousCarrier != null) { result="PASS";next("COMPLETE");break; }
                mount(pilot(host),restoredCrew(server));
                check("station return starts",StationService.depart(s,OWNER,"earth",host),s.failure);next("TO_EARTH");break;
            }
            case "TO_EARTH": {
                if(!s.orbiting("earth"))return;{
                    check("Earth return keeps station blocks",StationTemplate.matches(host,s),s.anchor());
                    check("station fuel conserved",Math.abs(initialPropellant-(s.fuel*.8+s.oxidizer*1.14)-s.propellantUsed-4563.2)<.1,s.propellantUsed);
                }
                var carrier=restoredCrew(server);
                check("explicit C20 deorbit",carrier.crewAction(pilot(host),3),carrier.computer().phase());next("REENTRY");break;
            }
            case "PARK_LANDER": {
                var lander=LunarCraftEntity.forStation(host,station);
                if (lander.phase()==LunarCraftEntity.Phase.DOCKED && rendezvousCarrier!=null)
                    lander.separateCarrier(restoredCrew(server));
                if(lander.phase()==LunarCraftEntity.Phase.FAILED)throw new IllegalStateException(lander.state().toString());
                if(lander.phase()!=LunarCraftEntity.Phase.PARKED)return;
                check("detached lander clears the C20 by RCS before departure",!lander.hardDockedTo(restoredCrew(server).getUUID()),lander.position());
                if (rendezvousCarrier != null) { result="PASS";next("COMPLETE"); }
                else next("TO_EARTH");
                break;
            }
            case "REENTRY", "RECOVERY": {
                var m=HvProgramData.get(server).mission(crewMission);if(m==null)return;if(!m.active&&!m.landed)throw new IllegalStateException(m.failure);
                if(stage.equals("REENTRY")&&m.landed&&!m.collected){
                    var craft=restoredCrew(server);if(craft==null)return;
                    check("landed fixture pilot aboard before egress",pilot!=null&&craft.getFirstPassenger()==pilot,craft.getUUID());
                    SpaceTransit.authorized(pilot::stopRiding);
                    check("fixture explicit dismount permits recovery",craft.getPassengers().isEmpty(),"Fixture stopRiding only; not G-key/client egress acceptance");
                    next("RECOVERY");return;
                }
                if(!m.collected)return;
                check("crew recovered on Earth",m.landed&&m.flight&&m.orbit&&m.transfers==2,m.phase);
                var program=HvProgramData.get(server);
                var flights=new ArrayList<UUID>();
                for(var flight:program.missions()){
                    if(OWNER.equals(flight.owner)&&station.equals(flight.station)&&flight.purpose==HvMissionPurpose.CONSTRUCTION){
                        flights.add(flight.id);
                    }
                }
                check("expected construction missions",flights.contains(deliveryMission)&&flights.size()==expectedShipments(s),flights.size());
                if(uncrewedMission!=null)flights.add(uncrewedMission);
                flights.add(crewMission);
                for(UUID id:flights){var flight=program.mission(id);check("C20 resource budget "+id,flight.used>0&&flight.energy>0&&flight.energy<=HvVehicle.C20.batteryEu&&flight.used+flight.jettisoned<=HvVehicle.C20.propellantMass()+.01,List.of(flight.used,flight.jettisoned,flight.energy));}
                check("distinct C20 missions",new HashSet<>(flights).size()==flights.size()&&program.missions().size()==flights.size(),program.missions().size());result="PASS";next("COMPLETE");break;
            }
            default:throw new IllegalStateException("Unknown stage "+stage);
        }
        setDirty();
    }
    private static int expectedShipments(StationData.Station station){
        int items=1+StationTemplate.bill(station).values().stream().mapToInt(Integer::intValue).sum();
        int shipments=(items+HvCargo.MAX_CONSTRUCTION_ITEMS-1)/HvCargo.MAX_CONSTRUCTION_ITEMS;
        return constructionOnly()?Math.max(2,shipments):shipments;
    }
    private static boolean empty(ItemStackHandler inventory){for(int i=0;i<inventory.getSlots();i++)if(!inventory.getStackInSlot(i).isEmpty())return false;return true;}
    private static void failFlight(HvRocketEntity craft){if(craft.computer().phase()==HvFlightComputer.Phase.FAILED)throw new IllegalStateException(craft.computer().snapshot().failure());}
    private static JsonArray inventory(ItemBusPartMachine bus){
        JsonArray out=new JsonArray();if(bus==null)return out;
        for(int slot=0;slot<bus.getInventory().getSlots();slot++)out.add(bus.getInventory().getStackInSlot(slot).save(new CompoundTag()).toString());return out;
    }
    private JsonObject status(MinecraftServer server){
        JsonObject out=new JsonObject();out.addProperty("result",result);out.addProperty("stage",stage);out.addProperty("owner",OWNER.toString());out.add("checks",checks.deepCopy());
        out.addProperty("station",station==null?"":station.toString());out.addProperty("missionCount",HvProgramData.get(server).missions().size());out.addProperty("stationCount",StationData.get(server).all().size());
        out.addProperty("crewMission",crewMission==null?"":crewMission.toString());out.addProperty("deliveryMission",deliveryMission==null?"":deliveryMission.toString());
        out.addProperty("uncrewedMission",uncrewedMission==null?"":uncrewedMission.toString());
        var mission=crewMission==null?null:HvProgramData.get(server).mission(crewMission);
        if(mission!=null){out.addProperty("crewEntity",mission.entity.toString());out.addProperty("crewOwner",mission.owner.toString());out.addProperty("crewPhase",mission.phase);out.addProperty("crewTransfers",mission.transfers);}
        if(station!=null){
            var s=StationData.get(server).station(station);out.addProperty("expectedMissionCount",expectedShipments(s)+(constructionOnly()?0:2));out.addProperty("body",s.body);out.addProperty("slot",s.slot);out.addProperty("anchor",s.anchor().asLong());out.addProperty("cursor",s.cursor);out.addProperty("propellantUsed",s.propellantUsed);out.addProperty("fuel",s.fuel);out.addProperty("oxidizer",s.oxidizer);out.addProperty("commissioned",s.commissioned);
            out.addProperty("stationMission",s.mission==null?"":s.mission.toString());out.addProperty("travel",s.travel.name());out.addProperty("journeySeconds",s.journeySeconds);out.addProperty("phaseSeconds",s.phaseSeconds);
            JsonArray docked=new JsonArray();s.docked.stream().map(UUID::toString).sorted().forEach(docked::add);out.add("docked",docked);
            var host=server.getLevel(StationService.host(server));JsonObject stores=new JsonObject();stores.addProperty("escrow",s.escrow.toString());
            if(host!=null){
                stores.add("input",inventory(MetaMachine.getMachine(host,s.anchor().offset(0,1,0)) instanceof ItemBusPartMachine bus?bus:null));
                stores.add("output",inventory(MetaMachine.getMachine(host,s.anchor().offset(4,1,0)) instanceof ItemBusPartMachine bus?bus:null));
            }
            out.add("stationInventory",stores);
        }
        return out;
    }
    @SubscribeEvent public static void commands(RegisterCommandsEvent event){event.getDispatcher().register(Commands.literal("astra").then(Commands.literal("lunar").requires(c->c.hasPermission(2))
        .then(Commands.literal("rendezvous_fixture").executes(c->{var f=get(c.getSource().getServer());try{f.rendezvousFixture(c.getSource().getServer());}catch(Exception e){f.fail(e);}c.getSource().sendSuccess(()->Component.literal("ASTRA_LUNAR_STATUS "+f.status(c.getSource().getServer())),false);return f.result.equals("FAIL")?0:1;}))
        .then(Commands.literal("fixture").executes(c->{get(c.getSource().getServer()).fixture(c.getSource().getServer());c.getSource().sendSuccess(()->Component.literal("ASTRA_LUNAR_FIXTURE READY"),false);return 1;}))
        .then(Commands.literal("verify").then(Commands.literal("start").executes(c->{var s=get(c.getSource().getServer());require(c.getSource().getServer());if(!s.built||!s.stage.equals("FIXTURE_READY"))throw new IllegalStateException("Fresh fixture required");s.next("FORMING");c.getSource().sendSuccess(()->Component.literal("ASTRA_LUNAR_VERIFY STARTED"),false);return 1;}))
            .then(Commands.literal("resume").executes(c->{var s=get(c.getSource().getServer());try{s.resume(c.getSource().getServer());}catch(Exception e){s.fail(e);}c.getSource().sendSuccess(()->Component.literal("ASTRA_LUNAR_STATUS "+s.status(c.getSource().getServer())),false);return s.result.equals("FAIL")?0:1;})))
        .then(Commands.literal("status").executes(c->{c.getSource().sendSuccess(()->Component.literal("ASTRA_LUNAR_STATUS "+get(c.getSource().getServer()).status(c.getSource().getServer())),false);return 1;}))
        .then(Commands.literal("persisted").executes(c->{c.getSource().sendSuccess(()->Component.literal("ASTRA_LUNAR_STATUS "+get(c.getSource().getServer()).status(c.getSource().getServer())),false);return 1;}))));}
    private static LunarVerification load(CompoundTag t){if(t.getInt("Schema")!=1)throw new IllegalStateException("Invalid lunar fixture save");var s=new LunarVerification();s.result=t.getString("Result");s.stage=t.getString("Stage");s.built=t.getBoolean("Built");if(t.hasUUID("RendezvousCarrier"))s.rendezvousCarrier=t.getUUID("RendezvousCarrier");s.stageTicks=t.getLong("StageTicks");s.initialPropellant=t.getDouble("InitialPropellant");if(t.hasUUID("Station"))s.station=t.getUUID("Station");if(t.hasUUID("Delivery"))s.deliveryMission=t.getUUID("Delivery");if(t.hasUUID("Uncrewed"))s.uncrewedMission=t.getUUID("Uncrewed");if(t.hasUUID("Crew"))s.crewMission=t.getUUID("Crew");if(t.hasUUID("Partial"))s.partialMission=t.getUUID("Partial");for(var c:JsonParser.parseString(t.getString("Checks")).getAsJsonArray())s.checks.add(c);return s;}
    @Override public CompoundTag save(CompoundTag t){t.putInt("Schema",1);t.putString("Result",result);t.putString("Stage",stage);t.putBoolean("Built",built);if(rendezvousCarrier!=null)t.putUUID("RendezvousCarrier",rendezvousCarrier);t.putLong("StageTicks",stageTicks);t.putDouble("InitialPropellant",initialPropellant);if(station!=null)t.putUUID("Station",station);if(deliveryMission!=null)t.putUUID("Delivery",deliveryMission);if(uncrewedMission!=null)t.putUUID("Uncrewed",uncrewedMission);if(crewMission!=null)t.putUUID("Crew",crewMission);if(partialMission!=null)t.putUUID("Partial",partialMission);t.putString("Checks",checks.toString());return t;}
}
