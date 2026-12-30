package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.hv.*;
import cn.minerealms.ImmersiveAstra.lunar.LunarContent;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import net.minecraft.core.Direction;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.items.*;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;

/** Cargo stays in the world ledger across entity replacement, docking and recovery. */
public final class StationLogistics extends SavedData {
    private enum Phase { PREPARED, FLYING, DELIVERED, RECOVERED, LOST }
    private static final class Shipment {
        UUID ship,owner,station,mission;
        HvMissionPurpose purpose;
        Phase phase=Phase.PREPARED;
        String fuelId="gtceu:light_fuel",failure="";
        long energy;
        int fuel,oxidizer,attempts;
        boolean toolsUsed;
        ItemStackHandler cargo=new ItemStackHandler(64);
    }
    private final Map<UUID,Shipment> shipments=new LinkedHashMap<>();
    private final Map<UUID,Shipment> incomingByStation=new HashMap<>();

    public static StationLogistics get(MinecraftServer server){
        return server.overworld().getDataStorage().computeIfAbsent(StationLogistics::load,StationLogistics::new,"immersiveastra_station_logistics");
    }
    boolean busy(UUID station) {
        return incoming(station) || shipments.values().stream().anyMatch(s -> station.equals(s.station)
                && (s.phase == Phase.PREPARED || s.phase == Phase.FLYING));
    }
    public boolean incoming(UUID station){
        return incomingByStation.containsKey(station);
    }
    public boolean keepsStation(UUID station){
        Shipment shipment=incomingByStation.get(station);return shipment!=null&&shipment.phase==Phase.FLYING;
    }
    public boolean prepared(HvRocketEntity rocket){
        var s=shipments.get(rocket.getUUID());
        return matches(s,rocket)&&s.phase==Phase.PREPARED;
    }
    public double payloadMass(HvRocketEntity rocket){
        var s=shipments.get(rocket.getUUID());
        if(!matches(s,rocket)||s.cargo==null)return Double.POSITIVE_INFINITY;
        int items=0;for(int slot=0;slot<s.cargo.getSlots();slot++)items+=s.cargo.getStackInSlot(slot).getCount();
        return HvCargo.payload(items,s.fuel,s.oxidizer);
    }
    private static boolean matches(Shipment s,HvRocketEntity rocket){
        return s!=null&&s.ship.equals(rocket.getUUID())&&s.owner.equals(rocket.owner())
                &&s.station.equals(rocket.stationId())&&s.purpose==rocket.missionPurpose();
    }
    public static boolean targetAllowed(StationData.Station station,HvMissionPurpose purpose,UUID owner){
        return targetAllowed(station, purpose, owner, "earth");
    }

    public static boolean targetAllowed(StationData.Station station, HvMissionPurpose purpose, UUID owner, String departureBody) {
        if (!authorized(station, purpose, owner) || departureBody == null || !station.orbiting(departureBody)
                || !departureBody.equals("earth") && purpose != HvMissionPurpose.CONSTRUCTION && purpose != HvMissionPurpose.CREW) return false;
        return switch(purpose){
            case CONSTRUCTION->!station.isElevator()&&station.status==StationData.Status.RESERVED&&station.delivery==null;
            case CREW->station.canVisit();
            case UNCREWED_TEST,SUPPLY,TANKER,FREIGHT->!station.isElevator()&&station.status==StationData.Status.READY;
            case REPAIR->!station.isElevator()&&(station.status==StationData.Status.READY||station.status==StationData.Status.DAMAGED);
        };
    }

    public static boolean authorized(StationData.Station station, HvMissionPurpose purpose, UUID pilot) {
        if (station == null || station.archived || pilot == null || purpose == null) return false;
        return switch (purpose) {
            case CREW -> station.canDock(pilot);
            case SUPPLY, TANKER, FREIGHT -> station.canAccessCargo(pilot);
            case REPAIR -> station.canBuild(pilot) && station.canAccessCargo(pilot);
            case CONSTRUCTION, UNCREWED_TEST -> station.owns(pilot);
        };
    }

    public boolean prepare(HvRocketEntity rocket,IItemHandlerModifiable source,EnergyHatchPartMachine power,
                           FluidHatchPartMachine fuelHatch,FluidHatchPartMachine oxygenHatch,String fuelId){
        if(!(rocket.level() instanceof ServerLevel home)||!home.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)
                ||rocket.computer().phase()!=HvFlightComputer.Phase.PAD||!rocket.missionPurpose().logistics()||source==null||power==null)return false;
        Shipment existing=shipments.get(rocket.getUUID());
        if(matches(existing,rocket)&&existing.phase==Phase.RECOVERED&&existing.mission==null){shipments.remove(rocket.getUUID());existing=null;}
        if(existing!=null)return prepared(rocket);
        var station=StationData.get(home.getServer()).station(rocket.stationId());
        if(incomingByStation.size()>=4096||!targetAllowed(station,rocket.missionPurpose(),rocket.owner())||incoming(station.id)
                ||StationService.hasServiceFlight(home.getServer(),station.id,rocket.getUUID()))return false;
        var orbit=home.getServer().getLevel(StationService.host(home.getServer()));if(orbit==null)return false;
        var cells = StationTemplate.repairCells(station);
        var chunks = new java.util.LinkedHashSet<net.minecraft.world.level.ChunkPos>();
        for (var cell : cells) chunks.add(new net.minecraft.world.level.ChunkPos(station.anchor().offset(cell.local())));
        for (var chunk : chunks) orbit.getChunk(chunk.x, chunk.z);
        Shipment shipment=new Shipment();shipment.ship=rocket.getUUID();shipment.owner=rocket.owner();shipment.station=station.id;shipment.purpose=rocket.missionPurpose();shipment.fuelId=fuelId;
        Map<Item,Integer> needed=new LinkedHashMap<>();
        if (shipment.purpose == HvMissionPurpose.TANKER) {
            if (!TankerDepot.FUEL.equals(fuelId)) return false;
            shipment.fuel = TankerDepot.FUEL_MB;
            shipment.oxidizer = TankerDepot.LOX_MB;
            shipment.energy = TankerDepot.POWER;
        } else if(shipment.purpose==HvMissionPurpose.SUPPLY){
            needed.put(LunarContent.SUPPLY_CARTRIDGE.get(),4);shipment.energy=1_000_000;shipment.fuel=HvCargo.SUPPLY_FUEL;shipment.oxidizer=HvCargo.SUPPLY_LOX;
        }else{
            for(var cell:cells){
                var actual=orbit.getBlockState(station.anchor().offset(cell.local()));
                if(StationTemplate.matchesCell(station,cell,actual))continue;
                if(!actual.isAir())return false;
                needed.merge(cell.state().getBlock().asItem(),1,Integer::sum);
            }
            if(needed.isEmpty()&&StationTemplate.structureIntact(orbit,station))return false;
            needed.merge(HvContent.SEAL.get(),4,Integer::sum);shipment.energy=500_000;
        }
        if(HvCargo.payload(needed.values().stream().mapToInt(Integer::intValue).sum(),shipment.fuel,shipment.oxidizer)>HvCargo.MAX_PAYLOAD)return false;
        var remainder=new ItemStack[source.getSlots()];
        for(int i=0;i<remainder.length;i++)remainder[i]=source.getStackInSlot(i).copy();
        for(var entry:needed.entrySet()){
            int count=entry.getValue();
            for(int i=0;i<remainder.length&&count>0;i++)if(remainder[i].is(entry.getKey())){
                int take=Math.min(count,remainder[i].getCount());
                if(!ItemHandlerHelper.insertItemStacked(shipment.cargo,remainder[i].copyWithCount(take),false).isEmpty())return false;
                remainder[i].shrink(take);count-=take;
            }
            if(count>0)return false;
        }
        if(power.energyContainer.getEnergyStored()<shipment.energy||drain(fuelHatch,fuelId,shipment.fuel,true)!=shipment.fuel
                ||drain(oxygenHatch,"gtceu:liquid_oxygen",shipment.oxidizer,true)!=shipment.oxidizer)return false;
        // All inventories and ports belong to this formed machine; commit on the server thread.
        power.energyContainer.removeEnergy(shipment.energy);
        drain(fuelHatch,fuelId,shipment.fuel,false);drain(oxygenHatch,"gtceu:liquid_oxygen",shipment.oxidizer,false);
        for(int i=0;i<remainder.length;i++)source.setStackInSlot(i,remainder[i]);
        shipments.put(shipment.ship,shipment);incomingByStation.put(shipment.station,shipment);setDirty();return true;
    }
    private static int drain(FluidHatchPartMachine hatch,String id,int amount,boolean simulate){
        if(amount==0)return 0;var fluid=ForgeRegistries.FLUIDS.getValue(ResourceLocation.parse(id));
        return hatch==null||fluid==null?0:hatch.tank.drainInternal(new FluidStack(fluid,amount),simulate?FluidAction.SIMULATE:FluidAction.EXECUTE).getAmount();
    }
    public boolean launched(HvRocketEntity rocket){
        var s=shipments.get(rocket.getUUID());if(!matches(s,rocket)||s.phase!=Phase.PREPARED||rocket.missionId()==null)return false;
        s.mission=rocket.missionId();s.phase=Phase.FLYING;
        if (rocket.level() instanceof ServerLevel level) {
            var destination = StationData.get(level.getServer()).station(s.station);
            if (destination != null) destination.wake();
        }
        setDirty();return true;
    }
    public void held(HvRocketEntity rocket){
        Shipment s=shipments.get(rocket.getUUID());
        if(matches(s,rocket)&&s.phase==Phase.FLYING&&rocket.computer().phase()==HvFlightComputer.Phase.PAD
                &&!rocket.computer().verifiedFlight()&&rocket.transfers()==0){s.phase=Phase.PREPARED;s.mission=null;setDirty();}
    }
    public boolean deliver(HvRocketEntity rocket){
        if(!(rocket.level() instanceof ServerLevel level))return false;
        Shipment cargo=shipments.get(rocket.getUUID());
        if(!matches(cargo,rocket)||cargo.mission==null||!cargo.mission.equals(rocket.missionId()))return false;
        if(cargo.phase==Phase.DELIVERED)return true;
        if(cargo.phase!=Phase.FLYING||!rocket.docked()||!rocket.getPassengers().isEmpty()
                ||!level.dimension().equals(StationService.host(level.getServer())))return false;
        var station=StationData.get(level.getServer()).station(cargo.station);
        var flight=HvProgramData.get(level.getServer()).mission(cargo.mission);
        if(!authorized(station,cargo.purpose,cargo.owner)||!station.orbiting("earth")||flight==null||!flight.orbit||!flight.flight
                ||!flight.owner.equals(cargo.owner)||!flight.entity.equals(cargo.ship)||flight.crewed)return false;
        if(cargo.purpose==HvMissionPurpose.REPAIR&&!repair(level,station,cargo)){
            cargo.attempts++;station.failure=cargo.failure;setDirty();StationData.get(level.getServer()).setDirty();
            if(cargo.attempts<120)return false;
            cargo.failure="Repair stopped after 120 seconds; unused cargo returning";
        }
        if (cargo.purpose == HvMissionPurpose.TANKER) {
            if (!targetAllowed(station, cargo.purpose, cargo.owner)
                    || !station.docked.contains(cargo.ship) || !StationPassengerPorts.hullReady(level, station, StationBerths.Port.F1)
                    || !StationBerths.get(level.getServer()).transferFuel(station.id, cargo.ship, null)) return false;
            clearTanker(cargo);
        }
        boolean accepted = cargo.purpose == HvMissionPurpose.REPAIR && cargo.failure.isEmpty();
        if(cargo.purpose==HvMissionPurpose.SUPPLY){
            for(int i=0;i<cargo.cargo.getSlots();i++){
                ItemStack stack=cargo.cargo.getStackInSlot(i);
                while(stack.is(LunarContent.SUPPLY_CARTRIDGE.get())&&!stack.isEmpty()&&(station.oxygen<18000||station.absorber<18000)){
                    accepted = true;
                    stack.shrink(1);station.oxygen=Math.min(18000,station.oxygen+1800);station.absorber=Math.min(18000,station.absorber+1800);
                }
            }
            int fuel=(int)Math.min(cargo.fuel,Math.max(0,200000-station.fuel));
            int oxidizer=(int)Math.min(cargo.oxidizer,Math.max(0,360000-station.oxidizer));
            accepted |= fuel > 0 || oxidizer > 0;
            station.fuel+=fuel;station.oxidizer+=oxidizer;cargo.fuel-=fuel;cargo.oxidizer-=oxidizer;
        }
        long energy=(long)Math.min(cargo.energy,Math.max(0,station.capacity()-station.energy));
        station.energy+=energy;cargo.energy-=energy;
        // A return with the entire manifest still aboard is not a successful supply receipt.
        if (accepted || cargo.purpose == HvMissionPurpose.SUPPLY && energy > 0)
            HvProgramData.get(level.getServer()).signCargo(cargo.mission);
        station.failure=cargo.failure;station.revision++;cargo.phase=Phase.DELIVERED;
        incomingByStation.remove(cargo.station,cargo);
        setDirty();StationData.get(level.getServer()).setDirty();return true;
    }
    private static boolean repair(ServerLevel level,StationData.Station station,Shipment cargo){
        if(!cargo.toolsUsed){if(!take(cargo.cargo,HvContent.SEAL.get(),4)){cargo.failure="Repair seals missing";return false;}cargo.toolsUsed=true;}
        int work=0;
        for(var cell:StationTemplate.repairCells(station)){
            var pos=station.anchor().offset(cell.local());if(!level.hasChunkAt(pos)){cargo.failure="Repair area not loaded";return false;}
            var actual=level.getBlockState(pos);
            if(StationTemplate.matchesCell(station,cell,actual)){
                continue;
            }
            if(!actual.isAir()){cargo.failure="Repair obstructed at "+pos.toShortString();return false;}
            if(cargo.energy<1000){cargo.failure="Repair work energy exhausted";return false;}
            if(!take(cargo.cargo,cell.state().getBlock().asItem(),1)){
                var lower = StationTemplate.hatch(station);
                if (station.stacked() || !(pos.equals(lower) || pos.equals(lower.above()))
                        || !StationService.takeLegacyDoor(cargo.cargo)) {
                    cargo.failure="Missing replacement at "+pos.toShortString();return false;
                }
                var other = pos.equals(lower) ? lower.above() : lower;
                if (level.getBlockState(other).isAir()) level.setBlock(other,cell.state(),2);
            }
            level.setBlock(pos,cell.state(),2);var machine=MetaMachine.getMachine(level,pos);if(machine!=null)machine.setFrontFacing(Direction.NORTH);
            cargo.energy-=1000;
            if(++work>=8){cargo.failure="Repair in progress";return false;}
        }
        if(!StationTemplate.matches(level,station)){cargo.failure="Clear the pressure vessel interior and close the hatch";return false;}
        var machine=MetaMachine.getMachine(level,station.core());
        if(!(machine instanceof StationMachine core)){cargo.failure="Station controller missing";return false;}
        core.checkPatternWithLock();if(!core.isFormed()){cargo.failure="Station structure awaiting formation";return false;}
        station.status=StationData.Status.READY;cargo.failure="";return true;
    }
    private static boolean take(ItemStackHandler cargo,Item item,int count){
        if(StationService.count(cargo,item)<count)return false;
        for(int i=0;i<cargo.getSlots()&&count>0;i++)if(cargo.getStackInSlot(i).is(item))count-=cargo.extractItem(i,count,false).getCount();
        return true;
    }
    public List<ItemStack> returnItems(HvRocketEntity rocket){
        Shipment s=shipments.get(rocket.getUUID());if(!matches(s,rocket)||s.phase==Phase.RECOVERED||s.phase==Phase.LOST)return List.of();
        List<ItemStack> result=new ArrayList<>();for(int i=0;i<s.cargo.getSlots();i++)if(!s.cargo.getStackInSlot(i).isEmpty())result.add(s.cargo.getStackInSlot(i).copy());return result;
    }
    public boolean refundResources(HvRocketEntity rocket,EnergyHatchPartMachine power,FluidHatchPartMachine fuel,FluidHatchPartMachine oxygen){
        Shipment s=shipments.get(rocket.getUUID());if(s==null)return true;
        if(!matches(s,rocket)||(s.phase!=Phase.PREPARED&&s.phase!=Phase.DELIVERED))return false;
        reconcileTanker(rocket, s);
        if(s.energy>0&&(power==null||power.energyContainer.getEnergyCapacity()-power.energyContainer.getEnergyStored()<s.energy))return false;
        if(fill(fuel,s.fuelId,s.fuel,true)!=s.fuel||fill(oxygen,"gtceu:liquid_oxygen",s.oxidizer,true)!=s.oxidizer)return false;
        if(s.energy>0)power.energyContainer.addEnergy(s.energy);
        fill(fuel,s.fuelId,s.fuel,false);fill(oxygen,"gtceu:liquid_oxygen",s.oxidizer,false);
        s.energy=0;s.fuel=0;s.oxidizer=0;setDirty();return true;
    }
    private static int fill(FluidHatchPartMachine hatch,String id,int amount,boolean simulate){
        if(amount==0)return 0;var fluid=ForgeRegistries.FLUIDS.getValue(ResourceLocation.parse(id));
        return hatch==null||fluid==null?0:hatch.tank.fillInternal(new FluidStack(fluid,amount),simulate?FluidAction.SIMULATE:FluidAction.EXECUTE);
    }
    public void recovered(HvRocketEntity rocket){
        Shipment s=shipments.get(rocket.getUUID());if(!matches(s,rocket))return;
        if(s.phase==Phase.PREPARED||s.phase==Phase.DELIVERED){s.phase=Phase.RECOVERED;s.cargo=null;incomingByStation.remove(s.station,s);setDirty();}
    }
    public void lost(HvRocketEntity rocket){
        Shipment s=shipments.get(rocket.getUUID());if(!matches(s,rocket)||s.phase==Phase.RECOVERED||s.phase==Phase.LOST)return;
        s.phase=Phase.LOST;s.cargo=null;s.energy=0;s.fuel=0;s.oxidizer=0;s.failure="Vehicle lost";incomingByStation.remove(s.station,s);setDirty();
    }
    public void abort(HvRocketEntity rocket,String reason){
        Shipment s=shipments.get(rocket.getUUID());
        if(!matches(s,rocket)||s.phase!=Phase.FLYING||!Objects.equals(s.mission,rocket.missionId()))return;
        reconcileTanker(rocket, s);
        s.phase=Phase.DELIVERED;s.failure=reason;incomingByStation.remove(s.station,s);setDirty();
    }

    private void reconcileTanker(HvRocketEntity rocket, Shipment cargo) {
        if (cargo.purpose != HvMissionPurpose.TANKER || !(rocket.level() instanceof ServerLevel level)
                || !StationBerths.get(level.getServer()).tankerDelivered(cargo.station, cargo.ship)) return;
        clearTanker(cargo);
        setDirty();
    }

    private static void clearTanker(Shipment cargo) {
        cargo.fuel = cargo.oxidizer = 0;
        cargo.energy = 0;
    }
    private static StationLogistics load(CompoundTag root){
        if(root.getInt("Schema")!=1)throw new IllegalStateException("Unsupported station logistics schema");
        StationLogistics data=new StationLogistics();
        for(Tag value:root.getList("Shipments",Tag.TAG_COMPOUND)){
            CompoundTag t=(CompoundTag)value;Shipment s=new Shipment();s.ship=t.getUUID("Ship");s.owner=t.getUUID("Owner");s.station=t.getUUID("Station");s.mission=t.hasUUID("Mission")?t.getUUID("Mission"):null;
            s.purpose=HvMissionPurpose.valueOf(t.getString("Purpose"));s.phase=Phase.valueOf(t.getString("Phase"));s.fuelId=t.getString("FuelId");s.failure=t.getString("Failure");s.energy=t.getLong("Energy");s.fuel=t.getInt("Fuel");s.oxidizer=t.getInt("Oxidizer");s.attempts=t.getInt("Attempts");s.toolsUsed=t.getBoolean("ToolsUsed");
            if (s.phase == Phase.RECOVERED || s.phase == Phase.LOST) s.cargo = null;
            else s.cargo.deserializeNBT(t.getCompound("Cargo"));
            if (s.purpose == HvMissionPurpose.TANKER && (!TankerDepot.FUEL.equals(s.fuelId)
                    || (s.phase == Phase.FLYING || s.phase == Phase.PREPARED)
                    && (s.fuel != TankerDepot.FUEL_MB || s.oxidizer != TankerDepot.LOX_MB || s.energy != TankerDepot.POWER)))
                throw new IllegalStateException("Invalid tanker shipment");
            if(!s.purpose.logistics()||s.energy<0||s.energy>1_000_000||s.fuel<0||s.fuel>8000||s.oxidizer<0||s.oxidizer>14400
                    ||s.attempts<0||s.cargo!=null&&s.cargo.getSlots()!=64||data.shipments.putIfAbsent(s.ship,s)!=null)throw new IllegalStateException("Invalid station shipment");
            if((s.phase==Phase.PREPARED||s.phase==Phase.FLYING)&&data.incomingByStation.putIfAbsent(s.station,s)!=null)throw new IllegalStateException("Overlapping station shipments");
        }
        return data;
    }
    @Override public CompoundTag save(CompoundTag root){
        root.putInt("Schema",1);ListTag list=new ListTag();
        for(Shipment s:shipments.values()){
            CompoundTag t=new CompoundTag();t.putUUID("Ship",s.ship);t.putUUID("Owner",s.owner);t.putUUID("Station",s.station);if(s.mission!=null)t.putUUID("Mission",s.mission);
            t.putString("Purpose",s.purpose.name());t.putString("Phase",s.phase.name());t.putString("FuelId",s.fuelId);t.putString("Failure",s.failure);t.putLong("Energy",s.energy);t.putInt("Fuel",s.fuel);t.putInt("Oxidizer",s.oxidizer);t.putInt("Attempts",s.attempts);t.putBoolean("ToolsUsed",s.toolsUsed);
            if (s.cargo != null) t.put("Cargo", s.cargo.serializeNBT());
            list.add(t);
        }
        root.put("Shipments",list);return root;
    }
}
