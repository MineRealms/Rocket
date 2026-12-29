package cn.minerealms.ImmersiveAstra.belt.vessel;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import java.util.UUID;
import static cn.minerealms.ImmersiveAstra.belt.vessel.VesselLedger.*;

/** The locker holds only ordinary hull patches. It is independent of the GT cargo grid. */
final class VesselStores {
    private VesselStores(){}
    static final int CAPACITY=64;

    static int command(ServerPlayer p,Ship s,int change){
        var book=Vessels.log(p.server);
        if(s==null&&p.isAlive()&&!p.isSpectator()){
            for(var other:book.ships.values()){
                if(!other.paired()||!other.owner.equals(p.getUUID())||!VesselDocks.close(p,other.portPos)
                        ||VesselDocks.verify(p.serverLevel(),other,p.getUUID(),false)!=null)continue;
                if(s!=null)return 0;
                s=other;
            }
        }
        if(s==null||!s.paired()||!s.owner.equals(p.getUUID())||!book.clearForRecovery(s)
                ||s.phase!=Phase.LIVE&&s.phase!=Phase.WRECK||!p.mayBuild()||p.isPassenger()
                ||s.sandbox&&!p.isCreative()||VesselNavigation.engaged(s))return 0;
        if(Vessels.aboard(p)!=s&&(VesselDocks.verify(p.serverLevel(),s,p.getUUID(),false)!=null
                ||!VesselDocks.close(p,s.portPos)||!s.sandbox&&!s.stationId.equals(
                VesselHooks.station(p.serverLevel(),s.portPos,p.getUUID(),true,true))))return 0;
        if(change!=0&&(s.patches+change<0||s.patches+change>CAPACITY
                ||!exchange(p,s,change,change,false,false,false)))return 0;
        p.sendSystemMessage(Component.translatable("ia.hull.spares",s.patches,CAPACITY));
        return 1;
    }

    static boolean repair(ServerPlayer p,Ship s,int cost,boolean auto,boolean docked){
        if(s.patches>=cost){
            s.patches-=cost;
            finishRepair(s,auto,docked);
            return Vessels.log(p.server).write(s);
        }
        return exchange(p,s,cost,0,true,auto,docked);
    }

    private static void finishRepair(Ship s,boolean auto,boolean docked){
        if(auto)s.energy-=BeltWeather.REPAIR;
        s.weather.repair(docked);
        VesselNavigation.clearHullWarning(s);
    }

    private static boolean exchange(ServerPlayer p,Ship s,int take,int change,boolean repair,boolean auto,boolean docked){
        var book=Vessels.log(p.server);
        var item=BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("immersiveastra","hull_patch"));
        if(item.isEmpty()||!book.clearForRecovery(s))return false;
        var inv=p.getInventory();
        var patch=new ItemStack(item.get());
        int available=0;
        int slot=-1;
        for(int i=0;i<inv.items.size();i++){
            var stack=inv.items.get(i);
            if(stack.isEmpty()&&slot<0)slot=i;
            if(ItemStack.matches(stack.copyWithCount(1),patch))available+=stack.getCount();
        }
        if(take>available||take<0&&slot<0)return false;
        // A pending intent always quarantines the ship, even if the previous .dat
        // still says LIVE. Never replay a player inventory from this journal.
        var receipt=UUID.randomUUID();
        var journal=s.data();
        journal.putUUID("Receipt",receipt);
        journal.putUUID("Player",p.getUUID());
        journal.putInt("PatchDebit",take);
        journal.putInt("LockerChange",change);
        journal.putBoolean("Repair",repair);
        if(!book.intent(s,journal))return false;
        try{
            if(take<0)inv.setItem(slot,new ItemStack(item.get(),-take));
            else for(var stack:inv.items){
                if(!ItemStack.matches(stack.copyWithCount(1),patch))continue;
                int used=Math.min(stack.getCount(),take);
                stack.shrink(used);
                take-=used;
                if(take==0)break;
            }
            inv.setChanged();
            VesselPayment.checkpoint(p,receipt,inv.save(new ListTag()));
            s.patches+=change;
            if(repair)finishRepair(s,auto,docked);
            if(!book.write(s))throw new IllegalStateException("Unconfirmed patch transaction");
            book.clearIntent(s);
            return !book.offline;
        }catch(Exception failure){
            Vessels.conflict(book,Vessels.interior(p.server),s,failure);
            return false;
        }
    }
}
