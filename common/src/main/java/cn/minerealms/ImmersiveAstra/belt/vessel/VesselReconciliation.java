package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.belt.salvage.SalvagePlatform;
import com.mojang.logging.LogUtils;
import java.util.HashSet;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import static cn.minerealms.ImmersiveAstra.belt.vessel.VesselLedger.*;

/** Reconcile only a provably whole, single copy. Never replay inventory NBT or delete world blocks. */
final class VesselReconciliation {
    private VesselReconciliation() {}

    static int list(CommandSourceStack op){
        int n=0;
        var book=Vessels.log(op.getServer());
        for(var ship:book.ships.values())if(ship.phase==Phase.CONFLICT){
            n++;
            var outside=ship.landing==null?ship.source:ship.landing;
            op.sendSystemMessage(Component.literal(ship.id+"  "+ship.world+" "+outside.toShortString()
                    +" / "+ship.plot.toShortString()).append(ship.paired()?Component.translatable("ia.ui.vessel.paired"):Component.empty()));
        }
        if(n==0)op.sendSystemMessage(book.offline?Component.translatable("ia.ui.vessel.offline"):Component.translatable("ia.ui.vessel.clear"));
        return n;
    }

    private static CompoundTag withoutPosition(CompoundTag data){
        var copy=data.copy();
        copy.remove("x");copy.remove("y");copy.remove("z");
        return cn.minerealms.ImmersiveAstra.belt.salvage.CargoMetadata.portable(copy);
    }

    private static boolean match(ServerLevel level,BlockPos pos,CompoundTag cell){
        var state=level.getBlockState(pos);
        if(state.isAir() || !NbtUtils.writeBlockState(state).equals(cell.getCompound("State")))return false;
        var be=level.getBlockEntity(pos);
        if(state.hasBlockEntity()!=(be!=null) || (be!=null)!=cell.contains("BE",Tag.TAG_COMPOUND))return false;
        return be==null || withoutPosition(SalvagePlatform.capture(be,level)).equals(withoutPosition(cell.getCompound("BE")));
    }

    static Phase inspect(Ship ship,CompoundTag journal,ServerLevel inside,ServerLevel outside){
        if(ship.phase!=Phase.CONFLICT || ship.paired() || ship.drive!=null || inside==null || outside==null || inside==outside)
            return Phase.CONFLICT;
        var intent=Ship.from(journal);
        if(intent.paired() || !intent.id.equals(ship.id) || !intent.owner.equals(ship.owner)
                || !intent.world.equals(ship.world) || !intent.plot.equals(ship.plot) || !intent.source.equals(ship.source)
                || !java.util.Objects.equals(intent.landing,ship.landing)
                || !intent.crew.equals(ship.crew)
                || !(intent.phase==Phase.LIFTING || intent.phase==Phase.LANDING))return Phase.CONFLICT;
        var anchor=intent.phase==Phase.LIFTING?ship.source:ship.landing;
        var cells=journal.getList("Blocks",Tag.TAG_COMPOUND);
        if(anchor==null || cells.size()<2 || cells.size()>1536)return Phase.CONFLICT;
        boolean live=true,retired=true;
        var seen=new HashSet<BlockPos>();
        for(var row:cells){
            var cell=(CompoundTag)row;
            if(!cell.contains("Offset",Tag.TAG_LONG))return Phase.CONFLICT;
            var offset=BlockPos.of(cell.getLong("Offset"));
            if(!seen.add(offset) || !VesselTransfer.within(offset,new BlockPos(-7,-7,-7),new BlockPos(7,7,7)))return Phase.CONFLICT;
            var a=ship.plot.offset(offset);
            var b=anchor.offset(offset);
            if(!inside.hasChunkAt(a) || !outside.hasChunkAt(b))return Phase.CONFLICT;
            live=live && outside.isEmptyBlock(b) && outside.getBlockEntity(b)==null && match(inside,a,cell);
            retired=retired && inside.isEmptyBlock(a) && inside.getBlockEntity(a)==null && match(outside,b,cell);
            if(!live && !retired)return Phase.CONFLICT;
        }
        if(!seen.contains(BlockPos.ZERO) || !VesselTransfer.connected(seen))return Phase.CONFLICT;
        if(live && VesselDocks.hasCore(inside,ship))return Phase.LIVE;
        return retired && outside.getBlockState(anchor).is(net.minecraft.world.level.block.Blocks.LODESTONE)
                ?Phase.RETIRED:Phase.CONFLICT;
    }

    static int reconcile(CommandSourceStack op,UUID id,boolean commit){
        var server=op.getServer();
        var book=Vessels.log(server);
        var ship=book.ships.get(id);
        if(book.offline || ship==null || ship.phase!=Phase.CONFLICT || ship.paired() || ship.drive!=null){
            op.sendFailure(Component.translatable("ia.ui.vessel.unavailable"));return 0;
        }
        try{
            var phase=inspect(ship,book.journal(ship),Vessels.interior(server),Vessels.exterior(server,ship));
            if(phase==Phase.CONFLICT){
                op.sendFailure(Component.translatable("ia.ui.vessel.conflict"));return 0;
            }
            var inside=Vessels.interior(server);
            var expected=new HashSet<BlockPos>();
            if(phase==Phase.LIVE)for(var row:book.journal(ship).getList("Blocks",Tag.TAG_COMPOUND))
                expected.add(BlockPos.of(((CompoundTag)row).getLong("Offset")));
            if(!Vessels.read(inside,ship).keySet().equals(expected)){
                op.sendFailure(Component.translatable("ia.ui.vessel.unknown"));return 0;
            }
            if(commit){
                ship.phase=phase;
                ship.halt();
                ship.checkSource=true;
                if(!book.write(ship)){
                    ship.phase=Phase.CONFLICT;
                    op.sendFailure(Component.translatable("ia.ui.vessel.io"));return 0;
                }
                book.clearIntent(ship);
                LogUtils.getLogger().info("Vessel {} reconciled as {} by {}",id,phase,op.getTextName());
            }
            op.sendSystemMessage(Component.translatable(commit?"ia.ui.vessel.done":"ia.ui.vessel.preview",id.toString(),phase.name()));
            return 1;
        }catch(Exception ex){
            LogUtils.getLogger().warn("Cannot reconcile vessel {}",id,ex);
            op.sendFailure(Component.translatable("ia.ui.vessel.corrupt"));return 0;
        }
    }
}
