package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.IVoidable;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import static cn.minerealms.astracivilization.bandfolk.CrewOrders.stack;
import static cn.minerealms.astracivilization.bandfolk.FactoryLine.same;

/** A short-lived view of the attached GT parts. An adjacent, shared, unowned
 * by this controller, or unloaded bus never stands in for a signed part.
 * Wet recipes require independent, preloaded and individually signed tanks. */
final class FactoryMulti {
    final WorkableElectricMultiblockMachine machine;
    final IItemHandler input;
    private final IItemHandler output;
    private final ItemBusPartMachine inlet,outlet;
    private final ServerLevel level;
    private final String ports;
    final FactoryHatches tanks;

    private FactoryMulti(ServerLevel level,WorkableElectricMultiblockMachine machine,
                         ItemBusPartMachine inlet,ItemBusPartMachine outlet,String ports) {
        this.level=level;
        this.machine=machine;
        this.ports=ports;
        tanks=new FactoryHatches(level,machine);
        this.inlet=inlet;
        this.outlet=outlet;
        input=FactoryGT.port(level,inlet.getPos(),inlet.getFrontFacing());
        output=FactoryGT.port(level,outlet.getPos(),outlet.getFrontFacing());
    }

    static boolean register(ServerPlayer player,BlockPos at,UUID owner) {
        var line=open(player.serverLevel(),at,owner);
        if (line==null) return false;
        for (var part:line.machine.getParts())
            if (!(part instanceof MetaMachine machine) || !player.serverLevel().mayInteract(player,machine.getPos())) return false;
        return true;
    }

    private static boolean allowed(ServerLevel level,MetaMachine machine,UUID owner) {
        var at=machine.getPos();
        return level.hasChunkAt(at) && MetaMachine.getMachine(level,at)==machine
                && (machine.getOwnerUUID()==null || owner.equals(machine.getOwnerUUID()))
                && CrewSpace.mayUse(level,at,owner);
    }

    private static String binding(ServerLevel level,MetaMachine machine) {
        var at=machine.getPos();
        return at.asLong()+"/"+BuiltInRegistries.BLOCK.getKey(level.getBlockState(at).getBlock())+"/"+machine.getFrontFacing();
    }

    static FactoryMulti open(ServerLevel level,BlockPos at,UUID owner) {
        if (at==null || !level.hasChunkAt(at)
                || !(MetaMachine.getMachine(level,at) instanceof WorkableElectricMultiblockMachine multi)
                || !allowed(level,multi,owner) || !multi.isFormed() || multi.getEnergyContainer()==null
                || multi.getParts().size()>32 || multi.getVoidingMode()!=IVoidable.VoidingMode.VOID_NONE) return null;
        var parts=new TreeSet<String>();
        ItemBusPartMachine inlet=null,outlet=null;
        for (var part:multi.getParts()) {
            if (!(part instanceof MetaMachine attached) || !allowed(level,attached,owner)
                    || !part.hasController(at) || part.getControllers().size()!=1 || part.getControllers().first()!=multi
                    || !parts.add(binding(level,attached))) return null;
            if (part instanceof IMaintenanceMachine maintenance) {
                if (maintenance.hasMaintenanceProblems()) return null;
            } else if (part instanceof ItemBusPartMachine bus) {
                if (bus.getCircuitInventory()!=null && !bus.getCircuitInventory().isEmpty()) return null;
                if (bus.getInventory().getHandlerIO()==IO.IN && inlet==null) inlet=bus;
                else if (bus.getInventory().getHandlerIO()==IO.OUT && outlet==null) outlet=bus;
                else return null;
            } else if (part instanceof FluidHatchPartMachine hatch) {
                if (hatch.getCircuitInventory()!=null && !hatch.getCircuitInventory().isEmpty()) return null;
            } else if (!(part instanceof EnergyHatchPartMachine)) return null;
        }
        if (inlet==null || outlet==null) return null;
        var line=new FactoryMulti(level,multi,inlet,outlet,binding(level,multi)+"/"+parts);
        return line.input==null || line.output==null?null:line;
    }

    long energy() {return machine.getEnergyContainer().getEnergyStored();}
    boolean emptyOutput() {return outlet.getInventory().isEmpty();}

    List<FactoryGT.Formula> recipes(ItemStack target,Set<String> reasons) {
        return FactoryGT.orders(level,machine.getRecipeType(),machine.getOverclockVoltage(),
                outlet.getInventory().getSlots(),ItemStack.EMPTY,target,reasons,true,true).stream()
                .filter(r->!r.uncertain() && r.extras().isEmpty()).toList();
    }

    FactoryGuide.Station<com.gregtechceu.gtceu.api.recipe.GTRecipeType> station(String key,FactoryPower supply) {
        var issues=new LinkedHashMap<String,String>();
        var logic=machine.getRecipeLogic();
        if (!logic.isWorkingEnabled()) issues.put("Switch","工作开关已关闭");
        if (logic.isWaiting() || logic.isWorking() || logic.getProgress()>0 || !FactoryGT.receipt(level,machine.getPos()).isEmpty())
            issues.put("Busy","等待多方块原批结清");
        if (!inlet.getInventory().isEmpty()) issues.put("Feed","核查输入总线余料");
        if (!emptyOutput()) issues.put("Output","清空输出总线");
        return new FactoryGuide.Station<>(machine.getRecipeType(),key+" "+machine.getPos().toShortString(),
                machine.getOverclockVoltage(),energy(),0,ItemStack.EMPTY,issues,supply,
                item->net.neoforged.neoforge.items.ItemHandlerHelper.insertItemStacked(input,item,true).isEmpty());
    }

    String check(FactoryGT.Formula recipe) {
        var logic=machine.getRecipeLogic();
        var errors=new StringJoiner("、");
        if (!logic.isWorkingEnabled()) errors.add("手动停机");
        if (logic.isWaiting() || logic.isWorking() || logic.getProgress()>0 || !inlet.getInventory().isEmpty()
                || !FactoryGT.receipt(level,machine.getPos()).isEmpty()) errors.add("输入或控制器已有批次");
        if (!emptyOutput()) errors.add("清空输出总线");
        if (energy()<recipe.voltage()) errors.add("储能不足 "+energy()+"/"+recipe.voltage()+" EU");
        return errors.toString();
    }

    void quote(CompoundTag lot) {
        lot.putBoolean("Multi",true);
        lot.putString("Ports",ports);
    }

    private boolean matches(CompoundTag lot) {
        return lot.getBoolean("Multi") && lot.getLong("At")==machine.getPos().asLong() && ports.equals(lot.getString("Ports"))
                && !lot.contains("Roll") && !lot.contains("Blend") && !lot.contains("Inject") && !lot.contains("Reagent");
    }

    static boolean valid(ServerLevel level,BlockPos at,UUID owner,CompoundTag lot) {
        var line=open(level,at,owner);
        return line!=null && line.matches(lot);
    }

    private boolean reach(FactoryLine w,ItemBusPartMachine bus) {
        var at=bus.getPos();
        if (HandStorage.inReach(level,w.actor,at)) {
            w.actor.getNavigation().stop();
            return true;
        }
        String label="多方块"+(bus==inlet?"输入":"输出")+"总线 "+at.toShortString();
        if (w.actor.brain.walkToStorage(at,1.1)) w.why("前往"+label);
        else {
            w.blockedRoute=true;
            w.why(label+" 等待可见且够得着的落脚点，保留物资、不拆障碍");
        }
        return false;
    }

    static void process(FactoryLine w,CompoundTag lot) {
        var at=w.at(lot.getString("Key"));
        var line=open(w.l,at,w.team.commander);
        var goal=stack(w.l,lot,"Output");
        boolean paid=w.job.hasUUID("Ticket");
        if (line==null || !line.matches(lot) || goal.isEmpty() || w.job.hasUUID("BaseRule")) {
            if (!paid) w.stage("退库");
            w.why("多方块结构、总线、权限或维护状态已变，"+(paid?"保留在机批次":"持原料退库"));
            return;
        }
        if (paid) {
            line.collect(w,lot,goal);
            return;
        }
        if (!line.reach(w,line.inlet)) return;
        var recipe=line.recipes(goal,null).stream().filter(r->r.id().equals(lot.getString("Recipe"))
                && r.product().getCount()==goal.getCount() && r.ticks()==lot.getInt("BaseTime")
                && r.voltage()==lot.getLong("EU")).findFirst().orElse(null);
        String issue=recipe==null?"配方已变":line.check(recipe);
        if (!issue.isEmpty() || !FactoryPlan.matches(w,lot,recipe) || !FactoryPlan.fits(w,line.input,w.cargo())
                || !lot.getList("Hatches",10).equals(line.tanks.quote(recipe))) {
            w.stage("退库");
            w.why("多方块投料前复查未通过，"+(issue.isEmpty()?"核对预装介质、回收仓和总线过滤":issue));
            return;
        }
        String delay=FactoryAdvice.dispatch(w,false).waitFor(line.machine,recipe.voltage(),recipe.ticks());
        if (!delay.isEmpty()) {w.why(delay);return;}
        FactoryPlan.submit(w,lot,at,recipe,goal,line.energy(),line.input,null);
    }

    private boolean exact(ItemStack expected) {
        if (!inlet.getInventory().isEmpty()) return false;
        int count=0;
        var slots=outlet.getInventory();
        for (int i=0;i<slots.getSlots();i++) {
            var item=slots.getStackInSlot(i);
            if (item.isEmpty()) continue;
            if (!same(item,expected)) return false;
            count+=item.getCount();
        }
        return count==expected.getCount();
    }

    private static boolean recipeMatches(RecipeLogic logic,CompoundTag tag) {
        var recipe=logic.getLastOriginRecipe();
        if (recipe==null) recipe=logic.getLastRecipe();
        return recipe!=null && recipe.id!=null && tag.getString("Recipe").equals(recipe.id.toString());
    }

    static void cycle(RecipeLogic logic,WorkableElectricMultiblockMachine machine,boolean done) {
        if (!(machine.getLevel() instanceof ServerLevel level)) return;
        var tag=FactoryGT.receipt(level,machine.getPos());
        if (!tag.getBoolean("Multi") || !tag.hasUUID("Ticket") || !tag.hasUUID("Team")) return;
        var line=open(level,machine.getPos(),tag.getUUID("Team"));
        var expected=stack(level,tag,"Output");
        if (line==null || !line.matches(tag) || tag.getBoolean("Done") || tag.getBoolean("Mismatch")
                || expected.isEmpty() || done!=tag.getBoolean("Started")
                || !done && !recipeMatches(logic,tag) || !line.exact(done?expected:ItemStack.EMPTY)
                || !line.tanks.matches(tag.getList("Hatches",10),true,done))
            tag.putBoolean("Mismatch",true);
        else tag.putBoolean(done?"Done":"Started",true);
        FactoryGT.mark(level,machine.getPos(),tag);
    }

    private void collect(FactoryLine w,CompoundTag lot,ItemStack goal) {
        var at=machine.getPos();
        var tag=FactoryGT.receipt(level,at);
        var ticket=w.job.getUUID("Ticket");
        var expected=stack(level,tag,"Output");
        if (!tag.hasUUID("Ticket") || !ticket.equals(tag.getUUID("Ticket")) || !tag.hasUUID("Id")
                || !w.job.getUUID("Id").equals(tag.getUUID("Id")) || !tag.hasUUID("Team")
                || !w.team.commander.equals(tag.getUUID("Team")) || !matches(tag) || tag.getBoolean("Mismatch")
                || !tag.getString("Recipe").equals(lot.getString("Recipe")) || !same(expected,goal)
                || goal.getCount()!=expected.getCount() || !FactoryReconcile.paid(lot,tag) || lot.getBoolean("BalanceConflict")) {
            w.why("控制器原票、配方或物资不符，锁定原批");
            return;
        }
        var logic=machine.getRecipeLogic();
        long now=level.getGameTime();
        boolean done=tag.getBoolean("Done");
        if (!done) {
            FactoryOutlook.observe(lot,energy(),logic.getProgress(),logic.isWorkingEnabled(),logic.isWorking(),now);
            FactoryTrace.running(w.job,lot,ticket,now,energy(),logic.isWorkingEnabled(),logic.isWorking(),logic.getProgress(),
                    logic.isWaiting() && logic.getWaitingReason()!=null?logic.getWaitingReason().getString():"");
            FactoryTrace.recheckPower(w.job,lot,ticket,now,energy(),
                    ()->new FactoryPower(level,machine,w.team.commander,p->p.closerToCenterThan(w.actor.position(),48)
                            && CrewSpace.mayUse(level,p,w.team.commander)).apply(lot.getLong("EU")));
        }
        boolean started=done || logic.getDuration()>0 || logic.getProgress()>0;
        boolean balanced=done?exact(goal):emptyOutput() && (started?
                inlet.getInventory().isEmpty() && recipeMatches(logic,tag):FactoryYield.waitingInputs(level,tag,inlet.getInventory()));
        balanced&=tanks.matches(tag.getList("Hatches",10),started,done);
        var stall=w.job.getCompound("StalledLot");
        if (stall.hasUUID("Ticket") && ticket.equals(stall.getUUID("Ticket"))) {
            stall.putString("Balance","多方块实投 "+lot.getInt("Debited")+" 件，输入总线 "+inlet.getPos().toShortString()
                    +"，输出总线 "+outlet.getPos().toShortString()+"，"+(!balanced?"账物冲突":done?"完工待取":"原票待复工"));
            if (!balanced) stall.putBoolean("Conflict",true);
        }
        if (!balanced) {
            lot.putBoolean("BalanceConflict",true);
            w.why("总线实物、进出液余量或在制配方变化，锁定原批");
            return;
        }
        if (!done || logic.isWaiting() || logic.isWorking() || logic.getProgress()>0) {
            w.why("已投料，等待多方块实际完工。"+lot.getString("Flow"));
            return;
        }
        if (!reach(w,outlet)) return;
        for (int i=0;i<output.getSlots();i++) {
            var offer=output.extractItem(i,goal.getCount(),true);
            if (!same(offer,goal) || offer.getCount()!=goal.getCount()) continue;
            var actual=output.extractItem(i,goal.getCount(),false);
            if (!actual.isEmpty()) {
                var bag=w.cargo();
                var shipment=FactoryLine.row(level,"仓库",actual);
                shipment.putLong("Taken",now);
                bag.add(shipment);
                w.pack(bag);
            }
            if (!same(actual,goal) || actual.getCount()!=goal.getCount() || !emptyOutput()) {
                lot.putBoolean("BalanceConflict",true);
                w.why("总线取货数量变化，保留实物待复核");
                return;
            }
            FactoryGT.mark(level,at,new CompoundTag());
            FactoryTrace.received(w.job,lot,ticket,actual.getCount(),now);
            FactoryDelays.finish(w.team.workOrder,level.dimension().location().toString(),lot,ticket,now);
            w.job.remove("Ticket");
            w.job.putInt("Cycles",w.job.getInt("Cycles")+1);
            FactoryOutlook.close(w.job,lot,actual.getCount());
            w.stage(same(w.goal,actual)?"交货":"归库");
            return;
        }
        w.why("输出总线无法提取足量实物，请核对过滤和朝向");
    }
}
