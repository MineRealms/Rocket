package cn.minerealms.ImmersiveAstra.environment.industry;

import cn.minerealms.ImmersiveAstra.freight.FreightPortBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.UUID;

/** One loaded station runs at most one job of each kind per five seconds. */
abstract class ServiceStation extends BlockEntity {
    static final int FILTER = 0, COOLANT = 1, KIT = 2, DRONE = 3, COLLECTOR = 4, OUTPUT = 5;
    static final int MODULE = 6, ALKALI = 7, CAKE = 8, WASTE = 9, SLOTS = 10;
    static final int PERIOD = 100;
    private static final int FREIGHT_LIMIT = 8;
    private static final String KEY = "immersiveastra.service.";
    final ServiceInventory inventory = new ServiceInventory(this);
    final Abatement plant = new Abatement(this);
    private final long[] jobs = new long[4];
    long energyUsed;
    UUID owner;
    private long nextCycle;

    ServiceStation(BlockPos pos, BlockState state) {
        super(ServiceBlocks.TILE.get(), pos, state);
    }

    boolean availableTo(UUID actor) { return actor.equals(owner) && storedEu() >= 1600; }

    abstract int storedEu();
    abstract void debitEu(int cost);

    void place(UUID actor) {
        if (owner != null) return;
        owner = actor;
        setChanged();
    }

    void tick(ServerLevel server) {
        if (owner == null || server.getGameTime() < nextCycle) return;
        nextCycle = server.getGameTime() + PERIOD;
        Industry.anchor(server, worldPosition, owner);
        if (plant.mode() != null) {
            if (!plant.paused(server) && plant.usesSupplies() && storedEu() >= 1_600) refill(server);
            plant.cycle(server);
            return;
        }
        if (server.hasNeighborSignal(worldPosition) || storedEu() < 1_600) return;
        refill(server);
        run(server, COOLANT, 1, 3_200);
        run(server, FILTER, 0, 1_600);
        if (count(DRONE) > 0) run(server, KIT, 2, 6_400);
        if (count(COLLECTOR) > 0) {
            var dust = ServiceBlocks.DUST.get().getDefaultInstance();
            if (inventory.insertItem(OUTPUT, dust, true).isEmpty() && run(server, FILTER, 3, 4_800)) {
                inventory.insertItem(OUTPUT, dust, false);
            }
        }
    }

    private void refill(ServerLevel server) {
        for (Direction face : Direction.values()) {
            BlockPos neighbor = worldPosition.relative(face);
            if (!server.hasChunkAt(neighbor) || !(server.getBlockEntity(neighbor) instanceof FreightPortBlockEntity port))
                continue;
            pullSupplies(port);
        }
        if (plant.mode() != null) {
            if (plant.needsStock()) {
                cn.minerealms.ImmersiveAstra.freight.ColonyNetwork.supply(server, worldPosition, owner, this::pullSupplies);
            }
            return;
        }
        if (count(FILTER)<FREIGHT_LIMIT || count(COOLANT)<FREIGHT_LIMIT
                || (count(DRONE)>0 && count(KIT)<FREIGHT_LIMIT)) {
            cn.minerealms.ImmersiveAstra.freight.ColonyNetwork.supply(server, worldPosition, owner, this::pullSupplies);
        }
    }

    private void pullSupplies(FreightPortBlockEntity port) {
        if (plant.mode() != null) {
            plant.pull(port);
            return;
        }
        pull(port, FILTER, ServiceBlocks.FILTER.get());
        pull(port, COOLANT, ServiceBlocks.COOLANT.get());
        if (count(DRONE) > 0) pull(port, KIT, ServiceBlocks.KIT.get());
    }

    void pull(FreightPortBlockEntity port, int slot, Item item) {
        int needed = FREIGHT_LIMIT - count(slot);
        if (needed <= 0) return;
        var stack = port.takeServiceStock(owner, item, needed);
        if (stack.isEmpty()) return;
        var remainder = inventory.insertItem(slot, stack, false);
        if (!remainder.isEmpty()) {
            Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), remainder);
        }
    }

    private boolean run(ServerLevel server, int slot, int action, int eu) {
        if (count(slot) == 0 || storedEu() < eu || !Industry.service(server, worldPosition, owner, action))
            return false;
        inventory.extractItem(slot, 1, false);
        debitEu(eu);
        jobs[action]++;
        energyUsed += eu;
        return true;
    }

    int count(int slot) {
        return inventory.getStackInSlot(slot).getCount();
    }

    void interact(ServerLevel server, ServerPlayer actor, InteractionHand hand) {
        if (!actor.getUUID().equals(owner) || !actor.mayBuild() || !server.mayInteract(actor, worldPosition)
                || worldPosition.distSqr(actor.blockPosition()) > 64) {
            actor.displayClientMessage(Component.translatable(KEY + "denied"), true);
            return;
        }
        ItemStack held = actor.getItemInHand(hand);
        if (held.isEmpty()) {
            if (actor.isShiftKeyDown()) {
                for (int slot = 0; slot < SLOTS; slot++) retrieve(actor, slot);
            } else {
                unload(actor);
            }
        } else {
            for (int slot = 0; slot < WASTE; slot++) {
                if (slot == OUTPUT || !inventory.isItemValid(slot, held)) continue;
                int amount = held.getCount() - inventory.insertItem(slot, held.copy(), false).getCount();
                if (!actor.getAbilities().instabuild) held.shrink(amount);
                break;
            }
        }
        if (plant.mode() != null) {
            actor.displayClientMessage(plant.report(server), false);
            return;
        }
        actor.displayClientMessage(Component.translatable(KEY + "stock", storedEu(), count(FILTER), count(COOLANT),
                count(KIT), count(DRONE), count(COLLECTOR), count(OUTPUT)), false);
        actor.displayClientMessage(Component.translatable(KEY + "totals", energyUsed, jobs[0] + jobs[3],
                jobs[1], jobs[2], jobs[3]), false);
        int filter = Industry.metric(server, worldPosition, owner, "env_filter");
        int wear = Industry.metric(server, worldPosition, owner, "env_service");
        var message = server.hasNeighborSignal(worldPosition) ? Component.translatable(KEY + "paused")
                : filter < 0 || wear < 0 ? Component.translatable(KEY + "offline")
                : Component.translatable(KEY + "status", filter, wear);
        actor.displayClientMessage(message, true);
    }

    void unload(ServerPlayer actor) {
        retrieve(actor, OUTPUT);
        retrieve(actor, WASTE);
    }

    private void retrieve(ServerPlayer actor, int slot) {
        var stack = inventory.extractItem(slot, 64, false);
        if (!stack.isEmpty() && !actor.addItem(stack)) actor.drop(stack, false);
    }

    void broken(ServerLevel server) {
        Industry.unanchor(server, worldPosition);
        for (int slot = 0; slot < SLOTS; slot++) {
            var stack = inventory.extractItem(slot, 64, false);
            if (!stack.isEmpty()) Containers.dropItemStack(server, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), stack);
        }
    }

    void loadStation(CompoundTag tag) {
        plant.load(tag.getCompound("Abatement"));
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        nextCycle = Math.max(0, tag.getLong("NextCycle"));
        long[] savedJobs = tag.getLongArray("Jobs");
        if (savedJobs.length == jobs.length) System.arraycopy(savedJobs, 0, jobs, 0, jobs.length);
        energyUsed = Math.max(0, tag.getLong("EnergyUsed"));
    }

    void saveStation(CompoundTag tag) {
        tag.put("Abatement", plant.save());
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putLong("NextCycle", nextCycle);
        tag.putLongArray("Jobs", jobs);
        tag.putLong("EnergyUsed", energyUsed);
    }
}
