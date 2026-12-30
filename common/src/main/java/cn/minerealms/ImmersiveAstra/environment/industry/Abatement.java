package cn.minerealms.ImmersiveAstra.environment.industry;

import cn.minerealms.ImmersiveAstra.freight.FreightPortBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;
import java.util.function.Supplier;

import static cn.minerealms.ImmersiveAstra.environment.industry.ServiceStation.*;

/** One installed module, one shared throughput budget for source capture and cleanup. */
public final class Abatement {
    private static final int LIMIT = 8;
    private static final int VENT_COST = 400;
    private static final String KEY = "ia.abatement.";

    enum Mode {
        DUST("dust", ServiceBlocks.CYCLONE, FILTER, -1, 1600, ServiceBlocks.SILT),
        ACID("acid", ServiceBlocks.SCRUBBER, ALKALI, COOLANT, 3200, ServiceBlocks.SLUDGE),
        WATER("water", ServiceBlocks.PRESS, FILTER, COOLANT, 3200, ServiceBlocks.SLUDGE),
        HEAT("heat", ServiceBlocks.EXCHANGER, COOLANT, -1, 1600, null),
        STRESS("stress", ServiceBlocks.PUMP, CAKE, KIT, 6400, null);

        final String channel;
        final Supplier<Item> module;
        final int input, reagent, cost;
        final Supplier<Item> product;

        Mode(String channel, Supplier<Item> module, int input, int reagent, int cost, Supplier<Item> product) {
            this.channel = channel;
            this.module = module;
            this.input = input;
            this.reagent = reagent;
            this.cost = cost;
            this.product = product;
        }

        boolean vents() {
            return this == DUST || this == ACID || this == HEAT;
        }
    }

    private final ServiceStation station;
    private boolean paused, bypass, outlet;
    private int used, previous;
    private long total, recovered;
    private String warning = "";

    Abatement(ServiceStation station) {
        this.station = station;
    }

    static Mode mode(ItemStack module) {
        if (module.isEmpty()) return null;
        for (Mode mode : Mode.values()) if (module.is(mode.module.get())) return mode;
        return null;
    }

    Mode mode() {
        return mode(station.inventory.getStackInSlot(MODULE));
    }

    void moduleChanged() {
        // A new module needs its own explicit authorization for exhaust routing.
        outlet = bypass = false;
        warning = "";
    }

    private static Item supply(int slot) {
        return switch (slot) {
            case FILTER -> ServiceBlocks.FILTER.get();
            case COOLANT -> ServiceBlocks.COOLANT.get();
            case KIT -> ServiceBlocks.KIT.get();
            case ALKALI -> ServiceBlocks.ALKALI.get();
            case CAKE -> ServiceBlocks.CAKE.get();
            default -> throw new IllegalArgumentException("Invalid supply slot " + slot);
        };
    }

    void pull(FreightPortBlockEntity port) {
        Mode mode = mode();
        station.pull(port, mode.input, supply(mode.input));
        if (mode.reagent >= 0) station.pull(port, mode.reagent, supply(mode.reagent));
    }

    boolean usesSupplies() {
        return !bypass && !(outlet && mode().vents());
    }

    boolean needsStock() {
        return stock(mode()) < LIMIT;
    }

    private int stock(Mode mode) {
        int count = station.count(mode.input);
        return mode.reagent < 0 ? count : Math.min(count, station.count(mode.reagent));
    }

    private int capacity(Mode mode) {
        int batches = Math.min(stock(mode), station.storedEu() / mode.cost);
        if (mode.product == null) return batches;
        ItemStack output = station.inventory.getStackInSlot(WASTE);
        if (!output.isEmpty() && !output.is(mode.product.get())) return 0;
        return Math.min(batches, 64 - output.getCount());
    }

    boolean paused(ServerLevel level) {
        return paused || level.hasNeighborSignal(station.getBlockPos());
    }

    private String status(ServerLevel level, Mode mode) {
        if (mode == null) return "idle";
        if (paused(level)) return "paused";
        if (bypass) return "bypass";
        if (outlet && mode.vents()) {
            if (RoomClimate.outlet(level, station.getBlockPos()) == null) return "outlet";
            return station.storedEu() < VENT_COST ? "power" : "venting";
        }
        if (mode.product != null && !station.inventory.insertItem(WASTE, mode.product.get().getDefaultInstance(), true).isEmpty())
            return "full";
        if (station.storedEu() < mode.cost) return "power";
        if (stock(mode) == 0) return "supply";
        if (used > 0 || previous > 0) return "active";
        BlockPos pos = station.getBlockPos();
        if (EcoGrid.value(level, pos, mode.channel) == 0
                && (mode != Mode.WATER || EcoGrid.value(level, pos, "soil") == 0)) return "clean";
        return EcoGrid.authorized(level, pos, station.owner) ? "ready" : "foreign";
    }

    void cycle(ServerLevel level) {
        Mode mode = mode();
        BlockPos pos = station.getBlockPos();
        if (!paused(level) && !bypass && !(outlet && mode.vents()) && EcoGrid.authorized(level, pos, station.owner)) {
            process(level, mode, LIMIT - used, mode.channel);
            if (mode == Mode.WATER && used < LIMIT) {
                process(level, mode, LIMIT - used, "soil");
            }
        }
        previous = used;
        used = 0;
        String state = status(level, mode);
        if (!state.equals(warning) && ("full".equals(state) || "outlet".equals(state)
                || "power".equals(state) || "supply".equals(state))) {
            var player = level.getServer().getPlayerList().getPlayer(station.owner);
            if (player != null) player.sendSystemMessage(report(level));
        }
        warning = state;
        station.setChanged();
    }

    /** Actual emissions from a directly connected owned machine. Untreated units remain with the caller. */
    public static int intercept(ServerLevel level, BlockPos pos, UUID owner, String channel, int units) {
        if (units <= 0 || owner == null || !level.getServer().isSameThread()) return units;
        for (Direction direction : Direction.values()) {
            BlockPos neighbor = pos.relative(direction);
            if (!level.hasChunkAt(neighbor) || !(level.getBlockEntity(neighbor) instanceof ServiceStation station)
                    || !owner.equals(station.owner)) continue;
            Abatement plant = station.plant;
            Mode mode = plant.mode();
            if (mode == null || !mode.channel.equals(channel) || plant.paused(level)) continue;
            if (plant.outlet && mode.vents()) {
                BlockPos vent = RoomClimate.outlet(level, neighbor);
                if (vent == null) continue;
                int count = Math.min(units, Math.min(LIMIT - plant.used, station.storedEu() / VENT_COST));
                if (count == 0) continue;
                EcoGrid.emitSurface(level, vent, owner, channel, count);
                plant.charge(count, VENT_COST);
                units -= count;
            } else if (!plant.bypass) {
                units -= plant.process(level, mode, units, null);
            }
            if (units == 0) return 0;
        }
        return units;
    }

    private int process(ServerLevel level, Mode mode, int requested, String cleanupChannel) {
        int count = Math.min(Math.min(requested, LIMIT - used), capacity(mode));
        if (count <= 0) return 0;
        BlockPos pos = station.getBlockPos();
        if (cleanupChannel != null) {
            count = EcoGrid.remove(level, pos, cleanupChannel, count, true);
            if (count <= 0) return 0;
        }
        if (mode.product != null) {
            var product = new ItemStack(mode.product.get(), count);
            if (!station.inventory.insertItem(WASTE, product, true).isEmpty()) return 0;
        }
        if (cleanupChannel != null) count = EcoGrid.remove(level, pos, cleanupChannel, count, false);
        if (count <= 0) return 0;
        if (mode == Mode.HEAT) recovered += RoomClimate.recover(level, pos, station.owner, count, false);
        station.inventory.extractItem(mode.input, count, false);
        if (mode.reagent >= 0) station.inventory.extractItem(mode.reagent, count, false);
        if (mode.product != null) station.inventory.insertItem(WASTE, new ItemStack(mode.product.get(), count), false);
        charge(count, mode.cost);
        return count;
    }

    private void charge(int count, int cost) {
        station.debitEu(count * cost);
        station.energyUsed += (long) count * cost;
        total += count;
        used += count;
        station.setChanged();
    }

    private static ServiceStation nearby(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BlockPos center = player.blockPosition();
        ServiceStation nearest = null;
        double distance = 65;
        for (var entry : Industry.map(level).terminals.entrySet()) {
            if (!entry.getValue().equals(player.getUUID())) continue;
            BlockPos pos = entry.getKey();
            double d = center.distSqr(pos);
            if (d >= distance || !level.hasChunkAt(pos) || !level.mayInteract(player, pos)
                    || !IndustryClaims.allowed(level, player, pos)) continue;
            if (!(level.getBlockEntity(pos) instanceof ServiceStation station)
                    || !player.getUUID().equals(station.owner) || station.plant.mode() == null) continue;
            nearest = station;
            distance = d;
        }
        return nearest;
    }

    public static void describe(ServerPlayer player, CompoundTag out) {
        ServiceStation station = nearby(player);
        CompoundTag plant = new CompoundTag();
        plant.putBoolean("present", station != null);
        if (station != null) station.plant.describe(player.serverLevel(), plant);
        out.put("plant", plant);
    }

    private void describe(ServerLevel level, CompoundTag out) {
        Mode mode = mode();
        out.putString("pos", station.getBlockPos().toShortString());
        out.putString("mode", mode.channel);
        out.putString("status", status(level, mode));
        out.putBoolean("paused", paused(level));
        out.putBoolean("bypass", bypass);
        out.putBoolean("outlet", outlet && mode.vents());
        out.putInt("eu", station.storedEu());
        out.putInt("rate", used > 0 ? used : previous);
        out.putLong("total", total);
        out.putLong("recovered", recovered);
        out.putInt("stock", stock(mode));
        out.putInt("output", station.count(WASTE));
        if (bypass) return;
        if (outlet && mode.vents()) {
            out.putInt("cost", VENT_COST);
            out.putInt("seconds", (station.storedEu() / VENT_COST) * 5 / LIMIT);
            return;
        }
        out.putInt("cost", mode.cost);
        out.putInt("seconds", capacity(mode) * 5 / LIMIT);
        out.putString("input", supply(mode.input).getDescriptionId());
        if (mode.reagent >= 0) out.putString("reagent", supply(mode.reagent).getDescriptionId());
        if (mode.product != null) out.putString("product", mode.product.get().getDescriptionId());
    }

    Component report(ServerLevel level) {
        Mode mode = mode();
        return Component.translatable(KEY + "report", station.getBlockPos().toShortString(),
                Component.translatable(KEY + "mode." + mode.channel), Component.translatable(KEY + "status." + status(level, mode)),
                station.storedEu(), stock(mode), station.count(WASTE), used > 0 ? used : previous, total);
    }

    public static Component action(ServerPlayer player, String action) {
        ServiceStation station = nearby(player);
        if (station == null || !player.isAlive() || player.isSpectator() || !player.mayBuild())
            return Component.translatable(KEY + "denied");
        Abatement plant = station.plant;
        switch (action) {
            case "plant_pause" -> plant.paused = true;
            case "plant_resume" -> plant.paused = false;
            case "plant_bypass" -> {
                plant.bypass = true;
                plant.outlet = false;
            }
            case "plant_seal" -> {
                plant.bypass = false;
                plant.outlet = false;
            }
            case "plant_outlet" -> {
                if (!plant.mode().vents()) return Component.translatable(KEY + "vent_only");
                if (!plant.outlet && RoomClimate.outlet(player.serverLevel(), station.getBlockPos()) == null)
                    return Component.translatable(KEY + "status.outlet");
                plant.outlet = !plant.outlet;
                plant.bypass = false;
            }
            case "plant_unload" -> station.unload(player);
            default -> { return Component.translatable(KEY + "denied"); }
        }
        station.setChanged();
        return plant.report(player.serverLevel());
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("Paused", paused);
        tag.putBoolean("Bypass", bypass);
        tag.putBoolean("Outlet", outlet);
        tag.putInt("Used", used);
        tag.putInt("Previous", previous);
        tag.putLong("Total", total);
        tag.putLong("Recovered", recovered);
        return tag;
    }

    void load(CompoundTag tag) {
        paused = tag.getBoolean("Paused");
        bypass = tag.getBoolean("Bypass");
        outlet = tag.getBoolean("Outlet");
        used = Math.max(0, Math.min(LIMIT, tag.getInt("Used")));
        previous = Math.max(0, Math.min(LIMIT, tag.getInt("Previous")));
        total = Math.max(0, tag.getLong("Total"));
        recovered = Math.max(0, tag.getLong("Recovered"));
    }
}
