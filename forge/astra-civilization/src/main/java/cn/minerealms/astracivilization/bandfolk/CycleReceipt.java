package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.core.BlockPos;
import java.util.UUID;

/** One durable receipt on the machine per submitted lot. Output quantity is read from the bus. */
public final class CycleReceipt {
    private static final String KEY="BandfolkLot";
    private CycleReceipt() {}

    static CompoundTag read(IndustryPort port) {
        var be=port.level.getBlockEntity(port.at);
        return be==null ? new CompoundTag() : be.getPersistentData().getCompound(KEY);
    }

    static boolean owns(CompoundTag batch,CompoundTag receipt) {
        return batch.hasUUID("Ticket") && receipt.hasUUID("Ticket")
                && batch.getUUID("Ticket").equals(receipt.getUUID("Ticket"));
    }

    static boolean arm(IndustryPort port,CompoundTag batch) {
        var be=port.level.getBlockEntity(port.at);
        if (be==null) return false;
        var old=read(port);
        if (batch.hasUUID("Ticket")) return owns(batch,old);
        if (!old.isEmpty()) return false;
        for (long pos:port.peers) {
            var peer=port.level.getBlockEntity(BlockPos.of(pos));
            if (peer==null || peer.getPersistentData().contains(KEY)) return false;
        }
        var receipt=new CompoundTag();
        var id=UUID.randomUUID();
        batch.putUUID("Ticket",id);
        receipt.putUUID("Ticket",id);
        receipt.putString("Recipe",batch.getString("Recipe"));
        be.getPersistentData().put(KEY,receipt);
        be.setChanged();
        long[] linked=port.peers.stream().mapToLong(Long::longValue).toArray();
        batch.putLongArray("Peers",linked);
        for (long pos:linked) {
            var peer=port.level.getBlockEntity(BlockPos.of(pos));
            var lock=new CompoundTag();
            lock.putUUID("Ticket",id);
            lock.putLong("Owner",port.at.asLong());
            peer.getPersistentData().put(KEY,lock);
            peer.setChanged();
        }
        return true;
    }

    static boolean release(ServerLevel level,CompoundTag batch) {
        if (!batch.hasUUID("Ticket")) return true;
        if (!level.dimension().location().toString().equals(batch.getString("World"))) return false;
        var locks=new java.util.ArrayList<BlockPos>();
        locks.add(BlockPos.of(batch.getLong("At")));
        for (long pos:batch.getLongArray("Peers")) locks.add(BlockPos.of(pos));
        for (var pos:locks) if (!level.hasChunkAt(pos)) return false;
        for (var pos:locks) {
            var be=level.getBlockEntity(pos);
            if (be!=null && owns(batch,be.getPersistentData().getCompound(KEY))) {
                be.getPersistentData().remove(KEY);
                be.setChanged();
            }
        }
        return true;
    }

    // Only an explicitly authorized idle sibling is held. Never change a redstone or work switch.
    public static boolean pendingPeer(Object source) {
        if (!(source instanceof RecipeLogic logic)
                || !(logic.machine instanceof com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine m)
                || !(m.getLevel() instanceof ServerLevel level) || !(m.getHolder() instanceof BlockEntity peer)) return false;
        var data=peer.getPersistentData();
        if (!data.contains(KEY)) return false;
        var claim=data.getCompound(KEY);
        if (!claim.contains("Owner")) return false;
        var at=BlockPos.of(claim.getLong("Owner"));
        if (!level.hasChunkAt(at)) return true;
        var owner=level.getBlockEntity(at);
        if (owner!=null && owns(claim,owner.getPersistentData().getCompound(KEY))) return true;
        data.remove(KEY);
        peer.setChanged();
        return false;
    }

    public static void observe(Object source,boolean finished) {
        if (!(source instanceof RecipeLogic logic) || !(logic.machine instanceof MetaMachine machine)
                || !(machine.getLevel() instanceof ServerLevel) || !(machine.getHolder() instanceof BlockEntity be)) return;
        ProductionLesson.cycle(logic,finished);
        ObservedLine.cycle(logic,finished);
        var data=be.getPersistentData();
        if (!data.contains(KEY)) return;
        var receipt=data.getCompound(KEY);
        if (receipt.contains("Owner") || receipt.contains("Done") || receipt.contains("Mismatch")) return;
        FactoryAccount.observe(machine,receipt,finished);
        if (receipt.getBoolean("Mismatch")) {be.setChanged();return;}
        if (!finished) {
            var recipe=logic.getLastOriginRecipe();
            if (recipe==null) recipe=logic.getLastRecipe();
            if (recipe!=null) receipt.putString("ActualRecipe",recipe.id.toString());
            if (recipe==null || !receipt.getString("Recipe").equals(recipe.id.toString()))
                receipt.putBoolean("Mismatch",true);
            else receipt.putBoolean("Seen",true);
        } else if (receipt.getBoolean("Seen")) receipt.putBoolean("Done",true);
        be.setChanged();
    }
}
