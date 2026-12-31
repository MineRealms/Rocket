package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** Choose between registered machines before taking a batch. Never move a pending batch to another machine. */
final class GridPlan {
    private GridPlan() {}

    static boolean supports(ServerLevel level,BlockPos at) {
        var machine=MetaMachine.getMachine(level,at);
        return machine instanceof SimpleTieredMachine
                || machine instanceof com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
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
        if (!ProductionChain.permitted(w,w.machineKey()) || pos==null || !w.level.hasChunkAt(pos) || stack.isEmpty() || !FactoryGT.allowed(w.level,pos,w.band.commander)
                || !CrewSpace.mayUse(w.level,pos,w.band.commander) || !enabled(w.level,pos)) return false;
        var line=FactoryGT.line(w.level,pos,w.face("机器"),ProductionChain.target(w));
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
        if (!net.neoforged.neoforge.items.ItemHandlerHelper.insertItem(items,input.copy(),true).isEmpty()) return false;
        var left=net.neoforged.neoforge.items.ItemHandlerHelper.insertItem(items,input,false);
        lot.shrink(amount-left.getCount());
        if (!left.isEmpty()) return false;
        FactoryWork.submitted(w);
        return true;
    }

    static long cost(FactoryGT.Batch batch,int runs) {
        return (long)Math.min(Long.MAX_VALUE,(double)batch.voltage()*batch.ticks()*runs);
    }

    private static int cycles(CrewOrder w,FactoryGT.Batch batch) {
        return (Math.max(1,ProductionChain.remaining(w))-1)/Math.max(1,batch.produced())+1;
    }

    static boolean access(CrewOrder w,BlockPos pos) {
        return pos.closerToCenterThan(w.hand.position(),48) && w.level.hasChunkAt(pos)
                && !w.hand.brain.routeDeferred(pos) && CrewSpace.mayUse(w.level,pos,w.band.commander)
                && FactoryGT.allowed(w.level,pos,w.band.commander);
    }

    static int stock(FactoryGT.Line line,ItemStack item) {
        int total=0;
        if (line.output()!=null) for (int i=0;i<line.output().getSlots();i++) {
            var extract=line.output().extractItem(i,64,true);
            if (CrewOrder.same(extract,item)) total+=extract.getCount();
        }
        return total;
    }

    // A lot in transit can move to a compatible machine. A lot already submitted cannot.
    private static void redirect(CrewOrder w) {
        if (!ProductionChain.direct(w) || w.job.getInt("Pending")>0 || w.job.getLong("CheckLot")>w.now) return;
        w.job.putLong("CheckLot",w.now+20);
        var held=w.bag.getItem(7);
        String selected=null;
        double best=Double.POSITIVE_INFINITY;
        for (var key:FactoryFleet.machines(w.book)) {
            if (!ProductionChain.permitted(w,key)) continue;
            var mark=w.book.getCompound(key);
            var pos=BlockPos.of(mark.getLong("At"));
            if (!access(w,pos) || !enabled(w.level,pos)) continue;
            var line=FactoryGT.line(w.level,pos,Direction.from3DDataValue(mark.getInt("Face")),ProductionChain.target(w));
            var b=line.batch();
            if (b==null || !b.id().equals(w.job.getString("Recipe")) || b.amount()!=held.getCount()
                    || b.produced()!=w.job.getInt("Yield") || !b.input().test(held) || line.busy()
                    || line.input()==null || line.output()==null
                    || !net.neoforged.neoforge.items.ItemHandlerHelper.insertItem(line.input(),held.copy(),true).isEmpty()) continue;
            double cost=CrewBrain.route(w.hand,pos)+(stored(w.level,pos)<b.voltage()?100000:0);
            if (key.equals(w.machineKey())) cost-=300;
            if (cost<best) { selected=key; best=cost; }
        }
        if (selected!=null && !selected.equals(w.machineKey())) {
            w.job.remove("Inspecting");
            w.job.remove("Blackout");
            w.job.remove("Plan");
            w.job.putString("Mill",selected);
            w.job.putInt("Reroutes",w.job.getInt("Reroutes")+1);
        }
    }

    static void select(CrewOrder w) {
        if (!w.bag.getItem(7).isEmpty()) { redirect(w); return; }
        // The player's external buffers and maintenance hatch describe one physical line.
        if (FactoryFleet.machines(w.book).size()<2 || w.book.contains("输入箱")
                || w.book.contains("输出箱") || w.book.contains("维护仓") || w.job.getInt("Pending")>0
                || !w.bag.getItem(0).isEmpty()
                || w.job.getLong("PlanAfter")>w.now) return;
        w.job.putLong("PlanAfter",w.now+60);
        String best=null;
        double score=Double.POSITIVE_INFINITY;
        var target=ProductionChain.target(w);
        var offers=CrewBrain.offers(w);
        for (String key:FactoryFleet.machines(w.book)) {
            if (!ProductionChain.permitted(w,key)) continue;
            var mark=w.book.getCompound(key);
            var pos=BlockPos.of(mark.getLong("At"));
            if (!access(w,pos)) continue;
            var line=FactoryGT.line(w.level,pos,Direction.from3DDataValue(mark.getInt("Face")),target);
            var batch=line.batch();
            int output=stock(line,target);
            double effort=CrewBrain.route(w.hand,pos);
            if (output>0) effort-=5000+Math.min(output,ProductionChain.remaining(w))*20;
            else {
                if (!enabled(w.level,pos) || batch==null || line.input()==null || line.output()==null || line.busy()) continue;
                int runs=cycles(w,batch);
                long power=stored(w.level,pos);
                if (power<0 || !line.problem().isEmpty() && power>0) continue;
                if (key.equals(w.job.getString("Avoid")) && w.job.getLong("AvoidUntil")>w.now) effort+=50000;
                if (offers.stream().anyMatch(o->pos.closerToCenterThan(o.actor().position(),32)
                        && o.stock().getCount()>=batch.amount() && batch.input().test(o.stock().copyWithCount(batch.amount()))))
                    effort-=250;
                effort+=MethodTrial.benchCost(w,key,batch.id());
                effort+=runs*(batch.ticks()+batch.amount()*5.0)+cost(batch,runs)/1024.0;
                if (power<cost(batch,runs)) effort+=power<batch.voltage()?100000:1500;
            }
            if (effort<score) { score=effort; best=key; }
        }
        if (best!=null) {
            if (!best.equals(w.machineKey())) {
                w.job.remove("Inspecting");
                w.job.remove("Blackout");
            }
            w.job.putString("Mill",best);
        }
    }
}
