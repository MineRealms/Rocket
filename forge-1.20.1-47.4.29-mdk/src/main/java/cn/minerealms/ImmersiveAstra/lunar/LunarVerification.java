package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.ExampleMod;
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
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.registries.ForgeRegistries;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Opt-in business verification using manufactured hardware inputs and a fake pilot. */
@Mod.EventBusSubscriber(modid=ExampleMod.MODID)
public final class LunarVerification extends SavedData {
    private static final UUID OWNER=UUID.nameUUIDFromBytes("astra-lunar-server-fixture".getBytes(StandardCharsets.US_ASCII));
    private static final UUID OTHER=UUID.nameUUIDFromBytes("astra-lunar-other-owner".getBytes(StandardCharsets.US_ASCII));
    private static final BlockPos[] PADS={new BlockPos(0,81,80),new BlockPos(64,81,80)};
    private String result="RUNNING",stage="NOT_STARTED";
    private boolean built;
    private long stageTicks;
    private UUID station,deliveryMission,crewMission;
    private double initialPropellant;
    private final JsonArray checks=new JsonArray();
    private transient FakePlayer pilot;
    private static boolean enabled(){return Boolean.getBoolean("astra.lunar.fixture");}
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
        craft.keepTickets();mount(pilot((ServerLevel)craft.level()),craft);
        check("restart fake pilot explicitly remounted",craft.getFirstPassenger()==pilot&&OWNER.equals(pilot.getUUID()),"FakePlayer recreated; no real client persistence claim");
        next("DEPLOY_LANDER");
    }
    private void fail(Exception error){
        result="FAIL";JsonObject c=new JsonObject();c.addProperty("name","exception");c.addProperty("passed",false);c.addProperty("detail",stage+": "+error);checks.add(c);setDirty();
        com.mojang.logging.LogUtils.getLogger().error("Lunar verification failed at "+stage,error);
    }
    private void fixture(MinecraftServer server){
        require(server);if(built)return;ServerLevel level=server.overworld();HvLayout layout=HvLayout.pad(HvVehicle.C20);
        for(BlockPos site:PADS){
            for(int x=-4;x<layout.width()+4;x++)for(int z=-4;z<layout.depth()+4;z++){
                BlockPos floor=site.offset(x-layout.controllerX(),-2,z);level.getChunk(floor);level.setChunkForced(floor.getX()>>4,floor.getZ()>>4,true);level.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
                for(int y=1;y<65;y++)level.setBlockAndUpdate(floor.above(y),Blocks.AIR.defaultBlockState());
            }
            for(var c:layout.cells()){
                var block=switch(c.symbol()){case 'S'->HvMachines.LP2.getBlock();case 'C'->GTBlocks.CASING_STEEL_SOLID.get();case 'I'->GTMachines.ITEM_IMPORT_BUS[GTValues.HV].getBlock();case 'O'->GTMachines.ITEM_EXPORT_BUS[GTValues.HV].getBlock();case 'F'->GTMachines.FLUID_IMPORT_HATCH[GTValues.HV].getBlock();case 'E'->GTMachines.ENERGY_INPUT_HATCH[GTValues.HV].getBlock();default->Blocks.AIR;};
                BlockPos pos=site.offset(c.x()-layout.controllerX(),c.y()-1,c.z());level.setBlockAndUpdate(pos,block.defaultBlockState());var m=MetaMachine.getMachine(level,pos);if(m!=null)m.setFrontFacing(Direction.NORTH);
            }
            ((HvGroundMachine)MetaMachine.getMachine(level,site)).checkPatternWithLock();
        }
        built=true;next("FIXTURE_READY");
    }
    private static void insert(HvGroundMachine pad,Item item){var left=pad.input().getInventory().insertItemInternal(0,new ItemStack(item),false);if(!left.isEmpty())throw new IllegalStateException("Pad input full");}
    private static int fill(FluidHatchPartMachine hatch,String id,int amount){var fluid=ForgeRegistries.FLUIDS.getValue(ResourceLocation.parse(id));if(fluid==null)throw new IllegalStateException("Missing fixture fluid "+id);return hatch.tank.fill(new FluidStack(fluid,amount),IFluidHandler.FluidAction.EXECUTE);}
    private static void supplyPad(HvGroundMachine pad){pad.energy().energyContainer.addEnergy(100000);fill(pad.fluid(0),"gtceu:light_fuel",2000);fill(pad.fluid(1),"gtceu:liquid_oxygen",4000);}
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
                var hv=HvProgramData.get(server);hv.certifyGround(OWNER);hv.progress(OWNER).guidance=true;hv.progress(OWNER).orbital=true;hv.setDirty();
                check("fixture inputs disclosed",true,"Seeded earned HV prerequisites, two manufactured C20 kits, exact S0 BOM, transfer stage, lander, fuel, oxygen and energy. No ore-chain proof; FakePlayer is not a network/client proof.");
                check("reserve from LP2",a.action("new_station",OWNER),a.status());s=data.owned(OWNER).get(0);station=s.id;
                check("unready crew target rejected",!b.action("next_station",OWNER),b.status());
                insert(a,LunarContent.C20_KIT.get());check("delivery assembled",a.action("assemble",OWNER),a.status());check("nonowner load rejected",!a.action("load",OTHER),a.status());
                check("bad target rejected",!a.craft().configureStation(OWNER,UUID.randomUUID(),true),"unknown UUID");check("delivery loading begins",a.action("load",OWNER),a.status());next("DELIVERY_LOADING");break;
            }
            case "DELIVERY_LOADING": {
                if(a.craft()==null||!a.craft().loaded())return;
                check("missing cargo launch rejected",!a.action("launch",OWNER),a.status());
                var cargo=new ItemStackHandler(64);int slot=0;for(var e:StationTemplate.bill().entrySet()){int left=e.getValue();while(left>0){int count=Math.min(64,left);cargo.setStackInSlot(slot++,new ItemStack(e.getKey(),count));left-=count;}}cargo.setStackInSlot(slot,new ItemStack(LunarContent.STATION_KIT.get()));
                check("nonowner cargo rejected",!StationService.escrow(s,OTHER,cargo,server),"escrow owner");check("exact BOM escrow accepted",StationService.escrow(s,OWNER,cargo,server),StationTemplate.bill().size());
                check("BOM removed from source",empty(cargo),"exact source exhausted");check("duplicate escrow rejected",!StationService.escrow(s,OWNER,cargo,server),"no duplicate debit");
                check("delivery launch begins",a.action("launch",OWNER),a.status());next("DELIVERY_FLIGHT");break;
            }
            case "DELIVERY_FLIGHT": {
                var delivery=deliveredCraft(server);if(delivery==null)return;deliveryMission=delivery.missionId();failFlight(delivery);
                if(s.status!=StationData.Status.READY||!delivery.docked()||a.craft()!=null)return;
                check("delivery physical orbit and handoff",delivery.computer().snapshot().orbitVerified()&&delivery.transfers()==1,delivery.computer().snapshot().elapsed());
                check("delivery releases pad and preserves docked ship and mission",!a.busy()&&!delivery.isRemoved()&&s.docked.contains(delivery.getUUID())&&HvProgramData.get(server).mission(deliveryMission)!=null,a.status());
                check("construction all cells committed",s.cursor==StationTemplate.cells().size()&&StationTemplate.matches(host,s),s.cursor);
                check("real GT station core formed",MetaMachine.getMachine(host,s.core()) instanceof StationMachine core&&core.isFormed(),s.core());
                var escrow=new ItemStackHandler(64);escrow.deserializeNBT(s.escrow);check("all exact BOM spent",empty(escrow),s.escrow.toString());
                check("crew selects ready station",b.action("next_station",OWNER),b.status());insert(b,LunarContent.C20_KIT.get());check("crew assembled",b.action("assemble",OWNER),b.status());check("crew load begins",b.action("load",OWNER),b.status());next("CREW_LOADING");break;
            }
            case "CREW_LOADING": {
                if(b.craft()==null||!b.craft().loaded())return;mount(pilot(server.overworld()),b.craft());check("crew launch begins",b.action("launch",OWNER),b.status());next("CREW_FLIGHT");break;
            }
            case "CREW_FLIGHT": {
                if(b.craft()==null)return;crewMission=b.craft().missionId();failFlight(b.craft());if(!b.craft().docked())return;
                check("crew docks same station",station.equals(b.craft().stationId())&&b.craft().transfers()==1&&s.docked.contains(b.craft().getUUID()),s.docked.size());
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
                var cell=StationTemplate.cells().get(0);host.setBlockAndUpdate(s.anchor().offset(cell.local()),Blocks.AIR.defaultBlockState());check("damaged station departure rejected",!StationService.depart(s,OWNER,"moon",host),s.failure);host.setBlockAndUpdate(s.anchor().offset(cell.local()),cell.state());
                var outsider=data.reserve(OTHER,"Other owner");StationVisibility.publish(server);
                check("own block packet permitted",StationVisibility.packet(actor,new ClientboundBlockUpdatePacket(s.anchor(),host.getBlockState(s.anchor()))),"server predicate only");
                check("foreign block packet rejected",!StationVisibility.packet(actor,new ClientboundBlockUpdatePacket(outsider.anchor(),Blocks.STONE.defaultBlockState())),"server predicate only; no two-client claim");
                check("station departure to Moon",StationService.depart(s,OWNER,"moon",host),s.failure);next("TO_MOON");break;
            }
            case "TO_MOON": {
                if(!s.orbiting("moon"))return;check("Moon arrival keeps real blocks",StationTemplate.matches(host,s)&&s.cursor==StationTemplate.cells().size(),s.anchor());
                check("outbound burns actual reserves",s.propellantUsed>0&&s.fuel*.8+s.oxidizer*1.14<initialPropellant,s.propellantUsed);
                var parkedCrew=restoredCrew(server);
                check("checkpoint fake pilot aboard docked C20",parkedCrew!=null&&parkedCrew.docked()&&parkedCrew.getFirstPassenger()==pilot,crewMission);
                // Vanilla saves a single player's mount with that player. The fixture pilot has no player save.
                SpaceTransit.authorized(pilot::stopRiding);
                check("checkpoint C20 eligible for world save",parkedCrew.shouldBeSaved(),parkedCrew.getUUID());
                next("MOON_CHECKPOINT");break;
            }
            case "DEPLOY_LANDER": {
                var actor=pilot(host);actor.getInventory().add(new ItemStack(LunarContent.LANDER.get()));double f=s.fuel,o=s.oxidizer,e=s.energy;check("lander deploys",StationService.deployLander(s,actor,host),s.failure);
                check("lander resource debit exact",s.fuel==f-1600&&s.oxidizer==o-2880&&s.energy==e-200000,s.fuel);var lander=LunarCraftEntity.forStation(host,station);mount(actor,lander);check("lander descent starts",lander.action(actor,1),lander.phase());next("DESCENT");break;
            }
            case "DESCENT": {
                var lander=LunarCraftEntity.forStation(host,station);if(lander==null)return;if(lander.phase()==LunarCraftEntity.Phase.FAILED)throw new IllegalStateException(lander.state().toString());if(lander.phase()!=LunarCraftEntity.Phase.LANDED)return;
                check("actual Moon descent",lander.level().dimension().equals(StationService.moon(server))&&lander.transfers()==1&&lander.altitude()==0,lander.level().dimension().location());
                var actor=pilot((ServerLevel)lander.level());if(actor.getVehicle()!=lander)mount(actor,lander);
                check("surface pilot remains aboard",actor.getVehicle()==lander&&lander.getFirstPassenger()==actor,"Production handoff retained or explicitly remounted fake pilot");
                check("surface sample collected",lander.action(actor,4)&&lander.sampled(),"server issued sample");check("ascent starts",lander.action(actor,3),lander.phase());next("ASCENT");break;
            }
            case "ASCENT": {
                var lander=LunarCraftEntity.forStation(host,station);if(lander==null)return;if(lander.phase()==LunarCraftEntity.Phase.FAILED)throw new IllegalStateException(lander.state().toString());if(lander.phase()!=LunarCraftEntity.Phase.DOCKED)return;
                check("lander returns same host region",lander.level()==host&&station.equals(lander.stationId())&&lander.transfers()==2&&lander.detached(),lander.position());
                check("lander conservation",Math.abs(lander.state().getDouble("Propellant")+lander.propellantUsed()-4563.2)<.1&&lander.propellantUsed()>0,lander.propellantUsed());
                mount(pilot(host),b.craft());check("station return starts",StationService.depart(s,OWNER,"earth",host),s.failure);next("TO_EARTH");break;
            }
            case "TO_EARTH": {
                if(!s.orbiting("earth"))return;check("Earth return keeps station blocks",StationTemplate.matches(host,s),s.anchor());check("station fuel conserved",Math.abs(initialPropellant-(s.fuel*.8+s.oxidizer*1.14)-s.propellantUsed-4563.2)<.1,s.propellantUsed);
                check("explicit C20 deorbit",b.craft().crewAction(pilot(host),3),b.craft().computer().phase());next("REENTRY");break;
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
                for(UUID id:List.of(deliveryMission,crewMission)){var flight=HvProgramData.get(server).mission(id);check("C20 resource budget "+id,flight.used>0&&flight.energy>0&&flight.energy<=HvVehicle.C20.batteryEu&&flight.used+flight.jettisoned<=HvVehicle.C20.propellantMass()+.01,List.of(flight.used,flight.jettisoned,flight.energy));}
                check("two distinct C20 missions",!deliveryMission.equals(crewMission)&&HvProgramData.get(server).missions().size()==2,HvProgramData.get(server).missions().size());result="PASS";next("COMPLETE");break;
            }
            default:throw new IllegalStateException("Unknown stage "+stage);
        }
        setDirty();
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
        var mission=crewMission==null?null:HvProgramData.get(server).mission(crewMission);
        if(mission!=null){out.addProperty("crewEntity",mission.entity.toString());out.addProperty("crewOwner",mission.owner.toString());out.addProperty("crewPhase",mission.phase);out.addProperty("crewTransfers",mission.transfers);}
        if(station!=null){
            var s=StationData.get(server).station(station);out.addProperty("body",s.body);out.addProperty("slot",s.slot);out.addProperty("anchor",s.anchor().asLong());out.addProperty("cursor",s.cursor);out.addProperty("propellantUsed",s.propellantUsed);out.addProperty("fuel",s.fuel);out.addProperty("oxidizer",s.oxidizer);out.addProperty("commissioned",s.commissioned);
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
        .then(Commands.literal("fixture").executes(c->{get(c.getSource().getServer()).fixture(c.getSource().getServer());c.getSource().sendSuccess(()->Component.literal("ASTRA_LUNAR_FIXTURE READY"),false);return 1;}))
        .then(Commands.literal("verify").then(Commands.literal("start").executes(c->{var s=get(c.getSource().getServer());require(c.getSource().getServer());if(!s.built||!s.stage.equals("FIXTURE_READY"))throw new IllegalStateException("Fresh fixture required");s.next("FORMING");c.getSource().sendSuccess(()->Component.literal("ASTRA_LUNAR_VERIFY STARTED"),false);return 1;}))
            .then(Commands.literal("resume").executes(c->{var s=get(c.getSource().getServer());try{s.resume(c.getSource().getServer());}catch(Exception e){s.fail(e);}c.getSource().sendSuccess(()->Component.literal("ASTRA_LUNAR_STATUS "+s.status(c.getSource().getServer())),false);return s.result.equals("FAIL")?0:1;})))
        .then(Commands.literal("status").executes(c->{c.getSource().sendSuccess(()->Component.literal("ASTRA_LUNAR_STATUS "+get(c.getSource().getServer()).status(c.getSource().getServer())),false);return 1;}))
        .then(Commands.literal("persisted").executes(c->{c.getSource().sendSuccess(()->Component.literal("ASTRA_LUNAR_STATUS "+get(c.getSource().getServer()).status(c.getSource().getServer())),false);return 1;}))));}
    private static LunarVerification load(CompoundTag t){if(t.getInt("Schema")!=1)throw new IllegalStateException("Invalid lunar fixture save");var s=new LunarVerification();s.result=t.getString("Result");s.stage=t.getString("Stage");s.built=t.getBoolean("Built");s.stageTicks=t.getLong("StageTicks");s.initialPropellant=t.getDouble("InitialPropellant");if(t.hasUUID("Station"))s.station=t.getUUID("Station");if(t.hasUUID("Delivery"))s.deliveryMission=t.getUUID("Delivery");if(t.hasUUID("Crew"))s.crewMission=t.getUUID("Crew");for(var c:JsonParser.parseString(t.getString("Checks")).getAsJsonArray())s.checks.add(c);return s;}
    @Override public CompoundTag save(CompoundTag t){t.putInt("Schema",1);t.putString("Result",result);t.putString("Stage",stage);t.putBoolean("Built",built);t.putLong("StageTicks",stageTicks);t.putDouble("InitialPropellant",initialPropellant);if(station!=null)t.putUUID("Station",station);if(deliveryMission!=null)t.putUUID("Delivery",deliveryMission);if(crewMission!=null)t.putUUID("Crew",crewMission);t.putString("Checks",checks.toString());return t;}
}
