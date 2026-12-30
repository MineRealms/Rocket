package cn.minerealms.ImmersiveAstra.launch;

import cn.minerealms.ImmersiveAstra.hv.FlightRocket;
import cn.minerealms.ImmersiveAstra.hv.HvFlightComputer;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Cargo lives on the spacecraft, including while its owner or ground controller is unloaded. */
public final class LaunchCargo {
    private static final String KEY = "AstraHeavyCargo";

    private static SimpleContainer read(FlightRocket ship) {
        var cargo = new SimpleContainer(27);
        cargo.fromTag(ship.getPersistentData().getList(KEY, Tag.TAG_COMPOUND), ship.registryAccess());
        return cargo;
    }

    private static void write(FlightRocket ship, SimpleContainer cargo) {
        ship.getPersistentData().put(KEY, cargo.createTag(ship.registryAccess()));
    }

    public static java.util.List<ItemStack> contents(FlightRocket ship) {
        return read(ship).getItems();
    }

    /** Detached contents allow a receipt to be written before the live cargo changes. */
    public static net.minecraft.nbt.CompoundTag snapshot(FlightRocket ship, java.util.List<ItemStack> items) {
        var saved = new net.minecraft.nbt.CompoundTag();
        saved.put(KEY, new SimpleContainer(items.toArray(ItemStack[]::new)).createTag(ship.registryAccess()));
        return saved;
    }

    public static void restore(FlightRocket ship, net.minecraft.nbt.CompoundTag snapshot) {
        ship.getPersistentData().put(KEY, snapshot.getList(KEY, Tag.TAG_COMPOUND).copy());
    }

    public static void clear(FlightRocket ship) {
        ship.getPersistentData().remove(KEY);
    }

    static void load(FlightRocket ship, ItemBusPartMachine bus) {
        var cargo = read(ship);
        if (bus != null && bus.isWorkingEnabled()) {
            var source = bus.getInventory();
            for (int i = 0; i < source.getSlots(); i++) {
                var item = source.getStackInSlot(i);
                if (item.isEmpty() || item.is(LaunchSystems.HEAVY.get()) || !cargo.canAddItem(item)) continue;
                var plan = new SimpleContainer(cargo.getContainerSize());
                for (int slot = 0; slot < cargo.getContainerSize(); slot++)
                    plan.setItem(slot, cargo.getItem(slot).copy());
                int accepted = item.getCount() - plan.addItem(item.copy()).getCount();
                if (accepted > 0) cargo.addItem(source.extractItemInternal(i, accepted, false));
            }
        }
        write(ship, cargo);
    }

    static boolean unload(FlightRocket ship, LaunchComplexMachine site) {
        if (!ship.getPersistentData().contains(KEY)) return true;
        var cargo = read(ship);
        for (int i = 0; i < cargo.getContainerSize(); i++) {
            var stack = cargo.getItem(i);
            if (!stack.isEmpty() && site.export(stack, false)) cargo.setItem(i, ItemStack.EMPTY);
        }
        write(ship, cargo);
        return cargo.isEmpty();
    }

    static void interact(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof FlightRocket ship) || !(event.getEntity() instanceof ServerPlayer pilot)
                || !pilot.getUUID().equals(ship.owner()) || !ship.getPersistentData().contains(KEY)
                || ship.isRemoved() || pilot.isSpectator() || !pilot.isAlive() || !pilot.mayBuild()) return;
        if (ship instanceof cn.minerealms.ImmersiveAstra.rocket.RocketEntity heavy && heavy.delivering()) return;
        var state = ship.telemetry();
        if (!ship.landed() && (state == null || state.phase() != HvFlightComputer.Phase.ORBIT)) return;
        var cargo = read(ship);
        if (!pilot.isShiftKeyDown() && (!ship.landed() || cargo.isEmpty())) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.CONSUME);
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        if (!pilot.isShiftKeyDown()) {
            pilot.displayClientMessage(Component.translatable("astra.launch.cargo_help"), true);
            return;
        }
        var hand = pilot.getMainHandItem();
        if (hand.isEmpty()) {
            for (int i = 0; i < cargo.getContainerSize(); i++) {
                var stack = cargo.getItem(i);
                if (!stack.isEmpty()) {
                    pilot.addItem(stack);
                    break;
                }
            }
        } else if (!ship.landed()) {
            var remainder = cargo.addItem(hand.copy());
            hand.setCount(remainder.getCount());
        }
        write(ship, cargo);
        pilot.displayClientMessage(Component.translatable("astra.launch.cargo",
                cargo.getItems().stream().filter(s -> !s.isEmpty()).count()), true);
    }
}
