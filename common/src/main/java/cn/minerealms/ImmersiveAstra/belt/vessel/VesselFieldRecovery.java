package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.belt.salvage.SalvagePlatform;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.phys.Vec3;
import static cn.minerealms.ImmersiveAstra.belt.vessel.VesselLedger.*;

/** A wreck has one field recovery. The two plots hold the actual items throughout. */
final class VesselFieldRecovery {
    private VesselFieldRecovery() {}
    private static final int RANGE=24;
    private static final int MAX_STACKS=27;
    private record Slot(BlockPos pos,int index) {}
    private record Move(Slot source,Slot destination,ItemStack stack) {}
    private record Preview(UUID wreck,UUID receiver,int tick,List<Move> moves) {}
    private static final Map<ServerPlayer,Preview> pending=new WeakHashMap<>();

    private static boolean access(ServerPlayer p,Ship ship){
        if(!ship.paired()||!ship.world.equals(Expeditions.BELT.location().toString())
                ||!ship.member(p.getUUID())||ship.systems.transferring||ship.drive!=null
                ||VesselNavigation.status(ship).stage()!=VesselNavigation.Stage.FREE)return false;
        if(ship.sandbox)return p.isCreative();
        var home=VesselDocks.home(p.server,ship);
        return home!=null&&ship.stationId.equals(VesselHooks.station(home,ship.portPos,p.getUUID(),true,true));
    }

    private static boolean available(ServerPlayer p,VesselLedger book,Ship wreck){
        return wreck!=null&&wreck.phase==Phase.WRECK&&!wreck.fieldRecovered&&wreck.weather.distress()
                &&book.clearForRecovery(wreck)&&access(p,wreck);
    }

    private static boolean canList(ServerPlayer p, VesselLedger book, Ship ship){
        return ship!=null && ship.owner.equals(p.getUUID()) && p.mayBuild() && access(p,ship)
                && book.clearForRecovery(ship);
    }

    static void suggest(ServerPlayer p, com.mojang.brigadier.suggestion.SuggestionsBuilder builder){
        var book=Vessels.log(p.server);
        var ship=Vessels.aboard(p);
        if(!canList(p,book,ship))return;
        for(var wreck:book.ships.values()){
            if(!wreck.id.toString().startsWith(builder.getRemainingLowerCase()) || !available(p,book,wreck))continue;
            builder.suggest(wreck.id.toString(),Component.translatable("ia.actions.beacon",
                    wreck.display,Math.round(ship.origin.distanceTo(wreck.origin))));
        }
    }

    static int list(ServerPlayer p){
        var book=Vessels.log(p.server);
        var ship=Vessels.aboard(p);
        if(!canList(p,book,ship))return denied(p);
        int count=0;
        for(var wreck:book.ships.values()){
            if(!available(p,book,wreck))continue;
            p.sendSystemMessage(Component.translatable("ia.hull.field_beacon",wreck.display,wreck.id.toString(),
                    BlockPos.containing(wreck.origin).toShortString(),Math.round(ship.origin.distanceTo(wreck.origin))));
            count++;
        }
        if(count==0)p.sendSystemMessage(Component.translatable("ia.hull.field_none"));
        return count;
    }

    private static int denied(ServerPlayer p){
        p.sendSystemMessage(Component.translatable("ia.hull.field_denied",RANGE));
        return 0;
    }

    private static boolean ready(ServerPlayer p,VesselLedger book,Ship ship,Ship wreck){
        if(ship==null||!ship.owner.equals(p.getUUID())||!p.mayBuild()||p.isPassenger()
                ||p.containerMenu!=p.inventoryMenu||!book.clearForRecovery(ship)||!access(p,ship)
                ||!available(p,book,wreck)||ship.sandbox!=wreck.sandbox
                ||CabinCargo.occupied(ship)||CabinCargo.occupied(wreck)
                ||ship.weather.disabled()||ship.checkSource||!ship.connected||!ship.systems.ready
                ||!ship.brake||!Vessels.stopped(ship)||ship.view==null||ship.view.isRemoved()
                ||ship.origin.distanceToSqr(wreck.origin)>RANGE*RANGE)return false;
        var outside=Vessels.exterior(p.server,ship);
        if(outside==null||ship.view.level()!=outside||!outside.hasChunkAt(BlockPos.containing(ship.origin)))return false;
        var inner=p.serverLevel();
        if(!VesselDocks.hasCore(inner,ship))return false;
        // The dormant plot has no flight tickets. Load all its chunks before
        // testing for stranded occupants, including entities at its edges.
        Vessels.read(inner,wreck);
        return VesselDocks.hasCore(inner,wreck)&&VesselDocks.vacant(inner,wreck);
    }

    private static BaseContainerBlockEntity box(ServerLevel level,Slot slot){
        return (BaseContainerBlockEntity)level.getBlockEntity(slot.pos);
    }

    private static List<Slot> slots(ServerPlayer p,Ship ship,boolean empty){
        var inner=p.serverLevel();
        var result=new ArrayList<Slot>();
        for(var cell:Vessels.read(inner,ship).entrySet()){
            var state=cell.getValue();
            if(!state.is(Blocks.BARREL)&&!state.is(Blocks.CHEST))continue;
            var pos=ship.plot.offset(cell.getKey());
            if(!(inner.getBlockEntity(pos) instanceof BaseContainerBlockEntity box)||box.isRemoved()
                    ||SalvagePlatform.capture(box,inner).contains("LootTable")||!box.canOpen(p))continue;
            for(int i=0;i<box.getContainerSize();i++){
                if(box.getItem(i).isEmpty()==empty)result.add(new Slot(pos,i));
                if(result.size()==MAX_STACKS)return result;
            }
        }
        return result;
    }

    private static List<Move> plan(ServerPlayer p,Ship wreck,Ship receiver){
        var sources=slots(p,wreck,false);
        var destinations=slots(p,receiver,true);
        var moves=new ArrayList<Move>();
        for(int i=0;i<Math.min(sources.size(),destinations.size());i++){
            var from=sources.get(i);
            var to=destinations.get(i);
            var stack=box(p.serverLevel(),from).getItem(from.index);
            if(stack.isEmpty()||stack.getCount()>stack.getMaxStackSize()
                    ||!box(p.serverLevel(),to).canPlaceItem(to.index,stack))continue;
            moves.add(new Move(from,to,stack.copy()));
        }
        return moves;
    }

    private static boolean matches(Preview prior,Ship wreck,Ship receiver,int now,List<Move> moves){
        if(prior==null||!prior.wreck.equals(wreck.id)||!prior.receiver.equals(receiver.id)
                ||now<prior.tick||now-prior.tick>600||prior.moves.size()!=moves.size())return false;
        for(int i=0;i<moves.size();i++){
            var a=prior.moves.get(i);
            var b=moves.get(i);
            if(!a.source.equals(b.source)||!a.destination.equals(b.destination)||!ItemStack.matches(a.stack,b.stack))return false;
        }
        return true;
    }

    static int transfer(ServerPlayer p,UUID id,boolean confirm){
        var prior=pending.remove(p);
        var book=Vessels.log(p.server);
        var ship=Vessels.aboard(p);
        var wreck=book.ships.get(id);
        if(!ready(p,book,ship,wreck))return denied(p);
        var moves=plan(p,wreck,ship);
        if(moves.isEmpty()){
            p.sendSystemMessage(Component.translatable("ia.hull.field_empty"));
            return 0;
        }
        int now=p.server.getTickCount();
        int items=moves.stream().mapToInt(move->move.stack.getCount()).sum();
        if(!confirm){
            pending.put(p,new Preview(id,ship.id,now,moves));
            p.sendSystemMessage(Component.translatable("ia.hull.field_preview",wreck.display,ship.display,
                    moves.size(),items,id.toString()));
            return 1;
        }
        if(!matches(prior,wreck,ship,now,moves)||!commit(p,book,wreck,ship,moves))return denied(p);
        p.sendSystemMessage(Component.translatable("ia.hull.field_done",ship.display,moves.size(),items));
        return 1;
    }

    static CompoundTag journal(Ship ship,Ship peer,UUID transaction,ListTag cargo){
        var tag=ship.data();
        tag.putUUID("FieldTransfer",transaction);
        tag.putUUID("FieldPeer",peer.id);
        tag.put("FieldCargo",cargo);
        return tag;
    }

    private static boolean commit(ServerPlayer p,VesselLedger book,Ship wreck,Ship receiver,List<Move> moves){
        var inner=p.serverLevel();
        var cargo=new ListTag();
        for(var move:moves){
            var entry=new CompoundTag();
            entry.putLong("Source",move.source.pos.asLong());
            entry.putInt("SourceSlot",move.source.index);
            entry.putLong("Destination",move.destination.pos.asLong());
            entry.putInt("DestinationSlot",move.destination.index);
            entry.putInt("Count",move.stack.getCount());
            cargo.add(entry);
        }
        var transaction=UUID.randomUUID();
        if(!book.intent(wreck,journal(wreck,receiver,transaction,cargo))
                ||!book.intent(receiver,journal(receiver,wreck,transaction,cargo)))return false;
        try{
            for(var move:moves){
                var from=box(inner,move.source);
                var to=box(inner,move.destination);
                if(!ItemStack.matches(from.getItem(move.source.index),move.stack)
                        ||!to.getItem(move.destination.index).isEmpty())
                    throw new IllegalStateException("Field cargo changed");
                to.setItem(move.destination.index,from.removeItemNoUpdate(move.source.index));
                from.setChanged();
                to.setChanged();
            }
            for(var move:moves){
                if(!box(inner,move.source).getItem(move.source.index).isEmpty()
                        ||!ItemStack.matches(box(inner,move.destination).getItem(move.destination.index),move.stack))
                    throw new IllegalStateException("Field transfer mismatch");
            }
            Vessels.flushHandoff(inner,inner);
            wreck.fieldRecovered=true;
            if(!book.write(wreck)||!book.write(receiver))throw new IllegalStateException("Unconfirmed field recovery");
            book.clearIntent(receiver);
            if(!book.offline)book.clearIntent(wreck);
            return !book.offline;
        }catch(Exception failure){
            Vessels.conflict(book,inner,wreck,failure);
            Vessels.conflict(book,inner,receiver,failure);
            return false;
        }
    }
}
