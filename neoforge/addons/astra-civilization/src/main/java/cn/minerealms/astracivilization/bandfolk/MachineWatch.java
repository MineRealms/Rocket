package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.capability.recipe.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.*;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.kind.GTRecipe;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;

/** Witnesses real GT cycles. Never inserts, extracts, changes a switch or
 * claims that similar material arriving by pipe is physically the same batch. */
final class MachineWatch {
    private static final String KEY="Inspection";
    private static final String HELP="巡检 添加、开始、进度、停止、清空。按加工顺序登记，最多八站，只核实实机，不改动设备。";
    private MachineWatch() {}
    private record Goods(Object kind,long amount) {}
    private record Before(String recipe,List<Goods> contents,List<Object> outputs) {}
    private record Listener(UUID team,UUID hand,UUID run,int step,long until,Before before) {}
    // Short-lived listeners contain no level, block entity or machine reference.
    private static final Map<ServerLevel,Map<Long,Listener>> WATCHERS=new WeakHashMap<>();

    private static String block(ServerLevel l,BlockPos pos) {
        return BuiltInRegistries.BLOCK.getKey(l.getBlockState(pos).getBlock()).toString();
    }

    private static MetaMachine machine(ServerLevel l,BlockPos at,UUID owner) {
        if (!l.hasChunkAt(at)) return null;
        var m=MetaMachine.getMachine(l,at);
        if (!(m instanceof IRecipeLogicMachine) || m.getOwnerUUID()!=null && !owner.equals(m.getOwnerUUID())) return null;
        return m;
    }

    static String command(ServerPlayer p,BandData.Band b,String[] words) {
        if (words.length!=2 || !b.canManage(p.getUUID())) return HELP;
        var route=b.workOrder.getCompound(KEY);
        var l=p.serverLevel();
        if ("进度".equals(words[1])) return report(route);
        if ("停止".equals(words[1])) {
            route.remove("Active");
            BandData.get(l).setDirty();
            return "巡检结束，已保存本轮记录";
        }
        if (route.getBoolean("Active")) return "正在巡检，变更路线前请先停止";
        if ("清空".equals(words[1])) {
            b.workOrder.remove(KEY);
            BandData.get(l).setDirty();
            return "已清空巡检路线";
        }
        if ("开始".equals(words[1])) return start(l,b,p.getUUID());
        if (!"添加".equals(words[1])) return HELP;
        if (!(p.pick(6,1,false) instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK
                || !l.mayInteract(p,hit.getBlockPos())) return "请对准有权操作的机器或多方块控制器";
        return add(l,b,p.getUUID(),hit.getBlockPos());
    }

    static String add(ServerLevel l,BandData.Band b,UUID issuer,BlockPos at) {
        var route=b.workOrder.getCompound(KEY);
        var rows=route.getList("Sites",10);
        String world=l.dimension().location().toString();
        if (!b.canManage(issuer) || route.getBoolean("Active") || machine(l,at,b.commander)==null
                || !rows.isEmpty() && !world.equals(route.getString("World"))) return "请登记本维度已获准的 GT 设备";
        if (rows.size()>=8) return "最多八站";
        for (var raw:rows) if (((CompoundTag)raw).getLong("At")==at.asLong()) return "该工位已登记";
        var mark=new CompoundTag();
        mark.putLong("At",at.asLong());
        mark.putUUID("Issuer",issuer);
        mark.putString("Block",block(l,at));
        rows.add(mark);
        route.put("Sites",rows);
        route.putString("World",world);
        b.workOrder.put(KEY,route);
        BandData.get(l).setDirty();
        return "只读巡检站 "+rows.size()+" "+at.toShortString();
    }

    static String start(ServerLevel l,BandData.Band b,UUID issuer) {
        var book=b.workOrder;
        var route=book.getCompound(KEY);
        if (!b.canManage(issuer) || route.getBoolean("Active") || route.getList("Sites",10).isEmpty()
                || !l.dimension().location().toString().equals(route.getString("World"))) return HELP;
        if (book.getCompound("Job").getBoolean("Active") || book.contains("Supply")) return "请先结清生产工单并撤销常备";
        if (!book.hasUUID("First") || !b.hands.containsKey(book.getUUID("First"))
                || b.effectiveOrder(book.getUUID("First"))!=BandData.Order.WORK) return "请登记工作中的主办";
        route.putBoolean("Active",true);
        route.putUUID("Worker",book.getUUID("First"));
        route.putUUID("Run",UUID.randomUUID());
        route.putUUID("Issuer",issuer);
        route.putInt("Step",0);
        route.put("Signed",new ListTag());
        route.putString("State","等待主办到场");
        route.remove("Read");
        route.remove("PlantChecks");
        route.remove("Rejected");
        route.remove("Next");
        BandData.get(l).setDirty();
        return report(route);
    }

    static String report(CompoundTag route) {
        if (route.isEmpty()) return HELP;
        var text=new StringJoiner("\n");
        text.add("只读巡检 "+route.getInt("Step")+"/"+route.getList("Sites",10).size()+" "+route.getString("State"));
        if (route.contains("PlantChecks")) text.add(FactoryScenario.report(route));
        for (var raw:route.getList("Signed",10)) text.add(((CompoundTag)raw).getString("Text"));
        return text.toString();
    }

    private static boolean authorized(ServerLevel l,BandData.Band b,HandEntity h,CompoundTag r) {
        return r.getBoolean("Active") && r.hasUUID("Issuer") && b.canManage(r.getUUID("Issuer"))
                && r.hasUUID("Worker") && h.getUUID().equals(r.getUUID("Worker"))
                && b.hands.containsKey(h.getUUID()) && b.commander.equals(h.commander())
                && b.effectiveOrder(h.getUUID())==BandData.Order.WORK && FactoryLine.fit(h)
                && !b.workOrder.getBoolean("Paused") && !b.workOrder.getCompound("Job").getBoolean("Active")
                && l.dimension().location().toString().equals(r.getString("World"));
    }

    private static MetaMachine visit(ServerLevel l,BandData.Band b,CompoundTag mark,BlockPos pos) {
        if (!mark.hasUUID("Issuer") || !b.canManage(mark.getUUID("Issuer")) || !mark.contains("At")
                || mark.getLong("At")!=pos.asLong() || !l.hasChunkAt(pos) || !mark.getString("Block").equals(block(l,pos))) return null;
        return machine(l,pos,b.commander);
    }

    // No force-loading or pattern rebuild. Read GT's own last result under
    // its pattern lock, then validate the attached parts before reading them.
    private static String structure(ServerLevel l,MetaMachine m,UUID owner) {
        if (!(m instanceof MultiblockControllerMachine controller)) return "";
        if (!controller.isFormed()) {
            String note="多方块未成型，等待玩家修复";
            var lock=controller.getPatternLock();
            if (!lock.tryLock()) return note;
            try {
                var state=controller.getMultiblockState();
                if (state!=null && state.error!=null) {
                    if (state.error==com.gregtechceu.gtceu.api.multiblock.MultiblockState.UNLOAD_ERROR)
                        return "多方块未成型，等待相邻区块加载";
                    if (state.error!=com.gregtechceu.gtceu.api.multiblock.MultiblockState.UNINIT_ERROR && state.getPos()!=null)
                        return note+"，GT 最近检查位置 "+state.getPos().toShortString();
                }
            } finally {lock.unlock();}
            return note;
        }
        for (var part:controller.getParts()) {
            if (!(part instanceof MetaMachine attached) || !part.hasController(controller.getPos())
                    || !l.hasChunkAt(attached.getPos()) || MetaMachine.getMachine(l,attached.getPos())!=attached
                    || attached.getOwnerUUID()!=null && !owner.equals(attached.getOwnerUUID()))
                return "关联仓口离线、未授权或结构已改变";
            if (part instanceof com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine maintenance
                    && maintenance.hasMaintenanceProblems()) return "维护仓 "+attached.getPos().toShortString()+" 需检修";
        }
        return "";
    }

    // Standing flush against a controller can put the casing above it
    // between the inspector's eyes and the input face. A path to the solid
    // controller with radius one would then report "arrived" forever.
    private static boolean approach(ServerLevel l,HandEntity h,MetaMachine m) {
        var at=m.getPos();
        var front=m.getFrontFacing();
        if (!(m instanceof MultiblockControllerMachine) || front==null || front.getAxis().isVertical()
                || !at.closerToCenterThan(h.position(),12)) return h.walkTo(at,1.08);
        var nav=h.getNavigation();
        if (!nav.isDone()) return true;
        for (int offset:new int[]{0,-1,1}) {
            var stand=at.relative(front,2).relative(front.getClockWise(),offset);
            if (!l.hasChunkAt(stand) || !l.hasChunkAt(stand.relative(front.getOpposite()))
                    || !l.getBlockState(stand.below()).isFaceSturdy(l,stand.below(),net.minecraft.core.Direction.UP)
                    || !l.noCollision(h,h.getBoundingBox().move(net.minecraft.world.phys.Vec3.atBottomCenterOf(stand).subtract(h.position()))))
                continue;
            var path=nav.createPath(stand,0);
            if (path!=null && path.canReach() && nav.moveTo(path,1.08)) return true;
        }
        return h.walkTo(at,1.08);
    }

    static boolean tick(ServerLevel l,HandEntity h,BandData.Band b) {
        var r=b.workOrder.getCompound(KEY);
        if (!authorized(l,b,h,r)) return false;
        long now=l.getGameTime();
        if (r.getLong("Next")>now) return true;
        r.putLong("Next",now+10);
        var mark=r.getList("Sites",10).getCompound(r.getInt("Step"));
        var at=BlockPos.of(mark.getLong("At"));
        var m=visit(l,b,mark,at);
        if (m==null) {
            r.remove("Read");
            r.putString("State","授权失效、设备变更或区块未加载 "+at.toShortString());
            return true;
        }
        if (!HandStorage.inReach(l,h,at)) {
            r.remove("Read");
            r.putString("State",(approach(l,h,m)?"前往 ":"未找到安全通路，不拆障碍 ")+at.toShortString());
            return true;
        }
        h.getNavigation().stop();
        BandData.get(l).setDirty();
        String prefix=at.toShortString()+" ";
        String obstruction=structure(l,m,b.commander);
        FactoryScenario.inspect(r,at.asLong(),"结构与仓口",obstruction,now);
        if (!obstruction.isEmpty()) {
            r.putString("State",prefix+obstruction);
            r.remove("Read");
            return true;
        }
        var logic=((IRecipeLogicMachine)m).getRecipeLogic();
        var recipe=logic.getLastRecipe();
        long power=m instanceof SimpleTieredMachine single?single.energyContainer.getEnergyStored()
                :m instanceof WorkableElectricMultiblockMachine multi && multi.getEnergyContainer()!=null
                ?multi.getEnergyContainer().getEnergyStored():-1;
        var read=r.getCompound("Read");
        long needed=recipe==null?0:recipe.getInputEUt().getTotalEU();
        read.putLong("EU",needed);
        FactoryScenario.inspect(r,at.asLong(),"开关",logic.isWorkingEnabled()?"":"设备已关闭",now);
        if (power>=0 && needed>0) FactoryScenario.inspect(r,at.asLong(),"启动 "+needed+" EU",
                power<needed && !logic.isWorking()?"储能不足 "+power+" EU":"",now);
        FactoryOutlook.observe(read,power,logic.getProgress(),logic.isWorkingEnabled(),logic.isWorking(),now);
        r.put("Read",read);
        String why=logic.getWaitingReason()==null?"":logic.getWaitingReason().getString();
        String detail=!logic.isWorkingEnabled()?"手动停机":logic.isWaiting()?"等待 "+why:
                logic.isWorking()?"运行中":"空闲，等待实际加工";
        if (power>=0) detail+=" 储能 "+power+" EU"+(power<read.getLong("EU")?"（低于当前工序所需）":"");
        r.putString("State",prefix+detail+" "+logic.getProgress()+"/"+logic.getDuration()+" "+read.getString("Flow")
                +(r.contains("Rejected")?" 上次未签收 "+r.getString("Rejected"):""));
        var map=WATCHERS.computeIfAbsent(l,k->new HashMap<>());
        if (map.size()>=64) map.values().removeIf(v->v.until<now);
        var old=map.get(at.asLong());
        if (old!=null && old.until>=now && !old.run.equals(r.getUUID("Run"))) {
            r.remove("Read");
            r.putString("State",prefix+"已有另一班组现场签收");
            return true;
        }
        map.put(at.asLong(),new Listener(b.commander,h.getUUID(),r.getUUID("Run"),r.getInt("Step"),now+40,null));
        return true;
    }

    private static boolean same(Object a,Object b) {
        return a instanceof ItemStack x && b instanceof ItemStack y && FactoryLine.same(x,y)
                || a instanceof FluidStack f && b instanceof FluidStack g && !f.isEmpty() && !g.isEmpty()
                && FluidStack.isSameFluidSameComponents(f,g);
    }

    private static List<Goods> read(IRecipeLogicMachine m) {
        var totals=new ArrayList<Goods>();
        int slots=0;
        for (var cap:List.of(ItemRecipeCapability.CAP,FluidRecipeCapability.CAP)) {
            for (var port:m.getCapabilitiesFlat(IO.OUT,cap)) for (var value:port.getContents()) {
                if (++slots>512) return null;
                Object kind;
                int count;
                if (value instanceof ItemStack item && !item.isEmpty()) {
                    kind=item.copyWithCount(1);count=item.getCount();
                } else if (value instanceof FluidStack fluid && !fluid.isEmpty()) {
                    kind=fluid.copyWithAmount(1);count=fluid.getAmount();
                } else continue;
                int index=0;
                while (index<totals.size() && !same(kind,totals.get(index).kind)) index++;
                if (index==totals.size()) totals.add(new Goods(kind,count));
                else totals.set(index,new Goods(kind,totals.get(index).amount+count));
            }
        }
        return totals;
    }

    private static long count(List<Goods> bag,Object kind) {
        for (var entry:bag) if (same(entry.kind,kind)) return entry.amount;
        return 0;
    }

    private static boolean matches(Object target,Object item) {
        if (target instanceof ItemStack a && item instanceof SizedIngredient b) return b.ingredient().test(a);
        if (target instanceof FluidStack f && item instanceof SizedFluidIngredient g) return g.test(f.copyWithAmount(g.amount()));
        return false;
    }

    private static boolean linked(ServerLevel l,CompoundTag r,GTRecipe recipe) {
        if (r.getInt("Step")==0) return true;
        var signature=r.getList("Signed",10).getCompound(r.getInt("Step")-1);
        for (var raw:signature.getList("Products",10)) {
            var row=(CompoundTag)raw;
            Object sample=row.contains("Fluid")?FluidStack.parseOptional(l.registryAccess(),row.getCompound("Fluid"))
                    :CrewOrders.stack(l,row,"Item");
            for (var cap:List.of(ItemRecipeCapability.CAP,FluidRecipeCapability.CAP))
                for (var input:recipe.getInputContents(cap))
                    if (input.chance>0 && matches(sample,input.content)) return true;
        }
        return false;
    }

    static void observe(RecipeLogic logic,boolean done) {
        if (WATCHERS.isEmpty() || !(logic.machine instanceof MetaMachine m) || !(m.getLevel() instanceof ServerLevel l)) return;
        var map=WATCHERS.get(l);
        if (map==null) return;
        var pos=m.getPos();
        var lease=map.get(pos.asLong());
        if (lease==null || lease.until<l.getGameTime()) return;
        var b=BandData.get(l).owned(lease.team);
        if (b==null || !(l.getEntity(lease.hand) instanceof HandEntity h)) return;
        var r=b.workOrder.getCompound(KEY);
        if (!authorized(l,b,h,r) || !r.hasUUID("Run") || !lease.run.equals(r.getUUID("Run"))
                || r.getInt("Step")!=lease.step
                || visit(l,b,r.getList("Sites",10).getCompound(lease.step),pos)!=m || !structure(l,m,b.commander).isEmpty()) return;
        // A fresh reading was not a guarantee of sight at completion.
        // Never backfill a missing callback from a later, idle output slot.
        if (!HandStorage.inReach(l,h,pos)) {
            map.remove(pos.asLong());
            r.remove("Read");
            r.putString("Rejected","现场观察中断，复查站位和视线，等待下一次完整加工");
            return;
        }
        var contents=read(logic.machine);
        if (contents==null) {r.putString("Rejected","输出超过巡检上限");return;}
        if (!done) {
            map.remove(pos.asLong());
            var recipe=logic.getLastRecipe();
            if (recipe==null || recipe.id==null || !linked(l,r,recipe)) {
                r.putString("Rejected","配方未使用上游产物规格");
                return;
            }
            var outputs=new ArrayList<Object>();
            for (var cap:List.of(ItemRecipeCapability.CAP,FluidRecipeCapability.CAP))
                for (var out:recipe.getOutputContents(cap)) if (out.chance>0) outputs.add(out.content);
            map.put(pos.asLong(),new Listener(lease.team,lease.hand,lease.run,lease.step,lease.until,
                    new Before(recipe.id.toString(),contents,outputs)));
            return;
        }
        map.remove(pos.asLong());
        if (lease.before==null) return;
        var text=new StringJoiner("、");
        var products=new ListTag();
        for (var entry:contents) {
            long added=entry.amount-count(lease.before.contents,entry.kind);
            if (added<=0 || lease.before.outputs.stream().noneMatch(i->matches(entry.kind,i))) continue;
            var row=new CompoundTag();
            row.putLong("Amount",added);
            if (entry.kind instanceof ItemStack item) {
                row.put("Item",item.save(l.registryAccess()));
                text.add(item.getHoverName().getString()+" ×"+added);
            } else if (entry.kind instanceof FluidStack fluid) {
                row.put("Fluid",fluid.save(l.registryAccess()));
                text.add(fluid.getHoverName().getString()+" "+added+" mB");
            }
            products.add(row);
            if (products.size()>=16) break;
        }
        if (products.isEmpty()) {r.putString("Rejected","未观测到配方产物净增，核对输出口、概率与自动抽取");return;}
        var signature=new CompoundTag();
        signature.put("Products",products);
        signature.putLong("At",pos.asLong());
        signature.putLong("Time",l.getGameTime());
        signature.putString("Recipe",lease.before.recipe);
        signature.putString("Text",pos.toShortString()+" "+lease.before.recipe+" 实收 "+text);
        r.getList("Signed",10).add(signature);
        r.putInt("Step",lease.step+1);
        r.remove("Read");
        r.remove("Rejected");
        if (r.getInt("Step")==r.getList("Sites",10).size()) {
            r.remove("Active");
            r.putString("State","已核对各站产物和相邻配方规格，未追溯管道内的同批来源");
        } else r.putString("State","本机已核对，前往下一站");
        BandData.get(l).setDirty();
    }
}
