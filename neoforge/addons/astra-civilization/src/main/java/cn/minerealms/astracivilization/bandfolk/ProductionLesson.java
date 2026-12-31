package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.material.ChemicalHelper;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.kind.GTRecipe;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.items.IItemHandler;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

/**
 * Server-only, one real completion per batch. Registration, menu identity,
 * both inventory deltas and the GT completion callback must all agree. The
 * observer never inserts, removes, powers, locks or starts a machine.
 */
final class ProductionLesson {
    private enum Step { SOURCE, MACHINE, WORKING, FINISHING, PRODUCT, SINK, COMPLETE, INVALID }
    private static final Map<SimpleTieredMachine,WeakReference<ProductionLesson>> ACTIVE=new WeakHashMap<>();
    private final WeakReference<ServerPlayer> teacher;
    private final WeakReference<SimpleTieredMachine> machine;
    private final CompoundTag source,sink,station;
    private final String key,setup,layout;
    private final FactoryGT.Batch batch;
    private final ItemStack product;
    private ItemStack raw=ItemStack.EMPTY;
    private int stock,held,before,menu=-1;
    private long started,finished;
    private String reason;
    private Step step=Step.SOURCE;
    private ProductionLesson head=this,next;
    private int handoff,cycles=1,completed;
    private int ignoredMenus, sideMenu=-1;
    private int[] sideCounts;
    private boolean inferred;
    private static final int MAX_RUNS=16, MAX_TOTAL=32;

    private int used() { return batch.amount()*cycles; }
    private int made() { return batch.produced()*cycles; }

    private ProductionLesson(ServerPlayer p,Band b,String key,SimpleTieredMachine mill,FactoryGT.Batch batch,ItemStack goal) {
        teacher=new WeakReference<>(p);
        machine=new WeakReference<>(mill);
        this.key=key;
        this.batch=batch;
        product=goal.copyWithCount(1);
        source=b.workOrder.getCompound("仓库").copy();
        sink=b.workOrder.getCompound("交付箱").copy();
        station=b.workOrder.getCompound(key).copy();
        setup=MethodTrial.setup(mill,station.getInt("Face"));
        layout=MethodTrial.geometry(mill,station.getInt("Face"));
    }

    static ProductionLesson begin(ServerPlayer p,Band b,String key) {
        var choices=stages(p,b,key,p.getMainHandItem());
        return choices.isEmpty()?null:choices.get(0);
    }

    // Several recipes can share an output and a circuit (e.g. folding plates
    // or ingots). Use the preceding machine to resolve that ambiguity. Never
    // accept the first match when there is more than one complete material path.
    static ProductionLesson chain(ServerPlayer p,Band b,String[] keys) {
        return chain(p,b,keys,false);
    }

    // Work backwards from a real output sample. A station may be named out
    // of order. Ambiguity or exhaustion of the search budget is a refusal,
    // never permission to silently teach the first solution found.
    static ProductionLesson chain(ServerPlayer p,Band b,String[] keys,boolean infer) {
        if (keys.length<2 || keys.length>8) return null;
        var seen=new java.util.HashSet<BlockPos>();
        for (var key:keys) if (!seen.add(at(b.workOrder.getCompound(key)))) return null;
        var search=new Search();
        search.infer=infer;
        search.extend(p,b,keys.clone(),keys.length-1,p.getMainHandItem(),null);
        if (search.answer!=null) search.answer.inferred=infer;
        return search.ambiguous?null:search.answer;
    }

    private static final class Search {
        private int budget=96;
        private boolean ambiguous,infer;
        private ProductionLesson answer;

        void extend(ServerPlayer p,Band b,String[] keys,int i,ItemStack sample,ProductionLesson after) {
            for (int k=i;k>=(infer?0:i);k--) {
                if (--budget<0) { ambiguous=true; return; }
                String key=keys[k]; keys[k]=keys[i]; keys[i]=key;
                match(p,b,keys,i,sample,after);
                keys[i]=keys[k]; keys[k]=key;
                if (ambiguous) return;
            }
        }

        void match(ServerPlayer p,Band b,String[] keys,int i,ItemStack sample,ProductionLesson after) {
            for (var entry:stages(p,b,keys[i],sample)) {
                if (ambiguous) return;
                entry.next=after;
                if (i>0) {
                    var choices=entry.batch.input().getItems();
                    if (choices.length>16) { ambiguous=true; return; }
                    for (var part:choices) {
                        if (ambiguous) return;
                        if (entry.batch.input().test(part.copyWithCount(entry.batch.amount())))
                            extend(p,b,keys,i-1,part,entry);
                    }
                    continue;
                }
                var steps=new java.util.ArrayList<ProductionLesson>();
                for (var node=entry;node!=null;node=node.next) steps.add(node);
                if (steps.stream().map(node->node.batch.id()).distinct().count()!=steps.size()) continue;
                var runs=balance(steps.stream().map(node->node.batch).toList());
                if (runs==null) continue;
                if (answer!=null) { ambiguous=true; return; }
                for (int n=0;n<runs.length;n++) {
                    steps.get(n).cycles=runs[n];
                    steps.get(n).head=entry;
                }
                answer=entry;
            }
        }
    }

    // Find the smallest integer solution. A partial batch or a surplus would
    // leave an ambiguous source for the next station, so neither is rounded.
    static int[] balance(java.util.List<FactoryGT.Batch> steps) {
        if (steps.size()<2 || steps.size()>8) return null;
        for (var batch:steps) if (batch.amount()<1 || batch.amount()>64 || batch.produced()<1 || batch.produced()>64) return null;
        int[] runs=new int[steps.size()];
        for (int last=1;last<=MAX_RUNS;last++) {
            int required=0,total=0;
            for (int i=runs.length-1;i>=0;i--) {
                var batch=steps.get(i);
                if (required%batch.produced()!=0) break;
                int n=i==runs.length-1?last:required/batch.produced();
                if (n>MAX_RUNS || (total+=n)>MAX_TOTAL) break;
                runs[i]=n;
                required=n*batch.amount();
                if (i==0) return runs;
            }
        }
        return null;
    }

    private static java.util.List<ProductionLesson> stages(ServerPlayer p,Band b,String key,ItemStack sample) {
        var l=p.serverLevel();
        var mark=b.workOrder.getCompound(key);
        var pos=at(mark);
        if (!WorkshopRecipes.plain(sample) || !FactoryFleet.machines(b.workOrder).contains(key)
                || !site(l,b,key,mark) || !l.mayInteract(p,pos) || !FactoryGT.allowed(l,pos,b.commander)
                || !(MetaMachine.getMachine(l,pos) instanceof SimpleTieredMachine mill)) return java.util.List.of();
        var choices=new java.util.ArrayList<ProductionLesson>();
        for (var batch:ready(l,mill,mark,sample)) {
            var result=new ProductionLesson(p,b,key,mill,batch,sample);
            if (result.valid(l,b)) choices.add(result);
        }
        return choices;
    }

    // The advanced planner can also use single-input recipes on other simple
    // machines. Filter those by the same deterministic batch contract and
    // require an idle, accessible machine. Do not expand the legacy executor.
    private static java.util.List<FactoryGT.Batch> ready(ServerLevel l,SimpleTieredMachine mill,CompoundTag mark,ItemStack sample) {
        var side=Direction.from3DDataValue(mark.getInt("Face"));
        var logic=mill.getRecipeLogic();
        if (!WitnessGT.unclaimed(l,at(mark)) || mill.isAutoOutputItems() || !empty(mill.exportItems) || !empty(mill.importItems)
                || !logic.isWorkingEnabled() || logic.isWorking() || logic.isWaiting() || logic.getProgress()>0
                || mill.energyContainer.getEnergyStored()<=0
                || side==mill.getOutputFacingItems() && !mill.isAllowInputFromOutputSideItems()
                || FactoryGT.port(l,at(mark),side)==null || FactoryGT.port(l,at(mark),mill.getOutputFacingItems())==null) return java.util.List.of();
        var choices=new java.util.ArrayList<FactoryGT.Batch>();
        var inv=mill.getCircuitInventory();
        var circuit=inv==null || inv.getSlots()==0?ItemStack.EMPTY:inv.getStackInSlot(0);
        for (var r:ProcessPlanner.candidates(l,mill.getRecipeType(),sample)) {
            var batch=FactoryGT.batch(r,sample,circuit);
            if (batch!=null && batch.produced()>0 && batch.produced()<=sample.getMaxStackSize()
                    && batch.voltage()<=mill.getOverclockVoltage()) choices.add(batch);
            if (choices.size()>16) return java.util.List.of();
        }
        return choices;
    }

    private static BlockPos at(CompoundTag mark) {return BlockPos.of(mark.getLong("At"));}

    private static boolean site(ServerLevel l,Band b,String name,CompoundTag mark) {
        var pos=at(mark);
        return mark.contains("At") && b.workOrder.getCompound(name).equals(mark)
                && (!mark.hasUUID("Issuer") || b.canManage(mark.getUUID("Issuer")))
                && CrewOrders.samePlace(mark,l,pos) && l.hasChunkAt(pos) && CrewSpace.mayUse(l,pos,b.commander);
    }

    private static boolean store(ServerLevel l,Band b,String name,CompoundTag mark) {
        return site(l,b,name,mark) && !HandStorage.locked(l,at(mark)) && !HandStorage.streetBin(l,at(mark))
                && HandStorage.forOrder(l,b,at(mark))!=null;
    }

    private boolean valid(ServerLevel l,Band b) {
        for (var node=head;node!=null;node=node.next) if (!node.validStation(l,b)) return false;
        return true;
    }

    private boolean validStation(ServerLevel l,Band b) {
        var p=teacher.get();
        var mill=machine.get();
        var pos=at(station);
        var be=l.hasChunkAt(pos)?l.getBlockEntity(pos):null;
        return p!=null && mill!=null && be!=null && !be.getPersistentData().contains("BandfolkLot")
                && p.serverLevel()==l && b.canManage(p.getUUID()) && station.getInt("Face")>=0 && station.getInt("Face")<=5
                && !at(source).equals(at(sink)) && !layout.isEmpty()
                && site(l,b,key,station) && p.level().mayInteract(p,pos) && FactoryGT.allowed(l,pos,b.commander)
                && MetaMachine.getMachine(l,pos)==mill && layout.equals(MethodTrial.geometry(mill,station.getInt("Face")))
                && setup.equals(MethodTrial.setup(mill,station.getInt("Face")))
                && store(l,b,"仓库",source) && store(l,b,"交付箱",sink);
    }

    private static boolean sees(ServerPlayer p,HandEntity h,BlockPos at) {
        if (!at.closerToCenterThan(h.position(),6) || !at.closerToCenterThan(p.position(),6)
                || !p.serverLevel().mayInteract(p,at) || h.isSleeping() || h.hurtTime>0 || h.isOnFire()
                || h.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS)) return false;
        var hit=p.serverLevel().clip(new ClipContext(h.getEyePosition(),at.getCenter(),
                ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,h));
        return hit.getType()==HitResult.Type.MISS || hit.getBlockPos().equals(at);
    }

    private static boolean empty(IItemHandler slots) {
        for (int i=0;i<slots.getSlots();i++) if (!slots.getStackInSlot(i).isEmpty()) return false;
        return true;
    }

    private static int total(IItemHandler slots,ItemStack target) {
        int count=0;
        for (int i=0;i<slots.getSlots();i++) {
            var stack=slots.getStackInSlot(i);
            if (!stack.isEmpty() && !CrewOrder.same(stack,target)) return -1;
            count+=stack.getCount();
        }
        return count;
    }

    private void say(String text) {
        var p=teacher.get();
        if (p!=null) p.sendSystemMessage(Component.literal(text));
    }

    private void stop(String why) {
        if (step==Step.INVALID) return;
        step=Step.INVALID;
        reason=why+"，请重新开始教学流程";
        say(reason);
    }

    // Only compare lesson materials. Looking in a chest or taking food
    // must not become a recipe step. Changed ingredients invalidate proof.
    private int[] courseCounts(ServerPlayer p) {
        int[] counts=new int[9];
        counts[0]=CrewOrder.count(p.getInventory(),head.raw);
        int i=1;
        for (var n=head;n!=null;n=n.next) counts[i++]=CrewOrder.count(p.getInventory(),n.product);
        return counts;
    }

    void menu(ServerPlayer p,AbstractContainerMenu opened,boolean open,Band b,HandEntity h) {
        if (step==Step.COMPLETE && next!=null) {next.menu(p,opened,open,b,h);return;}
        if (step==Step.INVALID || step==Step.COMPLETE) return;
        if (p!=teacher.get() || h==null || !valid(p.serverLevel(),b)) {
            stop("主办、授权、设备或箱子已变化"); return;
        }
        if (sideMenu>=0) {
            if (open || sideMenu!=opened.containerId || !java.util.Arrays.equals(sideCounts,courseCounts(p))) {
                stop("中途切换容器或示范物料发生变化"); return;
            }
            head.ignoredMenus++;
            sideMenu=-1;
            sideCounts=null;
            return;
        }
        if (!open && menu!=opened.containerId) return;
        if (open) menu=-1;
        var mill=machine.get();
        if (opened instanceof ModularUIContainer ui && ui.getModularUI().holder==mill) {
            if (!sees(p,h,at(station))) {stop("主办没看清设备"); return;}
            if (open && step==Step.MACHINE) {
                var live=ready(p.serverLevel(),mill,station,product).stream()
                        .filter(candidate->batch.id().equals(candidate.id())).findFirst().orElse(null);
                var other=ACTIVE.get(mill);
                if (live==null || batch.amount()!=live.amount() || batch.produced()!=live.produced()
                        || !live.input().test(raw.copyWithCount(live.amount()))
                        || other!=null && other.get()!=null && other.get().active()) {
                    stop("机台已占用或工艺发生了变化"); return;
                }
                held=CrewOrder.count(p.getInventory(),raw);
                before=CrewOrder.count(p.getInventory(),product);
                if (held<used() || held!=handoff || CrewOrder.same(raw,product)) {stop("实收原料或中间料数量已变化"); return;}
                menu=opened.containerId;
                started=p.level().getGameTime();
                step=Step.WORKING;
                ACTIVE.put(mill,new WeakReference<>(this));
            } else if (!open && step==Step.PRODUCT && completed==cycles && empty(mill.exportItems) && empty(mill.importItems)
                    && held-CrewOrder.count(p.getInventory(),raw)==used()
                    && CrewOrder.count(p.getInventory(),product)-before==made()) {
                menu=-1;
                if (next!=null) {
                    next.raw=product.copy();
                    next.handoff=CrewOrder.count(p.getInventory(),product);
                    next.step=Step.MACHINE;
                    step=Step.COMPLETE;
                    say("中间料实收 "+made()+" 件。"+next.preview());
                } else {
                    handoff=CrewOrder.count(p.getInventory(),product);
                    step=Step.SINK;
                    say(preview());
                }
            } else stop("请保持机台界面打开，逐批投料并取净产出，全部完成后再关闭");
            return;
        }
        if (open && step==Step.MACHINE && opened instanceof ChestMenu) {
            sideMenu=opened.containerId;
            sideCounts=courseCounts(p);
            return;
        }
        if (open && head.next!=null && step!=Step.SOURCE && step!=Step.SINK) {
            stop("无法核实额外的设备操作，请按工艺打开"+key);return;
        }
        if (!(opened instanceof ChestMenu chest) || step!=Step.SOURCE && step!=Step.SINK) return;
        boolean take=step==Step.SOURCE;
        var pos=at(take?source:sink);
        var box=chest.getContainer();
        if (!(p.level().getBlockEntity(pos) instanceof Container half)
                || !(half==box || box instanceof CompoundContainer both && both.contains(half))) return;
        if (!sees(p,h,pos) || !box.stillValid(p)) {stop("主办没看清箱子"); return;}
        if (open && take) {
            raw=ItemStack.EMPTY;
            for (int i=0;i<box.getContainerSize();i++) {
                var stack=box.getItem(i);
                if (!WorkshopRecipes.plain(stack) || !batch.input().test(stack.copyWithCount(batch.amount()))) continue;
                if (!raw.isEmpty() && !CrewOrder.same(stack,raw)) {stop("有多种可用原料，请只留一种用于示范"); return;}
                raw=stack.copyWithCount(1);
            }
            if (raw.isEmpty() || CrewOrder.same(product,raw)) {stop("找不到该工序的独立原料"); return;}
        }
        var sample=take?raw:product;
        int count=CrewOrder.count(box,sample),bag=CrewOrder.count(p.getInventory(),sample);
        if (open) {
            if (!take && bag!=handoff) {stop("实收成品数量已变化");return;}
            stock=count; held=bag; menu=opened.containerId; return;
        }
        menu=-1;
        int delta=stock-count;
        if (delta==0 && held==bag) return;
        if (bag-held!=delta || delta!=(take?used():-made())
                || take && count<CrewOrder.reserve(b.workOrder,"仓库",raw)) {stop("物品增减、保留量或批量不符");return;}
        if (take) handoff=bag;
        step=take?Step.MACHINE:Step.COMPLETE;
        say(preview());
    }

    private boolean active() {
        var p=teacher.get();
        return p!=null && (step==Step.WORKING || step==Step.FINISHING || step==Step.PRODUCT)
                && FieldTeaching.attendee(p,head)!=null;
    }

    static void cycle(RecipeLogic logic,boolean done) {
        if (ACTIVE.isEmpty() || !(logic.machine instanceof SimpleTieredMachine mill)) return;
        var ref=ACTIVE.get(mill);
        var flow=ref==null?null:ref.get();
        if (flow==null) return;
        if (done && flow.completed+1>=flow.cycles) ACTIVE.remove(mill);
        var p=flow.teacher.get();
        if (p==null || !FieldTeaching.recording(p,flow.head)) {
            ACTIVE.remove(mill);
            return;
        }
        var h=FieldTeaching.attendee(p,flow.head);
        var b=h==null?null:BandData.get(p.serverLevel()).managed(p.getUUID(),h.commander());
        if (b==null || !flow.valid(p.serverLevel(),b) || !sees(p,h,at(flow.station))
                || !(p.containerMenu instanceof ModularUIContainer ui) || ui.getModularUI().holder!=mill
                || p.containerMenu.containerId!=flow.menu) {flow.stop("未能见证完整加工");return;}
        if (!done) {
            var recipe=logic.getLastOriginRecipe();
            if (recipe==null) recipe=logic.getLastRecipe();
            if (flow.step!=(flow.completed==0?Step.WORKING:Step.PRODUCT) || flow.completed>=flow.cycles
                    || recipe==null || !flow.batch.id().equals(recipe.id.toString())
                    || flow.held-CrewOrder.count(p.getInventory(),flow.raw)!=(flow.completed+1)*flow.batch.amount()
                    || CrewOrder.count(p.getInventory(),flow.product)-flow.before!=flow.completed*flow.batch.produced()
                    || !empty(mill.importItems) || !empty(mill.exportItems)) {flow.stop("示范的原料或运行配方不符");return;}
            flow.step=Step.FINISHING;
        } else {
            if (flow.step!=Step.FINISHING || total(mill.exportItems,flow.product)!=flow.batch.produced()) {
                flow.stop("未核实本批产量"); return;
            }
            flow.step=Step.PRODUCT;
            flow.completed++;
            flow.finished=p.level().getGameTime();
            flow.say(flow.preview());
        }
    }

    String preview() {
        if (step==Step.COMPLETE && next!=null) {
            return next.preview();
        }
        if (step==Step.COMPLETE && head!=this) return head.path()+" → 已交付，/ia crew 教学 确认";
        if (step==Step.SOURCE && next!=null) return (inferred?"从目标反推 ":"按顺序 ")+path()+"。从登记仓库取 "+used()+" 件，关箱。主办六格内见证，十五分钟内完成";
        return switch(step) {
            case SOURCE -> "从登记仓库取一批 "+batch.amount()+" 件，关箱。让主办在六格内看到每一步，五分钟内完成";
            case MACHINE -> "打开"+key+"，共 "+cycles+" 批。保持界面打开，每批投入 "+batch.amount()+" 件，取净 "+batch.produced()+" 件再投下一批";
            case WORKING, FINISHING -> "等待本批实际产出，请保持机器界面打开";
            case PRODUCT -> "取出 "+batch.produced()+" 件成品"+(completed==cycles?"再关界面":"，保持界面打开，再投 "+batch.amount()+" 件，开始第 "+(completed+1)+"/"+cycles+" 批");
            case SINK -> "将 "+made()+" 件成品放入交付箱并关箱";
            case COMPLETE -> "仓库取 "+raw.getHoverName().getString()+" ×"+batch.amount()+" → "+key+" "+batch.id()
                    +" → 实收并交付 "+product.getHoverName().getString()+" ×"+batch.produced()+"，/ia crew 教学 确认";
            case INVALID -> reason;
        };
    }

    private String path() {
        var text=new StringBuilder();
        for (var node=this;node!=null;node=node.next) {
            if (node==this) {
                var choices=node.batch.input().getItems();
                var rawItem=node.raw.isEmpty() && choices.length>0?choices[0]:node.raw;
                text.append(rawItem.getHoverName().getString()).append(" ×").append(node.used());
            }
            text.append(" → ").append(node.key).append(" ").append(node.cycles).append(" 批 ")
                    .append(node.product.getHoverName().getString()).append(" ×").append(node.made());
        }
        return text.toString();
    }

    String confirm(ServerPlayer p,Band b,HandEntity h) {
        var order=new net.minecraft.nbt.ListTag();
        for (var node=this;node!=null;node=node.next) {
            if (node.step!=Step.COMPLETE) return preview();
            order.add(net.minecraft.nbt.StringTag.valueOf(node.batch.id()));
        }
        if (!valid(p.serverLevel(),b)) return "设备、权限或工位变化，请重新示范";
        var existing=h.getPersistentData().getCompound(FieldTeaching.SKILLS);
        var skills=existing.hasUUID("Team") && b.commander.equals(existing.getUUID("Team"))?existing.copy():new CompoundTag();
        skills.putUUID("Team",b.commander);
        var course=java.util.UUID.randomUUID();
        int index=0;
        for (var node=this;node!=null;node=node.next) {
            String reason=node.write(p,b,skills,course,order,index++);
            if (!reason.isEmpty()) return reason;
        }
        // All steps commit together. An incomplete handoff must not replace a
        // previously confirmed lesson, even if the first step really finished.
        h.getPersistentData().put(FieldTeaching.SKILLS,skills);
        return "已学会 "+preview().split("，/")[0]+"。联产时会核对电压、接口、电路和工艺后比较同类材料";
    }

    private String write(ServerPlayer p,Band b,CompoundTag skills,java.util.UUID course,net.minecraft.nbt.ListTag order,int index) {
        var methods=skills.getCompound("Methods");
        if (methods.size()>=24 && !methods.contains(batch.id())) return "已达到24项工艺上限，请先整理现有示范";
        methods.putUUID(batch.id(),p.getUUID());
        skills.put("Methods",methods);
        ProcedureMemory.teach(p.serverLevel(),skills,batch.id());
        MethodTrial.teach(p.serverLevel(),b,skills,batch.id(),at(station),product);
        var row=skills.getCompound("Steps").getCompound(batch.id());
        if (!row.hasUUID("Teacher") || !row.getUUID("Teacher").equals(p.getUUID())
                || row.getLong("Taught")!=p.level().getGameTime()) return "示范身份已变化";
        var proof=new CompoundTag();
        proof.put("From",source.copy());
        proof.put("To",sink.copy());
        proof.put("Input",raw.save(NeoCivilCompat.REGISTRIES));
        proof.putInt("Runs",completed);
        proof.putInt("Used",used());
        proof.put("Product",product.save(NeoCivilCompat.REGISTRIES));
        proof.putInt("Actual",made());
        proof.putLong("Elapsed",Math.max(1,finished-started));
        proof.putLong("Machine",at(station).asLong());
        proof.putString("Arrangement",MethodTrial.arrangement(machine.get(),station.getInt("Face"),false));
        proof.putString("Key",key);
        proof.put("Station",station.copy());
        if (order.size()>1) {
            proof.putUUID("Course",course);
            proof.putInt("Index",index);
            proof.put("Order",order.copy());
            if (index==0) {
                proof.putBoolean("Inferred",head.inferred);
                proof.putInt("Ignored",head.ignoredMenus);
                proof.putString("Path",(head.inferred?"反推工序 ":"")+path()
                        +(head.ignoredMenus==0?"":"，已排除 "+head.ignoredMenus+" 次无关开箱"));
            }
        }
        row.put("Workflow",proof);
        if (!compatible(p.serverLevel(),b,machine.get(),row,batch.id())) return "配方或权限已改变，未写入";
        skills.getCompound("Instructors").put(p.getUUID()+"/"+batch.id(),row.copy());
        return "";
    }

    static boolean intact(CrewOrder w,IndustryPort proposed,CompoundTag skills,CompoundTag row) {
        var flow=row.getCompound("Workflow");
        if (!proposed.error.isEmpty() || proposed.inputs.isEmpty() || proposed.outputs.isEmpty()
                || !FactoryFleet.machines(w.book).contains(proposed.key)
                || proposed.at.asLong()!=w.book.getCompound(proposed.key).getLong("At")) return false;
        if (!flow.hasUUID("Course")) return !flow.contains("Station") || original(w,proposed,row);
        var order=flow.getList("Order",8);
        int index=flow.getInt("Index");
        if (order.size()<2 || order.size()>8 || index<0 || index>=order.size()
                || !order.getString(index).equals(row.getString("Example"))
                || !row.hasUUID("Teacher")) return false;
        var owner=row.getUUID("Teacher");
        var instructors=skills.getCompound("Instructors");
        var methods=skills.getCompound("Methods");
        CompoundTag previous=null;
        for (int i=0;i<order.size();i++) {
            var id=order.getString(i);
            var step=instructors.getCompound(owner+"/"+id);
            var proof=step.getCompound("Workflow");
            if (!methods.hasUUID(id) || !step.hasUUID("Teacher") || !step.getUUID("Teacher").equals(owner)
                    || !id.equals(step.getString("Example")) || !proof.hasUUID("Course") || proof.getInt("Index")!=i
                    || !flow.getUUID("Course").equals(proof.getUUID("Course")) || !order.equals(proof.getList("Order",8))
                    || !step.getString("Guard").equals(MethodTrial.guard(w.level,id))
                    || !original(w,proposed,step)) return false;
            if (previous!=null && (previous.getInt("Actual")!=proof.getInt("Used")
                    || !CrewOrder.same(NeoCivilCompat.item(previous.getCompound("Product")),NeoCivilCompat.item(proof.getCompound("Input")))))
                return false;
            previous=proof;
        }
        return true;
    }

    private static boolean original(CrewOrder w,IndustryPort proposed,CompoundTag step) {
        var proof=step.getCompound("Workflow");
        var key=proof.getString("Key");
        if (!proof.getCompound("Station").equals(w.book.getCompound(key))) return false;
        var port=key.equals(proposed.key)?proposed:IndustryPort.open(w,key);
        return port!=null && port.error.isEmpty() && port.machine instanceof SimpleTieredMachine mill
                && port.at.asLong()==proof.getLong("Machine")
                && step.getString("Geometry").equals(MethodTrial.geometry(mill,proof.getCompound("Station").getInt("Face")))
                && compatible(w.level,w.band,mill,step,step.getString("Example"));
    }

    // "1 in, 2 out" is not a technique. Carry over a material substitution
    // only for like forms and a conserved material (e.g. Cu ingot → Cu wire
    // can teach Au ingot → Au wire, never a plate operation or transmutation).
    static boolean sameTechnique(ItemStack raw,ItemStack product,ItemStack nextRaw,ItemStack nextProduct) {
        var a=ChemicalHelper.getMaterialEntry(raw.getItem());
        var b=ChemicalHelper.getMaterialEntry(product.getItem());
        var c=ChemicalHelper.getMaterialEntry(nextRaw.getItem());
        var d=ChemicalHelper.getMaterialEntry(nextProduct.getItem());
        return a!=null && b!=null && c!=null && d!=null && !a.isEmpty() && !b.isEmpty() && !c.isEmpty() && !d.isEmpty()
                && a.tagPrefix()!=null && a.tagPrefix()==c.tagPrefix() && b.tagPrefix()!=null && b.tagPrefix()==d.tagPrefix()
                && a.material()!=null && a.material()==b.material() && c.material()!=null && c.material()==d.material();
    }

    static boolean compatible(ServerLevel level,Band b,SimpleTieredMachine mill,CompoundTag row,String id) {
        var proof=row.getCompound("Workflow");
        if (mill==null || !store(level,b,"仓库",proof.getCompound("From")) || !store(level,b,"交付箱",proof.getCompound("To")))
            return false;
        var inv=mill.getCircuitInventory();
        var circuit=inv==null || inv.getSlots()==0?ItemStack.EMPTY:inv.getStackInSlot(0);
        String original=row.getString("Example");
        var priorInput=NeoCivilCompat.item(proof.getCompound("Input"));
        var priorOutput=NeoCivilCompat.item(proof.getCompound("Product"));
        for (String recipeId:id.equals(original)?new String[]{id}:new String[]{original,id}) {
            var name=ResourceLocation.tryParse(recipeId);
            if (name==null || !(level.getRecipeManager().byKey(name).map(net.minecraft.world.item.crafting.RecipeHolder::value).orElse(null) instanceof GTRecipe r)
                    || r.getType()!=mill.getRecipeType()) return false;
            var outputs=r.getOutputContents(com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP);
            if (outputs.size()!=1 || !(outputs.get(0).content instanceof net.minecraft.world.item.crafting.Ingredient ingredient)
                    || ingredient.getItems().length!=1) return false;
            var product=ingredient.getItems()[0];
            var batch=FactoryGT.batch(r,product,circuit);
            int runs=proof.contains("Runs")?proof.getInt("Runs"):1;
            if (batch==null || runs<1 || runs>MAX_RUNS || batch.voltage()>mill.getOverclockVoltage()
                    || batch.amount()*runs!=proof.getInt("Used") || batch.produced()*runs!=proof.getInt("Actual")) return false;
            if (recipeId.equals(original)) {
                if (!CrewOrder.same(product,priorOutput) || !batch.input().test(priorInput.copyWithCount(batch.amount()))) return false;
            } else {
                var choices=batch.input().getItems();
                if (choices.length==0 || choices.length>16) return false;
                for (var choice:choices) if (!sameTechnique(priorInput,priorOutput,choice,product)) return false;
            }
        }
        return true;
    }
}
