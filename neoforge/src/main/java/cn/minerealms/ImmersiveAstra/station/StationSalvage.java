package cn.minerealms.ImmersiveAstra.station;

import com.gregtechceu.gtceu.api.capability.IEnergyContainer;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.*;

import static cn.minerealms.ImmersiveAstra.station.StationEngineering.*;
import static cn.minerealms.ImmersiveAstra.station.StationModule.*;

/** Dismantle only the original kit cells. Never collect player-built machines or cargo. */
final class StationSalvage {
    private final Map<BlockPos,Block> shell = new LinkedHashMap<>();
    private final Set<BlockPos> volume = new HashSet<>();
    private final Map<Item,Integer> refund = new LinkedHashMap<>();

    private void plan(BlockPos root, StationPlan plan, StationModule module) {
        plan.walls().forEach((pos,ch) -> shell.put(root.offset(pos),StationWing.block(module,ch)));
        for (var room : plan.rooms()) volume.add(root.offset(room));
    }

    private void credit(Map<Item,Integer> bill) {
        bill.forEach((item,amount) -> refund.merge(item,amount,Integer::sum));
    }

    private StationSalvage(StationService s) {
        var root = StationWing.anchor(s);
        for (int d=0;d<=s.deck;d++) {
            var plan = StationPlan.deck(s,d);
            plan(root,plan,null);
            credit(StationWing.bill((d==0 ? KIT : d==1 ? UPPER_DECK : LOWER_DECK).get(),plan,null));
        }
        for (var bay : StationModules.Bay.values()) {
            var module = bay.module();
            if (StationWing.has(s,module)) {
                var plan = StationPlan.MODULES.get(module);
                plan(root,plan,module);
                credit(StationWing.bill(bay.kit.get(),plan,module));
                // The EV kit only replaced the controller. Return the original workshop bill once.
                if (module == EV_WORKSHOP) credit(StationWing.bill(StationModules.Bay.WORKSHOP.kit.get(),
                        StationPlan.MODULES.get(HV_WORKSHOP),HV_WORKSHOP));
            }
            if (bay.built(s)) refund.merge(bay.kit.get(),1,Integer::sum);
            if (!bay.active(s)) continue;
            var center = bay.center(s);
            for (int x=-3;x<=3;x++) for (int z=-3;z<=3;z++) for (int y=-1;y<=3;y++) {
                var pos = center.offset(x,y,z);
                var part = StationModules.part(x,y,z);
                if (part != null) shell.put(pos,part);
                else volume.add(pos);
            }
        }
        for (var annex : s.annexes) {
            var plan = annex.plan();
            plan(root,plan,null);
            refund.merge((annex.exits().size()==1 ? CARGO_KIT : NODE_KIT).get(),1,Integer::sum);
            refund.merge(PACK.get(), StationMaterials.packsForBlocks(plan.walls().size()), Integer::sum);
        }
        if (s.berthGuide) refund.merge(BERTH_GUIDE.get(),1,Integer::sum);
        volume.addAll(shell.keySet());
    }

    private static boolean empty(ServerLevel level, BlockPos pos) {
        if (level.getBlockEntity(pos) == null) return true;
        if (!(MetaMachine.getMachine(level,pos) instanceof MetaMachine machine)) return false;
        for (var dir : Direction.values()) if (machine.getCoverContainer().getCoverAtSide(dir) != null) return false;
        for (var trait : machine.getTraits()) {
            if (trait instanceof RecipeLogic logic && (logic.isWorking() || logic.isWaiting() || logic.getProgress()>0)) return false;
            if (trait instanceof IEnergyContainer energy && energy.getEnergyStored()!=0) return false;
            if (trait instanceof IItemHandler items)
                for (int i=0;i<items.getSlots();i++) if (!items.getStackInSlot(i).isEmpty()) return false;
            if (trait instanceof IFluidHandler fluids)
                for (int i=0;i<fluids.getTanks();i++) if (!fluids.getFluidInTank(i).isEmpty()) return false;
        }
        return true;
    }

    private boolean clear(ServerLevel level, ServerPlayer actor) {
        AABB bounds = null;
        for (var pos : volume) {
            var block = shell.get(pos);
            level.getChunkAt(pos);
            if (!level.getWorldBorder().isWithinBounds(pos) || !level.mayInteract(actor,pos)
                    || (block == null ? !level.isEmptyBlock(pos) : !level.getBlockState(pos).is(block))
                    || !level.getFluidState(pos).isEmpty() || !empty(level,pos)) {
                actor.displayClientMessage(Component.translatable("astra.station.strip_cell",pos.toShortString()),false);
                return false;
            }
            bounds = bounds == null ? new AABB(pos) : bounds.minmax(new AABB(pos));
        }
        return bounds == null || level.getEntities((net.minecraft.world.entity.Entity)null,bounds,
                e -> BlockPos.betweenClosedStream(e.getBoundingBox()).anyMatch(volume::contains)).isEmpty();
    }

    private boolean remove(ServerLevel level, ServerPlayer actor) {
        var inventory = actor.getInventory();
        // A fully equipped legacy station plus its new wing can return more
        // than 36 separate stacks. Only use empty slots owned by the caller.
        var ender = actor.getEnderChestInventory();
        int main = inventory.items.size();
        var slots = new LinkedHashMap<Integer,ItemStack>();
        int slot = 0;
        if (!actor.hasInfiniteMaterials()) for (var entry : refund.entrySet()) {
            for (int count=entry.getValue(); count>0;) {
                while (slot<main && !inventory.items.get(slot).isEmpty()) slot++;
                while (slot>=main && slot<main+ender.getContainerSize() && !ender.getItem(slot-main).isEmpty()) slot++;
                if (slot==main+ender.getContainerSize()) {
                    actor.displayClientMessage(Component.translatable("astra.station.strip_space"),false);
                    return false;
                }
                var stack = new ItemStack(entry.getKey());
                stack.setCount(Math.min(count,stack.getMaxStackSize()));
                count -= stack.getCount();
                slots.put(slot++,stack);
            }
        }
        var snapshots = new ArrayList<BlockSnapshot>();
        boolean done = false;
        try {
            for (var pos : shell.keySet()) {
                snapshots.add(BlockSnapshot.create(level.dimension(),level,pos));
                if (!level.setBlock(pos,Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS
                        | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS)) return false;
            }
            for (int i : slots.keySet())
                if (!(i<main ? inventory.items.get(i) : ender.getItem(i-main)).isEmpty()) return false;
            slots.forEach((i,stack) -> {
                if (i<main) inventory.items.set(i,stack);
                else ender.setItem(i-main,stack);
            });
            inventory.setChanged();
            done = true;
            if (slot>main) actor.displayClientMessage(Component.translatable("astra.station.strip_ender"),false);
            return true;
        } finally {
            if (!done) for (var snapshot : snapshots.reversed())
                snapshot.restore(Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
        }
    }

    static boolean strip(ServerLevel level, ServerPlayer actor, StationService s) {
        if(s.cabins.job!=null || s.annexes.stream().anyMatch(a->a.design!=null))return false;
        if (!s.owns(actor.getUUID()) || !s.sealed || s.orbit.moving() || s.pending!=0 || s.remainingTicks!=0
                || (StationWing.has(s,HV_WORKSHOP) && StationWing.has(s,EV_WORKSHOP))) return false;
        var plan = new StationSalvage(s);
        if (!plan.clear(level,actor) || !plan.remove(level,actor)) return false;
        s.modules = s.installed = s.coolers = s.solar = 0;
        s.deck = -1;
        s.annexes.clear();
        s.berthGuide = s.backbone = false;
        s.inspectedAt = Long.MIN_VALUE;
        s.index.setDirty();
        return true;
    }
}
