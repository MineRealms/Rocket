package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.propulsion.PropellantPackaging;

import static cn.minerealms.ImmersiveAstra.launch.gt.ServiceHatches.Role.*;
import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.core.station.StationRegions;
import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import cn.minerealms.ImmersiveAstra.hv.HvProgramData;
import cn.minerealms.ImmersiveAstra.hv.HvMissionPurpose;
import cn.minerealms.ImmersiveAstra.hv.HvRocketEntity;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.hv.HvCargo;
import cn.minerealms.ImmersiveAstra.equipment.EvaSuitPower;
import cn.minerealms.ImmersiveAstra.lunar.*;
import cn.minerealms.ImmersiveAstra.platform.forge.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;
import net.minecraftforge.common.world.ForgeChunkManager;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.*;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.*;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;

public final class StationService {
    public enum DeliveryReceipt { REJECTED, PARTIAL, COMPLETE }
    private static final int ACTIVE_LEASE_TICKS = 40;
    private static final TicketType<UUID> ACTIVE_TICKET = TicketType.create(
            "astra_station_active", Comparator.<UUID>naturalOrder(), ACTIVE_LEASE_TICKS);
    private static final Map<UUID, Set<ChunkPos>> leases = new HashMap<>();
    private static final String CLOSE_HATCH_HOLD="Journey held: close the station hatch";
    public static int verificationSteps=1;
    private StationService(){}
    public static ResourceKey<Level> host(MinecraftServer server){
        var catalog=IntegrationService.serverCatalog();
        return catalog.bindings().stream().filter(b->b.surface()&&b.dimension().equals(Level.OVERWORLD)&&b.provider().equals("gcyr")).map(b->b.counterpart()).findFirst().orElseGet(()->catalog.route(Level.OVERWORLD,8000).target());
    }
    public static String launchBody(MinecraftServer server, ResourceKey<Level> dimension) {
        var binding = IntegrationService.serverCatalog().binding(dimension);
        var route = cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry.route(dimension, host(server));
        return binding != null && binding.surface() && route != null && route.targetEnv().orbitLike()
                ? cn.minerealms.ImmersiveAstra.core.station.StationBodies.of(binding) : null;
    }
    public static ResourceKey<Level> moon(MinecraftServer server){return IntegrationService.serverCatalog().bindings().stream().filter(b->b.surface()&&b.body().id().toString().equals("immersiveastra:moon")).map(b->b.dimension()).findFirst().orElse(null);}
    public static StationData.Station current(ServerPlayer player){return player.level().dimension().equals(host(player.server))?StationData.get(player.server).at(player.getX(),player.getZ()):null;}
    // Leave the origin and the unallocated gaps open to GCYR, without exposing reserved build cells.
    static boolean publicOrbit(double x, double z) {
        return Double.isFinite(x) && Double.isFinite(z) && StationRegions.legacySlotAt(x,z) < 0;
    }
    public static boolean visible(ServerPlayer player,double x,double z){
        if(!player.level().dimension().equals(host(player.server)))return true;
        var here=current(player);
        return here == null ? publicOrbit(player.getX(),player.getZ()) && publicOrbit(x,z)
                : here.accessible(player.getUUID()) && here.contains(x,z);
    }
    public static boolean colonySiteReady(ServerLevel level, StationData.Station station, UUID actor) {
        return station != null && !station.isElevator() && station.canVisit() && station.orbiting(station.body)
                && station.canAccessCargo(actor) && station.energy > 0 && station.oxygen > 0 && station.absorber > 0
                && StationTemplate.readyForInspection(level, station) && StationTemplate.structureIntact(level, station);
    }
    public static boolean habitable(net.minecraft.world.entity.LivingEntity entity){
        if(entity.getVehicle() instanceof cn.minerealms.ImmersiveAstra.freight.OrbitalFerry ferry && !ferry.freighter())return true;
        if(entity.getVehicle() instanceof cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity)return true;
        if(entity.getVehicle() instanceof cn.minerealms.ImmersiveAstra.hv.HvRocketEntity r&&r.habitableCabin())return true;
        if(entity.getVehicle() instanceof LunarCraftEntity r&&r.habitableCabin())return true;
        if(!(entity.level() instanceof ServerLevel level)||!level.dimension().equals(host(level.getServer())))return false;
        Boolean chamber=cn.minerealms.ImmersiveAstra.station.airlock.AirlockController.chamberProtection(level,entity);
        if(chamber!=null)return chamber;
        var s=StationData.get(level.getServer()).at(entity.getX(),entity.getZ());
        if(s!=null&&s.isElevator()&&entity instanceof net.minecraft.world.entity.player.Player player)
            return cn.minerealms.ImmersiveAstra.elevator.ElevatorTrips.habitable(level,player,s);
        if(s==null||!s.accessible(entity.getUUID())||s.status!=StationData.Status.READY||s.energy<=0||s.oxygen<=0||s.absorber<=0)return false;
        return cn.minerealms.ImmersiveAstra.station.airlock.StationPressure.habitable(level,s,entity.getEyePosition())
                || !s.isElevator() && StationModules.isWorkshopPressurized(level,s,BlockPos.containing(entity.getEyePosition()));
    }
    public static boolean escrow(StationData.Station s,UUID owner,UUID ship,IItemHandlerModifiable source,MinecraftServer server){
        if(s==null||s.archived||source==null||s.isElevator()||!s.owns(owner)||s.status!=StationData.Status.RESERVED
                ||ship==null||s.delivery!=null||!s.constructionShipment.getList("Items",10).isEmpty())return false;
        Map<Item,Integer> needed=new LinkedHashMap<>();
        needed.put(LunarContent.STATION_KIT.get(), 1);
        needed.putAll(StationTemplate.bill(s));
        var delivered=constructionInventory(s.escrow);
        ItemStack[] remainder=new ItemStack[source.getSlots()];
        for(int i=0;i<remainder.length;i++)remainder[i]=source.getStackInSlot(i).copy();
        ItemStackHandler cargo=new ItemStackHandler(64);
        int capacity=HvCargo.MAX_CONSTRUCTION_ITEMS;
        int loaded=0;
        for(var entry:needed.entrySet()){
            int remaining=Math.min(entry.getValue()-count(delivered,entry.getKey()),capacity-loaded);
            for(int slot=0;slot<remainder.length&&remaining>0;slot++)if(remainder[slot].is(entry.getKey())){
                int amount=Math.min(remaining,remainder[slot].getCount());ItemStack extracted=remainder[slot].copyWithCount(amount);
                if(!ItemHandlerHelper.insertItemStacked(cargo,extracted,false).isEmpty())return false;
                remainder[slot].shrink(amount);remaining-=amount;loaded+=amount;
            }
        }
        if(loaded==0)return false;
        // Commit only the planned portion of the bill to this craft's shipment.
        for(int slot=0;slot<remainder.length;slot++)if(!ItemStack.matches(source.getStackInSlot(slot),remainder[slot]))source.setStackInSlot(slot,remainder[slot]);
        s.constructionShipment=cargo.serializeNBT();s.shipmentCraft=ship;StationData.get(server).setDirty();return true;
    }
    private static ItemStackHandler constructionInventory(CompoundTag tag){
        var inventory=new ItemStackHandler(64);inventory.deserializeNBT(tag);return inventory;
    }
    public static boolean hasPreparedConstruction(StationData.Station s,UUID ship){
        return s!=null&&(s.shipmentCraft==null||s.shipmentCraft.equals(ship))&&!s.constructionShipment.getList("Items",10).isEmpty();
    }
    private static boolean completeBill(StationData.Station station, ItemStackHandler cargo){
        if(count(cargo,LunarContent.STATION_KIT.get())<1)return false;
        for(var item:StationTemplate.bill(station).entrySet())if(count(cargo,item.getKey())<item.getValue())return false;
        return true;
    }
    public static double constructionPayload(StationData.Station s){
        var cargo=constructionInventory(s.constructionShipment);
        int items=0;for(int i=0;i<cargo.getSlots();i++)items+=cargo.getStackInSlot(i).getCount();
        return HvCargo.payload(items,0,0);
    }
    public static int count(IItemHandler source,Item item){int n=0;for(int i=0;i<source.getSlots();i++)if(source.getStackInSlot(i).is(item))n+=source.getStackInSlot(i).getCount();return n;}
    public static DeliveryReceipt arrived(StationData.Station s,UUID ship,MinecraftServer server){
        if(s==null||s.isElevator())return DeliveryReceipt.REJECTED;
        if(s.partialDeliveries.contains(ship))return DeliveryReceipt.PARTIAL;
        if(!ship.equals(s.delivery))return DeliveryReceipt.REJECTED;
        if(s.status!=StationData.Status.RESERVED)return DeliveryReceipt.COMPLETE;
        if(!hasPreparedConstruction(s,ship))return DeliveryReceipt.REJECTED;
        var delivered=constructionInventory(s.escrow);var shipment=constructionInventory(s.constructionShipment);
        for(int slot=0;slot<shipment.getSlots();slot++)
            if(!ItemHandlerHelper.insertItemStacked(delivered,shipment.getStackInSlot(slot).copy(),false).isEmpty())return DeliveryReceipt.REJECTED;
        s.escrow=delivered.serializeNBT();clearShipment(s);
        boolean complete=completeBill(s, delivered);
        if(complete){
            s.status=StationData.Status.BUILDING;s.cursor=0;s.failure="";keep(server,s,true);
        }else{
            s.partialDeliveries.add(ship);
            s.delivery=null;s.failure="Shipment delivered; send the remaining construction materials";
        }
        s.revision++;StationData.get(server).setDirty();return complete?DeliveryReceipt.COMPLETE:DeliveryReceipt.PARTIAL;
    }
    private static void clearShipment(StationData.Station s){
        s.constructionShipment=new CompoundTag();s.shipmentCraft=null;
    }
    public static List<ItemStack> constructionRefund(StationData.Station s,UUID ship){
        if(s==null||s.status!=StationData.Status.RESERVED||s.delivery!=null||!hasPreparedConstruction(s,ship))return List.of();
        var inventory=constructionInventory(s.constructionShipment);
        List<ItemStack> items=new ArrayList<>();
        for(int slot=0;slot<inventory.getSlots();slot++)if(!inventory.getStackInSlot(slot).isEmpty())items.add(inventory.getStackInSlot(slot).copy());
        return items;
    }
    public static void cancelConstruction(StationData.Station s,MinecraftServer server){
        clearShipment(s);StationData.get(server).setDirty();
    }
    public static void holdConstruction(HvRocketEntity rocket,MinecraftServer server){
        var data=StationData.get(server);var s=data.station(rocket.stationId());
        if(s==null||s.status!=StationData.Status.RESERVED||!rocket.getUUID().equals(s.delivery))return;
        s.delivery=null;data.setDirty();
    }
    public static void constructionLost(HvRocketEntity rocket,MinecraftServer server){
        var data=StationData.get(server);var s=data.station(rocket.stationId());
        if(s==null||s.status!=StationData.Status.RESERVED||!rocket.getUUID().equals(s.delivery))return;
        clearShipment(s);s.delivery=null;s.failure="Construction delivery lost; load a replacement shipment";
        s.revision++;data.setDirty();
    }
    public static boolean depart(StationData.Station s,UUID actor,String target,ServerLevel level){
        if(s==null||s.isElevator()||!s.owns(actor)||!level.dimension().equals(host(level.getServer()))||s.status!=StationData.Status.READY||s.travel!=StationData.Travel.IDLE||!Set.of("earth","moon").contains(target)||!Set.of("earth","moon").contains(s.body)||s.body.equals(target))return false;
        if(StationBerths.get(level.getServer()).blocksTransfer(s.id)
                || cn.minerealms.ImmersiveAstra.freight.FreightData.get(level.getServer()).holdsStationOrbit(level.getServer(),s.id)){
            s.failure="Wait for freight and reserved berths to clear";return false;
        }
        if(s.expansionJob != 0){s.failure="Wait for the deck expansion to finish";return false;}
        if(!StationTemplate.structureIntact(level,s)){s.failure="Pressure vessel damaged";return false;}
        if(!StationTemplate.hatchClosed(level,s)){s.failure="Close the station hatch before departure";return false;}
        if(!s.commissioned){s.failure="Install transfer stage and qualify vacuum engine";return false;}
        if(StationLogistics.get(level.getServer()).incoming(s.id)||hasServiceFlight(level.getServer(),s.id,null)){s.failure="Wait for the uncrewed service flight to return";return false;}
        var lander=LunarCraftEntity.forStation(level,s.id);
        if((s.lander!=null||lander!=null)&&(lander==null||lander.level()!=level||!lander.secureForStationTravel())){
            s.failure="Wait for the lander to dock";return false;
        }
        double prop=s.fuel*.8+s.oxidizer*1.14;
        double deltaV=target.equals("moon")?8800:4400;
        double required=(dryMass(s)+prop)*(1-Math.exp(-deltaV/(350*9.80665)));
        double fuelRequired=required/(.8+1.8*1.14),oxidizerRequired=fuelRequired*1.8;
        if(s.fuel<fuelRequired||s.oxidizer<oxidizerRequired||s.energy<300_000||s.oxygen<400||s.absorber<400){s.failure=target.equals("moon")?"Need outbound and return reserves: fuel, LOX, power, oxygen, scrubber":"Need return reserves: fuel, LOX, power, oxygen, scrubber";return false;}
        s.driveTier=cn.minerealms.ImmersiveAstra.shipyard.DriveBayMachine.boost(level,s.id,s.body,target);
        s.destination=target;s.travel=StationData.Travel.DEPARTURE_BURN;s.phaseSeconds=0;s.journeySeconds=0;s.mission=UUID.randomUUID();s.failure="";s.revision++;StationData.get(level.getServer()).setDirty();keep(level.getServer(),s,true);return true;
    }
    public static double dryMass(StationData.Station s){return 3500+StationTemplate.cells(s).size()*HvCargo.ITEM_MASS+s.dockedMass();}
    public static boolean hasServiceFlight(MinecraftServer server,UUID station,UUID exceptShip){
        return hasStandardServiceFlight(server,station,exceptShip)
                || HvProgramData.get(server).missions().stream().anyMatch(mission -> mission.active
                && mission.vehicle == HvVehicle.H40 && mission.purpose == HvMissionPurpose.FREIGHT
                && station.equals(mission.station) && !mission.entity.equals(exceptShip)
                && switch (mission.phase) {
                    case "COUNTDOWN", "IGNITION", "ASCENT1", "SEPARATION", "ASCENT2", "COAST", "ORBIT" -> true;
                    default -> false;
                });
    }
    public static boolean hasStandardServiceFlight(MinecraftServer server,UUID station,UUID exceptShip){
        return hasBerthFlight(server,station,exceptShip,true);
    }
    public static boolean hasCrewFlight(MinecraftServer server,UUID station,UUID exceptShip){
        return hasBerthFlight(server,station,exceptShip,false);
    }
    private static boolean hasBerthFlight(MinecraftServer server,UUID station,UUID exceptShip,boolean service){
        for(var mission:HvProgramData.get(server).missions()){
            if(!mission.active||mission.vehicle!=HvVehicle.C20||mission.entity.equals(exceptShip)||mission.phase.equals("PAD"))continue;
            UUID target=mission.station;
            HvMissionPurpose purpose=mission.purpose;
            if(purpose==null){
                ServerLevel level=server.getLevel(mission.dimension);
                if(level==null||!(level.getEntity(mission.entity) instanceof HvRocketEntity rocket))continue;
                target=rocket.stationId();purpose=rocket.missionPurpose();
            }
            if(station.equals(target)&&(service?purpose.returnsAutomatically():purpose==HvMissionPurpose.CREW))return true;
        }
        return false;
    }
    public static cn.minerealms.ImmersiveAstra.core.celestial.CelestialView view(StationData.Station s){
        if (s.isElevator() && s.orbiting("earth")) return CelestialService.surfaceView("immersiveastra:earth",
                cn.minerealms.ImmersiveAstra.core.celestial.EarthViewScale.GEO_ALTITUDE_METRES);
        return CelestialService.orbitalView(s.body,s.travel==StationData.Travel.IDLE?s.body:s.destination,s.journeySeconds/120);
    }
    private static boolean consumeBurn(StationData.Station s,double deltaV){
        double mass=dryMass(s)+s.fuel*.8+s.oxidizer*1.14;
        double burn=mass*(1-Math.exp(-deltaV/(350*9.80665)));
        double f=burn/(.8+1.8*1.14),o=f*1.8;
        if(s.fuel<f||s.oxidizer<o)return false;s.fuel-=f;s.oxidizer-=o;s.propellantUsed+=f*.8+o*1.14;return true;
    }
    public static void qualify(StationData.Station s,Player player,ServerLevel level){
        if(s==null||!s.owns(player.getUUID())||s.status!=StationData.Status.READY||s.travel!=StationData.Travel.IDLE)return;
        if(s.commissioned)return;
        var program=HvProgramData.get(level.getServer());
        if(!program.progress(player.getUUID()).orbital||!program.hasVacuum(player.getUUID())||!program.mayCrew(player.getUUID())){
            s.failure="Need orbital, vacuum and crew qualifications";return;
        }
        var inventory = player.getInventory();
        int stage = inventory.findSlotMatchingItem(new ItemStack(LunarContent.TRANSFER_STAGE.get()));
        if (stage >= 0 && s.energy >= PropellantPackaging.LUNAR_COMMISSIONING_EU) {
            inventory.removeItem(stage, 1);
            s.energy -= PropellantPackaging.LUNAR_COMMISSIONING_EU;
        } else {
            int packageSlot = LunarContent.findFueledLander(inventory, true);
            if (packageSlot < 0) {
                s.failure="Need a manufactured lunar transfer stage and 100000 EU";
                return;
            }
            LunarContent.installPrepaidTransferStage(inventory.getItem(packageSlot));
            inventory.setChanged();
        }
        s.commissioned=true;s.failure="";s.revision++;StationData.get(level.getServer()).setDirty();
    }
    public static void supplyFromPlayer(StationData.Station s,Player player,ServerLevel level){
        if(s==null||!s.canAccessCargo(player.getUUID())||!canSupplyCartridge(s))return;
        for(int slot=0;slot<player.getInventory().getContainerSize();slot++){
            ItemStack stack=player.getInventory().getItem(slot);
            if(supplyCartridge(s,stack)){StationData.get(level.getServer()).setDirty();break;}
        }
    }
    static boolean canSupplyCartridge(StationData.Station s){
        return s!=null&&s.status==StationData.Status.READY&&s.travel==StationData.Travel.IDLE&&(s.oxygen<18000||s.absorber<18000);
    }
    static boolean supplyCartridge(StationData.Station s,ItemStack stack){
        if(!canSupplyCartridge(s)||!stack.is(LunarContent.SUPPLY_CARTRIDGE.get())||stack.isEmpty())return false;
        stack.shrink(1);s.oxygen=Math.min(18000,s.oxygen+1800);s.absorber=Math.min(18000,s.absorber+1800);return true;
    }
    public static void chargeSuit(StationData.Station s,Player player,ServerLevel level){
        if(s==null||!s.owns(player.getUUID())||player.level()!=level||!level.dimension().equals(host(level.getServer()))||s.status!=StationData.Status.READY||s.travel!=StationData.Travel.IDLE)return;
        ItemStack suit=player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST);
        long accepted=EvaSuitPower.receive(suit,(long)Math.max(0,s.energy),true);
        if(accepted<=0)return;
        long charged=EvaSuitPower.receive(suit,accepted,false);s.energy-=charged;
        StationData.get(level.getServer()).setDirty();
    }
    public static boolean deployLander(StationData.Station s,Player actor,ServerLevel level){
        return deployLander(s,actor,level,s!=null&&!s.stacked());
    }
    public static boolean deployLander(StationData.Station s,Player actor,ServerLevel level, boolean shipDock){
        if(s==null||actor.level()!=level||!level.dimension().equals(host(level.getServer()))||!s.owns(actor.getUUID())||s.status!=StationData.Status.READY||!s.orbiting("moon"))return false;
        var program = HvProgramData.get(level.getServer());
        if(!program.mayCrew(actor.getUUID())){s.failure="Crew safety qualification required";return false;}
        var previous = LunarCraftEntity.forStation(level,s.id);
        if((s.lander != null || previous != null) && (previous == null || previous.phase() != LunarCraftEntity.Phase.PARKED)){
            s.failure="Lander already deployed";return false;
        }
        var carrier = shipDock ? cn.minerealms.ImmersiveAstra.lunar.LunarCarrierPort.find(level, s, actor.getUUID()) : null;
        if(shipDock && carrier == null){s.failure="Need a docked C-20 with a free nose port. Use the station lunar port when P1 is occupied.";return false;}
        var inventory=actor.getInventory();
        int slot=LunarContent.findFueledLander(inventory, false);
        boolean packaged = slot >= 0;
        if (!packaged) slot=inventory.findSlotMatchingItem(new ItemStack(LunarContent.LANDER.get()));
        var commissioned = slot >= 0 ? null : cn.minerealms.ImmersiveAstra.shipyard.OrbitalVessels.available(level,s.id,
                cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyardTier.Hull.LANDER);
        if (!packaged && ((slot<0 && commissioned==null)||s.fuel<PropellantPackaging.LUNAR_FUEL
                ||s.oxidizer<PropellantPackaging.LUNAR_OXIDIZER||s.energy<PropellantPackaging.LUNAR_CABIN_EU
                ||s.oxygen<PropellantPackaging.LUNAR_OXYGEN)) {
            s.failure="Need an available lander, 1600 fuel, 2880 LOX, 200000 EU and 900 oxygen";
            return false;
        }
        LunarCraftEntity craft=LunarEntities.LANDER.get().create(level);if(craft==null)return false;
        if (!shipDock && !StationLunarPort.install(level,s)) {s.failure="Clear or repair the station's side docking port";return false;}
        craft.initialize(s.id,s.owner,carrier);if(!level.addFreshEntity(craft))return false;
        if (previous != null && !previous.hasCargo()) previous.discard();
        if (commissioned != null) cn.minerealms.ImmersiveAstra.shipyard.OrbitalVessels.deployLander(level,commissioned.id());
        else inventory.removeItem(slot,1);
        s.lander=craft.getUUID();
        if (!packaged) {
            s.fuel-=PropellantPackaging.LUNAR_FUEL;
            s.oxidizer-=PropellantPackaging.LUNAR_OXIDIZER;
            s.energy-=PropellantPackaging.LUNAR_CABIN_EU;
            s.oxygen-=PropellantPackaging.LUNAR_OXYGEN;
        }
        s.failure="";
        StationData.get(level.getServer()).setDirty();return true;
    }
    private static void build(ServerLevel level,StationData.Station s){
        var cells=StationTemplate.cells(s);var storage=new ItemStackHandler(64);storage.deserializeNBT(s.escrow);
        for(int work=0;work<8&&s.cursor<cells.size();work++){
            var cell=cells.get(s.cursor);BlockPos pos=s.anchor().offset(cell.local());level.getChunk(pos);
            var old=level.getBlockState(pos);
            if(!old.isAir()&&!StationTemplate.matchesCell(s,cell,old)){s.failure="Construction obstructed at "+pos.toShortString();return;}
            if(old.isAir()){
                int slot=-1;
                for(int i=0;i<storage.getSlots();i++)if(storage.getStackInSlot(i).is(cell.state().getBlock().asItem())){slot=i;break;}
                if(slot>=0)storage.extractItem(slot,1,false);
                else if (!s.stacked() && (pos.equals(StationTemplate.hatch(s)) || pos.equals(StationTemplate.hatch(s).above()))) {
                    var other = pos.equals(StationTemplate.hatch(s)) ? pos.above() : pos.below();
                    var otherState = level.getBlockState(other);
                    if ((!otherState.isAir() && !otherState.is(cell.state().getBlock()))
                            || !takeLegacyDoor(storage)) {s.failure="Construction pressure panels missing";return;}
                    if (otherState.isAir()) level.setBlock(other,cell.state(),2);
                } else {s.failure="Construction material missing";return;}
                level.setBlock(pos,cell.state(),2);var machine=MetaMachine.getMachine(level,pos);if(machine!=null)machine.setFrontFacing(Direction.NORTH);
            }
            s.cursor++;s.escrow=storage.serializeNBT();StationData.get(level.getServer()).setDirty();
        }
        if(s.cursor==cells.size()){
            if(!StationTemplate.matches(level,s)){s.failure="Finish the station structure and close its hatch";return;}
            if(MetaMachine.getMachine(level,s.core()) instanceof StationMachine m){m.checkPatternWithLock();if(!m.isFormed())return;}
            else {s.failure="Station core absent";return;}
            int tool=-1;for(int i=0;i<storage.getSlots();i++)if(storage.getStackInSlot(i).is(LunarContent.STATION_KIT.get()))tool=i;
            if(tool<0){s.failure="Deployment equipment missing";return;}storage.extractItem(tool,1,false);s.escrow=storage.serializeNBT();
            s.energy=400000;s.oxygen=3600;s.absorber=3600;
            StationTemplate.installLights(level,s);
            s.compositeShell=true;s.status=StationData.Status.READY;s.failure="";s.revision++;StationData.get(level.getServer()).setDirty();
        }
    }
    static boolean takeLegacyDoor(ItemStackHandler cargo) {
        for (int slot = 0; slot < cargo.getSlots(); slot++) {
            if (cargo.getStackInSlot(slot).is(net.minecraft.world.item.Items.IRON_DOOR)) {
                cargo.extractItem(slot, 1, false);
                return true;
            }
        }
        return false;
    }
    private static void resources(ServerLevel level,StationData.Station s){
        var machine = MetaMachine.getMachine(level, s.core());
        if (machine instanceof StationMachine core && core.isFormed()) supplyFromParts(s, core);
        double power=CelestialService.photovoltaicPower(view(s),16+s.cabins.solar,.22);
        s.energy=Math.min(Math.max(s.capacity(),s.energy),Math.max(0,s.energy+Math.min(480+30*s.cabins.solar,power)*20-120));
        s.oxygen=Math.max(0,s.oxygen-.03);s.absorber=Math.max(0,s.absorber-.03);
    }

    private static void supplyFromParts(StationData.Station s, StationMachine core) {
        var parts = core.getParts();
        int tier = com.gregtechceu.gtceu.api.GTValues.HV;
        for (var part : FLUID_IN.installed(parts, tier)) {
            var hatch = (FluidHatchPartMachine) part;
            for(String fluid:List.of("gtceu:light_fuel","gtceu:kerosene","gtceu:rp_1_rocket_fuel","gtceu:liquid_oxygen","gtceu:oxygen")){
                var f=ForgeRegistries.FLUIDS.getValue(ResourceLocation.parse(fluid));if(f==null)continue;
                int room=(int)(fluid.endsWith(":oxygen")?18000-s.oxygen:fluid.endsWith("liquid_oxygen")?360000-s.oxidizer:200000-s.fuel);
                if(room<=0)continue;int got=hatch.tank.drainInternal(new FluidStack(f,Math.min(2000,room)),IFluidHandler.FluidAction.EXECUTE).getAmount();
                if(fluid.endsWith(":oxygen"))s.oxygen+=got;else if(fluid.endsWith("liquid_oxygen"))s.oxidizer+=got;else s.fuel+=got;
            }
        }
        for (var part : POWER_IN.installed(parts, tier)) {
            var hatch = (EnergyHatchPartMachine) part;
            s.energy += hatch.energyContainer.removeEnergy((long)Math.max(0, Math.min(10000, s.capacity() - s.energy)));
        }
        for (var part : INPUT.installed(parts, tier)) {
            var bus = (ItemBusPartMachine) part;
            for(int i=0;i<bus.getInventory().getSlots()&&canSupplyCartridge(s);i++){
                var inventory=bus.getInventory();ItemStack candidate=inventory.extractItemInternal(i,1,true);
                if(!candidate.is(LunarContent.SUPPLY_CARTRIDGE.get()))continue;
                ItemStack extracted=inventory.extractItemInternal(i,1,false);
                if(supplyCartridge(s,extracted))break;
            }
        }
    }
    private static void travel(ServerLevel level,StationData.Station s,double dt){
        if(s.travel==StationData.Travel.IDLE)return;
        if(s.status!=StationData.Status.READY||s.energy<dt*400||s.oxygen<dt*.05||s.absorber<dt*.05){s.failure="Journey held: repair or replenish station";return;}
        if(!StationTemplate.hatchClosed(level,s)){s.failure=CLOSE_HATCH_HOLD;return;}
        if(s.failure.equals(CLOSE_HATCH_HOLD))s.failure="";
        double dv=s.travel==StationData.Travel.DEPARTURE_BURN?3200/25d:s.travel==StationData.Travel.CAPTURE_BURN?1200/20d:0;
        if(dv>0&&!consumeBurn(s,dv*dt*(1-.12*s.driveTier))){s.failure="Journey held: propellant depleted";return;}
        s.energy-=dt*400;s.oxygen-=dt*.05;s.absorber-=dt*.05;s.phaseSeconds+=dt;s.journeySeconds+=dt;
        double duration=s.travel==StationData.Travel.DEPARTURE_BURN?25:s.travel==StationData.Travel.TRANSFER_COAST?55:20;
        if(s.phaseSeconds>=duration){s.phaseSeconds=0;s.travel=switch(s.travel){case DEPARTURE_BURN->StationData.Travel.TRANSFER_COAST;case TRANSFER_COAST->StationData.Travel.APPROACH;case APPROACH->StationData.Travel.CAPTURE_BURN;case CAPTURE_BURN->{s.body=s.destination;yield StationData.Travel.IDLE;}default->StationData.Travel.IDLE;};s.revision++;}
    }
    private static java.util.stream.Stream<ChunkPos> legacyStationChunks(StationData.Station station) {
        var anchor = station.anchor();
        int minX = -16, minZ = -16, maxX = 16, maxZ = 16;
        var layout = station.layout();
        if (layout.elongated() && !station.isElevator()) {
            for (var module : StationModule.values()) {
                if (!module.supported(layout)) continue;
                var entrance = StationTopology.moduleEntrance(layout, module);
                var front = entrance.lower();
                var back = front.relative(entrance.outward().getOpposite(), module.length(layout) - 1);
                int margin = module.large(layout) ? 6 : 4;
                minX = Math.min(minX, Math.min(front.getX(), back.getX()) - margin);
                maxX = Math.max(maxX, Math.max(front.getX(), back.getX()) + margin);
                minZ = Math.min(minZ, Math.min(front.getZ(), back.getZ()) - margin);
                maxZ = Math.max(maxZ, Math.max(front.getZ(), back.getZ()) + margin);
            }
        }
        for (var annex : station.annexes) for (var cell : annex.blocks()) {
            minX = Math.min(minX, cell.local().getX());
            maxX = Math.max(maxX, cell.local().getX());
            minZ = Math.min(minZ, cell.local().getZ());
            maxZ = Math.max(maxZ, cell.local().getZ());
        }
        return ChunkPos.rangeClosed(new ChunkPos(anchor.offset(minX, 0, minZ)), new ChunkPos(anchor.offset(maxX, 0, maxZ)));
    }

    static java.util.stream.Stream<ChunkPos> stationChunks(StationData.Station station) {
        Set<ChunkPos> chunks = new LinkedHashSet<>();
        var anchor = station.anchor();
        addFootprint(chunks, anchor.offset(-16,0,-16), anchor.offset(16,0,16));
        var layout = station.layout();
        if (layout.elongated() && !station.isElevator()) {
            for (var module : StationModule.values()) {
                if (!module.supported(layout)) continue;
                var entrance = StationTopology.moduleEntrance(layout, module);
                var front = entrance.lower();
                var back = front.relative(entrance.outward().getOpposite(), module.length(layout) - 1);
                int margin = module.large(layout) ? 6 : 4;
                addFootprint(chunks,
                        anchor.offset(Math.min(front.getX(), back.getX()) - margin, 0,
                                Math.min(front.getZ(), back.getZ()) - margin),
                        anchor.offset(Math.max(front.getX(), back.getX()) + margin, 0,
                                Math.max(front.getZ(), back.getZ()) + margin));
            }
        }
        for (var annex : station.annexes) for (var cell : annex.blocks()) {
            chunks.add(new ChunkPos(anchor.offset(cell.local())));
        }
        return chunks.stream();
    }

    private static void addFootprint(Set<ChunkPos> chunks, BlockPos min, BlockPos max) {
        ChunkPos.rangeClosed(new ChunkPos(min), new ChunkPos(max)).forEach(chunks::add);
    }

    public static void keep(MinecraftServer server, StationData.Station station, boolean active) {
        setLease(server, station, active, false);
    }

    private static void setLease(MinecraftServer server, StationData.Station station, boolean active, boolean crewOnly) {
        if (active) station.wake();
        var level = server.getLevel(host(server));
        if (level == null) return;
        var previous = leases.getOrDefault(station.id, Set.of());
        if (active && !previous.isEmpty() && server.getTickCount() % 20 != 0) return;
        if (!active && previous.isEmpty()) return;
        Set<ChunkPos> desired = !active ? Set.of() : crewOnly
                ? Set.of(new ChunkPos(station.core()))
                : stationChunks(station).collect(java.util.stream.Collectors.toUnmodifiableSet());
        for (var chunk : previous) if (!desired.contains(chunk)) {
            level.getChunkSource().removeRegionTicket(ACTIVE_TICKET, chunk, 2, station.id);
        }
        for (var chunk : desired) level.getChunkSource().addRegionTicket(ACTIVE_TICKET, chunk, 2, station.id);
        if (active) leases.put(station.id, desired);
        else leases.remove(station.id);
    }
    private static final int WORKFLOW_LEASE_TICKS = 100;
    private static final TicketType<UUID> WORKFLOW_TICKET = TicketType.create(
            "astra_workflow_station", Comparator.<UUID>naturalOrder(), WORKFLOW_LEASE_TICKS);
    private static final Map<MinecraftServer, Map<UUID, Long>> WORKFLOW_LEASES = new WeakHashMap<>();

    static boolean workflowActive(MinecraftServer server, StationData.Station station) {
        return WORKFLOW_LEASES.getOrDefault(server, Map.of()).getOrDefault(station.id, 0L) > server.overworld().getGameTime();
    }
    /** Renew expiring ticking tickets while a workflow reads the station's production. */
    public static void keepForWorkflow(MinecraftServer server, StationData.Station station) {
        if (station.archived) return;
        var level = server.getLevel(host(server));
        if (level == null) return;
        var deadlines = WORKFLOW_LEASES.computeIfAbsent(server, ignored -> new HashMap<>());
        long now = server.overworld().getGameTime();
        deadlines.values().removeIf(deadline -> deadline <= now);
        long deadline = deadlines.getOrDefault(station.id, now);
        if (deadline > now + WORKFLOW_LEASE_TICKS - 20 || (deadlines.size() >= 16 && !deadlines.containsKey(station.id))) return;
        deadlines.put(station.id, now + WORKFLOW_LEASE_TICKS);
        stationChunks(station).forEach(chunk ->
                level.getChunkSource().addRegionTicket(WORKFLOW_TICKET, chunk, 2, station.id));
        level.resetEmptyTime();
    }

    @SubscribeEvent public static void reconcileGlass(net.minecraftforge.event.level.ChunkEvent.Load e){
        if(e.getLevel() instanceof ServerLevel level && e.getChunk() instanceof net.minecraft.world.level.chunk.LevelChunk c)
            StationWindow.loaded(level,c);
    }
    @SubscribeEvent public static void started(ServerStartedEvent event){
        StationData.get(event.getServer()).refreshTeams();
        StationVisibility.publish(event.getServer());
        var server = event.getServer();
        var level = server.getLevel(host(server));
        if (level != null) for (var station : StationData.get(server).all()) {
            legacyStationChunks(station).forEach(chunk ->
                    ForgeChunkManager.forceChunk(level, IA.MODID, station.id, chunk.x, chunk.z, false, true));
        }
        for(var s:StationData.get(event.getServer()).all())if(s.status==StationData.Status.BUILDING||s.expansionJob!=0||s.travel!=StationData.Travel.IDLE||StationLogistics.get(event.getServer()).keepsStation(s.id))keep(event.getServer(),s,true);
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;MinecraftServer server=event.getServer();ServerLevel level=server.getLevel(host(server));if(level==null)return;
        var data = StationData.get(server);
        if (server.getTickCount() % 20 == 0) data.refreshTeams();
        StationVisibility.publish(server);
        var players=server.getPlayerList().getPlayers();
        for (var player : players) StationBoundary.tick(player, level);
        Set<Integer> occupiedSlots=new HashSet<>();
        for(ServerPlayer player:players){
            if(player.level()==level){
                int slot=StationRegions.slotAt(player.getX(),player.getZ());
                if (slot >= 0 && occupiedSlots.add(slot)) {
                    var station = data.at(player.getX(),player.getZ());
                    if (station != null) station.wake();
                }
            }
        }
        int tick=server.getTickCount();
        int steps=Boolean.getBoolean("astra.lunar.fixture")?verificationSteps:1;
        int resourceInterval=Math.max(1,20/steps);
        var logistics = StationLogistics.get(server);
        // A sweep handles occasionally loaded machines. Passengers, burns, construction and
        // industrial heat keep their stations on the fast path between sweeps.
        for(var s:data.tickSet(tick % resourceInterval == 0)){
            if (s.archived) continue;
            boolean occupied=occupiedSlots.contains(s.slot);
            if (!occupied && s.cabins.job != null) s.cabins.stopUnattended(new CabinPlatform(level,s));
            if (occupied && s.pristine) {
                s.pristine = false;
                data.setDirty();
            }
            boolean machinery = s.status==StationData.Status.BUILDING||s.expansionJob!=0||s.travel!=StationData.Travel.IDLE
                    ||logistics.keepsStation(s.id);
            boolean stationActivity = machinery || occupied;
            setLease(server,s,stationActivity,!machinery);
            if (!stationActivity && s.busDraw == 0 && s.industrialHeat == 0) data.sleep(s);
            if(s.isElevator()){
                if(occupied&&s.status==StationData.Status.READY&&tick%20==0){
                    s.energy=Math.max(0,s.energy-120);s.oxygen=Math.max(0,s.oxygen-.03);s.absorber=Math.max(0,s.absorber-.03);
                    StationData.get(server).setDirty();
                }
                continue;
            }
            if (!stationActivity && s.busDraw == 0 && s.industrialHeat == 0
                    && (tick % resourceInterval != 0 || !level.hasChunkAt(s.anchor()))) continue;
            if (tick % resourceInterval == 0 && level.hasChunkAt(s.anchor())) StationBulkhead.migrateLegacy(level, s);
            if(s.status==StationData.Status.BUILDING){build(level,s);continue;}
            if (s.phased()) {
                if (tick % 20 == 0 && level.hasChunkAt(s.anchor())) {
                    StationUtilities.measure(level, s);
                    StationTopology.closeUnpoweredCabinGates(level, s);
                }
                StationUtilities.cycle(s);
                StationExpansion.tick(level, s);
                if (occupied && (s.cabins.job != null || tick%20==0 && !s.annexes.isEmpty()))
                    s.cabins.tick(new CabinPlatform(level,s),tick%20==0);
            }
            if(tick%resourceInterval==0&&level.hasChunkAt(s.anchor())&&(s.status==StationData.Status.READY||s.status==StationData.Status.DAMAGED)
                    && StationTemplate.readyForInspection(level,s)){
                if (s.stacked() && !StationTemplate.hatchClosed(level,s) && StationTemplate.sealedCrewCarrier(level,s)==null)
                    StationTemplate.openCrewCollar(level,s,false);
                if (s.lunarCollar && !StationLunarPort.sealedByLander(level,s)) StationLunarPort.cycle(level,s,false);
                boolean intact=StationTemplate.structureIntact(level,s);
                var status=intact?StationData.Status.READY:StationData.Status.DAMAGED;
                if(s.status!=status){s.status=status;s.revision++;StationData.get(server).setDirty();}
                if(intact)resources(level,s);
            }
            for(int i=0;i<steps;i++)travel(level,s,.05);
            if(stationActivity || tick%resourceInterval==0 || s.industrialHeat>0) data.setDirty();
        }
        int syncTick=Math.floorMod(tick,20);
        for(ServerPlayer player:players){
            StationVisibility.validateMenu(player);
            if(player.level().dimension().equals(host(server))){
                var s=current(player);
                if ((s == null ? !publicOrbit(player.getX(),player.getZ()) : !s.accessible(player.getUUID()))
                        && !cn.minerealms.ImmersiveAstra.elevator.ElevatorTrips.assignedRider(player)) evacuate(player, level);
            }
            int syncPhase=Math.floorMod(player.getUUID().hashCode(),20);
            StationNetwork.sync(player,syncTick==syncPhase);
            if (syncTick == syncPhase) cn.minerealms.ImmersiveAstra.core.station.StationDirectory.refreshAccess(player);
            StationGravity.tick(player);
        }
    }
    private static final Map<ServerPlayer, Integer> evacuationRetry = new WeakHashMap<>();

    /** Same-dimension travel calls this only after verifying the intended destination. */
    public static void allowSiteTransition(ServerPlayer player) {
        StationBoundary.allowTransition(player);
    }

    public static void evacuate(ServerPlayer player, ServerLevel orbit) {
        if (player.containerMenu != player.inventoryMenu) player.closeContainer();
        SpaceTransit.authorized(player::stopRiding);
        var server = orbit.getServer();
        if (server.getTickCount() < evacuationRetry.getOrDefault(player, 0)) return;
        for (var station : StationData.get(server).owned(player.getUUID())) {
            if (station.archived || station.status != StationData.Status.READY || station.energy <= 0 || station.oxygen <= 0 || station.absorber <= 0
                    || !station.isElevator() && !StationTemplate.matches(orbit, station)) continue;
            var feet = Vec3.atBottomCenterOf(station.anchor().offset(2, 1, 2));
            if (cn.minerealms.ImmersiveAstra.rocket.CapsuleSafety.clearExit(orbit, player, feet, true)
                    && cn.minerealms.ImmersiveAstra.station.airlock.StationPressure.habitable(orbit, station, feet.add(0, 1.6, 0))) {
                evacuateTo(player, orbit, feet);
                return;
            }
        }

        var ground = server.overworld();
        var bed = player.getRespawnPosition();
        if (bed != null && ground.dimension().equals(player.getRespawnDimension())) {
            var respawn = Player.findRespawnPositionAndUseSpawnBlock(ground, bed, player.getRespawnAngle(), player.isRespawnForced(), true);
            if (respawn.isPresent() && cn.minerealms.ImmersiveAstra.rocket.CapsuleSafety.clearExit(ground, player, respawn.get(), true)) {
                evacuateTo(player, ground, respawn.get());
                return;
            }
        }
        BlockPos spawn = ground.getSharedSpawnPos();
        ground.getChunkAt(spawn);
        for (BlockPos column : BlockPos.spiralAround(spawn, 16, Direction.EAST, Direction.SOUTH)) {
            if (!ground.hasChunkAt(column)) continue;
            BlockPos top = ground.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
            var feet = Vec3.atBottomCenterOf(top);
            if (cn.minerealms.ImmersiveAstra.rocket.CapsuleSafety.clearExit(ground, player, feet, true)) {
                evacuateTo(player, ground, feet);
                return;
            }
        }
        // A void world may have a covered spawn platform below the heightmap.
        var configured = Vec3.atBottomCenterOf(spawn);
        if (cn.minerealms.ImmersiveAstra.rocket.CapsuleSafety.clearExit(ground, player, configured, true)) {
            evacuateTo(player, ground, configured);
        } else {
            evacuationRetry.put(player, server.getTickCount() + 100);
        }
    }

    private static void evacuateTo(ServerPlayer player, ServerLevel destination, Vec3 feet) {
        evacuationRetry.remove(player);
        allowSiteTransition(player);
        player.teleportTo(destination, feet.x, feet.y, feet.z, player.getYRot(), player.getXRot());
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
        player.hurtMarked = true;
    }

    @SubscribeEvent public static void door(PlayerInteractEvent.RightClickBlock event){
        if(event.getUseBlock()==net.minecraftforge.eventbus.api.Event.Result.DENY || !(event.getEntity() instanceof ServerPlayer p)||!p.level().dimension().equals(host(p.server)))return;
        var s=current(p);if(s==null ? !publicOrbit(p.getX(),p.getZ()) : !s.accessible(p.getUUID()))event.setCanceled(true);

    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event){evacuationRetry.clear();leases.clear();StationBoundary.clear();StationVisibility.clear();StationNetwork.clear();verificationSteps=1;}
}
