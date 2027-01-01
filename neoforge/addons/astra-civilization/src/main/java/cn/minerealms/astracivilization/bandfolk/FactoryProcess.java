package cn.minerealms.astracivilization.bandfolk;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/** Saved cursor for the existing crew order. The worker carries all physical goods, never the plan. */
final class FactoryProcess {
    private static final List<String> SOURCES=List.of("原料箱","仓库","仓库2","仓库3");
    private FactoryProcess() {}

    // Server thread only. Share the planning budget across dimensions. A deferred
    // visit retains its survey, never a claim to any of the stock it observed.
    private static final java.util.Map<net.minecraft.server.MinecraftServer, Window> WINDOWS = new java.util.WeakHashMap<>();
    static final class Window extends FactoryOutlook.Window {}

    static void tick(CrewOrder w) {
        var job=w.job;
        if (w.book.contains("输入箱") || w.book.contains("输出箱")) { w.pause("联产需要直接接入机器"); return; }
        if (!job.contains("Industrial")) {
            job.putBoolean("Process",true);
            if (job.getInt("Batches")<=0) job.putInt("Batches",16);
            if (job.getInt("Cycles")>=job.getInt("Batches")) {
                w.stage("清点");
                w.pause("联产已达批次上限。核对库存后可用 /ia crew 批次上限 新总数");
                w.hand.jobs.dispatchAfter=w.now+100;
                return;
            }
            for (int i=0;i<=7;i++) if (!w.bag.getItem(i).isEmpty()) { w.pause("有未交接的货物"); return; }
            job.put("Industrial",new CompoundTag());
            w.stage("联产清查");
        }
        var state=job.getCompound("Industrial");
        if (!state.contains("Lot")) { survey(w,state); return; }
        var lot=state.getCompound("Lot");
        if (lot.contains("Buy")) { FactoryOffice.buy(w,lot); return; }
        if (state.getBoolean("Return")) { unload(w,lot,true); return; }
        if (lot.getBoolean("Direct")) {
            if (!lot.getBoolean("Picked") && !load(w,state,lot)) return;
            lot.putBoolean("Picked",true);
            unload(w,lot,false);
            return;
        }
        var p=IndustryPort.open(w,lot.getString("Key"));
        if (p!=null && !lot.getBoolean("Checked") && (!lot.hasUUID("Ticket") || !CycleReceipt.read(p).getBoolean("Done")))
            FactoryGT.probe(job,p,w.now);
        if (p!=null && p.error.isEmpty() && p.matches(lot) && lot.hasUUID("Ticket"))
            PowerInquiry.inspect(w,p.at,p.energy,lot.getLong("EU"));
        if (p==null || !p.error.isEmpty() || !p.matches(lot)) {
            if (p!=null && p.error.isEmpty() && lot.contains("QuotedFixture")
                    && FactoryRedirect.tryMove(w,lot,p,"原机电路或固定催化剂变化")) return;
            MethodTrial.result(w,lot,p==null?TeachingEvidence.Cause.ACCESS:TeachingEvidence.Cause.EQUIPMENT);
            issue(w,state,lot,p==null?"机器未加载或未授权":p.error.isEmpty()?"结构、仓口或电路已变更":p.error);
            return;
        }
        if (lot.hasUUID("Ticket")) {
            var receipt=CycleReceipt.read(p);
            if (!receipt.getBoolean("Done") && (p.energy<lot.getLong("EU") || !p.machine.getRecipeLogic().isWorkingEnabled()))
                lot.putBoolean("Interrupted",true);
            if (job.contains("Trial")) {
                boolean wait=!receipt.getBoolean("Done") && p.energy<lot.getLong("EU");
                PlantDiagnosis.observe(w,"Power",wait?"在机电源不足 "+p.at.toShortString():"");
                PlantDiagnosis.observe(w,"Switch",!p.machine.getRecipeLogic().isWorkingEnabled()?"设备已关闭，保留在机物料":"");
            }
            if (!CycleReceipt.owns(lot,receipt) || receipt.getBoolean("Mismatch")
                    || !receipt.getString("Recipe").equals(lot.getString("Recipe"))) {
                MethodTrial.result(w,lot,CycleReceipt.owns(lot,receipt) && receipt.getBoolean("Mismatch")
                        && lot.getBoolean("Sent") && receipt.contains("ActualRecipe")
                        ?TeachingEvidence.Cause.METHOD:TeachingEvidence.Cause.UNKNOWN);
                w.pause("批次或实际配方不符，已锁定余料，请检查 "+p.at.toShortString()); return;
            }
            if (receipt.getBoolean("Done")) {
                if (!lot.getBoolean("Checked") && !account(w,lot,p,receipt)) return;
                collect(w,lot,p);
                return;
            }
            if (lot.getBoolean("Sent")) {
                var logic=p.machine.getRecipeLogic();
                FactoryOutlook.observe(lot,p.energy,logic.getProgress(),logic.isWorkingEnabled(),logic.isWorking(),w.now);
                FactoryTrace.running(job,lot,lot.getUUID("Ticket"),w.now,p.energy,logic.isWorkingEnabled(),logic.isWorking(),
                        logic.getProgress(),logic.isWaiting() && logic.getWaitingReason()!=null?logic.getWaitingReason().getString():"");
                if (job.contains("StalledLot") && p.machine instanceof com.gregtechceu.gtceu.api.machine.MetaMachine mill)
                    FactoryTrace.recheckPower(job,lot,lot.getUUID("Ticket"),w.now,p.energy,
                            ()->new FactoryPower(w.level,mill,w.band.commander,at->at.closerToCenterThan(w.hand.position(),48)
                                    && CrewSpace.mayUse(w.level,at,w.band.commander)).apply(0));
                if (!account(w,lot,p,receipt)) return;
                var message=FactoryGT.report(w.level,p.at);
                if (!message.isEmpty() && w.now-lot.getLong("Started")>40) w.pause(message+" "+p.at.toShortString());
                else w.actor.putString("Message",p.key+" 已投料，等待实际完工");
                return;
            }
        } else {
            String hold=StationWatch.pause(w.band.workOrder,w.level,w.level.getGameTime());
            if (!hold.isEmpty()) { w.pause(hold+"；本批未投料"); return; }
            var reason=p.blocked();
            if (!reason.isEmpty() || p.energy<FactoryOffice.minimum(w,p,lot.getLong("EU")) || !CycleReceipt.read(p).isEmpty()) {
                if (FactoryRedirect.tryMove(w,lot,p,!reason.isEmpty()?reason:
                        p.energy<FactoryOffice.minimum(w,p,lot.getLong("EU"))?"启动储能不足":"已有其他批次")) return;
                MethodTrial.result(w,lot,p.energy<lot.getLong("EU")?TeachingEvidence.Cause.POWER:TeachingEvidence.Cause.EQUIPMENT);
                issue(w,state,lot,reason.isEmpty()?"电源或占用情况变动":reason);
                return;
            }
            if (!LessonReturns.ready(w,p,lot)) {
                issue(w,state,lot,"示范凭据、授权或配方变化，请复核原机和退库要求");
                return;
            }
            if (job.contains("Trial")?!CommissionGT.buffers(w,lot,p):!PlantDiagnosis.sideRoom(w,lot)) return;
            if (!load(w,state,lot)) return;
        }
        submit(w,state,lot,p);
    }

    private static final class Tally {
        final ItemStack sample;
        int count;
        Tally(ItemStack sample) {this.sample=sample;}
    }

    private static boolean observed(CrewOrder w,String key,ListTag seen) {
        var site=w.book.getCompound(key);
        for (var tag:seen) {
            String source=((CompoundTag)tag).getString("From");
            if (CrewOrder.sameSite(site,w.book.getCompound(source))) return true;
        }
        return false;
    }

    // Scan each authorised container once. Preserve exact metadata and the
    // original slot order, including items with different capabilities.
    static void observe(CrewOrder w,net.minecraft.world.Container box,String key,ListTag seen) {
        if (observed(w,key,seen)) return;
        var index=new java.util.IdentityHashMap<net.minecraft.world.item.Item,java.util.List<Tally>>();
        var order=new java.util.ArrayList<Tally>();
        for (int i=0;i<box.getContainerSize();i++) {
            var item=box.getItem(i);
            if (item.isEmpty()) continue;
            var group=index.computeIfAbsent(item.getItem(),unused->new java.util.ArrayList<>());
            Tally found=null;
            for (var tally:group) if (CrewOrder.same(item,tally.sample)) {found=tally; break;}
            if (found==null) {
                found=new Tally(item);
                group.add(found);
                order.add(found);
            }
            found.count+=item.getCount();
        }
        for (var tally:order) {
            var item=tally.sample;
            if (key.equals(Workshop.BOX) && !w.job.getBoolean("Adaptive") && Demand.allowance(w,false,item)==null) continue;
            int free=tally.count-w.reserve(key,item);
            if (free<=0) continue;
            var row=NeoCivilCompat.save(item.copyWithCount(1));
            row.putString("From",key);
            row.putInt("Qty",free);
            seen.add(row);
        }
    }

    // "现货" already visited these stores on foot. Reuse just that sweep for the
    // immediately following quote. load() still revisits and checks every withdrawal.
    static void quoteStock(CrewOrder w,String key,net.minecraft.world.Container box) {
        if (!ProductionChain.permitted(w,key)) return;
        var survey=w.job.getCompound("StockSurvey");
        var quote=new CompoundTag();
        var rows=new ListTag();
        observe(w,box,key,rows);
        quote.put("Rows",rows);
        quote.put("Site",w.book.getCompound(key).copy());
        quote.putLong("Tick",w.now);
        survey.put(key,quote);
        w.job.put("StockSurvey",survey);
    }

    private static boolean reuseStock(CrewOrder w,String key,ListTag seen) {
        var survey=w.job.getCompound("StockSurvey");
        if (!survey.contains(key)) return false;
        var quote=survey.getCompound(key);
        survey.remove(key);
        var at=w.site(key);
        long age=w.now-quote.getLong("Tick");
        if (age<0 || age>200 || !quote.getCompound("Site").equals(w.book.getCompound(key))
                || at==null || !w.level.hasChunkAt(at) || !CrewSpace.mayUse(w.level,at,w.band.commander)
                || !DockPermit.valid(w.level,at,w.band) || !HandStorage.unlocks(w.level,at,w.hand)) return false;
        if (!observed(w,key,seen)) seen.addAll(quote.getList("Rows",10));
        return true;
    }

    private static void survey(CrewOrder w,CompoundTag state) {
        String hold=StationWatch.pause(w.band.workOrder,w.level,w.level.getGameTime());
        if (!hold.isEmpty()) { w.pause(hold); return; }
        if (w.job.contains("Trial") && !PlantDiagnosis.ready(w,state)) return;
        var seen=state.getList("Seen",10);
        boolean market=(w.job.getBoolean("Adaptive") || w.job.hasUUID("Rule") && w.book.contains("Prices")) && w.book.contains(Workshop.BOX);
        for (int index=state.getInt("Next");index<SOURCES.size()+(market?1:0);index++) {
            var key=index==SOURCES.size()?Workshop.BOX:SOURCES.get(index);
            if (!ProductionChain.permitted(w,key)) continue;
            var at=w.site(key);
            if (at==null) continue;
            if (WorkFault.waiting(w.job,w.level,FactoryReview.SCAN,at)) {
                if (key.equals(Workshop.BOX)) state.putBoolean("BenchUnavailable",true);
                FactoryReview.skip(w,state,index,key,at,"等待复查");
                return;
            }
            if (reuseStock(w,key,seen)) {
                WorkFault.clear(w.job,w.level,FactoryReview.SCAN,at);
                state.put("Seen",seen);
                state.putInt("Next",index+1);
                continue;
            }
            var box=w.box(key);
            if (box==null) {
                // Still walking is not a failed visit. Only a known blocked path or
                // a failed interaction can advance the survey to the next warehouse.
                var why=!w.level.hasChunkAt(at)?WorkFault.Cause.UNLOADED:w.blockedRoute?WorkFault.Cause.ROUTE:
                        HandStorage.inReach(w.level,w.hand,at)?WorkFault.Cause.ACCESS:null;
                if (why!=null) {
                    if (key.equals(Workshop.BOX)) state.putBoolean("BenchUnavailable",true);
                    WorkFault.record(w.job,w.level,FactoryReview.SCAN,at,why);
                    FactoryReview.skip(w,state,index,key,at,why==WorkFault.Cause.ACCESS?"容器不可用":why.label);
                }
                return;
            }
            WorkFault.clear(w.job,w.level,FactoryReview.SCAN,at);
            observe(w,box,key,seen);
            state.put("Seen",seen);
            state.putInt("Next",index+1);
            return;
        }
        w.job.remove("StockSurvey");
        var server=w.level.getServer();
        if (!WINDOWS.computeIfAbsent(server,ignored->new Window()).admit(server.getTickCount(),System.nanoTime())) {
            w.hand.jobs.dispatchAfter=w.now+1+Math.floorMod(w.hand.getUUID().hashCode(),4);
            return;
        }
        var plan=w.job.contains("Trial")?CommissionGT.plan(w,seen):new ProcessPlanner(w,seen).choose();
        state.remove("Next");
        state.remove("Seen");
        if (plan==null || plan.lot().hasUUID("RestockRule")) {
            if (plan!=null) SupplyAlternatives.activate(w,plan);
            w.job.remove("Industrial");
            w.job.putString("Stage",w.job.contains("Trial")?"看机":"清点");
            if (w.job.hasUUID("Rule")) FactoryOffice.defer(w);
            return;
        }
        var lot=plan.lot();
        if (lot.contains("BenchItem")) {
            w.job.remove("LastLesson");
            AdaptiveMethods.start(w,lot,plan.steps());
            return;
        }
        if (w.job.getBoolean("Adaptive")) TaskTrace.record(w,"采用",plan.steps());
        MethodTrial.start(w,lot);
        w.job.remove("LastLesson");
        state.put("Lot",lot);
        FactoryTrace.resumed(w.job,lot,w.now);
        w.job.putInt("MaxDepth",Math.max(w.job.getInt("MaxDepth"),lot.getInt("Depth")));
        if (!lot.getBoolean("Direct") && !lot.contains("Buy")) ProcessPlanner.inspect(w,lot.getString("Key"),lot.contains("ReserveEU")?lot.getLong("ReserveEU"):lot.getLong("EU")*20);
        w.job.putString("Plan",plan.steps());
        w.stage("联产备料");
    }

    private static void issue(CrewOrder w,CompoundTag state,CompoundTag lot,String reason) {
        w.job.putString("Reason","联产 → "+lot.getString("Key")+" → "+reason+(lot.hasUUID("Ticket")?" → 保留在机批次":" → 退料改选"));
        if (!lot.hasUUID("Ticket")) {
            if (lot.contains("Recipe") && !reason.equals("机器未加载或未授权")
                    && w.level.hasChunkAt(net.minecraft.core.BlockPos.of(lot.getLong("At"))))
                {
                    FactoryReview.review(w.band.workOrder,lot,w.now,false);
                    MethodTrial.result(w,lot,TeachingEvidence.Cause.UNKNOWN);
                }
            state.remove("Help");
            state.putBoolean("Return",true);
            w.stage("联产退料");
        }
        w.pause(reason+" "+net.minecraft.core.BlockPos.of(lot.getLong("At")).toShortString()
                +(lot.hasUUID("Ticket")?" 已投物料，不会重复投料":" 退料重排"));
    }

    private static boolean load(CrewOrder w,CompoundTag state,CompoundTag lot) {
        var rows=lot.getList("Rows",10);
        for (int i=0;i<rows.size();i++) {
            var row=rows.getCompound(i);
            var from=row.getString("From");
            var held=w.bag.getItem(i+1);
            var sample=NeoCivilCompat.item(row);
            if (!held.isEmpty()) {
                if (CrewOrder.same(held,sample) && held.getCount()==row.getInt("Qty")) {
                    row.putBoolean("Loaded",true);
                    continue;
                }
                issue(w,state,lot,"随身货物变化");
                return false;
            }
            if (from.startsWith("@")) {
                if (!state.contains("Help")) {
                    var help=row.copy();
                    help.putInt("Slot",i+1);
                    state.put("Help",help);
                    state.putLong("Deadline",w.now+240);
                    w.hand.getNavigation().stop();
                } else if (w.now>state.getLong("Deadline")) issue(w,state,lot,"协产物资未送达");
                return false;
            }
            var box=w.box(from);
            if (box==null) {
                if (w.blockedRoute) MethodTrial.result(w,lot,TeachingEvidence.Cause.PATH);
                return false;
            }
            if (w.take(from,box,sample,row.getInt("Qty"),i+1)!=row.getInt("Qty")) {
                MethodTrial.result(w,lot,TeachingEvidence.Cause.STOCK);
                issue(w,state,lot,"仓库余量变化");
            }
            else row.putBoolean("Loaded",true);
            return false;
        }
        return true;
    }

    private static void submit(CrewOrder w,CompoundTag state,CompoundTag lot,IndustryPort p) {
        var rows=lot.getList("Rows",10);
        for (int i=0;i<rows.size();i++) {
            var row=rows.getCompound(i);
            if (row.getBoolean("Done") || row.getBoolean("Carrier")) continue;
            var held=w.bag.getItem(i+1);
            int amount=row.getInt("mB");
            var dock=amount>0?p.fluidDock(held,amount):p.itemDock(held);
            if (dock==null) {
                if (amount==0 && FactoryRedirect.tryMove(w,lot,p,"原输入面过滤或容量变动")) return;
                issue(w,state,lot,"没有可接收全部余料的仓口");
                return;
            }
            if (!w.reach(amount>0?"流体输入仓":"物品输入",dock)) {
                if (w.blockedRoute && amount==0 && !lot.hasUUID("Ticket"))
                    FactoryRedirect.tryMove(w,lot,p,"原输入面通路受阻");
                return;
            }
            if (p.energy<lot.getLong("EU") || !p.machine.getRecipeLogic().isWorkingEnabled()
                    || p.busy() || !CrewOrder.same(held,NeoCivilCompat.item(row)) || held.getCount()!=row.getInt("Qty")) {
                issue(w,state,lot,"请复核能源、机器和余料"); return;
            }
            if (!FactoryLiquid.matches(p,lot) || !FactoryLiquid.verifyHatches(p,lot,false,false)) {
                issue(w,state,lot,"输入罐在运输期间发生变化，请隔离外部管路");
                return;
            }
            if (!lot.hasUUID("Ticket")) {
                if (w.job.contains("Trial") && !PlantDiagnosis.maySubmit(w,p)) return;
                if (w.job.contains("Trial") && !CommissionGT.isolated(lot,p)) {
                    issue(w,state,lot,"机内介质或输入输出变化，请隔离外部管路");return;
                }
                if (p.machine instanceof com.gregtechceu.gtceu.api.machine.SimpleTieredMachine machine) {
                    if (machine.isAutoOutputItems() && !w.job.contains("Trial") && !lot.contains("Carrier")) {
                        issue(w,state,lot,"自动输出会使本批实收无法核验");return;
                    }
                }
                long reserve=FactoryOffice.minimum(w,p,0);
                if (p.energy<reserve) {w.pause("启动前储能低于保留量 "+reserve+" EU，等待补电");return;}
                String delay=FactoryAdvice.dispatch(w,false).waitFor(p.machine,lot.getLong("EU"),lot.getInt("BaseTime"),reserve);
                if (!delay.isEmpty()) {w.pause(delay);return;}
                lot.putLong("Before",p.fluidOutput());
                if (lot.contains("Carrier")) lot.putInt("PriorMB",FluidDelivery.output(p,FluidDelivery.outputKind(w,lot)));
                lot.putLong("StartEU",p.energy);
                if (!CycleReceipt.arm(p,lot)) { issue(w,state,lot,"设备正被占用"); return; }
                FactoryTrace.armed(w.job,lot,lot.getUUID("Ticket"));
                w.stage("联产投料");
            }
            if (amount>0) {
                var liquid=FluidUtil.getFluidContained(held.copy()).orElse(net.neoforged.neoforge.fluids.FluidStack.EMPTY);
                var result=FluidUtil.tryEmptyContainer(held,p.sources.get(dock),amount,null,true);
                if (!result.isSuccess()) { issue(w,state,lot,"注液失败"); return; }
                w.bag.setItem(i+1,result.getResult());
                if (!FactoryLiquid.verifyFill(p,lot,liquid,amount)) {
                    CycleReceipt.read(p).putBoolean("Mismatch",true);
                    w.level.getBlockEntity(p.at).setChanged();
                    issue(w,state,lot,"注液净增量与容器不符，请核对原批，不再注液");
                    return;
                }
                lot.putLong("DebitedMB",lot.getLong("DebitedMB")+amount);
                w.job.putLong("LiquidIn",w.job.getLong("LiquidIn")+amount);
            } else {
                var left=ItemHandlerHelper.insertItemStacked(p.inputs.get(dock),held.copy(),false);
                if (!row.getBoolean("Loan")) FactoryOutlook.debit(lot,held.getCount()-left.getCount());
                w.bag.setItem(i+1,left);
                if (!left.isEmpty()) {
                    row.putInt("Qty",left.getCount());
                    issue(w,state,lot,"部分已投入，请检查输入面"); return;
                }
            }
            row.putBoolean("Done",true);
        }
        if (!w.job.contains("Trial") && !lot.contains("Carrier")) {
            FactoryAccount.seal(p,lot,CycleReceipt.read(p));
            w.level.getBlockEntity(p.at).setChanged();
        }
        lot.putBoolean("Sent",true);
        lot.putLong("Started",w.now);
        ShopWitness.feed(w,p,lot);
        w.stage("联产加工");
    }

    private static boolean account(CrewOrder w,CompoundTag lot,IndustryPort p,CompoundTag receipt) {
        if (!FactoryAccount.check(w,p,lot,receipt)) {
            lot.putBoolean("BalanceConflict",true);
            var stall=w.job.getCompound("StalledLot");
            if (stall.hasUUID("Ticket") && stall.getUUID("Ticket").equals(receipt.getUUID("Ticket"))) stall.putBoolean("Conflict",true);
            w.pause("原料、流体余量或完工实物与原票不符，锁定原批");
            return false;
        }
        if (!receipt.contains("Bill") || !(p.machine instanceof com.gregtechceu.gtceu.api.machine.SimpleTieredMachine m)
                || !w.job.contains("StalledLot")) return true;
        boolean started=FactoryReconcile.started(m,receipt);
        boolean fluids=!lot.contains("TankRead") || !lot.contains("LiquidNeeds") || FactoryLiquid.remaining(p,lot,started);
        if (FactoryReconcile.inspect(w.job,lot,receipt,m,started,fluids)) {
            if (!receipt.getBoolean("Done") || !lot.getBoolean("ExactOutput") || !w.job.getCompound("StalledLot").hasUUID("Ticket")
                    || !lot.getUUID("Ticket").equals(w.job.getCompound("StalledLot").getUUID("Ticket"))) return true;
            long count=lot.getInt("Actual");
            var target=NeoCivilCompat.item(lot.getCompound("Goal"));
            for (int i=0;i<m.exportItems.getSlots();i++) {
                var product=m.exportItems.getStackInSlot(i);
                if (CrewOrder.same(product,target)) count+=product.getCount();
                else if (!product.isEmpty()) {count=-1;break;}
            }
            if (count==lot.getInt("YieldEach") && !m.isAutoOutputItems() && !m.isAutoOutputFluids()) return true;
            lot.putBoolean("BalanceConflict",true);
            w.job.getCompound("StalledLot").putBoolean("Conflict",true);
        }
        w.pause("投料、产物或流体余量与原票不符，锁定原批");
        return false;
    }

    private static void collect(CrewOrder w,CompoundTag lot,IndustryPort p) {
        if (!lot.getBoolean("Sent")) { w.pause("未投完即启动，请检查自动输入或配方冲突"); return; }
        if (!lot.getBoolean("Checked")) {
            if (p.busy()) { w.pause("产线连续加工，请隔离其他输入"); return; }
            if (!LessonReturns.recover(w,p,lot)) return;
            var goal=NeoCivilCompat.item(lot.getCompound("Goal"));
            for (var out:p.outputs.entrySet()) for (int i=0;i<out.getValue().getSlots();i++) {
                var stack=out.getValue().extractItem(i,64,true);
                if (stack.isEmpty()) continue;
                if (!w.reach("输出总线",out.getKey())) return;
                int slot=CrewOrder.same(stack,goal) && w.bag.getItem(0).isEmpty()?0:freeSlot(w);
                if (slot<0) { w.pause("副产物过多，随身货位不足"); return; }
                var actual=out.getValue().extractItem(i,64,false);
                if (actual.isEmpty()) { w.pause("复核输出仓时实物已变化"); return; }
                w.bag.setItem(slot,actual);
                if (CycleReceipt.read(p).getBoolean("Sealed")) {
                    FactoryAccount.collected(lot,actual);
                    if (!CrewOrder.same(stack,actual) || actual.getCount()!=stack.getCount()) {
                        lot.putBoolean("BalanceConflict",true);
                        w.pause("实际取货与预览不一致，保留实物复核");return;
                    }
                }
                if (CrewOrder.same(actual,goal)) lot.putInt("Actual",lot.getInt("Actual")+actual.getCount());
            }
            if (p.outputOccupied()) { w.pause("输出仍有实物，请检查输出面或过滤器"); return; }
            if (!account(w,lot,p,CycleReceipt.read(p))) return;
            long produced=Math.max(0,p.fluidOutput()-lot.getLong("Before"));
            if (w.job.contains("Trial") && !CommissionGT.reclaim(w,lot,p)) return;
            if (!FluidDelivery.harvest(w,lot,p)) return;
            var job=w.job;
            job.putInt("Cycles",job.getInt("Cycles")+1);
            if (lot.getInt("Actual")==0) job.putInt("Misses",job.getInt("Misses")+1);
            if (!lot.contains("Reagent") && CrewOrder.same(goal,w.product)) job.putInt("ProcessMade",job.getInt("ProcessMade")+lot.getInt("Actual"));
            job.putLong("LiquidOut",job.getLong("LiquidOut")+produced);
            lot.putBoolean("Checked",true);
            if (lot.contains("Forecast")) FactoryOutlook.close(job,lot,lot.getInt("Actual"));
            if (lot.contains("Taught")) job.putString("BatchEvidence",job.getString("BatchEvidence")
                    +"，同票取回工具 "+LessonReturns.retained(lot)+" 件，副产物 "+lot.getCompound("Taught").getCompound("Byproducts"));
            FactoryTrace.received(job,lot,lot.getUUID("Ticket"),lot.getInt("Actual"),w.now);
            FactoryDelays.finish(w.band.workOrder,w.level.dimension().location().toString(),lot,lot.getUUID("Ticket"),w.now);
            OfficeRelief.recordOutput(w,lot);
            ShopWitness.collect(w,p,lot);
            w.stage("联产归库");
        }
        unload(w,lot,false);
    }

    private static int freeSlot(CrewOrder w) {
        for (int i=1;i<=7;i++) if (w.bag.getItem(i).isEmpty()) return i;
        return -1;
    }

    // Reuse the collected stack directly. The new visit must still pass the
    // usual reach, port, power and receipt checks before the first insertion.
    private static boolean onward(CrewOrder w,CompoundTag prior) {
        var held=w.bag.getItem(0);
        var job=w.job;
        if (!prior.hasUUID("Ticket") || !FactoryReconcile.canContinue(job,prior,prior.getUUID("Ticket"),held,
                job.getInt("Batches")-job.getInt("Cycles")) || CrewOrder.same(held,w.product)
                || job.getBoolean("Adaptive") || job.getInt("Need")<=0 || !CrewOrder.same(held,NeoCivilCompat.item(prior.getCompound("Goal")))
                || prior.getInt("YieldEach")!=held.getCount() || !ProductionChain.permitted(w,"仓库")
                || !prior.getBoolean("ExactOutput") || w.site("交付箱")==null || w.site("仓库")==null)
            return false;
        for (int i=1;i<=7;i++) if (!w.bag.getItem(i).isEmpty()) return false;
        for (var key:FactoryFleet.machines(w.book)) {
            var p=IndustryPort.open(w,key);
            if (p==null || p.at.asLong()==prior.getLong("At") || !p.at.closerToCenterThan(w.hand.position(),48)
                    || !(p.machine instanceof com.gregtechceu.gtceu.api.machine.SimpleTieredMachine mill)
                    || mill.isAutoOutputItems() || !p.blocked().isEmpty() || !CycleReceipt.read(p).isEmpty()
                    || FactoryFleet.claimed(w,p) || p.itemDock(held)==null || p.outputs.isEmpty()) continue;
            for (var rule:FactoryAdvice.rules(w.level,mill.getRecipeType(),w.product)) {
                if (rule.inputs().size()!=1 || rule.inputs().get(0).count()!=held.getCount()
                        || !rule.inputs().get(0).accepts().test(held) || rule.voltage()>p.voltage
                        || p.energy<FactoryOffice.minimum(w,p,rule.rate())
                        || rule.fixed().stream().anyMatch(in->p.circuit.isEmpty() || !in.accepts().test(p.circuit))) continue;
                var row=NeoCivilCompat.save(held.copyWithCount(1));
                row.putInt("Qty",held.getCount());
                row.putString("From","仓库");
                row.putBoolean("Loaded",true);
                var rows=new ListTag();
                rows.add(row);
                var next=new CompoundTag();
                next.put("Rows",rows);
                next.putString("Key",key);
                next.putLong("At",p.at.asLong());
                next.putString("World",w.level.dimension().location().toString());
                next.putString("Ports",p.fingerprint());
                next.putLongArray("Locks",new long[]{p.at.asLong()});
                next.putString("Recipe",rule.id());
                next.putLong("EU",rule.rate());
                next.putInt("BaseTime",rule.ticks());
                next.putInt("Depth",1);
                next.putInt("Required",job.getInt("Need"));
                next.putInt("YieldEach",rule.yield());
                next.putBoolean("ExactOutput",true);
                next.put("Goal",NeoCivilCompat.save(w.product.copyWithCount(1)));
                if (!p.circuit.isEmpty()) next.put("QuotedFixture",NeoCivilCompat.save(p.circuit.copyWithCount(1)));
                FactoryOutlook.plan(next,FactoryOutlook.estimate(rows,next.getInt("Required"),rule.yield(),
                        rule.rate(),rule.ticks(),p.energy));
                if (!CycleReceipt.release(w.level,prior)) return false;
                FactoryReview.review(w.band.workOrder,prior,w.now,true);
                MethodTrial.result(w,prior,TeachingEvidence.Cause.PASS);
                FactoryOffice.record(w,prior);
                w.bag.setItem(0,ItemStack.EMPTY);
                w.bag.setItem(1,held);
                job.getCompound("Industrial").put("Lot",next);
                FactoryReconcile.onward(job,prior,next,held);
                ProcessPlanner.inspect(w,key,rule.rate());
                w.stage("联产备料");
                return true;
            }
        }
        return false;
    }

    private static void unload(CrewOrder w,CompoundTag lot,boolean rollback) {
        if (!rollback && !FluidDelivery.deliver(w,lot)) return;
        if (!rollback && lot.getBoolean("Checked") && onward(w,lot)) return;
        boolean deliver=!rollback && !w.job.contains("Tank") && CrewOrder.same(w.product,w.bag.getItem(0));
        for (int i=deliver?1:0;i<=7;i++) {
            if (w.bag.getItem(i).isEmpty()) continue;
            var store=i==0 || rollback || CrewOrder.same(w.product,w.bag.getItem(i))
                    || !w.book.contains("成品仓")?"仓库":"成品仓";
            var rows=lot.getList("Rows",10);
            if (i>0 && i<=rows.size()) {
                var row=rows.getCompound(i-1);
                if ((rollback || row.getBoolean("Loan") || row.contains("mB") || row.contains("Recycle") || i==lot.getInt("Carrier") && !lot.contains("Reagent")) && !row.getString("From").startsWith("@")) store=row.getString("From");
            }
            if (lot.contains("Taught") && store.equals("仓库")
                    && !lot.getCompound("Taught").getCompound("Shelf").equals(w.book.getCompound(store))) {
                w.pause("原仓登记有变，请恢复借出时的仓库后再退料");
                return;
            }
            var box=w.box(store);
            if (box==null) return;
            var moved=w.put(box,i,64);
            if (!rollback && i==0 && moved>0 && lot.hasUUID("SurplusFor")) FactoryFleet.deposited(w,lot,moved);
            if (moved>0 && lot.contains("Manifest")) OfficeRelief.recordOutput(w,lot);
            if (!rollback && moved>0 && w.job.contains("Trial")) CommissionGT.buffered(w,lot,i,moved);
            if (!w.bag.getItem(i).isEmpty()) w.pause(store+" 已满，请腾出空间");
            return;
        }
        if (!CycleReceipt.release(w.level,lot)) { w.pause("等待共享控制器加载完成"); return; }
        if (!rollback && lot.getBoolean("Checked")) {
            FactoryReview.review(w.band.workOrder,lot,w.now,true);
            if (!w.job.contains("Trial"))
                MethodTrial.result(w,lot,lot.getInt("Actual")>0?TeachingEvidence.Cause.PASS:TeachingEvidence.Cause.CHANCE);
            if (w.job.getBoolean("Adaptive")) TaskTrace.record(w,"核实",lot.getString("Recipe")+" 实收 "+lot.getInt("Actual"));
            FactoryOffice.record(w,lot);
        }
        for (var key:List.of("Industrial","Mill","Inspecting","Blackout","MinEU")) w.job.remove(key);
        if (w.job.contains("Trial")) {
            if (rollback) w.stage("看机");
            else CommissionGT.checkpoint(w,lot,deliver);
            return;
        }
        w.stage(deliver?"交货":"清点");
    }
}
