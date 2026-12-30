package cn.minerealms.ImmersiveAstra.hv.gt;

import com.gregtechceu.gtceu.api.GTValues;

import cn.minerealms.ImmersiveAstra.freight.FreightData;

import cn.minerealms.ImmersiveAstra.hv.*;
import cn.minerealms.ImmersiveAstra.station.*;
import cn.minerealms.ImmersiveAstra.lunar.LunarContent;
import cn.minerealms.ImmersiveAstra.lunar.LunarResearchData;
import cn.minerealms.ImmersiveAstra.platform.forge.CelestialService;
import cn.minerealms.ImmersiveAstra.propulsion.PropellantPackaging;
import cn.minerealms.ImmersiveAstra.ui.ControlPanel;
import cn.minerealms.ImmersiveAstra.launch.gt.ServiceHatches;
import static cn.minerealms.ImmersiveAstra.launch.gt.ServiceHatches.Role.*;
import cn.minerealms.ImmersiveAstra.ui.FlightProcedure;
import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.*;
import com.lowdragmc.lowdraglib.gui.modular.IUIHolder;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.widget.*;
import com.lowdragmc.lowdraglib.syncdata.annotation.*;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;

/** Actual GT structures own inventories/power; mission state is not an assembler recipe. */
public final class HvGroundMachine extends MultiblockControllerMachine implements IDisplayUIMachine {
    public enum Kind { LP0, LP1, LP2, LP3, TEST, TELEMETRY, SOLAR }
    private static final ManagedFieldHolder FIELDS=new ManagedFieldHolder(HvGroundMachine.class,MultiblockControllerMachine.MANAGED_FIELD_HOLDER);
    private final Kind kind;
    private TickableSubscription subscription;
    @Persisted private UUID actor,craftId,padId;
    @Persisted @DescSynced private String status="unformed";
    @Persisted private boolean loading,pendingLaunch,running;
    @Persisted @DescSynced private int workTicks;
    @Persisted private CompoundTag analysisStack=new CompoundTag();
    @Persisted @DescSynced private String researchMode="";
    @Persisted private long generatedEu,spentEu;
    @Persisted private int spentFuel,spentOxygen;
    @Persisted private double solarCarry;
    @DescSynced private long currentPower;
    @DescSynced private double solarRate;
    @Persisted private UUID targetStation;
    @Persisted private CompoundTag workflowReceipts = new CompoundTag();
    @Persisted private boolean constructionMission;
    @Persisted @DescSynced private String serviceMission="";

    public HvGroundMachine(IMachineBlockEntity holder,Kind kind){super(holder);this.kind=kind;}
    @Override public ManagedFieldHolder getFieldHolder(){return FIELDS;}
    public Kind kind(){return kind;}
    public HvVehicle vehicle() {
        return switch (kind) {
            case LP1 -> HvVehicle.L10;
            case LP2 -> HvVehicle.C20;
            case LP3 -> HvVehicle.H40;
            default -> HvVehicle.P01;
        };
    }
    public boolean freightCarrier() { return kind == Kind.LP2 || kind == Kind.LP3; }
    public boolean launchPad() { return kind == Kind.LP0 || kind == Kind.LP1 || freightCarrier(); }
    static int portTier(Kind kind) { return kind == Kind.LP3 ? GTValues.IV : GTValues.HV; }
    private com.gregtechceu.gtceu.api.pattern.BlockPattern legacyPattern;
    private com.gregtechceu.gtceu.api.pattern.BlockPattern rightApronPattern;
    public HvLayout layout() {
        return switch (kind) {
            case LP0, LP1, LP2 -> {
                var pad = HvLayout.pad(vehicle());
                var frame = com.gregtechceu.gtceu.common.data.GTBlocks.CASING_STEEL_SOLID.get();
                var front = getFrontFacing();
                if (ServiceHatches.legacyFront(getLevel(), getPos(), front, pad.width() / 2,
                        pad.width() - 1 - pad.width() / 2, 1, frame)) yield pad.legacy();
                if (kind == Kind.LP2) {
                    var previous = pad.rightApron();
                    var wall = getPos().relative(front.getOpposite(), -previous.controllerZ());
                    if (ServiceHatches.legacyFront(getLevel(), wall, front, previous.controllerX(),
                            previous.width() - 1 - previous.controllerX(), 1, frame)) yield previous;
                }
                yield pad;
            }
            case LP3 -> HvLayout.pad(HvVehicle.H40);
            case TEST -> HvLayout.testStand();
            case TELEMETRY -> HvLayout.telemetry();
            case SOLAR -> HvLayout.photovoltaic();
        };
    }

    @Override public com.gregtechceu.gtceu.api.pattern.BlockPattern getPattern() {
        var layout = layout();
        if (!layout.apron() && (kind == Kind.LP0 || kind == Kind.LP1 || kind == Kind.LP2)) {
            if (legacyPattern == null) legacyPattern = HvMachines.pattern(getDefinition(), layout);
            return legacyPattern;
        }
        if (kind == Kind.LP2 && layout.side() == HvLayout.Apron.RIGHT) {
            if (rightApronPattern == null) rightApronPattern = HvMachines.pattern(getDefinition(), layout);
            return rightApronPattern;
        }
        return super.getPattern();
    }

    public String status(){return status;}
    public long generatedEu(){return generatedEu;}
    public long currentPower(){return currentPower;}
    public long spentEu(){return spentEu;}
    public int spentFuel(){return spentFuel;}
    public int spentOxygen(){return spentOxygen;}
    public boolean busy(){return running||loading||pendingLaunch;}
    private HvMissionPurpose purpose(){return constructionMission?HvMissionPurpose.CONSTRUCTION:serviceMission.isEmpty()?HvMissionPurpose.CREW:HvMissionPurpose.valueOf(serviceMission);}
    public BlockPos world(int x, int y, int z) {
        var layout = layout();
        Direction front = getFrontFacing();
        return getPos().relative(front.getClockWise(), x - layout.controllerX()).above(y - 1)
                .relative(front.getOpposite(), z - layout.controllerZ());
    }
    public Vec3 padOrigin(){BlockPos middle=world(layout().width()/2,0,layout().depth()/2);return new Vec3(middle.getX()+.5,middle.getY(),middle.getZ()+.5);}
    private <T extends MetaMachine> T part(ServiceHatches.Role role, Class<T> type) {
        return role.installed(getParts(), portTier(kind)).stream().filter(type::isInstance).map(type::cast).findFirst().orElse(null);
    }
    public ItemBusPartMachine input() { return part(INPUT, ItemBusPartMachine.class); }
    public ItemBusPartMachine output() { return part(OUTPUT, ItemBusPartMachine.class); }
    public EnergyHatchPartMachine energy() { return part(kind == Kind.SOLAR ? POWER_OUT : POWER_IN, EnergyHatchPartMachine.class); }
    public FluidHatchPartMachine fluid(int index) {
        var ports = FLUID_IN.installed(getParts(), portTier(kind)).stream().map(FluidHatchPartMachine.class::cast).toList();
        if (ports.size() != 2) return null;
        var left = ports.get(0);
        var right = ports.get(1);
        int leftRole = fluidRole(left), rightRole = fluidRole(right);
        // A configured or filled port determines its function, regardless of the side it was placed on.
        boolean swap = leftRole > rightRole && (leftRole == 1 || rightRole == -1);
        return (index == 0) == swap ? right : left;
    }

    private static int fluidRole(FluidHatchPartMachine part) {
        for (int slot = 0; slot < part.tank.getTanks(); slot++) {
            var fluid = part.tank.getFluidInTank(slot);
            if (fluid.isEmpty()) continue;
            var id = net.minecraftforge.registries.ForgeRegistries.FLUIDS.getKey(fluid.getFluid());
            if (id != null && (id.getPath().equals("liquid_oxygen") || id.getPath().equals("oxygen"))) return 1;
            return -1;
        }
        return 0;
    }

    public HvRocketEntity craft(){
        if(craftId==null||!(getLevel() instanceof ServerLevel level))return null;
        for(ServerLevel world:level.getServer().getAllLevels())if(world.getEntity(craftId) instanceof HvRocketEntity r)return r;
        return null;
    }

    /** Uses the ordinary pad assembly path and its research, inventory and clearance checks. */
    public HvRocketEntity assembleFreight(UUID owner, UUID station) {
        if (!freightCarrier() || !isFormed() || busy() || craftId != null
                || !(getLevel() instanceof ServerLevel level)
                || !StationLogistics.targetAllowed(StationData.get(level.getServer()).station(station),
                        HvMissionPurpose.FREIGHT, owner)) return null;
        targetStation = station;
        constructionMission = false;
        serviceMission = HvMissionPurpose.FREIGHT.name();
        onChanged();
        return action("assemble", owner) ? craft() : null;
    }

    public Object lp2Reading(UUID owner, String pin) {
        if (!(getLevel() instanceof ServerLevel level)
                || !cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets.controls(level, getPos(), owner)
                || getOwnerUUID() != null && !owner.equals(getOwnerUUID())) return null;
        if (!isFormed()) return "value".equals(pin) ? "unformed" : null;
        var ship = craft();
        if (ship != null && !owner.equals(ship.owner())) return null;
        var power = energy();
        var fuelIn = fluid(0);
        var oxygenIn = fluid(1);
        return switch (pin) {
            case "purpose" -> ship == null ? null : ship.missionPurpose().name().toLowerCase(java.util.Locale.ROOT);
            case "energy" -> power == null ? null : power.energyContainer.getEnergyStored();
            case "fuel" -> fuelIn == null ? null : (long) drain(0, selectedFuel(), Integer.MAX_VALUE, true);
            case "oxygen" -> oxygenIn == null ? null : (long) drain(1, "gtceu:liquid_oxygen", Integer.MAX_VALUE, true);
            case "value" -> {
                if (power == null || input() == null || fuelIn == null || oxygenIn == null) yield "offline";
                if (!power.isWorkingEnabled() || power.energyContainer.getEnergyStored() <= 0) yield "unpowered";
                if (!input().isWorkingEnabled() || !fuelIn.isWorkingEnabled() || !oxygenIn.isWorkingEnabled()
                        || output() != null && !output().isWorkingEnabled() || !clearAirspace()) yield "blocked";
                yield status();
            }
            default -> null;
        };
    }

    public record WorkflowReceipt(boolean accepted, UUID ship, String status) {}

    public WorkflowReceipt workflowCommand(String command, UUID owner, UUID destination, UUID request) {
        if (!(getLevel() instanceof ServerLevel level) || !isFormed()
                || !cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets.controls(level, getPos(), owner)
                || !launchPad()) {
            return new WorkflowReceipt(false, null, "unauthorized");
        }
        String key = request.toString();
        if (workflowReceipts.hasUUID(key)) return new WorkflowReceipt(true, workflowReceipts.getUUID(key), "accepted");
        var ship = craft();
        if (command.startsWith("lp2_")) {
            if (kind != Kind.LP2 || ship != null || craftId != null || busy())
                return new WorkflowReceipt(false, null, "carrier_busy");
            var selected = switch (command) {
                case "lp2_construct" -> HvMissionPurpose.CONSTRUCTION;
                case "lp2_supply" -> HvMissionPurpose.SUPPLY;
                case "lp2_repair" -> HvMissionPurpose.REPAIR;
                default -> null;
            };
            if (selected == null) return new WorkflowReceipt(false, null, "unsupported_flight");
            if (selected == HvMissionPurpose.CONSTRUCTION) {
                if (destination != null || !action("new_station", owner))
                    return new WorkflowReceipt(false, null, "target_unavailable");
            } else {
                var station = destination == null ? null : StationData.get(level.getServer()).station(destination);
                if (!StationLogistics.targetAllowed(station, selected, owner, StationService.launchBody(level.getServer(), level.dimension())))
                    return new WorkflowReceipt(false, null, "target_unavailable");
                targetStation = destination;
                constructionMission = false;
                serviceMission = selected.name();
                onChanged();
            }
            if (!action("assemble", owner)) return new WorkflowReceipt(false, null, status);
            var assembled = craft();
            if (assembled == null) return new WorkflowReceipt(false, null, "carrier_busy");
            rememberWorkflow(key, assembled.getUUID());
            return new WorkflowReceipt(true, assembled.getUUID(), status);
        }
        if ("assemble".equals(command) && kind == Kind.LP3) {
            return new WorkflowReceipt(false, null, "freight_not_authorized");
        }
        if ("assemble".equals(command) && kind == Kind.LP2) {
            if (ship != null || destination == null || !StationLogistics.targetAllowed(
                    StationData.get(level.getServer()).station(destination), HvMissionPurpose.UNCREWED_TEST, owner)) {
                return new WorkflowReceipt(false, null, "target_unavailable");
            }
            targetStation = destination;
            constructionMission = false;
            serviceMission = HvMissionPurpose.UNCREWED_TEST.name();
        } else if ("launch".equals(command)) {
            if (ship != null && kind == Kind.LP2 && (ship.missionPurpose() == HvMissionPurpose.CONSTRUCTION
                    || ship.missionPurpose() == HvMissionPurpose.SUPPLY || ship.missionPurpose() == HvMissionPurpose.REPAIR)) {
                if (!StationLogistics.authorized(StationData.get(level.getServer()).station(ship.stationId()), ship.missionPurpose(), owner))
                    return new WorkflowReceipt(false, null, "unauthorized");
                if (destination == null) destination = ship.stationId();
            }
            if (ship == null || !ship.missionPurpose().uncrewed()
                    || freightCarrier() && (destination == null || !destination.equals(ship.stationId()))) {
                return new WorkflowReceipt(false, null, "target_or_crew");
            }
        }
        if (!action(command, owner)) return new WorkflowReceipt(false, null, status);
        var result = craft();
        UUID resultId = result == null ? null : result.getUUID();
        if (resultId != null) rememberWorkflow(key, resultId);
        return new WorkflowReceipt(true, resultId, status);
    }

    private void rememberWorkflow(String key, UUID id) {
        if (workflowReceipts.size() >= 128) workflowReceipts.remove(workflowReceipts.getAllKeys().iterator().next());
        workflowReceipts.putUUID(key, id);
        onChanged();
    }

    public boolean freightMissing(UUID ship) {
        return ship != null && !ship.equals(craftId) && getLevel() instanceof ServerLevel level
                && HvProgramData.get(level.getServer()).missions().stream().noneMatch(m -> ship.equals(m.entity) && m.active);
    }
    public HvPadEntity pad(){return padId!=null&&getLevel() instanceof ServerLevel server&&server.getEntity(padId) instanceof HvPadEntity p?p:null;}
    @Override public void onLoad(){super.onLoad();if(!getLevel().isClientSide&&subscription==null)subscription=subscribeServerTick(this::tickMachine);}
    @Override public void onUnload(){if(subscription!=null){subscription.unsubscribe();subscription=null;}if(pad()!=null)pad().activate(false);super.onUnload();}
    private long[] hatchCells;
    @Override public void onStructureFormed(){
        super.onStructureFormed();
        hatchCells = launchPad() ? ServiceHatches.positions(getParts(), portTier(kind)) : null;
        status="ready";onChanged();
    }
    @Override public void onStructureInvalid(){
        hatchCells=null;loading=false;pendingLaunch=false;if(craft()!=null)craft().hold();if(pad()!=null)pad().activate(false);status="unformed";onChanged();super.onStructureInvalid();
    }
    @Override public void onPartUnload(){if(isFormed())onStructureInvalid();super.onPartUnload();}
    private void tickMachine(){
        if(!isFormed())return;
        if(launchPad()){
            ensurePad();HvRocketEntity craft=craft();
            if(releaseCompletedDelivery(craft))return;
            if(craft!=null){
                if(loading&&craft.computer().phase()==HvFlightComputer.Phase.PAD)load(craft);
                if(pendingLaunch&&craft.computer().phase()==HvFlightComputer.Phase.PAD){
                    workTicks++;var mechanism=pad();
                    if(vehicle()==HvVehicle.C20){
                        if(mechanism==null||!mechanism.active()||workTicks>1200){pendingLaunch=false;if(mechanism!=null)mechanism.resetAccess();status="launch_mechanism_timeout";onChanged();}
                        else if(workTicks>=60&&mechanism.launchReady()){pendingLaunch=false;if(clearAirspace()&&craft.launch(actor))status="flying";else{mechanism.resetAccess();status="launch_rejected";}onChanged();}
                        else if(workTicks%20==0){status=mechanism.liftBlocked()?"lift_blocked":"retracting";onChanged();}
                    }else{
                        if(mechanism!=null)mechanism.retract(true);
                        if(workTicks>=60){pendingLaunch=false;if(clearAirspace()&&craft.launch(actor))status="flying";else status="launch_rejected";onChanged();}
                    }
                }
                if(craft.computer().terminal())recover(craft);
            } else if(craftId!=null){
                var ledger=HvProgramData.get(((ServerLevel)getLevel()).getServer());
                boolean failed=ledger.missions().stream().anyMatch(m->craftId.equals(m.entity)&&!m.active&&!m.landed);
                if(failed){clearVehicle("flight_failed");}
                else status="vehicle_away";
            }
        } else if(kind==Kind.TEST)tickTest();
        else if(kind==Kind.TELEMETRY)tickAnalysis();
        else tickSolar();
    }
    private boolean releaseCompletedDelivery(HvRocketEntity craft){
        if(kind!=Kind.LP2||!constructionMission||craftId==null||targetStation==null||actor==null||!(getLevel() instanceof ServerLevel level))return false;
        var station=StationData.get(level.getServer()).station(targetStation);
        if(station==null||!station.owns(actor)||station.status!=StationData.Status.READY||station.cursor!=StationTemplate.cells(station).size()
                ||!craftId.equals(station.delivery)||!station.docked.contains(craftId))return false;
        var ledger=HvProgramData.get(level.getServer());
        var mission=craft!=null?ledger.mission(craft.missionId()):ledger.missions().stream().filter(m->craftId.equals(m.entity)).findFirst().orElse(null);
        if(mission==null||!mission.active||!craftId.equals(mission.entity)||!actor.equals(mission.owner)||mission.vehicle!=HvVehicle.C20
                ||!getPos().equals(mission.site)||!level.dimension().equals(mission.homeDimension)
                ||!StationService.host(level.getServer()).equals(mission.dimension)||!mission.orbit||!"ORBIT".equals(mission.phase)||mission.transfers<1)return false;
        if(craft!=null&&(craft.isRemoved()||craft.isDebris()||craft.vehicle()!=HvVehicle.C20||!actor.equals(craft.owner())
                ||!targetStation.equals(craft.stationId())||!getPos().equals(craft.controller())||!craft.docked()
                ||craft.computer().phase()!=HvFlightComputer.Phase.ORBIT||!craft.getPassengers().isEmpty()))return false;
        // Persisted station docking and mission records also recover pads whose ship is unloaded after a restart.
        clearVehicle("ready");return true;
    }
    private void ensurePad(){
        if (hatchCells == null) hatchCells = ServiceHatches.positions(getParts(), portTier(kind));
        HvPadEntity pad=pad();if(pad!=null){pad.setHatchCells(hatchCells);pad.activate(true);return;}
        if(padId!=null&&getLevel().getGameTime()%100!=0)return;
        pad=HvEntities.PAD.get().create(getLevel());if(pad==null)return;pad.setPos(padOrigin());pad.configure(vehicle(),getPos(),getFrontFacing().toYRot());
        pad.setHatchCells(hatchCells);
        if(getLevel().addFreshEntity(pad)){padId=pad.getUUID();onChanged();}
    }
    public boolean clearAirspace(){
        Vec3 origin=padOrigin();int half=vehicle()==HvVehicle.H40?6:vehicle()==HvVehicle.P01?3:4;
        for(BlockPos p:BlockPos.betweenClosed(BlockPos.containing(origin.x-half,origin.y+vehicle().padHeight+.3,origin.z-half),BlockPos.containing(origin.x+half,origin.y+vehicle().padHeight+vehicle().height+3,origin.z+half)))
            if(!getLevel().hasChunkAt(p)||!getLevel().getBlockState(p).isAir())return false;
        return true;
    }
    public boolean launchTanker(net.minecraft.server.level.ServerPlayer pilot, UUID target) {
        var ship = craft();
        var actor = pilot.getUUID();
        if (kind != Kind.LP2 || !isFormed() || busy() || ship == null || !ship.loaded()
                || getOwnerUUID() != null && !actor.equals(getOwnerUUID())
                || ship.isVehicle() || ship.hasLuggage() || !TankerDepot.FUEL.equals(ship.fuelId())
                || ship.missionPurpose() == HvMissionPurpose.FREIGHT || constructionMission
                || StationLogistics.get(pilot.server).prepared(ship) && (ship.missionPurpose() != HvMissionPurpose.TANKER || !target.equals(ship.stationId()))
                || !ship.configureStation(actor, target, HvMissionPurpose.TANKER)) return false;
        targetStation = target;
        serviceMission = HvMissionPurpose.TANKER.name();
        onChanged();
        return action("launch", actor);
    }

    public boolean action(String command,UUID actor){
        if(!(getLevel() instanceof ServerLevel server)||!isFormed()||actor==null)return false;
        if(command.equals("hold")){HvRocketEntity rocket=craft();if(rocket!=null&&!actor.equals(rocket.owner()))return false;loading=false;pendingLaunch=false;if(rocket!=null)rocket.hold();if(pad()!=null)pad().resetAccess();status="held";onChanged();return true;}
        if(busy())return false;
        switch(command){
            case "assemble", "assemble_thaumic_ev", "assemble_starlight_ev", "assemble_thaumic_iv", "assemble_starlight_iv": {
                if(!launchPad())return false;
                if(!getLevel().dimension().equals(net.minecraft.world.level.Level.OVERWORLD)
                        && (kind != Kind.LP2 || StationService.launchBody(server.getServer(),server.dimension()) == null)) {
                    status="earth_only";return false;
                }
                if(craftId!=null||!clearAirspace()||!HvProgramData.get(server.getServer()).mayLaunch(actor,vehicle())){status="need_research_or_clearance";return false;}
                HvPropulsion propulsion=switch(command){
                    case "assemble_thaumic_ev"->HvPropulsion.THAUMIC_EV_V1;
                    case "assemble_starlight_ev"->HvPropulsion.STARLIGHT_EV_V1;
                    case "assemble_thaumic_iv"->HvPropulsion.THAUMIC_IV_V1;
                    case "assemble_starlight_iv"->HvPropulsion.STARLIGHT_IV_V1;
                    default->HvPropulsion.CHEMICAL;
                };
                var feed = input();
                if (feed == null) return false;
                var inventory = feed.getInventory();
                ItemStack packageStack = ItemStack.EMPTY;
                int slot = -1;
                for (int i = 0; i < inventory.getSlots(); i++) {
                    var candidate = inventory.getStackInSlot(i);
                    if (candidate.getItem() instanceof FueledFlightKit kit && kit.vehicle == vehicle()
                            && kit.propulsion == propulsion) {
                        packageStack = candidate;
                        slot = i;
                        break;
                    }
                }
                int engineSlot=-1;
                if(propulsion.arcane()){
                    if(kind!=Kind.LP1||!ArcaneContent.enabled(propulsion)||!HvProgramData.get(server.getServer()).progress(actor).orbital){
                        status="need_arcane_research";onChanged();return false;
                    }
                    if (packageStack.isEmpty()) {
                        engineSlot=find(ArcaneContent.engine(propulsion));
                        if(engineSlot<0){status="need_arcane_engine";onChanged();return false;}
                    }
                }
                if (slot < 0) slot = find(FueledFlightKit.dryKit(vehicle()));
                if(slot<0){status="need_kit";return false;}
                HvRocketEntity rocket=HvEntities.ROCKET.get().create(server);if(rocket==null)return false;
                rocket.initialize(vehicle(),actor,getPos(),padOrigin().add(0,vehicle().padHeight,0),getFrontFacing().toYRot(),propulsion);
                if(freightCarrier()&&!rocket.configureStation(actor,targetStation,purpose())){status="select_station";return false;}
                if (!packageStack.isEmpty() && packageStack.getItem() instanceof FueledFlightKit kit
                        && !rocket.addResources(rocket.fuelCapacity(), rocket.oxygenCapacity(),
                        vehicle().batteryEu, kit.fuelId(packageStack))) return false;
                if(!server.addFreshEntity(rocket))return false;
                inventory.extractItemInternal(slot,1,false);
                if(engineSlot>=0)inventory.extractItemInternal(engineSlot,1,false);
                this.actor=actor;craftId=rocket.getUUID();status=rocket.loaded()?"loaded":"assembled";if(pad()!=null)pad().resetAccess();onChanged();return true;
            }
            case "load": {HvRocketEntity craft=craft();if(craft==null||!actor.equals(craft.owner())||craft.computer().phase()!=HvFlightComputer.Phase.PAD)return false;loading=true;status="loading";onChanged();return true;}
            case "unload": {
                var craft = craft();
                if (craft == null || !actor.equals(craft.owner()) || !craft.loaded()
                        || craft.computer().phase() != HvFlightComputer.Phase.PAD || craft.level() != server
                        || craft.missionPurpose() == HvMissionPurpose.FREIGHT
                        || craft.isVehicle() || craft.hasLuggage() || L10Relays.loaded(craft)
                        || StationLogistics.get(server.getServer()).prepared(craft)
                        || craft.missionPurpose() == HvMissionPurpose.CONSTRUCTION && StationService.hasPreparedConstruction(
                        StationData.get(server.getServer()).station(craft.stationId()), craft.getUUID())) return false;
                var result = List.of(FueledFlightKit.stack(craft.vehicle(), craft.computer().propulsion(), craft.fuelId()));
                if (!fitsOutput(result)) {
                    status = "output_full";
                    onChanged();
                    return false;
                }
                putOutput(result);
                craft.discard();
                clearVehicle("ready");
                return true;
            }
            case "new_station": {
                if(kind!=Kind.LP2||craftId!=null)return false;
                String body = StationService.launchBody(server.getServer(),server.dimension());
                if (body == null) return false;
                var data=StationData.get(server.getServer());
                var available=data.owned(actor).stream().filter(s->!s.archived&&!s.isElevator()
                        &&s.orbiting(body)&&s.status==StationData.Status.RESERVED&&s.delivery==null).findFirst().orElse(null);
                if (available == null) {
                    if (!data.hasRoom(actor, false) || !data.hasFreeSlot()) return false;
                    available = data.reserve(actor, "IA-H" + (data.count(actor,false)+1), body);
                }
                targetStation=available.id;constructionMission=true;serviceMission="";this.actor=actor;status="station_construction";onChanged();return true;
            }
            case "next_station": case "uncrewed_test": case "supply_station": case "repair_station": {
                if(kind!=Kind.LP2||craftId!=null)return false;
                HvMissionPurpose selected=switch(command){case "uncrewed_test"->HvMissionPurpose.UNCREWED_TEST;case "supply_station"->HvMissionPurpose.SUPPLY;case "repair_station"->HvMissionPurpose.REPAIR;default->HvMissionPurpose.CREW;};
                String body = StationService.launchBody(server.getServer(),server.dimension());
                var stations=StationData.get(server.getServer()).all().stream().filter(s->StationLogistics.targetAllowed(s,selected,actor,body)).toList();if(stations.isEmpty())return false;
                int index=-1;for(int i=0;i<stations.size();i++)if(stations.get(i).id.equals(targetStation))index=i;
                UUID preferred = selected == HvMissionPurpose.CREW ? StationData.get(server.getServer()).takeSelection(actor) : null;
                targetStation = preferred != null && stations.stream().anyMatch(s -> s.id.equals(preferred))
                        ? preferred : stations.get((index+1)%stations.size()).id;
                constructionMission=false;serviceMission=selected==HvMissionPurpose.CREW?"":selected.name();this.actor=actor;status="station_"+selected.name().toLowerCase(Locale.ROOT);onChanged();return true;
            }
            case "launch": {HvRocketEntity craft=craft();if(craft==null||!actor.equals(craft.owner())||!craft.loaded()||craft.computer().phase()!=HvFlightComputer.Phase.PAD)return false;
                if(craft.missionPurpose()==HvMissionPurpose.FREIGHT&&!FreightData.get(server.getServer()).permitsLaunch(server.getServer(),craft)){
                    status="freight_not_authorized";onChanged();return false;}
                if(vehicle()==HvVehicle.C20&&craft.missionPurpose()==HvMissionPurpose.CREW&&!HvProgramData.get(server.getServer()).mayCrew(actor)){status="need_crew_certificate";onChanged();return false;}
                if(vehicle()==HvVehicle.C20&&constructionMission){
                    var station=StationData.get(server.getServer()).station(craft.stationId());
                    if(station==null||input()==null)return false;
                    if(!StationService.hasPreparedConstruction(station,craft.getUUID())
                            &&!StationService.escrow(station,actor,craft.getUUID(),input().getInventory(),server.getServer())){
                        status="need_station_cargo";onChanged();return false;
                    }
                }
                if(vehicle()==HvVehicle.C20&&craft.missionPurpose().logistics()){
                    if(input()==null||!StationLogistics.get(server.getServer()).prepare(craft,input().getInventory(),energy(),fluid(0),fluid(1),craft.fuelId())){status="need_service_cargo";onChanged();return false;}
                }
                if(vehicle()==HvVehicle.C20&&(pad()==null||!pad().prepareLaunch())){status="bridge_occupied";onChanged();return false;}
                this.actor=actor;pendingLaunch=true;workTicks=0;status="retracting";onChanged();return true;}
            case "cancel_cargo": {
                HvRocketEntity craft=craft();var cargo=StationLogistics.get(server.getServer());
                if(craft==null||!actor.equals(craft.owner())||craft.computer().phase()!=HvFlightComputer.Phase.PAD)return false;
                if(craft.missionPurpose()==HvMissionPurpose.CONSTRUCTION){
                    var station=StationData.get(server.getServer()).station(craft.stationId());
                    var returns=StationService.constructionRefund(station,craft.getUUID());
                    if(returns.isEmpty())return false;
                    if(!fitsOutput(returns)){status="cargo_refund_full";onChanged();return false;}
                    putOutput(returns);StationService.cancelConstruction(station,server.getServer());status="cargo_cancelled";onChanged();return true;
                }
                if(!cargo.prepared(craft))return false;
                var returns=cargo.returnItems(craft);
                if(!fitsOutput(returns)||!cargo.refundResources(craft,energy(),fluid(0),fluid(1))){status="cargo_refund_full";onChanged();return false;}
                putOutput(returns);cargo.recovered(craft);status="cargo_cancelled";onChanged();return true;
            }
            case "test": {
                if(kind!=Kind.TEST||find(HvContent.GROUND_ARTICLE.get())<0)return false;
                researchMode="";this.actor=actor;input().getInventory().extractItemInternal(find(HvContent.GROUND_ARTICLE.get()),1,false);workTicks=0;running=true;status="pressure_test";onChanged();return true;
            }
            case "vacuum_test": {
                if(kind!=Kind.TEST||input()==null)return false;
                if(!server.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)){status="earth_only";onChanged();return false;}
                if(!HvProgramData.get(server.getServer()).progress(actor).orbital){status="need_orbital_research";onChanged();return false;}
                if(countInput(LunarContent.LIFE_SUPPORT.get())<1||countInput(HvContent.SEAL.get())<4){status="need_vacuum_components";onChanged();return false;}
                consumeInput(LunarContent.LIFE_SUPPORT.get(),1);consumeInput(HvContent.SEAL.get(),4);
                startResearch(actor,"vacuum","vacuum_test");return true;
            }
            case "crew_certify": {
                if(kind!=Kind.TELEMETRY)return false;
                if(!server.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)){status="earth_only";onChanged();return false;}
                if(!HvProgramData.get(server.getServer()).canCertifyCrew(actor)){status="need_uncrewed_c20_return";onChanged();return false;}
                startResearch(actor,"crew","crew_certifying");return true;
            }
            case "analyze_sample": {
                if(kind!=Kind.TELEMETRY||input()==null)return false;
                if(!server.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)){status="earth_only";onChanged();return false;}
                var ledger=LunarResearchData.get(server.getServer());
                for(int slot=0;slot<input().getInventory().getSlots();slot++){
                    if(!ledger.validSample(input().getInventory().getStackInSlot(slot),actor))continue;
                    analysisStack=input().getInventory().extractItemInternal(slot,1,false).save(new CompoundTag());
                    startResearch(actor,"sample","sample_analyzing");return true;
                }
                status="invalid_sample";onChanged();return false;
            }
            case "analyze": {
                if(kind!=Kind.TELEMETRY||input()==null)return false;
                for(int slot=0;slot<input().getInventory().getSlots();slot++){
                    ItemStack data=input().getInventory().getStackInSlot(slot);var m=HvProgramData.get(server.getServer()).validProof(data);
                    if(m==null||m.analyzed)continue;
                    researchMode="";this.actor=actor;analysisStack=input().getInventory().extractItemInternal(slot,1,false).save(new CompoundTag());workTicks=0;running=true;status="analyzing";onChanged();return true;
                }return false;
            }
            case "recover": {HvRocketEntity craft=craft();return craft!=null&&recover(craft);}
            default:return false;
        }
    }
    private int find(Item item){if(input()==null)return -1;for(int slot=0;slot<input().getInventory().getSlots();slot++)if(input().getInventory().getStackInSlot(slot).is(item))return slot;return -1;}
    private long takeEnergy(long requested){var hatch=energy();if(hatch==null)return 0;long got=hatch.energyContainer.removeEnergy(requested);spentEu+=got;if(got>0)onChanged();return got;}
    private int drain(int index,String id,int amount,boolean simulate){var hatch=fluid(index);var f=ForgeRegistries.FLUIDS.getValue(ResourceLocation.parse(id));if(hatch==null||f==null||amount<=0)return 0;return hatch.tank.drainInternal(new FluidStack(f,amount),simulate?IFluidHandler.FluidAction.SIMULATE:IFluidHandler.FluidAction.EXECUTE).getAmount();}
    public String selectedFuel(){
        // GTNN registers these fluids in gtceu. Pure fuels use the same explicit LOX budget;
        // mixed fuel is deliberately excluded to avoid charging its oxidizer twice.
        for(String id:PropellantPackaging.CHEMICAL_FUELS)if(drain(0,id,1,true)>0)return id;
        return PropellantPackaging.DEFAULT_FUEL;
    }
    private void load(HvRocketEntity craft){
        var propulsion=craft.computer().propulsion();
        if(!ArcaneContent.enabled(propulsion)){loading=false;status="need_arcane_research";onChanged();return;}
        String fuel=propulsion.arcane()?propulsion.fuelId():craft.fuelLoaded()>0?craft.fuelId():selectedFuel();
        int requested=Math.min(kind == Kind.LP3 ? 600 : 200,craft.fuelCapacity()-craft.fuelLoaded());
        int f=propulsion.arcane()?drainArcanePropellant(fuel,requested):drain(0,fuel,requested,false);
        int o=drain(1,"gtceu:liquid_oxygen",Math.min(kind == Kind.LP3 ? 1200 : 400,craft.oxygenCapacity()-craft.oxygenLoaded()),false);
        long e=takeEnergy(Math.min(kind == Kind.LP3 ? 30_720 : 7680,vehicle().batteryEu-craft.batteryLoaded()));
        if(!craft.addResources(f,o,e,fuel))throw new IllegalStateException("Ground loading transaction rejected");
        spentFuel+=f;spentOxygen+=o;
        if(craft.loaded()){loading=false;status="loaded";}
        else if(propulsion.arcane()&&f==0&&craft.fuelLoaded()<craft.fuelCapacity())status="need_arcane_fuel";
        else status="loading";
        onChanged();
    }
    private int drainArcanePropellant(String id,int requested){
        var hatch=fluid(0);
        var expected=ForgeRegistries.FLUIDS.getValue(ResourceLocation.parse(id));
        if(hatch==null||expected==null||requested<=0)return 0;
        int loaded=0;
        for(int slot=0;slot<hatch.tank.getTanks()&&loaded<requested;slot++){
            var stored=hatch.tank.getFluidInTank(slot);
            if(stored.isEmpty()||stored.getFluid()!=expected)continue;
            int take=Math.min(requested-loaded,stored.getAmount());
            // Update the exact slot used, including after the hatch has changed propellant.
            hatch.tank.setFluidInTank(slot,new FluidStack(stored,stored.getAmount()-take));
            loaded+=take;
        }
        return loaded;
    }
    private void tickTest(){
        if(!running)return;
        if("vacuum".equals(researchMode)){tickVacuum();return;}
        if(workTicks<400){
            boolean hot=workTicks>=200;
            if(energy()==null||energy().energyContainer.getEnergyStored()<250||(hot&&(drain(0,selectedFuel(),1,true)<1||drain(1,"gtceu:liquid_oxygen",2,true)<2))){status="test_wait_resources";return;}
            takeEnergy(250);if(hot){spentFuel+=drain(0,selectedFuel(),1,false);spentOxygen+=drain(1,"gtceu:liquid_oxygen",2,false);}workTicks++;status=hot?"static_fire":"pressure_test";onChanged();return;
        }
        ItemStack certificate=new ItemStack(HvContent.GROUND_CERTIFICATE.get());
        if(!fitsOutput(List.of(certificate))) {status="output_full";return;}
        UUID proof=HvProgramData.get(((ServerLevel)getLevel()).getServer()).certifyGround(actor);certificate.getOrCreateTag().putUUID("AstraGround",proof);
        putOutput(List.of(certificate));running=false;status="ground_certified";onChanged();
    }
    private void tickAnalysis(){
        if(!running)return;
        if("crew".equals(researchMode)||"sample".equals(researchMode)){tickResearchAnalysis();return;}
        ItemStack proof=ItemStack.of(analysisStack);var data=HvProgramData.get(((ServerLevel)getLevel()).getServer());var mission=data.validProof(proof);
        if(mission==null||mission.analyzed){running=false;status="invalid_data";onChanged();return;}
        if(workTicks<200){if(energy()==null||energy().energyContainer.getEnergyStored()<480){status="analysis_wait_power";return;}takeEnergy(480);workTicks++;onChanged();return;}
        ItemStack manufacturing=new ItemStack(mission.vehicle==HvVehicle.P01?HvContent.GUIDANCE_DATA.get():HvContent.ORBITAL_DATA.get());
        manufacturing.getOrCreateTag().putUUID("AstraAnalyzedMission",mission.id);
        if(!fitsOutput(List.of(manufacturing))){status="output_full";return;}
        if(!data.analyze(proof,actor))return;
        putOutput(List.of(manufacturing));analysisStack=new CompoundTag();running=false;status="analysis_complete";onChanged();
    }
    public String[] researchCommands(){return switch(kind){case TEST->new String[]{"test","vacuum_test"};case TELEMETRY->new String[]{"analyze","crew_certify","analyze_sample"};default->new String[0];};}
    public int researchDuration(){return kind==Kind.TEST?("vacuum".equals(researchMode)?600:400):200;}
    private void startResearch(UUID owner,String mode,String state){this.actor=owner;researchMode=mode;workTicks=0;running=true;status=state;onChanged();}
    private int countInput(Item item){int count=0;for(int slot=0;slot<input().getInventory().getSlots();slot++){ItemStack stack=input().getInventory().getStackInSlot(slot);if(stack.is(item))count+=stack.getCount();}return count;}
    private void consumeInput(Item item,int count){for(int slot=0;slot<input().getInventory().getSlots()&&count>0;slot++)if(input().getInventory().getStackInSlot(slot).is(item))count-=input().getInventory().extractItemInternal(slot,count,false).getCount();if(count!=0)throw new IllegalStateException("HV research input transaction changed");}
    private void tickVacuum(){
        if(actor==null){running=false;status="invalid_data";onChanged();return;}
        if(workTicks<600){
            if(energy()==null||energy().energyContainer.getEnergyStored()<480||drain(1,"gtceu:oxygen",2,true)<2){status="vacuum_wait_resources";onChanged();return;}
            takeEnergy(480);spentOxygen+=drain(1,"gtceu:oxygen",2,false);workTicks++;status="vacuum_test";onChanged();return;
        }
        if(!fitsOutput(List.of(new ItemStack(LunarContent.VACUUM_CERTIFICATE.get())))){status="output_full";onChanged();return;}
        var ledger=HvProgramData.get(((ServerLevel)getLevel()).getServer());ledger.certifyVacuum(actor);putOutput(List.of(ledger.vacuumCertificate(actor)));
        researchMode="";running=false;status="vacuum_certified";onChanged();
    }
    private void tickResearchAnalysis(){
        var level=(ServerLevel)getLevel();var ledger=HvProgramData.get(level.getServer());boolean sample="sample".equals(researchMode);
        ItemStack proof=ItemStack.of(analysisStack);var lunar=LunarResearchData.get(level.getServer());
        if(actor==null||(sample? !lunar.validSample(proof,actor):!ledger.canCertifyCrew(actor))){running=false;status=sample?"invalid_sample":"need_uncrewed_c20_return";onChanged();return;}
        if(!level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)){status="earth_only";onChanged();return;}
        if(workTicks<200){if(energy()==null||energy().energyContainer.getEnergyStored()<480){status="analysis_wait_power";onChanged();return;}takeEnergy(480);workTicks++;status=sample?"sample_analyzing":"crew_certifying";onChanged();return;}
        ItemStack preview=new ItemStack(sample?LunarContent.LUNAR_DATA.get():LunarContent.CREW_CERTIFICATE.get());
        if(!fitsOutput(List.of(preview))){status="output_full";onChanged();return;}
        ItemStack result;
        if(sample)result=lunar.analyze(proof,actor);
        else {if(ledger.certifyCrew(actor)==null)return;result=ledger.crewCertificate(actor);}
        if(result.isEmpty()){running=false;status="invalid_sample";onChanged();return;}
        putOutput(List.of(result));analysisStack=new CompoundTag();researchMode="";running=false;status=sample?"lunar_research_complete":"crew_certified";onChanged();
    }
    private boolean recover(HvRocketEntity craft){
        if(!craft.computer().terminal())return false;
        if(!craft.getPassengers().isEmpty()){status="crew_egress_required";return false;}
        if(craft.computer().phase()==HvFlightComputer.Phase.FAILED){
            var luggage = craft.luggageForRecovery();
            if (!luggage.isEmpty() && !fitsOutput(luggage)) { status = "output_full"; return false; }
            if (!luggage.isEmpty()) putOutput(luggage);
            craft.discard();clearVehicle("flight_failed");return true;
        }
        if(!craft.level().dimension().equals(getLevel().dimension()))return false;
        boolean remoteDock=craft.landedAtFreightDock();
        if(!remoteDock&&craft.position().distanceToSqr(padOrigin())>4096)return false;
        var server=((ServerLevel)getLevel()).getServer();
        var data=HvProgramData.get(server);var mission=data.mission(craft.missionId());
        if(mission==null)return false;
        if(remoteDock&&!FreightData.get(server).unloadAtDock(server,craft)){status="freight_waiting_unload";onChanged();return false;}
        var cargo=StationLogistics.get(server);
        List<ItemStack> results=new ArrayList<>(cargo.returnItems(craft));
        results.addAll(craft.luggageForRecovery());
        if (remoteDock) results.add(new ItemStack(craft.vehicle() == HvVehicle.H40
                ? HvContent.H40_RECOVERED.get() : cn.minerealms.ImmersiveAstra.freight.ReturnDock.RECOVERED_CAPSULE.get()));
        if(mission.landed&&mission.flight&&!mission.collected){
            results.add(data.flightProof(mission));results.add(new ItemStack(HvContent.THERMAL_SAMPLE.get()));
        }
        if(!fitsOutput(results)){status="output_full";return false;}
        if(craft.missionPurpose()==HvMissionPurpose.FREIGHT&&!remoteDock){
            if(!FreightData.get(server).recovered(server,craft)){status="freight_waiting_unload";onChanged();return false;}
        }
        if(!cargo.refundResources(craft,energy(),fluid(0),fluid(1))){status="cargo_refund_full";return false;}
        if(remoteDock&&!FreightData.get(server).recovered(server,craft))return false;
        putOutput(results);cargo.recovered(craft);
        if(mission.landed&&mission.flight&&!mission.collected)data.collected(mission);
        craft.discard();clearVehicle(mission.landed?"recovered":"flight_failed");return true;
    }
    private void clearVehicle(String result){craftId=null;loading=false;pendingLaunch=false;status=result;if(pad()!=null)pad().resetAccess();onChanged();}
    private boolean fitsOutput(List<ItemStack> stacks){
        var bus=output();if(bus==null)return false;var plan=new ItemStackHandler(bus.getInventory().getSlots());
        for(int slot=0;slot<plan.getSlots();slot++)plan.setStackInSlot(slot,bus.getInventory().getStackInSlot(slot).copy());
        for(ItemStack stack:stacks){ItemStack left=stack.copy();for(int slot=0;slot<plan.getSlots()&&!left.isEmpty();slot++)left=plan.insertItem(slot,left,false);if(!left.isEmpty())return false;}return true;
    }
    private void putOutput(List<ItemStack> stacks){for(ItemStack stack:stacks){ItemStack left=stack.copy();for(int slot=0;slot<output().getInventory().getSlots()&&!left.isEmpty();slot++)left=output().getInventory().insertItemInternal(slot,left,false);if(!left.isEmpty())throw new IllegalStateException("HV output changed during transaction");}}
    private void tickSolar(){
        if(getLevel().getGameTime()%20!=0||energy()==null)return;
        double power=CelestialService.photovoltaicPower(getLevel().dimension().location(),49,.2);
        if (power > 0 && getLevel() instanceof net.minecraft.server.level.ServerLevel server)
            power *= cn.minerealms.ImmersiveAstra.environment.weather.PlanetWeather.transmission(server,world(4,layout().height(),4));
        if(!Double.isFinite(power)||power<0)power=0;
        // The game conversion is explicit: 1 EU per joule, 20 ticks per second.
        // Match NeoForge's 7x7 footprint, including the formerly unsampled middle rows.
        boolean clear=true;
        for(int x=1;x<=7 && clear;x++) {
            for(int z=1;z<=7;z++) {
                if(!CelestialService.exposed(getLevel(),world(x,layout().height(),z))) {
                    clear=false;
                    break;
                }
            }
        }
        if(getLevel() instanceof net.minecraft.server.level.ServerLevel local)
            power=cn.minerealms.ImmersiveAstra.environment.industry.Industry.solar(local,world(4,layout().height(),4),
                    getOwnerUUID(),clear?power:0,energy().energyContainer.getEnergyStored());
        var credit=cn.minerealms.ImmersiveAstra.core.celestial.SolarPower.credit(clear?power:0,20,solarCarry);
        solarCarry=credit.remainder();
        solarRate=clear?Math.min(480,power/20):0;
        currentPower=Math.round(solarRate);
        long accepted=credit.whole()>0?energy().energyContainer.addEnergy(credit.whole()):0;
        generatedEu+=Math.max(0,accepted);
        status=!clear?"solar_obstructed":power<=0?"solar_dark":"generating";onChanged();
    }
    @Override public void addDisplayText(List<Component> text){
        text.add(Component.translatable("immersiveastra.hv.machine."+kind.name().toLowerCase(Locale.ROOT)));
        text.add(Component.translatable(isFormed()?"immersiveastra.hv.formed":"gtceu.multiblock.invalid_structure"));
        text.add(Component.translatable("immersiveastra.hv.status",Component.translatable("immersiveastra.hv.state."+status)));
        HvRocketEntity craft=craft();if(craft!=null){
            var profile=craft.computer().propulsion();
            text.add(Component.literal(craft.vehicle().display+" / ").append(Component.translatable(
                    "immersiveastra.lunar.flight.phase." + craft.computer().phase().name().toLowerCase(Locale.ROOT))));
            if(profile.arcane())text.add(Component.translatable("immersiveastra.hv.arcane_resources",
                    ArcaneContent.engine(profile).getDescription(),craft.fuelLoaded(),craft.fuelCapacity(),craft.batteryLoaded()));
            else text.add(Component.translatable("immersiveastra.hv.resources",craft.fuelLoaded(),craft.oxygenLoaded(),craft.batteryLoaded()));
            text.add(Component.translatable("immersiveastra.hv.altitude",Math.round(craft.computer().altitude()),Math.round(craft.computer().speed())));
        }
        if (targetStation != null && getLevel() instanceof ServerLevel server) {
            var station = StationData.get(server.getServer()).station(targetStation);
            if (station != null) {
                text.add(station.displayLabel().copy().append(" / ").append(Component.translatable(
                        "immersiveastra.station.status." + station.status.name().toLowerCase(Locale.ROOT))));
                text.add(Component.translatable("immersiveastra.hv.purpose",
                        Component.translatable("immersiveastra.hv.purpose." + purpose().name().toLowerCase(Locale.ROOT))));
            }
        }
        if(running)text.add(Component.translatable("immersiveastra.hv.progress",workTicks,researchDuration()));
        if(kind==Kind.SOLAR)text.add(Component.translatable("immersiveastra.hv.power",String.format(java.util.Locale.ROOT,"%.3f",solarRate),generatedEu));
    }
    private FlightProcedure procedure() {
        var craft = craft();
        if (!(getLevel() instanceof ServerLevel level)) return FlightProcedure.EMPTY;
        var archive = HvProgramData.get(level.getServer());
        var mission = craft == null ? archive.missions().stream()
                .filter(record -> record.homeDimension.equals(level.dimension()) && record.site.equals(getPos()))
                .reduce((first, second) -> second).orElse(null) : archive.mission(craft.missionId());
        if (mission != null && (craft != null || status.equals("flight_failed") || status.equals("recovered"))) {
            return FlightProcedure.forMission(mission, craft != null && craft.loaded(), status, craft != null && craft.docked());
        }
        return FlightProcedure.hv(vehicle(), craft == null ? purpose() : craft.missionPurpose(),
                craft == null ? "PAD" : craft.computer().phase().name(), "PAD",
                craft != null, craft != null && craft.loaded(), status, craft != null && craft.docked(),
                craft != null && craft.computer().verifiedOrbit(), false, false);
    }

    private ControlPanel.LaunchReadout launchReadout() {
        var craft = craft();
        Component supplies = Component.translatable("immersiveastra.procedure.no_vehicle");
        Component motion = Component.empty();
        if (craft != null) {
            var profile = craft.computer().propulsion();
            supplies = profile.arcane()
                    ? Component.translatable("immersiveastra.hv.arcane_resources",
                            ArcaneContent.engine(profile).getDescription(), craft.fuelLoaded(), craft.fuelCapacity(), craft.batteryLoaded())
                    : Component.translatable("immersiveastra.hv.resources",
                            craft.fuelLoaded(), craft.oxygenLoaded(), craft.batteryLoaded());
            motion = Component.translatable("immersiveastra.procedure.motion",
                    Math.round(craft.computer().altitude()), Math.round(craft.computer().speed()));
        }
        Component destination = Component.empty();
        if (freightCarrier() && getLevel() instanceof ServerLevel level) {
            var station = targetStation == null ? null : StationData.get(level.getServer()).station(targetStation);
            destination = station == null ? Component.translatable("immersiveastra.procedure.no_destination")
                    : Component.translatable("immersiveastra.procedure.destination", station.displayLabel());
        }
        boolean formed = isFormed();
        return new ControlPanel.LaunchReadout(Component.translatable("immersiveastra.hv.status",
                Component.translatable("immersiveastra.hv.state." + status)), Component.translatable(
                formed ? "immersiveastra.procedure.formed" : "immersiveastra.procedure.incomplete"),
                supplies, motion, destination, formed);
    }

    @Override public ModularUI createUI(Player player) {
        return createPanel(player, this, () -> player.isAlive() && player.distanceToSqr(Vec3.atCenterOf(getPos())) <= 64,
                getDefinition().getBlock().getDescriptionId());
    }

    public ModularUI createConsoleUI(Player player, IUIHolder holder, java.util.function.BooleanSupplier authorized) {
        return createPanel(player, holder, authorized, HvBlocks.MISSION_CONTROL.get().getDescriptionId());
    }

    private ModularUI createPanel(Player player, IUIHolder holder, java.util.function.BooleanSupplier authorized, String title) {
        boolean hasFlight = launchPad();
        String[] commands = switch (kind) {
            case LP0 -> new String[]{"assemble","load","launch","hold","recover","unload"};
            case LP1 -> lightPadCommands();
            case LP2 -> new String[]{"assemble","load","launch","hold","recover","new_station","next_station",
                    "uncrewed_test","supply_station","repair_station","cancel_cargo","unload"};
            case LP3 -> new String[]{"hold","recover"};
            case TEST, TELEMETRY -> researchCommands();
            case SOLAR -> new String[0];
        };
        int width = ControlPanel.WIDTH;
        int actions = hasFlight ? 171 : 120;
        var ui = ControlPanel.open(width, actions + (commands.length + 3) / 4 * 21 + 5, holder, player, title);
        if (hasFlight) {
            ui.widget(ControlPanel.launchReadout(29, width, getLevel().isClientSide ? null : this::launchReadout));
            ui.widget(ControlPanel.diagram(83, width, getLevel().isClientSide ? null : this::procedure));
        } else {
            ui.widget(ControlPanel.details(7, 31, width - 14, 83, getLevel().isClientSide ? null : this::addDisplayText));
        }
        for (int i = 0; i < commands.length; i++) {
            String command = commands[i];
            ui.widget(ControlPanel.button(7 + (i % 4) * 91, actions + (i / 4) * 21, 86, 18,
                    "immersiveastra.hv.action." + command, () -> {
                        if (authorized.getAsBoolean()) action(command, player.getUUID());
                    }));
        }
        return ui;
    }

    private static String[] lightPadCommands(){
        List<String> commands=new ArrayList<>(List.of("assemble","load","launch","hold","recover","unload"));
        if(ArcaneContent.enabled(HvPropulsion.THAUMIC_EV_V1))commands.addAll(List.of("assemble_thaumic_ev","assemble_thaumic_iv"));
        if(ArcaneContent.enabled(HvPropulsion.STARLIGHT_EV_V1))commands.addAll(List.of("assemble_starlight_ev","assemble_starlight_iv"));
        return commands.toArray(String[]::new);
    }
}
