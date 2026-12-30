package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcRehearsal;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import java.util.StringJoiner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.fluids.FluidStack;

/** A paid run becomes a lesson only after the signed output leaves the bag
 * for an authorised store. The original order issuer must confirm it. */
final class SignedProcess {
    static final String SKILL="BandfolkSignedMethods";
    private static final String BATCH="SignedObservation";

    private static boolean assigned(FactoryLine w) {
        var job=w.job;
        var worker=w.actor.getUUID();
        return job.hasUUID("Id") && job.hasUUID("Team") && job.getUUID("Team").equals(w.team.commander)
                && job.hasUUID("Issuer") && w.team.canManage(job.getUUID("Issuer"))
                && job.getString("World").equals(w.l.dimension().location().toString())
                && job.getCompound("A").hasUUID("Worker") && job.getCompound("A").getUUID("Worker").equals(worker)
                && w.team.hands.containsKey(worker) && w.team.commander.equals(w.actor.commander())
                && w.actor.isAlive() && !job.getBoolean("Cancel") && EventHooks.canEntityGrief(w.l,w.actor);
    }

    private static SimpleTieredMachine machine(FactoryLine w,String key) {
        var at=CrewOrders.site(w.l,w.team,key);
        int face=w.team.workOrder.getCompound(key).getInt("Face");
        return at==null || !CrewOrders.MACHINES.contains(key) || face<0 || face>5
                ?null:FactoryGT.machine(w.l,at,w.team.commander);
    }

    private static String setup(FactoryLine w,String key,SimpleTieredMachine m) {
        var circuit=m.getCircuitInventory();
        var setting=circuit==null || circuit.getSlots()==0?ItemStack.EMPTY:circuit.getStackInSlot(0);
        return ProductionLesson.setup(m,CrewOrders.face(w.team,key).get3DDataValue())
                +"/"+m.getOutputFacingFluids()+"/"+m.isAutoOutputFluids()+"/"+m.isAllowInputFromOutputSideFluids()
                +"/"+(setting.isEmpty()?"-":setting.save(w.l.registryAccess()));
    }

    private static String material(FactoryLine w,ItemStack stack) {
        return stack.isEmpty()?"":stack.copyWithCount(1).save(w.l.registryAccess()).toString();
    }

    private static String definition(FactoryLine w,SimpleTieredMachine m,FactoryGT.Formula recipe) {
        var id=ResourceLocation.tryParse(recipe.id());
        var holder=id==null?null:w.l.getRecipeManager().byKey(id).orElse(null);
        if (holder==null || FactoryGT.candidates(w.l,m.getRecipeType(),recipe.product()).stream()
                .noneMatch(r->r==holder.value())) return "";
        var key=new StringBuilder(recipe.id()).append('/').append(recipe.voltage()).append('/')
                .append(recipe.ticks()).append('/').append(recipe.product().save(w.l.registryAccess()));
        for (var part:recipe.inputs()) {
            var variants=part.getItems();
            if (variants.length==0 || variants.length>32) return "";
            key.append('|').append(part.count());
            for (var variant:variants) key.append('/').append(material(w,variant));
            if (key.length()>4096) return "";
        }
        if (recipe.liquid()!=null) {
            var fluids=recipe.liquid().getFluids();
            if (fluids.length==0 || fluids.length>32) return "";
            key.append('|').append(recipe.liquid().amount());
            for (var fluid:fluids) {
                if (fluid.isEmpty()) return "";
                key.append('/').append(fluid.save(w.l.registryAccess()));
            }
        }
        return key.length()>4096?"":key.toString();
    }

    private static boolean permitted(FactoryLine w,String key) {
        var at=CrewOrders.site(w.l,w.team,key);
        return at!=null && (CrewOrders.MACHINES.contains(key) || CrewOrders.store(w.l,w.team,at)!=null);
    }

    private static boolean stamp(FactoryLine w,CompoundTag scopes,String key) {
        if (!permitted(w,key)) return false;
        scopes.put(key,w.team.workOrder.getCompound(key).copy());
        return true;
    }

    private static boolean manifest(FactoryLine w,CompoundTag note,ListTag rows,FluidStack reagent,ItemStack product) {
        var debit=new CompoundTag();
        for (var raw:rows) {
            var row=(CompoundTag)raw;
            if (row.contains("mB")) continue;
            var item=CrewOrders.stack(w.l,row,"Item");
            var key=material(w,item);
            int amount=row.getInt("Qty");
            if (amount<1 || amount!=item.getCount() || key.isEmpty() || key.length()>384) return false;
            debit.putInt(key,debit.getInt(key)+amount);
        }
        if (debit.isEmpty()) return false;
        if (!reagent.isEmpty()) {
            String key="mB/"+reagent.copyWithAmount(1).save(w.l.registryAccess());
            if (key.length()>384) return false;
            debit.putInt(key,reagent.getAmount());
        }
        String made=material(w,product);
        if (made.isEmpty() || made.length()>384) return false;
        note.putString("Made",made);
        note.put("Debit",debit);
        return true;
    }

    static void begin(FactoryLine w,CompoundTag lot,SimpleTieredMachine m,FactoryGT.Formula recipe) {
        String key=lot.getString("Key");
        if (!assigned(w) || !w.job.getBoolean("Active") || !w.job.hasUUID("Ticket")
                || machine(w,key)!=m || lot.getLong("At")!=m.getPos().asLong()) return;
        var scopes=new CompoundTag();
        if (!stamp(w,scopes,key) || !stamp(w,scopes,"仓库") || !stamp(w,scopes,"交付箱")) return;
        var rows=lot.getList("Rows",10);
        for (var raw:rows) if (!stamp(w,scopes,((CompoundTag)raw).getString("From"))) return;
        var note=new CompoundTag();
        var reagent=FluidStack.parseOptional(w.l.registryAccess(),lot.getCompound("Reagent"));
        if (!manifest(w,note,rows,reagent,recipe.product())) return;
        var definition=definition(w,m,recipe);
        var layout=setup(w,key,m);
        if (definition.isEmpty() || layout.length()>1024) return;
        note.putUUID("Order",w.job.getUUID("Id"));
        note.putUUID("Ticket",w.job.getUUID("Ticket"));
        note.putUUID("Teacher",w.job.getUUID("Issuer"));
        note.putUUID("Worker",w.actor.getUUID());
        note.put("Scopes",scopes);
        note.putString("Key",key);
        note.putString("Recipe",recipe.id());
        note.putString("Definition",definition);
        note.putString("Setup",layout);
        note.put("Output",recipe.product().save(w.l.registryAccess()));
        note.putLong("Start",w.l.getGameTime());
        if (!reagent.isEmpty()) {
            note.put("Reagent",lot.getCompound("Reagent").copy());
            note.putInt("PriorMB",lot.getInt("PriorMB"));
            note.putInt("Inject",lot.getInt("Inject"));
        }
        lot.put(BATCH,note);
    }

    private static boolean valid(FactoryLine w,CompoundTag note) {
        var key=note.getString("Key");
        if (!note.hasUUID("Worker") || !note.getUUID("Worker").equals(w.actor.getUUID())
                || !note.hasUUID("Teacher") || !w.team.canManage(note.getUUID("Teacher"))
                || !note.hasUUID("Ticket") || !note.hasUUID("Order")) return false;
        var scopes=note.getCompound("Scopes");
        if (!scopes.contains(key) || !scopes.contains("仓库") || !scopes.contains("交付箱")) return false;
        for (var site:scopes.getAllKeys()) {
            if (!scopes.getCompound(site).equals(w.team.workOrder.getCompound(site))
                    || !permitted(w,site)) return false;
        }
        var m=machine(w,key);
        if (m==null || !note.getString("Setup").equals(setup(w,key,m))) return false;
        var product=CrewOrders.stack(w.l,note,"Output");
        if (product.isEmpty() || !material(w,product).equals(note.getString("Made"))) return false;
        for (var recipe:FactoryGT.production(w.l,m,product,null)) {
            if (recipe.id().equals(note.getString("Recipe")) && recipe.product().getCount()==product.getCount()
                    && note.getString("Definition").equals(definition(w,m,recipe))) return true;
        }
        return false;
    }

    private static boolean current(FactoryLine w,CompoundTag lot,CompoundTag note) {
        return assigned(w) && w.job.getBoolean("Active") && !lot.getBoolean("Relieved")
                && !lot.getBoolean("OutputChanged") && !lot.getBoolean("Reported")
                && note.hasUUID("Order") && w.job.getUUID("Id").equals(note.getUUID("Order"))
                && note.hasUUID("Teacher") && w.job.getUUID("Issuer").equals(note.getUUID("Teacher"))
                && lot.getString("Key").equals(note.getString("Key")) && lot.getString("Recipe").equals(note.getString("Recipe"))
                && valid(w,note);
    }

    static void collected(FactoryLine w,CompoundTag lot,SimpleTieredMachine m,CompoundTag receipt,ItemStack actual) {
        if (!lot.contains(BATCH)) return;
        var note=lot.getCompound(BATCH);
        lot.remove(BATCH);
        if (!current(w,lot,note) || !receipt.getBoolean("Done") || receipt.getBoolean("Mismatch")
                || !receipt.hasUUID("Ticket") || !receipt.getUUID("Ticket").equals(note.getUUID("Ticket"))
                || !receipt.getUUID("Ticket").equals(w.job.getUUID("Ticket"))
                || !note.getCompound("Output").equals(actual.save(w.l.registryAccess()))
                || !note.getCompound("Reagent").equals(receipt.getCompound("Reagent"))) return;
        if (note.contains("Reagent")) {
            var liquid=FluidStack.parseOptional(w.l.registryAccess(),note.getCompound("Reagent"));
            int after=FactoryLiquid.stored(m,liquid);
            int injected=note.getInt("Inject");
            long used=(long)note.getInt("PriorMB")+injected-after;
            if (after<0 || after!=receipt.getInt("AfterMB") || injected!=lot.getLong("DebitedMB")
                    || used!=liquid.getAmount()) return;
            note.putInt("AfterMB",after);
            note.putInt("UsedMB",(int)used);
        }
        note.putInt("Actual",actual.getCount());
        lot.put(BATCH,note);
    }

    static void deposited(FactoryLine w,String key,ItemStack item,int amount) {
        var lot=w.job.getCompound("Lot");
        var note=lot.getCompound(BATCH);
        if (!note.contains("Actual") || !note.getString("Made").equals(material(w,item))) return;
        int remaining=note.getInt("Actual")-note.getInt("Stored");
        if (!current(w,lot,note) || amount>remaining || !note.getCompound("Scopes").contains(key)) {
            lot.remove(BATCH);
            return;
        }
        note.putInt("Stored",note.getInt("Stored")+amount);
        if (amount!=remaining) return;
        lot.remove(BATCH);
        if (!SignedHistory.record(w.job,note,w.l.getGameTime())) return;
        var entry=skills(w).getCompound(SignedHistory.index(note));
        if (valid(w,entry) && entry.getCompound("Scopes").equals(note.getCompound("Scopes"))
                && entry.getString("Setup").equals(note.getString("Setup"))
                && entry.getString("Definition").equals(note.getString("Definition")))
            NpcRehearsal.trial(entry,"Repeat",w.l.getGameTime(),true);
    }

    private static CompoundTag skills(FactoryLine w) {
        var saved=w.actor.getPersistentData().getCompound(SKILL);
        return saved.hasUUID("Team") && w.team.commander.equals(saved.getUUID("Team"))?saved:new CompoundTag();
    }

    static String confirm(ServerPlayer p,BandData.Band b,HandEntity h) {
        var job=b.workOrder.getCompound("Job");
        var w=new FactoryLine(p.serverLevel(),h,b,job);
        if (!assigned(w) || !job.getUUID("Issuer").equals(p.getUUID()) || job.getBoolean("Active")
                || !job.getString("Stage").equals("已核对交付") || p.isSpectator() || !p.isAlive()
                || h.level()!=p.level() || h.distanceToSqr(p)>32*32) return "请由原下单人到完成交付的主办身边签收";
        if (job.getBoolean("SignedTaught")) return "这张订单已签收教学";
        var history=job.getList(SignedHistory.JOURNAL,10);
        if (history.isEmpty() || history.size()>SignedHistory.CAP) return "没有可复核的实收批次";
        var saved=skills(w).copy();
        saved.putUUID("Team",b.commander);
        var summary=new StringJoiner("，");
        for (var raw:history) {
            var note=(CompoundTag)raw;
            if (!valid(w,note) || !note.getUUID("Order").equals(job.getUUID("Id"))
                    || !note.getUUID("Teacher").equals(p.getUUID()) || note.getInt("Actual")<=0
                    || note.getInt("Stored")!=note.getInt("Actual")) return "请复核工位、电路、仓库、配方和授权";
            SignedHistory.save(saved,note);
            summary.add(describe(note));
        }
        h.getPersistentData().put(SKILL,saved);
        job.putBoolean("SignedTaught",true);
        BandData.get(w.l).setDirty();
        return "已学会签收工艺 "+summary;
    }

    private static String describe(CompoundTag note) {
        return note.getString("Key")+" "+note.getString("Recipe")+" 实收 "+note.getInt("Actual")+" 件"
                +(note.contains("UsedMB")?"，实耗 "+note.getInt("UsedMB")+" mB":"")
                +(note.getInt("InputsSeen")>0?"，对应 "+note.getInt("InputsSeen")+" 种前道实收物资":"");
    }

    static String summary(HandEntity h,BandData.Band b) {
        if (!(h.level() instanceof net.minecraft.server.level.ServerLevel level)) return "";
        var w=new FactoryLine(level,h,b,b.workOrder.getCompound("Job"));
        var saved=skills(w);
        var result=new StringBuilder();
        for (var key:saved.getAllKeys()) {
            var note=saved.getCompound(key);
            if (valid(w,note)) result.append("\n正式签收  ").append(describe(note));
            if (result.length()>540) break;
        }
        return result.toString();
    }

    static double cost(FactoryLine w,String key,SimpleTieredMachine m,FactoryGT.Formula recipe,ListTag rows,FluidStack liquid) {
        var saved=skills(w);
        boolean observed=w.actor.getPersistentData().contains(ObservedLine.KEY) && w.job.contains(SignedHistory.JOURNAL);
        if (saved.isEmpty() && !observed || !assigned(w) || !w.job.getBoolean("Active") || machine(w,key)!=m) return 0;
        double linked=0;
        if (observed && liquid.isEmpty()) {
            var history=w.job.getList(SignedHistory.JOURNAL,10);
            var planned=new CompoundTag();
            if (manifest(w,planned,rows,liquid,recipe.product())
                    && history.stream().allMatch(raw->valid(w,(CompoundTag)raw)
                    && ((CompoundTag)raw).getUUID("Order").equals(w.job.getUUID("Id"))))
                linked=LessonPlan.continuation(w.l,w.team,w.actor,key,recipe.id(),history,planned,true);
        }
        var note=saved.getCompound(key+"/"+recipe.id());
        long now=w.l.getGameTime();
        if (!note.isEmpty()) {
            if (!valid(w,note) || !note.getString("Definition").equals(definition(w,m,recipe))) return 0;
            double score=SignedHistory.preference(note,now);
            var planned=new CompoundTag();
            if (note.getInt("InputsSeen")>0 && manifest(w,planned,rows,liquid,recipe.product())) {
                var history=w.job.getList(SignedHistory.JOURNAL,10);
                for (var raw:history) {
                    var prior=(CompoundTag)raw;
                    if (!valid(w,prior) || !prior.getUUID("Order").equals(w.job.getUUID("Id"))) return score;
                }
                score+=SignedHistory.continuation(history,note,planned,now);
            }
            return Math.min(score,linked);
        }
        for (var index:saved.getAllKeys()) {
            var other=saved.getCompound(index);
            if (!other.getString("Recipe").equals(recipe.id()) || !valid(w,other)
                    || !other.getString("Definition").equals(definition(w,m,recipe))
                    || !other.getString("Setup").equals(setup(w,key,m))) continue;
            var source=machine(w,other.getString("Key"));
            if (source==null || source.getPos().equals(m.getPos())
                    || !FactoryGT.check(w.l,m,CrewOrders.face(w.team,key),recipe).isEmpty()) continue;
            return Math.min(linked,-.4*NpcRehearsal.confidence(other,"Repeat",now));
        }
        return linked;
    }
}
