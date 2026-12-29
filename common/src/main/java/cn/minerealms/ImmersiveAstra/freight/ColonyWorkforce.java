package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior;
import cn.minerealms.ImmersiveAstra.diplomacy.Envoys;
import cn.minerealms.ImmersiveAstra.environment.industry.ServiceBlocks;
import cn.minerealms.ImmersiveAstra.environment.settlement.CivicCharter;
import cn.minerealms.ImmersiveAstra.environment.settlement.HabitatCivic;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

import java.util.UUID;
import java.util.function.Consumer;

/** A short, local shift. All cargo and ration debits use the same receiving port. */
final class ColonyWorkforce {
    private static final int PER_WORKER = 4;
    static final int MAX_BONUS = 2 * PER_WORKER;

    private ColonyWorkforce() {}

    static void dispatch(ServerLevel level, BlockPos center, UUID owner, int crew, FreightPort port,
                         FreightPortBlockEntity tile, Consumer<FreightPortBlockEntity> pull) {
        if (crew <= 0 || !owner.equals(port.owner) || port.sending || !port.publicAccess() || tile.port() != port)
            return;
        var pos = port.address.pos();
        int base = crew * 4;
        if (pos.closerThan(center, base + .01)) {
            pull.accept(tile);
            return;
        }
        if (!pos.closerThan(center, base + MAX_BONUS + .01)) return;
        boolean shortTrip = pos.closerThan(center, base + PER_WORKER + .01);
        if (staffed(level, center, owner, shortTrip ? 1 : 2)) {
            pull.accept(tile);
            return;
        }
        if (!shortTrip) return;
        int food = rationSlot(port);
        if (food < 0) return;
        int before = supplies(port);
        if (before == 0) return;
        pull.accept(tile);
        if (supplies(port) < before) port.stock.extractItem(food, 1, false);
    }

    private static boolean staffed(ServerLevel level, BlockPos center, UUID owner, int required) {
        var nearby = level.getEntitiesOfClass(Mob.class, new AABB(center).inflate(8), mob ->
                mob.isAlive() && !mob.isBaby() && !mob.isSleeping() && !mob.isNoAi() && !mob.isPassenger()
                        && mob.getTarget() == null && mob.blockPosition().distSqr(center) <= 64
                        && !(mob instanceof AbstractVillager trader && trader.isTrading()));
        for (var mob : nearby) {
            if (worker(level, mob, owner) && --required == 0) return true;
        }
        return false;
    }

    private static boolean worker(ServerLevel level, Mob mob, UUID owner) {
        if (mob instanceof Villager villager && CivicCharter.employed(villager, owner)) return true;
        if (!(mob instanceof ResidentBehavior.Resident resident)) return false;
        var behavior = resident.residentBehavior();
        return behavior != null && behavior.civilian() && !behavior.busy() && Envoys.hasPact(level, owner, mob);
    }

    private static int rationSlot(FreightPort port) {
        for (int i = 0; i < port.stock.getSlots(); i++) {
            var stack = port.stock.getStackInSlot(i);
            if ((stack.is(Items.BREAD) || stack.is(HabitatCivic.RATION.get()))
                    && FreightData.sameCargo(stack, stack.getItem().getDefaultInstance())) return i;
        }
        return -1;
    }

    private static int supplies(FreightPort port) {
        int count = 0;
        for (int i = 0; i < port.stock.getSlots(); i++) {
            var stack = port.stock.getStackInSlot(i);
            if (stack.is(ServiceBlocks.FILTER.get()) || stack.is(ServiceBlocks.COOLANT.get())
                    || stack.is(ServiceBlocks.KIT.get())) count += stack.getCount();
        }
        return count;
    }
}
