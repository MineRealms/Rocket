package cn.minerealms.ImmersiveAstra.launch.gt;

import net.minecraft.resources.ResourceLocation;

import cn.minerealms.ImmersiveAstra.launch.FoundationLayout;
import cn.minerealms.ImmersiveAstra.launch.GroundOperations;
import cn.minerealms.ImmersiveAstra.launch.LaunchMeshes;
import cn.minerealms.ImmersiveAstra.launch.RetiredVehicles;
import cn.minerealms.ImmersiveAstra.rocket.*;
import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.core.body.DestinationResolver;
import cn.minerealms.ImmersiveAstra.core.resource.GroundResourcePort;
import cn.minerealms.ImmersiveAstra.compat.gt.StockGroundResourcePort;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import cn.minerealms.ImmersiveAstra.ui.ControlPanel;
import com.gregtechceu.gtceu.api.GTValues;
import static cn.minerealms.ImmersiveAstra.launch.gt.ServiceHatches.Role.*;
import cn.minerealms.ImmersiveAstra.ui.FlightProcedure;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.widget.*;
import com.lowdragmc.lowdraglib.gui.texture.*;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.*;
import net.minecraftforge.items.ItemStackHandler;

import java.util.List;
import java.util.UUID;

/** GT owns the actual structure and its hatches; presentation never consumes their blocks. */
public final class LaunchComplexMachine extends MultiblockControllerMachine implements IDisplayUIMachine,GroundOperations.Site {
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(LaunchComplexMachine.class,
            MultiblockControllerMachine.MANAGED_FIELD_HOLDER);

    @Persisted @DescSynced private long structureRevision;
    @DescSynced private int foundationBlocks;
    @Persisted private UUID siteId=UUID.randomUUID();
    @Persisted private UUID padId,rocketId;
    @Persisted private boolean loading;
    @Persisted private boolean lastFlightRecovered;
    @Persisted private UUID constructionTarget;
    @DescSynced private boolean commissioned;
    @DescSynced private String status="invalid",destination="--";
    @DescSynced private int fuelMb,oxidizerMb,cargoStacks;
    @DescSynced private long energyEu;
    private boolean pendingLaunch;
    private TickableSubscription groundTick;
    private int missingEntityTicks;
    private final GroundResourcePort resourcePort = new StockGroundResourcePort(this::getLevel, this::port);

    public LaunchComplexMachine(IMachineBlockEntity holder) { super(holder); }

    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }

    @Override public void onLoad() {
        super.onLoad();
        if(getLevel() instanceof ServerLevel) {
            GroundOperations.register(getLevel(),getPos(),this);
            if(groundTick==null)groundTick=subscribeServerTick(this::tickGround);
        }
    }
    @Override public void onUnload() {
        decommission();GroundOperations.remove(getLevel(),getPos(),this);
        if(groundTick!=null){groundTick.unsubscribe();groundTick=null;}
        super.onUnload();
    }

    private long[] hatchCells;

    @Override public void onStructureFormed() {
        super.onStructureFormed();
        hatchCells = ServiceHatches.positions(getParts(), GTValues.EV);
        foundationBlocks = FoundationLayout.requiredCells().size();
        advanceRevision();
    }

    @Override public void onStructureInvalid() {
        decommission();
        super.onStructureInvalid();
        foundationBlocks = 0;
        hatchCells = null;
        advanceRevision();
    }

    @Override public void onPartUnload() {
        // A formed GT controller can remain flagged formed while a port chunk is absent.
        // Treat that lifecycle as invalid before any future model/collision activation.
        if (isFormed()) onStructureInvalid();
        super.onPartUnload();
    }

    private void advanceRevision() {
        structureRevision = structureRevision == Long.MAX_VALUE ? 0 : structureRevision + 1;
        onChanged();
    }

    public long structureRevision() { return structureRevision; }
    public boolean foundationReady() { return isFormed() && foundationBlocks > 0; }

    private com.gregtechceu.gtceu.api.pattern.BlockPattern legacyPattern;

    private boolean legacyFoundation() {
        return ServiceHatches.legacyFront(getLevel(), getPos(), getFrontFacing(), FoundationLayout.LEGACY_X,
                FoundationLayout.WIDTH - 1 - FoundationLayout.LEGACY_X, FoundationLayout.CONTROLLER_Y,
                com.gregtechceu.gtceu.common.data.GTBlocks.CASING_STEEL_SOLID.get());
    }

    @Override public com.gregtechceu.gtceu.api.pattern.BlockPattern getPattern() {
        if (!legacyFoundation()) return super.getPattern();
        if (legacyPattern == null) legacyPattern = LaunchComplexRegistration.pattern(getDefinition(), true);
        return legacyPattern;
    }

    public BlockPos worldPosition(FoundationLayout.Cell cell) {
        Direction front = getFrontFacing();
        boolean legacy = legacyFoundation();
        int x = legacy ? FoundationLayout.LEGACY_X : FoundationLayout.CONTROLLER_X;
        int z = legacy ? 0 : FoundationLayout.CONTROLLER_Z;
        return getPos().relative(front.getClockWise(), cell.x() - x).above(cell.y() - FoundationLayout.CONTROLLER_Y)
                .relative(front.getOpposite(), cell.z() - z);
    }

    @Override public UUID siteId() { return siteId; }
    @Override public boolean commissioned() { return commissioned&&foundationReady(); }
    @Override public LaunchPadEntity pad() {
        return padId!=null&&getLevel() instanceof ServerLevel server&&server.getEntity(padId) instanceof LaunchPadEntity pad?pad:null;
    }
    public RocketEntity rocket() {
        if(rocketId==null||!(getLevel() instanceof ServerLevel server))return null;
        for(ServerLevel level:server.getServer().getAllLevels())if(level.getEntity(rocketId) instanceof RocketEntity r)return r;
        return null;
    }
    private boolean cargoEmpty(RocketEntity craft) {
        for(int slot=0;slot<craft.cargo().getSlots();slot++)if(!craft.cargo().getStackInSlot(slot).isEmpty())return false;
        return true;
    }
    private BlockPos port(int key) {
        var role = switch (key) { case 25 -> INPUT; case 35 -> OUTPUT; case 33 -> POWER_IN; default -> FLUID_IN; };
        var parts = role.installed(getParts(), GTValues.EV);
        if (role != FLUID_IN) return parts.isEmpty() ? getPos() : parts.get(0).getPos();
        String id = key == 27 ? "gtceu:rocket_fuel" : "gtceu:liquid_oxygen";
        var fluid = net.minecraftforge.registries.ForgeRegistries.FLUIDS.getValue(ResourceLocation.parse(id));
        for (var part : parts) {
            var tank = ((com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine) part).tank;
            for (int slot = 0; slot < tank.getTanks(); slot++) {
                var stored = tank.getFluidInTank(slot);
                if (!stored.isEmpty() && stored.getFluid() == fluid) return part.getPos();
            }
        }
        return getPos();
    }
    private boolean chunksLoaded() {
        for(int x:new int[]{0,15,31,47,63})for(int z:new int[]{0,15,31,47,55})
            if(!getLevel().hasChunkAt(worldPosition(new FoundationLayout.Cell(x,0,z,' '))))return false;
        return true;
    }
    private Vec3 origin() {
        BlockPos corner=worldPosition(new FoundationLayout.Cell(0, 0, 0, 'C'));
        var right=getFrontFacing().getClockWise();var back=getFrontFacing().getOpposite();
        return new Vec3(corner.getX()+.5+right.getStepX()*31.5+back.getStepX()*27.5,corner.getY(),corner.getZ()+.5+right.getStepZ()*31.5+back.getStepZ()*27.5);
    }
    private boolean clearAirspace(LaunchPadEntity pad) {
        // Scan the rocket and tower envelopes once on commissioning/launch, never each render or tick.
        return pad.clearAirspace();
    }
    private void decommission() {
        commissioned=false;pendingLaunch=false;loading=false;status="invalid";
        onChanged();
        RocketEntity craft=rocket();if(craft!=null)craft.holdGround();
        LaunchPadEntity pad=pad();if(pad!=null)pad.activate(false);
        if(getLevel() instanceof ServerLevel server) {
            for(SiteControlEntity control:server.getEntitiesOfClass(SiteControlEntity.class,new AABB(getPos()).inflate(160),c->c.siteId().equals(siteId)))control.discard();
        }
    }
    private void tickGround() {
        if(!foundationReady()||!chunksLoaded()) { if(commissioned)decommission();return; }
        if(!LaunchMeshes.ready(getLevel())) { status="no_model";return; }
        if (hatchCells == null) hatchCells = ServiceHatches.positions(getParts(), GTValues.EV);
        LaunchPadEntity pad=pad();
        if(pad==null) {
            if(padId!=null&&++missingEntityTicks<100)return;
            pad=RocketRegistry.PAD.get().create(getLevel());if(pad==null)return;
            pad.setPos(origin());pad.configure(getPos(),getFrontFacing(),siteId);
            if(!clearAirspace(pad)){status="airspace";return;}
            pad.setHatchCells(hatchCells);
            getLevel().addFreshEntity(pad);padId=pad.getUUID();missingEntityTicks=0;onChanged();
        }
        if(!commissioned) {
            if(!clearAirspace(pad)){status="airspace";return;}
            commissioned=true;pad.configure(getPos(),getFrontFacing(),siteId);pad.activate(true);status="ready";spawnControls(pad);
        }
        pad.setHatchCells(hatchCells);
        RocketEntity craft=rocket();
        if(craft!=null) {
            pad.attach(craft);fuelMb=craft.loadedFuel();oxidizerMb=craft.loadedOxidizer();energyEu=craft.loadedEnergy();
            cargoStacks=0;for(int slot=0;slot<craft.cargo().getSlots();slot++)if(!craft.cargo().getStackInSlot(slot).isEmpty())cargoStacks++;
            destination=craft.destinationOverride()==null?"Automatic orbit":craft.destinationOverride().location().toString();
            if(loading&&craft.phase()==MissionPhase.PAD)loadResources(craft);
            if(pendingLaunch&&craft.phase()==MissionPhase.PAD) {
                if(pad.bridgeOccupied()){status="bridge_occupied";pendingLaunch=false;}
                else if(!craft.groundLoaded()){status="need_resources";pendingLaunch=false;}
                else if(!craft.launchCrewReady()){status="need_crew";pendingLaunch=false;}
                else {
                    pad.prepareLaunch();status="retracting";
                    if(pad.parked()&&pad.bridgeStowed()) {
                        if(!clearAirspace(pad)){status="airspace";pendingLaunch=false;}
                        else if(craft.beginGroundCountdown(siteId))status="countdown";
                    }
                }
            }
            if(!pendingLaunch && craft.phase()==MissionPhase.PAD)craft.cancelFreight();
            if(craft.phase()==MissionPhase.COUNTDOWN)status="countdown";
            else if(craft.phase()!=MissionPhase.PAD&&craft.phase()!=MissionPhase.LANDED){pendingLaunch=false;loading=false;status="locked";}
            else if(craft.phase()==MissionPhase.LANDED&&craft.level()==getLevel()&&craft.position().distanceToSqr(origin())<256*256)recoverCargo(craft);
        }
    }
    private void spawnControls(LaunchPadEntity pad) {
        if(!(getLevel() instanceof ServerLevel server))return;
        for(int station=0;station<3;station++) {
            final int index=station;
            if(!server.getEntitiesOfClass(SiteControlEntity.class,new AABB(getPos()).inflate(160),c->c.siteId().equals(siteId)&&c.station()==index).isEmpty())continue;
            SiteControlEntity control=RocketRegistry.CONTROL.get().create(server);if(control==null)continue;
            control.configure(getPos(),siteId,station);
            control.setPos(pad.local(station==2?new Vec3(23.05,pad.elevatorY()+.7,1.5):new Vec3(19.4,station==1?LaunchPadEntity.UPPER:LaunchPadEntity.LOWER,4.35)));server.addFreshEntity(control);
        }
    }
    public boolean requestElevatorCargo(UUID actor,UUID elevatorStation) {
        if(!(getLevel() instanceof ServerLevel level) || actor==null || elevatorStation==null || !commissioned() || pendingLaunch)return false;
        var registration=cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets.get(level.getServer()).registered(level,getPos());
        var station=cn.minerealms.ImmersiveAstra.station.StationData.get(level.getServer()).station(elevatorStation);
        RocketEntity craft=rocket();
        if(registration==null || !actor.equals(registration.owner()) || craft==null || craft.level()!=level
                || craft.phase()!=MissionPhase.PAD || !craft.getPassengers().isEmpty() || !craft.groundLoaded()
                || !cn.minerealms.ImmersiveAstra.elevator.HeavyElevatorConstruction.accepts(level,station,actor)
                || level.dimension().equals(cn.minerealms.ImmersiveAstra.station.StationService.host(level.getServer())))return false;
        boolean material=false;
        for(int i=0;i<craft.cargo().getSlots();i++)material |= craft.cargo().getStackInSlot(i).is(cn.minerealms.ImmersiveAstra.elevator.HeavyElevatorConstruction.casingItem());
        if(!material)return false;
        if(!craft.armFreight(this,actor,elevatorStation))return false;
        if(!requestLaunch(craft)){craft.cancelFreight();return false;}
        onChanged();return true;
    }

    public boolean requestStationSupply(UUID actor, UUID station) {
        if (!(getLevel() instanceof ServerLevel level) || !level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)
                || !commissioned() || pendingLaunch || station == null) return false;
        var craft = rocket();
        if (craft == null || cargoEmpty(craft) || !craft.armFreight(this, actor, station, true)) return false;
        if (requestLaunch(craft)) { onChanged(); return true; }
        craft.cancelFreight();
        return false;
    }

    public boolean workflowReady() {
        var craft = rocket();
        return commissioned() && !pendingLaunch && craft != null && craft.groundLoaded() && craft.phase() == MissionPhase.PAD;
    }

    public WorkflowResult workflowGroundCommand(String command, UUID actor) {
        if (!(getLevel() instanceof ServerLevel level) || actor == null || !commissioned()) {
            return new WorkflowResult(false, "asset_unavailable", null);
        }
        var registration = cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets.get(level.getServer()).registered(level, getPos());
        if (registration == null || !actor.equals(registration.owner()) || pad() == null) {
            return new WorkflowResult(false, "asset_unavailable", null);
        }
        int control = switch (command) {
            case "assemble" -> 1;
            case "fuel", "load" -> 2;
            case "hold" -> 3;
            case "recover" -> 8;
            default -> 0;
        };
        if (control == 0) return new WorkflowResult(false, "unsupported_flight", rocketId);
        UUID before = rocketId;
        var craft = rocket();
        if (control == 3 && !pendingLaunch && (craft == null || craft.phase() != MissionPhase.PAD
                && craft.phase() != MissionPhase.COUNTDOWN)) {
            return new WorkflowResult(false, "locked", before);
        }
        action(control);
        boolean accepted = switch (control) {
            case 1 -> before == null && rocketId != null;
            case 2 -> loading && status.equals("loading");
            case 3 -> status.equals("holding");
            case 8 -> before != null && rocketId == null;
            default -> false;
        };
        return new WorkflowResult(accepted, status, rocketId == null ? before : rocketId);
    }

    public record WorkflowResult(boolean accepted, String status, UUID ship) {}

    private java.util.List<cn.minerealms.ImmersiveAstra.station.StationData.Station> constructionTargets(Player player) {
        if (!(getLevel() instanceof ServerLevel level) || !level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)
                || !cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets.controls(level, getPos(), player.getUUID())) {
            return java.util.List.of();
        }
        return cn.minerealms.ImmersiveAstra.station.StationData.get(level.getServer()).owned(player.getUUID()).stream()
                .filter(station -> cn.minerealms.ImmersiveAstra.elevator.HeavyElevatorConstruction.accepts(level, station, player.getUUID()))
                .toList();
    }

    private void chooseConstructionTarget(Player player) {
        if (!(getLevel() instanceof ServerLevel level) || !cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets
                .controls(level, getPos(), player.getUUID())) return;
        var targets = constructionTargets(player);
        int next = 0;
        for (int index = 0; index < targets.size(); index++) {
            if (targets.get(index).id.equals(constructionTarget)) {
                next = index + 1;
                break;
            }
        }
        constructionTarget = next < targets.size() ? targets.get(next).id : null;
        onChanged();
    }

    @Override public boolean requestLaunch(RocketEntity craft) {
        if(!commissioned()||craft!=rocket()||craft.phase()!=MissionPhase.PAD)return false;
        if(!craft.groundLoaded()){status="need_resources";return false;}
        if(!craft.launchCrewReady()){status="need_crew";return false;}
        if(pad()==null||pad().bridgeOccupied()){status="bridge_occupied";return false;}
        pendingLaunch=true;loading=false;status="retracting";return true;
    }
    @Override public void action(int action) {
        if(getLevel().isClientSide||!commissioned())return;
        RocketEntity craft=rocket();LaunchPadEntity pad=pad();if(pad==null)return;
        boolean ground=!pendingLaunch&&(craft==null||craft.phase()==MissionPhase.PAD||craft.phase()==MissionPhase.LANDED);
        if(!ground&&action!=3){status="locked";return;}
        switch(action) {
            case 1 -> assemble(pad);
            case 2 -> { if(craft==null)status="no_vehicle";else if(craft.phase()==MissionPhase.PAD){loadCargo(craft);loading=true;status="loading";onChanged();} }
            case 3 -> { pendingLaunch=false;loading=false;if(craft!=null){craft.holdGround();craft.cancelFreight();}status="holding";onChanged(); }
            case 4 -> { if(craft==null)status="no_vehicle";else requestLaunch(craft); }
            case 5 -> { if(!pad.callLift(true))status="lift_blocked"; }
            case 6 -> { if(!pad.callLift(false))status="lift_blocked"; }
            case 7 -> { if(!pendingLaunch&&!pad.setBridge(!pad.state().getBoolean("BridgeTarget")))status="bridge_occupied"; }
            case 8 -> {
                if(craft==null) {
                    if(rocketId!=null&&getLevel() instanceof ServerLevel server&&RetiredVehicles.get(server).contains(rocketId)) {
                        RetiredVehicles.get(server).forget(rocketId);rocketId=null;status="ready";onChanged();
                    }else status=rocketId==null?"no_vehicle":"vehicle_unloaded";
                }
                else if(craft.phase()==MissionPhase.LANDED&&craft.getPassengers().isEmpty()&&craft.level()==getLevel()&&craft.position().distanceToSqr(origin())<256*256) {
                    recoverCargo(craft);
                    if(cargoEmpty(craft)) {
                        lastFlightRecovered = true;
                        if (getLevel() instanceof ServerLevel server) {
                            cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets.heavyRecovered(server, getPos(), craft);
                        }
                        craft.discard();RetiredVehicles.get((ServerLevel)getLevel()).forget(rocketId);rocketId=null;status="ready";onChanged();
                    }else status="output_full";
                }
                else status=craft.getPassengers().isEmpty()?"vehicle_away":"crew_aboard";
            }
            default -> {}
        }
    }
    private void assemble(LaunchPadEntity pad) {
        if(rocketId!=null){status="occupied";return;}
        if(!clearAirspace(pad)){status="airspace";return;}
        if(!(MetaMachine.getMachine(getLevel(),port(25)) instanceof ItemBusPartMachine bus)){status="invalid";return;}
        for(int slot=0;slot<bus.getInventory().getSlots();slot++) {
            ItemStack kit=bus.getInventory().extractItemInternal(slot,1,true);
            if(!kit.is(IA.LAUNCH_VEHICLE_KIT.get()))continue;
            RocketEntity craft=RocketRegistry.ROCKET.get().create(getLevel());if(craft==null)return;
            craft.setPos(pad.local(new Vec3(0,121.1,0)));craft.initializePad(craft.getY());craft.configureGround(getPos(),siteId);
            craft.setGroundFacing(pad.orientation());
            // Entity insertion succeeds before consuming the one kit; all changes occur on the server thread.
            if(!getLevel().addFreshEntity(craft))return;
            bus.getInventory().extractItemInternal(slot,1,false);
            rocketId=craft.getUUID();lastFlightRecovered=false;
            if (getLevel() instanceof ServerLevel server)
                cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets.heavyAssembled(server, getPos(), rocketId);
            pad.attach(craft);status="ready";onChanged();return;
        }
        status="need_kit";
    }
    private void loadResources(RocketEntity craft) {
        int fuel=resourcePort.extractFuel(RocketEntity.GROUND_FUEL-craft.loadedFuel());
        int oxygen=resourcePort.extractOxidizer(RocketEntity.GROUND_OXIDIZER-craft.loadedOxidizer());
        long energy=resourcePort.extractEnergy(RocketEntity.GROUND_ENERGY-craft.loadedEnergy());
        if(fuel>0||oxygen>0||energy>0){craft.addGroundResources(fuel,oxygen,energy);onChanged();}
        if(craft.groundLoaded()){loading=false;status="loaded";onChanged();}
    }
    private static ItemStack insert(ItemStackHandler inventory,ItemStack stack,boolean simulate) {
        ItemStack left=stack.copy();for(int slot=0;slot<inventory.getSlots()&&!left.isEmpty();slot++)left=inventory.insertItem(slot,left,simulate);return left;
    }
    private void loadCargo(RocketEntity craft) {
        if(!(MetaMachine.getMachine(getLevel(),port(25)) instanceof ItemBusPartMachine bus))return;
        for(int slot=0;slot<bus.getInventory().getSlots();slot++) {
            ItemStack item=bus.getInventory().getStackInSlot(slot);
            if(item.isEmpty()||item.is(IA.LAUNCH_VEHICLE_KIT.get()))continue;
            ItemStackHandler plan=new ItemStackHandler(27);plan.deserializeNBT(craft.cargo().serializeNBT());
            if(!insert(plan,item,false).isEmpty())continue;
            var destination=DestinationResolver.fromItem(item);if(destination!=null)craft.missionDestination(destination);
            ItemStack extracted=bus.getInventory().extractItemInternal(slot,item.getCount(),false);
            ItemStack remainder=insert(craft.cargo(),extracted,false);
            if(!remainder.isEmpty())bus.getInventory().insertItemInternal(slot,remainder,false);
        }
        onChanged();
    }
    private void recoverCargo(RocketEntity craft) {
        if(!(MetaMachine.getMachine(getLevel(),port(35)) instanceof ItemBusPartMachine bus))return;
        for(int slot=0;slot<craft.cargo().getSlots();slot++) {
            ItemStack source=craft.cargo().getStackInSlot(slot);if(source.isEmpty())continue;
            ItemStack left=source.copy();
            for(int output=0;output<bus.getInventory().getSlots()&&!left.isEmpty();output++)left=bus.getInventory().insertItemInternal(output,left,false);
            craft.cargo().extractItem(slot,source.getCount()-left.getCount(),false);
        }
        status="returned";onChanged();
    }

    @Override public void addDisplayText(List<Component> text) {
        text.add(Component.translatable("immersiveastra.launch.foundation",
                FoundationLayout.WIDTH, FoundationLayout.DEPTH, FoundationLayout.HEIGHT));
        text.add(Component.translatable(foundationReady()
                ? "immersiveastra.launch.assembled" : "gtceu.multiblock.invalid_structure"));
        text.add(Component.translatable("immersiveastra.ground.status",Component.translatable("immersiveastra.ground."+status)));
        if(foundationReady()) {
            text.add(Component.translatable("immersiveastra.ground.propellant",fuelMb,RocketEntity.GROUND_FUEL,oxidizerMb,RocketEntity.GROUND_OXIDIZER));
            text.add(Component.translatable("immersiveastra.ground.energy",energyEu,RocketEntity.GROUND_ENERGY));
            text.add(Component.translatable("immersiveastra.ground.destination",destination));
            text.add(Component.translatable("immersiveastra.ground.cargo",cargoStacks));
        }
    }
    public FlightProcedure procedure() {
        var craft = rocket();
        var flow = FlightProcedure.heavy(craft == null ? "PAD" : craft.phase().name(), craft != null,
                craft != null && craft.groundLoaded(), status);
        return lastFlightRecovered && craft == null ? flow.recovered() : flow;
    }

    private ControlPanel.LaunchReadout launchReadout() {
        var craft = rocket();
        UUID targetId = craft == null || craft.phase() == MissionPhase.PAD && craft.freightTarget() == null
                ? constructionTarget : craft.freightTarget();
        var construction = targetId == null || !(getLevel() instanceof ServerLevel level) ? null
                : cn.minerealms.ImmersiveAstra.station.StationData.get(level.getServer()).station(targetId);
        var title = Component.translatable("immersiveastra.ground.status",
                Component.translatable("immersiveastra.ground." + status));
        boolean formed = foundationReady();
        var structure = Component.translatable(formed ? "immersiveastra.procedure.formed" : "immersiveastra.procedure.incomplete");
        if (craft == null) {
            return new ControlPanel.LaunchReadout(title, structure,
                    Component.translatable("immersiveastra.procedure.no_vehicle"), Component.empty(),
                    construction == null ? Component.empty() : Component.translatable("immersiveastra.ground.construction_target", construction.label()), formed);
        }
        var readout = craft.telemetry();
        Component motion = readout.getBoolean("NavigationValid")
                ? Component.translatable("immersiveastra.procedure.motion",
                        Math.round(readout.getDouble("Altitude")), Math.round(readout.getDouble("Speed")))
                : Component.translatable("immersiveastra.ground.cargo", cargoStacks);
        var target = construction != null ? Component.translatable("immersiveastra.ground.construction_target", construction.label())
                : craft.destinationOverride() == null ? Component.translatable("immersiveastra.procedure.automatic_orbit")
                : Component.translatable("immersiveastra.procedure.destination", rocketDestination(craft));
        return new ControlPanel.LaunchReadout(title, structure, Component.translatable("immersiveastra.hv.resources",
                craft.loadedFuel(), craft.loadedOxidizer(), craft.loadedEnergy()), motion, target, formed);
    }

    private static String rocketDestination(RocketEntity craft) {
        return craft.destinationOverride().location().getPath();
    }

    @Override public ModularUI createUI(Player player) {
        int width = ControlPanel.WIDTH;
        var ui = ControlPanel.open(width, 242, this, player, "immersiveastra.ground.title")
                .widget(ControlPanel.launchReadout(29, width, getLevel().isClientSide ? null : this::launchReadout))
                .widget(ControlPanel.diagram(83, width, getLevel().isClientSide ? null : this::procedure));
        String[] keys = {"assemble","fuel","hold","launch","lift_up","lift_down","bridge","recover"};
        for (int i = 0; i < keys.length; i++) {
            int command = i + 1;
            ui.widget(ControlPanel.button(7 + (i % 4) * 91, 171 + (i / 4) * 21, 86, 18,
                    "immersiveastra.ground." + keys[i], () -> {
                        if (player.isAlive() && player.distanceToSqr(Vec3.atCenterOf(getPos())) <= 64) action(command);
                    }));
        }
        ui.widget(ControlPanel.button(7, 213, 177, 18, "immersiveastra.ground.cycle_construction", () -> {
            if (player.isAlive() && player.distanceToSqr(Vec3.atCenterOf(getPos())) <= 64) chooseConstructionTarget(player);
        }));
        ui.widget(ControlPanel.button(189, 213, 177, 18, "immersiveastra.ground.launch_construction", () -> {
            if (player.isAlive() && player.distanceToSqr(Vec3.atCenterOf(getPos())) <= 64
                    && !requestElevatorCargo(player.getUUID(), constructionTarget)) {
                player.displayClientMessage(Component.translatable("immersiveastra.ground.construction_rejected"), true);
            }
        }));
        return ui;
    }
}
