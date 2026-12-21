package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** Choose between registered machines before taking a batch. Never move a pending batch to another machine. */
final class GridPlan {
    private GridPlan() {}

    static boolean supports(ServerLevel level,BlockPos at) {
        return MetaMachine.getMachine(level,at) instanceof SimpleTieredMachine;
    }

    static boolean enabled(ServerLevel level,BlockPos at) {
        return MetaMachine.getMachine(level,at) instanceof SimpleTieredMachine mill
                && mill.getRecipeLogic().isWorkingEnabled();
    }

    static long stored(ServerLevel level,BlockPos at) {
        return MetaMachine.getMachine(level,at) instanceof SimpleTieredMachine mill
                ? mill.energyContainer.getEnergyStored() : -1;
    }

    static void estimate(CrewOrder w, FactoryGT.Batch batch) {
        int runs=cycles(w,batch);
        w.job.putLong("MinEU",Math.min(cost(batch,1),batch.voltage()*20));
        w.job.putString("Plan",w.machineKey()+" 排产时预计 "+runs+" 批，原料 "+(runs*batch.amount())
                +" 件，基础耗电约 "+cost(batch,runs)+" EU，当时储能 "+stored(w.level,w.site("机器"))+" EU");
    }

    // The worker has already exhausted authorized stocks. A volunteer independently
    // checks the live recipe, circuit and available energy before offering their own lot.
    static boolean canMake(CrewOrder w,ItemStack stack) {
        var pos=w.site("机器");
        if (pos==null || !w.level.hasChunkAt(pos) || stack.isEmpty() || !FactoryGT.allowed(w.level,pos,w.band.commander)
                || !CrewSpace.mayUse(w.level,pos,w.band.commander) || !enabled(w.level,pos)) return false;
        var line=FactoryGT.line(w.level,pos,w.face("机器"),w.product);
        var b=line.batch();
        return b!=null && line.problem().isEmpty() && !line.busy() && line.input()!=null
                && b.id().equals(w.job.getString("Recipe")) && b.amount()==w.job.getInt("Batch")
                && b.produced()==w.job.getInt("Yield") && stored(w.level,pos)>=b.voltage()
                && stack.getCount()>=b.amount() && b.input().test(stack.copyWithCount(b.amount()));
    }

    static boolean supply(CrewOrder w,ItemStack lot) {
        if (!canMake(w,lot)) return false;
        var items=FactoryGT.port(w.level,w.site("机器"),w.face("机器"));
        if (items==null) return false;
        int amount=w.job.getInt("Batch");
        var input=lot.copyWithCount(amount);
        if (!net.minecraftforge.items.ItemHandlerHelper.insertItem(items,input.copy(),true).isEmpty()) return false;
        var left=net.minecraftforge.items.ItemHandlerHelper.insertItem(items,input,false);
        lot.shrink(amount-left.getCount());
        if (!left.isEmpty()) return false;
        FactoryWork.submitted(w);
        return true;
    }

    private static long cost(FactoryGT.Batch batch,int runs) {
        return (long)Math.min(Long.MAX_VALUE,(double)batch.voltage()*batch.ticks()*runs);
    }

    private static int cycles(CrewOrder w,FactoryGT.Batch batch) {
        return (Math.max(1,w.job.getInt("Need"))-1)/Math.max(1,batch.produced())+1;
    }

    static void select(CrewOrder w) {
        // The player's external buffers and maintenance hatch describe one physical line.
        if ((!w.book.contains("机器2") && !w.book.contains("机器3")) || w.book.contains("输入箱")
                || w.book.contains("输出箱") || w.book.contains("维护仓") || w.job.getInt("Pending")>0
                || !w.bag.getItem(7).isEmpty() || !w.bag.getItem(0).isEmpty()
                || w.job.getLong("PlanAfter")>w.now) return;
        w.job.putLong("PlanAfter",w.now+60);
        String best=null;
        double score=Double.POSITIVE_INFINITY;
        for (String key:List.of("机器","机器2","机器3")) {
            var mark=w.book.getCompound(key);
            if (!mark.getString("World").equals(w.level.dimension().location().toString())) continue;
            var pos=BlockPos.of(mark.getLong("At"));
            if (!pos.closerToCenterThan(w.hand.position(),48) || !w.level.hasChunkAt(pos)
                    || w.hand.brain.routeDeferred(pos) || !CrewSpace.mayUse(w.level,pos,w.band.commander)
                    || !FactoryGT.allowed(w.level,pos,w.band.commander)) continue;
            var line=FactoryGT.line(w.level,pos,Direction.from3DDataValue(mark.getInt("Face")),w.product);
            var batch=line.batch();
            int output=0;
            if (line.output()!=null) for (int i=0;i<line.output().getSlots();i++) {
                ItemStack extract=line.output().extractItem(i,64,true);
                if (CrewOrder.same(extract,w.product)) output+=extract.getCount();
            }
            double effort=Math.sqrt(pos.distToCenterSqr(w.hand.position()))*5
                    +w.hand.mind.lessons.routeCost(w.hand.blockPosition(),pos);
            if (output>0) effort-=5000+Math.min(output,w.job.getInt("Need"))*20;
            else {
                if (batch==null || line.input()==null || line.output()==null || line.busy()) continue;
                int runs=cycles(w,batch);
                long power=stored(w.level,pos);
                if (power<0 || !line.problem().isEmpty() && power>0) continue;
                effort+=runs*(batch.ticks()+batch.amount()*5.0)+cost(batch,runs)/1024.0;
                if (power<cost(batch,runs)) effort+=power<batch.voltage()?100000:1500;
            }
            if (effort<score) { score=effort; best=key; }
        }
        if (best!=null) w.job.putString("Mill",best);
    }
}
