package cn.minerealms.astracivilization.bandfolk;

import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/** A depot permission for a particular drum face, never a licence to drain a
 * machine, an output tank, an arbitrary inventory or another dimension. */
final class EmergencyDrum {
    static final List<String> NAMES=List.of("储液桶","储液桶2");
    private static final int UNIT=1000;
    private EmergencyDrum() {}

    static boolean empty(ItemStack stack) { return stack.is(Items.BUCKET) && !NeoCivilCompat.hasData(stack); }

    static String register(ServerPlayer player,BandData.Band team,CompoundTag base,String[] args,BlockPos pos,Direction side) {
        var level=player.serverLevel();
        String key=args[1];
        if (!team.commander.equals(player.getUUID())) return "请由队长授权应急储液桶";
        if (args.length==3 && "关".equals(args[2])) {
            base.remove(key);
            BandData.get(level).setDirty();
            return "已停用"+key+"，已领物资仍可用收回互助领回";
        }
        if (args.length>3 || args.length==3 && !args[2].matches("[0-9]{1,7}"))
            return "基地 "+key+" [保留量 mB 或 关]";
        int keep=args.length==3?Integer.parseInt(args[2]):0;
        var port=GeneratorCare.drum(level,pos,side,team.commander);
        if (port==null || keep>port.getTankCapacity(0)) return "请对准本队可用的格雷储液桶独立抽取面，检查保留量";
        for (var other:BandData.get(level).bands()) {
            if (other!=team && PlanetSupply.claimed(other,level,pos)) return "其他基地已登记";
            for (var site:CrewOrders.SITES)
                if (CrewOrders.samePlace(other.workOrder.getCompound(site),level,pos)) return "该设备已另作他用";
        }
        if (PlanetSupply.claimed(team,level,pos) && !CrewOrders.samePlace(base.getCompound(key),level,pos))
            return "请另选独立的应急储液桶";
        CrewOrders.bind(base,key,level,pos,side);
        var mark=base.getCompound(key);
        mark.putUUID("Issuer",team.commander);
        mark.putInt("KeepMB",keep);
        BandData.get(level).setDirty();
        return "基地已登记 "+key+" "+pos.toShortString()+"，保留 "+keep+" mB。请在应急箱备普通空桶。";
    }

    record Reading(String why,BlockPos pos,ItemStack sample,int remaining) {
        Reading(String reason) { this(reason,null,ItemStack.EMPTY,0); }
        boolean usable() { return pos!=null; }
    }

    private static IFluidHandler port(ServerLevel level,BandData.Band team,CompoundTag mark) {
        if (!mark.hasUUID("Issuer") || !team.commander.equals(mark.getUUID("Issuer"))
                || !mark.contains("KeepMB") || mark.getInt("KeepMB")<0 || !mark.contains("Face")
                || !mark.contains("At") || !level.dimension().location().toString().equals(mark.getString("World"))) return null;
        var at=PlanetSupply.pos(mark);
        for (int i=1;i<=FactoryFleet.LANES;i++)
            if (CrewOrders.samePlace(team.workOrder.getCompound(FactoryFleet.site("流体交付罐",i)),level,at)) return null;
        return GeneratorCare.drum(level,at,Direction.from3DDataValue(mark.getInt("Face")),team.commander);
    }

    static Reading inspect(ServerLevel level,BandData.Band team,String name,Predicate<ItemStack> accepts) {
        var mark=ColonyCycle.local(team.workOrder,level).getCompound(name);
        var tank=port(level,team,mark);
        if (tank==null) return new Reading(name+" 未加载、未授权或接口变更");
        var at=PlanetSupply.pos(mark);
        var stock=tank.getFluidInTank(0);
        int left=stock.getAmount()-mark.getInt("KeepMB");
        String label=name+" "+at.toShortString();
        if (left<UNIT) return new Reading(label+" 现有 "+stock.getAmount()+" mB，保留 "+mark.getInt("KeepMB")+" mB，不够一桶");
        var fluid=stock.copyWithAmount(UNIT);
        var sample=FluidUtil.getFilledBucket(fluid);
        if (sample.isEmpty() || !FluidUtil.getFluidContained(sample.copy())
                .map(f->f.isFluidEqual(fluid) && f.getAmount()==UNIT).orElse(false)
                || !accepts.test(sample.copy())) return new Reading(label+" 液体不适配");
        var supply=tank.drain(fluid,IFluidHandler.FluidAction.SIMULATE);
        if (!supply.isFluidEqual(fluid) || supply.getAmount()!=UNIT) return new Reading(label+" 当前面不可抽取");
        return new Reading(label,at,sample,left-UNIT);
    }

    /** The probe contains a display sample only. The vanilla bucket in the response kit
     * and the GT capability perform the entire transfer on the server thread. */
    static boolean draw(ServerLevel level,BandData.Band team,String name,Reading planned,CompoundTag kit,
                        Predicate<ItemStack> accepts) {
        var empty=NeoCivilCompat.item(kit.getCompound("Supply"));
        if (!empty(empty) || empty.getCount()!=1) return false;
        var now=inspect(level,team,name,accepts);
        if (!now.usable() || !now.pos.equals(planned.pos) || !NeoCivilCompat.same(planned.sample,now.sample))
            return false;
        var src=port(level,team,ColonyCycle.local(team.workOrder,level).getCompound(name));
        var dst=FluidUtil.getFluidHandler(empty.copy()).orElse(null);
        var need=FluidUtil.getFluidContained(now.sample.copy()).orElse(null);
        if (src==null || dst==null || need==null || FluidUtil.tryFluidTransfer(dst,src,need,false).getAmount()!=UNIT) return false;
        var moved=FluidUtil.tryFluidTransfer(dst,src,need,true);
        kit.put("Supply",dst.getContainer().save(NeoCivilCompat.REGISTRIES));
        return moved.getAmount()==UNIT && need.isFluidEqual(moved);
    }
}
