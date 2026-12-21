package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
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
        var receipt=new CompoundTag();
        var id=UUID.randomUUID();
        batch.putUUID("Ticket",id);
        receipt.putUUID("Ticket",id);
        receipt.putString("Recipe",batch.getString("Recipe"));
        be.getPersistentData().put(KEY,receipt);
        be.setChanged();
        return true;
    }

    static void release(ServerLevel level,CompoundTag batch) {
        if (!batch.hasUUID("Ticket") || !level.dimension().location().toString().equals(batch.getString("World"))) return;
        var pos=net.minecraft.core.BlockPos.of(batch.getLong("At"));
        if (!level.hasChunkAt(pos)) return;
        var be=level.getBlockEntity(pos);
        if (be!=null && owns(batch,be.getPersistentData().getCompound(KEY))) {
            be.getPersistentData().remove(KEY);
            be.setChanged();
        }
    }

    public static void observe(Object source,boolean finished) {
        if (!(source instanceof RecipeLogic logic) || !(logic.machine instanceof MetaMachine machine)
                || !(machine.getLevel() instanceof ServerLevel) || !(machine.getHolder() instanceof BlockEntity be)) return;
        var data=be.getPersistentData();
        if (!data.contains(KEY)) return;
        var receipt=data.getCompound(KEY);
        if (receipt.contains("Done") || receipt.contains("Mismatch")) return;
        if (!finished) {
            var recipe=logic.getLastOriginRecipe();
            if (recipe==null) recipe=logic.getLastRecipe();
            if (recipe==null || !receipt.getString("Recipe").equals(recipe.id.toString()))
                receipt.putBoolean("Mismatch",true);
            else receipt.putBoolean("Seen",true);
        } else if (receipt.getBoolean("Seen")) receipt.putBoolean("Done",true);
        be.setChanged();
    }
}
