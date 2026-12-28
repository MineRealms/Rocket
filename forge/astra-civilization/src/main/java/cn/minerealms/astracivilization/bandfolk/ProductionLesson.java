package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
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
import net.minecraftforge.items.IItemHandler;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

/**
 * Server-only, one real batch per station. Registration, menu identity,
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
    private int handoff;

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
        return stage(p,b,key,p.getMainHandItem());
    }

    // Work backwards from the actual held sample. Do not guess among alternative
    // intermediate products, accept another input, or silently discard a surplus.
    static ProductionLesson chain(ServerPlayer p,Band b,String[] keys) {
        if (keys.length<2 || keys.length>6) return null;
        var seen=new java.util.HashSet<BlockPos>();
        var ids=new java.util.HashSet<String>();
        var entry=begin(p,b,keys[keys.length-1]);
        for (int i=keys.length-1;i>=0;i--) {
            if (entry==null || !seen.add(at(entry.station)) || !ids.add(entry.batch.id())) return null;
            if (i==0) break;
            var choices=entry.batch.input().getItems();
            if (choices.length>16) return null;
            ProductionLesson prev=null;
            for (var sample:choices) {
                if (!entry.batch.input().test(sample.copyWithCount(entry.batch.amount()))) continue;
                var candidate=stage(p,b,keys[i-1],sample);
                if (candidate==null || candidate.batch.produced()!=entry.batch.amount()) continue;
                if (prev!=null && !CrewOrder.same(prev.product,candidate.product)) return null;
                prev=candidate;
            }
            if (prev==null) return null;
            prev.next=entry;
            entry=prev;
        }
        for (var node=entry;node!=null;node=node.next) node.head=entry;
        return entry;
    }

    private static ProductionLesson stage(ServerPlayer p,Band b,String key,ItemStack sample) {
        var l=p.serverLevel();
        var mark=b.workOrder.getCompound(key);
        var pos=at(mark);
        if (!WorkshopRecipes.plain(sample) || !FactoryFleet.machines(b.workOrder).contains(key)
                || !site(l,b,key,mark) || !l.mayInteract(p,pos) || !FactoryGT.allowed(l,pos,b.commander)
                || !(MetaMachine.getMachine(l,pos) instanceof SimpleTieredMachine mill)) return null;
        var line=FactoryGT.line(l,pos,Direction.from3DDataValue(mark.getInt("Face")),sample);
        if (line.busy() || !line.problem().isEmpty() || line.batch()==null || line.input()==null || line.output()==null
                || !empty(mill.exportItems) || mill.isAutoOutputItems()) return null;
        var result=new ProductionLesson(p,b,key,mill,line.batch(),sample);
        return result.valid(l,b) ? result : null;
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

    void menu(ServerPlayer p,AbstractContainerMenu opened,boolean open,Band b,HandEntity h) {
        if (step==Step.COMPLETE && next!=null) {next.menu(p,opened,open,b,h);return;}
        if (step==Step.INVALID || step==Step.COMPLETE) return;
        if (p!=teacher.get() || h==null || !valid(p.serverLevel(),b)) {
            stop("主办、授权、设备或箱子已变化"); return;
        }
        if (!open && menu!=opened.containerId) return;
        if (open) menu=-1;
        var mill=machine.get();
        if (opened instanceof ModularUIContainer ui && ui.getModularUI().holder==mill) {
            if (!sees(p,h,at(station))) {stop("主办没看清设备"); return;}
            if (open && step==Step.MACHINE) {
                var line=FactoryGT.line(p.serverLevel(),at(station),Direction.from3DDataValue(station.getInt("Face")),product);
                var other=ACTIVE.get(mill);
                if (line.busy() || line.batch()==null || !batch.id().equals(line.batch().id())
                        || !line.problem().isEmpty() || line.input()==null || line.output()==null || !empty(mill.exportItems)
                        || other!=null && other.get()!=null && other.get().active()) {
                    stop("机台已占用或工艺发生了变化"); return;
                }
                held=CrewOrder.count(p.getInventory(),raw);
                before=CrewOrder.count(p.getInventory(),product);
                if (held<batch.amount() || head!=this && held!=handoff) {stop("实收中间料数量已变化"); return;}
                menu=opened.containerId;
                started=p.level().getGameTime();
                step=Step.WORKING;
                ACTIVE.put(mill,new WeakReference<>(this));
            } else if (!open && step==Step.PRODUCT && empty(mill.exportItems)
                    && held-CrewOrder.count(p.getInventory(),raw)==batch.amount()
                    && CrewOrder.count(p.getInventory(),product)-before==batch.produced()) {
                menu=-1;
                if (next!=null) {
                    next.raw=product.copy();
                    next.handoff=CrewOrder.count(p.getInventory(),product);
                    next.step=Step.MACHINE;
                    step=Step.COMPLETE;
                    say("中间料实收 "+batch.produced()+" 件。"+next.preview());
                } else {
                    step=Step.SINK;
                    say(preview());
                }
            } else stop("请在同一次打开机器期间投入一批，等实际产出后取走全部成品再关机台界面");
            return;
        }
        if (open && head.next!=null && step!=Step.SOURCE && step!=Step.SINK) {
            stop("请按顺序直接打开"+key+"，不要中途换箱或操作其他设备");return;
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
        if (open) { stock=count; held=bag; menu=opened.containerId; return; }
        menu=-1;
        int delta=stock-count;
        if (delta==0 && held==bag) return;
        if (bag-held!=delta || delta!=(take?batch.amount():-batch.produced())
                || take && count<CrewOrder.reserve(b.workOrder,"仓库",raw)) {stop("物品增减、保留量或批量不符");return;}
        step=take?Step.MACHINE:Step.COMPLETE;
        say(preview());
    }

    private boolean active() {
        var p=teacher.get();
        return p!=null && step==Step.WORKING && FieldTeaching.attendee(p,head)!=null;
    }

    static void cycle(RecipeLogic logic,boolean done) {
        if (ACTIVE.isEmpty() || !(logic.machine instanceof SimpleTieredMachine mill)) return;
        var ref=ACTIVE.get(mill);
        var flow=ref==null?null:ref.get();
        if (flow==null) return;
        if (done) ACTIVE.remove(mill);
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
            if (flow.step!=Step.WORKING || recipe==null || !flow.batch.id().equals(recipe.id.toString())
                    || flow.held-CrewOrder.count(p.getInventory(),flow.raw)!=flow.batch.amount()
                    || !empty(mill.importItems) || !empty(mill.exportItems)) {flow.stop("示范的原料或运行配方不符");return;}
            flow.step=Step.FINISHING;
        } else {
            if (flow.step!=Step.FINISHING || total(mill.exportItems,flow.product)!=flow.batch.produced()) {
                flow.stop("未核实本批产量"); return;
            }
            flow.step=Step.PRODUCT;
            flow.finished=p.level().getGameTime();
            flow.say(flow.preview());
        }
    }

    String preview() {
        if (step==Step.COMPLETE && next!=null) {
            return next.preview();
        }
        if (step==Step.COMPLETE && head!=this) return head.path()+" → 已交付，/ia crew 教学 确认";
        if (step==Step.SOURCE && next!=null) return "按顺序 "+path()+"。从登记仓库取 "+batch.amount()+" 件，关箱。主办六格内见证，五分钟内完成";
        return switch(step) {
            case SOURCE -> "从登记仓库取一批 "+batch.amount()+" 件，关箱。让主办在六格内看到每一步，五分钟内完成";
            case MACHINE -> "打开"+key+"投入 "+batch.amount()+" 件原料，保持界面打开直到加工完成，取走 "+batch.produced()+" 件成品";
            case WORKING, FINISHING -> "等待本批实际产出，请保持机器界面打开";
            case PRODUCT -> "取出 "+batch.produced()+" 件成品再关界面";
            case SINK -> "将 "+batch.produced()+" 件成品放入交付箱并关箱";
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
                text.append(rawItem.getHoverName().getString()).append(" ×").append(node.batch.amount());
            }
            text.append(" → ").append(node.key).append(" ").append(node.product.getHoverName().getString())
                    .append(" ×").append(node.batch.produced());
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
        proof.put("Input",raw.save(new CompoundTag()));
        proof.putInt("Used",batch.amount());
        proof.put("Product",product.save(new CompoundTag()));
        proof.putInt("Actual",batch.produced());
        proof.putLong("Elapsed",Math.max(1,finished-started));
        proof.putLong("Machine",at(station).asLong());
        if (order.size()>1) {
            proof.putUUID("Course",course);
            proof.putInt("Index",index);
            proof.put("Order",order.copy());
            proof.putString("Key",key);
            proof.put("Station",station.copy());
            if (index==0) proof.putString("Path",path());
        }
        row.put("Workflow",proof);
        if (!compatible(p.serverLevel(),b,machine.get(),row,batch.id())) return "配方或权限已改变，未写入";
        skills.getCompound("Instructors").put(p.getUUID()+"/"+batch.id(),row.copy());
        return "";
    }

    static boolean intact(CrewOrder w,IndustryPort proposed,CompoundTag skills,CompoundTag row) {
        var flow=row.getCompound("Workflow");
        if (!flow.hasUUID("Course")) return true;
        var order=flow.getList("Order",8);
        int index=flow.getInt("Index");
        if (order.size()<2 || order.size()>6 || index<0 || index>=order.size()
                || !order.getString(index).equals(row.getString("Example")) || !proposed.key.equals(flow.getString("Key"))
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
                    || !proof.getCompound("Station").equals(w.book.getCompound(proof.getString("Key")))
                    || !step.getString("Guard").equals(MethodTrial.guard(w.level,id))) return false;
            var port=i==index?proposed:IndustryPort.open(w,proof.getString("Key"));
            if (port==null || !port.error.isEmpty() || !(port.machine instanceof SimpleTieredMachine mill)
                    || port.at.asLong()!=proof.getLong("Machine")
                    || !step.getString("Geometry").equals(MethodTrial.geometry(mill,proof.getCompound("Station").getInt("Face")))
                    || i!=index && !compatible(w.level,w.band,mill,step,id)) return false;
            if (previous!=null && (previous.getInt("Actual")!=proof.getInt("Used")
                    || !CrewOrder.same(ItemStack.of(previous.getCompound("Product")),ItemStack.of(proof.getCompound("Input")))))
                return false;
            previous=proof;
        }
        return true;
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
        var priorInput=ItemStack.of(proof.getCompound("Input"));
        var priorOutput=ItemStack.of(proof.getCompound("Product"));
        for (String recipeId:id.equals(original)?new String[]{id}:new String[]{original,id}) {
            var name=ResourceLocation.tryParse(recipeId);
            if (name==null || !(level.getRecipeManager().byKey(name).orElse(null) instanceof GTRecipe r)
                    || r.getType()!=mill.getRecipeType()) return false;
            var outputs=r.getOutputContents(com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP);
            if (outputs.size()!=1 || !(outputs.get(0).content instanceof net.minecraft.world.item.crafting.Ingredient ingredient)
                    || ingredient.getItems().length!=1) return false;
            var product=ingredient.getItems()[0];
            var batch=FactoryGT.batch(r,product,circuit);
            if (batch==null || batch.voltage()>mill.getOverclockVoltage() || batch.amount()!=proof.getInt("Used")
                    || batch.produced()!=proof.getInt("Actual")) return false;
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
