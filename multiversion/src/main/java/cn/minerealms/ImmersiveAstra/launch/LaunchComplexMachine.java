package cn.minerealms.ImmersiveAstra.launch;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.hv.*;
import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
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

    private BlockPos pad() {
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

    private int requiredFuel(HvPropulsion profile) { return heavy ? 10000 : profile.fuelMb(vehicle); }
    private int requiredOxygen(HvPropulsion profile) { return heavy ? 16000 : profile.oxygenMb(vehicle); }
    private long requiredEnergy() { return heavy ? 2000000 : vehicle.batteryEu; }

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
        if (!isFormed() || !loading || engine.isEmpty()) return;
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

    boolean action(ServerPlayer pilot, int entityId, int mode) {
        var level = pilot.serverLevel();
        if (getOwnerUUID() != null && !pilot.getUUID().equals(getOwnerUUID())) return tell(pilot, "owner");
        if (!level.isLoaded(pad()) || !level.mayInteract(pilot, pad())) return tell(pilot, "blocked");
        if (!SpaceRuntime.rocketTravelEnabled() || level.getServer().getLevel(SpaceRuntime.SPACE) == null)
            return tell(pilot, "space");
        for (var ship : level.getEntitiesOfClass(FlightRocket.class, new AABB(pad().above()).inflate(2).expandTowards(0, heavy ? 123 : 0, 0))) {
            if (site(ship) != this || !pilot.getUUID().equals(ship.owner())) return tell(pilot, "owner");
            if (ship.landed() && mode == MissionControl.OPEN) {
                if (!LaunchCargo.unload(ship, this)) return tell(pilot, "output");
                return ship.interact(pilot, InteractionHand.MAIN_HAND).consumesAction();
            }
            if (!ship.atPad(pad())) return false;
            if (mode == MissionControl.OPEN) return panel(pilot, ship);
            if (ship.getId() != entityId) return false;
            if (mode == MissionControl.UNLOAD) {
                var kit = heavy ? dryKit() : Propulsion.flightKit(vehicle, ship.propulsion());
                if (!export(new ItemStack(kit), false)) return tell(pilot, "output");
                if (heavy) {
                    engine = HvPropulsion.CHEMICAL.name();
                    fuel = ship.getPersistentData().getString("AstraFuel");
                    eu = requiredEnergy();
                    fuelMb = 10000;
                    oxygenMb = 16000;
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
        return stage(pilot);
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

    private boolean stage(ServerPlayer pilot) {
        var profile = engine.isEmpty() ? HvPropulsion.CHEMICAL : HvPropulsion.valueOf(engine);
        if (!heavy && engine.isEmpty()) {
            for (var option : HvPropulsion.values()) {
                if (option.supports(vehicle) && find(Propulsion.flightKit(vehicle, option)) >= 0)
                    return assemble(pilot, option, true);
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
        if (ready(profile)) return assemble(pilot, profile, false);
        loading = true;
        markDirty();
        return tell(pilot, "loading", fuelMb, requiredFuel(profile), oxygenMb, requiredOxygen(profile), eu, requiredEnergy());
    }

    private boolean assemble(ServerPlayer pilot, HvPropulsion profile, boolean prefilled) {
        if (profile.arcane() && !qualified(pilot, profile)) return tell(pilot, "orbit");
        var bus = input();
        int kit = find(prefilled ? Propulsion.flightKit(vehicle, profile) : dryKit());
        int extra = !prefilled && profile.arcane() ? find(upgrade(profile)) : -1;
        if (bus == null || kit < 0 || !prefilled && profile.arcane() && extra < 0) return false;
        var level = pilot.serverLevel();
        FlightRocket ship = heavy ? new cn.minerealms.ImmersiveAstra.rocket.RocketEntity(
                cn.minerealms.ImmersiveAstra.rocket.HeavySystems.ROCKET.get(), level) : new FlightRocket(Astra.ROCKET.get(), level);
        ship.prepare(pilot, pad().above(), vehicle, profile);
        ship.getPersistentData().putLong("AstraSite", getPos().asLong());
        ship.getPersistentData().putString("AstraIdentity", identity);
        ship.getPersistentData().putString("AstraFuel", fuel);
        if (!level.addFreshEntity(ship)) return false;
        bus.getInventory().extractItemInternal(kit, 1, false);
        if (extra >= 0) bus.getInventory().extractItemInternal(extra, 1, false);
        engine = fuel = "";
        fuelMb = oxygenMb = 0;
        eu = 0;
        loading = false;
        markDirty();
        return panel(pilot, ship);
    }

    private boolean panel(ServerPlayer pilot, FlightRocket ship) {
        PacketDistributor.sendToPlayer(pilot, new MissionControl.Panel(getPos(), ship.getId(), vehicle.display,
                heavy ? "HEAVY" : ship.propulsion().name().replace("_V1", "").replace('_', ' '), vehicle == HvVehicle.C20));
        return true;
    }

    @Override public void addDisplayText(List<Component> lines) {
        lines.add(Component.translatable(isFormed() ? "astra.launch.hint" : "gtceu.multiblock.invalid_structure"));
    }
}
