package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.station.airlock.StationPressure;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.ForgeEventFactory;

import java.util.*;

/** Explicit refits only. Never reinterpret an old construction cursor or move a GT inventory. */
final class StationRefit {
    private record Preview(UUID station, long until, Map<BlockPos,BlockState> changes) {}
    private static final Map<Player,Preview> pending = new WeakHashMap<>();
    private final Map<BlockPos,BlockState> changes = new LinkedHashMap<>();
    private final Map<Item,Integer> bill = new LinkedHashMap<>();

    // The pilot may have returned to Earth to clear the only docking collar.
    static int remote(net.minecraft.server.level.ServerPlayer actor, UUID id) {
        var data = StationData.get(actor.server);
        data.refreshTeams();
        var s = data.station(id);
        if (s == null || actor.isSpectator() || !actor.mayBuild() || actor.level()!=actor.server.overworld()
                || !s.owns(actor.getUUID()) || s.isElevator() || s.archived || s.phased()
                || s.status!=StationData.Status.READY || StationManagement.busy(actor.server,s)) {
            tell(actor,"busy");
            return 0;
        }
        var level = actor.server.getLevel(StationService.host(actor.server));
        if (level == null) return 0;
        for (int x=-1;x<=2;x++) for (int z=-1;z<=1;z++) level.getChunkAt(s.anchor().offset(x*16,0,z*16));
        if (!(com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level,s.core()) instanceof StationMachine core)) {
            tell(actor,"busy");
            return 0;
        }
        request(level,s,actor,core);
        return s.phased() ? 1 : 0;
    }

    static void request(ServerLevel level, StationData.Station s, Player player, StationMachine core) {
        if (!s.owns(player.getUUID()) || !player.mayBuild() || s.archived || s.isElevator()) return;
        if (s.phased()) { tell(player,"current"); return; }
        if (s.status != StationData.Status.READY || !s.annexes.isEmpty() || s.cabins.job != null
                || StationManagement.busy(level.getServer(),s) || !StationTemplate.matches(level,s)
                || level.players().stream().anyMatch(p -> p != player && s.contains(p.getX(),p.getZ()))) {
            tell(player,"busy");
            return;
        }
        var plan = new StationRefit();
        int decks = s.stacked() ? 2 : 0;
        if (!plan.prepare(level,s,player,decks)) return;
        var preview = pending.remove(player);
        if (preview == null || !preview.station.equals(s.id) || preview.until < level.getGameTime()
                || !preview.changes.equals(plan.changes)) {
            pending.put(player,new Preview(s.id,level.getGameTime()+600,Map.copyOf(plan.changes)));
            tell(player,"preview",plan.changes.size());
            plan.bill.forEach((item,count) -> tell(player,count > 0 ? "need" : "return",item.getDescription(),Math.abs(count)));
            return;
        }
        if (plan.inventory(player) == null) return;
        if (!plan.apply(level,s,player,decks)) { tell(player,"failed"); return; }
        var inventory = player.getInventory();
        inventory.setChanged();
        s.completeRefit(decks);
        s.wake();
        s.failure = "";
        StationData.get(level.getServer()).setDirty();
        StationPressure.invalidate(level,s);
        core.checkPatternWithLock();
        tell(player,"done");
    }

    private static void tell(Player player,String key,Object... values) {
        player.displayClientMessage(Component.translatable("immersiveastra.station.refit."+key,values),false);
    }

    private boolean prepare(ServerLevel level,StationData.Station station,Player player,int decks) {
        var root = station.anchor();
        for (var m : StationModule.values()) {
            if (!m.supported(station.layout())) continue;
            var pos = m.position(root,station.layout());
            if (pos.equals(m.position(root,StationLayout.PHASED))) continue;
            if (!level.hasChunkAt(pos) || level.getBlockState(pos).is(StationModules.machine(m).getBlock())) {
                tell(player,"blocked",pos.toShortString());
                return false;
            }
        }
        var old = new LinkedHashMap<BlockPos,BlockState>();
        for (var cell : StationTemplate.cells(station)) old.put(cell.local(),cell.state());
        var target = new LinkedHashMap<BlockPos,BlockState>();
        for (var cell : StationTemplate.cells()) target.put(cell.local(),cell.state());
        for (int d=1;d<=decks;d++) for (var cell : StationTemplate.expansionCells(d)) target.put(cell.local(),cell.state());
        var all = new LinkedHashSet<>(old.keySet());
        all.addAll(target.keySet());
        var air = Blocks.AIR.defaultBlockState();
        for (var local : all) {
            var pos = root.offset(local);
            var before = old.getOrDefault(local,air);
            var after = target.getOrDefault(local,air);
            if (!level.hasChunkAt(pos)) { tell(player,"blocked",pos.toShortString()); return false; }
            var actual = level.getBlockState(pos);
            if (actual.is(StationBlocks.BULKHEAD.get()) && actual.getValue(BlockStateProperties.OPEN)) {
                tell(player,"blocked",pos.toShortString());
                return false;
            }
            if (before.equals(after)) continue;
            // A customized service hatch or cable is never considered kit material.
            if ((!actual.equals(before) && !(actual.isAir() && before.isAir()))
                    || level.getBlockEntity(pos)!=null || after.hasBlockEntity()
                    || !level.getWorldBorder().isWithinBounds(pos) || !level.mayInteract(player,pos)
                    || !level.getEntities(null,new AABB(pos)).isEmpty()) {
                tell(player,"blocked",pos.toShortString());
                return false;
            }
            if (!before.isAir()) bill.merge(before.getBlock().asItem(),-1,Integer::sum);
            if (!after.isAir()) bill.merge(after.getBlock().asItem(),1,Integer::sum);
            changes.put(pos,after);
        }
        bill.values().removeIf(v -> v==0);
        return true;
    }

    private List<ItemStack> inventory(Player player) {
        var result = new ArrayList<ItemStack>();
        for (var stack : player.getInventory().items) result.add(stack.copy());
        if (player.isCreative()) return result;
        for (var entry : bill.entrySet()) {
            int amount = entry.getValue();
            if (amount<=0) continue;
            for (var stack : result) if (stack.is(entry.getKey()) && !stack.hasTag()) {
                int remove = Math.min(amount,stack.getCount());
                stack.shrink(remove);
                amount -= remove;
                if (amount==0) break;
            }
            if (amount>0) { tell(player,"need",entry.getKey().getDescription(),amount); return null; }
        }
        for (var entry : bill.entrySet()) {
            int amount = -entry.getValue();
            for (int i=0;amount>0 && i<result.size();i++) {
                var stack = result.get(i);
                if (stack.isEmpty()) {
                    stack = new ItemStack(entry.getKey());
                    stack.setCount(Math.min(amount,stack.getMaxStackSize()));
                    amount -= stack.getCount();
                    result.set(i,stack);
                    continue;
                }
                else if (!stack.is(entry.getKey()) || stack.hasTag()) continue;
                int add = Math.min(amount,stack.getMaxStackSize()-stack.getCount());
                stack.grow(add);
                amount -= add;
            }
            if (amount>0) { tell(player,"space"); return null; }
        }
        return result;
    }

    private boolean apply(ServerLevel level,StationData.Station s,Player player,int decks) {
        var history = new ArrayList<BlockSnapshot>();
        boolean accepted = false;
        try {
            for (var change : changes.entrySet()) {
                var pos = change.getKey();
                history.add(BlockSnapshot.create(level.dimension(),level,pos));
                if (!level.setBlock(pos,change.getValue(),Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE
                        | Block.UPDATE_SUPPRESS_DROPS)) return false;
            }
            if (ForgeEventFactory.onMultiBlockPlace(player,history,Direction.UP)) return false;
            var trial = new StationData.Station();
            trial.slot = s.slot;
            trial.lunarCollar = s.lunarCollar;
            trial.completedDecks = decks;
            if (!StationTemplate.matches(level,trial)) return false;
            var result = inventory(player);
            if (result == null) return false;
            var inventory = player.getInventory();
            for (int i=0;i<result.size();i++) {
                if (!ItemStack.matches(inventory.items.get(i),result.get(i))) inventory.items.set(i,result.get(i));
            }
            accepted = true;
            return true;
        } finally {
            if (!accepted) for (int i=history.size()-1;i>=0;i--) history.get(i).restore(true,false);
        }
    }
}
