package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcPassage;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/** A parcel is only a reason to defer a new precursor run. It is never
 * added to free stock, claimed, rerouted or used to verify a receipt. */
final class FactoryTransit {
    private FactoryTransit() {}

    static boolean consider(CompoundTag job,CompoundTag quote,HandEntity carrier,BlockPos depot,
                            ItemStack kind,int amount,long now) {
        if (carrier==null || !carrier.isAlive() || carrier.isSleeping() || carrier.getTarget()!=null
                || carrier.isPassenger() || carrier.isNoAi() || carrier.hunger()>=80 || !carrier.level().hasChunkAt(depot)
                || !depot.closerToCenterThan(carrier.position(),32) || quote.hasUUID("Ticket")
                || quote.getInt("Required")<=0 || amount<quote.getInt("Required") || kind.isEmpty()) return false;
        int eta=(int)Math.ceil(20+5*Math.sqrt(carrier.blockPosition().distSqr(depot))
                +2*NpcPassage.detour(carrier,carrier.blockPosition(),depot));
        return compare(job,quote,carrier.getUUID(),depot,kind,amount,eta,now);
    }

    static boolean compare(CompoundTag job,CompoundTag quote,UUID carrier,BlockPos depot,
                           ItemStack kind,int amount,int eta,long now) {
        if (!job.hasUUID("Id") || job.hasUUID("Ticket") || quote.hasUUID("Ticket")
                || quote.getInt("Required")<=0 || amount<quote.getInt("Required") || eta<=0 || eta>120) return false;
        String recipe=quote.getString("Recipe");
        long ticks=quote.getInt("BaseTime");
        long energy=quote.getLong("ExpectedEU");
        if (recipe.isBlank() || ticks<=0 || energy<=0) return false;
        var prior=job.getCompound("InboundWait");
        if (prior.hasUUID("Order") && prior.getUUID("Order").equals(job.getUUID("Id"))) {
            long age=now-prior.getLong("Since");
            // Keep one clock across competing messengers. A stalled courier
            // must never be able to renew the wait by changing destinations.
            if (age<0 || age>=120) return false;
        }
        String note="在途 "+kind.getHoverName().getString()+" ×"+amount+"，约 "+eta+" 刻到仓。自制首批基础 "
                +ticks+" 刻、"+energy+" EU";
        boolean wait=eta<ticks+energy/64.0;
        String comparison=job.getString("Alternatives");
        if (wait) comparison=comparison.replace("个方案，采用 ","个方案，原拟 ");
        job.putString("Alternatives",comparison+"。"+note
                +(wait?"，暂缓自制，入库后重新清点":"，继续自制"));
        if (!wait) return false;
        var row=new CompoundTag();
        row.putUUID("Order",job.getUUID("Id"));
        row.putUUID("Worker",carrier);
        row.putLong("At",depot.asLong());
        row.putLong("Since",prior.hasUUID("Order") && prior.getUUID("Order").equals(job.getUUID("Id"))
                ?prior.getLong("Since"):now);
        row.putString("Recipe",recipe);
        job.put("InboundWait",row);
        return true;
    }
}
