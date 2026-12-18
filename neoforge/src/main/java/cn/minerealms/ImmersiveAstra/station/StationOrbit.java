package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.crew.CrewSystems;
import cn.minerealms.ImmersiveAstra.core.station.StationBodies;
import cn.minerealms.ImmersiveAstra.lunar.LunarSystems;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.fluids.FluidStack;
import java.util.Set;

/** Virtual Kepler transfer. The physical station remains in its persistent space region. */
final class StationOrbit {
    enum Phase { IDLE, DEPARTURE_BURN, TRANSFER_COAST, APPROACH, CAPTURE_BURN }
    // Matched tank limits prevent a pipe filling both tanks to an unusable 1:1 mixture.
    static int capacity(int tank) { return tank == 1 ? 120_000 : tank == 2 ? 216_000 : 0; }
    static final Set<String> FUELS = Set.of("gtceu:light_fuel","gtceu:kerosene","gtceu:rp_1_rocket_fuel");
    static final String LOX = "gtceu:liquid_oxygen";
    String body = "earth", destination = "earth", propellant = "gtceu:light_fuel";
    int driveTier, journey, scrubber = 16000;
    double fuel, oxidizer, used;
    boolean commissioned;
    boolean moving() { return !body.equals(destination); }

    Phase phase() {
        if (!moving()) return Phase.IDLE;
        if (journey < 25) return Phase.DEPARTURE_BURN;
        if (journey < 80) return Phase.TRANSFER_COAST;
        if (journey < 100) return Phase.APPROACH;
        return Phase.CAPTURE_BURN;
    }

    void save(CompoundTag tag) {
        tag.putString("Body",body);
        tag.putString("Destination",destination);
        tag.putInt("JourneySeconds",journey);
        tag.putInt("DriveTier",driveTier);
        tag.putString("Propellant",propellant);
        tag.putDouble("Fuel",fuel);
        tag.putDouble("Oxidizer",oxidizer);
        tag.putDouble("Used",used);
        tag.putBoolean("Commissioned",commissioned);
        tag.putInt("Scrubber",scrubber);
    }

    void load(CompoundTag tag) {
        if (!tag.contains("Body")) return;
        var current = tag.getString("Body");
        var target = tag.getString("Destination");
        body = StationBodies.valid(current) ? current : StationBodies.EARTH;
        destination = StationBodies.valid(target) ? target : body;
        if (StationBodies.isAlfheim(current) || StationBodies.isAlfheim(target)) {
            destination = body;
            journey = 0;
        } else journey = Math.clamp(tag.getInt("JourneySeconds"),0,264);
        driveTier=Math.clamp(tag.getInt("DriveTier"),0,3);
        if(!tag.contains("DriveTier") && journey>=25)
            journey=journey<205?25+(journey-25)*55/180:journey<245?80+(journey-205)/2:100+journey-245;
        journey=Math.min(journey,119);
        commissioned = tag.getBoolean("Commissioned");
        if (FUELS.contains(tag.getString("Propellant"))) propellant = tag.getString("Propellant");
        fuel = Math.clamp(tag.getDouble("Fuel"),0,capacity(1));
        oxidizer = Math.clamp(tag.getDouble("Oxidizer"),0,capacity(2));
        used = Math.max(0,tag.getDouble("Used"));
        scrubber = Math.clamp(tag.getInt("Scrubber"),0,64000);
    }

    FluidStack contents(int tank) {
        var fluid = BuiltInRegistries.FLUID.getOptional(ResourceLocation.parse(tank == 1 ? propellant : LOX));
        int amount = (int)(tank == 1 ? fuel : oxidizer);
        return amount == 0 || fluid.isEmpty() ? FluidStack.EMPTY : new FluidStack(fluid.get(),amount);
    }

    boolean accepts(int tank, FluidStack stack) {
        if (stack.isEmpty() || moving() || tank < 1 || tank > 2) return false;
        String name = BuiltInRegistries.FLUID.getKey(stack.getFluid()).toString();
        if (tank == 1) return FUELS.contains(name) && (fuel < 1 || propellant.equals(name));
        return tank == 2 && name.equals(LOX);
    }

    int fill(StationService s, FluidStack fluid, boolean execute) {
        int tank = accepts(1,fluid) ? 1 : accepts(2,fluid) ? 2 : 0;
        if (tank == 0) return 0;
        int accepted = Math.min(fluid.getAmount(),(int)(capacity(tank) - (tank == 1 ? fuel : oxidizer)));
        if (execute && accepted > 0) {
            if (tank == 1) {
                propellant = BuiltInRegistries.FLUID.getKey(fluid.getFluid()).toString();
                fuel += accepted;
            } else oxidizer += accepted;
            s.index.setDirty();
        }
        return accepted;
    }

    private double required(StationService s,double deltaV) {
        int cells = 0;
        for (int d=0;d<=s.deck;d++) cells += StationPlan.deck(s,d).walls().size();
        double mass = 3500 + cells * 10d + fuel * .8 + oxidizer * 1.14;
        return mass * (1 - Math.exp(-deltaV / (350 * 9.80665))) / (.8 + 1.8 * 1.14);
    }

    void status(ServerPlayer player) {
        player.displayClientMessage(Component.translatable("astra.station.orbit",body,destination,
                Component.translatable("immersiveastra.station.travel."+phase().name().toLowerCase(java.util.Locale.ROOT)),
                journey,(int)fuel,(int)oxidizer,scrubber),false);
    }

    int command(ServerPlayer player, StationService s, String action) {
        if (s == null || s.sealed || !s.owns(player.getUUID()) || !SpaceRuntime.inSpace(player.level())
                || player.isSpectator() || player.isPassenger() || StationSystems.stationAt(player.serverLevel(),player.blockPosition()) != s)
            return deny(player,"private");
        if (action.equals("supply")) {
            var stack = player.getMainHandItem();
            if (!stack.is(LunarSystems.SUPPLY_CARTRIDGE.get()) || s.oxygen == StationService.OXYGEN && scrubber == 64000)
                return deny(player,"supply");
            s.oxygen = Math.min(StationService.OXYGEN,s.oxygen + 1000);
            scrubber = Math.min(64000,scrubber + 1000);
            if (!player.hasInfiniteMaterials()) stack.shrink(1);
        } else {
            if (!s.online || !s.backbone || s.deck < 0 || moving() || !CrewSystems.qualified(player)) return deny(player,"order");
            if (action.equals("commission")) {
                var stack = player.getMainHandItem();
                if (commissioned || !stack.is(LunarSystems.TRANSFER_STAGE.get()) || !s.draw(100000))
                    return deny(player,"commission");
                if (!player.hasInfiniteMaterials()) stack.shrink(1);
                commissioned = true;
            } else {
                if (!commissioned || !(body.equals("earth") || body.equals("moon"))
                        || action.equals(body) || !(action.equals("earth") || action.equals("moon")))
                    return deny(player,"commission");
                if (StationBerths.get(player.server).blocksTransfer(s.id)
                        || cn.minerealms.ImmersiveAstra.freight.FreightData.get(player.server).holdsStationOrbit(player.server,s.id)
                        || LunarSystems.active(player.serverLevel(),s.center)
                        || !StationSystems.intact(player.serverLevel(),s.center)
                        || !cn.minerealms.ImmersiveAstra.station.airlock.AirlockController.sealed(player.serverLevel(),s))
                    return deny(player,"hold");
                double need = required(s,action.equals("moon") ? 8800 : 4400);
                if (fuel < need || oxidizer < 1.8 * need || s.energy < 300000 || s.oxygen < 400 || scrubber < 400)
                    return deny(player,"reserve");
                driveTier=cn.minerealms.ImmersiveAstra.shipyard.DriveBayMachine.boost(player.serverLevel(),s.id,body,action);
                destination = action;
                journey = 0;
            }
        }
        s.index.setDirty();
        status(player);
        return 1;
    }

    private int deny(ServerPlayer player,String message) {
        player.displayClientMessage(Component.translatable("astra.station."+message),false);
        return 0;
    }

    void tick(StationService s) {
        if (!moving() || !s.online || !s.backbone || s.energy < 400 || s.oxygen < 1 || scrubber < 1) return;
        double dv = switch (phase()) {
            case DEPARTURE_BURN -> 3200d / 25;
            case CAPTURE_BURN -> 1200d / 20;
            default -> 0;
        };
        double burn = required(s,dv*(1-.12*driveTier));
        if (fuel + 1e-8 < burn || oxidizer + 1e-8 < burn * 1.8) return;
        fuel = Math.max(0,fuel - burn);
        oxidizer = Math.max(0,oxidizer - burn * 1.8);
        used += burn * (.8 + 1.8 * 1.14);
        s.draw(400);
        if (journey % 20 == 0) {
            s.oxygen--;
            scrubber--;
        }
        if (++journey >= 120) {
            body = destination;
            journey = 0;
        }
        s.index.setDirty();
    }
}
