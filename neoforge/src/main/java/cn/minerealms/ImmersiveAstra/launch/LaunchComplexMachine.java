package cn.minerealms.ImmersiveAstra.launch;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorConstruction;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorRoutes;
import cn.minerealms.ImmersiveAstra.hv.*;
import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import cn.minerealms.ImmersiveAstra.rocket.RocketEntity;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import cn.minerealms.ImmersiveAstra.station.StationFlight;
import net.minecraft.nbt.CompoundTag;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.*;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.UUID;

import static net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;

/** The controller meters resources into a persistent buffer. Kits stay in the bus until staging succeeds. */
public final class LaunchComplexMachine extends MultiblockControllerMachine implements IDisplayUIMachine {
    private static final ManagedFieldHolder FIELDS =
            new ManagedFieldHolder(LaunchComplexMachine.class, MANAGED_FIELD_HOLDER);
    private final HvVehicle vehicle;
    private final boolean heavy;
    private TickableSubscription tick;
    @Persisted private String identity = UUID.randomUUID().toString();
    @Persisted private String fuel = "";
    @Persisted private String engine = "";
    @Persisted private int fuelMb, oxygenMb;
    @Persisted private long eu;
    @Persisted private boolean loading;

    LaunchComplexMachine(IMachineBlockEntity holder, HvVehicle type) {
        super(holder);
        heavy = type == null;
        vehicle = heavy ? HvVehicle.C20 : type;
    }

    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }
    @Override public void onLoad() {
        super.onLoad();
        if (getLevel() instanceof ServerLevel && tick == null) tick = subscribeServerTick(this::fill);
    }
    @Override public void onUnload() {
        if (tick != null) { tick.unsubscribe(); tick = null; }
        super.onUnload();
    }
    @Override public void onPartUnload() {
        if (isFormed()) onStructureInvalid();
        super.onPartUnload();
    }

    private static final net.minecraft.server.level.TicketType<UUID> RECOVERY =
            net.minecraft.server.level.TicketType.create("astra_freight_recovery", java.util.Comparator.<UUID>naturalOrder(), 80);
    @Persisted private String freightShip = "";
    @Persisted private long missingSince = -1;
    @Persisted private String freightState = "idle";
    @Persisted private CompoundTag serviceRequests = new CompoundTag();

    public HvVehicle vehicle() { return vehicle; }
    public boolean superHeavy() { return heavy; }
    public boolean freightCarrier() { return !heavy && vehicle.orbitalDelivery(); }
    public String status() { return loading ? "loading" : freightState; }
    public int freightFuel() {
        var ship = craft();
        if (ship != null && ship.staged()) return requiredFuel(ship.propulsion());
        if (fuelMb > 0) return fuelMb;
        var inlet = tank(0);
        if (inlet == null) return 0;
        var fluid = inlet.tank.getFluidInTank(0);
        return usableFuel(BuiltInRegistries.FLUID.getKey(fluid.getFluid()).toString()) ? fluid.getAmount() : 0;
    }

    private static boolean usableFuel(String id) {
        return List.of("gtceu:rp_1_rocket_fuel", "gtceu:kerosene", "gtceu:light_fuel").contains(id);
    }

    public FlightRocket craft() {
        if (!(getLevel() instanceof ServerLevel level)) return null;
        if (!freightShip.isEmpty()) {
            UUID id = UUID.fromString(freightShip);
            for (var world : level.getServer().getAllLevels())
                if (world.getEntity(id) instanceof FlightRocket ship && !ship.isRemoved()
                        && identity.equals(ship.getPersistentData().getString("AstraIdentity"))) return ship;
        }
        for (var ship : level.getEntitiesOfClass(FlightRocket.class, new AABB(pad().above()).inflate(2).expandTowards(0, heavy ? 123 : 0, 0)))
            if (site(ship) == this) return ship;
        return null;
    }

    public boolean freightMissing(UUID ship) {
        if (!(getLevel() instanceof ServerLevel level) || ship == null) return false;
        var current = craft();
        if (current != null && ship.equals(current.getUUID())) {
            if (missingSince != -1) { missingSince = -1; markDirty(); }
            return false;
        }
        if (missingSince < 0) { missingSince = level.getGameTime(); markDirty(); }
        long elapsed = level.getGameTime() - missingSince;
        // Flight tickets expire on a server restart. The order still knows its carrier.
        // Revisit the orbital transfer column while the ledger waits for its entity.
        var space = level.getServer().getLevel(SpaceRuntime.host());
        if (elapsed <= 1200 && space != null && freightShip.equals(ship.toString())) {
            space.getChunkSource().addRegionTicket(RECOVERY, new net.minecraft.world.level.ChunkPos(pad()), 2, ship);
            space.resetEmptyTime();
        }
        return elapsed > 1200;
    }

    public boolean busy() {
        var ship = craft();
        return loading || ship != null && !ship.staged();
    }

    private boolean canAutomate(UUID actor) {
        return isFormed() && freightCarrier() && getLevel() instanceof ServerLevel level
                && level.dimension() == net.minecraft.world.level.Level.OVERWORLD && level.hasChunkAt(pad())
                && actor != null && (getOwnerUUID() == null || actor.equals(getOwnerUUID()))
                && SpaceRuntime.rocketTravelEnabled() && level.getServer().getLevel(SpaceRuntime.host()) != null;
    }

    public FlightRocket assembleFreight(UUID actor, UUID station) {
        if (!canAutomate(actor) || station == null || craft() != null) return null;
        var level = (ServerLevel)getLevel();
        var target = cn.minerealms.ImmersiveAstra.station.StationSystems.byId(level.getServer(), station);
        if (target == null || !target.canAccessCargo(actor) || !target.orbiting("earth")) return null;
        if (!clear(level, null)) { freightState = "carrier_busy"; return null; }
        var chemical = HvPropulsion.CHEMICAL;
        int kit = engine.isEmpty() ? find(Propulsion.flightKit(vehicle, chemical)) : -1;
        boolean prefilled = kit >= 0;
        if (!prefilled) {
            kit = find(dryKit());
            if (kit < 0) { freightState = "missing_kit"; return null; }
            if (engine.isEmpty()) {
                var inlet = tank(0);
                if (inlet == null) return null;
                String id = BuiltInRegistries.FLUID.getKey(inlet.tank.getFluidInTank(0).getFluid()).toString();
                if (!usableFuel(id)) { freightState = "missing_fuel"; return null; }
                fuel = id;
                engine = chemical.name();
            }
            if (!ready(chemical)) { loading = true; markDirty(); return null; }
        }
        var ship = new FlightRocket(Astra.ROCKET.get(), level);
        ship.prepareFreight(actor, station, pad(), vehicle);
        ship.getPersistentData().putLong("AstraSite", getPos().asLong());
        ship.getPersistentData().putString("AstraIdentity", identity);
        ship.getPersistentData().putString("AstraFuel", fuel);
        if (!level.addFreshEntity(ship)) return null;
        var bus = input();
        if (bus == null || bus.getInventory().extractItemInternal(kit, 1, false).isEmpty()) {
            ship.discard();
            return null;
        }
        freightShip = ship.getUUID().toString();
        missingSince = -1;
        freightState = "ready";
        engine = fuel = "";
        fuelMb = oxygenMb = 0;
        eu = 0;
        loading = false;
        markDirty();
        return ship;
    }

    public static boolean permitsTanker(FlightRocket ship) {
        var pad = site(ship);
        return pad != null && pad.craft() == ship && !pad.heavy && pad.vehicle == HvVehicle.C20
                && (pad.getOwnerUUID() == null || ship.owner().equals(pad.getOwnerUUID()))
                && pad.clear((ServerLevel)ship.level(), ship);
    }

    public boolean launchTanker(ServerPlayer pilot, UUID target) {
        var ship = craft();
        if (ship == null || !ship.atPad(pad()) || !canAutomate(pilot.getUUID()) || !permitsTanker(ship)
                || !qualified(pilot, ship.propulsion()) || !pilot.serverLevel().mayInteract(pilot, pad())) return false;
        var power = port(vehicle.foundationWidth() / 2 - 1);
        if (!(power instanceof EnergyHatchPartMachine hatch) || !hatch.isWorkingEnabled()
                || hatch.energyContainer.getEnergyStored() < TankerDepot.POWER
                || !tankerFluid(0, TankerDepot.FUEL, TankerDepot.FUEL_MB, false)
                || !tankerFluid(1, "gtceu:liquid_oxygen", TankerDepot.LOX_MB, false)
                || !ship.startTanker(pilot, target)) return false;
        drain(tank(0), TankerDepot.FUEL, TankerDepot.FUEL_MB);
        drain(tank(1), "gtceu:liquid_oxygen", TankerDepot.LOX_MB);
        hatch.energyContainer.removeEnergy(TankerDepot.POWER);
        return true;
    }

    private boolean tankerFluid(int index, String id, int amount, boolean refund) {
        var inlet = tank(index);
        var fluid = BuiltInRegistries.FLUID.getOptional(ResourceLocation.parse(id));
        if (inlet == null || !inlet.isWorkingEnabled() || fluid.isEmpty()) return false;
        var stack = new FluidStack(fluid.get(), amount);
        var simulate = net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE;
        return refund ? inlet.tank.fillInternal(stack, simulate) == amount
                : inlet.tank.drainInternal(stack, simulate).getAmount() == amount;
    }

    public boolean recoverTanker(ServerPlayer pilot) {
        var ship = craft();
        if (ship == null || ship.missionPurpose() != HvMissionPurpose.TANKER || ship.hasLuggage() || ship.isVehicle()
                || !ship.owner().equals(pilot.getUUID()) || site(ship) != this || !canAutomate(pilot.getUUID())
                || !pilot.serverLevel().mayInteract(pilot, pad())) return false;
        if (!ship.staged() && (!ship.landed() || !ship.computer().verifiedFlight()
                || !ship.computer().verifiedOrbit() || ship.transfers() != 2)) return false;
        if (ship.tankerCargo()) {
            var power = port(vehicle.foundationWidth() / 2 - 1);
            if (!(power instanceof EnergyHatchPartMachine hatch)
                    || hatch.energyContainer.getEnergyCapacity() - hatch.energyContainer.getEnergyStored() < TankerDepot.POWER
                    || !tankerFluid(0, TankerDepot.FUEL, TankerDepot.FUEL_MB, true)
                    || !tankerFluid(1, "gtceu:liquid_oxygen", TankerDepot.LOX_MB, true)) return false;
            tank(0).tank.fillInternal(new FluidStack(BuiltInRegistries.FLUID.get(ResourceLocation.parse(TankerDepot.FUEL)), TankerDepot.FUEL_MB), EXECUTE);
            tank(1).tank.fillInternal(new FluidStack(BuiltInRegistries.FLUID.get(ResourceLocation.parse("gtceu:liquid_oxygen")), TankerDepot.LOX_MB), EXECUTE);
            hatch.energyContainer.addEnergy(TankerDepot.POWER);
        }
        if (ship.staged()) ship.cancelTanker();
        else ship.discard();
        return true;
    }

    private static Long availableFluid(FluidHatchPartMachine inlet, boolean oxygen) {
        if (inlet == null) return null;
        var fluid = inlet.tank.getFluidInTank(0);
        var id = BuiltInRegistries.FLUID.getKey(fluid.getFluid()).toString();
        return (oxygen ? "gtceu:liquid_oxygen".equals(id) : usableFuel(id)) ? (long) fluid.getAmount() : 0L;
    }

    public Object lp2Reading(UUID owner, String pin) {
        if (!(getLevel() instanceof ServerLevel level)
                || !cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets.controls(level, getPos(), owner)
                || getOwnerUUID() != null && !owner.equals(getOwnerUUID())) return null;
        if (!isFormed()) return "value".equals(pin) ? "unformed" : null;
        var ship = craft();
        if (ship != null && !owner.equals(ship.owner())) return null;
        var power = port(vehicle.foundationWidth() / 2 - 1) instanceof EnergyHatchPartMachine hatch ? hatch : null;
        var fuelIn = tank(0);
        var oxygenIn = tank(1);
        return switch (pin) {
            case "purpose" -> ship == null ? null : ship.missionPurpose().name().toLowerCase(java.util.Locale.ROOT);
            case "energy" -> power == null ? null : power.energyContainer.getEnergyStored();
            case "fuel" -> availableFluid(fuelIn, false);
            case "oxygen" -> availableFluid(oxygenIn, true);
            case "value" -> {
                if (power == null || input() == null || fuelIn == null || oxygenIn == null) yield "offline";
                if (!power.isWorkingEnabled() || power.energyContainer.getEnergyStored() <= 0) yield "unpowered";
                if (!input().isWorkingEnabled() || !fuelIn.isWorkingEnabled() || !oxygenIn.isWorkingEnabled()
                        || !clear(level, ship)) yield "blocked";
                yield status();
            }
            default -> null;
        };
    }

    public UUID assembleService(String operation, UUID actor, UUID destination, UUID request) {
        if (vehicle != HvVehicle.C20 || !canAutomate(actor) || request == null
                || !TelemetryAssets.controls((ServerLevel)getLevel(), getPos(), actor)) return null;
        var purpose = switch (operation) {
            case "lp2_construct" -> HvMissionPurpose.CONSTRUCTION;
            case "lp2_supply" -> HvMissionPurpose.SUPPLY;
            case "lp2_repair" -> HvMissionPurpose.REPAIR;
            default -> null;
        };
        if (!StationFlight.allowed(getLevel().getServer(), actor, purpose, destination)) {
            freightState = "target_unavailable";
            return null;
        }
        var key = request.toString();
        if (serviceRequests.hasUUID(key)) return serviceRequests.getUUID(key);
        if (craft() != null) { freightState = "carrier_busy"; return null; }
        if (!action("assemble", actor)) {
            freightState = loading ? "loading" : "need_kit_or_clearance";
            return null;
        }
        var ship = craft();
        if (ship == null || !StationFlight.assign(ship, purpose, destination)) {
            freightState = "target_unavailable";
            return null;
        }
        if (serviceRequests.size() >= 128) serviceRequests.remove(serviceRequests.getAllKeys().iterator().next());
        serviceRequests.putUUID(key, ship.getUUID());
        freightState = "ready";
        markDirty();
        return ship.getUUID();
    }

    public static boolean permitsStationDeparture(FlightRocket ship) {
        var pad = site(ship);
        return pad != null && pad.canAutomate(ship.owner()) && pad.craft() == ship
                && TelemetryAssets.controls((ServerLevel)ship.level(), pad.getPos(), ship.owner())
                && pad.clear((ServerLevel)ship.level(), ship);
    }

    private boolean serviceFailure(String reason) {
        freightState = reason;
        markDirty();
        return false;
    }

    private boolean launchService(ServerPlayer actor, FlightRocket ship) {
        if (!ship.atPad(pad()) || !permitsStationDeparture(ship) || !qualified(actor, ship.propulsion())
                || actor.serverLevel() != getLevel() || !actor.serverLevel().mayInteract(actor, pad()))
            return serviceFailure("launch_rejected");
        var plan = StationFlight.plan(ship);
        if (plan == null || plan.mass() > HvCargo.MAX_PAYLOAD) return serviceFailure("target_unavailable");
        if (StationFlight.manifest(ship).getBoolean("Packed")) {
            if (!StationFlight.packed(ship, plan) || !ship.startStationFlight(actor, plan)) return serviceFailure("target_or_crew");
        } else {
            var bus = input();
            if (bus == null || !bus.isWorkingEnabled()) return serviceFailure("blocked");
            var inventory = bus.getInventory();
            var packed = new java.util.ArrayList<ItemStack>();
            var deductions = new java.util.LinkedHashMap<Integer, Integer>();
            for (var entry : plan.items().entrySet()) {
                int needed = entry.getValue();
                for (int slot = 0; slot < inventory.getSlots() && needed > 0; slot++) {
                    var part = inventory.extractItemInternal(slot, needed, true);
                    if (!part.is(entry.getKey())) continue;
                    deductions.put(slot, part.getCount());
                    packed.add(part.copy());
                    needed -= part.getCount();
                }
                if (needed != 0) return serviceFailure("need_service_cargo");
            }
            if (!(port(vehicle.foundationWidth() / 2 - 1) instanceof EnergyHatchPartMachine power)
                    || !power.isWorkingEnabled() || power.energyContainer.getEnergyStored() < plan.energy())
                return serviceFailure("unpowered");
            String propellant = ship.getPersistentData().getString("AstraFuel");
            if (propellant.isEmpty() && tank(0) != null)
                propellant = BuiltInRegistries.FLUID.getKey(tank(0).tank.getFluidInTank(0).getFluid()).toString();
            if (plan.fuel() > 0 && (!usableFuel(propellant) || !tankerFluid(0, propellant, plan.fuel(), false)
                    || !tankerFluid(1, "gtceu:liquid_oxygen", plan.oxygen(), false)))
                return serviceFailure("missing_fuel");
            // All deductions have been simulated on this formed machine. No debit when F1 is occupied.
            StationFlight.load(ship, packed, plan, propellant);
            if (!ship.startStationFlight(actor, plan)) {
                StationFlight.clear(ship);
                return serviceFailure("target_or_crew");
            }
            deductions.forEach((slot, count) -> inventory.extractItemInternal(slot, count, false));
            if (plan.energy() > 0) power.energyContainer.removeEnergy(plan.energy());
            if (plan.fuel() > 0) {
                drain(tank(0), propellant, plan.fuel());
                drain(tank(1), "gtceu:liquid_oxygen", plan.oxygen());
            }
        }
        freightState = "flying";
        markDirty();
        return true;
    }

    private boolean recoverService(ServerPlayer actor, FlightRocket ship) {
        if (!ship.staged() && (!ship.landed() || ship.transfers() != 2 || !ship.computer().verifiedFlight()
                || !ship.computer().verifiedOrbit())) return false;
        if (ship.hasLuggage() || ship.isVehicle() || site(ship) != this || !actor.getUUID().equals(ship.owner())) return false;
        if (StationFlight.signed(actor.server, ship.getUUID(), ship.owner())) StationFlight.clear(ship);
        var manifest = StationFlight.manifest(ship);
        if (manifest.getBoolean("Packed")) {
            var items = manifest.getList("Items", net.minecraft.nbt.Tag.TAG_COMPOUND);
            while (!items.isEmpty()) {
                var stack = ItemStack.parseOptional(actor.registryAccess(), items.getCompound(0));
                if (stack.isEmpty() || !export(stack, false)) return serviceFailure("output_full");
                items.remove(0);
            }
            int fuel = manifest.getInt("Fuel"), oxygen = manifest.getInt("Oxygen");
            long eu = manifest.getLong("Power");
            String fluid = manifest.getString("Fluid");
            if (eu > 0) {
                if (!(port(vehicle.foundationWidth() / 2 - 1) instanceof EnergyHatchPartMachine power)
                        || power.energyContainer.getEnergyCapacity() - power.energyContainer.getEnergyStored() < eu
                        || fuel > 0 && (!tankerFluid(0, fluid, fuel, true)
                        || !tankerFluid(1, "gtceu:liquid_oxygen", oxygen, true))) return serviceFailure("cargo_refund_full");
                if (fuel > 0) {
                    tank(0).tank.fillInternal(new FluidStack(BuiltInRegistries.FLUID.get(ResourceLocation.parse(fluid)), fuel), EXECUTE);
                    tank(1).tank.fillInternal(new FluidStack(BuiltInRegistries.FLUID.get(ResourceLocation.parse("gtceu:liquid_oxygen")), oxygen), EXECUTE);
                }
                power.energyContainer.addEnergy(eu);
            }
            StationFlight.clear(ship);
        }
        freightState = "ready";
        markDirty();
        if (ship.staged()) {
            StationFlight.unassign(ship);
            ship.computer().loadPayload(vehicle.payloadMass);
        } else {
            // Service flights, like tankers, cannot award a C-20 test-flight certificate.
            ship.discard();
        }
        return true;
    }

    public boolean action(String operation, UUID actor) {
        if (!isFormed() || !(getLevel() instanceof ServerLevel level) || actor == null
                || getOwnerUUID() != null && !actor.equals(getOwnerUUID())) return false;
        if (heavy) return workflowHeavy(operation, actor, level);
        var ship = craft();
        if (ship == null && "assemble".equals(operation)) {
            var pilot = level.getServer().getPlayerList().getPlayer(actor);
            if (pilot == null || pilot.serverLevel() != level || !pilot.isAlive() || pilot.isSpectator()
                    || !pilot.mayBuild() || !level.mayInteract(pilot, getPos()) || !level.mayInteract(pilot, pad())
                    || !SpaceRuntime.rocketTravelEnabled() || level.getServer().getLevel(SpaceRuntime.host()) == null
                    || !level.hasChunkAt(pad()) || !clear(level, null)) return false;
            return stage(pilot, true);
        }
        if (ship == null || !actor.equals(ship.owner()) || site(ship) != this) return false;
        if (StationFlight.assigned(ship)) {
            var pilot = level.getServer().getPlayerList().getPlayer(actor);
            if (pilot == null || !pilot.isAlive() || pilot.isSpectator() || !pilot.mayBuild()
                    || !TelemetryAssets.controls(level, getPos(), actor)) return serviceFailure("unauthorized");
            return switch (operation) {
                case "hold" -> ship.holdCountdown() || ship.staged();
                case "load" -> ship.staged() && ship.loaded();
                case "recover" -> recoverService(pilot, ship);
                case "launch" -> launchService(pilot, ship);
                default -> false;
            };
        }
        if (ship.missionPurpose() == HvMissionPurpose.TANKER) {
            var pilot = level.getServer().getPlayerList().getPlayer(actor);
            if ("hold".equals(operation)) return ship.holdCountdown();
            return pilot != null && pilot.serverLevel() == level && pilot.isAlive() && !pilot.isSpectator()
                    && "recover".equals(operation) && recoverTanker(pilot);
        }
        if (!ship.isFreight()) {
            var pilot = level.getServer().getPlayerList().getPlayer(actor);
            if (pilot == null || !pilot.isAlive() || pilot.isSpectator() || !pilot.mayBuild()) return false;
            if ("recover".equals(operation)) {
                return ship.landed() && !ship.isCrewed() && LaunchCargo.unload(ship, this)
                        && ship.interact(pilot, InteractionHand.MAIN_HAND).consumesAction();
            }
            if ("hold".equals(operation)) return ship.holdCountdown();
            if ("load".equals(operation)) return ship.staged();
            if (!"launch".equals(operation) || !ship.staged() || !clear(level, ship)
                    || !SpaceRuntime.rocketTravelEnabled() || level.getServer().getLevel(SpaceRuntime.host()) == null
                    || (vehicle == HvVehicle.C20 || ship.propulsion().arcane()) && !qualified(pilot,ship.propulsion())
                    || !ship.start(pilot, false)) return false;
            return true;
        }
        if (!canAutomate(actor)) return false;
        if ("hold".equals(operation)) {
            if (ship.computer().phase() != HvFlightComputer.Phase.COUNTDOWN && !ship.staged()) return false;
            if (!ship.staged() && !ship.holdCountdown()) return false;
            freightState = "paused";
            return true;
        }
        if ("load".equals(operation)) return ship.loaded();
        if (!"launch".equals(operation) || !clear((ServerLevel)getLevel(), ship)) return false;
        boolean started = ship.startFreight(ship.stationId());
        freightState = started ? "flying" : "carrier_busy";
        return started;
    }

    public boolean requestStationSupply(UUID actor, UUID station) {
        return requestSupply(actor, station, false);
    }

    public boolean requestElevatorCargo(UUID actor, UUID route) {
        return requestSupply(actor, route, true);
    }

    private boolean requestSupply(UUID actor, UUID station, boolean elevator) {
        if (!heavy || !isFormed() || loading || !(getLevel() instanceof ServerLevel level)
                || level.dimension() != net.minecraft.world.level.Level.OVERWORLD
                || !SpaceRuntime.rocketTravelEnabled() || level.getServer().getLevel(SpaceRuntime.host()) == null
                || !TelemetryAssets.controls(level, getPos(), actor)
                || getOwnerUUID() != null && !actor.equals(getOwnerUUID())
                || !(craft() instanceof RocketEntity ship) || !clear(level, ship)) return false;
        if (!ship.atPad(pad()) || !actor.equals(ship.owner()) || !ship.loaded() || ship.isVehicle() || ship.hasLuggage())
            return false;
        if (elevator) {
            if (ElevatorConstruction.destination(level.getServer(), station, actor) == null) return false;
            LaunchCargo.load(ship, input());
        }
        return ship.startSupply(level, actor, station, getPos(), elevator);
    }

    public static boolean permitsSupplyDeparture(RocketEntity ship) {
        if (!(ship.level() instanceof ServerLevel level) || !ship.loaded() || ship.isVehicle()
                || !SpaceRuntime.rocketTravelEnabled()) return false;
        var pad = site(ship);
        return pad != null && pad.heavy && (pad.getOwnerUUID() == null || ship.owner().equals(pad.getOwnerUUID()))
                && TelemetryAssets.controls(level, pad.getPos(), ship.owner()) && pad.clear(level, ship);
    }

    private boolean workflowHeavy(String operation, UUID actor, ServerLevel level) {
        if (level.dimension() != net.minecraft.world.level.Level.OVERWORLD || !TelemetryAssets.controls(level, getPos(), actor))
            return false;
        var craft = craft();
        if ("assemble".equals(operation)) {
            if (craft != null) return craft.staged() && actor.equals(craft.owner());
            if (!level.hasChunkAt(pad()) || !clear(level, null)) return false;
            return assembleHeavy(level, actor) != null;
        }
        if (!(craft instanceof RocketEntity ship) || !actor.equals(ship.owner())) return false;
        return switch (operation) {
            case "load" -> loadHeavy(ship);
            case "hold" -> {
                boolean wasLoading = loading;
                loading = false;
                markDirty();
                yield wasLoading || ship.holdCountdown() || ship.staged();
            }
            case "recover" -> {
                if (!ship.landed() || site(ship) != this || !LaunchCargo.unload(ship, this)
                        || !ship.readyForRecovery() || !export(new ItemStack(Propulsion.ORBITAL_DATA.get()), false)) yield false;
                ship.finishRecovery(level);
                freightShip = "";
                markDirty();
                yield true;
            }
            default -> false;
        };
    }

    private RocketEntity assembleHeavy(ServerLevel level, UUID actor) {
        var bus = input();
        int kit = find(dryKit());
        if (bus == null || kit < 0) return null;
        var ship = new RocketEntity(cn.minerealms.ImmersiveAstra.rocket.HeavySystems.ROCKET.get(), level);
        ship.prepare(actor, pad().above());
        ship.addGroundResources(fuelMb, oxygenMb, eu);
        ship.getPersistentData().putLong("AstraSite", getPos().asLong());
        ship.getPersistentData().putString("AstraIdentity", identity);
        ship.getPersistentData().putString("AstraFuel", fuel);
        if (!level.addFreshEntity(ship)) return null;
        if (!bus.getInventory().extractItemInternal(kit, 1, false).is(dryKit())) {
            ship.discard();
            return null;
        }
        freightShip = ship.getUUID().toString();
        missingSince = -1;
        TelemetryAssets.heavyAssembled(level, getPos(), ship.getUUID());
        engine = fuel = "";
        fuelMb = oxygenMb = 0;
        eu = 0;
        loading = false;
        markDirty();
        return ship;
    }

    private boolean loadHeavy(RocketEntity ship) {
        if (!ship.staged()) return false;
        LaunchCargo.load(ship, input());
        if (ship.loaded()) return true;
        if (ship.getPersistentData().getString("AstraFuel").isEmpty()) {
            var inlet = tank(0);
            if (inlet == null) return false;
            String available = BuiltInRegistries.FLUID.getKey(inlet.tank.getFluidInTank(0).getFluid()).toString();
            if (!List.of("gtceu:rocket_fuel", "gtceu:rp_1_rocket_fuel").contains(available)) return false;
            ship.getPersistentData().putString("AstraFuel", available);
        }
        loading = true;
        markDirty();
        return true;
    }

    private void fillHeavy(RocketEntity ship) {
        if (!ship.staged() || !(port(2) instanceof EnergyHatchPartMachine hatch)
                || !hatch.isWorkingEnabled()) return;
        int added = drain(tank(0), ship.getPersistentData().getString("AstraFuel"),
                Math.min(200, RocketEntity.GROUND_FUEL - ship.loadedFuel()));
        int oxygen = drain(tank(1), "gtceu:liquid_oxygen",
                Math.min(200, RocketEntity.GROUND_OXIDIZER - ship.loadedOxidizer()));
        long energy = hatch.energyContainer.removeEnergy(Math.min(16_000, RocketEntity.GROUND_ENERGY - ship.loadedEnergy()));
        ship.addGroundResources(added, oxygen, energy);
        if (ship.loaded()) { loading = false; markDirty(); }
    }

    public BlockPos pad() {
        int depth = heavy ? 28 : HvLayout.pad(vehicle).depth() / 2;
        return getPos().relative(getFrontFacing().getOpposite(), depth)
                .above(heavy ? 1 : vehicle.foundationHeight() - 2);
    }

    private MetaMachine port(int offset) {
        var pos = getPos().relative(getFrontFacing().getClockWise(), offset);
        return getLevel().isLoaded(pos) ? MetaMachine.getMachine(getLevel(), pos) : null;
    }
    private ItemBusPartMachine input() {
        return port(heavy ? -6 : -vehicle.foundationWidth() / 2) instanceof ItemBusPartMachine bus ? bus : null;
    }
    private FluidHatchPartMachine tank(int index) {
        int offset = heavy ? -4 + index * 2 : 1 + index - vehicle.foundationWidth() / 2;
        return port(offset) instanceof FluidHatchPartMachine hatch ? hatch : null;
    }
    private int find(net.minecraft.world.item.Item target) {
        var bus = input();
        if (target == null || bus == null || !bus.isWorkingEnabled()) return -1;
        var inv = bus.getInventory();
        for (int i = 0; i < inv.getSlots(); i++)
            if (inv.extractItemInternal(i, 1, true).is(target)) return i;
        return -1;
    }

    boolean export(ItemStack stack, boolean simulate) {
        if (!(port(heavy ? 4 : vehicle.foundationWidth() / 2) instanceof ItemBusPartMachine bus)
                || !bus.isWorkingEnabled()) return false;
        var inv = bus.getInventory();
        for (int i = 0; i < inv.getSlots(); i++) {
            if (inv.insertItemInternal(i, stack.copy(), true).isEmpty())
                return simulate || inv.insertItemInternal(i, stack.copy(), false).isEmpty();
        }
        return false;
    }

    private static net.minecraft.world.item.Item upgrade(HvPropulsion profile) {
        return switch (profile) {
            case CHEMICAL -> null;
            case THAUMIC_EV_V1 -> Propulsion.THAUMIC_EV.get();
            case THAUMIC_IV_V1 -> Propulsion.THAUMIC_IV.get();
            case STARLIGHT_EV_V1 -> Propulsion.STARLIGHT_EV.get();
            case STARLIGHT_IV_V1 -> Propulsion.STARLIGHT_IV.get();
        };
    }
    private net.minecraft.world.item.Item dryKit() {
        if (heavy) return LaunchSystems.HEAVY.get();
        return switch (vehicle) {
            case P01 -> Propulsion.P01_KIT.get();
            case L10 -> Propulsion.L10_KIT.get();
            case C20 -> Propulsion.C20_KIT.get();
            case H40 -> Propulsion.H40_KIT.get();
        };
    }

    private int requiredFuel(HvPropulsion profile) { return heavy ? RocketEntity.GROUND_FUEL : profile.fuelMb(vehicle); }
    private int requiredOxygen(HvPropulsion profile) { return heavy ? RocketEntity.GROUND_OXIDIZER : profile.oxygenMb(vehicle); }
    private long requiredEnergy() { return heavy ? RocketEntity.GROUND_ENERGY : vehicle.batteryEu; }

    private static int drain(FluidHatchPartMachine hatch, String id, int amount) {
        if (amount <= 0 || hatch == null || !hatch.isWorkingEnabled()) return 0;
        var fluid = BuiltInRegistries.FLUID.getOptional(ResourceLocation.parse(id));
        if (fluid.isEmpty()) return 0;
        return hatch.tank.drainInternal(new FluidStack(fluid.get(), amount), EXECUTE).getAmount();
    }

    private boolean ready(HvPropulsion profile) {
        return fuelMb == requiredFuel(profile) && oxygenMb == requiredOxygen(profile) && eu == requiredEnergy();
    }

    private void fill() {
        if (!isFormed() || !loading) return;
        if (heavy && craft() instanceof RocketEntity ship) {
            fillHeavy(ship);
            return;
        }
        if (engine.isEmpty()) return;
        var profile = HvPropulsion.valueOf(engine);
        if (find(dryKit()) < 0 || profile.arcane() && (find(upgrade(profile)) < 0
                || find(Propulsion.ORBITAL_DATA.get()) < 0 || !Propulsion.enabled(engine.startsWith("THAUMIC")))) return;
        if (!(port(heavy ? 2 : vehicle.foundationWidth() / 2 - 1) instanceof EnergyHatchPartMachine hatch)
                || !hatch.isWorkingEnabled()) return;
        int added = drain(tank(0), fuel, Math.min(200, requiredFuel(profile) - fuelMb));
        int oxygen = drain(tank(1), "gtceu:liquid_oxygen", Math.min(heavy ? 200 : 400, requiredOxygen(profile) - oxygenMb));
        long accepted = hatch.energyContainer.removeEnergy(Math.min(heavy ? 16000 : 7680, requiredEnergy() - eu));
        fuelMb += added;
        oxygenMb += oxygen;
        eu += accepted;
        if (ready(profile)) loading = false;
        if (added != 0 || oxygen != 0 || accepted != 0) markDirty();
    }

    static LaunchComplexMachine site(FlightRocket ship) {
        var data = ship.getPersistentData();
        if (!data.contains("AstraSite")) return null;
        var pos = BlockPos.of(data.getLong("AstraSite"));
        if (!ship.level().isLoaded(pos) || !(MetaMachine.getMachine(ship.level(), pos) instanceof LaunchComplexMachine site)
                || !site.isFormed() || !site.identity.equals(data.getString("AstraIdentity"))) return null;
        return site;
    }

    private boolean clear(ServerLevel level, FlightRocket ship) {
        var pos = pad();
        int radius = heavy ? 10 : vehicle == HvVehicle.P01 ? 3 : 4;
        var area = new AABB(pos.above()).inflate(radius, 0, radius)
                .expandTowards(0, level.getMaxBuildHeight() - pos.getY(), 0);
        return pos.getY() + (heavy ? 138 : vehicle.height) < level.getMaxBuildHeight()
                && level.getWorldBorder().isWithinBounds(area) && level.noCollision(ship, area)
                && level.getEntitiesOfClass(FlightRocket.class, area, other -> other != ship).isEmpty();
    }

    private static boolean tell(ServerPlayer player, String id, Object... args) {
        player.displayClientMessage(Component.translatable("astra.launch." + id, args), true);
        return false;
    }

    private static boolean qualified(ServerPlayer player, HvPropulsion profile) {
        return (!profile.arcane() || Propulsion.enabled(profile.name().startsWith("THAUMIC")))
                && player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getBoolean("immersiveastra:orbital");
    }

    boolean action(ServerPlayer pilot, int entityId, int mode, UUID route) {
        var level = pilot.serverLevel();
        if (getOwnerUUID() != null && !pilot.getUUID().equals(getOwnerUUID())) return tell(pilot, "owner");
        if (!level.isLoaded(pad()) || !level.mayInteract(pilot, pad())) return tell(pilot, "blocked");
        if (!SpaceRuntime.rocketTravelEnabled() || level.getServer().getLevel(SpaceRuntime.host()) == null)
            return tell(pilot, "space");
        for (var ship : level.getEntitiesOfClass(FlightRocket.class, new AABB(pad().above()).inflate(2).expandTowards(0, heavy ? 123 : 0, 0))) {
            if (site(ship) != this || !pilot.getUUID().equals(ship.owner())) return tell(pilot, "owner");
            if (StationFlight.assigned(ship)) {
                if (mode != MissionControl.OPEN) return false;
                return ship.landed() || pilot.isShiftKeyDown() ? recoverService(pilot, ship) : launchService(pilot, ship);
            }
            if (ship.missionPurpose() == HvMissionPurpose.TANKER)
                return mode == MissionControl.OPEN && recoverTanker(pilot);
            if (ship.isFreight()) return tell(pilot, "blocked");
            if (ship.landed() && mode == MissionControl.OPEN) {
                if (!LaunchCargo.unload(ship, this)) return tell(pilot, "output");
                return ship.interact(pilot, InteractionHand.MAIN_HAND).consumesAction();
            }
            if (!ship.atPad(pad())) return false;
            if (mode == MissionControl.OPEN) {
                if (ship instanceof RocketEntity rocket && !rocket.loaded()) {
                    loadHeavy(rocket);
                    return tell(pilot, "loading", rocket.loadedFuel(), RocketEntity.GROUND_FUEL,
                            rocket.loadedOxidizer(), RocketEntity.GROUND_OXIDIZER, rocket.loadedEnergy(), RocketEntity.GROUND_ENERGY);
                }
                return panel(pilot, ship);
            }
            if (ship.getId() != entityId) return false;
            if (mode == MissionControl.CONSTRUCTION) {
                return heavy && route != null && requestElevatorCargo(pilot.getUUID(), route)
                        || tell(pilot, "construction_unavailable", ElevatorConstruction.casing().getDescription());
            }
            if (mode == MissionControl.UNLOAD) {
                if (L10Relays.loaded(ship)) return tell(pilot, "output");
                if (ship instanceof RocketEntity rocket && !LaunchCargo.unload(rocket, this)) return tell(pilot, "output");
                var kit = heavy ? dryKit() : Propulsion.flightKit(vehicle, ship.propulsion());
                if (!export(new ItemStack(kit), false)) return tell(pilot, "output");
                if (ship instanceof RocketEntity rocket) {
                    fuel = ship.getPersistentData().getString("AstraFuel");
                    engine = fuel.isEmpty() ? "" : HvPropulsion.CHEMICAL.name();
                    eu = rocket.loadedEnergy();
                    fuelMb = rocket.loadedFuel();
                    oxygenMb = rocket.loadedOxidizer();
                    loading = false;
                    markDirty();
                }
                ship.discard();
                return true;
            }
            if (mode != MissionControl.TEST && mode != MissionControl.CREW) return false;
            if ((vehicle == HvVehicle.C20 || ship.propulsion().arcane()) && !qualified(pilot, ship.propulsion()))
                return tell(pilot, "orbit");
            if (!clear(level, ship)) return tell(pilot, "blocked");
            if (!ship.start(pilot, mode == MissionControl.CREW)) return false;
            if (heavy) LaunchCargo.load(ship, input());
            return true;
        }
        if (mode != MissionControl.OPEN) return false;
        if (pilot.isShiftKeyDown() && !engine.isEmpty()) return purge(pilot);
        if (!clear(level, null)) return tell(pilot, "blocked");
        return stage(pilot, false);
    }

    private boolean purge(ServerPlayer pilot) {
        loading = false;
        markDirty();
        if (!heavy) return tell(pilot, "paused");
        if (!(port(6) instanceof FluidHatchPartMachine outlet)) return tell(pilot, "output");
        if (fuelMb > 0) fuelMb -= outlet.tank.fillInternal(new FluidStack(
                BuiltInRegistries.FLUID.get(ResourceLocation.parse(fuel)), fuelMb), EXECUTE);
        else if (oxygenMb > 0) oxygenMb -= outlet.tank.fillInternal(new FluidStack(
                BuiltInRegistries.FLUID.get(ResourceLocation.parse("gtceu:liquid_oxygen")), oxygenMb), EXECUTE);
        if (fuelMb == 0 && oxygenMb == 0) engine = "";
        return tell(pilot, "drained", fuelMb, oxygenMb);
    }

    private boolean stage(ServerPlayer pilot, boolean remote) {
        var profile = engine.isEmpty() ? HvPropulsion.CHEMICAL : HvPropulsion.valueOf(engine);
        if (!heavy && engine.isEmpty()) {
            for (var option : HvPropulsion.values()) {
                if (option.supports(vehicle) && find(Propulsion.flightKit(vehicle, option)) >= 0)
                    return assemble(pilot, option, true, remote);
            }
            if (vehicle == HvVehicle.L10) for (var option : HvPropulsion.values()) {
                if (option.arcane() && find(upgrade(option)) >= 0) { profile = option; break; }
            }
        }
        if (find(dryKit()) < 0) return tell(pilot, "kit", dryKit().getDescription());
        if (profile.arcane() && (!qualified(pilot, profile) || find(upgrade(profile)) < 0
                || find(Propulsion.ORBITAL_DATA.get()) < 0)) return tell(pilot, "orbit");
        if (engine.isEmpty()) {
            if (tank(0) == null) return tell(pilot, "fuel");
            String id = BuiltInRegistries.FLUID.getKey(tank(0).tank.getFluidInTank(0).getFluid()).toString();
            if (profile.arcane() ? !id.equals(profile.fuelId()) : heavy
                    ? !List.of("gtceu:rocket_fuel", "gtceu:rp_1_rocket_fuel").contains(id)
                    : !List.of("gtceu:rp_1_rocket_fuel", "gtceu:kerosene", "gtceu:light_fuel").contains(id))
                return tell(pilot, heavy ? "heavy_fuel" : "fuel");
            fuel = id;
            engine = profile.name();
        }
        if (ready(profile)) return assemble(pilot, profile, false, remote);
        loading = true;
        markDirty();
        return tell(pilot, "loading", fuelMb, requiredFuel(profile), oxygenMb, requiredOxygen(profile), eu, requiredEnergy());
    }

    private boolean assemble(ServerPlayer pilot, HvPropulsion profile, boolean prefilled, boolean remote) {
        if (heavy) {
            var ship = assembleHeavy(pilot.serverLevel(), pilot.getUUID());
            return ship != null && (remote || panel(pilot, ship));
        }
        if (profile.arcane() && !qualified(pilot, profile)) return tell(pilot, "orbit");
        var bus = input();
        int kit = find(prefilled ? Propulsion.flightKit(vehicle, profile) : dryKit());
        int extra = !prefilled && profile.arcane() ? find(upgrade(profile)) : -1;
        if (bus == null || kit < 0 || !prefilled && profile.arcane() && extra < 0) return false;
        var level = pilot.serverLevel();
        var ship = new FlightRocket(Astra.ROCKET.get(), level);
        ship.prepare(pilot, pad().above(), vehicle, profile);
        ship.getPersistentData().putLong("AstraSite", getPos().asLong());
        ship.getPersistentData().putString("AstraIdentity", identity);
        ship.getPersistentData().putString("AstraFuel", fuel);
        if (!level.addFreshEntity(ship)) return false;
        freightShip = ship.getUUID().toString();
        missingSince = -1;
        bus.getInventory().extractItemInternal(kit, 1, false);
        if (extra >= 0) bus.getInventory().extractItemInternal(extra, 1, false);
        engine = fuel = "";
        fuelMb = oxygenMb = 0;
        eu = 0;
        loading = false;
        markDirty();
        return remote || panel(pilot, ship);
    }

    private boolean panel(ServerPlayer pilot, FlightRocket ship) {
        var targets = heavy && TelemetryAssets.controls(pilot.serverLevel(), getPos(), pilot.getUUID())
                ? ElevatorRoutes.freightSites(pilot.server, pilot.getUUID()::equals).stream()
                    .filter(site -> ElevatorConstruction.destination(pilot.server, site.id(), pilot.getUUID()) != null)
                    .map(ElevatorRoutes.FreightSite::id).limit(16).toList() : List.<UUID>of();
        PacketDistributor.sendToPlayer(pilot, new MissionControl.Panel(getPos(), ship.getId(), heavy ? "S-50" : vehicle.display,
                heavy ? "HEAVY" : ship.propulsion().name().replace("_V1", "").replace('_', ' '), vehicle == HvVehicle.C20, targets));
        return true;
    }

    @Override public void addDisplayText(List<Component> lines) {
        lines.add(Component.translatable(isFormed() ? "astra.launch.hint" : "gtceu.multiblock.invalid_structure"));
    }
}
