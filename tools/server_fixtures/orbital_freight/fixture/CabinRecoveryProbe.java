package cn.minerealms.ImmersiveAstra.station;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

public final class CabinRecoveryProbe {
    private static void check(boolean ok,String text) {
        if(!ok)throw new IllegalStateException("Cabin recovery: "+text);
    }
    public static void run(ServerPlayer captain, ServerPlayer visitor){
        var station=new StationData.Station();
        station.owner=captain.getUUID();station.id=UUID.randomUUID();station.name="Recovery QA";
        var site=new CabinPlatform(captain.serverLevel(),station);
        var serial=UUID.randomUUID();
        var annex=StationAnnex.custom(CabinYard.STARTER.get(0),new CabinDesign(4,13,false,0,0),0,serial);
        var yard=site.yard;
        var job=new CabinYard.Job(UUID.randomUUID(),annex,2);
        yard.job=job;
        var input=new CompoundTag();
        var prior=UUID.randomUUID();
        input.putUUID("ReceiverId",UUID.randomUUID());
        input.putUUID("PriorLoad",prior);
        input.putBoolean("OrderMaterials",true);
        job.input.load(input);
        yard.stopUnattended(site);
        var stopped=new CompoundTag();
        job.input.save(stopped);
        check(!stopped.getBoolean("OrderMaterials") && stopped.getUUID("PriorLoad").equals(prior),
                "departure disables ordering even without a pending shipment");
        job.cursor=1;
        job.paid.putAll(job.missing);
        job.missing.replaceAll((i,n)->0);
        int paid=job.paid.values().stream().mapToInt(Integer::intValue).sum();
        var msg=new CompoundTag();
        msg.putUUID("Job",serial);msg.putInt("Revision",0);msg.putString("Do","Take");
        yard.apply(visitor,site,msg);
        check(job.revision==0,"visitor denied");
        yard.apply(captain,site,msg);
        check(job.builder.equals(captain.getUUID()) && job.revision==1,"takeover");
        msg.putString("Do","Pause");
        yard.apply(captain,site,msg);
        check(!job.paused,"reject stale action");
        msg.putInt("Revision",1);yard.apply(captain,site,msg);
        var snapshot=new CompoundTag();
        yard.save(snapshot);
        var restored=new CabinYard();restored.load(snapshot);
        check(restored.job.paused && restored.job.cursor==1 && restored.job.builder.equals(station.owner),"restart");
        var supply=new CompoundTag();
        restored.job.input.save(supply);
        check(supply.getUUID("PriorLoad").equals(prior) && !supply.hasUUID("ReceiverId")
                && !supply.getBoolean("OrderMaterials"),"takeover and restart retain only the earlier load");
        check(restored.job.returns().values().stream().mapToInt(Integer::intValue).sum()==paid-1,"placed items excluded");
        msg.putInt("Revision",2);msg.putString("Do","Assign");
        msg.putUUID("Worker",UUID.randomUUID());
        restored.apply(captain,site,msg);
        restored.apply(visitor,site,msg);
        check(restored.job.revision==2 && restored.job.builder.equals(station.owner),"offline or unauthorized assignment rejected");
        msg.putString("Do","Cancel");
        restored.apply(visitor,site,msg);
        check(restored.job!=null,"foreign cancellation denied");
        // Keep a small physical refund to avoid overflowing the tester inventory.
        var motor=job.material(job.work.get(0).getValue());
        restored.job.paid.clear();restored.job.paid.put(motor,2);
        int before=captain.getInventory().countItem(motor);
        restored.apply(captain,site,msg);restored.apply(captain,site,msg);
        check(restored.job==null && captain.getInventory().countItem(motor)==before+1,"cancel settles once");
    }
}
