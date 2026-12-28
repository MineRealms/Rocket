package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.material.ChemicalHelper;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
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
    private final String key,setup;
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
    private int made() { return batch.output().getCount()*cycles; }

    private ProductionLesson(ServerPlayer p,Band b,String key,SimpleTieredMachine mill,FactoryGT.Batch batch,ItemStack goal) {
        teacher=new WeakReference<>(p);
        machine=new WeakReference<>(mill);
        this.key=key;
        this.batch=batch;
        product=goal.copyWithCount(1);
        source=b.workOrder.getCompound("仓库").copy();
        sink=b.workOrder.getCompound("交付箱").copy();
        station=b.workOrder.getCompound(key).copy();
        setup=setup(mill,station.getInt("Face"));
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
        for (var batch:steps) if (batch.amount()<1 || batch.amount()>64 || batch.output().getCount()<1 || batch.output().getCount()>64) return null;
        int[] runs=new int[steps.size()];
        for (int last=1;last<=MAX_RUNS;last++) {
            int required=0,total=0;
            for (int i=runs.length-1;i>=0;i--) {
                var batch=steps.get(i);
                if (required%batch.output().getCount()!=0) break;
                int n=i==runs.length-1?last:required/batch.output().getCount();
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
        if (!plain(sample) || !key.matches("机器(?:[2-9]|[1-9][0-9])?")
                || !site(l,b,key,mark) || !l.mayInteract(p,pos) || FactoryGT.machine(l,pos,b.commander)==null) return java.util.List.of();
        var mill=FactoryGT.machine(l,pos,b.commander);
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
        var choices=FactoryGT.batches(l,mill,sample);
        return choices.size()<=16?choices:java.util.List.of();
    }

    private static BlockPos at(CompoundTag mark) {return BlockPos.of(mark.getLong("At"));}

    private static boolean site(ServerLevel l,Band b,String name,CompoundTag mark) {
        var pos=at(mark);
        return b.workOrder.getCompound(name).equals(mark) && pos.equals(CrewOrders.site(l,b,name));
    }

    private static boolean store(ServerLevel l,Band b,String name,CompoundTag mark) {
        return site(l,b,name,mark) && CrewOrders.store(l,b,at(mark))!=null;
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
        return p!=null && mill!=null && be!=null && !be.getPersistentData().contains(FactoryGT.RECEIPT)
                && p.serverLevel()==l && b.canManage(p.getUUID()) && station.getInt("Face")>=0 && station.getInt("Face")<=5
                && !at(source).equals(at(sink))
                && site(l,b,key,station) && p.level().mayInteract(p,pos)
                && FactoryGT.machine(l,pos,b.commander)==mill && setup.equals(setup(mill,station.getInt("Face")))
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
            if (!stack.isEmpty() && !same(stack,target)) return -1;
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
        counts[0]=count(p.getInventory(),head.raw);
        int i=1;
        for (var n=head;n!=null;n=n.next) counts[i++]=count(p.getInventory(),n.product);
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
                if (live==null || batch.amount()!=live.amount() || batch.output().getCount()!=live.output().getCount()
                        || !live.input().test(raw.copyWithCount(live.amount()))
                        || other!=null && other.get()!=null && other.get().active()) {
                    stop("机台已占用或工艺发生了变化"); return;
                }
                held=count(p.getInventory(),raw);
                before=count(p.getInventory(),product);
                if (held<used() || held!=handoff || same(raw,product)) {stop("实收原料或中间料数量已变化"); return;}
                menu=opened.containerId;
                started=p.level().getGameTime();
                step=Step.WORKING;
                ACTIVE.put(mill,new WeakReference<>(this));
            } else if (!open && step==Step.PRODUCT && completed==cycles && empty(mill.exportItems) && empty(mill.importItems)
                    && held-count(p.getInventory(),raw)==used()
                    && count(p.getInventory(),product)-before==made()) {
                menu=-1;
                if (next!=null) {
                    next.raw=product.copy();
                    next.handoff=count(p.getInventory(),product);
                    next.step=Step.MACHINE;
                    step=Step.COMPLETE;
                    say("中间料实收 "+made()+" 件。"+next.preview());
                } else {
                    handoff=count(p.getInventory(),product);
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
                if (!plain(stack) || !batch.input().test(stack.copyWithCount(batch.amount()))) continue;
                if (!raw.isEmpty() && !same(stack,raw)) {stop("有多种可用原料，请只留一种用于示范"); return;}
                raw=stack.copyWithCount(1);
            }
            if (raw.isEmpty() || same(product,raw)) {stop("找不到该工序的独立原料"); return;}
        }
        var sample=take?raw:product;
        int count=count(box,sample),bag=count(p.getInventory(),sample);
        if (open) {
            if (!take && bag!=handoff) {stop("实收成品数量已变化");return;}
            stock=count; held=bag; menu=opened.containerId; return;
        }
        menu=-1;
        int delta=stock-count;
        if (delta==0 && held==bag) return;
        if (bag-held!=delta || delta!=(take?used():-made())
                || take && count<CrewOrders.keep(p.serverLevel(),b,"仓库",raw)) {stop("物品增减、保留量或批量不符");return;}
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
                    || flow.held-count(p.getInventory(),flow.raw)!=(flow.completed+1)*flow.batch.amount()
                    || count(p.getInventory(),flow.product)-flow.before!=flow.completed*flow.batch.output().getCount()
                    || !empty(mill.importItems) || !empty(mill.exportItems)) {flow.stop("示范的原料或运行配方不符");return;}
            flow.step=Step.FINISHING;
        } else {
            if (flow.step!=Step.FINISHING || total(mill.exportItems,flow.product)!=flow.batch.output().getCount()) {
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
            case MACHINE -> "打开"+key+"，共 "+cycles+" 批。保持界面打开，每批投入 "+batch.amount()+" 件，取净 "+batch.output().getCount()+" 件再投下一批";
            case WORKING, FINISHING -> "等待本批实际产出，请保持机器界面打开";
            case PRODUCT -> "取出 "+batch.output().getCount()+" 件成品"+(completed==cycles?"再关界面":"，保持界面打开，再投 "+batch.amount()+" 件，开始第 "+(completed+1)+"/"+cycles+" 批");
            case SINK -> "将 "+made()+" 件成品放入交付箱并关箱";
            case COMPLETE -> "仓库取 "+raw.getHoverName().getString()+" ×"+batch.amount()+" → "+key+" "+batch.id()
                    +" → 实收并交付 "+product.getHoverName().getString()+" ×"+batch.output().getCount()+"，/ia crew 教学 确认";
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


    static boolean same(ItemStack a,ItemStack b) {
        return !a.isEmpty() && ItemStack.isSameItemSameComponents(a,b);
    }

    static int count(Container inventory,ItemStack target) {
        int n=0;
        for (int i=0;i<inventory.getContainerSize();i++) {
            var stack=inventory.getItem(i);
            if (same(stack,target)) n+=stack.getCount();
        }
        return n;
    }

    static boolean plain(ItemStack stack) { return same(stack,stack.getItem().getDefaultInstance()); }

    static String setup(SimpleTieredMachine m,int face) {
        var slots=m.getCircuitInventory();
        var circuit=slots==null || slots.getSlots()==0?ItemStack.EMPTY:slots.getStackInSlot(0);
        return m.getRecipeType()+"/"+m.getOverclockVoltage()+"/"+face+"/"+m.getFrontFacing()+"/"+m.getOutputFacingItems()
                +"/"+m.isAllowInputFromOutputSideItems()+"/"+m.isAutoOutputItems()+"/"
                +(circuit.isEmpty()?"-":circuit.getComponents().toString());
    }

    String confirm(ServerPlayer p,Band b,HandEntity actor) {
        var lesson=new CompoundTag();
        var steps=new net.minecraft.nbt.ListTag();
        for (var n=this;n!=null;n=n.next) {
            if (n.step!=Step.COMPLETE) return preview();
            var step=new CompoundTag();
            step.putString("Key",n.key);
            step.putString("Setup",n.setup);
            step.put("Station",n.station.copy());
            step.putString("Recipe",n.batch.id());
            step.putInt("Used",n.batch.amount());
            step.putInt("Made",n.batch.output().getCount());
            step.putInt("Runs",n.completed);
            step.putLong("EUt",n.batch.voltage());
            step.putInt("Ticks",n.batch.ticks());
            step.put("Raw",n.raw.save(p.registryAccess()));
            step.put("Product",n.product.save(p.registryAccess()));
            steps.add(step);
        }
        lesson.put("Steps",steps);
        lesson.put("Source",source.copy());
        lesson.put("Sink",sink.copy());
        lesson.putString("Path",path());
        lesson.putUUID("Teacher",p.getUUID());
        lesson.putUUID("Team",b.commander);
        lesson.putUUID("Worker",actor.getUUID());
        lesson.putLong("When",p.level().getGameTime());
        if (!valid(p.serverLevel(),b) || !intact(p.serverLevel(),actor,b,lesson)) return "权限、配方或接口已改变，请重新示范";
        var courses=actor.getPersistentData().getList(FieldTeaching.SKILLS,10);
        courses.removeIf(c->((CompoundTag)c).getString("Path").equals(lesson.getString("Path")));
        if (courses.size()>=8) courses.remove(0);
        courses.add(lesson);
        actor.getPersistentData().put(FieldTeaching.SKILLS,courses);
        return "已学会 "+path()+"，联产时按实物复核";
    }

    static boolean intact(ServerLevel l,HandEntity h,Band b,CompoundTag lesson) {
        if (!lesson.hasUUID("Teacher") || !lesson.hasUUID("Team") || !lesson.hasUUID("Worker")
                || !b.canManage(lesson.getUUID("Teacher")) || !b.commander.equals(lesson.getUUID("Team"))
                || !h.getUUID().equals(lesson.getUUID("Worker")) || !b.commander.equals(h.commander())
                || !store(l,b,"仓库",lesson.getCompound("Source")) || !store(l,b,"交付箱",lesson.getCompound("Sink"))) return false;
        var steps=lesson.getList("Steps",10);
        if (steps.isEmpty() || steps.size()>8) return false;
        ItemStack prior=ItemStack.EMPTY;
        int units=0;
        for (int i=0;i<steps.size();i++) {
            var step=steps.getCompound(i);
            var mark=step.getCompound("Station");
            if (!site(l,b,step.getString("Key"),mark)) return false;
            var mill=FactoryGT.machine(l,at(mark),b.commander);
            int face=mark.getInt("Face");
            if (mill==null || face<0 || face>5 || !setup(mill,face).equals(step.getString("Setup"))
                    || FactoryGT.port(l,at(mark),Direction.from3DDataValue(face))==null
                    || FactoryGT.port(l,at(mark),mill.getOutputFacingItems())==null) return false;
            var raw=ItemStack.parseOptional(l.registryAccess(),step.getCompound("Raw"));
            var output=ItemStack.parseOptional(l.registryAccess(),step.getCompound("Product"));
            if (raw.isEmpty() || output.isEmpty() || step.getInt("Runs")<=0 || step.getInt("Runs")>MAX_RUNS
                    || i>0 && (!same(prior,raw) || units!=step.getInt("Runs")*step.getInt("Used"))) return false;
            boolean found=false;
            for (var recipe:FactoryGT.batches(l,mill,output)) {
                if (recipe.id().equals(step.getString("Recipe")) && fits(step,recipe)
                        && recipe.ticks()==step.getInt("Ticks") && recipe.voltage()==step.getLong("EUt")
                        && recipe.input().test(raw.copyWithCount(recipe.amount()))) { found=true; break; }
            }
            if (!found) return false;
            prior=output;
            units=step.getInt("Runs")*step.getInt("Made");
        }
        return true;
    }

    private static boolean fits(CompoundTag step,FactoryGT.Batch batch) {
        return step.getInt("Used")==batch.amount() && step.getInt("Made")==batch.output().getCount();
    }

    static double cost(HandEntity h,Band b,String key,FactoryGT.Batch batch) {
        if (!(h.level() instanceof ServerLevel level)) return 0;
        var courses=h.getPersistentData().getList(FieldTeaching.SKILLS,10);
        for (int i=courses.size()-1;i>=0;i--) {
            var course=courses.getCompound(i);
            var steps=course.getList("Steps",10);
            for (int j=0;j<steps.size();j++) {
                var step=steps.getCompound(j);
                if (!key.equals(step.getString("Key")) || !fits(step,batch)) continue;
                boolean exact=batch.id().equals(step.getString("Recipe"));
                if (!exact) {
                    var raw=ItemStack.parseOptional(level.registryAccess(),step.getCompound("Raw"));
                    var product=ItemStack.parseOptional(level.registryAccess(),step.getCompound("Product"));
                    var choices=batch.input().getItems();
                    if (choices.length==0 || choices.length>16 || !java.util.Arrays.stream(choices)
                            .allMatch(item->sameTechnique(raw,product,item,batch.output()))) continue;
                }
                if (intact(level,h,b,course)) return exact?-9:-3;
            }
        }
        return 0;
    }

    static boolean sameTechnique(ItemStack raw,ItemStack product,ItemStack nextRaw,ItemStack nextProduct) {
        var a=ChemicalHelper.getMaterialEntry(raw.getItem());
        var b=ChemicalHelper.getMaterialEntry(product.getItem());
        var c=ChemicalHelper.getMaterialEntry(nextRaw.getItem());
        var d=ChemicalHelper.getMaterialEntry(nextProduct.getItem());
        return a!=null && b!=null && c!=null && d!=null && !a.isEmpty() && !b.isEmpty() && !c.isEmpty() && !d.isEmpty()
                && a.tagPrefix()!=null && a.tagPrefix()==c.tagPrefix() && b.tagPrefix()!=null && b.tagPrefix()==d.tagPrefix()
                && a.material()!=null && a.material()==b.material() && c.material()!=null && c.material()==d.material();
    }

}
