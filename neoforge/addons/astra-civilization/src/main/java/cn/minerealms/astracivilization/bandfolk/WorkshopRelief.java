package cn.minerealms.astracivilization.bandfolk;

import java.util.function.BiConsumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;

/** A consenting responder can hand over its pledged lot. No access to a player's
 * storage by volunteers, no purchase and no independent command to another crew. */
final class WorkshopRelief {
    private static final String PERMIT="WorkshopGrant";
    private static final String CALL="Shortfall";

    static String grant(ServerPlayer player,BandData.Band band,String mode) {
        var book=band.workOrder;
        var job=book.getCompound("Job");
        if (!band.canManage(player.getUUID())) return "需要管理权";
        switch (mode) {
            case "本单" -> {
                if (!job.getBoolean("Active") || !job.getBoolean("Cooperate")) return "请先下协作单";
                book.remove(PERMIT);
                job.putUUID(PERMIT,player.getUUID());
            }
            case "长期" -> { job.remove(PERMIT); book.putUUID(PERMIT,player.getUUID()); }
            case "拒绝" -> {
                job.putBoolean("NoLoan",true);
                book.remove(PERMIT);
                job.remove(PERMIT);
                job.getCompound("Workshop").remove(CALL);
            }
            default -> { return "协作借料 本单 / 长期 / 拒绝，仅限队员已登记的互助供料"; }
        }
        if (!mode.equals("拒绝")) job.remove("NoLoan");
        BandData.get(player.serverLevel()).setDirty();
        return "协作借料 "+mode+"，仅限已交出的互助供料";
    }

    static boolean permitted(BandData.Band band,CompoundTag job) {
        return job.getBoolean("Cooperate") && job.getBoolean("Active") && job.hasUUID("Issuer")
                && band.canManage(job.getUUID("Issuer"))
                && (job.hasUUID(PERMIT) && band.canManage(job.getUUID(PERMIT))
                    || band.workOrder.hasUUID(PERMIT) && band.canManage(band.workOrder.getUUID(PERMIT)));
    }

    static boolean request(CrewOrder order,CompoundTag request,net.minecraft.world.Container box,ItemStack target,int gap,ItemStack material,int count) {
        if (!order.job.getBoolean("Cooperate") || order.job.getBoolean("NoLoan") || !order.bag.isEmpty()) return false;
        if (request.getLong("LoanAfter")>order.now) return false;
        boolean product=false,ingredient=false;
        for (var offer:CrewBrain.offers(order)) {
            if (order.hand==offer.actor()) continue;
            product|=gap>0 && CrewOrder.same(offer.stock(),target);
            ingredient|=count>0 && CrewOrder.same(offer.stock(),material);
        }
        if (!product && !ingredient) return false;
        if (!permitted(order.band,order.job)) {
            order.pause("缺料，互助队有可用实物。/ia crew 协作借料 本单、长期或拒绝");
            return true;
        }
        if (!request.contains("Asked")) request.putLong("Asked",order.now);
        if (order.now-request.getLong("Asked")>=160) {
            request.remove("Asked");
            request.putLong("LoanAfter",order.now+160);
            return false;
        }
        var item=product?target:material;
        var note=(CompoundTag)item.copyWithCount(Math.min(item.getMaxStackSize(),product?gap:count)).save(NeoCivilCompat.REGISTRIES);
        note.putInt("Observed",CrewOrder.count(box,item));
        note.putLong("Until",order.now+35);
        request.put(CALL,note);
        order.actor.putString("Message","等待互助交接 "+item.getHoverName().getString());
        order.hand.jobs.dispatchAfter=order.now+20;
        return true;
    }

    static void propose(ServerLevel level,BandData.Band band,CompoundTag job,CrewBrain brain,
                        BiConsumer<HandEntity,ItemStack> action) {
        var call=job.getCompound("Workshop").getCompound(CALL);
        var a=job.getCompound("A");
        if (call.getLong("Until")<=level.getGameTime() || !permitted(band,job) || !a.hasUUID("Worker")
                || !(level.getEntity(a.getUUID("Worker")) instanceof HandEntity lead)
                || !Response.willing(level,lead,band) || a.contains("Claim") || !lead.jobs.freight.isEmpty()) return;
        brain.propose(CrewBrain.Goal.MAKE,"Stock",()->action.accept(lead,NeoCivilCompat.item(call)));
    }

    static boolean transfer(ServerLevel level,BandData.Band band,HandEntity lead,PathfinderMob courier,ItemStack needed) {
        var order=new CrewOrder(level,lead,band);
        var job=order.job;
        var request=job.getCompound("Workshop");
        var call=request.getCompound(CALL);
        var supply=courier.getPersistentData().getCompound(Response.KEY);
        var stock=NeoCivilCompat.item(supply.getCompound("Stock"));
        if (lead==courier || !"A".equals(order.role) || !permitted(band,job)
                || call.getLong("Until")<=order.now || !CrewOrder.same(NeoCivilCompat.item(call),needed)
                || !supply.hasUUID("Team") || !band.commander.equals(supply.getUUID("Team"))
                || !supply.hasUUID("Issuer") || !band.canManage(supply.getUUID("Issuer"))
                || !band.workOrder.getCompound("Responders").hasUUID(courier.getStringUUID())
                || !Response.willing(level,courier,band) || !Response.willing(level,lead,band)
                || !lead.hasLineOfSight(courier) || lead.distanceToSqr(courier)>9
                || order.actor.contains("Claim") || !order.bag.isEmpty() || !CrewOrder.same(stock,needed)
                || !net.neoforged.neoforge.event.EventHooks.canEntityGrief(level,lead)) return false;
        // Only the employed worker standing at the bench handles the container.
        var pos=order.site(Workshop.BOX);
        if (pos==null || !level.hasChunkAt(pos) || !HandStorage.inReach(level,lead,pos)
                || HandStorage.locked(level,pos) || HandStorage.streetBin(level,pos)) return false;
        var box=order.box(Workshop.BOX);
        if (box==null) return false;
        int n=Math.min(stock.getCount(),Math.min(needed.getCount(),NeoCivilCompat.item(call).getCount()));
        // Recheck local stock after the approach, even when a player supplied it in the meantime.
        if (CrewOrder.count(box,needed)!=call.getInt("Observed")) return false;
        order.bag.setItem(5,stock.copyWithCount(n));
        int moved=order.put(box,5,n);
        stock.shrink(moved);
        order.bag.removeItemNoUpdate(5);
        if (moved<=0) return false;
        if (stock.getCount()<=0) supply.remove("Stock");
        else supply.put("Stock",stock.save(NeoCivilCompat.REGISTRIES));
        request.remove(CALL);
        request.remove("Asked");
        job.putString("Partner",courier.getName().getString()+" 补给 "+needed.getHoverName().getString()+" ×"+moved);
        job.putInt("Assisted",job.getInt("Assisted")+moved);
        order.hand.jobs.dispatchAfter=order.now+1;
        return true;
    }

    private WorkshopRelief() {}
}
